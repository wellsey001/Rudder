package com.wellsey.rudder.data

import org.json.JSONArray
import org.snakeyaml.engine.v2.api.Load
import org.snakeyaml.engine.v2.api.LoadSettings
import org.snakeyaml.engine.v2.exceptions.MarkedYamlEngineException

/** A compose stack kept by Unraid's Compose Manager plugin. */
data class Stack(
    val folder: String,
    val name: String,
    val description: String,
    val hasFile: Boolean,
    /** e.g. "running(3)", "exited(1)", or "" when it isn't up. */
    val status: String,
) {
    val dir: String get() = Compose.ROOT + "/" + folder
    val file: String get() = "$dir/docker-compose.yml"
    val running: Boolean get() = status.startsWith("running")
}

/** One thing a YAML check found. [line] counts from 1; 0 means the whole file. */
data class YamlIssue(val line: Int, val message: String, val error: Boolean)

object Compose {
    const val ROOT = "/boot/config/plugins/compose.manager/projects"

    /** Compose Manager's folder names: lower case letters, digits, dashes and underscores. */
    fun folderFor(name: String): String =
        name.trim().lowercase().replace(Regex("[^a-z0-9_-]+"), "-").trim('-').ifBlank { "stack" }

    private fun projectKey(s: String) = s.lowercase().replace(Regex("[^a-z0-9]"), "")

    suspend fun installed(): Boolean = Ssh.exec("test -d /usr/local/emhttp/plugins/compose.manager && echo yes").out.contains("yes")

    suspend fun stacks(): List<Stack> {
        val r = Ssh.exec(
            "mkdir -p $ROOT; cd $ROOT; for d in */; do d=\${d%/}; [ -d \"\$d\" ] || continue; " +
                "n=\$(cat \"\$d/name\" 2>/dev/null | head -1); de=\$(cat \"\$d/description\" 2>/dev/null | head -1 | tr '\\t' ' '); " +
                "f=no; [ -f \"\$d/docker-compose.yml\" ] && f=yes; printf '%s\\t%s\\t%s\\t%s\\n' \"\$d\" \"\$n\" \"\$de\" \"\$f\"; done; " +
                "echo '---'; docker compose ls --all --format json 2>/dev/null"
        )
        val (list, ls) = r.out.split("\n---\n", "---\n").let { it.getOrElse(0) { "" } to it.getOrElse(1) { "" } }
        val status = mutableMapOf<String, String>()
        runCatching {
            val a = JSONArray(ls.trim().ifBlank { "[]" })
            for (i in 0 until a.length()) a.getJSONObject(i).let { status[projectKey(it.optString("Name"))] = it.optString("Status") }
        }
        return list.lines().filter { it.isNotBlank() }.mapNotNull { line ->
            val p = line.split('\t')
            if (p.size < 4) null
            else Stack(p[0], p[1].ifBlank { p[0] }, p[2], p[3] == "yes", status[projectKey(p[0])] ?: status[projectKey(p[1])] ?: "")
        }.sortedBy { it.name.lowercase() }
    }

    /** Runs docker compose in the stack's folder, so its .env and override file are picked up as normal. */
    suspend fun run(s: Stack, args: String, timeoutMs: Long = 600_000): ExecResult =
        Ssh.exec("cd ${shq(s.dir)} && docker compose -p ${shq(s.folder)} $args 2>&1", timeoutMs = timeoutMs)

    suspend fun up(s: Stack) = run(s, "up -d --remove-orphans")
    suspend fun down(s: Stack) = run(s, "down")
    suspend fun restart(s: Stack) = run(s, "restart")
    suspend fun update(s: Stack): ExecResult {
        val pull = run(s, "pull")
        if (!pull.ok) return pull
        val up = up(s)
        return ExecResult(up.code, pull.out.trimEnd() + "\n" + up.out, up.err)
    }
    suspend fun logs(s: Stack) = run(s, "logs --tail 200 --no-color --timestamps", 60_000)

    suspend fun read(s: Stack): String = Ssh.readText(s.file)
    suspend fun readEnv(s: Stack): String = runCatching { Ssh.readText(s.dir + "/.env") }.getOrDefault("")

