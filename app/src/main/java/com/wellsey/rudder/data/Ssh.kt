package com.wellsey.rudder.data

import android.content.Context
import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import com.jcraft.jsch.SftpATTRS
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream

/** How Rudder logs in to the server over SSH (for files and compose stacks). */
data class SshConfig(
    val host: String,
    val port: Int = 22,
    val user: String = "root",
    val password: String = "",
    /** A private key (OpenSSH or PEM text). Used instead of the password when set. */
    val key: String = "",
    val passphrase: String = "",
) {
    val ready: Boolean get() = host.isNotBlank() && user.isNotBlank() && (password.isNotEmpty() || key.isNotBlank())

    fun toJson(): JSONObject = JSONObject().put("host", host).put("port", port).put("user", user)
        .put("password", password).put("key", key).put("passphrase", passphrase)

    companion object {
        fun from(o: JSONObject) = SshConfig(
            o.optString("host"), o.optInt("port", 22), o.optString("user", "root"),
            o.optString("password"), o.optString("key"), o.optString("passphrase"),
        )
    }
}

/** Saved SSH login, kept encrypted, plus the server's fingerprint (trusted the first time we connect). */
object SshStore {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("ssh", Context.MODE_PRIVATE)

    fun load(ctx: Context): SshConfig? = runCatching {
        prefs(ctx).getString("config", null)?.let { SshConfig.from(JSONObject(Secure.decrypt(it))) }
    }.getOrNull()

    fun save(ctx: Context, c: SshConfig?) {
        val e = prefs(ctx).edit()
        if (c == null) e.remove("config").remove("fingerprint") else {
            val old = load(ctx)
            if (old != null && (old.host != c.host || old.port != c.port)) e.remove("fingerprint")
            e.putString("config", Secure.encrypt(c.toJson().toString()))
        }
        e.apply()
        Ssh.drop()
    }

    fun fingerprint(ctx: Context): String? = prefs(ctx).getString("fingerprint", null)
    fun trust(ctx: Context, fp: String?) = prefs(ctx).edit().apply { if (fp == null) remove("fingerprint") else putString("fingerprint", fp) }.apply()

    /** A guess at the server's address, from the saved Unraid service. */
    fun guessHost(): String {
        val u = ServiceStore.services.value.firstOrNull { it.type == ServiceType.UNRAID } ?: return ""
        return runCatching { java.net.URI(u.localUrl.ifBlank { u.remoteUrl }).host }.getOrNull().orEmpty()
    }
}

data class RemoteFile(
    val name: String,
    val path: String,
    val dir: Boolean,
    val link: Boolean,
    val size: Long,
    val modified: Long,
    val perms: String,
)

data class ExecResult(val code: Int, val out: String, val err: String) {
    val ok: Boolean get() = code == 0
    /** What to show: the output, then any errors. */
    val text: String get() = listOf(out.trimEnd(), err.trimEnd()).filter { it.isNotBlank() }.joinToString("\n").ifBlank { if (ok) "Done." else "Failed (exit code $code)." }
}

class SshError(message: String) : Exception(message)

/** Quotes [s] for the shell. */
fun shq(s: String): String = "'" + s.replace("'", "'\\''") + "'"

/** One shared SSH connection to the server, reopened when it drops. */
object Ssh {
    private val lock = Mutex()
    private var session: Session? = null
    private var appCtx: Context? = null

    fun init(ctx: Context) { appCtx = ctx.applicationContext }

    fun configured(ctx: Context): Boolean = SshStore.load(ctx)?.ready == true

    fun drop() {
        runCatching { session?.disconnect() }
        session = null
    }

    private fun open(ctx: Context): Session {
        session?.let { if (it.isConnected) return it }
        val c = SshStore.load(ctx) ?: throw SshError("Set up the SSH login first.")
        if (!c.ready) throw SshError("Set up the SSH login first.")
        val jsch = JSch()
        if (c.key.isNotBlank()) {
            jsch.addIdentity("rudder", c.key.trim().toByteArray(), null, c.passphrase.takeIf { it.isNotEmpty() }?.toByteArray())
        }
        val s = jsch.getSession(c.user, c.host, c.port)
        if (c.key.isBlank()) s.setPassword(c.password)
        // We check the fingerprint ourselves below: trusted the first time, then it must match.
        s.setConfig("StrictHostKeyChecking", "no")
        s.setConfig("PreferredAuthentications", if (c.key.isNotBlank()) "publickey,keyboard-interactive,password" else "password,keyboard-interactive")
        s.setServerAliveInterval(20_000)
        try {
            s.connect(12_000)
        } catch (e: Exception) {
            val m = e.message.orEmpty()
            throw SshError(
                when {
                    m.contains("Auth fail", true) || m.contains("auth", true) -> "The server didn't accept that login. Check the user name and password or key."
                    m.contains("timeout", true) -> "The server didn't answer on ${c.host}:${c.port}. Is SSH turned on (Settings > Management Access)?"
                    m.contains("refused", true) -> "${c.host} refused the connection on port ${c.port}. Turn on SSH in Unraid under Settings > Management Access."
                    m.contains("UnknownHost", true) || e is java.net.UnknownHostException -> "Can't find ${c.host}."
                    else -> "Couldn't connect: ${m.ifBlank { e.javaClass.simpleName }}"
                }
            )
        }
        val fp = s.hostKey?.getFingerPrint(jsch)
        val known = SshStore.fingerprint(ctx)
        if (known == null) SshStore.trust(ctx, fp)
        else if (fp != null && fp != known) {
            s.disconnect()
            throw SshError("The server's identity has changed since last time ($fp). If you've reinstalled it, forget the saved fingerprint in the SSH login settings.")
        }
        session = s
        return s
    }

