package com.island.dynamic.overlay

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.island.dynamic.domain.model.IslandSettings
import com.island.dynamic.domain.model.IslandThemeStyle
import kotlin.math.cos
import kotlin.math.sin

@Immutable
data class ResolvedIslandVisuals(
    val containerBrush: Brush,
    val contentColor: Color,
    val secondaryTextColor: Color,
    val accentColor: Color,
    val borderBrush: Brush?,
    val borderWidth: Dp,
    val glowColor: Color?
)

@Composable
fun rememberResolvedIslandVisuals(
    settings: IslandSettings,
    dynamicAccentArgb: Long?
): ResolvedIslandVisuals {
    val accent = dynamicAccentArgb?.let { Color(it.toInt()) } ?: Color(0xFF5EEAD4)

    return when (settings.themeStyle) {
        IslandThemeStyle.CLASSIC_BLACK -> ResolvedIslandVisuals(
            containerBrush = Brush.verticalGradient(listOf(Color(0xFF000000), Color(0xFF050507))),
            contentColor = Color.White,
            secondaryTextColor = Color(0xFFB8C1CC),
            accentColor = accent,
            borderBrush = Brush.linearGradient(listOf(Color(0x28FFFFFF), Color(0x10FFFFFF))),
            borderWidth = 0.75.dp,
            glowColor = null
        )

        IslandThemeStyle.PURE_WHITE -> ResolvedIslandVisuals(
            containerBrush = Brush.verticalGradient(listOf(Color(0xFFFFFFFF), Color(0xFFF3F5F8))),
            contentColor = Color(0xFF0B1120),
            secondaryTextColor = Color(0xFF475569),
            accentColor = Color(0xFF0284C7),
            borderBrush = Brush.linearGradient(listOf(Color(0x220F172A), Color(0x120F172A))),
            borderWidth = 1.dp,
            glowColor = null
        )

        IslandThemeStyle.CUSTOM_SOLID -> {
            val base = Color(settings.customSolidColorArgb.toInt())
            val isLight = base.luminance() > 0.52f
            ResolvedIslandVisuals(
                containerBrush = Brush.verticalGradient(listOf(base, base)),
                contentColor = if (isLight) Color(0xFF0B1120) else Color.White,
                secondaryTextColor = if (isLight) Color(0xFF334155) else Color(0xFFCBD5E1),
                accentColor = accent,
                borderBrush = Brush.linearGradient(listOf(Color(0x2AFFFFFF), Color(0x14FFFFFF))),
                borderWidth = 0.8.dp,
                glowColor = null
            )
        }

        IslandThemeStyle.BLACK_WHITE_STROKE -> ResolvedIslandVisuals(
            containerBrush = Brush.verticalGradient(listOf(Color.Black, Color.Black)),
            contentColor = Color.White,
            secondaryTextColor = Color(0xFFCBD5E1),
            accentColor = accent,
            borderBrush = Brush.linearGradient(listOf(Color(0xEEFFFFFF), Color(0x99FFFFFF))),
            borderWidth = 1.25.dp,
            glowColor = null
        )

        IslandThemeStyle.GRADIENT_STROKE -> {
            val transition = rememberInfiniteTransition(label = "island_border_anim")
            val animAngle by transition.animateFloat(
                initialValue = 0f,
                targetValue = 360f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 4200, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "gradient_angle"
            )
            val start = Color(settings.gradientStartColorArgb.toInt())
            val end = Color(settings.gradientEndColorArgb.toInt())
            val rad = Math.toRadians(animAngle.toDouble())
            val dx = (cos(rad) * 240f).toFloat()
            val dy = (sin(rad) * 240f).toFloat()
            ResolvedIslandVisuals(
                containerBrush = Brush.verticalGradient(listOf(Color(0xFF020305), Color.Black)),
                contentColor = Color.White,
                secondaryTextColor = Color(0xFFCBD5E1),
                accentColor = start,
                borderBrush = Brush.linearGradient(
                    colors = listOf(start, end, start),
                    start = Offset(120f - dx, 40f - dy),
                    end = Offset(120f + dx, 40f + dy)
                ),
                borderWidth = 1.8.dp,
                glowColor = null
            )
        }

        IslandThemeStyle.GLOW_NEON -> {
            val neon = Color(settings.neonGlowColorArgb.toInt())
            ResolvedIslandVisuals(
                containerBrush = Brush.verticalGradient(listOf(Color(0xFF03050A), Color.Black)),
                contentColor = Color.White,
                secondaryTextColor = Color(0xFFD1FAE5),
                accentColor = neon,
                borderBrush = Brush.linearGradient(listOf(neon, neon.copy(alpha = 0.7f))),
                borderWidth = 1.6.dp,
                glowColor = neon.copy(alpha = 0.45f)
            )
        }

        IslandThemeStyle.GLASS_BLUR -> ResolvedIslandVisuals(
            containerBrush = Brush.verticalGradient(
                listOf(Color(0xCC1B2434), Color(0xDC0B101B))
            ),
            contentColor = Color.White,
            secondaryTextColor = Color(0xFFD1D5DB),
            accentColor = accent,
            borderBrush = Brush.verticalGradient(
                listOf(Color(0x66FFFFFF), Color(0x18FFFFFF))
            ),
            borderWidth = 1.dp,
            glowColor = Color(0x2293C5FD)
        )

        IslandThemeStyle.AMOLED_ADAPTIVE -> ResolvedIslandVisuals(
            containerBrush = Brush.radialGradient(
                colors = listOf(accent.copy(alpha = 0.16f), Color.Black),
                radius = 460f
            ),
            contentColor = Color.White,
            secondaryTextColor = Color(0xFFCBD5E1),
            accentColor = accent,
            borderBrush = Brush.linearGradient(listOf(accent.copy(alpha = 0.55f), Color(0x18FFFFFF))),
            borderWidth = 1.dp,
            glowColor = null
        )

        IslandThemeStyle.MATERIAL_YOU -> {
            val cs = MaterialTheme.colorScheme
            val container = cs.surfaceContainerHighest
            val isLight = container.luminance() > 0.52f
            ResolvedIslandVisuals(
                containerBrush = Brush.verticalGradient(listOf(container, cs.surfaceContainerHigh)),
                contentColor = if (isLight) Color(0xFF0F172A) else cs.onSurface,
                secondaryTextColor = cs.onSurfaceVariant,
                accentColor = cs.primary,
                borderBrush = Brush.linearGradient(listOf(cs.outlineVariant, cs.primary.copy(alpha = 0.4f))),
                borderWidth = 1.dp,
                glowColor = null
            )
        }
    }
}

