package com.island.dynamic.ui.hub

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CameraEnhance
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.island.dynamic.MainActivity
import com.island.dynamic.domain.model.CrestColorPreset
import com.island.dynamic.domain.model.CrestSurfaceStyle
import com.island.dynamic.domain.model.CrestVisualStyle
import com.island.dynamic.domain.model.HubOverlayAction
import com.island.dynamic.domain.model.HubToolId
import com.island.dynamic.domain.model.IslandSettings
import java.util.Locale

data class CrestPalette(
    val bg: Color,
    val bgGradientEnd: Color,
    val card: Color,
    val cardElevated: Color,
    val border: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val activePillBg: Color,
    val activePillFg: Color,
    val tabActiveBg: Color,
    val tabActiveIndicator: Color,
    val toggleGreen: Color,
    val accentBlue: Color,
    val accentRed: Color,
    val accentAmber: Color,
    val sliderFill: Color,
    val sliderTrack: Color,
    val isLight: Boolean,
    val isMaterial: Boolean,
    val cardCornerDp: Int,
    val surfaceStyle: CrestSurfaceStyle = CrestSurfaceStyle.STANDARD
) {
    fun ambientBackgroundBrush(): Brush = when (surfaceStyle) {
        CrestSurfaceStyle.LIQUID_GLASS -> Brush.linearGradient(
            colors = listOf(bg, bgGradientEnd, Color(0xFFE6F2FA))
        )
        CrestSurfaceStyle.CYBER_GLOW -> Brush.verticalGradient(
            colors = listOf(bg, bgGradientEnd)
        )
        else -> Brush.verticalGradient(
            colors = listOf(bg, bgGradientEnd)
        )
    }
}

private fun Long.toColorOr(fallback: Color): Color =
    if (this != 0L) Color(this) else fallback

fun resolveCrestPalette(settings: IslandSettings): CrestPalette =
    resolveCrestPaletteForPreset(
        preset = settings.hubColorPreset,
        isMaterial = settings.hubStyleMode == CrestVisualStyle.MATERIAL,
        pureBlackDark = settings.hubPureBlack
    )

