package dev.vibecoder.folio.core.parser

import dev.vibecoder.folio.core.domain.AuthorInfo
import dev.vibecoder.folio.core.domain.BlockNode
import dev.vibecoder.folio.core.domain.BlockTextAlignment
import dev.vibecoder.folio.core.domain.BlockTypographyOverride
import dev.vibecoder.folio.core.domain.BookBody
import dev.vibecoder.folio.core.domain.BookDocument
import dev.vibecoder.folio.core.domain.BookFormat
import dev.vibecoder.folio.core.domain.BookLocator
import dev.vibecoder.folio.core.domain.BookMetadata
import dev.vibecoder.folio.core.domain.BookParseError
import dev.vibecoder.folio.core.domain.BookParseResult
import dev.vibecoder.folio.core.domain.CalloutMetrics
import dev.vibecoder.folio.core.domain.EpigraphMetrics
import dev.vibecoder.folio.core.domain.FootnoteBody
import dev.vibecoder.folio.core.domain.InlineSpan
import dev.vibecoder.folio.core.domain.PoemStanza
import dev.vibecoder.folio.core.domain.PublisherBookStyle
import dev.vibecoder.folio.core.domain.PublisherFontFace
import dev.vibecoder.folio.core.domain.SpanStyleType
import dev.vibecoder.folio.core.domain.StyledText
import dev.vibecoder.folio.core.domain.TableCell
import dev.vibecoder.folio.core.domain.TableRow
import dev.vibecoder.folio.core.domain.TocEntry
import dev.vibecoder.folio.core.domain.extractLeadingFootnoteBodyMarker
import dev.vibecoder.folio.core.domain.extractPureNumericFootnoteId
import dev.vibecoder.folio.core.domain.normalizeFootnoteRefMarker
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.util.Base64
import java.util.zip.ZipInputStream
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

