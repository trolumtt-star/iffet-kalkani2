package com.iffet.kalkan

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Collections
import java.util.Locale
import kotlin.concurrent.thread

/**
 * Gemini'ye EVET/HAYIR sorusu sorar: site adı (sadece alan adı gider) ya da resim (ekran görüntüsü, mutfak fotoğrafı).
 *
 * Birden fazla anahtar ve model desteklenir: biri kotası dolunca (429) veya model yoksa (404)
 * otomatik olarak sıradaki anahtar/model denenir. Dolan kombinasyon bir süre atlanır.
 */
object GeminiChecker {
    private const val SKIP_QUOTA_MS = 30 * 60_000L      // kotası dolan anahtar+model 30 dk atlanır
    private const val SKIP_MISSING_MS = 2 * 3_600_000L  // olmayan model / geçersiz anahtar 2 saat atlanır
    @Volatile private var lastError = ""

    private val inFlight = Collections.synchronizedSet(HashSet<String>())
    private val skipUntil = Collections.synchronizedMap(HashMap<String, Long>())
    private val main = Handler(Looper.getMainLooper())

    /** Ayarlar ekranında gösterilen son durum. */
    @Volatile var lastStatus: String = "Henüz soru sorulmadı."
        private set
    /** Son ham cevap (ekranda "neden kabul etmedi" göstermek için). */
    @Volatile var lastAnswer: String = ""

    // ---------------- Site kontrolü ----------------

    fun check(c: Context, domain: String, onAdult: () -> Unit) {
        if (Store.apiKeys(c).isEmpty()) return
        if (!inFlight.add(domain)) return
        val app = c.applicationContext
        val prompt = "Sadece tek kelimeyle EVET ya da HAYIR yaz. " +
            "Şu alan adı ASIL amacı porno, çıplaklık veya cinsel içerik sunmak olan bir site mi? " +
            "Emin değilsen ya da siteyi tanımıyorsan HAYIR yaz. Anime, oyun, film, sosyal medya, haber, " +
            "alışveriş, yazılım, yapay zeka, telefon/çağrı servisleri ve iş siteleri HAYIR'dır. Alan adı: $domain"
        val parts = JSONArray().put(JSONObject().put("text", prompt))
        thread {
            try {
                val yes = askYesNo(app, parts) ?: return@thread
                Store.cacheDomain(app, domain, yes)
                if (yes) main.post(onAdult)
            } finally {
                inFlight.remove(domain)
            }
        }
    }

    // ---------------- Resim kontrolü ----------------

    /**
     * Resimle EVET/HAYIR sorusu. Arka planda çalışır, sonucu ana iş parçacığında verir.
     * Sonuç null = cevap alınamadı (internet yok, kota dolu, anahtar yok).
     */
    /** force = true: alarm susturma fotoğrafı gibi önemli kontrollerde "atlanan" anahtar/modeller de yeniden denenir. */
    fun askImage(c: Context, jpegBase64: String, prompt: String, force: Boolean = false, cb: (Boolean?) -> Unit) {
        val app = c.applicationContext
        val parts = JSONArray()
            .put(JSONObject().put("text", prompt))
            .put(JSONObject().put("inline_data",
                JSONObject().put("mime_type", "image/jpeg").put("data", jpegBase64)))
        thread {
            val r = if (Store.apiKeys(app).isEmpty()) null else askRaw(app, parts, force)?.let { isYes(it) }
            main.post { cb(r) }
        }
    }

    // ---------------- Ortak ----------------

    /** Anahtar ve modelleri sırayla dener. Bu fonksiyon beklemeli çalışır, ana iş parçacığında çağırma. */
    private fun askYesNo(app: Context, parts: JSONArray): Boolean? =
        askRaw(app, parts)?.let { isYes(it) }

    /** "EVET", "**EVET**", "Evet.", "Evet, mutfak" -> true. "HAYIR" -> false. */
    fun isYes(raw: String): Boolean {
        val t = raw.uppercase(Locale("tr", "TR")).replace(Regex("[^A-ZÇĞİÖŞÜ ]"), " ").trim()
        if (t.startsWith("EVET") || t.startsWith("YES")) return true
        if (t.startsWith("HAYIR") || t.startsWith("NO")) return false
        return (t.contains("EVET") || t.contains("YES")) && !t.contains("HAYIR")
    }

