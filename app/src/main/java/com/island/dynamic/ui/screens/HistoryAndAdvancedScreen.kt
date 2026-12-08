package com.island.dynamic.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.island.dynamic.R
import com.island.dynamic.domain.model.AppLanguage
import com.island.dynamic.domain.model.IslandUiState
import com.island.dynamic.domain.model.NotificationHistoryItem
import com.island.dynamic.ui.state.AdvancedStatusBarInfo
import com.island.dynamic.ui.state.MainViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HistoryAndAdvancedScreen(
    uiState: IslandUiState,
    history: List<NotificationHistoryItem>,
    advancedBar: AdvancedStatusBarInfo,
    crashLogs: String,
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    val settings = uiState.settings
    val dateFmt = SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault())

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = stringResource(R.string.advanced_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
        }

        // Language & Bangla Numerals
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Language, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.language_settings_title),
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            AppLanguage.SYSTEM to "System",
                            AppLanguage.ENGLISH to "English",
                            AppLanguage.BANGLA to "বাংলা"
                        ).forEach { (lang, label) ->
                            FilterChip(
                                selected = settings.appLanguage == lang,
                                onClick = { viewModel.updateSettings { it.copy(appLanguage = lang) } },
                                label = { Text(label) }
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(R.string.bangla_numerals_toggle), fontSize = 13.sp)
                        Switch(
                            checked = settings.useBanglaNumerals,
                            onCheckedChange = { c ->
                                viewModel.updateSettings { it.copy(useBanglaNumerals = c) }
                            }
                        )
                    }
                }
            }
        }

        // Advanced Mode: Real System Icon Blacklist via Shizuku or ADB
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Terminal, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.advanced_statusbar_title),
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                    }
                    Text(
                        text = "Standard overlay mode covers the stock status bar visually. To truly hide Android's built-in status bar icons (icon_blacklist) without root, grant WRITE_SECURE_SETTINGS once via Shizuku or ADB:",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (advancedBar.hasWriteSecureSettings) {
                                "WRITE_SECURE_SETTINGS: Granted"
                            } else {
                                "WRITE_SECURE_SETTINGS: Not Granted"
                            },
                            color = if (advancedBar.hasWriteSecureSettings) Color(0xFF22C55E) else Color(0xFFF59E0B),
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                        Switch(
                            checked = settings.advancedIconBlacklistEnabled,
                            enabled = advancedBar.hasWriteSecureSettings,
                            onCheckedChange = { enable -> viewModel.toggleAdvancedIconBlacklist(enable) }
                        )
                    }

                    Text(
                        text = advancedBar.adbCommand,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .clickable { viewModel.copyText("ADB Command", advancedBar.adbCommand) }
                            .padding(10.dp)
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { viewModel.copyText("ADB Command", advancedBar.adbCommand) }) {
                            Icon(Icons.Rounded.ContentCopy, null, Modifier.size(15.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copy ADB", fontSize = 12.sp)
                        }
                        Button(
                            onClick = { viewModel.grantViaShizuku() },
                            enabled = advancedBar.shizukuInstalled
                        ) {
                            Text(
                                text = if (advancedBar.shizukuRunning) "Grant via Shizuku"
                                else if (advancedBar.shizukuInstalled) "Start Shizuku First"
                                else "Shizuku Not Installed",
                                fontSize = 12.sp
                            )
                        }
                    }
                    advancedBar.statusMessage?.let { msg ->
                        Text(msg, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        // External Live Activity API (AIDL & Intent)
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Science, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.live_activity_api_title),
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                    }
                    Text(
                        text = "Other apps can bind ILiveActivityService (com.island.dynamic.ACTION_BIND_LIVE_ACTIVITY) or broadcast com.island.dynamic.ACTION_UPSERT_LIVE_ACTIVITY.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(onClick = { viewModel.sendDemoExternalBroadcast() }) {
                        Text("Send Sample Live Activity Broadcast", fontSize = 12.sp)
                    }
                }
            }
        }

        // Notification History Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${stringResource(R.string.notif_history_title)} (${history.size})",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
                if (history.isNotEmpty()) {
                    TextButton(onClick = { viewModel.clearHistory() }) {
                        Icon(Icons.Rounded.DeleteSweep, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.clear_history))
                    }
                }
            }
        }

        if (history.isEmpty()) {
            item {
                Text(
                    text = "No notification history recorded yet.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(history.take(40), key = { it.id }) { item ->
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(item.appName, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                Text(dateFmt.format(Date(item.timestampMs)), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(item.title, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Text(item.text, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                        }
                        if (!item.otpCode.isNullOrBlank()) {
                            IconButton(onClick = { viewModel.copyText("OTP", item.otpCode) }) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }

        // Local Diagnostics & Crash Logs
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(R.string.crash_logs_title), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Row {
                            TextButton(onClick = { viewModel.refreshCrashLogs() }) { Text("Refresh") }
                            TextButton(onClick = { viewModel.clearCrashLogs() }) { Text("Clear") }
                        }
                    }
                    Text(
                        text = crashLogs.takeLast(1200),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .padding(10.dp)
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
