package com.island.dynamic.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.island.dynamic.R
import com.island.dynamic.ui.state.PermissionHealth
import com.island.dynamic.ui.state.PermissionHelper

private data class OemAutostartTip(
    val brand: String,
    val steps: String
)

@Composable
fun OnboardingScreen(
    health: PermissionHealth,
    onRefreshStatus: () -> Unit,
    onFinishSetup: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    val runtimePermsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        onRefreshStatus()
    }

    val permItems = listOf(
        PermissionItemUi(
            step = 1,
            title = stringResource(R.string.perm_overlay_title),
            desc = stringResource(R.string.perm_overlay_desc),
            granted = health.overlayGranted,
            onGrant = { PermissionHelper.openOverlaySettings(context) }
        ),
        PermissionItemUi(
            step = 2,
            title = stringResource(R.string.perm_accessibility_title),
            desc = stringResource(R.string.perm_accessibility_desc),
            granted = health.accessibilityGranted,
            onGrant = { PermissionHelper.openAccessibilitySettings(context) }
        ),
        PermissionItemUi(
            step = 3,
            title = stringResource(R.string.perm_notif_listener_title),
            desc = stringResource(R.string.perm_notif_listener_desc),
            granted = health.notificationListenerGranted,
            onGrant = { PermissionHelper.openNotificationListenerSettings(context) }
        ),
        PermissionItemUi(
            step = 4,
            title = stringResource(R.string.perm_post_notif_title),
            desc = stringResource(R.string.perm_post_notif_desc),
            granted = health.postNotificationsGranted,
            onGrant = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    runtimePermsLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                }
            }
        ),
        PermissionItemUi(
            step = 5,
            title = stringResource(R.string.perm_phone_title),
            desc = stringResource(R.string.perm_phone_desc),
            granted = health.phoneAndCallsGranted,
            onGrant = {
                runtimePermsLauncher.launch(
                    arrayOf(
                        Manifest.permission.READ_PHONE_STATE,
                        Manifest.permission.ANSWER_PHONE_CALLS
                    )
                )
            }
        ),
        PermissionItemUi(
            step = 6,
            title = stringResource(R.string.perm_bluetooth_title),
            desc = stringResource(R.string.perm_bluetooth_desc),
            granted = health.bluetoothConnectGranted,
            onGrant = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    runtimePermsLauncher.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT))
                }
            }
        ),
        PermissionItemUi(
            step = 7,
            title = stringResource(R.string.perm_write_settings_title),
            desc = stringResource(R.string.perm_write_settings_desc),
            granted = health.writeSettingsGranted,
            onGrant = { PermissionHelper.openWriteSettings(context) }
        ),
        PermissionItemUi(
            step = 8,
            title = stringResource(R.string.perm_dnd_title),
            desc = stringResource(R.string.perm_dnd_desc),
            granted = health.dndAccessGranted,
            onGrant = { PermissionHelper.openDndAccessSettings(context) }
        ),
        PermissionItemUi(
            step = 9,
            title = stringResource(R.string.perm_battery_title),
            desc = stringResource(R.string.perm_battery_desc),
            granted = health.batteryOptimizationIgnored,
            onGrant = { PermissionHelper.openBatteryOptimizationSettings(context) }
        )
    )

    val oemTips = remember {
        listOf(
            OemAutostartTip(
                "Xiaomi (MIUI / HyperOS)",
                "Settings → Apps → Permissions → Autostart → Enable Dynamic Island. Also set Battery Saver to 'No restrictions' and lock the app in Recents."
            ),
            OemAutostartTip(
                "Oppo / Realme (ColorOS / Realme UI)",
                "App Info → Battery usage → Allow background activity + Allow auto-launch. Lock in Recents."
            ),
            OemAutostartTip(
                "Vivo / iQOO (Funtouch / OriginOS)",
                "iManager → App Manager → Autostart → Enable Dynamic Island. High background power consumption → Allow."
            ),
            OemAutostartTip(
                "Samsung (One UI)",
                "App Info → Battery → Unrestricted. Add Dynamic Island to 'Never sleeping apps' under Device Care → Battery."
            ),
            OemAutostartTip(
                "Infinix / Tecno / Itel (Transsion XOS/HiOS)",
                "Phone Master → Auto-start management → Enable Dynamic Island. Also disable App Power Saving in Battery Lab."
            )
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = stringResource(R.string.onboarding_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.onboarding_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { health.coreGrantedCount.toFloat() / health.totalCount.toFloat() },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "${health.coreGrantedCount} / ${health.totalCount} ready",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
        }

        items(permItems, key = { it.step }) { item ->
            PermissionStepCard(item = item)
        }

        item {
            Spacer(Modifier.height(4.dp))
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.oem_guide_title),
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                        OutlinedButton(onClick = { PermissionHelper.tryOpenOemAutostart(context) }) {
                            Text("Open OEM Settings", fontSize = 11.sp)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    oemTips.forEach { tip ->
                        var expanded by remember { mutableStateOf(false) }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { expanded = !expanded }
                                .padding(vertical = 6.dp, horizontal = 4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(tip.brand, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                Icon(
                                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            if (expanded) {
                                Text(
                                    text = tip.steps,
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Button(
                onClick = onFinishSetup,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(
                    text = if (health.minimumReady) "Activate Dynamic Island" else "Continue to Dashboard",
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

private data class PermissionItemUi(
    val step: Int,
    val title: String,
    val desc: String,
    val granted: Boolean,
    val onGrant: () -> Unit
)

@Composable
private fun PermissionStepCard(item: PermissionItemUi) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (item.granted) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                contentDescription = null,
                tint = if (item.granted) Color(0xFF22C55E) else Color(0xFFF59E0B),
                modifier = Modifier.size(26.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${item.step}. ${item.title}",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
                Text(
                    text = item.desc,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(10.dp))
            if (item.granted) {
                Text(
                    text = stringResource(R.string.perm_granted),
                    color = Color(0xFF22C55E),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF22C55E).copy(alpha = 0.14f))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            } else {
                Button(
                    onClick = item.onGrant,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(stringResource(R.string.perm_grant_btn), fontSize = 12.sp)
                }
            }
        }
    }
}
