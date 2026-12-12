package com.island.dynamic.ui.hub

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.island.dynamic.domain.model.HubDockStyle
import com.island.dynamic.domain.model.HubIconStyle
import com.island.dynamic.domain.model.HubToolId

private val NEON_SPOTLIGHT_COLORS = listOf(
    Color(0xFF22D3EE), // Cyan
    Color(0xFFF43F5E), // Neon Red
    Color(0xFF84CC16), // Electric Lime
    Color(0xFFC084FC), // Vivid Violet
    Color(0xFFFACC15), // Neon Gold
    Color(0xFF38BDF8)  // Electric Sky
)

private data class DockColorSpec(
    val barBg: Color,
    val barBorder: Color,
    val activeIcon: Color,
    val inactiveIcon: Color,
    val activeLabel: Color,
    val inactiveLabel: Color,
    val accent: Color,
    val secondaryAccent: Color = Color.White,
    val showLabels: Boolean = false,
    val showActiveLabelOnly: Boolean = false,
    val cornerRadiusDp: Float = 18f,
    val topHeadroomDp: Float = 0f,
    val barHeightDp: Float = 50f,
    val iconLiftDp: Float = 0f,
    val isConcaveNotch: Boolean = false,
    val isHillBump: Boolean = false,
    val isMagicRing: Boolean = false
)

private fun resolveDockSpec(style: HubDockStyle, palette: CrestPalette, activeIndex: Int): DockColorSpec = when (style) {
    HubDockStyle.CREST_PILL -> DockColorSpec(
        barBg = palette.card,
        barBorder = palette.border.copy(alpha = 0.65f),
        activeIcon = palette.textPrimary,
        inactiveIcon = palette.textSecondary,
        activeLabel = palette.textPrimary,
        inactiveLabel = palette.textSecondary,
        accent = palette.tabActiveIndicator,
        cornerRadiusDp = 12f,
        barHeightDp = 36f
    )
    HubDockStyle.SLIDE_UNDERLINE -> DockColorSpec(
        barBg = Color(0xFFFFFFFF),
        barBorder = Color(0xFFE2E8F0),
        activeIcon = Color(0xFF4F46E5),
        inactiveIcon = Color(0xFF334155),
        activeLabel = Color(0xFF4F46E5),
        inactiveLabel = Color(0xFF64748B),
        accent = Color(0xFF4F46E5),
        cornerRadiusDp = 18f,
        barHeightDp = 42f
    )
    HubDockStyle.TOP_NOTCH_DOT -> DockColorSpec(
        barBg = Color(0xFFFFFFFF),
        barBorder = Color(0xFFE2E8F0),
        activeIcon = Color(0xFF4F46E5),
        inactiveIcon = Color(0xFF334155),
        activeLabel = Color(0xFF4F46E5),
        inactiveLabel = Color(0xFF64748B),
        accent = Color(0xFF4F46E5),
        showLabels = true,
        cornerRadiusDp = 16f,
        topHeadroomDp = 7f,
        barHeightDp = 46f,
        isConcaveNotch = true
    )
    HubDockStyle.SOFT_SQUARE_CARD -> DockColorSpec(
        barBg = Color(0xFFFFFFFF),
        barBorder = Color(0xFFE2E8F0),
        activeIcon = Color(0xFF4F46E5),
        inactiveIcon = Color(0xFF334155),
        activeLabel = Color(0xFF4F46E5),
        inactiveLabel = Color(0xFF64748B),
        accent = Color(0xFFE0E7FF),
        secondaryAccent = Color(0xFF4F46E5),
        showLabels = true,
        cornerRadiusDp = 18f,
        barHeightDp = 48f
    )
    HubDockStyle.CREST_CLEAN_LIGHT -> DockColorSpec(
        barBg = Color(0xFFFDFDFD),
        barBorder = Color(0xFFE5E7EB),
        activeIcon = Color(0xFFFFFFFF),
        inactiveIcon = Color(0xFF1F2937),
        activeLabel = Color(0xFFFFFFFF),
        inactiveLabel = Color(0xFF4B5563),
        accent = Color(0xFFE60023),
        showLabels = true,
        cornerRadiusDp = 19f,
        barHeightDp = 48f
    )
    HubDockStyle.CRIMSON_RAISED_CARD -> DockColorSpec(
        barBg = Color(0xFFE11D2E),
        barBorder = Color(0xFFF43F5E),
        activeIcon = Color(0xFFFFFFFF),
        inactiveIcon = Color(0xFFFFD6DB),
        activeLabel = Color(0xFFFFFFFF),
        inactiveLabel = Color(0xFFFFD6DB),
        accent = Color(0xFFFB475B),
        secondaryAccent = Color(0xFFFFFFFF),
        showLabels = true,
        cornerRadiusDp = 19f,
        barHeightDp = 48f
    )
    HubDockStyle.DARK_CRIMSON_WAVE -> DockColorSpec(
        barBg = Color(0xFF17181C),
        barBorder = Color(0xFF2B2E36),
        activeIcon = Color(0xFFEF4444),
        inactiveIcon = Color(0xFFCBD5E1),
        activeLabel = Color(0xFFFFFFFF),
        inactiveLabel = Color(0xFF94A3B8),
        accent = Color(0xFFEF4444),
        showLabels = true,
        cornerRadiusDp = 19f,
        barHeightDp = 48f
    )
    HubDockStyle.HOMEBAR_CIRCLE -> DockColorSpec(
        barBg = Color(0xFF141518),
        barBorder = Color(0xFF282B31),
        activeIcon = Color(0xFF111315),
        inactiveIcon = Color(0xFFF1F5F9),
        activeLabel = Color(0xFF111315),
        inactiveLabel = Color(0xFF94A3B8),
        accent = Color(0xFFFFFFFF),
        cornerRadiusDp = 21f,
        barHeightDp = 43f
    )
    HubDockStyle.LIQUID_HILL_BUMP -> DockColorSpec(
        barBg = Color(0xFF1A1B26),
        barBorder = Color(0xFF2A2C3B),
        activeIcon = Color(0xFFFFFFFF),
        inactiveIcon = Color(0xFFE2E8F0),
        activeLabel = Color(0xFFFFFFFF),
        inactiveLabel = Color(0xFF94A3B8),
        accent = Color(0xFFEC4899),
        cornerRadiusDp = 13f,
        topHeadroomDp = 15f,
        barHeightDp = 42f,
        iconLiftDp = 13.5f,
        isHillBump = true
    )
    HubDockStyle.CONCAVE_NEON_ORB -> DockColorSpec(
        barBg = Color(0xFF1B1C20),
        barBorder = Color(0xFF2C2F36),
        activeIcon = Color(0xFF0E140B),
        inactiveIcon = Color(0xFF9CA3AF),
        activeLabel = Color(0xFF52F449),
        inactiveLabel = Color(0xFF9CA3AF),
        accent = Color(0xFF52F449),
        cornerRadiusDp = 13f,
        topHeadroomDp = 18f,
        barHeightDp = 42f,
        iconLiftDp = 18.5f,
        isConcaveNotch = true
    )
    HubDockStyle.FLOATING_RING_NOTCH -> DockColorSpec(
        barBg = Color(0xFFFFFFFF),
        barBorder = Color(0xFFE2E8F0),
        activeIcon = Color(0xFF4F46E5),
        inactiveIcon = Color(0xFF475569),
        activeLabel = Color(0xFF1E1B4B),
        inactiveLabel = Color(0xFF64748B),
        accent = Color(0xFF4F46E5),
        secondaryAccent = Color(0xFFFFFFFF),
        showLabels = true,
        cornerRadiusDp = 13f,
        topHeadroomDp = 18f,
        barHeightDp = 46f,
        iconLiftDp = 20.5f,
        isConcaveNotch = true,
        isMagicRing = true
    )
    HubDockStyle.MAGIC_RING_BLUE -> DockColorSpec(
        barBg = Color(0xFFFFFFFF),
        barBorder = Color(0xFFE2E8F0),
        activeIcon = Color(0xFF1DA1F2),
        inactiveIcon = Color(0xFF475569),
        activeLabel = Color(0xFF1DA1F2),
        inactiveLabel = Color(0xFF64748B),
        accent = Color(0xFF1DA1F2),
        secondaryAccent = Color(0xFFFFFFFF),
        cornerRadiusDp = 13f,
        topHeadroomDp = 18f,
        barHeightDp = 42f,
        iconLiftDp = 18.5f,
        isConcaveNotch = true,
        isMagicRing = true
    )
    HubDockStyle.MAGIC_RING_PINK -> DockColorSpec(
        barBg = Color(0xFFF3A7EC),
        barBorder = Color(0xFFE58BDF),
        activeIcon = Color(0xFFC026A3),
        inactiveIcon = Color(0xFF4A154B),
        activeLabel = Color(0xFF4A154B),
        inactiveLabel = Color(0xFF4A154B),
        accent = Color(0xFFE134C2),
        secondaryAccent = Color(0xFFFFFFFF),
        cornerRadiusDp = 13f,
        topHeadroomDp = 18f,
        barHeightDp = 42f,
        iconLiftDp = 18.5f,
        isConcaveNotch = true,
        isMagicRing = true
    )
    HubDockStyle.MAGIC_RING_PURPLE -> DockColorSpec(
        barBg = Color(0xFF8B4CE6),
        barBorder = Color(0xFFA774F2),
        activeIcon = Color(0xFF6D28D9),
        inactiveIcon = Color(0xFFF3E8FF),
        activeLabel = Color(0xFFFFFFFF),
        inactiveLabel = Color(0xFFE9D5FF),
        accent = Color(0xFF6D28D9),
        secondaryAccent = Color(0xFFFFFFFF),
        cornerRadiusDp = 13f,
        topHeadroomDp = 18f,
        barHeightDp = 42f,
        iconLiftDp = 18.5f,
        isConcaveNotch = true,
        isMagicRing = true
    )
    HubDockStyle.MAGIC_RING_LIME -> DockColorSpec(
        barBg = Color(0xFFCDE538),
        barBorder = Color(0xFFB7CF25),
        activeIcon = Color(0xFF3F6212),
        inactiveIcon = Color(0xFF28340A),
        activeLabel = Color(0xFF1A2406),
        inactiveLabel = Color(0xFF28340A),
        accent = Color(0xFF2A360B),
        secondaryAccent = Color(0xFFFFFFFF),
        cornerRadiusDp = 13f,
        topHeadroomDp = 18f,
        barHeightDp = 42f,
        iconLiftDp = 18.5f,
        isConcaveNotch = true,
        isMagicRing = true
    )
    HubDockStyle.MAGIC_RING_RUBY -> DockColorSpec(
        barBg = Color(0xFFA32A4C),
        barBorder = Color(0xFFBE3B60),
        activeIcon = Color(0xFFBE123C),
        inactiveIcon = Color(0xFFFFE4EC),
        activeLabel = Color(0xFFFFFFFF),
        inactiveLabel = Color(0xFFFFD6E2),
        accent = Color(0xFFF43F5E),
        secondaryAccent = Color(0xFFFFFFFF),
        cornerRadiusDp = 13f,
        topHeadroomDp = 18f,
        barHeightDp = 42f,
        iconLiftDp = 18.5f,
        isConcaveNotch = true,
        isMagicRing = true
    )
    HubDockStyle.NEON_SPOTLIGHT_BEAM -> {
        val neon = NEON_SPOTLIGHT_COLORS[activeIndex.coerceAtLeast(0) % NEON_SPOTLIGHT_COLORS.size]
        DockColorSpec(
            barBg = Color(0xFF18191D),
            barBorder = Color(0xFF2A2D35),
            activeIcon = neon,
            inactiveIcon = Color(0xFF8E95A2),
            activeLabel = neon,
            inactiveLabel = Color(0xFF7B8290),
            accent = neon,
            cornerRadiusDp = 15f,
            barHeightDp = 45f
        )
    }
}

