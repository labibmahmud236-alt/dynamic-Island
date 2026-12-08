package com.island.dynamic.system.monitor

import android.Manifest
import android.app.KeyguardManager
import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.hardware.camera2.CameraManager
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.telephony.PhoneStateListener
import android.telephony.SignalStrength
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import android.telephony.TelephonyCallback
import android.telephony.TelephonyDisplayInfo
import android.telephony.TelephonyManager
import android.text.format.DateFormat
import android.view.Display
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import com.island.dynamic.core.logging.CrashLogger
import com.island.dynamic.core.util.Formatters
import com.island.dynamic.data.repository.IslandStateCoordinator
import com.island.dynamic.data.repository.SettingsRepository
import com.island.dynamic.domain.model.LiveActivityItem
import com.island.dynamic.domain.model.SimSignalInfo
import com.island.dynamic.domain.model.SystemEventType
import com.island.dynamic.domain.model.TimeFormatMode
import com.island.dynamic.system.statusbar.StatusBarColorResolver
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SystemMonitorsManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val coordinator: IslandStateCoordinator,
    private val settingsRepository: SettingsRepository,
    private val colorResolver: StatusBarColorResolver,
    private val crashLogger: CrashLogger
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var started = false
    private var settingsJob: Job? = null
    private var trafficJob: Job? = null
    private var lastChargingState: Boolean? = null
    private var lastChargingPercent: Int = -1
    private var lastChargingFast: Boolean? = null
    private var lastLowBatteryAlertPercent: Int = -1
    private var lastWifiConnected: Boolean? = null

    private val simSignals = ConcurrentHashMap<Int, SimSignalInfo>()
    private val registeredSubListeners = mutableListOf<Pair<TelephonyManager, Any>>()

    private val connectivityManager by lazy { context.getSystemService(ConnectivityManager::class.java) }
    private val wifiManager by lazy { context.applicationContext.getSystemService(WifiManager::class.java) }
    private val audioManager by lazy { context.getSystemService(AudioManager::class.java) }
    private val notificationManager by lazy { context.getSystemService(NotificationManager::class.java) }
    private val cameraManager by lazy { context.getSystemService(CameraManager::class.java) }
    private val displayManager by lazy { context.getSystemService(DisplayManager::class.java) }
    private val keyguardManager by lazy { context.getSystemService(KeyguardManager::class.java) }
    private val bluetoothManager by lazy { context.getSystemService(BluetoothManager::class.java) }

    private val systemReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_TIME_TICK,
                Intent.ACTION_TIME_CHANGED,
                Intent.ACTION_TIMEZONE_CHANGED -> updateClock()

                Intent.ACTION_CONFIGURATION_CHANGED -> refreshSystemBarAppearance()

                Intent.ACTION_BATTERY_CHANGED -> handleBatteryIntent(intent)

                Intent.ACTION_SCREEN_ON -> {
                    coordinator.updateStatusBarState {
                        it.copy(
                            isScreenOn = true,
                            isDeviceLocked = keyguardManager?.isKeyguardLocked == true
                        )
                    }
                    updateClock()
                    ensureNetworkSpeedLoop()
                }

                Intent.ACTION_SCREEN_OFF -> {
                    coordinator.updateStatusBarState {
                        it.copy(isScreenOn = false, isDeviceLocked = true)
                    }
                    trafficJob?.cancel()
                    trafficJob = null
                }

                Intent.ACTION_USER_PRESENT -> {
                    coordinator.updateStatusBarState {
                        it.copy(isScreenOn = true, isDeviceLocked = false)
                    }
                    ensureNetworkSpeedLoop()
                }

                AudioManager.RINGER_MODE_CHANGED_ACTION -> handleRingerModeChange()

                "android.media.VOLUME_CHANGED_ACTION" -> handleVolumeChanged(intent)

                NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED -> handleDndChanged()

                Intent.ACTION_AIRPLANE_MODE_CHANGED -> {
                    val enabled = intent.getBooleanExtra("state", false)
                    coordinator.updateQuickControlsState { it.copy(airplaneModeOn = enabled) }
                    coordinator.postTransientSystemEvent(
                        SystemEventType.AIRPLANE_MODE,
                        "Airplane Mode",
                        if (enabled) "Enabled" else "Disabled"
                    )
                }

                "android.net.wifi.WIFI_AP_STATE_CHANGED" -> {
                    val apState = intent.getIntExtra("wifi_state", 11)
                    val enabled = apState == 13 // WIFI_AP_STATE_ENABLED
                    coordinator.updateQuickControlsState { it.copy(hotspotEnabled = enabled) }
                    if (enabled) {
                        coordinator.postTransientSystemEvent(
                            SystemEventType.HOTSPOT,
                            "Mobile Hotspot",
                            "Active"
                        )
                    }
                }

                WifiManager.WIFI_STATE_CHANGED_ACTION -> {
                    val state = intent.getIntExtra(WifiManager.EXTRA_WIFI_STATE, WifiManager.WIFI_STATE_UNKNOWN)
                    val enabled = state == WifiManager.WIFI_STATE_ENABLED
                    coordinator.updateQuickControlsState { it.copy(wifiEnabled = enabled) }
                }

                WifiManager.RSSI_CHANGED_ACTION -> refreshWifiSignal()

                BluetoothAdapter.ACTION_STATE_CHANGED -> refreshBluetoothToggle()

                BluetoothDevice.ACTION_ACL_CONNECTED -> handleBluetoothDeviceConnected(intent)

                "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED" -> handleBluetoothBatteryChanged(intent)
            }
        }
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            refreshWifiSignal()
        }

        override fun onLost(network: Network) {
            refreshWifiSignal()
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            val isWifi = networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
            val level = if (isWifi) {
                val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    networkCapabilities.transportInfo as? WifiInfo
                } else {
                    null
                }
                val rssi = info?.rssi ?: @Suppress("DEPRECATION") (wifiManager?.connectionInfo?.rssi ?: -127)
                computeWifiBars(rssi)
            } else {
                0
            }
            applyWifiState(isWifi, level)
        }
    }

    private val torchCallback = object : CameraManager.TorchCallback() {
        private var lastTorchState: Boolean? = null
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId == "0" || enabled) {
                coordinator.updateQuickControlsState { it.copy(flashlightOn = enabled) }
                if (lastTorchState != null && lastTorchState != enabled) {
                    coordinator.postTransientSystemEvent(
                        SystemEventType.FLASHLIGHT,
                        "Flashlight",
                        if (enabled) "On" else "Off"
                    )
                }
                lastTorchState = enabled
            }
        }
    }

    private val cameraAvailabilityCallback = object : CameraManager.AvailabilityCallback() {
        private val busyCameras = ConcurrentHashMap.newKeySet<String>()
        override fun onCameraUnavailable(cameraId: String) {
            busyCameras.add(cameraId)
            coordinator.updatePrivacyIndicator { it.copy(cameraActive = busyCameras.isNotEmpty()) }
        }

        override fun onCameraAvailable(cameraId: String) {
            busyCameras.remove(cameraId)
            coordinator.updatePrivacyIndicator { it.copy(cameraActive = busyCameras.isNotEmpty()) }
        }
    }

    private val audioRecordingCallback = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>?) {
            val micInUse = !configs.isNullOrEmpty()
            coordinator.updatePrivacyIndicator { it.copy(micActive = micInUse) }
        }
    }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = checkVirtualDisplaysForRecording()
        override fun onDisplayRemoved(displayId: Int) = checkVirtualDisplaysForRecording()
        override fun onDisplayChanged(displayId: Int) = Unit // Avoid Binder IPC on adaptive refresh-rate switches
    }

    private val settingsObserver = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) {
            refreshRotationAndBrightness()
        }
    }

    fun start() {
        if (started) return
        started = true

        settingsJob?.cancel()
        settingsJob = scope.launch {
            settingsRepository.settingsFlow.collectLatest {
                updateClock()
                ensureNetworkSpeedLoop()
            }
        }

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_CONFIGURATION_CHANGED)
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
            addAction("android.media.VOLUME_CHANGED_ACTION")
            addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)
            addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED)
            addAction("android.net.wifi.WIFI_AP_STATE_CHANGED")
            addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
            addAction(WifiManager.RSSI_CHANGED_ACTION)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction("android.bluetooth.device.action.BATTERY_LEVEL_CHANGED")
        }

        ContextCompat.registerReceiver(
            context,
            systemReceiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED
        )

        runCatching { connectivityManager?.registerDefaultNetworkCallback(networkCallback) }
        runCatching { cameraManager?.registerTorchCallback(torchCallback, mainHandler) }
        runCatching { cameraManager?.registerAvailabilityCallback(cameraAvailabilityCallback, mainHandler) }
        runCatching { audioManager?.registerAudioRecordingCallback(audioRecordingCallback, mainHandler) }
        runCatching { displayManager?.registerDisplayListener(displayListener, mainHandler) }

        runCatching {
            context.contentResolver.registerContentObserver(
                Settings.System.getUriFor(Settings.System.ACCELEROMETER_ROTATION),
                false,
                settingsObserver
            )
            context.contentResolver.registerContentObserver(
                Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS),
                false,
                settingsObserver
            )
        }

        registerSimCallbacks()
        syncInitialStates()
        ensureNetworkSpeedLoop()
        crashLogger.logInfo("Monitors", "System monitors started")
    }

    fun stop() {
        if (!started) return
        started = false
        settingsJob?.cancel()
        settingsJob = null
        trafficJob?.cancel()
        trafficJob = null
        runCatching { context.unregisterReceiver(systemReceiver) }
        runCatching { connectivityManager?.unregisterNetworkCallback(networkCallback) }
        runCatching { cameraManager?.unregisterTorchCallback(torchCallback) }
        runCatching { cameraManager?.unregisterAvailabilityCallback(cameraAvailabilityCallback) }
        runCatching { audioManager?.unregisterAudioRecordingCallback(audioRecordingCallback) }
        runCatching { displayManager?.unregisterDisplayListener(displayListener) }
        runCatching { context.contentResolver.unregisterContentObserver(settingsObserver) }
        unregisterSimCallbacks()
    }

    fun refreshPermissionsDependentMonitors() {
        unregisterSimCallbacks()
        registerSimCallbacks()
    }

    private fun ensureNetworkSpeedLoop() {
        val state = coordinator.uiState.value
        val s = state.settings
        val shouldRun = started &&
            state.statusBar.isScreenOn &&
            s.serviceEnabled &&
            s.statusBarEnabled &&
            s.showNetworkSpeed
        if (!shouldRun) {
            trafficJob?.cancel()
            trafficJob = null
            if (!s.showNetworkSpeed &&
                (state.statusBar.downloadBytesPerSec != 0L || state.statusBar.uploadBytesPerSec != 0L)
            ) {
                coordinator.updateStatusBarState {
                    it.copy(downloadBytesPerSec = 0L, uploadBytesPerSec = 0L)
                }
            }
            return
        }
        if (trafficJob?.isActive == true) return
        trafficJob = scope.launch(Dispatchers.Default) {
            var lastRx = TrafficStats.getTotalRxBytes()
            var lastTx = TrafficStats.getTotalTxBytes()
            var lastTimeMs = SystemClock.elapsedRealtime()
            while (isActive) {
                delay(1000L)
                val nowMs = SystemClock.elapsedRealtime()
                val curRx = TrafficStats.getTotalRxBytes()
                val curTx = TrafficStats.getTotalTxBytes()
                val dtMs = (nowMs - lastTimeMs).coerceAtLeast(250L)

                val dlBps = if (lastRx >= 0L && curRx >= lastRx) {
                    ((curRx - lastRx) * 1000L) / dtMs
                } else {
                    0L
                }
                val ulBps = if (lastTx >= 0L && curTx >= lastTx) {
                    ((curTx - lastTx) * 1000L) / dtMs
                } else {
                    0L
                }

                lastRx = curRx
                lastTx = curTx
                lastTimeMs = nowMs

                withContext(Dispatchers.Main.immediate) {
                    coordinator.updateStatusBarState {
                        if (it.downloadBytesPerSec == dlBps && it.uploadBytesPerSec == ulBps) {
                            it
                        } else {
                            it.copy(downloadBytesPerSec = dlBps, uploadBytesPerSec = ulBps)
                        }
                    }
                }
            }
        }
    }

    private fun syncInitialStates() {
        updateClock()
        refreshSystemBarAppearance()
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let {
            handleBatteryIntent(it, suppressEvent = true)
        }
        refreshWifiSignal(suppressEvent = true)
        refreshBluetoothToggle()
        refreshRotationAndBrightness(suppressEvent = true)
        checkVirtualDisplaysForRecording()

        val airplane = Settings.Global.getInt(
            context.contentResolver,
            Settings.Global.AIRPLANE_MODE_ON,
            0
        ) == 1
        val dnd = (notificationManager?.currentInterruptionFilter
            ?: NotificationManager.INTERRUPTION_FILTER_ALL) != NotificationManager.INTERRUPTION_FILTER_ALL
        val ringer = audioManager?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL
        val maxVol = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15
        val curVol = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 7

        coordinator.updateQuickControlsState {
            it.copy(
                airplaneModeOn = airplane,
                dndEnabled = dnd,
                ringerMode = ringer,
                maxMediaVolume = maxVol,
                mediaVolume = curVol,
                wifiEnabled = wifiManager?.isWifiEnabled == true
            )
        }
    }

    private fun refreshSystemBarAppearance() {
        val appearance = colorResolver.resolveForSystemTheme()
        coordinator.updateStatusBarState {
            it.copy(
                autoDarkBackground = appearance.isDarkBackground,
                matchedBgColorArgb = appearance.bgColorArgb
            )
        }
    }

    private fun updateClock() {
        val settings = coordinator.uiState.value.settings
        val use24 = when (settings.timeFormatMode) {
            TimeFormatMode.SYSTEM -> DateFormat.is24HourFormat(context)
            TimeFormatMode.H12 -> false
            TimeFormatMode.H24 -> true
        }
        val pattern = if (use24) "HH:mm" else "h:mm"
        val formatted = SimpleDateFormat(pattern, Locale.US).format(Date())
        val finalClock = Formatters.toBanglaNumeralsIfNeeded(formatted, settings.useBanglaNumerals)
        coordinator.updateStatusBarState { it.copy(formattedTime = finalClock) }
    }

    private fun handleBatteryIntent(intent: Intent, suppressEvent: Boolean = false) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val pct = if (level >= 0) (level * 100) / scale else 100
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val tempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 300)
        val tempC = tempTenths / 10f

        // Detect fast charging from Android max charging wattage extras if available (API 28+ / OEM)
        val maxCurrentRaw = intent.getIntExtra("max_charging_current", -1)
        val maxVoltageRaw = intent.getIntExtra("max_charging_voltage", -1)
        val watts = if (maxCurrentRaw > 0 && maxVoltageRaw > 0) {
            if (maxCurrentRaw < 20_000 && maxVoltageRaw < 30_000) {
                // OEM reports mA & mV
                ((maxCurrentRaw.toLong() * maxVoltageRaw.toLong()) / 1_000_000.0).toFloat()
            } else {
                // AOSP reports uA & uV
                ((maxCurrentRaw.toLong() * maxVoltageRaw.toLong()) / 1_000_000_000_000.0).toFloat()
            }
        } else {
            0f
        }
        val isFast = isCharging && (watts >= 15f || plugged == BatteryManager.BATTERY_PLUGGED_AC)
        val wattHint = if (watts >= 10f) "${watts.toInt()}W" else if (isFast) "Fast" else ""

        coordinator.updateStatusBarState {
            it.copy(batteryPercent = pct, isCharging = isCharging, isFastCharging = isFast)
        }
        coordinator.updateQuickControlsState {
            it.copy(batteryPercent = pct, isCharging = isCharging, batteryTempC = tempC)
        }

        if (isCharging) {
            val chargingChanged = lastChargingState != true ||
                lastChargingPercent != pct ||
                lastChargingFast != isFast
            if (chargingChanged) {
                coordinator.upsertLiveActivity(
                    LiveActivityItem.ChargingActivity(
                        batteryPercent = pct,
                        isCharging = true,
                        isFastCharging = isFast,
                        wattageHint = wattHint,
                        temperatureC = tempC
                    ),
                    autoExpandBanner = (lastChargingState == false && !suppressEvent)
                )
            }
            lastChargingPercent = pct
            lastChargingFast = isFast
            lastLowBatteryAlertPercent = -1
        } else {
            if (lastChargingState == true) {
                coordinator.removeLiveActivity("charging_active")
            }
            lastChargingPercent = -1
            lastChargingFast = null
            if (!suppressEvent && pct <= 15 && (lastLowBatteryAlertPercent == -1 || pct < lastLowBatteryAlertPercent)) {
                lastLowBatteryAlertPercent = pct
                coordinator.postTransientSystemEvent(
                    SystemEventType.LOW_BATTERY,
                    "Low Battery",
                    "$pct% remaining",
                    valuePercent = pct
                )
            }
        }
        lastChargingState = isCharging
    }

    private fun refreshWifiSignal(suppressEvent: Boolean = false) {
        val cm = connectivityManager ?: return
        val activeNetwork = cm.activeNetwork
        val caps = activeNetwork?.let { cm.getNetworkCapabilities(it) }
        val connected = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val level = if (connected) {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                caps?.transportInfo as? WifiInfo
            } else {
                null
            }
            val rssi = info?.rssi ?: @Suppress("DEPRECATION") (wifiManager?.connectionInfo?.rssi ?: -70)
            computeWifiBars(rssi)
        } else {
            0
        }
        applyWifiState(connected, level, suppressEvent)
    }

    private fun applyWifiState(connected: Boolean, level: Int, suppressEvent: Boolean = false) {
        coordinator.updateStatusBarState {
            it.copy(wifiConnected = connected, wifiLevel = level)
        }
        coordinator.updateQuickControlsState {
            it.copy(wifiEnabled = wifiManager?.isWifiEnabled == true)
        }
        if (!suppressEvent && lastWifiConnected == false && connected) {
            coordinator.postTransientSystemEvent(
                SystemEventType.WIFI_CONNECTED,
                "Wi-Fi Connected",
                "Signal strength $level/4"
            )
        }
        lastWifiConnected = connected
    }

    private fun computeWifiBars(rssi: Int): Int {
        val wm = wifiManager ?: return 3
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val maxLevel = wm.maxSignalLevel.coerceAtLeast(1)
            val raw = wm.calculateSignalLevel(rssi)
            ((raw * 4f) / maxLevel).toInt().coerceIn(0, 4)
        } else {
            @Suppress("DEPRECATION")
            WifiManager.calculateSignalLevel(rssi, 5).coerceIn(0, 4)
        }
    }

    private fun registerSimCallbacks() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE)
            != PackageManager.PERMISSION_GRANTED
        ) {
            coordinator.updateStatusBarState { it.copy(simSlots = emptyList()) }
            return
        }

        val subManager = context.getSystemService(SubscriptionManager::class.java) ?: return
        val telephonyBase = context.getSystemService(TelephonyManager::class.java) ?: return
        val activeSubs: List<SubscriptionInfo> = runCatching {
            subManager.activeSubscriptionInfoList ?: emptyList()
        }.getOrDefault(emptyList())

        if (activeSubs.isEmpty()) {
            simSignals.clear()
            coordinator.updateStatusBarState { it.copy(simSlots = emptyList()) }
            return
        }

        for (sub in activeSubs.take(2)) {
            val subId = sub.subscriptionId
            val slot = sub.simSlotIndex
            val carrier = sub.carrierName?.toString().orEmpty().ifBlank { "SIM ${slot + 1}" }
            simSignals[subId] = SimSignalInfo(slot, carrier, level = 3, networkTypeLabel = "")

            val subTelephony = telephonyBase.createForSubscriptionId(subId)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val cb = object : TelephonyCallback(),
                    TelephonyCallback.SignalStrengthsListener,
                    TelephonyCallback.DisplayInfoListener,
                    TelephonyCallback.CallStateListener {
                    override fun onSignalStrengthsChanged(signalStrength: SignalStrength) {
                        val lvl = signalStrength.level.coerceIn(0, 4)
                        val prev = simSignals[subId] ?: SimSignalInfo(slot, carrier, lvl, "")
                        simSignals[subId] = prev.copy(level = lvl)
                        publishSimSignals()
                    }

                    override fun onDisplayInfoChanged(telephonyDisplayInfo: TelephonyDisplayInfo) {
                        val label = mapDisplayInfoLabel(telephonyDisplayInfo)
                        val prev = simSignals[subId] ?: SimSignalInfo(slot, carrier, 3, label)
                        simSignals[subId] = prev.copy(networkTypeLabel = label)
                        publishSimSignals()
                    }

                    override fun onCallStateChanged(state: Int) {
                        handleCellularCallStateChange(state)
                    }
                }
                runCatching {
                    subTelephony.registerTelephonyCallback(context.mainExecutor, cb)
                    registeredSubListeners.add(subTelephony to cb)
                }
            } else {
                @Suppress("DEPRECATION")
                val listener = object : PhoneStateListener() {
                    @Deprecated("Deprecated in Java")
                    override fun onSignalStrengthsChanged(signalStrength: SignalStrength?) {
                        val lvl = (signalStrength?.level ?: 3).coerceIn(0, 4)
                        val prev = simSignals[subId] ?: SimSignalInfo(slot, carrier, lvl, "")
                        simSignals[subId] = prev.copy(level = lvl)
                        publishSimSignals()
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                        handleCellularCallStateChange(state, phoneNumber)
                    }
                }
                @Suppress("DEPRECATION")
                runCatching {
                    subTelephony.listen(
                        listener,
                        PhoneStateListener.LISTEN_SIGNAL_STRENGTHS or PhoneStateListener.LISTEN_CALL_STATE
                    )
                    registeredSubListeners.add(subTelephony to listener)
                }
            }
        }
        if (registeredSubListeners.isEmpty()) {
            registerFallbackCallListener()
        }
        publishSimSignals()
    }

    private fun unregisterSimCallbacks() {
        for ((tm, cb) in registeredSubListeners) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && cb is TelephonyCallback) {
                runCatching { tm.unregisterTelephonyCallback(cb) }
            } else if (cb is PhoneStateListener) {
                @Suppress("DEPRECATION")
                runCatching { tm.listen(cb, PhoneStateListener.LISTEN_NONE) }
            }
        }
        registeredSubListeners.clear()
        simSignals.clear()
    }

    private fun publishSimSignals() {
        val sorted = simSignals.values.sortedBy { it.slotIndex }
        coordinator.updateStatusBarState { it.copy(simSlots = sorted) }
    }

    @Volatile
    private var hasActiveCellularCall = false

    private fun registerFallbackCallListener() {
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPerm) return
        val tm = context.getSystemService(TelephonyManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val cb = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
                override fun onCallStateChanged(state: Int) {
                    handleCellularCallStateChange(state)
                }
            }
            runCatching {
                tm.registerTelephonyCallback(context.mainExecutor, cb)
                registeredSubListeners.add(tm to cb)
            }
        } else {
            @Suppress("DEPRECATION")
            val listener = object : PhoneStateListener() {
                @Deprecated("Deprecated in Java")
                override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                    handleCellularCallStateChange(state, phoneNumber)
                }
            }
            @Suppress("DEPRECATION")
            runCatching {
                tm.listen(listener, PhoneStateListener.LISTEN_CALL_STATE)
                registeredSubListeners.add(tm to listener)
            }
        }
    }

    @Synchronized
    private fun handleCellularCallStateChange(state: Int, incomingNumber: String? = null) {
        val existing = coordinator.uiState.value.primaryActivity as? com.island.dynamic.domain.model.LiveActivityItem.CallActivity
        when (state) {
            TelephonyManager.CALL_STATE_RINGING -> {
                hasActiveCellularCall = true
                val cleanedNum = incomingNumber?.trim()?.takeIf { it.isNotBlank() }
                val shouldPreserveExisting = existing != null &&
                    existing.isIncoming &&
                    existing.callerName != "Incoming Call" &&
                    existing.callerName != "Phone Call"
                if (!shouldPreserveExisting) {
                    val call = com.island.dynamic.domain.model.LiveActivityItem.CallActivity(
                        callerName = cleanedNum ?: existing?.callerName ?: "Incoming Call",
                        callerNumber = if (cleanedNum != null) "Incoming Call" else existing?.callerNumber ?: "Mobile",
                        isIncoming = true,
                        isOngoing = false,
                        startedAtMs = System.currentTimeMillis(),
                        photoBytes = existing?.photoBytes
                    )
                    coordinator.upsertLiveActivity(call, autoExpandBanner = true)
                }
            }
            TelephonyManager.CALL_STATE_OFFHOOK -> {
                hasActiveCellularCall = true
                if (existing != null) {
                    if (existing.isIncoming || !existing.isOngoing) {
                        val wasIncoming = existing.isIncoming
                        coordinator.upsertLiveActivity(
                            existing.copy(
                                isIncoming = false,
                                isOngoing = true,
                                startedAtMs = System.currentTimeMillis()
                            ),
                            autoExpandBanner = false
                        )
                        if (wasIncoming) {
                            coordinator.collapseToCompactOrIdle()
                        }
                    }
                } else {
                    val cleanedNum = incomingNumber?.trim()?.takeIf { it.isNotBlank() }
                    coordinator.upsertLiveActivity(
                        com.island.dynamic.domain.model.LiveActivityItem.CallActivity(
                            callerName = cleanedNum ?: "Active Call",
                            callerNumber = "Ongoing Call",
                            isIncoming = false,
                            isOngoing = true,
                            startedAtMs = System.currentTimeMillis()
                        ),
                        autoExpandBanner = false
                    )
                }
            }
            TelephonyManager.CALL_STATE_IDLE -> {
                if (hasActiveCellularCall) {
                    hasActiveCellularCall = false
                    coordinator.removeLiveActivity("call_active")
                }
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun mapDisplayInfoLabel(info: TelephonyDisplayInfo): String {
        return when (info.overrideNetworkType) {
            TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_NSA,
            TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_ADVANCED -> "5G"
            TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_LTE_CA,
            TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_LTE_ADVANCED_PRO -> "4G+"
            else -> when (info.networkType) {
                TelephonyManager.NETWORK_TYPE_NR -> "5G"
                TelephonyManager.NETWORK_TYPE_LTE -> "4G"
                TelephonyManager.NETWORK_TYPE_HSDPA,
                TelephonyManager.NETWORK_TYPE_HSUPA,
                TelephonyManager.NETWORK_TYPE_HSPA,
                TelephonyManager.NETWORK_TYPE_HSPAP -> "3G"
                else -> ""
            }
        }
    }

    private fun refreshBluetoothToggle() {
        val hasPerm = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
            PackageManager.PERMISSION_GRANTED
        if (!hasPerm) return
        val enabled = bluetoothManager?.adapter?.isEnabled == true
        coordinator.updateQuickControlsState { it.copy(bluetoothEnabled = enabled) }
    }

    private fun handleBluetoothDeviceConnected(intent: Intent) {
        val hasPerm = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
            PackageManager.PERMISSION_GRANTED
        if (!hasPerm) return
        val device = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        } ?: return
        val name = runCatching { device.name }.getOrNull() ?: "Bluetooth Device"
        val battery = readBluetoothBatteryLevel(device)
        val sub = if (battery in 0..100) "Connected • Battery $battery%" else "Connected"
        coordinator.postTransientSystemEvent(
            SystemEventType.BLUETOOTH_CONNECTED,
            name,
            sub,
            valuePercent = battery.takeIf { it in 0..100 }
        )
    }

    private fun handleBluetoothBatteryChanged(intent: Intent) {
        val hasPerm = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
            PackageManager.PERMISSION_GRANTED
        if (!hasPerm) return
        val level = intent.getIntExtra("android.bluetooth.device.extra.BATTERY_LEVEL", -1)
        if (level !in 0..100) return
        val device = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }
        val name = runCatching { device?.name }.getOrNull() ?: "Bluetooth Audio"
        coordinator.postTransientSystemEvent(
            SystemEventType.BLUETOOTH_CONNECTED,
            name,
            "Battery $level%",
            valuePercent = level
        )
    }

    private fun readBluetoothBatteryLevel(device: BluetoothDevice): Int {
        return runCatching {
            val method = BluetoothDevice::class.java.getMethod("getBatteryLevel")
            (method.invoke(device) as? Int) ?: -1
        }.getOrDefault(-1)
    }

    private fun handleRingerModeChange() {
        val mode = audioManager?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL
        coordinator.updateQuickControlsState { it.copy(ringerMode = mode) }
        val label = when (mode) {
            AudioManager.RINGER_MODE_SILENT -> "Silent"
            AudioManager.RINGER_MODE_VIBRATE -> "Vibrate"
            else -> "Ring"
        }
        coordinator.postTransientSystemEvent(
            SystemEventType.RINGER_MODE,
            "Sound Mode",
            label
        )
    }

    private fun handleVolumeChanged(intent: Intent) {
        val stream = intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1)
        if (stream != AudioManager.STREAM_MUSIC && stream != AudioManager.STREAM_RING) return
        val am = audioManager ?: return
        val cur = am.getStreamVolume(stream)
        val max = am.getStreamMaxVolume(stream).coerceAtLeast(1)
        val pct = (cur * 100) / max
        if (stream == AudioManager.STREAM_MUSIC) {
            coordinator.updateQuickControlsState {
                it.copy(mediaVolume = cur, maxMediaVolume = max)
            }
        }
        coordinator.postTransientSystemEvent(
            SystemEventType.VOLUME_CHANGE,
            if (stream == AudioManager.STREAM_MUSIC) "Media Volume" else "Ring Volume",
            "$pct%",
            valuePercent = pct,
            durationMs = 2200L
        )
    }

    private fun handleDndChanged() {
        val filter = notificationManager?.currentInterruptionFilter
            ?: NotificationManager.INTERRUPTION_FILTER_ALL
        val dndOn = filter != NotificationManager.INTERRUPTION_FILTER_ALL
        coordinator.updateQuickControlsState { it.copy(dndEnabled = dndOn) }
        coordinator.postTransientSystemEvent(
            SystemEventType.DND_TOGGLE,
            "Do Not Disturb",
            if (dndOn) "On" else "Off"
        )
    }

    private var lastAutoRotate: Boolean? = null
    private fun refreshRotationAndBrightness(suppressEvent: Boolean = false) {
        val rotate = Settings.System.getInt(
            context.contentResolver,
            Settings.System.ACCELEROMETER_ROTATION,
            1
        ) == 1
        val brightRaw = Settings.System.getInt(
            context.contentResolver,
            Settings.System.SCREEN_BRIGHTNESS,
            128
        ).coerceIn(0, 255)
        val brightPct = (brightRaw * 100) / 255

        coordinator.updateQuickControlsState {
            it.copy(autoRotateEnabled = rotate, brightnessPercent = brightPct)
        }
        if (!suppressEvent && lastAutoRotate != null && lastAutoRotate != rotate) {
            coordinator.postTransientSystemEvent(
                SystemEventType.ROTATION_LOCK,
                "Rotation",
                if (rotate) "Auto-Rotate" else "Portrait Locked"
            )
        }
        lastAutoRotate = rotate
    }

    private fun checkVirtualDisplaysForRecording() {
        val displays = displayManager?.displays ?: emptyArray()
        val recordingDetected = displays.any { d ->
            if (d.displayId == Display.DEFAULT_DISPLAY) return@any false
            val name = d.name.lowercase(Locale.US)
            (name.contains("record") || name.contains("screen") || name.contains("cast") ||
                name.contains("miracast")) && d.state != Display.STATE_OFF
        }
        coordinator.updatePrivacyIndicator { it.copy(screenRecordingActive = recordingDetected) }
    }
}
