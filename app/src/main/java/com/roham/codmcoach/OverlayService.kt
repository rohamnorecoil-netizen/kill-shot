package com.roham.codmcoach

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.IBinder
import android.os.Build
import android.app.NotificationChannel
import android.app.NotificationManager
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
    private var expanded = false
    private val idleHandler = Handler(Looper.getMainLooper())
    private var idleRunnable: Runnable? = null
    private var bubbleCompact = false
    private lateinit var bubbleParams: WindowManager.LayoutParams
    private var downX = 0f
    private var downY = 0f
    private var startX = 0
    private var startY = 0

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel("lord_overlay", "LORD شناور", NotificationManager.IMPORTANCE_MIN)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        val builder = if (Build.VERSION.SDK_INT >= 26) android.app.Notification.Builder(this, "lord_overlay") else android.app.Notification.Builder(this)
        builder.setSmallIcon(android.R.drawable.ic_menu_compass).setContentTitle("LORD Tactical فعال است").setContentText("پنل شناور آماده است").setOngoing(true)
        startForeground(41, builder.build())
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        bubbleParams = WindowManager.LayoutParams(
            dp(56), dp(56), WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            android.graphics.PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = dp(10)
            y = dp(110)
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
                        bubbleParams.x = (startX - (event.rawX - downX).toInt()).coerceAtLeast(0)
                        bubbleParams.y = startY + (event.rawY - downY).toInt()
                        wm.updateViewLayout(view, bubbleParams)
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        val moved = abs(event.rawX - downX) > dp(4) || abs(event.rawY - downY) > dp(4)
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
        val disableOverlay = TextView(this).apply {
            text = "خاموش‌کردن کامل شناور"
            setTextColor(Color.rgb(255, 125, 145))
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(10), dp(8), dp(8))
            setOnClickListener {
                Toast.makeText(this@OverlayService, "پنل شناور خاموش شد.", Toast.LENGTH_SHORT).show()
                stopSelf()
            }
        }
        box.addView(title)
        box.addView(voice)
        box.addView(close)
        box.addView(disableOverlay)
        val params = WindowManager.LayoutParams(
            dp(210), WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            android.graphics.PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = bubbleParams.x
            y = bubbleParams.y + dp(62)
        }
        panel = box
        wm.addView(box, params)
        expanded = true
    }

    private fun restoreBubble() {
        idleRunnable?.let { idleHandler.removeCallbacks(it) }
        bubble?.let { v ->
            v.animate().cancel()
            v.alpha = 1f
            v.scaleX = 1f
            v.scaleY = 1f
            if (bubbleCompact) {
                bubbleParams.width = dp(48)
                bubbleParams.height = dp(48)
                try { wm.updateViewLayout(v, bubbleParams) } catch (_: Exception) {}
                bubbleCompact = false
            }
        }
    }

    private fun scheduleBubbleIdle() {
        idleRunnable?.let { idleHandler.removeCallbacks(it) }
        val task = Runnable {
            bubble?.let { v ->
                v.animate().alpha(.28f).scaleX(.78f).scaleY(.78f).setDuration(500).start()
                if (!bubbleCompact) {
                    bubbleParams.width = dp(38)
                    bubbleParams.height = dp(38)
                    try { wm.updateViewLayout(v, bubbleParams); bubbleCompact = true } catch (_: Exception) {}
                }
            }
        }
        idleRunnable = task
        idleHandler.postDelayed(task, 3500)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        idleRunnable?.let { idleHandler.removeCallbacks(it) }
        panel?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        bubble?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        panel = null; bubble = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_VOICE_CHANGED = "com.roham.codmcoach.VOICE_CHANGED"
    }
}