fun resolveCrestPaletteForPreset(
    preset: CrestColorPreset,
    isMaterial: Boolean = false,
    pureBlackDark: Boolean = false
): CrestPalette {
    val usePureBlack = !preset.isLight && pureBlackDark
    val baseBg = if (usePureBlack) Color(0xFF000000) else Color(preset.bgHex)
    val bgEnd = if (usePureBlack) Color(0xFF050608) else preset.bgGradientEndHex.toColorOr(baseBg)
    val cardBg = if (usePureBlack) Color(0xFF0D0E10) else Color(preset.cardHex)
    val accent = Color(preset.accentHex)
    val defaultAccentFg = if (accent.luminance() > 0.48f) Color(0xFF14171A) else Color(0xFFFFFFFF)
    val accentFg = preset.accentFgHex.toColorOr(defaultAccentFg)
    val secondaryAccent = preset.secondaryAccentHex.toColorOr(
        if (preset.isLight) Color(0xFF0284C7) else Color(0xFF38BDF8)
    )
    val cornerDp = when {
        isMaterial -> 20
        preset.surfaceStyle == CrestSurfaceStyle.NEUMORPHIC_SOFT -> 18
        preset.surfaceStyle == CrestSurfaceStyle.LIQUID_GLASS -> 18
        preset.surfaceStyle == CrestSurfaceStyle.BOTANICAL_SOFT -> 16
        else -> 14
    }

    return if (preset.isLight) {
        val cardElev = preset.cardElevatedHex.toColorOr(Color(0xFFE6E9EF))
        val borderCol = preset.borderHex.toColorOr(Color(0xFFD1D5DB))
        val textPri = preset.textPrimaryHex.toColorOr(Color(0xFF111827))
        val textSec = preset.textSecondaryHex.toColorOr(Color(0xFF4B5563))
        val textMut = preset.textMutedHex.toColorOr(Color(0xFF6B7280))
        val toggleCol = preset.toggleHex.toColorOr(Color(0xFF16A34A))
        val sliderTrk = preset.sliderTrackHex.toColorOr(borderCol)
        CrestPalette(
            bg = baseBg,
            bgGradientEnd = bgEnd,
            card = cardBg,
            cardElevated = cardElev,
            border = borderCol,
            textPrimary = textPri,
            textSecondary = textSec,
            textMuted = textMut,
            activePillBg = accent,
            activePillFg = accentFg,
            tabActiveBg = cardElev,
            tabActiveIndicator = accent,
            toggleGreen = toggleCol,
            accentBlue = secondaryAccent,
            accentRed = Color(0xFFDC2626),
            accentAmber = if (preset == CrestColorPreset.SOLAR_NEO || preset == CrestColorPreset.SAGE_DUNE || preset == CrestColorPreset.BLUSH_CLAY) accent else Color(0xFFD97706),
            sliderFill = accent,
            sliderTrack = sliderTrk,
            isLight = true,
            isMaterial = isMaterial,
            cardCornerDp = cornerDp,
            surfaceStyle = preset.surfaceStyle
        )
    } else {
        val fallbackElevated = Color(
            red = (cardBg.red + 0.055f).coerceAtMost(1f),
            green = (cardBg.green + 0.055f).coerceAtMost(1f),
            blue = (cardBg.blue + 0.065f).coerceAtMost(1f),
            alpha = 1f
        )
        val cardElev = if (usePureBlack) Color(0xFF17191D) else preset.cardElevatedHex.toColorOr(fallbackElevated)
        val borderCol = if (usePureBlack) Color(0xFF282D34) else preset.borderHex.toColorOr(Color(0xFF394148))
        val textPri = preset.textPrimaryHex.toColorOr(Color(0xFFF3F4F6))
        val textSec = preset.textSecondaryHex.toColorOr(Color(0xFF9EA6AF))
        val textMut = preset.textMutedHex.toColorOr(Color(0xFF707982))
        val toggleCol = preset.toggleHex.toColorOr(Color(0xFF34D399))
        val sliderTrk = if (usePureBlack) Color(0xFF23272D) else preset.sliderTrackHex.toColorOr(Color(0xFF363D43))
        CrestPalette(
            bg = baseBg,
            bgGradientEnd = bgEnd,
            card = cardBg,
            cardElevated = cardElev,
            border = borderCol,
            textPrimary = textPri,
            textSecondary = textSec,
            textMuted = textMut,
            activePillBg = accent,
            activePillFg = accentFg,
            tabActiveBg = cardElev,
            tabActiveIndicator = accent,
            toggleGreen = toggleCol,
            accentBlue = secondaryAccent,
            accentRed = Color(0xFFF87171),
            accentAmber = if (preset == CrestColorPreset.CORAL_OS) accent else Color(0xFFEAD196),
            sliderFill = accent,
            sliderTrack = sliderTrk,
            isLight = false,
            isMaterial = isMaterial,
            cardCornerDp = cornerDp,
            surfaceStyle = if (usePureBlack) CrestSurfaceStyle.STANDARD else preset.surfaceStyle
        )
    }
}

val LocalCrestPalette = compositionLocalOf {
    resolveCrestPalette(IslandSettings())
}

object CrestTokens {
    val BgBlack: Color @Composable get() = LocalCrestPalette.current.bg
    val CardDark: Color @Composable get() = LocalCrestPalette.current.card
    val CardElevated: Color @Composable get() = LocalCrestPalette.current.cardElevated
    val BorderDark: Color @Composable get() = LocalCrestPalette.current.border
    val TextPrimary: Color @Composable get() = LocalCrestPalette.current.textPrimary
    val TextSecondary: Color @Composable get() = LocalCrestPalette.current.textSecondary
    val TextMuted: Color @Composable get() = LocalCrestPalette.current.textMuted
    val ActivePillBg: Color @Composable get() = LocalCrestPalette.current.activePillBg
    val ActivePillFg: Color @Composable get() = LocalCrestPalette.current.activePillFg
    val ToggleGreen: Color @Composable get() = LocalCrestPalette.current.toggleGreen
    val AccentBlue: Color @Composable get() = LocalCrestPalette.current.accentBlue
    val AccentRed: Color @Composable get() = LocalCrestPalette.current.accentRed
    val AccentAmber: Color @Composable get() = LocalCrestPalette.current.accentAmber
    val SliderFill: Color @Composable get() = LocalCrestPalette.current.sliderFill
    val SliderTrack: Color @Composable get() = LocalCrestPalette.current.sliderTrack
    val CardShape = RoundedCornerShape(14.dp)
    val PillShape = RoundedCornerShape(999.dp)
}

