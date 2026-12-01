package com.prayertimes.aod.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.prayertimes.aod.MainActivity
import com.prayertimes.aod.R
import com.prayertimes.aod.data.AodEventLog
import com.prayertimes.aod.data.AodPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Lightweight keepalive service. Screen-off monitoring lives in the system-bound
 * AodNotificationListener; this service maintains process priority and schedules
 * the 10-minute AlarmManager heartbeat.
 */
class AodMonitorService : Service() {

    override fun onCreate() {
        super.onCreate()
        AodEventLog.log(this, "Service onCreate")
        createNotificationChannel()
        AodTrigger.ensureTriggerChannel(this)

        val notification = buildForegroundNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        _isRunning.value = true
        HeartbeatReceiver.scheduleHeartbeat(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val enabled = AodPreferences.getInstance(this).settings.value.aodEnabled
        if (!enabled) {
            HeartbeatReceiver.cancelHeartbeat(this)
            stopSelf()
            return START_NOT_STICKY
        }
        _isRunning.value = true
        HeartbeatReceiver.scheduleHeartbeat(this)
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        AodEventLog.log(this, "Service onTaskRemoved")
        if (AodPreferences.getInstance(this).settings.value.aodEnabled) {
            HeartbeatReceiver.scheduleOneShotRestart(this, delayMs = 2_000L)
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        _isRunning.value = false
        AodEventLog.log(this, "Service onDestroy")
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val monitorChannel = NotificationChannel(
            CHANNEL_ID,
            "Prayer AOD Service",
            NotificationManager.IMPORTANCE_MIN
        ).apply {
            description = "Keeps Always-On Display ready when the screen turns off."
            setShowBadge(false)
        }
        manager.createNotificationChannel(monitorChannel)
    }

    private fun buildForegroundNotification(): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Prayer AOD active")
            .setContentText("Monitoring screen off")
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openAppIntent)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "prayer_aod_monitor"
        private const val NOTIFICATION_ID = 1001

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun syncServiceState(context: Context, enabled: Boolean) {
            val intent = Intent(context, AodMonitorService::class.java)
            if (enabled) {
                context.startForegroundService(intent)
                HeartbeatReceiver.scheduleHeartbeat(context)
            } else {
                HeartbeatReceiver.cancelHeartbeat(context)
                context.stopService(intent)
            }
        }
    }
}
