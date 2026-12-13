package io.github.aedev.flow.auth.feed

import android.content.Context
import android.util.AtomicFile
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The signed-in account's music home as last shown, kept in no-backup storage under a name made from the account and
 * the language, so another account or language never opens on it. One account's copy at a time; signing out deletes it.
 */
@Singleton
class AccountHomeSnapshots
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) {
        private val folder: File get() = File(context.noBackupFilesDir, FOLDER)

        suspend fun read(accountKey: String): String? =
            withContext(Dispatchers.IO) {
                val file = file(accountKey)
                if (!file.baseFile.exists()) return@withContext null
                try {
                    file.readFully().decodeToString()
                } catch (_: IOException) {
                    null
                }
            }

        suspend fun write(
            accountKey: String,
            body: String,
        ) = withContext(Dispatchers.IO) {
            val file = file(accountKey)
            folder.mkdirs()
            folder.listFiles()?.filter { it.name != file.baseFile.name }?.forEach(File::delete)
            val out =
                try {
                    file.startWrite()
                } catch (_: IOException) {
                    return@withContext
                }
            try {
                out.write(body.encodeToByteArray())
                file.finishWrite(out)
            } catch (_: IOException) {
                file.failWrite(out)
            }
        }

        suspend fun clear() {
            withContext(Dispatchers.IO) { folder.deleteRecursively() }
        }

        private fun file(accountKey: String): AtomicFile {
            val name = "$accountKey|${Locale.getDefault().toLanguageTag()}"
            val digest = MessageDigest.getInstance("SHA-256").digest(name.encodeToByteArray())
            return AtomicFile(File(folder, digest.joinToString("") { "%02x".format(it) } + ".json"))
        }

        private companion object {
            const val FOLDER = "account_home"
        }
    }
