package com.example.devtools

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import com.example.engine.ApkSignerV1V2
import com.example.engine.BinaryXmlCodec
import com.example.engine.PackageInspectorEngine
import com.example.engine.SigningKeyManager
import com.example.iconstudio.AdaptiveIconArtifacts
import com.example.iconstudio.IconStudioConfig
import com.example.iconstudio.IconStudioEngine
import com.example.model.InspectedPackage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

data class ApkEditPatch(
    val appName: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Int,
    val minSdk: Int,
    val targetSdk: Int,
    val permissions: List<String>
)

data class ApkEditSession(
    val sourceFileName: String,
    val cachedSourceFile: File,
    val fileSizeBytes: Long,
    val inspected: InspectedPackage,
    val originalIconBitmap: Bitmap?,
    val hasRasterLauncherIcons: Boolean,
    val compatibilityNotes: List<String>,
    val isSupportedApk: Boolean
)

data class ApkEditResult(
    val outputFile: File,
    val inspected: InspectedPackage,
    val notes: List<String>,
    val replacedIconEntries: Int
)

object ApkEditorEngine {

    private const val CHUNK_AXML_FILE = 0x00080003
    private const val CHUNK_STRING_POOL = 0x001C0001
    private const val CHUNK_RESOURCE_IDS = 0x00080180
    private const val CHUNK_START_NAMESPACE = 0x00100100
    private const val CHUNK_END_NAMESPACE = 0x00100101
    private const val CHUNK_START_TAG = 0x00100102
    private const val CHUNK_END_TAG = 0x00100103

    private const val ATTR_TYPE_STRING = 0x03
    private const val ATTR_TYPE_INT_DEC = 0x10

    private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"

    private const val RES_ID_LABEL = 0x01010001
    private const val RES_ID_NAME = 0x01010003
    private const val RES_ID_MIN_SDK = 0x0101020c
    private const val RES_ID_VERSION_CODE = 0x0101021b
    private const val RES_ID_VERSION_NAME = 0x0101021c
    private const val RES_ID_TARGET_SDK = 0x01010270

    private val ICON_PREVIEW_CANDIDATES = listOf(
        "res/mipmap-xxxhdpi-v4/ic_launcher.png",
        "res/mipmap-xxxhdpi/ic_launcher.png",
        "res/mipmap-xxhdpi-v4/ic_launcher.png",
        "res/mipmap-xxhdpi/ic_launcher.png",
        "res/mipmap-xhdpi-v4/ic_launcher.png",
        "res/mipmap-xhdpi/ic_launcher.png",
        "res/mipmap-hdpi-v4/ic_launcher.png",
        "res/mipmap-hdpi/ic_launcher.png",
        "res/mipmap-mdpi-v4/ic_launcher.png",
        "res/mipmap-mdpi/ic_launcher.png",
        "res/mipmap-xxxhdpi-v4/ic_launcher_round.png",
        "res/mipmap-xxhdpi-v4/ic_launcher_round.png",
        "res/drawable-nodpi-v4/ic_launcher_foreground.png",
        "res/mipmap-xxxhdpi-v4/ic_launcher.webp",
        "res/mipmap-xxhdpi-v4/ic_launcher.webp",
        "res/mipmap-xhdpi-v4/ic_launcher.webp",
        "res/mipmap-hdpi-v4/ic_launcher.webp",
        "res/mipmap-mdpi-v4/ic_launcher.webp"
    )

