package com.example.cloud

import android.content.Context
import androidx.annotation.Keep
import com.example.R
import com.example.data.ZenixRepository
import com.example.model.ProjectEntity
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.ServerTimestamp
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

@Keep
@IgnoreExtraProperties
data class CloudProjectBackup(
    @DocumentId val id: String = "",
    val userId: String = "",
    val projectId: String = "",
    val name: String = "",
    val packageName: String = "",
    val versionName: String = "",
    val versionCode: Long = 1L,
    val homepage: String = "index.html",
    val sourceUrl: String = "",
    val iconColorHex: String = "#1A6DFF",
    val iconConfigJson: String = "",
    val configJson: String = "{}",
    val fileCount: Long = 0L,
    val totalCodeBytes: Long = 0L,
    val developerTag: String = "AJIT // ZENIX",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudBackupFileDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val backupId: String = "",
    val relativePath: String = "",
    val content: String = "",
    val sizeBytes: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class CloudBackupUploadResult(
    val backupId: String,
    val uploadedFiles: Int,
    val skippedBinaryFiles: Int
)

class CloudBackupRepository(
    private val db: FirebaseFirestore
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Please sign in with Google before using cloud backup.")
    }

    suspend fun upsertUserProfile(user: FirebaseUser): Result<Unit> {
        val docPath = "users/${user.uid}"
        return try {
            val uid = user.uid
            require(uid.isNotBlank()) { "Authenticated user ID is blank." }
            val email = user.email?.takeIf { it.isNotBlank() } ?: "${uid}@users.zenix.local"
            val displayName = user.displayName.orEmpty().take(160)
            val photoUrl = user.photoUrl?.toString()?.take(1024)

            val docRef = db.collection("users").document(uid)
            val exists = docRef.get().await().exists()
            if (exists) {
                val updateMap = mutableMapOf<String, Any?>(
                    "email" to email.take(320),
                    "displayName" to displayName,
                    "photoUrl" to photoUrl,
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.update(updateMap).await()
            } else {
                val createMap = mutableMapOf<String, Any?>(
                    "userId" to uid,
                    "email" to email.take(320),
                    "displayName" to displayName,
                    "photoUrl" to photoUrl,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.set(createMap).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    fun observeCloudBackups(uid: String): Flow<List<CloudProjectBackup>> = flow {
        require(uid.isNotBlank()) { "User ID must not be blank." }
        val activeUid = requireUserId()
        require(activeUid == uid) { "User ID mismatch." }
        val path = "users/$uid/projectBackups"

        emitAll(
            db.collection("users")
                .document(uid)
                .collection("projectBackups")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CloudProjectBackup::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun backupProjectToCloud(
        project: ProjectEntity,
        wwwDir: File
    ): Result<CloudBackupUploadResult> {
        var currentPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/projectBackups/${project.id}"
        return try {
            val uid = requireUserId()
            val backupId = project.id.take(128)
            require(backupId.isNotBlank()) { "Project ID cannot be blank" }
            val backupRef = db.collection("users").document(uid)
                .collection("projectBackups").document(backupId)
            currentPath = backupRef.path

            val (textFiles, skippedCount) = withContext(Dispatchers.IO) {
                collectTextCodeFiles(wwwDir)
            }
            val totalBytes = textFiles.sumOf { it.second.toByteArray(Charsets.UTF_8).size.toLong() }
            val configJson = buildProjectConfigJson(project).take(64_000)

            val existing = backupRef.get().await()
            if (existing.exists()) {
                val updateMap = mutableMapOf<String, Any?>(
                    "name" to project.name.trim().ifEmpty { "Zenix App" }.take(160),
                    "packageName" to project.packageName.trim().ifEmpty { "com.zenix.app" }.take(200),
                    "versionName" to project.versionName.trim().ifEmpty { "1.0.0" }.take(64),
                    "versionCode" to project.versionCode.toLong().coerceAtLeast(1L),
                    "homepage" to project.homepage.take(512),
                    "sourceUrl" to project.sourceUrl.takeIf { it.isNotBlank() }?.take(2048),
                    "iconColorHex" to project.iconColorHex.take(16),
                    "iconConfigJson" to project.iconConfigJson.take(64_000),
                    "configJson" to configJson,
                    "fileCount" to textFiles.size.toLong().coerceIn(0L, 500L),
                    "totalCodeBytes" to totalBytes.coerceAtLeast(0L),
                    "developerTag" to "AJIT // ZENIX",
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                backupRef.update(updateMap).await()
            } else {
                val createMap = mutableMapOf<String, Any?>(
                    "userId" to uid,
                    "projectId" to project.id.take(128),
                    "name" to project.name.trim().ifEmpty { "Zenix App" }.take(160),
                    "packageName" to project.packageName.trim().ifEmpty { "com.zenix.app" }.take(200),
                    "versionName" to project.versionName.trim().ifEmpty { "1.0.0" }.take(64),
                    "versionCode" to project.versionCode.toLong().coerceAtLeast(1L),
                    "homepage" to project.homepage.take(512),
                    "sourceUrl" to project.sourceUrl.takeIf { it.isNotBlank() }?.take(2048),
                    "iconColorHex" to project.iconColorHex.take(16),
                    "iconConfigJson" to project.iconConfigJson.take(64_000),
                    "configJson" to configJson,
                    "fileCount" to textFiles.size.toLong().coerceIn(0L, 500L),
                    "totalCodeBytes" to totalBytes.coerceAtLeast(0L),
                    "developerTag" to "AJIT // ZENIX",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                backupRef.set(createMap).await()
            }

            // Sync source files subcollection cleanly
            val filesCol = backupRef.collection("files")
            currentPath = filesCol.path
            val existingDocs = filesCol.get().await().documents
            val wantedIds = textFiles.map { deterministicFileDocId(it.first) }.toSet()

            for (stale in existingDocs) {
                if (stale.id !in wantedIds) {
                    stale.reference.delete().await()
                }
            }
            val existingIds = existingDocs.map { it.id }.toSet()
            for ((relPath, content) in textFiles) {
                val docId = deterministicFileDocId(relPath)
                val fileRef = filesCol.document(docId)
                currentPath = fileRef.path
                val byteLen = content.toByteArray(Charsets.UTF_8).size.toLong().coerceAtMost(750_000L)
                if (docId in existingIds) {
                    fileRef.update(
                        mapOf(
                            "relativePath" to relPath.take(512),
                            "content" to content.take(750_000),
                            "sizeBytes" to byteLen,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                } else {
                    fileRef.set(
                        mapOf(
                            "userId" to uid,
                            "backupId" to backupId,
                            "relativePath" to relPath.take(512),
                            "content" to content.take(750_000),
                            "sizeBytes" to byteLen,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }

            Result.success(
                CloudBackupUploadResult(
                    backupId = backupId,
                    uploadedFiles = textFiles.size,
                    skippedBinaryFiles = skippedCount
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, currentPath)
            Result.failure(e)
        }
    }

    suspend fun restoreBackupFromCloud(
        backup: CloudProjectBackup,
        localRepo: ZenixRepository
    ): Result<ProjectEntity> {
        var currentPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/projectBackups/${backup.id}"
        return try {
            val uid = requireUserId()
            val backupRef = db.collection("users").document(uid)
                .collection("projectBackups").document(backup.id)
            val filesRef = backupRef.collection("files")
            currentPath = filesRef.path

            val fileSnapshots = filesRef.get().await()
            val fileDocs = fileSnapshots.toObjects(
                CloudBackupFileDoc::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )

            val restoredProject = decodeProjectFromBackup(backup)
            val wwwDir = localRepo.getProjectWwwDir(restoredProject.id)
            val canonicalRoot = wwwDir.canonicalFile

            withContext(Dispatchers.IO) {
                for (doc in fileDocs) {
                    val safeRel = doc.relativePath.trimStart('/').replace("..", "")
                    if (safeRel.isBlank()) continue
                    val target = File(canonicalRoot, safeRel).canonicalFile
                    if (target.path.startsWith(canonicalRoot.path + File.separator)) {
                        target.parentFile?.mkdirs()
                        target.writeText(doc.content)
                    }
                }
            }

            localRepo.insertRestoredProject(restoredProject)
            Result.success(restoredProject)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, currentPath)
            Result.failure(e)
        }
    }

    suspend fun deleteCloudBackup(backupId: String): Result<Unit> {
        var currentPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/projectBackups/$backupId"
        return try {
            val uid = requireUserId()
            val backupRef = db.collection("users").document(uid)
                .collection("projectBackups").document(backupId)
            val filesCol = backupRef.collection("files")
            currentPath = filesCol.path
            val files = filesCol.get().await().documents
            for (doc in files) {
                doc.reference.delete().await()
            }
            currentPath = backupRef.path
            backupRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, currentPath)
            Result.failure(e)
        }
    }

    private fun collectTextCodeFiles(wwwDir: File): Pair<List<Pair<String, String>>, Int> {
        if (!wwwDir.exists()) return emptyList<Pair<String, String>>() to 0
        val textExtensions = setOf(
            "html", "htm", "css", "js", "mjs", "ts", "jsx", "json", "xml", "svg", "txt", "md", "webmanifest"
        )
        val collected = mutableListOf<Pair<String, String>>()
        var skipped = 0
        val files = wwwDir.walkTopDown()
            .filter { it.isFile }
            .sortedBy { it.relativeTo(wwwDir).path }
            .toList()

        for (file in files) {
            if (collected.size >= 500) break
            val rel = file.relativeTo(wwwDir).path.replace('\\', '/')
            val ext = file.extension.lowercase()
            if (ext in textExtensions && file.length() <= 700_000L) {
                val content = runCatching { file.readText() }.getOrNull()
                if (content != null && content.length <= 740_000) {
                    collected.add(rel to content)
                } else {
                    skipped++
                }
            } else {
                skipped++
            }
        }
        return collected to skipped
    }

    private fun buildProjectConfigJson(project: ProjectEntity): String {
        return JSONObject().apply {
            put("offlineSnapshot", project.offlineSnapshot)
            put("titleBarColorHex", project.titleBarColorHex)
            put("screenRotation", project.screenRotation)
            put("fullscreenMode", project.fullscreenMode)
            put("hideTitleBar", project.hideTitleBar)
            put("allowLongPress", project.allowLongPress)
            put("showLoadingUi", project.showLoadingUi)
            put("allowZoom", project.allowZoom)
            put("pcMode", project.pcMode)
            put("mediaAutoplay", project.mediaAutoplay)
            put("swipeToRefresh", project.swipeToRefresh)
            put("externalLinksInBrowser", project.externalLinksInBrowser)
            put("enableJavaScript", project.enableJavaScript)
            put("splashEnabled", project.splashEnabled)
            put("splashColorHex", project.splashColorHex)
            put("splashDurationMs", project.splashDurationMs)
            put("appThemeMode", project.appThemeMode)
            put("permissionsCsv", project.permissionsCsv)
            put("exportFormat", project.exportFormat)
            put("templateType", project.templateType)
        }.toString()
    }

    private fun decodeProjectFromBackup(backup: CloudProjectBackup): ProjectEntity {
        val cfg = runCatching { JSONObject(backup.configJson) }.getOrElse { JSONObject() }
        val now = System.currentTimeMillis()
        return ProjectEntity(
            id = backup.projectId.ifBlank { backup.id },
            name = backup.name.ifBlank { "Restored App" },
            packageName = backup.packageName.ifBlank { "com.zenix.restored" },
            versionName = backup.versionName.ifBlank { "1.0.0" },
            versionCode = backup.versionCode.toInt().coerceAtLeast(1),
            homepage = backup.homepage.ifBlank { "index.html" },
            sourceUrl = backup.sourceUrl,
            offlineSnapshot = cfg.optBoolean("offlineSnapshot", false),
            iconColorHex = backup.iconColorHex.ifBlank { "#1A6DFF" },
            titleBarColorHex = cfg.optString("titleBarColorHex", "#1A6DFF"),
            screenRotation = cfg.optString("screenRotation", "AUTO_ROTATE"),
            fullscreenMode = cfg.optBoolean("fullscreenMode", false),
            hideTitleBar = cfg.optBoolean("hideTitleBar", false),
            allowLongPress = cfg.optBoolean("allowLongPress", false),
            showLoadingUi = cfg.optBoolean("showLoadingUi", true),
            allowZoom = cfg.optBoolean("allowZoom", false),
            pcMode = cfg.optBoolean("pcMode", false),
            mediaAutoplay = cfg.optBoolean("mediaAutoplay", true),
            swipeToRefresh = cfg.optBoolean("swipeToRefresh", true),
            externalLinksInBrowser = cfg.optBoolean("externalLinksInBrowser", true),
            enableJavaScript = cfg.optBoolean("enableJavaScript", true),
            splashEnabled = cfg.optBoolean("splashEnabled", true),
            splashColorHex = cfg.optString("splashColorHex", "#090F1D"),
            splashDurationMs = cfg.optInt("splashDurationMs", 1200),
            appThemeMode = cfg.optString("appThemeMode", "SYSTEM"),
            permissionsCsv = cfg.optString(
                "permissionsCsv",
                "android.permission.INTERNET,android.permission.ACCESS_NETWORK_STATE"
            ),
            exportFormat = cfg.optString("exportFormat", "APK_AND_AAB"),
            templateType = cfg.optString("templateType", "BASE_TEMPLATE"),
            iconConfigJson = backup.iconConfigJson,
            createdAt = backup.createdAt?.toDate()?.time ?: now,
            updatedAt = now,
            lastBackupAt = now
        )
    }

    private fun deterministicFileDocId(relativePath: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(relativePath.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(40)
    }
}
