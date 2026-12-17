package com.winlator.cmod.runtime

/**
 * Bounded 256 KB in-memory ring buffer capturing the latest guest stdout/stderr lines.
 * Performs zero disk I/O and caps individual lines to prevent memory spikes or quadratic regex scans.
 */
object PrismGuestOutputTail {
    const val MAX_CHARS: Int = 256 * 1024
    const val MAX_LINE_CHARS: Int = 4096

    private val lines = ArrayDeque<String>()
    private var totalChars: Int = 0

    @JvmStatic
    fun append(line: String?) {
        if (line == null) return
        val kept = if (line.length > MAX_LINE_CHARS) line.substring(0, MAX_LINE_CHARS) else line
        synchronized(lines) {
            lines.addLast(kept)
            totalChars += kept.length + 1
            while (totalChars > MAX_CHARS && lines.size > 1) {
                totalChars -= lines.removeFirst().length + 1
            }
        }
    }

    @JvmStatic
    fun reset() {
        synchronized(lines) {
            lines.clear()
            totalChars = 0
        }
    }

    @JvmStatic
    fun snapshot(): String = synchronized(lines) {
        if (lines.isEmpty()) "" else lines.joinToString("\n")
    }

    @JvmStatic
    fun isEmpty(): Boolean = synchronized(lines) { lines.isEmpty() }
}
