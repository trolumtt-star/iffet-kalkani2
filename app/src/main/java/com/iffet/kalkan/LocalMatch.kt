package com.iffet.kalkan

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.util.Base64

/**
 * İnternetsiz fotoğraf karşılaştırma: Gemini kontrol edemediğinde fotoğraf, odaların referans
 * fotoğraflarıyla telefonda karşılaştırılır.
 *
 * Yöntem: renk dağılımı (HSV histogramı) + kaba ışık/doku düzeni (8x8 parlaklık). Odaları birbirinden
 * ayıran şey çoğunlukla renkler ve yüzeyler (fayans, duvar, mobilya) olduğu için açı değişse de iş görür.
 */
object LocalMatch {
    private const val H_BINS = 18
    private const val S_BINS = 3
    private const val V_BINS = 3

    /** En az bu kadar fark yoksa "emin değil". */
    const val CLEAR_MARGIN = 0.05f

    fun decode(b64: String): Bitmap? = try {
        val bytes = Base64.decode(b64, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    } catch (_: Exception) { null }

    private class Feat(val hist: FloatArray, val grid: FloatArray)

    private fun features(src: Bitmap): Feat {
        val bmp = Bitmap.createScaledBitmap(src, 64, 64, true)
        val hist = FloatArray(H_BINS * S_BINS * V_BINS)
        val grid = FloatArray(64)
        val hsv = FloatArray(3)
        for (y in 0 until 64) for (x in 0 until 64) {
            val c = bmp.getPixel(x, y)
            Color.colorToHSV(c, hsv)
            val h = ((hsv[0] / 360f) * H_BINS).toInt().coerceIn(0, H_BINS - 1)
            val s = (hsv[1] * S_BINS).toInt().coerceIn(0, S_BINS - 1)
            val v = (hsv[2] * V_BINS).toInt().coerceIn(0, V_BINS - 1)
            hist[(h * S_BINS + s) * V_BINS + v] += 1f
            grid[(y / 8) * 8 + (x / 8)] += hsv[2]
        }
        val n = 64f * 64f
        for (i in hist.indices) hist[i] /= n
        for (i in grid.indices) grid[i] /= 64f
        return Feat(hist, grid)
    }

    /** 0..1: 1 = aynı. */
    private fun similarity(a: Feat, b: Feat): Float {
        var inter = 0f
        for (i in a.hist.indices) inter += minOf(a.hist[i], b.hist[i])
        var diff = 0f
        for (i in a.grid.indices) diff += kotlin.math.abs(a.grid[i] - b.grid[i])
        val layout = 1f - (diff / a.grid.size).coerceIn(0f, 1f)
        return inter * 0.75f + layout * 0.25f
    }

    /** Fotoğrafın her odaya benzerliği, çoktan aza. Fotoğrafı olmayan odalar atlanır. */
    fun rank(photo: Bitmap, rooms: List<Room>): List<Pair<Room, Float>> {
        val f = features(photo)
        return rooms.mapNotNull { r -> r.photo?.let { decode(it) }?.let { r to similarity(f, features(it)) } }
            .sortedByDescending { it.second }
    }

    enum class Verdict { MATCH, OTHER, UNSURE }

    /**
     * Fotoğraf, isTarget odalarından birine NET olarak mı benziyor?
     * MATCH: en benzer oda hedef ve ikinciden belirgin önde. OTHER: en benzer oda net başka oda. UNSURE: arada.
     */
    fun check(photo: Bitmap, rooms: List<Room>, isTarget: (Room) -> Boolean): Pair<Verdict, Room?> {
        val r = rank(photo, rooms)
        if (r.isEmpty() || r.none { isTarget(it.first) }) return Verdict.UNSURE to null
        val (best, s1) = r[0]
        val s2 = r.getOrNull(1)?.second ?: 0f
        return when {
            s1 - s2 < CLEAR_MARGIN -> Verdict.UNSURE to best
            isTarget(best) -> Verdict.MATCH to best
            else -> Verdict.OTHER to best
        }
    }

    fun isKitchen(r: Room) = Detector.normalize(r.name).contains("mutfak") || Detector.normalize(r.name).contains("kitchen")
}
