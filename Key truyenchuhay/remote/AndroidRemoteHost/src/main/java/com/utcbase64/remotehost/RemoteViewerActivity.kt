package com.utcbase64.remotehost

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView

class RemoteViewerActivity : Activity() {
    private lateinit var imageView: ImageView
    private lateinit var statusText: TextView
    private lateinit var cursorView: CursorView
    private var frameWidth = 0
    private var frameHeight = 0
    private var pressX = 0f
    private var pressY = 0f
    private var lastMoveAt = 0L

    private val frameListener: (ByteArray) -> Unit = listener@ { bytes ->
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@listener
        runOnUiThread {
            frameWidth = bitmap.width
            frameHeight = bitmap.height
            statusText.visibility = View.GONE
            imageView.setImageBitmap(bitmap)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        keepScreenOn()
        buildUi()
        startViewerService()
    }

    override fun onStart() {
        super.onStart()
        RemoteViewerFrameHub.addListener(frameListener)
    }

    override fun onStop() {
        RemoteViewerFrameHub.removeListener(frameListener)
        super.onStop()
    }

    private fun buildUi() {
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
        }
        imageView = ImageView(this).apply {
            setBackgroundColor(Color.BLACK)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        statusText = TextView(this).apply {
            text = "Waiting for PC screen..."
            setTextColor(Color.WHITE)
            textSize = 18f
            gravity = Gravity.CENTER
        }
        cursorView = CursorView(this)
        root.addView(
            imageView,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
        root.addView(
            statusText,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
        root.addView(
            cursorView,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )
        val backButton = TextView(this).apply {
            text = "BACK"
            textSize = 16f
            setTextColor(Color.WHITE)
            setBackgroundColor(0x66000000)
            gravity = Gravity.CENTER
            isClickable = true
            setOnClickListener { returnToRoleScreen() }
        }
        root.addView(
            backButton,
            FrameLayout.LayoutParams(dp(86), dp(42), Gravity.TOP or Gravity.START).apply {
                leftMargin = dp(12)
                topMargin = dp(12)
            }
        )
        root.setOnTouchListener { _, event -> handleTouch(event) }
        setContentView(root)
    }

    private fun handleTouch(event: MotionEvent): Boolean {
        val (x, y) = toFrameRatios(event.x, event.y)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pressX = x
                pressY = y
                sendMove(x, y)
            }
            MotionEvent.ACTION_MOVE -> {
                val now = System.currentTimeMillis()
                if (now - lastMoveAt >= 33L) {
                    lastMoveAt = now
                    sendMove(x, y)
                }
            }
            MotionEvent.ACTION_UP -> {
                val dx = kotlin.math.abs(x - pressX)
                val dy = kotlin.math.abs(y - pressY)
                if (dx < 0.015f && dy < 0.015f) {
                    RemoteViewerService.sendControl("TAP %.5f %.5f".format(java.util.Locale.US, x, y))
                } else {
                    sendMove(x, y)
                }
            }
            MotionEvent.ACTION_CANCEL -> sendMove(x, y)
        }
        return true
    }

    private fun sendMove(x: Float, y: Float) {
        val point = toViewRatios(x, y)
        cursorView.update(point.first, point.second)
        RemoteViewerService.sendControl("MOVE %.5f %.5f".format(java.util.Locale.US, x, y))
    }

    private fun toFrameRatios(x: Float, y: Float): Pair<Float, Float> {
        val rect = currentImageRect()
        val mappedX = ((x - rect.left) / rect.width().coerceAtLeast(1f)).coerceIn(0f, 1f)
        val mappedY = ((y - rect.top) / rect.height().coerceAtLeast(1f)).coerceIn(0f, 1f)
        return mappedX to mappedY
    }

    private fun toViewRatios(x: Float, y: Float): Pair<Float, Float> {
        val rect = currentImageRect()
        val viewWidth = imageView.width.coerceAtLeast(1).toFloat()
        val viewHeight = imageView.height.coerceAtLeast(1).toFloat()
        val viewX = (rect.left + rect.width() * x) / viewWidth
        val viewY = (rect.top + rect.height() * y) / viewHeight
        return viewX.coerceIn(0f, 1f) to viewY.coerceIn(0f, 1f)
    }

    private fun currentImageRect(): RectF {
        val viewWidth = imageView.width.coerceAtLeast(1).toFloat()
        val viewHeight = imageView.height.coerceAtLeast(1).toFloat()
        if (frameWidth <= 0 || frameHeight <= 0) {
            return RectF(0f, 0f, viewWidth, viewHeight)
        }
        val imageAspect = frameWidth.toFloat() / frameHeight.coerceAtLeast(1)
        val viewAspect = viewWidth / viewHeight
        val drawWidth: Float
        val drawHeight: Float
        if (viewAspect > imageAspect) {
            drawHeight = viewHeight
            drawWidth = drawHeight * imageAspect
        } else {
            drawWidth = viewWidth
            drawHeight = drawWidth / imageAspect
        }
        val left = (viewWidth - drawWidth) / 2f
        val top = (viewHeight - drawHeight) / 2f
        return RectF(left, top, left + drawWidth, top + drawHeight)
    }

    private fun returnToRoleScreen() {
        RemoteViewerService.stopRemotePcHost()
        stopService(Intent(this, RemoteViewerService::class.java))
        startActivity(
            Intent(this, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_SHOW_ROLES, true)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        )
        finish()
    }

    override fun onBackPressed() {
        returnToRoleScreen()
    }

    private fun startViewerService() {
        val intent = Intent(this, RemoteViewerService::class.java).setAction(RemoteViewerService.ACTION_START)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
    }

    private fun keepScreenOn() {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private class CursorView(context: Context) : View(context) {
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        private var xRatio = 0.5f
        private var yRatio = 0.5f

        fun update(x: Float, y: Float) {
            xRatio = x.coerceIn(0f, 1f)
            yRatio = y.coerceIn(0f, 1f)
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val x = xRatio * width
            val y = yRatio * height
            canvas.drawCircle(x, y, 15f, fill)
            canvas.drawCircle(x, y, 15f, stroke)
        }
    }
}
