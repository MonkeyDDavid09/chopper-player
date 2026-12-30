package com.chopper.player.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class AppUpdate(
    val version: String,
    val notes: String,
    val apkUrl: String,
    val pageUrl: String,
    val sizeBytes: Long,
)

/** Checks GitHub Releases and downloads/installs the APK for this app. */
object Updater {
    private const val REPO = "MonkeyDDavid09/chopper-player"

    fun currentVersion(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0.0.0"
    }.getOrDefault("0.0.0")

    /** True when [candidate] (e.g. v0.2.3 or v0.2.3-alpha) is newer than [current]. */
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
        // Same numbers: a build without an alpha/beta/rc tag beats one with it.
        val aPre = Regex("(alpha|beta|rc)", RegexOption.IGNORE_CASE).containsMatchIn(candidate)
        val bPre = Regex("(alpha|beta|rc)", RegexOption.IGNORE_CASE).containsMatchIn(current)
        return bPre && !aPre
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

    /** Streams the APK to files/updates/ChopperPlayer.apk. Returns the file or null. */
    fun downloadApk(context: Context, update: AppUpdate, onProgress: (Float) -> Unit): File? {
        var conn: HttpURLConnection? = null
        return try {
            val dir = File(context.filesDir, "updates").apply { mkdirs() }
            val tmp = File(dir, "ChopperPlayer.apk.part")
            val out = File(dir, "ChopperPlayer.apk")
            conn = (URL(update.apkUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 60_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "ChopperPlayer")
                setRequestProperty("Accept", "application/octet-stream")
            }
            if (conn.responseCode !in 200..299) return null
            val total = conn.contentLengthLong
            conn.inputStream.use { input ->
                tmp.outputStream().use { output ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        done += n
                        if (total > 0) onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }
            if (tmp.length() < 1_000_000L) {
                tmp.delete()
                return null
            }
            if (out.exists()) out.delete()
            if (!tmp.renameTo(out)) {
                tmp.copyTo(out, overwrite = true)
                tmp.delete()
            }
            onProgress(1f)
            out
        } catch (e: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    fun canInstall(context: Context): Boolean =
        context.packageManager.canRequestPackageInstalls()

    /** Opens the system "install unknown apps" screen for this app. */
    fun openInstallSettings(context: Context) {
        runCatching {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    /** Starts the Android package installer for the downloaded APK. */
    fun install(context: Context, apk: File): Boolean = runCatching {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", apk)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        true
    }.getOrDefault(false)
}
