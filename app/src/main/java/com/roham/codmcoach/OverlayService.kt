package com.roham.codmcoach

import android.app.Service
import android.content.Context
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.content.Intent
import android.graphics.Color
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.IBinder
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs

class OverlayService : Service() {
    private lateinit var wm: WindowManager
    private var bubble: TextView? = null
    private var panel: LinearLayout? = null
    private var radarView: View? = null
    private var expanded = false
    private val idleHandler = Handler(Looper.getMainLooper())
    private var idleRunnable: Runnable? = null
    private var radarIdleRunnable: Runnable? = null
    private var bubbleCompact = false
    private lateinit var bubbleParams: WindowManager.LayoutParams
    private var downX = 0f
    private var downY = 0f
    private var startX = 0
    private var startY = 0

    private val radarReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val enabled = intent?.getBooleanExtra("enabled", true) ?: return
            if (enabled) showRadarIfEnabled() else hideRadar()
        }
    }

    override fun onCreate() {
        super.onCreate()
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val radarFilter = IntentFilter(ACTION_RADAR_CHANGED)
        if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(radarReceiver, radarFilter, Context.RECEIVER_NOT_EXPORTED)
        else @Suppress("DEPRECATION") registerReceiver(radarReceiver, radarFilter)
        bubbleParams = WindowManager.LayoutParams(
            dp(56), dp(56), WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            android.graphics.PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(12)
            y = dp(92)
        }
        bubble = TextView(this).apply {
            text = "AI"
            textSize = 15f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.rgb(36, 89, 160))
                setStroke(dp(2), Color.rgb(80, 220, 255))
            }
            setOnTouchListener { view, event ->
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        restoreBubble()
                        downX = event.rawX; downY = event.rawY
                        startX = bubbleParams.x; startY = bubbleParams.y
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        bubbleParams.x = startX + (event.rawX - downX).toInt()
                        bubbleParams.y = startY + (event.rawY - downY).toInt()
                        wm.updateViewLayout(view, bubbleParams)
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        val moved = abs(event.rawX - downX) > dp(8) || abs(event.rawY - downY) > dp(8)
                        if (!moved) togglePanel()
                        scheduleBubbleIdle()
                        true
                    }
                    else -> true
                }
            }
        }
        wm.addView(bubble, bubbleParams)
        scheduleBubbleIdle()
        showRadarIfEnabled()
    }

    private fun togglePanel() {
        if (expanded) {
            panel?.let { try { wm.removeView(it) } catch (_: Exception) {} }
            panel = null
            expanded = false
            return
        }
        val prefs = getSharedPreferences("MainActivity", Context.MODE_PRIVATE)
        val enabled = prefs.getBoolean("overlay_voice_enabled", true)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply {
                setColor(Color.rgb(16, 23, 36))
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), Color.rgb(70, 160, 220))
            }
        }
        val title = TextView(this).apply {
            text = "CODM COACH PRO"
            setTextColor(Color.WHITE)
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
        }
        val voice = TextView(this).apply {
            text = if (enabled) "🔊 صدای مربی: روشن" else "🔇 صدای مربی: خاموش"
            setTextColor(Color.WHITE)
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(12), dp(8), dp(12))
            setOnClickListener {
                val next = !prefs.getBoolean("overlay_voice_enabled", true)
                prefs.edit().putBoolean("overlay_voice_enabled", next).apply()
                text = if (next) "🔊 صدای مربی: روشن" else "🔇 صدای مربی: خاموش"
                sendBroadcast(Intent(ACTION_VOICE_CHANGED).setPackage(packageName).putExtra("enabled", next))
            }
        }
        val close = TextView(this).apply {
            text = "بستن پنل"
            setTextColor(Color.rgb(120, 205, 255))
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setOnClickListener { togglePanel() }
        }
        val radarToggle = TextView(this).apply {
            text = if (prefs.getBoolean("feature_radar", true)) "◉ رادار کوچک: روشن" else "◉ رادار کوچک: خاموش"
            setTextColor(Color.WHITE)
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(10), dp(8), dp(10))
            setOnClickListener {
                val next = !prefs.getBoolean("feature_radar", true)
                prefs.edit().putBoolean("feature_radar", next).apply()
                text = if (next) "◉ رادار کوچک: روشن" else "◉ رادار کوچک: خاموش"
                if (next) showRadarIfEnabled() else hideRadar()
            }
        }
        box.addView(title)
        box.addView(radarToggle)
        box.addView(voice)
        box.addView(close)
        val params = WindowManager.LayoutParams(
            dp(210), WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            android.graphics.PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = bubbleParams.x
            y = bubbleParams.y + dp(62)
        }
        panel = box
        wm.addView(box, params)
        expanded = true
    }

    private fun showRadarIfEnabled() {
        if (!::wm.isInitialized || radarView != null) return
        val prefs = getSharedPreferences("MainActivity", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("feature_radar", true)) return
        val view = RadarView(this)
        view.setOnClickListener { togglePanel() }
        val params = WindowManager.LayoutParams(
            dp(66), dp(66), WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            android.graphics.PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = dp(12)
            y = dp(12)
        }
        try {
            wm.addView(view, params)
            radarView = view
            scheduleRadarIdle()
        } catch (_: Exception) {
            radarView = null
        }
    }

    private fun restoreBubble() {
        idleRunnable?.let { idleHandler.removeCallbacks(it) }
        bubble?.let { v ->
            v.alpha = 1f
            v.scaleX = 1f
            v.scaleY = 1f
            if (bubbleCompact) {
                bubbleParams.width = dp(52)
                bubbleParams.height = dp(52)
                try { wm.updateViewLayout(v, bubbleParams) } catch (_: Exception) {}
                bubbleCompact = false
            }
        }
    }

    private fun scheduleBubbleIdle() {
        idleRunnable?.let { idleHandler.removeCallbacks(it) }
        val task = Runnable {
            bubble?.let { v ->
                v.animate().alpha(.32f).scaleX(.78f).scaleY(.78f).setDuration(450).start()
                if (!bubbleCompact) {
                    bubbleParams.width = dp(42)
                    bubbleParams.height = dp(42)
                    try { wm.updateViewLayout(v, bubbleParams); bubbleCompact = true } catch (_: Exception) {}
                }
            }
        }
        idleRunnable = task
        idleHandler.postDelayed(task, 3500)
    }

    private fun scheduleRadarIdle() {
        radarIdleRunnable?.let { idleHandler.removeCallbacks(it) }
        val task = Runnable {
            radarView?.animate()?.alpha(.30f)?.scaleX(.82f)?.scaleY(.82f)?.setDuration(500)?.start()
        }
        radarIdleRunnable = task
        idleHandler.postDelayed(task, 3500)
    }

    private fun hideRadar() {
        radarIdleRunnable?.let { idleHandler.removeCallbacks(it) }
        radarView?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        radarView = null
    }

    private class RadarView(context: Context) : View(context) {
        private val density = resources.displayMetrics.density
        private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(45, 180, 220)
            style = Paint.Style.STROKE
            strokeWidth = 1.4f * density
        }
        private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(170, 220, 240)
            textAlign = Paint.Align.CENTER
            textSize = 7f * resources.displayMetrics.scaledDensity
            typeface = Typeface.DEFAULT_BOLD
        }
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f
            val cy = height / 2f
            val radius = minOf(cx, cy) - 5f * density
            val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(225, 8, 24, 35)
                style = Paint.Style.FILL
            }
            canvas.drawCircle(cx, cy, radius, bg)
            canvas.drawCircle(cx, cy, radius, line)
            canvas.drawCircle(cx, cy, radius * .66f, line)
            canvas.drawCircle(cx, cy, radius * .33f, line)
            canvas.drawLine(cx - radius, cy, cx + radius, cy, line)
            canvas.drawLine(cx, cy - radius, cx, cy + radius, line)
            canvas.drawCircle(cx, cy, 3f * density, dot)
            canvas.drawText("RADAR", cx, cy + radius * .53f, label)
            canvas.drawText("NO LIVE DATA", cx, cy + radius * .80f, label)
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        idleRunnable?.let { idleHandler.removeCallbacks(it) }
        radarIdleRunnable?.let { idleHandler.removeCallbacks(it) }
        panel?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        bubble?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        panel = null; bubble = null
        hideRadar()
        try { unregisterReceiver(radarReceiver) } catch (_: Exception) {}
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_VOICE_CHANGED = "com.roham.codmcoach.VOICE_CHANGED"
        const val ACTION_RADAR_CHANGED = "com.roham.codmcoach.RADAR_CHANGED"
    }
}
