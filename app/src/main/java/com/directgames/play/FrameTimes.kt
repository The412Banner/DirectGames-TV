package com.directgames.play

/** When the last pictures came. */
class FrameTimes {
    private val at = LongArray(300)
    private var count = 0L

    @Synchronized fun add(time: Long) { at[(count++ % at.size).toInt()] = time }

    /** Pictures in the last second. */
    @Synchronized fun fps(now: Long = System.nanoTime()): Float {
        val kept = minOf(count, at.size.toLong()).toInt()
        val times = LongArray(kept) { at[((count - kept + it) % at.size).toInt()] }
        val recent = times.count { now - it < 1_000_000_000L }
        return if (recent < 2) 0f else (recent - 1) * 1e9f / (times.last() - times[kept - recent]).coerceAtLeast(1)
    }
}
