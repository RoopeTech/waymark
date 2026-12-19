package com.waymark.meshcore.service

import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbManager
import com.waymark.meshcore.WaymarkApplication
import com.waymark.meshcore.model.ConnectionState

/**
 * Automatically reconnects when a previously paired MeshCore radio powers on
 * (Bluetooth ACL connected) or is plugged in via USB OTG.
 */
class DeviceAttachReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val repo = (context.applicationContext as? WaymarkApplication)?.repository ?: return
        if (!repo.preferences.value.autoReconnect) return
        if (repo.connectionState.value != ConnectionState.DISCONNECTED) return

        when (intent.action) {
            UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
                repo.connectUsb()
            }
            BluetoothDevice.ACTION_ACL_CONNECTED -> {
                @Suppress("DEPRECATION")
                val dev = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)
                val lastAddr = repo.preferences.value.lastBleAddress
                if (dev != null && lastAddr != null && dev.address.equals(lastAddr, ignoreCase = true)) {
                    repo.autoConnectLastDevice()
                }
            }
        }
    }
}
