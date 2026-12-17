package com.wellsey.rudder.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

/** What's drawn behind every page. */
enum class Backdrop { Glow, None, Grid, Scanlines, Grain }

/** How the app talks. */
enum class Voice { Plain, Pirate, Trailer, Mum, Rude }

/** How rude the Ruder theme gets. */
enum class Rudeness(val label: String, val blurb: String) {
    Cheeky("Cheeky", "Gentle teasing"),
    Rude("Rude", "Properly rude, mild swearing"),
    Savage("Savage", "Swears a lot. Not for the easily offended"),
    Cockney("Savage Cockney", "Swears a lot, in rhyming slang. Very rude"),
}

/** A whole look for the app. Standard, True Black and Ruder follow your mode and accent colour. */
enum class Skin(val label: String, val blurb: String, val silly: Boolean, val voice: Voice = Voice.Plain) {
    Standard("Standard", "Rudder as it comes", false),
    TrueBlack("True Black", "Pure black for OLED screens, so it saves battery", false),
    Nautical("Nautical", "Navy and brass. Cap'n Rudd's home turf", false),
    Paper("Paper", "Cream and ink, no glows. Calm and easy to read", false),
    Cinema("Cinema", "Red velvet, gold trim and a little film grain", false),
    Terminal("Terminal", "Green screen, square edges, monospace", true),
    Synthwave("Synthwave", "Neon grid at sunset. Everything glows", true),
    Win95("Windows 95", "Grey bevels and navy blue. Very 1995", true),
    Crayon("Crayon", "Thick wobbly outlines and crayon colours", true),
    Pirate("Pirate", "Arr! Cap'n Rudd talks like a proper pirate", true, Voice.Pirate),
    Trailer("Movie Trailer", "In a world… where every line is a trailer", true, Voice.Trailer),
    Mum("Mum Mode", "Everything said the way your mum would", true, Voice.Mum),
    Ruder("Ruder", "The normal look, but everything insults you", true, Voice.Rude),
}

private fun c(v: Long) = Color(v)

private fun mk(
    skin: Skin, light: Boolean, bg: Long, glows: List<Long>, text: Long, accent: Long, onAccent: Long,
    card: Long, edgeTop: Long, edgeBottom: Long, bar: Long, popup: Long,
    font: FontFamily? = null, square: Boolean = false, borderW: Float = 1f, backdrop: Backdrop = Backdrop.Glow,
): RudderColors {
    val t = c(text)
    return RudderColors(
        isLight = light, bg = c(bg), glows = glows.map(::c), text = t,
        dim = t.copy(alpha = 0.72f), faint = t.copy(alpha = if (light) 0.52f else 0.46f),
        accent = c(accent), onAccent = c(onAccent), wash = if (light) Color.Black else Color.White,
        card = c(card), edgeTop = c(edgeTop), edgeBottom = c(edgeBottom), bar = c(bar), popup = c(popup),
        skin = skin, font = font, square = square, borderW = borderW.dp, backdrop = backdrop,
    )
}

private val NoGlow = listOf(0L, 0L, 0L)

