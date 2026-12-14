package com.wellsey.rudder.data

import android.content.Context
import android.util.Base64
import org.json.JSONObject
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Saves your services and settings to a file, and puts them back. With a password the file is
 * encrypted (AES-GCM), since it holds your API keys and logins.
 */
object Backup {
    /** The settings files worth keeping. Widgets and caches rebuild themselves. */
    private val FILES = listOf(
        "services", "look", "request_alerts", "download_alerts", "server_alerts", "lock",
        "tablet", "tidy", "dead_downloads", "daily_summary", "move_spots",
    )
    /**
     * Things that belong to this device only. "locked" is the service list encrypted with this device's own
     * key, which no other device can open, so the services travel separately (see "serviceList").
     */
    private val SKIP = setOf("asked_notifications", "seen", "notified", "since", "active", "told", "locked", "list", "pending", "last", "sent")

    /** Somewhere for a backup shared from another device to wait until Settings opens it. */
    val incoming = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)

    class WrongPassword : Exception("That password doesn't open this backup")
    class NeedsPassword : Exception("This backup is protected with a password")

    fun export(ctx: Context, password: String?): String {
        val data = JSONObject()
        FILES.forEach { name ->
            val o = JSONObject()
            ctx.getSharedPreferences(name, Context.MODE_PRIVATE).all.forEach { (k, v) ->
                if (k in SKIP || k.startsWith("ready:") || k.startsWith("seen") || k.startsWith("notified")) return@forEach
                when (v) {
                    is Boolean -> o.put(k, JSONObject().put("t", "b").put("v", v))
                    is Int -> o.put(k, JSONObject().put("t", "i").put("v", v))
                    is Long -> o.put(k, JSONObject().put("t", "l").put("v", v))
                    is Float -> o.put(k, JSONObject().put("t", "f").put("v", v.toDouble()))
                    is String -> o.put(k, JSONObject().put("t", "s").put("v", v))
                    is Set<*> -> o.put(k, JSONObject().put("t", "ss").put("v", org.json.JSONArray(v.map { it.toString() })))
                }
            }
            data.put(name, o)
        }
        // Your services, readable anywhere (the whole file is encrypted when you give a password).
        data.put("serviceList", org.json.JSONArray(ServiceStore.services.value.map { it.toJson() }))
        val out = JSONObject().put("rudder", 1).put("made", System.currentTimeMillis())
        if (password.isNullOrEmpty()) return out.put("data", data).toString(2)
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key(password, salt), GCMParameterSpec(128, iv))
        val enc = c.doFinal(data.toString().toByteArray())
        return out.put("salt", b64(salt)).put("iv", b64(iv)).put("secret", b64(enc)).toString(2)
    }

    fun isEncrypted(text: String): Boolean = runCatching { JSONObject(text).has("secret") }.getOrDefault(false)

    /** Restores a backup. Returns how many services it brought back. */
    fun restore(ctx: Context, text: String, password: String?): Int {
        val o = try {
            JSONObject(text)
        } catch (e: Exception) {
            throw IllegalArgumentException("That file isn't a Rudder backup")
        }
        if (!o.has("rudder")) throw IllegalArgumentException("That file isn't a Rudder backup")
        val data = if (o.has("secret")) {
            if (password.isNullOrEmpty()) throw NeedsPassword()
            try {
                val c = Cipher.getInstance("AES/GCM/NoPadding")
                c.init(Cipher.DECRYPT_MODE, key(password, unb64(o.getString("salt"))), GCMParameterSpec(128, unb64(o.getString("iv"))))
                JSONObject(String(c.doFinal(unb64(o.getString("secret")))))
            } catch (e: Exception) {
                throw WrongPassword()
            }
        } else o.getJSONObject("data")

        FILES.forEach { name ->
            val prefs = data.optJSONObject(name) ?: return@forEach
            val e = ctx.getSharedPreferences(name, Context.MODE_PRIVATE).edit()
            prefs.keys().forEach { k ->
                if (k in SKIP) return@forEach
                val item = prefs.getJSONObject(k)
                when (item.optString("t")) {
                    "b" -> e.putBoolean(k, item.getBoolean("v"))
                    "i" -> e.putInt(k, item.getInt("v"))
                    "l" -> e.putLong(k, item.getLong("v"))
                    "f" -> e.putFloat(k, item.getDouble("v").toFloat())
                    "s" -> e.putString(k, item.getString("v"))
                    "ss" -> item.getJSONArray("v").let { a -> e.putStringSet(k, (0 until a.length()).map { a.getString(it) }.toSet()) }
                }
            }
            e.commit()
        }
        // Load the restored services into the running app (older backups kept them as a plain "list").
        val list = runCatching {
            val arr = data.optJSONArray("serviceList")
                ?: data.optJSONObject("services")?.optJSONObject("list")?.optString("v")?.let { org.json.JSONArray(it) }
                ?: org.json.JSONArray()
            (0 until arr.length()).mapNotNull { ServiceConfig.fromJson(arr.getJSONObject(it)) }
        }.getOrDefault(emptyList())
        ServiceStore.replaceAll(list)
        return list.size
    }

    private fun key(password: String, salt: ByteArray): SecretKeySpec {
        val f = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val bytes = f.generateSecret(PBEKeySpec(password.toCharArray(), salt, 120_000, 256)).encoded
        return SecretKeySpec(bytes, "AES")
    }

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
    private fun unb64(s: String) = Base64.decode(s, Base64.NO_WRAP)
}
