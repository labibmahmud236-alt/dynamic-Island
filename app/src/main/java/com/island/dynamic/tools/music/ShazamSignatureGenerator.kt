package com.island.dynamic.tools.music

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import java.util.zip.CRC32
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sin

/**
 * Pure-Kotlin 16 kHz mono PCM acoustic landmark fingerprinter compatible with Shazam's
 * discovery v5 signature format (`data:audio/vnd.shazam.sig;base64,...`).
 *
 * Uses a 2048-point Hanning-windowed real FFT stepped every 128 samples, 4 frequency sub-bands
 * (250–520 Hz, 520–1450 Hz, 1450–3500 Hz, 3500–5500 Hz), time/frequency peak spreading, quadratic
 * bin interpolation, and CRC-32 verified binary TLV serialization. Zero native deps or API keys.
 */
object ShazamSignatureGenerator {

    const val SAMPLE_RATE_HZ = 16_000
    const val DATA_URI_PREFIX = "data:audio/vnd.shazam.sig;base64,"

    private const val FFT_SIZE = 2048
    private const val HALF_FFT_BINS = 1025
    private const val STEP_SAMPLES = 128
    private const val RING_FFT_SIZE = 256
    private const val MAGIC_1 = 0xCAFE2580.toInt()
    private const val MAGIC_2 = 0x94119C00.toInt()
    private const val TLV_ROOT_TAG = 0x40000000
    private const val BAND_BASE_TAG = 0x60030040
    private const val SAMPLE_RATE_ID_16K = 3
    private const val FIXED_HEADER_VALUE = (15 shl 19) + 0x40000

    private val FREQ_NEIGHBOR_OFFSETS = intArrayOf(-10, -7, -4, -3, 1, 2, 5, 8)
    private val TIME_NEIGHBOR_OFFSETS = intArrayOf(
        -53, -45,
        165, 172, 179, 186, 193, 200,
        214, 221, 228, 235, 242, 249
    )

    // Matches numpy.hanning(2050)[1:-1] (2048 points with leading/trailing zeros stripped)
    private val HANNING_WINDOW: DoubleArray = DoubleArray(FFT_SIZE) { i ->
        0.5 * (1.0 - cos(2.0 * PI * (i + 1) / (FFT_SIZE + 1)))
    }

    // Precomputed bit-reversal table and twiddle factors for fast 2048-point radix-2 FFT
    private val BIT_REV: IntArray = IntArray(FFT_SIZE).also { rev ->
        val bits = 11 // 2^11 = 2048
        for (i in 0 until FFT_SIZE) {
            var x = i
            var r = 0
            for (b in 0 until bits) {
                r = (r shl 1) or (x and 1)
                x = x ushr 1
            }
            rev[i] = r
        }
    }

    private val COS_TABLE: DoubleArray = DoubleArray(FFT_SIZE / 2) { k ->
        cos(-2.0 * PI * k / FFT_SIZE)
    }
    private val SIN_TABLE: DoubleArray = DoubleArray(FFT_SIZE / 2) { k ->
        sin(-2.0 * PI * k / FFT_SIZE)
    }

    data class FrequencyPeak(
        val fftPassNumber: Int,
        val peakMagnitude: Int,
        val correctedPeakFrequencyBin: Int
    )

    data class AcousticSignature(
        val sampleRateHz: Int = SAMPLE_RATE_HZ,
        val numberSamples: Int,
        val peaksByBand: Map<Int, List<FrequencyPeak>>
    ) {
        val sampleDurationMs: Int
            get() = ((numberSamples.toLong() * 1000L) / sampleRateHz.coerceAtLeast(1)).toInt()

        val totalPeaks: Int
            get() = peaksByBand.values.sumOf { it.size }

        fun encodeToBinary(): ByteArray = encodeSignatureBinary(this)

        fun encodeToDataUri(): String {
            val binary = encodeToBinary()
            return DATA_URI_PREFIX + Base64.getEncoder().encodeToString(binary)
        }
    }

