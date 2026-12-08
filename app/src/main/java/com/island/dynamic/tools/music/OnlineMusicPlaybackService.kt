package com.island.dynamic.tools.music

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.island.dynamic.MainActivity
import com.island.dynamic.R
import com.island.dynamic.domain.model.HubToolId
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Foreground Media Playback Service for Island Music.
 *
 * Uses Media3 ExoPlayer with automatic audio focus handling (so external players like YouTube/Spotify
 * cleanly take over whenever played) + standard Android MediaSession + MediaStyle notification.
 */
@AndroidEntryPoint
@OptIn(UnstableApi::class)
class OnlineMusicPlaybackService : Service(), MusicPlaybackHost {

    @Inject lateinit var musicManager: OnlineMusicManager

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var player: ExoPlayer
    private lateinit var mediaSession: MediaSession
    private lateinit var notificationManager: NotificationManager

    private var currentTrack: MusicTrack? = null
    private var currentArtwork: Bitmap? = null
    private var resolveJob: Job? = null
    private var progressJob: Job? = null
    private var retryCountForTrack: Int = 0
    private var lastKnownPositionMs: Long = 0L
    private var playNonce: Long = 0L
    private var lastEndedNonce: Long = -1L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(NotificationManager::class.java)
        ensureChannel()
        initPlayer()
        initMediaSession()
        musicManager.attachPlaybackHost(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureForegroundNotification()
        when (intent?.action) {
            ACTION_PLAY_PAUSE -> togglePlayPause()
            ACTION_NEXT -> musicManager.skipNext()
            ACTION_PREV -> musicManager.skipPrevious()
            ACTION_STOP -> stopPlayback()
        }
        return START_NOT_STICKY
    }

    private fun initPlayer() {
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                15_000, // minBufferMs
                60_000, // maxBufferMs
                1_200,  // bufferForPlaybackMs (snappy start)
                2_500   // bufferForPlaybackAfterRebufferMs
            )
            .build()

