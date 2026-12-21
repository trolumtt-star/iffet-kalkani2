package com.iffet.kalkan

import android.accessibilityservice.AccessibilityService
import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout

/**
 * Ekran polisi kışkırtıcı içerik görünce: tam ekran alarm. Ses (sessizde bile çalar) + titreşim.
 * Mutfağa gidip mutfağın fotoğrafı çekilip onaylanana kadar susmaz.
 * Güvenlik için: telefon çalarsa gizlenir, ve en fazla 15 dakika sürer.
 */
class AlarmOverlay(
    private val svc: AccessibilityService,
    /** "seat" modunda 60 sn içinde fotoğraf çekilmezse çağrılır (telefon 10 dk kilitlenir). */
    private val onSeatTimeout: () -> Unit = {},
    /** Dürtü/tuvalet alarmı 30 sn içinde çözülmedi: aileye mesaj. */
    private val onLate: (String) -> Unit = {}
) {

    companion object {
        private const val MAX_MS = 15 * 60_000L
        const val SEAT_MS = 60_000L
        const val LATE_MS = 30_000L
    }

    private val wm = svc.getSystemService(WindowManager::class.java)
    private val audio = svc.getSystemService(AudioManager::class.java)
    private val vib = svc.getSystemService(Vibrator::class.java)
    private val h = Handler(Looper.getMainLooper())
    private var root: View? = null
    private var player: MediaPlayer? = null
    private var oldVolume = -1
    private var bgAnim: ValueAnimator? = null

    val isShowing get() = root != null

    fun show(mode: String = Store.alarmMode(svc)) {
        if (root != null) return
        Store.setAlarmMode(svc, mode)
        if (mode == "caught" || mode == "toilet") {
            // Hangi odadayken çaldı? (sinyal net ise) Fotoğraf başka bir odadan olmalı.
            val ranked = try { Rooms.ranked(svc, ToiletWatcher.scanMap(svc)) } catch (_: Exception) { emptyList() }
            val from = if (mode == "caught" && ranked.size >= 2 && ranked[1].second - ranked[0].second >= Rooms.CLEAR_LEAD)
                ranked[0].first.id else ""
            Store.setAlarmFromRoom(svc, from)
        }
        val view = build(mode)
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.OPAQUE
        )
        try { wm.addView(view, lp); root = view } catch (_: Exception) { return }
        Store.setAlarmActive(svc, true)
        startSound()
        h.postDelayed(safetyStop, MAX_MS)
        if (mode == "seat") { seatDeadline = android.os.SystemClock.elapsedRealtime() + SEAT_MS; seatExtended = false; h.post(seatTick) }
        if (mode == "urge" || mode == "seat" || mode == "toilet") {
            if (mode != "toilet") Store.setAlarmLate(svc, false) // "toilet", "seat"in devamı: gecikme bilgisi korunur
            currentMode = mode
            h.postDelayed(lateCheck, LATE_MS)
        }
    }

    /** Kamera veya telefon görüşmesi için geçici olarak gizle (alarm çalmaya devam eder, aramada susar). */
    fun setHidden(hidden: Boolean, forCall: Boolean = false) {
        root?.visibility = if (hidden) View.GONE else View.VISIBLE
        if (forCall) { if (hidden) player?.pause() else player?.start() }
    }

    fun stop() {
        h.removeCallbacks(safetyStop)
        h.removeCallbacks(seatTick)
        h.removeCallbacks(lateCheck)
        bgAnim?.cancel(); bgAnim = null
        try { player?.stop(); player?.release() } catch (_: Exception) {}
        player = null
        vib?.cancel()
        if (oldVolume >= 0) try { audio.setStreamVolume(AudioManager.STREAM_ALARM, oldVolume, 0) } catch (_: Exception) {}
        oldVolume = -1
        Store.setAlarmActive(svc, false)
        val v = root ?: return
        root = null
        try { wm.removeView(v) } catch (_: Exception) {}
    }

    private val safetyStop = Runnable { stop() }

    // --- 30 sn kuralı ---
    private var currentMode = ""
    private val lateCheck = Runnable {
        if (root != null) {
            Store.setAlarmLate(svc, true)
            onLate(currentMode)
        }
    }

    // --- "Oturduğun yeri çek" geri sayımı ---
    private var seatDeadline = 0L
    private var seatExtended = false
    private var countdownTv: android.widget.TextView? = null
    private val seatTick = object : Runnable {
        override fun run() {
            if (root == null) return
            val left = seatDeadline - android.os.SystemClock.elapsedRealtime()
            if (left <= 0) { onSeatTimeout(); return }
            countdownTv?.text = "${(left + 999) / 1000} sn içinde çekmezsen telefon 10 dakika kilitlenecek"
            h.postDelayed(this, 250)
        }
    }

    private fun startSound() {
        try {
            oldVolume = audio.getStreamVolume(AudioManager.STREAM_ALARM)
            audio.setStreamVolume(AudioManager.STREAM_ALARM, audio.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0)
        } catch (_: Exception) {}
        try {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            player = MediaPlayer().apply {
                setAudioAttributes(AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                setDataSource(svc, uri)
                isLooping = true
                prepare()
                start()
            }
        } catch (_: Exception) {}
        try {
            vib?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 700, 400), 0))
        } catch (_: Exception) {}
    }

    private fun build(mode: String): View = with(svc) {
        val urge = mode == "urge"
        val title = when (mode) { "urge" -> "DÜRTÜ ALARMI"; "seat" -> "TUVALETTE MİSİN?"; "toilet" -> "ÇIK TUVALETTEN"; else -> "YAKALANDIN" }
        val sub = when (mode) {
            "urge" -> "Dürtün olduğunu söyledin. Helal olsun, şimdi kalk."
            "seat" -> "3 dakikadır tuvalet bölgesindesin."
            "toilet" -> "Fotoğraf tuvaleti gösteriyor. Hemen kalk."
            else -> "Polis ekranında kışkırtıcı bir şey gördü."
        }
        val steps = when (mode) {
            "urge" -> "1. Kalk, mutfağa git.\n2. Bir su bardağına su doldur.\n3. Aşağıdaki butona bas ve bardağın fotoğrafını çek.\n4. Fotoğraf onaylanınca alarm susacak. Sonra o suyu iç."
            "seat" -> "Hareket etmeden, OTURDUĞUN YERİN fotoğrafını çek (kendini değil, çevreni).\nYa da hemen tuvaletten çık: başka odada görününce alarm susar.\nSüre dolduğunda hâlâ tuvaletteysen telefon 10 dakika kilitlenir."
            "toilet" -> "Hemen tuvaletten çık: başka odada görününce alarm susar.\nYa da tuvalet dışında herhangi bir odanın fotoğrafını çek."
            else -> "1. Kalk, bulunduğun odadan çık.\n2. Başka herhangi bir odaya git (tuvalet hariç) ve fotoğrafını çek.\n3. Fotoğraf onaylanınca alarm susacak."
        }
        val btn = when (mode) { "urge" -> "📷  Su bardağının fotoğrafını çek"; "seat" -> "📷  Oturduğun yeri çek"; else -> "📷  Başka bir odanın fotoğrafını çek" }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(60), dp(24), dp(40))
            isClickable = true
        }
        // Arka plan kırmızı-lacivert yanıp söner (polis lambası gibi)
        bgAnim = ValueAnimator.ofObject(ArgbEvaluator(), 0xFF5A0F14.toInt(), 0xFF0E1E4A.toInt()).apply {
            duration = 600
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener { col.setBackgroundColor(it.animatedValue as Int) }
            start()
        }

        col.addView(PoliceView(this, angry = true), LinearLayout.LayoutParams(dp(170), dp(170)))
        col.addView(text(title, 32f, true).apply {
            gravity = Gravity.CENTER
            letterSpacing = 0.08f
        })
        col.addView(text(sub, 16f, color = C.GOLD_SOFT).apply {
            gravity = Gravity.CENTER
        })
        if (mode == "seat") {
            countdownTv = text("", 16f, true, 0xFFFFD27A.toInt()).apply {
                gravity = Gravity.CENTER
                setPadding(dp(14), dp(8), dp(14), dp(8))
                background = rounded(0x33FFD27A, 50)
                layoutParams = LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(14) }
            }
            col.addView(countdownTv)
        } else countdownTv = null

        col.addView(card(soft = true).apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(26) }
            addView(label("Şimdi ne yapacaksın"))
            addView(text(steps, 17f))
        })

        col.addView(button(btn, C.GOLD, C.BG_BOTTOM) {
            // Kamera açılınca 90 sn daha süre (fotoğraf çekiliyor)
            // Sadece İLK basışta bir kereliğine +30 sn; sonraki denemeler süreyi sıfırlamaz
            if (mode == "seat" && !seatExtended) { seatExtended = true; seatDeadline += 30_000L }
            svc.startActivity(Intent(svc, KitchenActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        }.apply {
            setTypeface(typeface, Typeface.BOLD)
            textSize = 18f
            (layoutParams as LinearLayout.LayoutParams).topMargin = dp(26)
        })

        col.addView(text("“Eğer şeytandan bir kışkırtma seni dürterse hemen Allah'a sığın.” — A'raf, 200", 14f, color = C.MUTED).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(22), 0, 0)
            setTypeface(Typeface.SERIF, Typeface.ITALIC)
        })
        col
    }
}
