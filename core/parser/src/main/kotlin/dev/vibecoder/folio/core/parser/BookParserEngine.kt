package dev.vibecoder.folio.core.parser

import dev.vibecoder.folio.core.domain.BookDocument
import dev.vibecoder.folio.core.domain.BookParseError
import dev.vibecoder.folio.core.domain.BookParseResult
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.zip.ZipInputStream
import kotlinx.serialization.json.Json

class DirectoryAssetSink(private val directory: File) : AssetSink {
    override fun openAssetOutput(assetId: String, contentType: String?): Pair<String, OutputStream> {
        directory.mkdirs()
        val safeName = assetId.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifEmpty { "asset" }
        val file = File(directory, safeName)
        return file.absolutePath to FileOutputStream(file)
    }
}

class BookParserEngine(
    private val fb2Parser: Fb2Parser = Fb2Parser(),
    private val fb3Parser: Fb3Parser = Fb3Parser(),
    private val epubParser: EpubParser = EpubParser(),
) {

    fun parseBytes(rawBytes: ByteArray, assetSink: AssetSink = DiscardAssetSink): BookParseResult {
        if (rawBytes.size < 4) {
            return BookParseResult.Error(BookParseError.CorruptOrIncompleteBook("File is empty or truncated"))
        }

        if (isPkZipMagic(rawBytes)) {
            return parseZipContainer(rawBytes, assetSink)
        }

        return fb2Parser.parse(rawBytes, assetSink)
    }

    fun parseFile(file: File, assetOutputDir: File? = null): BookParseResult {
        if (!file.exists() || !file.isFile) {
            return BookParseResult.Error(BookParseError.IoFailure("File does not exist: ${file.path}"))
        }
        val sink = if (assetOutputDir != null) DirectoryAssetSink(assetOutputDir) else DiscardAssetSink
        if (file.name.endsWith(".epub", ignoreCase = true)) {
            val head = ByteArray(4)
            val readCount = runCatching { file.inputStream().use { it.read(head) } }.getOrDefault(-1)
            if (readCount == 4 && isPkZipMagic(head)) {
                return epubParser.parseFile(file, sink)
            }
        }
        val bytes = runCatching { file.readBytes() }.getOrElse {
            return BookParseResult.Error(BookParseError.IoFailure("Failed to read ${file.name}: ${it.message}"))
        }
        return parseBytes(bytes, sink)
    }

    private fun isPkZipMagic(bytes: ByteArray): Boolean {
        return bytes.size >= 4 &&
            bytes[0] == 0x50.toByte() &&
            bytes[1] == 0x4B.toByte() &&
            bytes[2] == 0x03.toByte() &&
            bytes[3] == 0x04.toByte()
    }

    private fun parseZipContainer(zipBytes: ByteArray, assetSink: AssetSink): BookParseResult {
        var isEpubContainer = false
        var hasOpfFile = false
        var hasContentTypes = false
        var hasFb3RelOrPart = false
        var firstFb2Bytes: ByteArray? = null
        var firstNestedEpubBytes: ByteArray? = null

        try {
            ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    if (!entry.isDirectory) {
                        val normName = OpcPathNormalizer.normalizePosix(entry.name.removePrefix("/"))
                        val lower = normName.lowercase()
                        when {
                            lower == "meta-inf/container.xml" -> {
                                isEpubContainer = true
                            }
                            lower == "mimetype" -> {
                                val mime = String(zis.readBytes(), StandardCharsets.US_ASCII).trim()
                                if (mime.equals("application/epub+zip", ignoreCase = true)) {
                                    isEpubContainer = true
                                }
                            }
                            lower.endsWith(".opf") -> {
                                hasOpfFile = true
                            }
                            normName.equals("[Content_Types].xml", ignoreCase = true) -> {
                                hasContentTypes = true
                            }
                            normName.equals("_rels/.rels", ignoreCase = true) -> {
                                val relText = String(zis.readBytes(), StandardCharsets.UTF_8)
                                if (relText.contains("FictionBook3", ignoreCase = true) ||
                                    relText.contains("description.xml", ignoreCase = true)
                                ) {
                                    hasFb3RelOrPart = true
                                }
                            }
                            lower.startsWith("fb3/") && lower.endsWith(".xml") -> {
                                hasFb3RelOrPart = true
                            }
                            firstFb2Bytes == null &&
                                lower.endsWith(".fb2") &&
                                !lower.startsWith("__macosx/") &&
                                !lower.substringAfterLast('/').startsWith(".") -> {
                                firstFb2Bytes = zis.readBytes()
                            }
                            firstNestedEpubBytes == null &&
                                lower.endsWith(".epub") &&
                                !lower.startsWith("__macosx/") &&
                                !lower.substringAfterLast('/').startsWith(".") -> {
                                firstNestedEpubBytes = zis.readBytes()
                            }
                        }
                    }
                    zis.closeEntry()
                }
            }
        } catch (t: Throwable) {
            return BookParseResult.Error(
                BookParseError.CorruptOrIncompleteBook("Corrupt ZIP archive: ${t.message}"),
            )
        }

        if (isEpubContainer || (hasOpfFile && !hasFb3RelOrPart)) {
            return epubParser.parse(zipBytes, assetSink)
        }

        if (hasContentTypes && hasFb3RelOrPart) {
            return fb3Parser.parse(zipBytes, assetSink)
        }

        if (firstFb2Bytes != null) {
            return fb2Parser.parse(firstFb2Bytes!!, assetSink)
        }

        if (firstNestedEpubBytes != null) {
            return epubParser.parse(firstNestedEpubBytes!!, assetSink)
        }

        return BookParseResult.Error(
            BookParseError.UnsupportedContainer("ZIP archive contains no supported EPUB, FB3, or FB2 book"),
        )
    }

    companion object {
        fun sha256Hex(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            return buildString(digest.size * 2) {
                for (b in digest) {
                    append(((b.toInt() ushr 4) and 0xF).toString(16))
                    append((b.toInt() and 0xF).toString(16))
                }
            }
        }
    }
}

object DomBinaryCache {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }

    fun write(file: File, document: BookDocument) {
        FastBinaryCodec.writeBookDocument(file, document)
    }

    fun read(file: File): BookDocument? {
        if (!file.exists() || !file.isFile) return null
        FastBinaryCodec.readBookDocument(file)?.let { return it }
        // Legacy fallback: transparently read old v3 GZIP+JSON cache and upgrade it to fast binary
        val legacy = runCatching {
            val payload = java.util.zip.GZIPInputStream(file.inputStream().buffered())
                .bufferedReader(StandardCharsets.UTF_8)
                .use { it.readText() }
            json.decodeFromString(BookDocument.serializer(), payload)
        }.getOrNull()
        if (legacy != null) {
            runCatching { FastBinaryCodec.writeBookDocument(file, legacy) }
        }
        return legacy
    }
}
