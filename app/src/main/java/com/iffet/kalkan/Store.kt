package com.iffet.kalkan

import android.content.Context

/** Tüm ayarlar ve zamanlayıcılar. Zamanlar "başlangıç anı" olarak saklanır, yani uygulama kapansa da süre işler. */
object Store {
    const val WAIT_MS = 10 * 60_000L        // değişiklik için bekleme
    const val OPEN_MS = 10 * 60_000L        // bekleme bitince ayarların açık kaldığı süre
    const val TYPE_BAN_MS = 2 * 60_000L     // +18 yazınca uygulama yasağı
    const val SITE_BAN_MS = 5 * 60_000L     // +18 site açınca tarayıcı yasağı

    private fun p(c: Context) = c.getSharedPreferences("kalkan", Context.MODE_PRIVATE)

    /**
     * Güncellemede bir kere çalışır. v1.8 öncesi hatalı kelime listesi ("sıkış", "yetişkin" vb.) yüzünden
     * yanlışlıkla "+18" diye hafızaya alınan siteleri temizler.
     */
    fun migrate(c: Context) {
        if (p(c).getInt("data_ver", 1) >= 2) return
        p(c).edit().remove("adult").remove("safe").putInt("data_ver", 2).apply()
    }

    // --- Günlük kaydırma sayacı (TikTok, Instagram...) ---
    /** Bugünün anahtarı, güvenilir saate göre (saati değiştirmek sayacı sıfırlamaz). */
    fun dayKey(c: Context): String =
        java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date(TrustedClock.now(c)))

    fun scrollsToday(c: Context) = p(c).getInt("scroll_${dayKey(c)}", 0)
    fun scrollsToday(c: Context, pkg: String) = p(c).getInt("scroll_${dayKey(c)}_$pkg", 0)

    fun addScroll(c: Context, pkg: String): Int {
        val d = dayKey(c)
        val total = p(c).getInt("scroll_$d", 0) + 1
        val app = p(c).getInt("scroll_${d}_$pkg", 0) + 1
        val apps = HashSet(p(c).getStringSet("scroll_apps_$d", emptySet())!!).apply { add(pkg) }
        p(c).edit().putInt("scroll_$d", total).putInt("scroll_${d}_$pkg", app)
            .putStringSet("scroll_apps_$d", apps).apply()
        return total
    }

    /** Bugün hangi uygulamada kaç kaydırma: çoktan aza. */
    fun scrollAppsToday(c: Context): List<Pair<String, Int>> {
        val d = dayKey(c)
        return p(c).getStringSet("scroll_apps_$d", emptySet())!!
            .map { it to p(c).getInt("scroll_${d}_$it", 0) }
            .sortedByDescending { it.second }
    }

    fun scrollsYesterday(c: Context): Int {
        val y = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US)
            .format(java.util.Date(TrustedClock.now(c) - 86_400_000L))
        return p(c).getInt("scroll_$y", 0)
    }

    // --- Ekran polisi ---
    fun watchEnabled(c: Context) = p(c).getBoolean("watch_enabled", true)
    fun setWatchEnabled(c: Context, on: Boolean) = p(c).edit().putBoolean("watch_enabled", on).apply()

    /** Alarm çalıyor mu? Kaydedilir ki uygulama kapatılıp açılsa da alarm geri gelsin. */
    fun alarmActive(c: Context) = p(c).getBoolean("alarm_active", false)
    fun setAlarmActive(c: Context, on: Boolean) = p(c).edit().putBoolean("alarm_active", on).apply()

    // --- Kaç kez korundu ---
    fun saves(c: Context) = p(c).getInt("saves", 0)
    fun addSave(c: Context): Int {
        val n = saves(c) + 1
        p(c).edit().putInt("saves", n).apply()
        return n
    }

    // --- Kurulum ---
    fun setupDone(c: Context) = p(c).getBoolean("setup_done", false)
    fun finishSetup(c: Context) =
        p(c).edit().putBoolean("setup_done", true).putLong("clean_since", TrustedClock.now(c)).apply()
    fun cleanSince(c: Context) = p(c).getLong("clean_since", TrustedClock.now(c))
    fun currentDays(c: Context) = (TrustedClock.now(c) - cleanSince(c)) / 86_400_000L
    fun bestDays(c: Context) = maxOf(p(c).getLong("best_days", 0L), currentDays(c))

    /** Düşünce sayaç sıfırlanır; en uzun seri saklanır. Sıfırlamak dürüstlüktür, kilide bağlı değil. */
    fun resetDays(c: Context) {
        p(c).edit()
            .putLong("best_days", bestDays(c))
            .putLong("clean_since", TrustedClock.now(c))
            .putInt("resets", p(c).getInt("resets", 0) + 1)
            .apply()
    }

    // --- 10 dakikalık kilit ---
    private fun req(c: Context) = p(c).getLong("unlock_req", 0L)

    fun requestUnlock(c: Context) {
        if (pendingMsLeft(c) > 0 || openMsLeft(c) > 0) return
        p(c).edit().putLong("unlock_req", TrustedClock.now(c)).apply()
    }

    fun relock(c: Context) = p(c).edit().remove("unlock_req").apply()

    fun pendingMsLeft(c: Context): Long {
        val r = req(c); if (r == 0L) return 0
        val t = TrustedClock.now(c) - r
        return if (t in 0 until WAIT_MS) WAIT_MS - t else 0
    }

    fun openMsLeft(c: Context): Long {
        val r = req(c); if (r == 0L) return 0
        val t = TrustedClock.now(c) - r
        return if (t in WAIT_MS until WAIT_MS + OPEN_MS) WAIT_MS + OPEN_MS - t else 0
    }

    /** Kurulum bitmediyse her şey açık; bittiyse sadece 10 dk beklemeden sonraki pencerede açık. */
    fun isUnlocked(c: Context) = !setupDone(c) || openMsLeft(c) > 0

    // --- Uygulama yasakları ---
    fun ban(c: Context, pkg: String, until: Long) {
        if (until > bannedUntil(c, pkg)) p(c).edit().putLong("ban_$pkg", until).apply()
    }
    fun bannedUntil(c: Context, pkg: String) = p(c).getLong("ban_$pkg", 0L)

    // --- Ayarlar ---
    /** Ücretsiz katmanda her modelin kotası ayrıdır; biri dolunca sıradaki denenir. */
    val DEFAULT_MODELS = listOf(
        "gemini-2.5-flash-lite", "gemini-2.5-flash", "gemini-2.0-flash-lite", "gemini-2.0-flash"
    )

    private fun splitList(s: String) =
        s.split(',', '\n', ' ', ';').map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    fun apiKeyText(c: Context) = p(c).getString("api_key", "") ?: ""
    fun apiKeys(c: Context) = splitList(apiKeyText(c))

    fun modelText(c: Context) = p(c).getString("model_list", null) ?: DEFAULT_MODELS.joinToString("\n")
    fun models(c: Context) = splitList(modelText(c)).ifEmpty { DEFAULT_MODELS }

    fun extraWords(c: Context) = p(c).getString("extra_words", "") ?: ""

    // --- Kullanıcının izin verdiği siteler (hiçbir site kontrolüne takılmaz) ---
    fun allowText(c: Context) = p(c).getString("allow_list", "") ?: ""
    fun allowList(c: Context) = splitList(allowText(c)).mapNotNull { Detector.domainOf(it) }
    fun isAllowed(c: Context, d: String) = allowList(c).any { d == it || d.endsWith(".$it") }

    fun saveSettings(c: Context, keys: String, models: String, words: String, allow: String) {
        val allowed = splitList(allow).mapNotNull { Detector.domainOf(it) }.distinct()
        // İzin verilen siteler daha önce yanlışlıkla "+18" diye hafızaya alındıysa sil
        val adult = HashSet(p(c).getStringSet("adult", emptySet())!!)
        adult.removeAll { d -> allowed.any { d == it || d.endsWith(".$it") } }
        p(c).edit()
            .putString("api_key", splitList(keys).joinToString("\n"))
            .putString("model_list", splitList(models).ifEmpty { DEFAULT_MODELS }.joinToString("\n"))
            .putString("extra_words", words)
            .putString("allow_list", allowed.joinToString("\n"))
            .putStringSet("adult", adult)
            .apply()
    }

    // --- Gemini sonuç önbelleği (aynı siteyi tekrar tekrar sormamak için) ---
    fun isCachedAdult(c: Context, d: String) = p(c).getStringSet("adult", emptySet())!!.contains(d)
    fun isCachedSafe(c: Context, d: String) = p(c).getStringSet("safe", emptySet())!!.contains(d)

    fun cacheDomain(c: Context, d: String, adult: Boolean) {
        val k = if (adult) "adult" else "safe"
        val set = HashSet(p(c).getStringSet(k, emptySet())!!)
        set.add(d)
        p(c).edit().putStringSet(k, set).apply()
    }
}