    /** Saves the stack (making its folder if new). Compose Manager reads [name] from the "name" file. */
    suspend fun save(folder: String, name: String, yaml: String, env: String?): Stack {
        val dir = "$ROOT/$folder"
        Ssh.mkdirs(dir)
        Ssh.writeText("$dir/docker-compose.yml", yaml.trimEnd() + "\n")
        Ssh.writeText("$dir/name", name.trim().ifBlank { folder })
        if (env != null) {
            if (env.isBlank()) Ssh.exec("rm -f " + shq("$dir/.env")) else Ssh.writeText("$dir/.env", env.trimEnd() + "\n")
        }
        return Stack(folder, name.ifBlank { folder }, "", true, "")
    }

    suspend fun remove(s: Stack): ExecResult {
        val down = run(s, "down")
        Ssh.delete(s.dir)
        return down
    }

    /** Asks docker compose itself whether the file is valid, using a scratch copy so nothing live changes. */
    suspend fun checkOnServer(yaml: String, env: String?): ExecResult {
        val tmp = "/tmp/rudder-check-" + System.currentTimeMillis()
        Ssh.mkdirs(tmp)
        try {
            Ssh.writeText("$tmp/docker-compose.yml", yaml)
            if (!env.isNullOrBlank()) Ssh.writeText("$tmp/.env", env)
            return Ssh.exec("cd ${shq(tmp)} && docker compose config -q 2>&1", timeoutMs = 60_000)
        } finally {
            runCatching { Ssh.exec("rm -rf " + shq(tmp)) }
        }
    }

    // ---------- Checks on the phone ----------

    /** Quick checks while you type: valid YAML, then the common compose slip-ups. */
    fun check(text: String): List<YamlIssue> {
        val issues = mutableListOf<YamlIssue>()
        text.lines().forEachIndexed { i, l ->
            if (l.contains('\t')) issues += YamlIssue(i + 1, "Tabs aren't allowed in YAML. Use spaces.", true)
        }
        if (text.isBlank()) return listOf(YamlIssue(0, "The file is empty.", true))
        val doc = try {
            Load(LoadSettings.builder().setAllowDuplicateKeys(false).build()).loadFromString(text)
        } catch (e: MarkedYamlEngineException) {
            val line = e.problemMark.map { it.line + 1 }.orElse(e.contextMark.map { it.line + 1 }.orElse(0))
            return issues + YamlIssue(line, (e.problem ?: e.message ?: "Not valid YAML").replaceFirstChar { it.uppercase() }, true)
        } catch (e: Exception) {
            return issues + YamlIssue(0, e.message ?: "Not valid YAML", true)
        }
        val root = doc as? Map<*, *> ?: return issues + YamlIssue(0, "A compose file should start with keys like services:.", true)
        val known = setOf("services", "networks", "volumes", "configs", "secrets", "name", "version", "include")
        root.keys.map { it.toString() }.filter { it !in known && !it.startsWith("x-") }.forEach {
            issues += YamlIssue(lineOf(text, it, 0), "\"$it\" isn't a top-level compose key. Should it be indented under a service?", false)
        }
        if ("version" in root) issues += YamlIssue(lineOf(text, "version", 0), "\"version\" is no longer needed and can be removed.", false)
        val services = root["services"] as? Map<*, *>
        if (services == null) {
            if ("include" !in root) issues += YamlIssue(0, "There's no services: section.", true)
            return issues
        }
        if (services.isEmpty()) issues += YamlIssue(lineOf(text, "services", 0), "No services yet.", true)
        val names = mutableMapOf<String, String>()
        val hostPorts = mutableMapOf<String, String>()
        services.forEach { (k, v) ->
            val svc = k.toString()
            val line = lineOf(text, svc, 2)
            val m = v as? Map<*, *>
            if (m == null) { issues += YamlIssue(line, "Service \"$svc\" needs settings under it (at least an image:).", true); return@forEach }
            if (m["image"] == null && m["build"] == null && m["extends"] == null) issues += YamlIssue(line, "Service \"$svc\" needs an image: (or build:).", true)
            (m["container_name"] as? String)?.let { c ->
                names[c]?.let { other -> issues += YamlIssue(line, "\"$svc\" and \"$other\" both use container_name \"$c\".", true) }
                names[c] = svc
            }
            (m["ports"] as? List<*>)?.forEach { p ->
                val s = p?.toString() ?: return@forEach
                if (p is Map<*, *>) return@forEach
                if (p is Number) { issues += YamlIssue(line, "Port $s in \"$svc\" is best quoted, like \"$s:$s\".", false); return@forEach }
                if (!Regex("""^(\[?[0-9a-fA-F.:]+]?:)?(\d+(-\d+)?:)?\d+(-\d+)?(/(tcp|udp))?$""").matches(s.trim()))
                    issues += YamlIssue(line, "Port \"$s\" in \"$svc\" doesn't look right. Use host:container, like \"8080:80\".", true)
                else {
                    val parts = s.substringBefore('/').split(':')
                    if (parts.size >= 2) {
                        val host = parts[parts.size - 2]
                        hostPorts[host]?.let { other -> if (other != svc) issues += YamlIssue(line, "Host port $host is used by both \"$other\" and \"$svc\".", true) }
                        hostPorts[host] = svc
                    }
                }
            }
            (m["volumes"] as? List<*>)?.forEach { vol ->
                val s = vol as? String ?: return@forEach
                val host = s.substringBefore(':')
                if (s.contains(':') && host.startsWith("/mnt/disk") ) issues += YamlIssue(line, "\"$host\" points at one disk. /mnt/user/… is usually what you want.", false)
                if (s.contains(':') && host.startsWith("~")) issues += YamlIssue(line, "\"~\" means root's home on Unraid, which is wiped at reboot. Use /mnt/user/appdata/….", false)
            }
            val env = m["environment"]
            if (env != null && env !is Map<*, *> && env !is List<*>) issues += YamlIssue(line, "environment in \"$svc\" should be a list or key: value pairs.", true)
            if (m["restart"] == null) issues += YamlIssue(line, "\"$svc\" has no restart: policy, so it won't come back after a reboot. unless-stopped is common.", false)
        }
        return issues.distinct().sortedWith(compareBy({ !it.error }, { it.line }))
    }

