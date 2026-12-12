package com.island.dynamic.ui.hub

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CameraEnhance
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Colorize
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Equalizer
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.HourglassTop
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Wallpaper
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material.icons.outlined.Work
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.island.dynamic.domain.model.HubIconStyle
import com.island.dynamic.domain.model.HubToolId

private data class ToolVibrantColors(
    val primary: Color,
    val secondary: Color,
    val deep: Color
)

private val VIBRANT_PALETTE = listOf(
    ToolVibrantColors(Color(0xFF3B82F6), Color(0xFF60A5FA), Color(0xFF1D4ED8)), // Sky Blue
    ToolVibrantColors(Color(0xFFEC4899), Color(0xFFF472B6), Color(0xFFBE185D)), // Vivid Pink
    ToolVibrantColors(Color(0xFF22C55E), Color(0xFF4ADE80), Color(0xFF15803D)), // Lush Green
    ToolVibrantColors(Color(0xFFF97316), Color(0xFFFB923C), Color(0xFFC2410C)), // Warm Orange
    ToolVibrantColors(Color(0xFF8B5CF6), Color(0xFFA78BFA), Color(0xFF6D28D9)), // Electric Violet
    ToolVibrantColors(Color(0xFFF43F5E), Color(0xFFFB7185), Color(0xFFBE123C)), // Coral Red
    ToolVibrantColors(Color(0xFF06B6D4), Color(0xFF22D3EE), Color(0xFF0E7490)), // Electric Cyan
    ToolVibrantColors(Color(0xFFEAB308), Color(0xFFFACC15), Color(0xFFA16207))  // Sunny Gold
)

private fun toolVibrantFor(tool: HubToolId?): ToolVibrantColors {
    val idx = if (tool == null) 6 else (tool.ordinal % VIBRANT_PALETTE.size)
    return VIBRANT_PALETTE[idx]
}

fun toolOutlinedIconFor(tool: HubToolId): ImageVector = when (tool) {
    HubToolId.OVERVIEW -> Icons.Outlined.Dashboard
    HubToolId.NOW_PLAYING -> Icons.Outlined.MusicNote
    HubToolId.MUSIC_STREAMER -> Icons.Outlined.Headphones
    HubToolId.SONG_FINDER -> Icons.Outlined.GraphicEq
    HubToolId.FILES_CONVERTER -> Icons.Outlined.FolderOpen
    HubToolId.VIDEO_DOWNLOADER -> Icons.Outlined.Download
    HubToolId.TIMER -> Icons.Outlined.Alarm
    HubToolId.TODOS -> Icons.AutoMirrored.Outlined.List
    HubToolId.NOTES -> Icons.Outlined.Description
    HubToolId.CLIPBOARD -> Icons.Outlined.ContentPaste
    HubToolId.SHELF -> Icons.Outlined.Inbox
    HubToolId.ASK_AI -> Icons.Outlined.AutoAwesome
    HubToolId.AI_USAGE -> Icons.Outlined.Equalizer
    HubToolId.WEATHER -> Icons.Outlined.Cloud
    HubToolId.LAUNCHER -> Icons.Outlined.Apps
    HubToolId.CALENDAR -> Icons.Outlined.CalendarMonth
    HubToolId.NOTICES -> Icons.Outlined.Notifications
    HubToolId.CAPTURE -> Icons.Outlined.CameraEnhance
    HubToolId.RECORDER -> Icons.Outlined.Mic
    HubToolId.AGENTS -> Icons.Outlined.SmartToy
    HubToolId.SCREEN_TIME -> Icons.Outlined.HourglassTop
    HubToolId.WALLPAPERS -> Icons.Outlined.Wallpaper
    HubToolId.TRANSLATE -> Icons.Outlined.Translate
    HubToolId.CALCULATOR -> Icons.Outlined.Calculate
    HubToolId.COLOR_PICKER -> Icons.Outlined.Colorize
    HubToolId.WORLD_CLOCKS -> Icons.Outlined.Public
    HubToolId.HABITS -> Icons.Outlined.CheckCircle
    HubToolId.WATER -> Icons.Outlined.WaterDrop
    HubToolId.CAMERA_MIRROR -> Icons.Outlined.CameraAlt
    HubToolId.PROMPTER -> Icons.Outlined.RecordVoiceOver
    HubToolId.VAULT -> Icons.Outlined.Lock
    HubToolId.CODE_SCRATCHPAD -> Icons.Outlined.Code
    HubToolId.HARDWARE -> Icons.Outlined.Memory
    HubToolId.PORTFOLIO -> Icons.Outlined.Work
    HubToolId.PLUGINS -> Icons.Outlined.Extension
}

