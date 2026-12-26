package com.roham.codmcoach

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView

class FeatureSettingsActivity : Activity() {
    private val baseFeatures = listOf(
        "دریافت هوشمند فریم صفحه", "کیفیت تصویر تحلیل", "نشانگر حریم خصوصی ضبط",
        "کنترل اندازه پنل شناور", "پروفایل مولتی‌پلیر / بتل رویال / تمرین",
        "پروفایل نقشه", "فرمان صوتی فارسی", "پاسخ صوتی فارسی",
        "صف اولویت پیام‌های صوتی", "حالت سکوت", "پرامپت‌های سریع",
        "نمایش تازگی فریم", "وضعیت واقعی باتری و دما", "بررسی اتصال شبکه",
        "تایمر جلسه", "جست‌وجوی تاریخچه", "ذخیره نکته‌ها",
        "گزارش جلسه", "برنامه تمرین شخصی", "پروفایل حساسیت و لوداوت",
        "پروفایل مصرف و عملکرد", "آزمون سازگاری دستگاه", "بازیابی خطا",
        "حالت آفلاین محدود", "به‌روزرسانی امن"
    )
    private val eliteFeatures = listOf(
        "تحلیل زنده تصویر بازی", "تحلیل مینی‌مپ قابل مشاهده", "سنجش ریسک موقعیت",
        "پیشنهاد مسیر جابه‌جایی", "خط زمانی اتفاقات مسابقه", "همراه صوتی دوطرفه",
        "پیشنهاد پیام کوتاه تیمی", "هماهنگی وضعیت هم‌تیمی‌ها", "تحلیل لوداوت",
        "آزمایش ثبات کنترل لگد", "مربی مسیر دنبال‌کردن هدف", "آزمایش حساسیت",
        "حالت آرامش لحظه حساس", "خواندن تایمر هدف", "تحلیل کیل‌فید قابل مشاهده",
        "یادداشت الگوهای تکرارشونده", "حافظه شخصی مسابقه", "تنظیم شخصیت مربی"
    )
    private val settingsReady = setOf("base_3", "base_6", "base_7", "base_10", "base_13", "base_14", "base_15")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("MainActivity", Context.MODE_PRIVATE)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(20))
            setBackgroundColor(Color.rgb(13, 18, 28))
        }
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val title = TextView(this).apply {
            text = "مرکز کنترل قابلیت‌ها"
            textSize = 24f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(14))
        }
        val note = TextView(this).apply {
            text = "هر گزینه کلید مستقل دارد و وضعیتش ذخیره می‌شود. قابلیت‌های در صف ساخت فعلاً فقط ترجیح روشن/خاموش را ذخیره می‌کنند؛ تا زمان تکمیل کدنویسی، روشن‌کردنشان به معنی اجرای واقعی آن قابلیت نیست."
            textSize = 13f
            setTextColor(Color.rgb(190, 205, 220))
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = panel()
        }
        content.addView(title)
        content.addView(note)
        addRadarToggle(content, prefs)
        addGroup(content, "قابلیت‌های پایه · ۲۵ مورد", "base_", baseFeatures, prefs)
        addGroup(content, "قابلیت‌های ویژه · ۱۸ مورد", "elite_", eliteFeatures, prefs)
        val close = TextView(this).apply {
            text = "بازگشت"
            gravity = Gravity.CENTER
            textSize = 15f
            setTextColor(Color.WHITE)
            setPadding(dp(12), dp(14), dp(12), dp(14))
            background = panel()
            setOnClickListener { finish() }
        }
        content.addView(close)
        scroll.addView(content)
        root.addView(scroll)
        setContentView(root)
    }

    private fun addRadarToggle(parent: LinearLayout, prefs: android.content.SharedPreferences) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = panel()
        }
        val toggle = Switch(this).apply {
            text = "رادار کوچک شناور"
            textSize = 15f
            setTextColor(Color.WHITE)
            isChecked = prefs.getBoolean("feature_radar", true)
            setOnCheckedChangeListener { _, checked ->
                prefs.edit().putBoolean("feature_radar", checked).apply()
                sendBroadcast(android.content.Intent(OverlayService.ACTION_RADAR_CHANGED)
                    .setPackage(packageName).putExtra("enabled", checked))
            }
        }
        val sub = TextView(this).apply {
            text = "کنترل واقعی نمایش رادار؛ تا اتصال تحلیل، داده زنده یا موقعیت دشمن نشان داده نمی‌شود."
            textSize = 11f
            setTextColor(Color.rgb(90, 210, 150))
        }
        row.addView(toggle)
        row.addView(sub)
        parent.addView(row)
    }

    private fun addGroup(parent: LinearLayout, heading: String, prefix: String, items: List<String>, prefs: android.content.SharedPreferences) {
        val header = TextView(this).apply {
            text = heading
            textSize = 18f
            setTextColor(Color.rgb(100, 190, 255))
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(4), dp(20), dp(4), dp(8))
        }
        parent.addView(header)
        items.forEachIndexed { index, name ->
            val key = prefix + index
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(8), dp(12), dp(8))
                background = panel()
            }
            val control = Switch(this).apply {
                text = name
                textSize = 14f
                setTextColor(Color.WHITE)
                isChecked = prefs.getBoolean(key, key == "base_6" || key == "base_7" || key == "base_10")
                setOnCheckedChangeListener { _, checked -> prefs.edit().putBoolean(key, checked).apply() }
            }
            val status = TextView(this).apply {
                text = if (settingsReady.contains(key)) "تنظیم مستقل ذخیره می‌شود؛ اتصال کامل عملکرد در حال توسعه" else "در صف پیاده‌سازی · وضعیت روشن/خاموش ذخیره می‌شود"
                textSize = 11f
                setTextColor(Color.rgb(160, 170, 185))
                setPadding(dp(2), dp(2), dp(2), dp(2))
            }
            row.addView(control)
            row.addView(status)
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            lp.bottomMargin = dp(7)
            parent.addView(row, lp)
        }
    }

    private fun panel() = GradientDrawable().apply {
        setColor(Color.rgb(22, 31, 46))
        cornerRadius = dp(12).toFloat()
        setStroke(dp(1), Color.rgb(42, 75, 105))
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
