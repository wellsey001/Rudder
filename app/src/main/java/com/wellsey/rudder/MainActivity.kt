package com.wellsey.rudder

import androidx.compose.foundation.layout.fillMaxSize
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import com.wellsey.rudder.ui.lock.AppLock
import com.wellsey.rudder.ui.lock.LockScreen
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.wellsey.rudder.data.ServiceStore
import com.wellsey.rudder.data.ServiceType
import com.wellsey.rudder.ui.RudderViewModel
import com.wellsey.rudder.ui.screens.OpenTab
import com.wellsey.rudder.ui.screens.Shell
import com.wellsey.rudder.ui.theme.RudderTheme

class MainActivity : FragmentActivity() {
    companion object {
        const val EXTRA_TAB = "com.wellsey.rudder.TAB"
        /** A show or film to open ("serviceId:mediaId"). */
        const val EXTRA_ITEM = "com.wellsey.rudder.ITEM"
    }

    private val vm: RudderViewModel by viewModels()
    private var openTab by mutableStateOf<OpenTab?>(null)
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Opening.play(this, savedInstanceState, R.raw.opening, 0xFFFF8A4C.toInt())
        handle(intent)
        setContent {
        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
            RudderTheme {
com.wellsey.rudder.SeasonalTheme {
                val locked by AppLock.locked.collectAsState()
                val lockOn by AppLock.enabled.collectAsState()
                Shell(vm, openTab)
                com.wellsey.rudder.ui.components.ScreenKeeper()
                if (locked) {
                    LockScreen { AppLock.unlock(this@MainActivity) }
                    LaunchedEffect(Unit) { AppLock.unlock(this@MainActivity) }
                }
                // Keep Rudder's screen out of the recent-apps preview while the lock is on.
                LaunchedEffect(lockOn) { if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(!lockOn) }
            }
}
        
            com.wellsey.rudder.SeasonalLayer()
        }
    }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(i: Intent?) {
        // A settings file from another device (shared to Rudder, or opened from a file manager).
        val stream: android.net.Uri? = when {
            i?.action == Intent.ACTION_VIEW && i.type == "application/json" -> i.data
            i?.action == Intent.ACTION_SEND && i.type == "application/json" ->
                if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, android.net.Uri::class.java)
                else @Suppress("DEPRECATION") i.getParcelableExtra(Intent.EXTRA_STREAM)
            else -> null
        }
        if (stream != null) {
            val text = runCatching { contentResolver.openInputStream(stream)!!.use { it.readBytes().decodeToString() } }.getOrNull()
            if (text != null) {
                com.wellsey.rudder.data.Backup.incoming.value = text
                com.wellsey.rudder.ui.screens.SettingsTab.last = com.wellsey.rudder.ui.screens.STab.About
                openTab = OpenTab("Home", route = com.wellsey.rudder.ui.screens.Route.Settings)
            }
            return
        }
        if (i?.action == Intent.ACTION_SEND) {
            val text = i.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
            if (text.isNotBlank()) openTab = OpenTab("Home", route = com.wellsey.rudder.ui.screens.Route.Shared(text))
            return
        }
        if (i?.getStringExtra(EXTRA_TAB) == "Search") {
            openTab = OpenTab("Home", route = com.wellsey.rudder.ui.screens.Route.Search)
            return
        }
        i?.getStringExtra(EXTRA_TAB)?.let { t ->
            openTab = OpenTab(t, route = i.getStringExtra(EXTRA_ITEM)?.let { com.wellsey.rudder.ui.screens.Route.Detail(it) })
        }
    }

    override fun onStart() {
        super.onStart()
        AppLock.onForeground()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) AppLock.onBackground()
    }

    override fun onResume() {
        super.onResume()
        vm.refreshAll()
        vm.checkForUpdateQuietly()
        // Ask once for notifications, as soon as there's a Seerr to be notified about.
        val prefs = getSharedPreferences("look", MODE_PRIVATE)
        if (Build.VERSION.SDK_INT >= 33 &&
            ServiceStore.services.value.isNotEmpty() &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            !prefs.getBoolean("asked_notifications", false)
        ) {
            prefs.edit().putBoolean("asked_notifications", true).apply()
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
