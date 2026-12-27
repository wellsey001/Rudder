package com.wellsey.rudder.data

import kotlinx.coroutines.delay
import org.json.JSONObject

/** A Docker container and whether its image has a newer version. */
data class ContainerUpdate(
    val name: String,
    val image: String,
    val running: Boolean,
    /** "update", "current" or "unknown" (not checked, or the registry didn't say). */
    val status: String,
    /** Set when the container belongs to a compose stack: it's updated through the stack. */
    val stack: String?,
    /** Whether Unraid has a template for it, so its own updater can rebuild it. */
    val template: Boolean,
) {
    val hasUpdate: Boolean get() = status == "update"
}

data class PluginUpdate(val file: String, val name: String, val installed: String, val latest: String) {
    val hasUpdate: Boolean get() = latest.isNotBlank() && latest != installed
}

/** Checks for and installs Docker container and plugin updates, the same way Unraid's own pages do. */
object ServerUpdates {
    private const val DOCKER = "/usr/local/emhttp/plugins/dynamix.docker.manager"
    private const val STATUS = "/var/lib/docker/unraid-update-status.json"
    private const val TEMPLATES = "/boot/config/plugins/dockerMan/templates-user"

    /** Adds ":latest" when there's no tag, so "lscr.io/linuxserver/sonarr" matches "lscr.io/linuxserver/sonarr:latest". */
    private fun norm(image: String): String {
        val i = image.substringBefore('@')
        val last = i.substringAfterLast('/')
        return if (last.contains(':')) i else "$i:latest"
    }

    /** Asks each image's registry whether there's a newer version (Unraid's "Check for updates"). Takes a while with many containers. */
    suspend fun checkContainers(): ExecResult = Ssh.exec(
        "php -r " + shq(
            "require_once '$DOCKER/include/DockerClient.php'; \$u = new DockerUpdate(); \$u->reloadUpdateStatus(); echo 'checked';"
        ) + " 2>&1 || $DOCKER/scripts/dockerupdate check nonotify 2>&1",
        timeoutMs = 600_000,
    )

    /** Every container, with what Unraid last found when it checked. */
    suspend fun containers(): List<ContainerUpdate> {
        val r = Ssh.exec(
            "docker ps -a --format '{{.Names}}\t{{.Image}}\t{{.State}}\t{{.Label \"com.docker.compose.project\"}}'; echo '---'; " +
                "cat $STATUS 2>/dev/null || echo '{}'; echo; echo '---'; ls $TEMPLATES 2>/dev/null"
        )
        if (!r.ok && r.out.isBlank()) throw SshError(r.text)
        val parts = r.out.split("\n---\n")
        val status = runCatching { JSONObject(parts.getOrElse(1) { "{}" }.trim().ifBlank { "{}" }) }.getOrElse { JSONObject() }
        val byImage = mutableMapOf<String, String>()
        status.keys().forEach { k ->
            val s = status.optJSONObject(k)?.optString("status").orEmpty()
            byImage[norm(k)] = when (s) { "false" -> "update"; "true" -> "current"; else -> "unknown" }
        }
        val templates = parts.getOrElse(2) { "" }.lines().map { it.trim().removePrefix("my-").removeSuffix(".xml").lowercase() }.toSet()
        return parts[0].lines().filter { it.isNotBlank() }.mapNotNull { line ->
            val p = line.split('\t')
            if (p.size < 3) return@mapNotNull null
            val stack = p.getOrNull(3)?.trim()?.ifBlank { null }
            ContainerUpdate(p[0], p[1], p[2] == "running", byImage[norm(p[1])] ?: "unknown", stack, p[0].lowercase() in templates)
        }.sortedWith(compareBy({ !it.hasUpdate }, { it.name.lowercase() }))
    }

