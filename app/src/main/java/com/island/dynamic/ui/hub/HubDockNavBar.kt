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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Settings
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.island.dynamic.domain.model.HubDockStyle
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
        cornerRadiusDp = 14f,
        barHeightDp = 44f
    )
    HubDockStyle.SLIDE_UNDERLINE -> DockColorSpec(
        barBg = Color(0xFFFFFFFF),
        barBorder = Color(0xFFE2E8F0),
        activeIcon = Color(0xFF4F46E5),
        inactiveIcon = Color(0xFF334155),
        activeLabel = Color(0xFF4F46E5),
        inactiveLabel = Color(0xFF64748B),
        accent = Color(0xFF4F46E5),
        cornerRadiusDp = 22f,
        barHeightDp = 50f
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
        cornerRadiusDp = 22f,
        topHeadroomDp = 6f,
        barHeightDp = 52f,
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
        cornerRadiusDp = 22f,
        barHeightDp = 52f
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
        cornerRadiusDp = 24f,
        barHeightDp = 52f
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
        cornerRadiusDp = 24f,
        barHeightDp = 54f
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
        cornerRadiusDp = 24f,
        barHeightDp = 54f
    )
    HubDockStyle.HOMEBAR_CIRCLE -> DockColorSpec(
        barBg = Color(0xFF141518),
        barBorder = Color(0xFF282B31),
        activeIcon = Color(0xFF111315),
        inactiveIcon = Color(0xFFF1F5F9),
        activeLabel = Color(0xFF111315),
        inactiveLabel = Color(0xFF94A3B8),
        accent = Color(0xFFFFFFFF),
        cornerRadiusDp = 26f,
        barHeightDp = 52f
    )
    HubDockStyle.LIQUID_HILL_BUMP -> DockColorSpec(
        barBg = Color(0xFF1A1B26),
        barBorder = Color(0xFF2A2C3B),
        activeIcon = Color(0xFFFFFFFF),
        inactiveIcon = Color(0xFFE2E8F0),
        activeLabel = Color(0xFFFFFFFF),
        inactiveLabel = Color(0xFF94A3B8),
        accent = Color(0xFFEC4899),
        cornerRadiusDp = 16f,
        topHeadroomDp = 16f,
        barHeightDp = 48f,
        iconLiftDp = 10f,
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
        cornerRadiusDp = 18f,
        topHeadroomDp = 19f,
        barHeightDp = 48f,
        iconLiftDp = 22f,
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
        cornerRadiusDp = 18f,
        topHeadroomDp = 19f,
        barHeightDp = 52f,
        iconLiftDp = 24.5f,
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
        cornerRadiusDp = 14f,
        topHeadroomDp = 19f,
        barHeightDp = 48f,
        iconLiftDp = 22.5f,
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
        cornerRadiusDp = 14f,
        topHeadroomDp = 19f,
        barHeightDp = 48f,
        iconLiftDp = 22.5f,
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
        cornerRadiusDp = 14f,
        topHeadroomDp = 19f,
        barHeightDp = 48f,
        iconLiftDp = 22.5f,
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
        cornerRadiusDp = 14f,
        topHeadroomDp = 19f,
        barHeightDp = 48f,
        iconLiftDp = 22.5f,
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
        cornerRadiusDp = 14f,
        topHeadroomDp = 19f,
        barHeightDp = 48f,
        iconLiftDp = 22.5f,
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
            cornerRadiusDp = 16f,
            barHeightDp = 52f
        )
    }
}

/**
 * Adaptive, spring-animated Tool-Hub bottom navigation dock supporting all 17 designer styles.
 * Used seamlessly in both the Floating Dynamic Island Hub and the in-app Hub tab.
 */
