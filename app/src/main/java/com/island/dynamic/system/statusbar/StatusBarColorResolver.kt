package com.island.dynamic.system.statusbar

import android.app.UiModeManager
import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.util.LruCache
import android.util.TypedValue
import androidx.core.graphics.ColorUtils
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

data class ResolvedBarAppearance(
    val bgColorArgb: Long,
    val isDarkBackground: Boolean
)

/**
 * Screenshot-free resolver that matches the custom status bar background and foreground
 * contrast to the active foreground app's theme / system Light-Dark mode / home wallpaper.
 */
@Singleton
class StatusBarColorResolver @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val cache = LruCache<String, ResolvedBarAppearance>(64)

    fun resolveForSystemTheme(): ResolvedBarAppearance {
        val isDark = isSystemNightMode()
        return if (isDark) {
            ResolvedBarAppearance(bgColorArgb = 0xFF000000, isDarkBackground = true)
        } else {
            ResolvedBarAppearance(bgColorArgb = 0xFFF8FAFC, isDarkBackground = false)
        }
    }

    fun resolveForPackage(packageName: String?): ResolvedBarAppearance {
        return runCatching {
            val isNight = isSystemNightMode()
            if (packageName.isNullOrBlank()) {
                return@runCatching resolveForSystemTheme()
            }

            val launcherPkg = resolveLauncherPackage()
            if (packageName == launcherPkg) {
                return@runCatching resolveForHomeWallpaper(isNight)
            }

            val cacheKey = "$packageName:$isNight"
            cache.get(cacheKey)?.let { return@runCatching it }

            val resolved = inspectAppTheme(packageName, isNight) ?: heuristicFallback(packageName, isNight)
            cache.put(cacheKey, resolved)
            resolved
        }.getOrElse {
            resolveForSystemTheme()
        }
    }

    private fun resolveForHomeWallpaper(isNight: Boolean): ResolvedBarAppearance {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            val colors = runCatching {
                WallpaperManager.getInstance(context).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
            }.getOrNull()
            if (colors != null) {
                val supportsDarkText =
                    (colors.colorHints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT) != 0
                val primaryInt = colors.primaryColor.toArgb()
                val argb = 0xFF000000L or (primaryInt.toLong() and 0x00FFFFFFL)
                val darkBg = if (supportsDarkText) false else ColorUtils.calculateLuminance(primaryInt) < 0.45
                return ResolvedBarAppearance(bgColorArgb = argb, isDarkBackground = darkBg)
            }
        }
        return resolveForSystemTheme()
    }

    private fun inspectAppTheme(packageName: String, isNight: Boolean): ResolvedBarAppearance? {
        return runCatching {
            val pm = context.packageManager
            val launchIntent = pm.getLaunchIntentForPackage(packageName)
            val component = launchIntent?.component
            val actTheme = component?.let {
                runCatching { pm.getActivityInfo(it, 0).themeResource }.getOrNull()
            } ?: 0
            val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(packageName, 0)
            }
            val themeRes = if (actTheme != 0) actTheme else appInfo.theme
            if (themeRes == 0) return null

            val rawPkgCtx = context.createPackageContext(packageName, 0)
            val nightConfig = Configuration(rawPkgCtx.resources.configuration).apply {
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                    if (isNight) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
            }
            val themedCtx = rawPkgCtx.createConfigurationContext(nightConfig)
            val theme = themedCtx.resources.newTheme()
            theme.applyStyle(themeRes, true)

            val attrs = intArrayOf(
                android.R.attr.statusBarColor,
                android.R.attr.windowLightStatusBar,
                android.R.attr.windowBackground,
                android.R.attr.colorPrimaryDark
            )
            val ta = theme.obtainStyledAttributes(attrs)
            try {
                val sbColorVal = TypedValue()
                val hasStatusColor = ta.getValue(0, sbColorVal) &&
                    sbColorVal.type in TypedValue.TYPE_FIRST_COLOR_INT..TypedValue.TYPE_LAST_COLOR_INT
                val sbColor = if (hasStatusColor) sbColorVal.data else Color.TRANSPARENT

                val isLightSb = ta.getBoolean(1, !isNight)

                val bgVal = TypedValue()
                val hasWindowBg = ta.getValue(2, bgVal) &&
                    bgVal.type in TypedValue.TYPE_FIRST_COLOR_INT..TypedValue.TYPE_LAST_COLOR_INT
                val windowBg = if (hasWindowBg) bgVal.data else Color.TRANSPARENT

                val primaryDarkVal = TypedValue()
                val hasPrimaryDark = ta.getValue(3, primaryDarkVal) &&
                    primaryDarkVal.type in TypedValue.TYPE_FIRST_COLOR_INT..TypedValue.TYPE_LAST_COLOR_INT
                val primaryDark = if (hasPrimaryDark) primaryDarkVal.data else Color.TRANSPARENT

                val chosenInt = when {
                    Color.alpha(sbColor) >= 230 -> sbColor
                    Color.alpha(windowBg) >= 230 -> windowBg
                    Color.alpha(primaryDark) >= 230 -> primaryDark
                    else -> if (isLightSb && !isNight) Color.parseColor("#FFF8FAFC") else Color.parseColor("#FF0B0E14")
                }

                val opaqueArgb = 0xFF000000L or (chosenInt.toLong() and 0x00FFFFFFL)
                val darkBg = ColorUtils.calculateLuminance(chosenInt) < 0.45
                ResolvedBarAppearance(bgColorArgb = opaqueArgb, isDarkBackground = darkBg)
            } finally {
                ta.recycle()
            }
        }.getOrNull()
    }

    private fun heuristicFallback(packageName: String, isNight: Boolean): ResolvedBarAppearance {
        val lower = packageName.lowercase()
        if (lower.contains("camera") || lower.contains("netflix") ||
            lower.contains("spotify") || lower.contains("twitch")
        ) {
            return ResolvedBarAppearance(bgColorArgb = 0xFF000000, isDarkBackground = true)
        }
        return if (isNight) {
            ResolvedBarAppearance(bgColorArgb = 0xFF000000, isDarkBackground = true)
        } else {
            ResolvedBarAppearance(bgColorArgb = 0xFFFFFFFF, isDarkBackground = false)
        }
    }

    private fun isSystemNightMode(): Boolean {
        val uiModeMgr = context.getSystemService(UiModeManager::class.java)
        val nightMask = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return nightMask == Configuration.UI_MODE_NIGHT_YES ||
            uiModeMgr?.nightMode == UiModeManager.MODE_NIGHT_YES
    }

    private fun resolveLauncherPackage(): String? {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val ri = context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        return ri?.activityInfo?.packageName
    }
}
