package com.mamarazreshit.blocker

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import kotlin.concurrent.thread

class BlockerService : AccessibilityService() {

    private val h = Handler(Looper.getMainLooper())
    @Volatile private var running = false
    private val labels = HashMap<String, String>()
    private var lastToast = 0L

    // Русские названия, которые мама может ввести на странице → как приложение называется на телефоне
    private val alias = mapOf(
        "тикток" to "tiktok", "тик ток" to "tiktok", "ютуб" to "youtube",
        "роблокс" to "roblox", "инстаграм" to "instagram", "телеграм" to "telegram",
        "ватсап" to "whatsapp", "майнкрафт" to "minecraft", "дискорд" to "discord",
        "снапчат" to "snapchat", "вк" to "vk", "вконтакте" to "vk"
    )

    private fun norm(s: String) = s.trim().lowercase().replace('ё', 'е')

    private fun label(pkg: String): String = labels.getOrPut(pkg) {
        try {
            norm(packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString())
        } catch (e: Exception) { "" }
    }

    /** Совпадение по названию под иконкой или по имени пакета. */
    private fun hit(apps: List<String>, pkg: String): Boolean {
        val l = label(pkg)
        val p = pkg.lowercase()
        return apps.any { raw ->
            val n = norm(raw)
            n.isNotEmpty() && listOfNotNull(n, alias[n]).any { c ->
                if (c.length < 3) l == c
                else l.contains(c) || p.contains(c.replace(" ", ""))
            }
        }
    }

    private fun check(pkg: String?) {
        if (pkg == null || pkg == packageName) return
        val r = Sync.rules ?: return
        if (!r.enabled || System.currentTimeMillis() < r.unlockUntil) return
        if (!hit(r.apps, pkg)) return
        performGlobalAction(GLOBAL_ACTION_HOME)
        val now = System.currentTimeMillis()
        if (now - lastToast > 3000) {
            lastToast = now
            Toast.makeText(this, "Телефон заблокирован. Сначала задания для мамы.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            check(event.packageName?.toString())
        }
    }

    override fun onInterrupt() {}

    override fun onServiceConnected() {
        running = true
        Sync.load(applicationContext)
        thread(isDaemon = true) {
            while (running) {
                Sync.pull(applicationContext)
                // если мама заблокировала телефон, пока ребёнок уже сидит в приложении
                h.post {
                    val root = rootInActiveWindow
                    val pkg = root?.packageName?.toString()
                    root?.recycle()
                    check(pkg)
                }
                try { Thread.sleep(5000) } catch (_: InterruptedException) {}
            }
        }
    }

    override fun onDestroy() {
        running = false
        super.onDestroy()
    }
}
