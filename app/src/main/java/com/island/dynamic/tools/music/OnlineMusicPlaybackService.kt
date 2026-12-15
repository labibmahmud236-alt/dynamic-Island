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
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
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
    private var metadataJob: Job? = null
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
            ACTION_PLAY_LOCAL_URI -> {
                val uri = intent.data
                    ?: intent.clipData?.getItemAt(0)?.uri
                    ?: intent.getStringExtra(EXTRA_LOCAL_URI_STRING)?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
                val mime = intent.getStringExtra(EXTRA_MIME_TYPE) ?: intent.type
                if (uri != null) {
                    playLocalUri(uri, mime)
                }
            }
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
                12_000, // minBufferMs
                50_000, // maxBufferMs
                500,    // bufferForPlaybackMs (instant start!)
                1_200   // bufferForPlaybackAfterRebufferMs
            )
            .build()

        player = ExoPlayer.Builder(this)
            .setAudioAttributes(audioAttributes, true) // automatic AudioFocus handling!
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setLoadControl(loadControl)
            .build()

        // Strictly audio-only playback: never allocate video decoders or render video frames
        // even when playing audio directly out of local MP4/MKV/WEBM/MOV video files!
        player.trackSelectionParameters = player.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .build()

        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    val track = currentTrack
                    if (track != null && track.isLocalMedia) {
                        val tracks = player.currentTracks
                        val hasAudio = tracks.groups.any { it.type == C.TRACK_TYPE_AUDIO }
                        if (!tracks.isEmpty && !hasAudio) {
                            val msg = getString(R.string.local_media_no_audio_track)
                            Toast.makeText(this@OnlineMusicPlaybackService, msg, Toast.LENGTH_SHORT).show()
                            player.stop()
                            musicManager.onServiceError(msg)
                            updateMediaSessionState(PlaybackState.STATE_ERROR)
                            updateNotification()
                            return
                        }
                        val dur = player.duration.takeIf { it > 0L } ?: track.durationMs
                        val updatedTrack = if (dur > 0L && dur != track.durationMs) {
                            track.copy(durationMs = dur, durationText = MusicFormatUtils.formatMs(dur))
                        } else {
                            track
                        }
                        currentTrack = updatedTrack
                        val formatLabel = describeLocalAudioTrack(updatedTrack)
                        musicManager.onLocalTrackMetadataUpdated(updatedTrack, formatLabel = formatLabel)
                        updateMediaSessionMetadata(updatedTrack, currentArtwork, dur)
                    }
                }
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
                if (track != null && !track.isLocalMedia && retryCountForTrack < 2) {
                    retryCountForTrack += 1
                    val resumeAt = player.currentPosition.coerceAtLeast(lastKnownPositionMs)
                    YtMusicClient.invalidateStreamCache(track.videoId)
                    resolveAndPlay(track, startPositionMs = resumeAt, forceRefresh = true)
                } else {
                    val msg = if (track?.isLocalMedia == true) {
                        getString(R.string.local_media_playback_failed)
                    } else {
                        "Stream error: ${error.cause?.message ?: error.message ?: "Playback failed"}"
                    }
                    if (track?.isLocalMedia == true) {
                        Toast.makeText(this@OnlineMusicPlaybackService, msg, Toast.LENGTH_SHORT).show()
                    }
                    musicManager.onServiceError(msg)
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
        metadataJob?.cancel()
        currentTrack = track
        currentArtwork = ArtworkCache.peek(track.thumbnailUrl)
        retryCountForTrack = 0
        lastKnownPositionMs = startPositionMs

        updateMediaSessionMetadata(track, currentArtwork, track.durationMs)
        updateMediaSessionState(PlaybackState.STATE_BUFFERING)
        ensureForegroundNotification()

        if (track.isLocalMedia && track.localUri.isNotBlank()) {
            val uri = Uri.parse(track.localUri)
            startLocalExoPlayback(uri, startPositionMs = startPositionMs)
            val existingArt = currentArtwork
            if (existingArt != null) {
                musicManager.onLocalTrackMetadataUpdated(track = track, artwork = existingArt)
                updateMediaSessionMetadata(track, existingArt, track.durationMs)
                updateNotification()
            } else {
                val targetId = track.videoId
                val artKey = track.thumbnailUrl.ifBlank { LocalMediaHelper.buildLocalArtworkKey(targetId) }
                metadataJob = serviceScope.launch {
                    val bmp = LocalDeviceMediaRepository.loadLocalThumbnailBitmap(
                        context = applicationContext,
                        uri = uri,
                        isVideo = track.isVideoAudioOnly,
                        cacheKey = artKey
                    )
                    if (bmp != null && currentTrack?.videoId == targetId) {
                        currentArtwork = bmp
                        val dur = player.duration.takeIf { it > 0L } ?: track.durationMs
                        musicManager.onLocalTrackMetadataUpdated(track = track, artwork = bmp)
                        updateMediaSessionMetadata(track, bmp, dur)
                        updateNotification()
                    }
                }
            }
            return
        }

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

    private fun playLocalUri(uri: Uri, mimeType: String?) {
        playNonce += 1L
        resolveJob?.cancel()
        metadataJob?.cancel()
        retryCountForTrack = 0
        lastKnownPositionMs = 0L

        val initialTrack = LocalMediaHelper.buildInitialLocalTrack(
            uriString = uri.toString(),
            displayName = uri.lastPathSegment,
            mimeType = mimeType
        )
        currentTrack = initialTrack
        currentArtwork = ArtworkCache.peek(LocalMediaHelper.buildLocalArtworkKey(initialTrack.videoId))

        musicManager.onLocalMediaPlaybackStarted(initialTrack, currentArtwork)
        updateMediaSessionMetadata(initialTrack, currentArtwork, initialTrack.durationMs)
        updateMediaSessionState(PlaybackState.STATE_BUFFERING)
        ensureForegroundNotification()

        // Start audio-only playback immediately with zero wait for thumbnail extraction
        startLocalExoPlayback(uri, startPositionMs = 0L)

        // Enrich title, artist, duration, and embedded art / video preview frame in background
        val targetId = initialTrack.videoId
        metadataJob = serviceScope.launch {
            val inspection = LocalMediaHelper.inspectLocalMedia(applicationContext, uri, mimeType)
            if (currentTrack?.videoId != targetId) return@launch
            val liveDur = player.duration.takeIf { it > 0L } ?: inspection.track.durationMs
            val enriched = inspection.track.copy(
                durationMs = liveDur,
                durationText = if (liveDur > 0L) MusicFormatUtils.formatMs(liveDur) else inspection.track.durationText
            )
            currentTrack = enriched
            if (inspection.artwork != null) {
                currentArtwork = inspection.artwork
            }
            val formatLabel = describeLocalAudioTrack(enriched)
            musicManager.onLocalTrackMetadataUpdated(
                track = enriched,
                artwork = inspection.artwork,
                formatLabel = formatLabel
            )
            updateMediaSessionMetadata(enriched, currentArtwork, liveDur)
            updateNotification()
        }
    }

    private fun startLocalExoPlayback(uri: Uri, startPositionMs: Long) {
        resolveJob?.cancel()
        player.stop()
        val dataSourceFactory = DefaultDataSource.Factory(this)
        val mediaItem = MediaItem.fromUri(uri)
        val source = ProgressiveMediaSource.Factory(dataSourceFactory).createMediaSource(mediaItem)
        player.setMediaSource(source)
        if (startPositionMs > 0L) {
            player.seekTo(startPositionMs)
        }
        player.prepare()
        player.playWhenReady = true
        publishPlayerProgress()
    }

    private fun describeLocalAudioTrack(track: MusicTrack): String {
        val prefix = if (track.isVideoAudioOnly) "Video → Audio" else "Local Audio"
        val audioFormat = player.currentTracks.groups
            .firstOrNull { it.type == C.TRACK_TYPE_AUDIO && it.length > 0 }
            ?.getTrackFormat(0)
        val mime = audioFormat?.sampleMimeType.orEmpty().lowercase()
        val codec = when {
            "mpeg" in mime || "mp3" in mime -> "MP3"
            "mp4a" in mime || "aac" in mime -> "AAC"
            "opus" in mime -> "OPUS"
            "vorbis" in mime -> "OGG"
            "flac" in mime -> "FLAC"
            "raw" in mime || "pcm" in mime -> "WAV"
            "ac3" in mime || "eac3" in mime -> "AC3"
            "amr" in mime -> "AMR"
            else -> ""
        }
        val kbps = audioFormat?.bitrate?.takeIf { it > 0 }?.div(1000)
        val khz = audioFormat?.sampleRate?.takeIf { it > 0 }?.let { sr ->
            if (sr % 1000 == 0) "${sr / 1000} kHz" else "%.1f kHz".format(sr / 1000f)
        }
        val details = listOfNotNull(
            codec.takeIf { it.isNotBlank() },
            kbps?.let { "$it kbps" } ?: khz
        )
        return if (details.isNotEmpty()) "$prefix • ${details.joinToString(" • ")}" else "$prefix • Dynamic Island"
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

                val source = if (resolved.isHls) {
                    val hlsHttpFactory = DefaultHttpDataSource.Factory()
                        .setUserAgent(resolved.userAgent)
                        .setConnectTimeoutMs(10_000)
                        .setReadTimeoutMs(12_000)
                        .setAllowCrossProtocolRedirects(true)
                    val mediaItem = MediaItem.Builder()
                        .setUri(resolved.audioUrl)
                        .setMimeType(MimeTypes.APPLICATION_M3U8)
                        .build()
                    HlsMediaSource.Factory(hlsHttpFactory)
                        .setAllowChunklessPreparation(true)
                        .createMediaSource(mediaItem)
                } else {
                    val httpFactory = ChunkedRangeHttpDataSource.Factory(
                        userAgent = resolved.userAgent,
                        knownContentLength = resolved.contentLength
                    )
                    val mediaItem = MediaItem.Builder()
                        .setUri(resolved.audioUrl)
                        .setMimeType(resolved.mimeType)
                        .build()
                    ProgressiveMediaSource.Factory(httpFactory).createMediaSource(mediaItem)
                }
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
        metadataJob?.cancel()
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
        metadataJob?.cancel()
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
        const val ACTION_PLAY_LOCAL_URI = "com.island.dynamic.music.ACTION_PLAY_LOCAL_URI"
        const val EXTRA_MIME_TYPE = "com.island.dynamic.music.EXTRA_MIME_TYPE"
        const val EXTRA_LOCAL_URI_STRING = "com.island.dynamic.music.EXTRA_LOCAL_URI_STRING"
        const val ACTION_PLAY_PAUSE = "com.island.dynamic.music.ACTION_PLAY_PAUSE"
        const val ACTION_NEXT = "com.island.dynamic.music.ACTION_NEXT"
        const val ACTION_PREV = "com.island.dynamic.music.ACTION_PREV"
        const val ACTION_STOP = "com.island.dynamic.music.ACTION_STOP"
    }
}
