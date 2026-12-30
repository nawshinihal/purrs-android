package com.purrs.app.media

import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure-Kotlin GIF89a animated GIF encoder (1-to-1 port of Purrs web gif-encoder.js).
 * Uses median-cut adaptive 240-color palette + 16 reserved vivid accent colors (256 total),
 * 32768-entry RGB555 perceptual LUT, LZW compression, and NETSCAPE2.0 infinite loop extension.
 */
object GifEncoder {

    private val RESERVED_ACCENTS = arrayOf(
        intArrayOf(255, 255, 255), // white
        intArrayOf(24, 24, 24),    // near-black
        intArrayOf(255, 92, 122),  // heart pink
        intArrayOf(255, 182, 193), // blush pink
        intArrayOf(255, 222, 89),  // sparkle gold
        intArrayOf(84, 172, 238),  // teardrop blue
        intArrayOf(140, 206, 255), // light rain/tear blue
        intArrayOf(239, 68, 68),   // angry red
        intArrayOf(255, 149, 0),   // warm orange
        intArrayOf(74, 222, 128),  // confetti green
        intArrayOf(167, 139, 250), // confetti lavender
        intArrayOf(244, 114, 182), // confetti magenta
        intArrayOf(56, 189, 248),  // confetti cyan
        intArrayOf(250, 204, 21),  // bright yellow
        intArrayOf(148, 163, 184), // cool slate
        intArrayOf(226, 232, 240), // steam white-gray
    )

    private data class PaletteResult(
        val palette: ByteArray,
        val count: Int,
    )

    private fun buildAdaptivePalette(sampleFrames: List<IntArray>): PaletteResult {
        val sampleList = ArrayList<Int>(sampleFrames.size * 3000)
        for (argb in sampleFrames) {
            val pixelCount = argb.size
            val step = max(1, pixelCount / 3000)
            var i = 0
            while (i < pixelCount) {
                sampleList.add(argb[i] and 0x00ffffff)
                i += step
            }
        }

        val targetBuckets = 256 - RESERVED_ACCENTS.size
        val boxes = ArrayList<IntArray>(targetBuckets)
        if (sampleList.isNotEmpty()) {
            boxes.add(IntArray(sampleList.size) { sampleList[it] })
        }

        while (boxes.size < targetBuckets) {
            var bestIdx = -1
            var bestRange = -1
            var bestChan = 0

            for (b in 0 until boxes.size) {
                val pts = boxes[b]
                if (pts.size < 2) continue
                var rMin = 255
                var rMax = 0
                var gMin = 255
                var gMax = 0
                var bMin = 255
                var bMax = 0
                for (i in pts.indices) {
                    val p = pts[i]
                    val r = (p ushr 16) and 0xff
                    val g = (p ushr 8) and 0xff
                    val bl = p and 0xff
                    if (r < rMin) rMin = r
                    if (r > rMax) rMax = r
                    if (g < gMin) gMin = g
                    if (g > gMax) gMax = g
                    if (bl < bMin) bMin = bl
                    if (bl > bMax) bMax = bl
                }
                val rRange = rMax - rMin
                val gRange = gMax - gMin
                val bRange = bMax - bMin
                val maxRange = max(rRange, max(gRange, bRange))
                if (maxRange > bestRange) {
                    bestRange = maxRange
                    bestIdx = b
                    bestChan = when (maxRange) {
                        rRange -> 0
                        gRange -> 1
                        else -> 2
                    }
                }
            }

            if (bestIdx == -1 || bestRange <= 1) break

            val bucket = boxes[bestIdx]
            // Counting sort by selected channel (0..255) — O(N), avoids boxed Integer sorting
            val sorted = sortPixelsByChannel(bucket, bestChan)
            val mid = sorted.size ushr 1
            val left = sorted.copyOfRange(0, mid)
            val right = sorted.copyOfRange(mid, sorted.size)
            boxes[bestIdx] = left
            boxes.add(right)
        }

        val palette = ByteArray(256 * 3)
        var colorIdx = 0

        for (b in 0 until boxes.size) {
            if (colorIdx >= targetBuckets) break
            val pts = boxes[b]
            if (pts.isEmpty()) continue
            var sr = 0L
            var sg = 0L
            var sb = 0L
            for (i in pts.indices) {
                val p = pts[i]
                sr += (p ushr 16) and 0xff
                sg += (p ushr 8) and 0xff
                sb += p and 0xff
            }
            val n = pts.size.toDouble()
            palette[colorIdx * 3] = (sr / n).roundToInt().coerceIn(0, 255).toByte()
            palette[colorIdx * 3 + 1] = (sg / n).roundToInt().coerceIn(0, 255).toByte()
            palette[colorIdx * 3 + 2] = (sb / n).roundToInt().coerceIn(0, 255).toByte()
            colorIdx += 1
        }

        for (i in RESERVED_ACCENTS.indices) {
            if (colorIdx >= 256) break
            val accent = RESERVED_ACCENTS[i]
            palette[colorIdx * 3] = accent[0].toByte()
            palette[colorIdx * 3 + 1] = accent[1].toByte()
            palette[colorIdx * 3 + 2] = accent[2].toByte()
            colorIdx += 1
        }

        return PaletteResult(palette = palette, count = colorIdx)
    }

