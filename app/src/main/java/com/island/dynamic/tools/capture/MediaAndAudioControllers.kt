package com.island.dynamic.tools.capture

import android.Manifest
import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.app.WallpaperManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import androidx.core.content.ContextCompat
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.FileProvider
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.island.dynamic.R
import com.island.dynamic.core.logging.CrashLogger
import com.island.dynamic.data.repository.IslandStateCoordinator
import com.island.dynamic.data.repository.SettingsRepository
import com.island.dynamic.domain.model.CaptureMediaUi
import com.island.dynamic.domain.model.LiveActivityItem
import com.island.dynamic.domain.model.RecordingItemUi
import com.island.dynamic.domain.model.ScreenTimeAppRow
import com.island.dynamic.domain.model.WallpaperAutoSchedule
import com.island.dynamic.domain.model.WallpaperFitMode
import com.island.dynamic.domain.model.WallpaperItemUi
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CaptureAndRecorderManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val coordinator: IslandStateCoordinator,
    private val crashLogger: CrashLogger
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _captures = MutableStateFlow<List<CaptureMediaUi>>(emptyList())
    val captures: StateFlow<List<CaptureMediaUi>> = _captures.asStateFlow()

    private val _isScreenRecording = MutableStateFlow(false)
    val isScreenRecording: StateFlow<Boolean> = _isScreenRecording.asStateFlow()

    private val _recordings = MutableStateFlow<List<RecordingItemUi>>(emptyList())
    val recordings: StateFlow<List<RecordingItemUi>> = _recordings.asStateFlow()

    private val _isAudioRecording = MutableStateFlow(false)
    val isAudioRecording: StateFlow<Boolean> = _isAudioRecording.asStateFlow()

    private val _isAudioPaused = MutableStateFlow(false)
    val isAudioPaused: StateFlow<Boolean> = _isAudioPaused.asStateFlow()

    private val _audioElapsedMs = MutableStateFlow(0L)
    val audioElapsedMs: StateFlow<Long> = _audioElapsedMs.asStateFlow()

    private val _audioAmplitude = MutableStateFlow(0f)
    val audioAmplitude: StateFlow<Float> = _audioAmplitude.asStateFlow()

    private val _playingRecordingPath = MutableStateFlow<String?>(null)
    val playingRecordingPath: StateFlow<String?> = _playingRecordingPath.asStateFlow()

    var pendingScreenshotCallback: (() -> Unit)? = null
    var pendingAccessibilityScreenshotTrigger: ((onSaved: (File?) -> Unit) -> Unit)? = null

    private var audioRecorder: MediaRecorder? = null
    private var currentAudioFile: File? = null
    private var ampJob: Job? = null
    private var mediaPlayer: MediaPlayer? = null
    private var activeRecordStartMs: Long = 0L
    private var accumulatedRecordMs: Long = 0L

    fun capturesDir(): File = File(context.filesDir, "captures").apply { mkdirs() }
    fun recordingsDir(): File = File(context.filesDir, "voice_recordings").apply { mkdirs() }

    fun refreshCaptures() {
        scope.launch {
            val local = capturesDir().listFiles()?.map {
                CaptureMediaUi(
                    path = it.absolutePath,
                    name = it.name,
                    isVideo = it.extension.equals("mp4", true),
                    sizeBytes = it.length(),
                    modifiedMs = it.lastModified()
                )
            }.orEmpty()

            val publicShots = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
                ?.let { File(it, "Screenshots") }
                ?.listFiles()
                ?.take(20)
                ?.map {
                    CaptureMediaUi(it.absolutePath, it.name, false, it.length(), it.lastModified())
                }.orEmpty()

            _captures.value = (local + publicShots)
                .distinctBy { it.path }
                .sortedByDescending { it.modifiedMs }
                .take(40)
        }
    }

    fun takeInstantAccessibilityScreenshot(onComplete: (Boolean, String) -> Unit) {
        val trigger = pendingAccessibilityScreenshotTrigger
        if (trigger == null) {
            onComplete(false, "NEEDS_PROJECTION")
            return
        }
        scope.launch {
            val wasHubOpen = coordinator.uiState.value.presentationMode == com.island.dynamic.domain.model.IslandPresentationMode.EXPANDED_HUB
            if (wasHubOpen) {
                coordinator.collapseToCompactOrIdle()
                delay(240L)
            }
            withContext(Dispatchers.Main) {
                trigger { savedFile ->
                    if (savedFile != null) {
                        refreshCaptures()
                        onComplete(true, savedFile.name)
                    } else {
                        onComplete(false, "Capture failed or secure window")
                    }
                    if (wasHubOpen) {
                        coordinator.openExpandedHub(com.island.dynamic.domain.model.HubToolId.CAPTURE)
                    }
                }
            }
        }
    }

    fun takeOneShotProjectionScreenshot(resultCode: Int, data: Intent, onComplete: (Boolean, String) -> Unit) {
        pendingScreenshotCallback = { onComplete(true, "Screenshot saved") }
        val intent = Intent(context, ScreenCaptureService::class.java).apply {
            action = ScreenCaptureService.ACTION_SCREENSHOT_ONCE
            putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, resultCode)
            putExtra(ScreenCaptureService.EXTRA_DATA_INTENT, data)
        }
        context.startForegroundService(intent)
    }

    fun startScreenRecordingWithProjection(resultCode: Int, data: Intent, fps: Int = 30, includeMic: Boolean = false) {
        val intent = Intent(context, ScreenCaptureService::class.java).apply {
            action = ScreenCaptureService.ACTION_START_RECORD
            putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, resultCode)
            putExtra(ScreenCaptureService.EXTRA_DATA_INTENT, data)
            putExtra(ScreenCaptureService.EXTRA_FPS, fps)
            putExtra(ScreenCaptureService.EXTRA_MIC, includeMic)
        }
        context.startForegroundService(intent)
        _isScreenRecording.value = true
    }

    fun stopScreenRecording() {
        val intent = Intent(context, ScreenCaptureService::class.java).apply {
            action = ScreenCaptureService.ACTION_STOP_RECORD
        }
        context.startService(intent)
        _isScreenRecording.value = false
        refreshCaptures()
    }

    fun deleteCapture(path: String) {
        runCatching { File(path).delete() }
        refreshCaptures()
    }

    fun shareFile(path: String, mime: String) {
        val file = File(path)
        if (!file.exists()) return
        runCatching {
            val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Share ${file.name}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    // --- Voice Recorder ---

    fun refreshRecordings() {
        scope.launch {
            val list = recordingsDir().listFiles()?.filter { it.isFile && it.extension == "m4a" }?.map { f ->
                val dur = readAudioDurationMs(f)
                val transcriptFile = File(recordingsDir(), "${f.nameWithoutExtension}.txt")
                val tr = if (transcriptFile.exists()) transcriptFile.readText() else null
                RecordingItemUi(f.absolutePath, f.name, dur, f.length(), f.lastModified(), tr)
            }.orEmpty().sortedByDescending { it.createdAtMs }
            _recordings.value = list
        }
    }

    fun startVoiceRecording(): Result<Unit> = runCatching {
        stopAudioPlayback()
        if (_isAudioRecording.value) return@runCatching
        val file = File(recordingsDir(), "rec_${System.currentTimeMillis()}.m4a")
        currentAudioFile = file
        val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        mr.apply {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setAudioEncodingBitRate(128_000)
            setAudioSamplingRate(44_100)
            setOutputFile(file.absolutePath)
            prepare()
            start()
        }
        audioRecorder = mr
        _isAudioRecording.value = true
        _isAudioPaused.value = false
        accumulatedRecordMs = 0L
        activeRecordStartMs = System.currentTimeMillis()
        _audioElapsedMs.value = 0L
        coordinator.upsertLiveActivity(
            LiveActivityItem.ExternalLiveActivity(
                id = "recorder_active",
                sourcePackage = context.packageName,
                title = "Voice Recording",
                subtitle = "Recording in progress",
                badgeText = "REC",
                accentColorArgb = 0xFFEF4444
            )
        )
        ampJob?.cancel()
        ampJob = scope.launch {
            while (_isAudioRecording.value) {
                if (!_isAudioPaused.value) {
                    val amp = runCatching { audioRecorder?.maxAmplitude ?: 0 }.getOrDefault(0)
                    _audioAmplitude.value = (amp / 32767f).coerceIn(0f, 1f)
                    _audioElapsedMs.value = accumulatedRecordMs + (System.currentTimeMillis() - activeRecordStartMs)
                } else {
                    _audioAmplitude.value = 0f
                }
                delay(120L)
            }
        }
    }.onFailure {
        crashLogger.logError("VoiceRec", "start failed", it)
    }

    fun pauseOrResumeVoiceRecording() {
        val mr = audioRecorder ?: return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return
        runCatching {
            if (_isAudioPaused.value) {
                mr.resume()
                activeRecordStartMs = System.currentTimeMillis()
                _isAudioPaused.value = false
            } else {
                accumulatedRecordMs += (System.currentTimeMillis() - activeRecordStartMs).coerceAtLeast(0L)
                mr.pause()
                _isAudioPaused.value = true
                _audioElapsedMs.value = accumulatedRecordMs
            }
        }.onFailure { crashLogger.logError("VoiceRec", "pause/resume failed", it) }
    }

    fun stopVoiceRecording() {
        ampJob?.cancel()
        ampJob = null
        runCatching {
            audioRecorder?.stop()
            audioRecorder?.release()
        }
        audioRecorder = null
        _isAudioRecording.value = false
        _isAudioPaused.value = false
        _audioElapsedMs.value = 0L
        _audioAmplitude.value = 0f
        coordinator.removeLiveActivity("recorder_active")
        refreshRecordings()
    }

    fun togglePlayback(path: String) {
        if (_playingRecordingPath.value == path) {
            stopAudioPlayback()
            return
        }
        stopAudioPlayback()
        runCatching {
            mediaPlayer = MediaPlayer().apply {
                setDataSource(path)
                setOnCompletionListener { stopAudioPlayback() }
                prepare()
                start()
            }
            _playingRecordingPath.value = path
        }
    }

    fun stopAudioPlayback() {
        runCatching {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        mediaPlayer = null
        _playingRecordingPath.value = null
    }

    fun renameRecording(oldPath: String, newNameNoExt: String) {
        val safe = newNameNoExt.replace(Regex("[^a-zA-Z0-9._-]"), "_").trim()
        if (safe.isEmpty()) return
        val oldFile = File(oldPath)
        val newFile = File(oldFile.parentFile, "$safe.m4a")
        if (oldFile.exists() && !newFile.exists()) {
            oldFile.renameTo(newFile)
            val oldTxt = File(oldFile.parentFile, "${oldFile.nameWithoutExtension}.txt")
            if (oldTxt.exists()) oldTxt.renameTo(File(oldFile.parentFile, "$safe.txt"))
        }
        refreshRecordings()
    }

    fun saveTranscriptForRecording(path: String, text: String) {
        val f = File(path)
        File(f.parentFile, "${f.nameWithoutExtension}.txt").writeText(text, Charsets.UTF_8)
        refreshRecordings()
    }

    fun deleteRecording(path: String) {
        if (_playingRecordingPath.value == path) stopAudioPlayback()
        val f = File(path)
        f.delete()
        File(f.parentFile, "${f.nameWithoutExtension}.txt").delete()
        refreshRecordings()
    }

    private fun readAudioDurationMs(file: File): Long = runCatching {
        val mmr = android.media.MediaMetadataRetriever()
        mmr.setDataSource(file.absolutePath)
        val d = mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        mmr.release()
        d
    }.getOrDefault(0L)
}

@AndroidEntryPoint
class ScreenCaptureService : Service() {

    @Inject lateinit var crashLogger: CrashLogger
    @Inject lateinit var coordinator: IslandStateCoordinator
    @Inject lateinit var manager: CaptureAndRecorderManager
    @Inject lateinit var songRecognizerManager: com.island.dynamic.tools.music.SongRecognizerManager

    private var projection: MediaProjection? = null
    private var projectionCallback: MediaProjection.Callback? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var recorder: MediaRecorder? = null
    private var currentOutFile: File? = null

    private var songAudioProjection: MediaProjection? = null
    private var songAudioProjectionCallback: MediaProjection.Callback? = null
    private var songListenActive: Boolean = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_RECORD, ACTION_SCREENSHOT_ONCE -> {
                createChannel()
                val notif = NotificationCompat.Builder(this, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_island_notification)
                    .setContentTitle(
                        if (intent.action == ACTION_SCREENSHOT_ONCE) "Dynamic Island Screen Capture"
                        else "Dynamic Island Screen Recorder"
                    )
                    .setContentText(
                        if (intent.action == ACTION_SCREENSHOT_ONCE) "Capturing screenshot..."
                        else "Recording screen..."
                    )
                    .setOngoing(true)
                    .build()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
                } else {
                    startForeground(NOTIF_ID, notif)
                }

                val code = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                @Suppress("DEPRECATION")
                val data = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_DATA_INTENT, Intent::class.java)
                } else {
                    intent.getParcelableExtra(EXTRA_DATA_INTENT)
                }
                val fps = intent.getIntExtra(EXTRA_FPS, 30)
                val mic = intent.getBooleanExtra(EXTRA_MIC, false)
                if (data != null && code == Activity.RESULT_OK) {
                    if (intent.action == ACTION_SCREENSHOT_ONCE) captureOneShotFrame(code, data)
                    else startRecording(code, data, fps, mic)
                } else {
                    stopSelf()
                }
            }
            ACTION_START_INTERNAL_AUDIO_LISTEN -> {
                createChannel()
                val notif = NotificationCompat.Builder(this, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_island_notification)
                    .setContentTitle("Song & Gojol Finder")
                    .setContentText("Listening to phone audio (auto-stops when detected)…")
                    .setOngoing(true)
                    .build()
                val hasMicPerm = ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                val fgsStarted = runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && hasMicPerm) {
                        startForeground(
                            NOTIF_ID,
                            notif,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or
                                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                        )
                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
                    } else {
                        startForeground(NOTIF_ID, notif)
                    }
                    true
                }.getOrElse { err ->
                    crashLogger.logError("SongFinderAudio", "startForeground failed for internal audio", err)
                    false
                }
                if (!fgsStarted) {
                    songRecognizerManager.onInternalAudioProjectionFailed(
                        "Unable to start internal audio capture service. Try Mic / Speaker mode."
                    )
                    stopSongListenSession()
                    return START_NOT_STICKY
                }
                val code = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                @Suppress("DEPRECATION")
                val data = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_DATA_INTENT, Intent::class.java)
                } else {
                    intent.getParcelableExtra(EXTRA_DATA_INTENT)
                }
                if (data != null && code == Activity.RESULT_OK && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startSongInternalAudioProjection(code, data)
                } else {
                    songRecognizerManager.onInternalAudioProjectionFailed(
                        "Phone audio capture permission was not granted."
                    )
                    stopSongListenSession()
                }
            }
            ACTION_START_MIC_LISTEN -> {
                // Keep a short-lived microphone foreground service active while listening from the
                // floating overlay so Android 11–15 / HyperOS never silences mic input over TikTok/FB!
                if (recorder != null) return START_NOT_STICKY
                val hasMicPerm = ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                if (!hasMicPerm) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                createChannel()
                val notif = NotificationCompat.Builder(this, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_island_notification)
                    .setContentTitle("Song & Gojol Finder")
                    .setContentText("Listening for song or gojol…")
                    .setOngoing(true)
                    .build()
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
                    } else {
                        startForeground(NOTIF_ID, notif)
                    }
                    songListenActive = true
                }.onFailure { err ->
                    crashLogger.logInfo("SongFinderMic", "Optional mic FGS skipped: ${err.message}")
                    stopSelf()
                }
            }
            ACTION_STOP_SONG_LISTEN -> {
                stopSongListenSession()
            }
            ACTION_STOP_RECORD -> {
                stopRecordingAndSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun startRecording(resultCode: Int, data: Intent, fps: Int, mic: Boolean) {
        runCatching {
            val mpm = getSystemService(MediaProjectionManager::class.java) ?: return
            val proj = mpm.getMediaProjection(resultCode, data) ?: return
            projection = proj
            val cb = object : MediaProjection.Callback() {
                override fun onStop() {
                    stopRecordingAndSelf()
                }
            }
            projectionCallback = cb
            proj.registerCallback(cb, android.os.Handler(android.os.Looper.getMainLooper()))

            val dm = resources.displayMetrics
            val w = 720
            val rawH = (dm.heightPixels * (w.toFloat() / dm.widthPixels.coerceAtLeast(1))).toInt()
            val h = ((rawH / 16) * 16).coerceIn(640, 1920)
            val outFile = File(manager.recordingsDir().parentFile, "captures/screen_${System.currentTimeMillis()}.mp4")
                .also { it.parentFile?.mkdirs() }
            currentOutFile = outFile

            val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(this)
            else @Suppress("DEPRECATION") MediaRecorder()

            mr.apply {
                if (mic) setAudioSource(MediaRecorder.AudioSource.MIC)
                setVideoSource(MediaRecorder.VideoSource.SURFACE)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setOutputFile(outFile.absolutePath)
                setVideoSize(w, h)
                setVideoEncoder(MediaRecorder.VideoEncoder.H264)
                if (mic) setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setVideoEncodingBitRate(6_000_000)
                setVideoFrameRate(fps.coerceIn(24, 60))
                prepare()
            }
            recorder = mr
            virtualDisplay = proj.createVirtualDisplay(
                "IslandScreenRec",
                w,
                h,
                dm.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                mr.surface,
                null,
                null
            )
            mr.start()
            coordinator.updatePrivacyIndicator { it.copy(screenRecordingActive = true) }
        }.onFailure {
            crashLogger.logError("ScreenRec", "Recording failed", it)
            stopRecordingAndSelf()
        }
    }

    @android.annotation.SuppressLint("WrongConstant")
    private fun captureOneShotFrame(resultCode: Int, data: Intent) {
        val mpm = getSystemService(MediaProjectionManager::class.java) ?: return stopSelf()
        val proj = mpm.getMediaProjection(resultCode, data) ?: return stopSelf()
        projection = proj
        val dm = resources.displayMetrics
        val w = dm.widthPixels.coerceAtLeast(480)
        val h = dm.heightPixels.coerceAtLeast(640)
        val reader = android.media.ImageReader.newInstance(w, h, android.graphics.PixelFormat.RGBA_8888, 2)
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        val cb = object : MediaProjection.Callback() {
            override fun onStop() {
                runCatching { reader.close() }
                stopRecordingAndSelf()
            }
        }
        projectionCallback = cb
        proj.registerCallback(cb, handler)
        virtualDisplay = proj.createVirtualDisplay(
            "IslandShotOnce",
            w,
            h,
            dm.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            handler
        )
        reader.setOnImageAvailableListener({ ir ->
            val img = ir.acquireLatestImage() ?: return@setOnImageAvailableListener
            ir.setOnImageAvailableListener(null, null)
            CoroutineScope(Dispatchers.IO).launch {
                runCatching {
                    val plane = img.planes[0]
                    val buffer = plane.buffer
                    val pixelStride = plane.pixelStride
                    val rowStride = plane.rowStride
                    val rowPadding = rowStride - pixelStride * w
                    val rawBmp = Bitmap.createBitmap(w + rowPadding / pixelStride, h, Bitmap.Config.ARGB_8888)
                    rawBmp.copyPixelsFromBuffer(buffer)
                    val cropped = Bitmap.createBitmap(rawBmp, 0, 0, w, h)
                    val outFile = File(manager.capturesDir(), "shot_${System.currentTimeMillis()}.png")
                    FileOutputStream(outFile).use { cropped.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    rawBmp.recycle()
                    cropped.recycle()
                    manager.refreshCaptures()
                }.onFailure {
                    crashLogger.logError("CaptureShot", "MediaProjection shot failed", it)
                }
                img.close()
                handler.post {
                    runCatching { reader.close() }
                    manager.pendingScreenshotCallback?.invoke()
                    manager.pendingScreenshotCallback = null
                    stopRecordingAndSelf()
                }
            }
        }, handler)
    }

    private fun stopRecordingAndSelf() {
        runCatching {
            recorder?.stop()
            recorder?.release()
        }
        recorder = null
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { projectionCallback?.let { projection?.unregisterCallback(it) } }
        projectionCallback = null
        runCatching { projection?.stop() }
        projection = null
        coordinator.updatePrivacyIndicator { it.copy(screenRecordingActive = false) }
        manager.refreshCaptures()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun startSongInternalAudioProjection(resultCode: Int, data: Intent) {
        releaseSongAudioProjection()
        val mpm = getSystemService(MediaProjectionManager::class.java)
        val proj = runCatching { mpm?.getMediaProjection(resultCode, data) }.getOrNull()
        if (proj == null) {
            songRecognizerManager.onInternalAudioProjectionFailed(
                "Could not initialize phone audio capture. Try Mic / Speaker mode."
            )
            stopSongListenSession()
            return
        }
        songAudioProjection = proj
        songListenActive = true
        val cb = object : MediaProjection.Callback() {
            override fun onStop() {
                songRecognizerManager.onInternalAudioProjectionStoppedExternally()
                stopSongListenSession()
            }
        }
        songAudioProjectionCallback = cb
        runCatching {
            proj.registerCallback(cb, android.os.Handler(android.os.Looper.getMainLooper()))
        }
        songRecognizerManager.onInternalAudioProjectionReady(proj)
    }

    private fun releaseSongAudioProjection() {
        runCatching { songAudioProjectionCallback?.let { songAudioProjection?.unregisterCallback(it) } }
        songAudioProjectionCallback = null
        runCatching { songAudioProjection?.stop() }
        songAudioProjection = null
    }

    private fun stopSongListenSession() {
        songListenActive = false
        releaseSongAudioProjection()
        if (recorder == null && virtualDisplay == null) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    override fun onDestroy() {
        releaseSongAudioProjection()
        runCatching { recorder?.release() }
        runCatching { virtualDisplay?.release() }
        runCatching { projection?.stop() }
        super.onDestroy()
    }

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Screen Capture", NotificationManager.IMPORTANCE_LOW))
        }
    }

    companion object {
        const val ACTION_START_RECORD = "com.island.dynamic.CAPTURE_START"
        const val ACTION_SCREENSHOT_ONCE = "com.island.dynamic.CAPTURE_SHOT_ONCE"
        const val ACTION_STOP_RECORD = "com.island.dynamic.CAPTURE_STOP"
        const val ACTION_START_INTERNAL_AUDIO_LISTEN = "com.island.dynamic.SONG_INTERNAL_AUDIO_START"
        const val ACTION_START_MIC_LISTEN = "com.island.dynamic.SONG_MIC_LISTEN_START"
        const val ACTION_STOP_SONG_LISTEN = "com.island.dynamic.SONG_LISTEN_STOP"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_DATA_INTENT = "result_data"
        const val EXTRA_FPS = "fps"
        const val EXTRA_MIC = "mic"
        private const val CHANNEL_ID = "island_capture"
        private const val NOTIF_ID = 2049
    }
}

@Singleton
class ScreenTimeRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    fun hasUsageStatsPermission(): Boolean {
        val usm = context.getSystemService(UsageStatsManager::class.java) ?: return false
        val now = System.currentTimeMillis()
        val stats = runCatching { usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 86_400_000L, now) }.getOrNull()
        return !stats.isNullOrEmpty()
    }

    suspend fun loadDailyScreenTime(): Pair<Long, List<ScreenTimeAppRow>> = withContext(Dispatchers.IO) {
        val usm = context.getSystemService(UsageStatsManager::class.java)
            ?: return@withContext 0L to emptyList()
        val cal = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
        }
        val stats = runCatching {
            usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, cal.timeInMillis, System.currentTimeMillis())
        }.getOrNull().orEmpty()
        val pm = context.packageManager
        val rows = stats.filter { it.totalTimeInForeground > 10_000L }
            .groupBy { it.packageName }
            .map { (pkg, entries) ->
                val ms = entries.maxOf { it.totalTimeInForeground }
                val label = runCatching {
                    pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
                }.getOrDefault(pkg)
                ScreenTimeAppRow(pkg, label, ms)
            }
            .sortedByDescending { it.foregroundMs }
            .take(12)
        val total = rows.sumOf { it.foregroundMs }
        total to rows
    }

    suspend fun loadHourlyActivityBuckets(): List<Float> = withContext(Dispatchers.IO) {
        val usm = context.getSystemService(UsageStatsManager::class.java)
            ?: return@withContext List(24) { 0f }
        val cal = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
        }
        val dayStart = cal.timeInMillis
        val stats = runCatching {
            usm.queryUsageStats(UsageStatsManager.INTERVAL_BEST, dayStart, System.currentTimeMillis())
        }.getOrNull().orEmpty()
        val buckets = LongArray(24)
        stats.filter { it.totalTimeInForeground > 5_000L && it.lastTimeUsed >= dayStart }.forEach { st ->
            val h = java.util.Calendar.getInstance().apply { timeInMillis = st.lastTimeUsed }
                .get(java.util.Calendar.HOUR_OF_DAY).coerceIn(0, 23)
            buckets[h] += st.totalTimeInForeground
        }
        val maxVal = buckets.maxOrNull()?.coerceAtLeast(1L) ?: 1L
        buckets.map { (it.toFloat() / maxVal).coerceIn(0f, 1f) }
    }
}

