package com.wellsey.rudder.ui.screens

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wellsey.rudder.ui.RudderViewModel
import com.wellsey.rudder.ui.components.Palette
import com.wellsey.rudder.ui.components.SectionHeader
import com.wellsey.rudder.ui.components.glass
import com.wellsey.rudder.ui.components.press

/** The last counts the manager pages saw, so the Server tab's tiles can show them without asking the server. */
object ManageStats {
    var updates by mutableIntStateOf(-1)
    var stacks by mutableIntStateOf(-1)
    var stacksUp by mutableIntStateOf(-1)
    var notes by mutableIntStateOf(-1)
    private var loaded = false

    private fun prefs(c: Context) = c.getSharedPreferences("manage_stats", Context.MODE_PRIVATE)

    fun load(c: Context) {
        if (loaded) return
        loaded = true
        prefs(c).let { updates = it.getInt("updates", -1); stacks = it.getInt("stacks", -1); stacksUp = it.getInt("stacksUp", -1); notes = it.getInt("notes", -1) }
    }

    fun save(c: Context) = prefs(c).edit().putInt("updates", updates).putInt("stacks", stacks).putInt("stacksUp", stacksUp).putInt("notes", notes).apply()
}

private data class Tile(val label: String, val sub: String, val icon: ImageVector, val colour: Color, val badge: Int, val go: () -> Unit)

/** The Server tab's Manage grid: Files, Compose, Updates, Shares, Tools and Free up space, each with something live. */
@Composable
fun ManageTiles(vm: RudderViewModel, nav: Nav, unraid: Boolean, arr: Boolean) {
    val ctx = LocalContext.current
    ManageStats.load(ctx)
    val overview by vm.unraid.collectAsState()
    val full = overview?.takeIf { it.capTotalKb > 0 }?.let { (it.capUsedKb * 100 / it.capTotalKb).toInt() }
    val tiles = buildList {
        if (unraid) {
            add(Tile("Files", "Browse, move & upload", Icons.Rounded.Folder, Color(0xFFFF3EA5), 0) { nav.open(Route.Manage("Files")) })
            add(Tile(
                "Compose",
                if (ManageStats.stacks >= 0) "${ManageStats.stacks} stack${if (ManageStats.stacks == 1) "" else "s"}" + (if (ManageStats.stacksUp >= 0) " · ${ManageStats.stacksUp} up" else "") else "Your stacks",
                Icons.Rounded.Layers, Color(0xFF8E73FF), 0
            ) { nav.open(Route.Manage("Compose")) })
            add(Tile(
                "Updates",
                when { ManageStats.updates > 0 -> "${ManageStats.updates} waiting"; ManageStats.updates == 0 -> "All up to date"; else -> "Containers & plugins" },
                Icons.Rounded.Update, Color(0xFF35C5F4), ManageStats.updates.coerceAtLeast(0)
            ) { nav.open(Route.Manage("Updates")) })
            add(Tile("Shares", full?.let { "$it% full" } ?: "Space & settings", Icons.Rounded.Storage, Color(0xFFF5C451), 0) { nav.open(Route.Manage("Shares")) })
            add(Tile(
                "Tools",
                if (ManageStats.notes > 0) "${ManageStats.notes} notification${if (ManageStats.notes == 1) "" else "s"}" else "Array, VMs, logs",
                Icons.Rounded.Build, Color(0xFF3BB273), ManageStats.notes.coerceAtLeast(0)
            ) { nav.open(Route.Manage("Tools")) })
        }
        if (arr) add(Tile("Free up space", "Watched & biggest", Icons.Rounded.CleaningServices, Color(0xFFFF8A4C), 0) { nav.open(Route.FreeSpace) })
    }
    Column(Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
        SectionHeader("Manage")
        tiles.chunked(2).forEach { pair ->
            Row(Modifier.padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { t -> TileCard(t, Modifier.weight(1f)) }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun TileCard(t: Tile, modifier: Modifier) {
    Box(modifier.glass(RoundedCornerShape(20.dp)).press(onClick = t.go)) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(t.colour.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                Icon(t.icon, null, tint = t.colour, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.height(10.dp))
            Text(t.label, color = Palette.Text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1)
            Text(t.sub, color = Palette.Dim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (t.badge > 0) Text(
            "${t.badge}", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.TopEnd).padding(10.dp).clip(RoundedCornerShape(10.dp)).background(Palette.Accent).padding(horizontal = 7.dp, vertical = 1.dp)
        )
    }
}
