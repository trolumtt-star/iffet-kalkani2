package com.iffet.kalkan

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import android.widget.LinearLayout
import android.widget.TextView

/**
 * TikTok, Instagram, YouTube gibi uygulamalardayken ekranın üstünde duran iPhone kapsülü tarzı sayaç.
 * Her kaydırmada +1 artar ve zıplar. Gün içinde toplam kaç video kaydırdığını gösterir.
 * Dokunmaları engellemez.
 */
class ScrollCounter(private val svc: AccessibilityService) {
    private val wm = svc.getSystemService(WindowManager::class.java)
    private var root: View? = null
    private lateinit var numTv: TextView
    private lateinit var plusTv: TextView
    private lateinit var dot: View

    val isShowing get() = root != null

    fun show(count: Int) {
        if (root != null) { set(count, bump = false); return }
        val v = build()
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
        try { wm.addView(v, lp); root = v } catch (_: Exception) { return }
        set(count, bump = false)
        v.scaleX = 0.4f; v.scaleY = 0.6f; v.alpha = 0f
        v.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(400)
            .setInterpolator(OvershootInterpolator(1.8f)).start()
    }

    /** Kaydırınca: sayı artar, kapsül zıplar, "+1" yukarı uçar. */
    fun increment(count: Int) {
        if (root == null) return
        set(count, bump = true)
    }

    fun hide() {
        val v = root ?: return
        root = null
        v.animate().scaleX(0.4f).scaleY(0.6f).alpha(0f).setDuration(250).withEndAction {
            try { wm.removeView(v) } catch (_: Exception) {}
        }.start()
    }

    private fun set(count: Int, bump: Boolean) {
        numTv.text = count.toString()
        // Çok kaydırdıkça renk değişir: normal beyaz, 50+ turuncu, 100+ kırmızı
        val color = when {
            count >= 100 -> 0xFFFF5A52.toInt()
            count >= 50 -> 0xFFFFB347.toInt()
            else -> 0xFFFFFFFF.toInt()
        }
        numTv.setTextColor(color)
        dot.background = svc.rounded(color, 50)
        if (!bump) return
        val v = root ?: return
        v.animate().cancel()
        v.scaleX = 1.12f; v.scaleY = 1.12f
        v.animate().scaleX(1f).scaleY(1f).setDuration(350).setInterpolator(OvershootInterpolator(3f)).start()
        plusTv.alpha = 1f; plusTv.translationY = 0f
        plusTv.animate().alpha(0f).translationY(-svc.dp(14).toFloat()).setDuration(700).start()
    }

    private fun build(): View = with(svc) {
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(7), dp(16), dp(7))
            background = rounded(0xFF000000.toInt(), 40)
            elevation = dp(8).toFloat()

            dot = View(this@with)
            addView(dot, LinearLayout.LayoutParams(dp(8), dp(8)).apply { rightMargin = dp(8) })
            addView(TextView(this@with).apply {
                text = "Bugün"
                textSize = 12f
                setTextColor(0xFF9AA3AD.toInt())
            })
            numTv = TextView(this@with).apply {
                textSize = 16f
                setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL), Typeface.BOLD)
                setPadding(dp(6), 0, dp(4), 0)
            }
            addView(numTv)
            addView(TextView(this@with).apply {
                text = "video"
                textSize = 12f
                setTextColor(0xFF9AA3AD.toInt())
            })
            plusTv = TextView(this@with).apply {
                text = "+1"
                textSize = 12f
                setTextColor(0xFF7CE3A6.toInt())
                setTypeface(typeface, Typeface.BOLD)
                alpha = 0f
                setPadding(dp(6), 0, 0, 0)
            }
            addView(plusTv)
        }
    }
}
