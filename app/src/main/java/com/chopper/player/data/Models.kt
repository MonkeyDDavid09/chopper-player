package com.chopper.player.data

enum class MediaType { MOVIE, SHOW, ANIME, UNKNOWN }

/** One cast or crew member. [imageUrl] is a face photo when a source provides one. */
data class Credit(
    val name: String,
    val role: String? = null,
    val imageUrl: String? = null,
)

data class ParsedName(
    val title: String,
    val year: Int? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val episodeEnd: Int? = null,
    val absoluteEpisode: Int? = null,
    val quality: String? = null,
    val languages: List<String> = emptyList(),
    val isEpisode: Boolean = false,
)

data class MediaItem(
    val id: String,                 // SAF document uri string (stable identity)
    val fileName: String,
    val sizeBytes: Long = 0,
    val modifiedMs: Long = 0,
    val parsed: ParsedName,
    var type: MediaType = MediaType.UNKNOWN,
    var matchedTitle: String? = null,
    var matchedYear: Int? = null,
    var posterUrl: String? = null,
    var backdropUrl: String? = null,
    var overview: String? = null,
    var genres: List<String> = emptyList(),
    var cast: List<Credit> = emptyList(),
    var crew: List<Credit> = emptyList(),
    var rating: Double? = null,
    var runtimeMin: Int? = null,
    var matchSource: String? = null,   // TMDB / TVMaze / AniList / iTunes / Manual
    var matchId: String? = null,
    var confidence: Double = 0.0,
    var locked: Boolean = false,       // user-fixed: never overwritten by rescans
    var episodeTitle: String? = null,
    var stillUrl: String? = null,
    var subtitleUri: String? = null,   // external .srt/.ass next to the video
    var downloadedSubtitlePath: String? = null,
    var progressMs: Long = 0,
    var durationMs: Long = 0,
    var watched: Boolean = false,
    var addedMs: Long = System.currentTimeMillis(),
    var seasonOverride: Int? = null,
    var episodeOverride: Int? = null,
) {
    val displayTitle: String get() = matchedTitle ?: parsed.title
    val displayYear: Int? get() = matchedYear ?: parsed.year
    val season: Int? get() = seasonOverride ?: parsed.season
    val episode: Int? get() = episodeOverride ?: parsed.episode
    val isMatched: Boolean get() = matchedTitle != null && confidence >= MATCH_THRESHOLD
    val groupKey: String
        get() = when {
            matchId != null && type != MediaType.MOVIE -> "${matchSource}:${matchId}"
            matchId != null -> "movie:${matchSource}:${matchId}"
            else -> "parsed:${type}:${FilenameParser.normalize(parsed.title)}"
        }
    val progressFraction: Float
        get() = if (durationMs > 0) (progressMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

    companion object { const val MATCH_THRESHOLD = 0.62 }
}

/** A group shown as one poster: a show/anime with episodes, or a movie (maybe several versions). */
data class MediaGroup(
    val key: String,
    val items: List<MediaItem>,
) {
    val first: MediaItem get() = items.first()
    val title: String get() = first.displayTitle
    val type: MediaType get() = first.type
    val posterUrl: String? get() = first.posterUrl
    val backdropUrl: String? get() = first.backdropUrl
    val year: Int? get() = first.displayYear
    val rating: Double? get() = first.rating
    val isShow: Boolean get() = type == MediaType.SHOW || type == MediaType.ANIME
    /** True when at least one file in the group has metadata. Unmatched groups go to Others. */
    val isMatched: Boolean get() = items.any { it.isMatched }
    val episodeCount: Int get() = items.size
    val watchedCount: Int get() = items.count { it.watched }
    val latestAdded: Long get() = items.maxOf { it.addedMs }
    val continueItem: MediaItem?
        get() = items.filter { it.progressMs > 5_000 && !it.watched }
            .maxByOrNull { it.progressMs }
    val sortedEpisodes: List<MediaItem>
        get() = items.sortedWith(
            compareBy<MediaItem>({ it.season ?: 0 }, { it.episode ?: it.parsed.absoluteEpisode ?: 0 }, { it.fileName })
        )
}

data class MatchCandidate(
    val source: String,
    val id: String,
    val title: String,
    val year: Int? = null,
    val type: MediaType,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val overview: String? = null,
    val genres: List<String> = emptyList(),
    val cast: List<Credit> = emptyList(),
    val crew: List<Credit> = emptyList(),
    val rating: Double? = null,
    val runtimeMin: Int? = null,
)

fun groupItems(items: List<MediaItem>): List<MediaGroup> =
    items.groupBy { it.groupKey }.values.map { MediaGroup(it.first().groupKey, it) }
