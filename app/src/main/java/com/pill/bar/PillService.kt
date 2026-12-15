package com.pill.bar

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.*
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.telephony.TelephonyManager
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import java.text.SimpleDateFormat
import java.util.*

class PillService : AccessibilityService() {

    private lateinit var windowManager: WindowManager
    private var pillView: PillOverlayView? = null
    private val handler = Handler(Looper.getMainLooper())

    private val ticker = object : Runnable {
        override fun run() {
            pillView?.invalidate()
            handler.postDelayed(this, 2000L)
        }
    }

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            pillView?.invalidate()
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        val density = resources.displayMetrics.density
        val widthPx = (176 * density).toInt()
        val heightPx = (48 * density).toInt()

        pillView = PillOverlayView(this)

        val params = WindowManager.LayoutParams(
            widthPx,
            heightPx,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = (36 * density).toInt()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        windowManager.addView(pillView, params)

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_TIME_TICK)
            addAction(ConnectivityManager.CONNECTIVITY_ACTION)
            addAction(WifiManager.RSSI_CHANGED_ACTION)
        }
        registerReceiver(stateReceiver, filter)
        handler.post(ticker)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(ticker)
        try { unregisterReceiver(stateReceiver) } catch (_: Exception) {}
        pillView?.let { windowManager.removeView(it) }
    }

    private inner class PillOverlayView(context: Context) : View(context) {

        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(95, 25, 27, 32)
            style = Paint.Style.FILL
        }

        private val emptyContourPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(70, 255, 255, 255)
            style = Paint.Style.STROKE
        }

        private val batteryContourPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }

        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }

        private val wifiPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }

        private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }

        private val rect = RectF()
        private val path = Path()
        private val progressPath = Path()
        private val pathMeasure = PathMeasure()

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val d = resources.displayMetrics.density
            val strokeW = 3.2f * d
            emptyContourPaint.strokeWidth = strokeW
            batteryContourPaint.strokeWidth = strokeW

            val pad = strokeW * 1.4f
            rect.set(pad, pad, width - pad, height - pad)
            val radius = rect.height() / 2f

            canvas.drawRoundRect(rect, radius, radius, bgPaint)
            canvas.drawRoundRect(rect, radius, radius, emptyContourPaint)

            val batteryPct = getBatteryLevel() / 100f
            path.reset()
            path.addRoundRect(rect, radius, radius, Path.Direction.CW)
            pathMeasure.setPath(path, false)
            progressPath.reset()
            pathMeasure.getSegment(0f, pathMeasure.length * batteryPct, progressPath, true)
            canvas.drawPath(progressPath, batteryContourPaint)

            textPaint.textSize = 17f * d
            val timeStr = SimpleDateFormat("H:mm", Locale.getDefault()).format(Date())
            val textY = rect.centerY() + (textPaint.textSize * 0.25f)
            canvas.drawText(timeStr, rect.width() * 0.35f + pad, textY, textPaint)

            drawWifiSignal(canvas, rect.width() * 0.72f + pad, rect.centerY() - 1f * d, d)

            val cellBars = getCellularLevel()
            val dotR = 2.2f * d
            val spacing = 8.0f * d
            val startX = rect.centerX() - (3 * spacing) / 2f
            val dotY = rect.bottom - 4.8f * d

            for (i in 0 until 4) {
                dotPaint.color = if (i < cellBars) Color.WHITE else Color.argb(85, 255, 255, 255)
                canvas.drawCircle(startX + i * spacing, dotY, dotR, dotPaint)
            }
        }

        private fun drawWifiSignal(canvas: Canvas, cx: Float, cy: Float, d: Float) {
            val level = getWifiLevel()
            wifiPaint.strokeWidth = 2.1f * d
            val arcRect = RectF()

            wifiPaint.color = if (level >= 3) Color.WHITE else Color.argb(75, 255, 255, 255)
            val r3 = 12.5f * d
            arcRect.set(cx - r3, cy - r3 * 0.5f, cx + r3, cy + r3 * 1.5f)
            canvas.drawArc(arcRect, 225f, 90f, false, wifiPaint)

            wifiPaint.color = if (level >= 2) Color.WHITE else Color.argb(75, 255, 255, 255)
            val r2 = 8.3f * d
            arcRect.set(cx - r2, cy - r2 * 0.5f, cx + r2, cy + r2 * 1.5f)
            canvas.drawArc(arcRect, 225f, 90f, false, wifiPaint)

            dotPaint.color = if (level >= 1) Color.WHITE else Color.argb(75, 255, 255, 255)
            canvas.drawCircle(cx, cy + 5.8f * d, 2.0f * d, dotPaint)
        }

        private fun getBatteryLevel(): Int {
            val bm = context.getSystemService(BATTERY_SERVICE) as BatteryManager
            return bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)
        }

        private fun getWifiLevel(): Int {
            val cm = context.getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
            val net = cm.activeNetwork ?: return 0
            val caps = cm.getNetworkCapabilities(net) ?: return 0
            if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return 0

            val wm = context.applicationContext.getSystemService(WIFI_SERVICE) as WifiManager
            @Suppress("DEPRECATION")
            val rssi = wm.connectionInfo?.rssi ?: -127
            return when {
                rssi >= -55 -> 3
                rssi >= -70 -> 2
                rssi > -100 -> 1
                else -> 0
            }
        }

        private fun getCellularLevel(): Int {
            return try {
                val tm = context.getSystemService(TELEPHONY_SERVICE) as TelephonyManager
                tm.signalStrength?.level?.coerceIn(0, 4) ?: 0
            } catch (_: Exception) {
                0
            }
        }
    }
}
