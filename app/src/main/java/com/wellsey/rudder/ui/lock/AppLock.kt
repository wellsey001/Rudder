package com.wellsey.rudder.ui.lock

import com.wellsey.rudder.ui.components.press
import android.content.Context
import android.content.SharedPreferences
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.wellsey.rudder.ui.components.AnimatedLogo
import com.wellsey.rudder.ui.components.GlassBackground
import com.wellsey.rudder.ui.components.Palette
import com.wellsey.rudder.ui.components.blockTouches
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Optional fingerprint (or screen lock) to open Rudder, since it can delete files and stop containers. */
object AppLock {
    /** How long Rudder can be in the background before it locks again. */
    enum class After(val label: String, val ms: Long) {
        Now("Straight away", 0), OneMin("After 1 minute", 60_000), FiveMin("After 5 minutes", 300_000), Fifteen("After 15 minutes", 900_000)
    }

    private const val AUTH = BIOMETRIC_WEAK or DEVICE_CREDENTIAL
    private var prefs: SharedPreferences? = null
    private val _enabled = MutableStateFlow(false)
    val enabled: StateFlow<Boolean> = _enabled
    private val _after = MutableStateFlow(After.OneMin)
    val after: StateFlow<After> = _after

    /** Whether the lock screen is showing. */
    private val _locked = MutableStateFlow(false)
    val locked: StateFlow<Boolean> = _locked
    private var leftAt = 0L
    private var prompting = false
    /** The screen-lock prompt itself sends Rudder to the background; don't count that. */
    private var lastAuth = 0L

    fun init(ctx: Context) {
        if (prefs != null) return
        val p = ctx.getSharedPreferences("lock", Context.MODE_PRIVATE)
        prefs = p
        _enabled.value = p.getBoolean("enabled", false)
        _after.value = After.entries.firstOrNull { it.name == p.getString("after", null) } ?: After.OneMin
        _locked.value = _enabled.value
    }

    fun reload(ctx: Context) {
        prefs = null
        init(ctx)
        _locked.value = false
    }

    fun available(ctx: Context): Boolean = BiometricManager.from(ctx).canAuthenticate(AUTH) == BiometricManager.BIOMETRIC_SUCCESS

    fun setAfter(a: After) {
        _after.value = a
        prefs?.edit()?.putString("after", a.name)?.apply()
    }

    /** Turning it on asks for your fingerprint first, so you can't lock yourself out. */
    fun setEnabled(activity: FragmentActivity, on: Boolean, done: (String?) -> Unit) {
        if (!on) {
            _enabled.value = false
            prefs?.edit()?.putBoolean("enabled", false)?.apply()
            return done(null)
        }
        if (!available(activity)) return done("Set up a fingerprint or screen lock on your phone first")
        prompt(activity, "Turn on the lock") { ok, err ->
            if (ok) {
                _enabled.value = true
                prefs?.edit()?.putBoolean("enabled", true)?.apply()
            }
            done(err)
        }
    }

    fun onBackground() {
        if (!prompting) leftAt = System.currentTimeMillis()
    }

    fun onForeground() {
        if (prompting || System.currentTimeMillis() - lastAuth < 3000) return
        if (_enabled.value && !_locked.value && leftAt > 0 && System.currentTimeMillis() - leftAt >= _after.value.ms) _locked.value = true
    }

    fun unlock(activity: FragmentActivity) {
        if (!_locked.value || prompting) return
        prompt(activity, "Unlock Rudder") { ok, _ -> if (ok) _locked.value = false }
    }

    private fun prompt(activity: FragmentActivity, title: String, result: (Boolean, String?) -> Unit) {
        prompting = true
        val p = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult) {
                prompting = false
                lastAuth = System.currentTimeMillis()
                result(true, null)
            }

            override fun onAuthenticationError(code: Int, msg: CharSequence) {
                prompting = false
                result(false, if (code == BiometricPrompt.ERROR_USER_CANCELED || code == BiometricPrompt.ERROR_CANCELED) null else msg.toString())
            }
        })
        p.authenticate(
            BiometricPrompt.PromptInfo.Builder().setTitle(title).setSubtitle("Use your fingerprint or screen lock")
                .setAllowedAuthenticators(AUTH).build()
        )
    }
}

@Composable
fun LockScreen(onUnlock: () -> Unit) {
    GlassBackground(Modifier.blockTouches()) {
        Column(
            Modifier.align(Alignment.Center).padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            AnimatedLogo(84.dp)
            Spacer(Modifier.height(20.dp))
            Text("Rudder is locked", color = Palette.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(24.dp))
            Row(
                Modifier.press(onClick = onUnlock).clip(RoundedCornerShape(50)).background(Palette.Accent)
                    .padding(horizontal = 24.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Fingerprint, null, tint = Palette.OnAccent, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text("Unlock", color = Palette.OnAccent, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
