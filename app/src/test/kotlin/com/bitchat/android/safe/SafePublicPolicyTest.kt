package com.bitchat.android.safe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SafePublicPolicyTest {
    @Test
    fun publicCharacterLimit_countsEmojiAsOneCharacter() {
        val allowed = "\uD83E\uDDED".repeat(SafePublicPolicy.MAX_CHARACTERS)
        assertEquals(SafePublicPolicy.MAX_CHARACTERS, SafePublicPolicy.characterCount(allowed))
        assertEquals(allowed, SafePublicPolicy.requireValidContent(allowed))
        assertThrows(IllegalArgumentException::class.java) {
            SafePublicPolicy.requireValidContent(allowed + "a")
        }
    }

    @Test
    fun cooldownReportsOnlyRemainingTime() {
        assertEquals(5_000L, SafePublicPolicy.remainingSendDelayMs(lastSentAt = 10_000L, now = 10_000L))
        assertEquals(1_000L, SafePublicPolicy.remainingSendDelayMs(lastSentAt = 10_000L, now = 14_000L))
        assertEquals(0L, SafePublicPolicy.remainingSendDelayMs(lastSentAt = 10_000L, now = 16_000L))
    }

    @Test
    fun duplicateKey_ignoresCaseAndRepeatedWhitespace() {
        assertEquals("same message", SafePublicPolicy.normalizedDuplicateKey("  SAME   message "))
    }
}
