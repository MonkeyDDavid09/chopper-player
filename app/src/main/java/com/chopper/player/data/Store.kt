package com.chopper.player.data

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** API keys encrypted with Android Keystore (AES-GCM); never baked into the APK, never in chat. */
class SecretStore(context: Context) {
    private val prefs = context.getSharedPreferences("secrets", Context.MODE_PRIVATE)
    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry("chopper_keys", null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(
                "chopper_keys",
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return gen.generateKey()
    }
    fun put(name: String, value: String) {
        if (value.isBlank()) { prefs.edit().remove(name).apply(); return }
        runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key())
            val enc = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
            val blob = Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" +
                Base64.encodeToString(enc, Base64.NO_WRAP)
            prefs.edit().putString(name, blob).apply()
        }
    }
    fun get(name: String): String {
        val blob = prefs.getString(name, null) ?: return ""
        return runCatching {
            val parts = blob.split(":")
            if (parts.size != 2) return@runCatching ""
            val ivB64 = parts[0]
            val dataB64 = parts[1]
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE, key(),
                GCMParameterSpec(128, Base64.decode(ivB64, Base64.NO_WRAP))
            )
            String(cipher.doFinal(Base64.decode(dataB64, Base64.NO_WRAP)), Charsets.UTF_8)
        }.getOrDefault("")
    }
}

data class HomeSection(val id: String, val title: String, var visible: Boolean = true)

data class LibraryFolder(val uri: String, val label: String = "Videos folder")

class Store(context: Context) {
    private val appContext = context.applicationContext
    val prefs: SharedPreferences = appContext.getSharedPreferences("chopper", Context.MODE_PRIVATE)
    val secrets = SecretStore(appContext)
    private val libraryFile = File(appContext.filesDir, "library.json")
    private fun bool(key: String, default: Boolean) = prefs.getBoolean(key, default)
    private fun putBool(key: String, value: Boolean) { prefs.edit().putBoolean(key, value).apply() }

    /** All picked video folders (supports several folders; old single-folder data is migrated). */
    fun folders(): List<LibraryFolder> {
        val raw = prefs.getString("folders", null)
        if (raw != null) {
            val parsed = runCatching {
                val arr = JSONArray(raw)
                (0 until arr.length()).map {
                    val o = arr.getJSONObject(it)
                    LibraryFolder(o.getString("uri"), o.optString("label", "Videos folder"))
                }
            }.getOrNull()
            if (parsed != null) return parsed
        }
        val legacy = prefs.getString("folder_uri", null) ?: return emptyList()
        val list = listOf(
            LibraryFolder(legacy, prefs.getString("folder_label", null) ?: "Videos folder")
        )
        saveFolders(list)
        return list
    }

