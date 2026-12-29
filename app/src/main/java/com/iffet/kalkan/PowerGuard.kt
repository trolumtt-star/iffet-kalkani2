package com.iffet.kalkan

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.net.Uri
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout

/**
 * Kalkan kilitliyken ekrandaki kapatma menüsü 10 dakika bekletir (güvenli moda geçişi üşendirmek için).
 * Beklerken telefon normal kullanılır. "Güvenli modda başlat" penceresi hep kapatılır.
 *
 * BİLEREK engellenmeyenler: tuşlarla zorla kapatma, 112 araması; telefon ısındıysa, şarj bitiyorsa
 * ya da alarm çalıyorsa menüye hiç karışılmaz.
 */
class PowerGuard(private val svc: AccessibilityService, private val skip: () -> Boolean) {
    companion object {
        private const val WAIT_MS = 10 * 60_000L
        private const val ALLOW_MS = 2 * 60_000L
        private const val MAX_NODES = 80
        private val OFF = setOf("kapat", "gucu kapat", "telefonu kapat", "power off", "shut down")
        private val RESTART = setOf("yeniden baslat", "yeniden baslatma", "restart", "reboot")
        private val SAFE = listOf("guvenli mod", "safe mode")

        fun isSystemPkg(p: String) = p == "android" || p == "com.android.systemui" || p.startsWith("com.oplus.") ||
            p.startsWith("com.coloros.") || p.startsWith("com.samsung.android.globalactions") || p.startsWith("com.miui.")
    }

    private val h = Handler(Looper.getMainLooper())
    private val wm = svc.getSystemService(WindowManager::class.java)
    private var root: View? = null
    private var readyAt = 0L
    private var allowUntil = 0L
    private var lastScan = 0L

    /** Sistem penceresi açıldığında çağrılır. */
    fun onSystemWindow() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastScan < 150) return
        lastScan = now
        if (Store.isUnlocked(svc) || skip() || emergency()) return
        for (r in systemRoots()) {
            val texts = texts(r) ?: continue
            if (texts.any { t -> SAFE.any { t.contains(it) } }) {
                svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                show(safeMode = true)
                return
            }
            if (now > allowUntil && texts.any { it in OFF } && texts.any { it in RESTART }) {
                svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                show(safeMode = false)
                return
            }
        }
    }

    fun stop() { h.removeCallbacksAndMessages(null); hide() }
    fun hide() { val v = root ?: return; root = null; try { wm.removeView(v) } catch (_: Exception) {} }

    private fun emergency(): Boolean {
        val i = try { svc.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) } catch (_: Exception) { null } ?: return false
        val hot = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) >= 430 // 43 derece
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, 100) * 100 / i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        return hot || level <= 5
    }

    private fun systemRoots(): List<AccessibilityNodeInfo> = try {
        (svc.windows.mapNotNull { it.root } + listOfNotNull(svc.rootInActiveWindow))
            .filter { isSystemPkg(it.packageName?.toString() ?: "") }
    } catch (_: Exception) { emptyList() }

    /** Pencerenin yazıları; bildirim paneli gibi büyük pencerelerde null. */
    private fun texts(root: AccessibilityNodeInfo): List<String>? {
        val q = ArrayDeque<AccessibilityNodeInfo>(); q.add(root)
        val out = ArrayList<String>(); var n = 0
        while (q.isNotEmpty()) {
            if (++n > MAX_NODES) return null
            val x = q.removeFirst()
            for (t in listOf(x.text, x.contentDescription)) t?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out.add(Detector.normalize(it)) }
            for (i in 0 until x.childCount) x.getChild(i)?.let { q.add(it) }
        }
        return out
    }

    private val ready = Runnable { show(safeMode = false) }

    private fun openPowerMenu() {
        hide(); readyAt = 0L
        allowUntil = SystemClock.elapsedRealtime() + ALLOW_MS
        h.postDelayed({ svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_POWER_DIALOG) }, 300)
    }

    private fun show(safeMode: Boolean) {
        hide()
        val now = SystemClock.elapsedRealtime()
        val waiting = readyAt != 0L && now < readyAt
        val done = readyAt != 0L && now >= readyAt
        val v = with(svc) {
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(26), dp(30), dp(26), dp(30))
                background = gradientBg()
                isClickable = true
                addView(text(if (safeMode) "Güvenli mod kapalı" else "Telefonu kapatmak mı istiyorsun?", 26f, true).apply { gravity = Gravity.CENTER })
                addView(text(when {
                    safeMode -> "Kalkan kilitliyken buradan geçilmiyor. Dürtüyse kalk, biraz yürü."
                    waiting -> "${fmt(readyAt - now)} sonra kapatabilirsin. O zamana kadar telefonu normal kullan."
                    done -> "10 dakika doldu. Hâlâ istiyorsan kapatabilirsin."
                    else -> "Evet dersen 10 dakika sonra kapatabilirsin. O sırada telefonu normal kullanırsın."
                }, 16f, color = C.GOLD_SOFT).apply { gravity = Gravity.CENTER; setPadding(0, dp(10), 0, dp(14)) })
                addView(button("Vazgeçtim", C.GOLD, C.BG_BOTTOM) { h.removeCallbacks(ready); readyAt = 0L; hide() })
                if (!safeMode) when {
                    done -> addView(button("Kapatma menüsünü aç", C.GREY) { openPowerMenu() })
                    waiting -> addView(button("Tamam, bekliyorum", C.GREY) { hide() })
                    else -> addView(button("Evet, 10 dakika bekleyeceğim", C.GREY) {
                        readyAt = SystemClock.elapsedRealtime() + WAIT_MS
                        h.removeCallbacks(ready); h.postDelayed(ready, WAIT_MS)
                        hide()
                    })
                }
                addView(button("Acil durum: 112", C.RED) {
                    hide()
                    try { svc.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:112")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {}
                })
            }
        }
        val lp = WindowManager.LayoutParams(-1, -1, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.OPAQUE)
        try { wm.addView(v, lp); root = v } catch (_: Exception) {}
    }
}
