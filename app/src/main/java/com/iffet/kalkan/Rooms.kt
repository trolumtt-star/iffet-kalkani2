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

    /** Ortalama sinyal farkı. oneSided: kayıttan güçlü olmak fark sayılmaz (tuvalete daha da yaklaşmışsın). */
    fun distance(r: Room, scan: Map<String, Int>, oneSided: Boolean): Double {
        if (r.fp.isEmpty()) return Double.MAX_VALUE
        return r.fp.entries.map { (b, rec) ->
            val cur = scan[b] ?: MISSING
            if (oneSided) maxOf(0, rec - cur).toDouble() else abs(cur - rec).toDouble()
        }.average()
    }

    /** Şu an en çok benzenen oda ve farkı. */
    fun nearest(c: Context, scan: Map<String, Int>): Pair<Room, Double>? =
        all(c).map { it to distance(it, scan, oneSided = false) }.minByOrNull { it.second }

    /** Tuvalette mi? */
    fun inToilet(c: Context, scan: Map<String, Int>): Boolean {
        val rooms = all(c)
        val toilets = rooms.filter { it.toilet }
        if (toilets.isEmpty() || scan.isEmpty()) return false
        if (rooms.size == 1) return distance(toilets[0], scan, oneSided = true) <= TOILET_ONLY_MARGIN
        val (room, d) = nearest(c, scan) ?: return false
        return room.toilet && d <= MATCH_MAX
    }
}
