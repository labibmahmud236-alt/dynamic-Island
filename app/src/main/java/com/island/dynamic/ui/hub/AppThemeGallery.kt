package com.island.dynamic.ui.hub

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.island.dynamic.domain.model.CrestColorPreset
import com.island.dynamic.domain.model.CrestSurfaceStyle
import com.island.dynamic.domain.model.CrestVisualStyle

/**
 * Live preview banner shown at the top of Customize -> App & Hub UI Themes.
 * Demonstrates how both the Main App and Floating Dynamic Island Hub look in the active theme.
 */
@Composable
fun AppThemeLivePreviewCard(
    activePreset: CrestColorPreset,
    styleMode: CrestVisualStyle,
    pureBlack: Boolean,
    modifier: Modifier = Modifier
) {
    val p = remember(activePreset, styleMode, pureBlack) {
        resolveCrestPaletteForPreset(
            preset = activePreset,
            isMaterial = styleMode == CrestVisualStyle.MATERIAL,
            pureBlackDark = pureBlack
        )
    }
    val outerShape = RoundedCornerShape(22.dp)
    val outerBorder = when (p.surfaceStyle) {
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
    val shape = RoundedCornerShape(16.dp)
    val outerBorderColor = if (selected) p.activePillBg else p.border.copy(alpha = 0.72f)

    Column(
        modifier = modifier
            .clip(shape)
            .background(p.ambientBackgroundBrush())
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
            CrestSurfaceStyle.LIQUID_GLASS -> BorderStroke(
                1.dp,
                Brush.linearGradient(listOf(Color.White, p.activePillBg.copy(alpha = 0.45f), p.accentBlue.copy(alpha = 0.55f)))
            )
            CrestSurfaceStyle.WIREFRAME_MATTE -> BorderStroke(1.1.dp, p.border.copy(alpha = 0.9f))
            CrestSurfaceStyle.NEUMORPHIC_SOFT -> BorderStroke(1.dp, Color.White.copy(alpha = 0.85f))
            else -> BorderStroke(0.9.dp, p.border.copy(alpha = 0.7f))
        }
        Surface(
            color = p.card,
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
