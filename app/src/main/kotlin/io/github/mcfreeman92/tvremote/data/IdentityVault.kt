package io.github.mcfreeman92.tvremote.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import io.github.mcfreeman92.tvremote.protocol.ClientIdentity
import io.github.mcfreeman92.tvremote.protocol.SelfSignedCertificate
import java.io.File
import java.security.KeyFactory
import java.security.KeyStore
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Keeps this phone's TLS identity. The private key is only ever written encrypted: AES-GCM with a key that lives in
 * the Android Keystore and never leaves it. The certificate is public and is stored as is. Nothing is logged.
 */
class IdentityVault(context: Context) {
    private val keyFile = File(context.filesDir, "identity.key.enc")
    private val certFile = File(context.filesDir, "identity.crt")

    /** The stored identity, or a new one. The flag is true when it is new: any TV paired before no longer knows us. */
    fun loadOrCreate(): Pair<ClientIdentity, Boolean> {
        load()?.let { return it to false }
        val identity = SelfSignedCertificate.generate(CERTIFICATE_NAME)
        save(identity)
        return identity to true
    }

    private fun load(): ClientIdentity? = try {
        if (!keyFile.exists() || !certFile.exists()) {
            null
        } else {
            val blob = keyFile.readBytes()
            val cipher = Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(TAG_BITS, blob, 0, IV_BYTES))
            }
            val pkcs8 = cipher.doFinal(blob, IV_BYTES, blob.size - IV_BYTES)
            val key = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(pkcs8))
            val cert = certFile.inputStream().use { CertificateFactory.getInstance("X.509").generateCertificate(it) }
            ClientIdentity(key, cert as java.security.cert.X509Certificate)
        }
    } catch (e: Exception) {
        // Corrupt file or a Keystore that lost its key (restore, lock screen change on some devices): start over.
        null
    }

    private fun save(identity: ClientIdentity) {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, secretKey()) }
        keyFile.writeBytes(cipher.iv + cipher.doFinal(identity.privateKey.encoded))
        certFile.writeBytes(identity.certificate.encoded)
    }

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "tvremote_identity"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
        const val CERTIFICATE_NAME = "tvremote"
    }
}
