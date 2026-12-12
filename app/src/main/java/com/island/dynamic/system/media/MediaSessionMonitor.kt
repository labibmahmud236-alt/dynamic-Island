package com.island.dynamic.system.media

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import androidx.palette.graphics.Palette
import com.island.dynamic.core.logging.CrashLogger
import com.island.dynamic.core.util.Formatters
import com.island.dynamic.data.repository.IslandStateCoordinator
import com.island.dynamic.data.repository.MediaCommand
import com.island.dynamic.data.repository.SystemBridgeHolder
import com.island.dynamic.domain.model.IslandPresentationMode
import com.island.dynamic.domain.model.LiveActivityItem
import com.island.dynamic.system.notification.IslandNotificationListenerService
import com.island.dynamic.tools.music.OnlineMusicManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MediaSessionMonitor @Inject constructor(
    @ApplicationContext private val context: Context,
    private val coordinator: IslandStateCoordinator,
    private val bridgeHolder: SystemBridgeHolder,
    private val onlineMusicManager: OnlineMusicManager,
    private val crashLogger: CrashLogger
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mediaSessionManager by lazy { context.getSystemService(MediaSessionManager::class.java) }
    private val audioManager by lazy { context.getSystemService(AudioManager::class.java) }
    private val listenerComponent by lazy {
        ComponentName(context, IslandNotificationListenerService::class.java)
    }

    private var started = false
    private var sessionListenerRegistered = false
    private var activeController: MediaController? = null
    private var progressJob: Job? = null
    private var modeObserverJob: Job? = null

    private var cachedArtHash: Int = 0
    private var cachedArtBytes: ByteArray? = null
    private var cachedAccentArgb: Long = 0xFF38BDF8

    private val sessionCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            publishCurrentControllerState()
        }

        override fun onMetadataChanged(metadata: MediaMetadata?) {
            publishCurrentControllerState()
        }

        override fun onAudioInfoChanged(info: MediaController.PlaybackInfo) {
            publishCurrentControllerState()
        }

        override fun onSessionDestroyed() {
            detachController()
            coordinator.removeLiveActivity("media_active")
            coordinator.markNowPlayingPausedIfActive()
        }
    }

    private val activeSessionsListener =
        MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            selectPrimaryController(controllers.orEmpty())
        }

    fun start() {
        bridgeHolder.mediaCommandHandler = { cmd, value -> handleMediaCommand(cmd, value) }

        if (!sessionListenerRegistered) {
            runCatching {
                mediaSessionManager?.addOnActiveSessionsChangedListener(
                    activeSessionsListener,
                    listenerComponent
                )
                sessionListenerRegistered = true
                val initial = mediaSessionManager?.getActiveSessions(listenerComponent).orEmpty()
                selectPrimaryController(initial)
            }.onFailure {
                crashLogger.logInfo("MediaMonitor", "Waiting for NotificationListener access before observing media: ${it.message}")
            }
        }

        if (started) return
        started = true

        modeObserverJob?.cancel()
        modeObserverJob = scope.launch {
            coordinator.uiState.collectLatest { state ->
                val media = state.primaryActivity as? LiveActivityItem.MediaActivity
                val shouldTick = media?.isPlaying == true &&
                    state.presentationMode == IslandPresentationMode.EXPANDED_ACTIVITY
                if (shouldTick) {
                    startProgressTicker()
                } else {
                    progressJob?.cancel()
                    progressJob = null
                }
            }
        }
    }

    fun stop() {
        started = false
        sessionListenerRegistered = false
        bridgeHolder.mediaCommandHandler = null
        modeObserverJob?.cancel()
        progressJob?.cancel()
        detachController()
        runCatching {
            mediaSessionManager?.removeOnActiveSessionsChangedListener(activeSessionsListener)
        }
    }

    private fun selectPrimaryController(controllers: List<MediaController>) {
        if (controllers.isEmpty()) {
            detachController()
            if (!onlineMusicManager.isSessionActive()) {
                coordinator.removeLiveActivity("media_active")
                coordinator.markNowPlayingPausedIfActive()
            }
            return
        }
        val preferred = controllers.firstOrNull {
            val st = it.playbackState?.state
            st == PlaybackState.STATE_PLAYING || st == PlaybackState.STATE_BUFFERING
        } ?: controllers.first()

        if (activeController?.sessionToken == preferred.sessionToken) {
            publishCurrentControllerState()
            return
        }

        detachController()
        activeController = preferred
        preferred.registerCallback(sessionCallback)
        publishCurrentControllerState()
    }

    private fun detachController() {
        activeController?.let { ctrl ->
            runCatching { ctrl.unregisterCallback(sessionCallback) }
        }
        activeController = null
    }

    private fun publishCurrentControllerState() {
        val controller = activeController ?: return
        val metadata = controller.metadata
        val playback = controller.playbackState

        val state = playback?.state ?: PlaybackState.STATE_NONE
        val isPlaying = state == PlaybackState.STATE_PLAYING
        val isTransitioning = state == PlaybackState.STATE_BUFFERING ||
            state == PlaybackState.STATE_CONNECTING ||
            state == PlaybackState.STATE_SKIPPING_TO_NEXT ||
            state == PlaybackState.STATE_SKIPPING_TO_PREVIOUS
        val isActivelyPlaying = isPlaying || isTransitioning
        val inExpandedPlayer = coordinator.uiState.value.presentationMode == IslandPresentationMode.EXPANDED_ACTIVITY
        val isHardStopped = state == PlaybackState.STATE_NONE ||
            state == PlaybackState.STATE_STOPPED ||
            state == PlaybackState.STATE_ERROR

        val pkg = controller.packageName
        val existingSticky = coordinator.uiState.value.nowPlayingMedia
        val rawTitle = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
        val title = rawTitle?.takeIf { it.isNotBlank() }
            ?: existingSticky?.takeIf { it.packageName == pkg }?.title
            ?: "Unknown Track"
        val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
            ?: existingSticky?.takeIf { it.packageName == pkg }?.artist
            ?: ""
        val duration = (metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L)
            .takeIf { it > 0L }
            ?: existingSticky?.takeIf { it.packageName == pkg }?.durationMs
            ?: 0L
        val position = (playback?.position ?: 0L).coerceAtLeast(0L)

        val appName = runCatching {
            val ai = context.packageManager.getApplicationInfo(pkg, 0)
            context.packageManager.getApplicationLabel(ai).toString()
        }.getOrDefault(pkg)

        val outputDevice = resolveOutputDeviceName()
        val maxVol = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15
        val curVol = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 7

        // Never leave a stopped/paused music icon stuck on the collapsed Dynamic Island pill.
        // However, ALWAYS retain the track snapshot inside the Now Playing tool tab so pressing
        // Pause/Stop or Next never makes the card vanish until the user taps the corner `×` button!
        if (isHardStopped || (!isActivelyPlaying && !inExpandedPlayer)) {
            coordinator.removeLiveActivity("media_active")
            val hasTrackInfo = !rawTitle.isNullOrBlank() || existingSticky?.packageName == pkg
            if (hasTrackInfo) {
                val isOwnMusic = pkg == context.packageName && onlineMusicManager.isSessionActive()
                val ownState = if (isOwnMusic) onlineMusicManager.state.value else null
                coordinator.updateNowPlayingSnapshot(
                    LiveActivityItem.MediaActivity(
                        packageName = pkg,
                        appName = if (isOwnMusic) "Island Music" else appName,
                        title = title,
                        artist = artist,
                        albumArtBytes = cachedArtBytes ?: existingSticky?.takeIf { it.packageName == pkg }?.albumArtBytes,
                        isPlaying = false,
                        positionMs = position,
                        durationMs = duration.coerceAtLeast(1L),
                        accentColorArgb = cachedAccentArgb,
                        shuffleEnabled = ownState?.shuffleEnabled ?: existingSticky?.shuffleEnabled ?: false,
                        repeatMode = ownState?.repeatMode?.ordinal ?: existingSticky?.repeatMode ?: 0,
                        outputDeviceName = outputDevice,
                        volumeLevel = curVol,
                        maxVolume = maxVol
                    )
                )
            } else {
                coordinator.markNowPlayingPausedIfActive()
            }
            return
        }

        val artBitmap = metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)

        val artKey = (title.hashCode() * 31) + (artBitmap?.width ?: 0) + (artBitmap?.height ?: 0)
        if (artBitmap != null && artKey != cachedArtHash) {
            val expectedToken = controller.sessionToken
            scope.launch {
                val (bytes, accent) = extractArtAndColor(artBitmap)
                cachedArtHash = artKey
                cachedArtBytes = bytes
                cachedAccentArgb = accent
                // Re-check live state after async decode so stopped/paused media is never resurrected
                val liveCtrl = activeController
                if (liveCtrl == null || liveCtrl.sessionToken != expectedToken) return@launch
                val liveState = liveCtrl.playbackState?.state ?: PlaybackState.STATE_NONE
                val livePlaying = liveState == PlaybackState.STATE_PLAYING
                val liveActive = livePlaying || liveState == PlaybackState.STATE_BUFFERING
                val stillExpanded = coordinator.uiState.value.presentationMode == IslandPresentationMode.EXPANDED_ACTIVITY
                if (!liveActive && !stillExpanded) {
                    coordinator.removeLiveActivity("media_active")
                    return@launch
                }
                pushMediaActivity(
                    pkg = pkg,
                    appName = appName,
                    title = title,
                    artist = artist,
                    artBytes = bytes,
                    isPlaying = livePlaying,
                    position = (liveCtrl.playbackState?.position ?: position).coerceAtLeast(0L),
                    duration = duration,
                    accent = accent,
                    outputDevice = outputDevice,
                    curVol = curVol,
                    maxVol = maxVol
                )
            }
        } else {
            if (artBitmap == null) {
                cachedArtBytes = null
                cachedAccentArgb = 0xFF38BDF8
            }
            pushMediaActivity(
                pkg = pkg,
                appName = appName,
                title = title,
                artist = artist,
                artBytes = cachedArtBytes,
                isPlaying = isPlaying,
                position = position,
                duration = duration,
                accent = cachedAccentArgb,
                outputDevice = outputDevice,
                curVol = curVol,
                maxVol = maxVol
            )
        }
    }

    private fun pushMediaActivity(
        pkg: String,
        appName: String,
        title: String,
        artist: String,
        artBytes: ByteArray?,
        isPlaying: Boolean,
        position: Long,
        duration: Long,
        accent: Long,
        outputDevice: String,
        curVol: Int,
        maxVol: Int
    ) {
        val current = coordinator.uiState.value.primaryActivity as? LiveActivityItem.MediaActivity
        val isOwnMusic = pkg == context.packageName && onlineMusicManager.isSessionActive()
        val ownState = if (isOwnMusic) onlineMusicManager.state.value else null
        coordinator.upsertLiveActivity(
            LiveActivityItem.MediaActivity(
                packageName = pkg,
                appName = if (isOwnMusic) "Island Music" else appName,
                title = title,
                artist = artist,
                albumArtBytes = artBytes,
                isPlaying = isPlaying,
                positionMs = position,
                durationMs = duration,
                accentColorArgb = accent,
                shuffleEnabled = ownState?.shuffleEnabled ?: current?.shuffleEnabled ?: false,
                repeatMode = ownState?.repeatMode?.ordinal ?: current?.repeatMode ?: 0,
                outputDeviceName = outputDevice,
                volumeLevel = curVol,
                maxVolume = maxVol
            )
        )
    }

    private suspend fun extractArtAndColor(bitmap: Bitmap): Pair<ByteArray?, Long> =
        withContext(Dispatchers.Default) {
            val bytes = Formatters.bitmapToCompressedBytes(bitmap, maxDimensionPx = 192)
            val palette = runCatching { Palette.from(bitmap).generate() }.getOrNull()
            val rgb = palette?.getVibrantColor(
                palette.getLightVibrantColor(
                    palette.getMutedColor(0xFF38BDF8.toInt())
                )
            ) ?: 0xFF38BDF8.toInt()
            val argb = (0xFF000000L or (rgb.toLong() and 0x00FFFFFFL))
            bytes to argb
        }

    private fun startProgressTicker() {
        if (progressJob?.isActive == true) return
        progressJob = scope.launch {
            while (true) {
                delay(1000L)
                val ctrl = activeController ?: break
                val pb = ctrl.playbackState ?: break
                if (pb.state != PlaybackState.STATE_PLAYING) break
                val cur = coordinator.uiState.value.primaryActivity as? LiveActivityItem.MediaActivity ?: break
                val nextPos = (pb.position.coerceAtLeast(0L) +
                    ((android.os.SystemClock.elapsedRealtime() - pb.lastPositionUpdateTime) * pb.playbackSpeed).toLong())
                    .coerceIn(0L, cur.durationMs.coerceAtLeast(1L))
                coordinator.upsertLiveActivity(cur.copy(positionMs = nextPos))
            }
            progressJob = null
        }
    }

    private fun handleMediaCommand(command: MediaCommand, value: Long) {
        val ctrl = activeController
        val tc = ctrl?.transportControls
        val useOwnMusicFallback = (ctrl == null || ctrl.packageName == context.packageName) &&
            onlineMusicManager.isSessionActive()

        when (command) {
            MediaCommand.PLAY_PAUSE -> {
                if (useOwnMusicFallback) {
                    onlineMusicManager.togglePlayPause()
                } else if (ctrl != null && tc != null) {
                    val playing = ctrl.playbackState?.state == PlaybackState.STATE_PLAYING
                    if (playing) tc.pause() else tc.play()
                } else {
                    dispatchMediaKeyFallback(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                }
            }
            MediaCommand.NEXT -> {
                val actions = ctrl?.playbackState?.actions ?: 0L
                if (useOwnMusicFallback) {
                    onlineMusicManager.skipNext()
                } else if (tc != null && (actions == 0L || (actions and PlaybackState.ACTION_SKIP_TO_NEXT) != 0L)) {
                    tc.skipToNext()
                } else {
                    dispatchMediaKeyFallback(KeyEvent.KEYCODE_MEDIA_NEXT)
                }
            }
            MediaCommand.PREVIOUS -> {
                val actions = ctrl?.playbackState?.actions ?: 0L
                if (useOwnMusicFallback) {
                    onlineMusicManager.skipPrevious()
                } else if (tc != null && (actions == 0L || (actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS) != 0L)) {
                    tc.skipToPrevious()
                } else {
                    dispatchMediaKeyFallback(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                }
            }
            MediaCommand.SEEK -> {
                val target = value.coerceAtLeast(0L)
                if (useOwnMusicFallback) {
                    onlineMusicManager.seekTo(target)
                } else {
                    tc?.seekTo(target)
                }
                coordinator.updateMediaPosition(target)
            }
            MediaCommand.SHUFFLE_TOGGLE -> {
                if (useOwnMusicFallback) {
                    onlineMusicManager.toggleShuffle()
                    return
                }
                val custom = ctrl?.playbackState?.customActions?.firstOrNull {
                    it.action.contains("shuffle", ignoreCase = true)
                }
                if (custom != null) {
                    tc?.sendCustomAction(custom, null)
                }
            }
            MediaCommand.REPEAT_TOGGLE -> {
                if (useOwnMusicFallback) {
                    onlineMusicManager.cycleRepeatMode()
                    return
                }
                val custom = ctrl?.playbackState?.customActions?.firstOrNull {
                    it.action.contains("repeat", ignoreCase = true)
                }
                if (custom != null) {
                    tc?.sendCustomAction(custom, null)
                }
            }
            MediaCommand.OPEN_OUTPUT_SWITCHER -> openOutputSwitcher()
        }
    }

    private fun dispatchMediaKeyFallback(keyCode: Int) {
        val am = audioManager ?: return
        val now = SystemClock.uptimeMillis()
        runCatching {
            am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
            am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
        }
    }

    private fun openOutputSwitcher() {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Intent(Settings.Panel.ACTION_VOLUME)
        } else {
            Intent(Settings.ACTION_SOUND_SETTINGS)
        }.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    private fun resolveOutputDeviceName(): String {
        val devices = audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS) ?: return "Speaker"
        val bt = devices.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && it.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
        }
        if (bt != null) {
            return bt.productName?.toString().orEmpty().ifBlank { "Bluetooth" }
        }
        val wired = devices.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }
        if (wired != null) return "Headphones"
        return "Phone Speaker"
    }
}
