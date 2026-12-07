package com.utcbase64.buddhistcalendar

import android.content.Context
import java.net.HttpURLConnection
import java.net.URL
import java.text.Normalizer
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.floor

object CalendarData {
    private val vietnamZone: ZoneId = ZoneId.of("Asia/Ho_Chi_Minh")
    private const val quoteUrl =
        "https://docs.google.com/spreadsheets/d/1nGZbmq9OwKCclWVCbP1IwdKE9GTZVyM-4pupH1U3o8E/export?format=csv&gid=0"

    data class LunarDate(val day: Int, val month: Int, val year: Int, val leap: Boolean)

    data class Event(val type: String, val calendar: String, val month: Int, val day: Int, val name: String) {
        fun matches(solar: LocalDate, lunar: LunarDate): Boolean =
            if (calendar == "solar") solar.monthValue == month && solar.dayOfMonth == day
            else lunar.month == month && lunar.day == day && !lunar.leap
    }

    data class Snapshot(
        val time: String,
        val dateLine: String,
        val eventLine: String,
        val quote: String,
        val monthYear: String,
        val calendarCells: List<String>,
        val todayCellIndex: Int
    )

    data class MonthCell(
        val text: String,
        val date: LocalDate?,
        val header: Boolean,
        val inCurrentMonth: Boolean,
        val today: Boolean,
        val hasEvent: Boolean
    )

    fun snapshot(context: Context): Snapshot {
        val now = ZonedDateTime.now(vietnamZone)
        val today = now.toLocalDate()
        val lunar = solarToLunar(today)
        val todayEvents = events().filter { it.matches(today, lunar) }.map { it.name }.distinct()
        val eventLine = if (todayEvents.isNotEmpty()) {
            todayEvents.joinToString(", ")
        } else {
            nextBuddhistEvent(today)
        }
        return Snapshot(
            "%02d:%02d".format(now.hour, now.minute),
            dateLineFor(today),
            eventLine,
            quote(context, now),
            "%02d - %04d".format(today.monthValue, today.year),
            monthCells(today),
            todayCellIndex(today)
        )
    }

    private fun nextBuddhistEvent(fromDate: LocalDate): String {
        val buddhistEvents = events().filter { it.type == "buddhist" }
        for (offset in 1..370) {
            val date = fromDate.plusDays(offset.toLong())
            val lunar = solarToLunar(date)
            val names = buddhistEvents.filter { it.matches(date, lunar) }.map { it.name }.distinct()
            if (names.isNotEmpty()) {
                return "Sắp tới: ${names.joinToString(", ")} ngày %02d/%02d (còn lại $offset ngày)"
                    .format(lunar.day, lunar.month)
            }
        }
        return ""
    }

    private fun quote(context: Context, now: ZonedDateTime): String {
        val prefs = context.getSharedPreferences("quotes", Context.MODE_PRIVATE)
        val csv = fetchCsv()
            ?.also { prefs.edit().putString("cache", it).apply() }
            ?: prefs.getString("cache", null)
            ?: ""
        val quotes = parseCsv(csv).drop(1).mapNotNull { row ->
            if (row.size >= 2) row.last().trim().takeIf { it.isNotBlank() } else null
        }
        if (quotes.isEmpty()) return "Không có quote."
        val slot = now.toEpochSecond() / (15 * 60)
        return quotes[Math.floorMod(slot.toInt(), quotes.size)]
    }

    private fun fetchCsv(): String? = try {
        val connection = URL(quoteUrl).openConnection() as HttpURLConnection
        connection.instanceFollowRedirects = true
        connection.connectTimeout = 8000
        connection.readTimeout = 12000
        connection.setRequestProperty("User-Agent", "BuddhistCalendarAndroid/1.0")
        if (connection.responseCode in 200..299) {
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } else {
            null
        }
    } catch (_: Exception) {
        null
    }

    private fun parseCsv(text: String): List<List<String>> {
        val rows = mutableListOf<MutableList<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        for (i in text.indices) {
            val c = text[i]
            when {
                quoted && c == '"' && i + 1 < text.length && text[i + 1] == '"' -> cell.append('"')
                quoted && c == '"' -> quoted = false
                quoted -> cell.append(c)
                c == '"' -> quoted = true
                c == ',' -> {
                    row.add(cell.toString())
                    cell.clear()
                }
                c == '\n' -> {
                    row.add(cell.toString())
                    cell.clear()
                    rows.add(row)
                    row = mutableListOf()
                }
                c != '\r' -> cell.append(c)
            }
        }
        row.add(cell.toString())
        if (row.any { it.isNotBlank() }) rows.add(row)
        return rows
    }