        player = ExoPlayer.Builder(this)
            .setAudioAttributes(audioAttributes, true) // automatic AudioFocus handling!
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setLoadControl(loadControl)
            .build()

        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                publishPlayerProgress()
                if (playbackState == Player.STATE_ENDED && lastEndedNonce != playNonce) {
                    lastEndedNonce = playNonce
                    musicManager.onServiceTrackEnded()
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                publishPlayerProgress()
                if (isPlaying) {
                    retryCountForTrack = 0
                    startProgressTicker()
                } else {
                    progressJob?.cancel()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val track = currentTrack
                if (track != null && retryCountForTrack < 2) {
                    retryCountForTrack += 1
                    val resumeAt = player.currentPosition.coerceAtLeast(lastKnownPositionMs)
                    YtMusicClient.invalidateStreamCache(track.videoId)
                    resolveAndPlay(track, startPositionMs = resumeAt, forceRefresh = true)
                } else {
                    val msg = error.cause?.message ?: error.message ?: "Playback failed"
                    musicManager.onServiceError("Stream error: $msg")
                    updateMediaSessionState(PlaybackState.STATE_ERROR)
                    updateNotification()
                }
            }
        })
    }

    private fun initMediaSession() {
        mediaSession = MediaSession(this, "DynamicIslandOnlineMusic").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() = play()
                override fun onPause() = pause()
                override fun onSkipToNext() = musicManager.skipNext()
                override fun onSkipToPrevious() = musicManager.skipPrevious()
                override fun onSeekTo(pos: Long) = seekTo(pos)
                override fun onStop() = stopPlayback()
            })
            isActive = true
        }
    }

    override fun playTrack(track: MusicTrack, startPositionMs: Long) {
        playNonce += 1L
        currentTrack = track
        currentArtwork = ArtworkCache.peek(track.thumbnailUrl)
        retryCountForTrack = 0
        lastKnownPositionMs = startPositionMs

        updateMediaSessionMetadata(track, currentArtwork, track.durationMs)
        updateMediaSessionState(PlaybackState.STATE_BUFFERING)
        ensureForegroundNotification()

        // Load high-res album artwork asynchronously for Notification + Dynamic Island
        if (track.thumbnailUrl.isNotBlank()) {
            serviceScope.launch {
                val bmp = ArtworkCache.loadBitmap(track.thumbnailUrl, maxSizePx = 512)
                if (bmp != null && currentTrack?.videoId == track.videoId) {
                    currentArtwork = bmp
                    val dur = player.duration.takeIf { it > 0L } ?: track.durationMs
                    updateMediaSessionMetadata(track, bmp, dur)
                    updateNotification()
                }
            }
        }

        resolveAndPlay(track, startPositionMs = startPositionMs, forceRefresh = false)
    }

    private fun resolveAndPlay(track: MusicTrack, startPositionMs: Long, forceRefresh: Boolean) {
        resolveJob?.cancel()
        player.stop()
        musicManager.onServicePlaybackState(
            isPlaying = false,
            isBuffering = true,
            positionMs = startPositionMs,
            durationMs = track.durationMs,
            bufferedPositionMs = 0L
        )

        resolveJob = serviceScope.launch {
            val quality = musicManager.state.value.qualityPref
            val result = YtMusicClient.resolveAudioStreamForTrack(
                context = applicationContext,
                track = track,
                qualityPref = quality,
                forceRefresh = forceRefresh
            )
            if (currentTrack?.videoId != track.videoId) return@launch

            result.onSuccess { (resolvedTrack, resolved) ->
                if (track.isPendingResolve && !resolvedTrack.isPendingResolve) {
                    currentTrack = resolvedTrack
                    musicManager.onPendingTrackResolved(track.videoId, resolvedTrack)
                }
                musicManager.onServiceStreamResolved(resolvedTrack, resolved)
                val dur = resolved.durationMs.takeIf { it > 0L } ?: resolvedTrack.durationMs
                updateMediaSessionMetadata(resolvedTrack, currentArtwork, dur)

                val httpFactory = ChunkedRangeHttpDataSource.Factory(
                    userAgent = resolved.userAgent,
                    knownContentLength = resolved.contentLength
                )

                val mediaItem = MediaItem.Builder()
                    .setUri(resolved.audioUrl)
                    .setMimeType(resolved.mimeType)
                    .build()

                val source = ProgressiveMediaSource.Factory(httpFactory).createMediaSource(mediaItem)
                player.setMediaSource(source)
                if (startPositionMs > 0L) {
                    player.seekTo(startPositionMs)
                }
                player.prepare()
                player.playWhenReady = true
                publishPlayerProgress()
            }.onFailure { err ->
                musicManager.onServiceError(err.message ?: "Unable to resolve audio stream")
                updateMediaSessionState(PlaybackState.STATE_ERROR)
                updateNotification()
            }
        }
    }

    override fun togglePlayPause() {
        if (player.isPlaying) {
            pause()
        } else {
            play()
        }
    }

    override fun play() {
        if (player.playbackState == Player.STATE_IDLE) {
            val track = currentTrack ?: musicManager.state.value.currentTrack
            if (track != null) {
                playTrack(track, lastKnownPositionMs)
            }
            return
        }
        player.playWhenReady = true
        player.play()
        publishPlayerProgress()
    }

    override fun pause() {
        lastKnownPositionMs = player.currentPosition.coerceAtLeast(0L)
        player.pause()
        publishPlayerProgress()
    }

    override fun seekTo(positionMs: Long) {
        val clamped = positionMs.coerceAtLeast(0L)
        lastKnownPositionMs = clamped
        player.seekTo(clamped)
        publishPlayerProgress()
    }

    override fun stopPlayback() {
        resolveJob?.cancel()
        progressJob?.cancel()
        runCatching { player.stop() }
        runCatching {
            updateMediaSessionState(PlaybackState.STATE_STOPPED)
            mediaSession.isActive = false
        }
        musicManager.onServiceStopped()
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    private fun startProgressTicker() {
        if (progressJob?.isActive == true) return
        progressJob = serviceScope.launch {
            while (player.isPlaying) {
                publishPlayerProgress()
                delay(500L)
            }
            progressJob = null
        }
    }

    private fun publishPlayerProgress() {
        val playing = player.isPlaying
        val buffering = player.playbackState == Player.STATE_BUFFERING
        val pos = player.currentPosition.coerceAtLeast(0L)
        val dur = player.duration.takeIf { it > 0L } ?: currentTrack?.durationMs ?: 0L
        val buffered = player.bufferedPosition.coerceAtLeast(0L)
        if (pos > 0L) lastKnownPositionMs = pos

        musicManager.onServicePlaybackState(
            isPlaying = playing,
            isBuffering = buffering,
            positionMs = pos,
            durationMs = dur,
            bufferedPositionMs = buffered
        )

        val pbState = when {
            playing -> PlaybackState.STATE_PLAYING
            buffering -> PlaybackState.STATE_BUFFERING
            player.playbackState == Player.STATE_IDLE -> PlaybackState.STATE_STOPPED
            else -> PlaybackState.STATE_PAUSED
        }
        updateMediaSessionState(pbState, pos)
        updateNotification()
    }

    private fun updateMediaSessionMetadata(track: MusicTrack, artwork: Bitmap?, durationMs: Long) {
        val builder = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, track.title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, track.artist.ifBlank { "Island Music" })
            .putString(MediaMetadata.METADATA_KEY_ALBUM, track.album.ifBlank { "Island Music" })
            .putLong(MediaMetadata.METADATA_KEY_DURATION, durationMs.coerceAtLeast(0L))
        if (artwork != null) {
            builder.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, artwork)
        }
        mediaSession.isActive = true
        mediaSession.setMetadata(builder.build())
    }

    private fun updateMediaSessionState(state: Int, positionMs: Long = player.currentPosition.coerceAtLeast(0L)) {
        val actions = PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_SKIP_TO_NEXT or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS or
            PlaybackState.ACTION_SEEK_TO or
            PlaybackState.ACTION_STOP
        val speed = if (state == PlaybackState.STATE_PLAYING) 1f else 0f
        val pb = PlaybackState.Builder()
            .setActions(actions)
            .setState(state, positionMs, speed)
            .build()
        mediaSession.setPlaybackState(pb)
    }

    private fun ensureForegroundNotification() {
        val notif = buildNotification()
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            } else {
                startForeground(NOTIF_ID, notif)
            }
        }
    }

    private fun updateNotification() {
        runCatching { notificationManager.notify(NOTIF_ID, buildNotification()) }
    }

    private fun buildNotification(): Notification {
        val track = currentTrack ?: musicManager.state.value.currentTrack
        val isPlaying = ::player.isInitialized && player.isPlaying

        val openIntent = PendingIntent.getActivity(
            this,
            10,
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra("open_hub_tool", HubToolId.MUSIC_STREAMER.name)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val prevPending = serviceActionPendingIntent(ACTION_PREV, 11)
        val playPausePending = serviceActionPendingIntent(ACTION_PLAY_PAUSE, 12)
        val nextPending = serviceActionPendingIntent(ACTION_NEXT, 13)
        val stopPending = serviceActionPendingIntent(ACTION_STOP, 14)

        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_island_notification)
            .setContentTitle(track?.title ?: "Island Music")
            .setContentText(track?.artist?.ifBlank { "Online Music Player" } ?: "Ready to stream")
            .setContentIntent(openIntent)
            .setOngoing(isPlaying)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(
                Notification.Action.Builder(
                    android.R.drawable.ic_media_previous,
                    "Previous",
                    prevPending
                ).build()
            )
            .addAction(
                Notification.Action.Builder(
                    if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                    if (isPlaying) "Pause" else "Play",
                    playPausePending
                ).build()
            )
            .addAction(
                Notification.Action.Builder(
                    android.R.drawable.ic_media_next,
                    "Next",
                    nextPending
                ).build()
            )
            .addAction(
                Notification.Action.Builder(
                    android.R.drawable.ic_menu_close_clear_cancel,
                    "Close",
                    stopPending
                ).build()
            )

        if (currentArtwork != null) {
            builder.setLargeIcon(currentArtwork)
        }
        if (::mediaSession.isInitialized) {
            builder.setStyle(
                Notification.MediaStyle()
                    .setMediaSession(mediaSession.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2)
            )
        }
        return builder.build()
    }

    private fun serviceActionPendingIntent(action: String, reqCode: Int): PendingIntent {
        val intent = Intent(this, OnlineMusicPlaybackService::class.java).setAction(action)
        return PendingIntent.getService(
            this,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun ensureChannel() {
        val existing = notificationManager.getNotificationChannel(CHANNEL_ID)
        if (existing == null) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Island Online Music",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Online music streaming controls and playback status"
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            notificationManager.createNotificationChannel(ch)
        }
    }

    override fun onDestroy() {
        musicManager.detachPlaybackHost(this)
        resolveJob?.cancel()
        progressJob?.cancel()
        serviceScope.cancel()
        if (::mediaSession.isInitialized) {
            runCatching {
                mediaSession.isActive = false
                mediaSession.release()
            }
        }
        if (::player.isInitialized) {
            runCatching { player.release() }
        }
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "island_online_music_playback"
        private const val NOTIF_ID = 4421
        const val ACTION_START = "com.island.dynamic.music.ACTION_START"
        const val ACTION_PLAY_PAUSE = "com.island.dynamic.music.ACTION_PLAY_PAUSE"
        const val ACTION_NEXT = "com.island.dynamic.music.ACTION_NEXT"
        const val ACTION_PREV = "com.island.dynamic.music.ACTION_PREV"
        const val ACTION_STOP = "com.island.dynamic.music.ACTION_STOP"
    }
}
