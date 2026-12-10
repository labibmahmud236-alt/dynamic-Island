package com.island.dynamic.ui.state

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.island.dynamic.system.accessibility.IslandAccessibilityService
import com.island.dynamic.system.notification.IslandNotificationListenerService

data class PermissionHealth(
    val overlayGranted: Boolean = false,
    val accessibilityGranted: Boolean = false,
    val accessibilityEnabledInSettings: Boolean = false,
    val accessibilityRunning: Boolean = false,
    val notificationListenerGranted: Boolean = false,
    val postNotificationsGranted: Boolean = true,
    val phoneAndCallsGranted: Boolean = false,
    val bluetoothConnectGranted: Boolean = true,
    val writeSettingsGranted: Boolean = false,
    val dndAccessGranted: Boolean = false,
    val batteryOptimizationIgnored: Boolean = false
) {
    val coreGrantedCount: Int
        get() = listOf(
            overlayGranted,
            accessibilityGranted,
            notificationListenerGranted,
            postNotificationsGranted,
            phoneAndCallsGranted,
            bluetoothConnectGranted,
            writeSettingsGranted,
            dndAccessGranted,
            batteryOptimizationIgnored
        ).count { it }

    val totalCount: Int = 9

    val minimumReady: Boolean
        get() = (overlayGranted || accessibilityGranted) && notificationListenerGranted
}

object PermissionHelper {

    fun checkHealth(context: Context): PermissionHealth {
        val nm = context.getSystemService(NotificationManager::class.java)
        val pm = context.getSystemService(PowerManager::class.java)

        val postNotif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        val phoneGranted =
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) ==
                PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.ANSWER_PHONE_CALLS) ==
                PackageManager.PERMISSION_GRANTED

        val btGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        val a11yEnabledInSettings = IslandAccessibilityService.isEnabled(context)
        val a11yRunning = IslandAccessibilityService.isRunning()

        return PermissionHealth(
            overlayGranted = Settings.canDrawOverlays(context),
            accessibilityGranted = a11yEnabledInSettings && a11yRunning,
            accessibilityEnabledInSettings = a11yEnabledInSettings,
            accessibilityRunning = a11yRunning,
            notificationListenerGranted = IslandNotificationListenerService.isEnabled(context),
            postNotificationsGranted = postNotif,
            phoneAndCallsGranted = phoneGranted,
            bluetoothConnectGranted = btGranted,
            writeSettingsGranted = Settings.System.canWrite(context),
            dndAccessGranted = nm?.isNotificationPolicyAccessGranted == true,
            batteryOptimizationIgnored = pm?.isIgnoringBatteryOptimizations(context.packageName) == true
        )
    }

    fun openOverlaySettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    fun openAccessibilitySettings(context: Context) {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    fun openNotificationListenerSettings(context: Context) {
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    fun openWriteSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_WRITE_SETTINGS,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    fun openDndAccessSettings(context: Context) {
        val intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    fun openBatteryOptimizationSettings(context: Context) {
        val requestIntent = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val launched = runCatching {
            context.startActivity(requestIntent)
            true
        }.getOrDefault(false)
        if (!launched) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }

    fun tryOpenOemAutostart(context: Context): Boolean {
        val candidates = listOf(
            Intent().setClassName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
            Intent().setClassName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
            Intent().setClassName("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"),
            Intent().setClassName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
            Intent().setClassName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManagerActivity"),
            Intent().setClassName("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity"),
            Intent().setClassName("com.transsion.phonemaster", "com.cyin.himgr.autostart.AutoStartActivity"),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
        )
        for (intent in candidates) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val ok = runCatching {
                context.startActivity(intent)
                true
            }.getOrDefault(false)
            if (ok) return true
        }
        return false
    }
}