    private fun events(): List<Event> = rawEvents.lineSequence()
        .drop(1)
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .mapNotNull { line ->
            val parts = line.split(",", limit = 5)
            if (parts.size < 5) null else Event(
                parts[0].lowercase(),
                parts[1].lowercase(),
                parts[2].toIntOrNull() ?: -1,
                parts[3].toIntOrNull() ?: -1,
                parts[4]
            )
        }
        .groupBy { "${it.type}|${it.calendar}|${it.month}|${it.day}" }
        .map { (_, group) -> group.maxWith(compareBy<Event> { hasPhatThay(it.name) }.thenBy { it.name.length }) }

    private fun hasPhatThay(value: String): Boolean {
        val normalized = Normalizer.normalize(value, Normalizer.Form.NFD)
            .replace("\\p{M}+".toRegex(), "")
            .lowercase()
        return normalized.contains("phat thay")
    }

    private fun weekday(date: LocalDate): String = when (date.dayOfWeek.value) {
        1 -> "Thứ 2"
        2 -> "Thứ 3"
        3 -> "Thứ 4"
        4 -> "Thứ 5"
        5 -> "Thứ 6"
        6 -> "Thứ 7"
        else -> "Chủ nhật"
    }

    private fun canChiYear(year: Int): String {
        val stems = listOf("Canh", "Tân", "Nhâm", "Quý", "Giáp", "Ất", "Bính", "Đinh", "Mậu", "Kỷ")
        val branches = listOf("Thân", "Dậu", "Tuất", "Hợi", "Tý", "Sửu", "Dần", "Mão", "Thìn", "Tỵ", "Ngọ", "Mùi")
        return "${stems[Math.floorMod(year, 10)]} ${branches[Math.floorMod(year, 12)]}"
    }

    fun dateLineFor(date: LocalDate): String {
        val lunar = solarToLunar(date)
        return "${weekday(date)}, %02d/%02d/%04d\nÂm lịch %02d/%02d %s%s".format(
            date.dayOfMonth,
            date.monthValue,
            date.year,
            lunar.day,
            lunar.month,
            canChiYear(lunar.year),
            if (lunar.leap) " nhuận" else ""
        )
    }

    fun lunarDateFor(date: LocalDate): LunarDate = solarToLunar(date)

    fun eventsFor(date: LocalDate): List<String> {
        val lunar = solarToLunar(date)
        return events().filter { it.matches(date, lunar) }.map { it.name }.distinct()
    }

    fun monthTitle(month: LocalDate): String = "Tháng %02d/%04d".format(month.monthValue, month.year)

    fun monthCellsFor(month: LocalDate): List<MonthCell> {
        val first = month.withDayOfMonth(1)
        val leading = first.dayOfWeek.value % 7
        val previous = first.minusMonths(1)
        val daysInPrevious = previous.lengthOfMonth()
        val today = LocalDate.now(vietnamZone)
        val eventList = events()
        val cells = mutableListOf<MonthCell>()
        listOf("CN", "T2", "T3", "T4", "T5", "T6", "T7").forEach {
            cells.add(MonthCell(it, date = null, header = true, inCurrentMonth = true, today = false, hasEvent = false))
        }
        for (i in 0 until 42) {
            val dayOffset = i - leading + 1
            val date = when {
                dayOffset < 1 -> previous.withDayOfMonth(daysInPrevious + dayOffset)
                dayOffset > first.lengthOfMonth() -> first.plusMonths(1).withDayOfMonth(dayOffset - first.lengthOfMonth())
                else -> first.withDayOfMonth(dayOffset)
            }
            val lunar = solarToLunar(date)
            val lunarText = if (lunar.day == 1) "%02d/%02d".format(lunar.day, lunar.month) else lunar.day.toString()
            cells.add(
                MonthCell(
                    text = "${date.dayOfMonth}\n$lunarText",
                    date = date,
                    header = false,
                    inCurrentMonth = date.monthValue == first.monthValue,
                    today = date == today,
                    hasEvent = eventList.any { it.matches(date, lunar) }
                )
            )
        }
        return cells
    }

    private fun monthCells(today: LocalDate): List<String> = monthCellsFor(today).map { it.text }

    private fun todayCellIndex(today: LocalDate): Int {
        val leading = today.withDayOfMonth(1).dayOfWeek.value % 7
        return 7 + leading + today.dayOfMonth - 1
    }

