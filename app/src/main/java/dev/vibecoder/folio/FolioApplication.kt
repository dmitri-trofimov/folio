package dev.vibecoder.folio

import android.app.Application
import dev.vibecoder.folio.core.data.db.FolioDatabase
import dev.vibecoder.folio.core.data.prefs.FolioPreferencesRepository
import dev.vibecoder.folio.core.data.repo.BookImportManager
import dev.vibecoder.folio.core.data.repo.FolioRepository
import dev.vibecoder.folio.core.data.repo.ReaderStartupCacheStore
import dev.vibecoder.folio.core.domain.InstantStartupSnapshot
import dev.vibecoder.folio.core.parser.BookParserEngine
import dev.vibecoder.folio.ui.theme.ReaderFontRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(application: Application) {
    val startupCache = ReaderStartupCacheStore(application)
    val initialSnapshot: InstantStartupSnapshot? = startupCache.loadSnapshotSync()

    val parserEngine = BookParserEngine()
    val database = FolioDatabase.build(application)
    val preferences = FolioPreferencesRepository(application)
    val importManager = BookImportManager(application, database, parserEngine)
    val repository = FolioRepository(database, importManager, parserEngine, startupCache)
    val fontRegistry = ReaderFontRegistry(application)

    private val warmupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        val snap = initialSnapshot
        if (snap != null && snap.lastScreenWasReader) {
            val bookId = snap.activeBookId ?: snap.pageData?.bookId
            if (!bookId.isNullOrBlank()) {
                repository.prefetchBookDocument(bookId)
                snap.pageData?.takeIf { it.bookId == bookId }?.let { pageData ->
                    startupCache.prefetchPaginated(bookId, pageData.paginationConfig.configHash())
                }
                warmupScope.launch {
                    runCatching { fontRegistry.resolveComposeFontFamily(snap.readerSettings.fontFamily) }
                }
            }
        }
    }
}

class FolioApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
