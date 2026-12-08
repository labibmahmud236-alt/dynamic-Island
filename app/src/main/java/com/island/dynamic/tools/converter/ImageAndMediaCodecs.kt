package com.island.dynamic.tools.converter

import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.min

/**
 * Pure Kotlin image encoders needed where Android Bitmap.CompressFormat does not provide one:
 * - Uncompressed 24-bit Windows BMP
 * - Animated & static GIF89a with LZW raster encoding
 */
object BmpAndGifCodecs {

    fun writeBmp(width: Int, height: Int, argbPixels: IntArray, out: OutputStream) {
        val rowBytesRaw = width * 3
        val rowPad = (4 - (rowBytesRaw % 4)) % 4
        val rowStride = rowBytesRaw + rowPad
        val pixelDataSize = rowStride * height
        val fileSize = 54 + pixelDataSize

        val hdr = ByteBuffer.allocate(54).order(ByteOrder.LITTLE_ENDIAN)
        hdr.put('B'.code.toByte()).put('M'.code.toByte())
        hdr.putInt(fileSize)
        hdr.putShort(0).putShort(0)
        hdr.putInt(54) // Pixel data offset

        hdr.putInt(40) // BITMAPINFOHEADER
        hdr.putInt(width)
        hdr.putInt(height) // bottom-up
        hdr.putShort(1) // planes
        hdr.putShort(24) // bpp
        hdr.putInt(0) // BI_RGB
        hdr.putInt(pixelDataSize)
        hdr.putInt(2835).putInt(2835)
        hdr.putInt(0).putInt(0)
        out.write(hdr.array())

        val rowBuf = ByteArray(rowStride)
        for (y in height - 1 downTo 0) {
            var pos = 0
            val offset = y * width
            for (x in 0 until width) {
                val px = argbPixels[offset + x]
                rowBuf[pos++] = (px and 0xFF).toByte() // B
                rowBuf[pos++] = ((px ushr 8) and 0xFF).toByte() // G
                rowBuf[pos++] = ((px ushr 16) and 0xFF).toByte() // R
            }
            while (pos < rowStride) rowBuf[pos++] = 0
            out.write(rowBuf)
        }
    }

    /**
     * Encodes one or more ARGB frames into a valid GIF89a stream using a fixed uniform 6x6x6
     * (216-color) web-safe palette + grayscale ramp so encoding is fast, crisp, and deterministic.
     */
    fun writeGif(
        width: Int,
        height: Int,
        framesArgb: List<IntArray>,
        delayMs: Int = 100,
        loopCount: Int = 0,
        out: OutputStream
    ) {
        require(framesArgb.isNotEmpty()) { "At least one frame is required for GIF" }
        out.write("GIF89a".toByteArray(Charsets.US_ASCII))
        writeShortLe(out, width)
        writeShortLe(out, height)
        // Global color table flag (1) | color resolution (7) | sort (0) | table size 2^(7+1)=256 (7)
        out.write(0xF7)
        out.write(0) // background index
        out.write(0) // aspect ratio

        // Build 256-entry Global Color Table: 0..215 = 6x6x6 cube, 216..255 = grays
        val gct = ByteArray(256 * 3)
        var idx = 0
        for (r in 0..5) {
            for (g in 0..5) {
                for (b in 0..5) {
                    gct[idx++] = (r * 51).toByte()
                    gct[idx++] = (g * 51).toByte()
                    gct[idx++] = (b * 51).toByte()
                }
            }
        }
        for (k in 0 until 40) {
            val v = (k * 255 / 39).toByte()
            gct[idx++] = v
            gct[idx++] = v
            gct[idx++] = v
        }
        out.write(gct)

        if (framesArgb.size > 1) {
            // Netscape 2.0 looping application extension
            out.write(0x21)
            out.write(0xFF)
            out.write(11)
            out.write("NETSCAPE2.0".toByteArray(Charsets.US_ASCII))
            out.write(3)
            out.write(1)
            writeShortLe(out, loopCount)
            out.write(0)
        }

        val delayCs = (delayMs / 10).coerceIn(2, 6000)
        val paletteIndices = ByteArray(width * height)
        for (frame in framesArgb) {
            // Graphics Control Extension
            out.write(0x21)
            out.write(0xF9)
            out.write(4)
            out.write(0x04)
            writeShortLe(out, delayCs)
            out.write(0)
            out.write(0)

            // Image Descriptor
            out.write(0x2C)
            writeShortLe(out, 0)
            writeShortLe(out, 0)
            writeShortLe(out, width)
            writeShortLe(out, height)
            out.write(0) // No local color table

            // Quantize ARGB frame to 6x6x6 cube
            for (p in paletteIndices.indices) {
                val argb = frame[p]
                val r = ((argb ushr 16) and 0xFF)
                val g = ((argb ushr 8) and 0xFF)
                val b = (argb and 0xFF)
                val ri = (r * 5 + 127) / 255
                val gi = (g * 5 + 127) / 255
                val bi = (b * 5 + 127) / 255
                paletteIndices[p] = (ri * 36 + gi * 6 + bi).toByte()
            }

            lzwEncodeGifRaster(paletteIndices, out)
        }

        out.write(0x3B) // GIF Trailer
    }

    private fun lzwEncodeGifRaster(indices: ByteArray, out: OutputStream) {
        val minCodeSize = 8
        out.write(minCodeSize)
        val clearCode = 1 shl minCodeSize // 256
        val eofCode = clearCode + 1       // 257

        val blockBuf = ByteArray(256)
        var blockLen = 0
        var bitBuf = 0
        var bitCount = 0

        fun flushSubBlock() {
            if (blockLen > 0) {
                out.write(blockLen)
                out.write(blockBuf, 0, blockLen)
                blockLen = 0
            }
        }

        fun emitCode(code: Int, bits: Int) {
            bitBuf = bitBuf or (code shl bitCount)
            bitCount += bits
            while (bitCount >= 8) {
                blockBuf[blockLen++] = (bitBuf and 0xFF).toByte()
                if (blockLen == 255) flushSubBlock()
                bitBuf = bitBuf ushr 8
                bitCount -= 8
            }
        }

        // Clean LZW encoder resetting dictionary per GIF specification
        var codeSize = minCodeSize + 1 // 9
        var nextCode = eofCode + 1     // 258
        val table = HashMap<Long, Int>(4096)

        emitCode(clearCode, codeSize)
        var prefix = indices[0].toInt() and 0xFF
        for (i in 1 until indices.size) {
            val k = indices[i].toInt() and 0xFF
            val key = (prefix.toLong() shl 8) or k.toLong()
            val found = table[key]
            if (found != null) {
                prefix = found
            } else {
                emitCode(prefix, codeSize)
                if (nextCode < 4096) {
                    table[key] = nextCode
                    if (nextCode == (1 shl codeSize) && codeSize < 12) {
                        codeSize++
                    }
                    nextCode++
                } else {
                    emitCode(clearCode, codeSize)
                    table.clear()
                    codeSize = minCodeSize + 1
                    nextCode = eofCode + 1
                }
                prefix = k
            }
        }
        emitCode(prefix, codeSize)
        emitCode(eofCode, codeSize)

        if (bitCount > 0) {
            blockBuf[blockLen++] = (bitBuf and 0xFF).toByte()
        }
        flushSubBlock()
        out.write(0) // Block terminator
    }

    private fun writeShortLe(out: OutputStream, value: Int) {
        out.write(value and 0xFF)
        out.write((value ushr 8) and 0xFF)
    }
}
