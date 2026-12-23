package com.wellsey.rudder.data

import org.json.JSONObject

/**
 * The useful facts about a downloaded episode or film file, from Sonarr's or Radarr's mediaInfo:
 * what it is, how it looks, how it sounds and which subtitles it carries.
 */
object FileDetails {
    data class Row(val label: String, val value: String, val good: Boolean? = null)

    private fun codec(v: String) = when (v.uppercase()) {
        "X265", "H265", "HEVC" -> "HEVC (H.265)"
        "X264", "H264", "AVC" -> "H.264"
        "AV1" -> "AV1"
        "VP9" -> "VP9"
        "MPEG2", "MPEG2VIDEO" -> "MPEG-2"
        "XVID", "DIVX" -> v.uppercase()
        else -> v
    }

    private fun channels(c: Double): String = when {
        c <= 0 -> ""
        c == 1.0 -> "mono"
        c == 2.0 -> "stereo"
        c == 6.0 || c == 5.1 -> "5.1"
        c == 8.0 || c == 7.1 -> "7.1"
        else -> c.toString().removeSuffix(".0") + " ch"
    }

    private fun langs(s: String): List<String> = s.split('/', ',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    fun rows(file: JSONObject?): List<Row> {
        if (file == null) return emptyList()
        val out = mutableListOf<Row>()
        val mi = file.optJSONObject("mediaInfo")
        val rel = file.optString("relativePath").ifBlank { file.optString("path").substringAfterLast('/') }
        val ext = rel.substringAfterLast('.', "").uppercase()
        val quality = file.optJSONObject("quality")?.optJSONObject("quality")?.optString("name").orEmpty()
        if (rel.isNotBlank()) out += Row("File", rel)
        val size = file.optLong("size")
        if (size > 0) out += Row("Size", com.wellsey.rudder.util.Fmt.bytes(size))
        if (quality.isNotBlank()) out += Row("Quality", quality)
        if (mi != null) {
            val vc = codec(mi.optString("videoCodec"))
            out += Row("Format", listOf(ext, vc).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "Unknown" })
            mi.optString("resolution").takeIf { it.isNotBlank() }?.let { out += Row("Resolution", it.replace("x", " × ")) }
            val hdr = mi.optString("videoDynamicRangeType").ifBlank { mi.optString("videoDynamicRange") }
            out += Row("HDR", hdr.ifBlank { "No (SDR)" }, hdr.isNotBlank())
            val fps = mi.optDouble("videoFps", 0.0)
            if (fps > 0) out += Row("Frame rate", "%.3f".format(fps).trimEnd('0').trimEnd('.') + " fps")
            val depth = mi.optInt("videoBitDepth")
            if (depth > 0) out += Row("Bit depth", "$depth-bit")
            val vbr = mi.optLong("videoBitrate")
            if (vbr > 0) out += Row("Video bitrate", "%.1f Mbps".format(vbr / 1_000_000.0))
            val ac = mi.optString("audioCodec")
            val ch = channels(mi.optDouble("audioChannels", 0.0))
            if (ac.isNotBlank()) out += Row("Audio", listOf(ac, ch).filter { it.isNotBlank() }.joinToString(" "))
            val audio = langs(mi.optString("audioLanguages"))
            val tracks = mi.optInt("audioStreamCount")
            if (audio.isNotEmpty() || tracks > 0) {
                out += Row(
                    "Audio tracks",
                    (if (tracks > 0) "$tracks" else "${audio.size}") + (if (audio.isNotEmpty()) " (${audio.joinToString(", ")})" else ""),
                    (tracks.takeIf { it > 0 } ?: audio.size) > 1,
                )
            }
            val subs = langs(mi.optString("subtitles"))
            out += Row("Multi-sub", if (subs.size > 1) "Yes" else "No", subs.size > 1)
            out += Row("Subtitles", if (subs.isEmpty()) "None" else subs.joinToString(", "))
            mi.optString("runTime").takeIf { it.isNotBlank() && it != "00:00:00" }?.let { out += Row("Length", it.removePrefix("00:").removePrefix("0")) }
            mi.optString("scanType").takeIf { it.isNotBlank() && !it.equals("Progressive", true) }?.let { out += Row("Scan", it) }
        } else if (ext.isNotBlank()) out += Row("Format", ext)
        file.optString("releaseGroup").takeIf { it.isNotBlank() }?.let { out += Row("Release group", it) }
        file.optString("edition").takeIf { it.isNotBlank() }?.let { out += Row("Edition", it) }
        file.optJSONArray("languages")?.let { a ->
            val l = (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optString("name") }.filter { it.isNotBlank() && it != "Unknown" }
            if (l.isNotEmpty()) out += Row("Language", l.joinToString(", "))
        }
        file.optJSONArray("customFormats")?.let { a ->
            val l = (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optString("name") }.filter { it.isNotBlank() }
            if (l.isNotEmpty()) out += Row("Custom formats", l.joinToString(", "))
        }
        ArrClient.parseInstant(file.optString("dateAdded"))?.let { out += Row("Added", com.wellsey.rudder.util.Fmt.ago(it)) }
        return out
    }
}
