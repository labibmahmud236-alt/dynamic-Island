package com.island.dynamic.tools.downloader

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.island.dynamic.MainActivity
import com.island.dynamic.R
import com.island.dynamic.core.logging.CrashLogger
import com.island.dynamic.domain.model.HubToolId
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import dagger.hilt.android.AndroidEntryPoint
import java.io.File
import java.io.IOException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import javax.inject.Inject
import kotlin.math.roundToInt

/**
 * Foreground service executing on-device yt-dlp + FFmpeg + QuickJS queue tasks.
 */
@AndroidEntryPoint
class VideoDownloadService : Service() {

    @Inject lateinit var downloadManager: VideoDownloadManager
    @Inject lateinit var crashLogger: CrashLogger

    private var executor: ExecutorService? = null

    @Volatile
    private var workerBusy: Boolean = false

    @Volatile
    private var cancelled: Boolean = false

    @Volatile
    private var currentProcessId: String? = null

    @Volatile
    private var lastNotifMs: Long = 0L

    override fun onCreate() {
        super.onCreate()
        executor = Executors.newSingleThreadExecutor()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                cancelled = true
                currentProcessId?.let { pid ->
                    runCatching { YoutubeDL.getInstance().destroyProcessById(pid) }
                }
                if (!workerBusy) stopSelf()
            }

            ACTION_UPDATE -> {
                startForegroundSafely("Updating yt-dlp engine...", indeterminate = true, percent = -1f)
                executor?.execute {
                    try {
                        val res = YoutubeDlEngineHolder.updateEngine(this)
                        downloadManager.onEngineUpdateCompleted(
                            res.getOrElse { "Update error: ${YoutubeDlEngineHolder.readableError(it)}" }
                        )
                    } finally {
                        if (!workerBusy) stopForegroundAndSelf()
                    }
                }
            }

            ACTION_START_QUEUE -> {
                startForegroundSafely("Preparing media downloader...", indeterminate = true, percent = -1f)
                if (!workerBusy) {
                    workerBusy = true
                    executor?.execute { processQueueLoop() }
                }
            }

