package com.iffet.kalkan

import android.content.Context
import android.os.SystemClock
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/**
 * Uzaktan ayar: engel listesi ve yeni sürüm bilgisi GitHub'daki repodan okunur.
 * Böylece yeni bir uygulama/site engellemek için APK güncellemek gerekmez.
 *
 * GÜVENLİK: Uzak liste SADECE engel EKLER. Telefondaki hiçbir korumayı kaldıramaz ya da gevşetemez.
 */
object Remote {
    private const val BASE = "https://raw.githubusercontent.com/trolumtt-star/iffet-kalkani2/main/"
    const val APK_URL = "https://github.com/trolumtt-star/iffet-kalkani2/releases/latest/download/IffetKalkani.apk"
    private const val EVERY_MS = 10 * 60_000L // duraklatma anahtarı çabuk işlesin diye 10 dk'da bir

    @Volatile private var lastFetch = 0L

    private fun p(c: Context) = c.applicationContext.getSharedPreferences("kalkan_remote", Context.MODE_PRIVATE)

    // Servis her olayda sorduğu için bellekte tutulur; yeni liste gelince sıfırlanır
    @Volatile private var appsCache: Map<String, String>? = null
    @Volatile private var domainsCache: Map<String, String>? = null
    @Volatile private var wordsCache: List<String>? = null

    private fun parseMap(c: Context, key: String): Map<String, String> = try {
        val o = JSONObject(p(c).getString(key, "{}") ?: "{}")
        o.keys().asSequence().associateWith { o.getString(it) }
    } catch (_: Exception) { emptyMap() }

    /** Engelli uygulamalar: paket adı -> görünen ad. */
    fun blockedApps(c: Context) = appsCache ?: parseMap(c, "apps").also { appsCache = it }

    /** Engelli siteler: alan adı -> görünen ad. */
    fun blockedDomains(c: Context) = domainsCache ?: parseMap(c, "domains").also { domainsCache = it }

    fun words(c: Context): List<String> = wordsCache
        ?: (p(c).getString("words", "") ?: "").split('\n').filter { it.isNotBlank() }.also { wordsCache = it }

    /** Uzaktan duraklatma özelliği kaldırıldı: kalkan uzaktan asla durdurulamaz. */
    @Suppress("UNUSED_PARAMETER")
    fun paused(c: Context) = false

    fun latestVersionCode(c: Context) = p(c).getInt("latest_code", 0)
    fun latestVersionName(c: Context) = p(c).getString("latest_name", "") ?: ""
    fun latestNotes(c: Context) = p(c).getString("latest_notes", "") ?: ""

    /** Alan adı engelli mi? Engelliyse adını döner. */
    fun domainBlock(c: Context, d: String): String? =
        blockedDomains(c).entries.firstOrNull { d == it.key || d.endsWith(".${it.key}") }?.value

    /** Arka planda, en fazla 3 saatte bir. force = ana ekran açılınca hemen. */
    fun refresh(c: Context, force: Boolean = false, done: (() -> Unit)? = null) {
        val now = SystemClock.elapsedRealtime()
        if (!force && lastFetch != 0L && now - lastFetch < EVERY_MS) return
        lastFetch = now
        val app = c.applicationContext
        thread {
            fetch(BASE + "rules.json")?.let { r ->
                try {
                    val o = JSONObject(r)
                    val e = p(app).edit()
                    o.optJSONObject("apps")?.let { e.putString("apps", it.toString()) }
                    o.optJSONObject("domains")?.let { e.putString("domains", it.toString()) }
                    o.optJSONArray("words")?.let { a ->
                        e.putString("words", (0 until a.length()).joinToString("\n") { a.getString(it) })
                    }
                    e.apply()
                    appsCache = null; domainsCache = null; wordsCache = null
                } catch (_: Exception) {}
            }
            fetch(BASE + "version.json")?.let { v ->
                try {
                    val o = JSONObject(v)
                    p(app).edit().putInt("latest_code", o.optInt("versionCode", 0))
                        .putString("latest_name", o.optString("versionName", ""))
                        .putString("latest_notes", o.optString("notes", "")).apply()
                } catch (_: Exception) {}
            }
            done?.let { android.os.Handler(android.os.Looper.getMainLooper()).post(it) }
        }
    }

    /** Önce GitHub API (önbelleksiz, anında güncel), olmazsa raw adresi. */
    private fun fetch(url: String): String? = fetchApi(url) ?: fetchRaw(url)

    private fun fetchApi(url: String): String? = try {
        val file = url.removePrefix(BASE)
        val conn = (URL("https://api.github.com/repos/trolumtt-star/iffet-kalkani2/contents/$file?ref=main")
            .openConnection() as HttpURLConnection).apply {
            connectTimeout = 10000; readTimeout = 15000; useCaches = false
            setRequestProperty("Accept", "application/vnd.github.raw")
            setRequestProperty("Cache-Control", "no-cache")
        }
        val body = if (conn.responseCode == 200) conn.inputStream.bufferedReader().readText() else null
        conn.disconnect()
        body
    } catch (_: Exception) { null }

    private fun fetchRaw(url: String): String? = try {
        val conn = (URL("$url?t=${System.nanoTime()}").openConnection() as HttpURLConnection).apply {
            connectTimeout = 10000; readTimeout = 15000; useCaches = false
        }
        val body = if (conn.responseCode == 200) conn.inputStream.bufferedReader().readText() else null
        conn.disconnect()
        body
    } catch (_: Exception) { null }
}