/**
 * Adaptive, spring-animated Tool-Hub bottom navigation dock supporting all 17 designer bar styles
 * and all 16 designer icon packs seamlessly.
 */
@Composable
fun HubDockNavBar(
    tools: List<HubToolId>,
    activeTool: HubToolId,
    style: HubDockStyle,
    palette: CrestPalette,
    iconStyle: HubIconStyle = HubIconStyle.CLASSIC_DEFAULT,
    reducedMotion: Boolean = false,
    onSelectTool: (HubToolId) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (style == HubDockStyle.CREST_PILL) {
        CrestClassicDockBar(
            tools = tools,
            activeTool = activeTool,
            palette = palette,
            iconStyle = iconStyle,
            reducedMotion = reducedMotion,
            onSelectTool = onSelectTool,
            onOpenSettings = onOpenSettings,
            modifier = modifier
        )
        return
    }

    val safeTools = if (tools.isEmpty()) listOf(HubToolId.OVERVIEW) else tools
    val activeIdx = safeTools.indexOf(activeTool).coerceAtLeast(0)
    val spec = resolveDockSpec(style, palette, activeIdx)
    val barIsLight = spec.barBg.luminance() > 0.52f
    val scrollState = rememberScrollState()
    val density = LocalDensity.current

    val slotWidthDp: Dp = if (spec.showLabels) 54.dp else 46.dp
    val edgePadDp: Dp = if (spec.isConcaveNotch || spec.isHillBump || style == HubDockStyle.DARK_CRIMSON_WAVE) 14.dp else 8.dp
    val settingsCapWidthDp = 38.dp
    val totalHeightDp = (spec.barHeightDp + spec.topHeadroomDp).dp

    val animatedNeonColor by animateColorAsState(
        targetValue = spec.accent,
        animationSpec = tween(if (reducedMotion) 60 else 240),
        label = "dock_neon_color"
    )

    // Left outer viewport shape: keeps floating top headroom 100% unclipped while rounding
    // the left corners of the bar body so scrolled tabs never cut off as hard rectangles!
    val leftViewportShape = remember(spec.topHeadroomDp, spec.cornerRadiusDp, density) {
        val topYPx = with(density) { spec.topHeadroomDp.dp.toPx() }
        val rPx = with(density) { spec.cornerRadiusDp.dp.toPx() }
        GenericShape { size, _ ->
            val w = size.width
            val h = size.height
            val barH = (h - topYPx).coerceAtLeast(1f)
            val r = rPx.coerceAtMost(barH / 2f)
            if (topYPx > 0.5f) {
                moveTo(0f, 0f)
                lineTo(w, 0f)
                lineTo(w, h)
                lineTo(r, h)
                arcTo(Rect(0f, h - 2f * r, 2f * r, h), 90f, 90f, false)
                lineTo(0f, topYPx + r)
                lineTo(0f, 0f)
                close()
            } else {
                moveTo(0f, r)
                arcTo(Rect(0f, 0f, 2f * r, 2f * r), 180f, 90f, false)
                lineTo(w, 0f)
                lineTo(w, h)
                lineTo(r, h)
                arcTo(Rect(0f, h - 2f * r, 2f * r, h), 90f, 90f, false)
                close()
            }
        }
    }

    ProvideHubIconAnimationClock(enabled = iconStyle.isAnimated, reducedMotion = reducedMotion) {
        BoxWithConstraints(
            modifier = modifier
                .fillMaxWidth()
                .height(totalHeightDp)
        ) {
            val scrollAreaWidthDp = (maxWidth - settingsCapWidthDp).coerceAtLeast(120.dp)
            val rawContentWidthDp = (edgePadDp * 2) + (slotWidthDp * safeTools.size)
            val trackWidthDp = maxOf(scrollAreaWidthDp, rawContentWidthDp)
            val effectiveSlotWidthDp = if (trackWidthDp > rawContentWidthDp && safeTools.isNotEmpty()) {
                (trackWidthDp - (edgePadDp * 2)) / safeTools.size
            } else {
                slotWidthDp
            }

            val edgePadPx = with(density) { edgePadDp.toPx() }
            val slotWidthPx = with(density) { effectiveSlotWidthDp.toPx() }
            val targetCenterXPx = edgePadPx + (activeIdx + 0.5f) * slotWidthPx

            val animCenterXPx by animateFloatAsState(
                targetValue = targetCenterXPx,
                animationSpec = if (reducedMotion) tween(90) else spring(dampingRatio = 0.68f, stiffness = 420f),
                label = "dock_cx"
            )

            LaunchedEffect(activeIdx, safeTools.size, trackWidthDp) {
                val viewportPx = with(density) { scrollAreaWidthDp.toPx() }
                val desiredScroll = (targetCenterXPx - viewportPx / 2f).toInt().coerceIn(0, scrollState.maxValue)
                if (scrollState.maxValue > 0) {
                    runCatching { scrollState.animateScrollTo(desiredScroll) }
                }
            }

            // Scrollable custom-drawn bar + tool slots
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .width(scrollAreaWidthDp + 1.dp)
                    .height(totalHeightDp)
                    .clip(leftViewportShape)
                    .horizontalScroll(scrollState)
            ) {
                Box(
                    modifier = Modifier
                        .width(trackWidthDp)
                        .height(totalHeightDp)
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawDesignerDockCanvas(
                            style = style,
                            spec = spec.copy(accent = animatedNeonColor),
                            centerX = animCenterXPx,
                            slotWidthPx = slotWidthPx,
                            roundRightEdge = false
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = edgePadDp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        safeTools.forEachIndexed { idx, tool ->
                            DockToolSlot(
                                tool = tool,
                                isSelected = idx == activeIdx,
                                style = style,
                                iconStyle = iconStyle,
                                spec = spec.copy(accent = animatedNeonColor),
                                barIsLight = barIsLight,
                                slotWidth = effectiveSlotWidthDp,
                                reducedMotion = reducedMotion,
                                onClick = { onSelectTool(tool) }
                            )
                        }
                    }
                }
            }

            // Soft horizontal fade right before the pinned Settings cap so scrolled icons glide smoothly behind it
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = settingsCapWidthDp)
                    .width(8.dp)
                    .height((spec.barHeightDp - 2f).dp)
                    .offset(y = (-1).dp)
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(Color.Transparent, spec.barBg.copy(alpha = 0.88f))
                        )
                    )
            )

            // Pinned seamless Settings cap on the right end of the dock
            val capShape = RoundedCornerShape(
                topStart = 0.dp,
                bottomStart = 0.dp,
                topEnd = spec.cornerRadiusDp.dp,
                bottomEnd = spec.cornerRadiusDp.dp
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .width(settingsCapWidthDp)
                    .height(spec.barHeightDp.dp)
                    .clip(capShape)
                    .background(spec.barBg)
                    .clickable(onClick = onOpenSettings),
                contentAlignment = Alignment.Center
            ) {
                // Pixel-exact border continuation aligned to 0.5.dp inset matching the main bar canvas
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val halfStroke = 0.5.dp.toPx()
                    val r = (spec.cornerRadiusDp.dp.toPx() - halfStroke).coerceIn(2f, (size.height - halfStroke * 2f) / 2f)
                    val strokePath = Path().apply {
                        moveTo(0f, halfStroke)
                        lineTo(size.width - halfStroke - r, halfStroke)
                        arcTo(
                            rect = Rect(size.width - halfStroke - 2f * r, halfStroke, size.width - halfStroke, halfStroke + 2f * r),
                            startAngleDegrees = -90f,
                            sweepAngleDegrees = 90f,
                            forceMoveTo = false
                        )
                        lineTo(size.width - halfStroke, size.height - halfStroke - r)
                        arcTo(
                            rect = Rect(size.width - halfStroke - 2f * r, size.height - halfStroke - 2f * r, size.width - halfStroke, size.height - halfStroke),
                            startAngleDegrees = 0f,
                            sweepAngleDegrees = 90f,
                            forceMoveTo = false
                        )
                        lineTo(0f, size.height - halfStroke)
                    }
                    drawPath(strokePath, color = spec.barBorder, style = Stroke(width = 1.dp.toPx()))

                    if (style == HubDockStyle.DARK_CRIMSON_WAVE) {
                        val baseY = size.height - 2.5.dp.toPx()
                        drawLine(
                            color = spec.accent.copy(alpha = 0.82f),
                            start = Offset(0f, baseY),
                            end = Offset(size.width - r * 0.75f, baseY),
                            strokeWidth = 1.8.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .width(1.dp)
                        .height(16.dp)
                        .background(spec.barBorder.copy(alpha = 0.72f))
                )
                HubStyledIcon(
                    tool = null,
                    iconStyle = iconStyle,
                    fallbackTint = spec.inactiveIcon,
                    isSelected = false,
                    barIsLight = barIsLight,
                    size = if (iconStyle == HubIconStyle.CLASSIC_DEFAULT) 16.dp else 19.dp,
                    reducedMotion = reducedMotion
                )
            }
        }
    }
}

