package com.utcbase64.remotehost

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter

class MainActivity : Activity() {

    companion object {
        const val EXTRA_SHOW_ROLES = "show_roles"
    }

    private val captureRequestCode = 2001
    private val notificationPermissionCode = 2002
    private val qrScanRequestCode = 2003
    private lateinit var relayField: EditText
    private lateinit var qualityField: EditText
    private lateinit var fpsField: EditText

    private val defaultRelayUrl = "ws://127.0.0.1:8765/remote"
    private val backgroundGreen = Color.rgb(188, 229, 178)
    private val borderBlue = Color.rgb(0, 86, 170)
    private val textGreen = Color.rgb(78, 160, 61)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        handleIncomingPairingIntent(intent)
        if (intent.getBooleanExtra(EXTRA_SHOW_ROLES, false)) {
            showRoleScreen()
        }
        requestNotificationPermissionIfNeeded()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        handleIncomingPairingIntent(intent)
        if (intent?.getBooleanExtra(EXTRA_SHOW_ROLES, false) == true) {
            showRoleScreen()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == notificationPermissionCode) {
            Toast.makeText(this, "Notification permission updated", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == captureRequestCode) {
            if (resultCode == RESULT_OK && data != null) {
                saveSettings()
                val intent = Intent(this, RemoteHostService::class.java)
                    .setAction(RemoteHostService.ACTION_START)
                    .putExtra(RemoteHostService.EXTRA_RESULT_CODE, resultCode)
                    .putExtra(RemoteHostService.EXTRA_RESULT_DATA, data)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    startForegroundService(intent)
                } else {
                    startService(intent)
                }
                Toast.makeText(this, "Remote host started", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Screen capture permission denied", Toast.LENGTH_SHORT).show()
                showRoleScreen()
            }
        } else if (requestCode == qrScanRequestCode && resultCode == RESULT_OK && data != null) {
            val qr = data.getStringExtra(QrScannerActivity.EXTRA_QR_TEXT).orEmpty()
            applyPairingText(qr)
        }
    }

    private fun buildUi() {
        val prefs = getSharedPreferences(SettingsStore.PREFS, Context.MODE_PRIVATE)
        relayField = EditText(this).apply {
            setText(prefs.getString(SettingsStore.KEY_RELAY_URL, defaultRelayUrl).orEmpty().ifBlank { defaultRelayUrl })
            visibility = View.GONE
        }
        qualityField = EditText(this).apply {
            setText(prefs.getInt(SettingsStore.KEY_JPEG_QUALITY, 55).toString())
            visibility = View.GONE
        }
        fpsField = EditText(this).apply {
            setText(prefs.getInt(SettingsStore.KEY_FPS, 15).toString())
            visibility = View.GONE
        }
        if (prefs.getString(SettingsStore.KEY_RELAY_URL, "").isNullOrBlank()) {
            showQrScreen()
        } else {
            showRoleScreen()
        }
    }

