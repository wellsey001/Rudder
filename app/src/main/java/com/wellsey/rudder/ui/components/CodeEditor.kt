package com.wellsey.rudder.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Mono = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 19.sp)

/** Colours YAML as you type: keys, comments, strings and list dashes. */
private class YamlColours(val key: Color, val comment: Color, val str: Color, val dash: Color) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val src = text.text
        val out = buildAnnotatedString {
            append(src)
            var start = 0
            src.split('\n').forEach { line ->
                val hash = line.indexOf(" #").let { if (line.trimStart().startsWith("#")) line.indexOf('#') else if (it >= 0) it + 1 else -1 }
                val body = if (hash >= 0) line.substring(0, hash) else line
                Regex("""^(\s*)(- )?([\w.\-"'/${'$'}{}]+)\s*:(\s|$)""").find(body)?.let { m ->
                    val g = m.groups[3]!!
                    addStyle(SpanStyle(color = key, fontWeight = FontWeight.SemiBold), start + g.range.first, start + g.range.last + 1)
                }
                if (Regex("""^\s*-(\s|$)""").containsMatchIn(body)) {
                    val i = body.indexOf('-')
                    addStyle(SpanStyle(color = dash, fontWeight = FontWeight.Bold), start + i, start + i + 1)
                }
                Regex(""""[^"]*"|'[^']*'""").findAll(body).forEach { s ->
                    addStyle(SpanStyle(color = str), start + s.range.first, start + s.range.last + 1)
                }
                if (hash >= 0) addStyle(SpanStyle(color = comment), start + hash, start + line.length)
                start += line.length + 1
            }
        }
        return TransformedText(out, OffsetMapping.Identity)
    }
}

/**
 * A plain-text code editor: line numbers, no wrapping (scroll sideways), YAML colouring, and lines
 * with problems marked. [marks] are 1-based line numbers: true for errors, false for warnings.
 */
@Composable
fun CodeEditor(
    value: TextFieldValue,
    onChange: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
    yaml: Boolean = true,
    marks: Map<Int, Boolean> = emptyMap(),
) {
    val lines = value.text.count { it == '\n' } + 1
    val numbers = buildAnnotatedString {
        for (i in 1..lines) {
            val m = marks[i]
            if (m != null) withStyle(SpanStyle(color = if (m) Palette.Red else Palette.Amber, fontWeight = FontWeight.Bold)) { append("$i") }
            else append("$i")
            if (i < lines) append('\n')
        }
    }
    val transform = if (yaml) YamlColours(Palette.Accent, Palette.Faint, Palette.Green, Palette.Amber) else VisualTransformation.None
    Box(modifier.fillMaxWidth().glass(RoundedCornerShape(16.dp)).verticalScroll(rememberScrollState())) {
        Row(Modifier.padding(vertical = 10.dp)) {
            Text(
                numbers, style = Mono.copy(textAlign = TextAlign.End), color = Palette.Faint,
                modifier = Modifier.padding(start = 8.dp, end = 8.dp).widthIn(min = 22.dp)
            )
            Box(Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
                BasicTextField(
                    value = value,
                    onValueChange = onChange,
                    textStyle = Mono.copy(color = Palette.Text),
                    cursorBrush = SolidColor(Palette.Accent),
                    visualTransformation = transform,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii),
                    modifier = Modifier.padding(end = 16.dp).widthIn(min = 600.dp),
                )
            }
        }
    }
}

/** Keys that are awkward on a phone keyboard: indent, outdent, list dash, colon, quotes. */
@Composable
fun CodeKeys(value: TextFieldValue, onChange: (TextFieldValue) -> Unit, modifier: Modifier = Modifier) {
    fun insert(s: String) {
        val t = value.text
        val a = value.selection.min; val b = value.selection.max
        onChange(TextFieldValue(t.substring(0, a) + s + t.substring(b), TextRange(a + s.length)))
    }
    fun lineStart(): Int = value.text.lastIndexOf('\n', (value.selection.min - 1).coerceAtLeast(0)).let { if (value.selection.min == 0) 0 else it + 1 }
    fun indent(by: Int) {
        val t = value.text
        val ls = lineStart()
        if (by > 0) onChange(TextFieldValue(t.substring(0, ls) + "  " + t.substring(ls), TextRange(value.selection.start + 2, value.selection.end + 2)))
        else {
            val n = t.substring(ls).takeWhile { it == ' ' }.length.coerceAtMost(2)
            if (n > 0) onChange(TextFieldValue(t.substring(0, ls) + t.substring(ls + n), TextRange((value.selection.start - n).coerceAtLeast(ls), (value.selection.end - n).coerceAtLeast(ls))))
        }
    }
    Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        listOf("⇥" to { indent(1) }, "⇤" to { indent(-1) }, "- " to { insert("- ") }, ":" to { insert(": ") }, "\"" to { insert("\"\"") }, "#" to { insert("# ") }, "/" to { insert("/") }, "\${}" to { insert("\${}") })
            .forEach { (label, act) ->
                Text(
                    label, color = Palette.Text, style = Mono.copy(fontWeight = FontWeight.Bold),
                    modifier = Modifier.glass(RoundedCornerShape(10.dp)).press { act() }.padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
    }
}

/** Long output from the server (logs, docker compose), in a scrolling monospace box. */
@Composable
fun OutputBox(text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().background(Color(0x22000000), RoundedCornerShape(12.dp)).verticalScroll(rememberScrollState())) {
        Text(
            text, style = Mono.copy(fontSize = 12.sp, lineHeight = 16.sp), color = Palette.Text,
            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(10.dp)
        )
    }
}

@Composable
fun MonoText(text: String, modifier: Modifier = Modifier, colour: Color = Palette.Dim) {
    Column(modifier) { Text(text, style = Mono.copy(fontSize = 12.sp), color = colour) }
}
