package com.bitchat.android.mesh

import android.Manifest
import android.os.Build
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BluetoothPermissionManagerTest {
    @Test
    fun android12AndLaterRequireNearbyDevicesButNotLocation() {
        val permissions = BluetoothPermissionManager.requiredPermissions(Build.VERSION_CODES.S)

        assertTrue(Manifest.permission.BLUETOOTH_SCAN in permissions)
        assertTrue(Manifest.permission.BLUETOOTH_CONNECT in permissions)
        assertTrue(Manifest.permission.BLUETOOTH_ADVERTISE in permissions)
        assertFalse(Manifest.permission.ACCESS_FINE_LOCATION in permissions)
        assertFalse(Manifest.permission.ACCESS_COARSE_LOCATION in permissions)
    }

    @Test
    fun android11RequiresLegacyBluetoothAndLocation() {
        val permissions = BluetoothPermissionManager.requiredPermissions(Build.VERSION_CODES.R)

        assertTrue(Manifest.permission.BLUETOOTH in permissions)
        assertTrue(Manifest.permission.BLUETOOTH_ADMIN in permissions)
        assertTrue(Manifest.permission.ACCESS_FINE_LOCATION in permissions)
        assertTrue(Manifest.permission.ACCESS_COARSE_LOCATION in permissions)
        assertFalse(Manifest.permission.BLUETOOTH_SCAN in permissions)
    }
}