@Composable
fun HubDockNavBar(
    tools: List<HubToolId>,
    activeTool: HubToolId,
    style: HubDockStyle,
    palette: CrestPalette,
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
            onSelectTool = onSelectTool,
            onOpenSettings = onOpenSettings,
            modifier = modifier
        )
        return
    }

    val safeTools = if (tools.isEmpty()) listOf(HubToolId.OVERVIEW) else tools
    val activeIdx = safeTools.indexOf(activeTool).coerceAtLeast(0)
    val spec = resolveDockSpec(style, palette, activeIdx)
    val scrollState = rememberScrollState()
    val density = LocalDensity.current

    val slotWidthDp: Dp = if (spec.showLabels) 60.dp else 52.dp
    val edgePadDp: Dp = if (spec.isConcaveNotch || spec.isHillBump || style == HubDockStyle.DARK_CRIMSON_WAVE) 14.dp else 8.dp
    val settingsCapWidthDp = 42.dp
    val totalHeightDp = (spec.barHeightDp + spec.topHeadroomDp).dp

    val animatedNeonColor by animateColorAsState(
        targetValue = spec.accent,
        animationSpec = tween(if (reducedMotion) 60 else 240),
        label = "dock_neon_color"
    )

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
                .width(scrollAreaWidthDp + 2.dp) // 2dp seamless overlap into settings cap
                .height(totalHeightDp)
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
                            spec = spec.copy(accent = animatedNeonColor),
                            slotWidth = effectiveSlotWidthDp,
                            reducedMotion = reducedMotion,
                            onClick = { onSelectTool(tool) }
                        )
                    }
                }
            }
        }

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
            // Subtle border continuation for top/bottom/right & wave hairline
            Canvas(modifier = Modifier.fillMaxSize()) {
                val r = spec.cornerRadiusDp.dp.toPx().coerceAtMost(size.height / 2f)
                val strokePath = Path().apply {
                    moveTo(0f, 0.75f)
                    lineTo(size.width - r, 0.75f)
                    arcTo(
                        rect = Rect(size.width - 2f * r, 0.75f, size.width - 0.75f, 2f * r),
                        startAngleDegrees = -90f,
                        sweepAngleDegrees = 90f,
                        forceMoveTo = false
                    )
                    lineTo(size.width - 0.75f, size.height - r)
                    arcTo(
                        rect = Rect(size.width - 2f * r, size.height - 2f * r, size.width - 0.75f, size.height - 0.75f),
                        startAngleDegrees = 0f,
                        sweepAngleDegrees = 90f,
                        forceMoveTo = false
                    )
                    lineTo(0f, size.height - 0.75f)
                }
                drawPath(strokePath, color = spec.barBorder, style = Stroke(width = 1.dp.toPx()))

                if (style == HubDockStyle.DARK_CRIMSON_WAVE) {
                    val baseY = size.height - 3.dp.toPx()
                    drawLine(
                        color = spec.accent.copy(alpha = 0.85f),
                        start = Offset(0f, baseY),
                        end = Offset(size.width - r * 0.7f, baseY),
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
            }
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .width(1.dp)
                    .height(18.dp)
                    .background(spec.barBorder.copy(alpha = 0.85f))
            )
            Icon(
                imageVector = Icons.Rounded.Settings,
                contentDescription = "Settings",
                tint = spec.inactiveIcon,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun DockToolSlot(
    tool: HubToolId,
    isSelected: Boolean,
    style: HubDockStyle,
    spec: DockColorSpec,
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

    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .width(slotWidth)
            .fillMaxHeight()
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.BottomCenter
    ) {
        if (style == HubDockStyle.FLOATING_RING_NOTCH) {
            // Special layout: floating ringed icon springs up into orb while label stays neatly anchored inside the bar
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
                Icon(
                    imageVector = toolIconFor(tool),
                    contentDescription = tool.displayTitle,
                    tint = iconColor,
                    modifier = Modifier
                        .offset(y = ringLiftDp)
                        .size(if (isSelected) 18.dp else 16.dp)
                )
                Text(
                    text = tool.shortTabLabel,
                    color = labelColor,
                    fontSize = 8.5.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 5.dp)
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .height(spec.barHeightDp.dp)
                    .offset(y = liftDp)
                    .padding(top = if (style == HubDockStyle.TOP_NOTCH_DOT && isSelected) 5.dp else 0.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = toolIconFor(tool),
                    contentDescription = tool.displayTitle,
                    tint = iconColor,
                    modifier = Modifier.size(if (isSelected) 18.dp else 16.5.dp)
                )
                if (spec.showLabels && (!spec.showActiveLabelOnly || isSelected)) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = tool.shortTabLabel,
                        color = labelColor,
                        fontSize = 8.5.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (style == HubDockStyle.CRIMSON_RAISED_CARD && isSelected) {
                    Spacer(Modifier.height(2.dp))
                    Box(
                        modifier = Modifier
                            .size(3.5.dp)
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
    val r = spec.cornerRadiusDp.dp.toPx().coerceAtMost(barH / 2f)
    val w = size.width
    val h = size.height

    val basePath = when {
        spec.isHillBump -> buildHillBumpBarPath(
            w = w,
            h = h,
            topY = topY,
            cornerR = r,
            cx = centerX,
            hillHalfWidth = 34.dp.toPx(),
            hillRise = 13.dp.toPx(),
            roundRight = roundRightEdge
        )
        spec.isConcaveNotch -> {
            val depth = when (style) {
                HubDockStyle.TOP_NOTCH_DOT -> 10.dp.toPx()
                HubDockStyle.CONCAVE_NEON_ORB -> 21.dp.toPx()
                HubDockStyle.FLOATING_RING_NOTCH -> 19.dp.toPx()
                else -> 18.dp.toPx()
            }
            val hw = when (style) {
                HubDockStyle.TOP_NOTCH_DOT -> 17.dp.toPx()
                HubDockStyle.CONCAVE_NEON_ORB -> 29.dp.toPx()
                else -> 28.dp.toPx()
            }
            buildConcaveNotchBarPath(
                w = w,
                h = h,
                topY = topY,
                cornerR = r,
                cx = centerX,
                notchHalfWidth = hw,
                notchDepth = depth,
                roundRight = roundRightEdge
            )
        }
        else -> buildRoundedBarPath(w, h, topY, r, roundRight = roundRightEdge)
    }

    drawPath(path = basePath, color = spec.barBg)
    drawPath(path = basePath, color = spec.barBorder, style = Stroke(width = 1.dp.toPx()))

    // Style-specific animated indicators, orbs, waves & spotlight beams
    when (style) {
        HubDockStyle.SLIDE_UNDERLINE -> {
            val lineW = 24.dp.toPx()
            val lineH = 3.dp.toPx()
            drawRoundRect(
                color = spec.accent,
                topLeft = Offset(centerX - lineW / 2f, h - lineH - 4.dp.toPx()),
                size = Size(lineW, lineH),
                cornerRadius = CornerRadius(lineH / 2f, lineH / 2f)
            )
        }

        HubDockStyle.TOP_NOTCH_DOT -> {
            val dotR = 3.3.dp.toPx()
            drawCircle(
                color = spec.accent.copy(alpha = 0.28f),
                radius = dotR * 1.8f,
                center = Offset(centerX, topY + 2.5.dp.toPx())
            )
            drawCircle(
                color = spec.accent,
                radius = dotR,
                center = Offset(centerX, topY + 2.5.dp.toPx())
            )
        }

        HubDockStyle.SOFT_SQUARE_CARD -> {
            val tileW = (slotWidthPx * 0.78f).coerceIn(38.dp.toPx(), 48.dp.toPx())
            val tileH = barH - 8.dp.toPx()
            drawRoundRect(
                color = spec.accent,
                topLeft = Offset(centerX - tileW / 2f, topY + 4.dp.toPx()),
                size = Size(tileW, tileH),
                cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx())
            )
        }

        HubDockStyle.CREST_CLEAN_LIGHT -> {
            val pillW = (slotWidthPx * 0.82f).coerceIn(42.dp.toPx(), 52.dp.toPx())
            val pillH = barH - 8.dp.toPx()
            drawRoundRect(
                color = spec.accent,
                topLeft = Offset(centerX - pillW / 2f, topY + 4.dp.toPx()),
                size = Size(pillW, pillH),
                cornerRadius = CornerRadius(pillH / 2f, pillH / 2f)
            )
        }

        HubDockStyle.CRIMSON_RAISED_CARD -> {
            val cardW = (slotWidthPx * 0.80f).coerceIn(42.dp.toPx(), 52.dp.toPx())
            val cardH = barH - 6.dp.toPx()
            drawRoundRect(
                color = Color.White.copy(alpha = 0.16f),
                topLeft = Offset(centerX - cardW / 2f, topY + 3.dp.toPx()),
                size = Size(cardW, cardH),
                cornerRadius = CornerRadius(15.dp.toPx(), 15.dp.toPx())
            )
            drawRoundRect(
                color = Color.White.copy(alpha = 0.25f),
                topLeft = Offset(centerX - cardW / 2f, topY + 3.dp.toPx()),
                size = Size(cardW, cardH),
                cornerRadius = CornerRadius(15.dp.toPx(), 15.dp.toPx()),
                style = Stroke(width = 1.dp.toPx())
            )
        }

        HubDockStyle.DARK_CRIMSON_WAVE -> {
            val baseY = h - 3.dp.toPx()
            val crestY = topY + 3.5.dp.toPx()
            val hw = (slotWidthPx * 0.56f).coerceIn(24.dp.toPx(), 34.dp.toPx())
            val leftEdge = r * 0.65f
            val rightEdge = if (roundRightEdge) w - r * 0.65f else w
            val waveStart = (centerX - hw).coerceAtLeast(leftEdge)
            val waveEnd = (centerX + hw).coerceAtMost(rightEdge)
            val wavePath = Path().apply {
                moveTo(leftEdge, baseY)
                if (waveStart > leftEdge) lineTo(waveStart, baseY)
                cubicTo(
                    waveStart + hw * 0.52f, baseY,
                    centerX - hw * 0.45f, crestY,
                    centerX, crestY
                )
                cubicTo(
                    centerX + hw * 0.45f, crestY,
                    waveEnd - hw * 0.52f, baseY,
                    waveEnd, baseY
                )
                if (rightEdge > waveEnd) lineTo(rightEdge, baseY)
            }
            // Subtle neon aura + crisp crimson wave stroke
            drawPath(
                path = wavePath,
                color = spec.accent.copy(alpha = 0.28f),
                style = Stroke(width = 5.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            drawPath(
                path = wavePath,
                color = spec.accent,
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }

        HubDockStyle.HOMEBAR_CIRCLE -> {
            val radius = (barH * 0.39f).coerceIn(17.dp.toPx(), 21.dp.toPx())
            val cy = topY + barH / 2f
            drawCircle(
                color = spec.accent.copy(alpha = 0.16f),
                radius = radius + 2.5.dp.toPx(),
                center = Offset(centerX, cy)
            )
            drawCircle(
                color = spec.accent,
                radius = radius,
                center = Offset(centerX, cy)
            )
        }

        HubDockStyle.LIQUID_HILL_BUMP -> {
            val orbR = 17.5.dp.toPx()
            val orbCy = topY + barH / 2f - 10.dp.toPx()
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(spec.accent.copy(alpha = 0.42f), Color.Transparent),
                    center = Offset(centerX, orbCy),
                    radius = orbR * 1.5f
                ),
                radius = orbR * 1.5f,
                center = Offset(centerX, orbCy)
            )
            drawCircle(
                color = spec.accent,
                radius = orbR,
                center = Offset(centerX, orbCy)
            )
        }

        HubDockStyle.CONCAVE_NEON_ORB -> {
            val orbR = 17.5.dp.toPx()
            val orbCy = topY + 2.dp.toPx()
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(spec.accent.copy(alpha = 0.45f), Color.Transparent),
                    center = Offset(centerX, orbCy),
                    radius = orbR * 1.55f
                ),
                radius = orbR * 1.55f,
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
            val orbR = 17.dp.toPx()
            val orbCy = topY + 1.5.dp.toPx()
            // Soft outer glow halo
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(spec.accent.copy(alpha = 0.36f), Color.Transparent),
                    center = Offset(centerX, orbCy),
                    radius = orbR * 1.55f
                ),
                radius = orbR * 1.55f,
                center = Offset(centerX, orbCy)
            )
            // White center circle + thick colored ring border (Magic Navigation Menu 3 look)
            drawCircle(
                color = spec.secondaryAccent,
                radius = orbR,
                center = Offset(centerX, orbCy)
            )
            drawCircle(
                color = spec.accent,
                radius = orbR - 1.5.dp.toPx(),
                center = Offset(centerX, orbCy),
                style = Stroke(width = 3.2.dp.toPx())
            )
        }

        HubDockStyle.NEON_SPOTLIGHT_BEAM -> {
            val ledW = 24.dp.toPx()
            val ledH = 3.2.dp.toPx()
            val beamTopW = ledW * 0.92f
            val beamBotW = (slotWidthPx * 0.92f).coerceIn(44.dp.toPx(), 54.dp.toPx())
            val beamPath = Path().apply {
                moveTo(centerX - beamTopW / 2f, topY + ledH)
                lineTo(centerX + beamTopW / 2f, topY + ledH)
                lineTo(centerX + beamBotW / 2f, h - 2.dp.toPx())
                lineTo(centerX - beamBotW / 2f, h - 2.dp.toPx())
                close()
            }
            // Volumetric downward spotlight cone
            drawPath(
                path = beamPath,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        spec.accent.copy(alpha = 0.44f),
                        spec.accent.copy(alpha = 0.16f),
                        Color.Transparent
                    ),
                    startY = topY + ledH,
                    endY = h
                )
            )
            // Soft radial glow right behind the active icon
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(spec.accent.copy(alpha = 0.30f), Color.Transparent),
                    center = Offset(centerX, topY + barH * 0.52f),
                    radius = 20.dp.toPx()
                ),
                radius = 20.dp.toPx(),
                center = Offset(centerX, topY + barH * 0.52f)
            )
            // Glowing top LED light strip
            drawRoundRect(
                color = spec.accent.copy(alpha = 0.45f),
                topLeft = Offset(centerX - ledW / 2f - 2.dp.toPx(), topY),
                size = Size(ledW + 4.dp.toPx(), ledH + 2.dp.toPx()),
                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
            )
            drawRoundRect(
                color = spec.accent,
                topLeft = Offset(centerX - ledW / 2f, topY + 0.5.dp.toPx()),
                size = Size(ledW, ledH),
                cornerRadius = CornerRadius(ledH / 2f, ledH / 2f)
            )
        }

        HubDockStyle.CREST_PILL -> Unit
    }
}

