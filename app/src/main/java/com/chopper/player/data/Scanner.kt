package com.chopper.player.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract

data class ScannedFile(val uri: Uri, val name: String, val size: Long, val modified: Long)

/** Recursive SAF tree scan. Folder names are used ONLY to traverse, never for recognition. */
object Scanner {
    fun scan(context: Context, treeUri: Uri): List<ScannedFile> {
        val resolver = context.contentResolver
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val results = mutableListOf<ScannedFile>()
        val stack = ArrayDeque<String>()
        stack.add(rootDocId)
        var guard = 0
        while (stack.isNotEmpty() && guard++ < 5000) {
            val parentId = stack.removeLast()
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            )
            runCatching {
                resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    val idIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                    val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                    while (cursor.moveToNext()) {
                        val docId = cursor.getString(idIdx) ?: continue
                        val name = cursor.getString(nameIdx) ?: continue
                        val mime = cursor.getString(mimeIdx)
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            stack.add(docId)
                        } else if (FilenameParser.isVideo(name) || FilenameParser.isSubtitle(name)) {
                            val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                            results.add(
                                ScannedFile(
                                    uri, name,
                                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0,
                                    if (modIdx >= 0 && !cursor.isNull(modIdx)) cursor.getLong(modIdx) else 0,
                                )
                            )
                        }
                    }
                }
            }
        }
        return results
    }

    /** Merge a fresh scan into the existing library, preserving matches/progress/locks. */
    fun merge(existing: List<MediaItem>, scanned: List<ScannedFile>): List<MediaItem> {
        val videos = scanned.filter { FilenameParser.isVideo(it.name) }
        val subsByBase = scanned.filter { FilenameParser.isSubtitle(it.name) }
            .associateBy { FilenameParser.baseName(it.name).lowercase() }
        val byId = existing.associateBy { it.id }
        return videos.map { file ->
            val sub = subsByBase[FilenameParser.baseName(file.name).lowercase()]
                // also accept Movie.en.srt style
                ?: scanned.firstOrNull {
                    FilenameParser.isSubtitle(it.name) &&
                        it.name.lowercase().startsWith(FilenameParser.baseName(file.name).lowercase() + ".")
                }
            val old = byId[file.uri.toString()]
            if (old != null) {
                old.copy(sizeBytes = file.size, modifiedMs = file.modified).apply {
                    // copy() drops mutable match fields set after construction; restore them.
                    type = old.type; matchedTitle = old.matchedTitle; matchedYear = old.matchedYear
                    posterUrl = old.posterUrl; backdropUrl = old.backdropUrl; overview = old.overview
                    genres = old.genres; rating = old.rating; runtimeMin = old.runtimeMin
                    matchSource = old.matchSource; matchId = old.matchId; confidence = old.confidence
                    locked = old.locked; episodeTitle = old.episodeTitle; stillUrl = old.stillUrl
                    subtitleUri = sub?.uri?.toString() ?: old.subtitleUri
                    downloadedSubtitlePath = old.downloadedSubtitlePath
                    progressMs = old.progressMs; durationMs = old.durationMs; watched = old.watched
                    addedMs = old.addedMs; seasonOverride = old.seasonOverride
                    episodeOverride = old.episodeOverride
                }
            } else {
                MediaItem(
                    id = file.uri.toString(), fileName = file.name,
                    sizeBytes = file.size, modifiedMs = file.modified,
                    parsed = FilenameParser.parse(file.name),
                    subtitleUri = sub?.uri?.toString(),
                )
            }
        }
    }
}
