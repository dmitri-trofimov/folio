package dev.vibecoder.folio.core.data.repo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import dev.vibecoder.folio.core.data.db.AuthorEntity
import dev.vibecoder.folio.core.data.db.BookAuthorCrossRef
import dev.vibecoder.folio.core.data.db.BookEntity
import dev.vibecoder.folio.core.data.db.FolioDatabase
import dev.vibecoder.folio.core.data.db.ReadingPositionEntity
import dev.vibecoder.folio.core.data.db.SeriesEntity
import dev.vibecoder.folio.core.data.db.WatchedFolderEntity
import dev.vibecoder.folio.core.domain.BookDocument
import dev.vibecoder.folio.core.domain.BookParseResult
import dev.vibecoder.folio.core.domain.ImportOutcome
import dev.vibecoder.folio.core.parser.BookParserEngine
import dev.vibecoder.folio.core.parser.DirectoryAssetSink
import dev.vibecoder.folio.core.parser.DomBinaryCache
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class BookImportManager(
    private val context: Context,
    private val database: FolioDatabase,
    private val parserEngine: BookParserEngine = BookParserEngine(),
) {
    private val dao = database.folioDao()

    fun booksStorageRoot(): File = File(context.filesDir, "books").apply { mkdirs() }
    fun coversStorageRoot(): File = File(context.filesDir, "covers").apply { mkdirs() }
    fun domCacheRoot(): File = File(context.cacheDir, "parsed_dom").apply { mkdirs() }

    fun domCacheFile(bookId: String): File = File(domCacheRoot(), "v3_$bookId.bin")
    fun bookImagesDir(bookId: String): File = File(booksStorageRoot(), "$bookId/images")

    suspend fun importFromUri(uri: Uri, fallbackName: String? = null): ImportOutcome = withContext(Dispatchers.IO) {
        val displayName = resolveDisplayName(uri) ?: fallbackName ?: uri.lastPathSegment ?: "book.fb2"
        if (!isSupportedBookFileName(displayName) && uri.scheme == "file") {
            return@withContext ImportOutcome.Failed(displayName, "Unsupported file extension")
        }

        val bytes = runCatching {
            if (uri.scheme == "file") {
                File(requireNotNull(uri.path)).readBytes()
            } else {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: error("Unable to open input stream")
            }
        }.getOrElse { err ->
            return@withContext ImportOutcome.Failed(displayName, err.message ?: "Read error")
        }

        importRawBytes(bytes, displayName)
    }

    suspend fun importFromFile(file: File): ImportOutcome = withContext(Dispatchers.IO) {
        val bytes = runCatching { file.readBytes() }.getOrElse { err ->
            return@withContext ImportOutcome.Failed(file.name, err.message ?: "Read error")
        }
        importRawBytes(bytes, file.name)
    }

    suspend fun importRawBytes(bytes: ByteArray, originalFileName: String): ImportOutcome = withContext(Dispatchers.IO) {
        val sha256 = BookParserEngine.sha256Hex(bytes)
        val existing = dao.getBookBySha256(sha256)
        if (existing != null) {
            return@withContext ImportOutcome.Imported(
                bookId = existing.id,
                title = existing.title,
                alreadyExisted = true,
            )
        }

        val bookId = UUID.randomUUID().toString()
        val bookDir = File(booksStorageRoot(), bookId).apply { mkdirs() }
        val imagesDir = bookImagesDir(bookId).apply { mkdirs() }

        when (val parsed = parserEngine.parseBytes(bytes, DirectoryAssetSink(imagesDir))) {
            is BookParseResult.Error -> {
                bookDir.deleteRecursively()
                ImportOutcome.Failed(originalFileName, parsed.error.message)
            }
            is BookParseResult.Success -> {
                val doc = parsed.document
                val safeFileName = originalFileName.replace(Regex("[^a-zA-Z0-9._\\- ()А-Яа-яЁё]"), "_")
                    .ifBlank { "book.${doc.metadata.format.name.lowercase()}" }
                val storedBookFile = File(bookDir, safeFileName)
                storedBookFile.writeBytes(bytes)

                val cachedCoverPath = cacheWebpCover(bookId, doc)
                DomBinaryCache.write(domCacheFile(bookId), doc)

                persistBookToRoom(
                    bookId = bookId,
                    sha256 = sha256,
                    storedFile = storedBookFile,
                    originalFileName = originalFileName,
                    coverPath = cachedCoverPath,
                    document = doc,
                )

                ImportOutcome.Imported(bookId = bookId, title = doc.metadata.title, alreadyExisted = false)
            }
        }
    }

    suspend fun scanDirectoryFiles(directory: File): List<ImportOutcome> = withContext(Dispatchers.IO) {
        if (!directory.exists() || !directory.isDirectory) return@withContext emptyList()
        val outcomes = mutableListOf<ImportOutcome>()
        directory.walkTopDown()
            .filter { it.isFile && isSupportedBookFileName(it.name) }
            .forEach { file ->
                outcomes += importFromFile(file)
            }
        outcomes
    }

    suspend fun addAndScanWatchedFolder(treeUri: Uri): Int = withContext(Dispatchers.IO) {
        val docTree = DocumentFile.fromTreeUri(context, treeUri) ?: return@withContext 0
        val folderName = docTree.name ?: treeUri.lastPathSegment ?: "Books"
        val folderId = UUID.nameUUIDFromBytes(treeUri.toString().toByteArray()).toString()
        val count = scanDocumentTreeRecursive(docTree)
        dao.upsertWatchedFolder(
            WatchedFolderEntity(
                id = folderId,
                treeUri = treeUri.toString(),
                displayName = folderName,
                lastScannedAt = System.currentTimeMillis(),
                bookCount = count,
            ),
        )
        count
    }

    suspend fun rescanAllWatchedFolders(): Int = withContext(Dispatchers.IO) {
        var total = 0
        for (folder in dao.getAllWatchedFolders()) {
            val uri = Uri.parse(folder.treeUri)
            val tree = DocumentFile.fromTreeUri(context, uri) ?: continue
            val found = scanDocumentTreeRecursive(tree)
            total += found
            dao.upsertWatchedFolder(
                folder.copy(
                    lastScannedAt = System.currentTimeMillis(),
                    bookCount = found,
                ),
            )
        }
        total
    }

    private suspend fun scanDocumentTreeRecursive(dir: DocumentFile): Int {
        var matched = 0
        for (child in dir.listFiles()) {
            if (child.isDirectory) {
                matched += scanDocumentTreeRecursive(child)
            } else {
                val name = child.name ?: continue
                if (isSupportedBookFileName(name)) {
                    val res = importFromUri(child.uri, name)
                    if (res is ImportOutcome.Imported) matched++
                }
            }
        }
        return matched
    }

    private suspend fun persistBookToRoom(
        bookId: String,
        sha256: String,
        storedFile: File,
        originalFileName: String,
        coverPath: String?,
        document: BookDocument,
    ) {
        val meta = document.metadata
        val now = System.currentTimeMillis()

        val seriesId = meta.seriesName?.trim()?.takeIf { it.isNotEmpty() }?.let { sName ->
            val existingSeries = dao.getSeriesByName(sName)
            if (existingSeries != null) {
                existingSeries.id
            } else {
                val newId = UUID.randomUUID().toString()
                dao.insertSeries(SeriesEntity(id = newId, name = sName))
                dao.getSeriesByName(sName)?.id ?: newId
            }
        }

        val totalChars = document.totalChars
        val estimatedPages = (totalChars / 1550).coerceAtLeast(1)

        val entity = BookEntity(
            id = bookId,
            sha256 = sha256,
            format = meta.format.name,
            title = meta.title,
            subtitle = meta.subtitle,
            annotation = meta.annotation,
            lang = meta.lang,
            publishYear = meta.publishYear,
            publisher = meta.publisher,
            city = meta.city,
            translatorsCsv = meta.translators.map { it.fullName }.filter { it.isNotEmpty() }.joinToString(", "),
            isbn = meta.isbn,
            seriesId = seriesId,
            seriesName = meta.seriesName,
            seriesNumber = meta.seriesNumber,
            genresCsv = meta.genres.joinToString(","),
            keywordsCsv = meta.keywords.joinToString(","),
            filePath = storedFile.absolutePath,
            originalFileName = originalFileName,
            fileSizeBytes = storedFile.length(),
            coverPath = coverPath,
            totalChars = totalChars,
            estimatedPages = estimatedPages,
            importedAt = now,
            lastReadAt = 0L,
        )
        dao.upsertBook(entity)

        val authorRefs = mutableListOf<BookAuthorCrossRef>()
        meta.authors.forEachIndexed { index, authorInfo ->
            val fullName = authorInfo.fullName.ifBlank { return@forEachIndexed }
            val existingAuthor = dao.getAuthorByFullName(fullName)
            val authorId = if (existingAuthor != null) {
                existingAuthor.id
            } else {
                val newAuthorId = UUID.randomUUID().toString()
                dao.insertAuthor(
                    AuthorEntity(
                        id = newAuthorId,
                        fullName = fullName,
                        sortKey = authorInfo.sortKey,
                    ),
                )
                dao.getAuthorByFullName(fullName)?.id ?: newAuthorId
            }
            authorRefs += BookAuthorCrossRef(bookId = bookId, authorId = authorId, authorOrder = index)
        }
        if (authorRefs.isNotEmpty()) {
            dao.insertBookAuthorRefs(authorRefs)
        }

        dao.upsertReadingPosition(
            ReadingPositionEntity(
                bookId = bookId,
                bodyIndex = 0,
                blockIndex = 0,
                charOffset = 0,
                progressRatio = 0f,
                currentPage = 1,
                totalPages = estimatedPages,
                chapterTitle = document.toc.firstOrNull()?.title,
                updatedAt = now,
            ),
        )

        database.upsertFtsEntry(
            bookId = bookId,
            title = meta.title,
            authors = meta.displayAuthors,
            series = meta.seriesName.orEmpty(),
            annotation = meta.annotation,
            genres = meta.genres.joinToString(" "),
        )
    }

    private fun cacheWebpCover(bookId: String, document: BookDocument): String? {
        val coverId = document.metadata.coverAssetId ?: return null
        val rawCoverPath = document.extractedAssets[coverId] ?: return null
        val rawFile = File(rawCoverPath)
        if (!rawFile.exists()) return null

        return runCatching {
            val bitmap = BitmapFactory.decodeFile(rawFile.absolutePath) ?: return@runCatching rawFile.absolutePath
            val webpFile = File(coversStorageRoot(), "$bookId.webp")
            FileOutputStream(webpFile).use { out ->
                val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    @Suppress("DEPRECATION")
                    Bitmap.CompressFormat.WEBP
                }
                bitmap.compress(format, 88, out)
            }
            webpFile.absolutePath
        }.getOrDefault(rawFile.absolutePath)
    }

    private fun resolveDisplayName(uri: Uri): String? {
        if (uri.scheme == "file") return uri.lastPathSegment
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
    }

    companion object {
        fun isSupportedBookFileName(name: String): Boolean {
            val lower = name.trim().lowercase()
            return lower.endsWith(".fb2") ||
                lower.endsWith(".fb2.zip") ||
                lower.endsWith(".fbz") ||
                lower.endsWith(".fb3") ||
                lower.endsWith(".zip")
        }
    }
}
