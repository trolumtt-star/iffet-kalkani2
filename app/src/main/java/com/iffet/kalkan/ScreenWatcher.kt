package com.iffet.kalkan

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Base64
import android.view.Display
import java.io.ByteArrayOutputStream
import kotlin.concurrent.thread

/**
 * EKRAN POLİSİ: SADECE riskli uygulamalarda (TikTok, Instagram, tarayıcılar...) ekran görüntüsü alır
 * ve Gemini'ye "ekranda kışkırtıcı bir şey var mı?" diye sorar. Müzik, mesaj vb. uygulamalara karışmaz.
 *
 *  - Uygulamaya girdikten 30 sn sonra ilk kontrol, sonra o uygulamanın aralığıyla (5 dk / gizli sekmede 2 dk).
 *  - Sadece ekran açık, kilit açık ve son 1 dakikada telefon kullanılmışken bakar.
 *  - Ekran görüntüsü alınırken üstte polis kapsülü çıkar ve ekrana dokunulamaz.
 *  - Görüntü sadece Gemini'ye gönderilir, telefona kaydedilmez.
 *  - Android 11 ve üstü gerekir (ekran görüntüsü izni).
 */
class ScreenWatcher(
    private val svc: AccessibilityService,
    private val island: PoliceIsland,
    private val foreground: () -> String?,
    /** Bu uygulama kaç dakikada bir kontrol edilsin? null = hiç kontrol etme. */
    private val intervalFor: (String) -> Long?,
    private val canCheckNow: (String) -> Boolean,
    private val onCaught: (String) -> Unit,
    private val onCheckStart: () -> Unit = {},
    private val onCheckEnd: () -> Unit = {}
) {
    companion object {
        const val INTERVAL_MS = 5 * 60_000L
        const val INCOGNITO_INTERVAL_MS = 2 * 60_000L
        private const val FIRST_CHECK_MS = 30_000L
        private const val ACTIVE_WINDOW_MS = 60_000L
        private const val MIN_ISLAND_MS = 2_500L

        val supported get() = Build.VERSION.SDK_INT >= 30

        private const val PROMPT =
            "Bu bir Android telefonun ekran görüntüsü. En üstteki siyah kapsülün içindeki küçük polis çizimini " +
            "YOK SAY, o bu kontrolü yapan uygulamanın kendisi.\n" +
            "Ekranda şunlardan HERHANGİ BİRİ var mı?\n" +
            "- çıplaklık veya cinsel içerik\n" +
            "- iç çamaşırlı, bikinili ya da çok açık/dar giyimli, vücudu öne çıkan kişi\n" +
            "- vücudu cinsel şekilde gösteren poz, kalça/göğüs odaklı çekim, kışkırtıcı dans veya hareket\n" +
            "- erotik, müstehcen görüntü ya da yazı\n" +
            "Normal giyimli insanlar, haberler, oyunlar, sohbetler, cinsel olmayan anime, yemek, spor, " +
            "ders ve iş ekranları HAYIR'dır.\n" +
            "Sadece tek kelime yaz: EVET veya HAYIR."
    }

    private val h = Handler(Looper.getMainLooper())
    private val power = svc.getSystemService(PowerManager::class.java)
    private val keyguard = svc.getSystemService(KeyguardManager::class.java)

    @Volatile private var lastUserActivity = 0L
    private val lastCheck = HashMap<String, Long>()
    private val enteredAt = HashMap<String, Long>()
    private var current: String? = null
    private var busy = false

    /** Servis önde olan uygulama değişince çağırır. */
    fun noteForeground(pkg: String) {
        if (pkg == current) return
        current = pkg
        enteredAt[pkg] = SystemClock.elapsedRealtime()
    }

    /** Servis her olay aldığında çağırır: telefon şu an kullanılıyor. */
    fun noteActivity() { lastUserActivity = SystemClock.elapsedRealtime() }

    fun start() {
        h.removeCallbacks(loop)
        h.postDelayed(loop, 10_000L)
    }

    fun stop() { h.removeCallbacks(loop) }

    private val loop = object : Runnable {
        override fun run() {
            try { maybeCheck() } catch (_: Exception) {}
            h.postDelayed(this, 10_000L)
        }
    }

    private fun maybeCheck() {
        if (!supported || busy || !Store.watchEnabled(svc) || Remote.paused(svc)) return
        val now = SystemClock.elapsedRealtime()
        val pkg = foreground() ?: return
        val interval = intervalFor(pkg) ?: return                       // bu uygulama izlenmiyor
        val entered = enteredAt[pkg] ?: now
        val last = lastCheck[pkg] ?: 0L
        val due = if (last < entered) now - entered >= FIRST_CHECK_MS   // uygulamaya yeni girdi
                  else now - last >= interval
        if (!due) return
        if (now - lastUserActivity > ACTIVE_WINDOW_MS) return          // telefonu kullanmıyor
        if (!power.isInteractive || keyguard.isKeyguardLocked) return   // ekran kapalı / kilitli
        if (Store.apiKeys(svc).isEmpty()) return
        if (!canCheckNow(pkg)) return
        lastCheck[pkg] = now
        runCheck(pkg)
    }

    private fun runCheck(pkg: String) {
        if (Build.VERSION.SDK_INT < 30) return
        busy = true
        val shownAt = SystemClock.elapsedRealtime()
        onCheckStart()
        island.show()
        island.blockTouches()

        // Kapsül açılsın, sonra fotoğraf
        h.postDelayed({
            try {
                svc.takeScreenshot(Display.DEFAULT_DISPLAY, svc.mainExecutor,
                    object : AccessibilityService.TakeScreenshotCallback {
                        override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                            island.unblockTouches()
                            val hw = result.hardwareBuffer
                            val bmp = Bitmap.wrapHardwareBuffer(hw, result.colorSpace)
                            thread {
                                val b64 = encode(bmp)
                                try { hw.close() } catch (_: Exception) {}
                                if (b64 == null) { h.post { finish(shownAt) }; return@thread }
                                GeminiChecker.askImage(svc, b64, PROMPT) { caught ->
                                    finish(shownAt)
                                    if (caught == true) onCaught(pkg)
                                }
                            }
                        }

                        override fun onFailure(errorCode: Int) {
                            finish(shownAt)
                        }
                    })
            } catch (_: Exception) {
                finish(shownAt)
            }
        }, 700)
    }

    private fun finish(shownAt: Long) {
        island.unblockTouches()
        val wait = (MIN_ISLAND_MS - (SystemClock.elapsedRealtime() - shownAt)).coerceAtLeast(0)
        h.postDelayed({ island.hide(); busy = false; h.postDelayed(onCheckEnd, 350) }, wait)
    }

    /** Görüntüyü küçültüp JPEG'e çevirir (Gemini'ye ~720 px yeterli, kota ve internet için ucuz). */
    private fun encode(hwBmp: Bitmap?): String? {
        hwBmp ?: return null
        return try {
            val soft = hwBmp.copy(Bitmap.Config.ARGB_8888, false)
            val scale = 720f / soft.width
            val small = if (scale < 1f)
                Bitmap.createScaledBitmap(soft, 720, (soft.height * scale).toInt(), true) else soft
            val out = ByteArrayOutputStream()
            small.compress(Bitmap.CompressFormat.JPEG, 65, out)
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        } catch (_: Exception) { null }
    }
}
