package com.island.dynamic.ui.hub

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.island.dynamic.domain.model.HubIconStyle
import com.island.dynamic.domain.model.HubToolId
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Shared 0..1 master animation clock for all animated icons inside a dock bar or gallery card
 * so dozens of icons animate smoothly at 60 FPS off ONE single [rememberInfiniteTransition].
 * A negative value (`-1f`) means no ancestor clock was provided.
 */
val LocalHubAnimClock = compositionLocalOf { -1f }

@Composable
fun ProvideHubIconAnimationClock(
    enabled: Boolean,
    reducedMotion: Boolean = false,
    content: @Composable () -> Unit
) {
    if (!enabled || reducedMotion) {
        CompositionLocalProvider(LocalHubAnimClock provides 0.25f, content = content)
        return
    }
    val infinite = rememberInfiniteTransition(label = "hub_icon_master_clock")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "hub_icon_phase"
    )
    CompositionLocalProvider(LocalHubAnimClock provides phase, content = content)
}

internal enum class AnimatedBadgeStyle {
    NONE,
    FROSTED_GLASS_TILE,
    DARK_NEON_CAPSULE,
    SOFT_PASTEL_PILL
}

internal data class AnimatedIconThemeSpec(
    val primaryOnLight: Color,
    val primaryOnDark: Color,
    val accentOnLight: Color,
    val accentOnDark: Color,
    val glowColor: Color,
    val hasNeonGlow: Boolean = false,
    val hasOrbitArc: Boolean = false,
    val badgeStyle: AnimatedBadgeStyle = AnimatedBadgeStyle.NONE,
    val badgeFillLight: Color = Color.Transparent,
    val badgeFillDark: Color = Color.Transparent,
    val badgeBorder: Color = Color.Transparent,
    val previewBg: Color = Color(0xFF141820)
)

private val RAINBOW_ANIM_ACCENTS = listOf(
    Color(0xFF06B6D4) to Color(0xFF22D3EE), // Cyan
    Color(0xFFEC4899) to Color(0xFFF472B6), // Pink
    Color(0xFF10B981) to Color(0xFF34D399), // Emerald
    Color(0xFFF59E0B) to Color(0xFFFBBF24), // Amber
    Color(0xFF8B5CF6) to Color(0xFFA78BFA), // Violet
    Color(0xFFF43F5E) to Color(0xFFFB7185), // Rose
    Color(0xFF3B82F6) to Color(0xFF60A5FA), // Azure
    Color(0xFF14B8A6) to Color(0xFF2DD4BF)  // Teal
)

internal fun resolveAnimatedIconTheme(
    style: HubIconStyle,
    tool: HubToolId?
): AnimatedIconThemeSpec {
    val toolIdx = (tool?.ordinal ?: 7) % RAINBOW_ANIM_ACCENTS.size
    val (rainLight, rainDark) = RAINBOW_ANIM_ACCENTS[toolIdx]

    return when (style) {
        // Direct match to Video 1 ("500 Animated Icons"): deep slate ink + vivid living teal-mint
        HubIconStyle.ANIM_TEAL_DUOTONE -> AnimatedIconThemeSpec(
            primaryOnLight = Color(0xFF16202E),
            primaryOnDark = Color(0xFFF1F5F9),
            accentOnLight = Color(0xFF0D9488),
            accentOnDark = Color(0xFF2DD4BF),
            glowColor = Color(0xFF14B8A6),
            previewBg = Color(0xFFF4F7F9)
        )
        // Direct match to Video 2 ("UI Action 200 Animated Icons"): pure sleek monochrome + sweeping arc
        HubIconStyle.ANIM_MONO_STROKE -> AnimatedIconThemeSpec(
            primaryOnLight = Color(0xFF111827),
            primaryOnDark = Color(0xFFFFFFFF),
            accentOnLight = Color(0xFF475569),
            accentOnDark = Color(0xFFD1D5DB),
            glowColor = Color(0xFFFFFFFF),
            hasOrbitArc = true,
            previewBg = Color(0xFF060709)
        )
        HubIconStyle.ANIM_CRIMSON_PULSE -> AnimatedIconThemeSpec(
            primaryOnLight = Color(0xFF1F1622),
            primaryOnDark = Color(0xFFFFF1F2),
            accentOnLight = Color(0xFFE11D48),
            accentOnDark = Color(0xFFFB7185),
            glowColor = Color(0xFFF43F5E),
            hasNeonGlow = true,
            previewBg = Color(0xFF140D13)
        )
        HubIconStyle.ANIM_CYBER_CYAN -> AnimatedIconThemeSpec(
            primaryOnLight = Color(0xFF0F2942),
            primaryOnDark = Color(0xFFE0F7FF),
            accentOnLight = Color(0xFF0284C7),
            accentOnDark = Color(0xFF22D3EE),
            glowColor = Color(0xFF06B6D4),
            hasNeonGlow = true,
            previewBg = Color(0xFF09131C)
        )
        HubIconStyle.ANIM_SOLAR_AMBER -> AnimatedIconThemeSpec(
            primaryOnLight = Color(0xFF271B0E),
            primaryOnDark = Color(0xFFFFFBEB),
            accentOnLight = Color(0xFFD97706),
            accentOnDark = Color(0xFFFBBF24),
            glowColor = Color(0xFFF59E0B),
            hasNeonGlow = true,
            previewBg = Color(0xFF17130C)
        )
        HubIconStyle.ANIM_VIOLET_ORBIT -> AnimatedIconThemeSpec(
            primaryOnLight = Color(0xFF1E1B4B),
            primaryOnDark = Color(0xFFF3E8FF),
            accentOnLight = Color(0xFF7C3AED),
            accentOnDark = Color(0xFFC084FC),
            glowColor = Color(0xFFA855F7),
            hasNeonGlow = true,
            hasOrbitArc = true,
            previewBg = Color(0xFF110D1D)
        )
        HubIconStyle.ANIM_EMERALD_MATRIX -> AnimatedIconThemeSpec(
            primaryOnLight = Color(0xFF0D2818),
            primaryOnDark = Color(0xFFECFDF5),
            accentOnLight = Color(0xFF059669),
            accentOnDark = Color(0xFF34D399),
            glowColor = Color(0xFF10B981),
            hasNeonGlow = true,
            previewBg = Color(0xFF081611)
        )
        HubIconStyle.ANIM_ROSE_QUARTZ -> AnimatedIconThemeSpec(
            primaryOnLight = Color(0xFF3B1528),
            primaryOnDark = Color(0xFFFFF0F6),
            accentOnLight = Color(0xFFDB2777),
            accentOnDark = Color(0xFFF472B6),
            glowColor = Color(0xFFEC4899),
            hasNeonGlow = true,
            previewBg = Color(0xFFFDF2F8)
        )
        HubIconStyle.ANIM_RAINBOW_PRISM -> AnimatedIconThemeSpec(
            primaryOnLight = Color(0xFF1E293B),
            primaryOnDark = Color(0xFFF8FAFC),
            accentOnLight = rainLight,
            accentOnDark = rainDark,
            glowColor = rainDark,
            hasNeonGlow = true,
            previewBg = Color(0xFF12151E)
        )
        HubIconStyle.ANIM_GLASS_BADGE -> AnimatedIconThemeSpec(
            primaryOnLight = Color(0xFF1E293B),
            primaryOnDark = Color(0xFFFFFFFF),
            accentOnLight = rainLight,
            accentOnDark = rainDark,
            glowColor = rainDark,
            badgeStyle = AnimatedBadgeStyle.FROSTED_GLASS_TILE,
            badgeFillLight = Color(0xD6FFFFFF),
            badgeFillDark = Color(0x36FFFFFF),
            badgeBorder = Color(0x70FFFFFF),
            previewBg = Color(0xFF1B2336)
        )
        HubIconStyle.ANIM_NEON_CAPSULE -> AnimatedIconThemeSpec(
            primaryOnLight = Color(0xFFF8FAFC),
            primaryOnDark = Color(0xFFF8FAFC),
            accentOnLight = rainDark,
            accentOnDark = rainDark,
            glowColor = rainDark,
            hasNeonGlow = true,
            badgeStyle = AnimatedBadgeStyle.DARK_NEON_CAPSULE,
            badgeFillLight = Color(0xFF11131A),
            badgeFillDark = Color(0xFF0D0F16),
            badgeBorder = rainDark.copy(alpha = 0.65f),
            previewBg = Color(0xFF090A0F)
        )
        HubIconStyle.ANIM_OCEAN_WAVE -> AnimatedIconThemeSpec(
            primaryOnLight = Color(0xFF0C2442),
            primaryOnDark = Color(0xFFE0F2FE),
            accentOnLight = Color(0xFF0284C7),
            accentOnDark = Color(0xFF38BDF8),
            glowColor = Color(0xFF0EA5E9),
            previewBg = Color(0xFFF0F9FF)
        )
        HubIconStyle.ANIM_SAKURA_PASTEL -> AnimatedIconThemeSpec(
            primaryOnLight = Color(0xFF3F1D38),
            primaryOnDark = Color(0xFF3F1D38),
            accentOnLight = Color(0xFFEC4899),
            accentOnDark = Color(0xFFEC4899),
            glowColor = Color(0xFFF472B6),
            badgeStyle = AnimatedBadgeStyle.SOFT_PASTEL_PILL,
            badgeFillLight = Color(0xFFFCE7F3),
            badgeFillDark = Color(0xFFFDF2F8),
            badgeBorder = Color(0xFFF9A8D4),
            previewBg = Color(0xFFFFF5F9)
        )
        HubIconStyle.ANIM_CHAMPAGNE_LUXE -> AnimatedIconThemeSpec(
            primaryOnLight = Color(0xFF2B241A),
            primaryOnDark = Color(0xFFF5ECD9),
            accentOnLight = Color(0xFFB47B34),
            accentOnDark = Color(0xFFEDE0C4),
            glowColor = Color(0xFFEDE0C4),
            hasNeonGlow = true,
            previewBg = Color(0xFF1E2225)
        )
        else -> AnimatedIconThemeSpec(
            primaryOnLight = Color(0xFF16202E),
            primaryOnDark = Color(0xFFF1F5F9),
            accentOnLight = Color(0xFF0D9488),
            accentOnDark = Color(0xFF2DD4BF),
            glowColor = Color(0xFF14B8A6),
            previewBg = Color(0xFF161A22)
        )
    }
}

