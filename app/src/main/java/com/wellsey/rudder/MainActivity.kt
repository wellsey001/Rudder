package com.wellsey.rudder

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.wellsey.rudder.ui.RudderViewModel
import com.wellsey.rudder.ui.screens.Shell
import com.wellsey.rudder.ui.theme.RudderTheme

class MainActivity : ComponentActivity() {
    private val vm: RudderViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { RudderTheme { Shell(vm) } }
    }

    override fun onResume() {
        super.onResume()
        vm.refreshAll()
    }
}