    private suspend fun <T> withSession(block: (Session) -> T): T = withContext(Dispatchers.IO) {
        val ctx = appCtx ?: throw SshError("Not ready")
        lock.withLock {
            val s = open(ctx)
            try { block(s) } catch (e: com.jcraft.jsch.JSchException) {
                // A dropped connection: try once more with a fresh one.
                if (e.message?.contains("session is down", true) == true || !s.isConnected) { drop(); block(open(ctx)) } else throw e
            }
        }
    }

    /** Logs in and returns the server's name and the fingerprint now trusted. */
    suspend fun test(): Pair<String, String?> {
        val r = exec("hostname")
        if (!r.ok) throw SshError(r.text)
        return r.out.trim() to appCtx?.let { SshStore.fingerprint(it) }
    }

    /** Runs [cmd] in a login shell (so docker and plugin are on the PATH). */
    suspend fun exec(cmd: String, input: String? = null, timeoutMs: Long = 120_000): ExecResult = withSession { s ->
        val ch = s.openChannel("exec") as ChannelExec
        ch.setCommand("bash -lc " + shq(cmd))
        val out = ByteArrayOutputStream()
        val err = ByteArrayOutputStream()
        ch.setErrStream(err)
        val stdout = ch.inputStream
        val stdin: OutputStream? = if (input != null) ch.outputStream else null
        ch.connect(10_000)
        if (stdin != null) { stdin.write(input!!.toByteArray()); stdin.flush(); stdin.close() }
        val buf = ByteArray(8192)
        val start = System.currentTimeMillis()
        while (true) {
            while (stdout.available() > 0) {
                val n = stdout.read(buf); if (n < 0) break
                if (out.size() < 2_000_000) out.write(buf, 0, n)
            }
            if (ch.isClosed) { if (stdout.available() > 0) continue; break }
            if (System.currentTimeMillis() - start > timeoutMs) { ch.disconnect(); throw SshError("That took too long, so Rudder stopped waiting. It may still be running on the server.") }
            Thread.sleep(60)
        }
        val code = ch.exitStatus
        ch.disconnect()
        ExecResult(code, out.toString(Charsets.UTF_8.name()), err.toString(Charsets.UTF_8.name()))
    }

    private fun <T> sftpOn(s: Session, block: (ChannelSftp) -> T): T {
        val ch = s.openChannel("sftp") as ChannelSftp
        ch.connect(10_000)
        try { return block(ch) } catch (e: com.jcraft.jsch.SftpException) {
            throw SshError(
                when (e.id) {
                    ChannelSftp.SSH_FX_NO_SUCH_FILE -> "That file or folder doesn't exist."
                    ChannelSftp.SSH_FX_PERMISSION_DENIED -> "Permission denied."
                    else -> e.message ?: "The file operation failed."
                }
            )
        } finally { ch.disconnect() }
    }

    suspend fun <T> sftp(block: (ChannelSftp) -> T): T = withSession { s -> sftpOn(s, block) }

    suspend fun list(path: String): List<RemoteFile> = sftp { ch ->
        @Suppress("UNCHECKED_CAST")
        val v = ch.ls(path) as java.util.Vector<ChannelSftp.LsEntry>
        v.filter { it.filename != "." && it.filename != ".." }.map { e ->
            val a = e.attrs
            val full = path.trimEnd('/') + "/" + e.filename
            val dir = a.isDir || (a.isLink && runCatching { ch.stat(full).isDir }.getOrDefault(false))
            RemoteFile(e.filename, full, dir, a.isLink, a.size, a.mTime * 1000L, a.permissionsString)
        }.sortedWith(compareBy({ !it.dir }, { it.name.lowercase() }))
    }

    suspend fun stat(path: String): SftpATTRS? = runCatching { sftp { it.stat(path) } }.getOrNull()

    suspend fun readText(path: String, max: Long = 2_000_000): String = sftp { ch ->
        val a = ch.stat(path)
        if (a.size > max) throw SshError("That file is too big to open here (${a.size / 1024} KB).")
        ch.get(path).use { it.readBytes().toString(Charsets.UTF_8) }
    }

    suspend fun writeText(path: String, text: String) = sftp { ch ->
        ch.put(text.byteInputStream(), path, ChannelSftp.OVERWRITE)
    }

    suspend fun upload(input: InputStream, path: String) = sftp { ch -> input.use { ch.put(it, path, ChannelSftp.OVERWRITE) } }

    suspend fun download(path: String, out: OutputStream) = sftp { ch -> out.use { ch.get(path, it) } }

    suspend fun mkdirs(path: String) {
        val r = exec("mkdir -p " + shq(path))
        if (!r.ok) throw SshError(r.text)
    }

    suspend fun rename(from: String, to: String) = sftp { it.rename(from, to) }

    suspend fun delete(path: String) {
        val r = exec("rm -rf -- " + shq(path))
        if (!r.ok) throw SshError(r.text)
    }
}
