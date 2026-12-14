package com.island.dynamic.tools.music

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.roundToInt

data class PitchEstimate(
    val freqHz: Float,
    val midiNote: Int,
    val noteName: String,
    val normalizedLevel: Float,
    val confidence: Float
)

data class MelodyContour(
    val midiNotes: List<Int>,
    val noteNames: List<String>,
    val semitoneIntervals: IntArray,
    val parsonsCode: String,
    val pitchedFrameRatio: Float
)

data class CuratedMelodySeed(
    val title: String,
    val artist: String,
    val query: String,
    val intervals: IntArray
)

data class MelodyMatchCandidate(
    val title: String,
    val artist: String,
    val searchQuery: String,
    val source: String,
    val score: Float
)

/**
 * Pure-Kotlin DSP & Multi-Engine Hum / Melody ("Tune") Matcher for Song & Gojol Finder:
 *
 * 1. Real-time YIN fundamental-frequency (F0) pitch estimation (`75 Hz – 1100 Hz`) for live
 *    musical note display and pitch-ribbon visualization while humming or singing.
 * 2. Scale- & key-invariant semitone-interval segmentation + Parsons Code (`*UUDR...`) extraction.
 * 3. Dynamic Time Warping (DTW) matcher against curated iconic Bangla Gojols, Nasheeds, Bangla,
 *    South Asian & global melodies (works regardless of vocal pitch/key or singing speed).
 * 4. Public Musipedia Parsons-Code contour lookup + optional Gemini 2.0 Flash multimodal audio
 *    identification whenever the user has configured a Gemini API key in Ask AI.
 */
object HumMelodyMatcher {

    const val SAMPLE_RATE_HZ = ShazamSignatureGenerator.SAMPLE_RATE_HZ // 16000 Hz
    private const val MIN_FREQ_HZ = 75f
    private const val MAX_FREQ_HZ = 1100f
    private const val YIN_THRESHOLD = 0.16f

    private val NOTE_NAMES = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")

    // Curated key-invariant semitone-interval signatures for beloved Bangla Gojols, Nasheeds,
    // Bangla classics, Bollywood & iconic world melodies (first note relative = 0; intervals = delta semitones).
    internal val CURATED_MELODIES: List<CuratedMelodySeed> = listOf(
        CuratedMelodySeed(
            title = "Hasbi Rabbi Jallallah",
            artist = "Islamic Nasheed / Gojol",
            query = "Hasbi Rabbi Jallallah Sami Yusuf Gojol",
            intervals = intArrayOf(0, 2, 1, 2, -2, -1, 1, -1, -2)
        ),
        CuratedMelodySeed(
            title = "Maula Ya Salli Wa Sallim",
            artist = "Qasida Burda / Islamic Gojol",
            query = "Maula Ya Salli Wa Sallim Nasheed Gojol",
            intervals = intArrayOf(2, 1, 2, -2, -1, -2, 2, 1, -1, -2)
        ),
        CuratedMelodySeed(
            title = "Tala' al-Badru 'Alayna",
            artist = "Traditional Islamic Nasheed",
            query = "Tala al Badru Alayna Nasheed",
            intervals = intArrayOf(2, 2, 1, -1, -2, 2, -2, -2)
        ),
        CuratedMelodySeed(
            title = "Mustafa Jaan-e-Rahmat Pe Lakhon Salam",
            artist = "Islamic Naat / Gojol",
            query = "Mustafa Jaan e Rahmat Pe Lakhon Salam",
            intervals = intArrayOf(0, 3, 2, 0, -2, 2, 3, -3, -2)
        ),
        CuratedMelodySeed(
            title = "Amar Shonar Bangla",
            artist = "Rabindranath Tagore",
            query = "Amar Shonar Bangla National Anthem",
            intervals = intArrayOf(2, 2, -2, -2, 4, 3, -2, -3, -2)
        ),
        CuratedMelodySeed(
            title = "Ekla Cholo Re",
            artist = "Rabindranath Tagore",
            query = "Jodi Tor Dak Shune Keu Na Ashe Ekla Cholo Re",
            intervals = intArrayOf(0, 2, 2, 1, -1, -2, -2, 2, 2, -4)
        ),
        CuratedMelodySeed(
            title = "Happy Birthday to You",
            artist = "Traditional",
            query = "Happy Birthday to You song",
            intervals = intArrayOf(0, 2, -2, 5, -1, -4, 0, 2, -2, 7, -2)
        ),
        CuratedMelodySeed(
            title = "Bella Ciao",
            artist = "Traditional / Money Heist",
            query = "Bella Ciao original song",
            intervals = intArrayOf(5, 2, 1, -3, -5, 5, 2, 1, -3, -5, 5, 2, 1)
        ),
        CuratedMelodySeed(
            title = "Faded",
            artist = "Alan Walker",
            query = "Alan Walker Faded",
            intervals = intArrayOf(0, 0, 4, 0, 0, 3, 0, 0, -2, 0, 0, -5)
        ),
        CuratedMelodySeed(
            title = "Shape of You",
            artist = "Ed Sheeran",
            query = "Ed Sheeran Shape of You",
            intervals = intArrayOf(3, 0, -3, 3, 0, -3, 3, 0, 2, -2, -3)
        ),
        CuratedMelodySeed(
            title = "Tum Hi Ho",
            artist = "Arijit Singh",
            query = "Tum Hi Ho Arijit Singh",
            intervals = intArrayOf(2, 1, -1, -2, -2, 2, 1, 2, -2, -1)
        ),
        CuratedMelodySeed(
            title = "Twinkle Twinkle Little Star",
            artist = "Traditional Melody",
            query = "Twinkle Twinkle Little Star",
            intervals = intArrayOf(0, 7, 0, 2, 0, -2, -2, 0, -1, 0, -2, 0, -2)
        )
    )

