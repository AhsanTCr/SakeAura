package com.example.shield

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent

class SakeAuraDeviceAdminReceiver : DeviceAdminReceiver() {
    override fun onDisableRequested(context: Context, intent: Intent): CharSequence {
        return "Disabling SakeAura Device Admin weakens uninstall and safety protection."
    }
}
