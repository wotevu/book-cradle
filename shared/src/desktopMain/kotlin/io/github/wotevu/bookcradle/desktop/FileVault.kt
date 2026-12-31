package io.github.wotevu.bookcradle.desktop

import io.github.wotevu.bookcradle.core.Vault
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Encrypts the sign-in with a key in [file], which only this user of the computer may read. It
 * keeps the sign-in out of backups and synced settings, not from other programs of the same user.
 */
class FileVault(private val file: File) : Vault {
    private val key by lazy {
        if (!file.exists()) {
            file.createNewFile()
            // Windows keeps the folder of a user private by itself.
            if ("posix" in file.toPath().fileSystem.supportedFileAttributeViews())
                Files.setPosixFilePermissions(
                    file.toPath(),
                    PosixFilePermissions.fromString("rw-------"),
                )
            file.writeBytes(ByteArray(32).also { SecureRandom().nextBytes(it) })
        }
        SecretKeySpec(file.readBytes(), "AES")
    }

    private fun cipher(mode: Int, iv: ByteArray) =
        Cipher.getInstance("AES/GCM/NoPadding").apply { init(mode, key, GCMParameterSpec(128, iv)) }

    override fun lock(secret: String): String {
        val iv = ByteArray(IV).also { SecureRandom().nextBytes(it) }
        val data = cipher(Cipher.ENCRYPT_MODE, iv).doFinal(secret.toByteArray())
        return Base64.getEncoder().encodeToString(iv + data)
    }

    override fun open(locked: String): String? =
        try {
            val b = Base64.getDecoder().decode(locked)
            String(cipher(Cipher.DECRYPT_MODE, b.copyOf(IV)).doFinal(b, IV, b.size - IV))
        } catch (_: GeneralSecurityException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }

    private companion object {
        const val IV = 12
    }
}