    private fun sortPixelsByChannel(pixels: IntArray, channel: Int): IntArray {
        val shift = when (channel) {
            0 -> 16
            1 -> 8
            else -> 0
        }
        val counts = IntArray(256)
        for (i in pixels.indices) {
            val v = (pixels[i] ushr shift) and 0xff
            counts[v] += 1
        }
        var total = 0
        for (i in 0 until 256) {
            val c = counts[i]
            counts[i] = total
            total += c
        }
        val result = IntArray(pixels.size)
        for (i in pixels.indices) {
            val p = pixels[i]
            val v = (p ushr shift) and 0xff
            result[counts[v]++] = p
        }
        return result
    }

    private fun buildRgb555Lookup(palette: ByteArray, count: Int): ByteArray {
        val lut = ByteArray(32768)
        val palR = IntArray(count) { palette[it * 3].toInt() and 0xff }
        val palG = IntArray(count) { palette[it * 3 + 1].toInt() and 0xff }
        val palB = IntArray(count) { palette[it * 3 + 2].toInt() and 0xff }

        for (r5 in 0 until 32) {
            val r = (r5 shl 3) or (r5 ushr 2)
            for (g5 in 0 until 32) {
                val g = (g5 shl 3) or (g5 ushr 2)
                val rgBase = (r5 shl 10) or (g5 shl 5)
                for (b5 in 0 until 32) {
                    val b = (b5 shl 3) or (b5 ushr 2)
                    var best = 0
                    var bestDist = Int.MAX_VALUE
                    for (c in 0 until count) {
                        val dr = r - palR[c]
                        val dg = g - palG[c]
                        val db = b - palB[c]
                        val dist = dr * dr * 2 + dg * dg * 4 + db * db
                        if (dist < bestDist) {
                            bestDist = dist
                            best = c
                        }
                    }
                    lut[rgBase or b5] = best.toByte()
                }
            }
        }
        return lut
    }

    private fun quantizeFrame(argb: IntArray, lut: ByteArray): ByteArray {
        val pixelCount = argb.size
        val indices = ByteArray(pixelCount)
        for (i in 0 until pixelCount) {
            val px = argb[i]
            val r = (px ushr 16) and 0xff
            val g = (px ushr 8) and 0xff
            val b = px and 0xff
            val key = ((r and 0xf8) shl 7) or ((g and 0xf8) shl 2) or (b ushr 3)
            indices[i] = lut[key]
        }
        return indices
    }