/**
 * Renders any Hub tool icon (or the pinned Settings icon when [tool] is null) in the user's chosen
 * [HubIconStyle] — faithfully supporting Classic Vector + all 15 designer icon packs seamlessly
 * across every one of the 17 Hub Dock Bar designs.
 */
@Composable
fun HubStyledIcon(
    tool: HubToolId?,
    iconStyle: HubIconStyle,
    fallbackTint: Color,
    isSelected: Boolean,
    barIsLight: Boolean,
    size: Dp = 20.dp,
    reducedMotion: Boolean = false,
    modifier: Modifier = Modifier
) {
    val filledVector = if (tool != null) toolIconFor(tool) else Icons.Rounded.Settings
    val outlinedVector = if (tool != null) toolOutlinedIconFor(tool) else Icons.Outlined.Settings
    val desc = tool?.displayTitle ?: "Settings"
    val vibrant = toolVibrantFor(tool)

    if (iconStyle == HubIconStyle.CLASSIC_DEFAULT) {
        Icon(
            imageVector = filledVector,
            contentDescription = desc,
            tint = fallbackTint,
            modifier = modifier.size(size)
        )
        return
    }

    val scale by animateFloatAsState(
        targetValue = if (isSelected) 1.08f else 0.94f,
        animationSpec = if (reducedMotion) tween(60) else spring(dampingRatio = 0.65f, stiffness = 460f),
        label = "styled_ic_scale"
    )
    val contentAlpha = if (isSelected) 1f else 0.88f

    if (iconStyle.isAnimated) {
        Box(
            modifier = modifier
                .size(size)
                .scale(scale)
                .alpha(contentAlpha),
            contentAlignment = Alignment.Center
        ) {
            AnimatedHubIcon(
                tool = tool,
                iconStyle = iconStyle,
                isSelected = isSelected,
                barIsLight = barIsLight,
                size = size,
                reducedMotion = reducedMotion
            )
        }
        return
    }

    Box(
        modifier = modifier
            .size(size)
            .scale(scale)
            .alpha(contentAlpha),
        contentAlignment = Alignment.Center
    ) {
        when (iconStyle) {
            HubIconStyle.CLASSIC_DEFAULT -> Unit

            // 1. Amber Frosted Glass (warm golden solid back layer + frosted silver translucent front glass)
            HubIconStyle.AMBER_GLASS -> {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    if (this.size.minDimension < 4f) return@Canvas
                    val r = this.size.minDimension * 0.34f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0xFFFFB24A), Color(0xFFFF8A1F)),
                            center = Offset(this.size.width * 0.36f, this.size.height * 0.44f),
                            radius = r * 1.45f
                        ),
                        radius = r,
                        center = Offset(this.size.width * 0.36f, this.size.height * 0.44f)
                    )
                    // Translucent frosted glass overlay disc/plate on the right
                    val glassW = this.size.width * 0.62f
                    val glassH = this.size.height * 0.56f
                    val gx = this.size.width * 0.34f
                    val gy = this.size.height * 0.36f
                    drawRoundRect(
                        brush = Brush.linearGradient(
                            colors = listOf(Color(0xB8E5E7EB), Color(0x669CA3AF)),
                            start = Offset(gx, gy),
                            end = Offset(gx + glassW, gy + glassH)
                        ),
                        topLeft = Offset(gx, gy),
                        size = Size(glassW, glassH),
                        cornerRadius = CornerRadius(glassH * 0.35f, glassH * 0.35f)
                    )
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.42f),
                        topLeft = Offset(gx, gy),
                        size = Size(glassW, glassH),
                        cornerRadius = CornerRadius(glassH * 0.35f, glassH * 0.35f),
                        style = Stroke(width = 0.75.dp.toPx())
                    )
                }
                GradientFilledVector(
                    vector = filledVector,
                    desc = desc,
                    brush = Brush.linearGradient(listOf(Color(0xFFFFCA6B), Color(0xFFFF9224))),
                    iconSize = size * 0.72f,
                    modifier = Modifier.offset(x = (-1).dp, y = (-0.8).dp)
                )
                Icon(
                    imageVector = outlinedVector,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.78f),
                    modifier = Modifier
                        .size(size * 0.68f)
                        .offset(x = 1.dp, y = 0.8.dp)
                )
            }

            // 2. White Disc Line (elevated 3D pure white circular button + crisp thin dark line icon)
            HubIconStyle.WHITE_DISC_LINE -> {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    if (this.size.minDimension < 4f) return@Canvas
                    val c = Offset(this.size.width / 2f, this.size.height / 2f)
                    val r = this.size.minDimension * 0.46f
                    // Soft lower-left drop shadow
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0x38000000), Color.Transparent),
                            center = Offset(c.x - 1.2.dp.toPx(), c.y + 1.8.dp.toPx()),
                            radius = r * 1.18f
                        ),
                        radius = r * 1.18f,
                        center = Offset(c.x - 1.2.dp.toPx(), c.y + 1.8.dp.toPx())
                    )
                    // 3D lit white porcelain disc
                    drawCircle(
                        brush = Brush.linearGradient(
                            colors = listOf(Color(0xFFFFFFFF), Color(0xFFEDF1F5), Color(0xFFDDE3EA)),
                            start = Offset(c.x - r, c.y - r),
                            end = Offset(c.x + r, c.y + r)
                        ),
                        radius = r,
                        center = c
                    )
                    drawCircle(
                        color = if (isSelected) Color(0xFF334155).copy(alpha = 0.4f) else Color(0xFFD0D7E0),
                        radius = r,
                        center = c,
                        style = Stroke(width = 0.8.dp.toPx())
                    )
                }
                Icon(
                    imageVector = outlinedVector,
                    contentDescription = desc,
                    tint = Color(0xFF1E293B),
                    modifier = Modifier.size(size * 0.56f)
                )
            }

            // 3. Vibrant Pastel Figma Glass (tilted colorful gradient plate behind frosted milky glass tile)
            HubIconStyle.PASTEL_FIGMA_GLASS -> {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    if (this.size.minDimension < 4f) return@Canvas
                    val w = this.size.width
                    val h = this.size.height
                    // Back tilted vibrant accent layer
                    rotate(degrees = -12f, pivot = Offset(w * 0.44f, h * 0.46f)) {
                        drawRoundRect(
                            brush = Brush.linearGradient(
                                colors = listOf(vibrant.primary, vibrant.secondary),
                                start = Offset(w * 0.08f, h * 0.10f),
                                end = Offset(w * 0.72f, h * 0.78f)
                            ),
                            topLeft = Offset(w * 0.10f, h * 0.10f),
                            size = Size(w * 0.62f, h * 0.64f),
                            cornerRadius = CornerRadius(w * 0.22f, w * 0.22f)
                        )
                    }
                    // Front overlapping milky frosted glass card
                    val fw = w * 0.68f
                    val fh = h * 0.66f
                    val fx = w * 0.24f
                    val fy = h * 0.24f
                    drawRoundRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.88f),
                                vibrant.secondary.copy(alpha = 0.44f),
                                Color.White.copy(alpha = 0.65f)
                            ),
                            start = Offset(fx, fy),
                            end = Offset(fx + fw, fy + fh)
                        ),
                        topLeft = Offset(fx, fy),
                        size = Size(fw, fh),
                        cornerRadius = CornerRadius(w * 0.22f, w * 0.22f)
                    )
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.80f),
                        topLeft = Offset(fx, fy),
                        size = Size(fw, fh),
                        cornerRadius = CornerRadius(w * 0.22f, w * 0.22f),
                        style = Stroke(width = 0.8.dp.toPx())
                    )
                }
                Icon(
                    imageVector = filledVector,
                    contentDescription = desc,
                    tint = vibrant.deep.copy(alpha = 0.92f),
                    modifier = Modifier
                        .size(size * 0.50f)
                        .offset(x = 1.dp, y = 1.dp)
                )
            }

            // 4. Champagne Smoked Glass (rose-champagne back layer + smoked charcoal frosted glass + white highlights)
            HubIconStyle.CHAMPAGNE_SMOKED_GLASS -> {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    if (this.size.minDimension < 4f) return@Canvas
                    val w = this.size.width
                    val h = this.size.height
                    // Rose-champagne back accent peeking top-right
                    drawRoundRect(
                        brush = Brush.linearGradient(
                            colors = listOf(Color(0xFFF3D5C3), Color(0xFFDCAE96)),
                            start = Offset(w * 0.28f, h * 0.08f),
                            end = Offset(w * 0.88f, h * 0.70f)
                        ),
                        topLeft = Offset(w * 0.30f, h * 0.08f),
                        size = Size(w * 0.56f, h * 0.56f),
                        cornerRadius = CornerRadius(w * 0.20f, w * 0.20f)
                    )
                    // Smoked dark translucent frosted glass front plate
                    val fx = w * 0.12f
                    val fy = h * 0.22f
                    val fw = w * 0.72f
                    val fh = h * 0.66f
                    drawRoundRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color(0xCC555863),
                                Color(0xD831333B),
                                Color(0xCC484B55)
                            ),
                            start = Offset(fx, fy),
                            end = Offset(fx + fw, fy + fh)
                        ),
                        topLeft = Offset(fx, fy),
                        size = Size(fw, fh),
                        cornerRadius = CornerRadius(w * 0.22f, w * 0.22f)
                    )
                    // Subtle top-left glass specular sheen
                    drawRoundRect(
                        color = Color(0x66F3D5C3),
                        topLeft = Offset(fx, fy),
                        size = Size(fw, fh),
                        cornerRadius = CornerRadius(w * 0.22f, w * 0.22f),
                        style = Stroke(width = 0.75.dp.toPx())
                    )
                }
                Icon(
                    imageVector = filledVector,
                    contentDescription = desc,
                    tint = Color(0xFFFBF3EE),
                    modifier = Modifier
                        .size(size * 0.50f)
                        .offset(x = (-0.5).dp, y = 1.dp)
                )
            }

            // 5. Rainbow Neon Spark (cyan -> violet -> coral glowing wireframe + neon star bloom dots)
            HubIconStyle.RAINBOW_NEON_SPARK -> {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    if (this.size.minDimension < 4f) return@Canvas
                    val w = this.size.width
                    val h = this.size.height
                    // Ambient cyan + pink bloom halos behind wireframe
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0x6622D3EE), Color.Transparent),
                            center = Offset(w * 0.24f, h * 0.68f),
                            radius = w * 0.38f
                        ),
                        radius = w * 0.38f,
                        center = Offset(w * 0.24f, h * 0.68f)
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0x66FB7185), Color.Transparent),
                            center = Offset(w * 0.78f, h * 0.30f),
                            radius = w * 0.36f
                        ),
                        radius = w * 0.36f,
                        center = Offset(w * 0.78f, h * 0.30f)
                    )
                    // Tiny bright neon sparkle dots
                    drawCircle(Color(0xFF67E8F9), radius = 1.1.dp.toPx(), center = Offset(w * 0.14f, h * 0.72f))
                    drawCircle(Color(0xFFFDA4AF), radius = 1.1.dp.toPx(), center = Offset(w * 0.85f, h * 0.22f))
                    drawCircle(Color(0xFFC084FC), radius = 0.9.dp.toPx(), center = Offset(w * 0.76f, h * 0.82f))
                }
                GradientFilledVector(
                    vector = outlinedVector,
                    desc = desc,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color(0xFF22D3EE),
                            Color(0xFF818CF8),
                            Color(0xFFC084FC),
                            Color(0xFFFB7185)
                        )
                    ),
                    iconSize = size * 0.88f
                )
            }

            // 6. 3D Soft Clay (vibrant colorful 3D molded plastic/clay pill badge with volumetric highlight)
            HubIconStyle.CLAY_3D_COLOR -> {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    if (this.size.minDimension < 4f) return@Canvas
                    val w = this.size.width
                    val h = this.size.height
                    val pad = w * 0.06f
                    val bw = w - pad * 2f
                    val bh = h - pad * 2f
                    val cr = bw * 0.32f
                    // Grounded 3D drop shadow
                    drawRoundRect(
                        color = vibrant.deep.copy(alpha = 0.38f),
                        topLeft = Offset(pad, pad + 1.5.dp.toPx()),
                        size = Size(bw, bh),
                        cornerRadius = CornerRadius(cr, cr)
                    )
                    // Volumetric 3D matte clay body
                    drawRoundRect(
                        brush = Brush.linearGradient(
                            colors = listOf(vibrant.secondary, vibrant.primary, vibrant.deep),
                            start = Offset(pad, pad),
                            end = Offset(pad + bw, pad + bh)
                        ),
                        topLeft = Offset(pad, pad),
                        size = Size(bw, bh),
                        cornerRadius = CornerRadius(cr, cr)
                    )
                    // Soft top-left specular clay sheen
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color.White.copy(alpha = 0.45f), Color.Transparent),
                            center = Offset(w * 0.32f, h * 0.28f),
                            radius = w * 0.38f
                        ),
                        radius = w * 0.38f,
                        center = Offset(w * 0.32f, h * 0.28f)
                    )
                }
                // Embossed shadow + crisp white 3D glyph
                Icon(
                    imageVector = filledVector,
                    contentDescription = null,
                    tint = vibrant.deep.copy(alpha = 0.48f),
                    modifier = Modifier
                        .size(size * 0.56f)
                        .offset(x = 0.7.dp, y = 1.dp)
                )
                Icon(
                    imageVector = filledVector,
                    contentDescription = desc,
                    tint = Color.White,
                    modifier = Modifier.size(size * 0.56f)
                )
            }

            // 7. Dark Neon Spot (deep matte obsidian squircle + glowing colored LED corner bleed + smoked icon)
            HubIconStyle.DARK_NEON_SPOT -> {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    if (this.size.minDimension < 4f) return@Canvas
                    val w = this.size.width
                    val h = this.size.height
                    val cr = w * 0.30f
                    drawRoundRect(
                        color = Color(0xFF121418),
                        topLeft = Offset.Zero,
                        size = Size(w, h),
                        cornerRadius = CornerRadius(cr, cr)
                    )
                    // Glowing colored LED edge hotspot
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                vibrant.secondary.copy(alpha = 0.92f),
                                vibrant.primary.copy(alpha = 0.42f),
                                Color.Transparent
                            ),
                            center = Offset(w * 0.74f, h * 0.72f),
                            radius = w * 0.48f
                        ),
                        radius = w * 0.48f,
                        center = Offset(w * 0.74f, h * 0.72f)
                    )
                    // Crisp bright LED core spark
                    drawCircle(
                        color = Color.White.copy(alpha = 0.85f),
                        radius = 1.6.dp.toPx(),
                        center = Offset(w * 0.75f, h * 0.74f)
                    )
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.14f),
                        topLeft = Offset.Zero,
                        size = Size(w, h),
                        cornerRadius = CornerRadius(cr, cr),
                        style = Stroke(width = 0.75.dp.toPx())
                    )
                }
                GradientFilledVector(
                    vector = filledVector,
                    desc = desc,
                    brush = Brush.linearGradient(
                        colors = listOf(Color(0xFF4B5563), Color(0xFF9CA3AF), vibrant.secondary)
                    ),
                    iconSize = size * 0.58f
                )
            }

            // 8. Alabaster White 3D Neumorphic Relief (sculpted matte white plaster icon + dual-offset shadows)
            HubIconStyle.ALABASTER_NEUMORPHIC -> {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    if (this.size.minDimension < 4f) return@Canvas
                    val w = this.size.width
                    val h = this.size.height
                    val cr = w * 0.28f
                    // Soft bottom-right ambient cast shadow
                    drawRoundRect(
                        color = Color(0x36000000),
                        topLeft = Offset(1.3.dp.toPx(), 1.5.dp.toPx()),
                        size = Size(w - 1.5.dp.toPx(), h - 1.5.dp.toPx()),
                        cornerRadius = CornerRadius(cr, cr)
                    )
                    // Sculpted matte alabaster tile
                    drawRoundRect(
                        brush = Brush.linearGradient(
                            colors = listOf(Color(0xFFFFFFFF), Color(0xFFF0F1F4), Color(0xFFDCE0E6)),
                            start = Offset.Zero,
                            end = Offset(w, h)
                        ),
                        topLeft = Offset.Zero,
                        size = Size(w - 1.dp.toPx(), h - 1.dp.toPx()),
                        cornerRadius = CornerRadius(cr, cr)
                    )
                    if (barIsLight) {
                        drawRoundRect(
                            color = Color(0x22000000),
                            topLeft = Offset.Zero,
                            size = Size(w - 1.dp.toPx(), h - 1.dp.toPx()),
                            cornerRadius = CornerRadius(cr, cr),
                            style = Stroke(width = 0.6.dp.toPx())
                        )
                    }
                }
                // Cast shadow + white top highlight + matte ivory icon relief
                Icon(
                    imageVector = filledVector,
                    contentDescription = null,
                    tint = Color(0x558B94A3),
                    modifier = Modifier
                        .size(size * 0.58f)
                        .offset(x = 0.9.dp, y = 1.dp)
                )
                Icon(
                    imageVector = filledVector,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier
                        .size(size * 0.58f)
                        .offset(x = (-0.6).dp, y = (-0.6).dp)
                )
                Icon(
                    imageVector = filledVector,
                    contentDescription = desc,
                    tint = Color(0xFFE5E7EC),
                    modifier = Modifier.size(size * 0.58f)
                )
            }

            // 9. Dreamy Bloom Glass (soft pastel multi-color gradient + glowing pearl frosted aura)
            HubIconStyle.DREAMY_BLOOM_GLASS -> {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    if (this.size.minDimension < 4f) return@Canvas
                    val w = this.size.width
                    val h = this.size.height
                    // Soft pastel glow cloud
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(vibrant.secondary.copy(alpha = 0.52f), Color.Transparent),
                            center = Offset(w * 0.5f, h * 0.54f),
                            radius = w * 0.56f
                        ),
                        radius = w * 0.56f,
                        center = Offset(w * 0.5f, h * 0.54f)
                    )
                    // Translucent frosted white glass backdrop pill
                    val fw = w * 0.72f
                    val fh = h * 0.66f
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color(0xD8FFFFFF), Color(0x70FFFFFF)),
                            startY = h * 0.16f,
                            endY = h * 0.84f
                        ),
                        topLeft = Offset((w - fw) / 2f, h * 0.17f),
                        size = Size(fw, fh),
                        cornerRadius = CornerRadius(w * 0.24f, w * 0.24f)
                    )
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.75f),
                        topLeft = Offset((w - fw) / 2f, h * 0.17f),
                        size = Size(fw, fh),
                        cornerRadius = CornerRadius(w * 0.24f, w * 0.24f),
                        style = Stroke(width = 0.75.dp.toPx())
                    )
                }
                GradientFilledVector(
                    vector = filledVector,
                    desc = desc,
                    brush = Brush.linearGradient(listOf(vibrant.primary, vibrant.secondary)),
                    iconSize = size * 0.56f
                )
            }

            // 10. Dark Gradient Contour (dark vertical gradient fill framed by glowing neon gradient rim)
            HubIconStyle.DARK_GRADIENT_RIM -> {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    if (this.size.minDimension < 4f) return@Canvas
                    val w = this.size.width
                    val h = this.size.height
                    val cr = w * 0.30f
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                vibrant.primary.copy(alpha = 0.30f),
                                Color(0xFF0A0B10)
                            )
                        ),
                        topLeft = Offset(0.8.dp.toPx(), 0.8.dp.toPx()),
                        size = Size(w - 1.6.dp.toPx(), h - 1.6.dp.toPx()),
                        cornerRadius = CornerRadius(cr, cr)
                    )
                    drawRoundRect(
                        brush = Brush.linearGradient(
                            colors = listOf(vibrant.secondary, vibrant.primary, vibrant.secondary.copy(alpha = 0.55f))
                        ),
                        topLeft = Offset(0.8.dp.toPx(), 0.8.dp.toPx()),
                        size = Size(w - 1.6.dp.toPx(), h - 1.6.dp.toPx()),
                        cornerRadius = CornerRadius(cr, cr),
                        style = Stroke(width = 1.25.dp.toPx())
                    )
                }
                GradientFilledVector(
                    vector = outlinedVector,
                    desc = desc,
                    brush = Brush.verticalGradient(listOf(vibrant.secondary, vibrant.primary)),
                    iconSize = size * 0.56f
                )
            }

            // 11. Emerald Cyber Glass (vivid neon emerald backplate + smoked glass front + white diamond glints)
            HubIconStyle.EMERALD_CYBER_GLASS -> {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    if (this.size.minDimension < 4f) return@Canvas
                    val w = this.size.width
                    val h = this.size.height
                    // Vivid electric neon green back accent
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0xFF10F468), Color(0xFF05C954)),
                            center = Offset(w * 0.64f, h * 0.36f),
                            radius = w * 0.34f
                        ),
                        radius = w * 0.32f,
                        center = Offset(w * 0.64f, h * 0.36f)
                    )
                    // Tilted dark frosted smoked glass front card with green subsurface bleed
                    val fx = w * 0.10f
                    val fy = h * 0.22f
                    val fw = w * 0.72f
                    val fh = h * 0.66f
                    drawRoundRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color(0xC83E4A45),
                                Color(0xB81D3A2D),
                                Color(0xD8272C2E)
                            ),
                            start = Offset(fx, fy),
                            end = Offset(fx + fw, fy + fh)
                        ),
                        topLeft = Offset(fx, fy),
                        size = Size(fw, fh),
                        cornerRadius = CornerRadius(w * 0.22f, w * 0.22f)
                    )
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.42f),
                        topLeft = Offset(fx, fy),
                        size = Size(fw, fh),
                        cornerRadius = CornerRadius(w * 0.22f, w * 0.22f),
                        style = Stroke(width = 0.75.dp.toPx())
                    )
                    // Signature 4-point white diamond sparkle star on top-left corner
                    drawSparkleStar(center = Offset(fx + 1.5.dp.toPx(), fy + 1.5.dp.toPx()), radius = 2.6.dp.toPx())
                }
                Icon(
                    imageVector = filledVector,
                    contentDescription = desc,
                    tint = Color.White,
                    modifier = Modifier
                        .size(size * 0.48f)
                        .offset(x = (-0.8).dp, y = 1.dp)
                )
            }

            // 12. Tangerine Split Duotone (bold geometric frame + warm orange-to-peach gradient split accent)
            HubIconStyle.TANGERINE_SPLIT_LINE -> {
                val frameColor = if (barIsLight) Color(0xFF141D2E) else Color(0xFFEFF3F8)
                Canvas(modifier = Modifier.fillMaxSize()) {
                    if (this.size.minDimension < 4f) return@Canvas
                    val w = this.size.width
                    val h = this.size.height
                    drawCircle(
                        brush = Brush.linearGradient(
                            colors = listOf(Color(0xFFFF6A00), Color(0xFFFFB547)),
                            start = Offset(w * 0.2f, h * 0.2f),
                            end = Offset(w * 0.85f, h * 0.85f)
                        ),
                        radius = w * 0.30f,
                        center = Offset(w * 0.60f, h * 0.56f)
                    )
                }
                GradientFilledVector(
                    vector = filledVector,
                    desc = null,
                    brush = Brush.linearGradient(listOf(Color(0xFFFF6B00), Color(0xFFFFBC5E))),
                    iconSize = size * 0.74f,
                    modifier = Modifier.offset(x = 1.dp, y = 0.8.dp)
                )
                Icon(
                    imageVector = outlinedVector,
                    contentDescription = desc,
                    tint = frameColor,
                    modifier = Modifier
                        .size(size * 0.78f)
                        .offset(x = (-0.6).dp, y = (-0.5).dp)
                )
            }

            // 13. Dark Slate Indigo Badge (charcoal layered circle + periwinkle indigo highlight + vibrant pink/sky micro-dot)
            HubIconStyle.DARK_SLATE_BADGE -> {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    if (this.size.minDimension < 4f) return@Canvas
                    val w = this.size.width
                    val h = this.size.height
                    // Deep slate circular backing
                    drawCircle(
                        color = Color(0xFF232736),
                        radius = w * 0.46f,
                        center = Offset(w * 0.5f, h * 0.5f)
                    )
                    // Subtle layered inner slate plate
                    drawRoundRect(
                        color = Color(0xFF343B50),
                        topLeft = Offset(w * 0.18f, h * 0.18f),
                        size = Size(w * 0.64f, h * 0.64f),
                        cornerRadius = CornerRadius(w * 0.18f, w * 0.18f)
                    )
                    // Micro vibrant pink or periwinkle status badge dot at bottom-right
                    val dotColor = if ((tool?.ordinal ?: 0) % 2 == 0) Color(0xFFF43F8E) else Color(0xFF6C8CFF)
                    drawCircle(
                        color = Color(0xFF191C26),
                        radius = 3.2.dp.toPx(),
                        center = Offset(w * 0.80f, h * 0.78f)
                    )
                    drawCircle(
                        color = dotColor,
                        radius = 2.3.dp.toPx(),
                        center = Offset(w * 0.80f, h * 0.78f)
                    )
                }
                GradientFilledVector(
                    vector = filledVector,
                    desc = desc,
                    brush = Brush.linearGradient(listOf(Color(0xFF93B4FF), Color(0xFF637CFF))),
                    iconSize = size * 0.54f
                )
            }

            // 14. Cobalt Frosted 3D (dreamy periwinkle -> lavender -> aqua-mint 3D frosted acrylic glass)
            HubIconStyle.COBALT_FROSTED_3D -> {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    if (this.size.minDimension < 4f) return@Canvas
                    val w = this.size.width
                    val h = this.size.height
                    // Luminous blue-violet ambient glow
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0x555B7CFF), Color.Transparent),
                            center = Offset(w * 0.5f, h * 0.5f),
                            radius = w * 0.52f
                        ),
                        radius = w * 0.52f,
                        center = Offset(w * 0.5f, h * 0.5f)
                    )
                    // Frosted acrylic backplate
                    drawRoundRect(
                        brush = Brush.linearGradient(
                            colors = listOf(Color(0xFF4F6BFF), Color(0xFF8C7BFF), Color(0xFF5EEAD4)),
                            start = Offset(w * 0.1f, h * 0.1f),
                            end = Offset(w * 0.9f, h * 0.9f)
                        ),
                        topLeft = Offset(w * 0.12f, h * 0.12f),
                        size = Size(w * 0.76f, h * 0.76f),
                        cornerRadius = CornerRadius(w * 0.26f, w * 0.26f)
                    )
                    // Translucent milky acrylic glass top bevel
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color(0x88FFFFFF), Color(0x18FFFFFF)),
                            startY = h * 0.12f,
                            endY = h * 0.72f
                        ),
                        topLeft = Offset(w * 0.12f, h * 0.12f),
                        size = Size(w * 0.76f, h * 0.76f),
                        cornerRadius = CornerRadius(w * 0.26f, w * 0.26f)
                    )
                    // Signature small aqua-mint 3D accent sphere at top-right
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0xFFA7F3D0), Color(0xFF2DD4BF)),
                            center = Offset(w * 0.80f, h * 0.22f),
                            radius = 3.dp.toPx()
                        ),
                        radius = 2.4.dp.toPx(),
                        center = Offset(w * 0.80f, h * 0.22f)
                    )
                }
                Icon(
                    imageVector = filledVector,
                    contentDescription = desc,
                    tint = Color(0xFFF5F8FF),
                    modifier = Modifier.size(size * 0.52f)
                )
            }

            // 15. Mint Split Geometry (crisp bold geometric outline + vibrant mint-to-lime gradient split fill)
            HubIconStyle.MINT_SPLIT_LINE -> {
                val frameColor = if (barIsLight) Color(0xFF162231) else Color(0xFFEDF2F7)
                Canvas(modifier = Modifier.fillMaxSize()) {
                    if (this.size.minDimension < 4f) return@Canvas
                    val w = this.size.width
                    val h = this.size.height
                    drawCircle(
                        brush = Brush.linearGradient(
                            colors = listOf(Color(0xFF10D98E), Color(0xFFA3E635)),
                            start = Offset(w * 0.2f, h * 0.15f),
                            end = Offset(w * 0.85f, h * 0.85f)
                        ),
                        radius = w * 0.30f,
                        center = Offset(w * 0.42f, h * 0.56f)
                    )
                }
                GradientFilledVector(
                    vector = filledVector,
                    desc = null,
                    brush = Brush.linearGradient(listOf(Color(0xFF10D98E), Color(0xFFA3E635))),
                    iconSize = size * 0.74f,
                    modifier = Modifier.offset(x = (-1).dp, y = 0.8.dp)
                )
                Icon(
                    imageVector = outlinedVector,
                    contentDescription = desc,
                    tint = frameColor,
                    modifier = Modifier
                        .size(size * 0.78f)
                        .offset(x = 0.6.dp, y = (-0.5).dp)
                )
            }

            else -> Unit
        }
    }
}

