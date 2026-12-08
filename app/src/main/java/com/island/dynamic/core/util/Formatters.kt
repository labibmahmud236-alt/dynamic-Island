package com.island.dynamic.core.util

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import java.io.ByteArrayOutputStream
import java.util.Locale
import kotlin.math.max

object Formatters {

    private val BANGLA_DIGITS = charArrayOf('০', '১', '২', '৩', '৪', '৫', '৬', '৭', '৮', '৯')

    private val OTP_CONTEXT_REGEX = Regex(
        pattern = """(?i)(?:otp|code|pin|verification|passcode|security\s*code|কোড|পিন)[^\d]{0,16}(\d{4,8})\b|\b(\d{4,8})\s*(?:is\s+your\s+(?:otp|verification|code|pin))"""
    )
    private val GENERIC_6DIGIT_OTP_REGEX = Regex("""\b(\d{6})\b""")

    fun toBanglaNumeralsIfNeeded(input: String, useBangla: Boolean): String {
        if (!useBangla) return input
        val sb = StringBuilder(input.length)
        for (ch in input) {
            if (ch in '0'..'9') {
                sb.append(BANGLA_DIGITS[ch - '0'])
            } else {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun formatDuration(millis: Long, useBanglaNumerals: Boolean = false): String {
        val totalSeconds = max(0L, millis / 1000L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        val raw = if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
        return toBanglaNumeralsIfNeeded(raw, useBanglaNumerals)
    }

    fun formatNetworkSpeed(bytesPerSec: Long, useBanglaNumerals: Boolean = false): String {
        val b = bytesPerSec.coerceAtLeast(0L)
        val raw = when {
            b < 1024L -> "$b B/s"
            b < 100L * 1024L -> String.format(Locale.US, "%.1f KB/s", b / 1024.0)
            b < 1024L * 1024L -> "${b / 1024L} KB/s"
            b < 100L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB/s", b / (1024.0 * 1024.0))
            else -> "${b / (1024L * 1024L)} MB/s"
        }
        return toBanglaNumeralsIfNeeded(raw, useBanglaNumerals)
    }

    fun extractOtpCode(title: String, body: String): String? {
        val combined = "$title $body"
        val contextMatch = OTP_CONTEXT_REGEX.find(combined)
        if (contextMatch != null) {
            val code = contextMatch.groupValues.drop(1).firstOrNull { it.isNotBlank() }
            if (!code.isNullOrBlank()) return code
        }
        // Fallback only when text looks transactional/verification-related
        val lower = combined.lowercase(Locale.US)
        if (lower.contains("verify") || lower.contains("login") || lower.contains("bkash") ||
            lower.contains("nagad") || lower.contains("bank") || lower.contains("auth") ||
            lower.contains("confirm")
        ) {
            return GENERIC_6DIGIT_OTP_REGEX.find(combined)?.groupValues?.getOrNull(1)
        }
        return null
    }

    fun isWithinDndSchedule(
        nowMinutesOfDay: Int,
        startHour: Int,
        startMinute: Int,
        endHour: Int,
        endMinute: Int
    ): Boolean {
        val start = startHour * 60 + startMinute
        val end = endHour * 60 + endMinute
        if (start == end) return false
        return if (start < end) {
            nowMinutesOfDay in start until end
        } else {
            // Wraps past midnight (e.g. 23:00 to 07:00)
            nowMinutesOfDay >= start || nowMinutesOfDay < end
        }
    }

    fun drawableToCompressedBytes(drawable: Drawable?, maxDimensionPx: Int = 96): ByteArray? {
        if (drawable == null) return null
        val bitmap = drawableToScaledBitmap(drawable, maxDimensionPx) ?: return null
        return bitmapToPngBytes(bitmap, recycleAfter = true)
    }

    fun bitmapToCompressedBytes(source: Bitmap?, maxDimensionPx: Int = 192): ByteArray? {
        if (source == null || source.isRecycled) return null
        val scale = minOf(
            1f,
            maxDimensionPx.toFloat() / max(1, source.width),
            maxDimensionPx.toFloat() / max(1, source.height)
        )
        val scaled = if (scale < 1f) {
            val w = max(1, (source.width * scale).toInt())
            val h = max(1, (source.height * scale).toInt())
            Bitmap.createScaledBitmap(source, w, h, true)
        } else {
            source
        }
        return bitmapToPngBytes(scaled, recycleAfter = scaled !== source)
    }

    private fun drawableToScaledBitmap(drawable: Drawable, maxDim: Int): Bitmap? {
        if (drawable is BitmapDrawable && drawable.bitmap != null && !drawable.bitmap.isRecycled) {
            val bmp = drawable.bitmap
            if (bmp.width <= maxDim && bmp.height <= maxDim) {
                return bmp.copy(Bitmap.Config.ARGB_8888, false)
            }
            val ratio = minOf(maxDim.toFloat() / bmp.width, maxDim.toFloat() / bmp.height)
            return Bitmap.createScaledBitmap(
                bmp,
                max(1, (bmp.width * ratio).toInt()),
                max(1, (bmp.height * ratio).toInt()),
                true
            )
        }
        val intrinsicW = if (drawable.intrinsicWidth > 0) drawable.intrinsicWidth else maxDim
        val intrinsicH = if (drawable.intrinsicHeight > 0) drawable.intrinsicHeight else maxDim
        val ratio = minOf(1f, maxDim.toFloat() / intrinsicW, maxDim.toFloat() / intrinsicH)
        val targetW = max(1, (intrinsicW * ratio).toInt())
        val targetH = max(1, (intrinsicH * ratio).toInt())
        return runCatching {
            val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            drawable.setBounds(0, 0, targetW, targetH)
            drawable.draw(canvas)
            bmp
        }.getOrNull()
    }

    private fun bitmapToPngBytes(bitmap: Bitmap, recycleAfter: Boolean): ByteArray? {
        return try {
            ByteArrayOutputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 90, out)
                out.toByteArray()
            }
        } catch (_: Throwable) {
            null
        } finally {
            if (recycleAfter && !bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
    }
}