    suspend fun loadApkFromUri(context: Context, uri: Uri): Result<ApkEditSession> = withContext(Dispatchers.IO) {
        runCatching {
            var fileName = "picked_app.apk"
            var fileSize = 0L
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) fileName = cursor.getString(nameIdx) ?: fileName
                    if (sizeIdx >= 0) fileSize = cursor.getLong(sizeIdx)
                }
            }

            val cacheRoot = File(context.cacheDir, "apk_editor_src").apply { mkdirs() }
            // Keep only the latest working copy in temp cache so repeated picks don't leak cache space
            cacheRoot.listFiles()?.forEach { old -> old.delete() }
            val safeName = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "picked_app.apk" }
            val tempFile = File(cacheRoot, safeName)

            context.contentResolver.openInputStream(uri)?.use { input ->
                tempFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: error("Unable to read selected APK file")

            val actualSize = if (fileSize > 0L) fileSize else tempFile.length()
            val inspected = PackageInspectorEngine(context).inspectFile(tempFile).getOrThrow()

            val notes = mutableListOf<String>()
            var hasAndroidManifest = false
            var isAabBundle = false
            var bestIconScore = Int.MAX_VALUE
            var bestIconBytes: ByteArray? = null
            var hasRasterIcons = false
            var hasVectorAdaptiveXmlOnly = false
            var labelWasResourceRef = false
            var hasUnrecognizedAxml = false

            ZipInputStream(tempFile.inputStream().buffered()).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val name = entry.name
                    when {
                        name == "AndroidManifest.xml" -> {
                            hasAndroidManifest = true
                            val manifestBytes = zis.readBytes()
                            val check = inspectManifestStructure(manifestBytes)
                            labelWasResourceRef = check.first
                            hasUnrecognizedAxml = check.second
                        }
                        name == "base/manifest/AndroidManifest.xml" || name == "BundleConfig.pb" || name == "BundleConfig.json" -> {
                            isAabBundle = true
                        }
                        isLauncherIconRasterEntry(name) -> {
                            hasRasterIcons = true
                            val score = ICON_PREVIEW_CANDIDATES.indexOf(name).let { if (it >= 0) it else 999 }
                            if (score < bestIconScore) {
                                bestIconScore = score
                                bestIconBytes = zis.readBytes()
                            }
                        }
                        (name.endsWith("ic_launcher.xml") || name.endsWith("ic_launcher_foreground.xml")) -> {
                            hasVectorAdaptiveXmlOnly = true
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }

            if (isAabBundle || inspected.packageType == "AAB") {
                notes.add("App Bundle (.AAB) detected: APK Editor modifies standard signed .APK packages only.")
            }
            if (!hasAndroidManifest && !isAabBundle) {
                notes.add("No root AndroidManifest.xml found in this archive.")
            }
            if (hasUnrecognizedAxml) {
                notes.add("AndroidManifest.xml is not standard compiled Android Binary XML (AXML).")
            }
            if (labelWasResourceRef) {
                notes.add("App label uses a compiled @string resource reference; editing App Name writes a direct literal label into AndroidManifest.xml (resources.arsc untouched).")
            }
            if (!inspected.builtWithZenix) {
                notes.add("Third-party APK detected: rebuilt copy will be re-signed with your local Zenix RSA-2048 keystore (upgrade signature differs from original publisher).")
            }
            if (!hasRasterIcons && hasVectorAdaptiveXmlOnly) {
                notes.add("This APK uses adaptive vector XML icons without mipmap PNG/WebP slots; icon replacement requires raster mipmap entries or a Zenix-built APK.")
            }

            val previewBitmap = bestIconBytes?.let { bytes ->
                runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
            }

            val supported = !isAabBundle && inspected.packageType == "APK" && hasAndroidManifest && !hasUnrecognizedAxml

            ApkEditSession(
                sourceFileName = fileName,
                cachedSourceFile = tempFile,
                fileSizeBytes = actualSize,
                inspected = inspected,
                originalIconBitmap = previewBitmap,
                hasRasterLauncherIcons = hasRasterIcons,
                compatibilityNotes = notes,
                isSupportedApk = supported
            )
        }
    }

    suspend fun rebuildAndSignApk(
        context: Context,
        session: ApkEditSession,
        patch: ApkEditPatch,
        replaceIcon: Boolean,
        iconConfig: IconStudioConfig?,
        galleryIconUri: Uri?
    ): Result<ApkEditResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(session.isSupportedApk) {
                session.compatibilityNotes.firstOrNull() ?: "Selected file is not a supported APK archive."
            }
            require(session.cachedSourceFile.exists()) {
                "Cached APK source was cleared; please pick the APK again."
            }

            val cleanPackage = sanitizePackageName(patch.packageName)
            val cleanAppName = patch.appName.trim().ifBlank { session.inspected.appName }
            val cleanVersionName = patch.versionName.trim().ifBlank { "1.0.0" }
            val cleanVersionCode = patch.versionCode.coerceAtLeast(1)
            val cleanMinSdk = patch.minSdk.coerceIn(16, 35)
            val cleanTargetSdk = patch.targetSdk.coerceIn(cleanMinSdk, 36)
            val effectivePatch = patch.copy(
                appName = cleanAppName,
                packageName = cleanPackage,
                versionName = cleanVersionName,
                versionCode = cleanVersionCode,
                minSdk = cleanMinSdk,
                targetSdk = cleanTargetSdk
            )

            val iconArtifacts: AdaptiveIconArtifacts? = if (replaceIcon && iconConfig != null) {
                val galleryBmp = galleryIconUri?.let {
                    IconStudioEngine.decodeSampledBitmapFromUri(context, it, 512)
                }
                try {
                    IconStudioEngine.renderAdaptiveLayers(iconConfig, galleryBmp)
                } finally {
                    galleryBmp?.recycle()
                }
            } else null

            val storedAligned = linkedMapOf<String, ByteArray>()
            val deflatedEntries = linkedMapOf<String, ByteArray>()
            val opNotes = mutableListOf<String>()
            var replacedIconCount = 0

            ZipInputStream(session.cachedSourceFile.inputStream().buffered()).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val name = entry.name
                    if (!entry.isDirectory && !isSignatureEntry(name)) {
                        val bytes = zis.readBytes()
                        when {
                            name == "AndroidManifest.xml" -> {
                                val patchedManifest = patchBinaryManifest(bytes, effectivePatch).getOrThrow()
                                deflatedEntries[name] = patchedManifest
                            }
                            name == "resources.arsc" -> {
                                storedAligned[name] = bytes
                            }
                            name == "assets/zenix_config.json" -> {
                                val updatedCfg = patchZenixConfigJson(bytes, effectivePatch)
                                deflatedEntries[name] = updatedCfg
                            }
                            iconArtifacts != null && isMatchingIconTarget(name) -> {
                                val replacement = renderMatchingIconBytes(name, iconArtifacts)
                                if (replacement != null) {
                                    deflatedEntries[name] = replacement
                                    replacedIconCount++
                                } else {
                                    deflatedEntries[name] = bytes
                                }
                            }
                            else -> {
                                deflatedEntries[name] = bytes
                            }
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }

            if (iconArtifacts != null && replacedIconCount == 0) {
                opNotes.add("No existing raster ic_launcher PNG/WebP entries matched in APK; original vector resources kept.")
            } else if (replacedIconCount > 0) {
                opNotes.add("Updated $replacedIconCount launcher icon asset(s) inside APK.")
            }
            if (cleanPackage != session.inspected.packageName) {
                opNotes.add("Package ID updated to $cleanPackage (note: internal classes/authorities inside classes.dex stay as originally compiled).")
            }

            val allForV1 = linkedMapOf<String, ByteArray>().apply {
                putAll(storedAligned)
                putAll(deflatedEntries)
            }
            val signingKeyManager = SigningKeyManager(context)
            val keyPair = signingKeyManager.getKeyPair()
            val certBundle = ApkSignerV1V2.generateSelfSignedCertificate(keyPair)
            val (manifestMf, zenixSf) = ApkSignerV1V2.buildV1ManifestAndSf(allForV1)
            val zenixRsa = ApkSignerV1V2.generatePkcs7SignedData(zenixSf, certBundle, keyPair.private)

            val signedBytes = ApkSignerV1V2.buildSignedApk(
                entries = deflatedEntries,
                storedAlignedEntries = storedAligned,
                manifestMf = manifestMf,
                zenixSf = zenixSf,
                zenixRsa = zenixRsa,
                certBundle = certBundle,
                keyPair = keyPair
            )

            val outDir = File(context.filesDir, "edited_apks").apply { mkdirs() }
            val safeSlug = cleanAppName
                .lowercase()
                .replace(Regex("[^a-z0-9]+"), "_")
                .trim('_')
                .ifBlank { "app" }
                .take(28)
            val safeVer = cleanVersionName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val outFile = File(outDir, "${safeSlug}_edited_v${safeVer}_${System.currentTimeMillis() % 100000}.apk")
            outFile.writeBytes(signedBytes)

            val verified = PackageInspectorEngine(context).inspectFile(outFile).getOrThrow()
            ApkEditResult(
                outputFile = outFile,
                inspected = verified,
                notes = opNotes,
                replacedIconEntries = replacedIconCount
            )
        }
    }

    /**
     * Pure-Kotlin in-place Android Binary XML (AXML) manifest patcher.
     * Preserves arbitrary components (<activity>, <service>, <provider>, <receiver>, <meta-data>)
     * while updating package, versionCode, versionName, minSdkVersion, targetSdkVersion,
     * application label, and <uses-permission> declarations.
     */
    fun patchBinaryManifest(rawManifest: ByteArray, patch: ApkEditPatch): Result<ByteArray> = runCatching {
        require(rawManifest.size >= 8) { "Manifest file is empty or truncated." }
        val buf = ByteBuffer.wrap(rawManifest).order(ByteOrder.LITTLE_ENDIAN)
        val fileType = buf.getInt(0)
        require(fileType == CHUNK_AXML_FILE) {
            "Expected compiled AXML header (0x00080003), found 0x${fileType.toString(16)}"
        }

        var poolOffset = -1
        var poolSize = 0
        var poolStyleCount = 0
        var poolFlags = 0x00000100
        var poolStyleOffsets = ByteArray(0)
        var poolStylesPayload = ByteArray(0)

        val strings = mutableListOf<String>()
        val resIds = mutableListOf<Int>()
        val rawBodyChunks = mutableListOf<ByteArray>()

        var offset = 8
        while (offset + 8 <= rawManifest.size) {
            val chunkType = buf.getInt(offset)
            val chunkSize = buf.getInt(offset + 4)
            require(chunkSize >= 8 && offset + chunkSize <= rawManifest.size) {
                "Corrupt AXML chunk at offset $offset (size=$chunkSize)"
            }
            when (chunkType) {
                CHUNK_STRING_POOL -> {
                    poolOffset = offset
                    poolSize = chunkSize
                    val parsed = parseStringPoolDetailed(rawManifest, offset, chunkSize)
                    strings.clear()
                    strings.addAll(parsed.strings)
                    poolStyleCount = parsed.styleCount
                    poolFlags = parsed.flags
                    poolStyleOffsets = parsed.styleOffsetsBytes
                    poolStylesPayload = parsed.stylesDataBytes
                }
                CHUNK_RESOURCE_IDS -> {
                    val count = (chunkSize - 8) / 4
                    for (i in 0 until count) {
                        resIds.add(buf.getInt(offset + 8 + i * 4))
                    }
                }
                else -> {
                    rawBodyChunks.add(rawManifest.copyOfRange(offset, offset + chunkSize))
                }
            }
            offset += chunkSize
        }

        require(poolOffset >= 0 && strings.isNotEmpty()) {
            "AXML string pool is missing or empty."
        }

        fun internPlain(value: String): Int {
            for (i in strings.indices) {
                if (strings[i] == value && (i >= resIds.size || resIds[i] == 0)) {
                    return i
                }
            }
            strings.add(value)
            return strings.size - 1
        }

        fun internResAttr(attrName: String, resId: Int): Int {
            val existingByResId = resIds.indexOf(resId)
            if (existingByResId >= 0) return existingByResId
            val idx = strings.size
            strings.add(attrName)
            while (resIds.size < idx) resIds.add(0)
            resIds.add(resId)
            return idx
        }

        fun findPlainOrAnyString(value: String): Int {
            val existing = strings.indexOf(value)
            if (existing >= 0) return existing
            strings.add(value)
            return strings.size - 1
        }

        // Resolve or intern needed strings/resource attribute indices
        var androidNsUriIdx = findPlainOrAnyString(ANDROID_NS)
        for (chunk in rawBodyChunks) {
            val cBuf = ByteBuffer.wrap(chunk).order(ByteOrder.LITTLE_ENDIAN)
            if (cBuf.getInt(0) == CHUNK_START_NAMESPACE && chunk.size >= 24) {
                val uriIdx = cBuf.getInt(20)
                if (strings.getOrNull(uriIdx) == ANDROID_NS) {
                    androidNsUriIdx = uriIdx
                    break
                }
            }
        }

        val attrVersionCodeIdx = internResAttr("versionCode", RES_ID_VERSION_CODE)
        val attrVersionNameIdx = internResAttr("versionName", RES_ID_VERSION_NAME)
        val attrMinSdkIdx = internResAttr("minSdkVersion", RES_ID_MIN_SDK)
        val attrTargetSdkIdx = internResAttr("targetSdkVersion", RES_ID_TARGET_SDK)
        val attrNameIdx = internResAttr("name", RES_ID_NAME)
        val attrLabelIdx = internResAttr("label", RES_ID_LABEL)
        val attrPackageIdx = internPlain("package")
        val tagUsesSdkIdx = internPlain("uses-sdk")
        val tagUsesPermissionIdx = internPlain("uses-permission")

        val pkgValIdx = internPlain(patch.packageName)
        val verNameValIdx = internPlain(patch.versionName)
        val appNameValIdx = internPlain(patch.appName)
        val desiredPerms = patch.permissions.distinct().filter { it.isNotBlank() }
        val permValIndices = desiredPerms.associateWith { internPlain(it) }

        data class MutableAttr(
            var ns: Int,
            var nameIdx: Int,
            var rawValue: Int,
            var valType: Int,
            var valData: Int,
            var isId: Boolean = false,
            var isClass: Boolean = false,
            var isStyle: Boolean = false
        )

        fun resIdOfAttr(attr: MutableAttr): Int {
            return if (attr.ns == androidNsUriIdx || resIds.getOrElse(attr.nameIdx) { 0 } != 0) {
                resIds.getOrElse(attr.nameIdx) { 0 }
            } else 0
        }

        fun attrNameOf(attr: MutableAttr): String = strings.getOrNull(attr.nameIdx) ?: ""

        fun sortAndBuildStartTag(
            lineNumber: Int,
            comment: Int,
            tagNs: Int,
            tagNameIdx: Int,
            attrs: MutableList<MutableAttr>
        ): ByteArray {
            val resAttrs = attrs.filter { resIdOfAttr(it) != 0 }.sortedBy { resIdOfAttr(it) }
            val nonResAttrs = attrs.filter { resIdOfAttr(it) == 0 }
            val ordered = resAttrs + nonResAttrs
            val idIdx = ordered.indexOfFirst { it.isId }.let { if (it >= 0) it + 1 else 0 }
            val classIdx = ordered.indexOfFirst { it.isClass }.let { if (it >= 0) it + 1 else 0 }
            val styleIdx = ordered.indexOfFirst { it.isStyle }.let { if (it >= 0) it + 1 else 0 }

            val chunkSize = 36 + ordered.size * 20
            val out = ByteBuffer.allocate(chunkSize).order(ByteOrder.LITTLE_ENDIAN)
            out.putInt(CHUNK_START_TAG)
            out.putInt(chunkSize)
            out.putInt(lineNumber)
            out.putInt(comment)
            out.putInt(tagNs)
            out.putInt(tagNameIdx)
            out.putShort(0x0014)
            out.putShort(0x0014)
            out.putShort(ordered.size.toShort())
            out.putShort(idIdx.toShort())
            out.putShort(classIdx.toShort())
            out.putShort(styleIdx.toShort())
            for (a in ordered) {
                out.putInt(a.ns)
                out.putInt(a.nameIdx)
                out.putInt(a.rawValue)
                out.putShort(8)
                out.put(0)
                out.put(a.valType.toByte())
                out.putInt(a.valData)
            }
            return out.array()
        }

        fun buildEndTag(lineNumber: Int, comment: Int, tagNs: Int, tagNameIdx: Int): ByteArray {
            val out = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
            out.putInt(CHUNK_END_TAG)
            out.putInt(24)
            out.putInt(lineNumber)
            out.putInt(comment)
            out.putInt(tagNs)
            out.putInt(tagNameIdx)
            return out.array()
        }

        val patchedBody = ByteArrayOutputStream()
        var sawUsesSdk = false
        val keptPermissions = mutableSetOf<String>()
        var skippingPermDepth = 0
        var insertedMissingPreAppTags = false

        fun insertMissingPreAppTags() {
            if (insertedMissingPreAppTags) return
            insertedMissingPreAppTags = true
            if (!sawUsesSdk) {
                sawUsesSdk = true
                val sdkAttrs = mutableListOf(
                    MutableAttr(androidNsUriIdx, attrMinSdkIdx, -1, ATTR_TYPE_INT_DEC, patch.minSdk),
                    MutableAttr(androidNsUriIdx, attrTargetSdkIdx, -1, ATTR_TYPE_INT_DEC, patch.targetSdk)
                )
                patchedBody.write(sortAndBuildStartTag(1, -1, -1, tagUsesSdkIdx, sdkAttrs))
                patchedBody.write(buildEndTag(1, -1, -1, tagUsesSdkIdx))
            }
            for (perm in desiredPerms) {
                if (perm !in keptPermissions) {
                    val vIdx = permValIndices[perm] ?: continue
                    val pAttrs = mutableListOf(
                        MutableAttr(androidNsUriIdx, attrNameIdx, vIdx, ATTR_TYPE_STRING, vIdx)
                    )
                    patchedBody.write(sortAndBuildStartTag(1, -1, -1, tagUsesPermissionIdx, pAttrs))
                    patchedBody.write(buildEndTag(1, -1, -1, tagUsesPermissionIdx))
                    keptPermissions.add(perm)
                }
            }
        }

        for (chunk in rawBodyChunks) {
            val cBuf = ByteBuffer.wrap(chunk).order(ByteOrder.LITTLE_ENDIAN)
            val cType = cBuf.getInt(0)

            if (skippingPermDepth > 0) {
                if (cType == CHUNK_START_TAG) skippingPermDepth++
                else if (cType == CHUNK_END_TAG) skippingPermDepth--
                continue
            }

            if (cType != CHUNK_START_TAG) {
                patchedBody.write(chunk)
                continue
            }

            val lineNumber = cBuf.getInt(8)
            val comment = cBuf.getInt(12)
            val tagNs = cBuf.getInt(16)
            val tagNameIdx = cBuf.getInt(20)
            val tagName = strings.getOrNull(tagNameIdx) ?: ""

            val attrStart = cBuf.getShort(24).toInt() and 0xFFFF
            val attrSize = (cBuf.getShort(26).toInt() and 0xFFFF).let { if (it > 0) it else 20 }
            val attrCount = cBuf.getShort(28).toInt() and 0xFFFF
            val idIndex1 = cBuf.getShort(30).toInt() and 0xFFFF
            val classIndex1 = cBuf.getShort(32).toInt() and 0xFFFF
            val styleIndex1 = cBuf.getShort(34).toInt() and 0xFFFF

            val attrs = ArrayList<MutableAttr>(attrCount)
            var aOff = 16 + attrStart
            for (i in 0 until attrCount) {
                if (aOff + 20 > chunk.size) break
                attrs.add(
                    MutableAttr(
                        ns = cBuf.getInt(aOff),
                        nameIdx = cBuf.getInt(aOff + 4),
                        rawValue = cBuf.getInt(aOff + 8),
                        valType = chunk[aOff + 15].toInt() and 0xFF,
                        valData = cBuf.getInt(aOff + 16),
                        isId = (i + 1) == idIndex1,
                        isClass = (i + 1) == classIndex1,
                        isStyle = (i + 1) == styleIndex1
                    )
                )
                aOff += attrSize
            }

            when (tagName) {
                "manifest" -> {
                    fun upsertInt(resId: Int, nameIdx: Int, value: Int) {
                        val target = attrs.firstOrNull { resIdOfAttr(it) == resId || attrNameOf(it) == strings[nameIdx] }
                        if (target != null) {
                            target.rawValue = -1
                            target.valType = ATTR_TYPE_INT_DEC
                            target.valData = value
                        } else {
                            attrs.add(MutableAttr(androidNsUriIdx, nameIdx, -1, ATTR_TYPE_INT_DEC, value))
                        }
                    }

                    fun upsertStr(ns: Int, resId: Int, nameIdx: Int, strIdx: Int) {
                        val target = attrs.firstOrNull {
                            (resId != 0 && resIdOfAttr(it) == resId) || attrNameOf(it) == strings[nameIdx]
                        }
                        if (target != null) {
                            target.rawValue = strIdx
                            target.valType = ATTR_TYPE_STRING
                            target.valData = strIdx
                        } else {
                            attrs.add(MutableAttr(ns, nameIdx, strIdx, ATTR_TYPE_STRING, strIdx))
                        }
                    }

                    upsertInt(RES_ID_VERSION_CODE, attrVersionCodeIdx, patch.versionCode)
                    upsertStr(androidNsUriIdx, RES_ID_VERSION_NAME, attrVersionNameIdx, verNameValIdx)
                    upsertStr(-1, 0, attrPackageIdx, pkgValIdx)
                    patchedBody.write(sortAndBuildStartTag(lineNumber, comment, tagNs, tagNameIdx, attrs))
                }

                "uses-sdk" -> {
                    sawUsesSdk = true
                    fun upsertSdk(resId: Int, nameIdx: Int, value: Int) {
                        val target = attrs.firstOrNull { resIdOfAttr(it) == resId || attrNameOf(it) == strings[nameIdx] }
                        if (target != null) {
                            target.rawValue = -1
                            target.valType = ATTR_TYPE_INT_DEC
                            target.valData = value
                        } else {
                            attrs.add(MutableAttr(androidNsUriIdx, nameIdx, -1, ATTR_TYPE_INT_DEC, value))
                        }
                    }
                    upsertSdk(RES_ID_MIN_SDK, attrMinSdkIdx, patch.minSdk)
                    upsertSdk(RES_ID_TARGET_SDK, attrTargetSdkIdx, patch.targetSdk)
                    patchedBody.write(sortAndBuildStartTag(lineNumber, comment, tagNs, tagNameIdx, attrs))
                }

                "uses-permission" -> {
                    val nameAttr = attrs.firstOrNull { resIdOfAttr(it) == RES_ID_NAME || attrNameOf(it) == "name" }
                    val permStr = when {
                        nameAttr == null -> null
                        nameAttr.valType == ATTR_TYPE_STRING -> strings.getOrNull(nameAttr.valData)
                        nameAttr.rawValue >= 0 -> strings.getOrNull(nameAttr.rawValue)
                        else -> null
                    }
                    if (permStr != null && permStr !in desiredPerms) {
                        // Drop unchecked permission tag and its matching END_TAG
                        skippingPermDepth = 1
                    } else {
                        if (permStr != null) keptPermissions.add(permStr)
                        patchedBody.write(chunk)
                    }
                }

                "application" -> {
                    insertMissingPreAppTags()
                    val labelAttr = attrs.firstOrNull { resIdOfAttr(it) == RES_ID_LABEL || attrNameOf(it) == "label" }
                    if (labelAttr != null) {
                        labelAttr.rawValue = appNameValIdx
                        labelAttr.valType = ATTR_TYPE_STRING
                        labelAttr.valData = appNameValIdx
                    } else {
                        attrs.add(MutableAttr(androidNsUriIdx, attrLabelIdx, appNameValIdx, ATTR_TYPE_STRING, appNameValIdx))
                    }
                    patchedBody.write(sortAndBuildStartTag(lineNumber, comment, tagNs, tagNameIdx, attrs))
                }

                else -> patchedBody.write(chunk)
            }
        }

        // Fallback in case <application> wasn't encountered normally
        if (!insertedMissingPreAppTags) {
            insertMissingPreAppTags()
        }

        val isUtf8Out = (poolFlags and 0x00000100) != 0 || poolStyleCount == 0
        val newStringPoolChunk = buildStringPoolChunk(
            strings = strings,
            isUtf8 = isUtf8Out,
            styleCount = poolStyleCount,
            styleOffsetsBytes = poolStyleOffsets,
            stylesDataBytes = poolStylesPayload
        )
        val newResIdChunk = if (resIds.isNotEmpty()) buildResourceIdChunk(resIds) else ByteArray(0)
        val bodyBytes = patchedBody.toByteArray()

        val totalSize = 8 + newStringPoolChunk.size + newResIdChunk.size + bodyBytes.size
        val out = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)
        out.putInt(CHUNK_AXML_FILE)
        out.putInt(totalSize)
        out.put(newStringPoolChunk)
        out.put(newResIdChunk)
        out.put(bodyBytes)
        out.array()
    }

    private data class ParsedStringPool(
        val strings: List<String>,
        val styleCount: Int,
        val flags: Int,
        val styleOffsetsBytes: ByteArray,
        val stylesDataBytes: ByteArray
    )

    private fun parseStringPoolDetailed(bytes: ByteArray, chunkOffset: Int, chunkSize: Int): ParsedStringPool {
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val stringCount = buf.getInt(chunkOffset + 8)
        val styleCount = buf.getInt(chunkOffset + 12)
        val flags = buf.getInt(chunkOffset + 16)
        val isUtf8 = (flags and 0x00000100) != 0
        val stringsStart = buf.getInt(chunkOffset + 20)
        val stylesStart = buf.getInt(chunkOffset + 24)
        val base = chunkOffset + stringsStart
        val result = ArrayList<String>(stringCount)

        for (i in 0 until stringCount) {
            val offsetPos = chunkOffset + 28 + i * 4
            if (offsetPos + 4 > chunkOffset + chunkSize) break
            val strOffset = base + buf.getInt(offsetPos)
            if (strOffset < base || strOffset >= chunkOffset + chunkSize) {
                result.add("")
                continue
            }
            if (isUtf8) {
                var p = strOffset
                if (p < bytes.size && (bytes[p].toInt() and 0x80) != 0) p += 2 else p += 1
                val byteLen = if (p < bytes.size && (bytes[p].toInt() and 0x80) != 0) {
                    val v = ((bytes[p].toInt() and 0x7F) shl 8) or (bytes[p + 1].toInt() and 0xFF)
                    p += 2
                    v
                } else if (p < bytes.size) {
                    val v = bytes[p].toInt() and 0x7F
                    p += 1
                    v
                } else 0
                val safeLen = byteLen.coerceIn(0, (bytes.size - p).coerceAtLeast(0))
                result.add(String(bytes, p, safeLen, StandardCharsets.UTF_8))
            } else {
                var p = strOffset
                if (p + 2 > bytes.size) {
                    result.add("")
                    continue
                }
                val first = (bytes[p].toInt() and 0xFF) or ((bytes[p + 1].toInt() and 0xFF) shl 8)
                val charLen = if ((first and 0x8000) != 0 && p + 4 <= bytes.size) {
                    val second = (bytes[p + 2].toInt() and 0xFF) or ((bytes[p + 3].toInt() and 0xFF) shl 8)
                    p += 4
                    ((first and 0x7FFF) shl 16) or second
                } else {
                    p += 2
                    first
                }
                val byteLen = (charLen * 2).coerceIn(0, (bytes.size - p).coerceAtLeast(0))
                result.add(String(bytes, p, byteLen, StandardCharsets.UTF_16LE))
            }
        }

        val styleOffsetsStart = chunkOffset + 28 + stringCount * 4
        val styleOffsetsEnd = (styleOffsetsStart + styleCount * 4).coerceAtMost(chunkOffset + chunkSize)
        val styleOffsetsBytes = if (styleCount > 0 && styleOffsetsEnd > styleOffsetsStart) {
            bytes.copyOfRange(styleOffsetsStart, styleOffsetsEnd)
        } else ByteArray(0)

        val stylesDataStart = chunkOffset + stylesStart
        val stylesDataBytes = if (styleCount > 0 && stylesStart > 0 && stylesDataStart < chunkOffset + chunkSize) {
            bytes.copyOfRange(stylesDataStart, chunkOffset + chunkSize)
        } else ByteArray(0)

        return ParsedStringPool(result, styleCount, flags, styleOffsetsBytes, stylesDataBytes)
    }

    private fun buildStringPoolChunk(
        strings: List<String>,
        isUtf8: Boolean,
        styleCount: Int,
        styleOffsetsBytes: ByteArray,
        stylesDataBytes: ByteArray
    ): ByteArray {
        val stringData = ByteArrayOutputStream()
        val offsets = IntArray(strings.size)
        for ((i, s) in strings.withIndex()) {
            offsets[i] = stringData.size()
            if (isUtf8) {
                val utf8 = s.toByteArray(StandardCharsets.UTF_8)
                writeUtf8Len(stringData, s.length)
                writeUtf8Len(stringData, utf8.size)
                stringData.write(utf8)
                stringData.write(0)
            } else {
                val utf16 = s.toByteArray(StandardCharsets.UTF_16LE)
                writeUtf16Len(stringData, s.length)
                stringData.write(utf16)
                stringData.write(0)
                stringData.write(0)
            }
        }
        while (stringData.size() % 4 != 0) {
            stringData.write(0)
        }
        val headerSize = 28
        val offsetsSize = strings.size * 4
        val stringsStart = headerSize + offsetsSize + styleOffsetsBytes.size
        val stringDataBytes = stringData.toByteArray()
        val stylesStart = if (styleCount > 0 && stylesDataBytes.isNotEmpty()) stringsStart + stringDataBytes.size else 0
        val totalSize = stringsStart + stringDataBytes.size + stylesDataBytes.size

        val buf = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(CHUNK_STRING_POOL)
        buf.putInt(totalSize)
        buf.putInt(strings.size)
        buf.putInt(styleCount)
        buf.putInt(if (isUtf8) 0x00000100 else 0)
        buf.putInt(stringsStart)
        buf.putInt(stylesStart)
        for (off in offsets) buf.putInt(off)
        if (styleOffsetsBytes.isNotEmpty()) buf.put(styleOffsetsBytes)
        buf.put(stringDataBytes)
        if (stylesDataBytes.isNotEmpty()) buf.put(stylesDataBytes)
        return buf.array()
    }

    private fun writeUtf8Len(out: ByteArrayOutputStream, len: Int) {
        if (len > 0x7F) {
            out.write(((len ushr 8) and 0x7F) or 0x80)
            out.write(len and 0xFF)
        } else {
            out.write(len and 0x7F)
        }
    }

    private fun writeUtf16Len(out: ByteArrayOutputStream, len: Int) {
        if (len > 0x7FFF) {
            val high = ((len ushr 16) and 0x7FFF) or 0x8000
            val low = len and 0xFFFF
            out.write(high and 0xFF)
            out.write((high ushr 8) and 0xFF)
            out.write(low and 0xFF)
            out.write((low ushr 8) and 0xFF)
        } else {
            out.write(len and 0xFF)
            out.write((len ushr 8) and 0xFF)
        }
    }

    private fun buildResourceIdChunk(resIds: List<Int>): ByteArray {
        val size = 8 + resIds.size * 4
        val buf = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(CHUNK_RESOURCE_IDS)
        buf.putInt(size)
        for (id in resIds) buf.putInt(id)
        return buf.array()
    }

    private fun inspectManifestStructure(bytes: ByteArray): Pair<Boolean, Boolean> {
        if (bytes.size < 8) return false to true
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if (buf.getInt(0) != CHUNK_AXML_FILE) return false to true

        val strings = mutableListOf<String>()
        var labelIsRef = false
        var off = 8
        while (off + 8 <= bytes.size) {
            val cType = buf.getInt(off)
            val cSize = buf.getInt(off + 4)
            if (cSize < 8 || off + cSize > bytes.size) break
            when (cType) {
                CHUNK_STRING_POOL -> strings.addAll(parseStringPoolDetailed(bytes, off, cSize).strings)
                CHUNK_START_TAG -> {
                    val tagName = strings.getOrNull(buf.getInt(off + 20)) ?: ""
                    if (tagName == "application") {
                        val attrStart = buf.getShort(off + 24).toInt() and 0xFFFF
                        val attrSize = (buf.getShort(off + 26).toInt() and 0xFFFF).let { if (it > 0) it else 20 }
                        val attrCount = buf.getShort(off + 28).toInt() and 0xFFFF
                        var aOff = off + 16 + attrStart
                        for (i in 0 until attrCount) {
                            if (aOff + 20 > off + cSize) break
                            val attrName = strings.getOrNull(buf.getInt(aOff + 4)) ?: ""
                            val valType = bytes[aOff + 15].toInt() and 0xFF
                            if (attrName == "label" && valType == 0x01) {
                                labelIsRef = true
                            }
                            aOff += attrSize
                        }
                    }
                }
            }
            off += cSize
        }
        return labelIsRef to false
    }

    private fun isSignatureEntry(name: String): Boolean {
        val upper = name.uppercase()
        return upper.startsWith("META-INF/") && (
            upper == "META-INF/MANIFEST.MF" ||
                upper.endsWith(".SF") ||
                upper.endsWith(".RSA") ||
                upper.endsWith(".DSA") ||
                upper.endsWith(".EC")
            )
    }

    private fun isLauncherIconRasterEntry(name: String): Boolean {
        val lower = name.lowercase()
        if (!lower.startsWith("res/")) return false
        val isImg = lower.endsWith(".png") || lower.endsWith(".webp")
        if (!isImg) return false
        val file = lower.substringAfterLast('/')
        return file.startsWith("ic_launcher")
    }

    private fun isMatchingIconTarget(name: String): Boolean {
        val lower = name.lowercase()
        if (!lower.startsWith("res/")) return false
        val ext = when {
            lower.endsWith(".png") -> ".png"
            lower.endsWith(".webp") -> ".webp"
            else -> return false
        }
        val file = lower.substringAfterLast('/').removeSuffix(ext)
        return file == "ic_launcher" ||
            file == "ic_launcher_round" ||
            file == "ic_launcher_foreground" ||
            file == "ic_launcher_background" ||
            file == "ic_launcher_monochrome"
    }

    private fun renderMatchingIconBytes(entryName: String, artifacts: AdaptiveIconArtifacts): ByteArray? {
        val lower = entryName.lowercase()
        val isWebp = lower.endsWith(".webp")
        val baseBytes: ByteArray? = when {
            lower.contains("ic_launcher_background") -> artifacts.background432Png
            lower.contains("ic_launcher_foreground") -> artifacts.foreground432Png
            lower.contains("ic_launcher_monochrome") -> artifacts.monochrome432Png
            lower.contains("ic_launcher_round") -> {
                val density = extractDensity(lower)
                artifacts.roundDensityPngs[density] ?: artifacts.roundDensityPngs["xxhdpi"]
            }
            lower.contains("ic_launcher") -> {
                val density = extractDensity(lower)
                artifacts.legacyDensityPngs[density] ?: artifacts.legacyDensityPngs["xxhdpi"]
            }
            else -> null
        }
        if (baseBytes == null) return null
        if (!isWebp) return baseBytes

        val bmp = BitmapFactory.decodeByteArray(baseBytes, 0, baseBytes.size) ?: return baseBytes
        return try {
            ByteArrayOutputStream().use { out ->
                @Suppress("DEPRECATION")
                val fmt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Bitmap.CompressFormat.WEBP_LOSSLESS
                } else {
                    Bitmap.CompressFormat.WEBP
                }
                bmp.compress(fmt, 100, out)
                out.toByteArray()
            }
        } finally {
            bmp.recycle()
        }
    }

    private fun extractDensity(path: String): String = when {
        path.contains("xxxhdpi") -> "xxxhdpi"
        path.contains("xxhdpi") -> "xxhdpi"
        path.contains("xhdpi") -> "xhdpi"
        path.contains("hdpi") -> "hdpi"
        path.contains("mdpi") -> "mdpi"
        else -> "xxhdpi"
    }

    private fun patchZenixConfigJson(bytes: ByteArray, patch: ApkEditPatch): ByteArray {
        return runCatching {
            val json = JSONObject(String(bytes, StandardCharsets.UTF_8))
            json.put("applicationName", patch.appName)
            json.put("packageName", patch.packageName)
            json.put("versionName", patch.versionName)
            json.put("versionCode", patch.versionCode)
            json.toString(2).toByteArray(StandardCharsets.UTF_8)
        }.getOrDefault(bytes)
    }

    fun sanitizePackageName(raw: String): String {
        val segments = raw.lowercase()
            .split('.')
            .map { seg ->
                val clean = seg.replace(Regex("[^a-z0-9_]"), "")
                when {
                    clean.isEmpty() -> ""
                    clean.first().isDigit() || clean.first() == '_' -> "app$clean"
                    else -> clean
                }
            }
            .filter { it.isNotEmpty() }
        return when {
            segments.isEmpty() -> "com.zenix.editedapp"
            segments.size == 1 -> "com.zenix.${segments.first()}"
            else -> segments.joinToString(".")
        }
    }
}
