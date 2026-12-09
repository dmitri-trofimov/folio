package dev.vibecoder.folio.core.parser

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import dev.vibecoder.folio.core.domain.BookParseError
import dev.vibecoder.folio.core.domain.BookParseResult
import java.io.File
import java.nio.file.Files
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Test

class CorpusManifestParityTest {

    @Serializable
    data class CorpusManifest(
        val version: Int,
        val fixtures: List<FixtureSpec>,
    )

    @Serializable
    data class FixtureSpec(
        val filename: String,
        val sha256: String,
        val sizeBytes: Int,
        val valid: Boolean,
        val format: String,
        val title: String? = null,
        val authors: List<String> = emptyList(),
        val seriesName: String? = null,
        val seriesNumber: Int? = null,
        val lang: String? = null,
        val hasCover: Boolean? = null,
        val tocCount: Int? = null,
        val footnoteCount: Int? = null,
        val canarySubstrings: List<String> = emptyList(),
        val expectedError: String? = null,
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val engine = BookParserEngine()

    private fun loadResourceBytes(name: String): ByteArray {
        val stream = javaClass.classLoader!!.getResourceAsStream("corpus/$name")
            ?: error("Missing test resource corpus/$name")
        return stream.use { it.readBytes() }
    }

    @Test
    fun `all 11 generated corpus fixtures satisfy manifest ground-truth and zero-base64 invariants`() {
        val manifestText = loadResourceBytes("manifest.json").toString(Charsets.UTF_8)
        val manifest = json.decodeFromString(CorpusManifest.serializer(), manifestText)
        assertThat(manifest.fixtures).hasSize(11)

        val tempRoot = Files.createTempDirectory("folio_corpus_assets").toFile()
        try {
            for (spec in manifest.fixtures) {
                val payload = loadResourceBytes(spec.filename)
                assertWithMessage("${spec.filename} sha256")
                    .that(BookParserEngine.sha256Hex(payload))
                    .isEqualTo(spec.sha256)

                val fixtureAssetDir = File(tempRoot, spec.filename.replace('.', '_'))
                val startNs = System.nanoTime()
                val result = engine.parseBytes(payload, DirectoryAssetSink(fixtureAssetDir))
                val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0

                if (!spec.valid) {
                    assertWithMessage("${spec.filename} must fail cleanly")
                        .that(result)
                        .isInstanceOf(BookParseResult.Error::class.java)
                    val err = (result as BookParseResult.Error).error
                    if (spec.expectedError == "DrmProtectedBook") {
                        assertThat(err).isInstanceOf(BookParseError.DrmProtectedBook::class.java)
                    } else {
                        assertThat(err).isInstanceOf(BookParseError.CorruptOrIncompleteBook::class.java)
                    }
                    assertWithMessage("${spec.filename} must fail under 200ms (took ${elapsedMs}ms)")
                        .that(elapsedMs)
                        .isLessThan(200.0)
                    continue
                }

                assertWithMessage("${spec.filename} expected Success but got $result")
                    .that(result)
                    .isInstanceOf(BookParseResult.Success::class.java)

                val doc = (result as BookParseResult.Success).document
                val meta = doc.metadata

                assertWithMessage("${spec.filename} format").that(meta.format.name).isEqualTo(spec.format)
                assertWithMessage("${spec.filename} title").that(meta.title).isEqualTo(spec.title)
                assertWithMessage("${spec.filename} authors").that(meta.authorNames).isEqualTo(spec.authors)
                assertWithMessage("${spec.filename} seriesName").that(meta.seriesName).isEqualTo(spec.seriesName)
                assertWithMessage("${spec.filename} seriesNumber").that(meta.seriesNumber).isEqualTo(spec.seriesNumber)
                assertWithMessage("${spec.filename} lang").that(meta.lang).isEqualTo(spec.lang)
                assertWithMessage("${spec.filename} hasCover").that(meta.hasCover).isEqualTo(spec.hasCover)
                assertWithMessage("${spec.filename} tocCount").that(doc.toc.size).isEqualTo(spec.tocCount)
                assertWithMessage("${spec.filename} footnoteCount").that(doc.footnotes.size).isEqualTo(spec.footnoteCount)

                val fullBodyText = doc.primaryBody.blocks.joinToString("\n") { it.plainText }
                for (canary in spec.canarySubstrings) {
                    assertWithMessage("${spec.filename} missing canary '$canary' in body:\n$fullBodyText")
                        .that(fullBodyText)
                        .contains(canary)
                }

                // Zero heap retention of Base64: verify no Base64 PNG header ("iVBORw0KGgo") leaks into DOM
                assertWithMessage("${spec.filename} must not retain Base64 in DOM")
                    .that(fullBodyText)
                    .doesNotContain("iVBORw0KGgo")
                for ((_, assetPath) in doc.extractedAssets) {
                    val assetFile = File(assetPath)
                    assertWithMessage("${spec.filename} extracted asset file exists")
                        .that(assetFile.exists())
                        .isTrue()
                    val headerBytes = assetFile.readBytes().take(4).toByteArray()
                    if (assetFile.name.endsWith(".ttf", ignoreCase = true) || assetFile.name.endsWith(".otf", ignoreCase = true)) {
                        val isSfnt = headerBytes.contentEquals(byteArrayOf(0x00, 0x01, 0x00, 0x00)) ||
                            headerBytes.contentEquals(byteArrayOf(0x4F, 0x54, 0x54, 0x4F))
                        assertWithMessage("${spec.filename} de-obfuscated font ${assetFile.name} must have valid SFNT magic")
                            .that(isSfnt)
                            .isTrue()
                    } else {
                        // Verify decoded binary PNG magic \x89PNG
                        assertThat(headerBytes).isEqualTo(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47))
                    }
                }

                // Verify DomBinaryCache lossless round-trip & in-book search
                val cacheFile = File(fixtureAssetDir, "dom_cache.bin")
                DomBinaryCache.write(cacheFile, doc)
                val restored = DomBinaryCache.read(cacheFile)
                assertThat(restored).isEqualTo(doc)

                if (spec.canarySubstrings.isNotEmpty()) {
                    val hits = InBookSearchEngine.search(doc, spec.canarySubstrings.first())
                    assertWithMessage("${spec.filename} in-book search finds canary")
                        .that(hits)
                        .isNotEmpty()
                }
            }
        } finally {
            tempRoot.deleteRecursively()
        }
    }
}
