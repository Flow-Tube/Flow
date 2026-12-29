package io.github.aedev.flow.auth.account

import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException

/**
 * One JSON record per account in [folder], a no-backup folder that signing out deletes, each file named by a digest of
 * the account's key. A record that cannot be read counts as none.
 */
internal class AccountRecordStore<T : Any>(
    private val folder: () -> File,
    private val serializer: KSerializer<T>,
) {
    private val lock = Mutex()
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun read(account: String): T? = lock.withLock { withContext(Dispatchers.IO) { load(account) } }

    suspend fun write(
        account: String,
        change: (T?) -> T,
    ) = lock.withLock {
        withContext(Dispatchers.IO) {
            val file = file(account)
            val next = change(load(account))
            folder().mkdirs()
            val out =
                try {
                    file.startWrite()
                } catch (_: IOException) {
                    return@withContext
                }
            try {
                out.write(json.encodeToString(serializer, next).encodeToByteArray())
                file.finishWrite(out)
            } catch (_: IOException) {
                file.failWrite(out)
            }
        }
    }

    suspend fun clear() = lock.withLock { withContext(Dispatchers.IO) { folder().deleteRecursively() } }

    private fun load(account: String): T? {
        val file = file(account)
        if (!file.baseFile.exists()) return null
        return try {
            json.decodeFromString(serializer, file.readFully().decodeToString())
        } catch (_: Exception) {
            null
        }
    }

    private fun file(account: String): AtomicFile = AtomicFile(File(folder(), accountDigest(account) + ".json"))
}