    fun freqToMidi(freqHz: Float): Int {
        if (freqHz <= 0f) return -1
        return (69.0 + 12.0 * (ln(freqHz.toDouble() / 440.0) / ln(2.0))).roundToInt()
    }

    fun midiToNoteName(midi: Int): String {
        if (midi < 0 || midi > 127) return ""
        val octave = (midi / 12) - 1
        return "${NOTE_NAMES[midi % 12]}$octave"
    }

    /**
     * YIN fundamental frequency estimator on a 16 kHz mono PCM frame (recommended >= 512 samples).
     * Returns `null` for silence, breath, or unpitched noise.
     */
    fun estimatePitchYin(
        samples: ShortArray,
        offset: Int = 0,
        length: Int = samples.size - offset,
        sampleRate: Int = SAMPLE_RATE_HZ
    ): PitchEstimate? {
        if (offset < 0 || length < 440 || offset + length > samples.size) return null

        // Remove DC offset and reject low-energy silence
        var mean = 0.0
        for (i in 0 until length) {
            mean += samples[offset + i].toDouble()
        }
        mean /= length

        var energy = 0.0
        val buf = FloatArray(length)
        for (i in 0 until length) {
            val v = (samples[offset + i].toDouble() - mean) / 32768.0
            buf[i] = v.toFloat()
            energy += v * v
        }
        val rms = kotlin.math.sqrt(energy / length)
        if (rms < 0.010) return null

        val minTau = (sampleRate / MAX_FREQ_HZ).toInt().coerceAtLeast(10)
        val maxTau = min((sampleRate / MIN_FREQ_HZ).toInt(), length / 2 - 1)
        if (maxTau <= minTau + 2) return null

        val halfLen = length - maxTau
        val diff = FloatArray(maxTau + 1)
        for (tau in 1..maxTau) {
            var sum = 0f
            for (j in 0 until halfLen) {
                val d = buf[j] - buf[j + tau]
                sum += d * d
            }
            diff[tau] = sum
        }

        val cmndf = FloatArray(maxTau + 1)
        cmndf[0] = 1f
        var runningSum = 0f
        for (tau in 1..maxTau) {
            runningSum += diff[tau]
            cmndf[tau] = if (runningSum > 1e-9f) diff[tau] * tau / runningSum else 1f
        }

        // First local minimum below YIN_THRESHOLD
        var bestTau = -1
        var tau = minTau
        while (tau <= maxTau) {
            if (cmndf[tau] < YIN_THRESHOLD) {
                while (tau + 1 <= maxTau && cmndf[tau + 1] < cmndf[tau]) {
                    tau++
                }
                bestTau = tau
                break
            }
            tau++
        }

        // Fallback: global minimum if still reasonably periodic
        if (bestTau < 0) {
            var minVal = Float.MAX_VALUE
            for (t in minTau..maxTau) {
                if (cmndf[t] < minVal) {
                    minVal = cmndf[t]
                    bestTau = t
                }
            }
            if (minVal > 0.30f || bestTau < 0) return null
        }

        // Parabolic interpolation around bestTau for sub-sample frequency precision
        val refinedTau = if (bestTau in (minTau + 1) until maxTau) {
            val s0 = cmndf[bestTau - 1]
            val s1 = cmndf[bestTau]
            val s2 = cmndf[bestTau + 1]
            val denom = 2f * (2f * s1 - s2 - s0)
            if (abs(denom) > 1e-6f) bestTau + (s2 - s0) / denom else bestTau.toFloat()
        } else {
            bestTau.toFloat()
        }

        if (refinedTau <= 0f) return null
        val freqHz = sampleRate.toFloat() / refinedTau
        if (freqHz < MIN_FREQ_HZ || freqHz > MAX_FREQ_HZ) return null

        val midi = freqToMidi(freqHz)
        val confidence = (1f - cmndf[bestTau]).coerceIn(0f, 1f)
        // Map vocal MIDI range ~40 (E2) .. 84 (C6) onto 0..1 for pitch ribbon rendering
        val norm = ((midi - 40f) / 44f).coerceIn(0.05f, 0.95f)

        return PitchEstimate(
            freqHz = freqHz,
            midiNote = midi,
            noteName = midiToNoteName(midi),
            normalizedLevel = norm,
            confidence = confidence
        )
    }

