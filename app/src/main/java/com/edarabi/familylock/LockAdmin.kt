package com.edarabi.familylock

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent

class LockAdmin : DeviceAdminReceiver() {
    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
    }

    override fun onDisableRequested(context: Context, intent: Intent): CharSequence {
        return "غیرفعال کردن این مجوز، قفل‌یار را از کار می‌اندازد. این کار را فقط با اجازه پدر انجام بده."
    }
}
