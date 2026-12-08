package com.island.dynamic.system.cutout

import android.content.Context
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import android.view.DisplayCutout
import android.view.Surface
import android.view.WindowInsets
import android.view.WindowManager
import com.island.dynamic.domain.model.CutoutGeometry
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

@Singleton
class CutoutDetector @Inject constructor(
    @ApplicationContext private val context: Context
) {

    fun detectCurrentGeometry(): CutoutGeometry {
        val wm = context.getSystemService(WindowManager::class.java)
        val displayMgr = context.getSystemService(DisplayManager::class.java)
        val defaultDisplay = runCatching { displayMgr?.getDisplay(Display.DEFAULT_DISPLAY) }.getOrNull()
        val dm = context.resources.displayMetrics
        val density = dm.density.coerceAtLeast(1f)

        val windowMetricsQuint = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wm != null) {
            runCatching {
                val metrics = wm.currentWindowMetrics
                val bounds = metrics.bounds
                val insets = metrics.windowInsets
                val sbInset = insets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top
                val cutoutTop = insets.displayCutout?.safeInsetTop ?: 0
                val sbTop = maxOf(sbInset, cutoutTop)
                val rot = defaultDisplay?.rotation ?: Surface.ROTATION_0
                val cutout = insets.displayCutout ?: defaultDisplay?.cutout
                Quint(bounds.width(), bounds.height(), rot, sbTop, cutout)
            }.getOrNull()
        } else {
            null
        }

        val (screenW, screenH, rotation, statusBarH, displayCutout) = windowMetricsQuint ?: run {
            @Suppress("DEPRECATION")
            val display = defaultDisplay ?: wm?.defaultDisplay
            val realSize = android.graphics.Point()
            @Suppress("DEPRECATION")
            display?.getRealSize(realSize)
            val w = if (realSize.x > 0) realSize.x else dm.widthPixels
            val h = if (realSize.y > 0) realSize.y else dm.heightPixels
            @Suppress("DEPRECATION")
            val rot = display?.rotation ?: Surface.ROTATION_0
            val sbResId = context.resources.getIdentifier("status_bar_height", "dimen", "android")
            val sbTop = if (sbResId > 0) context.resources.getDimensionPixelSize(sbResId) else (28 * density).toInt()
            val cutout: DisplayCutout? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                display?.cutout
            } else {
                null
            }
            Quint(w, h, rot, sbTop, cutout)
        }

        val topCutoutRect = pickTopFrontCameraRect(displayCutout, screenW, screenH, statusBarH)
        return if (topCutoutRect != null) {
            CutoutGeometry(
                hasCutout = true,
                centerXpx = topCutoutRect.exactCenterX(),
                topYpx = topCutoutRect.top.toFloat(),
                widthPx = topCutoutRect.width().toFloat(),
                heightPx = topCutoutRect.height().toFloat(),
                screenWidthPx = screenW,
                screenHeightPx = screenH,
                statusBarHeightPx = statusBarH,
                density = density,
                rotation = rotation
            )
        } else {
            // Fallback for notchless / API 26-27 devices: top-center virtual pill anchor
            CutoutGeometry(
                hasCutout = false,
                centerXpx = screenW / 2f,
                topYpx = (6f * density),
                widthPx = 104f * density,
                heightPx = 30f * density,
                screenWidthPx = screenW,
                screenHeightPx = screenH,
                statusBarHeightPx = statusBarH,
                density = density,
                rotation = rotation
            )
        }
    }

    private fun pickTopFrontCameraRect(
        cutout: DisplayCutout?,
        screenW: Int,
        screenH: Int,
        statusBarH: Int
    ): Rect? {
        if (cutout == null) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val topRect = cutout.boundingRectTop
            if (!topRect.isEmpty) return topRect
        }
        val rects = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            cutout.boundingRects
        } else {
            emptyList()
        }
        if (rects.isEmpty()) return null

        val maxTopThreshold = maxOf(statusBarH * 2, screenH / 6)
        val topCandidates = rects.filter { !it.isEmpty && it.top <= maxTopThreshold }
        val pool = topCandidates.ifEmpty { rects.filterNot { it.isEmpty } }
        // Pick candidate closest to top and horizontal center if multiple cutouts exist
        return pool.minByOrNull { r ->
            r.top * 2 + abs(r.centerX() - screenW / 2)
        }
    }

    private data class Quint<A, B, C, D, E>(
        val first: A,
        val second: B,
        val third: C,
        val fourth: D,
        val fifth: E
    )

    companion object {
        /**
         * Computes the clamped top-left X coordinate (in pixels) for an island of [islandWidthPx]
         * anchored at the detected cutout center + user [offsetXDp]. Clamping guarantees that
         * even off-center punch-holes (top-left or top-right) remain inside screen bounds when expanded.
         */
        fun computeClampedLeftX(
            cutout: CutoutGeometry,
            islandWidthPx: Float,
            offsetXDp: Float,
            edgePaddingDp: Float = 8f
        ): Int {
            val density = cutout.density.coerceAtLeast(1f)
            val anchorCenter = if (cutout.centerXpx > 0f) cutout.centerXpx else cutout.screenWidthPx / 2f
            val desiredCenter = anchorCenter + offsetXDp * density
            val desiredLeft = desiredCenter - (islandWidthPx / 2f)
            val padPx = edgePaddingDp * density
            val maxLeft = (cutout.screenWidthPx - islandWidthPx - padPx).coerceAtLeast(padPx)
            return desiredLeft.coerceIn(padPx, maxLeft).toInt()
        }

        /**
         * Computes the top Y coordinate (in pixels) centered over the cutout or offset by user settings.
         */
        fun computeTopY(
            cutout: CutoutGeometry,
            islandHeightPx: Float,
            topMarginDp: Float,
            offsetYDp: Float
        ): Int {
            val density = cutout.density.coerceAtLeast(1f)
            val baseTop = if (cutout.hasCutout && cutout.heightPx > 0f) {
                val cutoutCenterY = cutout.topYpx + cutout.heightPx / 2f
                val alignedTop = cutoutCenterY - islandHeightPx / 2f
                alignedTop + topMarginDp * density
            } else {
                topMarginDp * density
            }
            val maxTop = (cutout.screenHeightPx - islandHeightPx).coerceAtLeast(0f)
            return (baseTop + offsetYDp * density).coerceIn(0f, maxTop).toInt()
        }
    }
}
