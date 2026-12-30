package com.chopper.player.data

/**
 * Filename-only recognition. Folder names are NEVER used (all files may sit in one folder).
 * Handles S01E02, 1x02, EP02, absolute anime numbering, years, quality/language tags.
 */
object FilenameParser {

    private val VIDEO_EXT = setOf(
        "mkv", "mp4", "avi", "mov", "webm", "ts", "m2ts", "m4v", "wmv", "flv",
        "mpg", "mpeg", "3gp", "iso", "vob", "ogv", "rmvb", "asf", "f4v"
    )
    private val SUB_EXT = setOf("srt", "ass", "ssa", "vtt", "sub")

    fun isVideo(name: String): Boolean = name.substringAfterLast('.', "").lowercase() in VIDEO_EXT
    fun isSubtitle(name: String): Boolean = name.substringAfterLast('.', "").lowercase() in SUB_EXT
    fun baseName(name: String): String = name.substringBeforeLast('.')

    private val QUALITY_TAGS = listOf(
        "2160p", "1080p", "720p", "480p", "360p", "4k", "uhd", "hdr10+", "hdr10", "hdr", "dv",
        "dolby vision", "web-dl", "webdl", "webrip", "web", "bluray", "blu-ray", "bdrip", "brrip",
        "hdrip", "dvdrip", "hdtv", "cam", "ts", "x264", "x265", "h264", "h265", "hevc", "avc",
        "av1", "10bit", "10-bit", "8bit", "aac", "ac3", "eac3", "dts", "truehd", "atmos", "ddp5",
        "dd5", "5.1", "7.1", "2.0", "multi", "dual audio", "dual-audio", "proper", "repack",
        "extended", "uncut", "remastered", "internal", "limited", "complete", "season pack"
    )
    private val LANGUAGE_TAGS = mapOf(
        "hindi" to "Hindi", "english" to "English", "tamil" to "Tamil", "telugu" to "Telugu",
        "malayalam" to "Malayalam", "kannada" to "Kannada", "bengali" to "Bengali",
        "punjabi" to "Punjabi", "marathi" to "Marathi", "japanese" to "Japanese",
        "korean" to "Korean", "dual audio" to "Dual Audio", "dual-audio" to "Dual Audio",
        "multi audio" to "Multi Audio", "esubs" to "E-Subs", "subs" to "Subs"
    )

    private val RE_SXXEYY = Regex("""(?i)\bS(\d{1,2})[\s._-]*E(\d{1,4})(?:[\s._-]*E(\d{1,4}))?\b""")
    private val RE_SXXEYY_RANGE = Regex("""(?i)\bS(\d{1,2})[\s._-]*E(\d{1,4})[\s._-]*-[\s._-]*E?(\d{1,4})\b""")
    private val RE_NXNN = Regex("""\b(\d{1,2})x(\d{2,4})\b""")
    private val RE_EP = Regex("""(?i)\b(?:EP|EPI|EPISODE)[\s._-]*(\d{1,4})\b""")
    private val RE_SEASON_WORD = Regex("""(?i)\bSEASON[\s._-]*(\d{1,2})\b""")
    private val RE_YEAR = Regex("""\b(19\d{2}|20\d{2})\b""")
    private val RE_BRACKET = Regex("""[\[(][^\])]*[\])]""")
    private val RE_QUALITY = Regex("""(?i)\b(2160p|1080p|720p|480p|4K|UHD)\b""")

