package com.example.engine

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec

class SigningKeyManager(context: Context) {
    private val keystoreDir = File(context.filesDir, "keystore").apply { mkdirs() }
    private val privFile = File(keystoreDir, "zenix_rsa2048.pk8")
    private val pubFile = File(keystoreDir, "zenix_rsa2048.x509")

    private val _sha256Fingerprint = MutableStateFlow(loadOrGenerateFingerprint())
    val sha256Fingerprint: StateFlow<String> = _sha256Fingerprint.asStateFlow()

    @Synchronized
    private fun loadOrGenerateKeyPair(): KeyPair {
        if (privFile.exists() && pubFile.exists()) {
            val loaded = runCatching {
                val kf = KeyFactory.getInstance("RSA")
                val priv = kf.generatePrivate(PKCS8EncodedKeySpec(privFile.readBytes()))
                val pub = kf.generatePublic(X509EncodedKeySpec(pubFile.readBytes()))
                KeyPair(pub, priv)
            }.getOrNull()
            if (loaded != null) return loaded
        }
        return generateAndSaveKeyPair()
    }

    @Synchronized
    private fun generateAndSaveKeyPair(): KeyPair {
        val generator = KeyPairGenerator.getInstance("RSA")
        generator.initialize(2048, SecureRandom())
        val pair = generator.generateKeyPair()
        privFile.writeBytes(pair.private.encoded)
        pubFile.writeBytes(pair.public.encoded)
        return pair
    }

    private fun loadOrGenerateFingerprint(): String {
        val pair = loadOrGenerateKeyPair()
        return computeSha256ColonHex(pair.public.encoded)
    }

    suspend fun rotateKey(): String = withContext(Dispatchers.IO) {
        val pair = generateAndSaveKeyPair()
        val fp = computeSha256ColonHex(pair.public.encoded)
        _sha256Fingerprint.value = fp
        fp
    }

    fun getKeyPair(): KeyPair = loadOrGenerateKeyPair()

    fun getPublicKey(): PublicKey = loadOrGenerateKeyPair().public

    fun getPrivateKey(): PrivateKey = loadOrGenerateKeyPair().private

    fun signWithRsaSha256(data: ByteArray): ByteArray {
        val sig = Signature.getInstance("SHA256withRSA")
        sig.initSign(getPrivateKey())
        sig.update(data)
        return sig.sign()
    }

    companion object {
        fun computeSha256ColonHex(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            return digest.joinToString(":") { "%02X".format(it) }
        }

        fun verifyRsaSha256(publicKeyBytes: ByteArray, data: ByteArray, signatureBytes: ByteArray): Boolean {
            return runCatching {
                val pubKey = KeyFactory.getInstance("RSA")
                    .generatePublic(X509EncodedKeySpec(publicKeyBytes))
                val sig = Signature.getInstance("SHA256withRSA")
                sig.initVerify(pubKey)
                sig.update(data)
                sig.verify(signatureBytes)
            }.getOrDefault(false)
        }
    }
}
