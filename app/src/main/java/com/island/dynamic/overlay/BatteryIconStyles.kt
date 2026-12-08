package com.island.dynamic.overlay

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.island.dynamic.core.util.Formatters
import com.island.dynamic.domain.model.BatteryIconStyle

fun BatteryIconStyle.rendersPercentInside(): Boolean = when (this) {
    BatteryIconStyle.IPHONE_PILL,
    BatteryIconStyle.HYPEROS_CAPSULE,
    BatteryIconStyle.MINIMAL_BADGE -> true
    else -> false
}

fun BatteryIconStyle.displayName(): String = when (this) {
    BatteryIconStyle.IPHONE_PILL -> "iPhone Pill"
    BatteryIconStyle.IOS_CLASSIC -> "iOS Classic"
    BatteryIconStyle.RING_GAUGE -> "Circular Ring"
    BatteryIconStyle.SEGMENTED_CELLS -> "5-Cell Energy"
    BatteryIconStyle.HYPEROS_CAPSULE -> "HyperOS Wide"
    BatteryIconStyle.VERTICAL_CAPSULE -> "Vertical Glass"
    BatteryIconStyle.NEON_BOLT -> "Neon Bolt"
    BatteryIconStyle.MINIMAL_BADGE -> "Minimal Badge"
    BatteryIconStyle.DOT_MATRIX -> "Dot Matrix"
    BatteryIconStyle.CLASSIC_VERTICAL -> "Classic Bolt"
}

@Composable
fun ThemedBatteryIndicator(
    style: BatteryIconStyle,
    batteryPercent: Int,
    isCharging: Boolean,
    isFastCharging: Boolean,
    showPercent: Boolean,
    showIcon: Boolean,
    useBanglaNumerals: Boolean,
    fgColor: Color,
    fontScale: Float = 1.0f,
    modifier: Modifier = Modifier
) {
    val pct = batteryPercent.coerceIn(0, 100)
    val fillFraction = (pct / 100f).coerceIn(0.05f, 1f)
    val chargeColor = when {
        isFastCharging -> Color(0xFF38BDF8)
        isCharging -> Color(0xFF22C55E)
        pct <= 15 -> Color(0xFFEF4444)
        else -> fgColor
    }
    val pctLabel = Formatters.toBanglaNumeralsIfNeeded("$pct", useBanglaNumerals)
    val pctFullLabel = Formatters.toBanglaNumeralsIfNeeded("$pct%", useBanglaNumerals)

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        if (showPercent && !style.rendersPercentInside()) {
            Text(
                text = pctFullLabel,
                color = if (pct <= 15 && !isCharging) Color(0xFFEF4444) else fgColor,
                fontSize = (11f * fontScale).sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }

        if (showIcon || style.rendersPercentInside()) {
            when (style) {
                BatteryIconStyle.IPHONE_PILL -> IphonePillBattery(
                    pctLabel = pctLabel,
                    showPct = showPercent,
                    fillFraction = fillFraction,
                    isCharging = isCharging,
                    accent = chargeColor,
                    fgColor = fgColor
                )

                BatteryIconStyle.IOS_CLASSIC -> IosClassicBattery(
                    fillFraction = fillFraction,
                    isCharging = isCharging,
                    accent = chargeColor,
                    fgColor = fgColor
                )

                BatteryIconStyle.RING_GAUGE -> RingGaugeBattery(
                    pctLabel = pctLabel,
                    fillFraction = fillFraction,
                    isCharging = isCharging,
                    accent = chargeColor,
                    fgColor = fgColor
                )

                BatteryIconStyle.SEGMENTED_CELLS -> SegmentedCellsBattery(
                    pct = pct,
                    isCharging = isCharging,
                    accent = chargeColor,
                    fgColor = fgColor
                )

                BatteryIconStyle.HYPEROS_CAPSULE -> HyperOsCapsuleBattery(
                    pctLabel = pctLabel,
                    showPct = showPercent,
                    fillFraction = fillFraction,
                    isCharging = isCharging,
                    accent = chargeColor,
                    fgColor = fgColor
                )

                BatteryIconStyle.VERTICAL_CAPSULE -> VerticalCapsuleBattery(
                    fillFraction = fillFraction,
                    isCharging = isCharging,
                    accent = chargeColor,
                    fgColor = fgColor
                )

                BatteryIconStyle.NEON_BOLT -> NeonBoltBattery(
                    fillFraction = fillFraction,
                    isCharging = isCharging,
                    accent = if (isCharging || pct <= 15) chargeColor else Color(0xFF22D3EE),
                    fgColor = fgColor
                )

                BatteryIconStyle.MINIMAL_BADGE -> MinimalBadgeBattery(
                    pctFullLabel = pctFullLabel,
                    isCharging = isCharging,
                    accent = chargeColor,
                    fgColor = fgColor
                )

                BatteryIconStyle.DOT_MATRIX -> DotMatrixBattery(
                    pct = pct,
                    isCharging = isCharging,
                    accent = chargeColor,
                    fgColor = fgColor
                )

                BatteryIconStyle.CLASSIC_VERTICAL -> ClassicVerticalBattery(
                    fillFraction = fillFraction,
                    isCharging = isCharging,
                    accent = chargeColor,
                    fgColor = fgColor
                )
            }
        }
    }
}

