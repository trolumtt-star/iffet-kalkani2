package com.iffet.kalkan

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SmsManager

/**
 * Aile bildirimi: kalkan kesin bir şey yakalayınca (ekran polisi, +18 site) ya da kalkanı kapatma isteği
 * başlatılınca, kullanıcının kendi eklediği numaralara otomatik SMS gider.
 * Klavyede yazılan kelimeler yüzünden SMS gitmez (yanlış alarmla aile boşuna endişelenmesin diye).
 */
object FamilyAlert {
    const val DEFAULT_TEMPLATE =
        "Otomatik mesaj (İffet Kalkanı): {isim} kendini korumak için kurduğu uygulamaya takıldı: {neden}. " +
        "Bu bildirimi kendisi istedi. Yargılamadan bir arayıp hal hatır sorar mısın? 🤲"

    private const val CAUGHT_GAP_MS = 30 * 60_000L // aynı yarım saatte tekrar tekrar mesaj atmasın

    fun hasPermission(c: Context) =
        c.checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED

    /** Kesin yakalama: ekran polisi ya da +18 site. Yarım saatte en fazla bir kez. */
    fun caught(c: Context, reason: String) {
        val now = TrustedClock.now(c)
        if (now - Store.familyLastSent(c) < CAUGHT_GAP_MS) return
        if (send(c, reason)) Store.setFamilyLastSent(c, now)
    }

    /** Her zaman gönderilen bildirimler (kalkanı kapatma isteği, kalkanın kapatılması). */
    fun important(c: Context, reason: String) { send(c, reason) }

    fun test(c: Context): Boolean =
        sendRaw(c, "Deneme mesajı (İffet Kalkanı): ${Store.familyName(c).ifBlank { "Yakının" }} seni aile bildirimine ekledi. " +
            "Kalkana takılırsa sana otomatik mesaj gelecek. Dualarını eksik etme. 🤲")

    private fun send(c: Context, reason: String): Boolean {
        if (!Store.setupDone(c)) return false
        val text = Store.familyTemplate(c)
            .replace("{isim}", Store.familyName(c).ifBlank { "Yakının" })
            .replace("{neden}", reason)
        return sendRaw(c, text)
    }

    private fun sendRaw(c: Context, text: String): Boolean {
        val numbers = Store.familyNumbers(c)
        if (numbers.isEmpty()) return false
        var sent = false
        // WhatsApp: kalkan servisi açıksa sohbeti açıp gönder tuşuna kendisi basar
        if (Store.familyWa(c)) {
            KalkanService.instance?.whatsApp?.let { wa ->
                if (wa.installed) { wa.send(numbers, text); sent = true }
            }
        }
        if (Store.familySms(c) && sendSms(c, numbers, text)) sent = true
        return sent
    }

    private fun sendSms(c: Context, numbers: List<String>, text: String): Boolean {
        if (!hasPermission(c)) return false
        return try {
            @Suppress("DEPRECATION")
            val sms = if (Build.VERSION.SDK_INT >= 31) c.getSystemService(SmsManager::class.java) else SmsManager.getDefault()
            val parts = sms.divideMessage(text)
            numbers.forEach { sms.sendMultipartTextMessage(it, null, parts, null, null) }
            true
        } catch (_: Exception) { false }
    }
}
