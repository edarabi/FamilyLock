package com.edarabi.familylock

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent

class LockAdmin : DeviceAdminReceiver() {
    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
    }
}
