package com.island.dynamic.ui.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.island.dynamic.domain.model.IslandSettings
import com.island.dynamic.ui.hub.CrestPalette
import com.island.dynamic.ui.hub.resolveCrestPalette

@Composable
fun DynamicIslandTheme(
    palette: CrestPalette = resolveCrestPalette(IslandSettings()),
    content: @Composable () -> Unit
) {
    val surfaceCol = if (palette.isGlass) {
        palette.card.copy(alpha = palette.glassMetrics.inAppCardAlpha)
    } else {
        palette.card
    }
    val surfaceVarCol = if (palette.isGlass) {
        palette.cardElevated.copy(alpha = palette.glassMetrics.inAppCardAlpha)
    } else {
        palette.cardElevated
    }
    val colorScheme = if (palette.isLight) {
        lightColorScheme(
            primary = palette.activePillBg,
            onPrimary = palette.activePillFg,
            primaryContainer = surfaceVarCol,
            onPrimaryContainer = palette.textPrimary,
            secondary = palette.toggleGreen,
            onSecondary = Color.White,
            secondaryContainer = palette.tabActiveBg,
            onSecondaryContainer = palette.textPrimary,
            tertiary = palette.accentBlue,
            onTertiary = Color.White,
            background = palette.bg,
            onBackground = palette.textPrimary,
            surface = surfaceCol,
            onSurface = palette.textPrimary,
            surfaceVariant = surfaceVarCol,
            onSurfaceVariant = palette.textSecondary,
            surfaceContainerLowest = palette.bg,
            surfaceContainerLow = surfaceCol,
            surfaceContainer = surfaceCol,
            surfaceContainerHigh = surfaceVarCol,
            surfaceContainerHighest = surfaceVarCol,
            outline = palette.border,
            outlineVariant = palette.border.copy(alpha = 0.5f),
            error = palette.accentRed,
            onError = Color.White
        )
    } else {
        darkColorScheme(
            primary = palette.activePillBg,
            onPrimary = palette.activePillFg,
            primaryContainer = surfaceVarCol,
            onPrimaryContainer = palette.textPrimary,
            secondary = palette.toggleGreen,
            onSecondary = Color(0xFF0A1F16),
            secondaryContainer = palette.tabActiveBg,
            onSecondaryContainer = palette.activePillBg,
            tertiary = palette.accentBlue,
            onTertiary = Color(0xFF0A1926),
            background = palette.bg,
            onBackground = palette.textPrimary,
            surface = surfaceCol,
            onSurface = palette.textPrimary,
            surfaceVariant = surfaceVarCol,
            onSurfaceVariant = palette.textSecondary,
            surfaceContainerLowest = palette.bg,
            surfaceContainerLow = surfaceCol,
            surfaceContainer = surfaceCol,
            surfaceContainerHigh = surfaceVarCol,
            surfaceContainerHighest = surfaceVarCol,
            outline = palette.border,
            outlineVariant = palette.border.copy(alpha = 0.55f),
            error = palette.accentRed,
            onError = Color(0xFF1A0707)
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val ctrl = WindowCompat.getInsetsController(window, view)
            ctrl.isAppearanceLightStatusBars = palette.isLight
            ctrl.isAppearanceLightNavigationBars = palette.isLight
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}
