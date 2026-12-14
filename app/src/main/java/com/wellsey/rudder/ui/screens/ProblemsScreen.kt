package com.wellsey.rudder.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wellsey.rudder.data.Problems
import com.wellsey.rudder.ui.components.GlassBackground
import com.wellsey.rudder.ui.components.Hint
import com.wellsey.rudder.ui.components.IconButton
import com.wellsey.rudder.ui.components.Palette
import com.wellsey.rudder.ui.components.Pill
import com.wellsey.rudder.ui.components.blockTouches
import com.wellsey.rudder.ui.components.glass
import com.wellsey.rudder.util.Fmt
import java.time.Instant

/** What went wrong recently, and a report to copy or share (no keys or passwords in it). */
@Composable
fun ProblemsScreen(nav: Nav) {
    val ctx = LocalContext.current
    var list by remember { mutableStateOf(Problems.all()) }
    BackHandler { nav.back() }
    val report = { Problems.report(runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "") }
    GlassBackground(Modifier.blockTouches()) {
        LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 48.dp)) {
            item {
                IconButton(onClick = { nav.back() }) { Icon(Icons.Rounded.ArrowBack, "Back", tint = Palette.Text) }
                Text("Problem report", color = Palette.Text, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                Text(
                    "Requests that went wrong, kept privately on this phone. Copy the report and paste it to whoever's helping. Keys, tokens and passwords are never included.",
                    color = Palette.Dim, fontSize = 14.sp, lineHeight = 19.sp
                )
                Row(Modifier.padding(top = 14.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("Copy report", true) {
                        ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Rudder report", report()))
                        Toast.makeText(ctx, "Report copied", Toast.LENGTH_SHORT).show()
                    }
                    Pill("Share", false) {
                        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, report()), "Share report"))
                    }
                    Pill("Clear", false) {
                        Problems.clear()
                        list = emptyList()
                    }
                }
                if (list.isEmpty()) Hint("Nothing's gone wrong lately.")
            }
            items(list) { e ->
                Column(Modifier.padding(bottom = 8.dp).fillMaxWidth().glass().padding(12.dp)) {
                    Text(e.service, color = Palette.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(e.detail, color = Palette.Amber, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))
                    Text("${e.what} · ${Fmt.ago(Instant.ofEpochMilli(e.at))}", color = Palette.Faint, fontSize = 12.sp, maxLines = 2, modifier = Modifier.padding(top = 2.dp))
                }
            }
        }
    }
}
