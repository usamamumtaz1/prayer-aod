package com.prayertimes.aod.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.prayertimes.aod.data.AodPreferences

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val enabled = AodPreferences.getInstance(context).settings.value.aodEnabled
        if (enabled) {
            AodMonitorService.syncServiceState(context, true)
        }
    }
}