@Composable
private fun GradientFilledVector(
    vector: ImageVector,
    desc: String?,
    brush: Brush,
    iconSize: Dp,
    modifier: Modifier = Modifier
) {
    Icon(
        imageVector = vector,
        contentDescription = desc,
        tint = Color.White,
        modifier = modifier
            .size(iconSize)
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .drawWithContent {
                drawContent()
                drawRect(brush = brush, blendMode = BlendMode.SrcIn)
            }
    )
}

private fun DrawScope.drawSparkleStar(center: Offset, radius: Float) {
    val path = Path().apply {
        moveTo(center.x, center.y - radius)
        quadraticTo(center.x, center.y, center.x + radius, center.y)
        quadraticTo(center.x, center.y, center.x, center.y + radius)
        quadraticTo(center.x, center.y, center.x - radius, center.y)
        quadraticTo(center.x, center.y, center.x, center.y - radius)
        close()
    }
    drawPath(path = path, color = Color.White)
}

private val ICON_GALLERY_SAMPLES = listOf(
    HubToolId.OVERVIEW,
    HubToolId.MUSIC_STREAMER,
    HubToolId.FILES_CONVERTER,
    HubToolId.VIDEO_DOWNLOADER,
    HubToolId.NOTICES,
    null // Settings gear
)

