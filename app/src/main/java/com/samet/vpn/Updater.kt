package com.samet.vpn

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Updates come from this project's own GitHub releases. */
object Updater {
    const val REPO = "TurkishAirForce/samet-vpn"
    private const val API = "https://api.github.com/repos/$REPO/releases/latest"

    data class Rel(val version: String, val url: String, val notes: String)

    private fun parts(v: String) = v.trimStart('v', 'V').split('.', '-').mapNotNull { it.toIntOrNull() }

    fun newer(remote: String, local: String): Boolean {
        val a = parts(remote); val b = parts(local)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }; val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    /** Blocking. Returns the release if it is newer than this build. */
    fun check(): Rel? {
        val o = JSONObject(Repo.httpGet(API))
        val tag = o.getString("tag_name")
        if (!newer(tag, BuildConfig.VERSION_NAME)) return null
        val assets = o.getJSONArray("assets")
        for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i)
            if (a.getString("name").endsWith(".apk")) {
                return Rel(tag.trimStart('v'), a.getString("browser_download_url"), o.optString("body"))
            }
        }
        return null
    }

    /** Blocking download with progress 0..1. */
    fun download(c: Context, r: Rel, progress: (Float) -> Unit): File {
        val dir = File(c.cacheDir, "updates").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val f = File(dir, "SametVPN-${r.version}.apk")
        var url = r.url
        var conn: HttpURLConnection
        var hops = 0
        while (true) {
            conn = URL(url).openConnection() as HttpURLConnection
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 15000; conn.readTimeout = 30000
            conn.setRequestProperty("User-Agent", "SametVPN")
            val code = conn.responseCode
            if (code in 300..399 && hops++ < 5) {
                url = conn.getHeaderField("Location"); conn.disconnect(); continue
            }
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            break
        }
        val total = conn.contentLengthLong
        conn.inputStream.use { inp ->
            f.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                var done = 0L
                while (true) {
                    val n = inp.read(buf); if (n < 0) break
                    out.write(buf, 0, n); done += n
                    if (total > 0) progress(done.toFloat() / total)
                }
            }
        }
        conn.disconnect()
        return f
    }

    /** Opens the system installer. Returns false if the user must first allow installs from this app. */
    fun install(c: Context, f: File): Boolean {
        if (!c.packageManager.canRequestPackageInstalls()) {
            c.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${c.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return false
        }
        val uri = FileProvider.getUriForFile(c, "${c.packageName}.files", f)
        c.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        return true
    }
}