    private fun lzwEncodeInto(
        indices: ByteArray,
        minCodeSize: Int,
        table: IntArray,
        outStream: ByteArrayOutputStream,
    ) {
        val clearCode = 1 shl minCodeSize
        val eoiCode = clearCode + 1

        val encoded = ByteArrayOutputStream(max(1024, indices.size / 2))
        var bitBuf = 0
        var bitCount = 0
        var codeSize = minCodeSize + 1
        var nextCode = eoiCode + 1

        fun resetTable() {
            table.fill(-1)
            codeSize = minCodeSize + 1
            nextCode = eoiCode + 1
        }

        fun writeCode(code: Int) {
            bitBuf = bitBuf or (code shl bitCount)
            bitCount += codeSize
            while (bitCount >= 8) {
                encoded.write(bitBuf and 0xff)
                bitBuf = bitBuf ushr 8
                bitCount -= 8
            }
        }

        resetTable()
        writeCode(clearCode)

        if (indices.isEmpty()) {
            writeCode(eoiCode)
        } else {
            var prefix = indices[0].toInt() and 0xff
            for (i in 1 until indices.size) {
                val k = indices[i].toInt() and 0xff
                val slot = (prefix shl 8) or k
                val entry = table[slot]
                if (entry != -1) {
                    prefix = entry
                } else {
                    writeCode(prefix)
                    if (nextCode < 4096) {
                        table[slot] = nextCode
                        nextCode += 1
                        if (nextCode > (1 shl codeSize) && codeSize < 12) {
                            codeSize += 1
                        }
                    } else {
                        writeCode(clearCode)
                        resetTable()
                    }
                    prefix = k
                }
            }
            writeCode(prefix)
            writeCode(eoiCode)
        }

        if (bitCount > 0) {
            encoded.write(bitBuf and 0xff)
        }

        val raw = encoded.toByteArray()
        outStream.write(minCodeSize)
        var offset = 0
        while (offset < raw.size) {
            val chunkLen = min(255, raw.size - offset)
            outStream.write(chunkLen)
            outStream.write(raw, offset, chunkLen)
            offset += chunkLen
        }
        outStream.write(0x00)
    }

    fun encodeAnimatedGif(
        framesArgb: List<IntArray>,
        width: Int,
        height: Int,
        delayCs: Int = 9,
    ): ByteArray {
        require(framesArgb.isNotEmpty()) { "No frames to encode." }

        val sampleIndices = intArrayOf(
            0,
            framesArgb.size / 3,
            (framesArgb.size * 2) / 3,
        )
        val sampleFrames = sampleIndices.map { idx ->
            framesArgb[min(idx, framesArgb.size - 1)]
        }
        val (palette, count) = buildAdaptivePalette(sampleFrames)
        val lut = buildRgb555Lookup(palette, count)

        val out = ByteArrayOutputStream(width * height * framesArgb.size / 2 + 2048)

        fun writeAscii(s: String) {
            for (i in s.indices) out.write(s[i].code and 0xff)
        }

        fun writeU16(v: Int) {
            out.write(v and 0xff)
            out.write((v ushr 8) and 0xff)
        }

        // Header
        writeAscii("GIF89a")

        // Logical Screen Descriptor (Global Color Table: 256 colors -> packed 0xF7)
        writeU16(width)
        writeU16(height)
        out.write(0xf7)
        out.write(0x00)
        out.write(0x00)

        // Global Color Table (768 bytes)
        out.write(palette)

        // NETSCAPE2.0 Infinite Loop Application Extension
        out.write(0x21)
        out.write(0xff)
        out.write(0x0b)
        writeAscii("NETSCAPE2.0")
        out.write(0x03)
        out.write(0x01)
        out.write(0x00)
        out.write(0x00)
        out.write(0x00)

        // Reuse one 4096x256 LZW table across all frames
        val lzwTable = IntArray(4096 * 256)

        for (frame in framesArgb) {
            val indexed = quantizeFrame(frame, lut)

            // Graphic Control Extension
            out.write(0x21)
            out.write(0xf9)
            out.write(0x04)
            out.write(0x00)
            writeU16(delayCs)
            out.write(0x00)
            out.write(0x00)

            // Image Descriptor
            out.write(0x2c)
            writeU16(0)
            writeU16(0)
            writeU16(width)
            writeU16(height)
            out.write(0x00)

            // LZW Image Data
            lzwEncodeInto(indexed, 8, lzwTable, out)
        }

        // Trailer
        out.write(0x3b)
        return out.toByteArray()
    }
}
