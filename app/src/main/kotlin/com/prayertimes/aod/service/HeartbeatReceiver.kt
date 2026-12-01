package com.prayertimes.aod.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.os.SystemClock
import com.prayertimes.aod.data.AodEventLog
import com.prayertimes.aod.data.AodPreferences

/**
 * 10-minute AlarmManager heartbeat (setAndAllowWhileIdle) that ensures the
 * keepalive service stays alive and self-heals AOD if the screen is off.
 */
class HeartbeatReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val appCtx = context.applicationContext
        val settings = AodPreferences.getInstance(appCtx).settings.value
        if (!settings.aodEnabled) return

        // Restart / ensure keepalive service is running
        AodMonitorService.syncServiceState(appCtx, true)

        // Schedule the next 10-minute heartbeat
        scheduleHeartbeat(appCtx)

        // Self-heal if screen is off, within schedule, and not sleeping after 20s timeout
        val pm = appCtx.getSystemService(PowerManager::class.java)
        if (pm != null && !pm.isInteractive) {
            if (settings.suppressNextScreenOff || System.currentTimeMillis() < settings.timeoutCooldownUntilMs) {
                return
            }
            val now = java.time.LocalTime.now()
            if (!settings.isWithinSchedule(now)) {
                val nowStr = now.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm", java.util.Locale.US))
                AodEventLog.log(appCtx, "Skipped (outside schedule) now=$nowStr window=${settings.formatScheduleWindow()}")
                return
            }
            AodEventLog.log(appCtx, "Self-heal: screen off on heartbeat")
            AodTrigger.triggerImmediate(appCtx, "SelfHeal-Heartbeat")
        }
    }

    companion object {
        private const val HEARTBEAT_REQUEST_CODE = 3001
        private const val RESTART_REQUEST_CODE = 3002
        private const val HEARTBEAT_INTERVAL_MS = 10 * 60 * 1_000L

        fun scheduleHeartbeat(context: Context) {
            val am = context.getSystemService(AlarmManager::class.java) ?: return
            val pi = heartbeatPendingIntent(context)
            val triggerAt = SystemClock.elapsedRealtime() + HEARTBEAT_INTERVAL_MS
            am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
        }

        fun cancelHeartbeat(context: Context) {
            val am = context.getSystemService(AlarmManager::class.java) ?: return
            am.cancel(heartbeatPendingIntent(context))
        }

        fun scheduleOneShotRestart(context: Context, delayMs: Long = 2_000L) {
            val am = context.getSystemService(AlarmManager::class.java) ?: return
            val intent = Intent(context, HeartbeatReceiver::class.java)
            val pi = PendingIntent.getBroadcast(
                context,
                RESTART_REQUEST_CODE,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            am.setAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + delayMs,
                pi
            )
        }

        private fun heartbeatPendingIntent(context: Context): PendingIntent {
            val intent = Intent(context, HeartbeatReceiver::class.java)
            return PendingIntent.getBroadcast(
                context,
                HEARTBEAT_REQUEST_CODE,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
