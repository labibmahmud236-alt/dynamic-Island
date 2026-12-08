package com.island.dynamic.tools.converter

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import de.sciss.jump3r.Main as Jump3rMain
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * On-device audio & video converter powered by:
 * - AndroidX Media3 Transformer (MP4/WEBM transcode, compress, trim, audio extraction)
 * - MediaExtractor + MediaCodec PCM pipeline + pure-Java jump3r (MP3), WAV, M4A/AAC, FLAC, OGG
 * - MediaMetadataRetriever + LZW GIF89a (Video -> Animated GIF)
 *
 * Note on retired ffmpeg-kit: com.arthenica:ffmpeg-kit Maven artifacts were retired in 2025,
 * so muxing proprietary Matroska (.mkv) containers is reported honestly as unsupported output.
 */
object MediaConverter {

    private val mainHandler = Handler(Looper.getMainLooper())

    suspend fun convertVideo(
        context: Context,
        inputFile: File,
        targetFormat: ConversionFormat,
        outputFile: File,
        audioBitrateKbps: Int = 192,
        targetHeightPx: Int? = null, // null = preserve resolution; e.g. 720 or 480 for compression
        trimStartMs: Long = 0L,
        trimEndMs: Long = 0L
    ) {
        when (targetFormat) {
            ConversionFormat.GIF -> {
                convertVideoToGif(inputFile, outputFile, trimStartMs, trimEndMs)
            }
            ConversionFormat.MP3, ConversionFormat.WAV, ConversionFormat.FLAC, ConversionFormat.OGG -> {
                // Extract raw audio to WAV first, then convert to exact requested audio codec
                val tempWav = File(context.cacheDir, "tmp_vid_${System.nanoTime()}.wav")
                try {
                    decodeAudioTrackToWav(inputFile, tempWav)
                    if (targetFormat == ConversionFormat.WAV) {
                        tempWav.copyTo(outputFile, overwrite = true)
                    } else {
                        convertAudio(tempWav, targetFormat, outputFile, audioBitrateKbps)
                    }
                } finally {
                    tempWav.delete()
                }
            }
            ConversionFormat.MP4, ConversionFormat.WEBM, ConversionFormat.M4A, ConversionFormat.AAC -> {
                runMedia3Transformer(
                    context = context,
                    inputUri = Uri.fromFile(inputFile),
                    outputFile = outputFile,
                    targetFormat = targetFormat,
                    targetHeightPx = targetHeightPx,
                    trimStartMs = trimStartMs,
                    trimEndMs = trimEndMs
                )
            }
            ConversionFormat.MKV -> {
                throw UnsupportedOperationException(
                    "MKV output muxing requires FFmpeg (retired on Maven). Choose MP4, WEBM, GIF, or audio formats."
                )
            }
            else -> throw IllegalArgumentException("Unsupported video output format: ${targetFormat.label}")
        }
    }

