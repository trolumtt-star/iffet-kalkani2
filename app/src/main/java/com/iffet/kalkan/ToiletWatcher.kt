package com.iffet.kalkan

import android.Manifest
import android.app.KeyguardManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock

/**
 * TUVALET KONTROLÜ: tuvalete yakın sabit duran bir hotspot'un (eski telefon / anneannenin telefonu)
 * Wi-Fi sinyal gücüne bakar. Bağlanmaya gerek yok, sadece görmesi yeter (mobil veri çalışmaya devam eder).
 *
 *  - "Burası tuvalet" kalibrasyonunda o ağın sinyal gücü kaydedilir.
 *  - Sinyal bu güçteyse (6 dBm pay ile) "yakın" sayılır.
 *  - Telefon kullanılırken 1 dakika boyunca yakın kalırsa: alarm + "oturduğun yeri çek".
 */
class ToiletWatcher(
    private val ctx: Context,
    /** Ekrana en son ne zaman dokunuldu (elapsedRealtime). Namazda ekran açık ama dokunulmuyorsa alarm çalmasın. */
    private val lastTouch: () -> Long,
    private val onNearTooLong: () -> Unit
) {
    companion object {
        const val NEAR_MS = 3 * 60_000L   // tuvalette 3 dk
        const val MARGIN_DBM = 6
        private const val LOOP_MS = 12_000L

        fun hasLocationPermission(c: Context) =
            c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

        /** Şu an görünen ağlar (kalibrasyon ekranı için): bssid, ad, sinyal. Güçlüden zayıfa. */
        @Suppress("DEPRECATION", "MissingPermission")
        fun visibleNetworks(c: Context): List<Triple<String, String, Int>> {
            if (!hasLocationPermission(c)) return emptyList()
            val wifi = c.applicationContext.getSystemService(WifiManager::class.java) ?: return emptyList()
            return try {
                wifi.scanResults.map { Triple(it.BSSID, it.SSID.ifBlank { "(adsız ağ)" }, it.level) }
                    .sortedByDescending { it.third }
            } catch (_: Exception) { emptyList() }
        }

        @Suppress("DEPRECATION")
        fun requestScan(c: Context) {
            try { c.applicationContext.getSystemService(WifiManager::class.java)?.startScan() } catch (_: Exception) {}
        }

        /** Kayıtlı hotspot'un şu anki sinyali (görünmüyorsa null). */
        fun currentRssi(c: Context): Int? {
            val bssid = Store.toiletBssid(c) ?: return null
            return visibleNetworks(c).firstOrNull { it.first == bssid }?.third
        }

        /** Şu anki tarama: bssid -> sinyal. */
        fun scanMap(c: Context): Map<String, Int> = visibleNetworks(c).associate { it.first to it.third }

        fun isNear(c: Context): Boolean = Rooms.inToilet(c, scanMap(c))
    }

    private val h = Handler(Looper.getMainLooper())
    private val power = ctx.getSystemService(PowerManager::class.java)
    private val keyguard = ctx.getSystemService(KeyguardManager::class.java)
    private var nearSince = 0L
    private var farCount = 0           // art arda kaç kez NET başka oda çıktı
    private val toiletHits = ArrayDeque<Long>()
    /** Yumuşatılmış sinyaller: tek taramadaki zıplamalar karar verdirmesin. */
    private val smooth = HashMap<String, Double>()

    fun start() { h.removeCallbacks(loop); h.postDelayed(loop, 5_000L) }
    fun stop() { h.removeCallbacks(loop) }

    /** Alarm çözülünce (tuvalet değil / mutfağa gitti) sayaç sıfırlanır. */
    fun reset() { nearSince = 0L; farCount = 0; toiletHits.clear() }

    private fun smoothed(scan: Map<String, Int>): Map<String, Int> {
        val keys = smooth.keys + scan.keys
        for (b in keys) {
            val cur = (scan[b] ?: -100).toDouble()
            smooth[b] = smooth[b]?.let { it * 0.5 + cur * 0.5 } ?: cur
        }
        smooth.entries.removeAll { it.value < -95 }
        return smooth.mapValues { it.value.toInt() }
    }

    private val loop = object : Runnable {
        override fun run() {
            try { tick() } catch (_: Exception) {}
            h.postDelayed(this, LOOP_MS)
        }
    }

    private fun tick() {
        if (!Store.toiletEnabled(ctx) || Rooms.all(ctx).none { it.toilet } || !hasLocationPermission(ctx)) { reset(); return }
        requestScan(ctx) // Android bazen kısıtlar; o zaman sistemin son taraması kullanılır
        val now = SystemClock.elapsedRealtime()
        when (Rooms.classify(ctx, smoothed(scanMap(ctx)))) {
            Rooms.Where.TOILET -> {
                farCount = 0
                toiletHits.addLast(now)
                while (toiletHits.isNotEmpty() && now - toiletHits.first() > 60_000L) toiletHits.removeFirst()
                // 1 dk içinde 2. kez tuvalet görülünce sayaç başlar (ilk görüldüğü andan itibaren)
                if (nearSince == 0L && toiletHits.size >= 2) nearSince = toiletHits.first()
            }
            Rooms.Where.UNSURE -> farCount = 0 // kararsızlık sayacı durdurmaz
            Rooms.Where.OTHER -> {
                // Sayaç başladıysa sadece art arda 3 kez NET başka oda çıkınca sıfırlanır (~40 sn)
                if (++farCount >= 3) { nearSince = 0L; toiletHits.clear(); farCount = 0 }
            }
        }
        if (nearSince != 0L) {
            // Telefonu gerçekten kullanıyor mu: ekran açık + kilit açık + son 45 sn'de ekrana dokunmuş
            val using = power.isInteractive && !keyguard.isKeyguardLocked && now - lastTouch() < 45_000L
            if (using && now - nearSince >= NEAR_MS && TrustedClock.now(ctx) >= Store.toiletQuietUntil(ctx)) {
                reset()
                onNearTooLong()
            }
        }
    }
}
