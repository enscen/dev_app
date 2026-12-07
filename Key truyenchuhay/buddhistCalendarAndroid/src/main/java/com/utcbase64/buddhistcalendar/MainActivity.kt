package com.utcbase64.buddhistcalendar

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.NumberPicker
import android.widget.TextView
import android.widget.Toast
import java.time.DateTimeException
import java.time.LocalDate
import kotlin.math.abs

class MainActivity : Activity() {
    private val pickBackgroundCode = 2001
    private val notificationPermissionCode = 2605
    private val calendarPermissionCode = 2606
    private var visibleMonth: LocalDate = LocalDate.now().withDayOfMonth(1)
    private var selectedDate: LocalDate = LocalDate.now()
    private var monthTouchStartX = 0f
    private var monthTouchStartY = 0f

    private data class SolarPickers(
        val day: NumberPicker,
        val month: NumberPicker,
        val year: NumberPicker
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        requestNotificationPermission()
        BuddhistCalendarWidget.scheduleRefresh(this)
        applySavedBackground()
        refreshScreen()
        setupMonthCalendar()
        findViewById<Button>(R.id.pickBackgroundButton).setOnClickListener {
            pickBackground()
        }
        findViewById<Button>(R.id.addAnniversaryButton).setOnClickListener {
            showAddAnniversaryPickerDialog()
        }
        findViewById<Button>(R.id.noticeButton).setOnClickListener {
            showNotice()
        }
        findViewById<Button>(R.id.syncCalendarButton).setOnClickListener {
            requestCalendarPermissionThenSync()
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == pickBackgroundCode && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            getSharedPreferences("settings", MODE_PRIVATE)
                .edit()
                .putString("backgroundUri", uri.toString())
                .apply()
            applyBackground(uri)
        }
    }

    private fun refreshScreen() {
        Thread {
            val snapshot = CalendarData.snapshot(this)
            CalendarNotification.show(this, snapshot)
            runOnUiThread {
                findViewById<TextView>(R.id.mainDate).text = snapshot.dateLine
                findViewById<TextView>(R.id.mainEvent).text = snapshot.eventLine
                findViewById<TextView>(R.id.mainAnniversary).text = AnniversaryRepository.nextLine(this)
                findViewById<TextView>(R.id.mainQuote).text = snapshot.quote
            }
        }.start()
    }

    private fun setupMonthCalendar() {
        setMonthTouch(findViewById(R.id.mainMonthHeader))
        val today = LocalDate.now()
        val jumpPickers = createSolarPickers(today).also { pickers ->
            findViewById<LinearLayout>(R.id.mainDateJumpPickerHost).addView(datePickerPanel(pickers, Color.WHITE))
        }
        findViewById<Button>(R.id.mainDateJumpButton).setOnClickListener {
            jumpToDate(jumpPickers.toDate())
        }
        findViewById<Button>(R.id.mainTodayButton).setOnClickListener {
            val now = LocalDate.now()
            jumpPickers.setDate(now)
            jumpToDate(now)
        }
        renderMonthCalendar()
    }

    private fun jumpToDate(date: LocalDate?) {
        when {
            date == null -> Toast.makeText(this, "Ngay khong hop le", Toast.LENGTH_SHORT).show()
            !isDateInAllowedRange(date) -> Toast.makeText(this, "Chi xem trong pham vi +/-200 nam", Toast.LENGTH_SHORT).show()
            else -> {
                selectedDate = date
                visibleMonth = date.withDayOfMonth(1)
                renderMonthCalendar()
            }
        }
    }

