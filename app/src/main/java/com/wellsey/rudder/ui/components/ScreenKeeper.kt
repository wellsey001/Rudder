package com.wellsey.rudder.ui.components

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay
import java.time.LocalTime

/**
 * Keeps the screen awake while Rudder is open (never, while charging, or always) and dims it overnight if you
 * ask. Android undoes both by itself as soon as you leave the app.
 */
@Composable
fun ScreenKeeper() {
    val activity = LocalContext.current as? Activity ?: return
    val keepOn by TabletPrefs.keepOn.collectAsState()
    val dim by TabletPrefs.dim.collectAsState()
    val from by TabletPrefs.dimFrom.collectAsState()
    val to by TabletPrefs.dimTo.collectAsState()
    var charging by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                charging = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
            }
        }
        // The battery broadcast is sticky, so this also tells us the current state straight away.
        activity.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let { receiver.onReceive(activity, it) }
        onDispose { runCatching { activity.unregisterReceiver(receiver) } }
    }

    val awake = keepOn == "always" || (keepOn == "charging" && charging)
    LaunchedEffect(awake) {
        if (awake) activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    LaunchedEffect(dim, from, to) {
        while (true) {
            val lp = activity.window.attributes
            val want = if (dim && TabletPrefs.inDimWindow(LocalTime.now().hour)) 0.04f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            if (lp.screenBrightness != want) {
                lp.screenBrightness = want
                activity.window.attributes = lp
            }
            delay(60_000)
        }
    }
}