    /**
     * Updates Unraid-template containers with Unraid's own updater (pull, recreate with the same settings, restart if it
     * was running, tidy the old image). Runs on the server in the background so it survives the phone sleeping;
     * [progress] gets the latest output as it goes.
     */
    suspend fun updateContainers(names: List<String>, progress: (String) -> Unit): ExecResult {
        val arg = names.joinToString("*") { java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
        val log = "/tmp/rudder-update-${System.currentTimeMillis()}.log"
        val start = Ssh.exec("nohup $DOCKER/scripts/update_container ${shq(arg)} > ${shq(log)} 2>&1 < /dev/null & echo \$!")
        val pid = start.out.trim().lines().lastOrNull()?.trim()?.toIntOrNull() ?: throw SshError("Couldn't start the update: ${start.text}")
        var text = ""
        while (true) {
            delay(2500)
            val r = Ssh.exec("kill -0 $pid 2>/dev/null && echo RUNNING; echo '---'; tail -c 6000 ${shq(log)}")
            val running = r.out.startsWith("RUNNING")
            text = clean(r.out.substringAfter("---\n", ""))
            progress(text)
            if (!running) break
        }
        Ssh.exec("rm -f ${shq(log)}")
        // Ask again so the list shows the new state straight away.
        runCatching { checkImages(names) }
        val failed = text.contains("error", true) && !text.contains("Successfully", true)
        return ExecResult(if (failed) 1 else 0, text.ifBlank { "Updated." }, "")
    }

    /** Re-checks just these containers' images, so the list is right after an update. */
    private suspend fun checkImages(names: List<String>) {
        Ssh.exec(
            "php -r " + shq(
                "require_once '$DOCKER/include/DockerClient.php'; \$u = new DockerUpdate(); " +
                    names.joinToString(" ") { n -> "\$i = trim(shell_exec('docker inspect --format {{.Config.Image}} ' . escapeshellarg('$n'))); if (\$i) \$u->reloadUpdateStatus(\$i);" }
            ) + " 2>&1",
            timeoutMs = 180_000,
        )
    }

    /** Unraid's updater prints a web page's worth of output: keep just the readable lines. */
    private fun clean(s: String): String = s
        .replace(Regex("<script.*?</script>", RegexOption.DOT_MATCHES_ALL), "")
        .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
        .replace(Regex("<[^>]+>"), "")
        .replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
        .lines().map { it.trimEnd() }.filter { it.isNotBlank() && !it.contains("addLog") && !it.contains("_DONE_") }
        .joinToString("\n")

    /** Checks every plugin's site for a newer version (downloads the new .plg files into /tmp/plugins, installs nothing). */
    suspend fun checkPlugins(): ExecResult = Ssh.exec("plugin checkall 2>&1 | tail -n 40", timeoutMs = 600_000)

    suspend fun plugins(): List<PluginUpdate> {
        val r = Ssh.exec(
            "for f in /boot/config/plugins/*.plg; do b=\$(basename \"\$f\"); n=\${b%.plg}; " +
                "i=\"/var/log/plugins/\$b\"; [ -f \"\$i\" ] || i=\"\$f\"; cur=\$(plugin version \"\$i\" 2>/dev/null); new=''; [ -f \"/tmp/plugins/\$b\" ] && new=\$(plugin version \"/tmp/plugins/\$b\" 2>/dev/null); " +
                "printf '%s\\t%s\\t%s\\n' \"\$b\" \"\$cur\" \"\$new\"; done"
        )
        return r.out.lines().filter { it.contains('\t') }.map { l ->
            val p = l.split('\t')
            val file = p[0]
            PluginUpdate(file, file.removeSuffix(".plg"), p.getOrElse(1) { "" }.trim(), p.getOrElse(2) { "" }.trim())
        }.filter { it.name != "unRAIDServer" }.sortedWith(compareBy({ !it.hasUpdate }, { it.name.lowercase() }))
    }

    suspend fun updatePlugin(p: PluginUpdate): ExecResult = Ssh.exec("plugin update ${shq(p.file)} 2>&1 | tail -n 40", timeoutMs = 900_000)

    /** The Unraid version and, from the last check, whether a newer one is out. */
    suspend fun os(): String = Ssh.exec(". /etc/unraid-version 2>/dev/null; echo \"\$version\"").out.trim()
}
