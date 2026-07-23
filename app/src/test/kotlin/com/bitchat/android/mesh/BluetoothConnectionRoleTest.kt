package com.bitchat.android.mesh

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BluetoothConnectionRoleTest {
    @Test
    fun exactlyOneSideInitiatesForKnownMeshAidPeers() {
        val first = "0011223344556677"
        val second = "8899aabbccddeeff"

        assertTrue(BluetoothGattClientManager.shouldInitiateConnection(first, second))
        assertFalse(BluetoothGattClientManager.shouldInitiateConnection(second, first))
    }

    @Test
    fun doesNotConnectToOwnProcessIdentity() {
        assertFalse(
            BluetoothGattClientManager.shouldInitiateConnection(
                "0011223344556677",
                "0011223344556677"
            )
        )
    }

    @Test
    fun retainsCompatibilityWhenPeerIdentityIsUnavailable() {
        assertTrue(BluetoothGattClientManager.shouldInitiateConnection("0011223344556677", null))
    }

    @Test
    fun receiveWatchdogIgnoresHealthyConnection() {
        assertFalse(
            BluetoothGattClientManager.isReceiveStale(
                connectedAt = 1_000L,
                lastPacketReceivedAt = 90_000L,
                now = 100_000L,
                staleAfterMs = 30_000L
            )
        )
    }

    @Test
    fun receiveWatchdogReplacesConnectedLinkWithNoInboundTraffic() {
        assertTrue(
            BluetoothGattClientManager.isReceiveStale(
                connectedAt = 1_000L,
                lastPacketReceivedAt = null,
                now = 31_000L,
                staleAfterMs = 30_000L
            )
        )
    }

    @Test
    fun receiveWatchdogUsesLatestPacketRatherThanConnectionAge() {
        assertTrue(
            BluetoothGattClientManager.isReceiveStale(
                connectedAt = 1_000L,
                lastPacketReceivedAt = 60_000L,
                now = 90_000L,
                staleAfterMs = 30_000L
            )
        )
    }
}