fun Modifier.islandVisualDecor(
    visuals: ResolvedIslandVisuals,
    cornerRadius: Dp
): Modifier {
    val shape = RoundedCornerShape(cornerRadius)
    val glowMod = if (visuals.glowColor != null) {
        this.drawBehind {
            val r = cornerRadius.toPx()
            drawRoundRect(
                color = visuals.glowColor,
                cornerRadius = CornerRadius(r, r),
                style = Stroke(width = 7.dp.toPx())
            )
        }
    } else {
        this
    }
    return glowMod
        .clip(shape)
        .background(visuals.containerBrush, shape)
        .then(
            if (visuals.borderBrush != null) {
                Modifier.border(visuals.borderWidth, visuals.borderBrush, shape)
            } else {
                Modifier
            }
        )
}

@Composable
fun AudioVisualizerBars(
    isPlaying: Boolean,
    tint: Color,
    modifier: Modifier = Modifier,
    barCount: Int = 4,
    maxHeight: Dp = 14.dp
) {
    val phases = if (isPlaying) {
        val transition = rememberInfiniteTransition(label = "audio_bars")
        val p1 by transition.animateFloat(
            initialValue = 0.25f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(420), RepeatMode.Reverse),
            label = "b1"
        )
        val p2 by transition.animateFloat(
            initialValue = 0.9f,
            targetValue = 0.3f,
            animationSpec = infiniteRepeatable(tween(520), RepeatMode.Reverse),
            label = "b2"
        )
        val p3 by transition.animateFloat(
            initialValue = 0.35f,
            targetValue = 0.95f,
            animationSpec = infiniteRepeatable(tween(360), RepeatMode.Reverse),
            label = "b3"
        )
        val p4 by transition.animateFloat(
            initialValue = 0.75f,
            targetValue = 0.25f,
            animationSpec = infiniteRepeatable(tween(480), RepeatMode.Reverse),
            label = "b4"
        )
        listOf(p1, p2, p3, p4)
    } else {
        listOf(0.28f, 0.28f, 0.28f, 0.28f)
    }

    Row(
        modifier = modifier.height(maxHeight),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (i in 0 until barCount) {
            val hFactor = phases[i % phases.size]
            Box(
                modifier = Modifier
                    .width(2.5.dp)
                    .height(maxHeight * hFactor)
                    .clip(CircleShape)
                    .background(tint)
            )
        }
    }
}

@Composable
fun ChargingRingBadge(
    batteryPercent: Int,
    isFastCharging: Boolean,
    size: Dp = 44.dp
) {
    val ringColor = if (isFastCharging) Color(0xFF38BDF8) else Color(0xFF22C55E)
    Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = 4.dp.toPx()
            drawArc(
                color = ringColor.copy(alpha = 0.2f),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            drawArc(
                color = ringColor,
                startAngle = -90f,
                sweepAngle = (batteryPercent.coerceIn(0, 100) / 100f) * 360f,
                useCenter = false,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
        }
    }
}
