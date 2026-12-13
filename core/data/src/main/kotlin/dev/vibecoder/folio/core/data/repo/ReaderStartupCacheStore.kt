package dev.vibecoder.folio.core.data.repo

import android.content.Context
import dev.vibecoder.folio.core.domain.AppThemeMode
import dev.vibecoder.folio.core.domain.CachedReaderPageData
import dev.vibecoder.folio.core.domain.InstantStartupSnapshot
import dev.vibecoder.folio.core.domain.PaginatedBook
import dev.vibecoder.folio.core.domain.ReaderSettings
import dev.vibecoder.folio.core.parser.FastBinaryCodec
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Two-tier startup and pagination cache:
 * 1. InstantStartupSnapshot (~3-10 KB binary in noBackupFilesDir) for zero-delay Frame-1 page rendering.
 * 2. PaginatedBook LRU cache (2 entries in memory + up to 8 binary files on disk) keyed by (bookId, configHash).
 */
class ReaderStartupCacheStore(context: Context) {

    private val appContext = context.applicationContext
    private val cacheRoot: File = appContext.noBackupFilesDir ?: appContext.filesDir
    private val snapshotFile: File = File(cacheRoot, "folio_startup_snapshot_v2.sbin")
    private val paginationDir: File = File(cacheRoot, "folio_pagination_cache")

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val snapshotWriteDispatcher = Dispatchers.IO.limitedParallelism(1)

