package com.island.dynamic.tools.hub

import android.app.ActivityManager
import android.content.Context
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import java.io.File
import kotlin.math.pow

/**
 * Pure Kotlin Shunting-Yard math evaluator & unit converter + system hardware inspector.
 */
object SmallToolsEngine {

    fun evaluateExpression(raw: String): Double {
        val tokens = tokenize(raw)
        val output = ArrayDeque<String>()
        val ops = ArrayDeque<String>()
        val prec = mapOf("+" to 1, "-" to 1, "*" to 2, "/" to 2, "%" to 2, "^" to 3)

        for (tok in tokens) {
            when {
                tok.toDoubleOrNull() != null -> output.addLast(tok)
                tok == "(" -> ops.addLast(tok)
                tok == ")" -> {
                    while (ops.isNotEmpty() && ops.last() != "(") {
                        output.addLast(ops.removeLast())
                    }
                    if (ops.isEmpty() || ops.last() != "(") throw IllegalArgumentException("Mismatched parentheses")
                    ops.removeLast()
                }
                tok in prec -> {
                    val p = prec[tok]!!
                    while (ops.isNotEmpty() && ops.last() in prec) {
                        val top = ops.last()
                        val topP = prec[top]!!
                        if ((tok != "^" && topP >= p) || (tok == "^" && topP > p)) {
                            output.addLast(ops.removeLast())
                        } else break
                    }
                    ops.addLast(tok)
                }
            }
        }
        while (ops.isNotEmpty()) {
            val op = ops.removeLast()
            if (op == "(" || op == ")") throw IllegalArgumentException("Mismatched parentheses")
            output.addLast(op)
        }

        val stack = ArrayDeque<Double>()
        for (item in output) {
            val num = item.toDoubleOrNull()
            if (num != null) {
                stack.addLast(num)
            } else {
                if (stack.size < 2) throw IllegalArgumentException("Invalid expression")
                val b = stack.removeLast()
                val a = stack.removeLast()
                val res = when (item) {
                    "+" -> a + b
                    "-" -> a - b
                    "*" -> a * b
                    "/" -> if (b == 0.0) throw ArithmeticException("Division by zero") else a / b
                    "%" -> a % b
                    "^" -> a.pow(b)
                    else -> throw IllegalArgumentException("Unknown operator $item")
                }
                stack.addLast(res)
            }
        }
        if (stack.size != 1) throw IllegalArgumentException("Malformed expression")
        return stack.single()
    }

    private fun tokenize(expr: String): List<String> {
        val cleaned = expr.replace("×", "*").replace("÷", "/").replace(" ", "")
        val out = mutableListOf<String>()
        var i = 0
        while (i < cleaned.length) {
            val ch = cleaned[i]
            val isUnaryMinus = ch == '-' && (out.isEmpty() || out.last() in listOf("+", "-", "*", "/", "%", "^", "("))
            if (ch.isDigit() || ch == '.' || isUnaryMinus) {
                val start = i
                if (isUnaryMinus) i++
                while (i < cleaned.length && (cleaned[i].isDigit() || cleaned[i] == '.')) i++
                out.add(cleaned.substring(start, i))
            } else if (ch in charArrayOf('+', '-', '*', '/', '%', '^', '(', ')')) {
                out.add(ch.toString())
                i++
            } else {
                throw IllegalArgumentException("Unsupported character: $ch")
            }
        }
        return out
    }

    enum class UnitCategory(val title: String, val units: List<String>) {
        LENGTH("Length", listOf("m", "km", "cm", "mm", "mi", "ft", "in")),
        WEIGHT("Weight", listOf("kg", "g", "mg", "lb", "oz")),
        TEMP("Temperature", listOf("°C", "°F", "K")),
        DATA("Data", listOf("B", "KB", "MB", "GB", "TB")),
        SPEED("Speed", listOf("m/s", "km/h", "mph"))
    }

    fun convertUnit(value: Double, category: UnitCategory, fromUnit: String, toUnit: String): Double {
        if (fromUnit == toUnit) return value
        return when (category) {
            UnitCategory.TEMP -> {
                val c = when (fromUnit) {
                    "°F" -> (value - 32.0) * 5.0 / 9.0
                    "K" -> value - 273.15
                    else -> value
                }
                when (toUnit) {
                    "°F" -> c * 9.0 / 5.0 + 32.0
                    "K" -> c + 273.15
                    else -> c
                }
            }
            UnitCategory.LENGTH -> {
                val meters = value * lengthToMeter(fromUnit)
                meters / lengthToMeter(toUnit)
            }
            UnitCategory.WEIGHT -> {
                val grams = value * weightToGrams(fromUnit)
                grams / weightToGrams(toUnit)
            }
            UnitCategory.DATA -> {
                val bytes = value * dataToBytes(fromUnit)
                bytes / dataToBytes(toUnit)
            }
            UnitCategory.SPEED -> {
                val mps = value * speedToMps(fromUnit)
                mps / speedToMps(toUnit)
            }
        }
    }

