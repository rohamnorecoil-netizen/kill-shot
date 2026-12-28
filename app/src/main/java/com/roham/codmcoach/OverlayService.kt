package com.roham.codmcoach

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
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

private class DetectionOverlayView(context: Context) : View(context) {
    private val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(255, 35, 55)
        style = Paint.Style.FILL
        setShadowLayer(7f, 0f, 2f, Color.BLACK)
    }
    private var markerEnabled = true
    private var boxes: List<Pair<RectF, Float>> = emptyList()
    private var sourceWidth = 1
    private var sourceHeight = 1
    private var lastDetectionAt = 0L
    private val holdDurationMs = 2200L

    fun update(intent: Intent) {
        val left = intent.getFloatArrayExtra("left") ?: FloatArray(0)
        val top = intent.getFloatArrayExtra("top") ?: FloatArray(0)
        val right = intent.getFloatArrayExtra("right") ?: FloatArray(0)
        val bottom = intent.getFloatArrayExtra("bottom") ?: FloatArray(0)
        val scores = intent.getFloatArrayExtra("scores") ?: FloatArray(0)
        sourceWidth = intent.getIntExtra("frameWidth", 1).coerceAtLeast(1)
        sourceHeight = intent.getIntExtra("frameHeight", 1).coerceAtLeast(1)
        val count = minOf(left.size, top.size, right.size, bottom.size, scores.size)
        val fresh = (0 until count).map { i ->
            RectF(left[i], top[i], right[i], bottom[i]) to scores[i]
        }
        // Keep the last good locations through brief missed inference frames.
        // Capture runs about once per second, so this prevents the marker blinking.
        if (fresh.isNotEmpty()) {
            boxes = fresh
            lastDetectionAt = android.os.SystemClock.uptimeMillis()
        } else if (android.os.SystemClock.uptimeMillis() - lastDetectionAt > holdDurationMs) {
            boxes = emptyList()
        }
        postInvalidate()
    }

    fun setMarkerEnabled(enabled: Boolean) {
        markerEnabled = enabled
        postInvalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!markerEnabled) return
        val now = android.os.SystemClock.uptimeMillis()
        if (boxes.isEmpty() || now - lastDetectionAt > holdDurationMs) {
            if (boxes.isNotEmpty()) {
                boxes = emptyList()
            }
            return
        }
        // Refresh the overlay while holding a recent detection so expiry is smooth.
        postInvalidateDelayed(120L)
        val sx = width.toFloat() / sourceWidth
        val sy = height.toFloat() / sourceHeight
        canvas.save()
        canvas.scale(sx, sy)
        boxes.forEach { (rect, _) ->
            // Small gaming cursor-style pointer, aimed at the top of the detected person's head.
            val cx = rect.centerX()
            val tipY = (rect.top - 2f).coerceAtLeast(18f)
            val w = 10f
            val h = 17f
            val path = android.graphics.Path().apply {
                moveTo(cx, tipY)
                lineTo(cx - w, tipY - h)
                lineTo(cx - 3f, tipY - h + 1f)
                lineTo(cx - 1f, tipY - h - 5f)
                lineTo(cx + 3f, tipY - h - 4f)
                lineTo(cx + 2f, tipY - h + 2f)
                lineTo(cx + w, tipY - h + 1f)
                close()
            }
            val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                style = Paint.Style.STROKE
                strokeWidth = 3.5f
                strokeJoin = Paint.Join.ROUND
            }
            canvas.drawPath(path, outline)
            arrowPaint.color = Color.rgb(255, 45, 70)
            arrowPaint.setShadowLayer(5f, 0f, 0f, Color.rgb(0, 220, 255))
            canvas.drawPath(path, arrowPaint)
        }
        canvas.restore()
    }
}

class OverlayService : Service() {
    private lateinit var wm: WindowManager
    private var bubble: TextView? = null
    private var panel: LinearLayout? = null
    private var detectionView: DetectionOverlayView? = null
    private var expanded = false
    private val idleHandler = Handler(Looper.getMainLooper())
    private var idleRunnable: Runnable? = null
    private var bubbleCompact = false
    private lateinit var bubbleParams: WindowManager.LayoutParams
    private var downX = 0f
    private var downY = 0f
    private var startX = 0
    private var startY = 0

    private val detectionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent != null && intent.action == CaptureService.ACTION_DETECTIONS) {
                detectionView?.update(intent)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel("lord_overlay", "LORD شناور", NotificationManager.IMPORTANCE_MIN)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        val builder = if (Build.VERSION.SDK_INT >= 26) android.app.Notification.Builder(this, "lord_overlay") else android.app.Notification.Builder(this)
        builder.setSmallIcon(android.R.drawable.ic_menu_compass).setContentTitle("LORD Tactical فعال است").setContentText("کادرهای تشخیص روی صفحه نمایش داده می‌شوند").setOngoing(true)
        startForeground(41, builder.build())
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        wm = getSystemService(WINDOW_SERVICE) as WindowManager

        detectionView = DetectionOverlayView(this)
        val detectionParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            android.graphics.PixelFormat.TRANSLUCENT
        )
        wm.addView(detectionView, detectionParams)

        val filter = IntentFilter(CaptureService.ACTION_DETECTIONS)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(detectionReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(detectionReceiver, filter)
        }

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
        val markerEnabled = prefs.getBoolean("overlay_marker_enabled", true)
        detectionView?.setMarkerEnabled(markerEnabled)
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
            text = "LORD TACTICAL"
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
        val marker = TextView(this).apply {
            text = if (markerEnabled) "🔻 فلش قرمز: روشن" else "فلش قرمز: خاموش"
            setTextColor(Color.WHITE)
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(12), dp(8), dp(12))
            setOnClickListener {
                val next = !prefs.getBoolean("overlay_marker_enabled", true)
                prefs.edit().putBoolean("overlay_marker_enabled", next).apply()
                detectionView?.setMarkerEnabled(next)
                text = if (next) "🔻 فلش قرمز: روشن" else "فلش قرمز: خاموش"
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
        box.addView(marker)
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
        try { unregisterReceiver(detectionReceiver) } catch (_: Exception) {}
        panel?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        bubble?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        detectionView?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        panel = null; bubble = null; detectionView = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_VOICE_CHANGED = "com.roham.codmcoach.VOICE_CHANGED"
    }
}
