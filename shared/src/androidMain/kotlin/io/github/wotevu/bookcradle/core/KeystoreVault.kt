package io.github.wotevu.bookcradle.core

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Encrypts with a key from the Android Keystore, which never leaves the device. */
object KeystoreVault : Vault {
    private const val WAY = "AES/GCM/NoPadding"

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey("sign-in", null) as? SecretKey)?.let {
            return it
        }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(
                        "sign-in",
                        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                    )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build()
            )
            generateKey()
        }
    }

    override fun lock(secret: String): String =
        Cipher.getInstance(WAY).run {
            init(Cipher.ENCRYPT_MODE, key())
            val data = doFinal(secret.toByteArray())
            Base64.encodeToString(byteArrayOf(iv.size.toByte()) + iv + data, Base64.NO_WRAP)
        }

    override fun open(locked: String): String? =
        try {
            val b = Base64.decode(locked, Base64.NO_WRAP)
            val n = b[0].toInt()
            Cipher.getInstance(WAY).run {
                init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, b, 1, n))
                String(doFinal(b, 1 + n, b.size - 1 - n))
            }
        } catch (_: Exception) {
            null
        }
}
