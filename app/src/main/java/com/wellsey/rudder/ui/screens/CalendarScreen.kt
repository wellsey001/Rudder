package com.wellsey.rudder.ui.screens

import com.wellsey.rudder.ui.components.press
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import com.wellsey.rudder.ui.components.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wellsey.rudder.data.CalItem
import com.wellsey.rudder.data.Kind
import com.wellsey.rudder.ui.RudderViewModel
import com.wellsey.rudder.ui.components.Palette
import com.wellsey.rudder.ui.components.Pill
import com.wellsey.rudder.ui.components.Poster
import com.wellsey.rudder.util.Fmt
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val EpisodeDot = Color(0xFF7CC4FF)
private val FilmDot = Color(0xFFFFC861)
private val AlbumDot = Color(0xFF6EE7A8)
private val MonthFmt = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.UK)
private val DayFmt = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.UK)

/** A month at a glance: dots on days with releases, tap a day to see what's out. */
@Composable
fun MonthCalendarScreen(vm: RudderViewModel, nav: Nav, showBack: Boolean = false) {
    val months by vm.months.collectAsState()
    val today = remember { LocalDate.now() }
    var month by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    var selected by rememberSaveable { mutableStateOf(today.toString()) }
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    val ym = YearMonth.parse(month)
    val sel = LocalDate.parse(selected)

    // This month and the next and previous ones, so the grey edge days have dots too.
    LaunchedEffect(month) {
        vm.loadMonth(ym)
        vm.loadMonth(ym.minusMonths(1))
        vm.loadMonth(ym.plusMonths(1))
    }

    val byDay = remember(months, filter) {
        months.values.flatten().distinctBy { it.serviceId + it.mediaId + it.detail + it.date }
            .filter { filter == null || it.kind.name == filter }
            .groupBy { Fmt.localDate(it.date) }
    }
    val loaded = months.containsKey(ym)
    val inMonth = byDay.filterKeys { YearMonth.from(it) == ym }.values.sumOf { it.size }
    val dayItems = byDay[sel].orEmpty().sortedBy { it.date }

    // Monday-first grid, whole weeks.
    val first = ym.atDay(1)
    val lead = (first.dayOfWeek.value - DayOfWeek.MONDAY.value)
    val weeks = (lead + ym.lengthOfMonth() + 6) / 7
    val days = (0 until weeks * 7).map { first.minusDays(lead.toLong()).plusDays(it.toLong()) }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = BottomBarSpace)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (showBack) IconButton(onClick = { nav.tab(Tab.More) }, modifier = Modifier.padding(end = 2.dp)) {
                    Icon(Icons.Rounded.ChevronLeft, "Back to More", tint = Palette.Text)
                }
                Text("Calendar", color = Palette.Text, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                Pill("Today", false) {
                    month = YearMonth.now().toString()
                    selected = today.toString()
                }
            }
            com.wellsey.rudder.ui.components.SectionSwitchRow()
            com.wellsey.rudder.ui.components.LocalTabInfo.current?.let { com.wellsey.rudder.ui.components.TabInfoLinesPublic(it) }
            com.wellsey.rudder.ui.components.FirstTimeHint()
            Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { month = ym.minusMonths(1).toString() }) { Icon(Icons.Rounded.ChevronLeft, "Previous month", tint = Palette.Text) }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(ym.format(MonthFmt), color = Palette.Text, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    Text(
                        when {
                            !loaded -> "Loading…"
                            inMonth == 0 -> "Nothing this month"
                            else -> "$inMonth ${if (inMonth == 1) "release" else "releases"} this month"
                        },
                        color = Palette.Dim, fontSize = 13.sp
                    )
                }
                IconButton(onClick = { month = ym.plusMonths(1).toString() }) { Icon(Icons.Rounded.ChevronRight, "Next month", tint = Palette.Text) }
            }
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Everything", filter == null) { filter = null }
                Pill("Episodes", filter == Kind.TV.name) { filter = Kind.TV.name }
                Pill("Films", filter == Kind.MOVIE.name) { filter = Kind.MOVIE.name }
                if (months.values.any { l -> l.any { it.kind == Kind.MUSIC } }) Pill("Albums", filter == Kind.MUSIC.name) { filter = Kind.MUSIC.name }
            }
            Row(Modifier.padding(top = 14.dp)) {
                listOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN").forEach {
                    Text(it, color = Palette.Faint, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
            Column(Modifier.padding(top = 6.dp)) {
                days.chunked(7).forEach { week ->
                    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        week.forEach { d ->
                            DayCell(
                                d, byDay[d].orEmpty(), inMonth = YearMonth.from(d) == ym, selected = d == sel, isToday = d == today,
                                modifier = Modifier.weight(1f)
                            ) {
                                selected = d.toString()
                                if (YearMonth.from(d) != ym) month = YearMonth.from(d).toString()
                            }
                        }
                    }
                }
            }
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Legend(EpisodeDot, "Episodes")
                Legend(FilmDot, "Films")
            }
            Text(
                (if (sel == today) "Today, " else "") + sel.format(DayFmt),
                color = Palette.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 22.dp, bottom = 6.dp)
            )
            if (dayItems.isEmpty()) Text("Nothing out on this day. Tap a day with a dot.", color = Palette.Dim, fontSize = 15.sp)
        }
        items(dayItems, key = { "d" + it.serviceId + it.mediaId + it.detail + it.date }) { c -> DayRow(c, today) { if (c.kind == Kind.MUSIC) nav.tab(Tab.Music) else nav.open(Route.Detail("${c.serviceId}:${c.mediaId}")) } }
    }
}

