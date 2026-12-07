package com.wellsey.rudder.data

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Checks GitHub for a newer Rudder, downloads it, and hands it to Android's installer. */
object Updates {
    private const val LATEST = "https://api.github.com/repos/wellsey001/Rudder/releases/latest"

    data class Release(val version: String, val apkUrl: String?, val page: String, val notes: String)

    fun current(ctx: Context): String = try {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "0"
    } catch (e: Exception) {
        "0"
    }

    suspend fun latest(): Release = withContext(Dispatchers.IO) {
        val r = Http.call("GET", LATEST, mapOf("Accept" to "application/vnd.github+json"))
        if (r.code !in 200..299) throw HttpError(r.code, "Couldn't reach GitHub (${r.code})")
        val o = JSONObject(r.text)
        val assets = o.optJSONArray("assets")
        val apk = assets?.let { a ->
            (0 until a.length()).map { a.getJSONObject(it) }.firstOrNull { it.optString("name").endsWith(".apk") }
                ?.optString("browser_download_url")
        }
        Release(o.optString("tag_name").removePrefix("v"), apk, o.optString("html_url"), o.optString("body"))
    }

    /** True if [a] is a newer version than [b] ("0.1.10" > "0.1.9"). */
    fun newer(a: String, b: String): Boolean {
        val x = a.split('.').map { it.toIntOrNull() ?: 0 }
        val y = b.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }
            if (d != 0) return d > 0
        }
        return false
    }

    fun canInstall(ctx: Context) = ctx.packageManager.canRequestPackageInstalls()

    /** Opens the screen where you allow Rudder to install updates. */
    fun allowInstalls(ctx: Context) {
        ctx.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    /** Downloads the APK, reporting progress 0–1, then opens the installer. Returns an error or null. */
    suspend fun downloadAndInstall(ctx: Context, r: Release, progress: (Float) -> Unit): String? {
        val url = r.apkUrl ?: return "This release has no APK"
        val dm = ctx.getSystemService(DownloadManager::class.java)
        val id = dm.enqueue(
            DownloadManager.Request(Uri.parse(url))
                .setTitle("Rudder ${r.version}")
                .setMimeType("application/vnd.android.package-archive")
                .setDestinationInExternalFilesDir(ctx, Environment.DIRECTORY_DOWNLOADS, "Rudder-${r.version}-${System.currentTimeMillis()}.apk")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
        )
        while (true) {
            delay(400)
            val c = dm.query(DownloadManager.Query().setFilterById(id)) ?: return "Download failed"
            c.use {
                if (!it.moveToFirst()) return "Download was cancelled"
                val status = it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                val done = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                val total = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                if (total > 0) progress(done.toFloat() / total)
                when (status) {
                    DownloadManager.STATUS_SUCCESSFUL -> {
                        val uri = dm.getUriForDownloadedFile(id) ?: return "Couldn't open the download"
                        ctx.startActivity(
                            Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                        return null
                    }
                    DownloadManager.STATUS_FAILED -> return "Download failed"
                }
            }
        }
    }
}