    fun saveFolders(list: List<LibraryFolder>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("uri", it.uri).put("label", it.label))
        }
        // Keep the old single-folder keys in sync with the first folder.
        prefs.edit()
            .putString("folders", arr.toString())
            .putString("folder_uri", list.firstOrNull()?.uri)
            .putString("folder_label", list.firstOrNull()?.label)
            .apply()
    }

    fun addFolder(uri: String, label: String) {
        saveFolders(folders().filter { it.uri != uri } + LibraryFolder(uri, label))
    }

    fun removeFolder(uri: String) {
        saveFolders(folders().filter { it.uri != uri })
    }

    val folderUri: String?
        get() = folders().firstOrNull()?.uri
    val folderLabel: String?
        get() = folders().firstOrNull()?.label

    // Audio settings
    var audioLanguage: String
        get() = prefs.getString("audio_lang", "auto") ?: "auto"
        set(v) = prefs.edit().putString("audio_lang", v).apply()
    var audioDelay: Float
        get() = prefs.getFloat("audio_delay", 0f)
        set(v) = prefs.edit().putFloat("audio_delay", v).apply()
    var defaultVolume: Int
        get() = prefs.getInt("player_volume", 100)
        set(v) = prefs.edit().putInt("player_volume", v).apply()

    // Video settings
    var hwdec: Boolean
        get() = bool("hwdec", true)
        set(v) = putBool("hwdec", v)
    var defaultAspect: Int
        get() = prefs.getInt("default_aspect", 0)
        set(v) = prefs.edit().putInt("default_aspect", v).apply()
    var deband: Boolean
        get() = bool("deband", false)
        set(v) = putBool("deband", v)

    // Subtitle settings
    var subScale: Float
        get() = prefs.getFloat("sub_scale", 1f)
        set(v) = prefs.edit().putFloat("sub_scale", v).apply()
    var subDelay: Float
        get() = prefs.getFloat("sub_delay", 0f)
        set(v) = prefs.edit().putFloat("sub_delay", v).apply()
    var subVisible: Boolean
        get() = bool("sub_visible", true)
        set(v) = putBool("sub_visible", v)

    // Player settings
    var defaultSpeed: Float
        get() = prefs.getFloat("default_speed", 1f)
        set(v) = prefs.edit().putFloat("default_speed", v).apply()
    var seekStepSec: Int
        get() = prefs.getInt("seek_step", 10)
        set(v) = prefs.edit().putInt("seek_step", v).apply()
    var autoplayNext: Boolean
        get() = bool("autoplay_next", true)
        set(v) = putBool("autoplay_next", v)
    var keepScreenOn: Boolean
        get() = bool("keep_screen_on", false)
        set(v) = putBool("keep_screen_on", v)
    var doubleTapPlayPause: Boolean
        get() = bool("double_tap_play_pause", true)
        set(v) = putBool("double_tap_play_pause", v)
    var autoSkipIntro: Boolean
        get() = bool("auto_skip_intro", true)
        set(v) = putBool("auto_skip_intro", v)
    var autoSkipOutro: Boolean
        get() = bool("auto_skip_outro", true)
        set(v) = putBool("auto_skip_outro", v)

    // Intro/outro times cache (per video file id)
    fun skipCache(itemId: String): SkipSegments? {
        val raw = prefs.getString("skip:$itemId", null) ?: return null
        return runCatching {
            val o = JSONObject(raw)
            SkipSegments(
                introStartMs = if (o.has("introStart")) o.getLong("introStart") else null,
                introEndMs = if (o.has("introEnd")) o.getLong("introEnd") else null,
                outroStartMs = if (o.has("outroStart")) o.getLong("outroStart") else null,
                outroEndMs = if (o.has("outroEnd")) o.getLong("outroEnd") else null,
            )
        }.getOrNull()
    }

    fun saveSkipCache(itemId: String, seg: SkipSegments) {
        val o = JSONObject()
        seg.introStartMs?.let { o.put("introStart", it) }
        seg.introEndMs?.let { o.put("introEnd", it) }
        seg.outroStartMs?.let { o.put("outroStart", it) }
        seg.outroEndMs?.let { o.put("outroEnd", it) }
        prefs.edit().putString("skip:$itemId", o.toString()).apply()
    }

    fun tvdbForTvmaze(showId: String): String? =
        prefs.getString("tvdb_for_tvmaze:$showId", null)?.ifBlank { null }
    fun saveTvdbForTvmaze(showId: String, tvdb: String) {
        prefs.edit().putString("tvdb_for_tvmaze:$showId", tvdb).apply()
    }

    // Home / customisation settings
    var showHero: Boolean
        get() = bool("show_hero", true)
        set(v) = putBool("show_hero", v)
    var showRatings: Boolean
        get() = bool("show_ratings", true)
        set(v) = putBool("show_ratings", v)

    // Appearance settings
    var navLabels: Boolean
        get() = bool("nav_labels", true)
        set(v) = putBool("nav_labels", v)

    var accentName: String
        get() = prefs.getString("accent", "Orange") ?: "Orange"
        set(v) = prefs.edit().putString("accent", v).apply()
    var subtitleLanguage: String
        get() = prefs.getString("sub_lang", "en") ?: "en"
        set(v) = prefs.edit().putString("sub_lang", v).apply()
    var posterScale: Float
        get() = prefs.getFloat("poster_scale", 1f)
        set(v) = prefs.edit().putFloat("poster_scale", v).apply()

    fun homeSections(): List<HomeSection> {
        val raw = prefs.getString("home_sections", null)
        val defaults = listOf(
            HomeSection("continue", "Continue Watching"),
            HomeSection("recent", "Recently Added"),
            HomeSection("movies", "Movies"),
            HomeSection("shows", "Shows"),
            HomeSection("anime", "Anime"),
            HomeSection("unmatched", "Others"),
        )
        if (raw == null) return defaults
        return runCatching {
            val arr = JSONArray(raw)
            val list = (0 until arr.length()).map {
                val o = arr.getJSONObject(it)
                val id = o.getString("id")
                val title = o.getString("title")
                // Older builds called the unmatched section "Needs Fixing".
                HomeSection(id, if (id == "unmatched" && title == "Needs Fixing") "Others" else title, o.optBoolean("visible", true))
            }
            // Merge any new default sections not yet present.
            list + defaults.filter { d -> list.none { it.id == d.id } }
        }.getOrDefault(defaults)
    }

    fun saveHomeSections(sections: List<HomeSection>) {
        val arr = JSONArray()
        sections.forEach {
            arr.put(JSONObject().put("id", it.id).put("title", it.title).put("visible", it.visible))
        }
        prefs.edit().putString("home_sections", arr.toString()).apply()
    }

    /** Remembered manual-fix patterns: normalized parsed title -> candidate JSON. */
    fun patternFor(normalizedTitle: String): MatchCandidate? {
        val raw = prefs.getString("pattern:$normalizedTitle", null) ?: return null
        return runCatching { candidateFromJson(JSONObject(raw)) }.getOrNull()
    }
    fun savePattern(normalizedTitle: String, candidate: MatchCandidate) {
        prefs.edit().putString("pattern:$normalizedTitle", candidateToJson(candidate).toString()).apply()
    }

    fun saveLibrary(items: List<MediaItem>) {
        val arr = JSONArray()
        items.forEach { arr.put(itemToJson(it)) }
        val tmp = File(appContext.filesDir, "library.json.tmp")
        tmp.writeText(arr.toString())
        tmp.renameTo(libraryFile)
    }

    fun loadLibrary(): List<MediaItem> {
        if (!libraryFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(libraryFile.readText())
            (0 until arr.length()).mapNotNull { runCatching { itemFromJson(arr.getJSONObject(it)) }.getOrNull() }
        }.getOrDefault(emptyList())
    }

    private fun creditsToJson(list: List<Credit>) = JSONArray().apply {
        list.forEach { c ->
            put(JSONObject().apply {
                put("name", c.name)
                c.role?.let { put("role", it) }
                c.imageUrl?.let { put("image", it) }
            })
        }
    }

    /** Reads both the new {name, role, image} objects and old plain-string entries. */
    private fun creditsFromJson(a: JSONArray?): List<Credit> {
        if (a == null) return emptyList()
        return (0 until a.length()).mapNotNull { i ->
            when (val v = a.opt(i)) {
                is String -> Credit(name = v)
                is JSONObject -> {
                    val name = v.optString("name").ifBlank { return@mapNotNull null }
                    Credit(
                        name = name,
                        role = v.optString("role").ifBlank { null },
                        imageUrl = v.optString("image").ifBlank { null },
                    )
                }
                else -> null
            }
        }
    }

    private fun candidateToJson(c: MatchCandidate) = JSONObject().apply {
        put("source", c.source); put("id", c.id); put("title", c.title)
        c.year?.let { put("year", it) }
        put("type", c.type.name)
        c.posterUrl?.let { put("poster", it) }; c.backdropUrl?.let { put("backdrop", it) }
        c.overview?.let { put("overview", it) }
        put("genres", JSONArray(c.genres))
        put("cast", creditsToJson(c.cast)); put("crew", creditsToJson(c.crew))
        c.rating?.let { put("rating", it) }; c.runtimeMin?.let { put("runtime", it) }
    }

    private fun candidateFromJson(o: JSONObject) = MatchCandidate(
        source = o.getString("source"), id = o.getString("id"), title = o.getString("title"),
        year = if (o.has("year")) o.getInt("year") else null,
        type = runCatching { MediaType.valueOf(o.getString("type")) }.getOrDefault(MediaType.UNKNOWN),
        posterUrl = o.optString("poster").ifBlank { null },
        backdropUrl = o.optString("backdrop").ifBlank { null },
        overview = o.optString("overview").ifBlank { null },
        genres = o.optJSONArray("genres")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList(),
        cast = creditsFromJson(o.optJSONArray("cast")),
        crew = creditsFromJson(o.optJSONArray("crew")),
        rating = if (o.has("rating")) o.getDouble("rating") else null,
        runtimeMin = if (o.has("runtime")) o.getInt("runtime") else null,
    )

    private fun itemToJson(m: MediaItem) = JSONObject().apply {
        put("id", m.id); put("fileName", m.fileName); put("size", m.sizeBytes); put("modified", m.modifiedMs)
        put("pTitle", m.parsed.title)
        m.parsed.year?.let { put("pYear", it) }; m.parsed.season?.let { put("pSeason", it) }
        m.parsed.episode?.let { put("pEpisode", it) }; m.parsed.episodeEnd?.let { put("pEpisodeEnd", it) }
        m.parsed.absoluteEpisode?.let { put("pAbsolute", it) }
        m.parsed.quality?.let { put("quality", it) }
        put("languages", JSONArray(m.parsed.languages)); put("isEpisode", m.parsed.isEpisode)
        put("type", m.type.name)
        m.matchedTitle?.let { put("matchedTitle", it) }; m.matchedYear?.let { put("matchedYear", it) }
        m.posterUrl?.let { put("poster", it) }; m.backdropUrl?.let { put("backdrop", it) }
        m.overview?.let { put("overview", it) }; put("genres", JSONArray(m.genres))
        put("cast", creditsToJson(m.cast)); put("crew", creditsToJson(m.crew))
        m.rating?.let { put("rating", it) }; m.runtimeMin?.let { put("runtime", it) }
        m.matchSource?.let { put("matchSource", it) }; m.matchId?.let { put("matchId", it) }
        put("confidence", m.confidence); put("locked", m.locked)
        m.episodeTitle?.let { put("episodeTitle", it) }; m.stillUrl?.let { put("still", it) }
        m.subtitleUri?.let { put("subtitleUri", it) }
        m.downloadedSubtitlePath?.let { put("dlSub", it) }
        put("progressMs", m.progressMs); put("durationMs", m.durationMs); put("watched", m.watched)
        put("addedMs", m.addedMs)
        m.seasonOverride?.let { put("seasonOverride", it) }; m.episodeOverride?.let { put("episodeOverride", it) }
    }

    private fun itemFromJson(o: JSONObject): MediaItem {
        fun optInt(k: String) = if (o.has(k)) o.getInt(k) else null
        fun optStr(k: String) = o.optString(k).ifBlank { null }
        val parsed = ParsedName(
            title = o.getString("pTitle"), year = optInt("pYear"), season = optInt("pSeason"),
            episode = optInt("pEpisode"), episodeEnd = optInt("pEpisodeEnd"),
            absoluteEpisode = optInt("pAbsolute"), quality = optStr("quality"),
            languages = o.optJSONArray("languages")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList(),
            isEpisode = o.optBoolean("isEpisode"),
        )
        return MediaItem(
            id = o.getString("id"), fileName = o.getString("fileName"),
            sizeBytes = o.optLong("size"), modifiedMs = o.optLong("modified"), parsed = parsed,
            type = runCatching { MediaType.valueOf(o.optString("type")) }.getOrDefault(MediaType.UNKNOWN),
            matchedTitle = optStr("matchedTitle"), matchedYear = optInt("matchedYear"),
            posterUrl = optStr("poster"), backdropUrl = optStr("backdrop"), overview = optStr("overview"),
            genres = o.optJSONArray("genres")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList(),
            cast = creditsFromJson(o.optJSONArray("cast")),
            crew = creditsFromJson(o.optJSONArray("crew")),
            rating = if (o.has("rating")) o.getDouble("rating") else null,
            runtimeMin = optInt("runtime"), matchSource = optStr("matchSource"), matchId = optStr("matchId"),
            confidence = o.optDouble("confidence"), locked = o.optBoolean("locked"),
            episodeTitle = optStr("episodeTitle"), stillUrl = optStr("still"),
            subtitleUri = optStr("subtitleUri"), downloadedSubtitlePath = optStr("dlSub"),
            progressMs = o.optLong("progressMs"), durationMs = o.optLong("durationMs"),
            watched = o.optBoolean("watched"), addedMs = o.optLong("addedMs", System.currentTimeMillis()),
            seasonOverride = optInt("seasonOverride"), episodeOverride = optInt("episodeOverride"),
        )
    }
}
