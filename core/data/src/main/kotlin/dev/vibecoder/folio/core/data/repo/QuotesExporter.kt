package dev.vibecoder.folio.core.data.repo

import dev.vibecoder.folio.core.domain.QuoteNoteItem

object QuotesExporter {

    fun toMarkdown(bookTitle: String?, quotes: List<QuoteNoteItem>): String = buildString {
        if (!bookTitle.isNullOrBlank()) {
            appendLine("# $bookTitle")
            appendLine()
        } else {
            appendLine("# Folio — Saved Quotes & Notes")
            appendLine()
        }
        val grouped = quotes.groupBy { it.bookTitle.ifBlank { it.chapterTitle.orEmpty() } }
        for ((heading, group) in grouped) {
            if (heading.isNotBlank() && heading != bookTitle) {
                appendLine("## $heading")
                appendLine()
            }
            for (q in group) {
                if (!q.chapterTitle.isNullOrBlank() && q.chapterTitle != heading) {
                    appendLine("### ${q.chapterTitle}")
                }
                q.selectedText.lines().forEach { line ->
                    appendLine("> $line")
                }
                if (!q.noteText.isNullOrBlank()) {
                    appendLine()
                    appendLine("**Note:** ${q.noteText}")
                }
                appendLine()
                appendLine("---")
                appendLine()
            }
        }
    }

    fun toPlainText(bookTitle: String?, quotes: List<QuoteNoteItem>): String = buildString {
        if (!bookTitle.isNullOrBlank()) {
            appendLine(bookTitle)
            appendLine("=".repeat(bookTitle.length.coerceAtMost(60)))
            appendLine()
        }
        for (q in quotes) {
            if (!q.chapterTitle.isNullOrBlank()) {
                appendLine("[${q.chapterTitle}]")
            }
            appendLine("«${q.selectedText}»")
            if (!q.noteText.isNullOrBlank()) {
                appendLine("Note: ${q.noteText}")
            }
            appendLine()
        }
    }
}