    private fun solarToLunar(date: LocalDate): LunarDate {
        val dayNumber = jdFromDate(date.dayOfMonth, date.monthValue, date.year)
        val k = floor((dayNumber - 2415021.076998695) / 29.530588853).toInt()
        var monthStart = newMoonDay(k + 1)
        if (monthStart > dayNumber) monthStart = newMoonDay(k)
        var lunarYear: Int
        var previousMonth11: Int
        var month11 = lunarMonth11(date.year)
        if (month11 >= monthStart) {
            lunarYear = date.year
            previousMonth11 = lunarMonth11(date.year - 1)
        } else {
            lunarYear = date.year + 1
            previousMonth11 = month11
            month11 = lunarMonth11(date.year + 1)
        }
        val diff = floor((monthStart - previousMonth11) / 29.0).toInt()
        var lunarMonth = diff + 11
        var lunarLeap = false
        if (month11 - previousMonth11 > 365) {
            val leapMonthDiff = leapMonthOffset(previousMonth11)
            if (diff >= leapMonthDiff) {
                lunarMonth = diff + 10
                lunarLeap = diff == leapMonthDiff
            }
        }
        if (lunarMonth > 12) lunarMonth -= 12
        if (lunarMonth >= 11 && diff < 4) lunarYear -= 1
        return LunarDate(dayNumber - monthStart + 1, lunarMonth, lunarYear, lunarLeap)
    }

    private fun jdFromDate(day: Int, month: Int, year: Int): Int {
        val a = (14 - month) / 12
        val y = year + 4800 - a
        val m = month + 12 * a - 3
        return day + (153 * m + 2) / 5 + 365 * y + y / 4 - y / 100 + y / 400 - 32045
    }

    private fun newMoonDay(k: Int): Int {
        val t = k / 1236.85
        val t2 = t * t
        val t3 = t2 * t
        val dr = Math.PI / 180
        var jd1 = 2415020.75933 + 29.53058868 * k + 0.0001178 * t2 - 0.000000155 * t3
        jd1 += 0.00033 * kotlin.math.sin((166.56 + 132.87 * t - 0.009173 * t2) * dr)
        val m = 359.2242 + 29.10535608 * k - 0.0000333 * t2 - 0.00000347 * t3
        val mp = 306.0253 + 385.81691806 * k + 0.0107306 * t2 + 0.00001236 * t3
        val f = 21.2964 + 390.67050646 * k - 0.0016528 * t2 - 0.00000239 * t3
        var c = (0.1734 - 0.000393 * t) * kotlin.math.sin(m * dr) + 0.0021 * kotlin.math.sin(2 * dr * m)
        c -= 0.4068 * kotlin.math.sin(mp * dr) + 0.0161 * kotlin.math.sin(2 * dr * mp)
        c -= 0.0004 * kotlin.math.sin(3 * dr * mp)
        c += 0.0104 * kotlin.math.sin(2 * dr * f) - 0.0051 * kotlin.math.sin((m + mp) * dr)
        c -= 0.0074 * kotlin.math.sin((m - mp) * dr) + 0.0004 * kotlin.math.sin((2 * f + m) * dr)
        c -= 0.0004 * kotlin.math.sin((2 * f - m) * dr) - 0.0006 * kotlin.math.sin((2 * f + mp) * dr)
        c += 0.0010 * kotlin.math.sin((2 * f - mp) * dr) + 0.0005 * kotlin.math.sin((2 * mp + m) * dr)
        val deltaT = if (t < -11) 0.001 + 0.000839 * t + 0.0002261 * t2 - 0.00000845 * t3 - 0.000000081 * t * t3
        else -0.000278 + 0.000265 * t + 0.000262 * t2
        return floor(jd1 + c - deltaT + 0.5 + 7 / 24.0).toInt()
    }

    private fun sunLongitude(dayNumber: Int): Int {
        val t = (dayNumber - 2451545.5 - 7 / 24.0) / 36525
        val t2 = t * t
        val dr = Math.PI / 180
        val m = 357.52910 + 35999.05030 * t - 0.0001559 * t2 - 0.00000048 * t * t2
        val l0 = 280.46645 + 36000.76983 * t + 0.0003032 * t2
        var dl = (1.914600 - 0.004817 * t - 0.000014 * t2) * kotlin.math.sin(dr * m)
        dl += (0.019993 - 0.000101 * t) * kotlin.math.sin(2 * dr * m) + 0.000290 * kotlin.math.sin(3 * dr * m)
        var l = (l0 + dl) * dr
        l -= Math.PI * 2 * floor(l / (Math.PI * 2))
        return floor(l / Math.PI * 6).toInt()
    }

