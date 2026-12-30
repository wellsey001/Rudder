package com.wellsey.rudder.data

/** What Rudder can do about a download that won't move into the library. */
enum class ImportFix(val label: String) {
    Retry("Try importing again"),
    Manual("Choose what it is"),
    Skip("Skip it and find another"),
    Remove("Remove the download"),
    Setup("Check my setup"),
}

/** A plain-language reading of why a download is stuck, and the fixes that suit it. */
data class Diagnosis(val headline: String, val why: String, val fixes: List<ImportFix>)

object ImportDoctor {
    private fun has(q: QueueItem, vararg words: String) = q.messages.any { m -> words.any { m.contains(it, ignoreCase = true) } }

    /** Null when nothing looks wrong. */
    fun diagnose(q: QueueItem, app: String): Diagnosis? {
        val what = when (q.kind) { Kind.TV -> "episode"; Kind.MOVIE -> "film"; Kind.MUSIC -> "album" }
        if (!q.stuck && !q.importing && q.problem == null) return null
        if (q.queued) return null
        // Still downloading: the trouble is with the download, not the import, so importing fixes don't apply
        if (q.downloadTrouble) return when {
            has(q, "metadata") -> Diagnosis(
                "Getting ready to download",
                "Your download app is fetching the torrent's details before it can start. That normally takes seconds; if it stays like this, nobody is sharing it, so skip it and $app will find another.",
                listOf(ImportFix.Skip, ImportFix.Remove),
            )
            has(q, "stalled", "no connections", "no seeds", "no peers", "seed", "peer") -> Diagnosis(
                "Not downloading",
                "Your download app has it running but can't find anyone sharing it, so it isn't moving. Give it a while, or skip it and $app will look for another copy. (Downloads that are just waiting their turn show as Queued instead.)",
                listOf(ImportFix.Skip, ImportFix.Remove),
            )
            else -> Diagnosis(
                "Problem downloading",
                q.problem ?: "Your download app reported a problem.",
                listOf(ImportFix.Skip, ImportFix.Remove),
            )
        }.let { d -> if (q.kind == Kind.MUSIC) d.copy(fixes = d.fixes - ImportFix.Manual) else d }
        return when {
            q.importing -> Diagnosis(
                "Moving into your library",
                "$app is putting the finished file into your media share. That's usually instant; if it takes minutes, $app is copying every byte because downloads and media look like separate drives to it.",
                listOf(ImportFix.Setup),
            )
            has(q, "not enough free space", "disk full", "no space") -> Diagnosis(
                "Not enough space",
                "The media share is too full to take this. Free up some space and try again.",
                listOf(ImportFix.Retry, ImportFix.Remove),
            )
            has(q, "access to the path", "denied", "permission", "unauthorized") -> Diagnosis(
                "$app isn't allowed to move it",
                "The file's permissions stop $app reading or moving it. On Unraid, Tools › Docker Safe New Perms usually fixes this; then try again.",
                listOf(ImportFix.Retry, ImportFix.Setup),
            )
            has(q, "does not exist", "not accessible", "remote path", "not found", "could not find") -> Diagnosis(
                "$app can't find the download",
                "Your download app and $app see the download folder at different paths. This is a setup issue: the check shows what's mismatched.",
                listOf(ImportFix.Setup, ImportFix.Retry),
            )
            has(q, "no files found are eligible", "no files found", "no video files", "no audio files") -> Diagnosis(
                "No usable file inside",
                "$app couldn't find a playable file. It may still be unpacking, or the release only had extras, samples or archives.",
                listOf(ImportFix.Retry, ImportFix.Skip, ImportFix.Remove),
            )
            has(q, "not an upgrade", "existing file", "already imported", "has same quality", "not a custom format upgrade") -> Diagnosis(
                "You already have this",
                "You've got this $what at the same or better quality, so $app won't replace it. Remove the download, or choose it yourself to replace yours anyway.",
                listOf(ImportFix.Remove, ImportFix.Manual),
            )
            has(q, "sample") -> Diagnosis(
                "Looks like a sample",
                "The file is short enough that $app thinks it's a preview clip. If it's the real thing, choose it yourself.",
                listOf(ImportFix.Manual, ImportFix.Skip),
            )
            has(q, "unknown series", "unknown movie", "unknown artist", "unable to parse", "matched to series by id", "matched to movie by id", "was unexpected", "not found in the grab history", "unable to determine", "couldn't parse") -> Diagnosis(
                "$app isn't sure what this is",
                "The file name doesn't clearly match the $what it was downloaded for. Tell $app what it is and it'll import it.",
                listOf(ImportFix.Manual, ImportFix.Skip),
            )
            has(q, "missing", "expected", "partial") -> Diagnosis(
                "Some files are missing",
                "Only part of what was expected is in the download. Import what's there, or find a complete release.",
                listOf(ImportFix.Manual, ImportFix.Skip),
            )
            q.status == "failedPending" || q.status == "failed" -> Diagnosis(
                "The download failed",
                "Your download app reported a problem with it. Skipping it lets $app find another copy.",
                listOf(ImportFix.Skip, ImportFix.Remove),
            )
            else -> Diagnosis(
                "Waiting to be imported",
                q.problem ?: "It's finished downloading but $app hasn't moved it yet.",
                listOf(ImportFix.Retry, ImportFix.Manual, ImportFix.Skip),
            )
        }.let { d -> if (q.kind == Kind.MUSIC) d.copy(fixes = d.fixes - ImportFix.Manual) else d }
    }
}
