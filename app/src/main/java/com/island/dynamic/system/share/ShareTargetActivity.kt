package com.island.dynamic.system.share

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.island.dynamic.MainActivity
import com.island.dynamic.data.repository.IslandStateCoordinator
import com.island.dynamic.domain.model.HubToolId
import com.island.dynamic.tools.converter.ConversionManager
import com.island.dynamic.tools.downloader.DownloaderUrlUtils
import com.island.dynamic.tools.downloader.VideoDownloadManager
import com.island.dynamic.tools.hub.ShelfManager
import com.island.dynamic.tools.music.MusicUrlParser
import com.island.dynamic.tools.music.OnlineMusicManager
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Share-sheet receiver handling ACTION_SEND & ACTION_SEND_MULTIPLE:
 * "Convert with Island", "Add to Shelf", or "Ask AI".
 */
@AndroidEntryPoint
class ShareTargetActivity : ComponentActivity() {

    @Inject lateinit var conversionManager: ConversionManager
    @Inject lateinit var downloadManager: VideoDownloadManager
    @Inject lateinit var onlineMusicManager: OnlineMusicManager
    @Inject lateinit var shelfManager: ShelfManager
    @Inject lateinit var coordinator: IslandStateCoordinator

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val (uris, sharedText) = extractPayload(intent)
        if (uris.isEmpty() && sharedText.isNullOrBlank()) {
            finish()
            return
        }
        val sharedDownloadUrl = sharedText
            ?.let { DownloaderUrlUtils.extractFirstUrl(it) }
            ?.takeIf { DownloaderUrlUtils.isValidHttpUrl(it) }
        val platformLabel = sharedDownloadUrl?.let { DownloaderUrlUtils.detectPlatformLabel(it) }
        val isPlayableMusicUrl = sharedDownloadUrl != null &&
            (MusicUrlParser.isYoutubeUrl(sharedDownloadUrl) || MusicUrlParser.isSpotifyOrAppleMusicUrl(sharedDownloadUrl))

        setContent {
            ShareChooserSheet(
                itemCount = uris.size.coerceAtLeast(1),
                isText = uris.isEmpty(),
                downloadPlatformLabel = platformLabel,
                canStreamInIslandMusic = isPlayableMusicUrl,
                onStreamMusic = {
                    if (sharedDownloadUrl != null) {
                        onlineMusicManager.setPrefillLinkUrl(sharedDownloadUrl)
                    }
                    openMainWithTool(HubToolId.MUSIC_STREAMER)
                },
                onDownloadMedia = {
                    if (sharedDownloadUrl != null) {
                        downloadManager.setPrefillUrl(sharedDownloadUrl)
                    }
                    openMainWithTool(HubToolId.VIDEO_DOWNLOADER)
                },
                onConvert = {
                    if (uris.isNotEmpty()) {
                        conversionManager.addUris(uris)
                    } else if (!sharedText.isNullOrBlank()) {
                        conversionManager.addTextSnippet("shared_text", sharedText, "txt")
                    }
                    openMainWithTool(HubToolId.FILES_CONVERTER)
                },
                onAddToShelf = {
                    if (uris.isNotEmpty()) {
                        shelfManager.addUris(uris)
                    } else if (!sharedText.isNullOrBlank()) {
                        shelfManager.addTextItem(sharedText)
                    }
                    openMainWithTool(HubToolId.SHELF)
                },
                onDismiss = { finish() }
            )
        }
    }

    private fun openMainWithTool(tool: HubToolId) {
        coordinator.openHub(tool)
        val launch = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(EXTRA_OPEN_TOOL, tool.name)
            putExtra("open_hub_tool", tool.name)
        }
        startActivity(launch)
        finish()
    }

    @Suppress("DEPRECATION")
    private fun extractPayload(intent: Intent?): Pair<List<Uri>, String?> {
        if (intent == null) return emptyList<Uri>() to null
        val uris = mutableListOf<Uri>()
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val u = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                if (u != null) uris.add(u)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val list = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                }
                if (list != null) uris.addAll(list)
            }
        }
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)
        return uris to text
    }

    companion object {
        const val EXTRA_OPEN_TOOL = "extra_open_hub_tool"
    }
}

@Composable
private fun ShareChooserSheet(
    itemCount: Int,
    isText: Boolean,
    downloadPlatformLabel: String?,
    canStreamInIslandMusic: Boolean,
    onStreamMusic: () -> Unit,
    onDownloadMedia: () -> Unit,
    onConvert: () -> Unit,
    onAddToShelf: () -> Unit,
    onDismiss: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x99000000))
            .clickable(onClick = onDismiss)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0xFF1E2225))
                .border(1.dp, Color(0xFF394148), RoundedCornerShape(24.dp))
                .clickable(enabled = false) {}
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Dynamic Island Share",
                color = Color(0xFFF3F4F6),
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp
            )
            Text(
                text = when {
                    downloadPlatformLabel != null -> "$downloadPlatformLabel link detected"
                    isText -> "Choose what to do with shared text"
                    else -> "$itemCount file(s) ready"
                },
                color = Color(0xFF9EA6AF),
                fontSize = 13.sp
            )
            if (canStreamInIslandMusic) {
                ShareOptionRow(
                    icon = Icons.Rounded.Headphones,
                    title = "Play Audio in Island Music",
                    subtitle = "Stream song or full playlist inside Dynamic Island (no download)",
                    onClick = onStreamMusic
                )
            }
            if (downloadPlatformLabel != null) {
                ShareOptionRow(
                    icon = Icons.Rounded.Download,
                    title = "Download Video / Audio",
                    subtitle = "Save from $downloadPlatformLabel to Gallery / Music in any quality",
                    onClick = onDownloadMedia
                )
            }
            ShareOptionRow(
                icon = Icons.Rounded.Description,
                title = "Convert with Island",
                subtitle = "Open in Files Converter (PDF, DOCX, images, media, ZIP)",
                onClick = onConvert
            )
            ShareOptionRow(
                icon = Icons.Rounded.Inbox,
                title = "Add to Shelf",
                subtitle = "Keep on temporary Shelf or send to PC/phone via QR",
                onClick = onAddToShelf
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) {
                    Text("Cancel", color = Color(0xFFEDE0C4))
                }
            }
        }
    }
}

@Composable
private fun ShareOptionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF282D32))
            .border(1.dp, Color(0xFF394148), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = Color(0xFFEDE0C4), modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, color = Color(0xFFF3F4F6), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text(subtitle, color = Color(0xFF9EA6AF), fontSize = 11.5.sp)
        }
    }
}
