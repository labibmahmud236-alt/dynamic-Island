package com.island.dynamic.ui.hub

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
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.island.dynamic.R
import com.island.dynamic.core.util.Formatters
import com.island.dynamic.domain.model.ChargingAnimationStyle
import com.island.dynamic.overlay.AudioVisualizerBars
import com.island.dynamic.overlay.ChargingAnimationOrb
import com.island.dynamic.overlay.IridescentGlassChargingCapsule
import com.island.dynamic.overlay.chargingStyleAccentColor
import kotlin.math.roundToInt

/**
 * Interactive Split-Island + Spotlight live preview playground for Charging Bubble Animations.
 * Lets users scrub a test battery percentage (5%-100%) and watch waves, rings, and bubbles animate live.
 */
@Composable
fun ChargingAnimationLivePlayground(
    selectedStyle: ChargingAnimationStyle,
    previewPercent: Int,
    onPreviewPercentChange: (Int) -> Unit,
    useBanglaNumerals: Boolean,
    reducedMotion: Boolean,
    palette: CrestPalette,
    onTestOnLiveIsland: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = chargingStyleAccentColor(selectedStyle, isFastCharging = true)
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
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Mock top status bar strip showing either the Full-Pill Iridescent Capsule OR Split Dynamic Island + Circular Bubble
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0xFF151921), Color(0xFF0C0F14))
                        )
                    )
                    .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 12.dp, vertical = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                if (selectedStyle.isFullPillStyle) {
                    IridescentGlassChargingCapsule(
                        batteryPercent = previewPercent,
                        cornerRadius = 21.dp,
                        outerGlowPadding = 6.dp,
                        useBanglaNumerals = useBanglaNumerals,
                        reducedMotion = reducedMotion,
                        showCenterPercent = true,
                        modifier = Modifier.size(width = 168.dp, height = 50.dp)
                    )
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Main Dynamic Island pill (mock media playing so the split circular bubble appears beside it)
                        Row(
                            modifier = Modifier
                                .size(width = 124.dp, height = 38.dp)
                                .clip(RoundedCornerShape(19.dp))
                                .background(Color(0xFF050608))
                                .border(
                                    width = 1.dp,
                                    brush = Brush.linearGradient(
                                        listOf(
                                            Color(0xFFF59E0B).copy(alpha = 0.7f),
                                            Color(0xFF38BDF8).copy(alpha = 0.4f),
                                            Color(0xFFF59E0B).copy(alpha = 0.7f)
                                        )
                                    ),
                                    shape = RoundedCornerShape(19.dp)
                                )
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(
                                        Brush.linearGradient(
                                            listOf(Color(0xFFF97316), Color(0xFF7C3AED))
                                        )
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MusicNote,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                            AudioVisualizerBars(
                                isPlaying = !reducedMotion,
                                tint = Color(0xFFF59E0B),
                                barCount = 4,
                                maxHeight = 14.dp
                            )
                        }

                        // Circular Charging Bubble right beside the pill (exact split-island position)
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .then(
                                    if (selectedStyle == ChargingAnimationStyle.CLASSIC_BOLT) {
                                        Modifier
                                            .background(Color(0xFF050608))
                                            .border(1.dp, Color(0xFFF59E0B).copy(alpha = 0.65f), CircleShape)
                                    } else {
                                        Modifier
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            ChargingAnimationOrb(
                                style = selectedStyle,
                                batteryPercent = previewPercent,
                                isFastCharging = true,
                                size = 38.dp,
                                useBanglaNumerals = useBanglaNumerals,
                                reducedMotion = reducedMotion,
                                showPercentText = true,
                                classicBoltTint = Color(0xFFF59E0B)
                            )
                        }
                    }
                }
            }

            // Magnified Spotlight Orb / Capsule + Selected Style Metadata + Live Test Button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(
                            width = if (selectedStyle.isFullPillStyle) 128.dp else 84.dp,
                            height = 84.dp
                        )
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(0xFF0B0E14))
                        .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(20.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    if (selectedStyle.isFullPillStyle) {
                        IridescentGlassChargingCapsule(
                            batteryPercent = previewPercent,
                            cornerRadius = 21.dp,
                            outerGlowPadding = 6.dp,
                            useBanglaNumerals = useBanglaNumerals,
                            reducedMotion = reducedMotion,
                            showCenterPercent = true,
                            modifier = Modifier.size(width = 116.dp, height = 52.dp)
                        )
                    } else {
                        ChargingAnimationOrb(
                            style = selectedStyle,
                            batteryPercent = previewPercent,
                            isFastCharging = true,
                            size = 70.dp,
                            useBanglaNumerals = useBanglaNumerals,
                            reducedMotion = reducedMotion,
                            showPercentText = true
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Bolt,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = selectedStyle.displayName,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = palette.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = selectedStyle.subtitle,
                        fontSize = 11.5.sp,
                        color = palette.textSecondary,
                        lineHeight = 15.sp
                    )
                    Spacer(Modifier.height(2.dp))
                    FilledTonalButton(
                        onClick = onTestOnLiveIsland,
                        modifier = Modifier.height(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.charging_anim_test_live),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            // Interactive Battery Level Scrubber so users can test water/liquid/ring fill levels live
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.charging_anim_preview_level),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary
                    )
                    Text(
                        text = Formatters.toBanglaNumeralsIfNeeded("$previewPercent%", useBanglaNumerals),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = accent
                    )
                }
                Slider(
                    value = previewPercent.toFloat(),
                    onValueChange = { v -> onPreviewPercentChange(v.roundToInt().coerceIn(5, 100)) },
                    valueRange = 5f..100f
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(20, 50, 80, 100).forEach { pct ->
                        FilterChip(
                            selected = previewPercent == pct,
                            onClick = { onPreviewPercentChange(pct) },
                            label = {
                                Text(
                                    text = Formatters.toBanglaNumeralsIfNeeded("$pct%", useBanglaNumerals),
                                    fontSize = 11.sp
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}

/**
 * Individual selectable live-animated style card for the Charging Bubble Animations gallery.
 */
@Composable
fun ChargingAnimationStyleCard(
    style: ChargingAnimationStyle,
    selected: Boolean,
    previewPercent: Int,
    useBanglaNumerals: Boolean,
    reducedMotion: Boolean,
    palette: CrestPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = chargingStyleAccentColor(style, isFastCharging = true)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(
                if (selected) accent.copy(alpha = 0.13f) else palette.card
            )
            .border(
                width = if (selected) 1.75.dp else 1.dp,
                color = if (selected) accent else palette.border.copy(alpha = 0.55f),
                shape = RoundedCornerShape(18.dp)
            )
            .clickable(onClick = onClick)
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(82.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF0A0D12)),
            contentAlignment = Alignment.Center
        ) {
            if (style.isFullPillStyle) {
                IridescentGlassChargingCapsule(
                    batteryPercent = previewPercent,
                    cornerRadius = 19.dp,
                    outerGlowPadding = 5.dp,
                    useBanglaNumerals = useBanglaNumerals,
                    reducedMotion = reducedMotion,
                    showCenterPercent = true,
                    modifier = Modifier.size(width = 122.dp, height = 46.dp)
                )
                Text(
                    text = stringResource(R.string.charging_anim_full_pill_badge),
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(accent.copy(alpha = 0.30f))
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                )
            } else {
                ChargingAnimationOrb(
                    style = style,
                    batteryPercent = previewPercent,
                    isFastCharging = true,
                    size = 64.dp,
                    useBanglaNumerals = useBanglaNumerals,
                    reducedMotion = reducedMotion,
                    showPercentText = true
                )
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(18.dp)
                )
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = style.displayName,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                color = if (selected) MaterialTheme.colorScheme.primary else palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
            Text(
                text = style.subtitle,
                fontSize = 10.sp,
                lineHeight = 13.sp,
                color = palette.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}