    /** The line a key first appears on at roughly [indent] spaces (best effort, for pointing at problems). */
    private fun lineOf(text: String, key: String, indent: Int): Int {
        val re = Regex("""^\s{$indent,${indent + 4}}["']?${Regex.escape(key)}["']?\s*:""")
        text.lines().forEachIndexed { i, l -> if (re.containsMatchIn(l)) return i + 1 }
        return 0
    }

    /** Starting points for a new stack. */
    val templates: List<Pair<String, String>> = listOf(
        "Blank" to """services:
  app:
    image:
    container_name: app
    restart: unless-stopped
""",
        "Web app" to """services:
  app:
    image: nginx:latest
    container_name: my-app
    restart: unless-stopped
    ports:
      - "8080:80"
    volumes:
      - /mnt/user/appdata/my-app:/usr/share/nginx/html
    environment:
      - TZ=Europe/London
""",
        "App + database" to """services:
  app:
    image: ghcr.io/example/app:latest
    container_name: my-app
    restart: unless-stopped
    depends_on:
      - db
    ports:
      - "8080:8080"
    environment:
      - DB_HOST=db
      - DB_PASSWORD=${'$'}{DB_PASSWORD}
    volumes:
      - /mnt/user/appdata/my-app:/data
  db:
    image: postgres:16
    container_name: my-app-db
    restart: unless-stopped
    environment:
      - POSTGRES_PASSWORD=${'$'}{DB_PASSWORD}
    volumes:
      - /mnt/user/appdata/my-app/db:/var/lib/postgresql/data
""",
        "Linuxserver.io" to """services:
  app:
    image: lscr.io/linuxserver/APP:latest
    container_name: APP
    restart: unless-stopped
    environment:
      - PUID=99
      - PGID=100
      - TZ=Europe/London
    volumes:
      - /mnt/user/appdata/APP:/config
    ports:
      - "8080:8080"
""",
    )
}
