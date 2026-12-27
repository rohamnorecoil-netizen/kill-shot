package com.roham.codmcoach

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.ToneGenerator
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class MainActivity : Activity() {
    private val requestCapture = 7001
    private val ui = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val busy = AtomicBoolean(false)
    private var vision: EnemyVision? = null
    private var lastModified = 0L
    private var minConfidence = 0.35f
    private var lastCount = 0
    private var lastSeenAt = 0L
    private var soundEnabled = true
    private var tone: ToneGenerator? = null

    private lateinit var status: TextView
    private lateinit var count: TextView
    private lateinit var confidence: TextView
    private lateinit var lastSeen: TextView
    private lateinit var preview: ImageView
    private lateinit var sensitivity: TextView

    private val poll = object : Runnable {
        override fun run() {
            inspectLatestFrame()
            ui.postDelayed(this, 500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tone = try { ToneGenerator(AudioManager.STREAM_NOTIFICATION, 75) } catch (_: Exception) { null }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(5, 8, 18), Color.rgb(14, 10, 29), Color.rgb(4, 12, 22)))
        }
        fun text(value: String, size: Float, color: Int = Color.WHITE, bold: Boolean = false) =
            TextView(this).apply {
                text = value
                textSize = size
                setTextColor(color)
                if (bold) typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
            }
        fun panel(): LinearLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable().apply {
                setColor(Color.rgb(15, 19, 34))
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), Color.rgb(89, 46, 155))
            }
        }
        fun action(label: String): Button = Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 14f
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(Color.rgb(91, 37, 166))
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), Color.rgb(76, 213, 244))
            }
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(text("LORD", 27f, Color.rgb(203, 143, 255), true),
            LinearLayout.LayoutParams(0, dp(44), 1f))
        header.addView(text("ENEMY FOCUS  /  0.4", 11f, Color.rgb(87, 220, 244), true))
        root.addView(header)
        root.addView(text("تشخیص شخصیت‌های قابل‌مشاهده در تصویر بازی", 13f, Color.LTGRAY).apply {
            setPadding(0, dp(3), 0, dp(12))
        })

        val stats = panel()
        val statRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        count = text("۰", 34f, Color.rgb(86, 230, 255), true)
        confidence = text("اطمینان: —", 13f, Color.LTGRAY)
        lastSeen = text("آخرین مشاهده: —", 12f, Color.LTGRAY)
        val statCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(confidence)
            addView(lastSeen)
        }
        statRow.addView(count, LinearLayout.LayoutParams(dp(72), dp(48)))
        statRow.addView(statCol, LinearLayout.LayoutParams(0, dp(48), 1f))
        stats.addView(statRow)
        root.addView(stats)

        status = text("آماده‌ام؛ برای شروع، اجازهٔ مشاهدهٔ صفحه را بده.", 12f, Color.rgb(150, 218, 231))
        status.setPadding(dp(3), dp(9), dp(3), dp(9))
        root.addView(status)

        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val start = action("▶ شروع تشخیص")
        val stop = action("■ توقف")
        buttons.addView(start, LinearLayout.LayoutParams(0, dp(50), 1f).apply { rightMargin = dp(6) })
        buttons.addView(stop, LinearLayout.LayoutParams(0, dp(50), 1f).apply { leftMargin = dp(6) })
        root.addView(buttons)

        val overlayToggle = action("◉ فعال‌کردن پنل شناور")
        root.addView(overlayToggle, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(48)).apply { topMargin = dp(7) })
        fun syncOverlayLabel() {
            val active = getPreferences(MODE_PRIVATE).getBoolean("lord_overlay_enabled", false)
            overlayToggle.text = if (active) "● خاموش‌کردن پنل شناور" else "◉ فعال‌کردن پنل شناور"
        }
        syncOverlayLabel()
        overlayToggle.setOnClickListener {
            val prefs = getPreferences(MODE_PRIVATE)
            val active = prefs.getBoolean("lord_overlay_enabled", false)
            if (active) {
                stopService(Intent(this, OverlayService::class.java))
                prefs.edit().putBoolean("lord_overlay_enabled", false).apply()
                status.text = "پنل شناور خاموش شد."
            } else if (!android.provider.Settings.canDrawOverlays(this)) {
                startActivity(Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    android.net.Uri.parse("package:$packageName")))
                status.text = "اجازهٔ نمایش روی برنامه‌های دیگر را فعال کن و دوباره بزن."
            } else {
                if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(Intent(this, OverlayService::class.java))
                else startService(Intent(this, OverlayService::class.java))
                prefs.edit().putBoolean("lord_overlay_enabled", true).apply()
                status.text = "پنل شناور فعال شد."
            }
            syncOverlayLabel()
        }

        preview = ImageView(this).apply {
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.rgb(7, 11, 19))
            contentDescription = "آخرین تصویر بازی با کادرهای تشخیص"
        }
        root.addView(preview, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply {
            topMargin = dp(10); bottomMargin = dp(8)
        })

        val tune = panel()
        sensitivity = text("حساسیت تشخیص: ۳۵٪", 12f, Color.WHITE, true)
        tune.addView(sensitivity)
        val slider = SeekBar(this).apply {
            max = 55
            progress = 10
            progressTintList = android.content.res.ColorStateList.valueOf(Color.rgb(81, 214, 247))
            thumbTintList = android.content.res.ColorStateList.valueOf(Color.rgb(191, 111, 255))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    minConfidence = 0.25f + progress * 0.01f
                    sensitivity.text = "حساسیت تشخیص: " + (minConfidence * 100).toInt() + "%"
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        tune.addView(slider)
        root.addView(tune)

        val features = panel()
        features.addView(text("۸ قابلیت اصلی", 13f, Color.rgb(203, 143, 255), true))
        val labels = listOf(
            "۱  ثبت زنده تصویر", "۲  تشخیص شخص", "۳  کادر هدف", "۴  شمارنده",
            "۵  درصد اطمینان", "۶  آخرین مشاهده", "۷  هشدار صوتی", "۸  حساسیت"
        )
        labels.chunked(4).forEach { group ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            group.forEach { label ->
                row.addView(text(label, 10f, Color.rgb(197, 205, 224)).apply {
                    gravity = Gravity.CENTER
                    setPadding(dp(2), dp(8), dp(2), dp(8))
                }, LinearLayout.LayoutParams(0, dp(38), 1f))
            }
            features.addView(row)
        }
        root.addView(features)

        setContentView(root)
        start.setOnClickListener {
            val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            startActivityForResult(manager.createScreenCaptureIntent(), requestCapture)
        }
        stop.setOnClickListener {
            stopService(Intent(this, CaptureService::class.java))
            status.text = "تشخیص متوقف شد."
        }
    }

    private fun inspectLatestFrame() {
        val file = File(cacheDir, "latest_game_frame.jpg")
        if (!file.exists() || file.length() == 0L || file.lastModified() == lastModified) return
        lastModified = file.lastModified()
        if (!busy.compareAndSet(false, true)) return
        worker.execute {
            try {
                val bitmap = BitmapFactory.decodeFile(file.absolutePath) ?: return@execute
                if (vision == null) vision = EnemyVision(this)
                val hits = vision!!.detect(bitmap).filter { it.confidence >= minConfidence }
                val annotated = bitmap.copy(Bitmap.Config.ARGB_8888, true)
                bitmap.recycle()
                val canvas = Canvas(annotated)
                val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(60, 235, 255)
                    style = Paint.Style.STROKE
                    strokeWidth = maxOf(3f, annotated.width / 180f)
                }
                val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(60, 235, 255)
                    style = Paint.Style.FILL
                    textSize = maxOf(22f, annotated.width / 32f)
                    typeface = Typeface.DEFAULT_BOLD
                }
                hits.forEachIndexed { index, hit ->
                    canvas.drawRoundRect(hit.box, 8f, 8f, stroke)
                    canvas.drawText("PLAYER ${(hit.confidence * 100).toInt()}%", hit.box.left,
                        (hit.box.top - 8f).coerceAtLeast(fill.textSize), fill)
                }
                runOnUiThread {
                    preview.setImageBitmap(annotated)
                    count.text = hits.size.toString()
                    val best = hits.maxOfOrNull { it.confidence }
                    confidence.text = "اطمینان بالاترین تشخیص: " +
                        (best?.let { "${(it * 100).toInt()}%" } ?: "—")
                    if (hits.isNotEmpty()) {
                        lastSeenAt = System.currentTimeMillis()
                        lastSeen.text = "آخرین مشاهده: " +
                            SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(lastSeenAt))
                    }
                    status.text = if (hits.isEmpty()) "در این فریم شخصی شناسایی نشد؛ تصویر بعدی بررسی می‌شود."
                        else "${hits.size} شخصیت شبیه انسان در تصویر پیدا شد."
                    if (hits.size > lastCount && soundEnabled) {
                        tone?.startTone(ToneGenerator.TONE_PROP_BEEP, 160)
                    }
                    lastCount = hits.size
                }
            } catch (e: Exception) {
                runOnUiThread {
                    status.text = "مدل تشخیص اجرا نشد: ${e.message ?: "خطای نامشخص"}"
                }
            } finally {
                busy.set(false)
            }
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    @Deprecated("MediaProjection consent result")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == requestCapture && resultCode == RESULT_OK && data != null) {
            val service = Intent(this, CaptureService::class.java).apply {
                putExtra("resultCode", resultCode)
                putExtra("resultData", data)
            }
            try {
                startForegroundService(service)
                if (android.provider.Settings.canDrawOverlays(this)) {
                    if (android.os.Build.VERSION.SDK_INT >= 26) {
                        startForegroundService(Intent(this, OverlayService::class.java))
                    } else {
                        startService(Intent(this, OverlayService::class.java))
                    }
                    getPreferences(MODE_PRIVATE).edit().putBoolean("lord_overlay_enabled", true).apply()
                    status.text = "ثبت تصویر و کادر شناور فعال شد؛ حالا وارد کالاف شو."
                } else {
                    status.text = "ثبت تصویر روشن شد؛ برای دیدن کادر روی بازی، اجازهٔ پنل شناور را فعال کن."
                }
            } catch (e: Exception) {
                status.text = "شروع ثبت تصویر ناموفق بود: ${e.message ?: "خطای اندروید"}"
            }
        } else if (requestCode == requestCapture) {
            status.text = "اجازهٔ مشاهدهٔ صفحه داده نشد."
        }
    }

    override fun onResume() {
        super.onResume()
        ui.removeCallbacks(poll)
        ui.post(poll)
    }

    override fun onPause() {
        ui.removeCallbacks(poll)
        super.onPause()
    }

    override fun onDestroy() {
        ui.removeCallbacks(poll)
        worker.execute { try { vision?.close() } catch (_: Exception) {} }
        worker.shutdown()
        tone?.release()
        super.onDestroy()
    }
}
