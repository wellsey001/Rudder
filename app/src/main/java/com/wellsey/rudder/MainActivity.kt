package com.wellsey.rudder

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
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

class MainActivity : ComponentActivity() {
    companion object {
        const val EXTRA_TAB = "com.wellsey.rudder.TAB"
    }

    private val vm: RudderViewModel by viewModels()
    private var openTab by mutableStateOf<OpenTab?>(null)
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handle(intent)
        setContent { RudderTheme { Shell(vm, openTab) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(i: Intent?) {
        i?.getStringExtra(EXTRA_TAB)?.let { openTab = OpenTab(it) }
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