@Composable
private fun IphonePillBattery(
    pctLabel: String,
    showPct: Boolean,
    fillFraction: Float,
    isCharging: Boolean,
    accent: Color,
    fgColor: Color
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .width(25.dp)
                .height(13.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(fgColor.copy(alpha = 0.24f))
                .border(0.9.dp, fgColor.copy(alpha = 0.72f), RoundedCornerShape(4.dp)),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width((25f * fillFraction).dp)
                    .background(accent)
            )
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (showPct) {
                    val onFill = if (accent.luminance() > 0.55f) Color(0xFF0B1120) else Color.White
                    Text(
                        text = pctLabel,
                        color = onFill,
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1
                    )
                }
                if (isCharging) {
                    val boltColor = if (accent.luminance() > 0.55f) Color(0xFF0B1120) else Color.White
                    Icon(
                        imageVector = Icons.Rounded.Bolt,
                        contentDescription = null,
                        tint = boltColor,
                        modifier = Modifier.size(9.dp)
                    )
                }
            }
        }
        Spacer(Modifier.width(1.2.dp))
        Box(
            modifier = Modifier
                .width(1.6.dp)
                .height(5.dp)
                .clip(RoundedCornerShape(topEnd = 2.dp, bottomEnd = 2.dp))
                .background(fgColor.copy(alpha = 0.68f))
        )
    }
}

@Composable
private fun IosClassicBattery(
    fillFraction: Float,
    isCharging: Boolean,
    accent: Color,
    fgColor: Color
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .width(22.dp)
                .height(11.dp)
                .border(1.1.dp, fgColor.copy(alpha = 0.8f), RoundedCornerShape(3.5.dp))
                .padding(1.6.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width((18.5f * fillFraction).dp)
                    .clip(RoundedCornerShape(1.8.dp))
                    .background(accent)
            )
            if (isCharging) {
                Icon(
                    imageVector = Icons.Rounded.Bolt,
                    contentDescription = null,
                    tint = if (accent.luminance() > 0.55f) Color.Black else Color.White,
                    modifier = Modifier
                        .size(9.dp)
                        .align(Alignment.Center)
                )
            }
        }
        Spacer(Modifier.width(1.dp))
        Box(
            modifier = Modifier
                .width(1.6.dp)
                .height(4.5.dp)
                .clip(RoundedCornerShape(topEnd = 1.5.dp, bottomEnd = 1.5.dp))
                .background(fgColor.copy(alpha = 0.7f))
        )
    }
}

