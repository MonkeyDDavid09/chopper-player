package com.chopper.player.ui

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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

    // In-app update state
    var update by mutableStateOf<AppUpdate?>(null)
        private set
    var updateChecking by mutableStateOf(false)
        private set
    var updateError by mutableStateOf<String?>(null)
        private set
    var updateDownloading by mutableStateOf(false)
        private set
    var updateProgress by mutableFloatStateOf(0f)
        private set
    var updateApkPath by mutableStateOf<String?>(null)
        private set
    var updateInstallLaunched by mutableStateOf(false)
        private set
    private val mainHandler = Handler(Looper.getMainLooper())

    fun currentVersion(): String = Updater.currentVersion(appContext)

    /** Checks GitHub Releases. [silent] hides the "already latest" / error text. */
    fun checkForUpdate(silent: Boolean = false) {
        if (updateChecking || updateDownloading) return
        updateChecking = true
        updateError = null
        Thread {
            val found = runCatching { Updater.checkForUpdate(currentVersion()) }.getOrNull()
            mainHandler.post {
                updateChecking = false
                if (found != null) {
                    update = found
                    updateApkPath = null
                    updateProgress = 0f
                    updateInstallLaunched = false
                } else if (!silent) {
                    updateError = "You already have the latest version (v${currentVersion()})."
                }
            }
        }.start()
    }

    fun dismissUpdate() {
        update = null
        updateError = null
    }

    fun markInstallLaunched() { updateInstallLaunched = true }

    /** Downloads the available update APK with progress. */
    fun downloadUpdate() {
        val target = update ?: return
        if (updateDownloading) return
        updateDownloading = true
        updateProgress = 0f
        updateError = null
        updateInstallLaunched = false
        Thread {
            val file = runCatching {
                Updater.downloadApk(appContext, target) { p ->
                    mainHandler.post { updateProgress = p }
                }
            }.getOrNull()
            mainHandler.post {
                updateDownloading = false
                if (file != null) {
                    updateProgress = 1f
                    updateApkPath = file.absolutePath
                } else {
                    updateError = "Download failed. Check your connection and try again."
                }
            }
        }.start()
    }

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
        val folders = store.folders()
        if (folders.isEmpty()) {
            status = "Pick your videos folder first."
            return
        }
        if (busy) return
        busy = true
        status = if (folders.size > 1) "Scanning ${folders.size} folders…" else "Scanning folder…"
        scope.launch {
            try {
                val merged = withContext(Dispatchers.IO) {
                    val scanned = folders.flatMap { folder ->
                        runCatching { Scanner.scan(appContext, Uri.parse(folder.uri)) }
                            .getOrDefault(emptyList())
                    }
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
        val label = Uri.decode(uri.lastPathSegment ?: "Videos folder")
            .substringAfterLast(':').ifBlank { "Videos folder" }
        store.addFolder(uri.toString(), label)
        refresh(scope)
    }

    fun removeFolder(scope: CoroutineScope, uri: String) {
        store.removeFolder(uri)
        runCatching {
            appContext.contentResolver.releasePersistableUriPermission(
                Uri.parse(uri),
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        val remaining = store.folders().map { it.uri }
        items = items.filter { item -> remaining.any { item.id.startsWith(it) } }
        bump()
        if (remaining.isEmpty()) {
            save()
            status = "Folder removed."
        } else {
            refresh(scope)
        }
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