@Composable
private fun DockToolSlot(
    tool: HubToolId,
    isSelected: Boolean,
    style: HubDockStyle,
    iconStyle: HubIconStyle,
    spec: DockColorSpec,
    barIsLight: Boolean,
    slotWidth: Dp,
    reducedMotion: Boolean,
    onClick: () -> Unit
) {
    val liftDp by animateDpAsState(
        targetValue = if (isSelected) (-spec.iconLiftDp).dp else 0.dp,
        animationSpec = if (reducedMotion) tween(80) else spring(dampingRatio = 0.62f, stiffness = 420f),
        label = "dock_lift_${tool.name}"
    )
    val iconColor by animateColorAsState(
        targetValue = if (isSelected) spec.activeIcon else spec.inactiveIcon,
        animationSpec = tween(if (reducedMotion) 60 else 180),
        label = "dock_ic_${tool.name}"
    )
    val labelColor by animateColorAsState(
        targetValue = if (isSelected) spec.activeLabel else spec.inactiveLabel,
        animationSpec = tween(if (reducedMotion) 60 else 180),
        label = "dock_lb_${tool.name}"
    )

    val isDesignerPack = iconStyle != HubIconStyle.CLASSIC_DEFAULT
    val isOrbStyle = spec.isMagicRing ||
        style == HubDockStyle.CONCAVE_NEON_ORB ||
        style == HubDockStyle.LIQUID_HILL_BUMP ||
        style == HubDockStyle.HOMEBAR_CIRCLE

    // Accurate contrast surface behind the active icon so ALL 30 icon packs stay crystal clear
    // inside bright orbs (Homebar White, Magic Rings, Concave Neon Lime) and dark pills (Crimson, Liquid Pink)
    val iconSurfaceIsLight = if (isSelected) {
        when {
            spec.isMagicRing -> spec.secondaryAccent.luminance() > 0.52f
            style == HubDockStyle.CONCAVE_NEON_ORB ||
                style == HubDockStyle.HOMEBAR_CIRCLE ||
                style == HubDockStyle.LIQUID_HILL_BUMP ||
                style == HubDockStyle.CREST_CLEAN_LIGHT ||
                style == HubDockStyle.SOFT_SQUARE_CARD -> spec.accent.luminance() > 0.52f
            else -> barIsLight
        }
    } else {
        barIsLight
    }

    val activeIconSize = when {
        !isDesignerPack -> 16.5.dp
        isOrbStyle && iconStyle.isAnimated -> 18.5.dp
        isOrbStyle -> 17.5.dp
        spec.showLabels -> 18.5.dp
        else -> 20.5.dp
    }
    val inactiveIconSize = when {
        !isDesignerPack -> 15.dp
        spec.showLabels -> 17.dp
        else -> 19.dp
    }

    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .width(slotWidth)
            .fillMaxHeight()
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.BottomCenter
    ) {
        if (style == HubDockStyle.FLOATING_RING_NOTCH) {
            // Special layout: floating ringed icon springs up dead-center inside orb while label stays neatly anchored inside bar
            val ringLiftDp by animateDpAsState(
                targetValue = if (isSelected) (-spec.iconLiftDp).dp else (-6).dp,
                animationSpec = if (reducedMotion) tween(80) else spring(dampingRatio = 0.62f, stiffness = 420f),
                label = "dock_ring_lift_${tool.name}"
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(spec.barHeightDp.dp),
                contentAlignment = Alignment.Center
            ) {
                HubStyledIcon(
                    tool = tool,
                    iconStyle = iconStyle,
                    fallbackTint = iconColor,
                    isSelected = isSelected,
                    barIsLight = iconSurfaceIsLight,
                    size = if (isSelected) activeIconSize else inactiveIconSize,
                    reducedMotion = reducedMotion,
                    modifier = Modifier.offset(y = ringLiftDp)
                )
                Text(
                    text = tool.shortTabLabel,
                    color = labelColor,
                    fontSize = 7.5.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 3.5.dp)
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .height(spec.barHeightDp.dp)
                    .offset(y = liftDp)
                    .padding(
                        top = if (style == HubDockStyle.TOP_NOTCH_DOT && isSelected) 5.dp else 0.dp,
                        bottom = if (style == HubDockStyle.DARK_CRIMSON_WAVE) 4.dp else 0.dp
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                HubStyledIcon(
                    tool = tool,
                    iconStyle = iconStyle,
                    fallbackTint = iconColor,
                    isSelected = isSelected,
                    barIsLight = iconSurfaceIsLight,
                    size = if (isSelected) activeIconSize else inactiveIconSize,
                    reducedMotion = reducedMotion
                )
                if (spec.showLabels && (!spec.showActiveLabelOnly || isSelected)) {
                    Spacer(Modifier.height(1.5.dp))
                    Text(
                        text = tool.shortTabLabel,
                        color = labelColor,
                        fontSize = 7.5.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (style == HubDockStyle.CRIMSON_RAISED_CARD && isSelected) {
                    Spacer(Modifier.height(1.5.dp))
                    Box(
                        modifier = Modifier
                            .size(3.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawDesignerDockCanvas(
    style: HubDockStyle,
    spec: DockColorSpec,
    centerX: Float,
    slotWidthPx: Float,
    roundRightEdge: Boolean
) {
    val topY = spec.topHeadroomDp.dp.toPx()
    val barH = size.height - topY
    val halfStroke = 0.5.dp.toPx()
    val r = (spec.cornerRadiusDp.dp.toPx() - halfStroke).coerceIn(2f, (barH - halfStroke * 2f) / 2f)
    val w = size.width
    val h = size.height

    val hillHalfW = 24.dp.toPx()
    val hillRisePx = 10.5.dp.toPx()
    val notchDepthPx = when (style) {
        HubDockStyle.TOP_NOTCH_DOT -> 7.dp.toPx()
        HubDockStyle.CONCAVE_NEON_ORB -> 16.5.dp.toPx()
        HubDockStyle.FLOATING_RING_NOTCH -> 15.5.dp.toPx()
        else -> 16.dp.toPx()
    }
    val notchHalfW = when (style) {
        HubDockStyle.TOP_NOTCH_DOT -> 13.5.dp.toPx()
        else -> 20.5.dp.toPx()
    }

    val basePath = when {
        spec.isHillBump -> buildHillBumpBarPath(
            w = w,
            h = h,
            topY = topY,
            cornerR = r,
            cx = centerX,
            hillHalfWidth = hillHalfW,
            hillRise = hillRisePx,
            roundRight = roundRightEdge,
            inset = halfStroke,
            closeRightEdge = true
        )
        spec.isConcaveNotch -> buildConcaveNotchBarPath(
            w = w,
            h = h,
            topY = topY,
            cornerR = r,
            cx = centerX,
            notchHalfWidth = notchHalfW,
            notchDepth = notchDepthPx,
            roundRight = roundRightEdge,
            inset = halfStroke,
            closeRightEdge = true
        )
        else -> buildRoundedBarPath(w, h, topY, r, roundRight = roundRightEdge, inset = halfStroke, closeRightEdge = true)
    }

    // Open-right border path prevents an ugly double vertical seam where the scrollable bar meets the Settings cap
    val borderPath = if (roundRightEdge) {
        basePath
    } else {
        when {
            spec.isHillBump -> buildHillBumpBarPath(
                w = w,
                h = h,
                topY = topY,
                cornerR = r,
                cx = centerX,
                hillHalfWidth = hillHalfW,
                hillRise = hillRisePx,
                roundRight = false,
                inset = halfStroke,
                closeRightEdge = false
            )
            spec.isConcaveNotch -> buildConcaveNotchBarPath(
                w = w,
                h = h,
                topY = topY,
                cornerR = r,
                cx = centerX,
                notchHalfWidth = notchHalfW,
                notchDepth = notchDepthPx,
                roundRight = false,
                inset = halfStroke,
                closeRightEdge = false
            )
            else -> buildRoundedBarPath(w, h, topY, r, roundRight = false, inset = halfStroke, closeRightEdge = false)
        }
    }

    drawPath(path = basePath, color = spec.barBg)

    // 1. Interior bar indicators — ALWAYS clipped cleanly inside `basePath` so spotlight cones,
    //    waves, pills & tiles NEVER bleed outside the rounded corners of the bar!
    clipPath(path = basePath) {
        when (style) {
            HubDockStyle.SLIDE_UNDERLINE -> {
                val lineW = 20.dp.toPx()
                val lineH = 2.6.dp.toPx()
                drawRoundRect(
                    color = spec.accent,
                    topLeft = Offset(centerX - lineW / 2f, h - lineH - 3.dp.toPx()),
                    size = Size(lineW, lineH),
                    cornerRadius = CornerRadius(lineH / 2f, lineH / 2f)
                )
            }

            HubDockStyle.SOFT_SQUARE_CARD -> {
                val tileW = (slotWidthPx * 0.80f).coerceIn(36.dp.toPx(), 44.dp.toPx())
                val tileH = barH - 8.dp.toPx()
                drawRoundRect(
                    color = spec.accent,
                    topLeft = Offset(centerX - tileW / 2f, topY + 4.dp.toPx()),
                    size = Size(tileW, tileH),
                    cornerRadius = CornerRadius(11.dp.toPx(), 11.dp.toPx())
                )
            }

            HubDockStyle.CREST_CLEAN_LIGHT -> {
                val pillW = (slotWidthPx * 0.82f).coerceIn(38.dp.toPx(), 46.dp.toPx())
                val pillH = barH - 8.dp.toPx()
                drawRoundRect(
                    color = spec.accent,
                    topLeft = Offset(centerX - pillW / 2f, topY + 4.dp.toPx()),
                    size = Size(pillW, pillH),
                    cornerRadius = CornerRadius(pillH / 2f, pillH / 2f)
                )
            }

            HubDockStyle.CRIMSON_RAISED_CARD -> {
                val cardW = (slotWidthPx * 0.82f).coerceIn(38.dp.toPx(), 46.dp.toPx())
                val cardH = barH - 7.dp.toPx()
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.16f),
                    topLeft = Offset(centerX - cardW / 2f, topY + 3.5.dp.toPx()),
                    size = Size(cardW, cardH),
                    cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx())
                )
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.28f),
                    topLeft = Offset(centerX - cardW / 2f, topY + 3.5.dp.toPx()),
                    size = Size(cardW, cardH),
                    cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
                    style = Stroke(width = 1.dp.toPx())
                )
            }

            HubDockStyle.DARK_CRIMSON_WAVE -> {
                // Sleek bottom neon wave crest cradling the active tab without slicing across icons or text
                val baseY = h - 2.5.dp.toPx()
                val crestY = h - 10.dp.toPx()
                val hw = (slotWidthPx * 0.54f).coerceIn(22.dp.toPx(), 28.dp.toPx())
                val leftEdge = r * 0.55f
                val rightEdge = if (roundRightEdge) w - r * 0.55f else w
                val waveStart = (centerX - hw).coerceAtLeast(leftEdge)
                val waveEnd = (centerX + hw).coerceAtMost(rightEdge)

                // Soft radial crimson glow behind active tab
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(spec.accent.copy(alpha = 0.24f), Color.Transparent),
                        center = Offset(centerX, topY + barH * 0.52f),
                        radius = 20.dp.toPx()
                    ),
                    radius = 20.dp.toPx(),
                    center = Offset(centerX, topY + barH * 0.52f)
                )
                val waveStroke = Path().apply {
                    moveTo(leftEdge, baseY)
                    if (waveStart > leftEdge) lineTo(waveStart, baseY)
                    cubicTo(
                        waveStart + hw * 0.48f, baseY,
                        centerX - hw * 0.44f, crestY,
                        centerX, crestY
                    )
                    cubicTo(
                        centerX + hw * 0.44f, crestY,
                        waveEnd - hw * 0.48f, baseY,
                        waveEnd, baseY
                    )
                    if (rightEdge > waveEnd) lineTo(rightEdge, baseY)
                }
                val waveFill = Path().apply {
                    addPath(waveStroke)
                    lineTo(rightEdge, h)
                    lineTo(leftEdge, h)
                    close()
                }
                drawPath(
                    path = waveFill,
                    brush = Brush.verticalGradient(
                        colors = listOf(spec.accent.copy(alpha = 0.30f), Color.Transparent),
                        startY = crestY,
                        endY = h
                    )
                )
                drawPath(
                    path = waveStroke,
                    color = spec.accent.copy(alpha = 0.30f),
                    style = Stroke(width = 4.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
                drawPath(
                    path = waveStroke,
                    color = spec.accent,
                    style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }

            HubDockStyle.HOMEBAR_CIRCLE -> {
                val radius = (barH * 0.38f).coerceIn(14.5.dp.toPx(), 16.5.dp.toPx())
                val cy = topY + barH / 2f
                drawCircle(
                    color = spec.accent.copy(alpha = 0.16f),
                    radius = radius + 2.dp.toPx(),
                    center = Offset(centerX, cy)
                )
                drawCircle(
                    color = spec.accent,
                    radius = radius,
                    center = Offset(centerX, cy)
                )
            }

            HubDockStyle.NEON_SPOTLIGHT_BEAM -> {
                val ledW = 18.dp.toPx()
                val ledH = 2.6.dp.toPx()
                val ledTop = topY + 1.4.dp.toPx()
                val beamTopW = ledW * 0.88f
                val beamBotW = (slotWidthPx * 0.78f).coerceIn(32.dp.toPx(), 40.dp.toPx())
                val beamPath = Path().apply {
                    moveTo(centerX - beamTopW / 2f, ledTop + ledH)
                    lineTo(centerX + beamTopW / 2f, ledTop + ledH)
                    lineTo(centerX + beamBotW / 2f, h)
                    lineTo(centerX - beamBotW / 2f, h)
                    close()
                }
                // Focused volumetric downward spotlight cone clipped neatly inside bar
                drawPath(
                    path = beamPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            spec.accent.copy(alpha = 0.36f),
                            spec.accent.copy(alpha = 0.13f),
                            Color.Transparent
                        ),
                        startY = ledTop + ledH,
                        endY = h
                    )
                )
                // Soft radial glow centered behind active icon
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(spec.accent.copy(alpha = 0.24f), Color.Transparent),
                        center = Offset(centerX, topY + barH * 0.54f),
                        radius = 16.dp.toPx()
                    ),
                    radius = 16.dp.toPx(),
                    center = Offset(centerX, topY + barH * 0.54f)
                )
                // Crisp glowing top LED bar inset cleanly below top rim
                drawRoundRect(
                    color = spec.accent.copy(alpha = 0.40f),
                    topLeft = Offset(centerX - ledW / 2f - 1.5.dp.toPx(), ledTop - 0.5.dp.toPx()),
                    size = Size(ledW + 3.dp.toPx(), ledH + 1.5.dp.toPx()),
                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                )
                drawRoundRect(
                    color = spec.accent,
                    topLeft = Offset(centerX - ledW / 2f, ledTop),
                    size = Size(ledW, ledH),
                    cornerRadius = CornerRadius(ledH / 2f, ledH / 2f)
                )
            }

            else -> Unit
        }
    }

    // 2. Crisp border drawn cleanly over clipped interior fills
    drawPath(path = borderPath, color = spec.barBorder, style = Stroke(width = 1.dp.toPx()))

    // 3. Exterior floating orbs, rings & dots drawn above the rim with zero top-edge clipping
    when (style) {
        HubDockStyle.TOP_NOTCH_DOT -> {
            val dotR = 2.6.dp.toPx()
            drawCircle(
                color = spec.accent.copy(alpha = 0.26f),
                radius = dotR * 1.75f,
                center = Offset(centerX, topY + 2.dp.toPx())
            )
            drawCircle(
                color = spec.accent,
                radius = dotR,
                center = Offset(centerX, topY + 2.dp.toPx())
            )
        }

        HubDockStyle.LIQUID_HILL_BUMP -> {
            val orbR = 14.dp.toPx()
            val orbCy = topY + 7.5.dp.toPx()
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(spec.accent.copy(alpha = 0.36f), Color.Transparent),
                    center = Offset(centerX, orbCy),
                    radius = orbR * 1.38f
                ),
                radius = orbR * 1.38f,
                center = Offset(centerX, orbCy)
            )
            drawCircle(
                color = spec.accent,
                radius = orbR,
                center = Offset(centerX, orbCy)
            )
        }

        HubDockStyle.CONCAVE_NEON_ORB -> {
            val orbR = 14.5.dp.toPx()
            val orbCy = topY + 2.5.dp.toPx()
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(spec.accent.copy(alpha = 0.38f), Color.Transparent),
                    center = Offset(centerX, orbCy),
                    radius = orbR * 1.36f
                ),
                radius = orbR * 1.36f,
                center = Offset(centerX, orbCy)
            )
            drawCircle(
                color = spec.accent,
                radius = orbR,
                center = Offset(centerX, orbCy)
            )
        }

        HubDockStyle.FLOATING_RING_NOTCH,
        HubDockStyle.MAGIC_RING_BLUE,
        HubDockStyle.MAGIC_RING_PINK,
        HubDockStyle.MAGIC_RING_PURPLE,
        HubDockStyle.MAGIC_RING_LIME,
        HubDockStyle.MAGIC_RING_RUBY -> {
            val orbR = 14.5.dp.toPx()
            val orbCy = topY + 2.5.dp.toPx()
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(spec.accent.copy(alpha = 0.30f), Color.Transparent),
                    center = Offset(centerX, orbCy),
                    radius = orbR * 1.36f
                ),
                radius = orbR * 1.36f,
                center = Offset(centerX, orbCy)
            )
            drawCircle(
                color = spec.secondaryAccent,
                radius = orbR,
                center = Offset(centerX, orbCy)
            )
            drawCircle(
                color = spec.accent,
                radius = orbR - 1.2.dp.toPx(),
                center = Offset(centerX, orbCy),
                style = Stroke(width = 2.4.dp.toPx())
            )
        }

        else -> Unit
    }
}

