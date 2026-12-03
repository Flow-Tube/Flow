package io.github.aedev.flow.platform.memory

/** When the heap is full enough to be worth a breadcrumb, and what that breadcrumb says. */
internal object HeapPressure {
    const val SAMPLE_INTERVAL_MS = 30_000L

    /** While the heap is high, a burst can fill the rest within one normal interval (#2542). */
    const val HIGH_SAMPLE_INTERVAL_MS = 5_000L
    private const val RECORD_FROM_PERCENT = 60
    private const val BYTES_PER_MB = 1024 * 1024

    fun isHigh(
        usedBytes: Long,
        maxBytes: Long,
    ): Boolean = maxBytes > 0 && usedBytes * 100 >= maxBytes * RECORD_FROM_PERCENT

    fun nextSampleDelayMs(lastWasHigh: Boolean): Long = if (lastWasHigh) HIGH_SAMPLE_INTERVAL_MS else SAMPLE_INTERVAL_MS

    fun describe(
        usedBytes: Long,
        maxBytes: Long,
        gauges: Map<String, Int>,
        gc: String? = null,
    ): String =
        buildString {
            append("heap ")
                .append(usedBytes / BYTES_PER_MB)
                .append('/')
                .append(maxBytes / BYTES_PER_MB)
                .append(" MB")
            gc?.let { append(", ").append(it) }
            gauges.forEach { (name, value) -> append(", ").append(name).append(' ').append(value) }
        }

    /** The holdings alone, for the crash report's memory section. */
    fun describeHoldings(
        gauges: Map<String, Int>,
        gc: String? = null,
    ): String = (listOfNotNull(gc) + gauges.entries.map { (name, value) -> "$name $value" }).joinToString(", ")
}