    /**
     * Extracts a clean, vibrato-smoothed sequence of MIDI notes, semitone intervals, and
     * Parsons Code (`*UUDR...`) from a 16 kHz mono PCM recording of humming or singing.
     */
    fun extractMelodyContour(
        pcm16k: ShortArray,
        sampleRate: Int = SAMPLE_RATE_HZ
    ): MelodyContour {
        val frameSize = (sampleRate * 0.040f).toInt() // 40ms window = 640 samples
        val hopSize = (sampleRate * 0.025f).toInt()   // 25ms hop = 400 samples
        if (pcm16k.size < frameSize) {
            return MelodyContour(emptyList(), emptyList(), IntArray(0), "*", 0f)
        }

        val rawMidi = ArrayList<Int>(pcm16k.size / hopSize)
        var totalFrames = 0
        var pitchedFrames = 0
        var pos = 0
        while (pos + frameSize <= pcm16k.size) {
            totalFrames++
            val est = estimatePitchYin(pcm16k, pos, frameSize, sampleRate)
            if (est != null && est.confidence >= 0.65f) {
                rawMidi.add(est.midiNote)
                pitchedFrames++
            } else {
                rawMidi.add(-1)
            }
            pos += hopSize
        }

        if (rawMidi.isEmpty() || pitchedFrames == 0) {
            return MelodyContour(emptyList(), emptyList(), IntArray(0), "*", 0f)
        }

        // 3-point median filter on pitched runs to suppress single-frame octave jumps
        val smoothed = IntArray(rawMidi.size) { i ->
            val c = rawMidi[i]
            if (c < 0) return@IntArray -1
            val prev = if (i > 0 && rawMidi[i - 1] >= 0) rawMidi[i - 1] else c
            val next = if (i + 1 < rawMidi.size && rawMidi[i + 1] >= 0) rawMidi[i + 1] else c
            val arr = intArrayOf(prev, c, next)
            arr.sort()
            arr[1]
        }

        // Segment stable notes (run length >= 3 frames ~= 75ms)
        val notes = ArrayList<Int>()
        var runNote = -1
        var runLen = 0
        for (m in smoothed) {
            if (m >= 0 && (runNote < 0 || abs(m - runNote) <= 0)) {
                if (runNote < 0) runNote = m
                runLen++
            } else {
                if (runNote >= 0 && runLen >= 3) {
                    // Collapse consecutive identical notes separated only by brief vibrato unless clearly separated
                    if (notes.isEmpty() || notes.last() != runNote || runLen >= 10) {
                        notes.add(runNote)
                    }
                }
                if (m >= 0) {
                    runNote = m
                    runLen = 1
                } else {
                    runNote = -1
                    runLen = 0
                }
            }
        }
        if (runNote >= 0 && runLen >= 3) {
            if (notes.isEmpty() || notes.last() != runNote || runLen >= 10) {
                notes.add(runNote)
            }
        }

        if (notes.size < 2) {
            return MelodyContour(
                midiNotes = notes,
                noteNames = notes.map(::midiToNoteName),
                semitoneIntervals = IntArray(0),
                parsonsCode = "*",
                pitchedFrameRatio = pitchedFrames.toFloat() / totalFrames.coerceAtLeast(1)
            )
        }

        val intervals = IntArray(notes.size - 1) { i ->
            (notes[i + 1] - notes[i]).coerceIn(-12, 12)
        }
        val parsons = buildString {
            append('*')
            for (d in intervals) {
                when {
                    d > 0 -> append('U')
                    d < 0 -> append('D')
                    else -> append('R')
                }
            }
        }

        return MelodyContour(
            midiNotes = notes,
            noteNames = notes.map(::midiToNoteName),
            semitoneIntervals = intervals,
            parsonsCode = parsons,
            pitchedFrameRatio = pitchedFrames.toFloat() / totalFrames.coerceAtLeast(1)
        )
    }

