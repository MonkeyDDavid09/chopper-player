package com.chopper.player.ui

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.chopper.player.data.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LibraryController(context: Context) {
    private val appContext = context.applicationContext
    val store = Store(appContext)
    val metadata = MetadataClient(store)
    val scraper = Scraper(store, metadata)
    val subtitleClient = SubtitleClient(store)

    var items by mutableStateOf<List<MediaItem>>(emptyList())
        private set
    var version by mutableIntStateOf(0)
        private set
    var status by mutableStateOf<String?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var accent by mutableStateOf(store.accentName)
        private set

    fun bump() { version++ }
    fun updateAccent(name: String) { accent = name; store.accentName = name }
    fun updateStatus(text: String?) { status = text }

    fun loadCached() {
        items = store.loadLibrary()
        bump()
    }

    fun save() {
        val snapshot = items
        Thread { runCatching { store.saveLibrary(snapshot) } }.start()
    }

    fun refresh(scope: CoroutineScope, forceRescrape: Boolean = false) {
        val folder = store.folderUri ?: run {
            status = "Pick your videos folder first."
            return
        }
        if (busy) return
        busy = true
        status = "Scanning folder…"
        scope.launch {
            try {
                val merged = withContext(Dispatchers.IO) {
                    val scanned = Scanner.scan(appContext, Uri.parse(folder))
                    Scanner.merge(items, scanned)
                }
                items = merged
                bump()
                status = "Found ${merged.size} videos. Scraping metadata…"
                val matched = withContext(Dispatchers.IO) {
                    scraper.scrapeAll(merged, force = forceRescrape) { done, total, title ->
                        if (total > 0) {
                            status = "Scraping $done/$total" +
                                if (title.isNotBlank()) " · $title" else ""
                        }
                    }
                }
                withContext(Dispatchers.IO) { store.saveLibrary(merged) }
                items = merged.toList()
                bump()
                status = "Library ready: ${merged.size} videos, $matched matched, " +
                    "${merged.size - matched} need fixing."
            } catch (e: Exception) {
                status = "Scan failed: ${e.message ?: "unknown error"}. " +
                    "Re-pick the folder if permission expired."
            } finally {
                busy = false
            }
        }
    }

    fun onFolderPicked(scope: CoroutineScope, uri: Uri) {
        runCatching {
            appContext.contentResolver.takePersistableUriPermission(
                uri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        store.folderUri = uri.toString()
        store.folderLabel = Uri.decode(uri.lastPathSegment ?: "Videos folder")
            .substringAfterLast(':').ifBlank { "Videos folder" }
        refresh(scope)
    }

    fun updateProgress(item: MediaItem, progressMs: Long, durationMs: Long, watched: Boolean) {
        item.progressMs = progressMs
        if (durationMs > 0) item.durationMs = durationMs
        item.watched = watched
        if (watched) item.progressMs = durationMs
        save()
        bump()
    }

    fun toggleWatched(item: MediaItem) {
        item.watched = !item.watched
        if (!item.watched && item.durationMs > 0 && item.progressMs >= item.durationMs) {
            item.progressMs = 0
        }
        save(); bump()
    }

    fun groups(): List<MediaGroup> = groupItems(items)
}
