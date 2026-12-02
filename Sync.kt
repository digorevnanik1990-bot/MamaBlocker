package com.mamarazreshit.blocker

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Cfg {
    private fun p(c: Context) = c.getSharedPreferences("cfg", Context.MODE_PRIVATE)
    fun get(c: Context, k: String, d: String = ""): String = p(c).getString(k, d) ?: d
    fun put(c: Context, k: String, v: String) = p(c).edit().putString(k, v).apply()
}

data class Rules(val enabled: Boolean, val unlockUntil: Long, val apps: List<String>)

/** Читает то же состояние семьи, что и веб-страница: families/<код>/appData */
object Sync {
    @Volatile var rules: Rules? = null
    @Volatile var status: String = "ещё не синхронизировано"
    private var token: String? = null

    fun reset() { token = null }

    private fun http(method: String, url: String, body: String? = null): Pair<Int, String> {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 8000
        c.readTimeout = 8000
        if (body != null) {
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body.toByteArray()) }
        }
        val code = c.responseCode
        val text = (if (code in 200..299) c.inputStream else c.errorStream)
            ?.bufferedReader()?.use { it.readText() } ?: ""
        c.disconnect()
        return code to text
    }

    private fun signIn(key: String) {
        val (code, text) = http(
            "POST",
            "https://identitytoolkit.googleapis.com/v1/accounts:signUp?key=" + Uri.encode(key),
            "{\"returnSecureToken\":true}"
        )
        if (code != 200) throw Exception("вход в Firebase не удался ($code) — проверьте API key и включён ли Anonymous")
        token = JSONObject(text).getString("idToken")
    }

    fun parse(text: String): Rules? {
        if (text.isBlank() || text == "null") return null
        val o = JSONObject(text)
        val apps = mutableListOf<String>()
        fun add(s: String) { if (s.isNotBlank() && s != "null") apps.add(s) }
        when (val ba = o.opt("blockedApps")) {
            is JSONArray -> for (i in 0 until ba.length()) add(ba.optString(i))
            is JSONObject -> ba.keys().forEach { add(ba.optString(it)) }
        }
        return Rules(o.optBoolean("blockAppsEnabled", true), o.optLong("unlockUntil", 0L), apps)
    }

    /** Последние известные правила — чтобы блокировка работала сразу после перезагрузки без сети. */
    fun load(ctx: Context) {
        if (rules == null) try { rules = parse(Cfg.get(ctx, "last")) } catch (_: Exception) {}
    }

    @Synchronized
    fun pull(ctx: Context) {
        val key = Cfg.get(ctx, "key").trim()
        val db = Cfg.get(ctx, "db").trim().trimEnd('/')
        val fam = Cfg.get(ctx, "family").trim()
        if (key.isEmpty() || db.isEmpty() || fam.isEmpty()) { status = "не заполнены настройки"; return }
        try {
            val url = { "$db/families/${Uri.encode(fam)}/appData.json?auth=$token" }
            if (token == null) signIn(key)
            var r = http("GET", url())
            if (r.first == 401) { signIn(key); r = http("GET", url()) }
            if (r.first != 200) throw Exception("база данных ответила ${r.first} — проверьте семейный код и правила базы")
            val parsed = parse(r.second)
            if (parsed == null) { status = "в базе нет данных семьи — откройте страницу мамы"; return }
            rules = parsed
            Cfg.put(ctx, "last", r.second)
            status = "ок, " + SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        } catch (e: Exception) {
            status = "ошибка: ${e.message}"
        }
    }
}