private fun buildRoundedBarPath(
    w: Float,
    h: Float,
    topY: Float,
    r: Float,
    roundRight: Boolean,
    inset: Float = 0f,
    closeRightEdge: Boolean = true
): Path = Path().apply {
    val l = inset
    val t = topY + inset
    val b = h - inset
    val right = if (roundRight) w - inset else w
    if (closeRightEdge) {
        moveTo(l, t + r)
        arcTo(Rect(l, t, l + 2f * r, t + 2f * r), 180f, 90f, false)
        if (roundRight) {
            lineTo(right - r, t)
            arcTo(Rect(right - 2f * r, t, right, t + 2f * r), -90f, 90f, false)
            lineTo(right, b - r)
            arcTo(Rect(right - 2f * r, b - 2f * r, right, b), 0f, 90f, false)
        } else {
            lineTo(right, t)
            lineTo(right, b)
        }
        lineTo(l + r, b)
        arcTo(Rect(l, b - 2f * r, l + 2f * r, b), 90f, 90f, false)
        close()
    } else {
        // Open-right border stroke: right-top -> top-left corner -> left edge -> bottom-left corner -> right-bottom
        moveTo(right, t)
        lineTo(l + r, t)
        arcTo(Rect(l, t, l + 2f * r, t + 2f * r), -90f, -90f, false)
        lineTo(l, b - r)
        arcTo(Rect(l, b - 2f * r, l + 2f * r, b), 180f, -90f, false)
        lineTo(right, b)
    }
}

