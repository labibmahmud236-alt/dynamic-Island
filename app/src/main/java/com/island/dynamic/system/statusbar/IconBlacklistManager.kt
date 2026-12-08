package com.island.dynamic.system.statusbar

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.island.dynamic.BuildConfig
import com.island.dynamic.core.logging.CrashLogger
import com.island.dynamic.data.repository.SettingsRepository
import com.island.dynamic.shizuku.IShellGrantService
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.suspendCancellableCoroutine
import rikka.shizuku.Shizuku
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * Manages Android's hidden `icon_blacklist` Secure setting for true system status bar icon hiding.
 *
 * IMPORTANT ANDROID LIMITATION NOTE:
 * On stock non-rooted Android, apps CANNOT natively delete system status bar icons via normal
 * Overlay/Accessibility permissions alone; standard mode visually covers the top status bar with
 * a matching solid overlay bar. True icon hiding requires `WRITE_SECURE_SETTINGS`, which users
 * can grant via ADB (`adb shell pm grant ...`) or one-tap Shizuku without root.
 */
@Singleton
class IconBlacklistManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val crashLogger: CrashLogger
) {
    companion object {
        // Hide stock icons covered by our custom status bar (clock + all right-side icons)
        private const val CLEAN_BLACKLIST_TOKENS =
            "clock,battery,wifi,mobile,bluetooth,volume,zen,alarm_clock,hotspot,cast,headset,rotate,nfc,vpn,location,airplane,mute,dnd,speakerphone,call_strength,ethernet,data_saver,managed_profile"
    }

    fun hasWriteSecureSettings(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_SECURE_SETTINGS) ==
            PackageManager.PERMISSION_GRANTED

    fun isShizukuInstalled(): Boolean {
        return runCatching {
            context.packageManager.getPackageInfo("moe.shizuku.privileged.api", 0)
            true
        }.getOrDefault(false)
    }

    fun isShizukuRunning(): Boolean = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    fun adbGrantCommand(): String =
        "adb shell pm grant ${context.packageName} android.permission.WRITE_SECURE_SETTINGS"

    suspend fun applyCleanIconBlacklist(): Result<Unit> = runCatching {
        check(hasWriteSecureSettings()) { "WRITE_SECURE_SETTINGS is not granted yet." }
        val existing = Settings.Secure.getString(context.contentResolver, "icon_blacklist")
        settingsRepository.saveOriginalBlacklistIfAbsent(existing)
        val merged = mergeBlacklistTokens(existing, CLEAN_BLACKLIST_TOKENS)
        val ok = Settings.Secure.putString(context.contentResolver, "icon_blacklist", merged)
        check(ok) { "Settings.Secure.putString rejected icon_blacklist update." }
        settingsRepository.update { it.copy(advancedIconBlacklistEnabled = true) }
    }

    suspend fun restoreOriginalIconBlacklist(): Result<Unit> = runCatching {
        if (hasWriteSecureSettings()) {
            val (hasBackup, original) = settingsRepository.popOriginalBlacklist()
            if (hasBackup) {
                Settings.Secure.putString(
                    context.contentResolver,
                    "icon_blacklist",
                    original.ifBlank { null }
                )
            }
        }
        settingsRepository.update { it.copy(advancedIconBlacklistEnabled = false) }
    }

    suspend fun requestGrantViaShizuku(): Result<Boolean> = runCatching {
        check(isShizukuRunning()) { "Shizuku service is not running. Start Shizuku first." }
        if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
            val granted = awaitShizukuPermission()
            check(granted) { "Shizuku permission denied." }
        }
        val ok = executeShizukuGrant()
        check(ok) { "Shizuku pm grant failed." }
        true
    }.onFailure {
        crashLogger.logError("IconBlacklist", "Shizuku grant failed", it)
    }

    private suspend fun awaitShizukuPermission(): Boolean = suspendCancellableCoroutine { cont ->
        val reqCode = 4091
        val listener = object : Shizuku.OnRequestPermissionResultListener {
            override fun onRequestPermissionResult(requestCode: Int, grantResult: Int) {
                if (requestCode == reqCode) {
                    Shizuku.removeRequestPermissionResultListener(this)
                    if (cont.isActive) {
                        cont.resume(grantResult == PackageManager.PERMISSION_GRANTED)
                    }
                }
            }
        }
        Shizuku.addRequestPermissionResultListener(listener)
        cont.invokeOnCancellation { Shizuku.removeRequestPermissionResultListener(listener) }
        Shizuku.requestPermission(reqCode)
    }

    private suspend fun executeShizukuGrant(): Boolean = suspendCancellableCoroutine { cont ->
        val args = Shizuku.UserServiceArgs(
            ComponentName(context, ShizukuShellUserService::class.java)
        )
            .daemon(false)
            .processNameSuffix("shizuku_grant")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)

        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                val remote = IShellGrantService.Stub.asInterface(service)
                val success = runCatching {
                    remote.grantWriteSecureSettings(context.packageName)
                }.getOrDefault(false)
                runCatching { Shizuku.unbindUserService(args, this, true) }
                if (cont.isActive) cont.resume(success)
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                if (cont.isActive) cont.resume(false)
            }
        }

        cont.invokeOnCancellation {
            runCatching { Shizuku.unbindUserService(args, conn, true) }
        }
        Shizuku.bindUserService(args, conn)
    }

    private fun mergeBlacklistTokens(existing: String?, additions: String): String {
        val set = LinkedHashSet<String>()
        existing.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }.forEach { set.add(it) }
        additions.split(',').map { it.trim() }.filter { it.isNotEmpty() }.forEach { set.add(it) }
        return set.joinToString(",")
    }
}
