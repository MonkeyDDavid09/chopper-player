package com.chopper.player.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class SubtitleResult(
    val provider: String,
    val id: String,
    val label: String,
    val language: String,
    val downloads: Int = 0,
    val downloadUrl: String? = null,   // direct (Gestdown)
    val fileId: Long? = null,          // OpenSubtitles file_id (needs user key to download)
)

/**
 * Online subtitles.
 * - TV episodes: Gestdown (Addic7ed-sourced) works keyless, tested 2026-12-30.
 * - Movies/general: OpenSubtitles; download requires a user-entered API key in Settings
 *   (no secret is baked into the APK). Search is attempted with the key if present.
 */
class SubtitleClient(private val store: Store) {

    fun search(item: MediaItem, language: String): List<SubtitleResult> {
        val out = mutableListOf<SubtitleResult>()
        if (item.parsed.isEpisode && item.season != null && item.episode != null) {
            out += searchGestdown(item.displayTitle, item.season!!, item.episode!!, language)
        }
        out += searchOpenSubtitles(item, language)
        return out
    }

    private fun searchGestdown(show: String, season: Int, episode: Int, language: String): List<SubtitleResult> {
        val searchBody = Http.get("https://api.gestdown.info/shows/search/${Http.enc(show)}")
            ?: return emptyList()
        val shows = runCatching { JSONObject(searchBody).optJSONArray("shows") }.getOrNull()
            ?: return emptyList()
        var bestId: String? = null
        var bestScore = 0.0
        for (i in 0 until shows.length()) {
            val s = shows.getJSONObject(i)
            val score = FilenameParser.similarity(show, s.optString("name"))
            if (score > bestScore) { bestScore = score; bestId = s.optString("id") }
        }
        if (bestId.isNullOrBlank() || bestScore < 0.6) return emptyList()
        val body = Http.get("https://api.gestdown.info/subtitles/get/$bestId/$season/$episode/$language")
            ?: return emptyList()
        return runCatching {
            val arr = JSONObject(body).optJSONArray("matchingSubtitles") ?: return@runCatching emptyList()
            (0 until arr.length()).map { i ->
                val s = arr.getJSONObject(i)
                SubtitleResult(
                    provider = "Gestdown",
                    id = s.optString("subtitleId"),
                    label = listOfNotNull(
                        s.optString("version").ifBlank { null },
                        if (s.optBoolean("hearingImpaired")) "HI" else null,
                        if (s.optBoolean("corrected")) "corrected" else null,
                    ).joinToString(" · ").ifBlank { "Subtitle" },
                    language = s.optString("language").ifBlank { language },
                    downloads = s.optInt("downloadCount"),
                    downloadUrl = "https://api.gestdown.info" + s.optString("downloadUri"),
                )
            }.sortedByDescending { it.downloads }
        }.getOrDefault(emptyList())
    }

    private fun searchOpenSubtitles(item: MediaItem, language: String): List<SubtitleResult> {
        val key = store.secrets.get("opensubtitles_key")
        val query = item.displayTitle.lowercase()
        var url = "https://api.opensubtitles.com/api/v1/subtitles?query=${Http.enc(query)}&languages=$language"
        if (item.parsed.isEpisode && item.season != null && item.episode != null) {
            url += "&season_number=${item.season}&episode_number=${item.episode}&type=episode"
        } else if (item.displayYear != null) {
            url += "&year=${item.displayYear}&type=movie"
        }
        val headers = mutableMapOf("User-Agent" to "ChopperPlayer v0.1.0")
        if (key.isNotBlank()) headers["Api-Key"] = key
        val body = Http.get(url, headers) ?: return emptyList()
        return runCatching {
            val data = JSONObject(body).optJSONArray("data") ?: return@runCatching emptyList()
            val out = mutableListOf<SubtitleResult>()
            for (i in 0 until minOf(data.length(), 30)) {
                val attrs = data.getJSONObject(i).optJSONObject("attributes") ?: continue
                val files = attrs.optJSONArray("files") ?: continue
                if (files.length() == 0) continue
                val file = files.getJSONObject(0)
                out.add(
                    SubtitleResult(
                        provider = "OpenSubtitles",
                        id = file.optLong("file_id").toString(),
                        label = listOfNotNull(
                            attrs.optString("release").ifBlank { null }
                                ?: file.optString("file_name").ifBlank { null },
                            if (attrs.optBoolean("hearing_impaired")) "HI" else null,
                            attrs.optDouble("ratings").takeIf { it > 0 }?.let { "★$it" },
                        ).joinToString(" · ").ifBlank { "Subtitle" },
                        language = attrs.optString("language").ifBlank { language },
                        downloads = attrs.optInt("download_count"),
                        fileId = file.optLong("file_id"),
                    )
                )
            }
            out.sortedByDescending { it.downloads }
        }.getOrDefault(emptyList())
    }

    /** Download to [destDir]; returns file or null. OpenSubtitles needs the user's key. */
    fun download(result: SubtitleResult, destDir: File, baseName: String): File? {
        val bytes: ByteArray? = when {
            result.downloadUrl != null -> Http.downloadBytes(result.downloadUrl)
            result.fileId != null -> {
                val key = store.secrets.get("opensubtitles_key")
                if (key.isBlank()) return null
                val body = Http.postJson(
                    "https://api.opensubtitles.com/api/v1/download",
                    JSONObject().put("file_id", result.fileId).toString(),
                    mapOf("Api-Key" to key, "User-Agent" to "ChopperPlayer v0.1.0")
                ) ?: return null
                val link = runCatching { JSONObject(body).optString("link") }.getOrNull()
                if (link.isNullOrBlank()) null else Http.downloadBytes(link)
            }
            else -> null
        }
        if (bytes == null || bytes.isEmpty()) return null
        destDir.mkdirs()
        val safe = baseName.replace(Regex("[^A-Za-z0-9._-]"), "_").take(80)
        val file = File(destDir, "$safe.${result.language}.srt")
        file.writeBytes(bytes)
        return file
    }
}