private fun buildConcaveNotchBarPath(
    w: Float,
    h: Float,
    topY: Float,
    cornerR: Float,
    cx: Float,
    notchHalfWidth: Float,
    notchDepth: Float,
    roundRight: Boolean,
    inset: Float = 0f,
    closeRightEdge: Boolean = true
): Path = Path().apply {
    val l = inset
    val t = topY + inset
    val b = h - inset
    val right = if (roundRight) w - inset else w
    val minLeft = l + cornerR
    val maxRight = if (roundRight) right - cornerR else right
    val clampedCx = cx.coerceIn(minLeft + notchHalfWidth * 0.4f, (maxRight - notchHalfWidth * 0.4f).coerceAtLeast(minLeft + 1f))
    val leftJoin = (clampedCx - notchHalfWidth).coerceAtLeast(minLeft)
    val rightJoin = (clampedCx + notchHalfWidth).coerceAtMost(maxRight)
    val leftSpan = (clampedCx - leftJoin).coerceAtLeast(1f)
    val rightSpan = (rightJoin - clampedCx).coerceAtLeast(1f)

    if (closeRightEdge) {
        moveTo(l, t + cornerR)
        arcTo(Rect(l, t, l + 2f * cornerR, t + 2f * cornerR), 180f, 90f, false)
        if (leftJoin > minLeft) lineTo(leftJoin, t)
        cubicTo(
            leftJoin + leftSpan * 0.52f, t,
            clampedCx - leftSpan * 0.42f, t + notchDepth,
            clampedCx, t + notchDepth
        )
        cubicTo(
            clampedCx + rightSpan * 0.42f, t + notchDepth,
            rightJoin - rightSpan * 0.52f, t,
            rightJoin, t
        )
        if (roundRight) {
            if (maxRight > rightJoin) lineTo(maxRight, t)
            arcTo(Rect(right - 2f * cornerR, t, right, t + 2f * cornerR), -90f, 90f, false)
            lineTo(right, b - cornerR)
            arcTo(Rect(right - 2f * cornerR, b - 2f * cornerR, right, b), 0f, 90f, false)
        } else {
            lineTo(right, t)
            lineTo(right, b)
        }
        lineTo(minLeft, b)
        arcTo(Rect(l, b - 2f * cornerR, l + 2f * cornerR, b), 90f, 90f, false)
        close()
    } else {
        // Open-right border stroke tracing top (with concave notch) -> left -> bottom cleanly
        moveTo(right, b)
        lineTo(minLeft, b)
        arcTo(Rect(l, b - 2f * cornerR, l + 2f * cornerR, b), 90f, 90f, false)
        lineTo(l, t + cornerR)
        arcTo(Rect(l, t, l + 2f * cornerR, t + 2f * cornerR), 180f, 90f, false)
        if (leftJoin > minLeft) lineTo(leftJoin, t)
        cubicTo(
            leftJoin + leftSpan * 0.52f, t,
            clampedCx - leftSpan * 0.42f, t + notchDepth,
            clampedCx, t + notchDepth
        )
        cubicTo(
            clampedCx + rightSpan * 0.42f, t + notchDepth,
            rightJoin - rightSpan * 0.52f, t,
            rightJoin, t
        )
        lineTo(right, t)
    }
}