    /**
     * Birden fazla resimle serbest soru (oda tanıma). Cevap metni ana iş parçacığında verilir, alınamazsa null.
     */
    fun askImagesText(c: Context, prompt: String, imagesBase64: List<String>, force: Boolean = false, cb: (String?) -> Unit) {
        val app = c.applicationContext
        val parts = JSONArray().put(JSONObject().put("text", prompt))
        imagesBase64.forEach { b64 ->
            parts.put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/jpeg").put("data", b64)))
        }
        thread {
            val r = if (Store.apiKeys(app).isEmpty()) null else askRaw(app, parts, force)
            main.post { cb(r) }
        }
    }

    private fun askRaw(app: Context, parts: JSONArray, force: Boolean = false): String? {
        val keys = Store.apiKeys(app)
        val models = Store.models(app)
        for (key in keys) for (model in models) {
            val combo = "${key.takeLast(6)}|$model"
            if (!force && (skipUntil[combo] ?: 0L) > SystemClock.elapsedRealtime()) continue

            when (val r = call(key, model, parts)) {
                is Result.Answer -> {
                    lastStatus = "✅ Çalışıyor: $model (anahtar …${key.takeLast(4)})"
                    lastAnswer = r.text
                    return r.text
                }
                Result.Quota -> skipUntil[combo] = SystemClock.elapsedRealtime() + SKIP_QUOTA_MS
                Result.Missing -> skipUntil[combo] = SystemClock.elapsedRealtime() + SKIP_QUOTA_MS
                Result.BadKey -> {
                    models.forEach { skipUntil["${key.takeLast(6)}|$it"] = SystemClock.elapsedRealtime() + SKIP_MISSING_MS }
                    break
                }
                Result.NoNet -> { lastStatus = "📵 İnternet yok, sonra tekrar sorulacak."; return null }
            }
        }
        lastStatus = "⚠️ Gemini cevap vermedi" + (if (lastError.isNotBlank()) " ($lastError)" else "") +
            ". Kota dolmuş ya da anahtar hatalı olabilir."
        return null
    }

    private sealed class Result {
        data class Answer(val text: String) : Result()
        object Quota : Result()
        object Missing : Result()
        object BadKey : Result()
        object NoNet : Result()
    }

    private fun call(key: String, model: String, parts: JSONArray): Result {
        return try {
            val body = JSONObject()
                .put("contents", JSONArray().put(JSONObject().put("parts", parts)))
                .put("generationConfig", JSONObject().put("temperature", 0))

            val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10000
                readTimeout = 30000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("x-goog-api-key", key)
            }
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = conn.responseCode
            if (code != 200) {
                val err = try { conn.errorStream?.bufferedReader()?.readText() ?: "" } catch (_: Exception) { "" }
                val msg = Regex("\"message\"\\s*:\\s*\"([^\"]{0,90})").find(err)?.groupValues?.get(1) ?: ""
                lastError = "$model: $code $msg".trim()
            }
            val result = when (code) {
                200 -> {
                    val res = JSONObject(conn.inputStream.bufferedReader().readText())
                    val text = res.optJSONArray("candidates")?.optJSONObject(0)
                        ?.optJSONObject("content")?.optJSONArray("parts")
                        ?.optJSONObject(0)?.optString("text", "") ?: ""
                    // Sadece cevap EVET ile başlıyorsa EVET say
                    Result.Answer(text.trim())
                }
                429, 500, 503 -> Result.Quota   // kota doldu veya model yoğun
                404 -> Result.Missing           // model adı yanlış / kaldırılmış / resim desteklemiyor
                401, 403 -> Result.BadKey       // anahtar geçersiz
                400 -> {
                    // 400 hem geçersiz anahtar hem de bozuk istek olabilir; anahtarı boşuna 1 gün kapatmayalım
                    if (lastError.contains("API key", true) || lastError.contains("API_KEY", true)) Result.BadKey else Result.Missing
                }
                else -> Result.Quota
            }
            conn.disconnect()
            result
        } catch (_: java.io.IOException) {
            Result.NoNet
        } catch (_: Exception) {
            Result.Quota
        }
    }
}
