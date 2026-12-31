package com.chopper.player.data

/**
 * Scraping orchestration. Groups episodes by parsed title so each show is searched once.
 * Doubtful matches stay unmatched (no wrong posters). Locked/manual matches never overwritten.
 */
class Scraper(private val store: Store, private val metadata: MetadataClient) {

    fun applyCandidate(item: MediaItem, candidate: MatchCandidate, confidence: Double, lock: Boolean = false) {
        item.type = candidate.type
        item.matchedTitle = candidate.title
        item.matchedYear = candidate.year ?: item.parsed.year
        item.posterUrl = candidate.posterUrl
        item.backdropUrl = candidate.backdropUrl
        item.overview = candidate.overview
        item.genres = candidate.genres
        item.cast = candidate.cast
        item.crew = candidate.crew
        item.rating = candidate.rating
        item.runtimeMin = candidate.runtimeMin
        item.matchSource = candidate.source
        item.matchId = candidate.id
        item.confidence = confidence
        if (lock) item.locked = true
    }

    private fun clearMatch(item: MediaItem) {
        if (item.locked) return
        item.matchedTitle = null; item.posterUrl = null; item.backdropUrl = null
        item.overview = null; item.genres = emptyList(); item.rating = null
        item.cast = emptyList(); item.crew = emptyList()
        item.matchSource = null; item.matchId = null; item.confidence = 0.0
        item.episodeTitle = null; item.stillUrl = null
        item.type = if (item.parsed.isEpisode) MediaType.SHOW else MediaType.MOVIE
    }

    /**
     * Scrape all items that need it. [force] re-scrapes unlocked items too.
     * Returns number matched. Progress callback: (doneGroups, totalGroups, currentTitle).
     */
    fun scrapeAll(
        items: List<MediaItem>,
        force: Boolean = false,
        onProgress: (Int, Int, String) -> Unit = { _, _, _ -> },
    ): Int {
        val todo = items.filter { !it.locked && (force || !it.isMatched) }
        if (todo.isEmpty()) return items.count { it.isMatched }

        // Group episodes of same parsed title; movies individually (but same-title versions together).
        val groups = todo.groupBy { FilenameParser.normalize(it.parsed.title) + "|" + it.parsed.isEpisode }
        var done = 0
        val unmatchedFiles = mutableListOf<MediaItem>()

        for ((_, group) in groups) {
            val sample = group.first()
            onProgress(done, groups.size, sample.parsed.title)
            done++
            if (scrapeGroup(group, sample.parsed.title, sample.parsed.year)) continue
            unmatchedFiles += group
        }

        // Optional AI pass for the hard ones: AI suggests, database verifies.
        if (unmatchedFiles.isNotEmpty()) {
            val guesses = metadata.geminiGuess(unmatchedFiles.map { it.fileName }.distinct())
            if (guesses.isNotEmpty()) {
                val byFile = unmatchedFiles.groupBy { it.fileName }
                for ((file, guess) in guesses) {
                    val group = byFile[file] ?: continue
                    scrapeGroup(group, guess.first, guess.second ?: group.first().parsed.year, aiAssisted = true)
                }
            }
        }
        onProgress(groups.size, groups.size, "")
        return items.count { it.isMatched }
    }

    private fun scrapeGroup(
        group: List<MediaItem>,
        queryTitle: String,
        queryYear: Int?,
        aiAssisted: Boolean = false,
    ): Boolean {
        val sample = group.first()
        // Remembered manual-fix pattern wins.
        store.patternFor(FilenameParser.normalize(sample.parsed.title))?.let { remembered ->
            group.forEach { applyCandidate(it, remembered, 1.0) }
            enrichEpisodes(group, remembered)
            enrichDetails(group, remembered)
            return true
        }

        val parsedForScore = sample.parsed.copy(title = queryTitle, year = queryYear ?: sample.parsed.year)
        val candidates = mutableListOf<MatchCandidate>()
        if (sample.parsed.isEpisode) {
            val absolute = sample.parsed.absoluteEpisode
            val likelyAnime = absolute != null && (absolute > 40 || sample.parsed.season == null)
            if (likelyAnime) {
                candidates += metadata.searchAnime(queryTitle)
                candidates += metadata.searchShows(queryTitle)
            } else {
                candidates += metadata.searchShows(queryTitle)
                candidates += metadata.searchAnime(queryTitle)
            }
            candidates += metadata.searchTmdb(queryTitle, queryYear, movie = false)
        } else {
            candidates += metadata.searchMovies(queryTitle, queryYear)
            candidates += metadata.searchAnime(queryTitle)
                .filter { FilenameParser.similarity(queryTitle, it.title) > 0.8 }
        }
        val best = candidates
            .distinctBy { "${it.source}:${it.id}" }
            .maxByOrNull { metadata.score(it, parsedForScore) }
            ?: run { group.forEach { clearMatch(it) }; return false }
        val confidence = metadata.score(best, parsedForScore)
        // Anime candidates for a normal show need a stronger title match to win over TVMaze.
        val threshold = if (aiAssisted) 0.58 else MediaItem.MATCH_THRESHOLD
        if (confidence < threshold) {
            group.forEach { clearMatch(it) }
            return false
        }
        group.forEach { applyCandidate(it, best, confidence) }
        enrichEpisodes(group, best)
        enrichDetails(group, best)
        return true
    }

