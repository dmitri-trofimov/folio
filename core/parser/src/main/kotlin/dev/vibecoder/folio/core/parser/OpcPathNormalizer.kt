package dev.vibecoder.folio.core.parser

object OpcPathNormalizer {
    /**
     * Resolves an OPC Relationship Target relative to [ownerPartPath] (e.g. "fb3/meta/description.xml")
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

    /**
     * Computes the OPC `.rels` entry path for a given part path.
     * Example: "" -> "_rels/.rels"
     * Example: "fb3/meta/description.xml" -> "fb3/meta/_rels/description.xml.rels"
     */
    fun relsPathForPart(partPath: String): String {
        val normalized = normalizePosix(partPath.removePrefix("/"))
        if (normalized.isEmpty()) return "_rels/.rels"
        val dir = normalized.substringBeforeLast('/', missingDelimiterValue = "")
        val fileName = normalized.substringAfterLast('/')
        return if (dir.isEmpty()) "_rels/$fileName.rels" else "$dir/_rels/$fileName.rels"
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
