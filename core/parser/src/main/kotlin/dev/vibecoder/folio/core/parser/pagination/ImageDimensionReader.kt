package dev.vibecoder.folio.core.parser.pagination

import android.graphics.BitmapFactory
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream

/**
 * Lightweight image-bounds reader that parses PNG, JPEG, WebP, and GIF headers in pure Kotlin
 * (working identically in JVM unit tests and on Android without decoding pixel buffers), with an
 * Android `BitmapFactory.inJustDecodeBounds` fallback for any other format (BMP, HEIF, AVIF).
 */
object ImageDimensionReader {

    fun readDimensions(path: String): Pair<Int, Int>? {
        val file = File(path)
        if (!file.exists() || !file.isFile) return null

        val headerDims = runCatching { readHeaderDimensions(file) }.getOrNull()
        if (headerDims != null && headerDims.first > 0 && headerDims.second > 0) {
            return headerDims
        }

        return runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, opts)
            if (opts.outWidth > 0 && opts.outHeight > 0) {
                opts.outWidth to opts.outHeight
            } else {
                null
            }
        }.getOrNull()
    }

    internal fun readHeaderDimensions(file: File): Pair<Int, Int>? {
        BufferedInputStream(FileInputStream(file), 8192).use { input ->
            val head = ByteArray(32)
            val n = input.read(head)
            if (n < 10) return null

            // PNG: 89 50 4E 47 0D 0A 1A 0A, IHDR width@16, height@20 (big-endian)
            if (
                n >= 24 &&
                (head[0].toInt() and 0xFF) == 0x89 &&
                head[1] == 0x50.toByte() &&
                head[2] == 0x4E.toByte() &&
                head[3] == 0x47.toByte()
            ) {
                val w = readBe32(head, 16)
                val h = readBe32(head, 20)
                return if (w > 0 && h > 0) w to h else null
            }

            // GIF: "GIF87a" / "GIF89a", width@6, height@8 (little-endian uint16)
            if (
                head[0] == 'G'.code.toByte() &&
                head[1] == 'I'.code.toByte() &&
                head[2] == 'F'.code.toByte()
            ) {
                val w = readLe16(head, 6)
                val h = readLe16(head, 8)
                return if (w > 0 && h > 0) w to h else null
            }

            // WebP: "RIFF" .... "WEBP"
            if (
                n >= 30 &&
                head[0] == 'R'.code.toByte() &&
                head[1] == 'I'.code.toByte() &&
                head[2] == 'F'.code.toByte() &&
                head[3] == 'F'.code.toByte() &&
                head[8] == 'W'.code.toByte() &&
                head[9] == 'E'.code.toByte() &&
                head[10] == 'B'.code.toByte() &&
                head[11] == 'P'.code.toByte()
            ) {
                val chunk = String(head, 12, 4, Charsets.US_ASCII)
                return when (chunk) {
                    "VP8X" -> {
                        val w = readLe24(head, 24) + 1
                        val h = readLe24(head, 27) + 1
                        if (w > 0 && h > 0) w to h else null
                    }
                    "VP8L" -> {
                        val bits = readLe32(head, 21)
                        val w = (bits and 0x3FFF) + 1
                        val h = ((bits ushr 14) and 0x3FFF) + 1
                        if (w > 0 && h > 0) w to h else null
                    }
                    "VP8 " -> {
                        if (
                            (head[23].toInt() and 0xFF) == 0x9D &&
                            (head[24].toInt() and 0xFF) == 0x01 &&
                            (head[25].toInt() and 0xFF) == 0x2A
                        ) {
                            val w = readLe16(head, 26) and 0x3FFF
                            val h = readLe16(head, 28) and 0x3FFF
                            if (w > 0 && h > 0) w to h else null
                        } else {
                            null
                        }
                    }
                    else -> null
                }
            }

            // JPEG: FF D8 -> scan markers for SOF0..SOF15 (excluding DHT/JPG/DAC)
            if ((head[0].toInt() and 0xFF) == 0xFF && (head[1].toInt() and 0xFF) == 0xD8) {
                return readJpegDimensions(file)
            }
        }
        return null
    }

    private fun readJpegDimensions(file: File): Pair<Int, Int>? {
        BufferedInputStream(FileInputStream(file), 8192).use { input ->
            if (input.read() != 0xFF || input.read() != 0xD8) return null
            while (true) {
                var b = input.read()
                if (b == -1) return null
                if (b != 0xFF) continue
                while (b == 0xFF) {
                    b = input.read()
                    if (b == -1) return null
                }
                val marker = b
                // Standalone markers without length
                if (marker == 0x01 || marker in 0xD0..0xD9) {
                    if (marker == 0xD9) return null
                    continue
                }
                val lenHi = input.read()
                val lenLo = input.read()
                if (lenHi == -1 || lenLo == -1) return null
                val segLen = (lenHi shl 8) or lenLo
                if (segLen < 2) return null

                val isSof = marker in 0xC0..0xCF &&
                    marker != 0xC4 &&
                    marker != 0xC8 &&
                    marker != 0xCC
                if (isSof) {
                    if (segLen < 7) return null
                    val precision = input.read()
                    val hHi = input.read()
                    val hLo = input.read()
                    val wHi = input.read()
                    val wLo = input.read()
                    if (precision == -1 || hHi == -1 || hLo == -1 || wHi == -1 || wLo == -1) return null
                    val h = (hHi shl 8) or hLo
                    val w = (wHi shl 8) or wLo
                    return if (w > 0 && h > 0) w to h else null
                }

                // Stop before entropy-coded scan data
                if (marker == 0xDA) return null

                var remaining = (segLen - 2).toLong()
                while (remaining > 0) {
                    val skipped = input.skip(remaining)
                    if (skipped <= 0) {
                        if (input.read() == -1) return null
                        remaining--
                    } else {
                        remaining -= skipped
                    }
                }
            }
        }
    }

    private fun readBe32(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0xFF) shl 24) or
            ((b[off + 1].toInt() and 0xFF) shl 16) or
            ((b[off + 2].toInt() and 0xFF) shl 8) or
            (b[off + 3].toInt() and 0xFF)

    private fun readLe16(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xFF) or ((b[off + 1].toInt() and 0xFF) shl 8)

    private fun readLe24(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xFF) or
            ((b[off + 1].toInt() and 0xFF) shl 8) or
            ((b[off + 2].toInt() and 0xFF) shl 16)

    private fun readLe32(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xFF) or
            ((b[off + 1].toInt() and 0xFF) shl 8) or
            ((b[off + 2].toInt() and 0xFF) shl 16) or
            ((b[off + 3].toInt() and 0xFF) shl 24)
}
