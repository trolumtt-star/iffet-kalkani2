package com.iffet.kalkan

import android.accessibilityservice.AccessibilityService
import android.animation.ValueAnimator
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * iPhone'daki Dynamic Island gibi ekranın üstünde açılan siyah kapsül.
 * İçinde animasyonlu polis ve "Göz altındasın · Polis inceliyor" yazısı var.
 * Ekran görüntüsü alınırken ayrıca görünmez bir katman ekrana dokunmayı engeller.
 */
class PoliceIsland(private val svc: AccessibilityService) {
    private val wm = svc.getSystemService(WindowManager::class.java)
    private val h = Handler(Looper.getMainLooper())
    private var pill: View? = null
    private var blocker: View? = null
    private var dotsAnim: ValueAnimator? = null

    val isShowing get() = pill != null

    fun show() {
        if (pill != null) return
        val view = buildPill()
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = svc.dp(10)
        }
        try {
            wm.addView(view, lp)
            pill = view
            // Dynamic Island gibi: küçükten açılır
            view.scaleX = 0.35f; view.scaleY = 0.6f; view.alpha = 0f
            view.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(450)
                .setInterpolator(OvershootInterpolator(1.6f)).start()
        } catch (_: Exception) { pill = null }
    }

    /** Ekrana dokunmayı engeller (ekran görüntüsü alınırken). */
    fun blockTouches() {
        if (blocker != null) return
        val v = FrameLayout(svc).apply {
            isClickable = true      // dokunuşları yutar
            isFocusable = false
            setBackgroundColor(0x01000000)
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        try { wm.addView(v, lp); blocker = v } catch (_: Exception) { blocker = null }
    }

    fun unblockTouches() {
        val v = blocker ?: return
        blocker = null
        try { wm.removeView(v) } catch (_: Exception) {}
    }

    fun hide() {
        unblockTouches()
        dotsAnim?.cancel(); dotsAnim = null
        val v = pill ?: return
        pill = null
        v.animate().scaleX(0.35f).scaleY(0.6f).alpha(0f).setDuration(300).withEndAction {
            try { wm.removeView(v) } catch (_: Exception) {}
        }.start()
    }

    private fun buildPill(): View = with(svc) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(6), dp(20), dp(6))
            background = rounded(0xFF000000.toInt(), 40)
            elevation = dp(8).toFloat()
        }
        row.addView(PoliceView(this), LinearLayout.LayoutParams(dp(54), dp(54)))

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), 0, 0, 0)
        }
        col.addView(TextView(this).apply {
            text = "Göz altındasın"
            textSize = 14f
            setTextColor(0xFFFFFFFF.toInt())
            setTypeface(typeface, Typeface.BOLD)
        })
        val sub = TextView(this).apply {
            text = "Polis inceliyor"
            textSize = 12f
            setTextColor(0xFF8FB4FF.toInt())
        }
        col.addView(sub)
        row.addView(col)

        // Yanıp sönen kırmızı kayıt noktası
        val dot = View(this).apply { background = rounded(0xFFFF3B3B.toInt(), 50) }
        row.addView(dot, LinearLayout.LayoutParams(dp(9), dp(9)).apply { leftMargin = dp(14) })

        dotsAnim = ValueAnimator.ofInt(0, 4).apply {
            duration = 1600
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener {
                val n = it.animatedValue as Int
                sub.text = "Polis inceliyor" + ".".repeat(n.coerceAtMost(3))
                dot.alpha = if (n % 2 == 0) 1f else 0.25f
            }
            start()
        }
        row
    }
}
