package com.iffet.kalkan

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo

/**
 * WhatsApp'tan otomatik mesaj: sohbeti mesaj yazılı halde açar, erişilebilirlik ile "Gönder" tuşuna basar.
 * WhatsApp'ın normal hesaplar için resmi otomatik mesaj yolu olmadığı için bu yöntem kullanılır.
 * Telefonun kilidi açıkken çalışır (yakalamalar zaten telefon kullanılırken olur).
 */
class WhatsAppSender(
    private val svc: AccessibilityService,
    /** Gönderirken ayet/alarm ekranı geçici çekilir ki WhatsApp penceresi görünür olsun. */
    private val onBusy: (Boolean) -> Unit = {}
) {
    private val h = Handler(Looper.getMainLooper())
    private val queue = ArrayDeque<Pair<String, String>>()

    /** Gönderim sürerken klavye koruması WhatsApp'taki bu mesajı "+18 yazdın" sanmasın. */
    @Volatile var sending = false
        private set

    private val waPkg: String? get() = listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull {
        try { svc.packageManager.getPackageInfo(it, 0); true } catch (_: Exception) { false }
    }

    val installed get() = waPkg != null

    fun send(numbers: List<String>, text: String) {
        if (waPkg == null) return
        numbers.map { toWhatsAppNumber(it) }.filter { it.length >= 10 }.forEach { queue.add(it to text) }
        if (!sending) {
            sending = true
            // Yakalanınca önce ana ekrana atılıyor; o bitsin, sonra WhatsApp açılsın
            h.postDelayed({ onBusy(true); next() }, 1500)
        }
    }

    private fun next() {
        val job = queue.removeFirstOrNull()
        if (job == null) {
            // Hepsi gitti: WhatsApp'tan çık, ayet/alarm ekranı geri gelsin
            h.postDelayed({ svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME) }, 400)
            h.postDelayed({ onBusy(false); sending = false }, 1200)
            return
        }
        sending = true
        val pkg = waPkg ?: run { onBusy(false); sending = false; return }
        val (num, text) = job
        try {
            svc.startActivity(Intent(Intent.ACTION_VIEW,
                Uri.parse("https://api.whatsapp.com/send?phone=$num&text=" + Uri.encode(text)))
                .setPackage(pkg)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        } catch (_: Exception) { next(); return }
        tryClickSend(pkg, SystemClock.elapsedRealtime())
    }

    /** WhatsApp açılana kadar (en fazla 12 sn) gönder tuşunu arar. */
    private fun tryClickSend(pkg: String, startedAt: Long) {
        h.postDelayed({
            val btn = findSend(pkg)
            if (btn != null) {
                btn.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                h.postDelayed({ next() }, 1500)
            } else if (SystemClock.elapsedRealtime() - startedAt < 12_000L) {
                tryClickSend(pkg, startedAt)
            } else {
                next() // açılmadıysa sıradakine geç
            }
        }, 600)
    }

    private fun findSend(pkg: String): AccessibilityNodeInfo? {
        val roots = buildList {
            try { svc.windows.forEach { w -> w.root?.let { add(it) } } } catch (_: Exception) {}
            svc.rootInActiveWindow?.let { add(it) }
        }
        for (r in roots) {
            if (r.packageName?.toString() != pkg) continue
            r.findAccessibilityNodeInfosByViewId("$pkg:id/send").firstOrNull { it.isEnabled }?.let { return it }
            for (label in listOf("Gönder", "Send")) {
                r.findAccessibilityNodeInfosByText(label)
                    .firstOrNull { it.isClickable && it.contentDescription?.toString() == label }?.let { return it }
            }
        }
        return null
    }

    /** 05321234567 / 5321234567 / +90 532... -> 905321234567 */
    private fun toWhatsAppNumber(raw: String): String {
        var d = raw.filter { it.isDigit() }
        if (d.startsWith("00")) d = d.drop(2)
        if (d.length == 11 && d.startsWith("0")) d = "90" + d.drop(1)
        if (d.length == 10 && d.startsWith("5")) d = "90$d"
        return d
    }
}