private fun buildRoundedBarPath(w: Float, h: Float, topY: Float, r: Float, roundRight: Boolean): Path = Path().apply {
    moveTo(0f, topY + r)
    arcTo(Rect(0f, topY, 2f * r, topY + 2f * r), 180f, 90f, false)
    if (roundRight) {
        lineTo(w - r, topY)
        arcTo(Rect(w - 2f * r, topY, w, topY + 2f * r), -90f, 90f, false)
        lineTo(w, h - r)
        arcTo(Rect(w - 2f * r, h - 2f * r, w, h), 0f, 90f, false)
    } else {
        lineTo(w, topY)
        lineTo(w, h)
    }
    lineTo(r, h)
    arcTo(Rect(0f, h - 2f * r, 2f * r, h), 90f, 90f, false)
    close()
}

private fun buildConcaveNotchBarPath(
    w: Float,
    h: Float,
    topY: Float,
    cornerR: Float,
    cx: Float,
    notchHalfWidth: Float,
    notchDepth: Float,
    roundRight: Boolean
): Path = Path().apply {
    val maxRight = if (roundRight) w - cornerR else w
    val clampedCx = cx.coerceIn(cornerR + notchHalfWidth * 0.5f, (maxRight - notchHalfWidth * 0.5f).coerceAtLeast(cornerR + 1f))
    val leftJoin = (clampedCx - notchHalfWidth).coerceAtLeast(cornerR)
    val rightJoin = (clampedCx + notchHalfWidth).coerceAtMost(maxRight)
    val leftSpan = (clampedCx - leftJoin).coerceAtLeast(1f)
    val rightSpan = (rightJoin - clampedCx).coerceAtLeast(1f)

    moveTo(0f, topY + cornerR)
    arcTo(Rect(0f, topY, 2f * cornerR, topY + 2f * cornerR), 180f, 90f, false)
    if (leftJoin > cornerR) lineTo(leftJoin, topY)
    cubicTo(
        leftJoin + leftSpan * 0.52f, topY,
        clampedCx - leftSpan * 0.42f, topY + notchDepth,
        clampedCx, topY + notchDepth
    )
    cubicTo(
        clampedCx + rightSpan * 0.42f, topY + notchDepth,
        rightJoin - rightSpan * 0.52f, topY,
        rightJoin, topY
    )
    if (roundRight) {
        if (w - cornerR > rightJoin) lineTo(w - cornerR, topY)
        arcTo(Rect(w - 2f * cornerR, topY, w, topY + 2f * cornerR), -90f, 90f, false)
        lineTo(w, h - cornerR)
        arcTo(Rect(w - 2f * cornerR, h - 2f * cornerR, w, h), 0f, 90f, false)
    } else {
        lineTo(w, topY)
        lineTo(w, h)
    }
    lineTo(cornerR, h)
    arcTo(Rect(0f, h - 2f * cornerR, 2f * cornerR, h), 90f, 90f, false)
    close()
}

