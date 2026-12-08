package com.island.dynamic.system.notification

import android.app.Notification
import android.app.PendingIntent
import android.app.Person
import android.app.RemoteInput
import android.content.ComponentName
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.LruCache
import androidx.core.app.NotificationCompat
import java.io.ByteArrayOutputStream
import com.island.dynamic.core.logging.CrashLogger
import com.island.dynamic.core.util.Formatters
import com.island.dynamic.data.repository.IslandStateCoordinator
import com.island.dynamic.data.repository.NotificationActionHandle
import com.island.dynamic.data.repository.NotificationRepository
import com.island.dynamic.data.repository.SettingsRepository
import com.island.dynamic.data.repository.SystemBridgeHolder
import com.island.dynamic.domain.model.IslandNotification
import com.island.dynamic.domain.model.LiveActivityItem
import com.island.dynamic.system.media.MediaSessionMonitor
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class IslandNotificationListenerService : NotificationListenerService() {

    @Inject lateinit var coordinator: IslandStateCoordinator
    @Inject lateinit var notificationRepository: NotificationRepository
    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var bridgeHolder: SystemBridgeHolder
    @Inject lateinit var mediaSessionMonitor: MediaSessionMonitor
    @Inject lateinit var crashLogger: CrashLogger

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val appIconCache = LruCache<String, ByteArray>(32)

    override fun onListenerConnected() {
        super.onListenerConnected()
        bridgeHolder.cancelNotificationHandler = { key ->
            runCatching { cancelNotification(key) }
        }
        bridgeHolder.cancelAllNotificationsHandler = {
            runCatching {
                val active = activeNotifications ?: emptyArray()
                for (sbn in active) {
                    if (!sbn.isOngoing && sbn.packageName != packageName) {
                        cancelNotification(sbn.key)
                    }
                }
            }
        }
        mediaSessionMonitor.start()
        crashLogger.logInfo("NotifListener", "NotificationListener connected")

        // Hydrate currently active notifications on connect
        val snapshot = runCatching { activeNotifications?.toList() }.getOrNull().orEmpty()
        serviceScope.launch {
            snapshot.forEach { runCatching { processPosted(it, isInitialHydration = true) } }
        }
    }

    override fun onListenerDisconnected() {
        bridgeHolder.cancelNotificationHandler = null
        bridgeHolder.cancelAllNotificationsHandler = null
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        if (sbn.packageName == packageName) return
        serviceScope.launch {
            runCatching {
                processPosted(sbn, isInitialHydration = false)
            }.onFailure { t ->
                crashLogger.logError("NotifListener", "processPosted failed for ${sbn.packageName}", t)
            }
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn == null) return
        if (sbn.packageName == packageName) return
        runCatching {
            val pkg = sbn.packageName
            val wasTrackedCall = sbn.key == activeCallNotifKey ||
                (activeCallNotifKey == null && sbn.notification?.category == Notification.CATEGORY_CALL)
            if (wasTrackedCall) {
                val replacement = runCatching {
                    activeNotifications?.firstOrNull { other ->
                        other.key != sbn.key && isCallCandidateSbn(other)
                    }
                }.getOrNull()
                if (replacement != null) {
                    serviceScope.launch {
                        runCatching { processPosted(replacement, isInitialHydration = false) }
                    }
                } else {
                    activeCallNotifKey = null
                    bridgeHolder.activeCallAnswerIntent = null
                    bridgeHolder.activeCallDeclineIntent = null
                    bridgeHolder.activeCallIsCellular = false
                    coordinator.removeLiveActivity("call_active")
                }
            }
            if (pkg == "com.google.android.apps.maps") {
                coordinator.removeLiveActivity("nav_active")
            }
            if (isRideOrDeliveryPackage(pkg)) {
                coordinator.removeLiveActivity("ride_active")
            }
            coordinator.onNotificationRemoved(sbn.key)
        }.onFailure { t ->
            crashLogger.logError("NotifListener", "onNotificationRemoved failed", t)
        }
    }

    @Volatile
    private var activeCallNotifKey: String? = null

    override fun onDestroy() {
        bridgeHolder.cancelNotificationHandler = null
        bridgeHolder.cancelAllNotificationsHandler = null
        serviceScope.cancel()
        super.onDestroy()
    }

    private suspend fun processPosted(sbn: StatusBarNotification, isInitialHydration: Boolean) {
        val notif = sbn.notification ?: return
        val pkg = sbn.packageName ?: return
        val extras = notif.extras ?: Bundle.EMPTY
        val templateHint = extras.getString(Notification.EXTRA_TEMPLATE).orEmpty()
        val isExplicitCallHint = notif.category == Notification.CATEGORY_CALL ||
            templateHint.contains("CallStyle", ignoreCase = true)

        // Ignore group summary ONLY if an active non-summary child notification exists OR it carries no text
        val isGroupSummary = (notif.flags and Notification.FLAG_GROUP_SUMMARY) != 0
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
        val normalText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty()
        val inboxFirstLine = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            ?.mapNotNull { it?.toString()?.trim()?.takeIf { s -> s.isNotEmpty() } }
            ?.takeLast(2)
            ?.joinToString(" • ")
            .orEmpty()
        val bodyText = (bigText?.takeIf { it.isNotBlank() } ?: normalText)
            .ifBlank { inboxFirstLine }
            .ifBlank { subText }

        if (isGroupSummary && !isExplicitCallHint) {
            val hasChildInGroup = runCatching {
                activeNotifications?.any { other ->
                    other.key != sbn.key &&
                        other.packageName == pkg &&
                        other.groupKey == sbn.groupKey &&
                        (other.notification.flags and Notification.FLAG_GROUP_SUMMARY) == 0
                }
            }.getOrNull() ?: false
            if (hasChildInGroup || (title.isBlank() && bodyText.isBlank())) {
                return
            }
        }

        val settings = settingsRepository.getCurrent()
        val rule = notificationRepository.getAppRule(pkg)

        if (rule != null && (!rule.enabledForIsland || rule.isIgnored)) {
            return
        }

        // Keyword filter check
        val combinedLower = "$title $bodyText".lowercase()
        if (settings.ignoredKeywords.any { kw -> kw.isNotBlank() && combinedLower.contains(kw.trim().lowercase()) }) {
            return
        }

        val appName = resolveAppName(pkg)

        // Check incoming / ongoing calls first (covers CATEGORY_CALL, CallStyle, OEM dialers & VoIP)
        if (handleCallNotification(sbn, notif, pkg, appName, title, bodyText, extras)) {
            return
        }

        // Check special live activities (Maps Nav, Ride/Delivery)
        if (handleSpecialLiveActivities(sbn, notif, pkg, appName, title, bodyText, extras)) {
            if (notif.category == Notification.CATEGORY_CALL) return
        }

        // Skip pure media transport notifications since MediaSessionMonitor handles media cleanly
        if (notif.category == Notification.CATEGORY_TRANSPORT &&
            extras.containsKey(Notification.EXTRA_MEDIA_SESSION)
        ) {
            return
        }

        // Extract MessagingStyle messages if present
        val messagingStyle = runCatching {
            NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notif)
        }.getOrNull()

        val messageList = messagingStyle?.messages?.takeLast(4)?.mapNotNull { msg ->
            val sender = msg.person?.name?.toString()?.takeIf { it.isNotBlank() }
            val text = msg.text?.toString().orEmpty()
            if (text.isBlank()) null else if (sender != null) "$sender: $text" else text
        }.orEmpty()

        val msgCount = messagingStyle?.messages?.size ?: 1
        val senderName = messagingStyle?.messages?.lastOrNull()?.person?.name?.toString().orEmpty()
            .ifBlank { title }

        val otpCode = Formatters.extractOtpCode(title, bodyText)
        val (replyIntent, remoteInputs) = extractInlineReply(notif)
        val appIconBytes = resolveAppIconBytes(pkg, notif)
        val largeIconBytes = resolveLargeIconBytes(notif)

        val hideContent = settings.hideNotificationContent || (rule?.hideContent == true)

        val islandNotif = IslandNotification(
            key = sbn.key,
            packageName = pkg,
            appName = appName,
            title = title.ifBlank { appName },
            text = bodyText,
            senderName = senderName,
            messageCount = msgCount,
            latestMessages = messageList,
            timestampMs = sbn.postTime,
            groupKey = sbn.groupKey ?: pkg,
            isOngoing = sbn.isOngoing,
            isMessaging = messagingStyle != null || notif.category == Notification.CATEGORY_MESSAGE,
            otpCode = otpCode,
            hasReplyAction = replyIntent != null && !remoteInputs.isNullOrEmpty(),
            accentColorArgb = rule?.customAccentColorArgb,
            hideContent = hideContent,
            appIconBytes = appIconBytes,
            largeIconBytes = largeIconBytes
        )

        val actionHandle = NotificationActionHandle(
            contentIntent = notif.contentIntent,
            replyPendingIntent = replyIntent,
            remoteInputs = remoteInputs
        )

        if (isInitialHydration) {
            notificationRepository.upsertNotification(islandNotif, actionHandle, recordHistory = false)
        } else {
            val silent = rule?.isSilent == true || (notif.flags and Notification.FLAG_ONLY_ALERT_ONCE) != 0 && sbn.isOngoing
            coordinator.onNotificationPosted(
                notification = islandNotif,
                actionHandle = actionHandle,
                isSilentRule = silent
            )

            // Optional heads-up suppression attempt:
            // Android does NOT expose a public API for third-party NotificationListenerServices to
            // suppress ONLY the system heads-up popup while keeping the notification visible in the
            // shade. `snoozeNotification(key, duration)` temporarily hides it from the shade too.
            // Only apply for non-ongoing notifications when explicitly enabled by the user.
            if (settings.hideSystemHeadsUp && !sbn.isOngoing && notif.category != Notification.CATEGORY_CALL) {
                runCatching { snoozeNotification(sbn.key, 4_000L) }
            }
        }
    }

    private fun handleCallNotification(
        sbn: StatusBarNotification,
        notif: Notification,
        pkg: String,
        appName: String,
        title: String,
        body: String,
        extras: Bundle
    ): Boolean {
        val isCallCategory = notif.category == Notification.CATEGORY_CALL
        val template = extras.getString(Notification.EXTRA_TEMPLATE).orEmpty()
        val isCallStyle = template.contains("CallStyle", ignoreCase = true)
        val isDialerPkg = isCellularDialerPackage(pkg)

        val (answerIntent, declineIntent) = extractCallActions(notif, extras)
        val callType = extras.getInt("android.callType", -1)
        val audioMode = runCatching { getSystemService(AudioManager::class.java)?.mode }.getOrNull()
        val isRingtoneOrInCall = audioMode == AudioManager.MODE_RINGTONE ||
            audioMode == AudioManager.MODE_IN_CALL ||
            audioMode == AudioManager.MODE_IN_COMMUNICATION

        val hasLiveCallSignals = sbn.isOngoing ||
            notif.fullScreenIntent != null ||
            answerIntent != null ||
            declineIntent != null ||
            callType == 1 ||
            callType == 2 ||
            (isDialerPkg && isRingtoneOrInCall)

        val isCallNotification = when {
            isCallStyle && hasLiveCallSignals -> true
            isCallCategory && hasLiveCallSignals -> true
            isDialerPkg && hasLiveCallSignals -> true
            answerIntent != null && declineIntent != null -> true
            else -> false
        }
        if (!isCallNotification) return false

        val callPerson = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            safeParcelable<Person>(extras, "android.callPerson")
        } else {
            null
        }
        val compatPersonBundle = if (callPerson == null) {
            safeParcelable<Bundle>(extras, "android.callPerson")
                ?: safeParcelable<Bundle>(extras, "android.callPersonCompat")
        } else {
            null
        }
        val personName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && callPerson != null) {
            callPerson.name?.toString()?.trim()?.takeIf { it.isNotBlank() }
        } else {
            compatPersonBundle?.getCharSequence("name")?.toString()?.trim()?.takeIf { it.isNotBlank() }
        }
        val callerName = (personName ?: title.takeIf { it.isNotBlank() } ?: appName).trim()
        val sub = body.trim().ifBlank { appName }
        val callerNumber = if (sub.equals(callerName, ignoreCase = true)) appName else sub

        val personPhotoBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            loadIconBytes(callPerson?.icon)
        } else {
            null
        }
        val photoBytes = personPhotoBytes ?: resolveLargeIconBytes(notif)

        val isRingtone = audioMode == AudioManager.MODE_RINGTONE
        val hasIncomingTextHint = body.contains("incoming", ignoreCase = true) ||
            title.contains("incoming", ignoreCase = true)
        val isOngoingCall = when {
            callType == 2 -> true
            callType == 1 || callType == 3 -> false
            answerIntent != null -> false
            notif.fullScreenIntent != null -> false
            hasIncomingTextHint -> false
            else -> sbn.isOngoing && !isRingtone
        }
        val isIncoming = !isOngoingCall

        val prevCall = coordinator.uiState.value.primaryActivity as? LiveActivityItem.CallActivity
        if (prevCall != null &&
            prevCall.isIncoming &&
            isOngoingCall &&
            callType != 2 &&
            activeCallNotifKey != null &&
            sbn.key != activeCallNotifKey
        ) {
            // Do not let a secondary foreground-service notification clobber an active ringing call
            return true
        }

        activeCallNotifKey = sbn.key
        bridgeHolder.activeCallAnswerIntent = answerIntent
        bridgeHolder.activeCallDeclineIntent = declineIntent
        bridgeHolder.activeCallIsCellular = isDialerPkg

        val startedAt = if (prevCall != null && prevCall.isOngoing && isOngoingCall) {
            prevCall.startedAtMs
        } else {
            System.currentTimeMillis()
        }

        crashLogger.logInfo(
            "CallDetect",
            "pkg=$pkg incoming=$isIncoming ongoing=$isOngoingCall callType=$callType ans=${answerIntent != null} dec=${declineIntent != null}"
        )

        coordinator.upsertLiveActivity(
            LiveActivityItem.CallActivity(
                callerName = callerName,
                callerNumber = callerNumber,
                isIncoming = isIncoming,
                isOngoing = isOngoingCall,
                startedAtMs = startedAt,
                photoBytes = photoBytes ?: prevCall?.photoBytes
            ),
            autoExpandBanner = isIncoming
        )
        if (prevCall?.isIncoming == true && isOngoingCall) {
            coordinator.collapseToCompactOrIdle()
        }
        return true
    }

    private fun isCallCandidateSbn(sbn: StatusBarNotification): Boolean {
        val notif = sbn.notification ?: return false
        val extras = notif.extras ?: Bundle.EMPTY
        val template = extras.getString(Notification.EXTRA_TEMPLATE).orEmpty()
        val (ans, dec) = extractCallActions(notif, extras)
        return (notif.category == Notification.CATEGORY_CALL || template.contains("CallStyle", true)) &&
            (sbn.isOngoing || notif.fullScreenIntent != null || ans != null || dec != null)
    }

    private inline fun <reified T> safeParcelable(extras: Bundle, key: String): T? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                extras.getParcelable(key, T::class.java)
            } else {
                @Suppress("DEPRECATION")
                extras.get(key) as? T
            }
        }.getOrNull()
    }

    private fun extractCallActions(
        notif: Notification,
        extras: Bundle
    ): Pair<PendingIntent?, PendingIntent?> {
        var answerIntent: PendingIntent? = safeParcelable(extras, "android.answerIntent")
        var declineIntent: PendingIntent? = safeParcelable<PendingIntent>(extras, "android.declineIntent")
            ?: safeParcelable<PendingIntent>(extras, "android.hangUpIntent")

        val actions = notif.actions.orEmpty()
        for (action in actions) {
            val intent = action.actionIntent ?: continue
            val label = action.title?.toString()?.lowercase()?.trim().orEmpty()
            if (answerIntent == null && (
                    label.contains("answer") ||
                        label.contains("accept") ||
                        label.contains("pick") ||
                        label.contains("receive") ||
                        label.contains("join") ||
                        label.contains("উত্তর") ||
                        label.contains("রিসিভ") ||
                        label.contains("গ্রহণ")
                    )
            ) {
                answerIntent = intent
            } else if (declineIntent == null && (
                    label.contains("decline") ||
                        label.contains("reject") ||
                        label.contains("dismiss") ||
                        label.contains("hang") ||
                        label.contains("end") ||
                        label.contains("ignore") ||
                        label.contains("cut") ||
                        label.contains("কাট") ||
                        label.contains("বাতিল") ||
                        label.contains("প্রত্যাখ্যান")
                    )
            ) {
                declineIntent = intent
            }
        }
        return answerIntent to declineIntent
    }

    private fun isCellularDialerPackage(pkg: String): Boolean {
        val lower = pkg.lowercase()
        return lower == "com.android.incallui" ||
            lower == "com.miui.incallui" ||
            lower == "com.google.android.dialer" ||
            lower == "com.android.dialer" ||
            lower == "com.samsung.android.incallui" ||
            lower == "com.android.server.telecom" ||
            lower == "com.oneplus.dialer" ||
            lower == "com.coloros.incallui" ||
            lower == "com.oppo.incallui" ||
            lower == "com.vivo.incallui" ||
            lower.endsWith(".incallui")
    }

    private fun loadIconBytes(icon: Icon?): ByteArray? {
        if (icon == null) return null
        return runCatching {
            val drawable = icon.loadDrawable(this) ?: return null
            val targetSize = 128
            val w = drawable.intrinsicWidth.coerceIn(48, targetSize)
            val h = drawable.intrinsicHeight.coerceIn(48, targetSize)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            drawable.setBounds(0, 0, w, h)
            drawable.draw(canvas)
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.PNG, 90, out)
            out.toByteArray()
        }.getOrNull()
    }

    private fun handleSpecialLiveActivities(
        sbn: StatusBarNotification,
        notif: Notification,
        pkg: String,
        appName: String,
        title: String,
        body: String,
        extras: Bundle
    ): Boolean {
        if (notif.category == Notification.CATEGORY_CALL) {
            val isIncoming = notif.fullScreenIntent != null ||
                body.contains("incoming", ignoreCase = true) ||
                title.contains("incoming", ignoreCase = true)
            val isOngoingCall = sbn.isOngoing && !isIncoming
            coordinator.upsertLiveActivity(
                LiveActivityItem.CallActivity(
                    callerName = title.ifBlank { "Call" },
                    callerNumber = body,
                    isIncoming = isIncoming,
                    isOngoing = isOngoingCall,
                    startedAtMs = sbn.postTime,
                    photoBytes = resolveLargeIconBytes(notif)
                ),
                autoExpandBanner = isIncoming
            )
            return true
        }

        if (pkg == "com.google.android.apps.maps" && sbn.isOngoing) {
            val sub = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty()
            coordinator.upsertLiveActivity(
                LiveActivityItem.NavigationActivity(
                    appName = appName,
                    instruction = title.ifBlank { "Navigating" },
                    distanceText = body.substringBefore("•").trim().ifBlank { "" },
                    etaText = sub.ifBlank { body },
                    progressFraction = extractProgress(extras)
                )
            )
            return true
        }

        if (isRideOrDeliveryPackage(pkg) && sbn.isOngoing) {
            coordinator.upsertLiveActivity(
                LiveActivityItem.RideDeliveryActivity(
                    appName = appName,
                    statusTitle = title.ifBlank { appName },
                    etaText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty(),
                    stageLabel = body,
                    progressFraction = extractProgress(extras).takeIf { it > 0f } ?: 0.5f
                )
            )
            return true
        }

        return false
    }

    private fun extractProgress(extras: Bundle): Float {
        val max = extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0)
        val cur = extras.getInt(Notification.EXTRA_PROGRESS, 0)
        return if (max > 0) (cur.toFloat() / max.toFloat()).coerceIn(0f, 1f) else 0f
    }

    private fun isRideOrDeliveryPackage(pkg: String): Boolean {
        return pkg.contains("uber") || pkg.contains("pathao") || pkg.contains("foodpanda") ||
            pkg.contains("grab") || pkg.contains("doordash") || pkg.contains("lyft") ||
            pkg.contains("bolt") || pkg.contains("chaldal")
    }

    private fun extractInlineReply(notif: Notification): Pair<PendingIntent?, Array<RemoteInput>?> {
        val actions = notif.actions ?: return null to null
        for (action in actions) {
            val inputs = action.remoteInputs
            if (!inputs.isNullOrEmpty() && action.actionIntent != null) {
                return action.actionIntent to inputs
            }
        }
        return null to null
    }

    private fun resolveAppName(pkg: String): String {
        return runCatching {
            val ai = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                packageManager.getApplicationInfo(pkg, 0)
            }
            packageManager.getApplicationLabel(ai).toString()
        }.getOrDefault(pkg)
    }

    private fun resolveAppIconBytes(pkg: String, notif: Notification): ByteArray? {
        appIconCache.get(pkg)?.let { return it }
        val smallIconDrawable = runCatching {
            notif.smallIcon?.loadDrawable(this)
        }.getOrNull()
        val appDrawable = runCatching {
            packageManager.getApplicationIcon(pkg)
        }.getOrNull()
        val bytes = Formatters.drawableToCompressedBytes(appDrawable ?: smallIconDrawable, maxDimensionPx = 72)
        if (bytes != null) {
            appIconCache.put(pkg, bytes)
        }
        return bytes
    }

    private fun resolveLargeIconBytes(notif: Notification): ByteArray? {
        val icon: Icon? = notif.getLargeIcon()
        val drawable = runCatching { icon?.loadDrawable(this) }.getOrNull() ?: return null
        return Formatters.drawableToCompressedBytes(drawable, maxDimensionPx = 96)
    }

    companion object {
        fun isEnabled(context: android.content.Context): Boolean {
            val cn = ComponentName(context, IslandNotificationListenerService::class.java)
            val flat = android.provider.Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ).orEmpty()
            return flat.split(':').any { ComponentName.unflattenFromString(it) == cn }
        }
    }
}
