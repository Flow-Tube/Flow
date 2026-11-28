package io.github.aedev.flow.innertube

import io.ktor.client.call.body
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import java.util.concurrent.atomic.AtomicInteger

/**
 * Caps how many page-sized InnerTube bodies are read and parsed at once (#2438, #2436): the stretch
 * where one watch, browse or search response holds its text and its JSON tree together, several
 * megabytes on a busy page. A permit is taken only once the request has returned, since Ktor hands
 * back a response whose body it has already saved, so a slow connection or a retry's backoff never
 * holds one. Parses wait their turn rather than fail, and the network pool is left as it is.
 *
 * Not reentrant: a block that holds a permit must never ask for another, or a full gate waits on itself.
 */
class InnerTubeBodyGate(
    permits: Int = PERMITS,
) {
    @Volatile
    private var semaphore = Semaphore(permits)
    private val active = AtomicInteger()

    /** Bodies being read or parsed right now. */
    val inFlight: Int get() = active.get()

    /** Applies to parses from now on; one already waiting or holding a permit finishes under the old limit. */
    fun limit(permits: Int) {
        semaphore = Semaphore(permits)
    }

    suspend fun <T> withPermit(block: suspend () -> T): T =
        semaphore.withPermit {
            active.incrementAndGet()
            try {
                block()
            } finally {
                active.decrementAndGet()
            }
        }

    companion object {
        const val PERMITS = 4
        const val SMALL_HEAP_PERMITS = 2

        fun permitsFor(isSmallHeap: Boolean): Int = if (isSmallHeap) SMALL_HEAP_PERMITS else PERMITS
    }
}

/** This response's body decoded as [T] under a [gate] permit. */
internal suspend inline fun <reified T> HttpResponse.parsedBody(gate: InnerTubeBodyGate): T = gate.withPermit { body<T>() }

/** This response's body as a JSON tree, read and parsed under a [gate] permit. */
internal suspend fun HttpResponse.parsedJson(gate: InnerTubeBodyGate): JsonElement =
    gate.withPermit { Json.parseToJsonElement(bodyAsText()) }
