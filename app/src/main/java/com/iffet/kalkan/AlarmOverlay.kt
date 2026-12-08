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
class AlarmOverlay(private val svc: AccessibilityService) {
    companion object {
        private const val MAX_MS = 15 * 60_000L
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
        val urge = mode == "urge"
        val view = build(urge)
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
    }

    /** Kamera veya telefon görüşmesi için geçici olarak gizle (alarm çalmaya devam eder, aramada susar). */
    fun setHidden(hidden: Boolean, forCall: Boolean = false) {
        root?.visibility = if (hidden) View.GONE else View.VISIBLE
        if (forCall) { if (hidden) player?.pause() else player?.start() }
    }

    fun stop() {
        h.removeCallbacks(safetyStop)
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

    private fun build(urge: Boolean): View = with(svc) {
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
        col.addView(text(if (urge) "DÜRTÜ ALARMI" else "YAKALANDIN", 34f, true).apply {
            gravity = Gravity.CENTER
            letterSpacing = 0.08f
        })
        col.addView(text(if (urge) "Dürtün olduğunu söyledin. Helal olsun, şimdi kalk." else "Polis ekranında kışkırtıcı bir şey gördü.", 16f, color = C.GOLD_SOFT).apply {
            gravity = Gravity.CENTER
        })

        col.addView(card(soft = true).apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(26) }
            addView(label("Şimdi ne yapacaksın"))
            addView(text(if (urge)
                "1. Kalk, mutfağa git.\n2. Bir su bardağına su doldur.\n3. Aşağıdaki butona bas ve bardağın fotoğrafını çek.\n4. Fotoğraf onaylanınca alarm susacak. Sonra o suyu iç."
                else "1. Kalk, telefonu alıp mutfağa git.\n2. Aşağıdaki butona bas ve mutfağın fotoğrafını çek.\n3. Fotoğraf onaylanınca alarm susacak.", 17f))
        })

        col.addView(button(if (urge) "📷  Su bardağının fotoğrafını çek" else "📷  Mutfağın fotoğrafını çek", C.GOLD, C.BG_BOTTOM) {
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