fun toolIconFor(tool: HubToolId): ImageVector = when (tool) {
    HubToolId.OVERVIEW -> Icons.Rounded.Dashboard
    HubToolId.NOW_PLAYING -> Icons.Rounded.MusicNote
    HubToolId.MUSIC_STREAMER -> Icons.Rounded.Headphones
    HubToolId.FILES_CONVERTER -> Icons.Rounded.FolderOpen
    HubToolId.VIDEO_DOWNLOADER -> Icons.Rounded.Download
    HubToolId.TIMER -> Icons.Rounded.Alarm
    HubToolId.TODOS -> Icons.AutoMirrored.Rounded.List
    HubToolId.NOTES -> Icons.Rounded.Description
    HubToolId.CLIPBOARD -> Icons.Rounded.ContentPaste
    HubToolId.SHELF -> Icons.Rounded.Inbox
    HubToolId.ASK_AI -> Icons.Rounded.AutoAwesome
    HubToolId.AI_USAGE -> Icons.Rounded.Equalizer
    HubToolId.WEATHER -> Icons.Rounded.Cloud
    HubToolId.LAUNCHER -> Icons.Rounded.Apps
    HubToolId.CALENDAR -> Icons.Rounded.CalendarMonth
    HubToolId.NOTICES -> Icons.Rounded.Notifications
    HubToolId.CAPTURE -> Icons.Rounded.CameraEnhance
    HubToolId.RECORDER -> Icons.Rounded.Mic
    HubToolId.AGENTS -> Icons.Rounded.SmartToy
    HubToolId.SCREEN_TIME -> Icons.Rounded.HourglassTop
    HubToolId.WALLPAPERS -> Icons.Rounded.Wallpaper
    HubToolId.TRANSLATE -> Icons.Rounded.Translate
    HubToolId.CALCULATOR -> Icons.Rounded.Calculate
    HubToolId.COLOR_PICKER -> Icons.Rounded.Colorize
    HubToolId.WORLD_CLOCKS -> Icons.Rounded.Public
    HubToolId.HABITS -> Icons.Rounded.CheckCircle
    HubToolId.WATER -> Icons.Rounded.WaterDrop
    HubToolId.CAMERA_MIRROR -> Icons.Rounded.CameraAlt
    HubToolId.PROMPTER -> Icons.Rounded.RecordVoiceOver
    HubToolId.VAULT -> Icons.Rounded.Lock
    HubToolId.CODE_SCRATCHPAD -> Icons.Rounded.Code
    HubToolId.HARDWARE -> Icons.Rounded.Memory
    HubToolId.PORTFOLIO -> Icons.Rounded.Work
    HubToolId.PLUGINS -> Icons.Rounded.Extension
}

fun launchOverlayHubAction(
    context: Context,
    tool: HubToolId,
    action: HubOverlayAction,
    onCollapse: () -> Unit,
    fps: Int = 30,
    includeMic: Boolean = false
) {
    onCollapse()
    val intent = Intent(context, MainActivity::class.java).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        putExtra("open_hub_tool", tool.name)
        putExtra("hub_action", action.name)
        putExtra("hub_record_fps", fps)
        putExtra("hub_record_mic", includeMic)
    }
    runCatching { context.startActivity(intent) }
}

