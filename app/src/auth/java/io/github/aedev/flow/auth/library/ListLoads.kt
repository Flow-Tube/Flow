package io.github.aedev.flow.auth.library

import android.os.SystemClock
import io.github.aedev.flow.data.account.AccountList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** The account lists being read, one load per list at a time: a second screen or a second scroll waits for the first. */
internal class ListLoads(
    private val scope: CoroutineScope,
) {
    private class Load(
        val job: Job,
        val startedMs: Long,
    )

    private val loads = HashMap<AccountList, Load>()

    @Synchronized
    fun launch(
        list: AccountList,
        block: suspend () -> Unit,
    ) {
        if (loads[list]?.job?.isActive == true) return
        loads[list] = Load(scope.launch { runCatching { block() } }, SystemClock.elapsedRealtime())
    }

    /** Stops the load of [list], unless it started in the last [exceptNewestMs]. */
    @Synchronized
    fun cancel(
        list: AccountList,
        exceptNewestMs: Long = 0L,
    ) {
        val load = loads[list] ?: return
        if (SystemClock.elapsedRealtime() - load.startedMs < exceptNewestMs) return
        loads.remove(list)
        load.job.cancel()
    }

    suspend fun join(list: AccountList) {
        synchronized(this) { loads[list] }?.job?.join()
    }
}