    private fun renderMonthCalendar() {
        findViewById<TextView>(R.id.mainMonthTitle).text = CalendarData.monthTitle(visibleMonth)
        val grid = findViewById<GridLayout>(R.id.mainMonthGrid)
        grid.removeAllViews()
        grid.columnCount = 7
        grid.rowCount = 7
        setMonthTouch(grid)
        CalendarData.monthCellsFor(visibleMonth).forEach { cell ->
            val anniversaryNames = cell.date?.let { AnniversaryRepository.namesForDate(this, it) }.orEmpty()
            val onTap = if ((cell.hasEvent || anniversaryNames.isNotEmpty()) && cell.date != null) {
                { renderDayDetail(cell.date) }
            } else {
                null
            }
            val isSelected = cell.date == selectedDate
            val view = FrameLayout(this).apply {
                setBackgroundColor(
                    when {
                        isSelected -> Color.rgb(35, 80, 135)
                        cell.today -> Color.argb(115, 255, 214, 64)
                        else -> Color.TRANSPARENT
                    }
                )
                setMonthTouch(this, onTap)
            }
            view.addView(TextView(this).apply {
                gravity = Gravity.CENTER
                includeFontPadding = false
                maxLines = if (cell.header) 1 else 2
                textSize = if (cell.header) 12f else 11f
                setTextColor(
                    when {
                        cell.header -> Color.rgb(255, 230, 166)
                        !cell.inCurrentMonth -> Color.rgb(150, 150, 150)
                        else -> Color.WHITE
                    }
                )
                text = cell.text
            }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            if (!cell.header) {
                val marker = monthCellMarker(cell, anniversaryNames.isNotEmpty())
                if (marker.isNotEmpty()) {
                    view.addView(TextView(this).apply {
                        gravity = Gravity.CENTER
                        includeFontPadding = false
                        maxLines = 1
                        textSize = 9f
                        text = marker
                    }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
                }
            }
            grid.addView(view, GridLayout.LayoutParams().apply {
                width = 0
                height = 0
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                rowSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(1, 1, 1, 1)
            })
        }
    }

    private fun renderDayDetail(date: LocalDate) {
        val eventNames = CalendarData.eventsFor(date)
        val anniversaryNames = AnniversaryRepository.namesForDate(this, date)
        if (eventNames.isEmpty() && anniversaryNames.isEmpty()) return

        findViewById<TextView>(R.id.mainMonthTitle).text = CalendarData.dateLineFor(date).replace('\n', ' ')
        val grid = findViewById<GridLayout>(R.id.mainMonthGrid)
        grid.removeAllViews()
        grid.columnCount = 1
        grid.rowCount = 1

        val lines = mutableListOf<String>()
        if (eventNames.isNotEmpty()) {
            lines.add("Lễ/vía:")
            lines.addAll(eventNames.map { "• $it" })
        }
        if (anniversaryNames.isNotEmpty()) {
            if (lines.isNotEmpty()) lines.add("")
            lines.add("Ngày giỗ:")
            lines.addAll(anniversaryNames.map { "• $it" })
        }
        val detailText = "${CalendarData.dateLineFor(date)}\n\n${lines.joinToString("\n")}"
        val detailView = TextView(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            includeFontPadding = false
            setPadding(18, 18, 18, 18)
            textSize = 17f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.argb(130, 35, 80, 135))
            text = detailText
            setMonthTouch(this) { renderMonthCalendar() }
        }
        grid.addView(detailView, GridLayout.LayoutParams().apply {
            width = ViewGroup.LayoutParams.MATCH_PARENT
            height = ViewGroup.LayoutParams.MATCH_PARENT
            columnSpec = GridLayout.spec(0, 1f)
            rowSpec = GridLayout.spec(0, 1f)
            setMargins(1, 1, 1, 1)
        })
    }

    private fun monthCellMarker(cell: CalendarData.MonthCell, hasAnniversary: Boolean): CharSequence {
        val dots = buildString {
            if (cell.hasEvent) append("●")
            if (hasAnniversary) append("●")
        }
        if (dots.isEmpty()) return ""
        return SpannableString(dots).apply {
            var cursor = 0
            if (cell.hasEvent) {
                setSpan(ForegroundColorSpan(Color.RED), cursor, cursor + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                cursor += 1
            }
            if (hasAnniversary) {
                setSpan(ForegroundColorSpan(Color.rgb(255, 214, 64)), cursor, cursor + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
    }

    private fun showAddAnniversaryPickerDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 12, 36, 0)
        }
        val pickerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val dayPicker = NumberPicker(this).apply {
            minValue = 1
            maxValue = 30
            value = 10
            wrapSelectorWheel = true
        }
        val monthPicker = NumberPicker(this).apply {
            minValue = 1
            maxValue = 12
            value = 3
            wrapSelectorWheel = true
            descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        }
        dayPicker.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        pickerRow.addView(labelledPicker("Ngày âm", dayPicker, pickerHeightDp = 150), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        pickerRow.addView(labelledPicker("Tháng âm", monthPicker, pickerHeightDp = 150), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val solarPickers = createSolarPickers(LocalDate.now())
        val convertButton = Button(this).apply {
            text = "Đổi ngày dương sang âm"
            setOnClickListener {
                val solarDate = solarPickers.toDate()
                when {
                    solarDate == null -> Toast.makeText(this@MainActivity, "Ngày không hợp lệ", Toast.LENGTH_SHORT).show()
                    !isDateInAllowedRange(solarDate) -> Toast.makeText(this@MainActivity, "Chỉ đổi trong phạm vi +/-200 năm", Toast.LENGTH_SHORT).show()
                    else -> {
                        val lunar = CalendarData.lunarDateFor(solarDate)
                        dayPicker.value = lunar.day.coerceIn(dayPicker.minValue, dayPicker.maxValue)
                        monthPicker.value = lunar.month.coerceIn(monthPicker.minValue, monthPicker.maxValue)
                        Toast.makeText(
                            this@MainActivity,
                            "Âm lịch: %02d/%02d%s".format(lunar.day, lunar.month, if (lunar.leap) " nhuận" else ""),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        }
        val nameInput = EditText(this).apply {
            hint = "Giỗ ai"
            inputType = InputType.TYPE_CLASS_TEXT
            setSingleLine(true)
        }
        container.addView(nameInput)
        container.addView(pickerRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        container.addView(datePickerPanel(solarPickers, pickerHeightDp = 150), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        container.addView(convertButton)

        val dialog = AlertDialog.Builder(this)
            .setTitle("Ngày giỗ")
            .setView(container)
            .setNegativeButton("Hủy", null)
            .setPositiveButton("Lưu", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = nameInput.text.toString().trim()
                if (name.isBlank()) {
                    nameInput.error = "Nhập tên"
                } else {
                    AnniversaryRepository.add(this, monthPicker.value, dayPicker.value, name)
                    findViewById<TextView>(R.id.mainAnniversary).text = AnniversaryRepository.nextLine(this)
                    renderMonthCalendar()
                    dialog.dismiss()
                }
            }
        }
        dialog.show()
    }

    private fun labelledPicker(
        label: String,
        picker: NumberPicker,
        textColor: Int = Color.BLACK,
        showLabel: Boolean = true,
        pickerHeightDp: Int = 92
    ): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            if (showLabel) {
                addView(TextView(this@MainActivity).apply {
                    text = label
                    setTextColor(textColor)
                    gravity = Gravity.CENTER
                })
            }
            styleNumberPicker(picker, textColor)
            addView(numberPickerFrame(picker, textColor, pickerHeightDp), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(pickerHeightDp)))
        }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun numberPickerFrame(picker: NumberPicker, lineColor: Int, pickerHeightDp: Int): FrameLayout =
        FrameLayout(this).apply {
            val heightPx = dp(pickerHeightDp)
            addView(picker, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            listOf(heightPx / 3, heightPx * 2 / 3).forEach { top ->
                addView(View(this@MainActivity).apply {
                    setBackgroundColor(lineColor)
                    alpha = 0.85f
                }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply {
                    topMargin = top
                    gravity = Gravity.TOP
                })
            }
        }

    private fun createSolarPickers(date: LocalDate): SolarPickers {
        val currentYear = LocalDate.now().year
        return SolarPickers(
            day = NumberPicker(this).apply {
                minValue = 1
                maxValue = 31
                value = date.dayOfMonth
                wrapSelectorWheel = true
                descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
            },
            month = NumberPicker(this).apply {
                minValue = 1
                maxValue = 12
                value = date.monthValue
                wrapSelectorWheel = true
                descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
            },
            year = NumberPicker(this).apply {
                minValue = currentYear - 200
                maxValue = currentYear + 200
                value = date.year.coerceIn(minValue, maxValue)
                wrapSelectorWheel = false
                descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
            }
        )
    }

    private fun datePickerPanel(pickers: SolarPickers, textColor: Int = Color.BLACK, pickerHeightDp: Int = 92): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            addView(labelledPicker("Ngày", pickers.day, textColor, showLabel = false, pickerHeightDp = pickerHeightDp), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(labelledPicker("Tháng", pickers.month, textColor, showLabel = false, pickerHeightDp = pickerHeightDp), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(labelledPicker("Năm", pickers.year, textColor, showLabel = false, pickerHeightDp = pickerHeightDp), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }

    private fun styleNumberPicker(picker: NumberPicker, textColor: Int) {
        picker.background = ColorDrawable(Color.TRANSPARENT)
        picker.setPadding(dp(2), 0, dp(2), 0)
        picker.isVerticalFadingEdgeEnabled = false
        picker.isHorizontalFadingEdgeEnabled = false
        picker.overScrollMode = View.OVER_SCROLL_NEVER
        picker.setSelectionDividerHeight(0)
        if (Build.VERSION.SDK_INT >= 29) {
            picker.setTextColor(textColor)
        }
        setNumberPickerTextColor(picker, textColor)
    }

    private fun setNumberPickerTextColor(picker: NumberPicker, color: Int) {
        fun applyColor() {
            for (i in 0 until picker.childCount) {
                (picker.getChildAt(i) as? EditText)?.apply {
                    setTextColor(color)
                    setHintTextColor(color)
                    setBackgroundColor(Color.TRANSPARENT)
                    gravity = Gravity.CENTER
                    textSize = 18f
                    alpha = 1f
                    inputType = InputType.TYPE_CLASS_NUMBER
                    setSelectAllOnFocus(true)
                }
            }
            try {
                NumberPicker::class.java.getDeclaredField("mSelectorWheelPaint").apply {
                    isAccessible = true
                    (get(picker) as? Paint)?.color = color
                }
                picker.invalidate()
            } catch (_: Exception) {
            }
            try {
                NumberPicker::class.java.getDeclaredField("mSelectionDivider").apply {
                    isAccessible = true
                    set(picker, ColorDrawable(color))
                }
                picker.invalidate()
            } catch (_: Exception) {
            }
        }
        applyColor()
        picker.post { applyColor() }
    }

    private fun SolarPickers.toDate(): LocalDate? = try {
        LocalDate.of(year.value, month.value, day.value)
    } catch (_: DateTimeException) {
        null
    }

    private fun SolarPickers.setDate(date: LocalDate) {
        day.value = date.dayOfMonth.coerceIn(day.minValue, day.maxValue)
        month.value = date.monthValue.coerceIn(month.minValue, month.maxValue)
        year.value = date.year.coerceIn(year.minValue, year.maxValue)
    }

    private fun showAddAnniversaryDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 12, 36, 0)
        }
        val dateInput = EditText(this).apply {
            hint = "Ngày/tháng âm lịch, ví dụ 10/03"
            inputType = InputType.TYPE_CLASS_DATETIME
            setSingleLine(true)
        }
        val nameInput = EditText(this).apply {
            hint = "Giỗ ai"
            inputType = InputType.TYPE_CLASS_TEXT
            setSingleLine(true)
        }
        container.addView(dateInput)
        container.addView(nameInput)

        val dialog = AlertDialog.Builder(this)
            .setTitle("Ngày giỗ")
            .setView(container)
            .setNegativeButton("Hủy", null)
            .setPositiveButton("Lưu", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val dateParts = parseLunarDayMonth(dateInput.text.toString())
                val name = nameInput.text.toString().trim()
                when {
                    dateParts == null -> dateInput.error = "Nhập dạng ngày/tháng, ví dụ 10/03"
                    name.isBlank() -> nameInput.error = "Nhập tên"
                    else -> {
                        AnniversaryRepository.add(this, dateParts.second, dateParts.first, name)
                        findViewById<TextView>(R.id.mainAnniversary).text = AnniversaryRepository.nextLine(this)
                        renderMonthCalendar()
                        dialog.dismiss()
                    }
                }
            }
        }
        dialog.show()
    }

    private fun parseLunarDayMonth(value: String): Pair<Int, Int>? {
        val parts = value.trim().split(Regex("[/\\-.\\s]+")).filter { it.isNotBlank() }
        if (parts.size != 2) return null
        val day = parts[0].toIntOrNull() ?: return null
        val month = parts[1].toIntOrNull() ?: return null
        return if (day in 1..30 && month in 1..12) Pair(day, month) else null
    }

    private fun parseSolarDate(value: String): LocalDate? {
        val parts = value.trim().split(Regex("[/\\-.\\s]+")).filter { it.isNotBlank() }
        if (parts.size != 3) return null
        val day = parts[0].toIntOrNull() ?: return null
        val month = parts[1].toIntOrNull() ?: return null
        val year = parts[2].toIntOrNull() ?: return null
        return try {
            LocalDate.of(year, month, day)
        } catch (_: DateTimeException) {
            null
        }
    }

    private fun isDateInAllowedRange(date: LocalDate): Boolean {
        val currentYear = LocalDate.now().year
        return date.year in (currentYear - 200)..(currentYear + 200)
    }

    private fun setMonthTouch(view: View, onTap: (() -> Unit)? = null) {
        view.setOnTouchListener { _, event -> handleMonthTouch(event, onTap) }
    }

    private fun handleMonthTouch(event: MotionEvent, onTap: (() -> Unit)? = null): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                monthTouchStartX = event.rawX
                monthTouchStartY = event.rawY
            }
            MotionEvent.ACTION_UP -> {
                val dx = event.rawX - monthTouchStartX
                val dy = event.rawY - monthTouchStartY
                if (abs(dx) > 120f && abs(dx) > abs(dy) * 1.4f) {
                    visibleMonth = if (dx < 0) visibleMonth.plusMonths(1) else visibleMonth.minusMonths(1)
                    renderMonthCalendar()
                } else if (abs(dx) < 28f && abs(dy) < 28f) {
                    onTap?.invoke()
                }
            }
        }
        return true
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT < 33) return
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), notificationPermissionCode)
    }

