package com.phonepulse.monitor.vpn

import android.app.Activity
import android.net.VpnService
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts

class VpnPermissionActivity : ComponentActivity() {

    private val vpnLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            PulseFirewallVpnService.start(this)
        }
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prepareIntent = runCatching { VpnService.prepare(this) }.getOrNull()
        if (prepareIntent == null) {
            PulseFirewallVpnService.start(this)
            finish()
        } else {
            vpnLauncher.launch(prepareIntent)
        }
    }
}
