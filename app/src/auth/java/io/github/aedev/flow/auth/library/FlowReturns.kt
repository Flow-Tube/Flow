package io.github.aedev.flow.auth.library

import android.os.SystemClock
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.di.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/** Tells when the viewer comes back to Flow, as they may have changed the account's lists in YouTube's own apps. */
@Singleton
class FlowReturns
    @Inject
    constructor(
        private val accounts: YouTubeAccounts,
        @ApplicationScope private val scope: CoroutineScope,
    ) {
        private val _returns = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
        val returns: SharedFlow<Unit> = _returns.asSharedFlow()

        private val watching = AtomicBoolean(false)

        @Volatile private var returnedAtMs = 0L

        /** Calls [onReturn] with how long the viewer was away, from the first call on, before [returns] tells anyone else. */
        fun watch(onReturn: (awayMs: Long) -> Unit) {
            if (!watching.compareAndSet(false, true)) return
            val observer =
                object : DefaultLifecycleObserver {
                    private var stoppedAtMs = 0L

                    override fun onStop(owner: LifecycleOwner) {
                        stoppedAtMs = SystemClock.elapsedRealtime()
                    }

                    override fun onStart(owner: LifecycleOwner) {
                        val awayMs = SystemClock.elapsedRealtime() - stoppedAtMs
                        if (stoppedAtMs == 0L || awayMs < SHORTEST_AWAY_MS || accounts.current == null) return
                        returnedAtMs = System.currentTimeMillis()
                        onReturn(awayMs)
                        _returns.tryEmit(Unit)
                    }
                }
            scope.launch(Dispatchers.Main) { ProcessLifecycleOwner.get().lifecycle.addObserver(observer) }
        }

        /** How long a read made at [readAtMs] is kept: YouTube can still leave out a change made just before the return. */
        fun keepMs(
            readAtMs: Long,
            usualMs: Long,
        ): Long = if (readAtMs - returnedAtMs in 0 until JUST_BACK_MS) KEEP_JUST_BACK_MS else usualMs

        private companion object {
            /** Less than anyone needs to change something in another app. */
            const val SHORTEST_AWAY_MS = 3_000L
            const val JUST_BACK_MS = 30_000L
            const val KEEP_JUST_BACK_MS = 60_000L
        }
    }