private fun buildHillBumpBarPath(
    w: Float,
    h: Float,
    topY: Float,
    cornerR: Float,
    cx: Float,
    hillHalfWidth: Float,
    hillRise: Float,
    roundRight: Boolean,
    inset: Float = 0f,
    closeRightEdge: Boolean = true
): Path = Path().apply {
    val l = inset
    val t = topY + inset
    val b = h - inset
    val right = if (roundRight) w - inset else w
    val minLeft = l + cornerR
    val maxRight = if (roundRight) right - cornerR else right
    val clampedCx = cx.coerceIn(minLeft + hillHalfWidth * 0.4f, (maxRight - hillHalfWidth * 0.4f).coerceAtLeast(minLeft + 1f))
    val leftJoin = (clampedCx - hillHalfWidth).coerceAtLeast(minLeft)
    val rightJoin = (clampedCx + hillHalfWidth).coerceAtMost(maxRight)
    val leftSpan = (clampedCx - leftJoin).coerceAtLeast(1f)
    val rightSpan = (rightJoin - clampedCx).coerceAtLeast(1f)
    val peakY = (t - hillRise).coerceAtLeast(inset + 1f)

    if (closeRightEdge) {
        moveTo(l, t + cornerR)
        arcTo(Rect(l, t, l + 2f * cornerR, t + 2f * cornerR), 180f, 90f, false)
        if (leftJoin > minLeft) lineTo(leftJoin, t)
        cubicTo(
            leftJoin + leftSpan * 0.50f, t,
            clampedCx - leftSpan * 0.44f, peakY,
            clampedCx, peakY
        )
        cubicTo(
            clampedCx + rightSpan * 0.44f, peakY,
            rightJoin - rightSpan * 0.50f, t,
            rightJoin, t
        )
        if (roundRight) {
            if (maxRight > rightJoin) lineTo(maxRight, t)
            arcTo(Rect(right - 2f * cornerR, t, right, t + 2f * cornerR), -90f, 90f, false)
            lineTo(right, b - cornerR)
            arcTo(Rect(right - 2f * cornerR, b - 2f * cornerR, right, b), 0f, 90f, false)
        } else {
            lineTo(right, t)
            lineTo(right, b)
        }
        lineTo(minLeft, b)
        arcTo(Rect(l, b - 2f * cornerR, l + 2f * cornerR, b), 90f, 90f, false)
        close()
    } else {
        moveTo(right, b)
        lineTo(minLeft, b)
        arcTo(Rect(l, b - 2f * cornerR, l + 2f * cornerR, b), 90f, 90f, false)
        lineTo(l, t + cornerR)
        arcTo(Rect(l, t, l + 2f * cornerR, t + 2f * cornerR), 180f, 90f, false)
        if (leftJoin > minLeft) lineTo(leftJoin, t)
        cubicTo(
            leftJoin + leftSpan * 0.50f, t,
            clampedCx - leftSpan * 0.44f, peakY,
            clampedCx, peakY
        )
        cubicTo(
            clampedCx + rightSpan * 0.44f, peakY,
            rightJoin - rightSpan * 0.50f, t,
            rightJoin, t
        )
        lineTo(right, t)
    }
}

