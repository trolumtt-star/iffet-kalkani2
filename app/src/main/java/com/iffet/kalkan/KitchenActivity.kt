package com.iffet.kalkan

import android.app.Activity
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.util.Base64
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import java.io.ByteArrayOutputStream

/**
 * Alarmı susturmak için: kamerayı açar, mutfağın fotoğrafını çektirir, Gemini'ye "bu mutfak mı?" diye sorar.
 * Galeriden eski fotoğraf seçilemez, sadece o an çekilen fotoğraf kabul edilir.
 * Fotoğraf sadece kontrol için kullanılır, sonra telefondan silinir.
 */
class KitchenActivity : Activity() {
    companion object { private const val REQ = 41 }

    private var photoUri: Uri? = null
    /** Son çekilen fotoğraf: Gemini kontrol edemezse telefonda referans fotoğraflarla karşılaştırmak için. */
    private var lastPhoto: Bitmap? = null
    private lateinit var status: TextView
    private lateinit var preview: ImageView
    private lateinit var progress: ProgressBar
    private lateinit var retry: android.widget.Button

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.statusBarColor = C.BG_TOP
        window.navigationBarColor = C.BG_BOTTOM

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(60), dp(24), dp(40))
        }
        col.addView(text(when (Store.alarmMode(this)) {
            "urge" -> "📷 Su bardağı kontrolü"; "seat" -> "📷 Oturduğun yer"; else -> "📷 Oda kontrolü"
        }, 26f, true).apply { gravity = Gravity.CENTER })
        status = text("Kamera açılıyor...", 16f, color = C.GOLD_SOFT).apply { gravity = Gravity.CENTER }
        col.addView(status)
        progress = ProgressBar(this).apply { visibility = android.view.View.GONE }
        col.addView(progress, LinearLayout.LayoutParams(dp(48), dp(48)).apply { topMargin = dp(16) })
        preview = ImageView(this).apply {
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        col.addView(preview, LinearLayout.LayoutParams(-1, dp(260)).apply { topMargin = dp(16) })
        retry = button("Tekrar çek", C.GOLD, C.BG_BOTTOM) { openCamera() }.apply {
            setTypeface(typeface, Typeface.BOLD)
            visibility = android.view.View.GONE
        }
        col.addView(retry)

        setContentView(ScrollView(this).apply { background = gradientBg(); addView(col) })
        if (b == null) openCamera()
    }

    private fun openCamera() {
        retry.visibility = android.view.View.GONE
        status.text = when (Store.alarmMode(this)) {
            "urge" -> "Mutfağa git, su bardağının fotoğrafını çek."
            "seat" -> "Hareket etmeden oturduğun yeri çek (kendini değil, çevreni)."
            else -> "Kalk, başka bir odaya git (tuvalet hariç) ve fotoğrafını çek."
        }
        val i = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
        try {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "kalkan_mutfak_${System.nanoTime()}.jpg")
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            }
            photoUri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            photoUri?.let {
                i.putExtra(MediaStore.EXTRA_OUTPUT, it)
                i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } catch (_: Exception) { photoUri = null }

        try {
            @Suppress("DEPRECATION")
            startActivityForResult(i, REQ)
        } catch (_: Exception) {
            // Telefonda kamera uygulaması yoksa kullanıcıyı kilitli bırakmayalım
            done("Kamera bulunamadı, alarm kapatıldı.")
        }
    }

    @Deprecated("Activity sonucu")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ) return
        if (resultCode != RESULT_OK) {
            deletePhoto()
            status.text = "Fotoğraf çekilmedi. Alarm susmayacak."
            retry.visibility = android.view.View.VISIBLE
            return
        }
        // Fotoğrafı okuma/küçültme arka planda: telefon donmasın
        status.text = "Fotoğraf hazırlanıyor..."
        progress.visibility = android.view.View.VISIBLE
        val thumb = data?.extras?.let { @Suppress("DEPRECATION") it.get("data") as? Bitmap }
        kotlin.concurrent.thread {
            val bmp = loadPhoto() ?: thumb
            deletePhoto()
            val b64 = bmp?.let {
                val out = ByteArrayOutputStream()
                it.compress(Bitmap.CompressFormat.JPEG, 75, out)
                Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            }
            runOnUiThread {
                if (bmp == null || b64 == null) {
                    progress.visibility = android.view.View.GONE
                    status.text = "Fotoğraf okunamadı, tekrar dene."
                    retry.visibility = android.view.View.VISIBLE
                } else {
                    preview.setImageBitmap(bmp)
                    lastPhoto = bmp
                    verify(b64)
                }
            }
        }
    }

    /** Reddedilince Gemini'nin ne dediği görünsün. */
    private fun why(): String = GeminiChecker.lastAnswer.takeIf { it.isNotBlank() }
        ?.let { "\n(Polisin cevabı: ${it.take(60)})" } ?: ""

    private fun verify(b64: String) {
        status.text = "Polis fotoğrafı kontrol ediyor..."
        progress.visibility = android.view.View.VISIBLE
        GeminiChecker.lastAnswer = ""
        val mode = Store.alarmMode(this)
        val urge = mode == "urge"
        if (mode == "seat") { verifySeat(b64); return }
        if (!urge) { verifyOtherRoom(b64); return }
        val prompt = if (urge)
            "Bu fotoğrafta bir içecek kabı var mı? Su bardağı, cam/plastik bardak, kupa, fincan, çay bardağı " +
            "hepsi sayılır (boş ya da dolu, elde ya da masada). Varsa EVET, hiç yoksa HAYIR. " +
            "Sadece tek kelime: EVET veya HAYIR."
        else "Bu fotoğraf bir evin MUTFAĞINDA mı çekilmiş? Mutfağın herhangi bir köşesi yeter: tezgah, ocak, " +
            "fırın, buzdolabı, lavabo/eviye, mutfak dolapları, çaydanlık, tencere, tabak, mutfak masası. " +
            "Mutfağa benziyorsa EVET, açıkça başka bir yerse (yatak odası, banyo, salon) HAYIR. " +
            "Sadece tek kelime: EVET veya HAYIR."
        GeminiChecker.askImage(this, b64, prompt, force = true) { ok ->
            progress.visibility = android.view.View.GONE
            when (ok) {
                true -> done(if (urge) "Helal olsun! Bardak onaylandı. Şimdi o suyu iç." else "Aferin! Mutfak onaylandı. Alarm sustu.")
                null -> localKitchen(urge)
                false -> {
                    status.text = (if (urge) "Bardak görünmüyor. Bardağı yakından, net ve aydınlıkta çek."
                        else "Bu mutfak gibi görünmüyor. Tezgahı, ocağı ya da buzdolabını içine alacak şekilde çek.") + why()
                    retry.visibility = android.view.View.VISIBLE
                }
            }
        }
    }

    /** Oturduğu yer tuvalet/banyo mu? EVET -> mutfağa gönder. HAYIR ya da kontrol edilemedi -> serbest. */
    private fun verifySeat(b64: String) {
        // Odaların fotoğrafları varsa: "bu hangi oda?" diye karşılaştır (daha kesin)
        val rooms = Rooms.all(this).filter { it.photo != null }
        if (rooms.size >= 2 && rooms.any { it.toilet }) {
            val list = rooms.mapIndexed { i, r -> "${i + 1}) ${r.name}" }.joinToString("\n")
            val q = "İLK fotoğraf şu an çekildi. Sonraki fotoğraflar evdeki odalardır, sırasıyla:\n$list\n" +
                "İlk fotoğraf bu odalardan hangisinde çekilmiş? Duvar, fayans, eşya ve renklere bak. " +
                "Sadece oda numarasını yaz (ör. 2). Hiçbirine benzemiyorsa 0 yaz."
            GeminiChecker.askImagesText(this, q, listOf(b64) + rooms.map { it.photo!! }, force = true) { ans ->
                if (ans == null) { localSeat(); return@askImagesText }   // Gemini yok: telefonda karşılaştır
                val n = Regex("\\d+").find(ans)?.value?.toIntOrNull()
                if (n == null) { verifySeatGeneric(b64); return@askImagesText }
                val room = rooms.getOrNull(n - 1)
                seatDecision(room?.toilet == true, if (room != null) room.name else null)
            }
            return
        }
        verifySeatGeneric(b64)
    }

    /**
     * Gemini yokken: oturulan yerin fotoğrafı odaların referans fotoğraflarıyla telefonda karşılaştırılır.
     * Tuvalete benziyor ya da emin değilse TUVALET sayılır (kaçış yolu olmasın). Net başka odaysa serbest.
     */
    private fun localSeat() {
        val photo = lastPhoto
        val rooms = Rooms.all(this).filter { it.photo != null }
        if (photo == null || rooms.size < 2 || rooms.none { it.toilet }) {
            progress.visibility = android.view.View.GONE
            status.text = "Fotoğraf kontrol edilemedi: ${GeminiChecker.lastStatus}\nOdaların fotoğrafı olmadığı için telefonda da karşılaştırılamadı. İnterneti aç ve tekrar çek. Süre işliyor!"
            retry.visibility = android.view.View.VISIBLE
            return
        }
        val (v, room) = LocalMatch.check(photo, rooms) { it.toilet }
        val note = "(İnternetsiz kontrol: referans fotoğraflarla karşılaştırıldı)\n"
        // Sadece tuvaletin referans fotoğrafına NET benziyorsa tuvalet; emin değilse serbest
        seatDecision(v == LocalMatch.Verdict.MATCH, room?.name)
        status.text = note + status.text
    }

    /** Gemini yokken mutfak/bardak fotoğrafı: "Mutfak" adlı odanın referans fotoğrafıyla karşılaştır. */
    // ---------------- Başka bir oda (tuvalet ve alarmın çaldığı oda hariç) ----------------

    private fun fromRoom(): Room? = Store.alarmFromRoom(this).takeIf { it.isNotBlank() }
        ?.let { id -> Rooms.all(this).firstOrNull { it.id == id } }

    private fun eligible(r: Room) = !r.toilet && r.id != Store.alarmFromRoom(this)

    private fun verifyOtherRoom(b64: String) {
        val rooms = Rooms.all(this).filter { it.photo != null }
        if (rooms.size >= 2 && rooms.any { eligible(it) }) {
            val list = rooms.mapIndexed { i, r -> "${i + 1}) ${r.name}" }.joinToString("\n")
            val q = "İLK fotoğraf şu an çekildi. Sonraki fotoğraflar evdeki odalardır, sırasıyla:\n$list\n" +
                "İlk fotoğraf bu odalardan hangisinde çekilmiş? Duvar, fayans, eşya ve renklere bak. " +
                "Sadece oda numarasını yaz (ör. 2). Hiçbirine benzemiyorsa 0 yaz."
            GeminiChecker.askImagesText(this, q, listOf(b64) + rooms.map { it.photo!! }, force = true) { ans ->
                if (ans == null) { localOtherRoom(); return@askImagesText }
                val n = Regex("\\d+").find(ans)?.value?.toIntOrNull()
                val room = n?.let { rooms.getOrNull(it - 1) }
                if (room == null) { verifyAnyRoomGeneric(b64); return@askImagesText }
                roomDecision(room)
            }
            return
        }
        verifyAnyRoomGeneric(b64)
    }

    private fun roomDecision(room: Room) {
        progress.visibility = android.view.View.GONE
        when {
            eligible(room) -> done("Aferin! ${room.name} onaylandı. Alarm sustu.")
            room.toilet -> { status.text = "Bu hâlâ tuvalet (${room.name}). Tuvaletten çık, başka bir odayı çek."; retry.visibility = android.view.View.VISIBLE }
            else -> { status.text = "Bu senin bulunduğun oda (${room.name}). Kalk, başka bir odaya git ve onu çek."; retry.visibility = android.view.View.VISIBLE }
        }
    }

    /** Oda fotoğrafları yoksa: banyo/tuvalet dışında herhangi bir oda mı? */
    private fun verifyAnyRoomGeneric(b64: String) {
        val prompt = "Bu fotoğraf bir evin içinde, BANYO/TUVALET DIŞINDA bir yerde mi çekilmiş (salon, yatak odası, " +
            "mutfak, koridor, balkon vb.)? Banyo/tuvaletse HAYIR, değilse EVET. Sadece tek kelime: EVET veya HAYIR."
        GeminiChecker.askImage(this, b64, prompt, force = true) { ok ->
            progress.visibility = android.view.View.GONE
            when (ok) {
                true -> done("Aferin! Oda onaylandı. Alarm sustu.")
                false -> { status.text = "Bu banyo/tuvalet gibi görünüyor. Başka bir odayı çek." + why(); retry.visibility = android.view.View.VISIBLE }
                null -> localOtherRoom()
            }
        }
    }

    /** İnternetsiz: en çok benzeyen (ya da en iyiye çok yakın) oda uygun bir odaysa kabul. */
    private fun localOtherRoom() {
        progress.visibility = android.view.View.GONE
        val photo = lastPhoto
        val rooms = Rooms.all(this).filter { it.photo != null }
        if (photo == null || rooms.size < 2 || rooms.none { eligible(it) }) {
            status.text = "Fotoğraf kontrol edilemedi: ${GeminiChecker.lastStatus}\nİnterneti aç ve tekrar çek."
            retry.visibility = android.view.View.VISIBLE
            return
        }
        val ranked = LocalMatch.rank(photo, rooms)
        val best = ranked.first()
        val okRoom = ranked.firstOrNull { eligible(it.first) && best.second - it.second < LocalMatch.CLEAR_MARGIN }
        if (okRoom != null) done("Aferin! ${okRoom.first.name} onaylandı (internetsiz kontrol). Alarm sustu.")
        else {
            status.text = "İnternetsiz kontrol: ${best.first.name} gibi görünüyor. " +
                (if (best.first.toilet) "Tuvaletten çık, " else "Kalk, ") + "başka bir odayı geniş açıdan çek.\nGemini neden kontrol edemedi: ${GeminiChecker.lastStatus}"
            retry.visibility = android.view.View.VISIBLE
        }
    }

    private fun localKitchen(urge: Boolean) {
        progress.visibility = android.view.View.GONE
        val photo = lastPhoto
        val rooms = Rooms.all(this).filter { it.photo != null }
        if (photo == null || rooms.none { LocalMatch.isKitchen(it) } || rooms.size < 2) {
            status.text = "Fotoğraf kontrol edilemedi: ${GeminiChecker.lastStatus}\nİnterneti aç ve tekrar çek. Alarm susmayacak." +
                "\n(İpucu: \"Mutfak\" adında fotoğraflı bir oda eklersen internetsiz de kontrol edilir.)"
            retry.visibility = android.view.View.VISIBLE
            return
        }
        // Mutfak en çok benzeyen oda ise ya da en iyiye çok yakınsa kabul (mutfak fotoğrafını reddetmesin)
        val ranked = LocalMatch.rank(photo, rooms)
        val best = ranked.firstOrNull()
        val kitchen = ranked.firstOrNull { LocalMatch.isKitchen(it.first) }
        val room = best?.first
        val ok = kitchen != null && best != null && best.second - kitchen.second < LocalMatch.CLEAR_MARGIN
        if (ok) {
            done((if (urge) "Helal olsun! " else "Aferin! ") + "Mutfak onaylandı (internetsiz kontrol). Alarm sustu.")
        } else {
            status.text = "İnternetsiz kontrol: fotoğraf mutfağa benzemiyor" + (room?.let { " (${it.name} gibi)" } ?: "") +
                ". Mutfağın referans fotoğrafındaki gibi geniş açıdan çek.\nGemini neden kontrol edemedi: ${GeminiChecker.lastStatus}"
            retry.visibility = android.view.View.VISIBLE
        }
    }

    private fun seatDecision(inToilet: Boolean, roomName: String?) {
        progress.visibility = android.view.View.GONE
        if (inToilet) {
            status.text = "Tuvaletsin. Hemen kalk, mutfağa git!"
            KalkanService.instance?.seatResult(inToilet = true)
        } else {
            status.text = (roomName?.let { "$it görünüyor. " } ?: "") + "Tamam, tuvalette değilsin. Alarm sustu."
            KalkanService.instance?.seatResult(inToilet = false) ?: Store.setAlarmActive(this, false)
        }
        status.postDelayed({ finish() }, 1500)
    }

    private fun verifySeatGeneric(b64: String) {
        val prompt = "Bu fotoğraf bir BANYO ya da TUVALET içinde mi çekilmiş? İşaretler: klozet, lavabo, " +
            "banyo fayansı, duş, küvet, havlu askısı, tuvalet kağıdı. Sadece tek kelime: EVET veya HAYIR."
        GeminiChecker.askImage(this, b64, prompt, force = true) { ok ->
            progress.visibility = android.view.View.GONE
            if (ok == null) { localSeat(); return@askImage }   // Gemini yok: telefonda karşılaştır
            if (ok == true) {
                status.text = "Tuvaletsin. Hemen kalk, mutfağa git!"
                KalkanService.instance?.seatResult(inToilet = true)
            } else {
                status.text = "Tamam, tuvalette değilsin. Alarm sustu."
                KalkanService.instance?.seatResult(inToilet = false) ?: Store.setAlarmActive(this, false)
            }
            status.postDelayed({ finish() }, 1500)
        }
    }

    private fun done(msg: String) {
        status.text = msg
        KalkanService.instance?.kitchenDone() ?: Store.setAlarmActive(this, false)
        status.postDelayed({ finish() }, 1200)
    }

    /** Büyük fotoğrafı küçülterek okur (Gemini'ye ~1000 px yeterli). */
    private fun loadPhoto(): Bitmap? {
        val uri = photoUri ?: return null
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0) return null
            var sample = 1
            while (bounds.outWidth / sample > 1100) sample *= 2
            contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            }
        } catch (_: Exception) { null }
    }

    private fun deletePhoto() {
        photoUri?.let { try { contentResolver.delete(it, null, null) } catch (_: Exception) {} }
        photoUri = null
    }

    @Deprecated("Geri tuşu")
    override fun onBackPressed() {
        // Geri tuşuyla kaçılmaz; alarm ekranı zaten arkada bekliyor
        if (!Store.alarmActive(this)) @Suppress("DEPRECATION") super.onBackPressed()
    }
}
