package com.iffet.kalkan

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast

class KalkanService : AccessibilityService() {
    companion object {
        /** Mutfak ekranının alarmı susturabilmesi için. */
        @Volatile var instance: KalkanService? = null
            private set
    }

    /** Uygulamayı kapatmak/silmek için girilebilecek sistem ekranları. */
    private val settingsPkgs = setOf(
        "com.android.settings", "com.android.packageinstaller", "com.google.android.packageinstaller",
        "com.android.permissioncontroller", "com.google.android.permissioncontroller",
        "com.miui.securitycenter", "com.miui.packageinstaller", "com.coloros.safecenter",
        "com.oplus.safecenter", "com.huawei.systemmanager", "com.samsung.android.lool",
        "com.samsung.accessibility", "com.google.android.accessibility.suite"
    )

    /** Tarayıcıların adres çubuğu kimlikleri. */
    private val browsers = mapOf(
        "com.android.chrome" to listOf("com.android.chrome:id/url_bar"),
        "com.chrome.beta" to listOf("com.chrome.beta:id/url_bar"),
        "com.brave.browser" to listOf("com.brave.browser:id/url_bar"),
        "com.microsoft.emmx" to listOf("com.microsoft.emmx:id/url_bar"),
        "com.kiwibrowser.browser" to listOf("com.kiwibrowser.browser:id/url_bar"),
        "com.vivaldi.browser" to listOf("com.vivaldi.browser:id/url_bar"),
        "com.opera.browser" to listOf("com.opera.browser:id/url_field"),
        "com.opera.mini.native" to listOf("com.opera.mini.native:id/url_field"),
        "org.mozilla.firefox" to listOf("org.mozilla.firefox:id/mozac_browser_toolbar_url_view"),
        "com.sec.android.app.sbrowser" to listOf("com.sec.android.app.sbrowser:id/location_bar_edit_text"),
        "com.yandex.browser" to listOf("com.yandex.browser:id/bro_omnibar_address_title_text"),
        "com.duckduckgo.mobile.android" to listOf("com.duckduckgo.mobile.android:id/omnibarTextInput"),
        "com.mi.globalbrowser" to listOf("com.mi.globalbrowser:id/url")
    )

    // --- Güvenilir siteler/oyunlar: kalkan hiç karışmaz ---
    /** Ana ekrana uygulama olarak eklenen sitelerde adres çubuğu olmadığı için sayfa adından tanınır. */
    private val trustedTitles = listOf("world chaos", "geopolitics 3d", "sifir noktasi")
    /** Oyunların kendi uygulamaları (APK). */
    private val trustedPkgs = setOf("com.kaosstudios.sifirnoktasi", "com.kaosstudios.worldchaos")
    private val trustedDomains = setOf("world-chaos-geopolitics.onrender.com")
    private var lastTrusted = false
    private var lastTrustedPkg: String? = null
    private var lastTrustCheck = 0L
    /** Güvenilir sayfadan sonra ana ekrana çıkıldı mı (dönünce sayfa yeniden tanınmalı). */
    private var leftSinceTrust = false

    /** Sayfa yazısı taranmayan siteler (web uygulaması olarak da). Ekran polisi bunlarda da çalışır. */
    private val safePageTitles = listOf(
        "dramadizilerim", "drama dizilerim", "drama dizileri", "dramadizi", "asya dizileri", "kore dizileri",
        "animecix", "turkanime", "tranime", "anizm"
    )

    private fun isTrustedScreen(pkg: String): Boolean {
        val before = lastTrusted; val left = leftSinceTrust
        val r = computeTrusted(pkg)
        // Animeden (ana ekrana çıkmadan) başka sayfaya geçildi: büyük ihtimalle reklam yönlendirmesi
        if (before && !lastTrusted && !left) leftTrustedAt = android.os.SystemClock.elapsedRealtime()
        return r
    }

    // --- Reklam yönlendirmesi: animeden +18 siteye atılınca kilit yerine 5 sn geri dönme şansı ---
    private var leftTrustedAt = -1_000_000L
    private var adCover: android.view.View? = null
    private var adGrace = false

    private fun justLeftTrusted() = android.os.SystemClock.elapsedRealtime() - leftTrustedAt < 15_000L

    /** true dönerse kilit uygulanmaz: reklamın üstü kapatılır, geri dönülür; 5 sn sonra hâlâ açıksa kilitlenir. */
    private fun tryAdGrace(pkg: String, key: String): Boolean {
        if (adGrace) return true
        if (!justLeftTrusted()) return false
        adGrace = true
        showAdCover()
        main.postDelayed({ performGlobalAction(GLOBAL_ACTION_BACK) }, 300)
        main.postDelayed({
            if (adGrace) { if (adStillOpen(key)) performGlobalAction(GLOBAL_ACTION_BACK) else endAdGrace() }
        }, 2_500)
        main.postDelayed({
            if (adGrace) {
                val still = adStillOpen(key)
                endAdGrace()
                if (still) punish(pkg, Store.SITE_BAN_MS, "+18 reklam sayfası 5 saniyede kapanmadı.", "Site: ${key.take(80)}")
            }
        }, 5_000)
        return true
    }

    private fun endAdGrace() {
        adGrace = false
        lastUrl = ""; lastTitle = "" // açık sayfa baştan kontrol edilsin
        adCover?.let { v -> try { getSystemService(android.view.WindowManager::class.java).removeView(v) } catch (_: Exception) {} }
        adCover = null
    }

    private fun adStillOpen(key: String): Boolean {
        val root = appWindowRoot() ?: return false
        val pkg = root.packageName?.toString() ?: return false
        if (pkg !in browsers) return false
        val d = browsers[pkg]?.firstNotNullOfOrNull { id -> root.findAccessibilityNodeInfosByViewId(id).firstOrNull() }
            ?.text?.toString()?.let { Detector.domainOf(it) }
        if (d != null) return d == key || Detector.isBlockedDomain(d) || Detector.domainLooksAdult(d) || Store.isCachedAdult(this, d)
        val title = webTitle(root) ?: return false
        return Detector.hasBadWord(this, title, ageMark = false)
    }