    private fun lengthToMeter(u: String) = when (u) {
        "km" -> 1000.0; "cm" -> 0.01; "mm" -> 0.001; "mi" -> 1609.344; "ft" -> 0.3048; "in" -> 0.0254; else -> 1.0
    }

    private fun weightToGrams(u: String) = when (u) {
        "kg" -> 1000.0; "mg" -> 0.001; "lb" -> 453.59237; "oz" -> 28.34952; else -> 1.0
    }

    private fun dataToBytes(u: String) = when (u) {
        "KB" -> 1024.0; "MB" -> 1024.0 * 1024.0; "GB" -> 1024.0.pow(3); "TB" -> 1024.0.pow(4); else -> 1.0
    }

    private fun speedToMps(u: String) = when (u) {
        "km/h" -> 1.0 / 3.6; "mph" -> 0.44704; else -> 1.0
    }

    /**
     * Evaluates a natural-language math or unit conversion line (Crest Calc style):
     * - "5 km in miles" -> "3.11 mi"
     * - "20% of 1500" -> "300"
     * - "100 c to f" -> "212 °F"
     * - "(12 + 8) * 3.5" -> "70"
     * - "14:30 + 45m" -> "15:15"
     */
    fun evaluateCalcLine(rawLine: String): String? {
        val line = rawLine.trim()
        if (line.isBlank() || line.startsWith("#") || line.startsWith("//")) return null

        // Time arithmetic: HH:mm + Nm / - Nm
        val timeMatch = Regex("^(\\d{1,2}):(\\d{2})\\s*([+-])\\s*(\\d+)\\s*(m|min|mins|h|hr|hrs)?$", RegexOption.IGNORE_CASE).find(line)
        if (timeMatch != null) {
            val h = timeMatch.groupValues[1].toIntOrNull() ?: return null
            val m = timeMatch.groupValues[2].toIntOrNull() ?: return null
            val sign = if (timeMatch.groupValues[3] == "-") -1 else 1
            val amt = timeMatch.groupValues[4].toIntOrNull() ?: return null
            val unit = timeMatch.groupValues[5].lowercase()
            val deltaMin = if (unit.startsWith("h")) amt * 60 else amt
            val totalMin = ((h * 60 + m) + sign * deltaMin).let { ((it % 1440) + 1440) % 1440 }
            return String.format(java.util.Locale.US, "%02d:%02d", totalMin / 60, totalMin % 60)
        }

        // Percentage phrase: "20% of 1500"
        val pctOfMatch = Regex("^(-?[\\d.]+)\\s*%\\s*of\\s*(-?[\\d.]+)$", RegexOption.IGNORE_CASE).find(line)
        if (pctOfMatch != null) {
            val p = pctOfMatch.groupValues[1].toDoubleOrNull() ?: return null
            val base = pctOfMatch.groupValues[2].toDoubleOrNull() ?: return null
            return formatCompactDouble(base * p / 100.0)
        }

        // Unit conversion: "<expr> <unitA> in/to <unitB>"
        val convMatch = Regex("^(.+?)\\s+([a-zA-Z°/]+)\\s+(?:in|to|->)\\s+([a-zA-Z°/]+)$", RegexOption.IGNORE_CASE).find(line)
        if (convMatch != null) {
            val numVal = runCatching { evaluateExpression(convMatch.groupValues[1]) }.getOrNull() ?: return null
            val fromCanonical = normalizeUnitToken(convMatch.groupValues[2])
            val toCanonical = normalizeUnitToken(convMatch.groupValues[3])
            if (fromCanonical != null && toCanonical != null) {
                val cat = UnitCategory.entries.firstOrNull { fromCanonical in it.units && toCanonical in it.units }
                if (cat != null) {
                    val out = convertUnit(numVal, cat, fromCanonical, toCanonical)
                    return "${formatCompactDouble(out)} $toCanonical"
                }
            }
        }

        // Trailing "+ N%" or "- N%" (e.g. "250 * 4 + 18%" handled left-to-right or suffix)
        val plusPct = Regex("^(.+?)\\s*([+-])\\s*(\\d+(?:\\.\\d+)?)%$").find(line)
        if (plusPct != null) {
            val base = runCatching { evaluateExpression(plusPct.groupValues[1]) }.getOrNull() ?: return null
            val p = plusPct.groupValues[3].toDoubleOrNull() ?: return null
            val out = if (plusPct.groupValues[2] == "+") base * (1.0 + p / 100.0) else base * (1.0 - p / 100.0)
            return formatCompactDouble(out)
        }

        // Math helper functions: sqrt(x), sin/cos(x), simple arithmetic
        val expanded = expandMathFunctions(line)
        return runCatching { formatCompactDouble(evaluateExpression(expanded)) }.getOrNull()
    }

