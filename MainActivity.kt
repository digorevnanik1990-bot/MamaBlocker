package com.mamarazreshit.blocker

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.concurrent.thread

class MainActivity : Activity() {

    private val h = Handler(Looper.getMainLooper())
    private lateinit var info: TextView
    private val tick = object : Runnable {
        override fun run() { refresh(); h.postDelayed(this, 1000) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val d = resources.displayMetrics.density
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((18 * d).toInt(), (28 * d).toInt(), (18 * d).toInt(), (28 * d).toInt())
        }

        fun title(t: String) = TextView(this).apply { text = t; textSize = 26f; box.addView(this) }
        fun field(hint: String, key: String, def: String): EditText = EditText(this).apply {
            this.hint = hint
            setText(Cfg.get(this@MainActivity, key, def))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            box.addView(this)
        }

        title("Мама разрешит — блокировка")
        val key = field("Firebase API key",
            "key", "AIzaSyD4OCn4Q4rwVquc9Zc6UjTvh-3gM840YM")
        val db = field("Database URL",
            "db", "https://teemmessenger-default-rtdb.europe-west1.firebasedatabase.app")
        val fam = field("Семейный код (как на странице)", "family", "")

        box.addView(Button(this).apply {
            text = "Сохранить и проверить"
            setOnClickListener {
                Cfg.put(context, "key", key.text.toString().trim())
                Cfg.put(context, "db", db.text.toString().trim())
                Cfg.put(context, "family", fam.text.toString().trim())
                Sync.reset()
                thread { Sync.pull(applicationContext) }
            }
        })
        box.addView(Button(this).apply {
            text = "Включить службу блокировки"
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        })

        info = TextView(this).apply { textSize = 16f; setPadding(0, (16 * d).toInt(), 0, 0) }
        box.addView(info)

        setContentView(ScrollView(this).apply { addView(box) })
    }

    private fun refresh() {
        val enabled = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            ?.contains(packageName) == true
        val r = Sync.rules ?: run { Sync.load(applicationContext); Sync.rules }
        val sb = StringBuilder()
        sb.append(if (enabled) "✅ Служба включена\n" else "❌ Служба выключена — нажмите кнопку выше\n")
        sb.append("Синхронизация: ${Sync.status}\n")
        if (r != null) {
            sb.append("Список мамы: ${r.apps.joinToString().ifBlank { "пуст" }}\n")
            val left = r.unlockUntil - System.currentTimeMillis()
            sb.append(when {
                !r.enabled -> "Блокировка приложений у мамы выключена"
                left > 0 -> "Телефон разрешён ещё ${left / 60000 + 1} мин."
                else -> "🚫 Сейчас приложения из списка закрываются"
            })
        }
        info.text = sb.toString()
    }

    override fun onResume() { super.onResume(); h.post(tick) }
    override fun onPause() { super.onPause(); h.removeCallbacks(tick) }
}