    /**
     * Removes hardware DC offset and adaptively normalizes quiet ambient recordings (e.g., music
     * played from a TV, speaker, or another phone across the room) into Shazam's optimal FFT
     * dynamic range so peaks clear the `1/64` energy threshold across all 4 frequency bands.
     *
     * Returns the normalized copy and the detected pre-gain peak amplitude (`0..32767`).
     */
    fun normalizePcm16k(
        samples: ShortArray,
        offset: Int = 0,
        length: Int = samples.size - offset
    ): Pair<ShortArray, Int> {
        val safeOffset = offset.coerceIn(0, samples.size)
        val safeLen = length.coerceIn(0, samples.size - safeOffset)
        if (safeLen == 0) return ShortArray(0) to 0

        // 1. Compute mean (DC offset)
        var sum = 0.0
        for (i in safeOffset until safeOffset + safeLen) {
            sum += samples[i].toDouble()
        }
        val mean = sum / safeLen

        // 2. Measure peak and RMS after DC removal (using RMS-informed ceiling so isolated clicks
        //    do not suppress gain on quiet music!)
        var peakAbs = 0.0
        var sumSq = 0.0
        for (i in safeOffset until safeOffset + safeLen) {
            val centered = samples[i].toDouble() - mean
            val absVal = kotlin.math.abs(centered)
            if (absVal > peakAbs) peakAbs = absVal
            sumSq += centered * centered
        }
        val rms = kotlin.math.sqrt(sumSq / safeLen)
        val rawPeakInt = peakAbs.toInt().coerceIn(0, 32767)

        // Do not amplify pure digital silence / floor hiss
        if (peakAbs < 45.0 || rms < 8.0) {
            val out = ShortArray(safeLen) { i ->
                (samples[safeOffset + i].toDouble() - mean).toInt().coerceIn(-32767, 32767).toShort()
            }
            return out to rawPeakInt
        }

        // Target comfortable RMS (~4800) while capping hard peak near ~26000 and max gain at 14x
        val rmsGain = 4800.0 / rms
        val peakSafeGain = 26000.0 / peakAbs
        val gain = minOf(max(1.0, minOf(rmsGain, peakSafeGain * 1.35)), 14.0)

        val normalized = ShortArray(safeLen) { i ->
            val v = (samples[safeOffset + i].toDouble() - mean) * gain
            v.toInt().coerceIn(-32767, 32767).toShort()
        }
        return normalized to rawPeakInt
    }

