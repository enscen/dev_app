package com.utcbase64.buddhistcalendar

import android.content.ContentValues
import android.content.Context
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import java.security.MessageDigest
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

object GoogleCalendarSync {
    private const val syncPropertyName = "com.utcbase64.buddhistcalendar.sync_key"

    data class Result(val inserted: Int, val skipped: Int, val total: Int, val hasCalendar: Boolean)

    private data class SyncItem(
        val date: LocalDate,
        val title: String,
        val description: String,
        val key: String
    )

    fun syncMonth(context: Context, month: LocalDate): Result {
        val calendarId = findWritableGoogleCalendarId(context) ?: return Result(0, 0, 0, hasCalendar = false)
        val items = itemsForMonth(context, month).distinctBy { it.key }
        var inserted = 0
        var skipped = 0
        items.forEach { item ->
            if (eventExists(context, calendarId, item)) {
                skipped += 1
            } else if (insertEvent(context, calendarId, item)) {
                inserted += 1
            }
        }
        return Result(inserted, skipped, items.size, hasCalendar = true)
    }

    private fun findWritableGoogleCalendarId(context: Context): Long? {
        val projection = arrayOf(Calendars._ID)
        val selection = "${Calendars.ACCOUNT_TYPE}=? AND ${Calendars.CALENDAR_ACCESS_LEVEL}>=? AND ${Calendars.SYNC_EVENTS}=1"
        val args = arrayOf("com.google", Calendars.CAL_ACCESS_CONTRIBUTOR.toString())
        context.contentResolver.query(
            Calendars.CONTENT_URI,
            projection,
            selection,
            args,
            "${Calendars.IS_PRIMARY} DESC"
        )?.use { cursor ->
            if (cursor.moveToFirst()) return cursor.getLong(0)
        }
        return null
    }

    private fun itemsForMonth(context: Context, month: LocalDate): List<SyncItem> {
        val first = month.withDayOfMonth(1)
        val items = mutableListOf<SyncItem>()
        for (offset in 0 until first.lengthOfMonth()) {
            val date = first.plusDays(offset.toLong())
            val lunar = CalendarData.lunarDateFor(date)
            val dateLine = CalendarData.dateLineFor(date).replace('\n', ' ')
            CalendarData.eventsFor(date).forEach { name ->
                val key = syncKey("holiday", date, lunar.month, lunar.day, name)
                items.add(
                    SyncItem(
                        date = date,
                        title = "Lễ/vía: $name",
                        description = description(dateLine, key),
                        key = key
                    )
                )
            }
            AnniversaryRepository.namesForDate(context, date).forEach { name ->
                val key = syncKey("anniversary", date, lunar.month, lunar.day, name)
                items.add(
                    SyncItem(
                        date = date,
                        title = "Ngày giỗ: $name",
                        description = description(dateLine, key),
                        key = key
                    )
                )
            }
        }
        return items
    }

    private fun eventExists(context: Context, calendarId: Long, item: SyncItem): Boolean {
        if (eventExistsBySyncUri(context, calendarId, item.key)) return true
        return eventExistsByDateAndTitle(context, calendarId, item)
    }

    private fun eventExistsBySyncUri(context: Context, calendarId: Long, key: String): Boolean {
        val projection = arrayOf(Events._ID)
        val selection = "${Events.CALENDAR_ID}=? AND ${Events.CUSTOM_APP_PACKAGE}=? AND ${Events.CUSTOM_APP_URI}=? AND ${Events.DELETED}=0"
        val args = arrayOf(
            calendarId.toString(),
            context.packageName,
            syncUri(key)
        )
        return context.contentResolver.query(Events.CONTENT_URI, projection, selection, args, null)
            ?.use { it.moveToFirst() } == true
    }

    private fun eventExistsByDateAndTitle(context: Context, calendarId: Long, item: SyncItem): Boolean {
        val projection = arrayOf(Events._ID)
        val selection = "${Events.CALENDAR_ID}=? AND ${Events.DTSTART}=? AND ${Events.DTEND}=? AND ${Events.TITLE}=? AND ${Events.DELETED}=0"
        val args = arrayOf(
            calendarId.toString(),
            utcStartMillis(item.date).toString(),
            utcStartMillis(item.date.plusDays(1)).toString(),
            item.title
        )
        return context.contentResolver.query(Events.CONTENT_URI, projection, selection, args, null)
            ?.use { it.moveToFirst() } == true
    }

    private fun insertEvent(context: Context, calendarId: Long, item: SyncItem): Boolean {
        return context.contentResolver.insert(
            Events.CONTENT_URI,
            ContentValues().apply {
                put(Events.CALENDAR_ID, calendarId)
                put(Events.TITLE, item.title)
                put(Events.DESCRIPTION, item.description)
                put(Events.DTSTART, utcStartMillis(item.date))
                put(Events.DTEND, utcStartMillis(item.date.plusDays(1)))
                put(Events.ALL_DAY, 1)
                put(Events.EVENT_TIMEZONE, "UTC")
                put(Events.EVENT_END_TIMEZONE, "UTC")
                put(Events.AVAILABILITY, Events.AVAILABILITY_FREE)
                put(Events.CUSTOM_APP_PACKAGE, context.packageName)
                put(Events.CUSTOM_APP_URI, syncUri(item.key))
            }
        ) != null
    }

    private fun description(dateLine: String, key: String): String =
        "$dateLine\n\nNguồn: Enscen Buddhist Calendar\n$syncPropertyName=$key"

    private fun utcStartMillis(date: LocalDate): Long =
        date.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()

    private fun syncKey(type: String, date: LocalDate, lunarMonth: Int, lunarDay: Int, name: String): String =
        "ebc:v1:$type:$date:$lunarMonth-$lunarDay:${sha1(name.trim().lowercase(Locale.ROOT))}"

    private fun syncUri(key: String): String = "ebc://sync/$key"

    private fun sha1(value: String): String =
        MessageDigest.getInstance("SHA-1")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
}