private fun buildHillBumpBarPath(
    w: Float,
    h: Float,
    topY: Float,
    cornerR: Float,
    cx: Float,
    hillHalfWidth: Float,
    hillRise: Float,
    roundRight: Boolean
): Path = Path().apply {
    val maxRight = if (roundRight) w - cornerR else w
    val clampedCx = cx.coerceIn(cornerR + hillHalfWidth * 0.5f, (maxRight - hillHalfWidth * 0.5f).coerceAtLeast(cornerR + 1f))
    val leftJoin = (clampedCx - hillHalfWidth).coerceAtLeast(cornerR)
    val rightJoin = (clampedCx + hillHalfWidth).coerceAtMost(maxRight)
    val leftSpan = (clampedCx - leftJoin).coerceAtLeast(1f)
    val rightSpan = (rightJoin - clampedCx).coerceAtLeast(1f)
    val peakY = (topY - hillRise).coerceAtLeast(1f)

    moveTo(0f, topY + cornerR)
    arcTo(Rect(0f, topY, 2f * cornerR, topY + 2f * cornerR), 180f, 90f, false)
    if (leftJoin > cornerR) lineTo(leftJoin, topY)
    cubicTo(
        leftJoin + leftSpan * 0.50f, topY,
        clampedCx - leftSpan * 0.44f, peakY,
        clampedCx, peakY
    )
    cubicTo(
        clampedCx + rightSpan * 0.44f, peakY,
        rightJoin - rightSpan * 0.50f, topY,
        rightJoin, topY
    )
    if (roundRight) {
        if (w - cornerR > rightJoin) lineTo(w - cornerR, topY)
        arcTo(Rect(w - 2f * cornerR, topY, w, topY + 2f * cornerR), -90f, 90f, false)
        lineTo(w, h - cornerR)
        arcTo(Rect(w - 2f * cornerR, h - 2f * cornerR, w, h), 0f, 90f, false)
    } else {
        lineTo(w, topY)
        lineTo(w, h)
    }
    lineTo(cornerR, h)
    arcTo(Rect(0f, h - 2f * cornerR, 2f * cornerR, h), 90f, 90f, false)
    close()
}