    /**
     * Key-invariant & tempo-tolerant Dynamic Time Warping (DTW) matching of extracted semitone
     * intervals against [CURATED_MELODIES]. Strictly thresholded so random humming never returns
     * false positive matches.
     */
    fun matchCuratedMelody(contour: MelodyContour): MelodyMatchCandidate? {
        val query = contour.semitoneIntervals
        if (query.size < 5) return null

        var bestSeed: CuratedMelodySeed? = null
        var bestAvgCost = Float.MAX_VALUE

        for (seed in CURATED_MELODIES) {
            val ref = seed.intervals
            // Compare query against full seed or matching sub-window so partial hums match too
            val avgCost = subsequenceDtwAvgError(query, ref)
            if (avgCost < bestAvgCost) {
                bestAvgCost = avgCost
                bestSeed = seed
            }
        }

        // Strict high-confidence gate: <= 0.95 average semitone error per step
        val hit = bestSeed ?: return null
        if (bestAvgCost > 0.95f) return null

        val score = (1f - (bestAvgCost / 2.5f)).coerceIn(0.55f, 1f)
        return MelodyMatchCandidate(
            title = hit.title,
            artist = hit.artist,
            searchQuery = hit.query,
            source = "On-Device Tune Match",
            score = score
        )
    }

    /**
     * Computes subsequence DTW average absolute semitone distance between [query] and [ref].
     */
    internal fun subsequenceDtwAvgError(query: IntArray, ref: IntArray): Float {
        if (query.isEmpty() || ref.isEmpty()) return Float.MAX_VALUE
        val n = query.size
        val m = ref.size
        val inf = 1e6f
        val dp = Array(n + 1) { FloatArray(m + 1) { inf } }
        dp[0][0] = 0f
        // Allow aligning query anywhere starting near beginning of reference
        for (j in 0..min(3, m)) {
            dp[0][j] = j * 0.25f
        }
        for (i in 1..n) {
            for (j in 1..m) {
                val cost = abs(query[i - 1] - ref[j - 1]).toFloat()
                val prev = minOf(dp[i - 1][j - 1], dp[i - 1][j] + 0.65f, dp[i][j - 1] + 0.65f)
                dp[i][j] = cost + prev
            }
        }
        var best = inf
        val minEnd = min(m, maxOf(4, (n * 0.7f).toInt()))
        for (j in minEnd..m) {
            if (dp[n][j] < best) best = dp[n][j]
        }
        return best / n.coerceAtLeast(1)
    }

