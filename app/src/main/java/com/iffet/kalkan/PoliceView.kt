package com.iffet.kalkan

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import kotlin.math.sin

/**
 * Top şeklinde, gözlü, kollu, coplu animasyonlu polis.
 *  - Gözler sağa sola bakarak ekranı tarar.
 *  - Sağ kolundaki copu sallar.
 *  - Kasketinde yanıp sönen mavi/kırmızı tepe lambası var.
 * angry = true: alarm modunda kaşları çatık, copu hızlı sallar, lamba hızlı yanar.
 */
class PoliceView(ctx: Context, private val angry: Boolean = false) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rect = RectF()
    private val start = SystemClock.uptimeMillis()

    override fun onDraw(cv: Canvas) {
        super.onDraw(cv)
        val t = (SystemClock.uptimeMillis() - start) / 1000f
        val w = width.toFloat(); val h = height.toFloat()
        val s = minOf(w, h)          // her şey bu boyuta göre çizilir
        val cx = w / 2f - s * 0.07f // cop sağa taşmasın
        val cy = h / 2f + s * 0.08f
        val r = s * 0.27f            // gövde (top) yarıçapı

        // --- Cop ve kollar (gövdenin arkasında başlar) ---
        val swing = sin(t * (if (angry) 14f else 5f)) * (if (angry) 35f else 22f)
        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND

        // Sol kol (belde, eli belinde)
        p.color = 0xFF1C3D7A.toInt(); p.strokeWidth = s * 0.075f
        path.reset()
        path.moveTo(cx - r * 0.85f, cy + r * 0.05f)
        path.quadTo(cx - r * 1.45f, cy + r * 0.25f, cx - r * 1.05f, cy + r * 0.7f)
        cv.drawPath(path, p)

        // Sağ kol + cop (sallanıyor)
        cv.save()
        cv.rotate(-30f + swing, cx + r * 0.85f, cy)
        p.color = 0xFF1C3D7A.toInt(); p.strokeWidth = s * 0.075f
        cv.drawLine(cx + r * 0.85f, cy, cx + r * 1.45f, cy - r * 0.35f, p)
        // el
        p.style = Paint.Style.FILL; p.color = 0xFFF2C9A0.toInt()
        cv.drawCircle(cx + r * 1.45f, cy - r * 0.35f, s * 0.05f, p)
        // cop
        p.style = Paint.Style.STROKE; p.color = 0xFF111111.toInt(); p.strokeWidth = s * 0.06f
        cv.drawLine(cx + r * 1.35f, cy - r * 0.15f, cx + r * 1.75f, cy - r * 1.05f, p)
        p.color = 0xFF555555.toInt(); p.strokeWidth = s * 0.02f
        cv.drawLine(cx + r * 1.62f, cy - r * 0.75f, cx + r * 1.72f, cy - r * 0.99f, p) // copun parlaklığı
        cv.restore()

        // --- Gövde (top) ---
        p.style = Paint.Style.FILL
        p.shader = RadialGradient(cx - r * 0.35f, cy - r * 0.35f, r * 1.4f,
            0xFF4F86E8.toInt(), 0xFF1A3F8F.toInt(), Shader.TileMode.CLAMP)
        cv.drawCircle(cx, cy, r, p)
        p.shader = null

        // Rozet
        p.color = 0xFFE3C26B.toInt()
        val bx = cx - r * 0.45f; val by = cy + r * 0.45f; val br = r * 0.16f
        path.reset()
        for (i in 0 until 10) {
            val a = Math.toRadians((i * 36 - 90).toDouble())
            val rr = if (i % 2 == 0) br else br * 0.5f
            val x = bx + (rr * Math.cos(a)).toFloat(); val y = by + (rr * Math.sin(a)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close(); cv.drawPath(path, p)

        // --- Gözler (tarıyor) ---
        val look = sin(t * (if (angry) 6f else 2.2f)) * r * 0.12f
        val eyeY = cy - r * 0.05f
        val eyeR = r * 0.24f
        for (dx in listOf(-r * 0.36f, r * 0.36f)) {
            p.color = 0xFFFFFFFF.toInt()
            cv.drawCircle(cx + dx, eyeY, eyeR, p)
            p.color = 0xFF111111.toInt()
            cv.drawCircle(cx + dx + look, eyeY + eyeR * 0.1f, eyeR * 0.5f, p)
            p.color = 0xFFFFFFFF.toInt()
            cv.drawCircle(cx + dx + look - eyeR * 0.18f, eyeY - eyeR * 0.12f, eyeR * 0.15f, p) // parıltı
        }

        // Kaşlar (sert bakış)
        p.style = Paint.Style.STROKE; p.color = 0xFF0B1E45.toInt(); p.strokeWidth = s * 0.04f
        val tilt = if (angry) r * 0.18f else r * 0.08f
        cv.drawLine(cx - r * 0.58f, eyeY - eyeR - r * 0.08f, cx - r * 0.16f, eyeY - eyeR - r * 0.08f + tilt, p)
        cv.drawLine(cx + r * 0.58f, eyeY - eyeR - r * 0.08f, cx + r * 0.16f, eyeY - eyeR - r * 0.08f + tilt, p)

        // Ağız
        p.strokeWidth = s * 0.03f
        rect.set(cx - r * 0.18f, cy + r * 0.3f, cx + r * 0.18f, cy + r * 0.5f)
        cv.drawArc(rect, if (angry) 200f else 20f, 140f, false, p)

        // --- Kasket ---
        p.style = Paint.Style.FILL
        p.color = 0xFF0B1E45.toInt()
        rect.set(cx - r * 0.85f, cy - r * 1.18f, cx + r * 0.85f, cy - r * 0.62f)
        cv.drawRoundRect(rect, r * 0.3f, r * 0.3f, p)
        // siper
        p.color = 0xFF050E22.toInt()
        rect.set(cx - r * 0.95f, cy - r * 0.72f, cx + r * 0.95f, cy - r * 0.55f)
        cv.drawRoundRect(rect, r * 0.1f, r * 0.1f, p)
        // kasket rozeti
        p.color = 0xFFE3C26B.toInt()
        cv.drawCircle(cx, cy - r * 0.9f, r * 0.11f, p)

        // --- Tepe lambası (mavi/kırmızı yanıp söner) ---
        val blink = ((t * (if (angry) 6f else 2f)).toInt() % 2 == 0)
        p.color = if (blink) 0xFFFF3B3B.toInt() else 0xFF3B8BFF.toInt()
        rect.set(cx - r * 0.2f, cy - r * 1.42f, cx + r * 0.2f, cy - r * 1.15f)
        cv.drawRoundRect(rect, r * 0.1f, r * 0.1f, p)
        p.color = (if (blink) 0x55FF3B3B else 0x553B8BFF)
        cv.drawCircle(cx, cy - r * 1.28f, r * 0.42f, p) // ışık hâlesi

        postInvalidateOnAnimation()
    }
}