@Composable
private fun CrestClassicDockBar(
    tools: List<HubToolId>,
    activeTool: HubToolId,
    palette: CrestPalette,
    iconStyle: HubIconStyle = HubIconStyle.CLASSIC_DEFAULT,
    reducedMotion: Boolean = false,
    onSelectTool: (HubToolId) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tabBarScroll = rememberScrollState()
    val barIsLight = palette.card.luminance() > 0.52f
    LaunchedEffect(activeTool, tools) {
        val idx = tools.indexOf(activeTool).coerceAtLeast(0)
        val approxOffset = ((idx - 2).coerceAtLeast(0) * 40).coerceAtMost(tabBarScroll.maxValue)
        if (tabBarScroll.maxValue > 0) {
            runCatching { tabBarScroll.animateScrollTo(approxOffset) }
        }
    }

    ProvideHubIconAnimationClock(enabled = iconStyle.isAnimated, reducedMotion = reducedMotion) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(palette.card)
                .border(1.dp, palette.border.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(tabBarScroll),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                tools.forEach { tool ->
                    val isSelected = tool == activeTool
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (isSelected) palette.tabActiveBg else Color.Transparent)
                            .clickable { onSelectTool(tool) }
                            .padding(horizontal = if (isSelected) 8.dp else 6.dp, vertical = 3.5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            HubStyledIcon(
                                tool = tool,
                                iconStyle = iconStyle,
                                fallbackTint = if (isSelected) palette.textPrimary else palette.textSecondary,
                                isSelected = isSelected,
                                barIsLight = barIsLight,
                                size = if (iconStyle == HubIconStyle.CLASSIC_DEFAULT) 15.dp else 19.dp,
                                reducedMotion = reducedMotion
                            )
                            if (isSelected) {
                                Text(
                                    text = tool.shortTabLabel,
                                    color = palette.textPrimary,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            }
                        }
                        if (isSelected) {
                            Spacer(Modifier.height(1.5.dp))
                            Box(
                                modifier = Modifier
                                    .width(16.dp)
                                    .height(2.dp)
                                    .clip(CrestTokens.PillShape)
                                    .background(palette.tabActiveIndicator)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.width(3.dp))
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(15.dp)
                    .background(palette.border)
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(9.dp))
                    .clickable(onClick = onOpenSettings)
                    .padding(horizontal = 7.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                HubStyledIcon(
                    tool = null,
                    iconStyle = iconStyle,
                    fallbackTint = palette.textSecondary,
                    isSelected = false,
                    barIsLight = barIsLight,
                    size = if (iconStyle == HubIconStyle.CLASSIC_DEFAULT) 15.dp else 19.dp,
                    reducedMotion = reducedMotion
                )
            }
        }
    }
}