    private fun showQrScreen() {
        val root = FrameLayout(this).apply {
            setBackgroundColor(backgroundGreen)
        }
        val qrCard = FrameLayout(this).apply {
            background = roundedRect(Color.WHITE, borderBlue, 2f, 26f)
            setPadding(dp(22), dp(22), dp(22), dp(22))
            isClickable = true
            setOnClickListener { startQrScan() }
        }
        val qrImage = ImageView(this).apply {
            setImageBitmap(createQrBitmap("ANDROID_REMOTE_PAIR", dp(140)))
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        val label = TextView(this).apply {
            text = "TAP TO SCAN PC QR"
            gravity = Gravity.CENTER
            textSize = 20f
            setTextColor(textGreen)
        }
        qrCard.addView(qrImage, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        root.addView(
            qrCard,
            FrameLayout.LayoutParams(dp(180), dp(180), Gravity.CENTER)
        )
        root.addView(
            label,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, dp(54), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
                leftMargin = dp(24)
                rightMargin = dp(24)
                bottomMargin = dp(48)
            }
        )
        setContentView(root)
    }

    private fun showRoleScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(backgroundGreen)
            setPadding(dp(40), 0, dp(40), 0)
        }
        val spacerTop = View(this)
        val hostButton = roleButton("HOST") { requestScreenCapture() }
        val spacerMiddle = View(this)
        val viewerButton = roleButton("VIEWER") { startPhoneViewer() }
        val scanButton = roleButton("SCAN PC QR") { startQrScan() }.apply { textSize = 21f }
        val touchButton = roleButton("TOUCH PERMISSION") { openAccessibilitySettings() }.apply { textSize = 18f }
        val backButton = roleButton("BACK") { showQrScreen() }.apply { textSize = 22f }
        root.addView(spacerTop, LinearLayout.LayoutParams(1, 0, 1.25f))
        root.addView(hostButton, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(126)))
        root.addView(spacerMiddle, LinearLayout.LayoutParams(1, dp(145)))
        root.addView(viewerButton, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(126)))
        root.addView(View(this), LinearLayout.LayoutParams(1, dp(22)))
        root.addView(scanButton, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(58)))
        root.addView(View(this), LinearLayout.LayoutParams(1, dp(14)))
        root.addView(touchButton, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(58)))
        root.addView(View(this), LinearLayout.LayoutParams(1, dp(14)))
        root.addView(backButton, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(58)))
        root.addView(View(this), LinearLayout.LayoutParams(1, 0, 1.0f))
        setContentView(root)
    }

    private fun roleButton(textValue: String, action: () -> Unit): TextView = TextView(this).apply {
        text = textValue
        gravity = Gravity.CENTER
        textSize = 52f
        setTextColor(textGreen)
        background = roundedRect(Color.WHITE, borderBlue, 2f, 20f)
        isClickable = true
        setOnClickListener { action() }
    }

    private fun requestScreenCapture() {
        stopService(Intent(this, RemoteViewerService::class.java))
        getSharedPreferences(SettingsStore.PREFS, Context.MODE_PRIVATE).edit()
            .putString(SettingsStore.KEY_MODE, SettingsStore.MODE_PHONE_HOST)
            .apply()
        saveSettings()
        val manager = getSystemService(MediaProjectionManager::class.java)
        val captureIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
        } else {
            manager.createScreenCaptureIntent()
        }
        startActivityForResult(captureIntent, captureRequestCode)
    }

    private fun startPhoneViewer() {
        stopService(Intent(this, RemoteHostService::class.java))
        getSharedPreferences(SettingsStore.PREFS, Context.MODE_PRIVATE).edit()
            .putString(SettingsStore.KEY_MODE, SettingsStore.MODE_PHONE_VIEWER)
            .apply()
        saveSettings()
        startActivity(Intent(this, RemoteViewerActivity::class.java))
        Toast.makeText(this, "Phone viewer started", Toast.LENGTH_SHORT).show()
    }

    private fun startQrScan() {
        startActivityForResult(Intent(this, QrScannerActivity::class.java), qrScanRequestCode)
    }

    private fun openAccessibilitySettings() {
        Toast.makeText(this, "Enable Enscen Remote Input for app touch control", Toast.LENGTH_LONG).show()
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    private fun applyPairingText(text: String) {
        val uri = runCatching { Uri.parse(text) }.getOrNull()
        if (uri?.scheme == "arm") {
            val mode = uri.getQueryParameter("mode").orEmpty()
            val usbUrl = uri.getQueryParameter("url").orEmpty()
            val lanUrl = uri.getQueryParameter("lan").orEmpty()
            val selectedUrl = uri.getQueryParameter("selected").orEmpty()
            val preferUsb = uri.getQueryParameter("prefer").equals("usb", ignoreCase = true)
            val url = sanitizeRelayUrl(selectedUrl.ifBlank {
                if (preferUsb) usbUrl.ifBlank { lanUrl } else lanUrl.ifBlank { usbUrl }
            })
            if (url.isNotBlank()) {
                relayField.setText(url)
                getSharedPreferences(SettingsStore.PREFS, Context.MODE_PRIVATE).edit()
                    .putString(SettingsStore.KEY_MODE, mode)
                    .apply()
                saveSettings()
                Toast.makeText(this, "Paired: $mode", Toast.LENGTH_SHORT).show()
                showRoleScreen()
                return
            }
        }
        if (text.startsWith("ws://") || text.startsWith("wss://")) {
            relayField.setText(sanitizeRelayUrl(text))
            saveSettings()
            showRoleScreen()
            Toast.makeText(this, "Relay URL updated", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "Invalid QR", Toast.LENGTH_SHORT).show()
        }
    }

    private fun handleIncomingPairingIntent(intent: Intent?) {
        val text = intent?.dataString.orEmpty()
        if (text.startsWith("arm://") || text.startsWith("ws://") || text.startsWith("wss://")) {
            applyPairingText(text)
        }
    }

    private fun saveSettings() {
        val relayUrl = sanitizeRelayUrl(relayField.text.toString())
        val quality = qualityField.text.toString().toIntOrNull()?.coerceIn(35, 90) ?: 55
        val fps = fpsField.text.toString().toIntOrNull()?.coerceIn(5, 30) ?: 15
        getSharedPreferences(SettingsStore.PREFS, Context.MODE_PRIVATE).edit()
            .putString(SettingsStore.KEY_RELAY_URL, relayUrl)
            .putInt(SettingsStore.KEY_JPEG_QUALITY, quality)
            .putInt(SettingsStore.KEY_FPS, fps)
            .apply()
    }

    private fun sanitizeRelayUrl(value: String): String = value.trim().trimEnd('\\')

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), notificationPermissionCode)
        }
    }

    private fun findLocalIpAddress(): String? {
        val connectivityManager = getSystemService(ConnectivityManager::class.java)
        val network = connectivityManager.activeNetwork ?: return null
        val linkProperties: LinkProperties = connectivityManager.getLinkProperties(network) ?: return null
        return linkProperties.linkAddresses
            .mapNotNull { it.address.hostAddress }
            .firstOrNull { it.contains('.') && !it.startsWith("127.") }
    }

    private fun roundedRect(fillColor: Int, strokeColor: Int, strokeDp: Float, radiusDp: Float) =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(fillColor)
            cornerRadius = dp(radiusDp).toFloat()
            setStroke(dp(strokeDp), strokeColor)
        }

    private fun createQrBitmap(text: String, size: Int): Bitmap {
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        for (y in 0 until size) {
            for (x in 0 until size) {
                bitmap.setPixel(x, y, if (matrix[x, y]) Color.BLACK else Color.WHITE)
            }
        }
        return bitmap
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()
}
