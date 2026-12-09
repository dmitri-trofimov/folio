package dev.vibecoder.folio.core.parser

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.zip.Inflater
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

internal enum class FontObfuscationMethod {
    IDPF,
    ADOBE,
}

internal data class EpubEncryptionInfo(
    val obfuscatedFonts: Map<String, FontObfuscationMethod> = emptyMap(),
    val encryptedNonFontPaths: Set<String> = emptySet(),
)

/**
 * Handles EPUB `META-INF/encryption.xml` inspection (distinguishing DRM-locked content from
 * standard W3C/IDPF & Adobe font obfuscation), streaming XOR de-obfuscation, and pure-JVM
 * WOFF 1.0 (`wOFF`) to raw SFNT (`.ttf` / `.otf`) reconstruction.
 */
internal object EpubFontHelper {

    private const val ALGO_IDPF_OBFUSCATION = "http://www.idpf.org/2008/embedding"
    private const val ALGO_ADOBE_OBFUSCATION = "http://ns.adobe.com/pdf/enc#rc"
    private const val WOFF1_MAGIC = 0x774F4646 // "wOFF"
    private const val OTTO_FLAVOR = 0x4F54544F // "OTTO"
    private const val MAX_FONT_BYTES = 24 * 1024 * 1024

    fun parseEncryptionXml(
        xmlBytes: ByteArray,
        xmlFactory: XmlPullParserFactory,
    ): EpubEncryptionInfo {
        return runCatching {
            val header = WildCharsetDetector.detect(xmlBytes)
            val bais = ByteArrayInputStream(xmlBytes, header.bomSkipBytes, xmlBytes.size - header.bomSkipBytes)
            val parser = xmlFactory.newPullParser().apply {
                setInput(XmlEntitySanitizerReader(InputStreamReader(bais, header.charset)))
            }
            val obfuscated = linkedMapOf<String, FontObfuscationMethod>()
            val drmPaths = linkedSetOf<String>()

            var currentAlgo = ""
            var ev = parser.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                when (ev) {
                    XmlPullParser.START_TAG -> {
                        val tag = parser.name.substringAfterLast(':').lowercase()
                        when (tag) {
                            "encrypteddata" -> currentAlgo = ""
                            "encryptionmethod" -> {
                                currentAlgo = (
                                    parser.getAttributeValue(null, "Algorithm")
                                        ?: parser.getAttributeValue(null, "algorithm")
                                    ).orEmpty().trim()
                            }
                            "cipherreference" -> {
                                val rawUri = (
                                    parser.getAttributeValue(null, "URI")
                                        ?: parser.getAttributeValue(null, "uri")
                                    ).orEmpty().trim()
                                if (rawUri.isNotEmpty()) {
                                    val normPath = OpcPathNormalizer.normalizePosix(
                                        EpubCssEngine.urlDecodePath(rawUri).removePrefix("/"),
                                    )
                                    val lowerAlgo = currentAlgo.lowercase()
                                    when {
                                        lowerAlgo == ALGO_IDPF_OBFUSCATION -> {
                                            obfuscated[normPath] = FontObfuscationMethod.IDPF
                                        }
                                        lowerAlgo == ALGO_ADOBE_OBFUSCATION -> {
                                            obfuscated[normPath] = FontObfuscationMethod.ADOBE
                                        }
                                        else -> {
                                            drmPaths += normPath
                                        }
                                    }
                                }
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        if (parser.name.substringAfterLast(':').equals("EncryptedData", ignoreCase = true)) {
                            currentAlgo = ""
                        }
                    }
                }
                ev = parser.next()
            }
            EpubEncryptionInfo(obfuscatedFonts = obfuscated, encryptedNonFontPaths = drmPaths)
        }.getOrDefault(EpubEncryptionInfo())
    }

    fun buildIdpfObfuscationKey(uniqueIdentifiers: List<String>): ByteArray? {
        val cleaned = uniqueIdentifiers
            .map { it.replace(WS_STRIP_REGEX, "") }
            .filter { it.isNotEmpty() }
            .joinToString(" ")
        if (cleaned.isEmpty()) return null
        return MessageDigest.getInstance("SHA-1").digest(cleaned.toByteArray(Charsets.UTF_8))
    }

    fun buildAdobeObfuscationKey(identifiers: List<String>): ByteArray? {
        for (raw in identifiers) {
            val stripped = raw.trim()
                .removePrefix("urn:uuid:")
                .removePrefix("URN:UUID:")
                .replace("-", "")
                .replace(":", "")
                .replace(WS_STRIP_REGEX, "")
            val hexOnly = stripped.filter { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
            if (hexOnly.length >= 32) {
                val key = ByteArray(16)
                for (i in 0 until 16) {
                    key[i] = hexOnly.substring(i * 2, i * 2 + 2).toInt(16).toByte()
                }
                return key
            }
        }
        return null
    }

    /**
     * Streams a font entry from [input], applying optional IDPF/Adobe XOR de-obfuscation and
     * unwrapping WOFF 1.0 (`wOFF`) into raw SFNT (`.ttf` / `.otf`) so Android `Typeface.createFromFile`
     * can load it directly. Returns the suggested file extension (`"ttf"` or `"otf"`), or `null` if
     * the font format is unsupported (e.g. WOFF2 Brotli or corrupt).
     */
    fun extractSupportedFontStream(
        input: InputStream,
        obfuscation: FontObfuscationMethod?,
        idpfKey: ByteArray?,
        adobeKey: ByteArray?,
        openOutput: (ext: String) -> Pair<String, OutputStream>?,
    ): String? {
        // Read bounded font stream (fonts are typically 20 KB - 1.5 MB)
        val rawBytes = readBoundedBytes(input, MAX_FONT_BYTES) ?: return null
        if (rawBytes.size < 44) return null

        when (obfuscation) {
            FontObfuscationMethod.IDPF -> {
                val key = idpfKey ?: return null
                deobfuscateInPlace(rawBytes, key, prefixBytes = 1040)
            }
            FontObfuscationMethod.ADOBE -> {
                val key = adobeKey ?: return null
                deobfuscateInPlace(rawBytes, key, prefixBytes = 1024)
            }
            null -> Unit
        }

        val magic = readBeInt(rawBytes, 0)
        val sfntBytes = if (magic == WOFF1_MAGIC) {
            unwrapWoff1ToSfnt(rawBytes) ?: return null
        } else if (isSupportedSfntMagic(magic)) {
            rawBytes
        } else {
            return null
        }

        val finalMagic = readBeInt(sfntBytes, 0)
        val ext = if (finalMagic == OTTO_FLAVOR) "otf" else "ttf"
        val (savedPath, out) = openOutput(ext) ?: return null
        out.use { it.write(sfntBytes) }
        return savedPath
    }

    internal fun deobfuscateInPlace(bytes: ByteArray, key: ByteArray, prefixBytes: Int) {
        if (key.isEmpty()) return
        val limit = minOf(bytes.size, prefixBytes)
        for (i in 0 until limit) {
            bytes[i] = (bytes[i].toInt() xor key[i % key.size].toInt()).toByte()
        }
    }

    internal fun unwrapWoff1ToSfnt(woff: ByteArray): ByteArray? {
        if (woff.size < 44) return null
        val buf = ByteBuffer.wrap(woff).order(ByteOrder.BIG_ENDIAN)
        if (buf.int != WOFF1_MAGIC) return null
        val flavor = buf.int
        val woffLength = buf.int
        if (woffLength <= 44 || woffLength > woff.size) return null
        val numTables = buf.short.toInt() and 0xFFFF
        buf.short // reserved
        val totalSfntSize = buf.int
        if (numTables == 0 || numTables > 128 || totalSfntSize <= 12 || totalSfntSize > MAX_FONT_BYTES) return null
        if (44 + numTables * 20 > woff.size) return null

        data class WoffTableEntry(
            val tag: Int,
            val offset: Int,
            val compLen: Int,
            val origLen: Int,
            val origChecksum: Int,
        )

        val entries = ArrayList<WoffTableEntry>(numTables)
        buf.position(44)
        repeat(numTables) {
            val tag = buf.int
            val offset = buf.int
            val compLen = buf.int
            val origLen = buf.int
            val origChecksum = buf.int
            if (offset < 44 || compLen < 0 || origLen < 0 || offset.toLong() + compLen.toLong() > woff.size.toLong()) {
                return null
            }
            entries.add(WoffTableEntry(tag, offset, compLen, origLen, origChecksum))
        }

        // SFNT table directory must be sorted by 4-byte unsigned tag
        val sortedForDir = entries.sortedBy { it.tag.toLong() and 0xFFFFFFFFL }

        var maxPow2 = 1
        var entrySelector = 0
        while (maxPow2 * 2 <= numTables) {
            maxPow2 *= 2
            entrySelector++
        }
        val searchRange = maxPow2 * 16
        val rangeShift = numTables * 16 - searchRange

        val headerAndDirSize = 12 + numTables * 16
        var runningOffset = headerAndDirSize
        val tablePayloads = ArrayList<ByteArray>(numTables)
        val tableOffsets = IntArray(numTables)

        for (idx in sortedForDir.indices) {
            val e = sortedForDir[idx]
            val decoded = if (e.compLen < e.origLen) {
                inflateZlib(woff, e.offset, e.compLen, e.origLen) ?: return null
            } else if (e.compLen == e.origLen) {
                woff.copyOfRange(e.offset, e.offset + e.origLen)
            } else {
                return null
            }
            tableOffsets[idx] = runningOffset
            tablePayloads.add(decoded)
            val paddedLen = (e.origLen + 3) and -4
            runningOffset += paddedLen
        }

        val out = ByteBuffer.allocate(runningOffset).order(ByteOrder.BIG_ENDIAN)
        out.putInt(flavor)
        out.putShort(numTables.toShort())
        out.putShort(searchRange.toShort())
        out.putShort(entrySelector.toShort())
        out.putShort(rangeShift.toShort())

        for (idx in sortedForDir.indices) {
            val e = sortedForDir[idx]
            out.putInt(e.tag)
            out.putInt(e.origChecksum)
            out.putInt(tableOffsets[idx])
            out.putInt(e.origLen)
        }

        for (payload in tablePayloads) {
            out.put(payload)
            val pad = ((payload.size + 3) and -4) - payload.size
            repeat(pad) { out.put(0) }
        }
        return out.array()
    }

    private fun inflateZlib(src: ByteArray, offset: Int, compLen: Int, expectedLen: Int): ByteArray? {
        if (expectedLen == 0) return ByteArray(0)
        if (expectedLen > MAX_FONT_BYTES) return null
        val inflater = Inflater(false)
        return try {
            inflater.setInput(src, offset, compLen)
            val dst = ByteArray(expectedLen)
            var total = 0
            while (total < expectedLen && !inflater.finished()) {
                val n = inflater.inflate(dst, total, expectedLen - total)
                if (n <= 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) break
                } else {
                    total += n
                }
            }
            if (total == expectedLen) dst else null
        } catch (_: Throwable) {
            null
        } finally {
            inflater.end()
        }
    }

    private fun isSupportedSfntMagic(magic: Int): Boolean =
        magic == 0x00010000 || // TrueType 1.0
            magic == OTTO_FLAVOR || // OpenType CFF "OTTO"
            magic == 0x74727565 || // "true"
            magic == 0x74746366 // "ttcf" TrueType Collection

    private fun readBeInt(b: ByteArray, off: Int): Int =
        ((b[off].toInt() and 0xFF) shl 24) or
            ((b[off + 1].toInt() and 0xFF) shl 16) or
            ((b[off + 2].toInt() and 0xFF) shl 8) or
            (b[off + 3].toInt() and 0xFF)

    private fun readBoundedBytes(input: InputStream, maxBytes: Int): ByteArray? {
        val baos = ByteArrayOutputStream(32 * 1024)
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > maxBytes) return null
            baos.write(buf, 0, n)
        }
        return baos.toByteArray()
    }

    private val WS_STRIP_REGEX = Regex("[\\u0020\\u0009\\u000D\\u000A]+")
}
