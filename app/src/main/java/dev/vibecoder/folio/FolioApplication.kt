package dev.vibecoder.folio

import android.app.Application
import dev.vibecoder.folio.core.data.db.FolioDatabase
import dev.vibecoder.folio.core.data.prefs.FolioPreferencesRepository
import dev.vibecoder.folio.core.data.repo.BookImportManager
import dev.vibecoder.folio.core.data.repo.FolioRepository
import dev.vibecoder.folio.core.parser.BookParserEngine
import dev.vibecoder.folio.ui.theme.ReaderFontRegistry

class AppContainer(application: Application) {
    val parserEngine = BookParserEngine()
    val database = FolioDatabase.build(application)
    val preferences = FolioPreferencesRepository(application)
    val importManager = BookImportManager(application, database, parserEngine)
    val repository = FolioRepository(database, importManager, parserEngine)
    val fontRegistry = ReaderFontRegistry(application)
}

class FolioApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
