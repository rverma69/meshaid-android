package com.bitchat.android.services

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NicknamePolicyTest {
    @Test
    fun sanitize_removesWhitespaceMarkupUnicodeAndControlCharacters() {
        assertEquals("Alice_7script-bob", NicknamePolicy.sanitize(" Alice_7<script>-bob\u0000🙂"))
    }

    @Test
    fun sanitize_truncatesToProtocolFriendlyLength() {
        assertEquals("abcdefghijklmnopqrst", NicknamePolicy.sanitize("abcdefghijklmnopqrstuvwxyz"))
    }

    @Test
    fun validation_requiresThreeSafeCharacters() {
        assertFalse(NicknamePolicy.isValid("ab"))
        assertFalse(NicknamePolicy.isValid("alice smith"))
        assertTrue(NicknamePolicy.isValid("alice_7"))
        assertTrue(NicknamePolicy.isValid("anon-1234"))
    }
}