    private fun requestCalendarPermissionThenSync() {
        if (hasCalendarPermission()) {
            syncVisibleMonthToGoogleCalendar()
        } else {
            requestPermissions(
                arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR),
                calendarPermissionCode
            )
        }
    }

    private fun hasCalendarPermission(): Boolean =
        checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED &&
            checkSelfPermission(Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED

    private fun syncVisibleMonthToGoogleCalendar() {
        val month = visibleMonth
        Toast.makeText(this, "Đang đồng bộ ${CalendarData.monthTitle(month)}...", Toast.LENGTH_SHORT).show()
        Thread {
            val message = try {
                val result = GoogleCalendarSync.syncMonth(this, month)
                when {
                    !result.hasCalendar -> "Không tìm thấy lịch Google có thể ghi."
                    result.total == 0 -> "Không có lễ/vía hoặc ngày giỗ trong ${CalendarData.monthTitle(month)}."
                    else -> "Đã đồng bộ ${result.inserted} mục, bỏ qua ${result.skipped} mục đã có."
                }
            } catch (_: SecurityException) {
                "Chưa có quyền truy cập lịch."
            } catch (_: Exception) {
                "Đồng bộ lịch lỗi."
            }
            runOnUiThread { Toast.makeText(this, message, Toast.LENGTH_LONG).show() }
        }.start()
    }

    private fun pickBackground() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("image/*")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        startActivityForResult(intent, pickBackgroundCode)
    }

    private fun applySavedBackground() {
        val uri = getSharedPreferences("settings", MODE_PRIVATE).getString("backgroundUri", null)
        if (!uri.isNullOrBlank()) {
            applyBackground(Uri.parse(uri))
        }
    }

    private fun applyBackground(uri: Uri) {
        try {
            val drawable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                ImageDecoder.decodeDrawable(ImageDecoder.createSource(contentResolver, uri))
            } else {
                @Suppress("DEPRECATION")
                BitmapDrawable(resources, contentResolver.openInputStream(uri))
            }
            findViewById<FrameLayout>(R.id.mainRoot).background = drawable
        } catch (_: Exception) {
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == notificationPermissionCode && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            CalendarNotification.show(this)
        }
        if (requestCode == calendarPermissionCode) {
            if (grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
                syncVisibleMonthToGoogleCalendar()
            } else {
                Toast.makeText(this, "Cần quyền lịch để đồng bộ Google Calendar.", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun showNotice() {
        val text = try {
            assets.open("NOTICE.txt").bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (_: Exception) {
            "Không đọc được NOTICE.txt."
        }
        AlertDialog.Builder(this)
            .setTitle("Bản quyền / nguồn")
            .setMessage(text)
            .setPositiveButton("Đóng", null)
            .show()
    }
}
