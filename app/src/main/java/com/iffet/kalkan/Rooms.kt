package com.iffet.kalkan

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

/**
 * Evin odaları: her odanın Wi-Fi sinyal izi (hangi ağ hangi güçte görünüyor) ve bir fotoğrafı.
 * Telefon şu an hangi odanın izine en çok benziyorsa o odada sayılır.
 */
data class Room(
    val id: String,
    val name: String,
    val toilet: Boolean,
    val fp: Map<String, Int>,   // bssid -> sinyal (dBm)
    val photo: String?          // küçük JPEG, base64
)

object Rooms {
    private const val MISSING = -100
    const val TOILET_ONLY_MARGIN = 6   // sadece tuvalet kayıtlıysa: kayıttan en fazla 6 dBm zayıf
    const val MATCH_MAX = 10.0         // birden fazla oda varsa: tuvalet izine ortalama en fazla 10 dBm fark

    private fun p(c: Context) = c.getSharedPreferences("kalkan", Context.MODE_PRIVATE)

    fun all(c: Context): List<Room> {
        migrate(c)
        return try {
            val a = JSONArray(p(c).getString("rooms", "[]"))
            (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                val fpO = o.getJSONObject("fp")
                Room(o.getString("id"), o.getString("name"), o.optBoolean("toilet"),
                    fpO.keys().asSequence().associateWith { fpO.getInt(it) },
                    o.optString("photo", "").ifBlank { null })
            }
        } catch (_: Exception) { emptyList() }
    }

    private fun save(c: Context, rooms: List<Room>) {
        val a = JSONArray()
        rooms.forEach { r ->
            a.put(JSONObject().put("id", r.id).put("name", r.name).put("toilet", r.toilet)
                .put("fp", JSONObject(r.fp as Map<*, *>)).put("photo", r.photo ?: ""))
        }
        p(c).edit().putString("rooms", a.toString()).apply()
    }

    fun add(c: Context, r: Room) = save(c, all(c) + r)
    fun remove(c: Context, id: String) = save(c, all(c).filter { it.id != id })

    /** Eski sürümdeki tek "tuvalet hotspot" kaydını oda listesine taşır. */
    private fun migrate(c: Context) {
        if (p(c).contains("rooms")) return
        val b = Store.toiletBssid(c)
        val list = if (b != null) listOf(Room("tuvalet", "Tuvalet (${Store.toiletSsid(c)})", true,
            mapOf(b to Store.toiletRssi(c)), null)) else emptyList()
        save(c, list)
    }

    /**
     * Ortalama sinyal farkı (dB). Bütün odalar AYNI ağ listesiyle (universe) karşılaştırılır;
     * bir odada ya da şu anki taramada görünmeyen ağ -100 (yok) sayılır. Böylece az/güçlü ağ seçerek
     * bir oda "daha benzer" görünemez.
     * oneSided (sadece tuvalet kayıtlıyken): kayıttan güçlü olmak fark sayılmaz.
     */
    fun distance(r: Room, scan: Map<String, Int>, oneSided: Boolean, universe: Set<String> = r.fp.keys): Double {
        if (r.fp.isEmpty() || universe.isEmpty()) return Double.MAX_VALUE
        // Güçlü sinyaller (hotspot gibi) daha çok sayılır; -85/-90 civarı uzak komşu ağları farkı ezmesin.
        var sum = 0.0; var wsum = 0.0
        for (b in universe) {
            val rec = r.fp[b] ?: MISSING
            val cur = scan[b] ?: MISSING
            val diff = if (oneSided) maxOf(0, rec - cur).toDouble() else abs(cur - rec).toDouble()
            val w = ((maxOf(rec, cur) + 95).coerceIn(1, 50)).toDouble() / 10.0 // -45 dBm -> 5, -90 dBm -> 0.5
            sum += diff * w; wsum += w
        }
        return if (wsum == 0.0) Double.MAX_VALUE else sum / wsum
    }

    /** Odalarda kayıtlı bütün ağlar. */
    private fun universe(rooms: List<Room>) = rooms.flatMap { it.fp.keys }.toSet()

    /** Şu an en çok benzenen oda ve farkı. */
    fun nearest(c: Context, scan: Map<String, Int>): Pair<Room, Double>? {
        val rooms = all(c)
        val u = universe(rooms)
        return rooms.map { it to distance(it, scan, oneSided = false, universe = u) }.minByOrNull { it.second }
    }

    /** Ekran için: her odanın farkı (küçükten büyüğe). */
    fun ranked(c: Context, scan: Map<String, Int>): List<Pair<Room, Double>> {
        val rooms = all(c); val u = universe(rooms)
        return rooms.map { it to distance(it, scan, oneSided = false, universe = u) }.sortedBy { it.second }
    }

    enum class Where { TOILET, UNSURE, OTHER }

    /** TOILET: net tuvalet. OTHER: net başka oda. UNSURE: arada. */
    fun classify(c: Context, scan: Map<String, Int>): Where {
        if (inToilet(c, scan)) return Where.TOILET
        val r = ranked(c, scan)
        val best = r.firstOrNull() ?: return Where.UNSURE
        val second = r.getOrNull(1)?.second ?: Double.MAX_VALUE
        return if (!best.first.toilet && second - best.second >= CLEAR_LEAD) Where.OTHER else Where.UNSURE
    }

    /** Tuvalet, ikinci en benzer odadan en az bu kadar (dB) daha benzer olmalı; yoksa kararsız = tuvalet değil. */
    const val CLEAR_LEAD = 3.0

    /** Tuvalette mi? Kararsız kalınca HAYIR der (yanlış alarm olmasın). */
    fun inToilet(c: Context, scan: Map<String, Int>): Boolean {
        val rooms = all(c)
        val toilets = rooms.filter { it.toilet }
        if (toilets.isEmpty() || scan.isEmpty()) return false
        if (rooms.size == 1) return distance(toilets[0], scan, oneSided = true) <= TOILET_ONLY_MARGIN
        val u = universe(rooms)
        val ranked = rooms.map { it to distance(it, scan, oneSided = false, universe = u) }.sortedBy { it.second }
        val (best, d) = ranked.first()
        val second = ranked.getOrNull(1)?.second ?: Double.MAX_VALUE
        return best.toilet && d <= MATCH_MAX && second - d >= CLEAR_LEAD
    }
}