@Composable
private fun RingGaugeBattery(
    pctLabel: String,
    fillFraction: Float,
    isCharging: Boolean,
    accent: Color,
    fgColor: Color
) {
    Box(modifier = Modifier.size(16.dp), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = 2.1.dp.toPx()
            drawArc(
                color = fgColor.copy(alpha = 0.22f),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            drawArc(
                color = accent,
                startAngle = -90f,
                sweepAngle = fillFraction * 360f,
                useCenter = false,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
        }
        if (isCharging) {
            Icon(
                imageVector = Icons.Rounded.Bolt,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(9.dp)
            )
        } else {
            Text(
                text = pctLabel,
                color = fgColor,
                fontSize = 6.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SegmentedCellsBattery(
    pct: Int,
    isCharging: Boolean,
    accent: Color,
    fgColor: Color
) {
    val activeCells = ((pct + 19) / 20).coerceIn(1, 5)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(
            modifier = Modifier
                .height(11.dp)
                .border(1.dp, fgColor.copy(alpha = 0.75f), RoundedCornerShape(3.dp))
                .padding(horizontal = 2.dp, vertical = 1.8.dp),
            horizontalArrangement = Arrangement.spacedBy(1.3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            for (i in 1..5) {
                Box(
                    modifier = Modifier
                        .width(2.6.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(0.8.dp))
                        .background(if (i <= activeCells) accent else fgColor.copy(alpha = 0.18f))
                )
            }
        }
        if (isCharging) {
            Icon(
                imageVector = Icons.Rounded.Bolt,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(11.dp)
            )
        }
    }
}

@Composable
private fun HyperOsCapsuleBattery(
    pctLabel: String,
    showPct: Boolean,
    fillFraction: Float,
    isCharging: Boolean,
    accent: Color,
    fgColor: Color
) {
    val pillShape = RoundedCornerShape(7.dp)
    Box(
        modifier = Modifier
            .width(28.dp)
            .height(14.dp)
            .clip(pillShape)
            .background(fgColor.copy(alpha = 0.18f))
            .border(0.9.dp, accent.copy(alpha = 0.7f), pillShape),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width((28f * fillFraction).dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(accent.copy(alpha = 0.9f), accent)
                    )
                )
        )
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isCharging) {
                Icon(
                    imageVector = Icons.Rounded.Bolt,
                    contentDescription = null,
                    tint = if (accent.luminance() > 0.55f) Color.Black else Color.White,
                    modifier = Modifier.size(9.dp)
                )
            }
            if (showPct) {
                Text(
                    text = pctLabel,
                    color = if (accent.luminance() > 0.55f) Color.Black else Color.White,
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun VerticalCapsuleBattery(
    fillFraction: Float,
    isCharging: Boolean,
    accent: Color,
    fgColor: Color
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .width(5.dp)
                .height(1.5.dp)
                .clip(RoundedCornerShape(topStart = 1.dp, topEnd = 1.dp))
                .background(fgColor.copy(alpha = 0.75f))
        )
        Box(
            modifier = Modifier
                .width(10.dp)
                .height(13.dp)
                .clip(RoundedCornerShape(3.5.dp))
                .background(fgColor.copy(alpha = 0.18f))
                .border(0.9.dp, fgColor.copy(alpha = 0.75f), RoundedCornerShape(3.5.dp)),
            contentAlignment = Alignment.BottomCenter
        ) {
            Box(
                modifier = Modifier
                    .width(10.dp)
                    .height((13f * fillFraction).dp)
                    .background(accent)
            )
            if (isCharging) {
                Icon(
                    imageVector = Icons.Rounded.Bolt,
                    contentDescription = null,
                    tint = if (accent.luminance() > 0.55f) Color.Black else Color.White,
                    modifier = Modifier
                        .size(8.5.dp)
                        .align(Alignment.Center)
                )
            }
        }
    }
}

@Composable
private fun NeonBoltBattery(
    fillFraction: Float,
    isCharging: Boolean,
    accent: Color,
    fgColor: Color
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .width(23.dp)
                .height(12.dp)
                .clip(RoundedCornerShape(4.dp))
                .border(1.2.dp, accent, RoundedCornerShape(4.dp))
                .padding(1.6.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width((19.5f * fillFraction).dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(
                        Brush.horizontalGradient(
                            listOf(accent.copy(alpha = 0.75f), Color(0xFF4ADE80))
                        )
                    )
            )
            if (isCharging) {
                Icon(
                    imageVector = Icons.Rounded.Bolt,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier
                        .size(9.dp)
                        .align(Alignment.Center)
                )
            }
        }
        Spacer(Modifier.width(1.dp))
        Box(
            modifier = Modifier
                .width(1.6.dp)
                .height(4.5.dp)
                .background(accent)
        )
    }
}

@Composable
private fun MinimalBadgeBattery(
    pctFullLabel: String,
    isCharging: Boolean,
    accent: Color,
    fgColor: Color
) {
    val bg = if (isCharging) accent.copy(alpha = 0.24f) else fgColor.copy(alpha = 0.14f)
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(bg)
            .padding(horizontal = 6.dp, vertical = 1.5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        if (isCharging) {
            Icon(
                imageVector = Icons.Rounded.Bolt,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(10.dp)
            )
        }
        Text(
            text = pctFullLabel,
            color = if (isCharging) accent else fgColor,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

@Composable
private fun DotMatrixBattery(
    pct: Int,
    isCharging: Boolean,
    accent: Color,
    fgColor: Color
) {
    val activeCols = ((pct + 19) / 20).coerceIn(1, 5)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(
            modifier = Modifier
                .width(23.dp)
                .height(11.dp)
        ) {
            drawRoundRect(
                color = fgColor.copy(alpha = 0.72f),
                topLeft = Offset.Zero,
                size = size,
                cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                style = Stroke(width = 1.dp.toPx())
            )
            val cols = 5
            val rows = 2
            val padX = 3.dp.toPx()
            val padY = 2.5.dp.toPx()
            val cellW = (size.width - padX * 2) / cols
            val cellH = (size.height - padY * 2) / rows
            val radius = minOf(cellW, cellH) * 0.34f
            for (c in 0 until cols) {
                val lit = (c + 1) <= activeCols
                val dotColor = if (lit) accent else fgColor.copy(alpha = 0.2f)
                for (r in 0 until rows) {
                    drawCircle(
                        color = dotColor,
                        radius = radius,
                        center = Offset(
                            x = padX + c * cellW + cellW / 2f,
                            y = padY + r * cellH + cellH / 2f
                        )
                    )
                }
            }
        }
        if (isCharging) {
            Icon(
                imageVector = Icons.Rounded.Bolt,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(10.dp)
            )
        }
    }
}

@Composable
private fun ClassicVerticalBattery(
    fillFraction: Float,
    isCharging: Boolean,
    accent: Color,
    fgColor: Color
) {
    Canvas(
        modifier = Modifier
            .width(10.dp)
            .height(15.dp)
    ) {
        val capW = size.width * 0.45f
        val capH = 1.8.dp.toPx()
        drawRoundRect(
            color = fgColor.copy(alpha = 0.85f),
            topLeft = Offset((size.width - capW) / 2f, 0f),
            size = Size(capW, capH),
            cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
        )
        val bodyTop = capH + 0.5.dp.toPx()
        val bodyH = size.height - bodyTop
        drawRoundRect(
            color = fgColor.copy(alpha = 0.85f),
            topLeft = Offset(0f, bodyTop),
            size = Size(size.width, bodyH),
            cornerRadius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx()),
            style = Stroke(width = 1.dp.toPx())
        )
        val pad = 1.5.dp.toPx()
        val innerH = (bodyH - pad * 2) * fillFraction
        drawRoundRect(
            color = accent,
            topLeft = Offset(pad, bodyTop + bodyH - pad - innerH),
            size = Size(size.width - pad * 2, innerH),
            cornerRadius = CornerRadius(1.2.dp.toPx(), 1.2.dp.toPx())
        )
        if (isCharging) {
            val path = Path().apply {
                moveTo(size.width * 0.58f, bodyTop + bodyH * 0.18f)
                lineTo(size.width * 0.28f, bodyTop + bodyH * 0.52f)
                lineTo(size.width * 0.52f, bodyTop + bodyH * 0.52f)
                lineTo(size.width * 0.42f, bodyTop + bodyH * 0.82f)
                lineTo(size.width * 0.72f, bodyTop + bodyH * 0.48f)
                lineTo(size.width * 0.48f, bodyTop + bodyH * 0.48f)
                close()
            }
            drawPath(path, color = if (accent.luminance() > 0.55f) Color.Black else Color.White)
        }
    }
}
