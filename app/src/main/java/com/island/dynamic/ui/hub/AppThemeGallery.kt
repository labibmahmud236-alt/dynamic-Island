package com.island.dynamic.ui.hub

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.island.dynamic.domain.model.CrestColorPreset
import com.island.dynamic.domain.model.CrestSurfaceStyle
import com.island.dynamic.domain.model.CrestVisualStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Live preview banner shown at the top of Customize -> App & Hub UI Themes.
 * Demonstrates how both the Main App and Floating Dynamic Island Hub look in the active theme.
 */
@Composable
fun AppThemeLivePreviewCard(
    activePreset: CrestColorPreset,
    styleMode: CrestVisualStyle,
    pureBlack: Boolean,
    glassGlossiness: Float = 0.75f,
    modifier: Modifier = Modifier
) {
    val p = remember(activePreset, styleMode, pureBlack, glassGlossiness) {
        resolveCrestPaletteForPreset(
            preset = activePreset,
            isMaterial = styleMode == CrestVisualStyle.MATERIAL,
            pureBlackDark = pureBlack,
            glassGlossiness = glassGlossiness
        )
    }
    val outerShape = RoundedCornerShape(22.dp)
    val outerBorder = when (p.surfaceStyle) {
        CrestSurfaceStyle.FROSTED_GLASS -> Brush.linearGradient(
            listOf(
                Color.White.copy(alpha = p.glassMetrics.rimHighlightAlpha),
                Color.White.copy(alpha = 0.25f),
                Color(0xFFEADBC8).copy(alpha = p.glassMetrics.rimHighlightAlpha * 0.75f)
            )
        )
        CrestSurfaceStyle.LIQUID_GLASS -> Brush.linearGradient(
            listOf(Color.White.copy(alpha = 0.95f), p.activePillBg.copy(alpha = 0.55f), p.accentBlue.copy(alpha = 0.65f))
        )
        CrestSurfaceStyle.WIREFRAME_MATTE -> Brush.linearGradient(
            listOf(p.border, p.border.copy(alpha = 0.7f))
        )
        CrestSurfaceStyle.CYBER_GLOW -> Brush.linearGradient(
            listOf(p.activePillBg.copy(alpha = 0.75f), p.border)
        )
        else -> Brush.linearGradient(
            listOf(p.border.copy(alpha = 0.85f), p.activePillBg.copy(alpha = 0.45f))
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(outerShape)
            .background(p.ambientBackgroundBrush())
            .border(1.4.dp, outerBorder, outerShape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header Row: Theme Name + Live Surface Badge
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(p.activePillBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Palette,
                        contentDescription = null,
                        tint = p.activePillFg,
                        modifier = Modifier.size(15.dp)
                    )
                }
                Column {
                    Text(
                        text = activePreset.displayName,
                        color = p.textPrimary,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (activePreset.tagline.isNotBlank()) {
                        Text(
                            text = activePreset.tagline,
                            color = p.textSecondary,
                            fontSize = 10.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(p.cardElevated)
                    .border(1.dp, p.border.copy(alpha = 0.7f), RoundedCornerShape(999.dp))
                    .padding(horizontal = 9.dp, vertical = 3.dp)
            ) {
                Text(
                    text = "${if (p.isLight) "Light" else "Dark"} • ${p.surfaceStyle.badgeLabel}",
                    color = p.textPrimary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // Miniature App + Floating Island Hub UI Kit Preview
        val cardShape = RoundedCornerShape(p.cardCornerDp.dp)
        Surface(
            color = p.card,
            shape = cardShape,
            border = BorderStroke(
                width = if (p.surfaceStyle == CrestSurfaceStyle.WIREFRAME_MATTE) 1.15.dp else 1.dp,
                color = if (p.surfaceStyle == CrestSurfaceStyle.NEUMORPHIC_SOFT) Color.White.copy(alpha = 0.85f) else p.border.copy(alpha = 0.75f)
            ),
            shadowElevation = if (p.isLight) 2.5.dp else 0.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(11.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(p.activePillBg)
                                .padding(horizontal = 11.dp, vertical = 4.dp)
                        ) {
                            Text("Primary", color = p.activePillFg, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(p.cardElevated)
                                .border(1.dp, p.border.copy(alpha = 0.65f), RoundedCornerShape(999.dp))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text("Secondary", color = p.textPrimary, fontSize = 10.5.sp, fontWeight = FontWeight.Medium)
                        }
                    }

                    // Mini active toggle indicator
                    Box(
                        modifier = Modifier
                            .size(width = 34.dp, height = 19.dp)
                            .clip(CircleShape)
                            .background(p.toggleGreen)
                            .padding(2.dp),
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        Box(
                            modifier = Modifier
                                .size(15.dp)
                                .clip(CircleShape)
                                .background(Color.White)
                        )
                    }
                }

                // Mini slider / progress preview + 4 color swatches
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(8.dp)
                            .clip(CircleShape)
                            .background(p.sliderTrack)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.68f)
                                .height(8.dp)
                                .clip(CircleShape)
                                .background(p.sliderFill)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(p.bg, p.card, p.activePillBg, p.accentBlue).forEach { sw ->
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(sw)
                                    .border(0.8.dp, p.border, CircleShape)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Rich visual preview card for each Featured Designer UI Kit theme (Crest Slate + 8 uploaded kits).
 */
@Composable
fun DesignerThemeKitCard(
    preset: CrestColorPreset,
    selected: Boolean,
    isMaterial: Boolean,
    pureBlack: Boolean,
    glassGlossiness: Float = 0.75f,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = remember(preset, isMaterial, pureBlack, glassGlossiness) {
        resolveCrestPaletteForPreset(
            preset = preset,
            isMaterial = isMaterial,
            pureBlackDark = pureBlack,
            glassGlossiness = glassGlossiness
        )
    }
    val shape = RoundedCornerShape(16.dp)
    val outerBorderColor = if (selected) p.activePillBg else p.border.copy(alpha = 0.72f)

    Column(
        modifier = modifier
            .clip(shape)
            .background(
                if (preset.surfaceStyle == CrestSurfaceStyle.FROSTED_GLASS) {
                    Brush.linearGradient(listOf(Color(0xFF3A3533), Color(0xFF1D2028), Color(0xFF2F2A28)))
                } else {
                    p.ambientBackgroundBrush()
                }
            )
            .border(
                width = if (selected) 2.2.dp else 1.dp,
                color = outerBorderColor,
                shape = shape
            )
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        // Top mini UI Kit mockup block
        val miniCardShape = RoundedCornerShape(11.dp)
        val miniBorder = when (p.surfaceStyle) {
            CrestSurfaceStyle.FROSTED_GLASS -> BorderStroke(
                1.1.dp,
                Brush.linearGradient(listOf(Color.White.copy(alpha = 0.75f), Color.White.copy(alpha = 0.2f), Color(0xFFEADBC8).copy(alpha = 0.55f)))
            )
            CrestSurfaceStyle.LIQUID_GLASS -> BorderStroke(
                1.dp,
                Brush.linearGradient(listOf(Color.White, p.activePillBg.copy(alpha = 0.45f), p.accentBlue.copy(alpha = 0.55f)))
            )
            CrestSurfaceStyle.WIREFRAME_MATTE -> BorderStroke(1.1.dp, p.border.copy(alpha = 0.9f))
            CrestSurfaceStyle.NEUMORPHIC_SOFT -> BorderStroke(1.dp, Color.White.copy(alpha = 0.85f))
            else -> BorderStroke(0.9.dp, p.border.copy(alpha = 0.7f))
        }
        Surface(
            color = if (p.isGlass) p.card.copy(alpha = p.glassMetrics.inAppCardAlpha) else p.card,
            shape = miniCardShape,
            border = miniBorder,
            shadowElevation = if (p.isLight) 2.dp else 0.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Mini primary button pill
                    Box(
                        modifier = Modifier
                            .height(14.dp)
                            .width(46.dp)
                            .clip(CircleShape)
                            .background(p.activePillBg)
                    )
                    // Mini toggle
                    Box(
                        modifier = Modifier
                            .size(width = 24.dp, height = 13.dp)
                            .clip(CircleShape)
                            .background(p.toggleGreen)
                            .padding(1.5.dp),
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(Color.White)
                        )
                    }
                }

                // Mini slider bar
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(CircleShape)
                        .background(p.sliderTrack)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.62f)
                            .height(6.dp)
                            .clip(CircleShape)
                            .background(p.sliderFill)
                    )
                }

                // Mini palette swatch row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf(p.activePillBg, p.accentBlue, p.cardElevated, p.textPrimary).forEach { c ->
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(c)
                                .border(0.6.dp, p.border.copy(alpha = 0.65f), CircleShape)
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = p.surfaceStyle.badgeLabel,
                        color = p.textMuted,
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }

        // Title + active check row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = preset.displayName,
                    color = p.textPrimary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = preset.tagline.ifBlank { if (preset.isLight) "Light theme" else "Dark theme" },
                    color = p.textSecondary,
                    fontSize = 9.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Selected",
                    tint = p.activePillBg,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

/**
 * Compact 3-column tile for Classic & Developer palettes.
 */
@Composable
fun ClassicThemeSwatchTile(
    preset: CrestColorPreset,
    selected: Boolean,
    isMaterial: Boolean,
    pureBlack: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = remember(preset, isMaterial, pureBlack) {
        resolveCrestPaletteForPreset(
            preset = preset,
            isMaterial = isMaterial,
            pureBlackDark = pureBlack
        )
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(p.bg)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) p.activePillBg else p.border.copy(alpha = 0.55f),
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(8.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(24.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(p.card)
                .border(0.8.dp, p.border.copy(alpha = 0.5f), RoundedCornerShape(7.dp))
                .padding(horizontal = 6.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(p.activePillBg)
                )
                Box(
                    Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(p.activePillBg.copy(alpha = 0.42f))
                )
            }
        }
        Spacer(Modifier.height(5.dp))
        Text(
            text = preset.displayName,
            color = p.textPrimary,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Geometry style & AMOLED switch card embedded inside Customize -> App & Hub UI Themes.
 */
@Composable
fun AppThemeStyleOptionsCard(
    styleMode: CrestVisualStyle,
    pureBlack: Boolean,
    onSelectStyle: (CrestVisualStyle) -> Unit,
    onTogglePureBlack: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalCrestPalette.current
    CrestCard(modifier = modifier.fillMaxWidth()) {
        Text(
            text = "Corner & Surface Geometry",
            color = palette.textPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(7.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CrestVisualStyle.entries.forEach { st ->
                val active = styleMode == st
                CrestCard(
                    containerColor = if (active) palette.tabActiveBg else palette.cardElevated,
                    borderColor = if (active) palette.activePillBg else palette.border,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onSelectStyle(st) }
                ) {
                    Text(
                        text = st.label,
                        color = palette.textPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (st == CrestVisualStyle.CREST) "Crisp geometric cards" else "Softer rounded pills",
                        color = palette.textSecondary,
                        fontSize = 10.sp
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = "Pure Black AMOLED (Dark Themes)",
                    color = palette.textPrimary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "Replaces dark theme canvas with true #000000 black",
                    color = palette.textSecondary,
                    fontSize = 10.5.sp
                )
            }
            Switch(
                checked = pureBlack,
                onCheckedChange = onTogglePureBlack
            )
        }
    }
}

private val GLASS_PRESET_STOPS = listOf(
    0.60f to "0.6 Frost",
    0.70f to "0.7 Satin",
    0.80f to "0.8 Silky",
    0.90f to "0.9 Clear"
)

/**
 * YouTube-timeline-style interactive Glass Glossiness Control Bar (0.60 -> 0.90).
 * Appears automatically whenever a Glass theme (`Frosted Glass` or `Liquid Glass`) is selected
 * and dynamically controls both the Main App & Floating Dynamic Island Hub blur/transparency.
 */
@Composable
fun GlassGlossinessControlCard(
    glossiness: Float,
    isLightGlass: Boolean,
    onGlossinessChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalCrestPalette.current
    val clamped = glossiness.coerceIn(0.60f, 0.90f)
    val metrics = remember(clamped) { resolveGlassMetrics(clamped) }
    val fraction = ((clamped - 0.60f) / 0.30f).coerceIn(0f, 1f)
    val levelLabel = when {
        clamped < 0.65f -> "Heavy Frosted"
        clamped < 0.75f -> "Balanced Satin"
        clamped < 0.85f -> "Silky Translucent"
        else -> "Crystal Clear"
    }

    var trackWidthPx by remember { mutableIntStateOf(1) }
    val density = LocalDensity.current

    CrestCard(modifier = modifier.fillMaxWidth()) {
        // Header: title + live glossiness badge
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(palette.activePillBg.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = palette.activePillBg,
                        modifier = Modifier.size(14.dp)
                    )
                }
                Column {
                    Text(
                        text = "Glass Glossiness Control",
                        color = palette.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Slide to adjust frost & clarity for App + Floating Island",
                        color = palette.textSecondary,
                        fontSize = 10.sp
                    )
                }
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(palette.activePillBg)
                    .padding(horizontal = 9.dp, vertical = 3.dp)
            ) {
                Text(
                    text = String.format(Locale.US, "%.2f • %s", clamped, levelLabel),
                    color = palette.activePillFg,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        // Live 3D Orbs + Real GPU-Blurred Glass Pane Demo (matches 0.6 -> 0.9 reference strip)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(78.dp)
                .clip(RoundedCornerShape(14.dp))
                .border(1.dp, palette.border.copy(alpha = 0.55f), RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center
        ) {
            // Crisp underlying studio spheres (blurred live according to glossiness!)
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .blur((metrics.backdropBlurDp * 0.55f).dp)
            ) {
                val w = size.width
                val h = size.height
                drawRect(
                    brush = Brush.linearGradient(
                        colors = if (isLightGlass) {
                            listOf(Color(0xFFEDE8F8), Color(0xFFDCEBF9), Color(0xFFF3E6EE))
                        } else {
                            listOf(Color(0xFFE7DFD6), Color(0xFFD6CBC0), Color(0xFFCBBFAF))
                        }
                    )
                )
                val spheres = listOf(
                    Triple(Offset(w * 0.14f, h * 0.25f), h * 0.34f, Color(0xFF393A42)),
                    Triple(Offset(w * 0.34f, h * 0.72f), h * 0.42f, Color(0xFF282930)),
                    Triple(Offset(w * 0.58f, h * 0.28f), h * 0.38f, Color(0xFF3D3E48)),
                    Triple(Offset(w * 0.80f, h * 0.68f), h * 0.46f, Color(0xFF25262E)),
                    Triple(Offset(w * 0.92f, h * 0.22f), h * 0.26f, Color(0xFF4B4D58))
                )
                spheres.forEach { (c, r, col) ->
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0xFF7B7D8A), col, Color(0xFF14151A)),
                            center = Offset(c.x - r * 0.28f, c.y - r * 0.28f),
                            radius = r * 1.25f
                        ),
                        radius = r,
                        center = c
                    )
                }
            }

            // Frosted Glass Pane floating over the spheres
            val glassPaneShape = RoundedCornerShape(12.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.76f)
                    .height(54.dp)
                    .clip(glassPaneShape)
                    .background(
                        if (isLightGlass) {
                            Brush.linearGradient(
                                listOf(
                                    Color.White.copy(alpha = metrics.overlayBgAlpha),
                                    Color(0xFFE6ECFA).copy(alpha = metrics.overlayBgAlpha * 0.92f)
                                )
                            )
                        } else {
                            Brush.linearGradient(
                                listOf(
                                    Color(0xFF2A2B31).copy(alpha = metrics.overlayBgAlpha * 0.92f),
                                    Color(0xFF181A20).copy(alpha = metrics.overlayBgAlpha * 0.84f)
                                )
                            )
                        }
                    )
                    .border(
                        width = 1.25.dp,
                        brush = Brush.linearGradient(
                            listOf(
                                Color.White.copy(alpha = metrics.rimHighlightAlpha),
                                Color.White.copy(alpha = metrics.rimHighlightAlpha * 0.25f),
                                Color.White.copy(alpha = metrics.rimHighlightAlpha * 0.85f)
                            )
                        ),
                        shape = glassPaneShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = String.format(Locale.US, "GLOSSINESS = %.2f", clamped),
                    color = if (isLightGlass) Color(0xFF141724) else Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        // YouTube-style continuous draggable Timeline Scrubber Bar (0.60 -> 0.90)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .onSizeChanged { trackWidthPx = it.width.coerceAtLeast(1) }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val f = (offset.x / trackWidthPx.toFloat()).coerceIn(0f, 1f)
                        val raw = 0.60f + f * 0.30f
                        val snapped = (raw * 100f).roundToInt() / 100f
                        onGlossinessChange(snapped.coerceIn(0.60f, 0.90f))
                    }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        val f = (change.position.x / trackWidthPx.toFloat()).coerceIn(0f, 1f)
                        val raw = 0.60f + f * 0.30f
                        val snapped = (raw * 100f).roundToInt() / 100f
                        onGlossinessChange(snapped.coerceIn(0.60f, 0.90f))
                    }
                },
            contentAlignment = Alignment.CenterStart
        ) {
            // Track background
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(CircleShape)
                    .background(palette.sliderTrack)
            ) {
                // Active filled progress timeline
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction.coerceIn(0.02f, 1f))
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(
                            Brush.horizontalGradient(
                                listOf(palette.accentBlue, palette.activePillBg)
                            )
                        )
                )
            }

            // 4 Milestone tick dots on timeline (0.6, 0.7, 0.8, 0.9)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                GLASS_PRESET_STOPS.forEach { (stopVal, _) ->
                    val passed = clamped >= stopVal - 0.005f
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(
                                if (passed) Color.White.copy(alpha = 0.92f)
                                else palette.textMuted.copy(alpha = 0.45f)
                            )
                    )
                }
            }

            // Draggable glowing YouTube-style scrubber thumb
            val thumbSizePx = with(density) { 20.dp.toPx() }
            val thumbX = ((trackWidthPx - thumbSizePx) * fraction).roundToInt().coerceAtLeast(0)
            Box(
                modifier = Modifier
                    .offset { IntOffset(thumbX, 0) }
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .border(2.5.dp, palette.activePillBg, CircleShape)
            )
        }

        Spacer(Modifier.height(6.dp))

        // 4 Quick-Tap Milestone Chips (0.6, 0.7, 0.8, 0.9)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            GLASS_PRESET_STOPS.forEach { (stopVal, stopLabel) ->
                val isSelected = abs(clamped - stopVal) <= 0.03f
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSelected) palette.activePillBg else palette.cardElevated)
                        .border(
                            width = 1.dp,
                            color = if (isSelected) palette.activePillBg else palette.border.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(10.dp)
                        )
                        .clickable { onGlossinessChange(stopVal) }
                        .padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stopLabel,
                        color = if (isSelected) palette.activePillFg else palette.textPrimary,
                        fontSize = 10.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