@Composable
fun CrestCard(
    modifier: Modifier = Modifier,
    containerColor: Color = CrestTokens.CardDark,
    borderColor: Color = CrestTokens.BorderDark,
    padding: PaddingValues = PaddingValues(11.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val p = LocalCrestPalette.current
    val shape = RoundedCornerShape(p.cardCornerDp.dp)
    val borderStroke = when (p.surfaceStyle) {
        CrestSurfaceStyle.WIREFRAME_MATTE -> BorderStroke(1.15.dp, borderColor.copy(alpha = 0.85f))
        CrestSurfaceStyle.LIQUID_GLASS -> BorderStroke(
            width = 1.2.dp,
            brush = Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = 0.92f),
                    p.activePillBg.copy(alpha = 0.35f),
                    p.accentBlue.copy(alpha = 0.45f)
                )
            )
        )
        CrestSurfaceStyle.CYBER_GLOW -> BorderStroke(
            width = 1.dp,
            brush = Brush.linearGradient(
                listOf(
                    p.activePillBg.copy(alpha = 0.42f),
                    borderColor.copy(alpha = 0.72f)
                )
            )
        )
        CrestSurfaceStyle.NEUMORPHIC_SOFT -> BorderStroke(1.dp, Color.White.copy(alpha = 0.78f))
        CrestSurfaceStyle.BOTANICAL_SOFT -> BorderStroke(1.dp, borderColor.copy(alpha = 0.88f))
        CrestSurfaceStyle.STANDARD -> BorderStroke(1.dp, borderColor.copy(alpha = if (p.isLight) 0.9f else 0.55f))
    }
    val elevation = when (p.surfaceStyle) {
        CrestSurfaceStyle.NEUMORPHIC_SOFT -> 3.dp
        CrestSurfaceStyle.LIQUID_GLASS -> 2.5.dp
        CrestSurfaceStyle.BOTANICAL_SOFT -> 1.5.dp
        else -> 0.dp
    }
    Surface(
        modifier = modifier,
        color = containerColor,
        shape = shape,
        border = borderStroke,
        shadowElevation = elevation
    ) {
        Column(modifier = Modifier.padding(padding), content = content)
    }
}

@Composable
fun CrestActionHeader(
    title: String,
    subtitle: String? = null,
    isPinned: Boolean = false,
    onRefresh: (() -> Unit)? = null,
    onSearch: (() -> Unit)? = null,
    onTogglePin: (() -> Unit)? = null,
    onOpenSettings: (() -> Unit)? = null,
    onCollapse: (() -> Unit)? = null,
    leadingExtra: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = title,
                    color = CrestTokens.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        color = CrestTokens.TextMuted,
                        fontSize = 10.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        if (leadingExtra != null) {
            leadingExtra()
        }
        if (onSearch != null) {
            HeaderSmallIcon(Icons.Rounded.Search, "Search", onSearch)
        }
        if (onRefresh != null) {
            HeaderSmallIcon(Icons.Rounded.Refresh, "Refresh", onRefresh)
        }
        if (onTogglePin != null) {
            HeaderSmallIcon(
                icon = Icons.Rounded.PushPin,
                desc = "Pin Hub",
                onClick = onTogglePin,
                tint = if (isPinned) CrestTokens.ToggleGreen else CrestTokens.TextSecondary
            )
        }
        if (onOpenSettings != null) {
            HeaderSmallIcon(Icons.Rounded.Settings, "Settings", onOpenSettings)
        }
        if (onCollapse != null) {
            HeaderSmallIcon(Icons.Rounded.Close, "Close", onCollapse)
        }
    }
}

@Composable
private fun HeaderSmallIcon(
    icon: ImageVector,
    desc: String,
    onClick: () -> Unit,
    tint: Color = CrestTokens.TextSecondary
) {
    IconButton(onClick = onClick, modifier = Modifier.size(26.dp)) {
        Icon(icon, contentDescription = desc, tint = tint, modifier = Modifier.size(15.dp))
    }
}

/**
 * Thick rounded capsule bar matching Crest's Volume & Brightness sliders in Overview (`t_001.jpg`).
 */
