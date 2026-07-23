package com.bitchat.android.mesh

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.app.ActivityCompat

/**
 * Handles all Bluetooth permission checking logic
 */
class BluetoothPermissionManager(private val context: Context) {

    companion object {
        /**
         * Android 12+ moved BLE scanning/advertising into Nearby Devices. Location is only a
         * BLE-scanning prerequisite through Android 11; requiring it on newer releases makes the
         * transport fail permanently because our manifest correctly caps those permissions at 30.
         */
        internal fun requiredPermissions(sdkInt: Int): List<String> = buildList {
            if (sdkInt >= android.os.Build.VERSION_CODES.S) {
                add(Manifest.permission.BLUETOOTH_ADVERTISE)
                add(Manifest.permission.BLUETOOTH_CONNECT)
                add(Manifest.permission.BLUETOOTH_SCAN)
            } else {
                add(Manifest.permission.BLUETOOTH)
                add(Manifest.permission.BLUETOOTH_ADMIN)
                add(Manifest.permission.ACCESS_COARSE_LOCATION)
                add(Manifest.permission.ACCESS_FINE_LOCATION)
            }
        }
    }
    
    /**
     * Check if all required Bluetooth permissions are granted
     */
    fun hasBluetoothPermissions(): Boolean {
        return requiredPermissions(android.os.Build.VERSION.SDK_INT).all {
            ActivityCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED 
        }
    }
}
