package com.bitchat.android.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MeshAidPrivatePacketTest {
    @Test
    fun signedEnvelopeLargerThanLegacyTlv_roundTrips() {
        val content = "MESHAID1:" + "x".repeat(2_000)
        val encoded = MeshAidPrivatePacket("message-id", content).encode()

        assertTrue(encoded != null)
        assertEquals(MeshAidPrivatePacket("message-id", content), MeshAidPrivatePacket.decode(encoded!!))
    }

    @Test
    fun truncatedPacket_isRejected() {
        val encoded = MeshAidPrivatePacket("id", "MESHAID1:payload").encode()!!
        assertNull(MeshAidPrivatePacket.decode(encoded.copyOf(encoded.size - 1)))
    }

    @Test
    fun oversizedPacket_isRejectedBeforeTransport() {
        assertNull(MeshAidPrivatePacket("id", "x".repeat(12_001)).encode())
    }
}
