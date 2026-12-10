package com.wellsey.rudder.share

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.wellsey.rudder.data.Http
import com.wellsey.rudder.data.QbitClient
import com.wellsey.rudder.data.ServiceConfig
import com.wellsey.rudder.data.ServiceStore
import com.wellsey.rudder.data.ServiceType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Catches magnet links and .torrent files shared or opened from other apps and hands them to
 * qBittorrent, without opening the rest of Rudder.
 */
class ShareActivity : ComponentActivity() {
    private sealed interface Payload {
        data class Links(val text: String) : Payload
        data class File(val name: String, val bytes: ByteArray) : Payload
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ServiceStore.init(applicationContext)
        val qbits = ServiceStore.services.value.filter { it.type.isTorrent }
        if (qbits.isEmpty()) return done("Add a torrent app (qBittorrent, Transmission or Deluge) in Rudder first")

        lifecycleScope.launch {
            val payload = withContext(Dispatchers.IO) { runCatching { read(intent) }.getOrNull() }
                ?: return@launch done("That doesn't look like a magnet link or a torrent file")
            if (qbits.size == 1) send(qbits[0], payload)
            else AlertDialog.Builder(this@ShareActivity)
                .setTitle("Add to which qBittorrent?")
                .setItems(qbits.map { it.name }.toTypedArray()) { _, i -> lifecycleScope.launch { send(qbits[i], payload) } }
                .setOnCancelListener { finish() }
                .show()
        }
    }

    /** Pulls magnet links or a torrent file out of whatever was shared. */
    private fun read(i: Intent): Payload? {
        val uri: Uri? = when (i.action) {
            Intent.ACTION_VIEW -> i.data
            Intent.ACTION_SEND -> @Suppress("DEPRECATION") (i.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri)
            else -> null
        }
        if (uri != null && uri.scheme == "magnet") return Payload.Links(uri.toString())
        val text = i.getStringExtra(Intent.EXTRA_TEXT)
        if (text != null) {
            val links = Regex("""magnet:\?[^\s"'<>]+""").findAll(text).map { it.value }.toList() +
                Regex("""https?://\S+\.torrent(\?\S*)?""").findAll(text).map { it.value }.toList()
            if (links.isNotEmpty()) return Payload.Links(links.joinToString("\n"))
        }
        if (uri != null && (uri.scheme == "content" || uri.scheme == "file")) {
            val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
            // Every torrent file is a bencoded dictionary, which starts with "d".
            if (bytes.isEmpty() || bytes[0] != 'd'.code.toByte() || bytes.size > 20_000_000) return null
            val name = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            } ?: "shared.torrent"
            return Payload.File(name, bytes)
        }
        return null
    }

    private suspend fun send(s: ServiceConfig, p: Payload) {
        val err = runCatching {
            when (p) {
                is Payload.Links -> com.wellsey.rudder.data.TorrentClient.of(s)!!.addUrls(p.text)
                is Payload.File -> if (s.type == ServiceType.QBITTORRENT) QbitClient(s).addFile(p.name, p.bytes)
                else throw com.wellsey.rudder.data.HttpError(415, "${s.type.label} needs a magnet link rather than a .torrent file")
            }
        }.exceptionOrNull()
        val what = when (p) {
            is Payload.Links -> if (p.text.lines().size > 1) "${p.text.lines().size} torrents" else "Torrent"
            is Payload.File -> p.name.removeSuffix(".torrent")
        }
        done(if (err == null) "$what added to ${s.name}" else Http.friendly(err))
    }

    private fun done(message: String) {
        Toast.makeText(applicationContext, message, Toast.LENGTH_LONG).show()
        finish()
    }
}
