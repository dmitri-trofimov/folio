package dev.vibecoder.folio.core.parser

object OpcPathNormalizer {
    /**
     * Resolves a target path relative to [ownerPartPath] (e.g. "OEBPS/content.opf")
     * into a normalized ZIP entry path without a leading slash.
     */
    fun resolve(ownerPartPath: String, rawTarget: String): String {
        val cleanTarget = rawTarget.trim().replace('\\', '/').substringBefore('#')
        val combined = if (cleanTarget.startsWith('/')) {
            cleanTarget.removePrefix("/")
        } else {
            val baseDir = ownerPartPath
                .trim()
                .replace('\\', '/')
                .removePrefix("/")
                .substringBeforeLast('/', missingDelimiterValue = "")
            if (baseDir.isEmpty()) cleanTarget else "$baseDir/$cleanTarget"
        }
        return normalizePosix(combined)
    }

    fun normalizePosix(path: String): String {
        val segments = ArrayDeque<String>()
        for (part in path.replace('\\', '/').split('/')) {
            when (part) {
                "", "." -> Unit
                ".." -> if (segments.isNotEmpty()) segments.removeLast()
                else -> segments.addLast(part)
            }
        }
        return segments.joinToString("/")
    }
}