    private fun enrichEpisodes(group: List<MediaItem>, candidate: MatchCandidate) {
        if (candidate.source != "TVMaze") return
        val episodes = metadata.tvMazeEpisodes(candidate.id)
        if (episodes.isEmpty()) return
        group.forEach { item ->
            val key = (item.season ?: 1) to (item.episode ?: -1)
            episodes[key]?.let { (title, still) ->
                item.episodeTitle = title
                item.stillUrl = still
            }
        }
    }

    /** Adds cast/crew faces and a TMDB poster/backdrop when the matched source has none. */
    private fun enrichDetails(group: List<MediaItem>, candidate: MatchCandidate) {
        val (cast, crew) = if (candidate.cast.isNotEmpty() || candidate.crew.isNotEmpty()) {
            candidate.cast to candidate.crew
        } else {
            metadata.fetchCast(candidate.source, candidate.id, candidate.type)
        }
        val needsArt = candidate.posterUrl == null || candidate.backdropUrl == null
        val (tmdbPoster, tmdbBackdrop) = if (needsArt) {
            metadata.fetchArtwork(candidate.source, candidate.title, candidate.year, candidate.type)
        } else null to null
        group.forEach { item ->
            if (item.cast.isEmpty() && cast.isNotEmpty()) item.cast = cast
            if (item.crew.isEmpty() && crew.isNotEmpty()) item.crew = crew
            if (item.posterUrl == null && tmdbPoster != null) item.posterUrl = tmdbPoster
            if (item.backdropUrl == null && tmdbBackdrop != null) item.backdropUrl = tmdbBackdrop
        }
    }

    /**
     * Manual fix: apply candidate to [item]; if [applyToSiblings], also to remaining
     * episodes with the same parsed title that are not locked, applying season/episode offset.
     * Remembers the pattern for future scans. Returns count changed.
     */
    fun manualFix(
        items: List<MediaItem>,
        item: MediaItem,
        candidate: MatchCandidate,
        applyToSiblings: Boolean,
        seasonOffset: Int = 0,
        episodeOffset: Int = 0,
    ): Int {
        var changed = 0
        val siblings = if (applyToSiblings) {
            items.filter {
                it.id != item.id && !it.locked &&
                    FilenameParser.normalize(it.parsed.title) ==
                    FilenameParser.normalize(item.parsed.title) &&
                    it.parsed.isEpisode == item.parsed.isEpisode
            }
        } else emptyList()

        applyCandidate(item, candidate, 1.0, lock = true)
        if (seasonOffset != 0) item.seasonOverride = (item.parsed.season ?: 1) + seasonOffset
        if (episodeOffset != 0) {
            item.episodeOverride = (item.parsed.episode ?: item.parsed.absoluteEpisode ?: 0) + episodeOffset
        }
        changed++
        siblings.forEach { sib ->
            applyCandidate(sib, candidate, 1.0, lock = true)
            if (seasonOffset != 0) sib.seasonOverride = (sib.parsed.season ?: 1) + seasonOffset
            if (episodeOffset != 0) {
                sib.episodeOverride = (sib.parsed.episode ?: sib.parsed.absoluteEpisode ?: 0) + episodeOffset
            }
            changed++
        }
        store.savePattern(FilenameParser.normalize(item.parsed.title), candidate)
        enrichEpisodes(listOf(item) + siblings, candidate)
        enrichDetails(listOf(item) + siblings, candidate)
        return changed
    }

    fun siblingCount(items: List<MediaItem>, item: MediaItem): Int =
        items.count {
            it.id != item.id && !it.locked &&
                FilenameParser.normalize(it.parsed.title) == FilenameParser.normalize(item.parsed.title) &&
                it.parsed.isEpisode == item.parsed.isEpisode
        }
}
