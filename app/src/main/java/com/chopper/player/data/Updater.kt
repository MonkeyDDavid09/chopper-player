package com.chopper.player.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import org.json.JSONObject

data class AppUpdate(
    val version: String,
    val notes: String,
    val apkUrl: String,
    val pageUrl: String,
    val sizeBytes: Long,
)

/**
 * Checks GitHub Releases for a newer version.
 * Install is done from the browser download page, so the app does not need
 * the high-risk "install unknown apps" permission.
 */
object Updater {
    private const val REPO = "MonkeyDDavid09/chopper-player"

    fun currentVersion(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0.0.0"
    }.getOrDefault("0.0.0")

    /** True when [candidate] (e.g. v0.2.4) is newer than [current] (e.g. 0.2.4-alpha). */
    fun isNewer(candidate: String, current: String): Boolean {
        fun nums(s: String) = Regex("\\d+").findAll(s).map { it.value.toIntOrNull() ?: 0 }.toList()
        val a = nums(candidate)
        val b = nums(current)
        val n = maxOf(a.size, b.size)
        for (i in 0 until n) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        // Same numbers: the release is tagged v0.2.4 while the app says 0.2.4-alpha,
        // so equal numbers must NOT count as a new update.
        return false
    }

    /** Returns the newest release if it is newer than [currentVersion], else null. */
    fun checkForUpdate(currentVersion: String): AppUpdate? {
        val body = Http.get("https://api.github.com/repos/$REPO/releases/latest") ?: return null
        return runCatching {
            val o = JSONObject(body)
            if (o.optBoolean("draft")) return@runCatching null
            val tag = o.optString("tag_name").ifBlank { return@runCatching null }
            if (!isNewer(tag, currentVersion)) return@runCatching null
            val assets = o.optJSONArray("assets") ?: return@runCatching null
            var apkName = ""
            var apkUrl = ""
            var size = 0L
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                val name = a.optString("name")
                if (name.endsWith(".apk", ignoreCase = true)) {
                    apkName = name
                    apkUrl = a.optString("browser_download_url")
                    size = a.optLong("size")
                    break
                }
            }
            if (apkName.isBlank() || apkUrl.isBlank()) return@runCatching null
            AppUpdate(
                version = tag,
                notes = o.optString("body").trim(),
                apkUrl = apkUrl,
                pageUrl = o.optString("html_url"),
                sizeBytes = size,
            )
        }.getOrNull()
    }

    /** Opens the release download page in the browser. */
    fun openDownloadPage(context: Context, update: AppUpdate): Boolean = runCatching {
        val url = update.apkUrl.ifBlank { update.pageUrl }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    }.getOrDefault(false)
}