    suspend fun convertAudio(
        inputFile: File,
        targetFormat: ConversionFormat,
        outputFile: File,
        bitrateKbps: Int = 192
    ) {
        val tempWav = if (inputFile.extension.equals("wav", ignoreCase = true)) {
            inputFile
        } else {
            File(inputFile.parentFile, "tmp_pcm_${System.nanoTime()}.wav").also {
                decodeAudioTrackToWav(inputFile, it)
            }
        }
        try {
            when (targetFormat) {
                ConversionFormat.WAV -> {
                    if (tempWav != outputFile) tempWav.copyTo(outputFile, overwrite = true)
                }
                ConversionFormat.MP3 -> {
                    val rc = Jump3rMain().run(
                        arrayOf("-S", "-b", bitrateKbps.coerceIn(64, 320).toString(), tempWav.absolutePath, outputFile.absolutePath)
                    )
                    if (rc != 0 || !outputFile.exists() || outputFile.length() == 0L) {
                        throw IllegalStateException("MP3 encoding failed (code $rc)")
                    }
                }
                ConversionFormat.M4A, ConversionFormat.AAC -> {
                    encodeWavWithMediaCodec(
                        wavFile = tempWav,
                        outFile = outputFile,
                        mimeType = MediaFormat.MIMETYPE_AUDIO_AAC,
                        muxerFormat = MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4,
                        bitrateBps = bitrateKbps * 1000
                    )
                }
                ConversionFormat.FLAC -> {
                    encodeWavWithMediaCodec(
                        wavFile = tempWav,
                        outFile = outputFile,
                        mimeType = MediaFormat.MIMETYPE_AUDIO_FLAC,
                        muxerFormat = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG
                        } else {
                            MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
                        },
                        bitrateBps = 0
                    )
                }
                ConversionFormat.OGG -> {
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                        throw UnsupportedOperationException("OGG Opus muxing requires Android 10+ (API 29)")
                    }
                    encodeWavWithMediaCodec(
                        wavFile = tempWav,
                        outFile = outputFile,
                        mimeType = MediaFormat.MIMETYPE_AUDIO_OPUS,
                        muxerFormat = MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG,
                        bitrateBps = bitrateKbps * 1000
                    )
                }
                else -> throw IllegalArgumentException("Unsupported audio target: ${targetFormat.label}")
            }
        } finally {
            if (tempWav != inputFile) tempWav.delete()
        }
    }

    private suspend fun runMedia3Transformer(
        context: Context,
        inputUri: Uri,
        outputFile: File,
        targetFormat: ConversionFormat,
        targetHeightPx: Int?,
        trimStartMs: Long,
        trimEndMs: Long
    ) {
        val itemBuilder = MediaItem.Builder().setUri(inputUri)
        if (trimEndMs > trimStartMs) {
            itemBuilder.setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(trimStartMs.coerceAtLeast(0L))
                    .setEndPositionMs(trimEndMs)
                    .build()
            )
        }
        val audioOnly = targetFormat == ConversionFormat.M4A || targetFormat == ConversionFormat.AAC
        val editedBuilder = EditedMediaItem.Builder(itemBuilder.build())
        if (audioOnly) {
            editedBuilder.setRemoveVideo(true)
        } else if (targetHeightPx != null && targetHeightPx >= 240) {
            val effectsList = listOf<Effect>(Presentation.createForHeight(targetHeightPx))
            editedBuilder.setEffects(Effects(emptyList(), effectsList))
        }

        val transformerBuilder = Transformer.Builder(context.applicationContext)
        when (targetFormat) {
            ConversionFormat.WEBM -> {
                transformerBuilder.setVideoMimeType(MimeTypes.VIDEO_VP9)
                transformerBuilder.setAudioMimeType(MimeTypes.AUDIO_OPUS)
            }
            ConversionFormat.MP4 -> {
                transformerBuilder.setVideoMimeType(MimeTypes.VIDEO_H264)
                transformerBuilder.setAudioMimeType(MimeTypes.AUDIO_AAC)
            }
            ConversionFormat.M4A, ConversionFormat.AAC -> {
                transformerBuilder.setAudioMimeType(MimeTypes.AUDIO_AAC)
            }
            else -> Unit
        }

        suspendCancellableCoroutine { cont ->
            mainHandler.post {
                val transformer = transformerBuilder
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            if (cont.isActive) cont.resume(Unit)
                        }

                        override fun onError(
                            composition: Composition,
                            exportResult: ExportResult,
                            exportException: ExportException
                        ) {
                            if (cont.isActive) cont.resumeWithException(exportException)
                        }
                    })
                    .build()
                cont.invokeOnCancellation {
                    mainHandler.post { runCatching { transformer.cancel() } }
                }
                transformer.start(editedBuilder.build(), outputFile.absolutePath)
            }
        }
    }

    private fun convertVideoToGif(
        inputFile: File,
        outputFile: File,
        trimStartMs: Long,
        trimEndMs: Long
    ) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(inputFile.absolutePath)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 3000L
            val start = trimStartMs.coerceIn(0L, (durationMs - 200L).coerceAtLeast(0L))
            val end = if (trimEndMs > start) trimEndMs.coerceAtMost(durationMs) else minOf(durationMs, start + 6000L)
            val spanMs = (end - start).coerceAtLeast(300L)
            val frameCount = (spanMs / 120L).toInt().coerceIn(4, 48)
            val stepMs = spanMs / frameCount

            val frames = mutableListOf<IntArray>()
            var targetW = 0
            var targetH = 0

            for (i in 0 until frameCount) {
                val tUs = (start + i * stepMs) * 1000L
                val raw = retriever.getFrameAtTime(tUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: continue
                try {
                    if (targetW == 0) {
                        val maxSide = 360f
                        val scale = minOf(1f, maxSide / raw.width.coerceAtLeast(1), maxSide / raw.height.coerceAtLeast(1))
                        targetW = (raw.width * scale).toInt().coerceAtLeast(32)
                        targetH = (raw.height * scale).toInt().coerceAtLeast(32)
                    }
                    val scaled = Bitmap.createScaledBitmap(raw, targetW, targetH, true)
                    try {
                        val pixels = IntArray(targetW * targetH)
                        scaled.getPixels(pixels, 0, targetW, 0, 0, targetW, targetH)
                        frames.add(pixels)
                    } finally {
                        if (scaled !== raw) scaled.recycle()
                    }
                } finally {
                    raw.recycle()
                }
            }
            if (frames.isEmpty()) throw IllegalStateException("No video frames could be decoded")
            FileOutputStream(outputFile).use { out ->
                BmpAndGifCodecs.writeGif(targetW, targetH, frames, delayMs = stepMs.toInt().coerceIn(60, 400), out = out)
            }
        } finally {
            runCatching { retriever.release() }
        }
    }

    /**
     * Decodes any Android-supported audio stream (MP3/M4A/AAC/OGG/FLAC/MP4) into 16-bit PCM WAV.
     */
    fun decodeAudioTrackToWav(inputFile: File, wavOutFile: File) {
        val extractor = MediaExtractor()
        extractor.setDataSource(inputFile.absolutePath)
        var audioTrack = -1
        var format: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val f = extractor.getTrackFormat(i)
            val mime = f.getString(MediaFormat.KEY_MIME).orEmpty()
            if (mime.startsWith("audio/")) {
                audioTrack = i
                format = f
                break
            }
        }
        if (audioTrack < 0 || format == null) {
            extractor.release()
            throw IllegalArgumentException("No audio track found in ${inputFile.name}")
        }
        extractor.selectTrack(audioTrack)
        val mime = format.getString(MediaFormat.KEY_MIME)!!
        var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)

        val pcmTemp = File(wavOutFile.parentFile, "raw_${System.nanoTime()}.pcm")
        val decoder = MediaCodec.createDecoderByType(mime)
        try {
            decoder.configure(format, null, null, 0)
            decoder.start()

            FileOutputStream(pcmTemp).use { pcmOut ->
                val info = MediaCodec.BufferInfo()
                var sawInputEos = false
                var sawOutputEos = false
                while (!sawOutputEos) {
                    if (!sawInputEos) {
                        val inIdx = decoder.dequeueInputBuffer(10_000L)
                        if (inIdx >= 0) {
                            val buf = decoder.getInputBuffer(inIdx)!!
                            val sampleSize = extractor.readSampleData(buf, 0)
                            if (sampleSize < 0) {
                                decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                sawInputEos = true
                            } else {
                                decoder.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                    val outIdx = decoder.dequeueOutputBuffer(info, 10_000L)
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val outFmt = decoder.outputFormat
                            if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) channels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                        outIdx >= 0 -> {
                            val outBuf = decoder.getOutputBuffer(outIdx)!!
                            if (info.size > 0) {
                                outBuf.position(info.offset)
                                outBuf.limit(info.offset + info.size)
                                val chunk = ByteArray(info.size)
                                outBuf.get(chunk)
                                pcmOut.write(chunk)
                            }
                            decoder.releaseOutputBuffer(outIdx, false)
                            if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                sawOutputEos = true
                            }
                        }
                    }
                }
            }
            writeWavHeaderAndBody(pcmTemp, wavOutFile, sampleRate, channels)
        } finally {
            runCatching { decoder.stop() }
            runCatching { decoder.release() }
            runCatching { extractor.release() }
            pcmTemp.delete()
        }
    }

    fun writeWavHeaderAndBody(rawPcmFile: File, wavOut: File, sampleRate: Int, channels: Int) {
        val pcmBytesLen = rawPcmFile.length()
        val byteRate = sampleRate * channels * 2L
        val hdr = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        hdr.put("RIFF".toByteArray(Charsets.US_ASCII))
        hdr.putInt((36L + pcmBytesLen).toInt())
        hdr.put("WAVE".toByteArray(Charsets.US_ASCII))
        hdr.put("fmt ".toByteArray(Charsets.US_ASCII))
        hdr.putInt(16)
        hdr.putShort(1) // PCM
        hdr.putShort(channels.toShort())
        hdr.putInt(sampleRate)
        hdr.putInt(byteRate.toInt())
        hdr.putShort((channels * 2).toShort())
        hdr.putShort(16)
        hdr.put("data".toByteArray(Charsets.US_ASCII))
        hdr.putInt(pcmBytesLen.toInt())

        FileOutputStream(wavOut).use { out ->
            out.write(hdr.array())
            rawPcmFile.inputStream().use { it.copyTo(out) }
        }
    }

    private fun encodeWavWithMediaCodec(
        wavFile: File,
        outFile: File,
        mimeType: String,
        muxerFormat: Int,
        bitrateBps: Int
    ) {
        val wavBytesHeader = ByteArray(44)
        wavFile.inputStream().use { ins ->
            if (ins.read(wavBytesHeader) < 44) throw IllegalArgumentException("Invalid WAV file")
        }
        val bb = ByteBuffer.wrap(wavBytesHeader).order(ByteOrder.LITTLE_ENDIAN)
        val channels = bb.getShort(22).toInt().coerceIn(1, 2)
        val sampleRate = bb.getInt(24).coerceIn(8000, 96000)

        val fmt = MediaFormat.createAudioFormat(mimeType, sampleRate, channels).apply {
            if (bitrateBps > 0) setInteger(MediaFormat.KEY_BIT_RATE, bitrateBps)
            if (mimeType == MediaFormat.MIMETYPE_AUDIO_AAC) {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            }
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }
        val encoder = MediaCodec.createEncoderByType(mimeType)
        val muxer = MediaMuxer(outFile.absolutePath, muxerFormat)
        var muxerStarted = false
        var trackIndex = -1

        try {
            encoder.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()

            wavFile.inputStream().use { ins ->
                ins.skip(44L)
                val readBuf = ByteArray(4096)
                val info = MediaCodec.BufferInfo()
                var inputDone = false
                var outputDone = false
                var totalSamples = 0L

                while (!outputDone) {
                    if (!inputDone) {
                        val inIdx = encoder.dequeueInputBuffer(10_000L)
                        if (inIdx >= 0) {
                            val inBuf = encoder.getInputBuffer(inIdx)!!
                            inBuf.clear()
                            val n = ins.read(readBuf, 0, minOf(readBuf.size, inBuf.remaining()))
                            if (n <= 0) {
                                encoder.queueInputBuffer(inIdx, 0, 0, (totalSamples * 1_000_000L) / sampleRate, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                inBuf.put(readBuf, 0, n)
                                val ptsUs = (totalSamples * 1_000_000L) / sampleRate
                                totalSamples += n / (channels * 2)
                                encoder.queueInputBuffer(inIdx, 0, n, ptsUs, 0)
                            }
                        }
                    }

                    val outIdx = encoder.dequeueOutputBuffer(info, 10_000L)
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            trackIndex = muxer.addTrack(encoder.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                        outIdx >= 0 -> {
                            val outBuf = encoder.getOutputBuffer(outIdx)!!
                            if ((info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) info.size = 0
                            if (info.size > 0 && muxerStarted) {
                                outBuf.position(info.offset)
                                outBuf.limit(info.offset + info.size)
                                muxer.writeSampleData(trackIndex, outBuf, info)
                            }
                            encoder.releaseOutputBuffer(outIdx, false)
                            if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
                        }
                    }
                }
            }
        } finally {
            runCatching { encoder.stop() }
            runCatching { encoder.release() }
            if (muxerStarted) runCatching { muxer.stop() }
            runCatching { muxer.release() }
        }
    }
}