/**
 * Visual gallery card showing 6 real rendered icons (with live 60 FPS motion for animated packs)
 * for each of the 30 Hub Icon Packs.
 */
@Composable
fun HubIconStylePreviewCard(
    iconStyle: HubIconStyle,
    selected: Boolean,
    palette: CrestPalette = LocalCrestPalette.current,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val previewBg = if (iconStyle.isAnimated) {
        resolveAnimatedIconTheme(iconStyle, null).previewBg
    } else {
        when (iconStyle) {
            HubIconStyle.WHITE_DISC_LINE,
            HubIconStyle.PASTEL_FIGMA_GLASS,
            HubIconStyle.ALABASTER_NEUMORPHIC,
            HubIconStyle.DREAMY_BLOOM_GLASS,
            HubIconStyle.TANGERINE_SPLIT_LINE,
            HubIconStyle.MINT_SPLIT_LINE -> Color(0xFFF3F5F9)
            HubIconStyle.RAINBOW_NEON_SPARK,
            HubIconStyle.DARK_NEON_SPOT,
            HubIconStyle.DARK_GRADIENT_RIM -> Color(0xFF0A0B0F)
            else -> Color(0xFF1A1D24)
        }
    }
    val previewBarIsLight = previewBg.red * 0.299f + previewBg.green * 0.587f + previewBg.blue * 0.114f > 0.62f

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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = iconStyle.displayName,
                        color = if (selected) palette.activePillBg else palette.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (iconStyle.isAnimated) {
                        Text(
                            text = "LIVE",
                            color = palette.toggleGreen,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(palette.toggleGreen.copy(alpha = 0.16f))
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }
                Text(
                    text = iconStyle.tagline,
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

        ProvideHubIconAnimationClock(enabled = iconStyle.isAnimated) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(previewBg)
                    .border(1.dp, palette.border.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ICON_GALLERY_SAMPLES.forEachIndexed { idx, sampleTool ->
                    HubStyledIcon(
                        tool = sampleTool,
                        iconStyle = iconStyle,
                        fallbackTint = if (idx == 1) palette.activePillBg else palette.textSecondary,
                        isSelected = idx == 1,
                        barIsLight = previewBarIsLight,
                        size = 26.dp
                    )
                }
            }
        }
    }
}
