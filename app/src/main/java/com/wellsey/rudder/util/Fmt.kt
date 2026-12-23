package com.wellsey.rudder.util

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object Fmt {
    private val zone: ZoneId get() = ZoneId.systemDefault()

    fun bytes(b: Long): String {
        if (b <= 0) return "0 B"
        val units = listOf("B", "KB", "MB", "GB", "TB")
        var v = b.toDouble()
        var i = 0
        while (v >= 1024 && i < units.size - 1) {
            v /= 1024
            i++
        }
        return if (i >= 3) String.format(Locale.UK, "%.1f %s", v, units[i]) else String.format(Locale.UK, "%.0f %s", v, units[i])
    }

    fun speed(bps: Long): String = if (bps < 1024) "0 KB/s" else bytes(bps) + "/s"

    fun eta(sec: Long): String = when {
        sec <= 0 || sec >= 8_640_000 -> "∞"
        sec < 60 -> "${sec}s"
        sec < 3600 -> "${sec / 60}m"
        sec < 86_400 -> "${sec / 3600}h ${(sec % 3600) / 60}m"
        else -> "${sec / 86_400}d ${(sec % 86_400) / 3600}h"
    }

    fun ago(i: Instant?): String {
        if (i == null) return ""
        val mins = (System.currentTimeMillis() - i.toEpochMilli()) / 60_000
        return when {
            mins < 1 -> "just now"
            mins < 60 -> "${mins}m ago"
            mins < 1440 -> "${mins / 60}h ago"
            mins < 2880 -> "yesterday"
            else -> "${mins / 1440} days ago"
        }
    }

    fun day(d: LocalDate): String {
        val today = LocalDate.now(zone)
        return when (d) {
            today -> "Today"
            today.plusDays(1) -> "Tomorrow"
            today.minusDays(1) -> "Yesterday"
            else -> d.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.UK))
        }
    }

    fun localDate(i: Instant): LocalDate = i.atZone(zone).toLocalDate()

    fun time(i: Instant): String = i.atZone(zone).format(DateTimeFormatter.ofPattern("HH:mm", Locale.UK))

    /** "00:12:34" → "12m left", "1.02:00:00" → "1d 2h left" */
    fun timeLeft(s: String): String {
        if (s.isBlank()) return ""
        return try {
            val (dayPart, rest) = if ('.' in s.substringBefore(':')) s.substringBefore('.').toInt() to s.substringAfter('.') else 0 to s
            val p = rest.split(':').map { it.toInt() }
            val h = p.getOrElse(0) { 0 }
            val m = p.getOrElse(1) { 0 }
            when {
                dayPart > 0 -> "${dayPart}d ${h}h left"
                h > 0 -> "${h}h ${m}m left"
                m > 0 -> "${m}m left"
                else -> "Almost done"
            }
        } catch (e: Exception) {
            ""
        }
    }

    /** A festive line for the home screen while the Christmas look is on. */
    fun xmasGreeting(): String {
        val d = java.time.LocalDate.now()
        return when {
            d.monthValue == 12 && d.dayOfMonth < 24 -> "Ho ho ho! ${25 - d.dayOfMonth} sleeps till Christmas."
            d.monthValue == 12 && d.dayOfMonth == 24 -> "It's Christmas Eve! One more sleep."
            d.monthValue == 12 && d.dayOfMonth == 25 -> "Merry Christmas, shipmate!"
            d.monthValue == 12 -> "Still full of turkey? Grab a film."
            else -> "Happy New Year from the crew!"
        }
    }

    fun greeting(): String = when (LocalTime.now().hour) {
        in 5..11 -> "Morning! Here's your ship."
        in 12..17 -> "Afternoon! All hands on deck."
        in 18..23 -> "Evening! What are we watching?"
        else -> "Burning the midnight oil?"
    }
}
