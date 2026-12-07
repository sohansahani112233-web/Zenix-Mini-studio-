package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.example.iconstudio.AdaptiveIconArtifacts
import com.example.iconstudio.IconSourceMode
import com.example.iconstudio.IconStudioConfig
import com.example.iconstudio.IconStudioEngine
import com.example.model.ExportFormat
import com.example.model.ProjectEntity
import com.example.model.ScreenRotation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class BuildArtifactsResult(
    val apkFile: File?,
    val aabFile: File?,
    val signingSha256: String,
    val logs: List<String>
)

data class BuildValidationIssue(
    val message: String,
    val isBlocking: Boolean
)

class PackageBuilderEngine(
    private val context: Context,
    private val signingKeyManager: SigningKeyManager
) {
    private val buildsRoot = File(context.filesDir, "builds").apply { mkdirs() }

    fun validateProjectForBuild(
        project: ProjectEntity,
        wwwDir: File,
        customIconFile: File? = null
    ): List<BuildValidationIssue> {
        val issues = mutableListOf<BuildValidationIssue>()
        if (project.name.isBlank()) {
            issues.add(BuildValidationIssue("App name cannot be empty.", true))
        }
        val pkgRegex = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$")
        if (!pkgRegex.matches(project.packageName.trim())) {
            issues.add(
                BuildValidationIssue(
                    "Invalid package ID '${project.packageName}'. Use reverse-domain format like com.zenix.myapp",
                    true
                )
            )
        }
        if (project.versionCode < 1) {
            issues.add(BuildValidationIssue("Version code must be 1 or higher.", true))
        }
        if (project.versionName.isBlank()) {
            issues.add(BuildValidationIssue("Version name cannot be empty.", true))
        }
        if (project.sourceUrl.isBlank()) {
            val homeFile = File(wwwDir, project.homepage.ifBlank { "index.html" })
            if (!homeFile.exists()) {
                issues.add(
                    BuildValidationIssue(
                        "Homepage '${project.homepage}' not found in www/ (fallback HTML will be injected).",
                        false
                    )
                )
            }
        }
        val iconConfig = IconStudioConfig.fromJsonOrDefault(project.iconConfigJson, project.iconColorHex)
        if (iconConfig.sourceMode == IconSourceMode.GALLERY && (customIconFile == null || !customIconFile.exists())) {
            issues.add(
                BuildValidationIssue(
                    "Custom gallery icon file missing; Zenix vector icon will be used unless re-imported in Icon Studio.",
                    false
                )
            )
        }
        return issues
    }

    suspend fun buildPackage(
        buildId: String,
        project: ProjectEntity,
        wwwDir: File,
        exportFormat: ExportFormat,
        customIconFile: File? = null,
        onProgress: suspend (String, Float) -> Unit
    ): BuildArtifactsResult = withContext(Dispatchers.IO) {
        val logs = mutableListOf<String>()
        val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)
        suspend fun logStep(msg: String, progress: Float) {
            logs.add("[${timeFmt.format(Date())}] $msg")
            onProgress(msg, progress)
        }

        val blocking = validateProjectForBuild(project, wwwDir).filter { it.isBlocking }
        if (blocking.isNotEmpty()) {
            error(blocking.joinToString(" ") { it.message })
        }

        val outDir = File(buildsRoot, buildId).apply { mkdirs() }
        val safeSlug = project.name.lowercase()
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .ifEmpty { "zenix_app" }

        logStep("Validating manifest & Web2APK config for ${project.packageName}...", 0.14f)

        val rotation = runCatching { ScreenRotation.valueOf(project.screenRotation) }
            .getOrDefault(ScreenRotation.AUTO_ROTATE)

        val validPackageName = sanitizeAndroidPackageName(project.packageName)
        val validAppName = project.name.trim().ifEmpty { "Zenix App" }
        val validVersionName = project.versionName.trim().ifEmpty { "1.0.0" }
        val validVersionCode = project.versionCode.coerceAtLeast(1)

        val permissions = project.permissionsCsv
            .split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .ifEmpty {
                listOf(
                    "android.permission.INTERNET",
                    "android.permission.ACCESS_NETWORK_STATE"
                )
            }

        logStep("Encoding binary AndroidManifest.xml (${permissions.size} permissions)...", 0.25f)

        val runtimeDexBytes = context.assets.open("zenix_runtime.bin").use { it.readBytes() }
        val resourcesArscBytes = context.assets.open("zenix_resources.arsc").use { it.readBytes() }
        val adaptiveLauncherXml = context.assets.open("zenix_ic_launcher.xml").use { it.readBytes() }
        val adaptiveRoundXml = context.assets.open("zenix_ic_launcher_round.xml").use { it.readBytes() }

        val manifestBytes = BinaryXmlCodec.encodeManifest(
            BinaryXmlCodec.ManifestInfo(
                packageName = validPackageName,
                appName = validAppName,
                versionName = validVersionName,
                versionCode = validVersionCode,
                minSdk = 24,
                targetSdk = 34,
                screenOrientation = rotation.manifestValue,
                permissions = permissions,
                activityClassName = "com.zenix.runtime.WebAppActivity",
                includeIconRef = true
            )
        )

        val configJson = JSONObject().apply {
            put("brand", "Zenix Web2APK")
            put("developerTag", "AJIT // ZENIX")
            put("applicationName", validAppName)
            put("packageName", validPackageName)
            put("versionName", validVersionName)
            put("versionCode", validVersionCode)
            put("homepage", project.homepage)
            put("sourceUrl", project.sourceUrl)
            put("offlineSnapshot", project.offlineSnapshot)
            put("titleBarColor", project.titleBarColorHex)
            put("screenRotation", rotation.label)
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
        }.toString(2).toByteArray(StandardCharsets.UTF_8)

        val iconArtifacts = resolveAdaptiveIconArtifacts(project, customIconFile)
        val totalIconKb = (iconArtifacts.foreground432Png.size +
            iconArtifacts.background432Png.size +
            iconArtifacts.monochrome432Png.size +
            iconArtifacts.legacyDensityPngs.values.sumOf { it.size }) / 1024
        logStep("Generated adaptive + monochrome + 5-density launcher icons ($totalIconKb KB)...", 0.34f)

        val wwwEntries = linkedMapOf<String, ByteArray>()
        if (wwwDir.exists()) {
            wwwDir.walkTopDown()
                .filter { it.isFile }
                .sortedBy { it.relativeTo(wwwDir).path }
                .forEach { file ->
                    val rel = file.relativeTo(wwwDir).path.replace('\\', '/')
                    wwwEntries[rel] = file.readBytes()
                }
        }
        if (wwwEntries.isEmpty() && project.sourceUrl.isBlank()) {
            wwwEntries["index.html"] = defaultPlaceholderHtml(validAppName).toByteArray(StandardCharsets.UTF_8)
        }
        logStep("Collected ${wwwEntries.size} web asset(s) into assets/www/...", 0.42f)

        val keyPair = signingKeyManager.getKeyPair()
        val certBundle = ApkSignerV1V2.generateSelfSignedCertificate(keyPair)
        val certSha256 = SigningKeyManager.computeSha256ColonHex(certBundle.certDer)

        var apkFile: File? = null
        var aabFile: File? = null

        if (exportFormat == ExportFormat.APK_ONLY || exportFormat == ExportFormat.APK_AND_AAB) {
            logStep("Aligning resources & signing .APK with v1 JAR + APK Signature Scheme v2...", 0.58f)

            val storedAligned = linkedMapOf(
                "resources.arsc" to resourcesArscBytes
            )

            val deflatedEntries = linkedMapOf<String, ByteArray>()
            deflatedEntries["AndroidManifest.xml"] = manifestBytes
            deflatedEntries["classes.dex"] = runtimeDexBytes
            deflatedEntries["assets/zenix_config.json"] = configJson
            wwwEntries.forEach { (rel, bytes) ->
                deflatedEntries["assets/www/$rel"] = bytes
            }
            putIconEntries(
                target = deflatedEntries,
                prefix = "res/",
                artifacts = iconArtifacts,
                adaptiveLauncherXml = adaptiveLauncherXml,
                adaptiveRoundXml = adaptiveRoundXml
            )

            val allForV1 = linkedMapOf<String, ByteArray>().apply {
                putAll(storedAligned)
                putAll(deflatedEntries)
            }
            val (manifestMf, zenixSf) = ApkSignerV1V2.buildV1ManifestAndSf(allForV1)
            val zenixRsa = ApkSignerV1V2.generatePkcs7SignedData(zenixSf, certBundle, keyPair.private)

            val signedApkBytes = ApkSignerV1V2.buildSignedApk(
                entries = deflatedEntries,
                storedAlignedEntries = storedAligned,
                manifestMf = manifestMf,
                zenixSf = zenixSf,
                zenixRsa = zenixRsa,
                certBundle = certBundle,
                keyPair = keyPair
            )

            val targetApk = File(outDir, "${safeSlug}_v${validVersionName}.apk")
            targetApk.writeBytes(signedApkBytes)
            apkFile = targetApk
            logStep("Built signed APK (${targetApk.length() / 1024} KB): ${targetApk.name}", 0.72f)
        }

        if (exportFormat == ExportFormat.AAB_ONLY || exportFormat == ExportFormat.APK_AND_AAB) {
            logStep("Packaging & signing Android App Bundle (.AAB)...", 0.85f)

            val bundleConfig = JSONObject().apply {
                put("bundletoolVersion", "1.17.2")
                put("producer", "Zenix Web2APK Studio")
                put("developerTag", "AJIT // ZENIX")
                put("packageName", validPackageName)
                put("versionCode", validVersionCode)
                put("versionName", validVersionName)
                put("abiSplits", false)
                put("densitySplits", true)
                put("languageSplits", true)
            }.toString(2).toByteArray(StandardCharsets.UTF_8)

            val entries = linkedMapOf<String, ByteArray>()
            entries["BundleConfig.json"] = bundleConfig
            entries["base/manifest/AndroidManifest.xml"] = manifestBytes
            entries["base/dex/classes.dex"] = runtimeDexBytes
            entries["base/resources.arsc"] = resourcesArscBytes
            entries["base/assets/zenix_config.json"] = configJson
            wwwEntries.forEach { (rel, bytes) ->
                entries["base/assets/www/$rel"] = bytes
            }
            putIconEntries(
                target = entries,
                prefix = "base/res/",
                artifacts = iconArtifacts,
                adaptiveLauncherXml = adaptiveLauncherXml,
                adaptiveRoundXml = adaptiveRoundXml
            )

            val (manifestMf, zenixSf) = ApkSignerV1V2.buildV1ManifestAndSf(entries)
            val zenixRsa = ApkSignerV1V2.generatePkcs7SignedData(zenixSf, certBundle, keyPair.private)

            val targetAab = File(outDir, "${safeSlug}_v${validVersionName}.aab")
            ZipOutputStream(FileOutputStream(targetAab)).use { zos ->
                for ((name, bytes) in entries) {
                    zos.putNextEntry(ZipEntry(name))
                    zos.write(bytes)
                    zos.closeEntry()
                }
                zos.putNextEntry(ZipEntry("META-INF/MANIFEST.MF"))
                zos.write(manifestMf)
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("META-INF/ZENIX.SF"))
                zos.write(zenixSf)
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("META-INF/ZENIX.RSA"))
                zos.write(zenixRsa)
                zos.closeEntry()
            }
            aabFile = targetAab
            logStep("Built signed AAB (${targetAab.length() / 1024} KB): ${targetAab.name}", 0.96f)
        }

        logStep("Build complete! SHA-256: ${certSha256.take(23)}...", 1.0f)
        BuildArtifactsResult(
            apkFile = apkFile,
            aabFile = aabFile,
            signingSha256 = certSha256,
            logs = logs
        )
    }

    private fun putIconEntries(
        target: MutableMap<String, ByteArray>,
        prefix: String,
        artifacts: AdaptiveIconArtifacts,
        adaptiveLauncherXml: ByteArray,
        adaptiveRoundXml: ByteArray
    ) {
        target["${prefix}drawable-nodpi-v4/ic_launcher_background.png"] = artifacts.background432Png
        target["${prefix}drawable-nodpi-v4/ic_launcher_foreground.png"] = artifacts.foreground432Png
        target["${prefix}drawable-nodpi-v4/ic_launcher_monochrome.png"] = artifacts.monochrome432Png
        target["${prefix}mipmap-anydpi-v26/ic_launcher.xml"] = adaptiveLauncherXml
        target["${prefix}mipmap-anydpi-v26/ic_launcher_round.xml"] = adaptiveRoundXml
        artifacts.legacyDensityPngs.forEach { (density, bytes) ->
            target["${prefix}mipmap-$density-v4/ic_launcher.png"] = bytes
        }
        artifacts.roundDensityPngs.forEach { (density, bytes) ->
            target["${prefix}mipmap-$density-v4/ic_launcher_round.png"] = bytes
        }
    }

    private fun resolveAdaptiveIconArtifacts(
        project: ProjectEntity,
        customIconFile: File?
    ): AdaptiveIconArtifacts {
        var config = IconStudioConfig.fromJsonOrDefault(
            jsonStr = project.iconConfigJson,
            fallbackColorHex = project.iconColorHex
        )
        var galleryBitmap: Bitmap? = null
        if (customIconFile != null && customIconFile.exists() && customIconFile.isFile) {
            galleryBitmap = IconStudioEngine.decodeSampledBitmap(customIconFile, maxDim = 512)
            if (galleryBitmap != null && project.iconConfigJson.isBlank()) {
                config = config.copy(sourceMode = IconSourceMode.GALLERY)
            }
        }
        return try {
            IconStudioEngine.renderAdaptiveLayers(config = config, galleryBitmap = galleryBitmap)
        } finally {
            galleryBitmap?.recycle()
        }
    }

    private fun sanitizeAndroidPackageName(raw: String): String {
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
            segments.isEmpty() -> "com.zenix.webapp"
            segments.size == 1 -> "com.zenix.${segments.first()}"
            else -> segments.joinToString(".")
        }
    }

    private fun defaultPlaceholderHtml(appName: String): String = """
        <!DOCTYPE html>
        <html lang="en">
        <head>
          <meta charset="UTF-8" />
          <meta name="viewport" content="width=device-width, initial-scale=1.0" />
          <title>$appName</title>
        </head>
        <body>
          <h1>$appName</h1>
          <p>Built with Zenix Web2APK • AJIT // ZENIX</p>
        </body>
        </html>
    """.trimIndent()
}