    private fun showAdCover() {
        val v = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            gravity = android.view.Gravity.CENTER
            setPadding(dp(28), dp(28), dp(28), dp(28))
            background = gradientBg()
            isClickable = true
            addView(text("Reklam açıldı", 28f, true).apply { gravity = android.view.Gravity.CENTER })
            addView(text("Seni animene geri döndürüyorum, kilit yok.", 16f, color = C.GOLD_SOFT).apply { gravity = android.view.Gravity.CENTER })
        }
        val lp = android.view.WindowManager.LayoutParams(-1, -1,
            android.view.WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                android.view.WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            android.graphics.PixelFormat.OPAQUE)
        try { getSystemService(android.view.WindowManager::class.java).addView(v, lp); adCover = v } catch (_: Exception) {}
    }

    private fun computeTrusted(pkg: String): Boolean {
        if (pkg in trustedPkgs) { lastTrusted = true; lastTrustedPkg = pkg; return true }
        if (pkg !in browsers && !pkg.startsWith("org.chromium.webapk")) {
            // Klavye, bildirim vb. serbestliği bozmaz; ana ekrana çıkınca dönüşte sayfa yeniden tanınır
            if (pkg in homePkgs) leftSinceTrust = true
            return false
        }
        val now = android.os.SystemClock.elapsedRealtime()
        if (pkg == lastTrustedPkg && now - lastTrustCheck < 600) return lastTrusted
        if (pkg != lastTrustedPkg) lastTrusted = false // başka tarayıcının durumu taşınmasın
        lastTrustCheck = now
        lastTrustedPkg = pkg
        val root = try { rootInActiveWindow } catch (_: Exception) { null } ?: return lastTrusted

        // Adres çubuğu varsa (normal sekme) oradan
        val bar = browsers[pkg]?.firstNotNullOfOrNull { id ->
            root.findAccessibilityNodeInfosByViewId(id).firstOrNull()
        }
        val domain = bar?.text?.toString()?.let { Detector.domainOf(it) }
        if (domain != null) {
            leftSinceTrust = false
            lastTrusted = trustedDomains.any { domain == it || domain.endsWith(".$it") } || isAnimeDomain(domain)
            return lastTrusted
        }
        // Adres çubuğu yoksa (ana ekrana eklenmiş site) sayfa adından
        val title = webTitle(root)
        // Tam ekran video ya da onay penceresi: sayfa adı görünmez, son bilinen durum korunur (süre sınırı yok)
        if (title.isNullOrBlank()) return lastTrusted

        val t = Detector.normalize(title)
        val clean = !Detector.hasBadWord(this, title, ageMark = false)
        lastTrusted = when {
            trustedTitles.any { t.contains(it) } || isAnimeTitle(t, title) -> true
            bar != null || !clean -> false                 // normal sekmede başka sayfa ya da adında cinsel kelime var
            lastTrusted && !leftSinceTrust -> true         // aynı web uygulamasının menüsü ("Ana Sayfa" gibi adlar)
            else -> pageTexts(root).any { x -> Detector.normalize(x).let { n -> knownAnime.any { n.contains(it) } } }
        }
        leftSinceTrust = false
        return lastTrusted
    }

    // --- Anime ile ilgili her yer tamamen serbest (hiçbir kontrol yok). Hentai hariç. ---
    private val animeMarks = listOf("anime", "anizm", "animezim", "animecix", "crunchyroll", "donghua")
    private val hentaiMarks = listOf("hentai", "hanime", "ecchi", "nsfw", "rule34", "porn", "xxx", "18+", "+18", "sex")

    private fun isAnimeDomain(d: String): Boolean =
        animeMarks.any { d.contains(it) } && hentaiMarks.none { d.contains(it) } && !Detector.isBlockedDomain(d)

    /** Bilinen anime siteleri: sayfa adında "+18" yaş uyarısı olsa da serbest. */
    private val knownAnime = listOf("anizm", "animezim", "animecix", "turkanime", "tranime", "crunchyroll", "openani")

    private fun isAnimeTitle(normalized: String, raw: String): Boolean =
        (knownAnime.any { normalized.contains(it) } && !Detector.hasBadWord(this, raw, ageMark = false)) ||
        animeMarks.any { normalized.contains(it) } && hentaiMarks.none { normalized.contains(it) } &&
            !Detector.hasBadWord(this, raw)

    private fun webTitle(root: AccessibilityNodeInfo): String? {
        val q = ArrayDeque<AccessibilityNodeInfo>(); q.add(root)
        var seen = 0
        while (q.isNotEmpty() && seen < 300) {
            val n = q.removeFirst(); seen++
            if (n.className?.toString() == "android.webkit.WebView") {
                return (n.text ?: n.contentDescription)?.toString()
            }
            for (i in 0 until n.childCount) n.getChild(i)?.let { q.add(it) }
        }
        return null
    }

    /** Reddit ve bilinen istemcileri. */
    private val redditPkgs = setOf(
        "com.reddit.frontpage", "com.laurencedawson.reddit_sync", "com.laurencedawson.reddit_sync.pro",
        "com.rubenmayayo.reddit", "ml.docilealligator.infinityforreddit", "com.onelouder.baconreader",
        "com.andrewshu.android.reddit", "com.andrewshu.android.redditdonation", "free.reddit.news",
        "reddit.news", "com.consoleiq.relay", "me.edgan.redditslide", "o.o.joey", "com.phyrexian.sync"
    )

    /**
     * Uygulama içi güncelleme sırasında (5 dk): kurulum onay ekranına ve "bilinmeyen uygulamaları yükle"
     * izin sayfasına izin ver. Erişilebilirlik/yönetici sayfaları yine kapalı.
     */
    private fun selfUpdateScreen(pkg: String): Boolean {
        if (!Store.selfUpdating(this)) return false
        if (pkg.contains("packageinstaller")) return true
        val root = rootInActiveWindow ?: return false
        return listOf("Bilinmeyen", "bilinmeyen", "unknown apps", "Unknown apps", "Install unknown", "Bu kaynaktan izin ver", "Allow from this source")
            .any { root.findAccessibilityNodeInfosByText(it).isNotEmpty() } &&
            listOf("Erişilebilirlik", "Accessibility", "yönetici", "admin")
                .none { root.findAccessibilityNodeInfosByText(it).isNotEmpty() }
    }

    /** Telegram ve Telegram'ın bilinen kopyaları. */
    /** X (Twitter) ve bilinen istemcileri. */
    private val xPkgs = setOf(
        "com.twitter.android", "com.twitter.android.lite", "com.twitter.android.beta",
        "org.joinmastodon.android.twitter", "com.dimension.maskbook", "dev.dimension.flare",
        "com.jonjomckay.fritter", "com.zacharee1.nitter"
    )

    private val telegramPkgs = setOf(
        "org.telegram.messenger", "org.telegram.messenger.web", "org.telegram.messenger.beta",
        "org.thunderdog.challegram", "org.telegram.plus", "tw.nekomimi.nekogram", "xyz.nextalone.nagram",
        "com.exteragram.messenger", "org.forkgram.messenger", "it.octogram.android", "uz.unnarsx.cherrygram",
        "nekox.messenger", "org.telegram.bgram", "app.nicegram", "com.iMe.android"
    )

    /** Arama ekranları: telefon çalarken ayet ekranı geçici gizlenir. */
    private val callPkgs = setOf(
        "com.android.incallui", "com.google.android.dialer", "com.samsung.android.incallui",
        "com.android.dialer", "com.android.server.telecom", "com.huawei.contacts", "com.miui.voip"
    )

    /** Kısa video uygulamaları: kaydırma sayacı burada görünür, polis 5 dk'da bir bakar. */
    private val videoApps = mapOf(
        "com.zhiliaoapp.musically" to "TikTok", "com.ss.android.ugc.trill" to "TikTok",
        "com.zhiliaoapp.musically.go" to "TikTok Lite", "com.ss.android.ugc.aweme" to "TikTok",
        "com.instagram.android" to "Instagram", "com.instagram.lite" to "Instagram Lite",
        "com.google.android.youtube" to "YouTube", "com.facebook.katana" to "Facebook",
        "com.facebook.lite" to "Facebook Lite", "com.snapchat.android" to "Snapchat",
        "video.like" to "Likee", "com.kwai.video" to "Kwai", "com.kwai.bulldog" to "Kwai"
    )

    /** Polisin baktığı diğer riskli uygulamalar (sayaç yok). */
    private val otherWatched = setOf(
        "com.pinterest", "com.tumblr", "com.instagram.barcelona",
        "com.discord", "com.vkontakte.android", "com.bigo.live", "sg.bigo.live", "tv.periscope.android"
    )

    /** Hangi uygulamada kaç dakikada bir bakılsın. Listede olmayanlara (müzik, mesaj...) hiç bakılmaz. */
    private fun watchInterval(pkg: String): Long? = when {
        pkg in browsers -> if (browserLooksIncognito()) ScreenWatcher.INCOGNITO_INTERVAL_MS else ScreenWatcher.INTERVAL_MS
        pkg in videoApps || pkg in otherWatched -> ScreenWatcher.INTERVAL_MS
        else -> null
    }

    private fun browserLooksIncognito(): Boolean {
        val root = try { rootInActiveWindow } catch (_: Exception) { null } ?: return false
        if (inIncognito(root)) return true
        // Sekme düğmesinde/araç çubuğunda "gizli" yazıyor mu
        // ("Gizli"/"Özel" aranmaz: sayfalardaki "gizlilik", "özel fiyat" gibi yazılara takılır)
        return listOf("Incognito", "InPrivate")
            .any { root.findAccessibilityNodeInfosByText(it).isNotEmpty() }
    }

    private val counter by lazy { ScrollCounter(this) }
    private var lastScrollCount = 0L
    private val lastScrollIndex = HashMap<String, Int>()

    /** Video uygulamasındayken kaydırmayı say. */
    private fun countScroll(pkg: String, e: AccessibilityEvent) {
        val now = android.os.SystemClock.elapsedRealtime()
        val idx = e.fromIndex
        val prev = lastScrollIndex[pkg]
        val counted = if (idx >= 0 && e.toIndex >= 0) {
            // Liste/sayfa geçişi: görünen ilk öğe değiştiyse yeni video
            idx != prev && now - lastScrollCount > 450
        } else now - lastScrollCount > 900
        if (idx >= 0) lastScrollIndex[pkg] = idx
        if (!counted || prev == null && idx >= 0) return // ilk olay sadece başlangıç konumu
        lastScrollCount = now
        counter.increment(Store.addScroll(this, pkg))
    }

    private fun updateCounter(pkg: String) {
        if (pkg in videoApps && !island.isShowing && !shield.isShowing && !alarm.isShowing) {
            counter.show(Store.scrollsToday(this))
        } else if (counter.isShowing) counter.hide()
    }

    // --- Uygulama içi tarayıcı (Instagram'daki linkler Chrome'a hiç uğramadan burada açılıyor) ---
    private val linkApps = setOf("com.instagram.android", "com.instagram.lite", "com.instagram.barcelona",
        "com.facebook.katana", "com.facebook.lite")
    private val ownSites = listOf("instagram.com", "facebook.com", "meta.com", "threads.net", "threads.com", "fb.com", "whatsapp.com")
    private var lastLinkScan = 0L
    private var lastLinkBack = 0L

    private fun blockInAppLink(pkg: String, e: AccessibilityEvent): Boolean {
        val now = android.os.SystemClock.elapsedRealtime()
        val cls = e.className?.toString()?.lowercase() ?: ""
        val byClass = e.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            (cls.contains("browserlite") || cls.contains("inappbrowser"))
        if (!byClass) {
            if (now - lastLinkScan < 1_000L) return false
            lastLinkScan = now
        }
        val root = appWindowRoot() ?: return false
        if (root.packageName?.toString() != pkg) return false

        // Ekranda web sayfası + üstte yabancı bir site adresi varsa bu uygulama içi tarayıcıdır
        var web = false; var site: String? = null; var own = false; var seen = 0
        val q = ArrayDeque<AccessibilityNodeInfo>(); q.add(root)
        while (q.isNotEmpty() && seen < 400) {
            val n = q.removeFirst(); seen++
            if (n.className?.toString() == "android.webkit.WebView") { web = true; continue } // sayfanın içine bakma
            n.text?.toString()?.let { Detector.domainOf(it) }?.let { d ->
                if (ownSites.any { d == it || d.endsWith(".$it") }) own = true else if (site == null) site = d
            }
            for (i in 0 until n.childCount) n.getChild(i)?.let { q.add(it) }
        }
        if (own && site == null) return false                // Instagram'ın kendi yardım/giriş sayfası
        if (!byClass && !(web && site != null)) return false
        if (now - lastLinkBack < 900L) return true
        lastLinkBack = now
        performGlobalAction(GLOBAL_ACTION_BACK)
        Store.setLastLock(this, "Uygulama içindeki link kapatıldı (ceza yok).\nUygulama: ${appLabel(pkg)}" + (site?.let { "\nSite: $it" } ?: ""))
        toast("${appLabel(pkg)} içindeki linkler kapalı. Kaydır geç kardeşim.")
        return true
    }

    private val powerGuard by lazy { PowerGuard(this) { inCall || alarm.isShowing } }

    val whatsApp by lazy {
        WhatsAppSender(this) { busy ->
            if (shield.isShowing) shield.setHiddenForCall(busy)
            if (alarm.isShowing) alarm.setHidden(busy)
        }
    }

    private val walk by lazy {
        WalkCoach(this, busy = { inCall || alarm.isShowing || shield.isShowing || !walkHere() },
            where = { lastSeenApp }, place = { stillPlace() })
    }

    /** Uzun oturma uyarısı: nerede sadece titreşim, nerede yürüyüş ekranı. */
    private fun stillPlace(): Int {
        if (inCall || alarm.isShowing || shield.isShowing || adGrace) return WalkCoach.PLACE_BUSY
        val power = getSystemService(android.os.PowerManager::class.java)
        if (power?.isInteractive != true) {
            if (try { audioMgr.isMusicActive } catch (_: Exception) { false }) return WalkCoach.PLACE_SOFT
            // Şarjda ya da 30 dk'dır dokunulmadı: telefon bir yere bırakılmış, sen oturuyor olmayabilirsin
            val charging = getSystemService(android.os.BatteryManager::class.java)?.isCharging == true
            val idle = android.os.SystemClock.elapsedRealtime() - lastTouch > 30 * 60_000L
            return if (charging || idle) WalkCoach.PLACE_AWAY else WalkCoach.PLACE_FULL
        }
        if (walkHere()) return WalkCoach.PLACE_FULL
        val pkg = lastSeenApp.substringBefore(" · ")
        if (pkg in browsers || pkg in walkFreeApps || pkg in trustedPkgs || pkg.startsWith("org.chromium.webapk")) return WalkCoach.PLACE_SOFT
        val game = try {
            packageManager.getApplicationInfo(pkg, 0).category == android.content.pm.ApplicationInfo.CATEGORY_GAME
        } catch (_: Exception) { false }
        return if (game) WalkCoach.PLACE_SOFT else WalkCoach.PLACE_FULL
    }
    /** Yürüyüş ekranında göstermek için: muafiyet kontrolünde görülen uygulama. */
    @Volatile private var lastSeenApp = "?"

    // --- Yürüyüş molasının araya GİRMEDİĞİ yerler (engeller ve polis buralarda da çalışır) ---
    private val walkFreeApps = setOf(
        // TikTok, YouTube
        "com.zhiliaoapp.musically", "com.ss.android.ugc.trill", "com.zhiliaoapp.musically.go", "com.ss.android.ugc.aweme",
        "com.google.android.youtube", "com.google.android.apps.youtube.music",
        // Anime
        "com.crunchyroll.crunchyroid",
        // Yapay zeka araçları
        "com.anthropic.claude", "com.openai.chatgpt", "com.google.android.apps.bard", "com.microsoft.copilot",
        "ai.perplexity.app.android", "com.deepseek.chat", "ai.x.grok", "com.google.android.apps.googleassistant",
        // Gemini çoğu telefonda Google uygulamasının içinde açılır
        "com.google.android.googlequicksearchbox", "com.google.android.apps.gemini",
        "com.microsoft.bing", "com.mistral.chat", "ai.character.app", "com.qwen.chat"
    )
    private val walkFreeSites = listOf(
        "youtube.com", "youtu.be", "tiktok.com",
        "animecix", "turkanime", "tranime", "anizm", "crunchyroll", "openani",
        "claude.ai", "chatgpt.com", "openai.com", "gemini.google.com", "aistudio.google.com", "copilot.microsoft.com",
        "perplexity.ai", "deepseek.com", "grok.com", "poe.com"
    )

    /** O an ekranda gerçekten açık olan uygulama penceresi (klavye, bildirim vb. değil). */
    private fun appWindowRoot(): AccessibilityNodeInfo? = try {
        val apps = windows.filter { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION }
        (apps.firstOrNull { it.isFocused } ?: apps.firstOrNull { it.isActive } ?: apps.firstOrNull())?.root
    } catch (_: Exception) { null }

    /** Yürüyüşün geldiği uygulamalar: SADECE Instagram ve tarayıcılar (anime/oyun/yapay zeka siteleri hariç). */
    private val walkApps = setOf("com.instagram.android", "com.instagram.lite")
    private val walkFreeGameSites = listOf(
        "world-chaos-geopolitics", "onrender.com", "poki.", "crazygames", "y8.com", "friv", "itch.io", "agar.io",
        "slither.io", "krunker", "chess.com", "lichess", "miniclip", "armorgames", "kongregate", "gamedistribution"
    )

    /** Yürüyüş şu an gelebilir mi? Sadece ekran açıkken, Instagram'da ya da tarayıcıdaki "serbest olmayan" sitelerde. */
    private fun walkHere(): Boolean {
        val power = getSystemService(android.os.PowerManager::class.java)
        if (power?.isInteractive != true) { lastSeenApp = "ekran kapalı"; return false }
        val root = appWindowRoot() ?: try { rootInActiveWindow } catch (_: Exception) { null }
        val pkg = root?.packageName?.toString() ?: foregroundPkg ?: return false
        lastSeenApp = pkg
        if (pkg in walkApps) return true
        if (pkg !in browsers || root == null) return false                 // tarayıcı değil: gelmez
        val bar = browsers[pkg]?.firstNotNullOfOrNull { id -> root.findAccessibilityNodeInfosByViewId(id).firstOrNull() }
            ?: return false                                                // adres çubuğu yok = ana ekrana eklenmiş web uygulaması (Animecix vb.)
        val domain = bar.text?.toString()?.let { Detector.domainOf(it) } ?: return true
        lastSeenApp = "$pkg · $domain"
        if (walkFreeSites.any { domain.contains(it) }) return false        // anime, yapay zeka, YouTube/TikTok
        if (walkFreeGameSites.any { domain.contains(it) }) return false    // oyun siteleri
        return true
    }

    private val shield by lazy { ShieldOverlay(this) }
    private val alarm by lazy {
        AlarmOverlay(this, onSeatTimeout = { seatTimeout() }, onLate = { mode ->
            FamilyAlert.important(this, when (mode) {
                "urge" -> "dürtü alarmını 30 saniye içinde kapatmadı (su bardağının fotoğrafını çekmedi)"
                "seat" -> "tuvalette 30 saniye içinde oturduğu yerin fotoğrafını çekmedi"
                else -> "30 saniye içinde tuvaletten çıkıp mutfağın fotoğrafını çekmedi"
            })
        })
    }

    /** Geç kalınan alarm sonunda çözüldüyse: "tamamladı" mesajı. */
    private fun reportResolved() {
        if (Store.alarmLate(this)) {
            FamilyAlert.important(this, "geç de olsa kontrolü tamamladı ✓")
            Store.setAlarmLate(this, false)
        }
    }

    /** Tuvalet kontrolü: hotspot'a 1 dk yakın kalınca "oturduğun yeri çek" alarmı. */
    @Volatile private var lastTouch = 0L

    private val toilet by lazy {
        ToiletWatcher(this, lastTouch = { lastTouch }) {
            if (!alarm.isShowing && !shield.isShowing && !inCall) {
                performGlobalAction(GLOBAL_ACTION_HOME)
                main.postDelayed({ alarm.show("seat") }, 300)
            }
        }
    }

    /** 60 sn içinde oturduğu yerin fotoğrafını çekmedi: telefon 10 dk kilit. */
    // --- Alarm çalarken sinyalle konum takibi: tuvaletten çıktıysa alarm susar ---
    private var leftStreak = 0
    private val alarmRoomWatch = object : Runnable {
        override fun run() {
            val mode = Store.alarmMode(this@KalkanService)
            if (alarm.isShowing && (mode == "seat" || mode == "toilet") && !inCall) {
                ToiletWatcher.requestScan(this@KalkanService)
                val where = Rooms.classify(this@KalkanService, ToiletWatcher.scanMap(this@KalkanService))
                leftStreak = if (where == Rooms.Where.OTHER) leftStreak + 1 else 0
                if (leftStreak >= 2) { leftStreak = 0; leftToilet(); }
            } else leftStreak = 0
            main.postDelayed(this, 5_000L)
        }
    }

    /** Alarm çalarken art arda 2 kez net başka oda görüldü: tuvaletten çıkmış. */
    private fun leftToilet() {
        alarm.stop()
        toilet.reset()
        Store.setToiletQuiet(this, 20 * 60_000L)
        reportResolved()
        toast("Tuvaletten çıktın, aferin. Alarm sustu.") // kilit yok
    }

    /** Süre doldu: hâlâ tuvalette (ya da kararsız) ve fotoğraf çekmedi -> telefon 10 dk kilit. */
    private fun seatTimeout() {
        alarm.stop()
        Store.setAlarmLate(this, false)
        FamilyAlert.important(this, "tuvalette oturduğu yerin fotoğrafını hiç çekmedi, telefonu 10 dakika kilitlendi")
        toilet.reset()
        Store.setToiletQuiet(this, 20 * 60_000L)
        shield.show("Fotoğraf çekmedin. Telefon 10 dakika kilitli.", 10 * 60_000L)
    }

    /** Oturduğu yerin fotoğrafı kontrol edildi. */
    fun seatResult(inToilet: Boolean) {
        alarm.stop()
        toilet.reset()
        if (inToilet) {
            main.postDelayed({ alarm.show("toilet") }, 800) // mutfağa git, mutfak fotoğrafı
        } else {
            Store.setToiletQuiet(this, 20 * 60_000L)
            reportResolved()
        }
    }
    private val island by lazy { PoliceIsland(this) }
    private var foregroundPkg: String? = null

    private val watcher by lazy {
        ScreenWatcher(this, island,
            foreground = { foregroundPkg },
            intervalFor = { pkg -> watchInterval(pkg) },
            onCheckStart = { counter.hide() },
            onCheckEnd = { foregroundPkg?.let { updateCounter(it) } },
            canCheckNow = { pkg ->
                pkg != packageName && pkg !in homePkgs && pkg !in callPkgs && pkg !in settingsPkgs &&
                    pkg != "com.android.systemui" && !shield.isShowing && !alarm.isShowing && !inCall &&
                    !(lastTrusted && pkg == lastTrustedPkg) && !adGrace && !justLeftTrusted()
            },
            onCaught = { pkg -> caughtByPolice(pkg) })
    }

    /** Kamera uygulamaları: mutfak fotoğrafı çekilirken alarm ekranı geçici gizlenir. */
    private val cameraPkgs: Set<String> by lazy {
        listOf(Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE),
            Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
            .flatMap { packageManager.queryIntentActivities(it, 0) }
            .map { it.activityInfo.packageName }.toSet()
    }

    private fun caughtByPolice(pkg: String) {
        Store.setLastLock(this, "Ekran polisi yakaladı.\nUygulama: ${appLabel(pkg)}" + (lastDomain?.let { "\nSite: $it" } ?: ""))
        FamilyAlert.caught(this, "ekran polisi telefonunda kışkırtıcı içerik yakaladı")
        if (pkg !in homePkgs) Store.ban(this, pkg, TrustedClock.now(this) + Store.SITE_BAN_MS)
        Store.addSave(this)
        performGlobalAction(GLOBAL_ACTION_HOME)
        main.postDelayed({ alarm.show("caught") }, 300)
    }

    /** Mutfak fotoğrafı onaylandı. */
    fun kitchenDone() {
        val urge = Store.alarmMode(this) == "urge"
        if (Store.alarmMode(this) == "toilet") { Store.setToiletQuiet(this, 20 * 60_000L); toilet.reset() }
        alarm.stop()
        reportResolved()
        if (urge) Store.addUrgeWin(this)
        if (Store.alarmMode(this) == "toilet") { toast("Aferin, tuvaletten çıktın. Alarm sustu."); return } // tuvalet: kilit yok
        main.postDelayed({
            shield.show(if (urge) "Helal olsun, dürtüne yenilmedin! Suyunu iç, 2 dakika ayetlerle sakinleş."
                else "Aferin, kalktın. Şimdi 2 dakika ayetlerle sakinleş.")
        }, 1500)
    }

    // --- Arama gelince (telefon ya da WhatsApp) tüm kalkan ekranları çekilir ---
    private val audioMgr by lazy { getSystemService(android.media.AudioManager::class.java) }
    @Volatile private var inCall = false

    private val callWatch = object : Runnable {
        override fun run() {
            Owner.sync(this@KalkanService)
            val now = try { audioMgr.mode != android.media.AudioManager.MODE_NORMAL } catch (_: Exception) { false }
            if (now != inCall) {
                inCall = now
                if (shield.isShowing) shield.setHiddenForCall(now)
                if (alarm.isShowing) alarm.setHidden(now, forCall = true)
                if (now) { island.hide(); counter.hide() }
                walk.setHidden(now)
                if (now) powerGuard.hide()
            }
            main.postDelayed(this, 700)
        }
    }

    // --- Ses %0'dayken ses kısma tuşuna hızlıca 3 kez basınca: dürtü alarmı ---
    private val volPresses = ArrayDeque<Long>()

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (Remote.paused(this)) return false
        if (event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN && event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            // Sadece ses zaten %0'dayken sayılır (müzik dinlerken sesi kısmak alarm çaldırmasın)
            val vol = try { audioMgr.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) } catch (_: Exception) { 1 }
            if (vol > 0 || inCall) { volPresses.clear(); return false }
            val now = android.os.SystemClock.elapsedRealtime()
            volPresses.addLast(now)
            while (volPresses.isNotEmpty() && now - volPresses.first() > 1500) volPresses.removeFirst()
            if (volPresses.size >= 3) {
                volPresses.clear()
                if (!alarm.isShowing) {
                    performGlobalAction(GLOBAL_ACTION_HOME)
                    main.postDelayed({ alarm.show("urge") }, 300)
                }
            }
        }
        return false // ses tuşu normal çalışmaya devam eder
    }

    private val main = Handler(Looper.getMainLooper())
    private var lastSettingsScan = 0L
    private var lastBrowserScan = 0L
    private var lastUrl = ""
    private var lastKick = 0L

    private val homePkgs: Set<String> by lazy {
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        packageManager.queryIntentActivities(i, 0).map { it.activityInfo.packageName }.toSet()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        Store.migrate(this)
        TrustedClock.syncFromNetwork(this)
        instance = this
        watcher.start()
        main.post(callWatch)
        main.post(alarmRoomWatch)
        walk.start()
        toilet.start()
        // Uygulama kapatılıp açıldıysa ve alarm çalıyorduysa geri gelsin
        if (Store.alarmActive(this)) main.postDelayed({ alarm.show() }, 1000)
        toast("İffet Kalkanı aktif. Allah yardımcın olsun 🤲")
    }

    private fun blockIncognito(pkg: String) {
        performGlobalAction(GLOBAL_ACTION_BACK)
        kick(pkg, 0L, "Gizli sekme engelli. Saklanacak bir şeyin olmasın kardeşim.")
    }

    /** Ekranda (sayfa içi dahil) gizli modda olunduğunu gösteren yazı var mı? */
    private fun inIncognito(root: AccessibilityNodeInfo): Boolean {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var seen = 0
        while (queue.isNotEmpty() && seen < 400) {
            val n = queue.removeFirst(); seen++
            for (t in listOf(n.text, n.contentDescription)) {
                if (t != null && Detector.isIncognitoScreen(Detector.normalize(t.toString()))) return true
            }
            for (i in 0 until n.childCount) n.getChild(i)?.let { queue.add(it) }
        }
        return false
    }

    /** Uzaktan duraklatıldı / açıldı. */
    fun onPauseChanged(paused: Boolean) {
        if (paused) {
            island.hide(); counter.hide(); shield.hide()
            if (alarm.isShowing) alarm.stop()
            FamilyAlert.important(this, "kalkanı uzaktan duraklattı")
            toast("İffet Kalkanı duraklatıldı.")
        } else {
            toast("İffet Kalkanı yeniden açıldı. Allah yardımcın olsun 🤲")
        }
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        e ?: return
        if (Remote.paused(this)) { Remote.refresh(this); return } // duraklatıldıysa hiçbir şey yapma
        val pkg = e.packageName?.toString() ?: return

        // Kapatma menüsü / güvenli mod penceresi
        if (PowerGuard.isSystemPkg(pkg) && (e.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
                e.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)) powerGuard.onSystemWindow()

        // Ekran polisi ve alarm için: hangi uygulama önde, telefon kullanılıyor mu
        if (pkg != "com.android.systemui") {
            watcher.noteActivity()
            if (e.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED || e.eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED ||
                e.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED || e.eventType == AccessibilityEvent.TYPE_TOUCH_INTERACTION_START) {
                lastTouch = android.os.SystemClock.elapsedRealtime()
            }
            // Kendi kapsül/alarm pencerelerimiz önde sayılmasın, sadece kendi ekranlarımız (Activity) sayılsın
            val ownOverlay = pkg == packageName && e.className?.toString()?.endsWith("Activity") != true
            if (e.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && !ownOverlay) {
                foregroundPkg = pkg
                watcher.noteForeground(pkg)
                updateCounter(pkg)
                if (alarm.isShowing && !whatsApp.sending && !inCall) {
                    val call = pkg in callPkgs
                    // Uygulama içi güncelleme sırasında kurulum ekranı da görünsün
                    val installing = pkg.contains("packageinstaller") && Store.selfUpdating(this)
                    alarm.setHidden(call || pkg in cameraPkgs || pkg == packageName || installing, forCall = call)
                }
            }
        }

        if (pkg == packageName || pkg == "com.android.systemui") return

        if (e.eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED && pkg in videoApps) {
            countScroll(pkg, e)
            return
        }

        // Güvenilir site/oyun (ör. WORLD CHAOS): içerideyken HİÇBİR kontrol yapılmaz
        if (isTrustedScreen(pkg)) return

        val now = TrustedClock.now(this)
        TrustedClock.syncFromNetwork(this) // 15 dakikada bir internetten saati düzeltir
        Remote.refresh(this)               // 3 saatte bir uzaktan engel listesini çeker

        if (e.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && shield.isShowing) {
            shield.setHiddenForCall(pkg in callPkgs)
        }

        // 1) Yasaklı uygulamaya girmeye çalışıyor
        if (e.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val until = Store.bannedUntil(this, pkg)
            if (until > now) {
                kick(pkg, until, "Bu uygulama şu an kilitli. Biraz sabret.")
                return
            }
        }

        // 1b) Telegram, X, Reddit ve uzaktan eklenen uygulamalar tamamen engelli
        val blockedName = when (pkg) {
            in telegramPkgs -> "Telegram"
            in xPkgs -> "X (Twitter)"
            in redditPkgs -> "Reddit"
            else -> Remote.blockedApps(this)[pkg]
        }
        if (blockedName != null) {
            val name = blockedName
            if (e.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) kick(pkg, 0L, "$name engelli. O kapıyı kapattın, açma.")
            return
        }

        // 1b2) Instagram/Facebook/Threads içindeki tarayıcı: dış linkler açılmaz
        if (pkg in linkApps && blockInAppLink(pkg, e)) return

        // 1c) Gizli sekme açmaya basıldı (tarayıcı menüsünde ya da uygulama simgesine uzun basınca)
        if (e.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED) {
            val clicked = Detector.normalize((e.text?.joinToString(" ") ?: "") + " " + (e.contentDescription ?: ""))
            if (Detector.isIncognitoButton(clicked)) {
                blockIncognito(pkg)
                return
            }
        }

        // 2) Kilitliyken bu uygulamanın ayarlarına / silme ekranına girmeye çalışıyor
        if (pkg in settingsPkgs && !Store.isUnlocked(this) && now - lastSettingsScan > 300) {
            lastSettingsScan = now
            if (screenMentionsUs() && !selfUpdateScreen(pkg)) {
                performGlobalAction(GLOBAL_ACTION_BACK)
                performGlobalAction(GLOBAL_ACTION_HOME)
                toast("Kalkan kilitli. Kapatmak için uygulamadan 1 günlük bekleme başlatman gerekiyor.")
                return
            }
        }

        // Aileye WhatsApp mesajı gönderilirken WhatsApp'a karışma
        if (whatsApp.sending && pkg.startsWith("com.whatsapp")) return

        // 3) Klavyeyle +18 bir şey yazdı (her uygulamada)
        if (e.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED && !e.isPassword) {
            val txt = e.text?.joinToString(" ") ?: ""
            if (txt.isNotBlank() && Detector.hasBadWord(this, txt)) {
                punish(pkg, Store.TYPE_BAN_MS, "+18 bir şey yazdın.")
                return
            }
        }

        // 4) Tarayıcıda açılan site
        if (pkg in browsers && now - lastBrowserScan > 700) {
            lastBrowserScan = now
            checkBrowser(pkg)
        }
    }

    private var lastDomain: String? = null
    private var lastTitle = ""

    private fun checkBrowser(pkg: String) {
        if (adGrace) return // reklam kapatılıyor
        val root = rootInActiveWindow ?: return
        if (inIncognito(root)) { blockIncognito(pkg); return }

        val node = browsers[pkg]!!.firstNotNullOfOrNull { id ->
            root.findAccessibilityNodeInfosByViewId(id).firstOrNull()
        }

        if (node == null) lastDomain = null // web uygulaması: alan adı bilinmiyor

        // --- A) Adres çubuğu ---
        if (node != null && !node.isFocused) { // odaktaysa kullanıcı yazıyor; onu klavye koruması kontrol ediyor
            val text = node.text?.toString()?.trim().orEmpty()
            if (text.isNotEmpty() && text != lastUrl) {
                lastUrl = text
                lastTitle = ""
                val domain = Detector.domainOf(text)
                lastDomain = domain
                if (domain != null && Store.isAllowed(this, domain)) return // kullanıcının izin verdiği site
                if (domain != null && (Detector.isRedditDomain(domain) || Remote.domainBlock(this, domain) != null)) {
                    if (tryAdGrace(pkg, domain)) return
                    val name = if (Detector.isRedditDomain(domain)) "Reddit" else Remote.domainBlock(this, domain)
                    kick(pkg, 0L, "$name engelli. O kapıyı kapattın, açma.")
                    return
                }
                if (domain != null && Detector.isTelegramDomain(domain)) {
                    if (tryAdGrace(pkg, domain)) return
                    kick(pkg, 0L, "Telegram engelli. O kapıyı kapattın, açma.")
                    return
                }
                if (domain != null && Detector.isXDomain(domain)) {
                    if (tryAdGrace(pkg, domain)) return
                    kick(pkg, 0L, "X (Twitter) engelli. O kapıyı kapattın, açma.")
                    return
                }

                if (Detector.hasBadWord(this, text) || (domain != null && Detector.domainLooksAdult(domain))) {
                    domain?.let { Store.cacheDomain(this, it, true) }
                    if (tryAdGrace(pkg, domain ?: text)) return
                    punish(pkg, Store.SITE_BAN_MS, "+18 bir site açmaya çalıştın.", "Site: ${text.take(80)}")
                    return
                }
                if (domain != null) when {
                    Detector.isSafeDomain(domain) -> Unit // güvenli liste, eski hatalı hafızadan önce gelir
                    Detector.isBlockedDomain(domain) || Store.isCachedAdult(this, domain) -> {
                        if (tryAdGrace(pkg, domain ?: text)) return
                    punish(pkg, Store.SITE_BAN_MS, "+18 bir site açmaya çalıştın.", "Site: ${text.take(80)}")
                        return
                    }
                    Store.isCachedSafe(this, domain) -> Unit
                    else -> GeminiChecker.check(this, domain) {
                        // Cevap gelene kadar animeye dönüldüyse ceza yok (site hafızada, bir dahakine direkt engellenir)
                        if (!isTrustedScreen(pkg) && !tryAdGrace(pkg, domain))
                            punish(pkg, Store.SITE_BAN_MS, "Bu site (+18) olarak tespit edildi: $domain")
                    }
                }
            }
        }

        // --- B) Sayfanın adı ve üstte yazan başlıklar. Gemini çalışmasa bile bu her zaman çalışır. ---
        // Ör: doeda.com açıldı, başlıkta "TÜRKİYENİN EN BÜYÜK P*RNO SİTESİ" yazıyor -> at, 5 dk kilitle.
        lastDomain?.let {
            if (Store.isAllowed(this, it)) return
            // Güvenli sitelerde sayfa yazısı taranmaz; arama motorlarında taranır (+18 arama sonuçları için)
            if (Detector.isSafeDomain(it) && !Detector.isSearchEngine(it)) return
        }
        val texts = pageTexts(root)
        if (texts.isEmpty()) return
        // Güvenli siteler web uygulaması olarak açıldığında (adres çubuğu yok) sayfa adından tanınır
        val titleN = Detector.normalize(texts.first())
        if (safePageTitles.any { titleN.contains(it) }) return
        val joined = texts.joinToString("\n")
        if (joined == lastTitle) return
        lastTitle = joined
        // Sayfa adında "+18" sayılır; sayfa içindeki yaş onayı/rozet yazısında sayılmaz (cinsel kelimeler her yerde sayılır)
        val pageName = webTitle(root)?.trim()
        val hit = texts.firstOrNull { Detector.hasBadWord(this, it, ageMark = it == pageName) }
        if (hit != null) {
            lastDomain?.let { Store.cacheDomain(this, it, true) } // bir dahaki sefere adresten direkt engellensin
            if (tryAdGrace(pkg, lastDomain ?: pageName ?: "")) return
            punish(pkg, Store.SITE_BAN_MS, "Bu sitenin adında/başlığında +18 içerik var.",
                "Sayfa: ${lastDomain ?: pageName ?: "?"}\nTakılan yazı: ${hit.take(80)}")
        }
    }

    /**
     * Web sayfasının adını (<title>) ve sayfanın üst kısmındaki ilk yazıları toplar.
     * Tarayıcılar sayfa adını web içeriğinin kök düğümüne koyar.
     */
    private fun pageTexts(root: AccessibilityNodeInfo): List<String> {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var web: AccessibilityNodeInfo? = null
        var seen = 0
        while (queue.isNotEmpty() && seen < 300) {
            val n = queue.removeFirst(); seen++
            if (n.className?.toString() == "android.webkit.WebView") { web = n; break }
            for (i in 0 until n.childCount) n.getChild(i)?.let { queue.add(it) }
        }
        web ?: return emptyList()

        val out = ArrayList<String>()
        (web.text ?: web.contentDescription)?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out.add(it) }

        // Sayfanın üstündeki ilk 15 yazı (logo yazısı, büyük başlık, menü...)
        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.add(web)
        seen = 0
        while (stack.isNotEmpty() && seen < 200 && out.size < 15) {
            val n = stack.removeFirst(); seen++
            if (n !== web) {
                (n.text ?: n.contentDescription)?.toString()?.trim()
                    ?.takeIf { it.length in 2..300 }?.let { out.add(it) }
            }
            for (i in 0 until n.childCount) n.getChild(i)?.let { stack.add(it) }
        }
        return out
    }

    private fun screenMentionsUs(): Boolean {
        val root = rootInActiveWindow ?: return false
        return root.findAccessibilityNodeInfosByText("ffet Kalkan").isNotEmpty()
    }

    /** Ana ekranı ve sistem ekranlarını asla yasaklamayız, yoksa telefon kilitlenir. */
    private fun canBan(pkg: String) = pkg !in settingsPkgs && pkg !in homePkgs

    private fun punish(pkg: String, ms: Long, reason: String, detail: String = "") {
        Store.setLastLock(this, "$reason\nUygulama: ${appLabel(pkg)}" + (if (detail.isBlank()) "" else "\n$detail"))
        // +18 site (kesin yakalama) -> aileye SMS. Klavye kelimeleri için gitmez.
        if (ms == Store.SITE_BAN_MS) FamilyAlert.caught(this, "+18 bir siteye girmeye çalıştı")
        val until = TrustedClock.now(this) + ms
        if (canBan(pkg)) Store.ban(this, pkg, until)
        lastUrl = "" // yasak bitip geri dönünce aynı sekme tekrar kontrol edilsin
        lastTitle = ""
        if (pkg in browsers) performGlobalAction(GLOBAL_ACTION_BACK)
        performGlobalAction(GLOBAL_ACTION_HOME)
        // Ekranı 2 dakika ayetler kaplar
        main.postDelayed({ shield.show(reason) }, 250)
    }

    private fun kick(pkg: String, until: Long, reason: String) {
        if (pkg in browsers) performGlobalAction(GLOBAL_ACTION_BACK)
        performGlobalAction(GLOBAL_ACTION_HOME)

        if (shield.isShowing || alarm.isShowing) return // ayet/alarm ekranı zaten her şeyi kaplıyor
        val now = TrustedClock.now(this)
        if (now - lastKick < 1500) return // uyarı ekranı zaten açılıyor
        lastKick = now

        val i = Intent(this, WarningActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra("app", appLabel(pkg))
            .putExtra("until", if (canBan(pkg)) until else 0L)
            .putExtra("reason", reason)
        main.postDelayed({ startActivity(i) }, 300)
    }

    private fun appLabel(pkg: String): String = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (_: Exception) { pkg }

    private fun toast(msg: String) = main.post { Toast.makeText(this, msg, Toast.LENGTH_LONG).show() }

    override fun onInterrupt() {}

    /** Erişilebilirlik izni kapatılınca çağrılır. Kilitliyken kapatıldıysa aile haberdar olur. */
    override fun onUnbind(intent: Intent?): Boolean {
        if (Store.setupDone(this) && !Store.isUnlocked(this)) {
            FamilyAlert.important(this, "kalkanı kilitliyken kapattı (erişilebilirlik izni kaldırıldı)")
        }
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        endAdGrace()
        powerGuard.stop()
        watcher.stop()
        main.removeCallbacks(callWatch)
        main.removeCallbacks(alarmRoomWatch)
        walk.stop()
        toilet.stop()
        island.hide()
        val alarmWasOn = Store.alarmActive(this)
        alarm.stop()
        Store.setAlarmActive(this, alarmWasOn) // alarm durumu korunur, servis geri açılınca devam eder
        shield.hide()
        super.onDestroy()
    }
}
