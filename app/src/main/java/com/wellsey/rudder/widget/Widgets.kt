package com.wellsey.rudder.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.wellsey.rudder.MainActivity
import com.wellsey.rudder.ui.theme.Looks
import com.wellsey.rudder.util.Fmt

private val Bg = Color(0xF20D1522)
private val White = Color.White
private val Dim = Color(0xB3FFFFFF)
private val Faint = Color(0x73FFFFFF)
private val Track = Color(0x26FFFFFF)

private fun accent(): Color = Color(Looks.accent.value.dark)

@Composable
private fun Card(tab: String, content: @Composable ColumnScope.() -> Unit) {
    val ctx = LocalContext.current
    Column(
        GlanceModifier.fillMaxSize().cornerRadius(24.dp).background(ColorProvider(Bg)).padding(14.dp)
            .clickable(actionStartActivity(Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, tab))),
        content = content
    )
}

@Composable
private fun Heading(text: String, right: String = "") {
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = TextStyle(color = ColorProvider(accent()), fontSize = 13.sp, fontWeight = FontWeight.Bold), modifier = GlanceModifier.defaultWeight())
        if (right.isNotBlank()) Text(right, style = TextStyle(color = ColorProvider(Dim), fontSize = 12.sp))
    }
    Spacer(GlanceModifier.height(8.dp))
}

@Composable
private fun Line(text: String, size: Int = 14, colour: Color = White, bold: Boolean = false) {
    Text(
        text, maxLines = 1,
        style = TextStyle(color = ColorProvider(colour), fontSize = size.sp, fontWeight = if (bold) FontWeight.Medium else FontWeight.Normal)
    )
}

@Composable
private fun Empty(text: String) = Line(text, 13, Dim)

/** Downloads: qBittorrent speeds and what's downloading. */
class DownloadsWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Looks.init(context)
        val s = WidgetData.load(context)
        provideContent {
            Card("Downloads") {
                val speeds = if (s?.down != null) "↓ ${Fmt.speed(s.down)}  ↑ ${Fmt.speed(s.up ?: 0)}" else ""
                Heading("Downloads", speeds)
                if (s == null || s.downloads.isEmpty()) Empty("Nothing downloading")
                s?.downloads?.forEach { (name, p, eta) ->
                    Line(name, 13, bold = true)
                    Row(GlanceModifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        LinearProgressIndicator(
                            progress = p, modifier = GlanceModifier.defaultWeight().height(4.dp),
                            color = ColorProvider(accent()), backgroundColor = ColorProvider(Track)
                        )
                        Spacer(GlanceModifier.width(8.dp))
                        Text("${(p * 100).toInt()}%${if (eta.isNotBlank()) " · $eta" else ""}", style = TextStyle(color = ColorProvider(Faint), fontSize = 11.sp))
                    }
                }
            }
        }
    }
}

/** Coming up: the next episodes and films. */
class UpcomingWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Looks.init(context)
        val s = WidgetData.load(context)
        provideContent {
            Card("Calendar") {
                Heading("Coming up")
                if (s == null || s.upcoming.isEmpty()) Empty("Nothing in the next two weeks")
                s?.upcoming?.forEach { (title, detail, whenText) ->
                    Row(GlanceModifier.fillMaxWidth().padding(bottom = 7.dp)) {
                        Column(GlanceModifier.defaultWeight()) {
                            Line(title, 13, bold = true)
                            Line(detail, 12, Dim)
                        }
                        Spacer(GlanceModifier.width(8.dp))
                        Text(whenText, style = TextStyle(color = ColorProvider(Faint), fontSize = 11.sp))
                    }
                }
            }
        }
    }
}

/** Server: Unraid at a glance, plus who's watching. */
class ServerWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Looks.init(context)
        val s = WidgetData.load(context)
        provideContent {
            Card("Server") {
                if (s?.serverName == null) {
                    Heading("Server")
                    Empty("Add Unraid in Rudder to see your server here")
                } else {
                    Heading(s.serverName, if (s.started) "Array started" else "Array stopped")
                    s.storage?.let { st ->
                        Line("Storage ${(st * 100).toInt()}%", 12, Dim)
                        LinearProgressIndicator(
                            progress = st, modifier = GlanceModifier.fillMaxWidth().height(4.dp).padding(top = 4.dp),
                            color = ColorProvider(if (st > 0.9f) Color(0xFFFF453A) else accent()), backgroundColor = ColorProvider(Track)
                        )
                        Spacer(GlanceModifier.height(8.dp))
                    }
                    Line("${s.running} of ${s.containers} containers running", 13)
                    s.cpu?.let { Line("CPU ${it.toInt()}%", 13, Dim) }
                }
                s?.watching?.let { w -> Line(if (w == 0) "Nobody watching" else "$w watching now", 13, if (w > 0) accent() else Dim, bold = w > 0) }
            }
        }
    }
}

class DownloadsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = DownloadsWidget()
}

class UpcomingWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = UpcomingWidget()
}

class ServerWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ServerWidget()
}

object Widgets {
    suspend fun updateAll(ctx: Context) {
        runCatching { DownloadsWidget().updateAll(ctx) }
        runCatching { UpcomingWidget().updateAll(ctx) }
        runCatching { ServerWidget().updateAll(ctx) }
    }
}
