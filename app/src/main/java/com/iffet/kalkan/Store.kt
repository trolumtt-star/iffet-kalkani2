package com.iffet.kalkan

import android.content.Context

/** Tüm ayarlar ve zamanlayıcılar. Zamanlar "başlangıç anı" olarak saklanır, yani uygulama kapansa da süre işler. */
object Store {
    const val WAIT_MS = 24 * 3_600_000L     // kalkanı tamamen açmak için bekleme: 1 gün
    const val WAIT_USB_MS = 3_600_000L      // telefon bilgisayara USB ile bağlıyken: 1 saat
    const val OPEN_MS = 30 * 60_000L        // bekleme bitince kilidin açık kaldığı süre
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

    // --- Tuvalet kontrolü (hotspot) ---
    fun toiletEnabled(c: Context) = p(c).getBoolean("toilet_on", true)
    fun setToiletEnabled(c: Context, on: Boolean) = p(c).edit().putBoolean("toilet_on", on).apply()
    fun toiletBssid(c: Context): String? = p(c).getString("toilet_bssid", null)
    fun toiletSsid(c: Context) = p(c).getString("toilet_ssid", "") ?: ""
    fun toiletRssi(c: Context) = p(c).getInt("toilet_rssi", -50)
    fun setToilet(c: Context, bssid: String, ssid: String, rssi: Int) = p(c).edit()
        .putString("toilet_bssid", bssid).putString("toilet_ssid", ssid).putInt("toilet_rssi", rssi)
        .putBoolean("toilet_on", true).apply()
    fun toiletQuietUntil(c: Context) = p(c).getLong("toilet_quiet", 0L)
    fun setToiletQuiet(c: Context, ms: Long) = p(c).edit().putLong("toilet_quiet", TrustedClock.now(c) + ms).apply()

    // --- Yürüyüş molası ---
    fun walkEnabled(c: Context) = p(c).getBoolean("walk_on", false)
    fun setWalkEnabled(c: Context, on: Boolean) = p(c).edit().putBoolean("walk_on", on).apply()
    fun walkStart(c: Context) = p(c).getInt("walk_start", 9)   // saat
    fun walkEnd(c: Context) = p(c).getInt("walk_end", 1)
    fun setWalkHours(c: Context, s: Int, e: Int) = p(c).edit().putInt("walk_start", s).putInt("walk_end", e).apply()
    fun walksToday(c: Context) = p(c).getInt("walks_${dayKey(c)}", 0)
    fun addWalk(c: Context) = p(c).edit().putInt("walks_${dayKey(c)}", walksToday(c) + 1).apply()

    // --- Ekran polisi ---
    fun watchEnabled(c: Context) = p(c).getBoolean("watch_enabled", true)
    fun setWatchEnabled(c: Context, on: Boolean) = p(c).edit().putBoolean("watch_enabled", on).apply()

    /** Alarm çalıyor mu? Kaydedilir ki uygulama kapatılıp açılsa da alarm geri gelsin. */
    fun alarmActive(c: Context) = p(c).getBoolean("alarm_active", false)
    fun setAlarmActive(c: Context, on: Boolean) = p(c).edit().putBoolean("alarm_active", on).apply()

    /** "caught" = polis yakaladı (mutfak fotoğrafı), "urge" = ses tuşuyla dürtü alarmı (su bardağı fotoğrafı). */
    fun alarmMode(c: Context) = p(c).getString("alarm_mode", "caught") ?: "caught"
    fun setAlarmMode(c: Context, m: String) = p(c).edit().putString("alarm_mode", m).apply()
    /** Alarm 30 sn içinde çözülmedi ve aileye mesaj gitti mi (çözülünce "tamamladı" mesajı için). */
    fun alarmLate(c: Context) = p(c).getBoolean("alarm_late", false)
    fun setAlarmLate(c: Context, on: Boolean) = p(c).edit().putBoolean("alarm_late", on).apply()

    /** Polis alarmı çaldığında bulunulan oda (fotoğraf BAŞKA bir oda olmalı). Boş = bilinmiyor. */
    fun alarmFromRoom(c: Context) = p(c).getString("alarm_from_room", "") ?: ""
    fun setAlarmFromRoom(c: Context, id: String) = p(c).edit().putString("alarm_from_room", id).apply()

    fun urgeWins(c: Context) = p(c).getInt("urge_wins", 0)
    fun addUrgeWin(c: Context) = p(c).edit().putInt("urge_wins", urgeWins(c) + 1).apply()

    // --- Kaç kez korundu ---
    fun saves(c: Context) = p(c).getInt("saves", 0)

    /** Son kilidin sebebi (sadece telefonda durur; yanlış kilitleri bulmak için ana ekranda gösterilir). */
    fun lastLock(c: Context) = p(c).getString("last_lock", "") ?: ""
    fun setLastLock(c: Context, s: String) {
        val t = java.text.SimpleDateFormat("dd.MM HH:mm", java.util.Locale.US).format(java.util.Date(TrustedClock.now(c)))
        p(c).edit().putString("last_lock", "$t · $s").apply()
    }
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

