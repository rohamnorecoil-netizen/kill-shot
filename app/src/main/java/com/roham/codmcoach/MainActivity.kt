package com.roham.codmcoach

import android.Manifest
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjectionManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.BatteryManager
import android.os.Bundle
import android.provider.Settings
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.HapticFeedbackConstants
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.util.Locale

class MainActivity : Activity(), TextToSpeech.OnInitListener {
    private val requestCapture = 7001
    private val requestAudio = 7002
    private val uiHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var autoSpeak = true
    private var isListening = false
    private var speechRate = 1.0f
    private var selectedMode = "مولتی‌پلیر"
    private var rankAccent = Color.rgb(181, 255, 66)
    private var rankPanel = Color.rgb(19, 28, 27)
    private var sessionRunning = false
    private var sessionStartedAt = 0L
    private var accumulatedSessionMs = 0L
    private var lastPreviewModified = 0L
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private lateinit var status: TextView
    private lateinit var transcript: TextView
    private lateinit var listenButton: Button
    private lateinit var speakSwitch: Switch
    private lateinit var modeSpinner: Spinner
    private lateinit var sessionButton: Button
    private lateinit var timerText: TextView
    private lateinit var deviceText: TextView
    private lateinit var frameStatus: TextView
    private lateinit var framePreview: ImageView

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            updateDeviceStatus(intent)
        }
    }

    private val refreshUi = object : Runnable {
        override fun run() {
            refreshFramePreview()
            updateSessionTimer()
            updateDeviceStatus()
            uiHandler.postDelayed(this, 1500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(8))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(4, 7, 13), Color.rgb(10, 17, 25), Color.rgb(5, 8, 15)))
        }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(7), dp(4), dp(12))
        }
        fun miniOrb(textValue: String): TextView = TextView(this).apply {
            text = textValue
            gravity = Gravity.CENTER
            textSize = 17f
            setTextColor(rankAccent)
            background = GradientDrawable().apply {
                setColor(Color.rgb(24, 17, 43))
                shape = GradientDrawable.OVAL
                setStroke(dp(1), rankAccent)
            }
        }
        val profileOrb = miniOrb("R")
        val brand = TextView(this).apply {
            text = "LORD"
            textSize = 19f
            letterSpacing = 0.16f
            gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
            setTextColor(Color.rgb(211, 157, 255))
            setShadowLayer(dp(12).toFloat(), 0f, 0f, Color.rgb(135, 35, 255))
        }
        val topTag = miniOrb("✥")
        topTag.textSize = 21f
        top.addView(profileOrb, LinearLayout.LayoutParams(dp(42), dp(42)).apply { rightMargin = dp(12) })
        top.addView(TextView(this).apply {
            text = "♧"
            textSize = 20f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(140, 132, 166))
        }, LinearLayout.LayoutParams(dp(34), dp(42)).apply { weight = 0f })
        top.addView(brand, LinearLayout.LayoutParams(0, dp(44), 1f))
        top.addView(topTag, LinearLayout.LayoutParams(dp(44), dp(44)))

        val scroller = android.widget.ScrollView(this).apply { isFillViewport = true }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(2), dp(2), dp(2), dp(14))
        }
        scroller.addView(content, android.view.ViewGroup.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        fun page(): LinearLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(2), dp(4), dp(2), dp(10))
        }
        fun card(): LinearLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(14), dp(15), dp(14))
            background = roundedPanel()
            elevation = dp(3).toFloat()
        }
        fun gap(parent: LinearLayout, height: Int = 12) {
            parent.addView(View(this), LinearLayout.LayoutParams(1, dp(height)))
        }
        fun heading(parent: LinearLayout, text: String) {
            parent.addView(sectionTitle(text))
        }
        fun addCard(parent: LinearLayout, card: LinearLayout) {
            parent.addView(card, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) })
        }

        val homePage = page()
        val coachPage = page()
        val toolsPage = page()
        val settingsPage = page()
        val rankPage = page()
        var navigate: (Int) -> Unit = { }

        val title = TextView(this).apply {
            text = "L O R D\nTACTICAL COMMAND CENTER"
            textSize = 27f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(238, 248, 255))
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
            letterSpacing = 0.055f
            setPadding(dp(12), dp(24), dp(12), dp(24))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(16, 36, 48), Color.rgb(18, 19, 34), Color.rgb(20, 36, 31))).apply {
                cornerRadius = dp(24).toFloat()
                setStroke(dp(1), rankAccent)
            }
            elevation = dp(7).toFloat()
        }
        status = label("SYSTEM READY  •  مربی آماده است")
        status.textSize = 14f
        status.setPadding(dp(12), dp(12), dp(12), dp(12))
        status.background = roundedPanel()
        deviceText = label("وضعیت دستگاه: در حال بررسی…")
        timerText = label("زمان جلسه: 00:00:00")
        sessionButton = actionButton("▶  شروع تایمر جلسه")

        val rankSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("🟢 Rookie", "🔵 Veteran", "🟣 Elite", "🟡 Pro", "💎 Master", "🔴 Grandmaster", "👑 Legendary"))
            setSelection(getPreferences(MODE_PRIVATE).getInt("lord_rank_theme", 0).coerceIn(0, 6))
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    getPreferences(MODE_PRIVATE).edit().putInt("lord_rank_theme", position).apply()
                    applyRankTheme(root, content, title, position)
                    topTag.setTextColor(rankAccent)
                    topTag.background = GradientDrawable().apply {
                        setColor(rankPanel); cornerRadius = dp(20).toFloat(); setStroke(dp(1), rankAccent)
                    }
                }
                override fun onNothingSelected(parent: AdapterView<*>?) {}
            }
        }

        val overlayButton = actionButton("◉  فعال‌سازی پنل شناور")
        val startCapture = actionButton("▣  شروع مشاهده صفحه بازی")
        val featureSettingsButton = actionButton("⚙  مدیریت قابلیت‌ها و رادار")
        val stopCapture = actionButton("■  توقف مشاهده صفحه")
        frameStatus = label("تصویر محلی: هنوز فریمی دریافت نشده است")
        framePreview = ImageView(this).apply {
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.rgb(12, 19, 29))
            contentDescription = "پیش‌نمایش آخرین فریم ثبت‌شده از صفحه"
        }

        modeSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("مولتی‌پلیر", "بتل رویال", "رنج تمرین"))
            setSelection(0)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    selectedMode = listOf("مولتی‌پلیر", "بتل رویال", "رنج تمرین").getOrElse(position) { "مولتی‌پلیر" }
                    status.text = "حالت مربی: $selectedMode"
                }
                override fun onNothingSelected(parent: AdapterView<*>?) {}
            }
        }

        speakSwitch = Switch(this).apply {
            text = "پخش پاسخ‌ها با صدای فارسی"
            setTextColor(Color.WHITE)
            isChecked = getPreferences(MODE_PRIVATE).getBoolean("overlay_voice_enabled", true)
            setPadding(dp(4), dp(10), dp(4), dp(10))
            setOnCheckedChangeListener { _, checked ->
                autoSpeak = checked
                getPreferences(MODE_PRIVATE).edit().putBoolean("overlay_voice_enabled", checked).apply()
                if (!checked) tts?.stop()
            }
        }
        val speedLabel = label("سرعت صدای مربی: ۱٫۰۰×")
        val speedBar = SeekBar(this).apply {
            max = 100
            progress = 50
            progressTintList = ColorStateList.valueOf(rankAccent)
            thumbTintList = ColorStateList.valueOf(rankAccent)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    speechRate = 0.65f + (progress / 100f) * 0.70f
                    speedLabel.text = "سرعت صدای مربی: " + String.format(Locale.US, "%.2f", speechRate) + "×"
                    if (ttsReady) tts?.setSpeechRate(speechRate)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }

        listenButton = actionButton("🎙  برای صحبت لمس کن و نگه‌دار")
        listenButton.setOnTouchListener { view, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    listenButton.text = "🎙  دارم گوش می‌دهم…"
                    beginVoiceInput(); true
                }
                MotionEvent.ACTION_UP -> { speechRecognizer?.stopListening(); listenButton.text = "🎙  برای صحبت لمس کن و نگه‌دار"; true }
                MotionEvent.ACTION_CANCEL -> {
                    speechRecognizer?.cancel(); isListening = false
                    listenButton.text = "🎙  برای صحبت لمس کن و نگه‌دار"
                    status.text = "گفتار لغو شد."; true
                }
                else -> true
            }
        }
        val stopVoice = actionButton("قطع صدای مربی")
        val clear = actionButton("پاک‌کردن تاریخچه گفت‌وگو")
        transcript = label("گفت‌وگو اینجا نمایش داده می‌شود.")
        transcript.textSize = 14f
        transcript.setPadding(dp(12), dp(14), dp(12), dp(14))
        transcript.background = roundedPanel()
        transcript.text = getPreferences(MODE_PRIVATE).getString("conversation_history",
            "گفت‌وگو اینجا نمایش داده می‌شود.") ?: ""

        // HOME — neon gaming landing screen inspired by the supplied reference
        val hero = card().apply {
            setPadding(dp(18), dp(22), dp(18), dp(22))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(29, 10, 52), Color.rgb(13, 12, 31), Color.rgb(10, 13, 25))).apply {
                cornerRadius = dp(25).toFloat()
                setStroke(dp(1), Color.rgb(116, 42, 220))
            }
            elevation = dp(9).toFloat()
            addView(TextView(this@MainActivity).apply {
                text = "◉"
                textSize = 54f
                gravity = Gravity.CENTER
                setTextColor(Color.rgb(192, 106, 255))
                setShadowLayer(dp(18).toFloat(), 0f, 0f, Color.rgb(140, 35, 255))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.rgb(22, 12, 43))
                    setStroke(dp(2), Color.rgb(117, 42, 225))
                }
            }, LinearLayout.LayoutParams(dp(104), dp(104)).apply { gravity = Gravity.CENTER })
            gap(this, 12)
            addView(TextView(this@MainActivity).apply {
                text = "LORD"
                textSize = 38f
                gravity = Gravity.CENTER
                letterSpacing = 0.12f
                typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
                setTextColor(Color.rgb(204, 139, 255))
                setShadowLayer(dp(15).toFloat(), 0f, 0f, Color.rgb(130, 25, 255))
            })
            addView(TextView(this@MainActivity).apply {
                text = "TACTICAL  /  COMMAND"
                textSize = 11f
                gravity = Gravity.CENTER
                letterSpacing = 0.18f
                setTextColor(Color.rgb(95, 220, 245))
            })
            gap(this, 9)
            addView(label("رقابت کن؛ مهارتت را ارتقا بده.").apply { gravity = Gravity.CENTER; textSize = 15f })
            gap(this, 12)
            addView(actionButton("مشاهده مرکز مسابقات  ↗").apply {
                setOnClickListener { navigate(3) }
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(52)))
        }
        addCard(homePage, hero)
        val quickTitle = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(sectionTitle("دسترسی سریع"))
        }
        homePage.addView(quickTitle)
        val quickRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun quickTile(icon: String, caption: String, target: Int): LinearLayout =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(5), dp(13), dp(5), dp(13))
                background = GradientDrawable().apply {
                    setColor(Color.rgb(19, 17, 33))
                    cornerRadius = dp(17).toFloat()
                    setStroke(dp(1), Color.rgb(53, 43, 76))
                }
                addView(TextView(this@MainActivity).apply {
                    text = icon; textSize = 25f; gravity = Gravity.CENTER
                    setTextColor(Color.rgb(158, 75, 255))
                    setShadowLayer(dp(8).toFloat(), 0f, 0f, Color.rgb(130, 40, 255))
                })
                addView(TextView(this@MainActivity).apply {
                    text = caption; textSize = 11f; gravity = Gravity.CENTER
                    setTextColor(Color.rgb(230, 225, 242))
                })
                setOnClickListener { navigate(target) }
            }
        listOf(
            quickTile("♛", "رتبه‌ها", 1),
            quickTile("◎", "بتل رویال", 2),
            quickTile("⚔", "تیم‌ها", 2),
            quickTile("🏆", "مسابقات", 3)
        ).forEach { tile ->
            quickRow.addView(tile, LinearLayout.LayoutParams(0, dp(91), 1f).apply {
                leftMargin = dp(3); rightMargin = dp(3)
            })
        }
        homePage.addView(quickRow)
        heading(homePage, "مسابقات و تمرین")
        addCard(homePage, card().apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(8, 52, 72), Color.rgb(19, 13, 38))).apply {
                cornerRadius = dp(22).toFloat()
                setStroke(dp(1), Color.rgb(122, 38, 207))
            }
            addView(label("LORD TRAINING ARENA").apply {
                textSize = 20f
                typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
                setTextColor(Color.rgb(55, 231, 248))
            })
            addView(label("فضای تمرین و آماده‌سازی مسابقه").apply { textSize = 13f })
            addView(timerText)
            addView(sessionButton)
        })
        heading(homePage, "وضعیت سیستم")
        addCard(homePage, card().apply {
            addView(status)
            addView(deviceText)
        })

        // COACH
        heading(coachPage, "مرکز کنترل مربی")
        addCard(coachPage, card().apply {
            addView(label("حالت مسابقه"))
            addView(modeSpinner)
            gap(this, 8)
            addView(overlayButton)
            gap(this, 8)
            addView(startCapture)
            gap(this, 8)
            addView(stopCapture)
            gap(this, 8)
            addView(frameStatus)
            addView(framePreview, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(210)))
        })
        addCard(coachPage, card().apply {
            addView(label("مکالمه صوتی"))
            addView(listenButton)
            gap(this, 8)
            addView(stopVoice)
        })

        // TOOLS
        heading(toolsPage, "آرشیو و ابزارهای تاکتیکی")
        addCard(toolsPage, card().apply {
            addView(actionButton("🛡  راهنمای پوشش و جابه‌جایی").apply {
                setOnClickListener { respond("راهنمای پوشش", tacticalAdvice("cover")) }
            })
            gap(this, 8)
            addView(actionButton("🧭  راهنمای چرخش و جای‌گیری").apply {
                setOnClickListener { respond("راهنمای چرخش", tacticalAdvice("rotate")) }
            })
            gap(this, 8)
            addView(actionButton("👥  هماهنگی با هم‌تیمی").apply {
                setOnClickListener { respond("هماهنگی تیم", tacticalAdvice("team")) }
            })
            gap(this, 8)
            addView(actionButton("🎯  تمرین نشانه‌گیری").apply {
                setOnClickListener { respond("تمرین نشانه‌گیری", tacticalAdvice("aim")) }
            })
        })
        heading(toolsPage, "تاریخچه گفت‌وگو")
        addCard(toolsPage, card().apply {
            addView(clear)
            gap(this, 8)
            addView(transcript)
        })

        // SETTINGS
        heading(settingsPage, "تنظیمات و شخصی‌سازی")
        addCard(settingsPage, card().apply {
            addView(label("شخصی‌سازی LORD"))
            addView(label("رتبه و رنگ پوسته را از بخش رتبه‌بندی تغییر بده."))
        })
        addCard(settingsPage, card().apply {
            addView(label("تنظیمات صدا"))
            addView(speakSwitch)
            addView(speedLabel)
            addView(speedBar)
        })
        addCard(settingsPage, card().apply {
            addView(label("مدیریت قابلیت‌ها"))
            addView(featureSettingsButton)
        })

        // Rank page uses the saved rank palette and session data
        heading(rankPage, "رتبه‌بندی LORD")
        addCard(rankPage, card().apply {
            addView(label("رتبه فعلی"))
            addView(rankSpinner)
            addView(label("پوسته رتبه‌ای با انتخاب تو تغییر می‌کند."))
        })
        addCard(rankPage, card().apply {
            addView(label("آمار و پیشرفت"))
            addView(label("مدت جلسه و وضعیت دستگاه در داشبورد خانه نمایش داده می‌شود."))
        })

        content.addView(homePage)
        content.addView(coachPage)
        content.addView(toolsPage)
        content.addView(settingsPage)
        content.addView(rankPage)
        coachPage.visibility = View.GONE
        toolsPage.visibility = View.GONE
        settingsPage.visibility = View.GONE
        rankPage.visibility = View.GONE

        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(3), dp(7), dp(3), dp(7))
            background = GradientDrawable().apply {
                setColor(Color.rgb(12, 10, 23))
                setStroke(dp(1), Color.rgb(51, 35, 75))
            }
        }
        val navButtons = mutableListOf<TextView>()
        val navLabels = listOf("♙\nپروفایل", "▥\nرتبه‌بندی", "♧\nتیم‌ها", "♜\nمسابقات", "⌂\nخانه")
        fun selectTab(index: Int) {
            homePage.visibility = if (index == 4) View.VISIBLE else View.GONE
            coachPage.visibility = if (index == 2) View.VISIBLE else View.GONE
            toolsPage.visibility = if (index == 3) View.VISIBLE else View.GONE
            settingsPage.visibility = if (index == 0) View.VISIBLE else View.GONE
            rankPage.visibility = if (index == 1) View.VISIBLE else View.GONE
            navButtons.forEachIndexed { i, button ->
                val selected = i == index
                button.setTextColor(if (selected) Color.rgb(45, 230, 255) else Color.rgb(130, 124, 151))
                button.setShadowLayer(if (selected) dp(12).toFloat() else 0f, 0f, 0f,
                    if (selected) Color.rgb(0, 205, 255) else Color.TRANSPARENT)
                button.background = GradientDrawable().apply {
                    setColor(if (selected) Color.rgb(16, 31, 47) else Color.TRANSPARENT)
                    cornerRadius = dp(14).toFloat()
                    if (selected) setStroke(dp(1), Color.rgb(38, 176, 215))
                }
            }
            scroller.smoothScrollTo(0, 0)
        }
        navigate = { index -> selectTab(index) }
        navLabels.forEachIndexed { index, text ->
            val button = TextView(this).apply {
                this.text = text
                textSize = 10f
                gravity = Gravity.CENTER
                setPadding(dp(1), dp(7), dp(1), dp(7))
                setTextColor(Color.rgb(130, 124, 151))
                setOnClickListener { selectTab(index) }
            }
            navButtons.add(button)
            nav.addView(button, LinearLayout.LayoutParams(0, dp(57), 1f).apply {
                leftMargin = dp(2); rightMargin = dp(2)
            })
        }

        root.addView(top)
        root.addView(scroller, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(nav)
        setContentView(root)
        applyRankTheme(root, content, title, getPreferences(MODE_PRIVATE)
            .getInt("lord_rank_theme", 0).coerceIn(0, 6))
        selectTab(4)

        featureSettingsButton.setOnClickListener {
            startActivity(Intent(this, FeatureSettingsActivity::class.java))
        }
        overlayButton.setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    android.net.Uri.parse("package:$packageName")))
                Toast.makeText(this, "اجازه نمایش روی برنامه‌های دیگر را فعال کن و برگرد.", Toast.LENGTH_LONG).show()
            } else {
                if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(Intent(this, OverlayService::class.java)) else startService(Intent(this, OverlayService::class.java))
                Toast.makeText(this, "پنل شناور فعال شد.", Toast.LENGTH_SHORT).show()
            }
        }
        startCapture.setOnClickListener {
            val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            startActivityForResult(manager.createScreenCaptureIntent(), requestCapture)
        }
        stopCapture.setOnClickListener {
            stopService(Intent(this, CaptureService::class.java))
            status.text = "وضعیت: مشاهده صفحه متوقف شد."
            frameStatus.text = "ضبط صفحه متوقف شد؛ فریم قبلی روی گوشی باقی می‌ماند."
        }
        sessionButton.setOnClickListener { toggleSession() }
        stopVoice.setOnClickListener { tts?.stop(); status.text = "صدای مربی قطع شد." }
        clear.setOnClickListener {
            transcript.text = "گفت‌وگو پاک شد."
            getPreferences(MODE_PRIVATE).edit().remove("conversation_history").apply()
        }

        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            listenButton.isEnabled = false
            status.text = "سرویس تشخیص گفتار روی این دستگاه در دسترس نیست."
        }
        updateDeviceStatus()
    }

    private fun showPage(index: Int, home: View, coach: View, tools: View, settings: View, container: LinearLayout) {
        home.visibility = if (index == 0) View.VISIBLE else View.GONE
        coach.visibility = if (index == 1) View.VISIBLE else View.GONE
        tools.visibility = if (index == 2) View.VISIBLE else View.GONE
        settings.visibility = if (index == 3) View.VISIBLE else View.GONE
        container.requestLayout()
    }

    private fun sectionTitle(text: String): TextView = TextView(this).apply {
        this.text = "✦  $text"
        tag = "lordSection"
        textSize = 17f
        setTextColor(rankAccent)
        typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
        setPadding(dp(6), dp(18), dp(6), dp(8))
    }

    private fun label(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 14f
        setTextColor(Color.rgb(232, 238, 248))
        setPadding(dp(4), dp(8), dp(4), dp(8))
    }

    private fun actionButton(textValue: String): Button = Button(this).apply {
        text = textValue
        isAllCaps = false
        textSize = 14f
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        setTextColor(Color.WHITE)
        backgroundTintList = null
        background = rankButtonDrawable()
        elevation = dp(3).toFloat()
        setPadding(dp(10), dp(9), dp(10), dp(9))
    }

    private fun rankButtonDrawable() = GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        intArrayOf(Color.rgb(29, 39, 43), rankPanel)
    ).apply {
        cornerRadius = dp(15).toFloat()
        setStroke(dp(1), rankAccent)
    }

    private fun applyRankTheme(root: LinearLayout, content: LinearLayout, title: TextView, rank: Int) {
        val palettes = listOf(
            intArrayOf(Color.rgb(160, 190, 130), Color.rgb(125, 145, 110), Color.rgb(30, 34, 28)),
            intArrayOf(Color.rgb(80, 190, 255), Color.rgb(55, 125, 210), Color.rgb(17, 29, 43)),
            intArrayOf(Color.rgb(183, 115, 255), Color.rgb(105, 75, 220), Color.rgb(29, 20, 45)),
            intArrayOf(Color.rgb(255, 202, 75), Color.rgb(230, 135, 45), Color.rgb(42, 30, 18)),
            intArrayOf(Color.rgb(105, 225, 255), Color.rgb(90, 150, 255), Color.rgb(15, 30, 48)),
            intArrayOf(Color.rgb(255, 90, 115), Color.rgb(205, 55, 105), Color.rgb(42, 18, 30)),
            intArrayOf(Color.rgb(255, 225, 125), Color.rgb(180, 125, 255), Color.rgb(34, 23, 48))
        )
        val palette = palettes[rank.coerceIn(0, palettes.lastIndex)]
        rankAccent = palette[0]
        rankPanel = palette[2]
        root.background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.rgb(5, 7, 12), rankPanel, Color.rgb(6, 8, 14))
        )
        title.background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(rankPanel, Color.rgb(12, 17, 25))
        ).apply {
            cornerRadius = dp(22).toFloat()
            setStroke(dp(1), rankAccent)
        }
        fun recolor(view: View) {
            when (view) {
                is Button -> {
                    view.backgroundTintList = null
                    view.background = rankButtonDrawable()
                    view.setTextColor(Color.WHITE)
                }
                is TextView -> if (view.tag == "lordSection") view.setTextColor(rankAccent)
                is Spinner -> view.background = GradientDrawable().apply {
                    setColor(rankPanel)
                    cornerRadius = dp(12).toFloat()
                    setStroke(dp(1), rankAccent)
                }
                is Switch -> view.thumbTintList = ColorStateList.valueOf(rankAccent)
            }
            if (view is android.view.ViewGroup) {
                for (i in 0 until view.childCount) recolor(view.getChildAt(i))
            }
        }
        recolor(content)

    }

    private fun roundedPanel() = GradientDrawable().apply {
        setColor(rankPanel)
        cornerRadius = dp(16).toFloat()
        setStroke(dp(1), rankAccent)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onInit(result: Int) {
        if (result == TextToSpeech.SUCCESS) {
            val languageResult = tts?.setLanguage(Locale("fa", "IR")) ?: TextToSpeech.LANG_NOT_SUPPORTED
            ttsReady = languageResult >= TextToSpeech.LANG_AVAILABLE
            tts?.setSpeechRate(speechRate)
            if (!ttsReady) {
                status.text = "موتور گفتار فارسی نصب نیست؛ زبان فارسی را در تنظیمات TTS فعال کن."
            }
        }
    }

    private fun beginVoiceInput() {
        if (isListening) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), requestAudio)
            status.text = "برای فعال‌کردن میکروفون، اجازهٔ ضبط صدا لازم است."
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            status.text = "سرویس تشخیص گفتار پیدا نشد."
            return
        }
        speechRecognizer?.destroy()
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).also { recognizer ->
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    isListening = true
                    status.text = "گوش می‌دهم؛ برای پایان صحبت انگشتت را بردار."
                }
                override fun onBeginningOfSpeech() { status.text = "صدایت دریافت شد…" }
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() { status.text = "در حال تبدیل گفتار به متن…" }
                override fun onError(error: Int) {
                    isListening = false
                    listenButton.text = "🎙 برای صحبت، لمس کن و نگه‌دار"
                    status.text = when (error) {
                        SpeechRecognizer.ERROR_AUDIO -> "خطای میکروفون؛ دسترسی صوتی را بررسی کن."
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "تشخیص گفتار به اینترنت یا سرویس گفتار دسترسی ندارد."
                        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "گفتاری تشخیص داده نشد؛ دوباره امتحان کن."
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "اجازهٔ میکروفون داده نشده است."
                        else -> "دریافت گفتار ناموفق بود؛ دوباره تلاش کن. کد: $error"
                    }
                }
                override fun onResults(results: Bundle?) {
                    isListening = false
                    listenButton.text = "🎙 برای صحبت، لمس کن و نگه‌دار"
                    val heard = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    if (heard.isNotBlank()) handleVoice(heard) else status.text = "صدایی تشخیص داده نشد."
                }
                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    if (!partial.isNullOrBlank()) status.text = "شنیدم: ${partial.take(65)}"
                }
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fa-IR")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "fa-IR")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(RecognizerIntent.EXTRA_PROMPT, "با مربی صحبت کن")
            }
            try {
                recognizer.startListening(intent)
            } catch (e: Exception) {
                isListening = false
                status.text = "شروع میکروفون ناموفق بود: ${e.message ?: "خطای ناشناخته"}"
            }
        }
    }

    private fun handleVoice(heard: String) {
        val command = heard.lowercase(Locale("fa"))
            .replace('ي', 'ی')
            .replace('ك', 'ک')
            .trim()
        val answer = when {
            command.contains("سلام") -> "سلام! مربی آماده است. از راهنمای سریع استفاده کن یا یکی از فرمان‌های صوتی را بگو."
            command.contains("کمک") || command.contains("چه کار") -> "می‌توانی وضعیت، باتری، اینترنت، شروع جلسه، پایان جلسه، حالت بتل رویال، راهنمای پوشش یا هماهنگی تیم را بپرسی."
            command.contains("وضعیت") -> currentStatusSummary()
            command.contains("باتری") -> batterySummary()
            command.contains("اینترنت") || command.contains("شبکه") -> networkSummary()
            command.contains("شروع جلسه") -> {
                if (!sessionRunning) toggleSession()
                "تایمر جلسه شروع شد."
            }
            command.contains("پایان جلسه") || command.contains("توقف جلسه") -> {
                if (sessionRunning) toggleSession()
                "تایمر جلسه متوقف شد."
            }
            command.contains("بتل رویال") || command.contains("بتل") -> {
                modeSpinner.setSelection(1)
                "حالت مربی روی بتل رویال تنظیم شد."
            }
            command.contains("مولتی") || command.contains("چندنفره") -> {
                modeSpinner.setSelection(0)
                "حالت مربی روی مولتی‌پلیر تنظیم شد."
            }
            command.contains("تمرین") || command.contains("رنج") -> {
                modeSpinner.setSelection(2)
                "حالت مربی روی رنج تمرین تنظیم شد."
            }
            command.contains("کاور") || command.contains("پوشش") -> tacticalAdvice("cover")
            command.contains("چرخش") || command.contains("جابه") || command.contains("جایگیری") -> tacticalAdvice("rotate")
            command.contains("تیم") || command.contains("هم‌تیمی") -> tacticalAdvice("team")
            command.contains("نشانه") || command.contains("ایم") -> tacticalAdvice("aim")
            command.contains("ساکت") || command.contains("قطع صدا") -> {
                tts?.stop()
                "صدای مربی قطع شد."
            }
            command.contains("توقف مشاهده") || command.contains("قطع مشاهده") -> {
                stopService(Intent(this, CaptureService::class.java))
                "مشاهدهٔ صفحه متوقف شد."
            }
            command.contains("آخرین تصویر") || command.contains("فریم") -> latestFrameSummary()
            else -> "حرفت را شنیدم: «$heard». فرمان‌های محلی را می‌توانم اجرا کنم؛ پاسخ هوشمند مبتنی بر تحلیل تصویر هنوز به سرور AI متصل نشده است."
        }
        respond(heard, answer)
    }

    private fun tacticalAdvice(topic: String): String {
        val mode = selectedMode
        return when (topic) {
            "cover" -> if (mode == "بتل رویال") {
                "در بتل رویال، مسیر حرکت را از پوششی به پوشش بعدی انتخاب کن و از دویدن طولانی در فضای باز پرهیز کن."
            } else {
                "در مولتی‌پلیر، قبل از عبور از مسیر باز، گوشه‌ها را بررسی کن و بعد از درگیری جای خودت را عوض کن."
            }
            "rotate" -> if (mode == "بتل رویال") {
                "برای چرخش، مسیر امن‌تر و زمان رسیدن به محدوده را در نظر بگیر؛ بی‌دلیل وسط منطقهٔ باز نمان."
            } else {
                "برای جابه‌جایی، مسیرهای پرتردد را با احتیاط رد کن و بعد از هر درگیری از یک زاویهٔ تکراری استفاده نکن."
            }
            "team" -> "موقعیت، جهت خطر و نیازت را کوتاه و دقیق اعلام کن؛ با هم‌تیمی‌ها یک مسیر مشترک انتخاب کن."
            else -> "در تمرین، روی دنبال‌کردن هدف، کنترل حرکت و شلیک‌های کوتاه تمرکز کن؛ تنظیمات را یکی‌یکی تغییر بده."
        }
    }

    private fun respond(userText: String, answer: String) {
        val old = transcript.text.toString()
        val entry = if (old == "گفت‌وگو اینجا نمایش داده می‌شود." || old == "گفت‌وگو پاک شد.") {
            "تو: $userText\nمربی: $answer"
        } else {
            "$old\n\nتو: $userText\nمربی: $answer"
        }
        transcript.text = entry.takeLast(9000)
        getPreferences(MODE_PRIVATE).edit().putString("conversation_history", transcript.text.toString()).apply()
        status.text = "پاسخ آماده است · حالت $selectedMode"
        autoSpeak = getPreferences(MODE_PRIVATE).getBoolean("overlay_voice_enabled", autoSpeak)
        if (autoSpeak) speak(answer)
    }

    private fun speak(text: String) {
        if (getPreferences(MODE_PRIVATE).getBoolean("overlay_voice_enabled", autoSpeak)) autoSpeak = true
        if (ttsReady) {
            tts?.setSpeechRate(speechRate)
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "coach_reply")
        } else {
            status.text = "صدای فارسی آماده نیست؛ تنظیمات موتور تبدیل متن به گفتار را بررسی کن."
        }
    }

    private fun toggleSession() {
        if (!sessionRunning) {
            sessionStartedAt = SystemClock.elapsedRealtime()
            sessionRunning = true
            sessionButton.text = "پایان تایمر جلسه"
            status.text = "تایمر جلسه شروع شد."
        } else {
            accumulatedSessionMs += SystemClock.elapsedRealtime() - sessionStartedAt
            sessionRunning = false
            sessionButton.text = "شروع تایمر جلسه"
            status.text = "تایمر جلسه متوقف شد."
        }
        updateSessionTimer()
    }

    private fun updateSessionTimer() {
        val total = accumulatedSessionMs + if (sessionRunning) SystemClock.elapsedRealtime() - sessionStartedAt else 0L
        val seconds = total / 1000
        timerText.text = String.format(Locale.US, "زمان جلسه: %02d:%02d:%02d", seconds / 3600, (seconds / 60) % 60, seconds % 60)
    }

    private fun refreshFramePreview() {
        val file = File(cacheDir, "latest_game_frame.jpg")
        if (!file.exists() || file.length() <= 0L) return
        if (file.lastModified() == lastPreviewModified) return
        lastPreviewModified = file.lastModified()
        val bitmap = BitmapFactory.decodeFile(file.absolutePath)
        if (bitmap != null) {
            framePreview.setImageBitmap(bitmap)
            val stamp = java.text.SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(java.util.Date(file.lastModified()))
            frameStatus.text = "آخرین فریم محلی: $stamp · ${file.length() / 1024} KB"
        }
    }

    private fun updateDeviceStatus(batteryIntent: Intent? = null) {
        val intent = batteryIntent ?: registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val percent = if (level >= 0 && scale > 0) (level * 100 / scale) else -1
        val temp = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
        val statusCode = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = statusCode == BatteryManager.BATTERY_STATUS_CHARGING || statusCode == BatteryManager.BATTERY_STATUS_FULL
        val battery = if (percent >= 0) "باتری $percent%${if (charging) " · در حال شارژ" else ""}" else "باتری نامشخص"
        val temperature = if (temp > 0) " · دمای باتری ${String.format(Locale.US, "%.1f", temp / 10f)}°C" else ""
        deviceText.text = "$battery$temperature\n${networkSummary()}"
        if (percent in 0..15 && !charging) status.text = "باتری کم است؛ برای ادامهٔ جلسه شارژ را بررسی کن."
    }

    private fun networkSummary(): String {
        val cm = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return "شبکه: قطع"
        val caps = cm.getNetworkCapabilities(network) ?: return "شبکه: نامشخص"
        val kind = when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi‑Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "دادهٔ موبایل"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "اترنت"
            else -> "شبکهٔ دیگر"
        }
        val internet = if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) " · اینترنت در دسترس" else " · بدون اینترنت"
        val validated = if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) " · اتصال تأییدشده" else ""
        return "شبکه: $kind$internet$validated"
    }

    private fun batterySummary(): String {
        val text = deviceText.text.toString().lineSequence().firstOrNull().orEmpty()
        return if (text.isBlank()) "اطلاعات باتری در دسترس نیست." else text
    }

    private fun currentStatusSummary(): String {
        val capture = if (File(cacheDir, "latest_game_frame.jpg").exists()) "فریم محلی دریافت شده" else "هنوز فریمی دریافت نشده"
        val session = if (sessionRunning) "تایمر جلسه روشن است" else "تایمر جلسه خاموش است"
        return "حالت $selectedMode؛ $session؛ $capture. اتصال تحلیل هوشمند آنلاین هنوز فعال نیست."
    }

    private fun latestFrameSummary(): String {
        val file = File(cacheDir, "latest_game_frame.jpg")
        if (!file.exists()) return "هنوز فریمی از صفحه دریافت نشده؛ ابتدا مشاهدهٔ صفحه را روشن کن."
        val stamp = java.text.SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(java.util.Date(file.lastModified()))
        return "آخرین فریم محلی در ساعت $stamp ذخیره شده است. این تصویر هنوز توسط هوش مصنوعی تحلیل نمی‌شود."
    }

    private fun registerNetworkMonitor() {
        val cm = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
        if (networkCallback != null) return
        networkCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { runOnUiThread { updateDeviceStatus() } }
            override fun onLost(network: Network) { runOnUiThread { updateDeviceStatus() } }
            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                runOnUiThread { updateDeviceStatus() }
            }
        }
        try {
            cm.registerDefaultNetworkCallback(networkCallback!!)
        } catch (_: Exception) {
            networkCallback = null
        }
    }

    override fun onResume() {
        super.onResume()
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(batteryReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        else @Suppress("DEPRECATION") registerReceiver(batteryReceiver, filter)
        registerNetworkMonitor()
        uiHandler.removeCallbacks(refreshUi)
        uiHandler.post(refreshUi)
    }

    override fun onPause() {
        uiHandler.removeCallbacks(refreshUi)
        try { unregisterReceiver(batteryReceiver) } catch (_: Exception) {}
        super.onPause()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == requestAudio && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            beginVoiceInput()
        } else if (requestCode == requestAudio) {
            status.text = "برای گفت‌وگوی صوتی باید اجازهٔ میکروفون را بدهی."
        }
    }

    @Deprecated("Deprecated by Android but retained for broad device compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == requestCapture && resultCode == RESULT_OK && data != null) {
            val service = Intent(this, CaptureService::class.java).apply {
                putExtra("resultCode", resultCode)
                putExtra("resultData", data)
            }
            try {
                startForegroundService(service)
                status.text = "ضبط صفحه شروع شد؛ فریم‌ها فقط روی گوشی ذخیره می‌شوند."
            } catch (e: Exception) {
                status.text = "شروع ضبط صفحه ناموفق بود: ${e.message ?: "خطای اندروید"}"
            }
        } else if (requestCode == requestCapture) {
            status.text = "اجازهٔ مشاهدهٔ صفحه داده نشد."
        }
    }

    override fun onDestroy() {
        uiHandler.removeCallbacks(refreshUi)
        speechRecognizer?.destroy()
        speechRecognizer = null
        tts?.stop()
        tts?.shutdown()
        val cm = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
        try { networkCallback?.let { cm.unregisterNetworkCallback(it) } } catch (_: Exception) {}
        networkCallback = null
        super.onDestroy()
    }
}
