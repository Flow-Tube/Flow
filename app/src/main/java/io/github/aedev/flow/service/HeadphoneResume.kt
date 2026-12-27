package io.github.aedev.flow.service

import android.content.Context
import io.github.aedev.flow.utils.PerformanceDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

/**
 * What may start the saved music queue after Flow was closed: a Play button on headphones (#1450),
 * and the card Android itself keeps for a finished player (#2996). Both are off after a video plays
 * and while the setting is off; music playing with the setting on turns them back on. Close only turns
 * the headphones off, since the card that stays behind is there to be played. Media3 asks on the main
 * thread of a process the button just started and before a DataStore read could finish, so each answer
 * is a marker file.
 */
internal object HeadphoneResume {
    private const val HEADPHONES_OFF = "headphone_resume_off"
    private const val CARD_OFF = "media_card_resume_off"

    // One writer at a time, so an allow and a block issued in order land in that order.
    private val scope = CoroutineScope(SupervisorJob() + PerformanceDispatcher.diskIO.limitedParallelism(1))

    fun isAllowed(context: Context): Boolean = !marker(context, HEADPHONES_OFF).exists()

    fun isCardAllowed(context: Context): Boolean = !marker(context, CARD_OFF).exists()

    fun musicPlayed(
        context: Context,
        settingOn: Boolean,
    ) = write(context, off = !settingOn, HEADPHONES_OFF, CARD_OFF)

    /** After a video, or with the setting switched off. */
    fun block(context: Context) = write(context, off = true, HEADPHONES_OFF, CARD_OFF)

    fun closed(context: Context) = write(context, off = true, HEADPHONES_OFF)

    private fun write(
        context: Context,
        off: Boolean,
        vararg names: String,
    ) {
        val files = names.map { marker(context.applicationContext, it) }
        scope.launch { files.forEach { if (off) it.createNewFile() else it.delete() } }
    }

    private fun marker(
        context: Context,
        name: String,
    ) = File(context.noBackupFilesDir, name)
}
