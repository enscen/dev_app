package com.utcbase64.buddhistcalendar

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.os.Bundle
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.text.SpannableString
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.util.TypedValue
import android.widget.RemoteViews
import java.net.HttpURLConnection
import java.net.URL

open class BuddhistCalendarWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        scheduleRefresh(context)
        updateAll(context, manager, ids)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        scheduleRefresh(context)
        updateAll(context, manager, intArrayOf(appWidgetId))
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (
            intent.action == ACTION_REFRESH ||
            intent.action == Intent.ACTION_BOOT_COMPLETED ||
            intent.action == Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            scheduleRefresh(context)
            val manager = AppWidgetManager.getInstance(context)
            widgetProviders.forEach { provider ->
                val ids = manager.getAppWidgetIds(ComponentName(context, provider))
                updateAll(context, manager, ids)
            }
        }
    }

    private fun updateAll(context: Context, manager: AppWidgetManager, ids: IntArray) {
        Thread {
            val snapshot = CalendarData.snapshot(context)
            val weather = WeatherProvider.current(context)
            ids.forEach { id ->
                val views = RemoteViews(context.packageName, R.layout.widget_buddhist_calendar)
                val options = manager.getAppWidgetOptions(id)
                val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 300)
                val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 120)
                applyResponsiveSizing(views, width, height)
                views.setTextViewText(R.id.widgetWeather, "Thời tiết: ${weather.description}")
                views.setTextViewText(R.id.widgetTemp, "Nhiệt độ: ${weather.temperature}")
                views.setTextViewText(R.id.widgetHumidity, "Độ ẩm: ${weather.humidity}")
                views.setTextViewText(R.id.widgetDate, snapshot.dateLine)
                views.setTextViewText(R.id.widgetEvent, snapshot.eventLine)
                views.setTextViewText(R.id.widgetQuote, snapshot.quote)
                views.setTextViewText(R.id.widgetMonthYear, snapshot.monthYear.replace(" - ", "\n"))
                calendarCellIds.forEachIndexed { index, viewId ->
                    val text = snapshot.calendarCells.getOrElse(index) { "" }
                    views.setTextViewText(viewId, calendarCellText(text, index < 7))
                    if (index == snapshot.todayCellIndex) {
                        views.setInt(viewId, "setBackgroundResource", R.drawable.widget_today_background)
                    } else {
                        views.setInt(viewId, "setBackgroundColor", 0x00000000)
                    }
                }
                views.setOnClickPendingIntent(R.id.widgetRoot, activityIntent(context))
                views.setOnClickPendingIntent(R.id.widgetQuote, refreshIntent(context))
                manager.updateAppWidget(id, views)
            }
            CalendarNotification.show(context, snapshot)
        }.start()
    }

    private fun refreshIntent(context: Context): PendingIntent {
        val intent = Intent(context, BuddhistCalendarWidget::class.java).setAction(ACTION_REFRESH)
        return PendingIntent.getBroadcast(context, 1, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun activityIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
        return PendingIntent.getActivity(context, 2, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun calendarCellText(text: String, header: Boolean): CharSequence {
        if (header || !text.contains('\n')) return text
        val split = text.indexOf('\n')
        val styled = SpannableString(text)
        styled.setSpan(RelativeSizeSpan(1.28f), 0, split, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        styled.setSpan(StyleSpan(Typeface.BOLD), 0, split, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (split + 1 < text.length) {
            styled.setSpan(RelativeSizeSpan(0.78f), split + 1, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return styled
    }

    private fun applyResponsiveSizing(views: RemoteViews, widthDp: Int, heightDp: Int) {
        val compact = widthDp < 300
        val medium = widthDp in 300..399
        val wide = widthDp >= 400
        val extraWide = widthDp >= 520
        val heightScale = when {
            heightDp >= 240 -> 1.35f
            heightDp >= 180 -> 1.18f
            heightDp >= 140 -> 1.08f
            else -> 1f
        }
        val clockSizeBase = when {
            compact -> 12f
            medium -> 22f
            extraWide -> 42f
            wide -> 34f
            else -> 28f
        }
        val infoSizeBase = when {
            compact -> 6f
            medium -> 8f
            extraWide -> 13f
            wide -> 11f
            else -> 9f
        }
        val bodySizeBase = when {
            compact -> 7f
            medium -> 11f
            extraWide -> 18f
            wide -> 15f
            else -> 12f
        }
        val clockSize = (clockSizeBase * heightScale).coerceAtMost(if (extraWide) 58f else 48f)
        val infoSize = (infoSizeBase * heightScale).coerceAtMost(if (extraWide) 18f else 15f)
        val bodySize = (bodySizeBase * heightScale).coerceAtMost(if (extraWide) 22f else 18f)
        views.setTextViewTextSize(R.id.widgetClock, TypedValue.COMPLEX_UNIT_SP, clockSize)
        views.setTextViewTextSize(R.id.widgetWeather, TypedValue.COMPLEX_UNIT_SP, infoSize)
        views.setTextViewTextSize(R.id.widgetTemp, TypedValue.COMPLEX_UNIT_SP, infoSize)
        views.setTextViewTextSize(R.id.widgetHumidity, TypedValue.COMPLEX_UNIT_SP, infoSize)
        views.setTextViewTextSize(R.id.widgetDate, TypedValue.COMPLEX_UNIT_SP, bodySize)
        views.setTextViewTextSize(R.id.widgetEvent, TypedValue.COMPLEX_UNIT_SP, bodySize)
        views.setTextViewTextSize(R.id.widgetQuote, TypedValue.COMPLEX_UNIT_SP, bodySize)
        val monthSizeBase = if (compact) 18f else if (extraWide) 46f else if (wide) 38f else 30f
        views.setTextViewTextSize(R.id.widgetMonthYear, TypedValue.COMPLEX_UNIT_SP, (monthSizeBase * heightScale).coerceAtMost(62f))
        views.setInt(R.id.widgetWeather, "setMaxLines", 1)
        views.setInt(R.id.widgetTemp, "setMaxLines", 1)
        views.setInt(R.id.widgetHumidity, "setMaxLines", 1)
        views.setInt(R.id.widgetDate, "setMaxLines", if (compact) 5 else 4)
        views.setInt(R.id.widgetEvent, "setMaxLines", if (compact) 8 else 6)
        views.setInt(R.id.widgetQuote, "setMaxLines", if (compact) 10 else 8)
    }

    companion object {
        const val ACTION_REFRESH = "com.utcbase64.buddhistcalendar.action.REFRESH_WIDGET"
        private const val REFRESH_INTERVAL_MS = 15 * 60 * 1000L
        private val widgetProviders = arrayOf(
            BuddhistCalendarWidget::class.java,
            BuddhistCalendarTallWidget::class.java
        )

        fun scheduleRefresh(context: Context) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val intent = Intent(context, BuddhistCalendarWidget::class.java).setAction(ACTION_REFRESH)
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                1,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            alarmManager.setInexactRepeating(
                AlarmManager.RTC,
                System.currentTimeMillis() + REFRESH_INTERVAL_MS,
                REFRESH_INTERVAL_MS,
                pendingIntent
            )
        }

        val calendarCellIds = intArrayOf(
            R.id.cal0, R.id.cal1, R.id.cal2, R.id.cal3, R.id.cal4, R.id.cal5, R.id.cal6,
            R.id.cal7, R.id.cal8, R.id.cal9, R.id.cal10, R.id.cal11, R.id.cal12, R.id.cal13,
            R.id.cal14, R.id.cal15, R.id.cal16, R.id.cal17, R.id.cal18, R.id.cal19, R.id.cal20,
            R.id.cal21, R.id.cal22, R.id.cal23, R.id.cal24, R.id.cal25, R.id.cal26, R.id.cal27,
            R.id.cal28, R.id.cal29, R.id.cal30, R.id.cal31, R.id.cal32, R.id.cal33, R.id.cal34,
            R.id.cal35, R.id.cal36, R.id.cal37, R.id.cal38, R.id.cal39, R.id.cal40, R.id.cal41,
            R.id.cal42, R.id.cal43, R.id.cal44, R.id.cal45, R.id.cal46, R.id.cal47, R.id.cal48
        )
    }
}

private data class WeatherInfo(
    val description: String,
    val temperature: String,
    val humidity: String
)

private object WeatherProvider {
    private const val CACHE_MAX_AGE_MS = 30 * 60 * 1000L
    private const val URL_OPEN_METEO =
        "https://api.open-meteo.com/v1/forecast?latitude=10.8231&longitude=106.6297&current=temperature_2m,relative_humidity_2m,weather_code&timezone=Asia%2FBangkok"

    fun current(context: Context): WeatherInfo {
        val prefs = context.getSharedPreferences("weather", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val cachedAt = prefs.getLong("cachedAt", 0L)
        if (now - cachedAt < CACHE_MAX_AGE_MS) {
            return WeatherInfo(
                prefs.getString("description", "--") ?: "--",
                prefs.getString("temperature", "--") ?: "--",
                prefs.getString("humidity", "--") ?: "--"
            )
        }

        val fetched = fetch()
        if (fetched != null) {
            prefs.edit()
                .putLong("cachedAt", now)
                .putString("description", fetched.description)
                .putString("temperature", fetched.temperature)
                .putString("humidity", fetched.humidity)
                .apply()
            return fetched
        }

        return WeatherInfo(
            prefs.getString("description", "--") ?: "--",
            prefs.getString("temperature", "--") ?: "--",
            prefs.getString("humidity", "--") ?: "--"
        )
    }

    private fun fetch(): WeatherInfo? {
        return try {
            val connection = URL(URL_OPEN_METEO).openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = true
            connection.connectTimeout = 5000
            connection.readTimeout = 7000
            connection.setRequestProperty("User-Agent", "BuddhistCalendarAndroid/1.0")
            if (connection.responseCode !in 200..299) return null
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val temp = """"temperature_2m"\s*:\s*(-?\d+(?:\.\d+)?)""".toRegex()
                .find(body)?.groupValues?.get(1)?.toDoubleOrNull()
            val humidity = """"relative_humidity_2m"\s*:\s*(\d+)""".toRegex()
                .find(body)?.groupValues?.get(1)
            val code = """"weather_code"\s*:\s*(\d+)""".toRegex()
                .find(body)?.groupValues?.get(1)?.toIntOrNull()
            if (temp == null || humidity == null) return null
            WeatherInfo(weatherDescription(code), "${temp.toInt()}°C", "$humidity%")
        } catch (_: Exception) {
            null
        }
    }

    private fun weatherDescription(code: Int?): String = when (code) {
        0 -> "Nắng"
        1, 2 -> "Ít mây"
        3 -> "Nhiều mây"
        45, 48 -> "Sương mù"
        51, 53, 55, 56, 57 -> "Mưa phùn"
        61, 63, 65, 66, 67, 80, 81, 82 -> "Mưa"
        71, 73, 75, 77, 85, 86 -> "Tuyết"
        95, 96, 99 -> "Dông"
        else -> "--"
    }
}