/**
 * Renders a crisp, custom-crafted procedural 60 FPS animated icon for any of the 35 [HubToolId]s
 * (or the Settings gear when [tool] is null) in one of the 14 animated [HubIconStyle] themes.
 */
@Composable
fun AnimatedHubIcon(
    tool: HubToolId?,
    iconStyle: HubIconStyle,
    isSelected: Boolean,
    barIsLight: Boolean,
    size: Dp = 20.dp,
    reducedMotion: Boolean = false,
    modifier: Modifier = Modifier
) {
    val inheritedClock = LocalHubAnimClock.current
    val masterPhase: Float = if (reducedMotion) {
        0.25f
    } else if (inheritedClock >= 0f) {
        inheritedClock
    } else {
        val infinite = rememberInfiniteTransition(label = "single_anim_ic")
        val local by infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2400, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "single_anim_phase"
        )
        local
    }

    val theme = resolveAnimatedIconTheme(iconStyle, tool)
    val usesForcedDarkBadge = theme.badgeStyle == AnimatedBadgeStyle.DARK_NEON_CAPSULE
    val usesForcedLightBadge = theme.badgeStyle == AnimatedBadgeStyle.SOFT_PASTEL_PILL
    val effectiveOnLight = when {
        usesForcedDarkBadge -> false
        usesForcedLightBadge -> true
        else -> barIsLight
    }

    val primaryColor = if (effectiveOnLight) theme.primaryOnLight else theme.primaryOnDark
    val accentColor = if (effectiveOnLight) theme.accentOnLight else theme.accentOnDark

    // Stagger phase per tool so adjacent dock icons breathe organically instead of robotically
    val offset = ((tool?.ordinal ?: 11) * 0.137f) % 1f
    val rawPhase = (masterPhase + offset) % 1f
    val amp = if (reducedMotion) 0f else if (isSelected) 1f else 0.72f

    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val s = minOf(w, h)
        if (s < 4f) return@Canvas
        val cx = w / 2f
        val cy = h / 2f

        // 1. Optional badge backdrop (Frosted Tile / Dark Neon Capsule / Sakura Pastel Pill)
        when (theme.badgeStyle) {
            AnimatedBadgeStyle.FROSTED_GLASS_TILE -> {
                val cr = s * 0.28f
                val fill = if (barIsLight) theme.badgeFillLight else theme.badgeFillDark
                drawRoundRect(
                    color = fill,
                    topLeft = Offset(0.5f, 0.5f),
                    size = Size(w - 1f, h - 1f),
                    cornerRadius = CornerRadius(cr, cr)
                )
                drawRoundRect(
                    brush = Brush.linearGradient(
                        listOf(
                            theme.accentOnDark.copy(alpha = if (isSelected) 0.75f else 0.35f),
                            theme.badgeBorder
                        )
                    ),
                    topLeft = Offset(0.5f, 0.5f),
                    size = Size(w - 1f, h - 1f),
                    cornerRadius = CornerRadius(cr, cr),
                    style = Stroke(width = 0.85.dp.toPx())
                )
            }
            AnimatedBadgeStyle.DARK_NEON_CAPSULE -> {
                val cr = s * 0.30f
                drawRoundRect(
                    color = theme.badgeFillDark,
                    topLeft = Offset(0.5f, 0.5f),
                    size = Size(w - 1f, h - 1f),
                    cornerRadius = CornerRadius(cr, cr)
                )
                if (isSelected) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(theme.glowColor.copy(alpha = 0.42f), Color.Transparent),
                            center = Offset(cx, cy),
                            radius = s * 0.50f
                        ),
                        radius = s * 0.50f,
                        center = Offset(cx, cy)
                    )
                }
                drawRoundRect(
                    color = if (isSelected) theme.accentOnDark else theme.badgeBorder.copy(alpha = 0.48f),
                    topLeft = Offset(0.6f, 0.6f),
                    size = Size(w - 1.2f, h - 1.2f),
                    cornerRadius = CornerRadius(cr, cr),
                    style = Stroke(width = (if (isSelected) 1.15f else 0.75f).dp.toPx())
                )
            }
            AnimatedBadgeStyle.SOFT_PASTEL_PILL -> {
                val cr = s * 0.30f
                drawRoundRect(
                    color = theme.badgeFillLight,
                    topLeft = Offset(0.5f, 0.5f),
                    size = Size(w - 1f, h - 1f),
                    cornerRadius = CornerRadius(cr, cr)
                )
                drawRoundRect(
                    color = if (isSelected) theme.accentOnLight.copy(alpha = 0.75f) else theme.badgeBorder,
                    topLeft = Offset(0.6f, 0.6f),
                    size = Size(w - 1.2f, h - 1.2f),
                    cornerRadius = CornerRadius(cr, cr),
                    style = Stroke(width = 0.85.dp.toPx())
                )
            }
            AnimatedBadgeStyle.NONE -> {
                if (theme.hasNeonGlow && isSelected) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(theme.glowColor.copy(alpha = 0.30f), Color.Transparent),
                            center = Offset(cx, cy),
                            radius = s * 0.56f
                        ),
                        radius = s * 0.56f,
                        center = Offset(cx, cy)
                    )
                }
            }
        }

        // 2. Video 2 signature sweeping circular orbit arc on selected monochrome/violet icons
        if (theme.hasOrbitArc && isSelected && !reducedMotion) {
            val arcPad = s * 0.04f
            drawArc(
                color = accentColor.copy(alpha = 0.55f),
                startAngle = rawPhase * 360f,
                sweepAngle = 78f + 32f * sin(rawPhase * 2f * PI.toFloat()),
                useCenter = false,
                topLeft = Offset(arcPad, arcPad),
                size = Size(w - arcPad * 2f, h - arcPad * 2f),
                style = Stroke(width = (s * 0.06f).coerceAtLeast(1.1f), cap = StrokeCap.Round)
            )
        }

        // 3. Inset vector canvas cleanly when rendered inside a badge
        val hasBadge = theme.badgeStyle != AnimatedBadgeStyle.NONE
        val innerScale = if (hasBadge) 0.66f else if (theme.hasOrbitArc && isSelected) 0.80f else 0.90f
        val strokeW = (s * (if (isSelected) 0.088f else 0.078f) * (if (hasBadge) 0.86f else 1f))
            .coerceIn(1.25f, 3.2f)

        withTransform({
            scale(scaleX = innerScale, scaleY = innerScale, pivot = Offset(cx, cy))
        }) {
            drawToolAnimatedVector(
                tool = tool,
                phase = rawPhase,
                amp = amp,
                primary = primaryColor,
                accent = accentColor,
                strokeW = strokeW
            )
        }
    }
}