    /**
     * Generates a Shazam acoustic signature from 16 kHz mono 16-bit signed PCM samples.
     */
    fun generateFromPcm16k(
        samples: ShortArray,
        offset: Int = 0,
        length: Int = samples.size - offset,
        applyNormalization: Boolean = false
    ): AcousticSignature {
        val workingSamples = if (applyNormalization) {
            normalizePcm16k(samples, offset, length).first
        } else {
            samples
        }
        val safeOffset = if (applyNormalization) 0 else offset.coerceIn(0, workingSamples.size)
        val safeLen = if (applyNormalization) workingSamples.size else length.coerceIn(0, workingSamples.size - safeOffset)
        val alignedLen = (safeLen / STEP_SAMPLES) * STEP_SAMPLES

        val sampleRing = ShortArray(FFT_SIZE)
        var samplePos = 0

        val fftOutputs = Array(RING_FFT_SIZE) { DoubleArray(HALF_FFT_BINS) }
        var fftPos = 0

        val spreadOutputs = Array(RING_FFT_SIZE) { DoubleArray(HALF_FFT_BINS) }
        var spreadPos = 0
        var spreadWritten = 0

        val fftReal = DoubleArray(FFT_SIZE)
        val fftImag = DoubleArray(FFT_SIZE)

        val peaksByBand = linkedMapOf(
            0 to mutableListOf<FrequencyPeak>(),
            1 to mutableListOf<FrequencyPeak>(),
            2 to mutableListOf<FrequencyPeak>(),
            3 to mutableListOf<FrequencyPeak>()
        )

        var idx = safeOffset
        val end = safeOffset + alignedLen
        while (idx < end) {
            // 1. Write 128 new samples into the 2048-sample ring buffer
            for (k in 0 until STEP_SAMPLES) {
                sampleRing[samplePos] = workingSamples[idx + k]
                samplePos = (samplePos + 1) and (FFT_SIZE - 1)
            }
            idx += STEP_SAMPLES

            // 2. Apply Hanning window into bit-reversed FFT arrays
            for (i in 0 until FFT_SIZE) {
                val srcIdx = (samplePos + i) and (FFT_SIZE - 1)
                val revIdx = BIT_REV[i]
                fftReal[revIdx] = sampleRing[srcIdx].toDouble() * HANNING_WINDOW[i]
                fftImag[revIdx] = 0.0
            }

            // 3. In-place radix-2 Cooley-Tukey FFT
            computeRadix2Fft(fftReal, fftImag)

            // 4. Power spectrum for bins 0..1024
            val curFft = fftOutputs[fftPos]
            val scale = 1.0 / (1 shl 17).toDouble()
            for (b in 0 until HALF_FFT_BINS) {
                val re = fftReal[b]
                val im = fftImag[b]
                val mag = (re * re + im * im) * scale
                curFft[b] = if (mag < 1e-10) 1e-10 else mag
            }
            fftPos = (fftPos + 1) and (RING_FFT_SIZE - 1)

            // 5. Frequency-domain + time-domain peak spreading
            val spreadCur = spreadOutputs[spreadPos]
            System.arraycopy(curFft, 0, spreadCur, 0, HALF_FFT_BINS)
            val prev1 = spreadOutputs[(spreadPos - 1) and (RING_FFT_SIZE - 1)]
            val prev3 = spreadOutputs[(spreadPos - 3) and (RING_FFT_SIZE - 1)]
            val prev6 = spreadOutputs[(spreadPos - 6) and (RING_FFT_SIZE - 1)]

            for (pos in 0 until HALF_FFT_BINS) {
                var v = spreadCur[pos]
                if (pos < HALF_FFT_BINS - 2) {
                    val v1 = spreadCur[pos + 1]
                    val v2 = spreadCur[pos + 2]
                    if (v1 > v) v = v1
                    if (v2 > v) v = v2
                    spreadCur[pos] = v
                }
                if (v > prev1[pos]) prev1[pos] = v
                if (v > prev3[pos]) prev3[pos] = v
                if (v > prev6[pos]) prev6[pos] = v
            }

            spreadPos = (spreadPos + 1) and (RING_FFT_SIZE - 1)
            spreadWritten++

            // 6. Peak recognition once 46 FFT frames have accumulated
            if (spreadWritten >= 46) {
                val fftMinus46 = fftOutputs[(fftPos - 46) and (RING_FFT_SIZE - 1)]
                val spreadMinus49 = spreadOutputs[(spreadPos - 49) and (RING_FFT_SIZE - 1)]
                val fftNumber = spreadWritten - 46

                for (bin in 10 until 1015) {
                    val val46 = fftMinus46[bin]
                    if (val46 >= (1.0 / 64.0) && val46 >= spreadMinus49[bin - 1]) {
                        var maxFreqNeighbor = 0.0
                        for (off in FREQ_NEIGHBOR_OFFSETS) {
                            val cand = spreadMinus49[bin + off]
                            if (cand > maxFreqNeighbor) maxFreqNeighbor = cand
                        }
                        if (val46 > maxFreqNeighbor) {
                            var maxTimeNeighbor = maxFreqNeighbor
                            for (tOff in TIME_NEIGHBOR_OFFSETS) {
                                val frame = spreadOutputs[(spreadPos + tOff) and (RING_FFT_SIZE - 1)]
                                val cand = frame[bin - 1]
                                if (cand > maxTimeNeighbor) maxTimeNeighbor = cand
                            }
                            if (val46 > maxTimeNeighbor) {
                                val peakMag = ln(max(1.0 / 64.0, val46)) * 1477.3 + 6144.0
                                val peakMagBefore = ln(max(1.0 / 64.0, fftMinus46[bin - 1])) * 1477.3 + 6144.0
                                val peakMagAfter = ln(max(1.0 / 64.0, fftMinus46[bin + 1])) * 1477.3 + 6144.0

                                val variation1 = peakMag * 2.0 - peakMagBefore - peakMagAfter
                                if (variation1 <= 0.0) continue
                                val variation2 = (peakMagAfter - peakMagBefore) * 32.0 / variation1
                                val correctedBin = bin * 64.0 + variation2
                                val freqHz = correctedBin * (SAMPLE_RATE_HZ.toDouble() / 2.0 / 1024.0 / 64.0)

                                val band = when {
                                    freqHz < 250.0 -> continue
                                    freqHz < 520.0 -> 0
                                    freqHz < 1450.0 -> 1
                                    freqHz < 3500.0 -> 2
                                    freqHz <= 5500.0 -> 3
                                    else -> continue
                                }

                                peaksByBand[band]?.add(
                                    FrequencyPeak(
                                        fftPassNumber = fftNumber,
                                        peakMagnitude = peakMag.toInt().coerceIn(0, 65535),
                                        correctedPeakFrequencyBin = correctedBin.toInt().coerceIn(0, 65535)
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }

        val nonEmptyBands = peaksByBand.filterValues { it.isNotEmpty() }
        return AcousticSignature(
            sampleRateHz = SAMPLE_RATE_HZ,
            numberSamples = alignedLen,
            peaksByBand = nonEmptyBands
        )
    }

    private fun computeRadix2Fft(real: DoubleArray, imag: DoubleArray) {
        var size = 2
        while (size <= FFT_SIZE) {
            val halfSize = size ushr 1
            val tableStep = FFT_SIZE / size
            var i = 0
            while (i < FFT_SIZE) {
                var k = 0
                for (j in i until i + halfSize) {
                    val c = COS_TABLE[k]
                    val s = SIN_TABLE[k]
                    val j2 = j + halfSize
                    val tRe = real[j2] * c - imag[j2] * s
                    val tIm = real[j2] * s + imag[j2] * c
                    real[j2] = real[j] - tRe
                    imag[j2] = imag[j] - tIm
                    real[j] += tRe
                    imag[j] += tIm
                    k += tableStep
                }
                i += size
            }
            size = size shl 1
        }
    }

    internal fun encodeSignatureBinary(sig: AcousticSignature): ByteArray {
        val contents = ByteArrayOutputStream()
        for ((bandId, peaks) in sig.peaksByBand.toSortedMap()) {
            if (peaks.isEmpty()) continue
            val sortedPeaks = peaks.sortedBy { it.fftPassNumber }
            val peaksOut = ByteArrayOutputStream()
            var lastPass = 0
            for (peak in sortedPeaks) {
                if (peak.fftPassNumber < lastPass) continue
                if (peak.fftPassNumber - lastPass >= 255) {
                    peaksOut.write(0xFF)
                    writeIntLE(peaksOut, peak.fftPassNumber)
                    lastPass = peak.fftPassNumber
                }
                peaksOut.write((peak.fftPassNumber - lastPass) and 0xFF)
                writeShortLE(peaksOut, peak.peakMagnitude)
                writeShortLE(peaksOut, peak.correctedPeakFrequencyBin)
                lastPass = peak.fftPassNumber
            }
            val peakBytes = peaksOut.toByteArray()
            writeIntLE(contents, BAND_BASE_TAG + bandId)
            writeIntLE(contents, peakBytes.size)
            contents.write(peakBytes)
            val pad = (4 - (peakBytes.size % 4)) % 4
            for (p in 0 until pad) contents.write(0)
        }

        val contentBytes = contents.toByteArray()
        val sizeMinusHeader = contentBytes.size + 8
        val totalLen = 48 + sizeMinusHeader

        val buf = ByteBuffer.allocate(totalLen).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(MAGIC_1)
        buf.putInt(0) // CRC32 placeholder at offset 4
        buf.putInt(sizeMinusHeader)
        buf.putInt(MAGIC_2)
        buf.putInt(0) // void1[0]
        buf.putInt(0) // void1[1]
        buf.putInt(0) // void1[2]
        buf.putInt(SAMPLE_RATE_ID_16K shl 27)
        buf.putInt(0) // void2[0]
        buf.putInt(0) // void2[1]
        buf.putInt((sig.numberSamples + (sig.sampleRateHz * 0.24)).toInt())
        buf.putInt(FIXED_HEADER_VALUE)
        buf.putInt(TLV_ROOT_TAG)
        buf.putInt(sizeMinusHeader)
        buf.put(contentBytes)

        val raw = buf.array()
        val crc = CRC32().apply { update(raw, 8, raw.size - 8) }.value.toInt()
        buf.putInt(4, crc)
        return raw
    }

    /**
     * Validates and decodes a binary Shazam signature header (used by unit tests & diagnostics).
     */
    internal fun verifyBinarySignature(data: ByteArray): Boolean {
        if (data.size < 56) return false
        val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val magic1 = buf.getInt(0)
        val storedCrc = buf.getInt(4)
        val sizeMinusHeader = buf.getInt(8)
        val magic2 = buf.getInt(12)
        val rootTag = buf.getInt(48)
        val rootLen = buf.getInt(52)
        val computedCrc = CRC32().apply { update(data, 8, data.size - 8) }.value.toInt()
        return magic1 == MAGIC_1 &&
            magic2 == MAGIC_2 &&
            sizeMinusHeader == data.size - 48 &&
            storedCrc == computedCrc &&
            rootTag == TLV_ROOT_TAG &&
            rootLen == sizeMinusHeader
    }

    private fun writeIntLE(out: ByteArrayOutputStream, value: Int) {
        out.write(value and 0xFF)
        out.write((value ushr 8) and 0xFF)
        out.write((value ushr 16) and 0xFF)
        out.write((value ushr 24) and 0xFF)
    }

    private fun writeShortLE(out: ByteArrayOutputStream, value: Int) {
        out.write(value and 0xFF)
        out.write((value ushr 8) and 0xFF)
    }
}
