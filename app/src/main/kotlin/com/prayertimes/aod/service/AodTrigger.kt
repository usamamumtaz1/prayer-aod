package com.prayertimes.aod.service

import android.app.ActivityOptions
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import com.prayertimes.aod.R
import com.prayertimes.aod.aod.AodActivity
import com.prayertimes.aod.data.AodEventLog
import com.prayertimes.aod.data.AodPreferences
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Shared screen-off / self-heal AOD launch helper called by AodNotificationListener
 * (system-bound) and HeartbeatReceiver.
 */
object AodTrigger {

    const val TRIGGER_CHANNEL_ID = "prayer_aod_trigger"
    private const val TRIGGER_NOTIFICATION_ID = 1002
    private const val TRIGGER_REQUEST_CODE = 2002
    private val hmFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.US)

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var partialWakeLock: PowerManager.WakeLock? = null

    @Volatile
    private var lastTriggerMs: Long = 0L

    fun handleScreenOff(context: Context, source: String) {
        val appCtx = context.applicationContext
        val nowMs = System.currentTimeMillis()
        if (nowMs - lastTriggerMs < 1_500L) return
        lastTriggerMs = nowMs

        val prefs = AodPreferences.getInstance(appCtx)
        val settings = prefs.settings.value
        if (settings.suppressNextScreenOff || nowMs < settings.timeoutCooldownUntilMs) {
            AodEventLog.log(appCtx, "Screen-off ignored (post-timeout sleep)")
            return
        }

        AodEventLog.log(appCtx, "Screen-off detected ($source)")

        if (!settings.aodEnabled) {
            AodEventLog.log(appCtx, "Skipped ($source: AOD disabled)")
            return
        }
        val now = LocalTime.now()
        if (!settings.isWithinSchedule(now)) {
            AodEventLog.log(
                appCtx,
                "Skipped (outside schedule) now=${now.format(hmFormatter)} window=${settings.formatScheduleWindow()}"
            )
            return
        }

        acquirePartialWakeLock(appCtx)
        mainHandler.removeCallbacksAndMessages(null)
        mainHandler.postDelayed({
            launchAod(appCtx, source)
        }, 650L)
    }

    fun triggerImmediate(context: Context, source: String) {
        val appCtx = context.applicationContext
        val nowMs = System.currentTimeMillis()
        if (nowMs - lastTriggerMs < 1_500L) return
        lastTriggerMs = nowMs

        val settings = AodPreferences.getInstance(appCtx).settings.value
        if (!settings.aodEnabled) return
        val now = LocalTime.now()
        if (!settings.isWithinSchedule(now)) {
            AodEventLog.log(
                appCtx,
                "Skipped (outside schedule) now=${now.format(hmFormatter)} window=${settings.formatScheduleWindow()}"
            )
            return
        }

        acquirePartialWakeLock(appCtx)
        launchAod(appCtx, source)
    }

    fun cancelTriggerNotification(context: Context) {
        context.getSystemService(NotificationManager::class.java)
            ?.cancel(TRIGGER_NOTIFICATION_ID)
    }

    fun ensureTriggerChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val triggerChannel = NotificationChannel(
            TRIGGER_CHANNEL_ID,
            "AOD Screen-Off Trigger",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Used silently to wake the Always-On Display when the screen locks."
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(triggerChannel)
    }

    private fun acquirePartialWakeLock(context: Context) {
        val pm = context.getSystemService(PowerManager::class.java)
        if (partialWakeLock == null) {
            synchronized(this) {
                if (partialWakeLock == null) {
                    partialWakeLock = pm?.newWakeLock(
                        PowerManager.PARTIAL_WAKE_LOCK,
                        "PrayerAOD:ScreenOffTransition"
                    )?.apply { setReferenceCounted(false) }
                }
            }
        }
        partialWakeLock?.acquire(3_500L)
    }

    private fun launchAod(context: Context, source: String) {
        try {
            val settings = AodPreferences.getInstance(context).settings.value
            val now = LocalTime.now()
            if (!settings.aodEnabled) {
                AodEventLog.log(context, "Skipped ($source: AOD disabled)")
                return
            }
            if (!settings.isWithinSchedule(now)) {
                AodEventLog.log(
                    context,
                    "Skipped (outside schedule) now=${now.format(hmFormatter)} window=${settings.formatScheduleWindow()}"
                )
                return
            }

            ensureTriggerChannel(context)

            val nm = context.getSystemService(NotificationManager::class.java)
            val fsiGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                nm?.canUseFullScreenIntent() ?: false
            } else {
                true
            }
            val overlayGranted = Settings.canDrawOverlays(context)

            AodEventLog.log(
                context,
                "Launch attempt ($source, fsi=$fsiGranted, overlay=$overlayGranted)"
            )

            val aodIntent = Intent(context, AodActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION
                )
            }

            // Create PendingIntent with NO ActivityOptions (Android 16 throws if BAL mode is set on creator)
            val fullScreenPendingIntent = PendingIntent.getActivity(
                context,
                TRIGGER_REQUEST_CODE,
                aodIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                null
            )

            val triggerNotification = NotificationCompat.Builder(context, TRIGGER_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle("Prayer AOD")
                .setContentText("Displaying Always-On Display")
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setSilent(true)
                .setFullScreenIntent(fullScreenPendingIntent, true)
                .setAutoCancel(true)
                .build()

            nm?.notify(TRIGGER_NOTIFICATION_ID, triggerNotification)

            if (overlayGranted) {
                @Suppress("DEPRECATION")
                val screenWakeLock = context.getSystemService(PowerManager::class.java)?.newWakeLock(
                    PowerManager.FULL_WAKE_LOCK or
                        PowerManager.ACQUIRE_CAUSES_WAKEUP or
                        PowerManager.ON_AFTER_RELEASE,
                    "PrayerAOD:WakeFallback"
                )
                screenWakeLock?.acquire(2_000L)

                val sendOptions = ActivityOptions.makeBasic().apply {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        setPendingIntentBackgroundActivityStartMode(
                            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                        )
                    }
                }.toBundle()
                fullScreenPendingIntent.send(context, 0, null, null, null, null, sendOptions)
            }
        } catch (t: Throwable) {
            AodEventLog.logSync(context, "LAUNCH ERROR: ${t.javaClass.simpleName}: ${t.message}")
        } finally {
            mainHandler.postDelayed({
                runCatching {
                    if (partialWakeLock?.isHeld == true) partialWakeLock?.release()
                }
            }, 1_000L)
        }
    }
}
