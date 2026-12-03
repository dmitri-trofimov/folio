package dev.vibecoder.folio

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.vibecoder.folio.core.domain.ImportOutcome
import dev.vibecoder.folio.ui.components.OfflineBitmapCache
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Headless ADB automation bridge allowing a desktop agent to clear caches or hot-reload changed
 * books synchronously from `adb shell am broadcast` with structured JSON output.
 *
 * Examples:
 * - Clear all caches:
 *   `adb shell am broadcast -p dev.vibecoder.folio -a dev.vibecoder.folio.ACTION_CLEAR_CACHE`
 * - Clear cache for a specific book:
 *   `adb shell am broadcast -p dev.vibecoder.folio -a dev.vibecoder.folio.ACTION_CLEAR_CACHE --es book_id <id>`
 * - Hot-reload changed books from Watched Folders (e.g. Books) + active book:
 *   `adb shell am broadcast -p dev.vibecoder.folio -a dev.vibecoder.folio.ACTION_RELOAD`
 * - Hot-reload a specific book by file name:
 *   `adb shell am broadcast -p dev.vibecoder.folio -a dev.vibecoder.folio.ACTION_RELOAD --es file_name my_book.fb2`
 */
class FolioDevCommandReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != ACTION_CLEAR_CACHE && action != ACTION_RELOAD) return

        val pendingResult = goAsync()
        val app = context.applicationContext as? FolioApplication
        if (app == null) {
            pendingResult.setResult(Activity.RESULT_CANCELED, """{"status":"error","reason":"no_application"}""", null)
            pendingResult.finish()
            return
        }

        val container = app.container
        val repo = container.repository

        receiverScope.launch {
            try {
                when (action) {
                    ACTION_CLEAR_CACHE -> {
                        val bookId = intent.getStringExtra(EXTRA_BOOK_ID)?.takeIf { it.isNotBlank() }
                        if (bookId != null) {
                            OfflineBitmapCache.evictBook(bookId)
                            repo.clearBookCache(bookId, bumpRevision = true)
                            pendingResult.setResult(
                                Activity.RESULT_OK,
                                """{"status":"ok","action":"clear_cache","scope":"book","bookId":"${escapeJson(bookId)}"}""",
                                null,
                            )
                        } else {
                            OfflineBitmapCache.clear()
                            repo.clearAllCaches(bumpRevisions = true)
                            pendingResult.setResult(
                                Activity.RESULT_OK,
                                """{"status":"ok","action":"clear_cache","scope":"all"}""",
                                null,
                            )
                        }
                    }

                    ACTION_RELOAD -> {
                        val bookId = intent.getStringExtra(EXTRA_BOOK_ID)?.takeIf { it.isNotBlank() }
                        val fileName = intent.getStringExtra(EXTRA_FILE_NAME)?.takeIf { it.isNotBlank() }
                        val path = intent.getStringExtra(EXTRA_PATH)?.takeIf { it.isNotBlank() }
                        val updatedIds = LinkedHashSet<String>()
                        var newlyImported = 0

                        when {
                            path != null -> {
                                val file = File(path)
                                val outcomes = when {
                                    file.isDirectory -> repo.importManager.scanDirectoryFiles(file)
                                    file.isFile -> listOf(repo.importManager.importFromFile(file))
                                    else -> emptyList()
                                }
                                for (outcome in outcomes.filterIsInstance<ImportOutcome.Imported>()) {
                                    if (outcome.updatedInPlace) {
                                        repo.evictTransientBookCaches(outcome.bookId)
                                        OfflineBitmapCache.evictBook(outcome.bookId)
                                        updatedIds += outcome.bookId
                                    } else if (!outcome.alreadyExisted) {
                                        newlyImported++
                                    }
                                }
                            }
                            bookId != null -> {
                                if (repo.refreshBookFromSource(bookId, allowWatchedFolderLink = true)) {
                                    OfflineBitmapCache.evictBook(bookId)
                                    updatedIds += bookId
                                }
                            }
                            fileName != null -> {
                                val matched = repo.findBooksByFileName(fileName)
                                for (id in matched) {
                                    if (repo.refreshBookFromSource(id, allowWatchedFolderLink = true)) {
                                        OfflineBitmapCache.evictBook(id)
                                        updatedIds += id
                                    }
                                }
                                if (matched.isEmpty()) {
                                    val summary = repo.rescanWatchedFoldersAndRefresh()
                                    summary.updatedBookIds.forEach {
                                        OfflineBitmapCache.evictBook(it)
                                        updatedIds += it
                                    }
                                    newlyImported += summary.newlyImported
                                }
                            }
                            else -> {
                                val summary = repo.rescanWatchedFoldersAndRefresh()
                                summary.updatedBookIds.forEach {
                                    OfflineBitmapCache.evictBook(it)
                                    updatedIds += it
                                }
                                newlyImported += summary.newlyImported
                                val activeId = container.preferences.state.first().activeBookId
                                if (!activeId.isNullOrBlank() && activeId !in updatedIds) {
                                    if (repo.refreshBookFromSource(activeId, allowWatchedFolderLink = true)) {
                                        OfflineBitmapCache.evictBook(activeId)
                                        updatedIds += activeId
                                    }
                                }
                            }
                        }

                        val idsJson = updatedIds.joinToString(",") { "\"${escapeJson(it)}\"" }
                        pendingResult.setResult(
                            Activity.RESULT_OK,
                            """{"status":"ok","action":"reload","updated":${updatedIds.size},"imported":$newlyImported,"bookIds":[$idsJson]}""",
                            null,
                        )
                    }
                }
            } catch (t: Throwable) {
                pendingResult.setResult(
                    Activity.RESULT_CANCELED,
                    """{"status":"error","reason":"${escapeJson(t.message ?: t.javaClass.simpleName)}"}""",
                    null,
                )
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun escapeJson(raw: String): String =
        raw.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")

    companion object {
        const val ACTION_CLEAR_CACHE = "dev.vibecoder.folio.ACTION_CLEAR_CACHE"
        const val ACTION_RELOAD = "dev.vibecoder.folio.ACTION_RELOAD"

        const val EXTRA_BOOK_ID = "book_id"
        const val EXTRA_FILE_NAME = "file_name"
        const val EXTRA_PATH = "path"

        private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