fun skinColors(skin: Skin, dark: Boolean, accent: Accent): RudderColors = when (skin) {
    Skin.Standard -> if (dark) darkColors(accent) else lightColors(accent)
    Skin.Ruder -> (if (dark) darkColors(accent) else lightColors(accent)).copy(skin = Skin.Ruder)
    Skin.TrueBlack -> mk(
        skin, false, 0xFF000000, NoGlow, 0xFFFFFFFF, accent.dark, 0xFF000000,
        0x10FFFFFF, 0x30FFFFFF, 0x08FFFFFF, 0xF5000000, 0xFF121212, backdrop = Backdrop.None,
    )
    Skin.Nautical -> mk(
        skin, false, 0xFF0B1A2E, listOf(0x40B08D57, 0x332563EB, 0x1AE9D8A6), 0xFFF1E6CC, 0xFFD4A856, 0xFF0B1A2E,
        0x14F1E6CC, 0x88D4A856, 0x22D4A856, 0xF20E1E33, 0xFF13253D, font = FontFamily.Serif, borderW = 1.5f,
    )
    Skin.Paper -> mk(
        skin, true, 0xFFF3EEE3, NoGlow, 0xFF1F1B16, 0xFFA0522D, 0xFFFFFFFF,
        0xFFFBF8F0, 0x33000000, 0x22000000, 0xF5F3EEE3, 0xFFFBF8F0, font = FontFamily.Serif, backdrop = Backdrop.None,
    )
    Skin.Cinema -> mk(
        skin, false, 0xFF1A0508, listOf(0x60B3122B, 0x2EF5D58A, 0x40600010), 0xFFF8EBD0, 0xFFE8B84A, 0xFF1A0508,
        0x14F8EBD0, 0x77E8B84A, 0x14E8B84A, 0xF2200A0D, 0xFF2A0D12, font = FontFamily.Serif, backdrop = Backdrop.Grain,
    )
    Skin.Terminal -> mk(
        skin, false, 0xFF020D04, listOf(0x2239FF6A, 0x1139FF6A, 0x1A39FF6A), 0xFF39FF6A, 0xFF39FF6A, 0xFF021A08,
        0x0D39FF6A, 0x9939FF6A, 0x5539FF6A, 0xF5020D04, 0xFF031A08,
        font = FontFamily.Monospace, square = true, backdrop = Backdrop.Scanlines,
    )
    Skin.Synthwave -> mk(
        skin, false, 0xFF14052B, listOf(0x70FF3EA5, 0x604F2BFF, 0x4400E5FF), 0xFFF7F0FF, 0xFFFF3EA5, 0xFF14052B,
        0x1AFFFFFF, 0xBB00E5FF, 0x44FF3EA5, 0xE61A0838, 0xFF22103F, borderW = 1.5f, backdrop = Backdrop.Grid,
    )
    Skin.Win95 -> mk(
        skin, true, 0xFFC0C0C0, NoGlow, 0xFF000000, 0xFF000080, 0xFFFFFFFF,
        0xFFD4D0C8, 0xFFFFFFFF, 0xFF404040, 0xFFC0C0C0, 0xFFD4D0C8,
        font = FontFamily.SansSerif, square = true, borderW = 2f, backdrop = Backdrop.None,
    )
    Skin.Crayon -> mk(
        skin, true, 0xFFFFF8D6, listOf(0x40FF7A59, 0x404FC3F7, 0x40FFD54F), 0xFF2B2B2B, 0xFFFF7A59, 0xFFFFFFFF,
        0xFFFFFFFF, 0xFFFF7A59, 0xFF4FC3F7, 0xF5FFF8D6, 0xFFFFFFFF, font = FontFamily.Cursive, borderW = 2.5f,
    )
    Skin.Pirate -> mk(
        skin, false, 0xFF2A1A0C, listOf(0x50C68A3E, 0x22F4E1B5, 0x40704214), 0xFFF4E1B5, 0xFFE0A43A, 0xFF2A1A0C,
        0x1AF4E1B5, 0x88E0A43A, 0x22E0A43A, 0xF2301E0E, 0xFF3B2614, font = FontFamily.Serif, borderW = 1.5f, backdrop = Backdrop.Grain,
    )
    Skin.Trailer -> mk(
        skin, false, 0xFF050505, listOf(0x30FFFFFF, 0x10FFC94A, 0x14FFFFFF), 0xFFFFFFFF, 0xFFFFC94A, 0xFF000000,
        0x0FFFFFFF, 0x40FFFFFF, 0x06FFFFFF, 0xF5050505, 0xFF141414, font = FontFamily.Serif, backdrop = Backdrop.Grain,
    )
    Skin.Mum -> mk(
        skin, true, 0xFFFDEEF2, listOf(0x50F9A8C4, 0x40FFD6A5, 0x40B5E8D5), 0xFF4A1F2C, 0xFFD6457A, 0xFFFFFFFF,
        0xCCFFFFFF, 0xFFFFFFFF, 0x224A1F2C, 0xF5FDEEF2, 0xFFFFFFFF,
    )
}

fun typographyFor(font: FontFamily?): Typography {
    val t = Typography()
    if (font == null) return t
    return Typography(
        displayLarge = t.displayLarge.copy(fontFamily = font), displayMedium = t.displayMedium.copy(fontFamily = font),
        displaySmall = t.displaySmall.copy(fontFamily = font), headlineLarge = t.headlineLarge.copy(fontFamily = font),
        headlineMedium = t.headlineMedium.copy(fontFamily = font), headlineSmall = t.headlineSmall.copy(fontFamily = font),
        titleLarge = t.titleLarge.copy(fontFamily = font), titleMedium = t.titleMedium.copy(fontFamily = font),
        titleSmall = t.titleSmall.copy(fontFamily = font), bodyLarge = t.bodyLarge.copy(fontFamily = font),
        bodyMedium = t.bodyMedium.copy(fontFamily = font), bodySmall = t.bodySmall.copy(fontFamily = font),
        labelLarge = t.labelLarge.copy(fontFamily = font), labelMedium = t.labelMedium.copy(fontFamily = font),
        labelSmall = t.labelSmall.copy(fontFamily = font),
    )
}
