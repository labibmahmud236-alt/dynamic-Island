package com.island.dynamic.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.island.dynamic.R
import com.island.dynamic.domain.model.IslandPresentationMode
import com.island.dynamic.domain.model.IslandUiState
import com.island.dynamic.overlay.DynamicIslandSurface
import com.island.dynamic.overlay.IslandCallbacks
import com.island.dynamic.overlay.StatusBarOverlayContent
import com.island.dynamic.tools.hub.ToolHubManager
import com.island.dynamic.ui.hub.LocalCrestPalette

@Composable
fun LivePreviewBanner(
    uiState: IslandUiState,
    callbacks: IslandCallbacks,
    onSelectPreviewMode: (IslandPresentationMode) -> Unit,
    toolHubManager: ToolHubManager? = null,
    modifier: Modifier = Modifier
) {
    val palette = LocalCrestPalette.current
    val isWide = uiState.presentationMode != IslandPresentationMode.IDLE &&
        uiState.presentationMode != IslandPresentationMode.COMPACT_ACTIVITY

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = palette.card,
        tonalElevation = 4.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, palette.border.copy(alpha = 0.65f), RoundedCornerShape(22.dp))
                .padding(bottom = 10.dp)
        ) {
            // Mock phone top bezel: Status Bar and Dynamic Island share the exact top strip like real iOS/Android
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 64.dp)
                    .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(palette.bg, palette.cardElevated.copy(alpha = 0.7f))
                        )
                    )
                    .padding(bottom = 12.dp)
            ) {
                StatusBarOverlayContent(
                    statusBar = uiState.statusBar.copy(
                        isScreenOn = true,
                        isFullscreenApp = false,
                        isDeviceLocked = false,
                        downloadBytesPerSec = uiState.statusBar.downloadBytesPerSec.takeIf { it > 0L } ?: 184_320L,
                        uploadBytesPerSec = uiState.statusBar.uploadBytesPerSec.takeIf { it > 0L } ?: 28_672L
                    ),
                    settings = uiState.settings.copy(serviceEnabled = true),
                    barHeightDp = 44.dp,
                    isIslandWide = isWide,
                    modifier = Modifier.align(Alignment.TopCenter)
                )

                val previewX = (uiState.settings.offsetXDp * 0.35f).dp
                val previewY = (uiState.settings.topMarginDp + uiState.settings.offsetYDp * 0.35f).coerceAtLeast(0f).dp
                DynamicIslandSurface(
                    uiState = uiState,
                    callbacks = callbacks,
                    isPreviewMode = true,
                    toolHubManager = toolHubManager,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 8.dp)
                        .offset(x = previewX, y = previewY)
                )
            }

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.live_preview_label),
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val presets = listOf(
                    "Idle" to IslandPresentationMode.IDLE,
                    "Compact" to IslandPresentationMode.COMPACT_ACTIVITY,
                    "Banner" to IslandPresentationMode.BANNER,
                    "Expanded" to IslandPresentationMode.EXPANDED_ACTIVITY,
                    "Quick" to IslandPresentationMode.EXPANDED_QUICK_CONTROLS,
                    "Notifs" to IslandPresentationMode.NOTIFICATION_CENTER,
                    "Hub" to IslandPresentationMode.EXPANDED_HUB
                )
                presets.forEach { (label, mode) ->
                    val selected = uiState.presentationMode == mode
                    Text(
                        text = label,
                        color = if (selected) palette.activePillFg else palette.textSecondary,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (selected) palette.activePillBg
                                else palette.cardElevated
                            )
                            .clickable { onSelectPreviewMode(mode) }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }
}
