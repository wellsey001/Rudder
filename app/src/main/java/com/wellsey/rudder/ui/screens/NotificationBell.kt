package com.wellsey.rudder.ui.screens

import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import com.wellsey.rudder.ui.components.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wellsey.rudder.notify.Inbox
import com.wellsey.rudder.notify.InboxItem
import com.wellsey.rudder.ui.components.Palette
import com.wellsey.rudder.ui.components.press
import com.wellsey.rudder.util.Fmt
import java.time.Instant

/** The bell on Home: a dot for anything new, and a list of what Rudder's told you about. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationBell(nav: Nav) {
    val items by Inbox.items.collectAsState()
    val unread by Inbox.unread.collectAsState()
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { Inbox.reload() }

    Box {
        IconButton(onClick = { Inbox.reload(); open = true }) {
            Icon(if (unread > 0) Icons.Rounded.Notifications else Icons.Rounded.NotificationsNone, "Notifications", tint = Palette.Text)
        }
        if (unread > 0) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(top = 6.dp, end = 6.dp)
                    .then(Modifier.defaultMinSize(minWidth = 16.dp, minHeight = 16.dp)).clip(androidx.compose.foundation.shape.RoundedCornerShape(50))
                    .background(Palette.Accent).padding(horizontal = 3.dp, vertical = 3.dp),
                contentAlignment = Alignment.Center
            ) { Text(if (unread > 9) "9+" else "$unread", color = Palette.Bg, fontWeight = FontWeight.ExtraBold, style = com.wellsey.rudder.ui.components.centred(10.sp)) }
        }
    }

    if (open) {
        val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        LaunchedEffect(Unit) { Inbox.markRead() }
        ModalBottomSheet(onDismissRequest = { open = false }, sheetState = sheet, containerColor = Palette.Bg) {
            Column(Modifier.navigationBarsPadding().padding(horizontal = 20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
                    Text("Notifications", color = Palette.Text, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                    if (items.isNotEmpty()) Text(
                        "Clear all", color = Palette.Accent, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                        modifier = Modifier.press { Inbox.clear() }.padding(8.dp)
                    )
                }
                if (items.isEmpty()) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 36.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.NotificationsNone, null, tint = Palette.Faint, modifier = Modifier.size(40.dp))
                        Text("All caught up", color = Palette.Text, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                        Text("New downloads, requests and server alerts show up here.", color = Palette.Dim, fontSize = 13.sp)
                    }
                } else {
                    LazyColumn(Modifier.heightIn(max = 560.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(items, key = { it.id }) { item ->
                            InboxRow(item, onOpen = {
                                open = false
                                val t = item.type
                                val tabByName = Tab.entries.firstOrNull { it.name == item.tab }
                                when {
                                    // Opens the very show or film it was about.
                                    item.item != null -> { tabByName?.let(nav.tab); nav.open(Route.Detail(item.item)) }
                                    t != null -> nav.tab(destination(t))
                                    else -> tabByName?.let(nav.tab)
                                }
                            }, onDismiss = { Inbox.remove(item.id) })
                        }
                    }
                }
                Spacer(Modifier.padding(bottom = 16.dp))
            }
        }
    }
}

@Composable
private fun InboxRow(item: InboxItem, onOpen: () -> Unit, onDismiss: () -> Unit) {
    Row(Modifier.fillMaxWidth().press(onClick = onOpen).padding(vertical = 10.dp), verticalAlignment = Alignment.Top) {
        item.type?.let { Mascot(it, 40.dp) } ?: Box(Modifier.size(40.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title, color = Palette.Text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (item.text.isNotBlank()) Text(item.text, color = Palette.Dim, fontSize = 13.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(Fmt.ago(Instant.ofEpochMilli(item.time)), color = Palette.Faint, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
        }
        IconButton(onClick = onDismiss, modifier = Modifier.size(44.dp)) { Icon(Icons.Rounded.Close, "Dismiss", tint = Palette.Faint, modifier = Modifier.size(18.dp)) }
    }
}