@Composable
private fun DayCell(d: LocalDate, items: List<CalItem>, inMonth: Boolean, selected: Boolean, isToday: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    var m = modifier.press(onClick = onClick).height(48.dp).clip(shape)
    if (selected) m = m.background(Palette.Accent)
    if (isToday && !selected) m = m.border(2.dp, Palette.Accent, shape)
    Column(
        m.semantics {
            contentDescription = d.format(DateTimeFormatter.ofPattern("d MMMM", Locale.UK)) +
                if (items.isNotEmpty()) ", ${items.size} ${if (items.size == 1) "release" else "releases"}" else ""
        },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            "${d.dayOfMonth}", fontSize = 15.sp,
            fontWeight = if (selected || isToday) FontWeight.ExtraBold else FontWeight.Medium,
            color = when {
                selected -> Palette.OnAccent
                inMonth -> Palette.Text
                else -> Palette.Faint.copy(alpha = 0.6f)
            }
        )
        Row(Modifier.padding(top = 4.dp).height(6.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            items.take(3).forEach { c ->
                Box(
                    Modifier.size(6.dp).clip(CircleShape).background(
                        if (selected) Palette.OnAccent else (when (c.kind) { Kind.TV -> EpisodeDot; Kind.MUSIC -> AlbumDot; Kind.MOVIE -> FilmDot }).copy(alpha = if (inMonth) 1f else 0.4f)
                    )
                )
            }
        }
    }
}

@Composable
private fun Legend(c: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(c))
        Spacer(Modifier.width(6.dp))
        Text(label, color = Palette.Dim, fontSize = 12.sp)
    }
}

@Composable
private fun DayRow(c: CalItem, today: LocalDate, onClick: () -> Unit) {
    val day = Fmt.localDate(c.date)
    val (badge, fg) = when {
        c.hasFile -> "Got it" to Palette.Green
        day.isBefore(today) -> "Missing" to Palette.Red
        c.kind == Kind.TV -> Fmt.time(c.date) to Palette.Dim
        c.kind == Kind.MUSIC -> (if (c.hasFile) "Got it" else "Out") to (if (c.hasFile) Palette.Green else Palette.Dim)
        else -> "Coming" to Palette.Dim
    }
    Row(Modifier.press(onClick = onClick).fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Poster(c.poster, Modifier.width(40.dp).height(60.dp), corner = 8.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(c.title, color = Palette.Text, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(when (c.kind) { Kind.TV -> c.detail; Kind.MUSIC -> "Album · ${c.detail}"; Kind.MOVIE -> "Film · ${c.detail}" }, color = Palette.Dim, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(
            badge, color = fg, fontSize = 12.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(fg.copy(alpha = 0.14f)).padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}
