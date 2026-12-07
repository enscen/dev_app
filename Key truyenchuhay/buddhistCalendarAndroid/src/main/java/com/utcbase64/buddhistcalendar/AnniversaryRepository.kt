package com.utcbase64.buddhistcalendar

import android.content.Context
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.time.LocalDate

object AnniversaryRepository {
    private const val PREFS = "anniversaries"
    private const val KEY = "items"

    data class Anniversary(val month: Int, val day: Int, val name: String)

    fun all(context: Context): List<Anniversary> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "") ?: ""
        return raw.lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .mapNotNull { line ->
                val parts = line.split("|", limit = 3)
                if (parts.size != 3) return@mapNotNull null
                val month = parts[0].toIntOrNull() ?: return@mapNotNull null
                val day = parts[1].toIntOrNull() ?: return@mapNotNull null
                val name = decode(parts[2]).takeIf { it.isNotBlank() } ?: return@mapNotNull null
                Anniversary(month, day, name)
            }
            .distinct()
            .toList()
    }

    fun add(context: Context, month: Int, day: Int, name: String) {
        val items = (all(context) + Anniversary(month, day, name.trim()))
            .filter { it.month in 1..12 && it.day in 1..30 && it.name.isNotBlank() }
            .distinct()
        val raw = items.joinToString("\n") { "${it.month}|${it.day}|${encode(it.name)}" }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, raw)
            .apply()
    }

    fun namesForDate(context: Context, date: LocalDate): List<String> {
        val lunar = CalendarData.lunarDateFor(date)
        if (lunar.leap) return emptyList()
        return all(context)
            .filter { it.month == lunar.month && it.day == lunar.day }
            .map { it.name }
            .distinct()
    }

    fun nextLine(context: Context, fromDate: LocalDate = LocalDate.now()): String {
        val anniversaries = all(context)
        if (anniversaries.isEmpty()) return ""
        for (offset in 0..370) {
            val date = fromDate.plusDays(offset.toLong())
            val lunar = CalendarData.lunarDateFor(date)
            if (lunar.leap) continue
            val names = anniversaries
                .filter { it.month == lunar.month && it.day == lunar.day }
                .map { it.name }
                .distinct()
            if (names.isNotEmpty()) {
                val nameText = names.joinToString(", ")
                return if (offset == 0) {
                    "Hôm nay là ngày giỗ $nameText (%02d/%02d âm lịch)".format(lunar.day, lunar.month)
                } else {
                    "Sắp tới ngày giỗ $nameText ngày %02d/%02d âm lịch (còn lại $offset ngày)"
                        .format(lunar.day, lunar.month)
                }
            }
        }
        return ""
    }

    private fun encode(value: String): String =
        Base64.encodeToString(value.toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP)

    private fun decode(value: String): String = try {
        String(Base64.decode(value, Base64.NO_WRAP), StandardCharsets.UTF_8)
    } catch (_: Exception) {
        ""
    }
}
