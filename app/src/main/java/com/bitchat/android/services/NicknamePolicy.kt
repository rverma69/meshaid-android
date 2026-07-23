package com.bitchat.android.services

/** Keeps broadcast display names compact and resistant to control-character spoofing. */
object NicknamePolicy {
    const val MIN_LENGTH = 3
    const val MAX_LENGTH = 20

    fun sanitize(raw: String): String = raw
        .filter { it.isAsciiLetterOrDigit() || it == '_' || it == '-' }
        .take(MAX_LENGTH)

    fun isValid(value: String): Boolean =
        value.length in MIN_LENGTH..MAX_LENGTH && value.all {
            it.isAsciiLetterOrDigit() || it == '_' || it == '-'
        }

    private fun Char.isAsciiLetterOrDigit(): Boolean =
        this in 'a'..'z' || this in 'A'..'Z' || this in '0'..'9'
}