@Singleton
class WallpaperController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val crashLogger: CrashLogger
) {
    val curatedWallpapers: List<WallpaperItemUi> = listOf(
        WallpaperItemUi("obs_slate", "Obsidian Horizon", "Crest Studio (Bundled)", "curated://obsidian", false, 0xFF0F172A),
        WallpaperItemUi("emerald_mist", "Emerald Mist", "Crest Studio (Bundled)", "curated://emerald", false, 0xFF064E3B),
        WallpaperItemUi("sunset_coral", "Amber Eclipse", "Crest Studio (Bundled)", "curated://amber", false, 0xFF7C2D12),
        WallpaperItemUi("indigo_aura", "Indigo Aura", "Crest Studio (Bundled)", "curated://indigo", false, 0xFF312E81),
        WallpaperItemUi("nordic_paper", "Minimal Paper", "Crest Studio (Bundled)", "curated://paper", false, 0xFFE2E8F0)
    )

    suspend fun applyWallpaper(
        item: WallpaperItemUi,
        targetFlags: Int, // WallpaperManager.FLAG_SYSTEM, FLAG_LOCK, or both
        fitMode: WallpaperFitMode
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val wm = WallpaperManager.getInstance(context)
            val bmp = renderWallpaperBitmap(item, wm.desiredMinimumWidth.coerceIn(1080, 1440), wm.desiredMinimumHeight.coerceIn(2200, 3200), fitMode)
            try {
                wm.setBitmap(bmp, null, true, targetFlags)
            } finally {
                bmp.recycle()
            }
            Unit
        }.onFailure {
            crashLogger.logError("Wallpaper", "Failed to set wallpaper", it)
        }
    }

    fun renderWallpaperBitmap(item: WallpaperItemUi, w: Int, h: Int, fitMode: WallpaperFitMode): Bitmap {
        if (item.isLocalFile) {
            val raw = runCatching {
                val uri = Uri.parse(item.sourceUrlOrPath)
                context.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it) }
                    ?: android.graphics.BitmapFactory.decodeFile(item.sourceUrlOrPath)
            }.getOrNull()
            if (raw != null) {
                val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(out)
                canvas.drawColor(Color.BLACK)
                val scale = when (fitMode) {
                    WallpaperFitMode.FILL -> maxOf(w.toFloat() / raw.width, h.toFloat() / raw.height)
                    WallpaperFitMode.FIT -> minOf(w.toFloat() / raw.width, h.toFloat() / raw.height)
                    WallpaperFitMode.STRETCH -> 1f
                    WallpaperFitMode.CENTER -> 1f
                }
                val dstW = if (fitMode == WallpaperFitMode.STRETCH) w.toFloat() else raw.width * scale
                val dstH = if (fitMode == WallpaperFitMode.STRETCH) h.toFloat() else raw.height * scale
                val left = (w - dstW) / 2f
                val top = (h - dstH) / 2f
                canvas.drawBitmap(raw, null, android.graphics.RectF(left, top, left + dstW, top + dstH), Paint(Paint.FILTER_BITMAP_FLAG))
                raw.recycle()
                return out
            }
        }
        // Crisp bundled procedural gradient wallpapers (zero offline failures!)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val (c1, c2, c3) = when (item.id) {
            "emerald_mist" -> Triple(Color.parseColor("#022C22"), Color.parseColor("#065F46"), Color.parseColor("#0F172A"))
            "sunset_coral" -> Triple(Color.parseColor("#18181B"), Color.parseColor("#9A3412"), Color.parseColor("#F59E0B"))
            "indigo_aura" -> Triple(Color.parseColor("#090D16"), Color.parseColor("#3730A3"), Color.parseColor("#7C3AED"))
            "nordic_paper" -> Triple(Color.parseColor("#F4F4F0"), Color.parseColor("#E5E7EB"), Color.parseColor("#D1D5DB"))
            else -> Triple(Color.parseColor("#030712"), Color.parseColor("#0F172A"), Color.parseColor("#1E3A8A"))
        }
        val grad = android.graphics.LinearGradient(
            0f, 0f, w.toFloat(), h.toFloat(),
            intArrayOf(c1, c2, c3),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply { shader = grad })
        // Crest signature subtle wavy contour ribbons
        val ribbonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (w * 0.032f).coerceAtLeast(18f)
            color = if (item.id == "nordic_paper") Color.argb(30, 15, 23, 42) else Color.argb(45, 255, 255, 255)
        }
        for (band in 0..7) {
            val path = android.graphics.Path()
            val yBase = h * (0.14f + band * 0.11f)
            path.moveTo(-w * 0.1f, yBase)
            path.cubicTo(
                w * 0.3f, yBase - h * 0.08f,
                w * 0.7f, yBase + h * 0.09f,
                w * 1.1f, yBase - h * 0.03f
            )
            canvas.drawPath(path, ribbonPaint)
        }
        return bmp
    }

    fun updateAutoSchedule(schedule: WallpaperAutoSchedule) {
        val wm = WorkManager.getInstance(context)
        if (schedule == WallpaperAutoSchedule.OFF) {
            wm.cancelUniqueWork("wallpaper_auto_rotate")
            return
        }
        val hours = if (schedule == WallpaperAutoSchedule.HOURLY) 1L else 24L
        val req = PeriodicWorkRequestBuilder<WallpaperRotateWorker>(hours, TimeUnit.HOURS).build()
        wm.enqueueUniquePeriodicWork("wallpaper_auto_rotate", ExistingPeriodicWorkPolicy.UPDATE, req)
    }
}

@HiltWorker
class WallpaperRotateWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val wallpaperController: WallpaperController,
    private val settingsRepository: SettingsRepository
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val settings = settingsRepository.getCurrent()
        val chosen = wallpaperController.curatedWallpapers.random()
        wallpaperController.applyWallpaper(chosen, WallpaperManager.FLAG_SYSTEM, settings.wallpaperFitMode)
        return Result.success()
    }
}

@HiltWorker
class WaterReminderWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val nm = applicationContext.getSystemService(NotificationManager::class.java) ?: return Result.success()
        val chan = "island_water_reminder"
        if (nm.getNotificationChannel(chan) == null) {
            nm.createNotificationChannel(NotificationChannel(chan, "Water Reminder", NotificationManager.IMPORTANCE_DEFAULT))
        }
        val notif = NotificationCompat.Builder(applicationContext, chan)
            .setSmallIcon(R.drawable.ic_island_notification)
            .setContentTitle("Hydration Check")
            .setContentText("Time to drink a glass of water (250 ml)")
            .setAutoCancel(true)
            .build()
        nm.notify(2099, notif)
        return Result.success()
    }
}
