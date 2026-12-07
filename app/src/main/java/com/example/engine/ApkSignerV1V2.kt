package com.example.engine

import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.security.KeyPair
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Signature
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Pure-Kotlin APK/AAB Signer implementing:
 * 1. Valid ASN.1 DER X.509 v3 self-signed certificate generation
 * 2. Standard APK v1 JAR signing (META-INF/MANIFEST.MF, *.SF, *.RSA PKCS#7 SignedData)
 * 3. Standard APK Signature Scheme v2 ("APK Sig Block 42", ID 0x7109871a) required by Android 11+
 * 4. 4-byte aligned STORED resources.arsc placement
 */
object ApkSignerV1V2 {

    private const val APK_SIG_BLOCK_MAGIC = "APK Sig Block 42"
    private const val APK_SIG_V2_BLOCK_ID = 0x7109871a
    private const val SIG_ALG_RSA_PKCS1_V15_SHA256 = 0x0103
    private const val CHUNK_SIZE_BYTES = 1024 * 1024 // 1 MB

    data class CertBundle(
        val certDer: ByteArray,
        val issuerDer: ByteArray,
        val serialDer: ByteArray
    )

    fun generateSelfSignedCertificate(keyPair: KeyPair): CertBundle {
        val pubBytes = keyPair.public.encoded
        val serialHash = MessageDigest.getInstance("SHA-256").digest(pubBytes)
        val serialBigInt = BigInteger(1, serialHash.copyOfRange(0, 8))
        val serialDer = derTag(0x02, serialBigInt.toByteArray())

        val sha256RsaOid = derSequence(
            derOid("1.2.840.113549.1.1.11"),
            derNull()
        )

        val issuerDer = derSequence(
            derSet(derSequence(derOid("2.5.4.3"), derUtf8("Zenix Web2APK"))),
            derSet(derSequence(derOid("2.5.4.10"), derUtf8("AJIT // ZENIX")))
        )

        val validityDer = derSequence(
            derUtcTime("250101000000Z"),
            derUtcTime("491231235959Z")
        )

        val versionDer = derTag(0xA0, derTag(0x02, byteArrayOf(0x02))) // v3 = 2

        val tbsCertDer = derSequence(
            versionDer,
            serialDer,
            sha256RsaOid,
            issuerDer,
            validityDer,
            issuerDer,
            pubBytes // SubjectPublicKeyInfo is already valid DER
        )

        val sig = Signature.getInstance("SHA256withRSA").apply {
            initSign(keyPair.private)
            update(tbsCertDer)
        }.sign()

        val sigBitString = derTag(0x03, byteArrayOf(0x00) + sig)
        val certDer = derSequence(tbsCertDer, sha256RsaOid, sigBitString)
        return CertBundle(certDer = certDer, issuerDer = issuerDer, serialDer = serialDer)
    }

    /**
     * Generates a standard PKCS#7 ContentInfo(SignedData) DER block for META-INF/ZENIX.RSA.
     */
    fun generatePkcs7SignedData(
        sfBytes: ByteArray,
        certBundle: CertBundle,
        privateKey: PrivateKey
    ): ByteArray {
        val sigBytes = Signature.getInstance("SHA256withRSA").apply {
            initSign(privateKey)
            update(sfBytes)
        }.sign()

        val sha256AlgId = derSequence(
            derOid("2.16.840.1.101.3.4.2.1"),
            derNull()
        )
        val rsaEncAlgId = derSequence(
            derOid("1.2.840.113549.1.1.1"),
            derNull()
        )

        val encapContentInfo = derSequence(
            derOid("1.2.840.113549.1.7.1") // id-data
        )

        // [0] IMPLICIT CertificateSet
        val certificatesField = derTag(0xA0, certBundle.certDer)

        val issuerAndSerial = derSequence(certBundle.issuerDer, certBundle.serialDer)
        val signerInfo = derSequence(
            derTag(0x02, byteArrayOf(0x01)), // version 1
            issuerAndSerial,
            sha256AlgId,
            rsaEncAlgId,
            derTag(0x04, sigBytes)
        )

        val signedData = derSequence(
            derTag(0x02, byteArrayOf(0x01)), // version 1
            derSet(sha256AlgId),
            encapContentInfo,
            certificatesField,
            derSet(signerInfo)
        )

        return derSequence(
            derOid("1.2.840.113549.1.7.2"), // id-signedData
            derTag(0xA0, signedData)
        )
    }

    /**
     * Builds an APK zip with STORED 4-byte-aligned resources.arsc, v1 META-INF signatures,
     * and inserts an authentic APK Signature Scheme v2 Signing Block before the Central Directory.
     */
    fun buildSignedApk(
        entries: Map<String, ByteArray>,
        storedAlignedEntries: Map<String, ByteArray>,
        manifestMf: ByteArray,
        zenixSf: ByteArray,
        zenixRsa: ByteArray,
        certBundle: CertBundle,
        keyPair: KeyPair
    ): ByteArray {
        val rawZip = ByteArrayOutputStream()
        ZipOutputStream(rawZip).use { zos ->
            // Write STORED entries FIRST so resources.arsc (name len 14 -> header 30+14=44) is 4-byte aligned!
            for ((name, bytes) in storedAlignedEntries) {
                val entry = ZipEntry(name).apply {
                    method = ZipEntry.STORED
                    size = bytes.size.toLong()
                    compressedSize = bytes.size.toLong()
                    crc = CRC32().apply { update(bytes) }.value
                }
                zos.putNextEntry(entry)
                zos.write(bytes)
                zos.closeEntry()
            }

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

        val zipBytes = rawZip.toByteArray()
        return attachApkSignatureSchemeV2(zipBytes, certBundle, keyPair)
    }

    private fun attachApkSignatureSchemeV2(
        zipBytes: ByteArray,
        certBundle: CertBundle,
        keyPair: KeyPair
    ): ByteArray {
        val eocdOffset = findEocdOffset(zipBytes)
            ?: return zipBytes
        val eocdBuf = ByteBuffer.wrap(zipBytes).order(ByteOrder.LITTLE_ENDIAN)
        val cdSize = eocdBuf.getInt(eocdOffset + 12)
        val cdOffset = eocdBuf.getInt(eocdOffset + 16)

        val section1 = zipBytes.copyOfRange(0, cdOffset)
        val section3 = zipBytes.copyOfRange(cdOffset, cdOffset + cdSize)
        val section4 = zipBytes.copyOfRange(eocdOffset, zipBytes.size) // cdOffset inside section4 is still original cdOffset

        val contentDigest = computeApkV2Digest(section1, section3, section4)

        val digestEntry = lenPrefixed(
            ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(SIG_ALG_RSA_PKCS1_V15_SHA256).array() +
                lenPrefixed(contentDigest)
        )
        val digestsSeq = lenPrefixed(digestEntry)
        val certsSeq = lenPrefixed(lenPrefixed(certBundle.certDer))
        val additionalAttrsSeq = lenPrefixed(ByteArray(0))

        val signedData = digestsSeq + certsSeq + additionalAttrsSeq

        val signatureBytes = Signature.getInstance("SHA256withRSA").apply {
            initSign(keyPair.private)
            update(signedData)
        }.sign()

        val sigEntry = lenPrefixed(
            ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(SIG_ALG_RSA_PKCS1_V15_SHA256).array() +
                lenPrefixed(signatureBytes)
        )
        val signaturesSeq = lenPrefixed(sigEntry)
        val pubKeyEncoded = keyPair.public.encoded

        val signerBytes = lenPrefixed(signedData) +
            signaturesSeq +
            lenPrefixed(pubKeyEncoded)

        val v2SchemeValue = lenPrefixed(lenPrefixed(signerBytes))

        // Pair: uint64 pairLen + uint32 ID + value
        val pairLen = 4L + v2SchemeValue.size
        val pairBytes = ByteBuffer.allocate(8 + 4 + v2SchemeValue.size)
            .order(ByteOrder.LITTLE_ENDIAN)
            .putLong(pairLen)
            .putInt(APK_SIG_V2_BLOCK_ID)
            .put(v2SchemeValue)
            .array()

        // APK Signing Block: uint64 sizeOfBlock + pairs + uint64 sizeOfBlock + magic(16)
        val sizeField = pairBytes.size.toLong() + 8L + 16L
        val signingBlock = ByteBuffer.allocate(8 + sizeField.toInt())
            .order(ByteOrder.LITTLE_ENDIAN)
            .putLong(sizeField)
            .put(pairBytes)
            .putLong(sizeField)
            .put(APK_SIG_BLOCK_MAGIC.toByteArray(StandardCharsets.US_ASCII))
            .array()

        // Patch EOCD's cdOffset to point after the inserted APK Signing Block
        val newCdOffset = section1.size + signingBlock.size
        val patchedSection4 = section4.copyOf()
        ByteBuffer.wrap(patchedSection4).order(ByteOrder.LITTLE_ENDIAN).putInt(16, newCdOffset)

        val out = ByteArrayOutputStream(zipBytes.size + signingBlock.size)
        out.write(section1)
        out.write(signingBlock)
        out.write(section3)
        out.write(patchedSection4)
        return out.toByteArray()
    }

    private fun computeApkV2Digest(s1: ByteArray, s3: ByteArray, s4: ByteArray): ByteArray {
        val chunkDigests = ByteArrayOutputStream()
        var totalChunks = 0

        fun processSection(data: ByteArray) {
            var offset = 0
            while (offset < data.size) {
                val len = minOf(CHUNK_SIZE_BYTES, data.size - offset)
                val md = MessageDigest.getInstance("SHA-256")
                md.update(0xA5.toByte())
                md.update(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(len).array())
                md.update(data, offset, len)
                chunkDigests.write(md.digest())
                totalChunks++
                offset += len
            }
        }

        processSection(s1)
        processSection(s3)
        processSection(s4)

        val topMd = MessageDigest.getInstance("SHA-256")
        topMd.update(0x5A.toByte())
        topMd.update(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(totalChunks).array())
        topMd.update(chunkDigests.toByteArray())
        return topMd.digest()
    }

    private fun findEocdOffset(zip: ByteArray): Int? {
        val minOffset = (zip.size - 65557).coerceAtLeast(0)
        for (i in zip.size - 22 downTo minOffset) {
            if (zip[i] == 0x50.toByte() &&
                zip[i + 1] == 0x4B.toByte() &&
                zip[i + 2] == 0x05.toByte() &&
                zip[i + 3] == 0x06.toByte()
            ) {
                return i
            }
        }
        return null
    }

    private fun lenPrefixed(data: ByteArray): ByteArray {
        return ByteBuffer.allocate(4 + data.size)
            .order(ByteOrder.LITTLE_ENDIAN)
            .putInt(data.size)
            .put(data)
            .array()
    }

    // ---- Minimal ASN.1 DER helpers ----

    private fun derSequence(vararg items: ByteArray): ByteArray = derTag(0x30, concat(*items))
    private fun derSet(vararg items: ByteArray): ByteArray = derTag(0x31, concat(*items))
    private fun derNull(): ByteArray = byteArrayOf(0x05, 0x00)
    private fun derUtf8(s: String): ByteArray = derTag(0x0C, s.toByteArray(StandardCharsets.UTF_8))
    private fun derUtcTime(s: String): ByteArray = derTag(0x17, s.toByteArray(StandardCharsets.US_ASCII))

    private fun derOid(oid: String): ByteArray {
        val parts = oid.split('.').map { it.toInt() }
        val out = ByteArrayOutputStream()
        out.write(40 * parts[0] + parts[1])
        for (i in 2 until parts.size) {
            var v = parts[i]
            if (v == 0) {
                out.write(0)
                continue
            }
            val stack = ArrayList<Int>()
            while (v > 0) {
                stack.add(v and 0x7F)
                v = v ushr 7
            }
            for (j in stack.size - 1 downTo 0) {
                var b = stack[j]
                if (j != 0) b = b or 0x80
                out.write(b)
            }
        }
        return derTag(0x06, out.toByteArray())
    }

    private fun derTag(tag: Int, content: ByteArray): ByteArray {
        val lenBytes = derLength(content.size)
        return byteArrayOf(tag.toByte()) + lenBytes + content
    }

    private fun derLength(len: Int): ByteArray {
        if (len < 128) return byteArrayOf(len.toByte())
        val bytes = ArrayList<Byte>()
        var v = len
        while (v > 0) {
            bytes.add(0, (v and 0xFF).toByte())
            v = v ushr 8
        }
        return byteArrayOf((0x80 or bytes.size).toByte()) + bytes.toByteArray()
    }

    fun buildV1ManifestAndSf(entries: Map<String, ByteArray>): Pair<ByteArray, ByteArray> {
        val manifestBuilder = StringBuilder().apply {
            append("Manifest-Version: 1.0\r\n")
            append("Created-By: Zenix Web2APK (AJIT // ZENIX)\r\n\r\n")
        }
        val sfEntriesBuilder = StringBuilder()
        val digest = MessageDigest.getInstance("SHA-256")

        for ((name, bytes) in entries) {
            val hashB64 = encodeBase64(digest.digest(bytes))
            val entryBlock = "Name: $name\r\nSHA-256-Digest: $hashB64\r\n\r\n"
            manifestBuilder.append(entryBlock)
            val entryHashB64 = encodeBase64(digest.digest(entryBlock.toByteArray(StandardCharsets.UTF_8)))
            sfEntriesBuilder.append("Name: $name\r\nSHA-256-Digest: $entryHashB64\r\n\r\n")
        }

        val manifestMfBytes = manifestBuilder.toString().toByteArray(StandardCharsets.UTF_8)
        val manifestDigestB64 = encodeBase64(digest.digest(manifestMfBytes))

        val sfBytes = StringBuilder().apply {
            append("Signature-Version: 1.0\r\n")
            append("Created-By: Zenix Signer RSA-2048 (AJIT // ZENIX)\r\n")
            append("SHA-256-Digest-Manifest: $manifestDigestB64\r\n\r\n")
            append(sfEntriesBuilder)
        }.toString().toByteArray(StandardCharsets.UTF_8)

        return manifestMfBytes to sfBytes
    }

    private fun encodeBase64(input: ByteArray): String {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
        val sb = StringBuilder(((input.size + 2) / 3) * 4)
        var i = 0
        while (i < input.size) {
            val b0 = input[i++].toInt() and 0xFF
            val b1 = if (i < input.size) input[i++].toInt() and 0xFF else -1
            val b2 = if (i < input.size) input[i++].toInt() and 0xFF else -1
            sb.append(alphabet[b0 ushr 2])
            sb.append(alphabet[((b0 and 0x03) shl 4) or (if (b1 >= 0) b1 ushr 4 else 0)])
            sb.append(if (b1 >= 0) alphabet[((b1 and 0x0F) shl 2) or (if (b2 >= 0) b2 ushr 6 else 0)] else '=')
            sb.append(if (b2 >= 0) alphabet[b2 and 0x3F] else '=')
        }
        return sb.toString()
    }

    private fun concat(vararg arrays: ByteArray): ByteArray {
        val total = arrays.sumOf { it.size }
        val out = ByteArrayOutputStream(total)
        for (a in arrays) out.write(a)
        return out.toByteArray()
    }
}
