package com.island.dynamic.ui.hub.tools

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.BitmapFactory
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.island.dynamic.domain.model.HubOverlayAction
import com.island.dynamic.domain.model.HubToolId
import com.island.dynamic.domain.model.IslandUiState
import com.island.dynamic.tools.hub.SmallToolsEngine
import com.island.dynamic.tools.hub.ToolHubManager
import com.island.dynamic.ui.hub.CrestActionHeader
import com.island.dynamic.ui.hub.CrestCard
import com.island.dynamic.ui.hub.CrestChip
import com.island.dynamic.ui.hub.CrestInputField
import com.island.dynamic.ui.hub.CrestIosSwitch
import com.island.dynamic.ui.hub.CrestPrimaryButton
import com.island.dynamic.ui.hub.CrestTokens
import com.island.dynamic.ui.hub.LocalCrestPalette
import com.island.dynamic.ui.hub.hasRuntimePermission
import com.island.dynamic.ui.hub.launchOverlayHubAction
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

@Composable
fun CalculatorToolTab(
    hub: ToolHubManager,
    isPinned: Boolean,
    onTogglePin: () -> Unit,
    onOpenSettings: () -> Unit,
    onCollapse: () -> Unit
) {
    val palette = LocalCrestPalette.current
    var mode by remember { mutableIntStateOf(0) } // 0=Live Pad, 1=Keypad, 2=Units
    var notepadText by remember { mutableStateOf("5 km in miles\n20% of 1500\n(250 + 50) * 1.15\n100 c to f") }
    var keypadExpr by remember { mutableStateOf("250*4") }

    val lineResults = remember(notepadText) {
        notepadText.lines().map { ln -> ln to SmallToolsEngine.evaluateCalcLine(ln) }
    }
    val keypadAnswer = remember(keypadExpr) {
        SmallToolsEngine.evaluateCalcLine(keypadExpr) ?: "..."
    }

    var cat by remember { mutableStateOf(SmallToolsEngine.UnitCategory.LENGTH) }
    var fromU by remember(cat) { mutableStateOf(cat.units.first()) }
    var toU by remember(cat) { mutableStateOf(cat.units.getOrElse(1) { cat.units.first() }) }
    var unitVal by remember { mutableStateOf("10") }
    val converted = remember(unitVal, cat, fromU, toU) {
        val v = unitVal.toDoubleOrNull() ?: 0.0
        SmallToolsEngine.formatCompactDouble(SmallToolsEngine.convertUnit(v, cat, fromU, toU))
    }

    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CrestActionHeader(
            title = "Calc",
            isPinned = isPinned,
            onTogglePin = onTogglePin,
            onOpenSettings = onOpenSettings,
            onCollapse = onCollapse,
            leadingExtra = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    CrestChip("Pad", mode == 0, onClick = { mode = 0 })
                    CrestChip("Keys", mode == 1, onClick = { mode = 1 })
                    CrestChip("Units", mode == 2, onClick = { mode = 2 })
                }
            }
        )

        when (mode) {
            0 -> {
                // Crest signature natural-language live pad (`03:33`: "Type a sum, like 5 km in miles")
                CrestCard(padding = PaddingValues(10.dp)) {
                    CrestInputField(
                        value = notepadText,
                        onValueChange = { notepadText = it },
                        placeholder = "Type a sum, like 5 km in miles",
                        singleLine = false,
                        minHeight = 90.dp
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("Results (tap any answer to copy)", color = palette.textMuted, fontSize = 10.sp)
                    Spacer(Modifier.height(4.dp))
                    lineResults.forEach { (line, ans) ->
                        if (line.isNotBlank()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(7.dp))
                                    .clickable(enabled = ans != null) {
                                        if (ans != null) hub.copyPlainText("Calc", ans)
                                    }
                                    .padding(horizontal = 6.dp, vertical = 3.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(line, color = palette.textSecondary, fontSize = 11.5.sp, maxLines = 1, modifier = Modifier.weight(1f))
                                Text(
                                    text = ans?.let { "= $it" } ?: "—",
                                    color = if (ans != null) palette.toggleGreen else palette.textMuted,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
            1 -> {
                // On-screen clickable Keypad (works smoothly in Floating Overlay without soft keyboard!)
                CrestCard(padding = PaddingValues(10.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(keypadExpr.ifBlank { "0" }, color = palette.textSecondary, fontSize = 13.sp, maxLines = 1)
                            Text("= $keypadAnswer", color = palette.textPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                        }
                        IconButton(onClick = { hub.copyPlainText("Calc", keypadAnswer) }) {
                            Icon(Icons.Rounded.ContentCopy, null, tint = palette.textSecondary, modifier = Modifier.size(16.dp))
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    val rows = listOf(
                        listOf("C", "(", ")", "÷"),
                        listOf("7", "8", "9", "×"),
                        listOf("4", "5", "6", "-"),
                        listOf("1", "2", "3", "+"),
                        listOf("0", ".", "⌫", "=")
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        rows.forEach { r ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                r.forEach { keyLabel ->
                                    val isOp = keyLabel in listOf("÷", "×", "-", "+", "=", "C")
                                    val bg = when (keyLabel) {
                                        "=" -> palette.activePillBg
                                        "C" -> palette.accentRed.copy(alpha = 0.25f)
                                        else -> if (isOp) palette.cardElevated else palette.bg
                                    }
                                    val fg = if (keyLabel == "=") palette.activePillFg else palette.textPrimary
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(34.dp)
                                            .clip(RoundedCornerShape(9.dp))
                                            .background(bg)
                                            .clickable {
                                                when (keyLabel) {
                                                    "C" -> keypadExpr = ""
                                                    "⌫" -> keypadExpr = keypadExpr.dropLast(1)
                                                    "=" -> {
                                                        SmallToolsEngine.evaluateCalcLine(keypadExpr)?.let { keypadExpr = it }
                                                    }
                                                    "÷" -> keypadExpr += "/"
                                                    "×" -> keypadExpr += "*"
                                                    else -> keypadExpr += keyLabel
                                                }
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(keyLabel, color = fg, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            else -> {
                CrestCard {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SmallToolsEngine.UnitCategory.entries.forEach { c ->
                            CrestChip(c.title, cat == c, onClick = { cat = c })
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    CrestInputField(unitVal, { unitVal = it }, "Value")
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        cat.units.forEach { u -> CrestChip("From: $u", fromU == u, onClick = { fromU = u }) }
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        cat.units.forEach { u -> CrestChip("To: $u", toU == u, onClick = { toU = u }) }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("$converted $toU", color = palette.toggleGreen, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        CrestChip("Copy", false, leadingIcon = Icons.Rounded.ContentCopy, onClick = {
                            hub.copyPlainText("Unit", "$converted $toU")
                        })
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColorPickerToolTab(
    hub: ToolHubManager,
    uiState: IslandUiState,
    isPinned: Boolean,
    onTogglePin: () -> Unit,
    onOpenSettings: () -> Unit,
    onCollapse: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalCrestPalette.current
    val currentHex = uiState.pickedColorHex ?: "#38BDF8"
    val colorInt = remember(currentHex) { runCatching { android.graphics.Color.parseColor(currentHex) }.getOrDefault(0xFF38BDF8.toInt()) }
    val hsv = remember(colorInt) {
        FloatArray(3).also { android.graphics.Color.colorToHSV(colorInt, it) }
    }
    var hue by remember(currentHex) { mutableFloatStateOf(hsv[0]) }
    var sat by remember(currentHex) { mutableFloatStateOf(hsv[1]) }
    var bri by remember(currentHex) { mutableFloatStateOf(hsv[2]) }

    val applyHsv = { h: Float, s: Float, v: Float ->
        val c = android.graphics.Color.HSVToColor(floatArrayOf(h, s, v))
        val hexStr = String.format("#%06X", 0xFFFFFF and c)
        hub.coordinator.setPickedColorHex(hexStr)
    }

    val hasRegistry = LocalActivityResultRegistryOwner.current != null
    val imagePicker = if (hasRegistry) {
        rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { ins ->
                        val bmp = BitmapFactory.decodeStream(ins)
                        if (bmp != null) {
                            val px = bmp.getPixel(bmp.width / 2, bmp.height / 2)
                            hub.coordinator.setPickedColorHex(String.format("#%06X", 0xFFFFFF and px))
                            bmp.recycle()
                        }
                    }
                }
            }
        }
    } else null

    val r = (colorInt shr 16) and 0xFF
    val g = (colorInt shr 8) and 0xFF
    val b = colorInt and 0xFF

    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CrestActionHeader("Colour Picker", isPinned = isPinned, onTogglePin = onTogglePin, onOpenSettings = onOpenSettings, onCollapse = onCollapse)
        CrestCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(modifier = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(Color(colorInt)).border(1.dp, palette.border, RoundedCornerShape(12.dp)))
                Column(modifier = Modifier.weight(1f)) {
                    Text(currentHex, color = palette.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("RGB($r, $g, $b)", color = palette.textSecondary, fontSize = 11.sp)
                }
                CrestChip("Copy", false, leadingIcon = Icons.Rounded.ContentCopy, onClick = { hub.copyPlainText("Color HEX", currentHex) })
            }
            Spacer(Modifier.height(8.dp))
            Text("Hue (${hue.roundToInt()}°) • Saturation (${(sat * 100).roundToInt()}%) • Value (${(bri * 100).roundToInt()}%)", color = palette.textMuted, fontSize = 10.sp)
            Slider(
                value = hue,
                onValueChange = { hue = it; applyHsv(hue, sat, bri) },
                valueRange = 0f..360f,
                colors = SliderDefaults.colors(thumbColor = Color(colorInt), activeTrackColor = Color(colorInt)),
                modifier = Modifier.height(28.dp)
            )
            Slider(
                value = sat,
                onValueChange = { sat = it; applyHsv(hue, sat, bri) },
                valueRange = 0f..1f,
                colors = SliderDefaults.colors(thumbColor = palette.sliderFill, activeTrackColor = palette.sliderFill),
                modifier = Modifier.height(28.dp)
            )
            Slider(
                value = bri,
                onValueChange = { bri = it; applyHsv(hue, sat, bri) },
                valueRange = 0.05f..1f,
                colors = SliderDefaults.colors(thumbColor = palette.sliderFill, activeTrackColor = palette.sliderFill),
                modifier = Modifier.height(28.dp)
            )

            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0xFFEF4444, 0xFFF59E0B, 0xFF22C55E, 0xFF38BDF8, 0xFF6366F1, 0xFFEC4899, 0xFFEDE0C4, 0xFF1F2427, 0xFFFFFFFF).forEach { col ->
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(Color(col))
                            .border(1.dp, palette.border, CircleShape)
                            .clickable {
                                hub.coordinator.setPickedColorHex(String.format("#%06X", 0xFFFFFF and col.toInt()))
                            }
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                CrestPrimaryButton(
                    text = "Sample Screen",
                    onClick = {
                        scope.launch {
                            // Collapse hub briefly so dark overlay doesn't cover the center pixel!
                            onCollapse()
                            delay(240L)
                            hub.triggerPickScreenColor()
                            delay(350L)
                            hub.coordinator.openExpandedHub(HubToolId.COLOR_PICKER)
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
                CrestChip("From Image", false, leadingIcon = Icons.Rounded.Image, onClick = {
                    if (imagePicker != null) imagePicker.launch("image/*")
                    else launchOverlayHubAction(context, HubToolId.COLOR_PICKER, HubOverlayAction.PICK_COLOR_FROM_IMAGE, onCollapse)
                })
            }
        }
    }
}

@Composable
fun WorldClocksToolTab(
    hub: ToolHubManager,
    uiState: IslandUiState,
    isPinned: Boolean,
    onTogglePin: () -> Unit,
    onOpenSettings: () -> Unit,
    onCollapse: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val palette = LocalCrestPalette.current
    var tick by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { tick = System.currentTimeMillis(); delay(10_000L) } }
    val localOffset = TimeZone.getDefault().getOffset(tick)

    val presetZones = remember {
        listOf(
            "Asia/Dhaka", "Europe/London", "America/New_York", "Asia/Tokyo",
            "Asia/Dubai", "Asia/Singapore", "Europe/Paris", "Australia/Sydney", "America/Los_Angeles"
        )
    }
    var showAdd by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        CrestActionHeader(
            title = "World Clocks",
            isPinned = isPinned,
            onTogglePin = onTogglePin,
            onOpenSettings = onOpenSettings,
            onCollapse = onCollapse,
            leadingExtra = {
                CrestChip(if (showAdd) "Done" else "+ City", showAdd, onClick = { showAdd = !showAdd })
            }
        )
        if (showAdd) {
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                presetZones.forEach { z ->
                    val on = z in uiState.settings.worldClocks
                    CrestChip(z.substringAfter('/'), on, onClick = {
                        scope.launch {
                            hub.settingsRepository.update { s ->
                                val next = s.worldClocks.toMutableList()
                                if (on && next.size > 1) next.remove(z)
                                else if (!on) next.add(z)
                                s.copy(worldClocks = next)
                            }
                        }
                    })
                }
            }
        }
        uiState.settings.worldClocks.forEach { zoneId ->
            val tz = TimeZone.getTimeZone(zoneId)
            val sdf = SimpleDateFormat("HH:mm  EEE", Locale.getDefault()).apply { timeZone = tz }
            val diffHrs = (tz.getOffset(tick) - localOffset) / 3_600_000.0
            val diffStr = if (diffHrs == 0.0) "Local" else String.format(Locale.US, "%+.1fh", diffHrs)
            CrestCard(padding = PaddingValues(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text(zoneId.substringAfter('/'), color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(diffStr, color = palette.textSecondary, fontSize = 10.5.sp)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(sdf.format(Date(tick)), color = palette.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        if (uiState.settings.worldClocks.size > 1) {
                            IconButton(onClick = {
                                scope.launch {
                                    hub.settingsRepository.update { s ->
                                        s.copy(worldClocks = s.worldClocks.filterNot { it == zoneId })
                                    }
                                }
                            }, modifier = Modifier.size(22.dp)) {
                                Icon(Icons.Rounded.Close, null, tint = palette.textMuted, modifier = Modifier.size(13.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun HabitsToolTab(
    hub: ToolHubManager,
    isPinned: Boolean,
    onTogglePin: () -> Unit,
    onOpenSettings: () -> Unit,
    onCollapse: () -> Unit
) {
    val habits by hub.habitsFlow.collectAsState(initial = emptyList())
    var input by remember { mutableStateOf("") }
    val today = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }

    Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CrestActionHeader("Habits", isPinned = isPinned, onTogglePin = onTogglePin, onOpenSettings = onOpenSettings, onCollapse = onCollapse)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            CrestInputField(input, { input = it }, "New daily habit...", modifier = Modifier.weight(1f))
            CrestPrimaryButton("Add", enabled = input.isNotBlank(), onClick = { hub.addHabit(input); input = "" })
        }
        habits.forEach { h ->
            val done = h.completedDateIso == today
            CrestCard(padding = PaddingValues(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        if (done) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                        null,
                        tint = if (done) CrestTokens.ToggleGreen else CrestTokens.TextSecondary,
                        modifier = Modifier.size(20.dp).clickable { hub.toggleHabitToday(h) }
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(h.title, color = CrestTokens.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                        Text("${h.streakCount} day streak", color = CrestTokens.AccentAmber, fontSize = 10.5.sp)
                    }
                    IconButton(onClick = { hub.deleteHabit(h.id) }, modifier = Modifier.size(24.dp)) {
                        Icon(Icons.Rounded.Delete, null, tint = CrestTokens.TextMuted, modifier = Modifier.size(14.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun WaterToolTab(
    hub: ToolHubManager,
    uiState: IslandUiState,
    isPinned: Boolean,
    onTogglePin: () -> Unit,
    onOpenSettings: () -> Unit,
    onCollapse: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val s = uiState.settings
    val frac = (s.waterConsumedTodayMl.toFloat() / s.waterDailyGoalMl.coerceAtLeast(1)).coerceIn(0f, 1f)
    Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CrestActionHeader("Water", isPinned = isPinned, onTogglePin = onTogglePin, onOpenSettings = onOpenSettings, onCollapse = onCollapse)
        CrestCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("${s.waterConsumedTodayMl} / ${s.waterDailyGoalMl} ml", color = CrestTokens.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Icon(Icons.Rounded.WaterDrop, null, tint = CrestTokens.AccentBlue)
            }
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp)), color = CrestTokens.AccentBlue, trackColor = CrestTokens.CardElevated)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                listOf(250, 330, 500, 750).forEach { ml ->
                    CrestPrimaryButton("+${ml} ml", onClick = { hub.addWaterMl(ml) })
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                listOf(1500, 2000, 2500, 3000).forEach { goal ->
                    CrestChip("${goal / 1000.0} L", s.waterDailyGoalMl == goal, onClick = {
                        scope.launch { hub.settingsRepository.update { it.copy(waterDailyGoalMl = goal) } }
                    })
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("2-hour reminder notification", color = CrestTokens.TextSecondary, fontSize = 11.5.sp)
                CrestIosSwitch(s.waterReminderEnabled, onCheckedChange = { hub.toggleWaterReminder(it) })
            }
        }
    }
}

@Composable
fun CameraMirrorToolTab(
    hub: ToolHubManager,
    isPinned: Boolean,
    onTogglePin: () -> Unit,
    onOpenSettings: () -> Unit,
    onCollapse: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val hasCam = hasRuntimePermission(context, Manifest.permission.CAMERA)
    var useFrontCamera by remember { mutableStateOf(true) }
    var mirrored by remember { mutableStateOf(true) }

    val hasRegistry = LocalActivityResultRegistryOwner.current != null
    val camPermLauncher = if (hasRegistry) {
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    } else null

    Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CrestActionHeader(
            title = "Camera Mirror",
            isPinned = isPinned,
            onTogglePin = onTogglePin,
            onOpenSettings = onOpenSettings,
            onCollapse = onCollapse,
            leadingExtra = if (hasCam) {
                {
                    CrestChip("Flip", mirrored, leadingIcon = Icons.Rounded.Flip, onClick = { mirrored = !mirrored })
                    IconButton(onClick = { useFrontCamera = !useFrontCamera }, modifier = Modifier.size(26.dp)) {
                        Icon(Icons.Rounded.Cameraswitch, "Switch lens", tint = CrestTokens.TextSecondary, modifier = Modifier.size(15.dp))
                    }
                }
            } else null
        )
        if (!hasCam) {
            CrestCard {
                Text("Camera permission required for live Mirror.", color = CrestTokens.TextPrimary, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                CrestPrimaryButton("Grant Camera Access", onClick = {
                    if (camPermLauncher != null) camPermLauncher.launch(Manifest.permission.CAMERA)
                    else launchOverlayHubAction(context, HubToolId.CAMERA_MIRROR, HubOverlayAction.REQUEST_CAMERA_PERMISSION, onCollapse)
                })
            }
        } else {
            key(useFrontCamera) {
                AndroidView(
                    factory = { ctx ->
                        val pv = PreviewView(ctx).apply {
                            // COMPATIBLE uses TextureView so camera renders reliably inside floating WindowManager overlays
                            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                            scaleType = PreviewView.ScaleType.FILL_CENTER
                        }
                        val future = ProcessCameraProvider.getInstance(ctx)
                        future.addListener({
                            runCatching {
                                val provider = future.get()
                                val preview = Preview.Builder().build().apply { surfaceProvider = pv.surfaceProvider }
                                provider.unbindAll()
                                val selector = if (useFrontCamera) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                                provider.bindToLifecycle(lifecycleOwner, selector, preview)
                            }
                        }, ContextCompat.getMainExecutor(ctx))
                        pv
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(230.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .graphicsLayer { scaleX = if (mirrored) -1f else 1f }
                )
            }
        }
    }
}

@Composable
fun PrompterToolTab(
    hub: ToolHubManager,
    isPinned: Boolean,
    onTogglePin: () -> Unit,
    onOpenSettings: () -> Unit,
    onCollapse: () -> Unit
) {
    val palette = LocalCrestPalette.current
    var script by remember { mutableStateOf("Welcome to Dynamic Island Teleprompter.\nPaste your talking points here and press Play to auto-scroll smoothly at your reading pace.") }
    var playing by remember { mutableStateOf(false) }
    var editMode by remember { mutableStateOf(false) }
    var mirrorFlip by remember { mutableStateOf(false) }
    var wpm by remember { mutableIntStateOf(140) }
    var fontSizeSp by remember { mutableIntStateOf(16) }
    val scroll = rememberScrollState()

    val wordCount = remember(script) { if (script.isBlank()) 0 else script.trim().split(Regex("\\s+")).size }
    val estMinutes = wordCount.toFloat() / wpm.coerceAtLeast(60)
    val estTimeStr = remember(estMinutes) {
        val totalSec = (estMinutes * 60f).toInt()
        String.format(Locale.US, "%d:%02d", totalSec / 60, totalSec % 60)
    }

    LaunchedEffect(playing, wpm) {
        val pxStep = ((wpm / 70f).roundToInt()).coerceIn(1, 5)
        while (playing) {
            scroll.scrollTo((scroll.value + pxStep).coerceAtMost(scroll.maxValue))
            if (scroll.value >= scroll.maxValue) playing = false
            delay(45L)
        }
    }

    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CrestActionHeader(
            title = "Prompter",
            isPinned = isPinned,
            onTogglePin = onTogglePin,
            onOpenSettings = onOpenSettings,
            onCollapse = onCollapse,
            leadingExtra = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    CrestChip(if (editMode) "Done" else "Edit", editMode, leadingIcon = Icons.Rounded.Edit, onClick = { editMode = !editMode; playing = false })
                    CrestChip(if (playing) "Pause" else "Play", playing, leadingIcon = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, onClick = { editMode = false; playing = !playing })
                }
            }
        )

        if (editMode) {
            CrestCard(padding = PaddingValues(10.dp)) {
                CrestInputField(script, { script = it }, "Paste or write your script here...", singleLine = false, minHeight = 140.dp)
            }
        } else {
            CrestCard(modifier = Modifier.height(170.dp), padding = PaddingValues(12.dp)) {
                Column(
                    Modifier
                        .verticalScroll(scroll)
                        .graphicsLayer { scaleX = if (mirrorFlip) -1f else 1f }
                ) {
                    Text(
                        script,
                        color = palette.textPrimary,
                        fontSize = fontSizeSp.sp,
                        lineHeight = (fontSizeSp + 8).sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }

        // Bottom control & stats bar matching Crest Prompter (`03:24`)
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("$wordCount words • About $estTimeStr at $wpm WPM", color = palette.textMuted, fontSize = 10.sp)
            CrestChip("WPM: $wpm", false, onClick = { wpm = if (wpm >= 220) 100 else wpm + 20 })
            CrestChip("Size: ${fontSizeSp}", false, onClick = { fontSizeSp = if (fontSizeSp >= 22) 13 else fontSizeSp + 2 })
            CrestChip("Mirror", mirrorFlip, leadingIcon = Icons.Rounded.Flip, onClick = { mirrorFlip = !mirrorFlip })
        }
    }
}

@Composable
fun VaultToolTab(
    hub: ToolHubManager,
    isPinned: Boolean,
    onTogglePin: () -> Unit,
    onOpenSettings: () -> Unit,
    onCollapse: () -> Unit
) {
    val context = LocalContext.current
    val unlocked by hub.vaultUnlocked.collectAsState()
    val entries by hub.vaultEntries.collectAsState()
    var pinInput by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    var newTitle by remember { mutableStateOf("") }
    var newSecret by remember { mutableStateOf("") }
    var revealedIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CrestActionHeader("Vault", subtitle = "AES-256", isPinned = isPinned, onTogglePin = onTogglePin, onOpenSettings = onOpenSettings, onCollapse = onCollapse)
        if (!unlocked) {
            CrestCard {
                Text(if (hub.keyStore.hasVaultPin()) "Enter Vault PIN" else "Create a Vault PIN to initialize encrypted storage", color = CrestTokens.TextPrimary, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CrestInputField(pinInput, { pinInput = it }, "PIN", modifier = Modifier.weight(1f))
                    CrestPrimaryButton("Unlock", onClick = {
                        val ok = hub.unlockVaultWithBiometricOrPin(pinInput)
                        err = if (!ok) "Wrong PIN" else null
                    })
                }
                val activity = context as? FragmentActivity
                if (activity != null) {
                    Spacer(Modifier.height(6.dp))
                    CrestChip("Biometric Unlock", false, leadingIcon = Icons.Rounded.Fingerprint, onClick = {
                        val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity),
                            object : BiometricPrompt.AuthenticationCallback() {
                                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                                    hub.unlockVaultWithBiometricOrPin(null)
                                }
                            })
                        val info = BiometricPrompt.PromptInfo.Builder()
                            .setTitle("Unlock Island Vault")
                            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                            .build()
                        prompt.authenticate(info)
                    })
                }
                if (err != null) Text(err!!, color = CrestTokens.AccentRed, fontSize = 11.sp)
            }
        } else {
            CrestCard {
                CrestInputField(newTitle, { newTitle = it }, "Title (e.g. Server key)")
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CrestInputField(newSecret, { newSecret = it }, "Secret value", modifier = Modifier.weight(1f))
                    CrestPrimaryButton("Add", enabled = newTitle.isNotBlank() && newSecret.isNotBlank(), onClick = {
                        hub.addVaultEntry(newTitle, newSecret); newTitle = ""; newSecret = ""
                    })
                }
                Spacer(Modifier.height(6.dp))
                CrestChip("Lock Vault", false, leadingIcon = Icons.Rounded.Lock, onClick = { hub.lockVault() })
            }
            entries.forEach { e ->
                val shown = e.id in revealedIds
                CrestCard(padding = PaddingValues(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(e.title, color = CrestTokens.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            Text(if (shown) e.secretBody else "••••••••", color = CrestTokens.TextSecondary, fontSize = 11.sp)
                        }
                        IconButton(onClick = {
                            revealedIds = if (shown) revealedIds - e.id else revealedIds + e.id
                        }, modifier = Modifier.size(26.dp)) {
                            Icon(if (shown) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, null, tint = CrestTokens.TextSecondary, modifier = Modifier.size(14.dp))
                        }
                        IconButton(onClick = { hub.copyPlainText(e.title, e.secretBody) }, modifier = Modifier.size(26.dp)) {
                            Icon(Icons.Rounded.ContentCopy, null, tint = CrestTokens.TextPrimary, modifier = Modifier.size(14.dp))
                        }
                        IconButton(onClick = { hub.deleteVaultEntry(e.id) }, modifier = Modifier.size(26.dp)) {
                            Icon(Icons.Rounded.Delete, null, tint = CrestTokens.TextMuted, modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun CodeScratchpadToolTab(
    hub: ToolHubManager,
    isPinned: Boolean,
    onTogglePin: () -> Unit,
    onOpenSettings: () -> Unit,
    onCollapse: () -> Unit
) {
    val context = LocalContext.current
    val palette = LocalCrestPalette.current
    var lang by remember { mutableStateOf("JavaScript") } // JavaScript, HTML, JSON, Math
    var code by remember {
        mutableStateOf(
            "const prices = [120, 340, 89];\nconst total = prices.reduce((a, b) => a + b, 0);\nconsole.log('Total:', total);\ntotal * 1.15;"
        )
    }
    var outputText by remember { mutableStateOf<String?>(null) }
    var showHtmlPreview by remember { mutableStateOf(false) }

    val jsRunner = remember(context) {
        WebView(context.applicationContext).apply {
            settings.javaScriptEnabled = true
        }
    }

    val highlighted = remember(code, palette) {
        val keywords = setOf("fun", "val", "var", "return", "if", "else", "for", "while", "class", "object", "def", "import", "const", "let", "function", "true", "false")
        buildAnnotatedString {
            code.split(Regex("(?<=\\W)|(?=\\W)")).forEach { tok ->
                val color = when {
                    tok in keywords -> palette.accentBlue
                    tok.startsWith("\"") || tok.startsWith("'") -> palette.toggleGreen
                    tok.toDoubleOrNull() != null -> palette.accentAmber
                    else -> palette.textPrimary
                }
                withStyle(SpanStyle(color = color, fontFamily = FontFamily.Monospace)) { append(tok) }
            }
        }
    }

    val runCode = {
        showHtmlPreview = false
        when (lang) {
            "JavaScript" -> {
                val logs = mutableListOf<String>()
                jsRunner.webChromeClient = object : WebChromeClient() {
                    override fun onConsoleMessage(cm: ConsoleMessage): Boolean {
                        logs.add(cm.message())
                        return true
                    }
                }
                val wrapped = """
                    (function(){
                      try {
                        var __logs = [];
                        var console = { log: function(){ __logs.push(Array.prototype.slice.call(arguments).join(' ')); } };
                        var __res = eval(${JSONObject.quote(code)});
                        return JSON.stringify({ logs: __logs, result: __res === undefined ? null : String(__res) });
                      } catch (e) {
                        return JSON.stringify({ error: e.toString() });
                      }
                    })();
                """.trimIndent()
                jsRunner.evaluateJavascript(wrapped) { raw ->
                    val cleaned = runCatching {
                        val unwrapped = JSONObject("{\"v\":$raw}").optString("v")
                        val obj = JSONObject(unwrapped)
                        if (obj.has("error")) {
                            "Error: ${obj.optString("error")}"
                        } else {
                            val arr = obj.optJSONArray("logs") ?: JSONArray()
                            val outLines = (0 until arr.length()).map { arr.optString(it) }.toMutableList()
                            if (!obj.isNull("result")) outLines.add("=> ${obj.optString("result")}")
                            if (outLines.isEmpty()) "(Executed with no output)" else outLines.joinToString("\n")
                        }
                    }.getOrElse { raw ?: "Done" }
                    outputText = cleaned
                }
            }
            "JSON" -> {
                outputText = runCatching {
                    val trimmed = code.trim()
                    val formatted = if (trimmed.startsWith("[")) JSONArray(trimmed).toString(2) else JSONObject(trimmed).toString(2)
                    code = formatted
                    "Valid JSON formatted cleanly ✓"
                }.getOrElse { "Invalid JSON: ${it.message}" }
            }
            "HTML" -> {
                showHtmlPreview = true
                outputText = null
            }
            else -> {
                val results = code.lines().mapNotNull { ln ->
                    SmallToolsEngine.evaluateCalcLine(ln)?.let { "$ln = $it" }
                }
                outputText = if (results.isEmpty()) "No math/unit expressions found" else results.joinToString("\n")
            }
        }
    }

    Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CrestActionHeader(
            title = "Code scratchpad",
            isPinned = isPinned,
            onTogglePin = onTogglePin,
            onOpenSettings = onOpenSettings,
            onCollapse = onCollapse,
            leadingExtra = {
                CrestPrimaryButton("▶ Run", onClick = { runCode() })
            }
        )

        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            listOf("JavaScript", "HTML", "JSON", "Math").forEach { l ->
                CrestChip(l, lang == l, onClick = {
                    lang = l
                    showHtmlPreview = false
                    outputText = null
                    when (l) {
                        "JSON" -> if (!code.trimStart().startsWith("{") && !code.trimStart().startsWith("[")) {
                            code = "{\"app\":\"Dynamic Island\",\"tools\":32,\"offline\":true}"
                        }
                        "HTML" -> if (!code.contains("<")) {
                            code = "<body style='background:#1f2427;color:#ede0c4;font-family:sans-serif;padding:12px'><h3>Hello Crest</h3><p>Live HTML preview!</p></body>"
                        }
                        "Math" -> if (code.contains("console.log")) {
                            code = "5 km in miles\n20% of 1500\nsqrt(144)"
                        }
                    }
                })
            }
        }

        CrestCard(padding = PaddingValues(10.dp)) {
            CrestInputField(code, { code = it }, "// write code here...", singleLine = false, minHeight = 84.dp)
            Spacer(Modifier.height(6.dp))
            Text(highlighted, fontSize = 11.sp, lineHeight = 15.sp)
        }

        if (showHtmlPreview) {
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        webViewClient = WebViewClient()
                        settings.javaScriptEnabled = true
                        loadDataWithBaseURL(null, code, "text/html", "utf-8", null)
                    }
                },
                update = { wv -> wv.loadDataWithBaseURL(null, code, "text/html", "utf-8", null) },
                onRelease = { wv -> wv.stopLoading(); wv.destroy() },
                modifier = Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(12.dp))
            )
        } else if (!outputText.isNullOrBlank()) {
            CrestCard(containerColor = palette.cardElevated, padding = PaddingValues(10.dp)) {
                Text("Console Output", color = palette.textMuted, fontSize = 10.sp)
                Spacer(Modifier.height(3.dp))
                Text(outputText!!, color = palette.toggleGreen, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace)
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CrestChip("Copy", false, leadingIcon = Icons.Rounded.ContentCopy, onClick = { hub.copyPlainText("Code", code) })
            CrestChip("Save to Files", false, onClick = {
                val ext = when (lang) {
                    "HTML" -> "html"
                    "JSON" -> "txt"
                    else -> "txt"
                }
                hub.conversionManager.addTextSnippet("snippet", code, ext)
            })
        }
    }
}

@Composable
fun HardwareToolTab(
    isPinned: Boolean,
    onTogglePin: () -> Unit,
    onOpenSettings: () -> Unit,
    onCollapse: () -> Unit
) {
    val context = LocalContext.current
    var snap by remember { mutableStateOf(SmallToolsEngine.readHardwareSnapshot(context)) }
    LaunchedEffect(Unit) { while (true) { snap = SmallToolsEngine.readHardwareSnapshot(context); delay(5_000L) } }

    Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CrestActionHeader("Hardware", subtitle = snap.deviceModel, isPinned = isPinned, onRefresh = { snap = SmallToolsEngine.readHardwareSnapshot(context) }, onTogglePin = onTogglePin, onOpenSettings = onOpenSettings, onCollapse = onCollapse)
        CrestCard {
            Text(snap.androidVersion, color = CrestTokens.TextSecondary, fontSize = 11.sp)
            Text("CPU: ${snap.cpuCores} cores (${snap.cpuAbi})", color = CrestTokens.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(6.dp))
            Text("RAM: ${snap.ramUsedMb} / ${snap.ramTotalMb} MB", color = CrestTokens.TextPrimary, fontSize = 12.sp)
            LinearProgressIndicator(
                progress = { (snap.ramUsedMb.toFloat() / snap.ramTotalMb.coerceAtLeast(1L)).coerceIn(0.05f, 1f) },
                modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(4.dp)),
                color = CrestTokens.AccentBlue, trackColor = CrestTokens.CardElevated
            )
            Spacer(Modifier.height(6.dp))
            Text(String.format(Locale.US, "Storage Free: %.1f / %.1f GB", snap.storageFreeGb, snap.storageTotalGb), color = CrestTokens.TextPrimary, fontSize = 12.sp)
            Text("Battery: ${snap.batteryPercent}% • ${snap.batteryTempC}°C (${snap.batteryHealth})", color = CrestTokens.ToggleGreen, fontSize = 12.sp)
        }
    }
}

@Composable
fun PortfolioToolTab(
    hub: ToolHubManager,
    uiState: IslandUiState,
    isPinned: Boolean,
    onTogglePin: () -> Unit,
    onOpenSettings: () -> Unit,
    onCollapse: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var ghText by remember { mutableStateOf<String?>(null) }
    var lcText by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CrestActionHeader("Portfolio", isPinned = isPinned, onTogglePin = onTogglePin, onOpenSettings = onOpenSettings, onCollapse = onCollapse)
        if (!uiState.settings.portfolioEnabled) {
            CrestCard {
                Text("Portfolio integrations are OFF by default (privacy first).", color = CrestTokens.TextPrimary, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                CrestPrimaryButton("Enable in Settings → Connections", onClick = onOpenSettings)
            }
        } else {
            CrestCard {
                CrestPrimaryButton("Refresh Profiles", onClick = {
                    scope.launch {
                        if (uiState.settings.portfolioGithubUsername.isNotBlank()) {
                            ghText = hub.agentsRepo.fetchGithubSummary(uiState.settings.portfolioGithubUsername).getOrElse { it.message }
                        }
                        if (uiState.settings.portfolioLeetCodeUsername.isNotBlank()) {
                            lcText = hub.agentsRepo.fetchLeetCodeSummary(uiState.settings.portfolioLeetCodeUsername).getOrElse { it.message }
                        }
                    }
                })
                ghText?.let { Spacer(Modifier.height(6.dp)); Text("GitHub: $it", color = CrestTokens.TextPrimary, fontSize = 12.sp) }
                lcText?.let { Spacer(Modifier.height(4.dp)); Text("LeetCode: $it", color = CrestTokens.TextPrimary, fontSize = 12.sp) }
                if (uiState.settings.portfolioDiscordLabel.isNotBlank()) {
                    Text("Discord: ${uiState.settings.portfolioDiscordLabel}", color = CrestTokens.TextSecondary, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
fun PluginsToolTab(
    hub: ToolHubManager,
    uiState: IslandUiState,
    isPinned: Boolean,
    onTogglePin: () -> Unit,
    onOpenSettings: () -> Unit,
    onCollapse: () -> Unit
) {
    val context = LocalContext.current
    var activeWebUrl by remember { mutableStateOf<String?>(null) }
    var nameInput by remember { mutableStateOf("") }
    var targetInput by remember { mutableStateOf("") }
    var isWeb by remember { mutableStateOf(true) }

    Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CrestActionHeader("Plugins", isPinned = isPinned, onTogglePin = onTogglePin, onOpenSettings = onOpenSettings, onCollapse = onCollapse)
        if (activeWebUrl != null) {
            CrestChip("← Back to Plugins", true, onClick = { activeWebUrl = null })
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        webViewClient = WebViewClient()
                        settings.javaScriptEnabled = true
                        loadUrl(activeWebUrl!!)
                    }
                },
                onRelease = { wv -> wv.stopLoading(); wv.destroy() },
                modifier = Modifier.fillMaxWidth().height(230.dp).clip(RoundedCornerShape(14.dp))
            )
        } else {
            CrestCard {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CrestChip("Web Mini-App", isWeb, onClick = { isWeb = true })
                    CrestChip("App Intent", !isWeb, onClick = { isWeb = false })
                }
                Spacer(Modifier.height(6.dp))
                CrestInputField(nameInput, { nameInput = it }, "Plugin Name")
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CrestInputField(targetInput, { targetInput = it }, if (isWeb) "https://..." else "com.package.name", modifier = Modifier.weight(1f))
                    CrestPrimaryButton("Add", enabled = nameInput.isNotBlank() && targetInput.isNotBlank(), onClick = {
                        hub.addWebPlugin(nameInput, targetInput, isWeb)
                        nameInput = ""; targetInput = ""
                    })
                }
            }
            uiState.settings.webPlugins.forEach { p ->
                CrestCard(padding = PaddingValues(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.name, color = CrestTokens.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            Text(p.urlOrPackage, color = CrestTokens.TextMuted, fontSize = 10.sp, maxLines = 1)
                        }
                        IconButton(onClick = {
                            if (p.isWebMiniApp) activeWebUrl = p.urlOrPackage
                            else {
                                val i = context.packageManager.getLaunchIntentForPackage(p.urlOrPackage)
                                if (i != null) {
                                    onCollapse()
                                    runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                                }
                            }
                        }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.OpenInNew, null, tint = CrestTokens.TextPrimary, modifier = Modifier.size(16.dp))
                        }
                        IconButton(onClick = { hub.removeWebPlugin(p.id) }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.Delete, null, tint = CrestTokens.TextMuted, modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }
        }
    }
}