@Composable
fun CrestCapsuleSlider(
    valuePercent: Float,
    icon: ImageVector,
    readoutText: String,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalCrestPalette.current
    var widthPx by remember { mutableIntStateOf(1) }
    val fraction = (valuePercent / 100f).coerceIn(0.06f, 1f)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(palette.card)
            .border(1.dp, palette.border.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(icon, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(15.dp))
        Box(
            modifier = Modifier
                .weight(1f)
                .height(18.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(palette.sliderTrack)
                .onSizeChanged { widthPx = it.width.coerceAtLeast(1) }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val pct = ((offset.x / widthPx.toFloat()) * 100f).coerceIn(0f, 100f)
                        onValueChange(pct)
                        onValueChangeFinished()
                    }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragEnd = { onValueChangeFinished() },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            val pct = ((change.position.x / widthPx.toFloat()) * 100f).coerceIn(0f, 100f)
                            onValueChange(pct)
                        }
                    )
                }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(9.dp))
                    .background(palette.sliderFill)
            )
        }
        Text(
            text = readoutText,
            color = palette.textSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.width(24.dp)
        )
    }
}

@Composable
fun CrestChip(
    label: String,
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null
) {
    val p = LocalCrestPalette.current
    val bg = when {
        !enabled -> p.card
        selected -> p.activePillBg
        else -> p.cardElevated
    }
    val fg = when {
        !enabled -> p.textMuted.copy(alpha = 0.45f)
        selected -> p.activePillFg
        else -> p.textPrimary
    }
    Row(
        modifier = modifier
            .clip(CrestTokens.PillShape)
            .background(bg)
            .border(
                1.dp,
                if (selected) p.activePillBg else p.border.copy(alpha = 0.6f),
                CrestTokens.PillShape
            )
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (leadingIcon != null) {
            Icon(leadingIcon, contentDescription = null, tint = fg, modifier = Modifier.size(13.dp))
        }
        Text(
            text = label,
            color = fg,
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun CrestIosSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalCrestPalette.current
    val trackColor by animateColorAsState(
        targetValue = if (checked) p.toggleGreen else p.sliderTrack,
        label = "crest_switch_bg"
    )
    val thumbOffset: Dp by animateDpAsState(
        targetValue = if (checked) 20.dp else 2.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "crest_switch_thumb"
    )
    Box(
        modifier = modifier
            .size(width = 44.dp, height = 26.dp)
            .clip(CrestTokens.PillShape)
            .background(trackColor)
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .padding(start = thumbOffset)
                .size(22.dp)
                .clip(CircleShape)
                .background(Color.White)
        )
    }
}

@Composable
fun CrestPrimaryButton(
    text: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = CrestTokens.ActivePillBg,
    contentColor: Color = CrestTokens.ActivePillFg
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(34.dp),
        shape = RoundedCornerShape(10.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
            disabledContainerColor = CrestTokens.CardElevated,
            disabledContentColor = CrestTokens.TextMuted
        ),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
    ) {
        Text(text = text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
fun CrestInputField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    minHeight: Dp = 36.dp,
    trailing: (@Composable RowScope.() -> Unit)? = null
) {
    val p = LocalCrestPalette.current
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(p.cardElevated)
            .border(1.dp, p.border.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .then(if (!singleLine) Modifier.height(minHeight) else Modifier)
        ) {
            if (value.isEmpty()) {
                Text(placeholder, color = p.textMuted, fontSize = 12.sp)
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = singleLine,
                textStyle = TextStyle(color = p.textPrimary, fontSize = 12.5.sp),
                cursorBrush = SolidColor(p.accentBlue),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (trailing != null) {
            Spacer(Modifier.width(6.dp))
            trailing()
        }
    }
}

fun formatByteCount(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
    return String.format(Locale.US, "%.2f GB", mb / 1024.0)
}

fun formatDurationShort(ms: Long): String {
    val sec = (ms / 1000L).coerceAtLeast(0L)
    val m = sec / 60L
    val s = sec % 60L
    return String.format(Locale.US, "%d:%02d", m, s)
}

fun hasRuntimePermission(context: Context, permission: String): Boolean =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

fun openAppDetailsSettings(context: Context) {
    val i = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.parse("package:${context.packageName}")
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(i) }
}
