package com.island.dynamic.ui.screens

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.island.dynamic.R
import com.island.dynamic.domain.model.IslandUiState
import com.island.dynamic.system.update.getAppUpdateManager
import com.island.dynamic.ui.components.LivePreviewBanner
import com.island.dynamic.ui.state.MainViewModel
import com.island.dynamic.ui.state.PermissionHealth
import com.island.dynamic.ui.state.PermissionHelper

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(
    uiState: IslandUiState,
    health: PermissionHealth,
    viewModel: MainViewModel,
    onOpenSetupWizard: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(
                text = stringResource(R.string.dashboard_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
        }

        // Above-Status-Bar Accessibility Recovery Banner (shown whenever running below System Status Bar)
        if (uiState.settings.serviceEnabled && !uiState.isAboveStatusBarOverlay) {
            item {
                val context = LocalContext.current
                val pausedByOem = health.accessibilityEnabledInSettings && !health.accessibilityRunning
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = Color(0xFFFFF7ED)
                    ),
                    border = androidx.compose.foundation.BorderStroke(
                        1.5.dp,
                        Color(0xFFF59E0B)
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Error,
                                contentDescription = null,
                                tint = Color(0xFFD97706),
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = stringResource(
                                    if (pausedByOem) R.string.a11y_banner_paused_title
                                    else R.string.a11y_banner_title
                                ),
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.5.sp,
                                color = Color(0xFF92400E)
                            )
                        }
                        Text(
                            text = stringResource(
                                if (pausedByOem) R.string.a11y_banner_paused_desc
                                else R.string.a11y_banner_desc
                            ),
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = Color(0xFF78350F)
                        )
                        Button(
                            onClick = { PermissionHelper.openAccessibilitySettings(context) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(stringResource(R.string.a11y_banner_cta))
                        }
                    }
                }
            }
        }

        // Live Interactive Preview
        item {
            LivePreviewBanner(
                uiState = uiState,
                callbacks = viewModel.previewCallbacks,
                onSelectPreviewMode = { viewModel.setPreviewMode(it) },
                toolHubManager = viewModel.toolHubManager
            )
        }

        // Master Service Toggle Card
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (uiState.settings.serviceEnabled) {
                                stringResource(R.string.service_status_running)
                            } else {
                                stringResource(R.string.service_status_stopped)
                            },
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = if (uiState.settings.serviceEnabled) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        )
                        Text(
                            text = stringResource(R.string.service_toggle_desc),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val hostLabel = when {
                            uiState.isAboveStatusBarOverlay -> stringResource(R.string.host_mode_above_bar)
                            uiState.settings.serviceEnabled -> stringResource(R.string.host_mode_below_bar)
                            else -> stringResource(R.string.service_status_stopped)
                        }
                        Text(
                            text = hostLabel,
                            fontSize = 11.sp,
                            color = if (uiState.isAboveStatusBarOverlay) Color(0xFF16A34A) else Color(0xFFD97706),
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    Switch(
                        checked = uiState.settings.serviceEnabled,
                        onCheckedChange = { viewModel.toggleServiceEnabled(it) }
                    )
                }
            }
        }

        // Custom Status Bar vs Phone Default Status Bar Toggle Card
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.status_bar_choice_title),
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = if (uiState.settings.statusBarEnabled) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        )
                        Text(
                            text = if (uiState.settings.statusBarEnabled) {
                                stringResource(R.string.status_bar_choice_on)
                            } else {
                                stringResource(R.string.status_bar_choice_off)
                            },
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(
                        checked = uiState.settings.statusBarEnabled,
                        onCheckedChange = { viewModel.toggleCustomStatusBar(it) }
                    )
                }
            }
        }

        // Permission Health Dashboard
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
                )
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.permission_health_title),
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                        }
                        Text(
                            text = "${health.coreGrantedCount}/${health.totalCount}",
                            fontWeight = FontWeight.Bold,
                            color = if (health.minimumReady) Color(0xFF22C55E) else Color(0xFFF59E0B)
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        StatusChip("Overlay", health.overlayGranted)
                        StatusChip("Accessibility", health.accessibilityGranted)
                        StatusChip("Notifications", health.notificationListenerGranted)
                        StatusChip("Phone/Calls", health.phoneAndCallsGranted)
                        StatusChip("Bluetooth", health.bluetoothConnectGranted)
                        StatusChip("Battery Unrest.", health.batteryOptimizationIgnored)
                    }

                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = onOpenSetupWizard,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(stringResource(R.string.open_wizard_btn))
                    }
                }
            }
        }

        // Test Island Sandbox
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
                )
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.test_sandbox_title),
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(onClick = { viewModel.triggerFakeNotification() }) {
                            Icon(Icons.Rounded.Notifications, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.test_fake_notif), fontSize = 12.sp)
                        }
                        FilledTonalButton(onClick = { viewModel.triggerFakeOtp() }) {
                            Icon(Icons.Rounded.Notifications, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.test_fake_otp), fontSize = 12.sp)
                        }
                        FilledTonalButton(onClick = { viewModel.triggerFakeMusic() }) {
                            Icon(Icons.Rounded.MusicNote, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.test_fake_music), fontSize = 12.sp)
                        }
                        FilledTonalButton(onClick = { viewModel.triggerFakeCall() }) {
                            Icon(Icons.Rounded.Call, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.test_fake_call), fontSize = 12.sp)
                        }
                        FilledTonalButton(onClick = { viewModel.triggerFakeCharging() }) {
                            Icon(Icons.Rounded.Bolt, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.test_fake_charging), fontSize = 12.sp)
                        }
                        FilledTonalButton(onClick = { viewModel.triggerFakeNavigation() }) {
                            Icon(Icons.Rounded.Navigation, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.test_fake_nav), fontSize = 12.sp)
                        }
                        FilledTonalButton(onClick = { viewModel.triggerFakeRide() }) {
                            Icon(Icons.Rounded.LocalShipping, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.test_fake_ride), fontSize = 12.sp)
                        }
                        OutlinedButton(onClick = { viewModel.clearDemoStates() }) {
                            Icon(Icons.Rounded.Close, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.test_clear_all), fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // In-App GitHub Auto-Updater Card
        item {
            val ctx = LocalContext.current
            val updater = remember(ctx) { getAppUpdateManager(ctx) }
            val updState by updater.state.collectAsState()
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SystemUpdate,
                        contentDescription = null,
                        tint = if (updState.updateAvailable) Color(0xFF34D399) else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (updState.updateAvailable && updState.latestRelease != null) {
                                "Update v${updState.latestRelease!!.versionName} Available"
                            } else {
                                "App Updates (v${updState.currentVersionName})"
                            },
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = updState.errorMessage
                                ?: updState.statusMessage
                                ?: "Auto-checks GitHub Releases inside the app",
                            fontSize = 11.5.sp,
                            color = if (updState.errorMessage != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (updState.updateAvailable) {
                        Button(onClick = { updater.reopenUpdateDialog() }) {
                            Text("Update", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    } else {
                        FilledTonalButton(
                            onClick = { updater.checkForUpdates(silent = false) },
                            enabled = !updState.isChecking
                        ) {
                            if (updState.isChecking) {
                                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Rounded.Refresh, null, Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Check", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }

        // Quick Tutorial Card
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.quick_tutorial_title),
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.quick_tutorial_body),
                        fontSize = 12.5.sp,
                        lineHeight = 20.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun StatusChip(label: String, ok: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.Error,
            contentDescription = null,
            tint = if (ok) Color(0xFF22C55E) else Color(0xFFEF4444),
            modifier = Modifier.size(14.dp)
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = label,
            fontSize = 11.5.sp,
            color = if (ok) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