    // --- Tam kilit: 1 gün (USB ile bilgisayara bağlıyken 1 saat) ---
    private fun req(c: Context) = p(c).getLong("unlock_req", 0L)
    private fun openAt(c: Context) = p(c).getLong("unlock_open_at", 0L)

    /** Telefon şu an bilgisayara USB ile bağlı mı? (Şarj adaptörü sayılmaz.) */
    fun usbConnected(c: Context): Boolean = try {
        val i = c.applicationContext.registerReceiver(null,
            android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
        i?.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0) == android.os.BatteryManager.BATTERY_PLUGGED_USB
    } catch (_: Exception) { false }

    fun requiredWaitMs(c: Context) = if (usbConnected(c)) WAIT_USB_MS else WAIT_MS

    fun requestUnlock(c: Context) {
        if (req(c) != 0L) return
        p(c).edit().putLong("unlock_req", TrustedClock.now(c)).remove("unlock_open_at").apply()
    }

    fun relock(c: Context) = p(c).edit().remove("unlock_req").remove("unlock_open_at").apply()

    /** Bekleme ne kadar kaldı (USB bağlıysa 1 saate göre). */
    fun pendingMsLeft(c: Context): Long {
        val r = req(c); if (r == 0L || openAt(c) != 0L) return 0
        val t = TrustedClock.now(c) - r
        return (requiredWaitMs(c) - t).coerceAtLeast(0)
    }

    /** Bekleme bittiyse kilit 30 dk açılır; bitince istek kendiliğinden silinir. */
    fun openMsLeft(c: Context): Long {
        val r = req(c); if (r == 0L) return 0
        val now = TrustedClock.now(c)
        var o = openAt(c)
        if (o == 0L) {
            if (now - r < requiredWaitMs(c)) return 0
            o = now
            p(c).edit().putLong("unlock_open_at", o).apply()
        }
        val left = o + OPEN_MS - now
        if (left <= 0) { relock(c); return 0 }
        return left
    }

    /** Kurulum bitmediyse her şey açık; bittiyse sadece 1 gün (USB'de 1 saat) bekledikten sonra 30 dk açık. */
    fun isUnlocked(c: Context) = !setupDone(c) || openMsLeft(c) > 0 || Remote.paused(c)

    /**
     * Acil şifreyle açılan "ayar modu": SADECE uygulama içi ayarlar (kelimeler, siteler, anahtarlar, modeller)
     * 30 dakika açılır. Erişilebilirlik, silme, ekran polisi ve aile bildirimi KAPATILAMAZ.
     */
    /** Acil şifre girildikten sonra ayarlar 30 dk BEKLEDİKTEN sonra 30 dk açılır. */
    const val SETTINGS_WAIT_MS = 30 * 60_000L
    const val SETTINGS_OPEN_MS = 30 * 60_000L

    /** Acil şifre girildi, açılmasına ne kadar kaldı (0 = bekleme yok). */
    fun settingsPendingMsLeft(c: Context): Long {
        val r = p(c).getLong("settings_req", 0L); if (r == 0L) return 0
        return (r + SETTINGS_WAIT_MS - TrustedClock.now(c)).coerceAtLeast(0)
    }

    fun settingsOpenMsLeft(c: Context): Long {
        val r = p(c).getLong("settings_req", 0L); if (r == 0L) return 0
        val now = TrustedClock.now(c)
        val openFrom = r + SETTINGS_WAIT_MS
        if (now < openFrom) return 0
        val left = openFrom + SETTINGS_OPEN_MS - now
        if (left <= 0) { p(c).edit().remove("settings_req").apply(); return 0 }
        return left
    }
    fun isSettingsUnlocked(c: Context) = isUnlocked(c) || settingsOpenMsLeft(c) > 0
    fun closeSettings(c: Context) = p(c).edit().remove("settings_req").apply()

    // --- Uygulama içi güncelleme: kurulum ekranı 5 dk kilide takılmasın ---
    fun allowSelfUpdate(c: Context) =
        p(c).edit().putLong("self_update_until", TrustedClock.now(c) + 5 * 60_000L).apply()
    fun selfUpdating(c: Context) = p(c).getLong("self_update_until", 0L) > TrustedClock.now(c)

