package lab.app.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface SensitiveTextProtector {
    fun protect(value: String): String
    fun reveal(value: String): String
    fun isProtected(value: String): Boolean
}

object AndroidKeystoreSensitiveTextProtector : SensitiveTextProtector {
    private const val Prefix = "lab-secure-v1:"
    private const val KeyAlias = "lab_secure_settings_aes_gcm_v1"
    private const val GcmTagBits = 128
    private const val GcmIvBytes = 12

    override fun protect(value: String): String {
        if (value.isBlank()) return value
        if (isProtected(value)) return value
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val iv = cipher.iv
        require(iv.size == GcmIvBytes) { "Unexpected secure setting IV size." }
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        val envelope = ByteArray(iv.size + encrypted.size)
        System.arraycopy(iv, 0, envelope, 0, iv.size)
        System.arraycopy(encrypted, 0, envelope, iv.size, encrypted.size)
        return Prefix + Base64.getEncoder().encodeToString(envelope)
    }

    override fun reveal(value: String): String {
        if (!isProtected(value)) return value
        return runCatching {
            val envelope = Base64.getDecoder().decode(value.removePrefix(Prefix))
            require(envelope.size > GcmIvBytes) { "Invalid secure setting envelope." }
            val iv = envelope.copyOfRange(0, GcmIvBytes)
            val encrypted = envelope.copyOfRange(GcmIvBytes, envelope.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(GcmTagBits, iv))
            cipher.doFinal(encrypted).toString(Charsets.UTF_8)
        }.getOrDefault("")
    }

    override fun isProtected(value: String): Boolean = value.startsWith(Prefix)

    @Synchronized
    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(KeyAlias, null) as? SecretKey)?.let { return it }
        return generateSecretKey(keySize = 256).getOrElse {
            generateSecretKey(keySize = 128).getOrThrow()
        }
    }

    private fun generateSecretKey(keySize: Int): Result<SecretKey> = runCatching {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(
            KeyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .setKeySize(keySize)
            .build()
        generator.init(spec)
        generator.generateKey()
    }
}
