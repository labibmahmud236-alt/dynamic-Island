package com.island.dynamic.system.media

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.core.content.ContextCompat
import com.island.dynamic.core.logging.CrashLogger
import com.island.dynamic.data.repository.IslandStateCoordinator
import com.island.dynamic.system.service.IslandForegroundService
import com.island.dynamic.tools.music.OnlineMusicPlaybackService
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Truly zero-window headless Activity registered for `ACTION_VIEW` on local audio and video MIME types.
 *
 * When a user taps any local audio or video file in a File Manager, Gallery, Downloads, or chat app
 * and chooses Dynamic Island:
 *  - NO visible app window or video player ever opens (stays seamlessly on the caller screen).
 *  - Audio files play directly inside Dynamic Island via `OnlineMusicPlaybackService`.
 *  - Video files play strictly AUDIO-ONLY inside Dynamic Island (video track disabled).
 *  - `FLAG_GRANT_READ_URI_PERMISSION` is forwarded directly to `OnlineMusicPlaybackService` BEFORE
 *    this trampoline Activity calls `finish()`, so ExoPlayer reads even huge `content://` files
 *    with zero disk copy and zero permission loss.
 */
@AndroidEntryPoint
class IslandMediaIntentActivity : ComponentActivity() {

    @Inject lateinit var coordinator: IslandStateCoordinator
    @Inject lateinit var crashLogger: CrashLogger

    override fun onCreate(savedInstanceState: Bundle?) {
        disableTransitions()
        super.onCreate(savedInstanceState)
        handleIncomingMediaIntent(intent)
        finishAndSkipTransition()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingMediaIntent(intent)
        finishAndSkipTransition()
    }

    private fun handleIncomingMediaIntent(incoming: Intent?) {
        val uri = extractMediaUri(incoming) ?: return

        // Try persisting read permission silently when the caller provider supports it
        if (uri.scheme == "content") {
            runCatching {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        }

        // Guarantee Dynamic Island overlay & media monitor are alive so the pill lights up immediately
        if (coordinator.uiState.value.settings.serviceEnabled &&
            IslandForegroundService.hasRequiredOverlayOrA11y(this)
        ) {
            runCatching { IslandForegroundService.start(this) }
        }

        val mimeType = incoming?.type
            ?.takeIf { it.isNotBlank() && it != "*/*" }
            ?: runCatching { contentResolver.getType(uri) }.getOrNull()

        // Forward the URI directly to our foreground playback service:
        // - For `content://` URIs: attach data + clipData + FLAG_GRANT_READ_URI_PERMISSION so Android transfers
        //   the read grant to OnlineMusicPlaybackService for the lifetime of the service.
        // - For `file://` URIs: pass as a String extra to avoid Android 7+ FileUriExposedException on startService.
        val serviceIntent = Intent(this, OnlineMusicPlaybackService::class.java).apply {
            action = OnlineMusicPlaybackService.ACTION_PLAY_LOCAL_URI
            if (uri.scheme.equals("content", ignoreCase = true)) {
                data = uri
                clipData = ClipData.newRawUri("island_local_media", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } else {
                putExtra(OnlineMusicPlaybackService.EXTRA_LOCAL_URI_STRING, uri.toString())
            }
            if (!mimeType.isNullOrBlank()) {
                putExtra(OnlineMusicPlaybackService.EXTRA_MIME_TYPE, mimeType)
            }
        }

        runCatching {
            ContextCompat.startForegroundService(this, serviceIntent)
        }.onFailure { err ->
            crashLogger.logError("IslandMediaIntent", "startForegroundService failed: ${err.message}", err)
            runCatching { startService(serviceIntent) }
        }
    }

    private fun extractMediaUri(incoming: Intent?): Uri? {
        if (incoming == null) return null
        incoming.data?.let { return it }
        val clip = incoming.clipData
        if (clip != null && clip.itemCount > 0) {
            clip.getItemAt(0)?.uri?.let { return it }
        }
        return null
    }

    private fun disableTransitions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    private fun finishAndSkipTransition() {
        finish()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }
}
