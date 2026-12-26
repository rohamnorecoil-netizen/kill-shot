package com.roham.codmcoach

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

class MainActivity : Activity(), TextToSpeech.OnInitListener {
    private val requestCapture = 7001
    private val requestAudio = 7002
    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var autoSpeak = true
    private lateinit var status: TextView
    private lateinit var transcript: TextView
    private lateinit var listenButton: Button
    private lateinit var speakSwitch: Switch

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 28, 24, 24)
        }
        val scroller = ScrollView(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, 24)
        }
        val title = TextView(this).apply {
            text = "CODM COACH\nمربی صوتی بازی"
            textSize = 25f
            gravity = Gravity.CENTER
            setPadding(8, 18, 8, 20)
        }
        status = TextView(this).apply {
            text = "وضعیت: آماده"
            textSize = 16f
            setPadding(8, 12, 8, 12)
        }
        val startCapture = Button(this).apply { text = "شروع مشاهده صفحه بازی" }
        val stopCapture = Button(this).apply { text = "توقف مشاهده صفحه" }
        listenButton = Button(this).apply { text = "🎙 نگه‌دار و صحبت کن" }
        speakSwitch = Switch(this).apply {
            text = "خواندن پاسخ‌ها با صدای فارسی"
            isChecked = true
            setPadding(8, 12, 8, 12)
            setOnCheckedChangeListener { _, checked -> autoSpeak = checked }
        }
        transcript = TextView(this).apply {
            text = "گفت‌وگو اینجا نمایش داده می‌شود."
            textSize = 16f
            setPadding(12, 16, 12, 16)
        }
        val stopVoice = Button(this).apply { text = "قطع صدای مربی" }
        val clear = Button(this).apply { text = "پاک‌کردن گفت‌وگو" }

        content.addView(title)
        content.addView(status)
        content.addView(startCapture)
        content.addView(stopCapture)
        content.addView(speakSwitch)
        content.addView(listenButton)
        content.addView(stopVoice)
        content.addView(clear)
        content.addView(transcript)
        scroller.addView(content)
        root.addView(scroller)
        setContentView(root)

        startCapture.setOnClickListener {
            val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            startActivityForResult(manager.createScreenCaptureIntent(), requestCapture)
        }
        stopCapture.setOnClickListener {
            stopService(Intent(this, CaptureService::class.java))
            status.text = "وضعیت: مشاهده صفحه متوقف شد"
        }
        listenButton.setOnClickListener { beginVoiceInput() }
        stopVoice.setOnClickListener { tts?.stop(); status.text = "صدای مربی قطع شد" }
        clear.setOnClickListener { transcript.text = "گفت‌وگو پاک شد." }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            listenButton.isEnabled = false
            status.text = "تشخیص گفتار روی این دستگاه در دسترس نیست."
        }
    }

    override fun onInit(result: Int) {
        if (result == TextToSpeech.SUCCESS) {
            val languageResult = tts?.setLanguage(Locale("fa", "IR")) ?: TextToSpeech.LANG_NOT_SUPPORTED
            ttsReady = languageResult >= TextToSpeech.LANG_AVAILABLE
            if (!ttsReady) runOnUiThread {
                status.text = "موتور گفتار فارسی نصب نیست؛ می‌توانی زبان فارسی را در تنظیمات TTS گوشی فعال کنی."
            }
        }
    }

    private fun beginVoiceInput() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), requestAudio)
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            status.text = "سرویس تشخیص گفتار پیدا نشد."
            return
        }
        speechRecognizer?.destroy()
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).also { recognizer ->
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) { status.text = "گوش می‌دهم..." }
                override fun onBeginningOfSpeech() { status.text = "در حال شنیدن صدای تو..." }
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() { status.text = "در حال پردازش گفتار..." }
                override fun onError(error: Int) {
                    status.text = "گفتار دریافت نشد؛ دوباره تلاش کن. کد: $error"
                }
                override fun onResults(results: Bundle?) {
                    val heard = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    if (heard.isNotBlank()) handleVoice(heard)
                    else status.text = "صدایی تشخیص داده نشد."
                }
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fa-IR")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "fa-IR")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                putExtra(RecognizerIntent.EXTRA_PROMPT, "با مربی صحبت کن")
            }
            recognizer.startListening(intent)
        }
    }

    private fun handleVoice(heard: String) {
        val answer = when {
            heard.contains("سلام") -> "سلام! صدات رو دریافت کردم. بگو چه کمکی لازم داری."
            heard.contains("ساکت") || heard.contains("قطع صدا") -> {
                tts?.stop()
                "باشه، صدای مربی قطع شد."
            }
            heard.contains("کمک") || heard.contains("راهنمایی") -> "برای راهنمایی دقیق‌تر، قابلیت تحلیل زنده تصویر بازی هنوز باید به برنامه وصل شود."
            heard.contains("وضعیت") -> "میکروفون و گفت‌وگوی صوتی آماده‌اند؛ تحلیل هوشمند صفحه هنوز فعال نیست."
            heard.contains("خروج") || heard.contains("توقف") -> "برای توقف مشاهده صفحه، دکمه توقف را بزن."
            else -> "گفتی: $heard. صدایت درست دریافت شد؛ پاسخ هوشمند آنلاین هنوز به برنامه متصل نشده است."
        }
        transcript.text = "تو: $heard\n\nمربی: $answer"
        status.text = "گفت‌وگو انجام شد"
        if (autoSpeak) speak(answer)
    }

    private fun speak(text: String) {
        if (ttsReady) tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "coach_reply")
        else status.text = "صدای فارسی آماده نیست؛ تنظیمات موتور تبدیل متن به گفتار را بررسی کن."
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == requestAudio && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            beginVoiceInput()
        } else if (requestCode == requestAudio) {
            status.text = "برای صحبت با مربی باید اجازه میکروفون را بدهی."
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
            startForegroundService(service)
            status.text = "مجوز ضبط صفحه داده شد؛ نمونه اولیه ضبط فعال شد."
        }
    }

    override fun onDestroy() {
        speechRecognizer?.destroy()
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}
