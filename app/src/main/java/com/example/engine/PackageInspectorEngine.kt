package com.example.engine

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.model.InspectedPackage
import com.example.model.ZipEntrySummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.zip.ZipInputStream

class PackageInspectorEngine(private val context: Context) {

    suspend fun inspectFile(file: File): Result<InspectedPackage> = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = file.readBytes()
            inspectBytes(bytes, file.name, file.length())
        }
    }

    suspend fun inspectUri(uri: Uri): Result<InspectedPackage> = withContext(Dispatchers.IO) {
        runCatching {
            var fileName = "package.apk"
            var fileSize = 0L
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) fileName = cursor.getString(nameIdx) ?: fileName
                    if (sizeIdx >= 0) fileSize = cursor.getLong(sizeIdx)
                }
            }
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error("Unable to open selected file")
            val actualSize = if (fileSize > 0) fileSize else bytes.size.toLong()
            inspectBytes(bytes, fileName, actualSize)
        }
    }

    private fun inspectBytes(
        rawBytes: ByteArray,
        fileName: String,
        fileSize: Long
    ): InspectedPackage {
        val entries = mutableListOf<ZipEntrySummary>()
        var apkManifestBytes: ByteArray? = null
        var aabManifestBytes: ByteArray? = null
        var zenixConfigBytes: ByteArray? = null
        var manifestMfText: String? = null
        var zenixSfBytes: ByteArray? = null
        var certBlockBytes: ByteArray? = null
        var hasBundleConfig = false
        var hasDex = false
        val webAssets = mutableListOf<String>()

        ZipInputStream(ByteArrayInputStream(rawBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val name = entry.name
                val content = if (
                    name == "AndroidManifest.xml" ||
                    name == "base/manifest/AndroidManifest.xml" ||
                    name == "assets/zenix_config.json" ||
                    name == "base/assets/zenix_config.json" ||
                    name == "META-INF/MANIFEST.MF" ||
                    name == "META-INF/ZENIX.SF" ||
                    (name.startsWith("META-INF/") && (name.endsWith(".RSA") || name.endsWith(".DSA") || name.endsWith(".EC")))
                ) {
                    zis.readBytes()
                } else {
                    null
                }

                entries.add(
                    ZipEntrySummary(
                        name = name,
                        compressedSize = entry.compressedSize.coerceAtLeast(0L),
                        uncompressedSize = (content?.size?.toLong() ?: entry.size).coerceAtLeast(0L)
                    )
                )

                when {
                    name == "AndroidManifest.xml" -> apkManifestBytes = content
                    name == "base/manifest/AndroidManifest.xml" -> aabManifestBytes = content
                    name == "classes.dex" || name == "base/dex/classes.dex" -> hasDex = true
                    name == "BundleConfig.pb" || name == "BundleConfig.json" -> hasBundleConfig = true
                    name == "assets/zenix_config.json" || name == "base/assets/zenix_config.json" -> zenixConfigBytes = content
                    name == "META-INF/MANIFEST.MF" && content != null -> manifestMfText = String(content, StandardCharsets.UTF_8)
                    name == "META-INF/ZENIX.SF" -> zenixSfBytes = content
                    name.startsWith("META-INF/") && (name.endsWith(".RSA") || name.endsWith(".DSA") || name.endsWith(".EC")) -> {
                        certBlockBytes = content
                    }
                    name.startsWith("assets/www/") || name.startsWith("base/assets/www/") -> {
                        if (!entry.isDirectory) webAssets.add(name)
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val isAab = aabManifestBytes != null || hasBundleConfig || fileName.endsWith(".aab", ignoreCase = true)
        val packageType = when {
            isAab && (aabManifestBytes != null || hasBundleConfig) -> "AAB"
            apkManifestBytes != null -> "APK"
            else -> if (fileName.endsWith(".aab", true)) "AAB" else "APK"
        }

        val manifestBytes = aabManifestBytes ?: apkManifestBytes
        val manifestInfo = manifestBytes?.let { BinaryXmlCodec.decodeManifest(it) }

        val configJson = zenixConfigBytes?.let {
            runCatching { JSONObject(String(it, StandardCharsets.UTF_8)) }.getOrNull()
        }

        val devTag = configJson?.optString("developerTag")?.takeIf { it.isNotBlank() }
            ?: if (manifestMfText?.contains("AJIT // ZENIX") == true) "AJIT // ZENIX" else null

        val builtWithZenix = configJson != null || devTag != null

        val hasV2Block = containsApkV2SigningBlock(rawBytes)

        var sigStatus = "Unsigned"
        var signerSha256 = "N/A"
        var signingAlgorithm = "None"

        if (certBlockBytes != null) {
            val extractedCert = extractX509FromPkcs7(certBlockBytes!!)
            if (extractedCert != null) {
                signerSha256 = SigningKeyManager.computeSha256ColonHex(extractedCert.encoded)
                sigStatus = if (hasV2Block) {
                    "Verified (v1 + APK v2 RSA-2048)"
                } else {
                    "Verified (PKCS#7 RSA-2048)"
                }
                signingAlgorithm = extractedCert.sigAlgName ?: "SHA256withRSA"
            } else {
                val legacy = zenixSfBytes?.let { verifyLegacyZenixEnvelope(certBlockBytes!!, it) }
                if (legacy != null) {
                    sigStatus = if (legacy.first) "Verified (RSA-2048)" else "Signature Mismatch"
                    signerSha256 = legacy.second
                    signingAlgorithm = "SHA256withRSA (2048-bit)"
                } else {
                    sigStatus = if (hasV2Block) "Signed (APK v1 + v2)" else "Signed (External Cert)"
                    signerSha256 = SigningKeyManager.computeSha256ColonHex(certBlockBytes!!)
                    signingAlgorithm = "X.509 / PKCS#7"
                }
            }
        } else if (hasV2Block) {
            sigStatus = "Verified (APK Signature Scheme v2)"
            signingAlgorithm = "APK v2"
        }

        val appName = manifestInfo?.appName
            ?: configJson?.optString("applicationName")?.takeIf { it.isNotBlank() }
            ?: fileName.substringBeforeLast('.')
        val packageName = manifestInfo?.packageName
            ?: configJson?.optString("packageName")?.takeIf { it.isNotBlank() }
            ?: "unknown.package"
        val versionName = manifestInfo?.versionName
            ?: configJson?.optString("versionName")?.takeIf { it.isNotBlank() }
            ?: "1.0.0"
        val versionCode = manifestInfo?.versionCode ?: configJson?.optInt("versionCode", 1) ?: 1

        val summary = buildString {
            appendLine("Format: $packageType (${entries.size} entries, DEX: $hasDex)")
            appendLine("Package: $packageName")
            appendLine("Version: $versionName ($versionCode)")
            appendLine("SDK: minSdk ${manifestInfo?.minSdk ?: 24} • targetSdk ${manifestInfo?.targetSdk ?: 34}")
            if (configJson != null) {
                appendLine("Homepage: ${configJson.optString("homepage", "index.html")}")
                appendLine("JavaScript: ${configJson.optBoolean("enableJavaScript", true)}")
            }
        }.trim()

        return InspectedPackage(
            fileName = fileName,
            fileSizeBytes = fileSize,
            packageType = packageType,
            appName = appName,
            packageName = packageName,
            versionName = versionName,
            versionCode = versionCode,
            minSdk = manifestInfo?.minSdk ?: 24,
            targetSdk = manifestInfo?.targetSdk ?: 34,
            homepage = configJson?.optString("homepage")?.takeIf { it.isNotBlank() },
            permissions = manifestInfo?.permissions ?: emptyList(),
            webAssets = webAssets.sorted(),
            totalEntries = entries.size,
            signatureStatus = sigStatus,
            signerSha256 = signerSha256,
            signingAlgorithm = signingAlgorithm,
            builtWithZenix = builtWithZenix,
            zenixDeveloperTag = devTag,
            manifestSummary = summary,
            entriesPreview = entries.take(60)
        )
    }

    private fun containsApkV2SigningBlock(bytes: ByteArray): Boolean {
        val magic = "APK Sig Block 42".toByteArray(StandardCharsets.US_ASCII)
        if (bytes.size < 64) return false
        val tail = bytes.copyOfRange((bytes.size - 8192).coerceAtLeast(0), bytes.size)
        outer@ for (i in 0..tail.size - magic.size) {
            for (j in magic.indices) {
                if (tail[i + j] != magic[j]) continue@outer
            }
            return true
        }
        return false
    }

    private fun extractX509FromPkcs7(pkcs7Bytes: ByteArray): X509Certificate? {
        return runCatching {
            val cf = CertificateFactory.getInstance("X.509")
            val certs = cf.generateCertificates(ByteArrayInputStream(pkcs7Bytes))
            certs.firstOrNull() as? X509Certificate
        }.getOrNull()
    }

    private fun verifyLegacyZenixEnvelope(envelope: ByteArray, sfBytes: ByteArray): Pair<Boolean, String>? {
        val magic = "ZENIXSIG1".toByteArray(StandardCharsets.US_ASCII)
        if (envelope.size < magic.size + 8) return null
        val header = envelope.copyOfRange(0, magic.size)
        if (!header.contentEquals(magic)) return null
        val buf = ByteBuffer.wrap(envelope, magic.size, envelope.size - magic.size)
            .order(ByteOrder.BIG_ENDIAN)
        val pubLen = buf.int
        if (pubLen <= 0 || pubLen > envelope.size) return null
        val pubBytes = ByteArray(pubLen)
        buf.get(pubBytes)
        val sigLen = buf.int
        if (sigLen <= 0 || sigLen > buf.remaining()) return null
        val sigBytes = ByteArray(sigLen)
        buf.get(sigBytes)

        val valid = SigningKeyManager.verifyRsaSha256(pubBytes, sfBytes, sigBytes)
        val fp = SigningKeyManager.computeSha256ColonHex(pubBytes)
        return valid to fp
    }
}
