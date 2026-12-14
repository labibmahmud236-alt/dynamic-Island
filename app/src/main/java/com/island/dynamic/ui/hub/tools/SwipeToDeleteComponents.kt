package com.island.dynamic.ui.hub.tools

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.island.dynamic.R
import com.island.dynamic.ui.hub.LocalCrestPalette
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Two-stage right-to-left swipe-to-delete container shared across Tool-Hub lists:
 * - **Gentle swipe left:** Snaps open to reveal a crisp crimson **Delete** button beside the row.
 * - **Deep or fast swipe left (>50% width):** Gives tactile haptic feedback and deletes immediately.
 * - **Zero bleed at rest:** The crimson tray is composed only while `swipedPx > 1f`.
 */
@Composable
internal fun HubSwipeToDeleteRow(
    itemKey: String,
    isRevealed: Boolean,
    onRevealChanged: (Boolean) -> Unit,
    onDelete: () -> Unit,
    cornerRadius: Dp = 12.dp,
    content: @Composable () -> Unit
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val revealWidthPx = remember(density) { with(density) { 86.dp.toPx() } }
    val offsetX = remember(itemKey) { Animatable(0f) }
    var rowWidthPx by remember(itemKey) { mutableFloatStateOf(0f) }
    var crossedDeepThreshold by remember(itemKey) { mutableStateOf(false) }
    var lastDragDelta by remember(itemKey) { mutableFloatStateOf(0f) }

    LaunchedEffect(isRevealed) {
        val target = if (isRevealed) -revealWidthPx else 0f
        if (kotlin.math.abs(offsetX.value - target) > 1f) {
            offsetX.animateTo(
                targetValue = target,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        }
    }

    val swipedPx = (-offsetX.value).coerceAtLeast(0f)
    val deepThresholdPx = (rowWidthPx * 0.50f).coerceAtLeast(revealWidthPx * 1.65f)
    val inDeepZone = rowWidthPx > 0f && swipedPx >= deepThresholdPx

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(cornerRadius))
            .onSizeChanged { rowWidthPx = it.width.toFloat().coerceAtLeast(1f) }
    ) {
        if (swipedPx > 1f) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(if (inDeepZone) Color(0xFFEF4444) else Color(0xFFDC2626))
                    .clickable {
                        scope.launch {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            val exitTarget = -rowWidthPx.coerceAtLeast(revealWidthPx)
                            offsetX.animateTo(exitTarget, tween(150))
                            onDelete()
                        }
                    }
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(if (inDeepZone) 18.dp else 16.dp)
                    )
                    Text(
                        text = stringResource(R.string.song_finder_delete_btn),
                        color = Color.White,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(offsetX.value.roundToInt(), 0) }
                .pointerInput(itemKey, rowWidthPx) {
                    detectHorizontalDragGestures(
                        onDragStart = {
                            crossedDeepThreshold = false
                            lastDragDelta = 0f
                        },
                        onHorizontalDrag = { _, dragAmount ->
                            lastDragDelta = dragAmount
                            val maxDrag = rowWidthPx.coerceAtLeast(revealWidthPx * 2f)
                            val next = (offsetX.value + dragAmount).coerceIn(-maxDrag, 0f)
                            scope.launch { offsetX.snapTo(next) }
                            val nowDeep = (-next) >= deepThresholdPx
                            if (nowDeep && !crossedDeepThreshold) {
                                crossedDeepThreshold = true
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            } else if (!nowDeep && crossedDeepThreshold) {
                                crossedDeepThreshold = false
                            }
                        },
                        onDragCancel = {
                            scope.launch {
                                val target = if (isRevealed) -revealWidthPx else 0f
                                offsetX.animateTo(target, spring(stiffness = Spring.StiffnessMediumLow))
                            }
                        },
                        onDragEnd = {
                            val finalSwiped = -offsetX.value
                            val shouldDeleteNow = finalSwiped >= deepThresholdPx ||
                                (finalSwiped >= revealWidthPx * 1.32f && lastDragDelta < -18f)
                            val shouldRevealButton = finalSwiped >= revealWidthPx * 0.42f
                            scope.launch {
                                when {
                                    shouldDeleteNow -> {
                                        if (!crossedDeepThreshold) {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        }
                                        val exitTarget = -rowWidthPx.coerceAtLeast(revealWidthPx * 2f)
                                        offsetX.animateTo(exitTarget, tween(160))
                                        onDelete()
                                    }
                                    shouldRevealButton -> {
                                        onRevealChanged(true)
                                        offsetX.animateTo(
                                            -revealWidthPx,
                                            spring(
                                                dampingRatio = Spring.DampingRatioNoBouncy,
                                                stiffness = Spring.StiffnessMediumLow
                                            )
                                        )
                                    }
                                    else -> {
                                        onRevealChanged(false)
                                        offsetX.animateTo(
                                            0f,
                                            spring(
                                                dampingRatio = Spring.DampingRatioNoBouncy,
                                                stiffness = Spring.StiffnessMediumLow
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    )
                }
        ) {
            content()
        }
    }
}

/**
 * Chrome-style floating Undo popup bar with a smooth animated countdown progress strip.
 */
@Composable
internal fun HubUndoDeleteBanner(
    message: String,
    nonce: Long,
    durationMs: Long,
    onUndo: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalCrestPalette.current
    val progress = remember(nonce) { Animatable(1f) }
    LaunchedEffect(nonce) {
        progress.snapTo(1f)
        progress.animateTo(
            targetValue = 0f,
            animationSpec = tween(durationMillis = durationMs.toInt(), easing = LinearEasing)
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xF21A1D21))
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 11.dp, end = 8.dp, top = 8.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Delete,
                contentDescription = null,
                tint = Color(0xFFF87171),
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = message,
                color = Color.White,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(palette.activePillBg)
                    .clickable(onClick = onUndo)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Undo,
                    contentDescription = null,
                    tint = palette.activePillFg,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = stringResource(R.string.song_finder_undo_btn),
                    color = palette.activePillFg,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.60f),
                modifier = Modifier
                    .size(16.dp)
                    .clickable(onClick = onDismiss)
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.5.dp)
                .background(Color.White.copy(alpha = 0.10f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress.value.coerceIn(0f, 1f))
                    .height(2.5.dp)
                    .background(palette.activePillBg)
            )
        }
    }
}
