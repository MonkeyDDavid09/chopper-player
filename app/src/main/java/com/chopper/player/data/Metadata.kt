package com.chopper.player.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object Http {
    private const val UA = "ChopperPlayer/0.1.0-alpha (Android; personal local player)"

    fun get(url: String, headers: Map<String, String> = emptyMap()): String? =
        request("GET", url, null, headers)

    fun postJson(url: String, body: String, headers: Map<String, String> = emptyMap()): String? =
        request("POST", url, body, headers + ("Content-Type" to "application/json"))

    fun request(method: String, url: String, body: String?, headers: Map<String, String>): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 12_000
                readTimeout = 15_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", UA)
                setRequestProperty("Accept", "application/json")
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
                if (body != null) {
                    doOutput = true
                    outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText() }
            if (code in 200..299) text else null
        } catch (e: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    fun downloadBytes(url: String, headers: Map<String, String> = emptyMap()): ByteArray? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 12_000; readTimeout = 30_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", UA)
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
            }
            if (conn.responseCode in 200..299) conn.inputStream.use { it.readBytes() } else null
        } catch (e: Exception) { null } finally { conn?.disconnect() }
    }

    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
    fun stripHtml(s: String?): String? = s
        ?.replace(Regex("<[^>]+>"), " ")
        ?.replace("&amp;", "&")?.replace("&quot;", "\"")?.replace("&#39;", "'")
        ?.replace(Regex("\\s+"), " ")?.trim()?.ifBlank { null }
}

/**
 * Keyless-first metadata:
 *  - Shows: TVMaze (no key, CC BY-SA attribution in Licenses)
 *  - Anime: AniList GraphQL (no key), Kitsu fallback (no key)
 *  - Movies: TMDB if user entered a key; else Wikipedia fallback + iTunes opportunistic
 */
class MetadataClient(private val store: Store) {

    private fun tmdbKey() = store.secrets.get("tmdb_key")
    private fun geminiKey() = store.secrets.get("gemini_key")

    // ---------- TVMaze ----------
    fun searchShows(query: String): List<MatchCandidate> {
        val body = Http.get("https://api.tvmaze.com/search/shows?q=${Http.enc(query)}") ?: return emptyList()
        return runCatching {
            val arr = JSONArray(body)
            (0 until arr.length()).mapNotNull { i ->
                val show = arr.getJSONObject(i).optJSONObject("show") ?: return@mapNotNull null
                val image = show.optJSONObject("image")
                MatchCandidate(
                    source = "TVMaze", id = show.getInt("id").toString(),
                    title = show.optString("name"),
                    year = show.optString("premiered").take(4).toIntOrNull(),
                    type = MediaType.SHOW,
                    posterUrl = image?.optString("original")?.ifBlank { null }
                        ?: image?.optString("medium")?.ifBlank { null },
                    overview = Http.stripHtml(show.optString("summary")),
                    genres = show.optJSONArray("genres")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList(),
                    rating = show.optJSONObject("rating")?.takeIf { !it.isNull("average") }?.optDouble("average"),
                    runtimeMin = show.optInt("averageRuntime").takeIf { it > 0 }
                        ?: show.optInt("runtime").takeIf { it > 0 },
                )
            }
        }.getOrDefault(emptyList())
    }

    /** episode (season,number) -> (title, stillUrl) */
    fun tvMazeEpisodes(showId: String): Map<Pair<Int, Int>, Pair<String?, String?>> {
        val body = Http.get("https://api.tvmaze.com/shows/$showId/episodes") ?: return emptyMap()
        return runCatching {
            val arr = JSONArray(body)
            val map = mutableMapOf<Pair<Int, Int>, Pair<String?, String?>>()
            for (i in 0 until arr.length()) {
                val ep = arr.getJSONObject(i)
                if (ep.isNull("number")) continue
                val img = ep.optJSONObject("image")
                map[ep.optInt("season") to ep.optInt("number")] =
                    ep.optString("name").ifBlank { null } to
                        (img?.optString("original")?.ifBlank { null } ?: img?.optString("medium")?.ifBlank { null })
            }
            map
        }.getOrDefault(emptyMap())
    }

