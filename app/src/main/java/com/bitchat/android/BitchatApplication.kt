package com.bitchat.android

import android.app.Application
import com.bitchat.android.ui.theme.ThemePreferenceManager

/**
 * Main application class for bitchat Android
 */
class BitchatApplication : Application() {

    override fun onCreate() {
        super.onCreate()

        // BLE/Noise keys identify only this running transport session. Trusted Circle
        // keys live in a separate encrypted store and survive this rotation.
        try { com.bitchat.android.crypto.EncryptionService.rotateTransportIdentityForNewProcess(this) }
        catch (_: Exception) { }

        // The self-signed transport announcement uses a disposable alias. The user's chosen
        // public username and each circle member name are handled by the safe protocol layer.
        try {
            val transportAlias = "relay-${com.bitchat.android.safe.SafeCrypto.randomId().take(5).lowercase()}"
            getSharedPreferences("meshaid_prefs", MODE_PRIVATE).edit()
                .putString("nickname", transportAlias)
                .putBoolean("username_setup_complete", true)
                .commit()
        } catch (_: Exception) { }

        // Initialize theme preference
        ThemePreferenceManager.init(this)

        // Initialize debug preference manager (persists debug toggles)
        try { com.bitchat.android.ui.debug.DebugPreferenceManager.init(this) } catch (_: Exception) { }

        // Initialize Wi‑Fi Aware controller with persisted default
        try {
            com.bitchat.android.ui.debug.DebugPreferenceManager.setWifiAwareEnabled(false)
            com.bitchat.android.wifiaware.WifiAwareController.initialize(this, false)
        } catch (_: Exception) { }

        // Initialize mesh service preferences
        try { com.bitchat.android.service.MeshServicePreferences.init(this) } catch (_: Exception) { }

        // MainActivity starts the foreground service once the UI reaches a state
        // where modern Android versions allow connected-device foreground work.
    }
}
