package com.wellsey.rudder.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wellsey.rudder.data.CalItem
import com.wellsey.rudder.data.Kind
import com.wellsey.rudder.ui.RudderViewModel
import com.wellsey.rudder.ui.components.Hint
import com.wellsey.rudder.ui.components.Palette
import com.wellsey.rudder.ui.components.Pill
import com.wellsey.rudder.ui.components.Poster
import com.wellsey.rudder.ui.components.ScreenTitle
import com.wellsey.rudder.ui.components.SectionHeader
import com.wellsey.rudder.ui.components.glass
import com.wellsey.rudder.util.Fmt
import java.time.LocalDate

private sealed interface CalRow {
    data class Day(val date: LocalDate) : CalRow
    data class Item(val item: CalItem) : CalRow
}

@Composable
fun CalendarScreen(vm: RudderViewModel, nav: Nav) {
    val calendar by vm.calendar.collectAsState()
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    val rows = remember(calendar, filter) {
        val today = LocalDate.now()
        val out = ArrayList<CalRow>()
        var last: LocalDate? = null
        calendar.filter {
            Fmt.localDate(it.date) >= today && (filter == null || it.kind.name == filter)
        }.forEach {
            val d = Fmt.localDate(it.date)
            if (d != last) {
                out += CalRow.Day(d)
                last = d
            }
            out += CalRow.Item(it)
        }
        out
    }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = BottomBarSpace)
    ) {
        item {
            ScreenTitle("Calendar", "The next two weeks")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("All", filter == null) { filter = null }
                Pill("TV", filter == Kind.TV.name) { filter = Kind.TV.name }
                Pill("Films", filter == Kind.MOVIE.name) { filter = Kind.MOVIE.name }
            }
            if (rows.isEmpty()) Hint("Nothing coming up in the next two weeks.", Modifier.padding(top = 16.dp))
        }
        items(rows.size) { i ->
            when (val r = rows[i]) {
                is CalRow.Day -> SectionHeader(Fmt.day(r.date))
                is CalRow.Item -> {
                    val c = r.item
                    Row(
                        Modifier.fillMaxWidth().padding(bottom = 8.dp).glass()
                            .clickable { nav.open(Route.Detail("${c.serviceId}:${c.mediaId}")) }.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Poster(c.poster, Modifier.width(48.dp).height(72.dp), corner = 8.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(c.title, color = Palette.Text, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(c.detail, color = Palette.Dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (c.kind == Kind.TV) Text(Fmt.time(c.date), color = Palette.Faint, fontSize = 12.sp)
                        }
                        val (label, colour) = when {
                            c.hasFile -> "Got it" to Palette.Green
                            c.date.isBefore(java.time.Instant.now()) -> "Missing" to Palette.Red
                            else -> "Upcoming" to Palette.Accent
                        }
                        Box(Modifier.clip(RoundedCornerShape(50)).background(colour.copy(alpha = 0.18f)).padding(horizontal = 10.dp, vertical = 4.dp)) {
                            Text(label, color = colour, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

@Suppress("unused")
private val keepColor = Color.Unspecified