    // ---------- AniList ----------
    fun searchAnime(query: String): List<MatchCandidate> {
        val gql = """query (${'$'}search:String){ Page(perPage:8){ media(search:${'$'}search,type:ANIME,sort:SEARCH_MATCH){ id title{romaji english} coverImage{extraLarge large} bannerImage episodes duration description(asHtml:false) genres averageScore seasonYear format } } }"""
        val payload = JSONObject().put("query", gql)
            .put("variables", JSONObject().put("search", query)).toString()
        val body = Http.postJson("https://graphql.anilist.co", payload)
        val fromAniList = body?.let {
            runCatching {
                val media = JSONObject(it).optJSONObject("data")?.optJSONObject("Page")
                    ?.optJSONArray("media") ?: return@runCatching emptyList()
                (0 until media.length()).map { i ->
                    val m = media.getJSONObject(i)
                    val title = m.optJSONObject("title")
                    val cover = m.optJSONObject("coverImage")
                    MatchCandidate(
                        source = "AniList", id = m.getInt("id").toString(),
                        title = title?.optString("english")?.ifBlank { null }
                            ?: title?.optString("romaji") ?: query,
                        year = if (m.isNull("seasonYear")) null else m.optInt("seasonYear"),
                        type = MediaType.ANIME,
                        posterUrl = cover?.optString("extraLarge")?.ifBlank { null }
                            ?: cover?.optString("large")?.ifBlank { null },
                        backdropUrl = m.optString("bannerImage").ifBlank { null },
                        overview = Http.stripHtml(m.optString("description")),
                        genres = m.optJSONArray("genres")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList(),
                        rating = if (m.isNull("averageScore")) null else m.optInt("averageScore") / 10.0,
                        runtimeMin = if (m.isNull("duration")) null else m.optInt("duration").takeIf { d -> d > 0 },
                    )
                }
            }.getOrDefault(emptyList())
        } ?: emptyList()
        return fromAniList.ifEmpty { searchKitsu(query) }
    }

    private fun searchKitsu(query: String): List<MatchCandidate> {
        val url = "https://kitsu.io/api/edge/anime?filter[text]=${Http.enc(query)}&page[limit]=8"
        val body = Http.get(url, mapOf("Accept" to "application/vnd.api+json")) ?: return emptyList()
        return runCatching {
            val data = JSONArray(JSONObject(body).optJSONArray("data")?.toString() ?: "[]")
            (0 until data.length()).map { i ->
                val item = data.getJSONObject(i)
                val a = item.optJSONObject("attributes") ?: JSONObject()
                val poster = a.optJSONObject("posterImage")
                val cover = a.optJSONObject("coverImage")
                MatchCandidate(
                    source = "Kitsu", id = item.optString("id"),
                    title = a.optString("canonicalTitle").ifBlank { query },
                    year = a.optString("startDate").take(4).toIntOrNull(),
                    type = MediaType.ANIME,
                    posterUrl = poster?.optString("large")?.ifBlank { null }
                        ?: poster?.optString("original")?.ifBlank { null },
                    backdropUrl = cover?.optString("large")?.ifBlank { null }
                        ?: cover?.optString("original")?.ifBlank { null },
                    overview = a.optString("synopsis").ifBlank { null },
                    rating = a.optString("averageRating").toDoubleOrNull()?.div(10.0),
                    runtimeMin = if (a.isNull("episodeLength")) null else a.optInt("episodeLength").takeIf { it > 0 },
                )
            }
        }.getOrDefault(emptyList())
    }

    // ---------- Movies ----------
    fun searchMovies(query: String, year: Int?): List<MatchCandidate> {
        val key = tmdbKey()
        if (key.isNotBlank()) {
            val tmdb = searchTmdb(query, year, key, movie = true)
            if (tmdb.isNotEmpty()) return tmdb
        }
        val wiki = searchWikipediaMovie(query, year)
        val itunes = searchItunesMovie(query)
        // Prefer whichever title matches better; Wikipedia poster is low-res but reliable title.
        return (wiki + itunes).distinctBy { FilenameParser.normalize(it.title) }
    }