    private val memoryLock = Any()
    private val paginatedMemoryCache = object : LinkedHashMap<String, PaginatedBook>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, PaginatedBook>?): Boolean =
            size > MAX_MEMORY_PAGINATED
    }
    private val inFlightPaginationLoads = HashMap<String, Deferred<PaginatedBook?>>()

    private val snapshotLock = Any()
    private val snapshotWriteScheduled = AtomicBoolean(false)

    @Volatile
    var latestSnapshot: InstantStartupSnapshot? = null
        private set

    /**
     * Ultra-fast (~1-3ms) synchronous read intended for Application.onCreate() so MainActivity
     * knows the target screen, theme, settings, and exact current page on Frame 1.
     */
    fun loadSnapshotSync(): InstantStartupSnapshot? {
        latestSnapshot?.let { return it }
        val loaded = FastBinaryCodec.readInstantSnapshot(snapshotFile)
        synchronized(snapshotLock) {
            if (latestSnapshot == null) {
                latestSnapshot = loaded
            }
            return latestSnapshot
        }
    }

    fun savePageSnapshotAsync(
        bookId: String,
        appThemeMode: AppThemeMode,
        readerSettings: ReaderSettings,
        pageData: CachedReaderPageData,
        lastScreenWasReader: Boolean = true,
    ) {
        val next = synchronized(snapshotLock) {
            InstantStartupSnapshot(
                lastScreenWasReader = lastScreenWasReader,
                activeBookId = bookId,
                appThemeMode = appThemeMode,
                readerSettings = readerSettings,
                pageData = pageData,
            ).also { latestSnapshot = it }
        }
        persistSnapshotAsync(next)
    }

    fun updateNavigationStateAsync(
        lastScreenWasReader: Boolean,
        activeBookId: String? = null,
    ) {
        val next = synchronized(snapshotLock) {
            val prev = latestSnapshot ?: InstantStartupSnapshot()
            val resolvedActive = activeBookId ?: prev.activeBookId
            val keptPageData = prev.pageData?.takeIf { resolvedActive == null || it.bookId == resolvedActive }
            prev.copy(
                lastScreenWasReader = lastScreenWasReader,
                activeBookId = resolvedActive,
                pageData = keptPageData,
            ).also { latestSnapshot = it }
        }
        persistSnapshotAsync(next)
    }

    fun updateThemeModeAsync(mode: AppThemeMode) {
        val next = synchronized(snapshotLock) {
            val prev = latestSnapshot ?: InstantStartupSnapshot()
            if (prev.appThemeMode == mode) return
            prev.copy(appThemeMode = mode).also { latestSnapshot = it }
        }
        persistSnapshotAsync(next)
    }

    fun updateReaderSettingsAsync(settings: ReaderSettings) {
        val next = synchronized(snapshotLock) {
            val prev = latestSnapshot ?: InstantStartupSnapshot()
            if (prev.readerSettings == settings) return
            prev.copy(readerSettings = settings).also { latestSnapshot = it }
        }
        persistSnapshotAsync(next)
    }

    fun clearPageDataForBookAsync(bookId: String) {
        val next = synchronized(snapshotLock) {
            val prev = latestSnapshot ?: return
            if (prev.pageData?.bookId != bookId) return
            prev.copy(pageData = null).also { latestSnapshot = it }
        }
        persistSnapshotAsync(next)
    }

    fun invalidateBook(bookId: String) {
        val safePrefix = "${PAGINATION_FILE_PREFIX}${sanitizeId(bookId)}_"
        synchronized(memoryLock) {
            val memKeys = paginatedMemoryCache.keys.filter { it.startsWith("$bookId|") }
            memKeys.forEach { paginatedMemoryCache.remove(it) }
            val flightKeys = inFlightPaginationLoads.keys.filter { it.startsWith("$bookId|") }
            flightKeys.forEach { inFlightPaginationLoads.remove(it)?.cancel() }
        }
        val shouldPersistSnapshot = synchronized(snapshotLock) {
            val prev = latestSnapshot
            if (prev != null && (prev.activeBookId == bookId || prev.pageData?.bookId == bookId)) {
                latestSnapshot = prev.copy(
                    lastScreenWasReader = false,
                    activeBookId = if (prev.activeBookId == bookId) null else prev.activeBookId,
                    pageData = if (prev.pageData?.bookId == bookId) null else prev.pageData,
                )
                true
            } else {
                false
            }
        }
        if (shouldPersistSnapshot) {
            latestSnapshot?.let { persistSnapshotAsync(it) }
        }
        ioScope.launch {
            runCatching {
                paginationDir.listFiles()?.forEach { f ->
                    if (f.name.startsWith(safePrefix)) {
                        f.delete()
                    }
                }
            }
        }
    }

    /**
     * Synchronously (on Dispatchers.IO) clears all cached pagination & instant page snapshot data
     * for [bookId] while preserving navigation state (so hot-reload stays inside the Reader).
     */
    suspend fun clearBookCachesSync(
        bookId: String,
        preserveNavigationState: Boolean = true,
    ) = withContext(Dispatchers.IO) {
        val safePrefix = "${PAGINATION_FILE_PREFIX}${sanitizeId(bookId)}_"
        synchronized(memoryLock) {
            val memKeys = paginatedMemoryCache.keys.filter { it.startsWith("$bookId|") }
            memKeys.forEach { paginatedMemoryCache.remove(it) }
            val flightKeys = inFlightPaginationLoads.keys.filter { it.startsWith("$bookId|") }
            flightKeys.forEach { inFlightPaginationLoads.remove(it)?.cancel() }
        }
        val nextSnapshot = synchronized(snapshotLock) {
            val prev = latestSnapshot
            if (prev != null && (prev.activeBookId == bookId || prev.pageData?.bookId == bookId)) {
                val updated = if (preserveNavigationState) {
                    prev.copy(pageData = if (prev.pageData?.bookId == bookId) null else prev.pageData)
                } else {
                    prev.copy(
                        lastScreenWasReader = false,
                        activeBookId = if (prev.activeBookId == bookId) null else prev.activeBookId,
                        pageData = if (prev.pageData?.bookId == bookId) null else prev.pageData,
                    )
                }
                latestSnapshot = updated
                updated
            } else {
                null
            }
        }
        if (nextSnapshot != null) {
            withContext(snapshotWriteDispatcher) {
                runCatching { FastBinaryCodec.writeInstantSnapshot(snapshotFile, nextSnapshot) }
            }
        }
        runCatching {
            paginationDir.listFiles()?.forEach { f ->
                if (f.name.startsWith(safePrefix)) {
                    f.delete()
                }
            }
        }
    }

    /**
     * Clears ALL pagination memory/disk caches and the instant startup snapshot file.
     * Library database, reading positions, bookmarks, quotes, and preferences remain untouched.
     */
    suspend fun clearAllCaches() = withContext(Dispatchers.IO) {
        synchronized(memoryLock) {
            paginatedMemoryCache.clear()
            inFlightPaginationLoads.values.forEach { it.cancel() }
            inFlightPaginationLoads.clear()
        }
        synchronized(snapshotLock) {
            latestSnapshot = null
        }
        withContext(snapshotWriteDispatcher) {
            runCatching { snapshotFile.delete() }
        }
        runCatching {
            paginationDir.listFiles()?.forEach { it.delete() }
        }
    }

    // ---------- PaginatedBook 2-Level Cache ----------

    fun getPaginatedInMemory(bookId: String, configHash: String): PaginatedBook? {
        val key = memKey(bookId, configHash)
        return synchronized(memoryLock) { paginatedMemoryCache[key] }
    }

    fun prefetchPaginated(bookId: String, configHash: String) {
        val key = memKey(bookId, configHash)
        synchronized(memoryLock) {
            if (paginatedMemoryCache.containsKey(key) || inFlightPaginationLoads.containsKey(key)) return
            inFlightPaginationLoads[key] = ioScope.async {
                loadFromDiskInternal(bookId, configHash, key)
            }
        }
    }

    suspend fun getOrLoadPaginated(bookId: String, configHash: String): PaginatedBook? {
        val key = memKey(bookId, configHash)
        val existingDeferred = synchronized(memoryLock) {
            paginatedMemoryCache[key]?.let { return it }
            inFlightPaginationLoads[key] ?: ioScope.async {
                loadFromDiskInternal(bookId, configHash, key)
            }.also { inFlightPaginationLoads[key] = it }
        }
        return existingDeferred.await()
    }

    fun putPaginated(bookId: String, paginated: PaginatedBook) {
        val configHash = paginated.config.configHash()
        val key = memKey(bookId, configHash)
        synchronized(memoryLock) {
            paginatedMemoryCache[key] = paginated
        }
        ioScope.launch {
            runCatching {
                if (!paginationDir.exists()) paginationDir.mkdirs()
                val file = paginationCacheFile(bookId, configHash)
                FastBinaryCodec.writePaginatedBook(file, paginated)
                pruneDiskCacheLocked()
            }
        }
    }

    private suspend fun loadFromDiskInternal(
        bookId: String,
        configHash: String,
        key: String,
    ): PaginatedBook? = withContext(Dispatchers.IO) {
        try {
            val file = paginationCacheFile(bookId, configHash)
            val loaded = FastBinaryCodec.readPaginatedBook(file)
            if (loaded != null) {
                runCatching { file.setLastModified(System.currentTimeMillis()) }
                synchronized(memoryLock) {
                    paginatedMemoryCache[key] = loaded
                }
            }
            loaded
        } finally {
            synchronized(memoryLock) {
                inFlightPaginationLoads.remove(key)
            }
        }
    }

    private fun persistSnapshotAsync(snapshot: InstantStartupSnapshot) {
        if (!snapshotWriteScheduled.compareAndSet(false, true)) return
        ioScope.launch(snapshotWriteDispatcher) {
            while (true) {
                snapshotWriteScheduled.set(false)
                val fresh = synchronized(snapshotLock) { latestSnapshot ?: snapshot }
                runCatching {
                    FastBinaryCodec.writeInstantSnapshot(snapshotFile, fresh)
                }
                if (!snapshotWriteScheduled.get()) break
            }
        }
    }

    private fun paginationCacheFile(bookId: String, configHash: String): File {
        val safeBook = sanitizeId(bookId)
        val hashHex = shortSha256(configHash)
        return File(paginationDir, "${PAGINATION_FILE_PREFIX}${safeBook}_$hashHex.pbin")
    }

    private fun pruneDiskCacheLocked() {
        val files = paginationDir.listFiles { f -> f.isFile && f.name.endsWith(".pbin") } ?: return
        if (files.size <= MAX_DISK_PAGINATION_FILES) return
        files.sortBy { it.lastModified() }
        val toDelete = files.size - MAX_DISK_PAGINATION_FILES
        for (i in 0 until toDelete) {
            files[i].delete()
        }
    }

    private fun memKey(bookId: String, configHash: String): String = "$bookId|$configHash"

    private fun sanitizeId(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(64)

    private fun shortSha256(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return buildString(16) {
            for (i in 0 until 8) {
                val b = digest[i].toInt()
                append(((b ushr 4) and 0xF).toString(16))
                append((b and 0xF).toString(16))
            }
        }
    }

    companion object {
        private const val PAGINATION_FILE_PREFIX = "v2_"
        private const val MAX_MEMORY_PAGINATED = 2
        private const val MAX_DISK_PAGINATION_FILES = 8
    }
}
