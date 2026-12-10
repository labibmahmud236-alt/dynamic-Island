package com.island.dynamic.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.island.dynamic.core.util.Formatters
import com.island.dynamic.system.update.AppUpdateUiState
import com.island.dynamic.ui.hub.LocalCrestPalette
import com.island.dynamic.ui.hub.formatByteCount

/**
 * Full Crest Slate + Warm Cream In-App Update Screen shown automatically whenever
 * a newer release is published on GitHub Releases.
 */
@Composable
fun AppUpdateModal(
    state: AppUpdateUiState,
    onStartUpdate: () -> Unit,
    onCancelDownload: () -> Unit,
    onOpenInstallPermission: () -> Unit,
    onDismiss: () -> Unit
) {
    val release = state.latestRelease ?: return
    val palette = LocalCrestPalette.current
    val isReadyToInstall = !state.downloadedApkPath.isNullOrBlank() && !state.isDownloading

    Dialog(
        onDismissRequest = { if (!state.isDownloading) onDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = !state.isDownloading,
            dismissOnClickOutside = !state.isDownloading,
            usePlatformDefaultWidth = false
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .clip(RoundedCornerShape(24.dp))
                .background(palette.bg)
                .border(1.dp, palette.border, RoundedCornerShape(24.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top Icon + Version Badge Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(palette.activePillBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isReadyToInstall) Icons.Rounded.CheckCircle else Icons.Rounded.SystemUpdate,
                        contentDescription = null,
                        tint = palette.activePillFg,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "New Update Available",
                        color = palette.textPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "v${state.currentVersionName}  →  v${release.versionName}",
                        color = palette.toggleGreen,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                if (release.apkSizeBytes > 0L || release.abiLabel.isNotBlank()) {
                    val badgeLabel = buildString {
                        if (release.abiLabel.isNotBlank() && release.abiLabel != "universal") {
                            append(release.abiLabel)
                            if (release.apkSizeBytes > 0L) append(" • ")
                        }
                        if (release.apkSizeBytes > 0L) {
                            append(formatByteCount(release.apkSizeBytes))
                        }
                    }
                    if (badgeLabel.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(palette.cardElevated)
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = badgeLabel,
                                color = palette.textSecondary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }

            // Release Title + What's New Changelog Card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.card)
                    .border(1.dp, palette.border.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Rounded.NewReleases, null, tint = palette.activePillBg, modifier = Modifier.size(15.dp))
                    Text(
                        text = release.releaseTitle,
                        color = palette.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 170.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = release.changelog,
                        color = palette.textSecondary,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                }
            }

            // Smart Delta & Zero-Reset Preservation Notice
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(11.dp))
                    .background(palette.toggleGreen.copy(alpha = 0.14f))
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.CheckCircle, null, tint = palette.toggleGreen, modifier = Modifier.size(15.dp))
                Text(
                    text = if (state.isSmartDeltaMode && state.reusedLocalBytes > 0L) {
                        "Smart Delta Patch: Only ${formatByteCount(state.totalBytes)} downloaded (${formatByteCount(state.reusedLocalBytes)} reused locally) • All settings & permissions preserved"
                    } else {
                        "Smart In-Place Update • Downloads only changed delta modules when available & keeps all settings/permissions intact"
                    },
                    color = palette.textPrimary,
                    fontSize = 10.5.sp,
                    lineHeight = 14.sp
                )
            }

            // Download Progress Bar
            if (state.isDownloading) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.card)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val modePrefix = if (state.isSmartDeltaMode) "Delta Patch" else "Downloading"
                        val turboTag = if (state.activeConnections > 1) " (${state.activeConnections}x Fast)" else ""
                        Text(
                            text = if (state.downloadProgress >= 0f) {
                                "$modePrefix$turboTag ${(state.downloadProgress * 100f).toInt()}%"
                            } else {
                                "$modePrefix$turboTag..."
                            },
                            color = palette.textPrimary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        val speedLabel = if (state.downloadSpeedBytesPerSec > 0L) {
                            " • ${Formatters.formatNetworkSpeed(state.downloadSpeedBytesPerSec, useBanglaNumerals = false)}"
                        } else ""
                        val sizeText = if (state.totalBytes > 0L) {
                            "${formatByteCount(state.downloadedBytes)} / ${formatByteCount(state.totalBytes)}$speedLabel"
                        } else {
                            "${formatByteCount(state.downloadedBytes)}$speedLabel"
                        }
                        Text(
                            text = sizeText,
                            color = if (state.downloadSpeedBytesPerSec > 0L) palette.toggleGreen else palette.textMuted,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    if (state.downloadProgress >= 0f) {
                        LinearProgressIndicator(
                            progress = { state.downloadProgress.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(999.dp)),
                            color = palette.activePillBg,
                            trackColor = palette.sliderTrack
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(999.dp)),
                            color = palette.activePillBg,
                            trackColor = palette.sliderTrack
                        )
                    }
                }
            }

            // Install Unknown Apps Permission notice
            if (state.needsInstallPermission) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.accentAmber.copy(alpha = 0.16f))
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.Security, null, tint = palette.accentAmber, modifier = Modifier.size(18.dp))
                    Text(
                        text = "Enable 'Install unknown apps' for Dynamic Island, then return here to complete installation.",
                        color = palette.textPrimary,
                        fontSize = 11.5.sp
                    )
                }
            }

            // Error notice
            state.errorMessage?.let { err ->
                Text(
                    text = err,
                    color = palette.accentRed,
                    fontSize = 11.5.sp
                )
            }

            // Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { if (state.isDownloading) onCancelDownload() else onDismiss() },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = if (state.isDownloading) "Cancel" else "Later",
                        color = palette.textPrimary,
                        fontWeight = FontWeight.Medium
                    )
                }

                Button(
                    onClick = {
                        if (state.needsInstallPermission) onOpenInstallPermission()
                        else onStartUpdate()
                    },
                    enabled = !state.isDownloading,
                    modifier = Modifier.weight(1.4f),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.activePillBg,
                        contentColor = palette.activePillFg
                    )
                ) {
                    Icon(
                        imageVector = if (state.needsInstallPermission) Icons.Rounded.Security else Icons.Rounded.Download,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = when {
                            state.isDownloading -> "Downloading..."
                            state.needsInstallPermission -> "Allow Install"
                            isReadyToInstall -> "Install Now"
                            else -> "Update Now"
                        },
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