    // --- Aile bildirimi (SMS) ---
    fun familyNumbers(c: Context): List<String> =
        splitList(p(c).getString("family_numbers", "") ?: "").map { it.filter { ch -> ch.isDigit() || ch == '+' } }
            .filter { it.length >= 7 }
    fun familyNumbersText(c: Context) = familyNumbers(c).joinToString("\n")
    fun familyName(c: Context) = p(c).getString("family_name", "") ?: ""
    fun familyTemplate(c: Context) = p(c).getString("family_template", null) ?: FamilyAlert.DEFAULT_TEMPLATE
    /** Gönderme yolları. Açmak serbest, kapatmak 48 saat. */
    fun familySms(c: Context) = p(c).getBoolean("family_sms", true)
    fun familyWa(c: Context) = p(c).getBoolean("family_wa", true)
    fun setFamilySms(c: Context, on: Boolean) = p(c).edit().putBoolean("family_sms", on).apply()
    fun setFamilyWa(c: Context, on: Boolean) = p(c).edit().putBoolean("family_wa", on).apply()

    fun familyLastSent(c: Context) = p(c).getLong("family_last", 0L)
    fun setFamilyLastSent(c: Context, t: Long) = p(c).edit().putLong("family_last", t).apply()

    /** Kilitliyken: sadece numara EKLEMEK serbest. Numara silmek, isim/mesaj değiştirmek 48 saat bekler. */
    fun familyIsStricter(c: Context, numbers: String, name: String, template: String): Boolean {
        val newNums = splitList(numbers).map { it.filter { ch -> ch.isDigit() || ch == '+' } }.toSet()
        // İsim ilk kez yazılıyorsa (boşsa) serbest
        val nameOk = name.trim() == familyName(c) || familyName(c).isBlank()
        return newNums.containsAll(familyNumbers(c)) && nameOk &&
            template.trim().ifEmpty { FamilyAlert.DEFAULT_TEMPLATE } == familyTemplate(c)
    }

    fun saveFamily(c: Context, numbers: String, name: String, template: String) {
        p(c).edit()
            .putString("family_numbers", splitList(numbers).joinToString("\n"))
            .putString("family_name", name.trim())
            .putString("family_template", template.trim().ifEmpty { FamilyAlert.DEFAULT_TEMPLATE })
            .apply()
    }

    // --- Arkadaş şifresi: güvendiğin biri koyar, sen bilmezsin. Girilirse beklemeden açılır. ---
    private fun hash(c: Context, pw: String): String {
        var salt = p(c).getString("partner_salt", null)
        if (salt == null) {
            salt = java.util.UUID.randomUUID().toString()
            p(c).edit().putString("partner_salt", salt).apply()
        }
        val d = java.security.MessageDigest.getInstance("SHA-256").digest((salt + pw).toByteArray())
        return d.joinToString("") { "%02x".format(it) }
    }

    fun hasPartner(c: Context) = p(c).getString("partner_hash", null) != null

    fun setPartner(c: Context, pw: String) {
        if (pw.isBlank()) p(c).edit().remove("partner_hash").apply()
        else p(c).edit().putString("partner_hash", hash(c, pw.trim())).apply()
    }

    /** Yanlış denemede 3 hak; 3 yanlışta 1 saat kilitlenir (şifre tahmin edilemesin). */
    fun partnerLockMsLeft(c: Context): Long =
        (p(c).getLong("partner_lock_until", 0L) - TrustedClock.now(c)).coerceAtLeast(0)

    fun tryPartner(c: Context, pw: String): Boolean {
        if (!hasPartner(c) || partnerLockMsLeft(c) > 0) return false
        if (hash(c, pw.trim()) == p(c).getString("partner_hash", null)) {
            // Acil şifre: 30 dk bekledikten sonra sadece uygulama içi ayarlar 30 dk açılır
            if (p(c).getLong("settings_req", 0L) == 0L)
                p(c).edit().putLong("settings_req", TrustedClock.now(c)).apply()
            p(c).edit().putInt("partner_fails", 0).apply()
            return true
        }
        val fails = p(c).getInt("partner_fails", 0) + 1
        val e = p(c).edit().putInt("partner_fails", fails % 3)
        if (fails >= 3) e.putLong("partner_lock_until", TrustedClock.now(c) + 3_600_000L)
        e.apply()
        return false
    }

    /**
     * Kilitliyken sadece kalkanı SIKILAŞTIRAN değişiklikler kaydedilir:
     * anahtar/kelime eklemek, izinli site silmek. Silmek/gevşetmek 48 saat bekler.
     */
    fun isStricter(c: Context, keys: String, models: String, words: String, allow: String): Boolean {
        val oldKeys = apiKeys(c).toSet()
        val newKeys = splitList(keys).toSet()
        val oldWords = extraWords(c).split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
        val newWords = words.split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
        val oldAllow = allowList(c).toSet()
        val newAllow = splitList(allow).mapNotNull { Detector.domainOf(it) }.toSet()
        val sameModels = splitList(models).ifEmpty { DEFAULT_MODELS } == models(c)
        return newKeys.containsAll(oldKeys) && newWords.containsAll(oldWords) &&
            oldAllow.containsAll(newAllow) && sameModels
    }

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