            else -> {
                if (!workerBusy) stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun processQueueLoop() {
        try {
            while (true) {
                val task = downloadManager.pollNextQueuedTask() ?: break
                cancelled = false
                runSingleTask(task)
            }
        } finally {
            workerBusy = false
            currentProcessId = null
            stopForegroundAndSelf()
        }
    }

    private fun runSingleTask(task: DownloadTaskUi) {
        var tempDir: File? = null
        try {
            downloadManager.updateActiveTaskState(
                task.copy(
                    preparing = !YoutubeDlEngineHolder.isReady,
                    isRunning = true,
                    statusText = if (YoutubeDlEngineHolder.isReady) "Starting..." else "Preparing Python & FFmpeg...",
                    detailLine = if (YoutubeDlEngineHolder.isReady) task.url else "Initializing on-device engine..."
                )
            )
            updateNotification("Starting ${task.title}...", indeterminate = true, percent = -1f)

            if (!YoutubeDlEngineHolder.ensureInitialized(this)) {
                throw IllegalStateException("Engine init failed: ${YoutubeDlEngineHolder.lastError}")
            }
            if (cancelled) throw YoutubeDL.CanceledException()

            val base = getExternalFilesDir(null) ?: filesDir
            tempDir = File(base, "island_dl_tmp").apply {
                deleteRecursively()
                if (!mkdirs()) throw IOException("Failed to create temp folder")
            }

            downloadManager.updateActiveTaskState(
                task.copy(
                    preparing = false,
                    isRunning = true,
                    progress = -1f,
                    statusText = "Fetching stream...",
                    detailLine = task.url
                )
            )

            val request = buildRequest(task, tempDir)
            val pid = "island_dl_${System.currentTimeMillis()}"
            currentProcessId = pid

            val response = YoutubeDL.getInstance().execute(request, pid) { progress, _, line ->
                if (!cancelled) {
                    val pct = progress.coerceIn(0f, 100f)
                    val cleanLine = line.trim().take(200)
                    downloadManager.updateActiveTaskState(
                        task.copy(
                            preparing = false,
                            isRunning = true,
                            progress = if (progress >= 0f) pct else -1f,
                            statusText = if (progress >= 0f) "Downloading ${pct.roundToInt()}%" else "Processing...",
                            detailLine = cleanLine.ifBlank { task.url }
                        )
                    )
                    if (progress >= 0f) {
                        updateNotification("Downloading ${pct.roundToInt()}%", indeterminate = false, percent = pct)
                    }
                }
            }
            currentProcessId = null

            if (cancelled) throw YoutubeDL.CanceledException()
            if (response.exitCode != 0) {
                val errTail = stripAnsi(response.err).ifBlank { stripAnsi(response.out) }.takeLast(550)
                throw IOException(errTail.ifBlank { "Download failed (exit ${response.exitCode})" })
            }

            downloadManager.updateActiveTaskState(
                task.copy(
                    preparing = false,
                    isRunning = true,
                    progress = 100f,
                    statusText = "Saving to gallery...",
                    detailLine = "Writing to MediaStore"
                )
            )

            val allTempFiles = tempDir.walkTopDown()
                .filter { it.isFile && it.length() > 0L }
                .toList()
            val thumbExts = setOf("jpg", "jpeg", "png", "webp")
            val ignoredExts = setOf("part", "ytdl", "temp", "json", "vtt", "srt", "ass", "lrc", "description")
            val thumbFiles = allTempFiles.filter { it.extension.lowercase() in thumbExts }
            val files = allTempFiles.filterNot { f ->
                val ext = f.extension.lowercase()
                ext in thumbExts || ext in ignoredExts
            }

            val savedResults = mutableListOf<SavedMediaResult>()
            var saveError: String? = null
            for (f in files) {
                try {
                    val baseName = f.nameWithoutExtension
                    val matchedThumb = thumbFiles.firstOrNull { it.nameWithoutExtension == baseName }
                        ?: thumbFiles.firstOrNull {
                            val tBase = it.nameWithoutExtension
                            tBase.isNotBlank() && (baseName.contains(tBase) || tBase.contains(baseName))
                        }
                        ?: if (files.size == 1) thumbFiles.firstOrNull() else null
                    savedResults += MediaStoreSaver.saveToPublicMediaStore(this, f, matchedThumb)
                } catch (t: Throwable) {
                    if (saveError == null) saveError = YoutubeDlEngineHolder.readableError(t)
                }
            }

            if (savedResults.isEmpty()) {
                throw IOException(saveError ?: "No completed media file produced")
            }

            downloadManager.recordSavedItems(task, savedResults)
            downloadManager.updateActiveTaskState(null)
            postDoneNotification(savedResults.size, savedResults.first().displayName)
        } catch (t: Throwable) {
            currentProcessId = null
            val wasCancelled = cancelled || t is YoutubeDL.CanceledException
            val msg = if (wasCancelled) {
                "Download cancelled"
            } else {
                val detail = stripAnsi(YoutubeDlEngineHolder.readableError(t)).removePrefix("ERROR:").trim()
                crashLogger.logError("Downloader", "Download failed for ${task.url}", t)
                "Failed: ${detail.takeLast(320)}"
            }
            downloadManager.onDownloadFinishedWithMessage(msg)
        } finally {
            runCatching { tempDir?.deleteRecursively() }
        }
    }

    private fun buildRequest(task: DownloadTaskUi, tempDir: File): YoutubeDLRequest {
        val req = YoutubeDLRequest(task.url)
        req.addOption("--no-mtime")
        req.addOption("--newline")
        req.addOption("--windows-filenames")
        req.addOption("--write-thumbnail")
        req.addOption("--concurrent-fragments", 4)
        req.addOption("--retries", 10)
        req.addOption("--fragment-retries", 10)
        req.addOption("-o", File(tempDir, "%(title).140B [%(id)s].%(ext)s").absolutePath)
        req.addOption(if (task.isPlaylist) "--yes-playlist" else "--no-playlist")

        val cookiesPath = downloadManager.getCookiesFilePath()
        if (task.useCookies && !cookiesPath.isNullOrBlank()) {
            req.addOption("--cookies", cookiesPath)
        }

        if (task.category == DownloadMediaCategory.AUDIO) {
            req.addOption("-x")
            req.addOption("--audio-format", task.audioFormat.ytDlpCodec)
            req.addOption("--audio-quality", task.audioFormat.qualityArg)
            req.addOption("-f", "ba/b")
        } else {
            req.addOption("-f", task.videoQuality.formatSelector)
            req.addOption("--merge-output-format", "mp4")
        }
        return req
    }

    private fun stripAnsi(raw: String?): String =
        raw?.replace(Regex("\u001B\\[[;\\d]*[ -/]*[@-~]"), "")?.trim().orEmpty()

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Media Downloader", NotificationManager.IMPORTANCE_LOW).apply {
                    setShowBadge(false)
                    setSound(null, null)
                }
            )
        }
    }

    private fun startForegroundSafely(text: String, indeterminate: Boolean, percent: Float) {
        val notif = buildNotification(text, indeterminate, percent, ongoing = true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_FG, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIF_FG, notif)
        }
        lastNotifMs = System.currentTimeMillis()
    }

    private fun updateNotification(text: String, indeterminate: Boolean, percent: Float) {
        val now = System.currentTimeMillis()
        if (now - lastNotifMs < 900L) return
        lastNotifMs = now
        val nm = getSystemService(NotificationManager::class.java) ?: return
        nm.notify(NOTIF_FG, buildNotification(text, indeterminate, percent, ongoing = true))
    }

    private fun postDoneNotification(count: Int, firstTitle: String) {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val notif = baseBuilder()
            .setSmallIcon(R.drawable.ic_island_notification)
            .setContentTitle("Download complete ($count)")
            .setContentText(firstTitle)
            .setOngoing(false)
            .setAutoCancel(true)
            .build()
        nm.notify(NOTIF_DONE, notif)
    }

    private fun buildNotification(text: String, indeterminate: Boolean, percent: Float, ongoing: Boolean): Notification {
        val builder = baseBuilder()
            .setSmallIcon(R.drawable.ic_island_notification)
            .setContentTitle("Island Downloader")
            .setContentText(text)
            .setOngoing(ongoing)
            .setOnlyAlertOnce(true)
        if (indeterminate) {
            builder.setProgress(0, 0, true)
        } else if (percent >= 0f) {
            builder.setProgress(100, percent.roundToInt(), false)
        }
        return builder.build()
    }

    private fun baseBuilder(): NotificationCompat.Builder {
        val open = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra("open_hub_tool", HubToolId.VIDEO_DOWNLOADER.name)
        }
        val pi = PendingIntent.getActivity(
            this,
            901,
            open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID).setContentIntent(pi)
    }

    private fun stopForegroundAndSelf() {
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    override fun onDestroy() {
        executor?.shutdownNow()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val ACTION_START_QUEUE = "com.island.dynamic.DL_START_QUEUE"
        private const val ACTION_CANCEL = "com.island.dynamic.DL_CANCEL"
        private const val ACTION_UPDATE = "com.island.dynamic.DL_UPDATE"
        private const val CHANNEL_ID = "island_media_downloader"
        private const val NOTIF_FG = 8756
        private const val NOTIF_DONE = 8757

        fun enqueueStart(context: Context) {
            val i = Intent(context, VideoDownloadService::class.java).apply { action = ACTION_START_QUEUE }
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(i) else context.startService(i)
        }

        fun cancelActive(context: Context) {
            val i = Intent(context, VideoDownloadService::class.java).apply { action = ACTION_CANCEL }
            runCatching { context.startService(i) }
        }

        fun requestEngineUpdate(context: Context) {
            val i = Intent(context, VideoDownloadService::class.java).apply { action = ACTION_UPDATE }
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(i) else context.startService(i)
        }
    }
}
