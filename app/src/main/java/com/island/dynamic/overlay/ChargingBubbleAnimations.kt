package com.island.dynamic.overlay

import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.island.dynamic.core.util.Formatters
import com.island.dynamic.domain.model.ChargingAnimationStyle
import com.island.dynamic.domain.model.CutoutGeometry
import com.island.dynamic.domain.model.IslandPresentationMode
import com.island.dynamic.domain.model.IslandScreenEdge
import com.island.dynamic.domain.model.IslandSettings
import com.island.dynamic.domain.model.IslandUiState
import com.island.dynamic.domain.model.LiveActivityItem
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Clamps raw battery percentage (0..100) into a safe normalized fill fraction (0f..1f). */
fun computeChargingFillFraction(batteryPercent: Int): Float =
    (batteryPercent.coerceIn(0, 100) / 100f)

/**
 * Computes the liquid waterline Y coordinate inside a circle so 0% sits cleanly below the bottom,
 * 50% sits right across the horizontal center, and 100% completely fills past the top crest.
 */
fun computeWaveWaterlineY(
    circleTop: Float,
    circleDiameter: Float,
    fillFraction: Float,
    waveAmplitudePx: Float = 0f
): Float {
    val clamped = fillFraction.coerceIn(0f, 1f)
    if (circleDiameter <= 0f) return circleTop
    return when {
        clamped <= 0f -> circleTop + circleDiameter + waveAmplitudePx + 2f
        clamped >= 1f -> circleTop - waveAmplitudePx - 2f
        else -> {
            // Smoothly map (0, 1) across the circle interior with exact 0.50 at center
            circleTop + circleDiameter * (1f - clamped)
        }
    }
}

/** Formats the battery percentage badge label respecting the user's Bangla numerals toggle. */
fun formatChargingBadgeText(
    batteryPercent: Int,
    useBanglaNumerals: Boolean,
    includePercentSign: Boolean = true
): String {
    val clamped = batteryPercent.coerceIn(0, 100)
    val raw = if (includePercentSign) "$clamped%" else "$clamped"
    return Formatters.toBanglaNumeralsIfNeeded(raw, useBanglaNumerals)
}

/** Returns each charging animation style's signature accent color for pill & preview accents. */
fun chargingStyleAccentColor(
    style: ChargingAnimationStyle,
    isFastCharging: Boolean = false
): Color = when (style) {
    ChargingAnimationStyle.CLASSIC_BOLT -> if (isFastCharging) Color(0xFF38BDF8) else Color(0xFF4ADE80)
    ChargingAnimationStyle.EMERALD_LIQUID_ORB -> Color(0xFF4ADE80)
    ChargingAnimationStyle.NEON_CYAN_LIME_RING -> Color(0xFF38E8F8)
    ChargingAnimationStyle.AQUA_EMBOSSED_FILL -> Color(0xFF06B6D4)
    ChargingAnimationStyle.CHROMA_SPECTRUM_RING -> Color(0xFFEC4899)
    ChargingAnimationStyle.CYBER_AMBER_RING -> Color(0xFFFFC700)
    ChargingAnimationStyle.NEOMORPHIC_AURORA_ORB -> Color(0xFFF472B6)
    ChargingAnimationStyle.ULTRAVIOLET_NEON_ARC -> Color(0xFFD946EF)
    ChargingAnimationStyle.MONOCHROME_INK_WAVE -> Color(0xFFE4E4E7)
    ChargingAnimationStyle.IRIDESCENT_LIQUID_GLASS -> Color(0xFF38BDF8)
}

/**
 * Renders the circular Dynamic Island charging indicator in any of the 10 selectable styles
 * (Classic Bolt + 9 live-animated procedural Canvas designs).
 *
 * Safe at every scale from 22dp compact pills up to 96dp Customization previews (zero crash at <= 0dp).
 */
@Composable
fun ChargingAnimationOrb(
    style: ChargingAnimationStyle,
    batteryPercent: Int,
    isFastCharging: Boolean,
    size: Dp,
    modifier: Modifier = Modifier,
    useBanglaNumerals: Boolean = false,
    reducedMotion: Boolean = false,
    showPercentText: Boolean = true,
    classicBoltTint: Color = if (isFastCharging) Color(0xFF38BDF8) else Color(0xFF4ADE80)
) {
    if (size.value <= 0.5f) return

    if (style == ChargingAnimationStyle.CLASSIC_BOLT) {
        Box(
            modifier = modifier.size(size),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Bolt,
                contentDescription = null,
                tint = classicBoltTint,
                modifier = Modifier.size((size.value * 0.52f).coerceIn(12f, 44f).dp)
            )
        }
        return
    }

    val clampedPct = batteryPercent.coerceIn(0, 100)
    val fillFraction = computeChargingFillFraction(clampedPct)
    val badgeText = remember(clampedPct, useBanglaNumerals) {
        formatChargingBadgeText(clampedPct, useBanglaNumerals, includePercentSign = true)
    }

    val phase = if (reducedMotion) {
        0.25f
    } else {
        val transition = rememberInfiniteTransition(label = "charging_orb_${style.name}")
        val durationMs = when (style) {
            ChargingAnimationStyle.CHROMA_SPECTRUM_RING -> 4800
            ChargingAnimationStyle.NEOMORPHIC_AURORA_ORB -> 3200
            ChargingAnimationStyle.IRIDESCENT_LIQUID_GLASS -> 2800
            ChargingAnimationStyle.EMERALD_LIQUID_ORB -> 2600
            ChargingAnimationStyle.AQUA_EMBOSSED_FILL -> 2600
            ChargingAnimationStyle.MONOCHROME_INK_WAVE -> 2800
            else -> 2400
        }
        val anim by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = durationMs, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "charging_orb_phase"
        )
        anim
    }

    val reusableCirclePath = remember { Path() }
    val reusableWavePath = remember { Path() }
    val reusableBackWavePath = remember { Path() }
    val reusableTextPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val reusableFillPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val reusableStrokePaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val reusableMatrix = remember { Matrix() }

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = this.size.width
            val h = this.size.height
            val diameter = minOf(w, h)
            if (diameter <= 1f) return@Canvas
            val cx = w / 2f
            val cy = h / 2f
            val radius = diameter / 2f

            drawIntoCanvas { canvas ->
                val nc = canvas.nativeCanvas
                when (style) {
                    ChargingAnimationStyle.EMERALD_LIQUID_ORB -> drawEmeraldLiquidOrb(
                        nc = nc,
                        cx = cx,
                        cy = cy,
                        radius = radius,
                        fill = fillFraction,
                        phase = phase,
                        text = if (showPercentText) badgeText else null,
                        circlePath = reusableCirclePath,
                        wavePath = reusableWavePath,
                        backWavePath = reusableBackWavePath,
                        fillPaint = reusableFillPaint,
                        strokePaint = reusableStrokePaint,
                        textPaint = reusableTextPaint
                    )

                    ChargingAnimationStyle.NEON_CYAN_LIME_RING -> drawNeonCyanLimeRing(
                        nc = nc,
                        cx = cx,
                        cy = cy,
                        radius = radius,
                        fill = fillFraction,
                        phase = phase,
                        text = if (showPercentText) badgeText else null,
                        fillPaint = reusableFillPaint,
                        strokePaint = reusableStrokePaint,
                        textPaint = reusableTextPaint,
                        matrix = reusableMatrix
                    )

                    ChargingAnimationStyle.AQUA_EMBOSSED_FILL -> drawAquaEmbossedFill(
                        nc = nc,
                        cx = cx,
                        cy = cy,
                        radius = radius,
                        fill = fillFraction,
                        phase = phase,
                        text = if (showPercentText) badgeText else null,
                        circlePath = reusableCirclePath,
                        wavePath = reusableWavePath,
                        backWavePath = reusableBackWavePath,
                        fillPaint = reusableFillPaint,
                        strokePaint = reusableStrokePaint,
                        textPaint = reusableTextPaint
                    )

                    ChargingAnimationStyle.CHROMA_SPECTRUM_RING -> drawChromaSpectrumRing(
                        nc = nc,
                        cx = cx,
                        cy = cy,
                        radius = radius,
                        fill = fillFraction,
                        phase = phase,
                        text = if (showPercentText) badgeText else null,
                        fillPaint = reusableFillPaint,
                        strokePaint = reusableStrokePaint,
                        textPaint = reusableTextPaint,
                        matrix = reusableMatrix
                    )

                    ChargingAnimationStyle.CYBER_AMBER_RING -> drawCyberAmberRing(
                        nc = nc,
                        cx = cx,
                        cy = cy,
                        radius = radius,
                        fill = fillFraction,
                        phase = phase,
                        text = if (showPercentText) badgeText else null,
                        fillPaint = reusableFillPaint,
                        strokePaint = reusableStrokePaint,
                        textPaint = reusableTextPaint
                    )

                    ChargingAnimationStyle.NEOMORPHIC_AURORA_ORB -> drawNeomorphicAuroraOrb(
                        nc = nc,
                        cx = cx,
                        cy = cy,
                        radius = radius,
                        fill = fillFraction,
                        phase = phase,
                        text = if (showPercentText) badgeText else null,
                        fillPaint = reusableFillPaint,
                        strokePaint = reusableStrokePaint,
                        textPaint = reusableTextPaint,
                        matrix = reusableMatrix
                    )

                    ChargingAnimationStyle.ULTRAVIOLET_NEON_ARC -> drawUltravioletNeonArc(
                        nc = nc,
                        cx = cx,
                        cy = cy,
                        radius = radius,
                        fill = fillFraction,
                        phase = phase,
                        text = if (showPercentText) badgeText else null,
                        fillPaint = reusableFillPaint,
                        strokePaint = reusableStrokePaint,
                        textPaint = reusableTextPaint,
                        matrix = reusableMatrix
                    )

                    ChargingAnimationStyle.MONOCHROME_INK_WAVE -> drawMonochromeInkWave(
                        nc = nc,
                        cx = cx,
                        cy = cy,
                        radius = radius,
                        fill = fillFraction,
                        phase = phase,
                        text = if (showPercentText) badgeText else null,
                        circlePath = reusableCirclePath,
                        wavePath = reusableWavePath,
                        backWavePath = reusableBackWavePath,
                        fillPaint = reusableFillPaint,
                        strokePaint = reusableStrokePaint,
                        textPaint = reusableTextPaint
                    )

                    ChargingAnimationStyle.IRIDESCENT_LIQUID_GLASS -> drawIridescentLiquidGlass(
                        nc = nc,
                        cx = cx,
                        cy = cy,
                        radius = radius,
                        fill = fillFraction,
                        phase = phase,
                        text = if (showPercentText) badgeText else null,
                        circlePath = reusableCirclePath,
                        wavePath = reusableWavePath,
                        backWavePath = reusableBackWavePath,
                        fillPaint = reusableFillPaint,
                        strokePaint = reusableStrokePaint,
                        textPaint = reusableTextPaint
                    )

                    ChargingAnimationStyle.CLASSIC_BOLT -> Unit
                }
            }
        }
    }
}

