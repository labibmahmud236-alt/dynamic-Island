package com.island.dynamic.data.repository

import android.app.PendingIntent
import android.app.RemoteInput
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import com.island.dynamic.core.logging.CrashLogger
import com.island.dynamic.data.local.db.AppRuleDao
import com.island.dynamic.data.local.db.AppRuleEntity
import com.island.dynamic.data.local.db.NotificationHistoryDao
import com.island.dynamic.data.local.db.NotificationHistoryEntity
import com.island.dynamic.domain.model.AppRule
import com.island.dynamic.domain.model.InstalledAppInfo
import com.island.dynamic.domain.model.IslandNotification
import com.island.dynamic.domain.model.NotificationHistoryItem
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

data class NotificationActionHandle(
    val contentIntent: PendingIntent?,
    val replyPendingIntent: PendingIntent?,
    val remoteInputs: Array<RemoteInput>?
)

@Singleton
class NotificationRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val historyDao: NotificationHistoryDao,
    private val appRuleDao: AppRuleDao,
    private val bridgeHolder: SystemBridgeHolder,
    private val crashLogger: CrashLogger
) {
    private val actionHandles = ConcurrentHashMap<String, NotificationActionHandle>()
    private val appRuleCache = ConcurrentHashMap<String, AppRule>()
    @Volatile
    private var rulesCacheWarm = false

    private val _activeNotifications = MutableStateFlow<List<IslandNotification>>(emptyList())
    val activeNotifications: StateFlow<List<IslandNotification>> = _activeNotifications.asStateFlow()

    val historyFlow: Flow<List<NotificationHistoryItem>> = historyDao.observeRecent(250).map { list ->
        list.map { entity ->
            NotificationHistoryItem(
                id = entity.id,
                packageName = entity.packageName,
                appName = entity.appName,
                title = entity.title,
                text = entity.text,
                senderName = entity.senderName,
                timestampMs = entity.timestampMs,
                otpCode = entity.otpCode
            )
        }
    }

    val appRulesFlow: Flow<Map<String, AppRule>> = appRuleDao.observeAll().map { entities ->
        val mapped = entities.associate { entity ->
            entity.packageName to AppRule(
                packageName = entity.packageName,
                appName = entity.appName,
                enabledForIsland = entity.enabledForIsland,
                isPriority = entity.isPriority,
                isSilent = entity.isSilent,
                isIgnored = entity.isIgnored,
                hideContent = entity.hideContent,
                customAccentColorArgb = entity.customAccentColorArgb
            )
        }
        appRuleCache.clear()
        appRuleCache.putAll(mapped)
        rulesCacheWarm = true
        mapped
    }

    suspend fun getAppRule(packageName: String): AppRule? {
        if (rulesCacheWarm) {
            return appRuleCache[packageName]
        }
        val e = appRuleDao.getByPackage(packageName) ?: return null
        val rule = AppRule(
            packageName = e.packageName,
            appName = e.appName,
            enabledForIsland = e.enabledForIsland,
            isPriority = e.isPriority,
            isSilent = e.isSilent,
            isIgnored = e.isIgnored,
            hideContent = e.hideContent,
            customAccentColorArgb = e.customAccentColorArgb
        )
        appRuleCache[packageName] = rule
        return rule
    }

    suspend fun saveAppRule(rule: AppRule) {
        appRuleCache[rule.packageName] = rule
        appRuleDao.upsert(
            AppRuleEntity(
                packageName = rule.packageName,
                appName = rule.appName,
                enabledForIsland = rule.enabledForIsland,
                isPriority = rule.isPriority,
                isSilent = rule.isSilent,
                isIgnored = rule.isIgnored,
                hideContent = rule.hideContent,
                customAccentColorArgb = rule.customAccentColorArgb
            )
        )
    }

    suspend fun upsertNotification(
        notification: IslandNotification,
        actionHandle: NotificationActionHandle?,
        recordHistory: Boolean = true
    ) {
        if (actionHandle != null) {
            val prev = actionHandles[notification.key]
            actionHandles[notification.key] = NotificationActionHandle(
                contentIntent = actionHandle.contentIntent ?: prev?.contentIntent,
                replyPendingIntent = actionHandle.replyPendingIntent ?: prev?.replyPendingIntent,
                remoteInputs = actionHandle.remoteInputs ?: prev?.remoteInputs
            )
        }

        _activeNotifications.update { current ->
            val filtered = current.filterNot { it.key == notification.key }
            (listOf(notification) + filtered)
                .sortedByDescending { it.timestampMs }
                .take(40)
        }

        if (recordHistory) {
            runCatching {
                historyDao.insert(
                    NotificationHistoryEntity(
                        packageName = notification.packageName,
                        appName = notification.appName,
                        title = notification.title,
                        text = notification.text,
                        senderName = notification.senderName,
                        timestampMs = notification.timestampMs,
                        otpCode = notification.otpCode
                    )
                )
                historyDao.trimOldEntries(500)
            }.onFailure {
                crashLogger.logError("NotifRepo", "Failed to save notification history", it)
            }
        }
    }

    fun removeNotification(key: String, cancelOnSystem: Boolean) {
        actionHandles.remove(key)
        _activeNotifications.update { list -> list.filterNot { it.key == key } }
        if (cancelOnSystem) {
            bridgeHolder.cancelNotificationHandler?.invoke(key)
        }
    }

    fun clearAllActive(cancelOnSystem: Boolean) {
        val currentKeys = _activeNotifications.value
            .filterNot { it.isOngoing }
            .map { it.key }
            .toSet()
        currentKeys.forEach { actionHandles.remove(it) }
        _activeNotifications.update { list -> list.filter { it.isOngoing } }
        if (cancelOnSystem) {
            bridgeHolder.cancelAllNotificationsHandler?.invoke()
        }
    }

    suspend fun clearHistory() {
        historyDao.clearAll()
    }

    fun launchNotificationIntent(key: String): Boolean {
        val optionsBundle = buildAllowBgLaunchBundle()
        val pending = actionHandles[key]?.contentIntent
        if (pending != null) {
            val sent = runCatching {
                pending.send(context, 0, null, null, null, null, optionsBundle)
                true
            }.onFailure {
                crashLogger.logError("NotifRepo", "PendingIntent send failed", it)
            }.getOrDefault(false)
            if (sent) return true
        }
        val pkg = _activeNotifications.value.firstOrNull { it.key == key }?.packageName
            ?: return false
        return runCatching {
            val launch = context.packageManager.getLaunchIntentForPackage(pkg)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            } ?: return false
            context.startActivity(launch, optionsBundle)
            true
        }.onFailure {
            crashLogger.logError("NotifRepo", "Fallback package launch failed for $pkg", it)
        }.getOrDefault(false)
    }

    fun sendInlineReply(key: String, message: String): Boolean {
        val trimmed = message.trim()
        if (trimmed.isEmpty()) return false
        val handle = actionHandles[key] ?: return false
        val replyIntent = handle.replyPendingIntent ?: return false
        val remoteInputs = handle.remoteInputs ?: return false
        if (remoteInputs.isEmpty()) return false

        return runCatching {
            val results = Bundle()
            for (input in remoteInputs) {
                results.putCharSequence(input.resultKey, trimmed)
            }
            val fillInIntent = Intent()
            RemoteInput.addResultsToIntent(remoteInputs, fillInIntent, results)
            replyIntent.send(context, 0, fillInIntent, null, null, null, buildAllowBgLaunchBundle())
            true
        }.getOrElse {
            crashLogger.logError("NotifRepo", "Inline RemoteInput reply failed", it)
            false
        }
    }

    private fun buildAllowBgLaunchBundle(): Bundle? {
        val options = android.app.ActivityOptions.makeBasic()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            options.setPendingIntentBackgroundActivityStartMode(
                android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
            )
        }
        return options.toBundle()
    }

    fun copyOtpToClipboard(otpCode: String): Boolean {
        return runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                ?: return false
            cm.setPrimaryClip(ClipData.newPlainText("OTP Code", otpCode))
            true
        }.getOrDefault(false)
    }

    suspend fun getInstalledApps(includeSystemApps: Boolean = false): List<InstalledAppInfo> =
        withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val apps = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledApplications(0)
            }
            apps.mapNotNull { info ->
                if (info.packageName == context.packageName) return@mapNotNull null
                val isSys = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                if (!includeSystemApps && isSys && pm.getLaunchIntentForPackage(info.packageName) == null) {
                    return@mapNotNull null
                }
                val label = runCatching { pm.getApplicationLabel(info).toString() }
                    .getOrDefault(info.packageName)
                InstalledAppInfo(
                    packageName = info.packageName,
                    appName = label,
                    isSystemApp = isSys
                )
            }.sortedBy { it.appName.lowercase() }
        }
}
