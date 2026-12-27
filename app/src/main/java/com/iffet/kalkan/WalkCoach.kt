package com.iffet.kalkan

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import kotlin.math.sqrt

/**
 * YÜRÜYÜŞ MOLASI: aktif saatlerde her 10 dakikada bir "kalk, telefonu al, 2 dakika yürü".
 * Adımlar telefonun adım sensörüyle sayılır (yoksa ivme sensörüyle). 2 dakika gerçekten yürünene
 * kadar ekran kapanmaz; adım yoksa her 30 sn ses + titreşim. Ekran kapalıyken de çalışır.
 */
class WalkCoach(
    private val svc: AccessibilityService,
    /** Şu an araya girmemeli mi (arama, alarm, ayet ekranı, muaf uygulama). */
    private val busy: () -> Boolean,
    /** Yürüyüş başladığında hangi uygulamada sanıldı (ekranda gösterilir). */
    private val where: () -> String = { "?" },
    /** Uzun oturma uyarısı burada nasıl davransın (PLACE_*). */
    private val place: () -> Int = { PLACE_BUSY }
) : SensorEventListener {
    companion object {
        const val INTERVAL_MS = 10 * 60_000L
        const val WALK_MS = 2 * 60_000L

        // --- Uzun oturma: 20 dk yürünmezse titreşim, 5 dk daha kalkılmazsa yürüyüş ekranı ---
        const val STILL_MS = 20 * 60_000L
        private const val STILL_GRACE_MS = 5 * 60_000L
        private const val SOFT_REPEAT_MS = 10 * 60_000L
        private const val MOVE_STEPS = 40f       // bu kadar adım "kalktı, dolaştı" sayılır
        const val PLACE_AWAY = 0                 // telefon bırakılmış / şarjda: süre sıfırlanır
        const val PLACE_BUSY = 1                 // arama, alarm: karışma
        const val PLACE_SOFT = 2                 // anime, oyun, TikTok, yapay zeka: sadece titreşim
        const val PLACE_FULL = 3                 // geri kalan: yürüyüş ekranı gelebilir

        /** Kaç dakikadır yürünmedi (ana ekranda gösterilir). -1 = ölçülmüyor. */
        @Volatile var stillMinutes = -1
            private set

        private const val STEP_GAP_MS = 2_500L   // iki adım arası bundan kısaysa "yürüyor"
        private const val NAG_MS = 30_000L

        fun hasPermission(c: Context) = android.os.Build.VERSION.SDK_INT < 29 ||
            c.checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED

        /** Aktif saatlerde miyiz? (ör. 9 -> 1: sabah 9'dan gece 1'e kadar) */
        fun inActiveHours(c: Context): Boolean {
            val cal = java.util.Calendar.getInstance().apply { timeInMillis = TrustedClock.now(c) }
            val h = cal.get(java.util.Calendar.HOUR_OF_DAY)
            val s = Store.walkStart(c); val e = Store.walkEnd(c)
            return if (s == e) true else if (s < e) h in s until e else (h >= s || h < e)
        }
    }

    private val h = Handler(Looper.getMainLooper())
    private val wm = svc.getSystemService(WindowManager::class.java)
    private val sensors = svc.getSystemService(SensorManager::class.java)
    private val vib = svc.getSystemService(Vibrator::class.java)

    private var root: View? = null
    private var active = false
    private var lastEnd = SystemClock.elapsedRealtime()
    private var walkedMs = 0L
    private var steps = 0
    private var lastStep = 0L
    private var lastNag = 0L
    private var usingAccel = false
    private var accelPeak = false

    private lateinit var stepsTv: TextView
    private lateinit var timeTv: TextView
    private lateinit var bar: ProgressBar

    val isShowing get() = root != null

    fun start() { h.removeCallbacks(loop); h.postDelayed(loop, 15_000L); armWake() }
    fun stop() {
        h.removeCallbacks(loop)
        alarms?.cancel(wakeListener)
        stopCounter()
        finish(completed = false)
    }

    // ---------------- Uzun oturma ----------------
    private val alarms = svc.getSystemService(android.app.AlarmManager::class.java)
    private val wake = svc.getSystemService(android.os.PowerManager::class.java)
        ?.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "iffet:yuruyus")?.apply { setReferenceCounted(false) }
    private var counting = false
    private var baseSteps = -1f
    private var stillSince = SystemClock.elapsedRealtime()
    private var softAt = 0L

    private val counter = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            val v = e.values[0]
            if (baseSteps < 0f || v < baseSteps) { baseSteps = v; return }
            if (v - baseSteps >= MOVE_STEPS) { baseSteps = v; resetStill() }
        }
        override fun onAccuracyChanged(s: Sensor?, a: Int) {}
    }

    private fun resetStill() { stillSince = SystemClock.elapsedRealtime(); softAt = 0L }

    private fun startCounter() {
        if (counting) return
        val s = sensors.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) ?: return
        counting = sensors.registerListener(counter, s, SensorManager.SENSOR_DELAY_NORMAL)
        baseSteps = -1f
        resetStill()
    }

    private fun stopCounter() {
        if (counting) sensors.unregisterListener(counter)
        counting = false
        stillMinutes = -1
    }

    /** Ekran kapalıyken telefon uyur ve zamanlayıcı durur; 5 dk'da bir uyandırıp kontrol eder. */
    private val wakeListener = android.app.AlarmManager.OnAlarmListener {
        if (!active) wake?.acquire(6_000L)
        if (counting) sensors.flush(counter)
        h.postDelayed({ try { tick() } catch (_: Exception) {} }, 2_500L) // bekleyen adımlar gelsin
        armWake()
    }

    private fun armWake() {
        try {
            alarms?.setWindow(android.app.AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + 5 * 60_000L, 60_000L, "iffet-yuruyus", wakeListener, h)
        } catch (_: Exception) {}
    }

    private fun checkStill(now: Long) {
        if (!counting) return
        val where = place()
        if (where == PLACE_AWAY) { resetStill(); stillMinutes = 0; return }
        val still = now - stillSince
        stillMinutes = (still / 60_000L).toInt()
        if (where == PLACE_BUSY || still < STILL_MS) return
        when {
            softAt == 0L -> soft(now)
            where == PLACE_FULL && now - softAt >= STILL_GRACE_MS -> begin()
            where == PLACE_SOFT && now - softAt >= SOFT_REPEAT_MS -> soft(now)
        }
    }

    private fun soft(now: Long) {
        softAt = now
        try { vib?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 300, 150, 300, 150, 500), -1)) } catch (_: Exception) {}
        android.widget.Toast.makeText(svc, "$stillMinutes dakikadır oturuyorsun. Kalk, biraz dolaş 🚶",
            android.widget.Toast.LENGTH_LONG).show()
    }

    /** Arama gelince ekranı çek. */
    fun setHidden(hidden: Boolean) { root?.visibility = if (hidden) View.GONE else View.VISIBLE }

    private val loop = object : Runnable {
        override fun run() {
            try { tick() } catch (_: Exception) {}
            h.postDelayed(this, 5_000L)
        }
    }

    private fun tick() {
        val now = SystemClock.elapsedRealtime()
        if (!active) {
            if (!Store.walkEnabled(svc) || !hasPermission(svc) || !inActiveHours(svc)) { lastEnd = now; stopCounter(); return }
            startCounter()
            if (now - lastEnd >= INTERVAL_MS && !busy()) { begin(); return }
            checkStill(now)
            return
        }
        if (!Store.walkEnabled(svc)) { finish(completed = false); return }
        // Adım yoksa 30 sn'de bir hatırlat
        if (now - lastStep > 15_000L && now - lastNag > NAG_MS) { nag(); lastNag = now }
        update()
    }

    private fun begin() {
        active = true
        wake?.acquire(15 * 60_000L) // ekran kapalıyken de adımlar sayılsın
        walkedMs = 0L; steps = 0; lastStep = 0L; lastNag = SystemClock.elapsedRealtime()
        val det = sensors.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)
        usingAccel = det == null
        if (det != null) sensors.registerListener(this, det, SensorManager.SENSOR_DELAY_NORMAL)
        else sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let {
            sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }
        show()
        nag()
    }

    private fun finish(completed: Boolean) {
        if (!active) return
        active = false
        sensors.unregisterListener(this)
        try { if (wake?.isHeld == true) wake.release() } catch (_: Exception) {}
        lastEnd = SystemClock.elapsedRealtime()
        resetStill()
        if (completed) Store.addWalk(svc)
        val v = root ?: return
        root = null
        v.animate().alpha(0f).setDuration(300).withEndAction { try { wm.removeView(v) } catch (_: Exception) {} }.start()
    }

    private fun onStep() {
        val now = SystemClock.elapsedRealtime()
        if (lastStep != 0L && now - lastStep < STEP_GAP_MS) walkedMs += now - lastStep
        lastStep = now
        steps++
        h.post {
            update()
            if (walkedMs >= WALK_MS) {
                stepsTv.text = "Aferin! 🤲"
                h.postDelayed({ finish(completed = true) }, 1200)
            }
        }
    }

    override fun onSensorChanged(e: SensorEvent) {
        if (!active) return
        if (e.sensor.type == Sensor.TYPE_STEP_DETECTOR) { onStep(); return }
        // İvme sensörüyle basit adım tespiti (adım sensörü olmayan telefonlar için)
        val g = sqrt(e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2])
        if (!accelPeak && g > 11.8f) { accelPeak = true; onStep() } else if (accelPeak && g < 9.0f) accelPeak = false
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun nag() {
        try { vib?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 400, 200, 400), -1)) } catch (_: Exception) {}
        try {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            RingtoneManager.getRingtone(svc, uri)?.apply {
                audioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
                play()
            }
        } catch (_: Exception) {}
    }

    private fun update() {
        if (root == null) return
        val left = (WALK_MS - walkedMs).coerceAtLeast(0)
        stepsTv.text = "$steps adım"
        timeTv.text = if (walkedMs == 0L) "Yürümeye başla" else "Kalan yürüyüş: ${fmt(left)}"
        bar.progress = (1000 * walkedMs / WALK_MS).toInt().coerceAtMost(1000)
    }

    private fun show() {
        if (root != null) return
        val v = with(svc) {
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(28), dp(40), dp(28), dp(40))
            }
            col.addView(text("🚶", 64f).apply { gravity = Gravity.CENTER })
            col.addView(text("Kalk, yürü kardeşim", 30f, true).apply { gravity = Gravity.CENTER })
            col.addView(text("Telefonu yanına al, evin içinde 2 dakika yürü.\nDüşünceyi kesmenin en iyi yolu bedeni hareket ettirmek.", 16f, color = C.GOLD_SOFT).apply {
                gravity = Gravity.CENTER; setPadding(0, dp(10), 0, dp(24))
            })
            stepsTv = text("0 adım", 40f, true, C.GOLD).apply { gravity = Gravity.CENTER }
            col.addView(stepsTv)
            timeTv = text("Yürümeye başla", 18f).apply { gravity = Gravity.CENTER }
            col.addView(timeTv)
            bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 1000
                progressTintList = ColorStateList.valueOf(C.GOLD)
                progressBackgroundTintList = ColorStateList.valueOf(0x33FFFFFF)
                layoutParams = LinearLayout.LayoutParams(-1, dp(8)).apply { topMargin = dp(18) }
            }
            col.addView(bar)
            col.addView(text("“Allah hiç kimseye gücünün yetmeyeceği bir yük yüklemez.” — Bakara, 286", 14f, color = C.MUTED).apply {
                gravity = Gravity.CENTER; setPadding(0, dp(28), 0, 0); setTypeface(Typeface.SERIF, Typeface.ITALIC)
            })
            col.addView(text("Algılanan: ${where()}", 11f, color = 0x66FFFFFF).apply {
                gravity = Gravity.CENTER; setPadding(0, dp(16), 0, 0)
            })
            FrameLayout(this).apply {
                background = gradientBg()
                isClickable = true
                addView(col, FrameLayout.LayoutParams(-1, -1))
            }
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.OPAQUE
        )
        try { wm.addView(v, lp); root = v; update() } catch (_: Exception) {}
    }
}
