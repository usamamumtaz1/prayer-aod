package com.prayertimes.aod.service

import android.app.Notification
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.hardware.display.DisplayManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.Display
import androidx.core.content.ContextCompat
import com.prayertimes.aod.data.AodEventLog
import com.prayertimes.aod.data.AodPreferences
import com.prayertimes.aod.data.DisplayPowerMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ActiveNotifIcon(
    val packageName: String,
    val smallIcon: Icon?
)

data class ActiveMediaState(
    val title: String,
    val artist: String,
    val isPlaying: Boolean,
    val albumArt: Bitmap? = null
)

/**
 * System-bound NotificationListenerService.
 * Hosts screen-off monitoring (ACTION_SCREEN_OFF + DisplayManager.DisplayListener)
 * because system-bound services survive OEM background kills better than regular services.
 * Also reads active notification icons and media playback state without storing message text.
 */
class AodNotificationListener : NotificationListenerService() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var mediaSessionManager: MediaSessionManager? = null
    private var trackedController: MediaController? = null

    private var displayManager: DisplayManager? = null
    private var lastDisplayState: Int = Display.STATE_ON
    private var screenMonitoringRegistered = false

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (displayId != Display.DEFAULT_DISPLAY) return
            val state = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.state ?: return
            val wasInteractive = lastDisplayState == Display.STATE_ON
            lastDisplayState = state
            if (wasInteractive && (state == Display.STATE_OFF || state == Display.STATE_DOZE)) {
                AodTrigger.handleScreenOff(this@AodNotificationListener, "DisplayListener")
            }
        }
    }

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    lastDisplayState = Display.STATE_OFF
                    AodTrigger.handleScreenOff(this@AodNotificationListener, "Broadcast")
                }
                Intent.ACTION_USER_PRESENT -> {
                    // Re-arm 20s timeout trigger once the user unlocks the phone
                    AodPreferences.getInstance(this@AodNotificationListener).update {
                        it.copy(suppressNextScreenOff = false, timeoutCooldownUntilMs = 0L)
                    }
                }
            }
        }
    }

    private val sessionListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        updateMediaController(controllers?.firstOrNull())
    }

    private val controllerCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            publishMediaState()
        }

        override fun onMetadataChanged(metadata: MediaMetadata?) {
            publishMediaState()
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        AodEventLog.log(this, "Listener connected")
        registerScreenOffMonitoring()
        refreshIcons()
        setupMediaSessions()
        selfHealIfScreenOff()
    }

    override fun onListenerDisconnected() {
        AodEventLog.log(this, "Listener disconnected")
        unregisterScreenOffMonitoring()
        teardownMediaSessions()
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        refreshIcons()
        if (sbn == null || sbn.packageName == packageName) return
        if ((sbn.notification.flags and Notification.FLAG_ONGOING_EVENT) != 0) return

        val settings = AodPreferences.getInstance(this).settings.value
        val pm = getSystemService(PowerManager::class.java)
        if (pm != null &&
            !pm.isInteractive &&
            settings.aodEnabled &&
            settings.displayPowerMode == DisplayPowerMode.TIMEOUT_20S &&
            settings.isWithinSchedule()
        ) {
            AodEventLog.log(this, "Notif wake (${sbn.packageName})")
            AodTrigger.triggerImmediate(this, "NotifWake")
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        refreshIcons()
    }

    private fun registerScreenOffMonitoring() {
        if (screenMonitoringRegistered) return
        displayManager = getSystemService(DisplayManager::class.java)
        lastDisplayState = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)?.state ?: Display.STATE_ON
        displayManager?.registerDisplayListener(displayListener, mainHandler)

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(
            this,
            screenOffReceiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED
        )
        screenMonitoringRegistered = true
    }

    private fun unregisterScreenOffMonitoring() {
        if (!screenMonitoringRegistered) return
        runCatching { displayManager?.unregisterDisplayListener(displayListener) }
        runCatching { unregisterReceiver(screenOffReceiver) }
        screenMonitoringRegistered = false
    }

    private fun selfHealIfScreenOff() {
        val settings = AodPreferences.getInstance(this).settings.value
        val pm = getSystemService(PowerManager::class.java)
        if (pm != null && !pm.isInteractive && settings.aodEnabled) {
            if (settings.suppressNextScreenOff || System.currentTimeMillis() < settings.timeoutCooldownUntilMs) {
                return
            }
            val now = java.time.LocalTime.now()
            if (!settings.isWithinSchedule(now)) {
                val nowStr = now.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm", java.util.Locale.US))
                AodEventLog.log(this, "Skipped (outside schedule) now=$nowStr window=${settings.formatScheduleWindow()}")
                return
            }
            AodEventLog.log(this, "Self-heal: screen off on listener connect")
            AodTrigger.triggerImmediate(this, "SelfHeal-Listener")
        }
    }

    private fun setupMediaSessions() {
        runCatching {
            val mgr = getSystemService(MediaSessionManager::class.java) ?: return
            mediaSessionManager = mgr
            val cn = ComponentName(this, AodNotificationListener::class.java)
            mgr.addOnActiveSessionsChangedListener(sessionListener, cn)
            updateMediaController(mgr.getActiveSessions(cn).firstOrNull())
        }
    }

    private fun teardownMediaSessions() {
        runCatching {
            mediaSessionManager?.removeOnActiveSessionsChangedListener(sessionListener)
            trackedController?.unregisterCallback(controllerCallback)
        }
        trackedController = null
        activeControllerRef = null
        _activeMedia.value = null
    }

    private fun updateMediaController(controller: MediaController?) {
        trackedController?.unregisterCallback(controllerCallback)
        trackedController = controller
        activeControllerRef = controller
        controller?.registerCallback(controllerCallback)
        publishMediaState()
    }

    private fun publishMediaState() {
        val controller = trackedController
        val playbackState = controller?.playbackState?.state
        val isActive = playbackState == PlaybackState.STATE_PLAYING ||
            playbackState == PlaybackState.STATE_PAUSED ||
            playbackState == PlaybackState.STATE_BUFFERING

        if (controller == null || !isActive) {
            _activeMedia.value = null
            return
        }

        val metadata = controller.metadata
        val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?.takeIf { it.isNotBlank() }
            ?: "Playing Media"
        val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?.takeIf { it.isNotBlank() }
            ?: ""
        val rawArt = metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
        val thumb = rawArt?.let { Bitmap.createScaledBitmap(it, 96, 96, true) }

        _activeMedia.value = ActiveMediaState(
            title = title,
            artist = artist,
            isPlaying = playbackState == PlaybackState.STATE_PLAYING,
            albumArt = thumb
        )
    }

    private fun refreshIcons() {
        val icons = runCatching {
            activeNotifications
                ?.filter { sbn ->
                    sbn.packageName != packageName &&
                        (sbn.notification.flags and Notification.FLAG_ONGOING_EVENT) == 0
                }
                ?.distinctBy { it.packageName }
                ?.take(6)
                ?.map { sbn ->
                    ActiveNotifIcon(
                        packageName = sbn.packageName,
                        smallIcon = sbn.notification.smallIcon
                    )
                }
                ?: emptyList()
        }.getOrDefault(emptyList())

        _activeIcons.value = icons
    }

    companion object {
        private val _activeIcons = MutableStateFlow<List<ActiveNotifIcon>>(emptyList())
        val activeIcons: StateFlow<List<ActiveNotifIcon>> = _activeIcons.asStateFlow()

        private val _activeMedia = MutableStateFlow<ActiveMediaState?>(null)
        val activeMedia: StateFlow<ActiveMediaState?> = _activeMedia.asStateFlow()

        @Volatile
        private var activeControllerRef: MediaController? = null

        fun togglePlayPause() {
            val controller = activeControllerRef ?: return
            val state = controller.playbackState?.state
            if (state == PlaybackState.STATE_PLAYING) {
                controller.transportControls.pause()
            } else {
                controller.transportControls.play()
            }
        }

        fun skipNext() {
            activeControllerRef?.transportControls?.skipToNext()
        }

        fun skipPrevious() {
            activeControllerRef?.transportControls?.skipToPrevious()
        }
    }
}