    private fun lunarMonth11(year: Int): Int {
        val offset = jdFromDate(31, 12, year) - 2415021
        val k = floor(offset / 29.530588853).toInt()
        var newMoon = newMoonDay(k)
        if (sunLongitude(newMoon) >= 9) newMoon = newMoonDay(k - 1)
        return newMoon
    }

    private fun leapMonthOffset(month11: Int): Int {
        val k = floor((month11 - 2415021.076998695) / 29.530588853 + 0.5).toInt()
        var last: Int
        var i = 1
        var arc = sunLongitude(newMoonDay(k + i))
        do {
            last = arc
            i++
            arc = sunLongitude(newMoonDay(k + i))
        } while (arc != last && i < 14)
        return i - 1
    }

    private val rawEvents = """
        type,calendar,month,day,name
        buddhist,lunar,1,1,Vía đức Phật Di Lặc
        buddhist,lunar,1,15,Lễ Thượng Nguyên
        buddhist,lunar,2,8,Phật Thích Ca xuất gia
        buddhist,lunar,2,15,Phật Thích Ca nhập Niết Bàn
        buddhist,lunar,2,19,Vía đức Phật Thầy Quán Thế Âm Bồ Tát Maha Tát đản sinh
        buddhist,lunar,2,21,Vía đức Phật Thầy Phổ Hiền Vương Bồ Tát Maha Tát
        buddhist,lunar,3,6,Vía Tôn giả Ca Diếp
        buddhist,lunar,3,16,Vía đức Phật Mẫu Chuẩn Đề Bồ Tát Maha Tát
        buddhist,lunar,4,4,Vía đức Phật Thầy Văn Thù Sư Lợi Bồ Tát Maha Tát
        buddhist,lunar,4,8,Vía Phật Thầy Thích Ca Mâu Ni đản sinh
        buddhist,lunar,4,15,Đại lễ Tam hợp Vesak
        buddhist,lunar,4,20,Vía Bồ Tát Thích Quảng Đức vị pháp thiêu thân
        buddhist,lunar,4,23,Vía Phật Thầy Phổ Hiền Vương Bồ Tát Maha Tát thành đạo
        buddhist,lunar,4,28,Vía đức Phật Thầy Dược Sư Lưu Ly Quang Vương Như Lai đản sinh
        buddhist,lunar,5,13,Vía Già Lam Thánh Chúng
        buddhist,lunar,6,3,Vía Đức Hộ Pháp
        buddhist,lunar,6,15,Đức Phật chuyển pháp luân tại vườn Lộc Uyển
        buddhist,lunar,6,19,Vía đức Phật Thầy Quán Thế Âm Bồ Tát Maha Tát thành đạo
        buddhist,lunar,7,13,Vía đức Phật Thầy Đại Thế Chí Bồ Tát Maha Tát đản sinh
        buddhist,lunar,7,15,Lễ Vu Lan Bồn
        buddhist,lunar,7,30,Vía đức Phật Thầy Địa Tạng Vương Bồ Tát Maha Tát thành đạo
        buddhist,lunar,8,6,Huệ Viễn Tuệ Sư Sơ Tổ Tịnh Độ Tông
        buddhist,lunar,8,8,Vía Tôn giả A Nan Đà
        buddhist,lunar,8,22,Vía đức Phật Thầy Nhiên Đăng đản sinh
        buddhist,lunar,9,19,Vía đức Quán Thế Âm xuất gia
        buddhist,lunar,9,29,Vía Phật Dược Sư Lưu Ly thành đạo
        buddhist,lunar,9,30,Vía Phật Dược Sư Lưu Ly thành đạo
        buddhist,lunar,10,5,Vía đức Phật - Tổ Bồ Đề Đạt Ma
        buddhist,lunar,10,8,Ngày Phóng sanh
        buddhist,lunar,10,15,Lễ Hạ Nguyên
        buddhist,lunar,11,11,Vía Phật Hoàng Trần Nhân Tông
        buddhist,lunar,11,17,Vía đức Phật Tổ A Di Đà đản sinh
        buddhist,lunar,12,8,Vía đức Phật Thầy Thích Ca Mâu Ni thành đạo
    """.trimIndent()
}