    /**
     * Queries Musipedia's public Parsons Code contour search (`*UUDR...`) to find globally
     * indexed melodies matching the user's hummed pitch contour.
     */
    fun queryMusipediaByParsons(parsonsCode: String): MelodyMatchCandidate? {
        val clean = parsonsCode.trim()
        if (clean.length < 7 || !clean.startsWith("*")) return null
        return runCatching {
            val encoded = URLEncoder.encode(clean.take(24), "UTF-8")
            val url = "https://www.musipedia.org/result.html?sourceid=melody-url" +
                "&tx_mpsearch_pi1%5Bsubmit_button%5D=Search&tx_mpsearch_pi1%5Bpc%5D=$encoded"
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5_000
                readTimeout = 6_000
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
            }
            val html = try {
                if (conn.responseCode in 200..299) {
                    conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                } else {
                    ""
                }
            } finally {
                conn.disconnect()
            }
            if (html.isBlank()) return@runCatching null

            val doc = Jsoup.parse(html)
            val rows = doc.select("div.searchresult, tr.searchresult, a[href*=musipedia.org/js_piano], h3 a, .resulttitle")
            for (el in rows) {
                val text = el.text().trim()
                if (text.length in 3..80 &&
                    !text.contains("Musipedia", ignoreCase = true) &&
                    !text.contains("Search", ignoreCase = true) &&
                    !text.contains("Edit", ignoreCase = true)
                ) {
                    val parts = text.split(" - ", " by ", limit = 2)
                    val title = parts[0].trim()
                    val artist = parts.getOrNull(1)?.trim().orEmpty()
                    if (title.length >= 3) {
                        return@runCatching MelodyMatchCandidate(
                            title = title,
                            artist = artist,
                            searchQuery = listOf(title, artist).filter { it.isNotBlank() }.joinToString(" "),
                            source = "Melody Contour Search",
                            score = 0.72f
                        )
                    }
                }
            }
            null
        }.getOrNull()
    }

    /**
     * Encodes 16 kHz mono 16-bit PCM into a standard RIFF/WAVE byte array.
     */
    fun encodePcm16kToWavBytes(pcm16k: ShortArray, sampleRate: Int = SAMPLE_RATE_HZ): ByteArray {
        val dataBytes = pcm16k.size * 2
        val totalChunkSize = 36 + dataBytes
        val byteRate = sampleRate * 2
        val out = ByteArrayOutputStream(44 + dataBytes)

        fun writeStr(s: String) = out.write(s.toByteArray(Charsets.US_ASCII))
        fun writeIntLE(v: Int) {
            out.write(v and 0xFF)
            out.write((v shr 8) and 0xFF)
            out.write((v shr 16) and 0xFF)
            out.write((v shr 24) and 0xFF)
        }
        fun writeShortLE(v: Int) {
            out.write(v and 0xFF)
            out.write((v shr 8) and 0xFF)
        }

        writeStr("RIFF")
        writeIntLE(totalChunkSize)
        writeStr("WAVE")
        writeStr("fmt ")
        writeIntLE(16)         // PCM chunk size
        writeShortLE(1)        // AudioFormat = PCM
        writeShortLE(1)        // Mono
        writeIntLE(sampleRate)
        writeIntLE(byteRate)
        writeShortLE(2)        // BlockAlign
        writeShortLE(16)       // BitsPerSample
        writeStr("data")
        writeIntLE(dataBytes)
        for (s in pcm16k) {
            writeShortLE(s.toInt())
        }
        return out.toByteArray()
    }

    /**
     * Uses Gemini 2.0 Flash's native multimodal audio understanding (when the user has configured
     * a Gemini API key in Ask AI) to identify hummed, whistled, or sung melodies — including
     * Bangla Gojols, Islamic Nasheeds, Bangla/Hindi/English songs!
     */
    fun identifyHumWithGemini(
        pcm16k: ShortArray,
        geminiApiKey: String,
        contour: MelodyContour
    ): MelodyMatchCandidate? {
        val key = geminiApiKey.trim()
        if (key.isBlank() || pcm16k.size < SAMPLE_RATE_HZ * 2) return null

        return runCatching {
            val wavBytes = encodePcm16kToWavBytes(pcm16k)
            val b64Audio = Base64.encodeToString(wavBytes, Base64.NO_WRAP)
            val contourHint = if (contour.noteNames.size >= 4) {
                "Detected rough pitch notes: ${contour.noteNames.take(18).joinToString(" ")} (Parsons: ${contour.parsonsCode.take(20)})."
            } else ""

            val prompt = "Listen carefully to this hummed, whistled, or sung melody audio. " +
                "It may be a Bangla Gojol, Islamic Nasheed, Bangla song, Hindi song, or international song. $contourHint " +
                "If you recognize the song or gojol with reasonable confidence, respond ONLY with compact JSON: " +
                "{\"found\":true,\"title\":\"exact song or gojol title\",\"artist\":\"singer or channel if known\"}. " +
                "If it is unrecognizable silence/noise, respond ONLY with {\"found\":false}."

            val reqBody = JSONObject().apply {
                put(
                    "contents",
                    JSONArray().put(
                        JSONObject().apply {
                            put(
                                "parts",
                                JSONArray()
                                    .put(JSONObject().put("text", prompt))
                                    .put(
                                        JSONObject().put(
                                            "inline_data",
                                            JSONObject()
                                                .put("mime_type", "audio/wav")
                                                .put("data", b64Audio)
                                        )
                                    )
                            )
                        }
                    )
                )
                put(
                    "generationConfig",
                    JSONObject()
                        .put("temperature", 0.2)
                        .put("maxOutputTokens", 120)
                )
            }.toString()

            val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent?key=${URLEncoder.encode(key, "UTF-8")}"
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 9_000
                readTimeout = 14_000
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }

            val resp = try {
                conn.outputStream.use { it.write(reqBody.toByteArray(Charsets.UTF_8)) }
                if (conn.responseCode in 200..299) {
                    conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                } else {
                    ""
                }
            } finally {
                conn.disconnect()
            }
            if (resp.isBlank()) return@runCatching null

            val root = JSONObject(resp)
            val text = root.optJSONArray("candidates")
                ?.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts")
                ?.optJSONObject(0)
                ?.optString("text")
                .orEmpty()
                .trim()

            val jsonStart = text.indexOf('{')
            val jsonEnd = text.lastIndexOf('}')
            if (jsonStart < 0 || jsonEnd <= jsonStart) return@runCatching null

            val parsed = JSONObject(text.substring(jsonStart, jsonEnd + 1))
            if (!parsed.optBoolean("found", false)) return@runCatching null
            val title = parsed.optString("title").trim()
            val artist = parsed.optString("artist").trim()
            if (title.length < 2) return@runCatching null

            MelodyMatchCandidate(
                title = title,
                artist = artist,
                searchQuery = listOf(title, artist).filter { it.isNotBlank() }.joinToString(" "),
                source = "AI Hum & Tune Match",
                score = 0.88f
            )
        }.getOrNull()
    }
}