private fun DrawScope.drawToolAnimatedVector(
    tool: HubToolId?,
    phase: Float,
    amp: Float,
    primary: Color,
    accent: Color,
    strokeW: Float
) {
    val w = size.width
    val h = size.height
    val cx = w / 2f
    val cy = h / 2f
    val tau = (2.0 * PI).toFloat()
    val wave = sin(phase * tau) * amp            // -amp .. +amp
    val pulse = (0.5f + 0.5f * sin(phase * tau)) // 0 .. 1
    val stroke = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val accentStroke = Stroke(width = strokeW * 1.04f, cap = StrokeCap.Round, join = StrokeJoin.Round)

    when (tool) {
        // 1. OVERVIEW — 4-tile bento dashboard with sliding/pulsing top-right accent tile
        HubToolId.OVERVIEW -> {
            val gap = w * 0.08f
            val tile = w * 0.35f
            val x0 = w * 0.11f
            val y0 = h * 0.11f
            val cr = CornerRadius(w * 0.08f, w * 0.08f)
            drawRoundRect(primary, Offset(x0, y0), Size(tile, tile), cr, style = stroke)
            drawRoundRect(primary, Offset(x0, y0 + tile + gap), Size(tile, tile), cr, style = stroke)
            drawRoundRect(primary, Offset(x0 + tile + gap, y0 + tile + gap), Size(tile, tile), cr, style = stroke)
            val lift = -w * 0.045f * abs(wave)
            drawRoundRect(
                color = accent.copy(alpha = (0.25f + 0.2f * pulse).coerceIn(0f, 1f)),
                topLeft = Offset(x0 + tile + gap - lift * 0.5f, y0 + lift),
                size = Size(tile, tile),
                cornerRadius = cr
            )
            drawRoundRect(
                color = accent,
                topLeft = Offset(x0 + tile + gap - lift * 0.5f, y0 + lift),
                size = Size(tile, tile),
                cornerRadius = cr,
                style = accentStroke
            )
        }

        // 2. NOW_PLAYING — Bouncing music note + 2 animated sound bars
        HubToolId.NOW_PLAYING -> {
            val bob = wave * h * 0.055f
            // Stem & flag
            drawLine(primary, Offset(w * 0.44f, h * 0.20f + bob), Offset(w * 0.44f, h * 0.72f + bob), strokeW, StrokeCap.Round)
            val flag = Path().apply {
                moveTo(w * 0.44f, h * 0.20f + bob)
                cubicTo(w * 0.66f, h * 0.17f + bob, w * 0.74f, h * 0.30f + bob, w * 0.74f, h * 0.38f + bob)
            }
            drawPath(flag, accent, style = accentStroke)
            drawCircle(accent, radius = w * 0.135f, center = Offset(w * 0.32f, h * 0.74f + bob), style = accentStroke)
            // Mini dancing EQ ticks on right
            val h1 = h * (0.14f + 0.14f * pulse * amp)
            val h2 = h * (0.22f - 0.12f * pulse * amp)
            drawLine(accent, Offset(w * 0.74f, h * 0.78f), Offset(w * 0.74f, h * 0.78f - h1), strokeW, StrokeCap.Round)
            drawLine(primary, Offset(w * 0.87f, h * 0.78f), Offset(w * 0.87f, h * 0.78f - h2), strokeW, StrokeCap.Round)
        }

        // 3. MUSIC_STREAMER — Headphones with pulsing bass sound waves
        HubToolId.MUSIC_STREAMER -> {
            val arcPad = w * 0.16f
            drawArc(
                color = primary,
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = Offset(arcPad, h * 0.16f),
                size = Size(w - arcPad * 2f, h * 0.68f),
                style = stroke
            )
            val pulseW = w * 0.03f * abs(wave)
            drawRoundRect(accent, Offset(w * 0.11f - pulseW, h * 0.50f), Size(w * 0.17f, h * 0.32f), CornerRadius(w * 0.08f), style = accentStroke)
            drawRoundRect(accent, Offset(w * 0.72f + pulseW, h * 0.50f), Size(w * 0.17f, h * 0.32f), CornerRadius(w * 0.08f), style = accentStroke)
            // Center bouncing beat wave
            val bH = h * (0.08f + 0.12f * pulse * amp)
            drawLine(accent, Offset(cx, cy + h * 0.18f - bH), Offset(cx, cy + h * 0.18f + bH), strokeW, StrokeCap.Round)
        }

        // 4. SONG_FINDER — 5-bar Shazam-style live acoustic equalizer + sonar pulse dot
        HubToolId.SONG_FINDER -> {
            val xs = floatArrayOf(0.16f, 0.33f, 0.50f, 0.67f, 0.84f)
            val baseH = floatArrayOf(0.18f, 0.34f, 0.44f, 0.30f, 0.18f)
            xs.forEachIndexed { i, xf ->
                val localSin = sin((phase + i * 0.19f) * tau) * amp
                val halfBar = h * (baseH[i] * 0.55f + 0.16f * abs(localSin)).coerceAtMost(0.38f)
                val col = if (i % 2 == 1) accent else primary
                drawLine(
                    color = col,
                    start = Offset(w * xf, cy - halfBar),
                    end = Offset(w * xf, cy + halfBar),
                    strokeWidth = strokeW * 1.15f,
                    cap = StrokeCap.Round
                )
            }
        }

        // 5. FILES_CONVERTER — Open folder with sliding accent document
        HubToolId.FILES_CONVERTER -> {
            val docLift = -h * 0.08f * pulse * amp
            // Accent page peeking out of folder
            drawRoundRect(
                color = accent,
                topLeft = Offset(w * 0.24f, h * 0.18f + docLift),
                size = Size(w * 0.52f, h * 0.36f),
                cornerRadius = CornerRadius(w * 0.06f),
                style = accentStroke
            )
            // Folder silhouette
            val folder = Path().apply {
                moveTo(w * 0.12f, h * 0.30f)
                lineTo(w * 0.38f, h * 0.30f)
                lineTo(w * 0.46f, h * 0.40f)
                lineTo(w * 0.88f, h * 0.40f)
                lineTo(w * 0.88f, h * 0.82f)
                lineTo(w * 0.12f, h * 0.82f)
                close()
            }
            drawPath(folder, primary, style = stroke)
        }

        // 6. VIDEO_DOWNLOADER — Tray with smoothly bouncing downward accent arrow
        HubToolId.VIDEO_DOWNLOADER -> {
            val drop = h * 0.09f * pulse * amp
            // Down arrow
            drawLine(accent, Offset(cx, h * 0.14f + drop), Offset(cx, h * 0.58f + drop), strokeW, StrokeCap.Round)
            val head = Path().apply {
                moveTo(w * 0.32f, h * 0.44f + drop)
                lineTo(cx, h * 0.61f + drop)
                lineTo(w * 0.68f, h * 0.44f + drop)
            }
            drawPath(head, accent, style = accentStroke)
            // Bottom tray
            val tray = Path().apply {
                moveTo(w * 0.16f, h * 0.68f)
                lineTo(w * 0.16f, h * 0.84f)
                lineTo(w * 0.84f, h * 0.84f)
                lineTo(w * 0.84f, h * 0.68f)
            }
            drawPath(tray, primary, style = stroke)
        }

        // 7. TIMER — Stopwatch with smoothly sweeping hand + bouncing crown
        HubToolId.TIMER -> {
            val crownDip = h * 0.03f * abs(wave)
            drawLine(accent, Offset(w * 0.38f, h * 0.12f + crownDip), Offset(w * 0.62f, h * 0.12f + crownDip), strokeW, StrokeCap.Round)
            drawCircle(primary, radius = w * 0.34f, center = Offset(cx, h * 0.56f), style = stroke)
            val ang = (phase * 360f - 90f) * (PI / 180.0)
            val handLen = w * 0.22f
            drawLine(
                color = accent,
                start = Offset(cx, h * 0.56f),
                end = Offset(cx + (cos(ang) * handLen).toFloat(), h * 0.56f + (sin(ang) * handLen).toFloat()),
                strokeWidth = strokeW,
                cap = StrokeCap.Round
            )
            drawCircle(accent, radius = strokeW * 0.85f, center = Offset(cx, h * 0.56f))
        }

        // 8. TODOS — Checklist rows with rhythmic ticking accent checkmark
        HubToolId.TODOS -> {
            val checkScale = 0.85f + 0.22f * pulse * amp
            withTransform({ scale(checkScale, checkScale, pivot = Offset(w * 0.24f, h * 0.32f)) }) {
                val ck = Path().apply {
                    moveTo(w * 0.14f, h * 0.32f)
                    lineTo(w * 0.23f, h * 0.41f)
                    lineTo(w * 0.36f, h * 0.23f)
                }
                drawPath(ck, accent, style = accentStroke)
            }
            drawLine(primary, Offset(w * 0.48f, h * 0.32f), Offset(w * 0.86f, h * 0.32f), strokeW, StrokeCap.Round)
            drawCircle(accent, radius = w * 0.06f, center = Offset(w * 0.23f, h * 0.58f), style = accentStroke)
            drawLine(primary, Offset(w * 0.48f, h * 0.58f), Offset(w * 0.80f, h * 0.58f), strokeW, StrokeCap.Round)
            drawCircle(primary, radius = w * 0.06f, center = Offset(w * 0.23f, h * 0.80f), style = stroke)
            drawLine(primary, Offset(w * 0.48f, h * 0.80f), Offset(w * 0.72f, h * 0.80f), strokeW, StrokeCap.Round)
        }

        // 9. NOTES — Page sheet with animated writing line sweep
        HubToolId.NOTES -> {
            drawRoundRect(primary, Offset(w * 0.18f, h * 0.12f), Size(w * 0.64f, h * 0.76f), CornerRadius(w * 0.10f), style = stroke)
            drawLine(primary, Offset(w * 0.32f, h * 0.34f), Offset(w * 0.68f, h * 0.34f), strokeW, StrokeCap.Round)
            val line2End = w * (0.44f + 0.24f * pulse)
            drawLine(accent, Offset(w * 0.32f, h * 0.52f), Offset(line2End, h * 0.52f), strokeW, StrokeCap.Round)
            drawLine(primary, Offset(w * 0.32f, h * 0.70f), Offset(w * 0.58f, h * 0.70f), strokeW, StrokeCap.Round)
        }

        // 10. CLIPBOARD — Board + top clip gently bobbing
        HubToolId.CLIPBOARD -> {
            drawRoundRect(primary, Offset(w * 0.18f, h * 0.22f), Size(w * 0.64f, h * 0.66f), CornerRadius(w * 0.10f), style = stroke)
            val clipBob = -h * 0.04f * abs(wave)
            drawRoundRect(accent, Offset(w * 0.35f, h * 0.12f + clipBob), Size(w * 0.30f, h * 0.16f), CornerRadius(w * 0.06f), style = accentStroke)
            drawLine(accent, Offset(w * 0.34f, h * 0.50f), Offset(w * 0.66f, h * 0.50f), strokeW, StrokeCap.Round)
            drawLine(primary, Offset(w * 0.34f, h * 0.68f), Offset(w * 0.58f, h * 0.68f), strokeW, StrokeCap.Round)
        }

        // 11. SHELF — Inbox tray with dropping accent card
        HubToolId.SHELF -> {
            val dropY = h * 0.10f * pulse * amp
            drawRoundRect(accent, Offset(w * 0.30f, h * 0.14f + dropY), Size(w * 0.40f, h * 0.22f), CornerRadius(w * 0.05f), style = accentStroke)
            val tray = Path().apply {
                moveTo(w * 0.14f, h * 0.50f)
                lineTo(w * 0.14f, h * 0.84f)
                lineTo(w * 0.86f, h * 0.84f)
                lineTo(w * 0.86f, h * 0.50f)
                lineTo(w * 0.66f, h * 0.50f)
                lineTo(w * 0.60f, h * 0.64f)
                lineTo(w * 0.40f, h * 0.64f)
                lineTo(w * 0.34f, h * 0.50f)
                close()
            }
            drawPath(tray, primary, style = stroke)
        }

        // 12. ASK_AI — Rotating 4-point AI sparkle star + twinkling micro stars
        HubToolId.ASK_AI -> {
            val starScale = 0.86f + 0.16f * pulse * amp
            rotate(degrees = wave * 18f, pivot = Offset(cx, cy)) {
                val r = w * 0.36f * starScale
                val star = Path().apply {
                    moveTo(cx, cy - r)
                    quadraticTo(cx, cy, cx + r, cy)
                    quadraticTo(cx, cy, cx, cy + r)
                    quadraticTo(cx, cy, cx - r, cy)
                    quadraticTo(cx, cy, cx, cy - r)
                    close()
                }
                drawPath(star, accent.copy(alpha = 0.24f))
                drawPath(star, accent, style = accentStroke)
            }
            val dotR = w * (0.045f + 0.03f * (1f - pulse) * amp)
            drawCircle(primary, radius = dotR, center = Offset(w * 0.80f, h * 0.22f))
            drawCircle(accent, radius = dotR * 0.85f, center = Offset(w * 0.22f, h * 0.78f))
        }

        // 13. AI_USAGE — 3-column animated analytics bar chart
        HubToolId.AI_USAGE -> {
            drawLine(primary, Offset(w * 0.12f, h * 0.84f), Offset(w * 0.88f, h * 0.84f), strokeW, StrokeCap.Round)
            val b1 = h * (0.28f + 0.16f * abs(sin(phase * tau)) * amp)
            val b2 = h * (0.46f + 0.14f * abs(sin((phase + 0.33f) * tau)) * amp)
            val b3 = h * (0.34f + 0.18f * abs(sin((phase + 0.66f) * tau)) * amp)
            drawRoundRect(primary, Offset(w * 0.18f, h * 0.80f - b1), Size(w * 0.15f, b1), CornerRadius(w * 0.04f), style = stroke)
            drawRoundRect(accent, Offset(w * 0.425f, h * 0.80f - b2), Size(w * 0.15f, b2), CornerRadius(w * 0.04f), style = accentStroke)
            drawRoundRect(primary, Offset(w * 0.67f, h * 0.80f - b3), Size(w * 0.15f, b3), CornerRadius(w * 0.04f), style = stroke)
        }

        // 14. WEATHER — Spinning sun peeking over gently drifting cloud
        HubToolId.WEATHER -> {
            val sunCenter = Offset(w * 0.64f, h * 0.34f)
            rotate(degrees = phase * 360f * amp, pivot = sunCenter) {
                for (i in 0 until 6) {
                    val a = (i * 60f) * (PI / 180.0)
                    drawLine(
                        accent,
                        Offset(sunCenter.x + (cos(a) * w * 0.17f).toFloat(), sunCenter.y + (sin(a) * w * 0.17f).toFloat()),
                        Offset(sunCenter.x + (cos(a) * w * 0.25f).toFloat(), sunCenter.y + (sin(a) * w * 0.25f).toFloat()),
                        strokeW * 0.85f,
                        StrokeCap.Round
                    )
                }
            }
            drawCircle(accent, radius = w * 0.12f, center = sunCenter, style = accentStroke)
            val drift = wave * w * 0.05f
            val cloud = Path().apply {
                moveTo(w * 0.24f + drift, h * 0.78f)
                lineTo(w * 0.72f + drift, h * 0.78f)
                cubicTo(w * 0.84f + drift, h * 0.78f, w * 0.84f + drift, h * 0.56f, w * 0.70f + drift, h * 0.56f)
                cubicTo(w * 0.66f + drift, h * 0.40f, w * 0.42f + drift, h * 0.40f, w * 0.38f + drift, h * 0.56f)
                cubicTo(w * 0.16f + drift, h * 0.56f, w * 0.14f + drift, h * 0.78f, w * 0.24f + drift, h * 0.78f)
                close()
            }
            drawPath(cloud, primary, style = stroke)
        }

        // 15. LAUNCHER — 3x3 app launcher dots with traveling diagonal accent ripple
        HubToolId.LAUNCHER -> {
            val step = w * 0.27f
            val start = w * 0.23f
            val activeDiag = (phase * 5f).toInt() % 5
            for (r in 0..2) {
                for (c in 0..2) {
                    val isLit = (r + c) == activeDiag
                    val rad = w * (if (isLit) 0.088f else 0.064f)
                    drawCircle(
                        color = if (isLit) accent else primary,
                        radius = rad,
                        center = Offset(start + c * step, start + r * step)
                    )
                }
            }
        }

        // 16. CALENDAR — Calendar page + pulsing highlighted date block
        HubToolId.CALENDAR -> {
            drawRoundRect(primary, Offset(w * 0.14f, h * 0.22f), Size(w * 0.72f, h * 0.66f), CornerRadius(w * 0.11f), style = stroke)
            drawLine(primary, Offset(w * 0.14f, h * 0.42f), Offset(w * 0.86f, h * 0.42f), strokeW, StrokeCap.Round)
            drawLine(accent, Offset(w * 0.34f, h * 0.12f), Offset(w * 0.34f, h * 0.27f), strokeW, StrokeCap.Round)
            drawLine(accent, Offset(w * 0.66f, h * 0.12f), Offset(w * 0.66f, h * 0.27f), strokeW, StrokeCap.Round)
            val sBox = w * (0.14f + 0.04f * pulse * amp)
            drawRoundRect(
                color = accent,
                topLeft = Offset(cx - sBox / 2f, h * 0.64f - sBox / 2f),
                size = Size(sBox, sBox),
                cornerRadius = CornerRadius(w * 0.04f)
            )
        }

        // 17. NOTICES — Gently ringing notification bell + pulsing badge dot
        HubToolId.NOTICES -> {
            rotate(degrees = wave * 14f, pivot = Offset(cx, h * 0.18f)) {
                val bell = Path().apply {
                    moveTo(w * 0.22f, h * 0.68f)
                    lineTo(w * 0.78f, h * 0.68f)
                    lineTo(w * 0.72f, h * 0.56f)
                    lineTo(w * 0.72f, h * 0.42f)
                    cubicTo(w * 0.72f, h * 0.22f, w * 0.28f, h * 0.22f, w * 0.28f, h * 0.42f)
                    lineTo(w * 0.28f, h * 0.56f)
                    close()
                }
                drawPath(bell, primary, style = stroke)
                drawArc(
                    color = accent,
                    startAngle = 20f,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = Offset(w * 0.38f, h * 0.66f),
                    size = Size(w * 0.24f, h * 0.18f),
                    style = accentStroke
                )
            }
            drawCircle(accent, radius = w * (0.07f + 0.03f * pulse * amp), center = Offset(w * 0.78f, h * 0.24f))
        }

        // 18. CAPTURE — Camera frame with pulsing lens aperture & flash dot
        HubToolId.CAPTURE -> {
            val body = Path().apply {
                moveTo(w * 0.12f, h * 0.34f)
                lineTo(w * 0.30f, h * 0.34f)
                lineTo(w * 0.37f, h * 0.22f)
                lineTo(w * 0.63f, h * 0.22f)
                lineTo(w * 0.70f, h * 0.34f)
                lineTo(w * 0.88f, h * 0.34f)
                lineTo(w * 0.88f, h * 0.80f)
                lineTo(w * 0.12f, h * 0.80f)
                close()
            }
            drawPath(body, primary, style = stroke)
            val lensR = w * (0.14f + 0.045f * pulse * amp)
            drawCircle(accent, radius = lensR, center = Offset(cx, h * 0.57f), style = accentStroke)
            drawCircle(accent.copy(alpha = (0.45f + 0.55f * pulse).coerceIn(0f, 1f)), radius = w * 0.045f, center = Offset(w * 0.77f, h * 0.44f))
        }

        // 19. RECORDER — Studio microphone with animated live sound waves
        HubToolId.RECORDER -> {
            drawRoundRect(accent, Offset(w * 0.36f, h * 0.14f), Size(w * 0.28f, h * 0.42f), CornerRadius(w * 0.14f), style = accentStroke)
            drawArc(
                color = primary,
                startAngle = 0f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = Offset(w * 0.24f, h * 0.34f),
                size = Size(w * 0.52f, h * 0.34f),
                style = stroke
            )
            drawLine(primary, Offset(cx, h * 0.68f), Offset(cx, h * 0.86f), strokeW, StrokeCap.Round)
            drawLine(primary, Offset(w * 0.34f, h * 0.86f), Offset(w * 0.66f, h * 0.86f), strokeW, StrokeCap.Round)
            // Expanding live mic ripple arcs
            val waveAlpha = ((1f - pulse) * 0.85f).coerceIn(0f, 1f)
            val spread = w * (0.04f + 0.06f * pulse * amp)
            drawLine(accent.copy(alpha = waveAlpha), Offset(w * 0.15f - spread * 0.3f, h * 0.28f), Offset(w * 0.15f - spread * 0.3f, h * 0.42f), strokeW * 0.85f, StrokeCap.Round)
            drawLine(accent.copy(alpha = waveAlpha), Offset(w * 0.85f + spread * 0.3f, h * 0.28f), Offset(w * 0.85f + spread * 0.3f, h * 0.42f), strokeW * 0.85f, StrokeCap.Round)
        }

        // 20. AGENTS — Robot head with scanning eyes & pulsing antenna
        HubToolId.AGENTS -> {
            drawLine(primary, Offset(cx, h * 0.28f), Offset(cx, h * 0.16f), strokeW, StrokeCap.Round)
            drawCircle(accent, radius = w * (0.055f + 0.025f * pulse * amp), center = Offset(cx, h * 0.13f))
            drawRoundRect(primary, Offset(w * 0.16f, h * 0.30f), Size(w * 0.68f, h * 0.54f), CornerRadius(w * 0.16f), style = stroke)
            val eyeShift = wave * w * 0.045f
            drawCircle(accent, radius = w * 0.065f, center = Offset(w * 0.38f + eyeShift, h * 0.54f))
            drawCircle(accent, radius = w * 0.065f, center = Offset(w * 0.62f + eyeShift, h * 0.54f))
            drawLine(primary, Offset(w * 0.38f, h * 0.72f), Offset(w * 0.62f, h * 0.72f), strokeW * 0.9f, StrokeCap.Round)
        }

        // 21. SCREEN_TIME — Hourglass with flowing accent sand stream
        HubToolId.SCREEN_TIME -> {
            drawLine(primary, Offset(w * 0.22f, h * 0.14f), Offset(w * 0.78f, h * 0.14f), strokeW, StrokeCap.Round)
            drawLine(primary, Offset(w * 0.22f, h * 0.86f), Offset(w * 0.78f, h * 0.86f), strokeW, StrokeCap.Round)
            val glass = Path().apply {
                moveTo(w * 0.26f, h * 0.14f)
                lineTo(w * 0.26f, h * 0.32f)
                lineTo(cx, cy)
                lineTo(w * 0.74f, h * 0.32f)
                lineTo(w * 0.74f, h * 0.14f)
                moveTo(w * 0.26f, h * 0.86f)
                lineTo(w * 0.26f, h * 0.68f)
                lineTo(cx, cy)
                lineTo(w * 0.74f, h * 0.68f)
                lineTo(w * 0.74f, h * 0.86f)
            }
            drawPath(glass, primary, style = stroke)
            // Flowing sand dot & rising pile
            val dropY = h * (0.50f + 0.28f * phase)
            drawCircle(accent, radius = strokeW * 0.9f, center = Offset(cx, dropY))
            val pileW = w * (0.16f + 0.18f * pulse)
            drawLine(accent, Offset(cx - pileW / 2f, h * 0.80f), Offset(cx + pileW / 2f, h * 0.80f), strokeW * 1.15f, StrokeCap.Round)
        }

        // 22. WALLPAPERS — Framed mountain scene with rising glowing sun orb
        HubToolId.WALLPAPERS -> {
            drawRoundRect(primary, Offset(w * 0.14f, h * 0.16f), Size(w * 0.72f, h * 0.68f), CornerRadius(w * 0.12f), style = stroke)
            val sunRise = -h * 0.06f * pulse * amp
            drawCircle(accent, radius = w * 0.085f, center = Offset(w * 0.34f, h * 0.40f + sunRise))
            val mtn = Path().apply {
                moveTo(w * 0.18f, h * 0.78f)
                lineTo(w * 0.44f, h * 0.50f)
                lineTo(w * 0.58f, h * 0.64f)
                lineTo(w * 0.70f, h * 0.46f)
                lineTo(w * 0.84f, h * 0.78f)
            }
            drawPath(mtn, accent, style = accentStroke)
        }

        // 23. TRANSLATE — Dual overlapping speech bubbles pulsing alternately
        HubToolId.TRANSLATE -> {
            val shift = wave * w * 0.035f
            drawRoundRect(primary, Offset(w * 0.12f - shift, h * 0.16f), Size(w * 0.48f, h * 0.40f), CornerRadius(w * 0.10f), style = stroke)
            drawLine(primary, Offset(w * 0.24f - shift, h * 0.36f), Offset(w * 0.48f - shift, h * 0.36f), strokeW * 0.9f, StrokeCap.Round)
            drawRoundRect(accent, Offset(w * 0.40f + shift, h * 0.44f), Size(w * 0.48f, h * 0.40f), CornerRadius(w * 0.10f), style = accentStroke)
            drawLine(accent, Offset(w * 0.52f + shift, h * 0.64f), Offset(w * 0.76f + shift, h * 0.64f), strokeW * 0.9f, StrokeCap.Round)
        }

        // 24. CALCULATOR — Calculator frame with pulsing accent `=` button
        HubToolId.CALCULATOR -> {
            drawRoundRect(primary, Offset(w * 0.18f, h * 0.12f), Size(w * 0.64f, h * 0.76f), CornerRadius(w * 0.11f), style = stroke)
            drawRoundRect(accent, Offset(w * 0.30f, h * 0.23f), Size(w * 0.40f, h * 0.14f), CornerRadius(w * 0.04f), style = accentStroke)
            val keyR = w * 0.045f
            drawCircle(primary, keyR, Offset(w * 0.36f, h * 0.54f))
            drawCircle(primary, keyR, Offset(w * 0.54f, h * 0.54f))
            drawCircle(primary, keyR, Offset(w * 0.36f, h * 0.72f))
            val eqScale = 0.85f + 0.25f * pulse * amp
            drawRoundRect(
                color = accent,
                topLeft = Offset(w * 0.56f, h * 0.50f),
                size = Size(w * 0.14f * eqScale, h * 0.26f),
                cornerRadius = CornerRadius(w * 0.05f)
            )
        }

        // 25. COLOR_PICKER — Eyedropper pipette + falling color droplet
        HubToolId.COLOR_PICKER -> {
            val dip = wave * h * 0.04f
            drawLine(primary, Offset(w * 0.34f, h * 0.62f + dip), Offset(w * 0.74f, h * 0.22f + dip), strokeW * 1.1f, StrokeCap.Round)
            drawLine(accent, Offset(w * 0.54f, h * 0.20f + dip), Offset(w * 0.78f, h * 0.44f + dip), strokeW, StrokeCap.Round)
            // Falling color droplet from tip
            val dropY = h * (0.70f + 0.14f * phase)
            drawCircle(accent, radius = w * (0.085f - 0.02f * phase), center = Offset(w * 0.24f, dropY))
        }

        // 26. WORLD_CLOCKS — Globe with smoothly rotating meridian longitude arc
        HubToolId.WORLD_CLOCKS -> {
            val r = w * 0.36f
            drawCircle(primary, radius = r, center = Offset(cx, cy), style = stroke)
            drawLine(primary, Offset(cx - r, cy), Offset(cx + r, cy), strokeW * 0.85f, StrokeCap.Round)
            val meridianW = (w * 0.38f * abs(cos(phase * PI.toFloat()))).coerceAtLeast(w * 0.08f)
            drawOval(
                color = accent,
                topLeft = Offset(cx - meridianW / 2f, cy - r),
                size = Size(meridianW, r * 2f),
                style = accentStroke
            )
        }

        // 27. HABITS — Sweeping circular progress ring around popping accent checkmark
        HubToolId.HABITS -> {
            val pad = w * 0.14f
            drawCircle(primary.copy(alpha = 0.28f), radius = w * 0.36f, center = Offset(cx, cy), style = stroke)
            drawArc(
                color = primary,
                startAngle = -90f + phase * 180f * amp,
                sweepAngle = 250f,
                useCenter = false,
                topLeft = Offset(pad, pad),
                size = Size(w - pad * 2f, h - pad * 2f),
                style = stroke
            )
            val ckScale = 0.88f + 0.18f * pulse * amp
            withTransform({ scale(ckScale, ckScale, pivot = Offset(cx, cy)) }) {
                val ck = Path().apply {
                    moveTo(w * 0.33f, h * 0.52f)
                    lineTo(w * 0.46f, h * 0.65f)
                    lineTo(w * 0.69f, h * 0.38f)
                }
                drawPath(ck, accent, style = accentStroke)
            }
        }

        // 28. WATER — Teardrop silhouette with gently waving accent water fill
        HubToolId.WATER -> {
            val drop = Path().apply {
                moveTo(cx, h * 0.12f)
                cubicTo(w * 0.80f, h * 0.44f, w * 0.84f, h * 0.86f, cx, h * 0.86f)
                cubicTo(w * 0.16f, h * 0.86f, w * 0.20f, h * 0.44f, cx, h * 0.12f)
                close()
            }
            drawPath(drop, primary, style = stroke)
            val waveY = h * (0.62f + 0.05f * wave)
            val waveLine = Path().apply {
                moveTo(w * 0.28f, waveY)
                quadraticTo(cx, waveY - h * 0.08f * wave, w * 0.72f, waveY)
            }
            drawPath(waveLine, accent, style = accentStroke)
            drawCircle(accent.copy(alpha = 0.75f), radius = w * 0.055f, center = Offset(w * 0.44f, h * 0.74f))
        }

        // 29. CAMERA_MIRROR — Rounded portrait mirror with diagonal shimmer sweep
        HubToolId.CAMERA_MIRROR -> {
            drawOval(primary, Offset(w * 0.20f, h * 0.12f), Size(w * 0.60f, h * 0.76f), style = stroke)
            val shimmer = (phase - 0.5f) * w * 0.24f * amp
            drawLine(
                accent,
                Offset(w * 0.34f + shimmer, h * 0.48f),
                Offset(w * 0.56f + shimmer, h * 0.28f),
                strokeW,
                StrokeCap.Round
            )
            drawLine(
                accent.copy(alpha = 0.65f),
                Offset(w * 0.42f + shimmer, h * 0.64f),
                Offset(w * 0.62f + shimmer, h * 0.46f),
                strokeW * 0.85f,
                StrokeCap.Round
            )
        }

        // 30. PROMPTER — Screen frame with smoothly scrolling accent script bars
        HubToolId.PROMPTER -> {
            drawRoundRect(primary, Offset(w * 0.12f, h * 0.18f), Size(w * 0.76f, h * 0.56f), CornerRadius(w * 0.10f), style = stroke)
            drawLine(primary, Offset(w * 0.36f, h * 0.84f), Offset(w * 0.64f, h * 0.84f), strokeW, StrokeCap.Round)
            val scrollOffset = (phase * h * 0.14f) * amp
            val y1 = h * 0.34f + scrollOffset
            val y2 = h * 0.50f + scrollOffset * 0.6f
            drawLine(accent, Offset(w * 0.26f, y1), Offset(w * 0.74f, y1), strokeW, StrokeCap.Round)
            drawLine(primary, Offset(w * 0.26f, y2), Offset(w * 0.62f, y2), strokeW * 0.9f, StrokeCap.Round)
        }

        // 31. VAULT — Padlock with lifting shackle & glowing accent keyhole
        HubToolId.VAULT -> {
            val lift = -h * 0.06f * pulse * amp
            drawArc(
                color = primary,
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = Offset(w * 0.30f, h * 0.15f + lift),
                size = Size(w * 0.40f, h * 0.36f),
                style = stroke
            )
            drawLine(primary, Offset(w * 0.30f, h * 0.33f + lift), Offset(w * 0.30f, h * 0.44f), strokeW, StrokeCap.Round)
            drawLine(primary, Offset(w * 0.70f, h * 0.33f + lift), Offset(w * 0.70f, h * 0.44f + lift), strokeW, StrokeCap.Round)
            drawRoundRect(primary, Offset(w * 0.18f, h * 0.44f), Size(w * 0.64f, h * 0.42f), CornerRadius(w * 0.10f), style = stroke)
            drawCircle(accent, radius = w * (0.065f + 0.02f * pulse * amp), center = Offset(cx, h * 0.63f))
            drawLine(accent, Offset(cx, h * 0.65f), Offset(cx, h * 0.74f), strokeW, StrokeCap.Round)
        }

        // 32. CODE_SCRATCHPAD — `< / >` brackets breathing outward + pulsing accent slash
        HubToolId.CODE_SCRATCHPAD -> {
            val spread = w * 0.045f * abs(wave)
            val leftB = Path().apply {
                moveTo(w * 0.34f - spread, h * 0.28f)
                lineTo(w * 0.14f - spread, cy)
                lineTo(w * 0.34f - spread, h * 0.72f)
            }
            val rightB = Path().apply {
                moveTo(w * 0.66f + spread, h * 0.28f)
                lineTo(w * 0.86f + spread, cy)
                lineTo(w * 0.66f + spread, h * 0.72f)
            }
            drawPath(leftB, primary, style = stroke)
            drawPath(rightB, primary, style = stroke)
            drawLine(
                color = accent.copy(alpha = (0.55f + 0.45f * pulse).coerceIn(0f, 1f)),
                start = Offset(w * 0.56f, h * 0.24f),
                end = Offset(w * 0.44f, h * 0.76f),
                strokeWidth = strokeW,
                cap = StrokeCap.Round
            )
        }

        // 33. HARDWARE — CPU chip with pulsing glowing inner core
        HubToolId.HARDWARE -> {
            drawRoundRect(primary, Offset(w * 0.24f, h * 0.24f), Size(w * 0.52f, h * 0.52f), CornerRadius(w * 0.10f), style = stroke)
            // Pins
            for (pos in floatArrayOf(0.38f, 0.62f)) {
                drawLine(primary, Offset(w * pos, h * 0.12f), Offset(w * pos, h * 0.23f), strokeW * 0.9f, StrokeCap.Round)
                drawLine(primary, Offset(w * pos, h * 0.77f), Offset(w * pos, h * 0.88f), strokeW * 0.9f, StrokeCap.Round)
                drawLine(primary, Offset(w * 0.12f, h * pos), Offset(w * 0.23f, h * pos), strokeW * 0.9f, StrokeCap.Round)
                drawLine(primary, Offset(w * 0.77f, h * pos), Offset(w * 0.88f, h * pos), strokeW * 0.9f, StrokeCap.Round)
            }
            val coreS = w * (0.20f + 0.06f * pulse * amp)
            drawRoundRect(
                color = accent,
                topLeft = Offset(cx - coreS / 2f, cy - coreS / 2f),
                size = Size(coreS, coreS),
                cornerRadius = CornerRadius(w * 0.04f),
                style = accentStroke
            )
        }

        // 34. PORTFOLIO — Rising market trend chart with animated glowing peak dot
        HubToolId.PORTFOLIO -> {
            drawLine(primary, Offset(w * 0.14f, h * 0.82f), Offset(w * 0.86f, h * 0.82f), strokeW, StrokeCap.Round)
            val rise = -h * 0.06f * pulse * amp
            val line = Path().apply {
                moveTo(w * 0.16f, h * 0.66f)
                lineTo(w * 0.40f, h * 0.46f)
                lineTo(w * 0.56f, h * 0.56f)
                lineTo(w * 0.82f, h * 0.26f + rise)
            }
            drawPath(line, accent, style = accentStroke)
            drawCircle(accent, radius = w * (0.065f + 0.025f * pulse * amp), center = Offset(w * 0.82f, h * 0.26f + rise))
        }

        // 35. PLUGINS — Interlocking geometric plug/puzzle blocks gently pulsing together
        HubToolId.PLUGINS -> {
            val snap = w * 0.04f * abs(wave)
            drawRoundRect(primary, Offset(w * 0.14f + snap, h * 0.26f), Size(w * 0.34f, h * 0.48f), CornerRadius(w * 0.08f), style = stroke)
            drawRoundRect(accent, Offset(w * 0.52f - snap, h * 0.26f), Size(w * 0.34f, h * 0.48f), CornerRadius(w * 0.08f), style = accentStroke)
            drawCircle(accent, radius = w * 0.075f, center = Offset(cx, cy))
        }

        // 36. SETTINGS (tool == null) — Precision 8-tooth gear rotating smoothly with glowing inner hub
        null -> {
            rotate(degrees = phase * 360f * amp, pivot = Offset(cx, cy)) {
                val outerR = w * 0.39f
                val innerR = w * 0.27f
                for (i in 0 until 8) {
                    val a = (i * 45f) * (PI / 180.0)
                    drawLine(
                        color = primary,
                        start = Offset(cx + (cos(a) * innerR).toFloat(), cy + (sin(a) * innerR).toFloat()),
                        end = Offset(cx + (cos(a) * outerR).toFloat(), cy + (sin(a) * outerR).toFloat()),
                        strokeWidth = strokeW * 1.25f,
                        cap = StrokeCap.Round
                    )
                }
                drawCircle(primary, radius = w * 0.27f, center = Offset(cx, cy), style = stroke)
            }
            drawCircle(accent, radius = w * (0.105f + 0.02f * pulse * amp), center = Offset(cx, cy), style = accentStroke)
        }
    }
}
