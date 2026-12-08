package com.island.dynamic.system.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.os.Build
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import com.island.dynamic.MainActivity
import com.island.dynamic.R
import com.island.dynamic.core.logging.CrashLogger
import com.island.dynamic.data.repository.IslandStateCoordinator
import com.island.dynamic.data.repository.SettingsRepository
import com.island.dynamic.overlay.OverlayWindowHost
import com.island.dynamic.system.accessibility.IslandAccessibilityService
import com.island.dynamic.system.media.MediaSessionMonitor
import com.island.dynamic.system.monitor.SystemMonitorsManager
import com.island.dynamic.system.quickcontrols.QuickControlsController
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class IslandForegroundService : LifecycleService() {

    @Inject lateinit var overlayWindowHost: OverlayWindowHost
    @Inject lateinit var monitorsManager: SystemMonitorsManager
    @Inject lateinit var mediaSessionMonitor: MediaSessionMonitor
    @Inject lateinit var quickControlsController: QuickControlsController
    @Inject lateinit var coordinator: IslandStateCoordinator
    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var crashLogger: CrashLogger

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForegroundSafely()

        monitorsManager.start()
        mediaSessionMonitor.start()
        quickControlsController.attach()
        if (com.island.dynamic.system.notification.IslandNotificationListenerService.isEnabled(this)) {
            runCatching {
                NotificationListenerService.requestRebind(
                    ComponentName(this, com.island.dynamic.system.notification.IslandNotificationListenerService::class.java)
                )
            }
        }

        // Watch accessibility status: if AccessibilityService stops, attach fallback overlay window
        serviceScope.launch {
            coordinator.uiState
                .map { Triple(it.settings.serviceEnabled, it.isAccessibilityActive, it.settings.showOnLockScreen) }
                .distinctUntilChanged()
                .collectLatest { (enabled, a11yActive, _) ->
                    if (!enabled) {
                        overlayWindowHost.detachIfOwner(this@IslandForegroundService)
                        return@collectLatest
                    }
                    if (!a11yActive && Settings.canDrawOverlays(this@IslandForegroundService)) {
                        attachFallbackOverlayIfNeeded()
                    }
                }
        }
        crashLogger.logInfo("FgsService", "Foreground service created")
    }

    private fun attachFallbackOverlayIfNeeded() {
        if (!coordinator.uiState.value.settings.serviceEnabled ||
            coordinator.uiState.value.isAccessibilityActive ||
            !Settings.canDrawOverlays(this)
        ) {
            return
        }
        @Suppress("DEPRECATION")
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_PHONE
        }
        overlayWindowHost.attach(
            hostContext = this,
            windowType = type,
            owner = this
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_STOP -> {
                overlayWindowHost.detachIfOwner(this)
                coordinator.setServiceRunningState(false)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_REFRESH -> {
                monitorsManager.refreshPermissionsDependentMonitors()
                if (!overlayWindowHost.isAttached()) {
                    attachFallbackOverlayIfNeeded()
                } else {
                    overlayWindowHost.refreshCutout()
                }
            }
        }
        return START_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        overlayWindowHost.refreshCutout()
        val isLandscape = newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE
        coordinator.updateStatusBarState { it.copy(isLandscape = isLandscape) }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        quickControlsController.detach()
        mediaSessionMonitor.stop()
        monitorsManager.stop()
        overlayWindowHost.detachIfOwner(this)
        coordinator.setServiceRunningState(false)
        super.onDestroy()
    }

    private fun startForegroundSafely() {
        val notification = buildForegroundNotification()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (t: Throwable) {
            crashLogger.logError("FgsService", "Unable to start foreground service", t)
            stopSelf()
        }
    }

    private fun createNotificationChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.fgs_channel_name),
            NotificationManager.IMPORTANCE_MIN
        ).apply {
            description = getString(R.string.fgs_channel_desc)
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

    private fun buildForegroundNotification(): Notification {
        val launchIntent = Intent(this, MainActivity::class.java)
        val pending = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_island_notification)
            .setContentTitle(getString(R.string.fgs_notification_title))
            .setContentText(getString(R.string.fgs_notification_text))
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setContentIntent(pending)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "dynamic_island_service"
        private const val NOTIFICATION_ID = 1001
        const val ACTION_START = "com.island.dynamic.START"
        const val ACTION_STOP = "com.island.dynamic.STOP"
        const val ACTION_REFRESH = "com.island.dynamic.REFRESH"

        fun start(context: Context) {
            val intent = Intent(context, IslandForegroundService::class.java).apply {
                action = ACTION_START
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun refresh(context: Context) {
            val intent = Intent(context, IslandForegroundService::class.java).apply {
                action = ACTION_REFRESH
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun stop(context: Context) {
            val intent = Intent(context, IslandForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.startService(intent) }
        }

        fun hasRequiredOverlayOrA11y(context: Context): Boolean {
            return Settings.canDrawOverlays(context) || IslandAccessibilityService.isEnabled(context)
        }
    }
}
