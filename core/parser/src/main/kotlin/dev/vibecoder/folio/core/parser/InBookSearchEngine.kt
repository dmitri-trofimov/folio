package dev.vibecoder.folio.core.parser

import dev.vibecoder.folio.core.domain.BookDocument
import dev.vibecoder.folio.core.domain.BookLocator
import dev.vibecoder.folio.core.domain.ReaderTypography

data class InBookSearchHit(
    val locator: BookLocator,
    val chapterTitle: String?,
    val snippet: String,
    val matchStartInSnippet: Int,
    val matchEndInSnippet: Int,
)

object InBookSearchEngine {

    fun search(document: BookDocument, query: String, maxResults: Int = 200): List<InBookSearchHit> {
        val needle = ReaderTypography.normalizeSpacesToAscii(query.trim())
        if (needle.length < 2) return emptyList()

        val hits = mutableListOf<InBookSearchHit>()
        val blocks = document.primaryBody.blocks
        val tocSorted = document.toc.sortedBy { it.locator.blockIndex }
        var currentChapter: String? = null
        var tocIdx = 0

        for (blockIdx in blocks.indices) {
            while (tocIdx < tocSorted.size && tocSorted[tocIdx].locator.blockIndex <= blockIdx) {
                currentChapter = tocSorted[tocIdx].title
                tocIdx++
            }
            val text = blocks[blockIdx].plainText
            if (text.isEmpty()) continue
            val searchable = ReaderTypography.normalizeSpacesToAscii(text)

            var searchFrom = 0
            while (searchFrom < searchable.length && hits.size < maxResults) {
                val found = searchable.indexOf(needle, startIndex = searchFrom, ignoreCase = true)
                if (found < 0) break

                val ctxStart = (found - 48).coerceAtLeast(0)
                val ctxEnd = (found + needle.length + 64).coerceAtMost(text.length)
                val prefix = if (ctxStart > 0) "…" else ""
                val suffix = if (ctxEnd < text.length) "…" else ""
                val rawSlice = text.substring(ctxStart, ctxEnd).replace('\n', ' ')
                val snippet = "$prefix$rawSlice$suffix"
                val matchStart = prefix.length + (found - ctxStart)
                val matchEnd = (matchStart + needle.length).coerceAtMost(snippet.length)

                hits += InBookSearchHit(
                    locator = BookLocator(bodyIndex = 0, blockIndex = blockIdx, charOffset = found),
                    chapterTitle = currentChapter,
                    snippet = snippet,
                    matchStartInSnippet = matchStart,
                    matchEndInSnippet = matchEnd,
                )
                searchFrom = found + needle.length.coerceAtLeast(1)
            }
            if (hits.size >= maxResults) break
        }
        return hits
    }
}
