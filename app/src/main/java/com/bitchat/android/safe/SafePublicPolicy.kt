package com.bitchat.android.safe

/** Local anti-flood limits for the untrusted Public Lobby. */
object SafePublicPolicy {
    const val MAX_CHARACTERS = 280
    const val SEND_COOLDOWN_MS = 5_000L
    const val INBOUND_MIN_INTERVAL_MS = 2_000L
    const val INBOUND_WINDOW_MS = 30_000L
    const val MAX_INBOUND_PER_WINDOW = 6
    const val DUPLICATE_WINDOW_MS = 60_000L

    fun characterCount(value: String): Int =
        value.codePointCount(0, value.length)

    fun requireValidContent(value: String): String {
        val clean = value.trim()
        require(clean.isNotEmpty()) { "Message cannot be empty" }
        require(characterCount(clean) <= MAX_CHARACTERS) {
            "Public messages are limited to $MAX_CHARACTERS characters"
        }
        return clean
    }

    fun remainingSendDelayMs(lastSentAt: Long, now: Long): Long =
        (lastSentAt + SEND_COOLDOWN_MS - now).coerceAtLeast(0L)

    fun normalizedDuplicateKey(value: String): String =
        value.trim().lowercase().replace(Regex("\\s+"), " ")
}