    fun parse(fileName: String): ParsedName {
        var name = baseName(fileName)
        val lowerAll = name.lowercase().replace('.', ' ').replace('_', ' ')
        val quality = RE_QUALITY.find(name)?.value?.uppercase()
        val languages = LANGUAGE_TAGS.filterKeys { lowerAll.contains(it) }.values.distinct()

        var season: Int? = null
        var episode: Int? = null
        var episodeEnd: Int? = null
        var absolute: Int? = null
        var cutAt = name.length

        val range = RE_SXXEYY_RANGE.find(name)
        val sxx = RE_SXXEYY.find(name)
        val nx = RE_NXNN.find(name)
        val ep = RE_EP.find(name)
        when {
            range != null -> {
                season = range.groupValues[1].toIntOrNull()
                episode = range.groupValues[2].toIntOrNull()
                episodeEnd = range.groupValues[3].toIntOrNull()
                cutAt = minOf(cutAt, range.range.first)
            }
            sxx != null -> {
                season = sxx.groupValues[1].toIntOrNull()
                episode = sxx.groupValues[2].toIntOrNull()
                episodeEnd = sxx.groupValues[3].toIntOrNull()
                cutAt = minOf(cutAt, sxx.range.first)
            }
            nx != null -> {
                season = nx.groupValues[1].toIntOrNull()
                episode = nx.groupValues[2].toIntOrNull()
                cutAt = minOf(cutAt, nx.range.first)
            }
            ep != null -> {
                absolute = ep.groupValues[1].toIntOrNull()
                episode = absolute
                cutAt = minOf(cutAt, ep.range.first)
            }
        }
        RE_SEASON_WORD.find(name)?.let {
            if (season == null) season = it.groupValues[1].toIntOrNull()
            cutAt = minOf(cutAt, it.range.first)
        }

        // Year: prefer a year after the title portion; ignore years that are part of title start.
        var year: Int? = null
        val yearMatches = RE_YEAR.findAll(name).toList()
        for (m in yearMatches) {
            val y = m.groupValues[1].toInt()
            if (y in 1920..2035 && m.range.first > 0) {
                year = y
                // Title usually ends at year for movies.
                if (episode == null) cutAt = minOf(cutAt, m.range.first)
                break
            }
        }

        var titlePart = name.substring(0, cutAt)
        titlePart = RE_BRACKET.replace(titlePart, " ")
        // Anime fansub style: [Group] Title - 12 [1080p]  -> absolute episode after dash
        if (episode == null) {
            val dashNum = Regex("""[-–—]\s*(\d{1,4})\s*$""").find(titlePart.trim())
            if (dashNum != null && RE_BRACKET.containsMatchIn(name)) {
                absolute = dashNum.groupValues[1].toIntOrNull()
                episode = absolute
                titlePart = titlePart.trim().removeSuffix(dashNum.value)
            }
        }
        var title = cleanTitle(titlePart)
        if (title.isBlank()) {
            // Fallback: clean the whole name minus tags.
            title = cleanTitle(RE_BRACKET.replace(name, " "))
        }
        return ParsedName(
            title = title.ifBlank { baseName(fileName) },
            year = year,
            season = season,
            episode = episode,
            episodeEnd = episodeEnd,
            absoluteEpisode = absolute,
            quality = quality,
            languages = languages,
            isEpisode = episode != null,
        )
    }

    private fun cleanTitle(raw: String): String {
        var t = raw.replace('.', ' ').replace('_', ' ')
        // Remove quality/language junk tokens at any position in the title part.
        for (tag in QUALITY_TAGS + LANGUAGE_TAGS.keys) {
            t = t.replace(Regex("""(?i)\b${Regex.escape(tag)}\b"""), " ")
        }
        t = t.replace(Regex("""(?i)\b(www\.\S+|\S+\.(com|net|org|in|io|me|tv))\b"""), " ")
        t = t.replace(Regex("""[-–—:]+$"""), " ")
        t = t.replace(Regex("""\s+"""), " ").trim(' ', '-', '–', '—', ':', '(', '[', ']')
        return t
    }

    /** Normalized key for grouping / pattern memory. */
    fun normalize(title: String): String =
        title.lowercase()
            .replace(Regex("""[^a-z0-9 ]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

    /** 0..1 similarity between a parsed title and a candidate title. */
    fun similarity(a: String, b: String): Double {
        val na = normalize(a); val nb = normalize(b)
        if (na.isEmpty() || nb.isEmpty()) return 0.0
        if (na == nb) return 1.0
        val ta = na.split(' ').toSet(); val tb = nb.split(' ').toSet()
        val inter = ta.intersect(tb).size.toDouble()
        val jaccard = inter / ta.union(tb).size
        val lev = 1.0 - levenshtein(na, nb).toDouble() / maxOf(na.length, nb.length)
        var score = maxOf(jaccard, lev * 0.95)
        if (nb.startsWith(na) || na.startsWith(nb)) score = maxOf(score, 0.88)
        return score.coerceIn(0.0, 1.0)
    }

    private fun levenshtein(a: String, b: String): Int {
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var prev = IntArray(b.length + 1) { it }
        var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) {
                cur[j] = minOf(
                    prev[j] + 1, cur[j - 1] + 1,
                    prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1
                )
            }
            val tmp = prev; prev = cur; cur = tmp
        }
        return prev[b.length]
    }
}
