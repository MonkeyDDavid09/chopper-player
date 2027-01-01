package com.chopper.player.data

import org.json.JSONObject

/** Intro/outro ranges for one video, in milliseconds. A null field means the time is not known. */
data class SkipSegments(
    val introStartMs: Long? = null,
    val introEndMs: Long? = null,
    val outroStartMs: Long? = null,
    val outroEndMs: Long? = null,
)

/**
 * Intro/outro times from TheIntroDB (api.theintrodb.org/v4, no API key needed).
 * It covers TV shows, anime and movies from community-submitted times.
 * Uses the match already on the item:
 *  - AniList match -> anilist_id (+ episode number)
 *  - TMDB match -> tmdb_id (+ season and episode for shows)
 *  - TVMaze match -> TVDB id, looked up once from the TVMaze show
 * Results are cached on the device per video file.
 */
object SkipTimes {
    fun fetch(store: Store, item: MediaItem, durationMs: Long): SkipSegments {
        store.skipCache(item.id)?.let { return it }
        val seg = runCatching { query(store, item, durationMs) }.getOrNull() ?: return SkipSegments()
        if (seg != SkipSegments()) store.saveSkipCache(item.id, seg)
        return seg
    }

    private fun query(store: Store, item: MediaItem, durationMs: Long): SkipSegments? {
        val id = item.matchId ?: return null
        val episode = item.episode ?: item.parsed.absoluteEpisode
        val isMovie = item.type == MediaType.MOVIE
        val url = when (item.matchSource) {
            "AniList" -> {
                // With an anime id, episode is the number in that entry; omit it for a film.
                "https://api.theintrodb.org/v4/media?anilist_id=$id" +
                    if (episode != null) "&episode=$episode" else ""
            }
            "TMDB" -> {
                if (isMovie) {
                    "https://api.theintrodb.org/v4/media?tmdb_id=$id"
                } else {
                    val ep = episode ?: return null
                    "https://api.theintrodb.org/v4/media?tmdb_id=$id" +
                        "&season=${item.season ?: 1}&episode=$ep"
                }
            }
            "TVMaze" -> {
                if (isMovie) return null
                val ep = episode ?: return null
                val tvdb = tvmazeToTvdb(store, id) ?: return null
                "https://api.theintrodb.org/v4/media?tvdb_id=$tvdb" +
                    "&season=${item.season ?: 1}&episode=$ep"
            }
            else -> return null
        } + if (durationMs > 0) "&duration_ms=$durationMs" else ""

        val body = Http.get(url, mapOf("Accept" to "application/json")) ?: return null
        val o = runCatching { JSONObject(body) }.getOrNull() ?: return null

        val intro = firstSegment(o.optJSONArray("intro"))
        val credits = firstSegment(o.optJSONArray("credits"))

        var introStart = intro?.first
        val introEnd = intro?.second
        var outroStart = credits?.first
        val outroEnd = credits?.second

        if (introEnd != null && introEnd > 0 && durationMs > 0 && introEnd <= durationMs + 2000) {
            if (introStart == null || introStart < 0) introStart = 0L
        } else {
            introStart = null
        }
        val validIntroEnd = if (introStart != null) introEnd else null

        if (outroStart != null && outroStart > 0 &&
            (durationMs <= 0 || outroStart < durationMs - 1000)
        ) {
            // keep
        } else {
            outroStart = null
        }
        val validOutroEnd = if (outroStart != null) {
            outroEnd?.takeIf { durationMs <= 0 || it <= durationMs + 2000 }
        } else null

        return SkipSegments(
            introStartMs = introStart,
            introEndMs = validIntroEnd,
            outroStartMs = outroStart,
            outroEndMs = validOutroEnd,
        )
    }

    /** First non-empty [start, end] pair in a segment list. */
    private fun firstSegment(arr: org.json.JSONArray?): Pair<Long?, Long?>? {
        if (arr == null) return null
        for (i in 0 until arr.length()) {
            val seg = arr.optJSONObject(i) ?: continue
            val start = if (seg.isNull("start_ms")) null else seg.optLong("start_ms", -1)
            val end = if (seg.isNull("end_ms")) null else seg.optLong("end_ms", -1)
            val s = start?.takeIf { it >= 0 }
            val e = end?.takeIf { it >= 0 }
            if (s == null && e == null) continue
            return s to e
        }
        return null
    }

    /** TVMaze show id -> TVDB id, cached on the device. */
    private fun tvmazeToTvdb(store: Store, showId: String): String? {
        store.tvdbForTvmaze(showId)?.let { return it }
        val body = Http.get("https://api.tvmaze.com/shows/$showId") ?: return null
        val tvdb = runCatching {
            JSONObject(body).optJSONObject("externals")?.optInt("thetvdb", 0)
        }.getOrNull()?.takeIf { it > 0 }?.toString() ?: return null
        store.saveTvdbForTvmaze(showId, tvdb)
        return tvdb
    }
}
