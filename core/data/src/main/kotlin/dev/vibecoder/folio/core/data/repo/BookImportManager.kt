package dev.vibecoder.folio.core.data.repo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.core.net.toUri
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class SourceFileMeta(
    val uriString: String,
    val lastModified: Long,
    val size: Long,
)

data class WatchedFolderScanSummary(
    val newlyImported: Int = 0,
    val updatedBookIds: List<String> = emptyList(),
    val totalMatched: Int = 0,
)

class BookImportManager(
    private val context: Context,
    private val database: FolioDatabase,
    private val parserEngine: BookParserEngine = BookParserEngine(),
) {
    private val dao = database.folioDao()
    private val mutationMutex = Mutex()

    @Volatile
    var onBeforeBookUpdated: (suspend (bookId: String) -> Unit)? = null

    fun booksStorageRoot(): File = File(context.filesDir, "books").apply { mkdirs() }
    fun coversStorageRoot(): File = File(context.filesDir, "covers").apply { mkdirs() }
    fun domCacheRoot(): File = File(context.cacheDir, "parsed_dom").apply { mkdirs() }

    fun domCacheFile(bookId: String): File = File(domCacheRoot(), "v3_$bookId.bin")
    fun bookImagesDir(bookId: String): File = File(booksStorageRoot(), "$bookId/images")

    fun querySourceMeta(uri: Uri): SourceFileMeta? {
        if (uri.scheme == "file") {
            val file = File(uri.path ?: return null)
            if (!file.exists() || !file.isFile) return null
            return SourceFileMeta(
                uriString = uri.toString(),
                lastModified = file.lastModified(),
                size = file.length(),
            )
        }
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_SIZE,
        )
        val queried = runCatching {
            context.contentResolver.query(uri, projection, null, null, null)?.use { c ->
                if (!c.moveToFirst()) return@use null
                val modIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                val sizeIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                val lastMod = if (modIdx >= 0 && !c.isNull(modIdx)) c.getLong(modIdx) else 0L
                val size = if (sizeIdx >= 0 && !c.isNull(sizeIdx)) c.getLong(sizeIdx) else -1L
                SourceFileMeta(uriString = uri.toString(), lastModified = lastMod, size = size)
            }
        }.getOrNull()
        if (queried != null) return queried

        val docFile = runCatching { DocumentFile.fromSingleUri(context, uri) }.getOrNull()
        if (docFile == null || !docFile.exists()) return null
        return SourceFileMeta(
            uriString = uri.toString(),
            lastModified = docFile.lastModified(),
            size = docFile.length(),
        )
    }

    suspend fun importFromUri(uri: Uri, fallbackName: String? = null): ImportOutcome = withContext(Dispatchers.IO) {
        val displayName = resolveDisplayName(uri) ?: fallbackName ?: uri.lastPathSegment ?: "book.fb2"
        if (!isSupportedBookFileName(displayName) && uri.scheme == "file") {
            return@withContext ImportOutcome.Failed(displayName, "Unsupported file extension")
        }

        val sourceMeta = querySourceMeta(uri)
        if (sourceMeta != null) {
            val existingBySource = dao.getBookBySourceUri(sourceMeta.uriString)
            if (existingBySource != null &&
                sourceMeta.lastModified > 0L &&
                sourceMeta.size > 0L &&
                existingBySource.sourceLastModified == sourceMeta.lastModified &&
                existingBySource.sourceSize == sourceMeta.size
            ) {
                return@withContext ImportOutcome.Imported(
                    bookId = existingBySource.id,
                    title = existingBySource.title,
                    alreadyExisted = true,
                    updatedInPlace = false,
                )
            }
        }

        val bytes = readUriBytes(uri).getOrElse { err ->
            return@withContext ImportOutcome.Failed(displayName, err.message ?: "Read error")
        }

        importRawBytes(bytes, displayName, sourceMeta = sourceMeta)
    }

    suspend fun importFromFile(file: File): ImportOutcome = withContext(Dispatchers.IO) {
        val sourceMeta = if (file.exists() && file.isFile) {
            SourceFileMeta(
                uriString = Uri.fromFile(file).toString(),
                lastModified = file.lastModified(),
                size = file.length(),
            )
        } else {
            null
        }
        if (sourceMeta != null) {
            val existingBySource = dao.getBookBySourceUri(sourceMeta.uriString)
            if (existingBySource != null &&
                sourceMeta.lastModified > 0L &&
                sourceMeta.size > 0L &&
                existingBySource.sourceLastModified == sourceMeta.lastModified &&
                existingBySource.sourceSize == sourceMeta.size
            ) {
                return@withContext ImportOutcome.Imported(
                    bookId = existingBySource.id,
                    title = existingBySource.title,
                    alreadyExisted = true,
                    updatedInPlace = false,
                )
            }
        }
        val bytes = runCatching { file.readBytes() }.getOrElse { err ->
            return@withContext ImportOutcome.Failed(file.name, err.message ?: "Read error")
        }
        importRawBytes(bytes, file.name, sourceMeta = sourceMeta)
    }

    suspend fun importRawBytes(
        bytes: ByteArray,
        originalFileName: String,
        sourceMeta: SourceFileMeta? = null,
    ): ImportOutcome = withContext(Dispatchers.IO) {
        mutationMutex.withLock {
            val sha256 = BookParserEngine.sha256Hex(bytes)

            val existingBySource = sourceMeta?.let { dao.getBookBySourceUri(it.uriString) }
            if (existingBySource != null) {
                if (existingBySource.sha256 == sha256) {
                    dao.updateBookSourceMetadata(
                        bookId = existingBySource.id,
                        sourceUri = sourceMeta.uriString,
                        lastModified = sourceMeta.lastModified,
                        size = sourceMeta.size,
                    )
                    return@withLock ImportOutcome.Imported(
                        bookId = existingBySource.id,
                        title = existingBySource.title,
                        alreadyExisted = true,
                        updatedInPlace = false,
                    )
                }
                return@withLock updateExistingBookInPlace(
                    existing = existingBySource,
                    bytes = bytes,
                    newSha256 = sha256,
                    originalFileName = originalFileName,
                    sourceMeta = sourceMeta,
                )
            }

            val existingBySha = dao.getBookBySha256(sha256)
            if (existingBySha != null) {
                if (sourceMeta != null && existingBySha.sourceUri == null) {
                    dao.updateBookSourceMetadata(
                        bookId = existingBySha.id,
                        sourceUri = sourceMeta.uriString,
                        lastModified = sourceMeta.lastModified,
                        size = sourceMeta.size,
                    )
                }
                return@withLock ImportOutcome.Imported(
                    bookId = existingBySha.id,
                    title = existingBySha.title,
                    alreadyExisted = true,
                    updatedInPlace = false,
                )
            }

            // Auto-link and update in-place a previously imported unlinked book matching the same filename
            if (sourceMeta != null && originalFileName.isNotBlank()) {
                val unlinked = dao.getBooksByOriginalFileName(originalFileName).filter { it.sourceUri == null }
                if (unlinked.size == 1) {
                    return@withLock updateExistingBookInPlace(
                        existing = unlinked.first(),
                        bytes = bytes,
                        newSha256 = sha256,
                        originalFileName = originalFileName,
                        sourceMeta = sourceMeta,
                    )
                }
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
                    val safeFileName = sanitizeStoredFileName(originalFileName, doc)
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
                        sourceMeta = sourceMeta,
                    )

                    ImportOutcome.Imported(
                        bookId = bookId,
                        title = doc.metadata.title,
                        alreadyExisted = false,
                        updatedInPlace = false,
                    )
                }
            }
        }
    }

    /**
     * Checks whether the external source file for [bookId] changed (via fast lastModified+size stat).
     * Returns true ONLY if the book's bytes actually changed and it was reloaded in-place.
     */
    suspend fun checkAndReloadBookIfChanged(
        bookId: String,
        allowWatchedFolderLink: Boolean = false,
    ): Boolean = withContext(Dispatchers.IO) {
        // Fast lock-free stat check first (< 1-3ms)
        val initialEntity = dao.getBookById(bookId)?.book ?: return@withContext false
        val initialUri = when {
            !initialEntity.sourceUri.isNullOrBlank() -> initialEntity.sourceUri.toUri()
            allowWatchedFolderLink && initialEntity.originalFileName.isNotBlank() ->
                findFileInWatchedFolders(initialEntity.originalFileName)
            else -> null
        } ?: return@withContext false

        val initialMeta = querySourceMeta(initialUri) ?: return@withContext false
        if (!initialEntity.sourceUri.isNullOrBlank() &&
            initialMeta.lastModified > 0L &&
            initialMeta.size > 0L &&
            initialEntity.sourceLastModified == initialMeta.lastModified &&
            initialEntity.sourceSize == initialMeta.size
        ) {
            return@withContext false
        }

        mutationMutex.withLock {
            val entity = dao.getBookById(bookId)?.book ?: return@withLock false
            val resolvedUri = if (!entity.sourceUri.isNullOrBlank()) entity.sourceUri.toUri() else initialUri
            val meta = querySourceMeta(resolvedUri) ?: return@withLock false

            if (!entity.sourceUri.isNullOrBlank() &&
                meta.lastModified > 0L &&
                meta.size > 0L &&
                entity.sourceLastModified == meta.lastModified &&
                entity.sourceSize == meta.size
            ) {
                return@withLock false
            }

            // Read & parse with a brief retry in case `adb push` is still flushing bytes
            for (attempt in 0..1) {
                val bytes = readUriBytes(resolvedUri).getOrNull()
                if (bytes == null || bytes.isEmpty()) {
                    if (attempt == 0) {
                        delay(180L)
                        continue
                    }
                    return@withLock false
                }
                val newSha = BookParserEngine.sha256Hex(bytes)
                if (newSha == entity.sha256) {
                    dao.updateBookSourceMetadata(
                        bookId = entity.id,
                        sourceUri = meta.uriString,
                        lastModified = meta.lastModified,
                        size = meta.size,
                    )
                    return@withLock false
                }
                val outcome = updateExistingBookInPlace(
                    existing = entity,
                    bytes = bytes,
                    newSha256 = newSha,
                    originalFileName = entity.originalFileName.ifBlank {
                        resolveDisplayName(resolvedUri) ?: "book.fb2"
                    },
                    sourceMeta = meta,
                )
                if (outcome is ImportOutcome.Imported && outcome.updatedInPlace) {
                    return@withLock true
                }
                if (attempt == 0) {
                    delay(180L)
                }
            }
            false
        }
    }

    private suspend fun updateExistingBookInPlace(
        existing: BookEntity,
        bytes: ByteArray,
        newSha256: String,
        originalFileName: String,
        sourceMeta: SourceFileMeta?,
    ): ImportOutcome {
        val duplicateBySha = dao.getBookBySha256(newSha256)
        if (duplicateBySha != null && duplicateBySha.id != existing.id) {
            return ImportOutcome.Imported(
                bookId = duplicateBySha.id,
                title = duplicateBySha.title,
                alreadyExisted = true,
                updatedInPlace = false,
            )
        }

        val bookId = existing.id
        val bookDir = File(booksStorageRoot(), bookId).apply { mkdirs() }
        val tempImagesDir = File(bookDir, "images_tmp_${System.currentTimeMillis()}").apply { mkdirs() }

        return when (val parsed = parserEngine.parseBytes(bytes, DirectoryAssetSink(tempImagesDir))) {
            is BookParseResult.Error -> {
                tempImagesDir.deleteRecursively()
                ImportOutcome.Failed(originalFileName, parsed.error.message)
            }
            is BookParseResult.Success -> {
                val finalImagesDir = bookImagesDir(bookId)
                finalImagesDir.deleteRecursively()
                if (!tempImagesDir.renameTo(finalImagesDir)) {
                    tempImagesDir.copyRecursively(finalImagesDir, overwrite = true)
                    tempImagesDir.deleteRecursively()
                }
                val remappedAssets = parsed.document.extractedAssets.mapValues { (_, path) ->
                    if (path.startsWith(tempImagesDir.absolutePath)) {
                        finalImagesDir.absolutePath + path.removePrefix(tempImagesDir.absolutePath)
                    } else {
                        path
                    }
                }
                val doc = parsed.document.copy(extractedAssets = remappedAssets)

                val safeFileName = sanitizeStoredFileName(originalFileName, doc)
                val storedBookFile = File(bookDir, safeFileName)
                storedBookFile.writeBytes(bytes)
                if (existing.filePath != storedBookFile.absolutePath) {
                    runCatching { File(existing.filePath).delete() }
                }

                val cachedCoverPath = cacheWebpCover(bookId, doc)
                if (cachedCoverPath == null && existing.coverPath != null) {
                    runCatching { File(existing.coverPath).delete() }
                }
                DomBinaryCache.write(domCacheFile(bookId), doc)

                // Evict transient RAM/pagination caches BEFORE Room emits the bumped content_revision
                onBeforeBookUpdated?.invoke(bookId)

                updateBookInRoomPreservingUserState(
                    existing = existing,
                    newSha256 = newSha256,
                    storedFile = storedBookFile,
                    originalFileName = originalFileName,
                    coverPath = cachedCoverPath,
                    document = doc,
                    sourceMeta = sourceMeta,
                )

                ImportOutcome.Imported(
                    bookId = bookId,
                    title = doc.metadata.title,
                    alreadyExisted = true,
                    updatedInPlace = true,
                )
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

    suspend fun addAndScanWatchedFolder(treeUri: Uri): WatchedFolderScanSummary = withContext(Dispatchers.IO) {
        val docTree = DocumentFile.fromTreeUri(context, treeUri) ?: return@withContext WatchedFolderScanSummary()
        val folderName = docTree.name ?: treeUri.lastPathSegment ?: "Books"
        val folderId = UUID.nameUUIDFromBytes(treeUri.toString().toByteArray()).toString()
        val summary = scanDocumentTreeRecursive(docTree)
        dao.upsertWatchedFolder(
            WatchedFolderEntity(
                id = folderId,
                treeUri = treeUri.toString(),
                displayName = folderName,
                lastScannedAt = System.currentTimeMillis(),
                bookCount = summary.totalMatched,
            ),
        )
        summary
    }

    suspend fun rescanAllWatchedFolders(): WatchedFolderScanSummary = withContext(Dispatchers.IO) {
        var newlyImported = 0
        var totalMatched = 0
        val updatedIds = mutableListOf<String>()
        for (folder in dao.getAllWatchedFolders()) {
            val uri = folder.treeUri.toUri()
            val tree = DocumentFile.fromTreeUri(context, uri) ?: continue
            val sub = scanDocumentTreeRecursive(tree)
            newlyImported += sub.newlyImported
            totalMatched += sub.totalMatched
            updatedIds += sub.updatedBookIds
            dao.upsertWatchedFolder(
                folder.copy(
                    lastScannedAt = System.currentTimeMillis(),
                    bookCount = sub.totalMatched,
                ),
            )
        }
        WatchedFolderScanSummary(
            newlyImported = newlyImported,
            updatedBookIds = updatedIds.distinct(),
            totalMatched = totalMatched,
        )
    }

    private suspend fun scanDocumentTreeRecursive(dir: DocumentFile): WatchedFolderScanSummary {
        var newlyImported = 0
        var totalMatched = 0
        val updatedIds = mutableListOf<String>()
        for (child in dir.listFiles()) {
            if (child.isDirectory) {
                val sub = scanDocumentTreeRecursive(child)
                newlyImported += sub.newlyImported
                totalMatched += sub.totalMatched
                updatedIds += sub.updatedBookIds
            } else {
                val name = child.name ?: continue
                if (isSupportedBookFileName(name)) {
                    val res = importFromUri(child.uri, name)
                    if (res is ImportOutcome.Imported) {
                        totalMatched++
                        if (!res.alreadyExisted) {
                            newlyImported++
                        } else if (res.updatedInPlace) {
                            updatedIds += res.bookId
                        }
                    }
                }
            }
        }
        return WatchedFolderScanSummary(
            newlyImported = newlyImported,
            updatedBookIds = updatedIds,
            totalMatched = totalMatched,
        )
    }

    private suspend fun findFileInWatchedFolders(targetFileName: String): Uri? {
        for (folder in dao.getAllWatchedFolders()) {
            val tree = runCatching { DocumentFile.fromTreeUri(context, folder.treeUri.toUri()) }.getOrNull()
                ?: continue
            val found = findFileInTreeRecursive(tree, targetFileName)
            if (found != null) return found
        }
        return null
    }

    private fun findFileInTreeRecursive(dir: DocumentFile, targetFileName: String): Uri? {
        for (child in dir.listFiles()) {
            if (child.isDirectory) {
                val nested = findFileInTreeRecursive(child, targetFileName)
                if (nested != null) return nested
            } else if (child.name.equals(targetFileName, ignoreCase = true)) {
                return child.uri
            }
        }
        return null
    }

    private fun readUriBytes(uri: Uri): Result<ByteArray> = runCatching {
        if (uri.scheme == "file") {
            File(requireNotNull(uri.path)).readBytes()
        } else {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error("Unable to open input stream")
        }
    }

    private fun sanitizeStoredFileName(originalFileName: String, doc: BookDocument): String =
        originalFileName.replace(Regex("[^a-zA-Z0-9._\\- ()А-Яа-яЁё]"), "_")
            .ifBlank { "book.${doc.metadata.format.name.lowercase()}" }

    private suspend fun resolveOrCreateSeriesId(seriesName: String?): String? =
        seriesName?.trim()?.takeIf { it.isNotEmpty() }?.let { sName ->
            val existingSeries = dao.getSeriesByName(sName)
            if (existingSeries != null) {
                existingSeries.id
            } else {
                val newId = UUID.randomUUID().toString()
                dao.insertSeries(SeriesEntity(id = newId, name = sName))
                dao.getSeriesByName(sName)?.id ?: newId
            }
        }

    private suspend fun syncBookAuthors(bookId: String, document: BookDocument) {
        val authorRefs = mutableListOf<BookAuthorCrossRef>()
        document.metadata.authors.forEachIndexed { index, authorInfo ->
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
    }

    private suspend fun persistBookToRoom(
        bookId: String,
        sha256: String,
        storedFile: File,
        originalFileName: String,
        coverPath: String?,
        document: BookDocument,
        sourceMeta: SourceFileMeta? = null,
    ) {
        val meta = document.metadata
        val now = System.currentTimeMillis()
        val seriesId = resolveOrCreateSeriesId(meta.seriesName)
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
            sourceUri = sourceMeta?.uriString,
            sourceLastModified = sourceMeta?.lastModified ?: 0L,
            sourceSize = sourceMeta?.size ?: 0L,
            contentRevision = 1,
        )
        dao.upsertBook(entity)
        syncBookAuthors(bookId, document)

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

    /**
     * Uses SQL UPDATE (dao.updateBook) instead of INSERT OR REPLACE so foreign-key children
     * (reading_positions, bookmarks, quotes_notes, shelf_books, reading_sessions) are never cascaded.
     */
    private suspend fun updateBookInRoomPreservingUserState(
        existing: BookEntity,
        newSha256: String,
        storedFile: File,
        originalFileName: String,
        coverPath: String?,
        document: BookDocument,
        sourceMeta: SourceFileMeta?,
    ) {
        val meta = document.metadata
        val seriesId = resolveOrCreateSeriesId(meta.seriesName)
        val updated = buildUpdatedBookEntityForInPlaceReload(
            existing = existing,
            newSha256 = newSha256,
            storedFile = storedFile,
            originalFileName = originalFileName,
            coverPath = coverPath,
            document = document,
            seriesId = seriesId,
            sourceMeta = sourceMeta,
        )
        dao.updateBook(updated)
        dao.deleteBookAuthorRefs(existing.id)
        syncBookAuthors(existing.id, document)

        database.upsertFtsEntry(
            bookId = existing.id,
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
        internal fun buildUpdatedBookEntityForInPlaceReload(
            existing: BookEntity,
            newSha256: String,
            storedFile: File,
            originalFileName: String,
            coverPath: String?,
            document: BookDocument,
            seriesId: String?,
            sourceMeta: SourceFileMeta?,
        ): BookEntity {
            val meta = document.metadata
            val totalChars = document.totalChars
            val estimatedPages = (totalChars / 1550).coerceAtLeast(1)
            return existing.copy(
                sha256 = newSha256,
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
                sourceUri = sourceMeta?.uriString ?: existing.sourceUri,
                sourceLastModified = sourceMeta?.lastModified ?: existing.sourceLastModified,
                sourceSize = sourceMeta?.size ?: existing.sourceSize,
                contentRevision = existing.contentRevision + 1,
            )
        }

        fun isSupportedBookFileName(name: String): Boolean {
            val lower = name.trim().lowercase()
            return lower.endsWith(".fb2") ||
                lower.endsWith(".fb2.zip") ||
                lower.endsWith(".fbz") ||
                lower.endsWith(".fb3") ||
                lower.endsWith(".epub") ||
                lower.endsWith(".epub.zip") ||
                lower.endsWith(".zip")
        }
    }
}