@Composable
private fun CrestClassicDockBar(
    tools: List<HubToolId>,
    activeTool: HubToolId,
    palette: CrestPalette,
    onSelectTool: (HubToolId) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tabBarScroll = rememberScrollState()
    LaunchedEffect(activeTool, tools) {
        val idx = tools.indexOf(activeTool).coerceAtLeast(0)
        val approxOffset = ((idx - 2).coerceAtLeast(0) * 44).coerceAtMost(tabBarScroll.maxValue)
        if (tabBarScroll.maxValue > 0) {
            runCatching { tabBarScroll.animateScrollTo(approxOffset) }
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(palette.card)
            .border(1.dp, palette.border.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
            .padding(horizontal = 5.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(tabBarScroll),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            tools.forEach { tool ->
                val isSelected = tool == activeTool
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSelected) palette.tabActiveBg else Color.Transparent)
                        .clickable { onSelectTool(tool) }
                        .padding(horizontal = if (isSelected) 10.dp else 7.dp, vertical = 5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = toolIconFor(tool),
                            contentDescription = tool.displayTitle,
                            tint = if (isSelected) palette.textPrimary else palette.textSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        if (isSelected) {
                            Text(
                                text = tool.shortTabLabel,
                                color = palette.textPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                    if (isSelected) {
                        Spacer(Modifier.height(2.dp))
                        Box(
                            modifier = Modifier
                                .width(18.dp)
                                .height(2.dp)
                                .clip(CrestTokens.PillShape)
                                .background(palette.tabActiveIndicator)
                        )
                    }
                }
            }
        }

        Spacer(Modifier.width(4.dp))
        Box(
            modifier = Modifier
                .width(1.dp)
                .height(18.dp)
                .background(palette.border)
        )
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onOpenSettings)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Rounded.Settings,
                contentDescription = "Settings",
                tint = palette.textSecondary,
                modifier = Modifier.size(16.dp)
            )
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
 * Interactive 5-tab preview dock used at the top of the Dock Style Picker so users can
 * tap each icon and immediately test the live spring, notch, orb, wave, or neon spotlight animation.
 */
@Composable
fun HubDockStyleLivePlayground(
    style: HubDockStyle,
    palette: CrestPalette = LocalCrestPalette.current,
    modifier: Modifier = Modifier
) {
    var previewActive by remember(style) { mutableStateOf(HubToolId.MUSIC_STREAMER) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(palette.card)
            .border(1.dp, palette.border.copy(alpha = 0.7f), RoundedCornerShape(18.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Interactive Preview • ${style.displayName}",
                    color = palette.textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Tap any icon below to feel the live animation",
                    color = palette.textSecondary,
                    fontSize = 10.5.sp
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
    palette: CrestPalette,
    onSelectTool: (HubToolId) -> Unit
) {
    if (style == HubDockStyle.CREST_PILL) {
        CrestClassicDockBar(
            tools = tools,
            activeTool = activeTool,
            palette = palette,
            onSelectTool = onSelectTool,
            onOpenSettings = { onSelectTool(activeTool) }
        )
        return
    }

    val activeIdx = tools.indexOf(activeTool).coerceAtLeast(0)
    val spec = resolveDockSpec(style, palette, activeIdx)
    val density = LocalDensity.current
    val edgePadDp = 12.dp
    val totalHeightDp = (spec.barHeightDp + spec.topHeadroomDp).dp

    val animatedNeonColor by animateColorAsState(
        targetValue = spec.accent,
        animationSpec = tween(220),
        label = "preview_neon"
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(totalHeightDp)
    ) {
        val slotWidthDp = ((maxWidth - edgePadDp * 2) / tools.size).coerceAtLeast(36.dp)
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
                    spec = spec.copy(accent = animatedNeonColor),
                    slotWidth = slotWidthDp,
                    reducedMotion = false,
                    onClick = { onSelectTool(tool) }
                )
            }
        }
    }
}
