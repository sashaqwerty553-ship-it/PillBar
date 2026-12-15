package com.pill.bar

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.*
import android.net.wifi.WifiManager
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import java.text.SimpleDateFormat
import java.util.*

class PillService : AccessibilityService() {
    private var wm: WindowManager? = null
    private var view: PillView? = null

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) { view?.refresh() }
    }

    override fun onServiceConnected() {
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        val h = if (id > 0) resources.getDimensionPixelSize(id) else 100
        view = PillView(this)
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, h,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP
        lp.layoutInDisplayCutoutMode =
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        wm?.addView(view, lp)
        val f = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(WifiManager.RSSI_CHANGED_ACTION)
            addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION)
        }
        registerReceiver(receiver, f)
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        try { unregisterReceiver(receiver) } catch (_: Exception) {}
        view?.let { try { wm?.removeView(it) } catch (_: Exception) {} }
        super.onDestroy()
    }
}

class PillView(ctx: Context) : View(ctx) {
    private val white = Color.WHITE
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = Color.argb(200, 255, 255, 255)
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = white }
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = white; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private var time = ""
    private var level = 0
    private val fmt = SimpleDateFormat("H:mm", Locale.getDefault())

    init { refresh() }

    fun refresh() {
        time = fmt.format(Date())
        val w = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        @Suppress("DEPRECATION")
        val info = w.connectionInfo
        level = if (w.isWifiEnabled && info != null && info.networkId != -1)
            WifiManager.calculateSignalLevel(info.rssi, 4) else -1
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        c.drawColor(Color.BLACK)
        val w = width.toFloat(); val h = height.toFloat()
        val m = h * 0.12f
        val r = RectF(m * 2, m, w - m * 2, h - m)
        stroke.strokeWidth = h * 0.07f
        c.drawRoundRect(r, r.height() / 2, r.height() / 2, stroke)

        // годинник зліва
        text.textSize = h * 0.5f
        val pad = r.height() * 0.6f
        c.drawText(time, r.left + pad, r.centerY() + text.textSize * 0.35f, text)

        // Wi-Fi + крапки справа
        var x = r.right - pad
        for (i in 0 until 3) { // крапки
            c.drawCircle(x, r.centerY(), h * 0.05f, fill); x -= h * 0.2f
        }
        x -= h * 0.15f
        drawWifi(c, x - h * 0.25f, r.centerY() + h * 0.2f, h * 0.45f)
    }

    private fun drawWifi(c: Canvas, cx: Float, by: Float, size: Float) {
        arc.strokeWidth = size * 0.14f
        for (i in 1..3) {
            arc.color = if (level < 0) Color.argb(90, 255, 255, 255)
            else if (i <= level.coerceAtLeast(1)) white else Color.argb(90, 255, 255, 255)
            val rad = size * i / 3f
            c.drawArc(RectF(cx - rad, by - rad, cx + rad, by + rad), 225f, 90f, false, arc)
        }
        c.drawCircle(cx, by, size * 0.09f, fill)
    }
}