private val SAMPLE_PREVIEW_TOOLS = listOf(
    HubToolId.OVERVIEW,
    HubToolId.MUSIC_STREAMER,
    HubToolId.FILES_CONVERTER,
    HubToolId.VIDEO_DOWNLOADER,
    HubToolId.NOTICES
)

/**
 * Interactive 5-tab preview dock used at the top of the Dock Bar & Icon Style Pickers so users can
 * tap each icon and test the live bar + icon style combination instantly.
 */
@Composable
fun HubDockStyleLivePlayground(
    style: HubDockStyle,
    iconStyle: HubIconStyle = HubIconStyle.CLASSIC_DEFAULT,
    palette: CrestPalette = LocalCrestPalette.current,
    modifier: Modifier = Modifier
) {
    var previewActive by remember(style) { mutableStateOf(HubToolId.MUSIC_STREAMER) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(palette.card)
            .border(1.dp, palette.border.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
            .padding(11.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${style.displayName} • ${iconStyle.displayName}",
                    color = palette.textPrimary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Tap any icon below to test your live bar + icon pack",
                    color = palette.textSecondary,
                    fontSize = 10.sp
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(palette.activePillBg)
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text("LIVE", color = palette.activePillFg, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
            }
        }

        UnifiedPreviewDockBar(
            tools = SAMPLE_PREVIEW_TOOLS,
            activeTool = previewActive,
            style = style,
            iconStyle = iconStyle,
            palette = palette,
            onSelectTool = { previewActive = it }
        )
    }
}

/**
 * Selectable visual gallery card showing a real rendered miniature of each of the 17 Hub Dock styles.
 */
@Composable
fun HubDockStylePreviewCard(
    style: HubDockStyle,
    selected: Boolean,
    iconStyle: HubIconStyle = HubIconStyle.CLASSIC_DEFAULT,
    palette: CrestPalette = LocalCrestPalette.current,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeSampleIndex = when (style) {
        HubDockStyle.SLIDE_UNDERLINE,
        HubDockStyle.SOFT_SQUARE_CARD,
        HubDockStyle.CREST_CLEAN_LIGHT,
        HubDockStyle.CRIMSON_RAISED_CARD,
        HubDockStyle.DARK_CRIMSON_WAVE,
        HubDockStyle.HOMEBAR_CIRCLE -> 0
        HubDockStyle.LIQUID_HILL_BUMP,
        HubDockStyle.CONCAVE_NEON_ORB -> 1
        HubDockStyle.FLOATING_RING_NOTCH,
        HubDockStyle.MAGIC_RING_BLUE,
        HubDockStyle.MAGIC_RING_PINK,
        HubDockStyle.MAGIC_RING_PURPLE,
        HubDockStyle.MAGIC_RING_LIME,
        HubDockStyle.MAGIC_RING_RUBY,
        HubDockStyle.NEON_SPOTLIGHT_BEAM -> 2
        HubDockStyle.TOP_NOTCH_DOT -> 3
        HubDockStyle.CREST_PILL -> 1
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) palette.cardElevated else palette.card)
            .border(
                width = if (selected) 1.6.dp else 1.dp,
                color = if (selected) palette.activePillBg else palette.border.copy(alpha = 0.6f),
                shape = RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = style.displayName,
                    color = if (selected) palette.activePillBg else palette.textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = style.tagline,
                    color = palette.textSecondary,
                    fontSize = 10.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (selected) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.activePillBg)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Icon(
                        Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = palette.activePillFg,
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        "Active",
                        color = palette.activePillFg,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        UnifiedPreviewDockBar(
            tools = SAMPLE_PREVIEW_TOOLS,
            activeTool = SAMPLE_PREVIEW_TOOLS[activeSampleIndex],
            style = style,
            iconStyle = iconStyle,
            palette = palette,
            onSelectTool = { onClick() }
        )
    }
}

@Composable
private fun UnifiedPreviewDockBar(
    tools: List<HubToolId>,
    activeTool: HubToolId,
    style: HubDockStyle,
    iconStyle: HubIconStyle,
    palette: CrestPalette,
    onSelectTool: (HubToolId) -> Unit
) {
    if (style == HubDockStyle.CREST_PILL) {
        CrestClassicDockBar(
            tools = tools,
            activeTool = activeTool,
            palette = palette,
            iconStyle = iconStyle,
            onSelectTool = onSelectTool,
            onOpenSettings = { onSelectTool(activeTool) }
        )
        return
    }

    val activeIdx = tools.indexOf(activeTool).coerceAtLeast(0)
    val spec = resolveDockSpec(style, palette, activeIdx)
    val barIsLight = spec.barBg.luminance() > 0.52f
    val density = LocalDensity.current
    val edgePadDp = if (spec.isConcaveNotch || spec.isHillBump) 14.dp else 10.dp
    val totalHeightDp = (spec.barHeightDp + spec.topHeadroomDp).dp

    val animatedNeonColor by animateColorAsState(
        targetValue = spec.accent,
        animationSpec = tween(220),
        label = "preview_neon"
    )

    ProvideHubIconAnimationClock(enabled = iconStyle.isAnimated) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(totalHeightDp)
        ) {
            val slotWidthDp = ((maxWidth - edgePadDp * 2) / tools.size).coerceAtLeast(34.dp)
            val edgePadPx = with(density) { edgePadDp.toPx() }
            val slotWidthPx = with(density) { slotWidthDp.toPx() }
            val targetCenterX = edgePadPx + (activeIdx + 0.5f) * slotWidthPx
            val animCenterX by animateFloatAsState(
                targetValue = targetCenterX,
                animationSpec = spring(dampingRatio = 0.68f, stiffness = 420f),
                label = "preview_cx"
            )

            Canvas(modifier = Modifier.fillMaxSize()) {
                drawDesignerDockCanvas(
                    style = style,
                    spec = spec.copy(accent = animatedNeonColor),
                    centerX = animCenterX,
                    slotWidthPx = slotWidthPx,
                    roundRightEdge = true
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = edgePadDp),
                verticalAlignment = Alignment.Bottom
            ) {
                tools.forEachIndexed { idx, tool ->
                    DockToolSlot(
                        tool = tool,
                        isSelected = idx == activeIdx,
                        style = style,
                        iconStyle = iconStyle,
                        spec = spec.copy(accent = animatedNeonColor),
                        barIsLight = barIsLight,
                        slotWidth = slotWidthDp,
                        reducedMotion = false,
                        onClick = { onSelectTool(tool) }
                    )
                }
            }
        }
    }
}