    private fun expandMathFunctions(raw: String): String {
        var s = raw
        val fnRegex = Regex("(sqrt|abs)\\(([^()]+)\\)", RegexOption.IGNORE_CASE)
        repeat(4) {
            s = fnRegex.replace(s) { m ->
                val v = runCatching { evaluateExpression(m.groupValues[2]) }.getOrNull() ?: return@replace m.value
                val out = when (m.groupValues[1].lowercase()) {
                    "sqrt" -> kotlin.math.sqrt(v.coerceAtLeast(0.0))
                    else -> kotlin.math.abs(v)
                }
                out.toString()
            }
        }
        return s.replace("pi", kotlin.math.PI.toString(), ignoreCase = true)
    }

    private fun normalizeUnitToken(raw: String): String? = when (raw.lowercase()) {
        "m", "meter", "meters" -> "m"
        "km", "kilometer", "kilometers" -> "km"
        "cm", "centimeter", "centimeters" -> "cm"
        "mm", "millimeter", "millimeters" -> "mm"
        "mi", "mile", "miles" -> "mi"
        "ft", "foot", "feet" -> "ft"
        "in", "inch", "inches" -> "in"
        "kg", "kilogram", "kilograms" -> "kg"
        "g", "gram", "grams" -> "g"
        "mg" -> "mg"
        "lb", "lbs", "pound", "pounds" -> "lb"
        "oz", "ounce", "ounces" -> "oz"
        "c", "°c", "celsius" -> "°C"
        "f", "°f", "fahrenheit" -> "°F"
        "k", "kelvin" -> "K"
        "b", "byte", "bytes" -> "B"
        "kb" -> "KB"
        "mb" -> "MB"
        "gb" -> "GB"
        "tb" -> "TB"
        "m/s", "mps" -> "m/s"
        "km/h", "kmh", "kph" -> "km/h"
        "mph" -> "mph"
        else -> null
    }

    fun formatCompactDouble(value: Double): String {
        if (value.isNaN() || value.isInfinite()) return "Error"
        val rounded = kotlin.math.round(value * 1_000_000.0) / 1_000_000.0
        return if (rounded % 1.0 == 0.0 && kotlin.math.abs(rounded) < 1e12) {
            rounded.toLong().toString()
        } else {
            String.format(java.util.Locale.US, "%.4f", rounded).trimEnd('0').trimEnd('.')
        }
    }

    data class HardwareSnapshot(
        val deviceModel: String,
        val androidVersion: String,
        val cpuCores: Int,
        val cpuAbi: String,
        val ramUsedMb: Long,
        val ramTotalMb: Long,
        val storageFreeGb: Double,
        val storageTotalGb: Double,
        val batteryPercent: Int,
        val batteryTempC: Float,
        val batteryHealth: String
    )

    fun readHardwareSnapshot(context: Context): HardwareSnapshot {
        val am = context.getSystemService(ActivityManager::class.java)
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val totalRam = memInfo.totalMem / (1024L * 1024L)
        val availRam = memInfo.availMem / (1024L * 1024L)

        val stat = StatFs(Environment.getDataDirectory().path)
        val totalStorage = stat.totalBytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
        val freeStorage = stat.availableBytes.toDouble() / (1024.0 * 1024.0 * 1024.0)

        val bm = context.getSystemService(BatteryManager::class.java)
        val batPct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: 0
        val batIntent = context.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
        val tempTenths = batIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 300) ?: 300
        val healthInt = batIntent?.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_GOOD)
            ?: BatteryManager.BATTERY_HEALTH_GOOD
        val healthStr = when (healthInt) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheat"
            BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Replace"
            else -> "Normal"
        }
        return HardwareSnapshot(
            deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}",
            androidVersion = "Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})",
            cpuCores = Runtime.getRuntime().availableProcessors(),
            cpuAbi = Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown",
            ramUsedMb = (totalRam - availRam).coerceAtLeast(0L),
            ramTotalMb = totalRam,
            storageFreeGb = freeStorage,
            storageTotalGb = totalStorage,
            batteryPercent = batPct,
            batteryTempC = tempTenths / 10f,
            batteryHealth = healthStr
        )
    }
}