    fun searchTmdb(query: String, year: Int?, key: String = tmdbKey(), movie: Boolean): List<MatchCandidate> {
        if (key.isBlank()) return emptyList()
        val kind = if (movie) "movie" else "tv"
        var url = "https://api.themoviedb.org/3/search/$kind?query=${Http.enc(query)}&include_adult=false"
        if (year != null) url += if (movie) "&year=$year" else "&first_air_date_year=$year"
        val body = Http.get(url, mapOf("Authorization" to "Bearer $key")) ?: return emptyList()
        return runCatching {
            val results = JSONObject(body).optJSONArray("results") ?: return@runCatching emptyList()
            (0 until minOf(results.length(), 10)).map { i ->
                val r = results.getJSONObject(i)
                MatchCandidate(
                    source = "TMDB", id = r.getInt("id").toString(),
                    title = if (movie) r.optString("title") else r.optString("name"),
                    year = (if (movie) r.optString("release_date") else r.optString("first_air_date"))
                        .take(4).toIntOrNull(),
                    type = if (movie) MediaType.MOVIE else MediaType.SHOW,
                    posterUrl = r.optString("poster_path").ifBlank { null }
                        ?.let { "https://image.tmdb.org/t/p/w500$it" },
                    backdropUrl = r.optString("backdrop_path").ifBlank { null }
                        ?.let { "https://image.tmdb.org/t/p/w780$it" },
                    overview = r.optString("overview").ifBlank { null },
                    rating = r.optDouble("vote_average").takeIf { it > 0 },
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun searchWikipediaMovie(query: String, year: Int?): List<MatchCandidate> {
        val q = listOfNotNull(query, year?.toString(), "film").joinToString(" ")
        val body = Http.get(
            "https://api.wikimedia.org/core/v1/wikipedia/en/search/page?q=${Http.enc(q)}&limit=5"
        ) ?: return emptyList()
        val pages = runCatching { JSONObject(body).optJSONArray("pages") }.getOrNull() ?: return emptyList()
        val out = mutableListOf<MatchCandidate>()
        for (i in 0 until pages.length()) {
            val page = pages.getJSONObject(i)
            val key = page.optString("key")
            val title = page.optString("title")
            if (key.isBlank() || title.isBlank()) continue
            // Only fetch summary for plausible titles to save data.
            if (FilenameParser.similarity(query, title.removeSuffix(" (film)")) < 0.45) continue
            val summaryBody = Http.get("https://en.wikipedia.org/api/rest_v1/page/summary/${Http.enc(key)}")
            val summary = summaryBody?.let { runCatching { JSONObject(it) }.getOrNull() }
            val thumb = summary?.optJSONObject("originalimage")?.optString("source")?.ifBlank { null }
                ?: summary?.optJSONObject("thumbnail")?.optString("source")?.ifBlank { null }
                ?: page.optJSONObject("thumbnail")?.optString("url")?.let { if (it.startsWith("//")) "https:$it" else it }
            out.add(
                MatchCandidate(
                    source = "Wikipedia", id = key,
                    title = title.replace(Regex("""\s*\(.*film.*\)$"""), "").trim(),
                    year = year, type = MediaType.MOVIE,
                    posterUrl = thumb,
                    overview = summary?.optString("extract")?.ifBlank { null }
                        ?: Http.stripHtml(page.optString("excerpt")),
                )
            )
            if (out.size >= 3) break
        }
        return out
    }

    private fun searchItunesMovie(query: String): List<MatchCandidate> {
        val body = Http.get("https://itunes.apple.com/search?term=${Http.enc(query)}&limit=10")
            ?: return emptyList()
        return runCatching {
            val results = JSONObject(body).optJSONArray("results") ?: return@runCatching emptyList()
            (0 until results.length()).mapNotNull { i ->
                val r = results.getJSONObject(i)
                if (r.optString("kind") != "feature-movie") return@mapNotNull null
                val title = r.optString("trackName")
                if (FilenameParser.similarity(query, title) < 0.6) return@mapNotNull null
                MatchCandidate(
                    source = "iTunes", id = r.optLong("trackId").toString(), title = title,
                    year = r.optString("releaseDate").take(4).toIntOrNull(),
                    type = MediaType.MOVIE,
                    posterUrl = r.optString("artworkUrl100").ifBlank { null }
                        ?.replace("100x100bb", "600x600bb"),
                    overview = r.optString("longDescription").ifBlank { null }
                        ?: r.optString("shortDescription").ifBlank { null },
                    genres = listOfNotNull(r.optString("primaryGenreName").ifBlank { null }),
                    runtimeMin = (r.optLong("trackTimeMillis") / 60000).toInt().takeIf { it > 0 },
                )
            }
        }.getOrDefault(emptyList())
    }

    /** Cast and crew with faces when the source provides photos. Returns (cast, crew). */
    fun fetchCast(source: String, id: String, type: MediaType): Pair<List<Credit>, List<Credit>> =
        runCatching {
            when (source) {
                "TVMaze" -> fetchTvMazeCredits(id)
                "TMDB" -> fetchTmdbCredits(id, type == MediaType.MOVIE)
                "AniList" -> fetchAniListCast(id) to emptyList()
                else -> emptyList<Credit>() to emptyList()
            }
        }.getOrDefault(emptyList<Credit>() to emptyList())

    /**
     * Poster/backdrop fallback from TMDB for titles matched on another source
     * (TVMaze has no wide backdrops). Needs the user's TMDB token.
     * Returns (poster, backdrop).
     */
    fun fetchArtwork(source: String, title: String, year: Int?, type: MediaType): Pair<String?, String?> {
        val key = tmdbKey()
        if (key.isBlank() || source == "TMDB") return null to null
        val movie = type == MediaType.MOVIE
        val results = searchTmdb(title, year, key, movie).ifEmpty { searchTmdb(title, null, key, movie) }
        val hit = results.firstOrNull { it.backdropUrl != null } ?: results.firstOrNull() ?: return null to null
        return hit.posterUrl to hit.backdropUrl
    }

    private fun tvMazePersonImage(person: JSONObject): String? {
        val img = person.optJSONObject("image") ?: return null
        return img.optString("medium").ifBlank { null } ?: img.optString("original").ifBlank { null }
    }

    private fun fetchTvMazeCredits(id: String): Pair<List<Credit>, List<Credit>> =
        fetchTvMazeCast(id) to fetchTvMazeCrew(id)

    private fun fetchTvMazeCast(id: String): List<Credit> {
        val body = Http.get("https://api.tvmaze.com/shows/$id/cast") ?: return emptyList()
        return runCatching {
            val arr = JSONArray(body)
            (0 until minOf(arr.length(), 12)).mapNotNull { i ->
                val o = arr.getJSONObject(i)
                val person = o.optJSONObject("person") ?: return@mapNotNull null
                val name = person.optString("name").ifBlank { return@mapNotNull null }
                val role = o.optJSONObject("character")?.optString("name")?.ifBlank { null }
                Credit(name = name, role = role, imageUrl = tvMazePersonImage(person))
            }
        }.getOrDefault(emptyList())
    }

    private fun fetchTvMazeCrew(id: String): List<Credit> {
        val body = Http.get("https://api.tvmaze.com/shows/$id/crew") ?: return emptyList()
        return runCatching {
            val arr = JSONArray(body)
            val wanted = listOf("Creator", "Director", "Writer", "Executive Producer")
            val out = mutableListOf<Credit>()
            for (job in wanted) {
                var added = 0
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    if (o.optString("type") != job) continue
                    val person = o.optJSONObject("person") ?: continue
                    val name = person.optString("name").ifBlank { continue }
                    if (out.any { it.name == name && it.role == job }) continue
                    out.add(Credit(name = name, role = job, imageUrl = tvMazePersonImage(person)))
                    added++
                    if (added >= 2) break
                }
                if (out.size >= 6) break
            }
            out
        }.getOrDefault(emptyList())
    }

    private fun fetchTmdbCredits(id: String, movie: Boolean): Pair<List<Credit>, List<Credit>> {
        val key = tmdbKey()
        if (key.isBlank()) return emptyList<Credit>() to emptyList()
        val kind = if (movie) "movie" else "tv"
        val body = Http.get(
            "https://api.themoviedb.org/3/$kind/$id/credits",
            mapOf("Authorization" to "Bearer $key"),
        ) ?: return emptyList<Credit>() to emptyList()
        return runCatching {
            val o = JSONObject(body)
            val castArr = o.optJSONArray("cast") ?: JSONArray()
            val cast = (0 until minOf(castArr.length(), 12)).mapNotNull { i ->
                val c = castArr.getJSONObject(i)
                val name = c.optString("name").ifBlank { return@mapNotNull null }
                val role = c.optString("character").ifBlank { null }
                val face = c.optString("profile_path").ifBlank { null }
                    ?.let { "https://image.tmdb.org/t/p/w185$it" }
                Credit(name = name, role = role, imageUrl = face)
            }
            val crewArr = o.optJSONArray("crew") ?: JSONArray()
            val wanted = listOf("Director", "Writer", "Screenplay", "Creator")
            val crew = mutableListOf<Credit>()
            for (job in wanted) {
                for (i in 0 until crewArr.length()) {
                    val c = crewArr.getJSONObject(i)
                    if (c.optString("job") != job) continue
                    val name = c.optString("name").ifBlank { continue }
                    if (crew.any { it.name == name }) continue
                    val face = c.optString("profile_path").ifBlank { null }
                        ?.let { "https://image.tmdb.org/t/p/w185$it" }
                    crew.add(Credit(name = name, role = job, imageUrl = face))
                    if (crew.size >= 4) break
                }
                if (crew.size >= 4) break
            }
            cast to crew
        }.getOrDefault(emptyList<Credit>() to emptyList())
    }

    private fun fetchAniListCast(id: String): List<Credit> {
        val mediaId = id.toIntOrNull() ?: return emptyList()
        val gql = """query (${'$'}id:Int){ Media(id:${'$'}id){ characters(sort:ROLE_RELEVANCE,perPage:12){ edges{ node{ name{ full } image{ large } } voiceActors(language:JAPANESE){ name{ full } image{ large } } } } } }"""
        val payload = JSONObject().put("query", gql)
            .put("variables", JSONObject().put("id", mediaId)).toString()
        val body = Http.postJson("https://graphql.anilist.co", payload) ?: return emptyList()
        return runCatching {
            val edges = JSONObject(body).optJSONObject("data")?.optJSONObject("Media")
                ?.optJSONObject("characters")?.optJSONArray("edges") ?: return@runCatching emptyList()
            (0 until minOf(edges.length(), 12)).mapNotNull { i ->
                val edge = edges.getJSONObject(i)
                val node = edge.optJSONObject("node") ?: return@mapNotNull null
                val characterName = node.optJSONObject("name")?.optString("full")?.ifBlank { null }
                val va = edge.optJSONArray("voiceActors")?.optJSONObject(0)
                val vaName = va?.optJSONObject("name")?.optString("full")?.ifBlank { null }
                val vaImage = va?.optJSONObject("image")?.optString("large")?.ifBlank { null }
                val charImage = node.optJSONObject("image")?.optString("large")?.ifBlank { null }
                val name = vaName ?: characterName ?: return@mapNotNull null
                Credit(name = name, role = characterName, imageUrl = vaImage ?: charImage)
            }
        }.getOrDefault(emptyList())
    }

    /** Combined search for manual fix-match. */
    fun searchAll(query: String, year: Int?, preferEpisode: Boolean): List<MatchCandidate> {
        val out = mutableListOf<MatchCandidate>()
        if (preferEpisode) {
            out += searchShows(query)
            out += searchAnime(query)
            out += searchTmdb(query, year, movie = false)
            out += searchMovies(query, year)
        } else {
            out += searchMovies(query, year)
            out += searchAnime(query)
            out += searchShows(query)
        }
        return out.distinctBy { "${it.source}:${it.id}" }
            .sortedByDescending { FilenameParser.similarity(query, it.title) }
    }

    fun score(candidate: MatchCandidate, parsed: ParsedName): Double {
        var s = FilenameParser.similarity(parsed.title, candidate.title)
        if (parsed.year != null && candidate.year != null) {
            s += if (parsed.year == candidate.year) 0.08 else -0.12
        }
        if (candidate.posterUrl != null) s += 0.02
        return s.coerceIn(0.0, 1.0)
    }

    /**
     * Optional Gemini help for hard filenames. AI suggests, database verifies:
     * returns (title, year, isEpisode) guesses only; caller re-searches real sources.
     */
    fun geminiGuess(fileNames: List<String>): Map<String, Triple<String, Int?, Boolean>> {
        val key = geminiKey()
        if (key.isBlank() || fileNames.isEmpty()) return emptyMap()
        val prompt = buildString {
            append("Identify these local video filenames. Reply ONLY with a JSON array, one object per filename in order: ")
            append("""[{"file":"...","title":"clean title","year":2024,"episode":true}]""")
            append("\nFilenames:\n")
            fileNames.take(40).forEach { append(it).append("\n") }
        }
        val payload = JSONObject()
            .put("contents", JSONArray().put(
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))
            ))
            .put("generationConfig", JSONObject().put("responseMimeType", "application/json"))
            .toString()
        val url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent"
        val body = Http.postJson(url, payload, mapOf("x-goog-api-key" to key)) ?: return emptyMap()
        return runCatching {
            val text = JSONObject(body).optJSONArray("candidates")?.optJSONObject(0)
                ?.optJSONObject("content")?.optJSONArray("parts")?.optJSONObject(0)
                ?.optString("text") ?: return@runCatching emptyMap()
            val arr = JSONArray(text.trim().removePrefix("```json").removeSuffix("```").trim())
            val map = mutableMapOf<String, Triple<String, Int?, Boolean>>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val file = o.optString("file")
                val title = o.optString("title")
                if (file.isNotBlank() && title.isNotBlank()) {
                    map[file] = Triple(
                        title,
                        if (o.isNull("year")) null else o.optInt("year").takeIf { it > 1900 },
                        o.optBoolean("episode")
                    )
                }
            }
            map
        }.getOrDefault(emptyMap())
    }
}
