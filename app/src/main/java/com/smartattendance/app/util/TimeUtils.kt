package com.smartattendance.app.util

import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val timeFmt = DateTimeFormatter.ofPattern("hh:mm a", Locale.ENGLISH)
private val dateFmt = DateTimeFormatter.ofPattern("EEE, dd MMM yyyy", Locale.ENGLISH)
private val monthFmt = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)
private val shortDateFmt = DateTimeFormatter.ofPattern("dd MMM", Locale.ENGLISH)

/** "07:35 AM" */
fun formatTime(millis: Long): String =
    java.time.Instant.ofEpochMilli(millis)
        .atZone(java.time.ZoneId.systemDefault())
        .toLocalTime().format(timeFmt)

/** "Fri, 04 Dec 2026" */
fun formatDate(millis: Long): String =
    java.time.Instant.ofEpochMilli(millis)
        .atZone(java.time.ZoneId.systemDefault())
        .toLocalDate().format(dateFmt)

/** "December 2026" */
fun formatMonth(year: Int, month: Int): String =
    LocalDate.of(year, month, 1).format(monthFmt)

/** "04 Dec" */
fun formatShortDate(date: LocalDate): String = date.format(shortDateFmt)

/** "yyyy-MM-dd" for a LocalDate. */
fun dateKey(date: LocalDate): String = date.toString()

/** "yyyy-MM" for a year/month. */
fun monthKey(year: Int, month: Int): String = "%04d-%02d".format(year, month)

/** "08:00" from minutes-from-midnight. */
fun formatMinutes(minutes: Int): String {
    val t = LocalTime.of((minutes / 60) % 24, minutes % 60)
    return t.format(timeFmt)
}

/** "6h 25m" from minutes. */
fun formatDuration(minutes: Int): String {
    val h = minutes / 60
    val m = minutes % 60
    return if (h > 0) "${h}h ${m}m" else "${m}m"
}

/** "2.5" hours with one decimal. */
fun formatHours(minutes: Int): String = "%.1f".format(minutes / 60.0)
