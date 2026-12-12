package io.github.aedev.flow.auth.store

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import io.github.aedev.flow.auth.session.SessionStore
import io.github.aedev.flow.auth.session.StoredSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The session sealed with an AES-256-GCM key that never leaves the Android Keystore, in [file]. The file belongs in a
 * folder that is never backed up or synced; the key is deleted with the file, so a copy of it opens nowhere.
 */
class KeystoreSessionStore(
    file: File,
    private val keyAlias: String,
) : SessionStore {
    private val atomicFile = AtomicFile(file)

    override suspend fun read(): StoredSession? =
        withContext(Dispatchers.IO) {
            if (!atomicFile.baseFile.exists()) return@withContext null
            val sealed = atomicFile.readFully()
            if (sealed.size <= IV_BYTES) return@withContext null
            val key = existingKey() ?: return@withContext null
            try {
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, sealed, 0, IV_BYTES))
                StoredSession.decode(String(cipher.doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES), Charsets.UTF_8))
            } catch (_: GeneralSecurityException) {
                // A key the Keystore invalidated (lock screen removed, restore to a new device) can never open this again.
                clear()
                null
            }
        }

    override suspend fun write(session: StoredSession) =
        withContext(Dispatchers.IO) {
            val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, existingKey() ?: createKey()) }
            val sealed = cipher.iv + cipher.doFinal(session.encode().toByteArray(Charsets.UTF_8))
            atomicFile.baseFile.parentFile?.mkdirs()
            val output = atomicFile.startWrite()
            try {
                output.write(sealed)
                atomicFile.finishWrite(output)
            } catch (error: Throwable) {
                atomicFile.failWrite(output)
                throw error
            }
        }

    override suspend fun clear() =
        withContext(Dispatchers.IO) {
            atomicFile.delete()
            runCatching { keyStore().deleteEntry(keyAlias) }
            Unit
        }

    private fun keyStore(): KeyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }

    private fun existingKey(): SecretKey? = keyStore().getKey(keyAlias, null) as? SecretKey

    private fun createKey(): SecretKey =
        KeyGenerator
            .getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
            .apply {
                init(
                    KeyGenParameterSpec
                        .Builder(keyAlias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(KEY_BITS)
                        .build(),
                )
            }.generateKey()

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
        const val KEY_BITS = 256
    }
}