class EpubParser(
    private val xmlFactory: XmlPullParserFactory = Fb2Parser.createLenientFactory(),
) {

    fun parse(zipBytes: ByteArray, assetSink: AssetSink = DiscardAssetSink): BookParseResult {
        return parseStreaming(
            openZipStream = { ZipInputStream(ByteArrayInputStream(zipBytes)) },
            assetSink = assetSink,
        )
    }

    fun parseFile(file: File, assetSink: AssetSink = DiscardAssetSink): BookParseResult {
        if (!file.exists() || !file.isFile) {
            return BookParseResult.Error(BookParseError.IoFailure("EPUB file does not exist: ${file.path}"))
        }
        return parseStreaming(
            openZipStream = { ZipInputStream(BufferedInputStream(FileInputStream(file), 64 * 1024)) },
            assetSink = assetSink,
        )
    }

    private data class ManifestItem(
        val id: String,
        val zipPath: String,
        val mediaType: String,
        val properties: Set<String>,
    )

    private data class SpineItemRef(
        val idref: String,
        val linear: Boolean,
    )

    private data class GuideRef(
        val type: String,
        val title: String?,
        val zipPath: String,
    )

    private data class ParsedOpf(
        val opfPath: String,
        val uniqueIdentifierValues: List<String>,
        val allIdentifierValues: List<String>,
        val baseMetadata: BookMetadata,
        val epub2CoverMetaToken: String?,
        val spineTocId: String?,
        val manifestById: Map<String, ManifestItem>,
        val manifestByPath: Map<String, ManifestItem>,
        val spine: List<SpineItemRef>,
        val guide: List<GuideRef>,
    )

    private data class NoteCandidate(
        val key: String,
        val docPath: String,
        val anchorId: String,
        val element: HtmlNode.Element,
        val isExplicitEpub3Note: Boolean,
        val isFromNonLinearOrNotesDoc: Boolean,
        val hasBacklink: Boolean,
    )

    private data class RawTocNode(
        val title: String,
        val targetPathWithFragment: String,
        val depth: Int,
    )

    private fun parseStreaming(
        openZipStream: () -> ZipInputStream,
        assetSink: AssetSink,
    ): BookParseResult {
        return try {
            val allEntries = LinkedHashSet<String>()
            val lowerToActualPath = LinkedHashMap<String, String>()
            val textEntries = LinkedHashMap<String, ByteArray>()

            // Pass 1: inventory ZIP entries and buffer only compact XML/HTML/CSS/OPF/NCX/SVG text documents
            openZipStream().use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    if (!entry.isDirectory) {
                        val normPath = OpcPathNormalizer.normalizePosix(
                            EpubCssEngine.urlDecodePath(entry.name.replace('\\', '/')).removePrefix("/"),
                        )
                        allEntries.add(normPath)
                        lowerToActualPath.putIfAbsent(normPath.lowercase(), normPath)
                        if (isTextualArchiveEntry(normPath)) {
                            readBoundedEntry(zis, MAX_TEXT_ENTRY_BYTES)?.let { bytes ->
                                textEntries[normPath] = bytes
                            }
                        }
                    }
                    zis.closeEntry()
                }
            }

            if (allEntries.isEmpty()) {
                return BookParseResult.Error(BookParseError.CorruptOrIncompleteBook("Empty EPUB archive"))
            }

            fun resolveZipPath(basePath: String, rawHref: String): String? {
                val cleanHref = rawHref.trim().substringBefore('#').substringBefore('?')
                if (cleanHref.isEmpty()) return basePath.takeIf { it in allEntries }
                val decoded = EpubCssEngine.urlDecodePath(cleanHref.replace('\\', '/'))
                val candidate = if (basePath.isEmpty() || decoded.startsWith("/")) {
                    OpcPathNormalizer.normalizePosix(decoded.removePrefix("/"))
                } else {
                    OpcPathNormalizer.resolve(basePath, decoded)
                }
                if (candidate in allEntries) return candidate
                lowerToActualPath[candidate.lowercase()]?.let { return it }
                // Fallback for wild EPUBs that wrote root-relative paths without leading slash
                val rootRel = OpcPathNormalizer.normalizePosix(decoded.removePrefix("/"))
                if (rootRel in allEntries) return rootRel
                return lowerToActualPath[rootRel.lowercase()]
            }

            // Locateencryption.xml if present
            val encryptionPath = lowerToActualPath["meta-inf/encryption.xml"]
            val encryptionInfo = encryptionPath?.let { textEntries[it] }?.let {
                EpubFontHelper.parseEncryptionXml(it, xmlFactory)
            } ?: EpubEncryptionInfo()

            // Locate OPF via META-INF/container.xml or fallback scan
            val containerPath = lowerToActualPath["meta-inf/container.xml"]
            val declaredOpf = containerPath?.let { textEntries[it] }?.let { parseContainerRootfile(it) }
            val opfPath = (declaredOpf?.let { resolveZipPath("", it) })
                ?: allEntries.firstOrNull { it.endsWith(".opf", ignoreCase = true) }

            if (opfPath == null) {
                if (encryptionInfo.encryptedNonFontPaths.isNotEmpty()) {
                    return BookParseResult.Error(BookParseError.DrmProtectedBook("EPUB package is DRM-encrypted"))
                }
                return BookParseResult.Error(BookParseError.UnsupportedContainer("Missing OPF package document in EPUB"))
            }

            if (opfPath in encryptionInfo.encryptedNonFontPaths) {
                return BookParseResult.Error(BookParseError.DrmProtectedBook("EPUB package metadata is DRM-encrypted"))
            }

            val opfBytes = textEntries[opfPath]
                ?: return BookParseResult.Error(BookParseError.CorruptOrIncompleteBook("Cannot read OPF entry: $opfPath"))

            val opf = parseOpf(opfPath, opfBytes, ::resolveZipPath)

            // Check if any spine content documents are DRM-encrypted
            val spinePaths = opf.spine.mapNotNull { opf.manifestById[it.idref]?.zipPath }
            if (spinePaths.any { it in encryptionInfo.encryptedNonFontPaths } ||
                (spinePaths.isEmpty() && encryptionInfo.encryptedNonFontPaths.isNotEmpty())
            ) {
                return BookParseResult.Error(
                    BookParseError.DrmProtectedBook("EPUB content is protected by DRM"),
                )
            }

            // Parse pre-loaded HTML/XHTML documents needed for cover unwrapping, CSS, spine, notes, and Nav TOC
            val parsedHtmlCache = LinkedHashMap<String, HtmlNode.Element>()
            fun getParsedHtml(zipPath: String): HtmlNode.Element? {
                parsedHtmlCache[zipPath]?.let { return it }
                val bytes = textEntries[zipPath] ?: return null
                return EpubHtmlParser.parseDocument(bytes).also { parsedHtmlCache[zipPath] = it }
            }

            // Resolve cover image ZIP path
            val coverZipPath = resolveCoverImageZipPath(
                opf = opf,
                allEntries = allEntries,
                resolveZipPath = ::resolveZipPath,
                getParsedHtml = ::getParsedHtml,
            )

            // Collect CSS stylesheets (manifest CSS items + <link rel="stylesheet"> + inline <style> blocks)
            val cssSources = ArrayList<Pair<String, String>>()
            val loadedCssPaths = HashSet<String>()
            for (item in opf.manifestById.values) {
                if (item.mediaType.equals("text/css", ignoreCase = true) || item.zipPath.endsWith(".css", ignoreCase = true)) {
                    val cssBytes = textEntries[item.zipPath] ?: continue
                    if (loadedCssPaths.add(item.zipPath)) {
                        cssSources += item.zipPath to EpubHtmlParser.decodeHtmlBytes(cssBytes)
                    }
                }
            }
            for (spRef in opf.spine) {
                val item = opf.manifestById[spRef.idref] ?: continue
                val htmlDoc = getParsedHtml(item.zipPath) ?: continue
                collectDocumentStyles(
                    docPath = item.zipPath,
                    root = htmlDoc,
                    loadedCssPaths = loadedCssPaths,
                    textEntries = textEntries,
                    resolveZipPath = ::resolveZipPath,
                    outSources = cssSources,
                )
            }

            val stylesheet = EpubCssEngine.parseStylesheets(cssSources) { basePath, importHref ->
                val resolved = resolveZipPath(basePath, importHref)
                if (resolved != null && loadedCssPaths.add(resolved)) {
                    textEntries[resolved]?.let { EpubHtmlParser.decodeHtmlBytes(it) }
                } else {
                    null
                }
            }

            // Determine which binary images and font files exist in the ZIP so Pass 2 streams them straight to disk
            val imageZipToAssetId = LinkedHashMap<String, String>()
            var coverAssetId: String? = null
            if (coverZipPath != null && coverZipPath in allEntries && isRasterImagePath(coverZipPath, opf.manifestByPath[coverZipPath]?.mediaType)) {
                val id = "cover_" + sanitizeAssetKey(coverZipPath)
                imageZipToAssetId[coverZipPath] = id
                coverAssetId = id
            }

            // Scan all HTML documents in manifest/spine for <img src> and SVG <image href/xlink:href>
            val candidateHtmlPaths = LinkedHashSet<String>()
            for (spRef in opf.spine) {
                opf.manifestById[spRef.idref]?.zipPath?.let { candidateHtmlPaths.add(it) }
            }
            for (item in opf.manifestById.values) {
                if (isHtmlLikeItem(item)) candidateHtmlPaths.add(item.zipPath)
            }

            val inlineDataImages = LinkedHashMap<String, String>() // syntheticKey -> dataUri
            for (docPath in candidateHtmlPaths) {
                val docRoot = getParsedHtml(docPath) ?: continue
                scanImageReferences(
                    docPath = docPath,
                    node = docRoot,
                    opf = opf,
                    allEntries = allEntries,
                    resolveZipPath = ::resolveZipPath,
                    getParsedHtml = ::getParsedHtml,
                    imageZipToAssetId = imageZipToAssetId,
                    inlineDataImages = inlineDataImages,
                )
            }

            // Map @font-face declarations to supported font entries in the archive
            data class PendingFontExtraction(
                val family: String,
                val bold: Boolean,
                val italic: Boolean,
                val zipPath: String,
                val baseAssetKey: String,
            )
            val pendingFonts = ArrayList<PendingFontExtraction>()
            val fontZipPathsNeeded = LinkedHashSet<String>()
            for ((fIdx, decl) in stylesheet.fontFaces.withIndex()) {
                val chosenSource = decl.sources.firstOrNull { src ->
                    val actual = resolveZipPath("", src)
                    actual != null && !actual.endsWith(".woff2", ignoreCase = true) && !actual.endsWith(".svg", ignoreCase = true)
                }?.let { resolveZipPath("", it) } ?: continue

                pendingFonts += PendingFontExtraction(
                    family = decl.family,
                    bold = decl.bold,
                    italic = decl.italic,
                    zipPath = chosenSource,
                    baseAssetKey = "epub_font_${fIdx}_${sanitizeAssetKey(decl.family)}",
                )
                fontZipPathsNeeded += chosenSource
            }

            val extractedAssets = LinkedHashMap<String, String>()
            val extractedFontPathToAsset = LinkedHashMap<String, Pair<String, String>>() // zipPath -> (assetId, savedFilePath)
            val idpfKey = EpubFontHelper.buildIdpfObfuscationKey(opf.uniqueIdentifierValues.ifEmpty { opf.allIdentifierValues })
            val adobeKey = EpubFontHelper.buildAdobeObfuscationKey(opf.allIdentifierValues)

            // Pass 2: stream binary images and de-obfuscated/unwrapped fonts directly from ZipInputStream to disk
            if (imageZipToAssetId.isNotEmpty() || fontZipPathsNeeded.isNotEmpty()) {
                openZipStream().use { zis ->
                    val copyBuf = ByteArray(16 * 1024)
                    while (true) {
                        val entry = zis.nextEntry ?: break
                        if (!entry.isDirectory) {
                            val normPath = OpcPathNormalizer.normalizePosix(
                                EpubCssEngine.urlDecodePath(entry.name.replace('\\', '/')).removePrefix("/"),
                            )
                            val imgAssetId = imageZipToAssetId[normPath]
                            if (imgAssetId != null && !extractedAssets.containsKey(imgAssetId)) {
                                val mime = opf.manifestByPath[normPath]?.mediaType ?: guessImageMime(normPath)
                                val outPair = assetSink.openAssetOutput(imgAssetId, mime)
                                if (outPair != null) {
                                    outPair.second.use { out ->
                                        while (true) {
                                            val n = zis.read(copyBuf)
                                            if (n < 0) break
                                            out.write(copyBuf, 0, n)
                                        }
                                    }
                                    extractedAssets[imgAssetId] = outPair.first
                                }
                            } else if (normPath in fontZipPathsNeeded && !extractedFontPathToAsset.containsKey(normPath)) {
                                val obfMethod = encryptionInfo.obfuscatedFonts[normPath]
                                    ?: encryptionInfo.obfuscatedFonts.entries.firstOrNull { it.key.equals(normPath, ignoreCase = true) }?.value
                                val matchingPending = pendingFonts.first { it.zipPath == normPath }
                                var assignedAssetId = ""
                                val savedFontPath = EpubFontHelper.extractSupportedFontStream(
                                    input = zis,
                                    obfuscation = obfMethod,
                                    idpfKey = idpfKey,
                                    adobeKey = adobeKey,
                                ) { ext ->
                                    assignedAssetId = "${matchingPending.baseAssetKey}.$ext"
                                    val mime = if (ext == "otf") "font/otf" else "font/ttf"
                                    assetSink.openAssetOutput(assignedAssetId, mime)
                                }
                                if (savedFontPath != null && assignedAssetId.isNotEmpty()) {
                                    extractedAssets[assignedAssetId] = savedFontPath
                                    extractedFontPathToAsset[normPath] = assignedAssetId to savedFontPath
                                }
                            }
                        }
                        zis.closeEntry()
                    }
                }
            }

            // Stream-decode any inline data:image/...;base64,... URIs directly to AssetSink
            for ((assetId, dataUri) in inlineDataImages) {
                streamDecodeDataUriImage(assetId, dataUri, assetSink)?.let { saved ->
                    extractedAssets[assetId] = saved
                }
            }

            // Build PublisherBookStyle from successfully extracted embedded fonts & body/heading CSS defaults
            val publisherFontFaces = pendingFonts.mapNotNull { pf ->
                val (assetId, _) = extractedFontPathToAsset[pf.zipPath] ?: return@mapNotNull null
                PublisherFontFace(
                    family = pf.family,
                    assetId = assetId,
                    bold = pf.bold,
                    italic = pf.italic,
                )
            }.distinctBy { "${it.family.lowercase()}|${it.bold}|${it.italic}" }

            val embeddedFamiliesLower = publisherFontFaces.mapTo(HashSet()) { it.family.lowercase() }
            val bodyCssDefaults = stylesheet.computeBodyDefaults(embeddedFamiliesLower)
            val headingDefaultFont = stylesheet.computeHeadingDefaultFont(embeddedFamiliesLower)
            val publisherBookStyle = PublisherBookStyle(
                defaultBodyFontFamily = bodyCssDefaults.fontFamily,
                defaultHeadingFontFamily = headingDefaultFont,
                defaultLineHeightMultiplier = bodyCssDefaults.lineHeightMultiplier,
                defaultFirstLineIndentEm = bodyCssDefaults.firstLineIndentEm,
                defaultTextAlign = bodyCssDefaults.textAlign,
                fontFaces = publisherFontFaces,
            ).takeIf { it.hasCustomTypography || cssSources.isNotEmpty() }

            // Pre-index footnote candidates across all HTML documents (both linear and non-linear)
            val nonLinearSpinePaths = opf.spine.filter { !it.linear }
                .mapNotNull { opf.manifestById[it.idref]?.zipPath }
                .toSet()
            val navDocPath = opf.manifestById.values.firstOrNull { "nav" in it.properties }?.zipPath

            val noteCandidates = LinkedHashMap<String, NoteCandidate>() // "$docPath#$id" -> NoteCandidate
            for (docPath in candidateHtmlPaths) {
                val root = getParsedHtml(docPath) ?: continue
                val isNotesFile = docPath in nonLinearSpinePaths || isLikelyNotesDocumentPath(docPath)
                indexNoteCandidates(
                    docPath = docPath,
                    node = root,
                    isNotesDoc = isNotesFile,
                    insideNotesContainer = false,
                    out = noteCandidates,
                )
            }

            // Traverse linear <spine> documents in reading order
            val primaryBlocks = ArrayList<BlockNode>(256)
            val headingFallbackToc = ArrayList<TocEntry>(32)
            val anchorMap = LinkedHashMap<String, BookLocator>(256)
            val footnotes = LinkedHashMap<String, FootnoteBody>()
            val provisionalFootnoteTitleKeys = HashSet<String>()

            val effectiveSpine = if (opf.spine.isNotEmpty()) {
                opf.spine
            } else {
                opf.manifestById.values.filter { isHtmlLikeItem(it) && "nav" !in it.properties }
                    .map { SpineItemRef(it.id, linear = true) }
            }

            fun materializeFootnote(
                key: String,
                cand: NoteCandidate,
                refLabelHint: String? = null,
            ): String {
                val normalizedHint = normalizeFootnoteRefMarker(refLabelHint)
                footnotes[key]?.let { existing ->
                    if (normalizedHint != null && key in provisionalFootnoteTitleKeys) {
                        footnotes[key] = existing.copy(title = normalizedHint)
                        provisionalFootnoteTitleKeys.remove(key)
                    }
                    return existing.id
                }
                val noteBlocks = ArrayList<BlockNode>(4)
                val ctx = DocConversionContext(
                    docPath = cand.docPath,
                    blocks = noteBlocks,
                    anchorMap = null,
                    headingToc = null,
                    collectingFootnote = true,
                    pendingPageBreak = false,
                    opf = opf,
                    stylesheet = stylesheet,
                    embeddedFamiliesLower = embeddedFamiliesLower,
                    imageZipToAssetId = imageZipToAssetId,
                    inlineDataAssetByUri = inlineDataImages.entries.associate { it.value to it.key },
                    noteCandidates = noteCandidates,
                    resolveZipPath = ::resolveZipPath,
                    getParsedHtml = ::getParsedHtml,
                    onEnsureFootnote = { _, _, _ -> null },
                )
                convertElementToBlocks(cand.element, ancestors = emptyList(), ctx = ctx, stripBacklinks = true)
                if (noteBlocks.isEmpty()) {
                    val fallbackText = stripTrailingBacklinkSymbols(cand.element.plainText().normalizeSpaces())
                    if (fallbackText.isNotEmpty()) {
                        noteBlocks += BlockNode.ParagraphBlock(StyledText(fallbackText), indentFirstLine = false)
                    }
                }
                val firstTitle = noteBlocks.firstOrNull() as? BlockNode.SectionTitleBlock
                val finalBlocks = if (firstTitle != null && noteBlocks.size > 1) noteBlocks.drop(1) else noteBlocks
                val explicitHeading = firstTitle?.plainText?.trim()?.takeIf { it.isNotEmpty() }
                    ?.let { normalizeFootnoteRefMarker(it) ?: it }
                val numericAnchor = extractPureNumericFootnoteId(cand.anchorId)
                val leadingBodyMarker = extractLeadingFootnoteBodyMarker(finalBlocks.firstOrNull()?.plainText)
                    ?: extractLeadingFootnoteBodyMarker(cand.element.plainText())
                    ?: extractLeadingChildAnchorMarker(cand.element)
                val resolvedTitle = explicitHeading
                    ?: numericAnchor
                    ?: normalizedHint
                    ?: leadingBodyMarker
                val displayTitle = if (resolvedTitle != null) {
                    resolvedTitle
                } else {
                    provisionalFootnoteTitleKeys.add(key)
                    (footnotes.size + 1).toString()
                }
                footnotes[key] = FootnoteBody(
                    id = key,
                    title = displayTitle,
                    blocks = finalBlocks,
                )
                return key
            }

            for (spRef in effectiveSpine) {
                if (!spRef.linear) continue
                val item = opf.manifestById[spRef.idref] ?: continue
                // Skip EPUB 3 machine navigation document if author only included it for nav compliance and other chapters exist
                if (item.zipPath == navDocPath && !spRef.linear) continue

                if (isRasterImagePath(item.zipPath, item.mediaType)) {
                    val imgId = imageZipToAssetId[item.zipPath]
                    if (imgId != null && extractedAssets.containsKey(imgId)) {
                        val blkIdx = primaryBlocks.size
                        anchorMap.putIfAbsent(item.zipPath, BookLocator(0, blkIdx, 0))
                        primaryBlocks += BlockNode.ImageBlock(
                            imageId = imgId,
                            caption = null,
                            pageBreakBefore = primaryBlocks.isNotEmpty(),
                        )
                    }
                    continue
                }

                val htmlDoc = getParsedHtml(item.zipPath) ?: continue
                val startBlockCount = primaryBlocks.size
                anchorMap.putIfAbsent(item.zipPath, BookLocator(0, startBlockCount, 0))

                val bodyNode = findFirstElementByTag(htmlDoc, "body") ?: htmlDoc
                val ctx = DocConversionContext(
                    docPath = item.zipPath,
                    blocks = primaryBlocks,
                    anchorMap = anchorMap,
                    headingToc = headingFallbackToc,
                    collectingFootnote = false,
                    pendingPageBreak = primaryBlocks.isNotEmpty(),
                    opf = opf,
                    stylesheet = stylesheet,
                    embeddedFamiliesLower = embeddedFamiliesLower,
                    imageZipToAssetId = imageZipToAssetId,
                    inlineDataAssetByUri = inlineDataImages.entries.associate { it.value to it.key },
                    noteCandidates = noteCandidates,
                    resolveZipPath = ::resolveZipPath,
                    getParsedHtml = ::getParsedHtml,
                    onEnsureFootnote = ::materializeFootnote,
                )
                bodyNode.id?.let { bodyId ->
                    anchorMap["${item.zipPath}#$bodyId"] = BookLocator(0, primaryBlocks.size, 0)
                }
                val rootAncestors = listOf(HtmlNode.Element("body", bodyNode.attrs))
                for (child in bodyNode.children) {
                    when (child) {
                        is HtmlNode.Element -> convertElementToBlocks(child, rootAncestors, ctx, stripBacklinks = false)
                        is HtmlNode.Text -> {
                            val t = child.text.normalizeSpaces()
                            if (t.isNotEmpty()) {
                                ctx.emitBlock(
                                    BlockNode.ParagraphBlock(
                                        content = StyledText(t),
                                        pageBreakBefore = ctx.consumePageBreak(),
                                    ),
                                )
                            }
                        }
                    }
                }
                // Clamp document-start anchor if blocks were added
                if (primaryBlocks.size > startBlockCount) {
                    anchorMap[item.zipPath] = BookLocator(0, startBlockCount, 0)
                }
            }

            // Clamp any anchors recorded right at primaryBlocks.size after trailing elements
            val maxValidBlock = (primaryBlocks.size - 1).coerceAtLeast(0)
            for (entry in anchorMap.entries) {
                if (entry.value.blockIndex > maxValidBlock) {
                    entry.setValue(BookLocator(0, maxValidBlock, 0))
                }
            }

            // Post-pass: resolve pending internal links `epub-internal://docPath#frag` -> INTERNAL_LINK (or FOOTNOTE_REF if target is in non-linear notes)
            for (bIdx in primaryBlocks.indices) {
                primaryBlocks[bIdx] = resolvePendingInternalLinksInBlock(
                    block = primaryBlocks[bIdx],
                    anchorMap = anchorMap,
                    noteCandidates = noteCandidates,
                    materializeFootnote = ::materializeFootnote,
                )
            }
            for (fnEntry in footnotes.entries.toList()) {
                val resolvedFnBlocks = fnEntry.value.blocks.map { blk ->
                    resolvePendingInternalLinksInBlock(
                        block = blk,
                        anchorMap = anchorMap,
                        noteCandidates = noteCandidates,
                        materializeFootnote = ::materializeFootnote,
                    )
                }
                footnotes[fnEntry.key] = fnEntry.value.copy(blocks = resolvedFnBlocks)
            }

            // Build TOC: EPUB 3 Nav -> EPUB 2 NCX -> heading fallback
            val resolvedToc = buildEpubToc(
                opf = opf,
                navDocPath = navDocPath,
                textEntries = textEntries,
                anchorMap = anchorMap,
                headingFallback = headingFallbackToc,
                maxBlockIndex = maxValidBlock,
                resolveZipPath = ::resolveZipPath,
                getParsedHtml = ::getParsedHtml,
            )

            val resolvedCoverAssetId = coverAssetId?.takeIf { extractedAssets.containsKey(it) }
            val finalMetadata = opf.baseMetadata.copy(
                hasCover = resolvedCoverAssetId != null,
                coverAssetId = resolvedCoverAssetId,
            )

            if (finalMetadata.title.isBlank() && primaryBlocks.isEmpty()) {
                return BookParseResult.Error(BookParseError.CorruptOrIncompleteBook("EPUB contains no readable text or chapters"))
            }

            BookParseResult.Success(
                BookDocument(
                    metadata = finalMetadata,
                    bodies = listOf(BookBody(name = null, blocks = primaryBlocks)),
                    toc = resolvedToc,
                    footnotes = footnotes,
                    extractedAssets = extractedAssets,
                    publisherStyle = publisherBookStyle,
                ),
            )
        } catch (t: Throwable) {
            BookParseResult.Error(
                BookParseError.CorruptOrIncompleteBook("Malformed or corrupt EPUB archive: ${t.message}"),
            )
        }
    }

    // ---------- Container & OPF Metadata Parsing ----------

    private fun parseContainerRootfile(xmlBytes: ByteArray): String? {
        return runCatching {
            val parser = newXmlParser(xmlBytes)
            var ev = parser.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG && parser.localTag().equals("rootfile", ignoreCase = true)) {
                    val fullPath = parser.attrIgnoreCase("full-path")?.trim()
                    if (!fullPath.isNullOrEmpty()) return@runCatching fullPath
                }
                ev = parser.next()
            }
            null
        }.getOrNull()
    }

    private fun parseOpf(
        opfPath: String,
        opfBytes: ByteArray,
        resolveZipPath: (basePath: String, rawHref: String) -> String?,
    ): ParsedOpf {
        val parser = newXmlParser(opfBytes)

        data class MetaItem(
            val id: String?,
            val text: String,
            val attrs: Map<String, String>,
        )

        data class Refinement(
            val targetId: String,
            val property: String,
            val scheme: String?,
            val value: String,
        )

        var uniqueIdAttr: String? = null
        val titles = ArrayList<MetaItem>()
        val creators = ArrayList<MetaItem>()
        val contributors = ArrayList<MetaItem>()
        val identifiers = ArrayList<MetaItem>()
        val languages = ArrayList<String>()
        val subjects = ArrayList<String>()
        val descriptions = ArrayList<String>()
        var publisher: String? = null
        var publishYear: String? = null
        var epub2CoverMeta: String? = null
        var calibreSeries: String? = null
        var calibreSeriesIndex: Int? = null
        val collectionMetas = ArrayList<MetaItem>()
        val refinements = ArrayList<Refinement>()

        val manifestById = LinkedHashMap<String, ManifestItem>()
        val manifestByPath = LinkedHashMap<String, ManifestItem>()
        val spine = ArrayList<SpineItemRef>()
        var spineTocId: String? = null
        val guide = ArrayList<GuideRef>()

        var section = ""
        var ev = parser.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.localTag().lowercase()
                    when {
                        tag == "package" -> {
                            uniqueIdAttr = parser.attrIgnoreCase("unique-identifier")?.trim()
                        }
                        tag in setOf("metadata", "manifest", "spine", "guide") -> {
                            section = tag
                            if (tag == "spine") {
                                spineTocId = parser.attrIgnoreCase("toc")?.trim()?.takeIf { it.isNotEmpty() }
                            }
                        }
                        section == "metadata" -> {
                            val attrs = parser.collectAttributes()
                            val elId = attrs["id"]?.trim()?.takeIf { it.isNotEmpty() }
                            when (tag) {
                                "title" -> {
                                    val txt = readSimpleXmlText(parser).normalizeSpaces()
                                    if (txt.isNotEmpty()) titles += MetaItem(elId, txt, attrs)
                                }
                                "creator" -> {
                                    val txt = readSimpleXmlText(parser).normalizeSpaces()
                                    if (txt.isNotEmpty()) creators += MetaItem(elId, txt, attrs)
                                }
                                "contributor" -> {
                                    val txt = readSimpleXmlText(parser).normalizeSpaces()
                                    if (txt.isNotEmpty()) contributors += MetaItem(elId, txt, attrs)
                                }
                                "identifier" -> {
                                    val txt = readSimpleXmlText(parser).trim()
                                    if (txt.isNotEmpty()) identifiers += MetaItem(elId, txt, attrs)
                                }
                                "language" -> {
                                    val txt = readSimpleXmlText(parser).trim()
                                    if (txt.isNotEmpty()) languages += txt
                                }
                                "subject" -> {
                                    val txt = readSimpleXmlText(parser).trim()
                                    if (txt.isNotEmpty()) {
                                        txt.split(',', ';')
                                            .map { it.trim() }
                                            .filter { it.isNotEmpty() }
                                            .forEach { subjects += it }
                                    }
                                }
                                "description" -> {
                                    val rawDesc = readSimpleXmlText(parser).trim()
                                    if (rawDesc.isNotEmpty()) descriptions += cleanHtmlDescription(rawDesc)
                                }
                                "publisher" -> {
                                    val txt = readSimpleXmlText(parser).normalizeSpaces()
                                    if (txt.isNotEmpty() && publisher == null) publisher = txt
                                }
                                "date" -> {
                                    val txt = readSimpleXmlText(parser).trim()
                                    extractFourDigitYear(txt)?.let { yr ->
                                        if (publishYear == null) publishYear = yr
                                    }
                                }
                                "meta" -> {
                                    val metaName = attrs["name"]?.trim()?.lowercase()
                                    val metaContent = attrs["content"]?.trim()
                                    val metaProp = attrs["property"]?.trim()?.lowercase()
                                    val metaRefines = attrs["refines"]?.trim()?.removePrefix("#")
                                    val bodyVal = readSimpleXmlText(parser).trim()

                                    if (metaName != null && metaContent != null) {
                                        when (metaName) {
                                            "cover" -> if (metaContent.isNotEmpty()) epub2CoverMeta = metaContent
                                            "calibre:series" -> if (metaContent.isNotEmpty()) calibreSeries = metaContent
                                            "calibre:series_index" -> {
                                                calibreSeriesIndex = metaContent.toFloatOrNull()?.toInt()
                                            }
                                        }
                                    }
                                    if (metaProp != null) {
                                        val effectiveVal = bodyVal.ifEmpty { metaContent.orEmpty() }
                                        if (metaRefines != null && effectiveVal.isNotEmpty()) {
                                            refinements += Refinement(
                                                targetId = metaRefines,
                                                property = metaProp.substringAfterLast(':'),
                                                scheme = attrs["scheme"]?.trim(),
                                                value = effectiveVal,
                                            )
                                        } else if (metaProp.endsWith("belongs-to-collection") && effectiveVal.isNotEmpty()) {
                                            collectionMetas += MetaItem(elId, effectiveVal, attrs)
                                        }
                                    }
                                }
                            }
                        }
                        section == "manifest" && tag == "item" -> {
                            val id = parser.attrIgnoreCase("id")?.trim().orEmpty()
                            val href = parser.attrIgnoreCase("href")?.trim().orEmpty()
                            val mediaType = parser.attrIgnoreCase("media-type")?.trim().orEmpty()
                            val props = parser.attrIgnoreCase("properties")
                                ?.split(WS_REGEX)
                                ?.filter { it.isNotEmpty() }
                                ?.mapTo(LinkedHashSet()) { it.lowercase() }
                                ?: emptySet()
                            val resolved = if (href.isNotEmpty()) resolveZipPath(opfPath, href) else null
                            if (id.isNotEmpty() && resolved != null) {
                                val item = ManifestItem(id = id, zipPath = resolved, mediaType = mediaType, properties = props)
                                manifestById[id] = item
                                manifestByPath.putIfAbsent(resolved, item)
                            }
                        }
                        section == "spine" && tag == "itemref" -> {
                            val idref = parser.attrIgnoreCase("idref")?.trim().orEmpty()
                            val linearAttr = parser.attrIgnoreCase("linear")?.trim()?.lowercase()
                            if (idref.isNotEmpty()) {
                                spine += SpineItemRef(idref = idref, linear = linearAttr != "no")
                            }
                        }
                        section == "guide" && tag == "reference" -> {
                            val type = parser.attrIgnoreCase("type")?.trim()?.lowercase().orEmpty()
                            val title = parser.attrIgnoreCase("title")?.trim()
                            val href = parser.attrIgnoreCase("href")?.trim().orEmpty()
                            val resolved = if (href.isNotEmpty()) resolveZipPath(opfPath, href) else null
                            if (type.isNotEmpty() && resolved != null) {
                                guide += GuideRef(type = type, title = title, zipPath = resolved)
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val tag = parser.localTag().lowercase()
                    if (tag == section) section = ""
                }
            }
            ev = parser.next()
        }

        fun findRefinement(id: String?, propName: String): String? {
            if (id.isNullOrEmpty()) return null
            return refinements.firstOrNull { it.targetId == id && it.property.equals(propName, ignoreCase = true) }?.value
        }

        // Resolve main title & subtitle
        var mainTitle = ""
        var subtitle: String? = null
        for (t in titles) {
            val tType = (findRefinement(t.id, "title-type") ?: t.attrs["title-type"])?.lowercase()
            if (tType == "subtitle") {
                if (subtitle == null) subtitle = t.text
            } else if (mainTitle.isEmpty() || tType == "main") {
                if (mainTitle.isNotEmpty() && subtitle == null && tType == "main") {
                    // Demote previous unrefined title only if needed
                }
                mainTitle = t.text
            }
        }
        if (mainTitle.isEmpty() && titles.isNotEmpty()) {
            mainTitle = titles.first().text
        }

        // Resolve authors and translators
        val authors = ArrayList<AuthorInfo>()
        val translators = ArrayList<AuthorInfo>()
        fun processPersonList(items: List<MetaItem>, defaultRole: String) {
            for (item in items) {
                val role = (
                    findRefinement(item.id, "role")
                        ?: item.attrs.entries.firstOrNull { it.key.endsWith("role", ignoreCase = true) }?.value
                        ?: defaultRole
                    ).trim().lowercase()
                val fileAs = findRefinement(item.id, "file-as")
                    ?: item.attrs.entries.firstOrNull { it.key.endsWith("file-as", ignoreCase = true) }?.value
                val parsed = parseEpubPerson(item.text, fileAs)
                if (parsed.fullName.isNotEmpty()) {
                    when {
                        role == "trl" || role.contains("translator") -> translators += parsed
                        role == "aut" || role.contains("author") || role.isEmpty() -> authors += parsed
                    }
                }
            }
        }
        processPersonList(creators, defaultRole = "aut")
        processPersonList(contributors, defaultRole = "")

        // Resolve series (EPUB 3 belongs-to-collection or EPUB 2 calibre:series)
        var seriesName = calibreSeries
        var seriesNumber = calibreSeriesIndex
        if (seriesName == null && collectionMetas.isNotEmpty()) {
            val col = collectionMetas.first()
            seriesName = col.text.normalizeSpaces().takeIf { it.isNotEmpty() }
            seriesNumber = findRefinement(col.id, "group-position")?.toFloatOrNull()?.toInt()
        }

        // Resolve identifiers, unique-identifier(s), and ISBN
        val uniqueIds = if (!uniqueIdAttr.isNullOrEmpty()) {
            val wantedIds = uniqueIdAttr.split(WS_REGEX).toSet()
            identifiers.filter { it.id in wantedIds }.map { it.text }
        } else {
            emptyList()
        }
        val docId = uniqueIds.firstOrNull() ?: identifiers.firstOrNull()?.text
        val isbn = identifiers.firstNotNullOfOrNull { extractIsbn(it.text, it.attrs, findRefinement(it.id, "identifier-type")) }

        val lang = languages.firstOrNull()?.let(::normalizeLanguageCode) ?: "en"

        val metadata = BookMetadata(
            documentId = docId,
            format = BookFormat.EPUB,
            title = mainTitle.ifBlank { "Untitled" },
            subtitle = subtitle,
            authors = authors.distinctBy { it.fullName.lowercase() },
            translators = translators.distinctBy { it.fullName.lowercase() },
            seriesName = seriesName,
            seriesNumber = seriesNumber,
            genres = subjects.distinct(),
            annotation = descriptions.joinToString("\n\n").trim(),
            lang = lang,
            publishYear = publishYear,
            publisher = publisher,
            isbn = isbn,
        )

        return ParsedOpf(
            opfPath = opfPath,
            uniqueIdentifierValues = uniqueIds,
            allIdentifierValues = identifiers.map { it.text },
            baseMetadata = metadata,
            epub2CoverMetaToken = epub2CoverMeta,
            spineTocId = spineTocId,
            manifestById = manifestById,
            manifestByPath = manifestByPath,
            spine = spine,
            guide = guide,
        )
    }

    // ---------- Cover & Asset Discovery ----------

    private fun resolveCoverImageZipPath(
        opf: ParsedOpf,
        allEntries: Set<String>,
        resolveZipPath: (basePath: String, rawHref: String) -> String?,
        getParsedHtml: (String) -> HtmlNode.Element?,
    ): String? {
        fun unwrapToRasterImage(zipPath: String): String? {
            val item = opf.manifestByPath[zipPath]
            if (isRasterImagePath(zipPath, item?.mediaType)) return zipPath
            val doc = getParsedHtml(zipPath) ?: return null
            val firstImgHref = findFirstImageHrefInNode(doc) ?: return null
            val target = resolveZipPath(zipPath, firstImgHref) ?: return null
            return target.takeIf { isRasterImagePath(it, opf.manifestByPath[it]?.mediaType) }
        }

        // 1. EPUB 3 manifest properties="cover-image"
        opf.manifestById.values.firstOrNull { "cover-image" in it.properties }?.let { item ->
            unwrapToRasterImage(item.zipPath)?.let { return it }
        }

        // 2. EPUB 2 <meta name="cover" content="..."/>
        opf.epub2CoverMetaToken?.let { token ->
            opf.manifestById[token]?.let { item ->
                unwrapToRasterImage(item.zipPath)?.let { return it }
            }
            resolveZipPath(opf.opfPath, token)?.let { directPath ->
                unwrapToRasterImage(directPath)?.let { return it }
            }
        }

        // 3. <guide><reference type="cover" href="..."/></guide>
        opf.guide.firstOrNull { it.type == "cover" || it.type.startsWith("cover.") }?.let { gRef ->
            unwrapToRasterImage(gRef.zipPath)?.let { return it }
        }

        // 4. Heuristic manifest raster image named "cover"
        opf.manifestById.values.firstOrNull { item ->
            isRasterImagePath(item.zipPath, item.mediaType) && (
                item.id.equals("cover", ignoreCase = true) ||
                    item.id.equals("cover-image", ignoreCase = true) ||
                    item.zipPath.substringAfterLast('/').substringBeforeLast('.').equals("cover", ignoreCase = true)
                )
        }?.let { return it.zipPath }

        return allEntries.firstOrNull { path ->
            isRasterImagePath(path, null) &&
                path.substringAfterLast('/').substringBeforeLast('.').equals("cover", ignoreCase = true)
        }
    }

    private fun collectDocumentStyles(
        docPath: String,
        root: HtmlNode.Element,
        loadedCssPaths: MutableSet<String>,
        textEntries: Map<String, ByteArray>,
        resolveZipPath: (String, String) -> String?,
        outSources: MutableList<Pair<String, String>>,
    ) {
        fun walk(node: HtmlNode) {
            if (node is HtmlNode.Element) {
                if (node.tag == "link") {
                    val rel = node.attr("rel")?.lowercase().orEmpty()
                    val type = node.attr("type")?.lowercase().orEmpty()
                    val href = node.attr("href")
                    if (!href.isNullOrBlank() && (rel.contains("stylesheet") || type == "text/css" || href.endsWith(".css", true))) {
                        val cssPath = resolveZipPath(docPath, href)
                        if (cssPath != null && loadedCssPaths.add(cssPath)) {
                            textEntries[cssPath]?.let { bytes ->
                                outSources += cssPath to EpubHtmlParser.decodeHtmlBytes(bytes)
                            }
                        }
                    }
                } else if (node.tag == "style") {
                    val inlineCss = node.children.filterIsInstance<HtmlNode.Text>().joinToString("\n") { it.text }.trim()
                    if (inlineCss.isNotEmpty()) {
                        outSources += docPath to inlineCss
                    }
                }
                for (child in node.children) walk(child)
            }
        }
        walk(root)
    }

    private fun scanImageReferences(
        docPath: String,
        node: HtmlNode,
        opf: ParsedOpf,
        allEntries: Set<String>,
        resolveZipPath: (String, String) -> String?,
        getParsedHtml: (String) -> HtmlNode.Element?,
        imageZipToAssetId: MutableMap<String, String>,
        inlineDataImages: MutableMap<String, String>,
    ) {
        if (node !is HtmlNode.Element) return
        val rawSrc = when (node.tag) {
            "img" -> node.attr("src")
            "image" -> node.attr("href") ?: node.attr("xlink:href")
            else -> null
        }?.trim()

        if (!rawSrc.isNullOrEmpty()) {
            if (rawSrc.startsWith("data:image/", ignoreCase = true) && rawSrc.contains(";base64,", ignoreCase = true)) {
                inlineDataImages.values.firstOrNull { it == rawSrc } ?: run {
                    val id = "data_img_${inlineDataImages.size + 1}"
                    inlineDataImages[id] = rawSrc
                }
            } else {
                val resolved = resolveZipPath(docPath, rawSrc)
                if (resolved != null && resolved in allEntries) {
                    if (isRasterImagePath(resolved, opf.manifestByPath[resolved]?.mediaType)) {
                        imageZipToAssetId.getOrPut(resolved) { "img_" + sanitizeAssetKey(resolved) }
                    } else if (resolved.endsWith(".svg", ignoreCase = true)) {
                        // Unwrap SVG wrapper that embeds a raster <image>
                        val svgRoot = getParsedHtml(resolved)
                        val innerHref = svgRoot?.let(::findFirstImageHrefInNode)
                        val innerResolved = innerHref?.let { resolveZipPath(resolved, it) }
                        if (innerResolved != null && isRasterImagePath(innerResolved, opf.manifestByPath[innerResolved]?.mediaType)) {
                            imageZipToAssetId.getOrPut(innerResolved) { "img_" + sanitizeAssetKey(innerResolved) }
                        }
                    }
                }
            }
        }
        for (child in node.children) {
            scanImageReferences(docPath, child, opf, allEntries, resolveZipPath, getParsedHtml, imageZipToAssetId, inlineDataImages)
        }
    }

    // ---------- Footnote Pre-Indexing & HTML -> BlockNode Conversion ----------

    private fun indexNoteCandidates(
        docPath: String,
        node: HtmlNode,
        isNotesDoc: Boolean,
        insideNotesContainer: Boolean,
        out: MutableMap<String, NoteCandidate>,
    ) {
        if (node !is HtmlNode.Element) return
        if (node.tag in IGNORED_CONTENT_TAGS) return

        val epubTypes = node.epubTypes
        val classes = node.classes
        val isExplicitNote = epubTypes.any { it in EXPLICIT_NOTE_BODY_TYPES }
        val isNotesContainerNow = insideNotesContainer ||
            epubTypes.any { it in NOTES_CONTAINER_TYPES } ||
            classes.any { it in NOTES_CONTAINER_CLASSES } ||
            node.id?.lowercase()?.let { it == "footnotes" || it == "endnotes" || it == "notes" } == true

        val elId = node.id
        if (
            !elId.isNullOrEmpty() &&
            node.tag !in setOf("html", "head", "body", "a", "span", "sup", "sub") &&
            (isExplicitNote || (!isCalloutElement(node) && !isFormulaElement(node)))
        ) {
            val hasBacklink = containsBacklinkAnchor(node)
            if (isExplicitNote || isNotesDoc || insideNotesContainer || hasBacklink || looksLikeNoteId(elId)) {
                val key = "$docPath#$elId"
                out.putIfAbsent(
                    key,
                    NoteCandidate(
                        key = key,
                        docPath = docPath,
                        anchorId = elId,
                        element = node,
                        isExplicitEpub3Note = isExplicitNote,
                        isFromNonLinearOrNotesDoc = isNotesDoc || insideNotesContainer,
                        hasBacklink = hasBacklink,
                    ),
                )
            }
        } else if (!elId.isNullOrEmpty() && node.tag == "a" && (isNotesDoc || insideNotesContainer)) {
            // Legacy EPUB 2 pattern: <p><a id="n1" href="ch1.xhtml#r1">[1]</a> Note text...</p>
            // We handle parent <p> via child anchor ID lookup below!
        }

        // Handle legacy EPUB 2 `<p><a id="note_1"/>Text...</p>` where the ID sits on an inline `<a>`/`<span>` inside `<p>`/`<li>`/`<div>`
        if (node.tag in setOf("p", "li", "div", "dd") && elId.isNullOrEmpty()) {
            val leadingAnchorId = findLeadingChildAnchorId(node)
            if (leadingAnchorId != null) {
                val hasBacklink = containsBacklinkAnchor(node)
                if (isNotesDoc || insideNotesContainer || hasBacklink || looksLikeNoteId(leadingAnchorId)) {
                    val key = "$docPath#$leadingAnchorId"
                    out.putIfAbsent(
                        key,
                        NoteCandidate(
                            key = key,
                            docPath = docPath,
                            anchorId = leadingAnchorId,
                            element = node,
                            isExplicitEpub3Note = false,
                            isFromNonLinearOrNotesDoc = isNotesDoc || insideNotesContainer,
                            hasBacklink = hasBacklink,
                        ),
                    )
                }
            }
        }

        for (child in node.children) {
            indexNoteCandidates(docPath, child, isNotesDoc, isNotesContainerNow, out)
        }
    }

    private class DocConversionContext(
        val docPath: String,
        val blocks: MutableList<BlockNode>,
        val anchorMap: MutableMap<String, BookLocator>?,
        val headingToc: MutableList<TocEntry>?,
        val collectingFootnote: Boolean,
        var pendingPageBreak: Boolean,
        val opf: ParsedOpf,
        val stylesheet: EpubCssStylesheet,
        val embeddedFamiliesLower: Set<String>,
        val imageZipToAssetId: Map<String, String>,
        val inlineDataAssetByUri: Map<String, String>,
        val noteCandidates: Map<String, NoteCandidate>,
        val resolveZipPath: (String, String) -> String?,
        val getParsedHtml: (String) -> HtmlNode.Element?,
        val onEnsureFootnote: (String, NoteCandidate, String?) -> String?,
    ) {
        fun consumePageBreak(extraCssBreak: Boolean = false): Boolean {
            val brk = (pendingPageBreak || extraCssBreak) && blocks.isNotEmpty()
            pendingPageBreak = false
            return brk
        }

        fun recordAnchor(id: String?, blockIndex: Int = blocks.size, charOffset: Int = 0) {
            if (anchorMap == null || id.isNullOrBlank()) return
            anchorMap.putIfAbsent("$docPath#$id", BookLocator(0, blockIndex, charOffset))
        }

        fun emitBlock(block: BlockNode) {
            blocks.add(block)
        }
    }

    private fun convertElementToBlocks(
        el: HtmlNode.Element,
        ancestors: List<HtmlNode.Element>,
        ctx: DocConversionContext,
        stripBacklinks: Boolean,
    ) {
        if (el.tag in IGNORED_CONTENT_TAGS) return
        if (el.attr("hidden") != null) return

        // Skip inline EPUB 3 <aside epub:type="footnote"> from main body flow (already harvested into FootnoteBottomSheet!)
        if (!ctx.collectingFootnote && (el.tag == "aside" || el.epubTypes.any { it == "footnote" || it == "doc-footnote" })) {
            if (el.epubTypes.any { it in EXPLICIT_NOTE_BODY_TYPES }) {
                val id = el.id
                if (id != null) {
                    val key = "${ctx.docPath}#$id"
                    ctx.noteCandidates[key]?.let { ctx.onEnsureFootnote(key, it, null) }
                }
                return
            }
        }

        val computed = ctx.stylesheet.computeForElement(el, ancestors)
        if (computed.displayNone) return
        if (computed.pageBreakBefore && ctx.blocks.isNotEmpty()) {
            ctx.pendingPageBreak = true
        }

        ctx.recordAnchor(el.id)
        val nextAncestors = ancestors + el

        when (el.tag) {
            "h1", "h2", "h3", "h4", "h5", "h6" -> {
                val depth = (el.tag[1] - '1').coerceIn(0, 5)
                val inlineImages = ArrayList<String>(1)
                val styled = collectInlineStyledText(el, nextAncestors, ctx, stripBacklinks, inlineImages)
                if (styled.text.isNotBlank()) {
                    val blockIdx = ctx.blocks.size
                    ctx.recordAnchor(el.id, blockIdx, 0)
                    val inBlockquote = ancestors.any { it.tag == "blockquote" }
                    val typoOverride = computed.toBlockTypographyOverride(ctx.embeddedFamiliesLower)
                    if (inBlockquote) {
                        ctx.emitBlock(
                            BlockNode.SubtitleBlock(
                                content = styled,
                                inCite = true,
                                pageBreakBefore = ctx.consumePageBreak(),
                                publisherStyle = typoOverride,
                            ),
                        )
                    } else {
                        ctx.emitBlock(
                            BlockNode.SectionTitleBlock(
                                sectionId = el.id,
                                depth = depth,
                                content = styled,
                                pageBreakBefore = ctx.consumePageBreak(),
                                pageBreakAfter = false,
                                publisherStyle = typoOverride,
                            ),
                        )
                        if (ctx.headingToc != null && depth <= 2) {
                            ctx.headingToc += TocEntry(
                                id = el.id,
                                title = styled.text.replace('\n', ' ').normalizeSpaces(),
                                depth = depth,
                                locator = BookLocator(0, blockIdx, 0),
                            )
                        }
                    }
                }
                for (imgId in inlineImages) {
                    ctx.emitBlock(BlockNode.ImageBlock(imgId, caption = null, pageBreakBefore = ctx.consumePageBreak()))
                }
            }

            "p" -> {
                emitParagraphOrFigureFromElement(el, nextAncestors, computed, ctx, stripBacklinks)
            }

            "pre" -> {
                val codeLines = extractPreformattedStyledLines(el)
                for ((lineIdx, lineStyled) in codeLines.withIndex()) {
                    ctx.emitBlock(
                        BlockNode.ParagraphBlock(
                            content = lineStyled,
                            indentFirstLine = false,
                            isCodeBlockLine = true,
                            startsNewCodeBlock = lineIdx == 0,
                            pageBreakBefore = ctx.consumePageBreak(),
                        ),
                    )
                }
            }

            "blockquote" -> {
                when {
                    isCalloutElement(el) -> emitCalloutElement(el, nextAncestors, computed, ctx, stripBacklinks)
                    isFormulaElement(el) -> emitFormulaElement(el, nextAncestors, computed, ctx, stripBacklinks)
                    isEpigraphElement(el) -> emitEpigraphElement(el, nextAncestors, ctx, stripBacklinks)
                    else -> emitBlockquoteElement(el, nextAncestors, computed, ctx, stripBacklinks)
                }
            }

            "ul", "ol" -> {
                val ordered = el.tag == "ol"
                val items = ArrayList<StyledText>()
                for (child in el.children) {
                    if (child is HtmlNode.Element && child.tag == "li") {
                        val liBlockIdx = ctx.blocks.size
                        ctx.recordAnchor(child.id, liBlockIdx, 0)
                        val itemStyled = collectInlineStyledText(
                            rootEl = child,
                            ancestors = nextAncestors + child,
                            ctx = ctx,
                            stripBacklinks = stripBacklinks,
                            inlineImagesOut = null,
                        )
                        if (itemStyled.text.isNotBlank()) {
                            items += itemStyled
                        }
                    }
                }
                if (items.isNotEmpty()) {
                    ctx.emitBlock(
                        BlockNode.ListBlock(
                            ordered = ordered,
                            items = items,
                            pageBreakBefore = ctx.consumePageBreak(),
                        ),
                    )
                }
            }

            "dl" -> {
                for (child in el.children) {
                    if (child is HtmlNode.Element && (child.tag == "dt" || child.tag == "dd")) {
                        ctx.recordAnchor(child.id)
                        val childAnc = nextAncestors + child
                        val styled = collectInlineStyledText(child, childAnc, ctx, stripBacklinks, null)
                        if (styled.text.isNotBlank()) {
                            val finalStyled = if (child.tag == "dt") {
                                styled.copy(spans = styled.spans + InlineSpan(0, styled.text.length, SpanStyleType.BOLD))
                            } else {
                                styled
                            }
                            ctx.emitBlock(
                                BlockNode.ParagraphBlock(
                                    content = finalStyled,
                                    indentFirstLine = child.tag == "dd",
                                    pageBreakBefore = ctx.consumePageBreak(),
                                ),
                            )
                        }
                    }
                }
            }

            "table" -> {
                parseHtmlTable(el, nextAncestors, ctx, stripBacklinks)?.let { tableBlock ->
                    ctx.emitBlock(tableBlock.copy(pageBreakBefore = ctx.consumePageBreak()))
                }
            }

            "figure" -> {
                val imgAssetId = findFirstResolvedImageAssetId(el, ctx)
                val figCapEl = findFirstElementByTag(el, "figcaption")
                val caption = figCapEl?.plainText()?.normalizeSpaces()?.takeIf { it.isNotEmpty() }
                if (imgAssetId != null) {
                    ctx.emitBlock(
                        BlockNode.ImageBlock(
                            imageId = imgAssetId,
                            caption = caption,
                            pageBreakBefore = ctx.consumePageBreak(),
                        ),
                    )
                } else {
                    recurseContainerChildren(el, nextAncestors, computed, ctx, stripBacklinks)
                }
            }

            "img", "image", "svg" -> {
                val assetId = resolveSingleImageElementAssetId(el, ctx)
                if (assetId != null) {
                    val alt = el.attr("alt")?.normalizeSpaces()?.takeIf { it.isNotEmpty() && !it.equals("image", true) && !it.equals("cover", true) }
                    ctx.emitBlock(
                        BlockNode.ImageBlock(
                            imageId = assetId,
                            caption = null,
                            pageBreakBefore = ctx.consumePageBreak(),
                        ),
                    )
                    if (alt != null && el.tag == "svg") {
                        // Caption already optional; keep clean raster image without noisy alt duplication
                    }
                } else if (el.tag == "svg") {
                    // Pure vector SVG (e.g. text title banner): salvage any <text> nodes if present
                    val svgText = collectSvgTextElements(el).normalizeSpaces()
                    if (svgText.isNotEmpty()) {
                        ctx.emitBlock(
                            BlockNode.ParagraphBlock(
                                content = StyledText(svgText),
                                indentFirstLine = false,
                                pageBreakBefore = ctx.consumePageBreak(),
                                publisherStyle = BlockTypographyOverride(textAlign = BlockTextAlignment.CENTER),
                            ),
                        )
                    }
                }
            }

            "hr" -> {
                ctx.emitBlock(BlockNode.EmptyLineBlock)
            }

            "br" -> {
                if (ctx.blocks.isNotEmpty() && ctx.blocks.last() !is BlockNode.EmptyLineBlock) {
                    ctx.emitBlock(BlockNode.EmptyLineBlock)
                }
            }

            else -> {
                when {
                    isCalloutElement(el) -> emitCalloutElement(el, nextAncestors, computed, ctx, stripBacklinks)
                    isFormulaElement(el) -> emitFormulaElement(el, nextAncestors, computed, ctx, stripBacklinks)
                    isEpigraphElement(el) -> emitEpigraphElement(el, nextAncestors, ctx, stripBacklinks)
                    isPoemElement(el) -> emitPoemElement(el, nextAncestors, ctx, stripBacklinks)
                    else -> recurseContainerChildren(el, nextAncestors, computed, ctx, stripBacklinks)
                }
            }
        }
    }

    private fun recurseContainerChildren(
        container: HtmlNode.Element,
        ancestorsWithContainer: List<HtmlNode.Element>,
        containerComputed: ComputedElementStyle,
        ctx: DocConversionContext,
        stripBacklinks: Boolean,
    ) {
        val hasBlockChildren = container.children.any { it is HtmlNode.Element && it.tag in BLOCK_CONTAINER_TAGS }
        if (!hasBlockChildren) {
            emitParagraphOrFigureFromElement(container, ancestorsWithContainer, containerComputed, ctx, stripBacklinks)
            return
        }

        // Mixed inline + block children inside a <div>/<section>
        val inlineRun = ArrayList<HtmlNode>()
        fun flushInlineRun() {
            if (inlineRun.isEmpty()) return
            val synthetic = HtmlNode.Element("span", emptyMap(), inlineRun.toMutableList())
            inlineRun.clear()
            emitParagraphOrFigureFromElement(synthetic, ancestorsWithContainer, containerComputed, ctx, stripBacklinks)
        }

        for (child in container.children) {
            if (child is HtmlNode.Element && child.tag in BLOCK_CONTAINER_TAGS) {
                flushInlineRun()
                convertElementToBlocks(child, ancestorsWithContainer, ctx, stripBacklinks)
            } else {
                inlineRun.add(child)
            }
        }
        flushInlineRun()
    }

    private fun emitParagraphOrFigureFromElement(
        el: HtmlNode.Element,
        ancestorsWithEl: List<HtmlNode.Element>,
        computed: ComputedElementStyle,
        ctx: DocConversionContext,
        stripBacklinks: Boolean,
    ) {
        val inlineImages = ArrayList<String>(1)
        val styled = collectInlineStyledText(el, ancestorsWithEl, ctx, stripBacklinks, inlineImages)
        if (styled.text.isNotBlank()) {
            val typoOverride = computed.toBlockTypographyOverride(ctx.embeddedFamiliesLower)
            val firstChar = styled.text.first()
            val isBullet = firstChar == '•' || firstChar == '▪' || firstChar == '◦'
            ctx.emitBlock(
                BlockNode.ParagraphBlock(
                    content = styled,
                    indentFirstLine = true,
                    isCodeBlockLine = computed.monospace,
                    isBulletItem = isBullet,
                    pageBreakBefore = ctx.consumePageBreak(),
                    publisherStyle = typoOverride,
                ),
            )
        }
        for (imgId in inlineImages) {
            ctx.emitBlock(
                BlockNode.ImageBlock(
                    imageId = imgId,
                    caption = null,
                    pageBreakBefore = ctx.consumePageBreak(),
                ),
            )
        }
    }

    private fun emitEpigraphElement(
        el: HtmlNode.Element,
        ancestorsWithEl: List<HtmlNode.Element>,
        ctx: DocConversionContext,
        stripBacklinks: Boolean,
    ) {
        val paras = ArrayList<StyledText>()
        var author: StyledText? = null
        val subElements = el.children.filterIsInstance<HtmlNode.Element>()
        if (subElements.any { it.tag in setOf("p", "div", "blockquote", "cite", "footer") }) {
            for (child in el.children) {
                if (child is HtmlNode.Element) {
                    val isAuthorChild = child.tag == "cite" ||
                        child.tag == "footer" ||
                        child.classes.any { it.contains("author") || it.contains("attrib") || it.contains("sign") }
                    val st = collectInlineStyledText(child, ancestorsWithEl + child, ctx, stripBacklinks, null)
                    if (st.text.isNotBlank()) {
                        if (isAuthorChild) author = st else paras += st
                    }
                }
            }
        } else {
            val st = collectInlineStyledText(el, ancestorsWithEl, ctx, stripBacklinks, null)
            if (st.text.isNotBlank()) paras += st
        }
        val normAuthor = author?.let(EpigraphMetrics::normalizeAuthor)
        if (paras.isNotEmpty() || normAuthor != null) {
            ctx.emitBlock(
                BlockNode.EpigraphBlock(
                    paragraphs = paras,
                    author = normAuthor,
                    pageBreakBefore = ctx.consumePageBreak(),
                ),
            )
        }
    }

    private fun emitCalloutElement(
        el: HtmlNode.Element,
        ancestorsWithEl: List<HtmlNode.Element>,
        computed: ComputedElementStyle,
        ctx: DocConversionContext,
        stripBacklinks: Boolean,
    ) {
        val targetBlockIdx = ctx.blocks.size
        ctx.recordAnchor(el.id, targetBlockIdx, 0)
        val inlineImages = ArrayList<String>(1)
        var kicker: StyledText? = null
        val paras = ArrayList<StyledText>()

        val hasChildBlocks = el.children.any { child ->
            child is HtmlNode.Element && child.tag in setOf(
                "p", "div", "header", "h1", "h2", "h3", "h4", "h5", "h6", "ul", "ol", "blockquote",
            )
        }
        if (hasChildBlocks) {
            for (child in el.children) {
                when (child) {
                    is HtmlNode.Element -> {
                        child.id?.let { ctx.recordAnchor(it, targetBlockIdx, 0) }
                        if (kicker == null && paras.isEmpty() && isCalloutKickerChild(child)) {
                            val st = collectInlineStyledText(child, ancestorsWithEl + child, ctx, stripBacklinks, inlineImages)
                            if (st.text.isNotBlank()) {
                                kicker = CalloutMetrics.uppercaseKicker(st)
                            }
                        } else if (child.tag == "ul" || child.tag == "ol") {
                            val ordered = child.tag == "ol"
                            var itemNum = 1
                            for (li in child.children) {
                                if (li is HtmlNode.Element && li.tag == "li") {
                                    val liStyled = collectInlineStyledText(
                                        rootEl = li,
                                        ancestors = ancestorsWithEl + child + li,
                                        ctx = ctx,
                                        stripBacklinks = stripBacklinks,
                                        inlineImagesOut = inlineImages,
                                    )
                                    if (liStyled.text.isNotBlank()) {
                                        val prefix = if (ordered) "${itemNum++}. " else "• "
                                        val shifted = liStyled.spans.map { sp ->
                                            sp.copy(start = sp.start + prefix.length, end = sp.end + prefix.length)
                                        }
                                        paras += StyledText(prefix + liStyled.text, shifted)
                                    }
                                }
                            }
                        } else {
                            val st = collectInlineStyledText(child, ancestorsWithEl + child, ctx, stripBacklinks, inlineImages)
                            if (st.text.isNotBlank()) {
                                paras += st
                            }
                        }
                    }
                    is HtmlNode.Text -> {
                        val t = child.text.normalizeSpaces()
                        if (t.isNotEmpty()) paras += StyledText(t)
                    }
                }
            }
        } else {
            val st = collectInlineStyledText(el, ancestorsWithEl, ctx, stripBacklinks, inlineImages)
            if (st.text.isNotBlank()) paras += st
        }

        if (kicker != null || paras.isNotEmpty()) {
            ctx.emitBlock(
                BlockNode.CalloutBlock(
                    kicker = kicker,
                    paragraphs = paras,
                    pageBreakBefore = ctx.consumePageBreak(),
                    publisherStyle = computed.toBlockTypographyOverride(ctx.embeddedFamiliesLower),
                ),
            )
        }
        for (imgId in inlineImages) {
            ctx.emitBlock(BlockNode.ImageBlock(imgId, caption = null, pageBreakBefore = ctx.consumePageBreak()))
        }
    }

    private fun emitFormulaElement(
        el: HtmlNode.Element,
        ancestorsWithEl: List<HtmlNode.Element>,
        computed: ComputedElementStyle,
        ctx: DocConversionContext,
        stripBacklinks: Boolean,
    ) {
        val targetBlockIdx = ctx.blocks.size
        ctx.recordAnchor(el.id, targetBlockIdx, 0)
        val inlineImages = ArrayList<String>(1)
        val paras = ArrayList<StyledText>()

        val hasChildBlocks = el.children.any { child ->
            child is HtmlNode.Element && child.tag in setOf("p", "div", "blockquote", "ul", "ol")
        }
        if (hasChildBlocks) {
            for (child in el.children) {
                when (child) {
                    is HtmlNode.Element -> {
                        child.id?.let { ctx.recordAnchor(it, targetBlockIdx, 0) }
                        val st = collectInlineStyledText(child, ancestorsWithEl + child, ctx, stripBacklinks, inlineImages)
                        if (st.text.isNotBlank()) paras += st
                    }
                    is HtmlNode.Text -> {
                        val t = child.text.normalizeSpaces()
                        if (t.isNotEmpty()) paras += StyledText(t)
                    }
                }
            }
        } else {
            val st = collectInlineStyledText(el, ancestorsWithEl, ctx, stripBacklinks, inlineImages)
            if (st.text.isNotBlank()) paras += st
        }

        if (paras.isNotEmpty()) {
            ctx.emitBlock(
                BlockNode.FormulaBlock(
                    paragraphs = paras,
                    pageBreakBefore = ctx.consumePageBreak(),
                    publisherStyle = computed.toBlockTypographyOverride(ctx.embeddedFamiliesLower),
                ),
            )
        }
        for (imgId in inlineImages) {
            ctx.emitBlock(BlockNode.ImageBlock(imgId, caption = null, pageBreakBefore = ctx.consumePageBreak()))
        }
    }

    private fun emitBlockquoteElement(
        el: HtmlNode.Element,
        ancestorsWithEl: List<HtmlNode.Element>,
        computed: ComputedElementStyle,
        ctx: DocConversionContext,
        stripBacklinks: Boolean,
    ) {
        val paras = ArrayList<StyledText>()
        var author: StyledText? = null
        val hasChildBlocks = el.children.any { it is HtmlNode.Element && it.tag in setOf("p", "div", "footer", "cite") }
        if (hasChildBlocks) {
            for (child in el.children) {
                if (child is HtmlNode.Element) {
                    val isAuthorChild = child.tag == "footer" ||
                        (child.tag == "cite" && child === el.children.filterIsInstance<HtmlNode.Element>().lastOrNull())
                    val st = collectInlineStyledText(child, ancestorsWithEl + child, ctx, stripBacklinks, null)
                    if (st.text.isNotBlank()) {
                        if (isAuthorChild) author = st else paras += st
                    }
                }
            }
        } else {
            val st = collectInlineStyledText(el, ancestorsWithEl, ctx, stripBacklinks, null)
            if (st.text.isNotBlank()) paras += st
        }
        if (paras.isNotEmpty()) {
            ctx.emitBlock(
                BlockNode.QuoteBlock(
                    paragraphs = paras,
                    author = author,
                    pageBreakBefore = ctx.consumePageBreak(),
                    publisherStyle = computed.toBlockTypographyOverride(ctx.embeddedFamiliesLower),
                ),
            )
        }
    }

    private fun emitPoemElement(
        el: HtmlNode.Element,
        ancestorsWithEl: List<HtmlNode.Element>,
        ctx: DocConversionContext,
        stripBacklinks: Boolean,
    ) {
        val stanzas = ArrayList<PoemStanza>()
        val currentVerses = ArrayList<StyledText>()
        for (child in el.children) {
            if (child is HtmlNode.Element) {
                val isStanzaGroup = child.classes.any { it.contains("stanza") } || child.tag == "div" || child.tag == "p"
                if (isStanzaGroup && child.children.any { it is HtmlNode.Element && (it.tag == "p" || it.tag == "span" && it.classes.any { c -> c.contains("line") || c.contains("verse") }) }) {
                    if (currentVerses.isNotEmpty()) {
                        stanzas += PoemStanza(currentVerses.toList())
                        currentVerses.clear()
                    }
                    val verses = child.children.filterIsInstance<HtmlNode.Element>()
                        .map { collectInlineStyledText(it, ancestorsWithEl + child + it, ctx, stripBacklinks, null) }
                        .filter { it.text.isNotBlank() }
                    if (verses.isNotEmpty()) stanzas += PoemStanza(verses)
                } else {
                    val st = collectInlineStyledText(child, ancestorsWithEl + child, ctx, stripBacklinks, null)
                    if (st.text.isNotBlank()) {
                        if (st.text.contains('\n')) {
                            val splitLines = splitStyledByNewline(st)
                            if (splitLines.isNotEmpty()) stanzas += PoemStanza(splitLines)
                        } else {
                            currentVerses += st
                        }
                    }
                }
            }
        }
        if (currentVerses.isNotEmpty()) stanzas += PoemStanza(currentVerses)
        if (stanzas.isNotEmpty()) {
            ctx.emitBlock(BlockNode.PoemBlock(stanzas = stanzas, pageBreakBefore = ctx.consumePageBreak()))
        }
    }

    private fun parseHtmlTable(
        tableEl: HtmlNode.Element,
        ancestorsWithTable: List<HtmlNode.Element>,
        ctx: DocConversionContext,
        stripBacklinks: Boolean,
    ): BlockNode.TableBlock? {
        val rows = ArrayList<TableRow>()
        fun collectRows(node: HtmlNode.Element, inThead: Boolean) {
            for (child in node.children) {
                if (child is HtmlNode.Element) {
                    when (child.tag) {
                        "thead" -> collectRows(child, inThead = true)
                        "tbody", "tfoot" -> collectRows(child, inThead = false)
                        "tr" -> {
                            val cells = ArrayList<TableCell>()
                            for (cellNode in child.children) {
                                if (cellNode is HtmlNode.Element && (cellNode.tag == "th" || cellNode.tag == "td")) {
                                    val isHdr = inThead || cellNode.tag == "th"
                                    val cellStyled = collectInlineStyledText(
                                        rootEl = cellNode,
                                        ancestors = ancestorsWithTable + child + cellNode,
                                        ctx = ctx,
                                        stripBacklinks = stripBacklinks,
                                        inlineImagesOut = null,
                                    )
                                    cells += TableCell(cellStyled, isHeader = isHdr)
                                }
                            }
                            if (cells.isNotEmpty()) rows += TableRow(cells)
                        }
                    }
                }
            }
        }
        collectRows(tableEl, inThead = false)
        return if (rows.isNotEmpty()) BlockNode.TableBlock(rows = rows) else null
    }

    // ---------- Inline Span & Link / Footnote Collector ----------

    private data class RawSpanMark(
        val start: Int,
        val end: Int,
        val type: SpanStyleType,
        val targetId: String? = null,
    )

    private fun collectInlineStyledText(
        rootEl: HtmlNode.Element,
        ancestors: List<HtmlNode.Element>,
        ctx: DocConversionContext,
        stripBacklinks: Boolean,
        inlineImagesOut: MutableList<String>?,
    ): StyledText {
        val sb = StringBuilder()
        val marks = ArrayList<RawSpanMark>(4)
        val targetBlockIdx = ctx.blocks.size

        fun appendCollapsedText(raw: String, uppercase: Boolean) {
            val source = if (uppercase) raw.uppercase() else raw
            for (c in source) {
                if (c == '\r' || c == '\n' || c == '\t' || c == ' ') {
                    if (sb.isNotEmpty() && sb.last() != ' ' && sb.last() != '\n') {
                        sb.append(' ')
                    }
                } else {
                    sb.append(c)
                }
            }
        }

        fun walkInline(node: HtmlNode, chain: List<HtmlNode.Element>, inheritedUppercase: Boolean) {
            when (node) {
                is HtmlNode.Text -> appendCollapsedText(node.text, inheritedUppercase)
                is HtmlNode.Element -> {
                    if (node.tag in IGNORED_CONTENT_TAGS || node.attr("hidden") != null) return
                    if (!ctx.collectingFootnote && node.tag == "aside" && node.epubTypes.any { it in EXPLICIT_NOTE_BODY_TYPES }) {
                        val id = node.id
                        if (id != null) {
                            val key = "${ctx.docPath}#$id"
                            ctx.noteCandidates[key]?.let { ctx.onEnsureFootnote(key, it, null) }
                        }
                        return
                    }
                    if (stripBacklinks && node.tag == "a" && isBacklinkAnchor(node)) {
                        return
                    }

                    val style = ctx.stylesheet.computeForElement(node, chain)
                    if (style.displayNone) return

                    node.id?.let { anchorId ->
                        ctx.recordAnchor(anchorId, targetBlockIdx, sb.length)
                    }

                    if (node.tag == "br") {
                        while (sb.isNotEmpty() && sb.last() == ' ') sb.deleteCharAt(sb.lastIndex)
                        if (sb.isNotEmpty() && sb.last() != '\n') sb.append('\n')
                        return
                    }

                    if (node.tag == "img" || node.tag == "image" || node.tag == "svg") {
                        resolveSingleImageElementAssetId(node, ctx)?.let { assetId ->
                            inlineImagesOut?.add(assetId)
                        }
                        return
                    }

                    val spanStart = sb.length
                    val nextChain = chain + node
                    val nextUpper = inheritedUppercase || style.uppercase
                    for (child in node.children) {
                        walkInline(child, nextChain, nextUpper)
                    }
                    val spanEnd = sb.length
                    if (spanEnd <= spanStart) return

                    val isBold = node.tag == "b" || node.tag == "strong" || style.bold == true
                    val isItalic = node.tag == "i" || node.tag == "em" || node.tag == "dfn" || node.tag == "var" || style.italic == true
                    val isCode = node.tag == "code" || node.tag == "kbd" || node.tag == "samp" || node.tag == "tt" || style.monospace
                    val isStrike = node.tag == "s" || node.tag == "strike" || node.tag == "del" || style.strikethrough
                    val isUnderline = node.tag == "u" || node.tag == "ins" || (style.underline && node.tag != "a")
                    val isSub = node.tag == "sub" || style.sub
                    val isSup = node.tag == "sup" || style.sup

                    if (isBold) marks += RawSpanMark(spanStart, spanEnd, SpanStyleType.BOLD)
                    if (isItalic) marks += RawSpanMark(spanStart, spanEnd, SpanStyleType.ITALIC)
                    if (isCode) marks += RawSpanMark(spanStart, spanEnd, SpanStyleType.CODE)
                    if (isStrike) marks += RawSpanMark(spanStart, spanEnd, SpanStyleType.STRIKETHROUGH)
                    if (isUnderline) marks += RawSpanMark(spanStart, spanEnd, SpanStyleType.UNDERLINE)
                    if (isSub) marks += RawSpanMark(spanStart, spanEnd, SpanStyleType.SUBSCRIPT)

                    var handledAsFootnote = false
                    if (node.tag == "a") {
                        val rawHref = node.attr("href")?.trim().orEmpty()
                        if (rawHref.isNotEmpty() && !rawHref.startsWith("javascript:", ignoreCase = true)) {
                            val linkText = sb.substring(spanStart, spanEnd).trim()
                            val classified = classifyAnchorLink(
                                anchorEl = node,
                                ancestors = chain,
                                rawHref = rawHref,
                                linkText = linkText,
                                ctx = ctx,
                            )
                            if (classified != null) {
                                marks += RawSpanMark(spanStart, spanEnd, classified.first, classified.second)
                                if (classified.first == SpanStyleType.FOOTNOTE_REF) {
                                    handledAsFootnote = true
                                }
                            }
                        }
                    }

                    // Avoid double-shrinking <sup><a noteref>1</a></sup> since FOOTNOTE_REF already renders superscript
                    val containsChildFootnote = marks.any {
                        it.type == SpanStyleType.FOOTNOTE_REF && it.start >= spanStart && it.end <= spanEnd
                    }
                    if (isSup && !handledAsFootnote && !containsChildFootnote) {
                        marks += RawSpanMark(spanStart, spanEnd, SpanStyleType.SUPERSCRIPT)
                    }
                }
            }
        }

        val rootStyle = ctx.stylesheet.computeForElement(rootEl, ancestors.dropLast(1))
        for (child in rootEl.children) {
            walkInline(child, ancestors, rootStyle.uppercase)
        }

        // Trim leading and trailing spaces while shifting span indices accurately
        var trimStart = 0
        while (trimStart < sb.length && (sb[trimStart] == ' ' || sb[trimStart] == '\n')) trimStart++
        var trimEnd = sb.length
        while (trimEnd > trimStart && (sb[trimEnd - 1] == ' ' || sb[trimEnd - 1] == '\n')) trimEnd--

        val cleanText = sb.substring(trimStart, trimEnd)
        if (cleanText.isEmpty()) return StyledText("")

        val finalSpans = marks.mapNotNull { m ->
            val s = (m.start - trimStart).coerceIn(0, cleanText.length)
            val e = (m.end - trimStart).coerceIn(s, cleanText.length)
            if (e > s) InlineSpan(s, e, m.type, m.targetId) else null
        }
        return StyledText(cleanText, finalSpans)
    }

    private fun classifyAnchorLink(
        anchorEl: HtmlNode.Element,
        ancestors: List<HtmlNode.Element>,
        rawHref: String,
        linkText: String,
        ctx: DocConversionContext,
    ): Pair<SpanStyleType, String>? {
        val lowerHref = rawHref.lowercase()
        if (lowerHref.startsWith("http://") || lowerHref.startsWith("https://") || lowerHref.startsWith("mailto:")) {
            return SpanStyleType.LINK to rawHref
        }
        if (lowerHref.startsWith("www.")) {
            return SpanStyleType.LINK to "https://$rawHref"
        }

        // Internal EPUB reference: resolve target document + fragment
        val frag = rawHref.substringAfter('#', missingDelimiterValue = "").trim()
        val pathPart = rawHref.substringBefore('#').trim()
        val targetDoc = if (pathPart.isEmpty()) {
            ctx.docPath
        } else {
            ctx.resolveZipPath(ctx.docPath, pathPart) ?: return null
        }

        val candidateKey = if (frag.isNotEmpty()) "$targetDoc#$frag" else targetDoc
        val noteCand = if (frag.isNotEmpty()) {
            ctx.noteCandidates[candidateKey]
                ?: ctx.noteCandidates.entries.firstOrNull { it.key.equals(candidateKey, ignoreCase = true) }?.value
        } else {
            null
        }

        val isExplicitNoteref = anchorEl.epubTypes.any { it == "noteref" || it == "annoref" || it == "doc-noteref" } ||
            anchorEl.classes.any { it in NOTEREF_LINK_CLASSES }
        val inSup = ancestors.any { it.tag == "sup" || it.classes.any { c -> c in NOTEREF_LINK_CLASSES } }
        val looksLikeShortNoteMarker = isShortFootnoteLabel(linkText)

        if (!ctx.collectingFootnote && noteCand != null) {
            val treatAsFootnote = isExplicitNoteref ||
                noteCand.isExplicitEpub3Note ||
                (noteCand.isFromNonLinearOrNotesDoc && (inSup || looksLikeShortNoteMarker)) ||
                (noteCand.hasBacklink && (inSup || looksLikeShortNoteMarker))
            if (treatAsFootnote) {
                val fnId = ctx.onEnsureFootnote(noteCand.key, noteCand, linkText)
                if (fnId != null) {
                    return SpanStyleType.FOOTNOTE_REF to fnId
                }
            }
        }

        // Defer internal cross-chapter/anchor link resolution until all spine anchors are recorded
        return SpanStyleType.INTERNAL_LINK to "$PENDING_INTERNAL_PREFIX$candidateKey"
    }

    private fun resolvePendingInternalLinksInBlock(
        block: BlockNode,
        anchorMap: Map<String, BookLocator>,
        noteCandidates: Map<String, NoteCandidate>,
        materializeFootnote: (String, NoteCandidate, String?) -> String,
    ): BlockNode {
        fun resolveStyled(st: StyledText): StyledText {
            if (st.spans.none { it.type == SpanStyleType.INTERNAL_LINK && it.targetId?.startsWith(PENDING_INTERNAL_PREFIX) == true }) {
                return st
            }
            val updated = st.spans.mapNotNull { sp ->
                val rawTarget = sp.targetId
                if (sp.type == SpanStyleType.INTERNAL_LINK && rawTarget != null && rawTarget.startsWith(PENDING_INTERNAL_PREFIX)) {
                    val key = rawTarget.removePrefix(PENDING_INTERNAL_PREFIX)
                    val directLoc = anchorMap[key]
                        ?: anchorMap.entries.firstOrNull { it.key.equals(key, ignoreCase = true) }?.value
                        ?: anchorMap[key.substringBefore('#')]
                    if (directLoc != null) {
                        sp.copy(type = SpanStyleType.INTERNAL_LINK, targetId = directLoc.encodeTargetId())
                    } else {
                        // Target lives in a non-linear document -> open cleanly as a Footnote popup so content is reachable!
                        val fallbackCand = noteCandidates[key]
                            ?: noteCandidates.entries.firstOrNull { it.key.equals(key, ignoreCase = true) }?.value
                        if (fallbackCand != null) {
                            val visibleRefText = st.text.substring(
                                sp.start.coerceIn(0, st.text.length),
                                sp.end.coerceIn(0, st.text.length),
                            ).trim()
                            val fnId = materializeFootnote(fallbackCand.key, fallbackCand, visibleRefText)
                            sp.copy(type = SpanStyleType.FOOTNOTE_REF, targetId = fnId)
                        } else {
                            null
                        }
                    }
                } else {
                    sp
                }
            }
            return st.copy(spans = updated)
        }

        return when (block) {
            is BlockNode.SectionTitleBlock -> block.copy(content = resolveStyled(block.content))
            is BlockNode.SubtitleBlock -> block.copy(content = resolveStyled(block.content))
            is BlockNode.ParagraphBlock -> block.copy(content = resolveStyled(block.content))
            is BlockNode.EpigraphBlock -> block.copy(
                paragraphs = block.paragraphs.map(::resolveStyled),
                author = block.author?.let(::resolveStyled),
            )
            is BlockNode.QuoteBlock -> block.copy(
                paragraphs = block.paragraphs.map(::resolveStyled),
                author = block.author?.let(::resolveStyled),
            )
            is BlockNode.CalloutBlock -> block.copy(
                kicker = block.kicker?.let(::resolveStyled),
                paragraphs = block.paragraphs.map(::resolveStyled),
            )
            is BlockNode.FormulaBlock -> block.copy(
                paragraphs = block.paragraphs.map(::resolveStyled),
            )
            is BlockNode.ListBlock -> block.copy(items = block.items.map(::resolveStyled))
            is BlockNode.PoemBlock -> block.copy(
                title = block.title?.let(::resolveStyled),
                stanzas = block.stanzas.map { PoemStanza(it.verses.map(::resolveStyled)) },
                author = block.author?.let(::resolveStyled),
            )
            is BlockNode.TableBlock -> block.copy(
                rows = block.rows.map { row ->
                    TableRow(row.cells.map { cell -> cell.copy(content = resolveStyled(cell.content)) })
                },
            )
            is BlockNode.ImageBlock, BlockNode.EmptyLineBlock -> block
        }
    }

    // ---------- Table of Contents (EPUB 3 Nav -> EPUB 2 NCX -> Headings) ----------

    private fun buildEpubToc(
        opf: ParsedOpf,
        navDocPath: String?,
        textEntries: Map<String, ByteArray>,
        anchorMap: Map<String, BookLocator>,
        headingFallback: List<TocEntry>,
        maxBlockIndex: Int,
        resolveZipPath: (String, String) -> String?,
        getParsedHtml: (String) -> HtmlNode.Element?,
    ): List<TocEntry> {
        var rawNodes: List<RawTocNode> = emptyList()

        // 1. EPUB 3 Navigation Document (<nav epub:type="toc">)
        if (navDocPath != null) {
            val navDoc = getParsedHtml(navDocPath)
            if (navDoc != null) {
                rawNodes = parseEpub3NavToc(navDocPath, navDoc, resolveZipPath)
            }
        }

        // 2. EPUB 2 NCX (<navMap>)
        if (rawNodes.isEmpty()) {
            val ncxItem = (opf.spineTocId?.let { opf.manifestById[it] })
                ?: opf.manifestById.values.firstOrNull {
                    it.mediaType.equals("application/x-dtbncx+xml", ignoreCase = true) ||
                        it.zipPath.endsWith(".ncx", ignoreCase = true)
                }
            if (ncxItem != null) {
                textEntries[ncxItem.zipPath]?.let { ncxBytes ->
                    rawNodes = parseEpub2NcxToc(ncxItem.zipPath, ncxBytes, resolveZipPath)
                }
            }
        }

        if (rawNodes.isEmpty()) {
            return headingFallback
        }

        return rawNodes.mapNotNull { node ->
            val title = node.title.normalizeSpaces()
            if (title.isEmpty()) return@mapNotNull null
            val key = node.targetPathWithFragment
            val loc = anchorMap[key]
                ?: anchorMap.entries.firstOrNull { it.key.equals(key, ignoreCase = true) }?.value
                ?: anchorMap[key.substringBefore('#')]
                ?: return@mapNotNull null
            val safeLoc = loc.copy(blockIndex = loc.blockIndex.coerceIn(0, maxBlockIndex))
            TocEntry(
                id = key.substringAfter('#', missingDelimiterValue = "").takeIf { it.isNotEmpty() },
                title = title,
                depth = node.depth.coerceIn(0, 5),
                locator = safeLoc,
            )
        }
    }

    private fun parseEpub3NavToc(
        navPath: String,
        navDoc: HtmlNode.Element,
        resolveZipPath: (String, String) -> String?,
    ): List<RawTocNode> {
        val navElements = ArrayList<HtmlNode.Element>()
        fun findNavs(n: HtmlNode) {
            if (n is HtmlNode.Element) {
                if (n.tag == "nav") navElements += n
                for (c in n.children) findNavs(c)
            }
        }
        findNavs(navDoc)
        val tocNav = navElements.firstOrNull { "toc" in it.epubTypes || "doc-toc" in it.epubTypes }
            ?: navElements.firstOrNull()
            ?: return emptyList()

        val result = ArrayList<RawTocNode>()
        fun walkList(container: HtmlNode.Element, depth: Int) {
            for (child in container.children) {
                if (child is HtmlNode.Element) {
                    when (child.tag) {
                        "ol", "ul" -> walkList(child, depth)
                        "li" -> {
                            val link = child.children.firstOrNull { it is HtmlNode.Element && (it.tag == "a" || it.tag == "span") } as? HtmlNode.Element
                            val href = link?.attr("href")?.trim().orEmpty()
                            val label = link?.plainText()?.normalizeSpaces().orEmpty()
                            if (href.isNotEmpty() && label.isNotEmpty()) {
                                val frag = href.substringAfter('#', missingDelimiterValue = "").trim()
                                val docTarget = resolveZipPath(navPath, href)
                                if (docTarget != null) {
                                    val fullKey = if (frag.isNotEmpty()) "$docTarget#$frag" else docTarget
                                    result += RawTocNode(label, fullKey, depth)
                                }
                            }
                            for (sub in child.children) {
                                if (sub is HtmlNode.Element && (sub.tag == "ol" || sub.tag == "ul")) {
                                    walkList(sub, depth + 1)
                                }
                            }
                        }
                        else -> walkList(child, depth)
                    }
                }
            }
        }
        walkList(tocNav, depth = 0)
        return result
    }

    private class NcxNavFrame(
        var label: String = "",
        var src: String = "",
        var emitted: Boolean = false,
    )

    private fun parseEpub2NcxToc(
        ncxPath: String,
        ncxBytes: ByteArray,
        resolveZipPath: (String, String) -> String?,
    ): List<RawTocNode> {
        return runCatching {
            val parser = newXmlParser(ncxBytes)
            val out = ArrayList<RawTocNode>()
            val stack = ArrayList<NcxNavFrame>()
            var inNavLabelText = false

            var ev = parser.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                when (ev) {
                    XmlPullParser.START_TAG -> {
                        when (parser.localTag().lowercase()) {
                            "navpoint" -> stack.add(NcxNavFrame())
                            "text" -> if (stack.isNotEmpty()) inNavLabelText = true
                            "content" -> {
                                if (stack.isNotEmpty()) {
                                    val src = parser.attrIgnoreCase("src")?.trim().orEmpty()
                                    val top = stack.last()
                                    if (top.src.isEmpty() && src.isNotEmpty()) {
                                        top.src = src
                                        emitNcxFrameIfReady(top, stack.lastIndex, ncxPath, resolveZipPath, out)
                                    }
                                }
                            }
                        }
                    }
                    XmlPullParser.TEXT -> {
                        if (inNavLabelText && stack.isNotEmpty()) {
                            val top = stack.last()
                            top.label += parser.text.orEmpty()
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        when (parser.localTag().lowercase()) {
                            "text" -> inNavLabelText = false
                            "navpoint" -> {
                                if (stack.isNotEmpty()) {
                                    val popped = stack.removeAt(stack.lastIndex)
                                    emitNcxFrameIfReady(popped, stack.size, ncxPath, resolveZipPath, out)
                                }
                            }
                        }
                    }
                }
                ev = parser.next()
            }
            out
        }.getOrDefault(emptyList())
    }

    private fun emitNcxFrameIfReady(
        frame: NcxNavFrame,
        depth: Int,
        ncxPath: String,
        resolveZipPath: (String, String) -> String?,
        out: MutableList<RawTocNode>,
    ) {
        if (frame.emitted) return
        val fLabel = frame.label.normalizeSpaces()
        val fSrc = frame.src
        if (fLabel.isEmpty() || fSrc.isEmpty()) return
        frame.emitted = true
        val frag = fSrc.substringAfter('#', missingDelimiterValue = "").trim()
        val resolvedDoc = resolveZipPath(ncxPath, fSrc) ?: return
        val fullKey = if (frag.isNotEmpty()) "$resolvedDoc#$frag" else resolvedDoc
        out += RawTocNode(fLabel, fullKey, depth)
    }

    // ---------- Helpers ----------

    private fun resolveSingleImageElementAssetId(el: HtmlNode.Element, ctx: DocConversionContext): String? {
        if (el.tag == "svg") {
            return findFirstResolvedImageAssetId(el, ctx)
        }
        val rawSrc = (if (el.tag == "img") el.attr("src") else (el.attr("href") ?: el.attr("xlink:href")))?.trim()
            ?: return null
        if (rawSrc.startsWith("data:image/", ignoreCase = true)) {
            return ctx.inlineDataAssetByUri[rawSrc]
        }
        val resolved = ctx.resolveZipPath(ctx.docPath, rawSrc) ?: return null
        ctx.imageZipToAssetId[resolved]?.let { return it }
        if (resolved.endsWith(".svg", ignoreCase = true)) {
            val svgDoc = ctx.getParsedHtml(resolved) ?: return null
            val innerHref = findFirstImageHrefInNode(svgDoc) ?: return null
            val innerResolved = ctx.resolveZipPath(resolved, innerHref) ?: return null
            return ctx.imageZipToAssetId[innerResolved]
        }
        return null
    }

    private fun findFirstResolvedImageAssetId(root: HtmlNode.Element, ctx: DocConversionContext): String? {
        if (root.tag == "img" || root.tag == "image") {
            resolveSingleImageElementAssetId(root, ctx)?.let { return it }
        }
        for (child in root.children) {
            if (child is HtmlNode.Element) {
                findFirstResolvedImageAssetId(child, ctx)?.let { return it }
            }
        }
        return null
    }

    private fun findFirstImageHrefInNode(node: HtmlNode): String? {
        if (node is HtmlNode.Element) {
            if (node.tag == "img") {
                node.attr("src")?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
            } else if (node.tag == "image") {
                (node.attr("href") ?: node.attr("xlink:href"))?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
            }
            for (c in node.children) {
                findFirstImageHrefInNode(c)?.let { return it }
            }
        }
        return null
    }

    private fun findFirstElementByTag(node: HtmlNode.Element, targetTag: String): HtmlNode.Element? {
        if (node.tag == targetTag) return node
        for (c in node.children) {
            if (c is HtmlNode.Element) {
                findFirstElementByTag(c, targetTag)?.let { return it }
            }
        }
        return null
    }

    private fun collectSvgTextElements(svg: HtmlNode.Element): String {
        val parts = ArrayList<String>()
        fun walk(n: HtmlNode) {
            if (n is HtmlNode.Element) {
                if (n.tag == "title" || n.tag == "desc" || n.tag == "style") return
                if (n.tag == "text") {
                    val t = n.plainText().normalizeSpaces()
                    if (t.isNotEmpty()) parts += t
                    return
                }
                for (c in n.children) walk(c)
            }
        }
        walk(svg)
        return parts.joinToString(" ")
    }

    private fun extractPreformattedStyledLines(preEl: HtmlNode.Element): List<StyledText> {
        val sb = StringBuilder()
        val spans = ArrayList<InlineSpan>(16)
        var firstCodeChildClass: String? = null

        fun walk(n: HtmlNode) {
            when (n) {
                is HtmlNode.Text -> {
                    val normalized = n.text.replace("\r\n", "\n").replace('\r', '\n')
                    sb.append(normalized)
                }
                is HtmlNode.Element -> {
                    if (n.tag == "code" && firstCodeChildClass == null) {
                        firstCodeChildClass = n.attr("class")
                    }
                    if (n.tag == "br") {
                        sb.append('\n')
                    } else {
                        val spanStart = sb.length
                        val spanType = CodeSyntaxHighlighter.mapHtmlClassToSpanType(n.attr("class"))
                            ?: when (n.tag) {
                                "strong", "b" -> SpanStyleType.CODE_KEYWORD
                                "em", "i" -> SpanStyleType.CODE_COMMENT
                                "u" -> SpanStyleType.UNDERLINE
                                "s", "del", "strike" -> SpanStyleType.STRIKETHROUGH
                                else -> null
                            }
                        for (c in n.children) walk(c)
                        if (spanType != null && sb.length > spanStart) {
                            spans += InlineSpan(spanStart, sb.length, spanType)
                        }
                        if (n.tag in setOf("div", "p", "li") && sb.isNotEmpty() && sb[sb.length - 1] != '\n') {
                            sb.append('\n')
                        }
                    }
                }
            }
        }
        walk(preEl)

        val fullRaw = sb.toString()
        var trimStart = 0
        while (trimStart < fullRaw.length && fullRaw[trimStart] == '\n') trimStart++
        var trimEnd = fullRaw.length
        while (trimEnd > trimStart && fullRaw[trimEnd - 1] == '\n') trimEnd--
        if (trimStart >= trimEnd) return emptyList()

        val fullStyled = StyledText(fullRaw, spans).slice(trimStart, trimEnd)
        val rawLines = ArrayList<StyledText>()
        var lineStart = 0
        while (lineStart <= fullStyled.text.length) {
            val nl = fullStyled.text.indexOf('\n', lineStart)
            val lineEnd = if (nl >= 0) nl else fullStyled.text.length
            rawLines += preserveCodeIndentationStyled(fullStyled.slice(lineStart, lineEnd))
            if (nl < 0) break
            lineStart = nl + 1
        }

        val hasExplicitTokenSpans = rawLines.any { st ->
            st.spans.any {
                it.type == SpanStyleType.CODE_KEYWORD ||
                    it.type == SpanStyleType.CODE_STRING ||
                    it.type == SpanStyleType.CODE_TYPE ||
                    it.type == SpanStyleType.CODE_COMMENT
            }
        }
        if (hasExplicitTokenSpans) return rawLines

        val langHint = CodeSyntaxHighlighter.parseLanguageHint(preEl.attr("class"), firstCodeChildClass)
        if (langHint == "") return rawLines
        val effectiveLang = langHint
            ?: CodeSyntaxHighlighter.detectCodeLanguage(rawLines.map { it.text }, hasExplicitBoldOrItalic = false)
        return if (effectiveLang != null) {
            CodeSyntaxHighlighter.highlightStyledLines(effectiveLang, rawLines)
        } else {
            rawLines
        }
    }

    private fun preserveCodeIndentationStyled(lineStyled: StyledText): StyledText {
        val raw = lineStyled.text
        var trimmedLen = raw.length
        while (trimmedLen > 0 && (raw[trimmedLen - 1] == ' ' || raw[trimmedLen - 1] == '\r')) {
            trimmedLen--
        }
        if (trimmedLen == 0) return StyledText("\u00A0")

        val sb = StringBuilder(trimmedLen + 4)
        val indexMap = IntArray(trimmedLen + 1)
        var leading = true
        for (i in 0 until trimmedLen) {
            indexMap[i] = sb.length
            val ch = raw[i]
            if (leading && ch == ' ') {
                sb.append('\u00A0')
            } else if (leading && ch == '\t') {
                sb.append("\u00A0\u00A0")
            } else {
                leading = false
                if (ch == '\t') sb.append("  ") else sb.append(ch)
            }
        }
        indexMap[trimmedLen] = sb.length

        if (lineStyled.spans.isEmpty()) return StyledText(sb.toString())
        val mappedSpans = lineStyled.spans.mapNotNull { sp ->
            val s = indexMap[sp.start.coerceIn(0, trimmedLen)]
            val e = indexMap[sp.end.coerceIn(0, trimmedLen)]
            if (e > s) sp.copy(start = s, end = e) else null
        }
        return StyledText(sb.toString(), mappedSpans)
    }

    private fun splitStyledByNewline(st: StyledText): List<StyledText> {
        val out = ArrayList<StyledText>()
        var start = 0
        while (start <= st.text.length) {
            val nl = st.text.indexOf('\n', start)
            val end = if (nl >= 0) nl else st.text.length
            val sliced = st.slice(start, end)
            if (sliced.text.isNotBlank()) out += sliced
            if (nl < 0) break
            start = nl + 1
        }
        return out
    }

    private fun streamDecodeDataUriImage(assetId: String, dataUri: String, assetSink: AssetSink): String? {
        val comma = dataUri.indexOf(',')
        if (comma <= 0) return null
        val header = dataUri.substring(0, comma)
        val mime = header.removePrefix("data:").substringBefore(';').ifBlank { "image/png" }
        val b64Payload = dataUri.substring(comma + 1)
        return runCatching {
            val outPair = assetSink.openAssetOutput(assetId, mime) ?: return null
            Base64.getMimeDecoder().wrap(b64Payload.byteInputStream(Charsets.US_ASCII)).use { decodedIn ->
                outPair.second.use { fileOut ->
                    decodedIn.copyTo(fileOut, bufferSize = 16 * 1024)
                }
            }
            outPair.first
        }.getOrNull()
    }

    private fun isCalloutElement(el: HtmlNode.Element): Boolean {
        if (el.tag !in setOf("aside", "div", "section", "blockquote", "article")) return false
        if (el.epubTypes.any { it in EXPLICIT_NOTE_BODY_TYPES }) return false
        if (el.id?.startsWith("callout_", ignoreCase = true) == true) return true
        return el.classes.any { cls ->
            (cls == "callout" || cls.contains("callout")) &&
                !cls.contains("kicker") &&
                !cls.contains("title") &&
                !cls.contains("header") &&
                !cls.contains("body")
        }
    }

    private fun isCalloutKickerChild(el: HtmlNode.Element): Boolean =
        el.tag == "header" ||
            el.classes.any { cls ->
                cls == "callout-kicker" ||
                    cls == "kicker" ||
                    cls.endsWith("-kicker") ||
                    cls == "callout-title" ||
                    cls == "callout-header"
            }

    private fun isFormulaElement(el: HtmlNode.Element): Boolean {
        if (el.tag !in setOf("div", "aside", "blockquote", "section")) return false
        if (el.epubTypes.any { it in EXPLICIT_NOTE_BODY_TYPES }) return false
        if (el.id?.startsWith("formula_", ignoreCase = true) == true) return true
        return el.classes.any { cls ->
            cls == "formula" || cls.startsWith("formula-") || cls.endsWith("-formula")
        }
    }

    private fun isEpigraphElement(el: HtmlNode.Element): Boolean =
        "epigraph" in el.epubTypes ||
            "doc-epigraph" in el.epubTypes ||
            el.classes.any { it == "epigraph" || it.startsWith("epigraph-") || it.endsWith("-epigraph") }

    private fun isPoemElement(el: HtmlNode.Element): Boolean =
        el.epubTypes.any { it.contains("poem") || it.contains("verse") } ||
            el.classes.any { it == "poem" || it == "verse" || it == "poetry" || it == "stanza" }

    private fun findLeadingChildAnchorId(el: HtmlNode.Element): String? {
        for (child in el.children) {
            when (child) {
                is HtmlNode.Text -> if (child.text.isNotBlank()) return null
                is HtmlNode.Element -> {
                    if (child.tag == "a" || child.tag == "span" || child.tag == "sup") {
                        child.id?.let { return it }
                    }
                    return null
                }
            }
        }
        return null
    }

    private fun extractLeadingChildAnchorMarker(el: HtmlNode.Element): String? {
        for (child in el.children) {
            when (child) {
                is HtmlNode.Text -> if (child.text.isNotBlank()) return null
                is HtmlNode.Element -> {
                    return when (child.tag) {
                        "a", "sup", "span", "strong", "b" -> normalizeFootnoteRefMarker(child.plainText())
                        "p", "div", "li" -> extractLeadingChildAnchorMarker(child)
                        else -> null
                    }
                }
            }
        }
        return null
    }

    private fun containsBacklinkAnchor(el: HtmlNode.Element): Boolean {
        for (child in el.children) {
            if (child is HtmlNode.Element) {
                if (child.tag == "a" && isBacklinkAnchor(child)) return true
                if (containsBacklinkAnchor(child)) return true
            }
        }
        return false
    }

    private fun isBacklinkAnchor(a: HtmlNode.Element): Boolean {
        if (a.epubTypes.any { it == "backlink" || it == "doc-backlink" }) return true
        if (a.classes.any { it.contains("backlink") || it == "footnote-back" || it == "fn-back" || it == "return" }) return true
        val txt = a.plainText().trim()
        return txt in BACKLINK_TEXT_MARKERS
    }

    private fun stripTrailingBacklinkSymbols(s: String): String =
        s.trimEnd { it.isWhitespace() || it == '↑' || it == '↩' || it == '⤴' || it == '↵' }

    private fun looksLikeNoteId(id: String): Boolean {
        val lower = id.lowercase()
        return lower.startsWith("fn") ||
            lower.startsWith("note") ||
            lower.startsWith("endnote") ||
            lower.startsWith("footnote") ||
            NOTE_ID_REGEX.matches(lower)
    }

    private fun isShortFootnoteLabel(label: String): Boolean {
        if (label.isEmpty() || label.length > 8) return false
        val stripped = label.trim('[', ']', '(', ')', '.', ' ')
        if (stripped.isEmpty()) return false
        return stripped.all { it.isDigit() } || stripped.all { it == '*' || it == '†' || it == '‡' }
    }

    private fun isLikelyNotesDocumentPath(zipPath: String): Boolean {
        val base = zipPath.substringAfterLast('/').substringBeforeLast('.').lowercase()
        return base == "notes" ||
            base == "footnotes" ||
            base == "endnotes" ||
            base == "comments" ||
            base.startsWith("notes_") ||
            base.endsWith("_notes") ||
            base.startsWith("footnotes")
    }

    private fun newXmlParser(xmlBytes: ByteArray): XmlPullParser {
        val header = WildCharsetDetector.detect(xmlBytes)
        val bais = ByteArrayInputStream(xmlBytes, header.bomSkipBytes, xmlBytes.size - header.bomSkipBytes)
        val reader = XmlEntitySanitizerReader(InputStreamReader(bais, header.charset))
        return xmlFactory.newPullParser().apply {
            setInput(reader)
        }
    }

    private fun XmlPullParser.attrIgnoreCase(targetName: String): String? {
        getAttributeValue(null, targetName)?.let { return it }
        for (i in 0 until attributeCount) {
            val n = getAttributeName(i) ?: continue
            if (n.equals(targetName, ignoreCase = true) || n.substringAfterLast(':').equals(targetName, ignoreCase = true)) {
                return getAttributeValue(i)
            }
        }
        return null
    }

    private fun XmlPullParser.collectAttributes(): Map<String, String> {
        if (attributeCount <= 0) return emptyMap()
        val map = LinkedHashMap<String, String>(attributeCount)
        for (i in 0 until attributeCount) {
            val rawName = getAttributeName(i) ?: continue
            val value = getAttributeValue(i).orEmpty()
            map[rawName.lowercase()] = value
            val local = rawName.substringAfterLast(':').lowercase()
            map.putIfAbsent(local, value)
        }
        return map
    }

    private fun readSimpleXmlText(parser: XmlPullParser): String {
        val startDepth = parser.depth
        val endTag = parser.localTag()
        val sb = StringBuilder()
        while (true) {
            val ev = parser.next()
            if (ev == XmlPullParser.END_DOCUMENT) break
            if (ev == XmlPullParser.END_TAG && parser.depth == startDepth && parser.localTag() == endTag) break
            if (ev == XmlPullParser.TEXT || ev == XmlPullParser.CDSECT) {
                sb.append(parser.text.orEmpty())
            }
        }
        return sb.toString()
    }

    companion object {
        private const val MAX_TEXT_ENTRY_BYTES = 16 * 1024 * 1024
        private const val PENDING_INTERNAL_PREFIX = "epub-internal://"
        private val WS_REGEX = Regex("\\s+")
        private val YEAR_REGEX = Regex("""\b(1[0-9]{3}|20[0-9]{2})\b""")
        private val ISBN_REGEX = Regex("""^(?:97[89][-\s]?)?[0-9]{1,5}[-\s]?[0-9]+[-\s]?[0-9]+[-\s]?[0-9Xx]$""")
        private val NOTE_ID_REGEX = Regex("""^n_?\d+$""")

        private val IGNORED_CONTENT_TAGS = setOf("head", "script", "style", "title", "meta", "link", "noscript", "template")
        private val EXPLICIT_NOTE_BODY_TYPES = setOf("footnote", "rearnote", "endnote", "note", "doc-footnote", "doc-endnote")
        private val NOTES_CONTAINER_TYPES = setOf("footnotes", "rearnotes", "endnotes", "notes", "doc-endnotes", "doc-footnotes")
        private val NOTES_CONTAINER_CLASSES = setOf("footnotes", "endnotes", "notes", "rearnotes")
        private val NOTEREF_LINK_CLASSES = setOf("noteref", "footnote", "footnote-ref", "fn", "fnref", "note", "endnote")
        private val BACKLINK_TEXT_MARKERS = setOf("↑", "↩", "⤴", "↵", "[↑]", "[↩]", "back", "[back]", "назад")

        private val BLOCK_CONTAINER_TAGS = setOf(
            "address", "article", "aside", "blockquote", "div", "dl", "figcaption", "figure",
            "footer", "h1", "h2", "h3", "h4", "h5", "h6", "header", "hgroup", "hr", "main",
            "nav", "ol", "p", "pre", "section", "svg", "table", "ul",
        )

        internal fun parseEpubPerson(rawName: String, fileAs: String? = null): AuthorInfo {
            val clean = rawName.normalizeSpaces()
            if (clean.isEmpty()) return AuthorInfo()

            if (clean.contains(',')) {
                val last = clean.substringBefore(',').trim()
                val rest = clean.substringAfter(',').trim().split(WS_REGEX).filter { it.isNotEmpty() }
                return when (rest.size) {
                    0 -> AuthorInfo(lastName = last)
                    1 -> AuthorInfo(firstName = rest[0], lastName = last)
                    else -> AuthorInfo(
                        firstName = rest.first(),
                        middleName = rest.subList(1, rest.size).joinToString(" "),
                        lastName = last,
                    )
                }
            }

            val fileAsLast = fileAs?.takeIf { it.contains(',') }?.substringBefore(',')?.trim()?.takeIf { it.isNotEmpty() }
            if (fileAsLast != null && clean.endsWith(fileAsLast, ignoreCase = true) && clean.length > fileAsLast.length) {
                val actualLast = clean.substring(clean.length - fileAsLast.length).trim()
                val restTokens = clean.substring(0, clean.length - fileAsLast.length).trim().split(WS_REGEX).filter { it.isNotEmpty() }
                if (restTokens.isNotEmpty()) {
                    return AuthorInfo(
                        firstName = restTokens.first(),
                        middleName = if (restTokens.size > 1) restTokens.drop(1).joinToString(" ") else "",
                        lastName = actualLast,
                    )
                }
            }

            val tokens = clean.split(WS_REGEX).filter { it.isNotEmpty() }
            return when (tokens.size) {
                1 -> AuthorInfo(nickname = tokens[0])
                2 -> AuthorInfo(firstName = tokens[0], lastName = tokens[1])
                3 -> AuthorInfo(firstName = tokens[0], middleName = tokens[1], lastName = tokens[2])
                else -> AuthorInfo(
                    firstName = tokens.first(),
                    middleName = tokens.subList(1, tokens.lastIndex).joinToString(" "),
                    lastName = tokens.last(),
                )
            }
        }

        internal fun normalizeLanguageCode(raw: String): String {
            val primary = raw.trim().lowercase().replace('_', '-').substringBefore('-')
            return when (primary) {
                "rus" -> "ru"
                "eng" -> "en"
                "ukr" -> "uk"
                "bel" -> "be"
                "deu", "ger" -> "de"
                "fra", "fre" -> "fr"
                "spa" -> "es"
                "ita" -> "it"
                "pol" -> "pl"
                "est" -> "et"
                "lav" -> "lv"
                "lit" -> "lt"
                "zho", "chi" -> "zh"
                "jpn" -> "ja"
                "" -> "en"
                else -> primary
            }
        }

        private fun cleanHtmlDescription(raw: String): String {
            if (!raw.contains('<') && !raw.contains('&')) return raw.normalizeSpaces()
            val parsed = EpubHtmlParser.parse(raw)
            val paras = ArrayList<String>()
            fun walk(node: HtmlNode) {
                if (node is HtmlNode.Element) {
                    if (node.tag == "p" || node.tag == "div" || node.tag == "li") {
                        val p = node.plainText().normalizeSpaces()
                        if (p.isNotEmpty()) paras += p
                        return
                    }
                    for (c in node.children) walk(c)
                }
            }
            walk(parsed)
            if (paras.isNotEmpty()) return paras.joinToString("\n\n")
            return parsed.plainText().lines().map { it.normalizeSpaces() }.filter { it.isNotEmpty() }.joinToString("\n\n")
        }

        private fun extractFourDigitYear(raw: String): String? =
            YEAR_REGEX.find(raw)?.groupValues?.getOrNull(1)

        private fun extractIsbn(raw: String, attrs: Map<String, String>, refinedType: String?): String? {
            val scheme = (attrs["scheme"] ?: refinedType).orEmpty().lowercase()
            val clean = raw.trim()
            if (clean.startsWith("urn:isbn:", ignoreCase = true)) {
                return clean.substring(9).trim().takeIf { it.isNotEmpty() }
            }
            if (scheme.contains("isbn")) {
                return clean
            }
            val digitsOnly = clean.filter { it.isDigit() || it == 'X' || it == 'x' }
            if ((digitsOnly.length == 10 || (digitsOnly.length == 13 && (digitsOnly.startsWith("978") || digitsOnly.startsWith("979")))) &&
                ISBN_REGEX.matches(clean)
            ) {
                return clean
            }
            return null
        }

        private fun isTextualArchiveEntry(path: String): Boolean {
            val lower = path.lowercase()
            return lower == "mimetype" ||
                lower.endsWith(".xml") ||
                lower.endsWith(".opf") ||
                lower.endsWith(".ncx") ||
                lower.endsWith(".xhtml") ||
                lower.endsWith(".html") ||
                lower.endsWith(".htm") ||
                lower.endsWith(".xht") ||
                lower.endsWith(".svg") ||
                lower.endsWith(".css")
        }

        private fun isHtmlLikeItem(item: ManifestItem): Boolean {
            val mt = item.mediaType.lowercase()
            val p = item.zipPath.lowercase()
            return mt == "application/xhtml+xml" ||
                mt == "text/html" ||
                p.endsWith(".xhtml") ||
                p.endsWith(".html") ||
                p.endsWith(".htm") ||
                p.endsWith(".xht")
        }

        private fun isRasterImagePath(path: String, mediaType: String?): Boolean {
            val mt = mediaType?.lowercase().orEmpty()
            if (mt == "image/jpeg" || mt == "image/jpg" || mt == "image/png" || mt == "image/webp" || mt == "image/gif" || mt == "image/bmp") {
                return true
            }
            if (mt == "image/svg+xml") return false
            val lower = path.lowercase()
            return lower.endsWith(".jpg") ||
                lower.endsWith(".jpeg") ||
                lower.endsWith(".png") ||
                lower.endsWith(".webp") ||
                lower.endsWith(".gif") ||
                lower.endsWith(".bmp")
        }

        private fun guessImageMime(path: String): String = when (path.substringAfterLast('.', "").lowercase()) {
            "jpg", "jpeg" -> "image/jpeg"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            else -> "image/png"
        }

        private fun sanitizeAssetKey(raw: String): String =
            raw.replace(Regex("[^a-zA-Z0-9._-]"), "_").takeLast(80).ifEmpty { "asset" }

        private fun readBoundedEntry(input: InputStream, maxBytes: Int): ByteArray? {
            val baos = ByteArrayOutputStream(8 * 1024)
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
    }
}