// =================================================================================================
// 1. EMERALD LIQUID ORB (Glowing Green Liquid Wave + Floating Energy Particles)
// =================================================================================================
private fun drawEmeraldLiquidOrb(
    nc: android.graphics.Canvas,
    cx: Float,
    cy: Float,
    radius: Float,
    fill: Float,
    phase: Float,
    text: String?,
    circlePath: Path,
    wavePath: Path,
    backWavePath: Path,
    fillPaint: Paint,
    strokePaint: Paint,
    textPaint: Paint
) {
    val diameter = radius * 2f
    val rimWidth = (diameter * 0.048f).coerceAtLeast(1.5f)
    val innerR = (radius - rimWidth * 0.65f).coerceAtLeast(1f)
    val left = cx - innerR
    val top = cy - innerR
    val innerD = innerR * 2f

    // Deep emerald-obsidian interior backdrop
    fillPaint.reset()
    fillPaint.isAntiAlias = true
    fillPaint.style = Paint.Style.FILL
    fillPaint.shader = RadialGradient(
        cx,
        cy - innerR * 0.25f,
        innerR * 1.15f,
        intArrayOf(0xFF0E4D19.toInt(), 0xFF062C0D.toInt(), 0xFF021406.toInt()),
        floatArrayOf(0f, 0.62f, 1f),
        Shader.TileMode.CLAMP
    )
    nc.drawCircle(cx, cy, innerR, fillPaint)

    circlePath.reset()
    circlePath.addCircle(cx, cy, innerR, Path.Direction.CW)

    nc.save()
    nc.clipPath(circlePath)

    val amp = if (fill <= 0.02f || fill >= 0.98f) 0f else (innerD * 0.068f).coerceIn(1.2f, 7f)
    val waterY = computeWaveWaterlineY(top, innerD, fill, amp)
    val phaseRad = (phase * 2.0 * PI).toFloat()

    // Back translucent glowing wave
    buildSineWavePath(backWavePath, left, top, innerD, waterY - amp * 0.25f, -phaseRad + 1.8f, amp * 0.85f, cycles = 1.35f)
    fillPaint.shader = null
    fillPaint.color = 0x6622C55E
    nc.drawPath(backWavePath, fillPaint)

    // Front bright lime-to-emerald gradient liquid
    buildSineWavePath(wavePath, left, top, innerD, waterY, phaseRad, amp, cycles = 1.45f)
    fillPaint.shader = LinearGradient(
        cx,
        (waterY - amp).coerceAtLeast(top),
        cx,
        top + innerD,
        intArrayOf(0xFFC2FDB6.toInt(), 0xFF66EE6A.toInt(), 0xFF28C840.toInt(), 0xFF15803D.toInt()),
        floatArrayOf(0f, 0.16f, 0.68f, 1f),
        Shader.TileMode.CLAMP
    )
    nc.drawPath(wavePath, fillPaint)

    // Floating glowing green energy firefly particles rising inside the orb
    val particleCount = 9
    for (i in 0 until particleCount) {
        val seed = (i * 0.317f + 0.11f) % 1f
        val px = left + innerD * (0.14f + 0.72f * ((i * 0.39f + 0.08f) % 1f)) +
            sin(phaseRad + i * 1.4f) * (innerD * 0.04f)
        val prog = (phase + seed) % 1f
        val py = top + innerD * (0.94f - prog * 0.84f)
        val pRadius = innerD * (0.028f + (i % 3) * 0.014f)
        val alpha = (sin(prog * PI.toFloat()).coerceIn(0f, 1f) * 235f).toInt().coerceIn(0, 255)
        fillPaint.shader = RadialGradient(
            px,
            py,
            pRadius * 2.1f,
            intArrayOf((alpha shl 24) or 0x00B8FF9E, (alpha / 2 shl 24) or 0x0022C55E, 0x0022C55E),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
        nc.drawCircle(px, py, pRadius * 2.1f, fillPaint)
    }

    nc.restore()

    // Luminous glowing emerald outer rim
    strokePaint.reset()
    strokePaint.isAntiAlias = true
    strokePaint.style = Paint.Style.STROKE
    strokePaint.strokeWidth = rimWidth * 1.9f
    strokePaint.color = 0x444ADE80
    nc.drawCircle(cx, cy, innerR, strokePaint)

    strokePaint.strokeWidth = rimWidth
    strokePaint.shader = LinearGradient(
        cx,
        cy - innerR,
        cx,
        cy + innerR,
        intArrayOf(0xFF86EFAC.toInt(), 0xFF4ADE80.toInt(), 0xFF22C55E.toInt()),
        null,
        Shader.TileMode.CLAMP
    )
    nc.drawCircle(cx, cy, innerR, strokePaint)

    if (text != null) {
        drawCenteredText(
            nc = nc,
            text = text,
            cx = cx,
            cy = cy - innerR * 0.04f,
            textSizePx = computeOrbTextSize(innerD, text.length, compactRing = false),
            colorInt = 0xFFFFFFFF.toInt(),
            typeface = Typeface.DEFAULT_BOLD,
            paint = textPaint,
            shadowRadius = (diameter * 0.055f).coerceIn(1.5f, 5f),
            shadowColor = 0xAA022C0A.toInt()
        )
    }
}

// =================================================================================================
// 2. NEON CYAN-LIME RING (Dark Glossy Track + Cyan→Lime Glowing Progress Arc)
// =================================================================================================
private fun drawNeonCyanLimeRing(
    nc: android.graphics.Canvas,
    cx: Float,
    cy: Float,
    radius: Float,
    fill: Float,
    phase: Float,
    text: String?,
    fillPaint: Paint,
    strokePaint: Paint,
    textPaint: Paint,
    matrix: Matrix
) {
    val diameter = radius * 2f
    val ringWidth = (diameter * 0.165f).coerceAtLeast(3f)
    val arcR = (radius - ringWidth * 0.65f).coerceAtLeast(2f)
    val sweep = (fill * 360f).coerceIn(if (fill > 0f) 6f else 0f, 360f)

    // Deep obsidian circle with soft cyan-emerald ambient core
    fillPaint.reset()
    fillPaint.isAntiAlias = true
    fillPaint.style = Paint.Style.FILL
    fillPaint.shader = RadialGradient(
        cx + radius * 0.14f,
        cy,
        radius * 1.05f,
        intArrayOf(0xFF0E2F33.toInt(), 0xFF08141A.toInt(), 0xFF050A0E.toInt()),
        floatArrayOf(0f, 0.58f, 1f),
        Shader.TileMode.CLAMP
    )
    nc.drawCircle(cx, cy, radius, fillPaint)

    // Dark glossy recessed track ring
    strokePaint.reset()
    strokePaint.isAntiAlias = true
    strokePaint.style = Paint.Style.STROKE
    strokePaint.strokeWidth = ringWidth
    strokePaint.strokeCap = Paint.Cap.BUTT
    strokePaint.shader = LinearGradient(
        cx - arcR,
        cy - arcR,
        cx + arcR,
        cy + arcR,
        intArrayOf(0xFF232C37.toInt(), 0xFF151B23.toInt(), 0xFF26303B.toInt()),
        null,
        Shader.TileMode.CLAMP
    )
    nc.drawCircle(cx, cy, arcR, strokePaint)

    if (sweep > 0f) {
        val sweepShader = SweepGradient(
            cx,
            cy,
            intArrayOf(
                0xFF38BDF8.toInt(),
                0xFF22D3EE.toInt(),
                0xFF34D399.toInt(),
                0xFFA3E635.toInt(),
                0xFFC4F82A.toInt(),
                0xFF38BDF8.toInt()
            ),
            floatArrayOf(0f, 0.22f, 0.45f, 0.72f, 0.90f, 1f)
        )
        matrix.reset()
        matrix.postRotate(-90f, cx, cy)
        sweepShader.setLocalMatrix(matrix)

        val l = cx - arcR
        val t = cy - arcR
        val r = cx + arcR
        val b = cy + arcR

        // Soft glowing neon aura layers
        strokePaint.shader = sweepShader
        strokePaint.alpha = 72
        strokePaint.strokeWidth = ringWidth * 1.65f
        nc.drawArc(l, t, r, b, -90f, sweep, false, strokePaint)

        strokePaint.alpha = 115
        strokePaint.strokeWidth = ringWidth * 1.25f
        nc.drawArc(l, t, r, b, -90f, sweep, false, strokePaint)

        // Primary crisp luminous cyan→lime arc
        strokePaint.alpha = 255
        strokePaint.strokeWidth = ringWidth
        nc.drawArc(l, t, r, b, -90f, sweep, false, strokePaint)

        // Subtle traveling energy shimmer spark along the active arc
        val sparkAngleDeg = -90f + sweep * phase
        val sparkRad = Math.toRadians(sparkAngleDeg.toDouble())
        val sx = cx + cos(sparkRad).toFloat() * arcR
        val sy = cy + sin(sparkRad).toFloat() * arcR
        fillPaint.shader = RadialGradient(
            sx,
            sy,
            ringWidth * 0.85f,
            intArrayOf(0xCCF0FDF4.toInt(), 0x5538BDF8.toInt(), 0x0038BDF8),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
        nc.drawCircle(sx, sy, ringWidth * 0.85f, fillPaint)
    }

    if (text != null) {
        val innerHoleD = (arcR - ringWidth * 0.55f).coerceAtLeast(4f) * 2f
        drawCenteredText(
            nc = nc,
            text = text,
            cx = cx,
            cy = cy,
            textSizePx = computeOrbTextSize(innerHoleD, text.length, compactRing = true),
            colorInt = 0xFF3CECF8.toInt(),
            typeface = Typeface.DEFAULT_BOLD,
            paint = textPaint,
            shadowRadius = (diameter * 0.06f).coerceIn(1.5f, 6f),
            shadowColor = 0xAA06B6D4.toInt()
        )
    }
}

// =================================================================================================
// 3. AQUA EMBOSSED FILL (Pearl Studio Disc + Rising Aqua Water Wave + Waterline-Split Text)
// =================================================================================================
private fun drawAquaEmbossedFill(
    nc: android.graphics.Canvas,
    cx: Float,
    cy: Float,
    radius: Float,
    fill: Float,
    phase: Float,
    text: String?,
    circlePath: Path,
    wavePath: Path,
    backWavePath: Path,
    fillPaint: Paint,
    strokePaint: Paint,
    textPaint: Paint
) {
    val diameter = radius * 2f
    val borderW = (diameter * 0.032f).coerceAtLeast(1f)
    val innerR = (radius - borderW * 0.6f).coerceAtLeast(1f)
    val left = cx - innerR
    val top = cy - innerR
    val innerD = innerR * 2f

    // Crisp off-white pearl surface (matching the 97% embossed studio background)
    fillPaint.reset()
    fillPaint.isAntiAlias = true
    fillPaint.style = Paint.Style.FILL
    fillPaint.shader = RadialGradient(
        cx,
        cy - innerR * 0.25f,
        innerR * 1.2f,
        intArrayOf(0xFFF7F9F5.toInt(), 0xFFEAF0EC.toInt(), 0xFFDFE8E5.toInt()),
        floatArrayOf(0f, 0.72f, 1f),
        Shader.TileMode.CLAMP
    )
    nc.drawCircle(cx, cy, innerR, fillPaint)

    circlePath.reset()
    circlePath.addCircle(cx, cy, innerR, Path.Direction.CW)

    nc.save()
    nc.clipPath(circlePath)

    val amp = if (fill <= 0.02f || fill >= 0.98f) 0f else (innerD * 0.062f).coerceIn(1.1f, 6.5f)
    val waterY = computeWaveWaterlineY(top, innerD, fill, amp)
    val phaseRad = (phase * 2.0 * PI).toFloat()

    // Upper dry recessed text (soft embossed cool gray-teal matching top half of 97% image)
    val textSize = if (text != null) computeOrbTextSize(innerD, text.length, compactRing = false) else 0f
    if (text != null) {
        drawCenteredText(
            nc = nc,
            text = text,
            cx = cx,
            cy = cy,
            textSizePx = textSize,
            colorInt = 0xFF334E58.toInt(),
            typeface = Typeface.DEFAULT_BOLD,
            paint = textPaint,
            shadowRadius = (diameter * 0.025f).coerceIn(0.8f, 2.5f),
            shadowColor = 0x440F172A
        )
    }

    // Secondary translucent back aqua wave
    buildSineWavePath(backWavePath, left, top, innerD, waterY - amp * 0.28f, -phaseRad + 1.5f, amp * 0.85f, cycles = 1.3f)
    fillPaint.shader = null
    fillPaint.color = 0x7767E8F9
    nc.drawPath(backWavePath, fillPaint)

    // Primary vibrant aqua-cyan liquid wave rising strictly proportional to battery %
    buildSineWavePath(wavePath, left, top, innerD, waterY, phaseRad, amp, cycles = 1.4f)
    fillPaint.shader = LinearGradient(
        cx,
        (waterY - amp).coerceAtLeast(top),
        cx,
        top + innerD,
        intArrayOf(0xFF38E8F8.toInt(), 0xFF06B6D4.toInt(), 0xFF0891B2.toInt(), 0xFF0E7490.toInt()),
        floatArrayOf(0f, 0.28f, 0.72f, 1f),
        Shader.TileMode.CLAMP
    )
    nc.drawPath(wavePath, fillPaint)

    // Crisp bright crest shimmer along the water edge
    if (fill in 0.02f..0.98f) {
        strokePaint.reset()
        strokePaint.isAntiAlias = true
        strokePaint.style = Paint.Style.STROKE
        strokePaint.strokeWidth = (diameter * 0.028f).coerceIn(1f, 2.5f)
        strokePaint.color = 0xAAECFEFF.toInt()
        nc.drawPath(wavePath, strokePaint)
    }

    // Submerged portion of the percentage digits gleams crisp snow-white inside the aqua water
    if (text != null) {
        nc.save()
        nc.clipPath(wavePath)
        drawCenteredText(
            nc = nc,
            text = text,
            cx = cx,
            cy = cy,
            textSizePx = textSize,
            colorInt = 0xFFFFFFFF.toInt(),
            typeface = Typeface.DEFAULT_BOLD,
            paint = textPaint,
            shadowRadius = (diameter * 0.045f).coerceIn(1f, 4f),
            shadowColor = 0x88083344.toInt()
        )
        nc.restore()
    }

    nc.restore()

    // Crisp outer aqua-tinted recessed ring border
    strokePaint.reset()
    strokePaint.isAntiAlias = true
    strokePaint.style = Paint.Style.STROKE
    strokePaint.strokeWidth = borderW
    strokePaint.color = 0x9906B6D4.toInt()
    nc.drawCircle(cx, cy, innerR, strokePaint)
}

// =================================================================================================
// 4. CHROMA SPECTRUM RING (Dark Charcoal + Continuously Rainbow Hue-Cycling Neon Arc)
// =================================================================================================
private fun drawChromaSpectrumRing(
    nc: android.graphics.Canvas,
    cx: Float,
    cy: Float,
    radius: Float,
    fill: Float,
    phase: Float,
    text: String?,
    fillPaint: Paint,
    strokePaint: Paint,
    textPaint: Paint,
    matrix: Matrix
) {
    val diameter = radius * 2f
    val ringWidth = (diameter * 0.142f).coerceAtLeast(2.6f)
    val arcR = (radius - ringWidth * 0.68f).coerceAtLeast(2f)
    val sweep = (fill * 360f).coerceIn(if (fill > 0f) 10f else 0f, 360f)

    // Matte dark charcoal circular backdrop
    fillPaint.reset()
    fillPaint.isAntiAlias = true
    fillPaint.style = Paint.Style.FILL
    fillPaint.color = 0xFF151518.toInt()
    nc.drawCircle(cx, cy, radius, fillPaint)

    // Recessed jet-black groove track
    strokePaint.reset()
    strokePaint.isAntiAlias = true
    strokePaint.style = Paint.Style.STROKE
    strokePaint.strokeWidth = ringWidth
    strokePaint.strokeCap = Paint.Cap.ROUND
    strokePaint.color = 0xFF040406.toInt()
    nc.drawCircle(cx, cy, arcR, strokePaint)

    if (sweep > 0f) {
        val baseHue = (phase * 360f) % 360f
        val c1 = hsvToArgb(baseHue, 0.90f, 1.0f)
        val c2 = hsvToArgb((baseHue + 52f) % 360f, 0.92f, 1.0f)
        val c3 = hsvToArgb((baseHue + 108f) % 360f, 0.90f, 1.0f)

        val sweepShader = SweepGradient(
            cx,
            cy,
            intArrayOf(c1, c2, c3, c1),
            floatArrayOf(0f, 0.42f, 0.85f, 1f)
        )
        matrix.reset()
        matrix.postRotate(-90f, cx, cy)
        sweepShader.setLocalMatrix(matrix)

        val l = cx - arcR
        val t = cy - arcR
        val r = cx + arcR
        val b = cy + arcR

        // Soft glowing chroma halo
        strokePaint.shader = sweepShader
        strokePaint.alpha = 84
        strokePaint.strokeWidth = ringWidth * 1.55f
        nc.drawArc(l, t, r, b, -90f, sweep, false, strokePaint)

        // Primary rounded neon rainbow arc
        strokePaint.alpha = 255
        strokePaint.strokeWidth = ringWidth
        nc.drawArc(l, t, r, b, -90f, sweep, false, strokePaint)
    }

    if (text != null) {
        val innerHoleD = (arcR - ringWidth * 0.55f).coerceAtLeast(4f) * 2f
        drawCenteredText(
            nc = nc,
            text = text,
            cx = cx,
            cy = cy,
            textSizePx = computeOrbTextSize(innerHoleD, text.length, compactRing = true),
            colorInt = 0xFFFFFFFF.toInt(),
            typeface = Typeface.DEFAULT_BOLD,
            paint = textPaint,
            shadowRadius = 0f,
            shadowColor = 0
        )
    }
}

// =================================================================================================
// 5. CYBER AMBER RING (Pure Pitch-Black AMOLED + Vivid Gold Rounded Arc + Crisp Digital Readout)
// =================================================================================================
private fun drawCyberAmberRing(
    nc: android.graphics.Canvas,
    cx: Float,
    cy: Float,
    radius: Float,
    fill: Float,
    phase: Float,
    text: String?,
    fillPaint: Paint,
    strokePaint: Paint,
    textPaint: Paint
) {
    val diameter = radius * 2f
    val ringWidth = (diameter * 0.135f).coerceAtLeast(2.5f)
    val arcR = (radius - ringWidth * 0.65f).coerceAtLeast(2f)
    val sweep = (fill * 360f).coerceIn(if (fill > 0f) 10f else 0f, 360f)

    // Pure pitch-black AMOLED center
    fillPaint.reset()
    fillPaint.isAntiAlias = true
    fillPaint.style = Paint.Style.FILL
    fillPaint.color = 0xFF000000.toInt()
    nc.drawCircle(cx, cy, radius, fillPaint)

    // Sleek charcoal circular track
    strokePaint.reset()
    strokePaint.isAntiAlias = true
    strokePaint.style = Paint.Style.STROKE
    strokePaint.strokeWidth = ringWidth
    strokePaint.strokeCap = Paint.Cap.ROUND
    strokePaint.color = 0xFF28282B.toInt()
    nc.drawCircle(cx, cy, arcR, strokePaint)

    if (sweep > 0f) {
        val l = cx - arcR
        val t = cy - arcR
        val r = cx + arcR
        val b = cy + arcR

        // Warm subtle golden glow
        strokePaint.color = 0x44FFC700
        strokePaint.strokeWidth = ringWidth * 1.5f
        nc.drawArc(l, t, r, b, -90f, sweep, false, strokePaint)

        // Vivid golden yellow progress ring
        strokePaint.color = 0xFFFFC700.toInt()
        strokePaint.strokeWidth = ringWidth
        nc.drawArc(l, t, r, b, -90f, sweep, false, strokePaint)

        // Pulsing warm glint at the leading tip of the charging arc
        val pulse = 0.65f + 0.35f * sin(phase * 2f * PI.toFloat())
        val tipRad = Math.toRadians((-90f + sweep).toDouble())
        val tx = cx + cos(tipRad).toFloat() * arcR
        val ty = cy + sin(tipRad).toFloat() * arcR
        val glowAlpha = (pulse * 190f).toInt().coerceIn(0, 255)
        fillPaint.shader = RadialGradient(
            tx,
            ty,
            ringWidth * 0.9f,
            intArrayOf((glowAlpha shl 24) or 0x00FFFBEB, (glowAlpha / 2 shl 24) or 0x00FFC700, 0x00FFC700),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        nc.drawCircle(tx, ty, ringWidth * 0.9f, fillPaint)
    }

    if (text != null) {
        val innerHoleD = (arcR - ringWidth * 0.55f).coerceAtLeast(4f) * 2f
        drawCenteredText(
            nc = nc,
            text = text,
            cx = cx,
            cy = cy,
            textSizePx = computeOrbTextSize(innerHoleD, text.length, compactRing = true) * 0.96f,
            colorInt = 0xFFFFFFFF.toInt(),
            typeface = Typeface.MONOSPACE,
            fakeBold = true,
            paint = textPaint,
            shadowRadius = 0f,
            shadowColor = 0
        )
    }
}

// =================================================================================================
// 6. NEOMORPHIC AURORA ORB (Snow-White Disc + Orbiting Multi-Color Pastel Aurora Glow)
// =================================================================================================
private fun drawNeomorphicAuroraOrb(
    nc: android.graphics.Canvas,
    cx: Float,
    cy: Float,
    radius: Float,
    fill: Float,
    phase: Float,
    text: String?,
    fillPaint: Paint,
    strokePaint: Paint,
    textPaint: Paint,
    matrix: Matrix
) {
    val diameter = radius * 2f
    val discR = radius * 0.77f

    // Clean translucent frosty halo base so the orbiting aurora pops on dark or light wallpapers
    fillPaint.reset()
    fillPaint.isAntiAlias = true
    fillPaint.style = Paint.Style.FILL
    fillPaint.color = 0xFFF2F3F7.toInt()
    nc.drawCircle(cx, cy, radius, fillPaint)

    // Orbiting dreamy pastel-neon aurora comet rotating 360 degrees behind the white disc
    val orbitDeg = phase * 360f
    val auraR = radius * 0.84f
    val auraShader = SweepGradient(
        cx,
        cy,
        intArrayOf(
            0x00FF6B4A,
            0xCCFF6B4A.toInt(),
            0xEEF43F8E.toInt(),
            0xDDA855F7.toInt(),
            0xBB34D399.toInt(),
            0x66FBBF24.toInt(),
            0x00FF6B4A
        ),
        floatArrayOf(0f, 0.14f, 0.30f, 0.48f, 0.65f, 0.80f, 1f)
    )
    matrix.reset()
    matrix.postRotate(orbitDeg - 90f, cx, cy)
    auraShader.setLocalMatrix(matrix)

    strokePaint.reset()
    strokePaint.isAntiAlias = true
    strokePaint.style = Paint.Style.STROKE
    strokePaint.shader = auraShader
    strokePaint.strokeWidth = radius * 0.32f
    nc.drawCircle(cx, cy, auraR, strokePaint)

    // Secondary intense orbiting pastel glow spot right behind the rim
    val spotRad = Math.toRadians((orbitDeg - 40f).toDouble())
    val sx = cx + cos(spotRad).toFloat() * (discR * 0.94f)
    val sy = cy + sin(spotRad).toFloat() * (discR * 0.94f)
    val spotColor = hsvToArgb((phase * 360f + 15f) % 360f, 0.78f, 1.0f)
    fillPaint.shader = RadialGradient(
        sx,
        sy,
        radius * 0.56f,
        intArrayOf((0xCC shl 24) or (spotColor and 0x00FFFFFF), 0x00FFFFFF),
        floatArrayOf(0f, 1f),
        Shader.TileMode.CLAMP
    )
    nc.drawCircle(sx, sy, radius * 0.56f, fillPaint)

    // Elevated minimal snow-white neomorphic circle
    fillPaint.shader = RadialGradient(
        cx - discR * 0.2f,
        cy - discR * 0.25f,
        discR * 1.25f,
        intArrayOf(0xFFFFFFFF.toInt(), 0xFFFAFBFD.toInt(), 0xFFF1F3F6.toInt()),
        floatArrayOf(0f, 0.75f, 1f),
        Shader.TileMode.CLAMP
    )
    nc.drawCircle(cx, cy, discR, fillPaint)

    // Delicate inner pastel progress hairline hugging the white disc proportional to battery %
    val sweep = (fill * 360f).coerceIn(0f, 360f)
    if (sweep > 0f) {
        val rimStroke = (diameter * 0.036f).coerceIn(1f, 3f)
        val innerArcR = discR - rimStroke * 0.8f
        strokePaint.reset()
        strokePaint.isAntiAlias = true
        strokePaint.style = Paint.Style.STROKE
        strokePaint.strokeCap = Paint.Cap.ROUND
        strokePaint.strokeWidth = rimStroke
        strokePaint.shader = auraShader
        nc.drawArc(
            cx - innerArcR,
            cy - innerArcR,
            cx + innerArcR,
            cy + innerArcR,
            -90f,
            sweep,
            false,
            strokePaint
        )
    }

    if (text != null) {
        drawCenteredText(
            nc = nc,
            text = text,
            cx = cx,
            cy = cy,
            textSizePx = computeOrbTextSize(discR * 2f, text.length, compactRing = false) * 0.92f,
            colorInt = 0xFF18181B.toInt(),
            typeface = Typeface.DEFAULT,
            fakeBold = false,
            paint = textPaint,
            shadowRadius = 0f,
            shadowColor = 0
        )
    }

    // Subtle crisp outer hairline so the white neomorphic bubble stays defined on light wallpapers
    strokePaint.reset()
    strokePaint.isAntiAlias = true
    strokePaint.style = Paint.Style.STROKE
    strokePaint.strokeWidth = (diameter * 0.02f).coerceIn(0.8f, 1.5f)
    strokePaint.color = 0x240F172A
    nc.drawCircle(cx, cy, radius - strokePaint.strokeWidth * 0.5f, strokePaint)
}

// =================================================================================================
// 7. ULTRAVIOLET NEON ARC (Elevated Pure White Circle + Black→Violet→Magenta Glowing Ribbon Arc)
// =================================================================================================
private fun drawUltravioletNeonArc(
    nc: android.graphics.Canvas,
    cx: Float,
    cy: Float,
    radius: Float,
    fill: Float,
    phase: Float,
    text: String?,
    fillPaint: Paint,
    strokePaint: Paint,
    textPaint: Paint,
    matrix: Matrix
) {
    val diameter = radius * 2f
    val arcStroke = (diameter * 0.105f).coerceAtLeast(2.2f)
    val discR = (radius * 0.75f).coerceAtLeast(2f)
    val arcR = discR + arcStroke * 0.32f
    val sweep = (fill * 360f).coerceIn(if (fill > 0f) 14f else 0f, 360f)

    // Soft bright white studio outer halo backing
    fillPaint.reset()
    fillPaint.isAntiAlias = true
    fillPaint.style = Paint.Style.FILL
    fillPaint.color = 0xFFF8F7FA.toInt()
    nc.drawCircle(cx, cy, radius, fillPaint)

    // Lush pulsing neon magenta/purple bloom behind the active arc
    if (sweep > 0f) {
        val pulse = 0.78f + 0.22f * sin(phase * 2f * PI.toFloat())
        val l = cx - arcR
        val t = cy - arcR
        val r = cx + arcR
        val b = cy + arcR

        // Magenta outer bloom aura
        val glowAlpha = (pulse * 120f).toInt().coerceIn(0, 255)
        strokePaint.reset()
        strokePaint.isAntiAlias = true
        strokePaint.style = Paint.Style.STROKE
        strokePaint.strokeCap = Paint.Cap.ROUND
        strokePaint.color = (glowAlpha shl 24) or 0x00D946EF
        strokePaint.strokeWidth = arcStroke * 2.15f
        nc.drawArc(l, t, r, b, -90f, sweep, false, strokePaint)

        // Obsidian Black → Royal Purple → Electric Magenta gradient arc
        val frac = (sweep / 360f).coerceIn(0.08f, 1f)
        val arcShader = SweepGradient(
            cx,
            cy,
            intArrayOf(
                0xFF0E0E12.toInt(),
                0xFF3B0764.toInt(),
                0xFF9333EA.toInt(),
                0xFFD946EF.toInt(),
                0xFFF0ABFC.toInt()
            ),
            floatArrayOf(0f, frac * 0.30f, frac * 0.65f, frac * 0.92f, frac)
        )
        matrix.reset()
        matrix.postRotate(-90f, cx, cy)
        arcShader.setLocalMatrix(matrix)

        strokePaint.shader = arcShader
        strokePaint.alpha = 255
        strokePaint.strokeWidth = arcStroke
        nc.drawArc(l, t, r, b, -90f, sweep, false, strokePaint)
    }

    // Soft elevation drop shadow + crisp elevated pure white center disc
    fillPaint.shader = null
    fillPaint.color = 0x220F172A
    nc.drawCircle(cx, cy + diameter * 0.015f, discR + diameter * 0.012f, fillPaint)

    fillPaint.color = 0xFFFFFFFF.toInt()
    nc.drawCircle(cx, cy, discR, fillPaint)

    if (text != null) {
        drawCenteredText(
            nc = nc,
            text = text,
            cx = cx,
            cy = cy,
            textSizePx = computeOrbTextSize(discR * 2f, text.length, compactRing = false) * 0.92f,
            colorInt = 0xFF3F3F46.toInt(),
            typeface = Typeface.DEFAULT,
            fakeBold = false,
            paint = textPaint,
            shadowRadius = 0f,
            shadowColor = 0
        )
    }

    // Subtle crisp outer hairline so the white studio edge pops cleanly on light status bars
    strokePaint.reset()
    strokePaint.isAntiAlias = true
    strokePaint.style = Paint.Style.STROKE
    strokePaint.strokeWidth = (diameter * 0.02f).coerceIn(0.8f, 1.5f)
    strokePaint.color = 0x240F172A
    nc.drawCircle(cx, cy, radius - strokePaint.strokeWidth * 0.5f, strokePaint)
}

// =================================================================================================
// 8. MONOCHROME INK WAVE (Editorial B&W Liquid Wave + Inverted Serif Waterline Digits)
// =================================================================================================
private fun drawMonochromeInkWave(
    nc: android.graphics.Canvas,
    cx: Float,
    cy: Float,
    radius: Float,
    fill: Float,
    phase: Float,
    text: String?,
    circlePath: Path,
    wavePath: Path,
    backWavePath: Path,
    fillPaint: Paint,
    strokePaint: Paint,
    textPaint: Paint
) {
    val diameter = radius * 2f
    val borderW = (diameter * 0.032f).coerceAtLeast(1f)
    val innerR = (radius - borderW * 0.55f).coerceAtLeast(1f)
    val left = cx - innerR
    val top = cy - innerR
    val innerD = innerR * 2f

    // Pure white editorial canvas
    fillPaint.reset()
    fillPaint.isAntiAlias = true
    fillPaint.style = Paint.Style.FILL
    fillPaint.color = 0xFFFFFFFF.toInt()
    nc.drawCircle(cx, cy, innerR, fillPaint)

    circlePath.reset()
    circlePath.addCircle(cx, cy, innerR, Path.Direction.CW)

    nc.save()
    nc.clipPath(circlePath)

    val amp = if (fill <= 0.02f || fill >= 0.98f) 0f else (innerD * 0.064f).coerceIn(1.1f, 6.5f)
    val waterY = computeWaveWaterlineY(top, innerD, fill, amp)
    val phaseRad = (phase * 2.0 * PI).toFloat()

    // Upper dry Serif digits in sharp jet black
    val textSize = if (text != null) computeOrbTextSize(innerD, text.length, compactRing = false) * 1.04f else 0f
    if (text != null) {
        drawCenteredText(
            nc = nc,
            text = text,
            cx = cx,
            cy = cy,
            textSizePx = textSize,
            colorInt = 0xFF0A0A0C.toInt(),
            typeface = Typeface.SERIF,
            fakeBold = false,
            paint = textPaint,
            shadowRadius = 0f,
            shadowColor = 0
        )
    }

    // Back charcoal wave crest sheen
    buildSineWavePath(backWavePath, left, top, innerD, waterY - amp * 0.30f, -phaseRad + 1.9f, amp * 0.9f, cycles = 1.25f)
    fillPaint.color = 0x553F3F46
    nc.drawPath(backWavePath, fillPaint)

    // Front jet-black ink liquid wave
    buildSineWavePath(wavePath, left, top, innerD, waterY, phaseRad, amp, cycles = 1.35f)
    fillPaint.color = 0xFF0A0A0C.toInt()
    nc.drawPath(wavePath, fillPaint)

    // Submerged Serif digits inverted to pure crisp white inside the ink wave!
    if (text != null) {
        nc.save()
        nc.clipPath(wavePath)
        drawCenteredText(
            nc = nc,
            text = text,
            cx = cx,
            cy = cy,
            textSizePx = textSize,
            colorInt = 0xFFFFFFFF.toInt(),
            typeface = Typeface.SERIF,
            fakeBold = false,
            paint = textPaint,
            shadowRadius = 0f,
            shadowColor = 0
        )
        nc.restore()
    }

    nc.restore()

    // Razor-sharp hairline black border
    strokePaint.reset()
    strokePaint.isAntiAlias = true
    strokePaint.style = Paint.Style.STROKE
    strokePaint.strokeWidth = borderW
    strokePaint.color = 0xFF18181B.toInt()
    nc.drawCircle(cx, cy, innerR, strokePaint)
}

// =================================================================================================
// 9. IRIDESCENT LIQUID GLASS (Obsidian Glass + Gold→Mint→Cyan→Violet Liquid + Micro-Bubbles + Live %)
// =================================================================================================
private fun drawIridescentLiquidGlass(
    nc: android.graphics.Canvas,
    cx: Float,
    cy: Float,
    radius: Float,
    fill: Float,
    phase: Float,
    text: String?,
    circlePath: Path,
    wavePath: Path,
    backWavePath: Path,
    fillPaint: Paint,
    strokePaint: Paint,
    textPaint: Paint
) {
    val diameter = radius * 2f
    val rimW = (diameter * 0.042f).coerceAtLeast(1.3f)
    val innerR = (radius - rimW * 0.6f).coerceAtLeast(1f)
    val left = cx - innerR
    val top = cy - innerR
    val innerD = innerR * 2f

    // Deep glossy obsidian glass chamber
    fillPaint.reset()
    fillPaint.isAntiAlias = true
    fillPaint.style = Paint.Style.FILL
    fillPaint.shader = LinearGradient(
        cx,
        top,
        cx,
        top + innerD,
        intArrayOf(0xFF10131C.toInt(), 0xFF07080D.toInt(), 0xFF0B0E18.toInt()),
        null,
        Shader.TileMode.CLAMP
    )
    nc.drawCircle(cx, cy, innerR, fillPaint)

    circlePath.reset()
    circlePath.addCircle(cx, cy, innerR, Path.Direction.CW)

    nc.save()
    nc.clipPath(circlePath)

    // Subtle iridescent ambient glow reflected on the glass chamber behind the liquid
    val shimmerShift = sin(phase * 2f * PI.toFloat()) * innerR * 0.14f
    val iridescentColors = intArrayOf(
        0xFFFFBE2E.toInt(), // Solar Amber-Gold
        0xFFFDE047.toInt(), // Warm Lemon Gold
        0xFF5EEAD4.toInt(), // Luminous Mint-Aqua
        0xFF22D3EE.toInt(), // Electric Sky Cyan
        0xFF60A5FA.toInt(), // Vivid Azure
        0xFFA855F7.toInt()  // Iridescent Violet
    )
    val iridescentStops = floatArrayOf(0f, 0.20f, 0.44f, 0.65f, 0.84f, 1f)

    // Rise strictly proportional to real battery %, keeping a subtle iridescent floor glow at very low %
    val effectiveFill = fill.coerceIn(0f, 1f)
    val amp = if (fill <= 0.02f || fill >= 0.98f) 0f else (innerD * 0.072f).coerceIn(1.3f, 7f)
    val waterY = computeWaveWaterlineY(top, innerD, effectiveFill, amp)
    val phaseRad = (phase * 2.0 * PI).toFloat()

    // Soft glowing iridescent aura rising right above the liquid surface inside the dark glass
    if (effectiveFill > 0f) {
        fillPaint.shader = LinearGradient(
            left + shimmerShift,
            waterY,
            left + innerD + shimmerShift,
            waterY,
            iridescentColors,
            iridescentStops,
            Shader.TileMode.CLAMP
        )
        fillPaint.alpha = 58
        nc.drawRect(left, (waterY - innerD * 0.22f).coerceAtLeast(top), left + innerD, top + innerD, fillPaint)
        fillPaint.alpha = 255
    }

    // Secondary translucent iridescent back wave
    buildSineWavePath(backWavePath, left, top, innerD, waterY - amp * 0.35f, -phaseRad + 1.4f, amp * 0.95f, cycles = 1.4f)
    fillPaint.shader = LinearGradient(
        left - shimmerShift,
        waterY,
        left + innerD - shimmerShift,
        waterY,
        iridescentColors,
        iridescentStops,
        Shader.TileMode.CLAMP
    )
    fillPaint.alpha = 115
    nc.drawPath(backWavePath, fillPaint)
    fillPaint.alpha = 255

    // Primary vibrant iridescent glass liquid wave
    buildSineWavePath(wavePath, left, top, innerD, waterY, phaseRad, amp, cycles = 1.5f)
    fillPaint.shader = LinearGradient(
        left + shimmerShift,
        waterY,
        left + innerD + shimmerShift,
        waterY,
        iridescentColors,
        iridescentStops,
        Shader.TileMode.CLAMP
    )
    nc.drawPath(wavePath, fillPaint)

    // Luminous pearlescent top meniscus edge highlight along the wave crest
    if (fill in 0.02f..0.98f) {
        strokePaint.reset()
        strokePaint.isAntiAlias = true
        strokePaint.style = Paint.Style.STROKE
        strokePaint.strokeWidth = (diameter * 0.026f).coerceIn(0.9f, 2.2f)
        strokePaint.color = 0xAAFFFFFF.toInt()
        nc.drawPath(wavePath, strokePaint)
    }

    // Rising glass fizz micro-bubbles inside the iridescent liquid (matching frames 00:02–00:07 of Video #6!)
    if (effectiveFill > 0.1f) {
        nc.save()
        nc.clipPath(wavePath)
        strokePaint.reset()
        strokePaint.isAntiAlias = true
        strokePaint.style = Paint.Style.STROKE
        strokePaint.strokeWidth = (diameter * 0.014f).coerceIn(0.6f, 1.4f)
        fillPaint.shader = null

        val bubbleCount = 10
        val liquidSpan = ((top + innerD) - waterY).coerceAtLeast(innerD * 0.18f)
        for (i in 0 until bubbleCount) {
            val seed = (i * 0.273f + 0.07f) % 1f
            val prog = (phase * 1.15f + seed) % 1f
            val bx = left + innerD * (0.16f + 0.68f * ((i * 0.37f + 0.12f) % 1f)) +
                sin(phaseRad * 1.3f + i * 1.7f) * (innerD * 0.032f)
            val by = (top + innerD) - prog * liquidSpan
            val br = innerD * (0.018f + (i % 3) * 0.010f)
            val bAlpha = (sin(prog * PI.toFloat()).coerceIn(0f, 1f) * 195f).toInt().coerceIn(0, 255)
            fillPaint.color = ((bAlpha / 3) shl 24) or 0x00FFFFFF
            nc.drawCircle(bx, by, br, fillPaint)
            strokePaint.color = (bAlpha shl 24) or 0x00FFFFFF
            nc.drawCircle(bx, by, br, strokePaint)
        }
        nc.restore()
    }

    // Curved crystal glass specular dome reflection at top lip
    fillPaint.shader = LinearGradient(
        cx,
        top,
        cx,
        top + innerD * 0.42f,
        intArrayOf(0x52FFFFFF, 0x16FFFFFF, 0x00FFFFFF),
        floatArrayOf(0f, 0.55f, 1f),
        Shader.TileMode.CLAMP
    )
    nc.drawOval(
        cx - innerR * 0.78f,
        top + innerR * 0.06f,
        cx + innerR * 0.78f,
        top + innerR * 0.62f,
        fillPaint
    )

    nc.restore()

    // Iridescent crystal rim highlight
    strokePaint.reset()
    strokePaint.isAntiAlias = true
    strokePaint.style = Paint.Style.STROKE
    strokePaint.strokeWidth = rimW
    strokePaint.shader = LinearGradient(
        left,
        cy,
        left + innerD,
        cy,
        intArrayOf(0xAAFFBE2E.toInt(), 0xAAFFFFFF.toInt(), 0xAA38BDF8.toInt(), 0xAAA855F7.toInt()),
        null,
        Shader.TileMode.CLAMP
    )
    nc.drawCircle(cx, cy, innerR, strokePaint)

    // Live battery % centered cleanly (replacing "Subscribe" per user specification!)
    if (text != null) {
        drawCenteredText(
            nc = nc,
            text = text,
            cx = cx,
            cy = cy,
            textSizePx = computeOrbTextSize(innerD, text.length, compactRing = false),
            colorInt = 0xFFFFFFFF.toInt(),
            typeface = Typeface.DEFAULT_BOLD,
            paint = textPaint,
            shadowRadius = (diameter * 0.075f).coerceIn(1.8f, 6.5f),
            shadowColor = 0xCC05070D.toInt()
        )
    }
}

// =================================================================================================
// Shared Procedural Wave, Color & Typography Helpers
// =================================================================================================

private fun buildSineWavePath(
    path: Path,
    left: Float,
    top: Float,
    diameter: Float,
    waterlineY: Float,
    phaseRad: Float,
    amplitudePx: Float,
    cycles: Float
) {
    path.reset()
    val startX = left - 2f
    val endX = left + diameter + 2f
    val bottomY = top + diameter + 4f
    val steps = 32
    val span = endX - startX

    val firstY = waterlineY + sin(phaseRad) * amplitudePx
    path.moveTo(startX, bottomY)
    path.lineTo(startX, firstY)
    for (i in 1..steps) {
        val t = i.toFloat() / steps
        val x = startX + t * span
        val angle = (t * cycles * 2.0 * PI).toFloat() + phaseRad
        val y = waterlineY + sin(angle) * amplitudePx
        path.lineTo(x, y)
    }
    path.lineTo(endX, bottomY)
    path.close()
}

private fun computeOrbTextSize(
    availableDiameter: Float,
    charCount: Int,
    compactRing: Boolean
): Float {
    val factor = when {
        compactRing && charCount >= 4 -> 0.32f
        compactRing && charCount == 3 -> 0.39f
        compactRing -> 0.45f
        charCount >= 4 -> 0.27f
        charCount == 3 -> 0.33f
        else -> 0.38f
    }
    return (availableDiameter * factor).coerceAtLeast(6f)
}

private fun drawCenteredText(
    nc: android.graphics.Canvas,
    text: String,
    cx: Float,
    cy: Float,
    textSizePx: Float,
    colorInt: Int,
    typeface: Typeface,
    paint: Paint,
    fakeBold: Boolean = false,
    shadowRadius: Float = 0f,
    shadowColor: Int = 0
) {
    paint.reset()
    paint.isAntiAlias = true
    paint.textAlign = Paint.Align.CENTER
    paint.textSize = textSizePx
    paint.color = colorInt
    paint.typeface = typeface
    paint.isFakeBoldText = fakeBold
    if (shadowRadius > 0f && shadowColor != 0) {
        paint.setShadowLayer(shadowRadius, 0f, shadowRadius * 0.18f, shadowColor)
    } else {
        paint.clearShadowLayer()
    }
    val fm = paint.fontMetrics
    val baseline = cy - (fm.ascent + fm.descent) / 2f
    nc.drawText(text, cx, baseline, paint)
}

/**
 * Shared guard controlling whether the separate circular secondary live-activity bubble should render.
 * Full-pill charging styles (such as Iridescent Liquid Glass Capsule) live directly inside the main
 * Dynamic Island capsule pill itself instead of spawning a separate circular bubble on the right.
 */
fun shouldShowSecondaryBubble(state: IslandUiState): Boolean {
    if (state.presentationMode != IslandPresentationMode.COMPACT_ACTIVITY) return false
    val secondary = state.secondaryActivity ?: return false
    if (secondary is LiveActivityItem.ChargingActivity &&
        state.settings.chargingAnimationStyle.isFullPillStyle
    ) {
        return false
    }
    return true
}

/**
 * Returns true when a real physical center front-camera punch-hole sits behind the collapsed
 * Dynamic Island pill's center, so full-pill charging text can frame around the camera lens
 * instead of being obscured by the hardware hole.
 */
fun isCenterCameraCutoutOverPill(
    cutout: CutoutGeometry,
    settings: IslandSettings,
    isPreviewMode: Boolean
): Boolean {
    if (isPreviewMode || !cutout.hasCutout) return false
    if (settings.islandScreenEdge != IslandScreenEdge.TOP) return false
    if (settings.offsetYDp >= 14f) return false
    if (cutout.screenWidthPx <= 0) return false
    val distFromCenter = abs(cutout.centerXpx - (cutout.screenWidthPx / 2f))
    return distFromCenter < cutout.screenWidthPx * 0.12f
}

/**
 * Full-pill Iridescent Liquid Glass Capsule renderer matching the holographic glass pill design:
 * obsidian glass chamber, rising Gold -> Mint -> Cyan -> Violet dual sine waves strictly proportional
 * to battery %, rising glass micro-bubbles, crystal top reflection, and crisp centered live %.
 */
@Composable
fun IridescentGlassChargingCapsule(
    batteryPercent: Int,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
    outerGlowPadding: Dp = 0.dp,
    useBanglaNumerals: Boolean = false,
    reducedMotion: Boolean = false,
    showCenterPercent: Boolean = true
) {
    val clampedPct = batteryPercent.coerceIn(0, 100)
    val fillFraction = computeChargingFillFraction(clampedPct)
    val badgeText = remember(clampedPct, useBanglaNumerals) {
        formatChargingBadgeText(clampedPct, useBanglaNumerals, includePercentSign = true)
    }

    val phase = if (reducedMotion) {
        0.25f
    } else {
        val transition = rememberInfiniteTransition(label = "iridescent_capsule_charging")
        val anim by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2800, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "iridescent_capsule_phase"
        )
        anim
    }

    val capsulePath = remember { Path() }
    val frontWavePath = remember { Path() }
    val backWavePath = remember { Path() }
    val fillPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val strokePaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val textPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }

    Canvas(modifier = modifier) {
        val totalW = this.size.width
        val totalH = this.size.height
        if (totalW <= 2f || totalH <= 2f) return@Canvas

        val padPx = outerGlowPadding.toPx().coerceIn(0f, minOf(totalW, totalH) * 0.25f)
        val left = padPx
        val top = padPx
        val w = (totalW - padPx * 2f).coerceAtLeast(2f)
        val h = (totalH - padPx * 2f).coerceAtLeast(2f)
        val right = left + w
        val bottom = top + h
        val cr = cornerRadius.toPx().coerceIn(2f, minOf(w, h) / 2f)
        val phaseRad = (phase * 2.0 * PI).toFloat()
        val shimmerShift = sin(phaseRad) * w * 0.08f

        val iridescentColors = intArrayOf(
            0xFFFFAD1F.toInt(), // Solar Amber-Gold
            0xFFFDE047.toInt(), // Luminous Lemon-Gold
            0xFF6EE7B7.toInt(), // Translucent Mint
            0xFF22D3EE.toInt(), // Electric Aqua-Cyan
            0xFF60A5FA.toInt(), // Vivid Sky-Azure
            0xFFA855F7.toInt()  // Iridescent Violet
        )
        val iridescentStops = floatArrayOf(0f, 0.20f, 0.42f, 0.64f, 0.82f, 1f)

        drawIntoCanvas { canvas ->
            val nc = canvas.nativeCanvas

            // Optional soft iridescent outer glow halo around the glass capsule (preview / expanded cards)
            if (padPx >= 1.5f) {
                strokePaint.reset()
                strokePaint.isAntiAlias = true
                strokePaint.style = Paint.Style.STROKE
                strokePaint.shader = LinearGradient(
                    left,
                    top + h / 2f,
                    right,
                    top + h / 2f,
                    iridescentColors,
                    iridescentStops,
                    Shader.TileMode.CLAMP
                )
                strokePaint.alpha = 46
                strokePaint.strokeWidth = padPx * 1.9f
                nc.drawRoundRect(left, top, right, bottom, cr, cr, strokePaint)

                strokePaint.alpha = 78
                strokePaint.strokeWidth = padPx * 0.95f
                nc.drawRoundRect(left, top, right, bottom, cr, cr, strokePaint)
                strokePaint.alpha = 255
            }

            // Deep glossy obsidian glass capsule chamber
            capsulePath.reset()
            capsulePath.addRoundRect(left, top, right, bottom, cr, cr, Path.Direction.CW)

            fillPaint.reset()
            fillPaint.isAntiAlias = true
            fillPaint.style = Paint.Style.FILL
            fillPaint.shader = LinearGradient(
                left,
                top,
                left,
                bottom,
                intArrayOf(0xFF0E1018.toInt(), 0xFF05060B.toInt(), 0xFF0B0E18.toInt()),
                null,
                Shader.TileMode.CLAMP
            )
            nc.drawPath(capsulePath, fillPaint)

            nc.save()
            nc.clipPath(capsulePath)

            val amp = if (fillFraction <= 0.02f || fillFraction >= 0.98f) 0f else (h * 0.11f).coerceIn(1.4f, 6.5f)
            val waterY = computeWaveWaterlineY(top, h, fillFraction, amp)
            val cycles = (w / h).coerceIn(1.3f, 2.8f)

            // Soft iridescent internal bloom rising slightly above the liquid crest inside the black glass
            if (fillFraction > 0f) {
                fillPaint.shader = LinearGradient(
                    left + shimmerShift,
                    waterY,
                    right + shimmerShift,
                    waterY,
                    iridescentColors,
                    iridescentStops,
                    Shader.TileMode.CLAMP
                )
                fillPaint.alpha = 64
                nc.drawRect(left, (waterY - h * 0.28f).coerceAtLeast(top), right, bottom, fillPaint)
                fillPaint.alpha = 255
            }

            // Back translucent iridescent wave
            buildCapsuleWavePath(
                path = backWavePath,
                left = left,
                width = w,
                bottom = bottom,
                waterlineY = waterY - amp * 0.32f,
                phaseRad = -phaseRad + 1.5f,
                amplitudePx = amp * 0.90f,
                cycles = cycles * 0.92f
            )
            fillPaint.shader = LinearGradient(
                left - shimmerShift,
                waterY,
                right - shimmerShift,
                waterY,
                iridescentColors,
                iridescentStops,
                Shader.TileMode.CLAMP
            )
            fillPaint.alpha = 118
            nc.drawPath(backWavePath, fillPaint)
            fillPaint.alpha = 255

            // Front vibrant iridescent liquid wave rising strictly proportional to battery %
            buildCapsuleWavePath(
                path = frontWavePath,
                left = left,
                width = w,
                bottom = bottom,
                waterlineY = waterY,
                phaseRad = phaseRad,
                amplitudePx = amp,
                cycles = cycles
            )
            fillPaint.shader = LinearGradient(
                left + shimmerShift,
                waterY,
                right + shimmerShift,
                waterY,
                iridescentColors,
                iridescentStops,
                Shader.TileMode.CLAMP
            )
            nc.drawPath(frontWavePath, fillPaint)

            // Pearlescent bright specular meniscus line along the rolling liquid wave crest
            if (fillFraction in 0.02f..0.98f) {
                strokePaint.reset()
                strokePaint.isAntiAlias = true
                strokePaint.style = Paint.Style.STROKE
                strokePaint.strokeWidth = (h * 0.036f).coerceIn(0.9f, 2.2f)
                strokePaint.color = 0xBBFFFFFF.toInt()
                nc.drawPath(frontWavePath, strokePaint)
            }

            // Rising glass fizz micro-bubbles inside the liquid (matching the video's sparkling bubbles!)
            if (fillFraction > 0.08f) {
                nc.save()
                nc.clipPath(frontWavePath)
                strokePaint.reset()
                strokePaint.isAntiAlias = true
                strokePaint.style = Paint.Style.STROKE
                strokePaint.strokeWidth = (h * 0.022f).coerceIn(0.6f, 1.4f)
                fillPaint.shader = null

                val bubbleCount = 16
                val liquidSpan = (bottom - waterY).coerceAtLeast(h * 0.18f)
                for (i in 0 until bubbleCount) {
                    val seed = (i * 0.197f + 0.05f) % 1f
                    val prog = (phase * 1.15f + seed) % 1f
                    val bx = left + w * (0.08f + 0.84f * ((i * 0.317f + 0.06f) % 1f)) +
                        sin(phaseRad * 1.3f + i * 1.6f) * (h * 0.05f)
                    val by = bottom - prog * liquidSpan
                    val br = h * (0.024f + (i % 3) * 0.014f)
                    val bAlpha = (sin(prog * PI.toFloat()).coerceIn(0f, 1f) * 205f).toInt().coerceIn(0, 255)
                    fillPaint.color = ((bAlpha / 3) shl 24) or 0x00FFFFFF
                    nc.drawCircle(bx, by, br, fillPaint)
                    strokePaint.color = (bAlpha shl 24) or 0x00FFFFFF
                    nc.drawCircle(bx, by, br, strokePaint)
                }
                nc.restore()
            }

            // Curved crystal glass specular top reflection across the upper capsule lip
            fillPaint.shader = LinearGradient(
                left,
                top,
                left,
                top + h * 0.44f,
                intArrayOf(0x4AFFFFFF, 0x16FFFFFF, 0x00FFFFFF),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP
            )
            nc.drawRoundRect(
                left + w * 0.03f,
                top + h * 0.04f,
                right - w * 0.03f,
                top + h * 0.46f,
                cr * 0.85f,
                cr * 0.85f,
                fillPaint
            )

            nc.restore()

            // Sleek iridescent-crystal glass rim border around the capsule
            val rimW = (h * 0.036f).coerceIn(1.1f, 2.2f)
            strokePaint.reset()
            strokePaint.isAntiAlias = true
            strokePaint.style = Paint.Style.STROKE
            strokePaint.strokeWidth = rimW
            strokePaint.shader = LinearGradient(
                left,
                top,
                right,
                bottom,
                intArrayOf(
                    0xAAFFFFFF.toInt(),
                    0x88FFBE2E.toInt(),
                    0x9938BDF8.toInt(),
                    0xAAA855F7.toInt()
                ),
                null,
                Shader.TileMode.CLAMP
            )
            nc.drawRoundRect(
                left + rimW * 0.5f,
                top + rimW * 0.5f,
                right - rimW * 0.5f,
                bottom - rimW * 0.5f,
                cr,
                cr,
                strokePaint
            )

            // Crisp snow-white live battery % right where "Subscribe" sits in the video
            if (showCenterPercent) {
                val textSizePx = (h * 0.46f).coerceIn(10f, w * 0.28f)
                drawCenteredText(
                    nc = nc,
                    text = badgeText,
                    cx = left + w / 2f,
                    cy = top + h / 2f,
                    textSizePx = textSizePx,
                    colorInt = 0xFFFFFFFF.toInt(),
                    typeface = Typeface.DEFAULT_BOLD,
                    paint = textPaint,
                    shadowRadius = (h * 0.10f).coerceIn(2f, 7f),
                    shadowColor = 0xCC04060C.toInt()
                )
            }
        }
    }
}

private fun buildCapsuleWavePath(
    path: Path,
    left: Float,
    width: Float,
    bottom: Float,
    waterlineY: Float,
    phaseRad: Float,
    amplitudePx: Float,
    cycles: Float
) {
    path.reset()
    val startX = left - 2f
    val endX = left + width + 2f
    val bottomY = bottom + 4f
    val steps = 40
    val span = endX - startX

    val firstY = waterlineY + sin(phaseRad) * amplitudePx
    path.moveTo(startX, bottomY)
    path.lineTo(startX, firstY)
    for (i in 1..steps) {
        val t = i.toFloat() / steps
        val x = startX + t * span
        val angle = (t * cycles * 2.0 * PI).toFloat() + phaseRad
        val y = waterlineY + sin(angle) * amplitudePx
        path.lineTo(x, y)
    }
    path.lineTo(endX, bottomY)
    path.close()
}

private fun hsvToArgb(hueDeg: Float, saturation: Float, value: Float): Int {
    val h = ((hueDeg % 360f) + 360f) % 360f
    val c = value * saturation
    val x = c * (1f - kotlin.math.abs((h / 60f) % 2f - 1f))
    val m = value - c
    val (r1, g1, b1) = when {
        h < 60f -> Triple(c, x, 0f)
        h < 120f -> Triple(x, c, 0f)
        h < 180f -> Triple(0f, c, x)
        h < 240f -> Triple(0f, x, c)
        h < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    val r = ((r1 + m) * 255f).toInt().coerceIn(0, 255)
    val g = ((g1 + m) * 255f).toInt().coerceIn(0, 255)
    val b = ((b1 + m) * 255f).toInt().coerceIn(0, 255)
    return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
}
