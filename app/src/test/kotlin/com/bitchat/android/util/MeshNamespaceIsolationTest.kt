package com.bitchat.android.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.util.UUID

class MeshNamespaceIsolationTest {
    private val legacyBitChatService = UUID.fromString("F47B5E2D-4A9E-4C5A-9B3F-8E1D2C3A4B5C")
    private val legacyBitChatCharacteristic = UUID.fromString("A1B2C3D4-E5F6-4A5B-8C9D-0E1F2A3B4C5D")

    @Test
    fun `MeshAid BLE namespace is isolated from BitChat`() {
        assertNotEquals(legacyBitChatService, AppConstants.Mesh.Gatt.SERVICE_UUID)
        assertNotEquals(legacyBitChatCharacteristic, AppConstants.Mesh.Gatt.CHARACTERISTIC_UUID)
    }

    @Test
    fun `MeshAid service and characteristic are distinct while CCCD stays standard`() {
        assertNotEquals(AppConstants.Mesh.Gatt.SERVICE_UUID, AppConstants.Mesh.Gatt.CHARACTERISTIC_UUID)
        assertEquals(
            UUID.fromString("00002902-0000-1000-8000-00805f9b34fb"),
            AppConstants.Mesh.Gatt.DESCRIPTOR_UUID
        )
    }
}
