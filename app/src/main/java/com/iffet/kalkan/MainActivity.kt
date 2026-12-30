package com.iffet.kalkan

import android.app.Activity
import android.app.AlertDialog
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.util.Calendar

class MainActivity : Activity() {
    private val h = Handler(Looper.getMainLooper())

    private lateinit var daysNum: TextView
    private lateinit var daysSub: TextView
    private lateinit var savesTv: TextView
    private lateinit var bestTv: TextView
    private lateinit var resetBtn: TextView
    private lateinit var watchSwitch: Switch
    private lateinit var partnerLabel: TextView
    private lateinit var partnerInfo: TextView
    private lateinit var partnerIn: EditText
    private lateinit var partnerBtn: Button
    private lateinit var famNumIn: EditText
    private lateinit var famNameIn: EditText
    private lateinit var famMsgIn: EditText
    private lateinit var famInfo: TextView
    private lateinit var waSwitch: Switch
    private lateinit var smsSwitch: Switch
    private lateinit var updateCard: LinearLayout
    private lateinit var updateText: TextView
    private lateinit var updateBtn: Button
    private var updating = false
    private lateinit var scrollNum: TextView
    private lateinit var scrollInfo: TextView
    private lateinit var watchInfo: TextView
    private lateinit var ownerInfo: TextView
    private lateinit var ownerBtn: Button
    private lateinit var urgeInfo: TextView
    private lateinit var lastLockTv: TextView
    private lateinit var walkSwitch: Switch
    private lateinit var walkStartIn: EditText
    private lateinit var walkEndIn: EditText
    private lateinit var walkInfo: TextView
    private lateinit var toiletSwitch: Switch
    private lateinit var toiletInfo: TextView
    private lateinit var roomsBox: LinearLayout
    private var roomsShown = ""
    private var pendingRoom: Room? = null
    private var roomPhotoUri: android.net.Uri? = null
    private lateinit var a11yRow: View
    private lateinit var adminRow: View
    private lateinit var a11yBtn: Button
    private lateinit var adminBtn: Button
    private lateinit var keyIn: EditText
    private lateinit var modelIn: EditText
    private lateinit var wordsIn: EditText
    private lateinit var allowIn: EditText
    private lateinit var geminiStatus: TextView
    private lateinit var saveBtn: Button
    private lateinit var lockIcon: TextView
    private lateinit var lockTitle: TextView
    private lateinit var lockText: TextView
    private lateinit var finishBtn: Button
    private lateinit var unlockBtn: Button
    private lateinit var relockBtn: Button

    private val admin by lazy { ComponentName(this, AdminReceiver::class.java) }
    private val dpm by lazy { getSystemService(DevicePolicyManager::class.java) }

    private val tick = object : Runnable {
        override fun run() { refresh(); h.postDelayed(this, 1000) }
    }

    private val multiLine = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
        InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS

    private fun save() {
        Store.saveSettings(this, keyIn.text.toString(), modelIn.text.toString(),
            wordsIn.text.toString(), allowIn.text.toString())
        allowIn.setText(Store.allowText(this))
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Store.migrate(this)
        window.statusBarColor = C.BG_TOP
        window.navigationBarColor = C.BG_BOTTOM

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(28), dp(18), dp(48))
        }

        // --- Güncelleme (sadece yeni sürüm varsa görünür) ---
        updateCard = card().apply {
            background = rounded(0x33E3C26B, 20, C.GOLD)
            addView(label("Yeni sürüm var"))
            updateText = text("", 14f); addView(updateText)
            updateBtn = button("Güncelle (silmeden üstüne kurar)", C.GOLD, C.BG_BOTTOM) { doUpdate() }
                .apply { setTypeface(typeface, Typeface.BOLD) }
            addView(updateBtn)
            visibility = View.GONE
        }
        col.addView(updateCard)

        // --- Üst kısım: başlık ve gün sayacı ---
        col.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(text("☪", 22f, color = C.GOLD).apply { setPadding(0, 0, dp(10), 0) })
            addView(text("İffet Kalkanı", 22f, true))
        })

        col.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(18), dp(26), dp(18), dp(24))
            background = rounded(C.CARD, 26, 0x55E3C26B)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) }
            daysNum = text("0", 64f, true, C.GOLD).apply {
                gravity = Gravity.CENTER
                setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL))
            }
            daysSub = text("gün temiz", 16f, color = C.GOLD_SOFT).apply { gravity = Gravity.CENTER }
            savesTv = text("", 14f, color = C.MUTED).apply { gravity = Gravity.CENTER; setPadding(0, dp(8), 0, 0) }
            bestTv = text("", 13f, true, C.GOLD_SOFT).apply { gravity = Gravity.CENTER }
            resetBtn = text("Düştüm, günü sıfırla", 14f, color = C.MUTED).apply {
                gravity = Gravity.CENTER
                setPadding(dp(16), dp(8), dp(16), dp(8))
                background = rounded(0x14FFFFFF, 50, C.LINE)
                layoutParams = LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(14) }
                setOnClickListener { askReset() }
            }
            addView(daysNum); addView(daysSub); addView(savesTv); addView(bestTv); addView(resetBtn)
        })

        // --- Bugünkü kaydırma sayısı ---
        col.addView(card().apply {
            addView(label("Bugün kaydırılan video"))
            scrollNum = text("0", 40f, true, C.GOLD).apply {
                setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL))
            }
            addView(scrollNum)
            scrollInfo = text("", 13f, color = C.MUTED); addView(scrollInfo)
        })

        // --- Günün ayeti (her gün değişir) ---
        val day = Calendar.getInstance().get(Calendar.DAY_OF_YEAR)
        val dv = Content.verses[day % Content.verses.size]
        col.addView(card(soft = true).apply {
            addView(label("Günün ayeti · ${dv.theme}"))
            dv.arabic?.let {
                addView(text(it, 21f, color = C.GOLD).apply {
                    gravity = Gravity.CENTER
                    textDirection = View.TEXT_DIRECTION_RTL
                    setLineSpacing(dp(6).toFloat(), 1.1f)
                    setPadding(0, dp(2), 0, dp(10))
                })
            }
            addView(text("“${dv.meal}”", 16f).apply { setTypeface(Typeface.SERIF, Typeface.ITALIC) })
            addView(text(dv.source, 13f, true, C.GOLD).apply { gravity = Gravity.END })
        })

        // --- Kilit durumu ---
        col.addView(card().apply {
            addView(label("Kilit"))
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                lockIcon = text("🔒", 28f).apply { setPadding(0, 0, dp(12), 0) }
                lockTitle = text("", 18f, true)
                addView(lockIcon); addView(lockTitle)
            })
            lockText = text("", 14f, color = C.MUTED); addView(lockText)
            finishBtn = button("Kurulumu bitir ve kilitle", C.GOLD, C.BG_BOTTOM) {
                save()
                Store.finishSetup(this@MainActivity)
                Toast.makeText(this@MainActivity, "Kilitlendi. Bismillah, yolun açık olsun.", Toast.LENGTH_LONG).show()
            }.apply { setTypeface(typeface, Typeface.BOLD) }
            unlockBtn = button("Kalkanı tamamen açma isteği (1 gün · USB'de 1 saat)", C.GREY) { askUnlock() }
            relockBtn = button("Vazgeçtim, kilitli kalsın", C.GREEN) { Store.relock(this@MainActivity) }
            addView(finishBtn); addView(unlockBtn); addView(relockBtn)

            // Arkadaş şifresi
            partnerLabel = label("Arkadaş şifresi").apply { setPadding(0, dp(18), 0, dp(4)) }
            partnerInfo = text("", 13f, color = C.MUTED)
            partnerIn = input("Şifre", "", 1,
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
            partnerBtn = button("", C.GREY) { partnerAction() }
            addView(partnerLabel); addView(partnerInfo); addView(partnerIn); addView(partnerBtn)
        })

        // --- Koruma izinleri ---
        col.addView(card().apply {
            addView(label("Koruma"))
            a11yRow = statusRow("Erişilebilirlik izni"); addView(a11yRow)
            adminRow = statusRow("Silinme koruması"); addView(adminRow)
            a11yBtn = button("Erişilebilirlik iznini aç") {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            adminBtn = button("Silinme korumasını aç") {
                startActivity(Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                    .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, admin)
                    .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                        "Bunu açınca İffet Kalkanı dürtü anında silinemez."))
            }
            addView(a11yBtn); addView(adminBtn)
            watchSwitch = Switch(this@MainActivity).apply {
                text = "Ekran polisi"
                textSize = 15f
                setTextColor(C.TEXT)
                setPadding(0, dp(10), 0, dp(4))
                isChecked = Store.watchEnabled(this@MainActivity)
                setOnCheckedChangeListener { _, on -> Store.setWatchEnabled(this@MainActivity, on) }
            }
            addView(watchSwitch)
            watchInfo = text("", 13f, color = C.MUTED); addView(watchInfo)
            addView(label("Güvenli mod engeli").apply { setPadding(0, dp(16), 0, dp(4)) })
            ownerInfo = text("", 14f); addView(ownerInfo)
            ownerBtn = button("Güvenli mod engelini kaldır", C.GREY) {
                val ok = Owner.release(this@MainActivity)
                Toast.makeText(this@MainActivity, if (ok) "Kaldırıldı" else "Kaldırılamadı", Toast.LENGTH_LONG).show()
                refresh()
            }
            addView(ownerBtn)
            addView(label("Dürtü butonu").apply { setPadding(0, dp(16), 0, dp(4)) })
            urgeInfo = text("", 14f); addView(urgeInfo)
            addView(text("Telegram, X (Twitter) ve gizli sekme her zaman engelli.", 13f, color = C.MUTED).apply {
                setPadding(0, dp(10), 0, 0)
            })
        })

        // --- Yürüyüş molası ---
        col.addView(card().apply {
            addView(label("Yürüyüş molası"))
            addView(text("Aktif saatlerde, SADECE Instagram'da ve tarayıcıda (anime, oyun, yapay zeka siteleri hariç) her 10 dakikada bir: telefonu yanına al, evin içinde 2 dakika yürü. Adımlar sayılır, 2 dakika yürüyene kadar ekran kapanmaz. \n\nUzun oturma: 20 dakika yürümezsen telefon titrer. 5 dakika daha kalkmazsan yürüyüş ekranı gelir. Animede, oyunda, TikTok'ta, YouTube'da ve yapay zekada sadece titrer. Kendiliğinden kalkıp dolaşırsan süre sıfırlanır.", 13f, color = C.MUTED))
            walkSwitch = Switch(this@MainActivity).apply {
                text = "Yürüyüş molası"
                textSize = 15f; setTextColor(C.TEXT); setPadding(0, dp(10), 0, dp(4))
                isChecked = Store.walkEnabled(this@MainActivity)
                setOnCheckedChangeListener { _, on ->
                    Store.setWalkEnabled(this@MainActivity, on)
                    if (on && !WalkCoach.hasPermission(this@MainActivity) && android.os.Build.VERSION.SDK_INT >= 29)
                        requestPermissions(arrayOf(android.Manifest.permission.ACTIVITY_RECOGNITION), 10)
                }
            }
            addView(walkSwitch)
            addView(text("Aktif saatler (başlangıç – bitiş, 0-23)", 13f, true, C.GOLD_SOFT).apply { setPadding(0, dp(8), 0, 0) })
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                walkStartIn = input("9", Store.walkStart(this@MainActivity).toString(), 1, InputType.TYPE_CLASS_NUMBER)
                    .apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(8) } }
                walkEndIn = input("1", Store.walkEnd(this@MainActivity).toString(), 1, InputType.TYPE_CLASS_NUMBER)
                    .apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
                addView(walkStartIn); addView(walkEndIn)
            })
            walkInfo = text("", 14f, color = C.GOLD_SOFT); addView(walkInfo)
            addView(button("Saatleri kaydet", C.GREY) {
                val s = walkStartIn.text.toString().toIntOrNull()?.coerceIn(0, 23)
                val e = walkEndIn.text.toString().toIntOrNull()?.coerceIn(0, 23)
                if (s == null || e == null) return@button
                if (Store.walkEnabled(this@MainActivity) && !Store.isSettingsUnlocked(this@MainActivity)) {
                    // Kilitliyken uyarı kaçmasın diye ekranda net göster
                    AlertDialog.Builder(this@MainActivity, android.R.style.Theme_Material_Dialog_Alert)
                        .setTitle("Kaydedilmedi")
                        .setMessage("Yürüyüş molası açıkken saatleri değiştirmek için önce acil şifreyle ayarları aç.")
                        .setPositiveButton("Tamam", null).show()
                    return@button
                }
                Store.setWalkHours(this@MainActivity, s, e)
                Toast.makeText(this@MainActivity, "Kaydedildi: $s:00 – $e:00", Toast.LENGTH_SHORT).show()
            })
        })

        // --- Tuvalet kontrolü ---
        col.addView(card().apply {
            addView(label("Tuvalet kontrolü ve odalar"))
            addView(text("Tuvalete yakın SABİT duran bir telefonun hotspot'unu aç (bağlanmana gerek yok). Her odanın İÇİNDEyken \"Oda ekle\"ye bas: adını yaz, kıpırdamadan 6 sn bekle (bütün ağlar kaydedilir), odanın fotoğrafını çek. Telefonu kullanırken 3 dakika tuvalette kalırsan alarm çalar: oturduğun yeri çekersin, odaların fotoğraflarıyla karşılaştırılır. Tuvaletse mutfağa gönderir; 60 sn içinde çekmezsen telefon 10 dakika kilitlenir.", 13f, color = C.MUTED))
            toiletSwitch = Switch(this@MainActivity).apply {
                text = "Tuvalet kontrolü"
                textSize = 15f; setTextColor(C.TEXT); setPadding(0, dp(10), 0, dp(4))
                isChecked = Store.toiletEnabled(this@MainActivity)
                setOnCheckedChangeListener { _, on -> Store.setToiletEnabled(this@MainActivity, on) }
            }
            addView(toiletSwitch)
            toiletInfo = text("", 14f, color = C.GOLD_SOFT); addView(toiletInfo)
            roomsBox = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL }
            addView(roomsBox)
            addView(button("➕  Oda ekle (odanın içindeyken bas)", C.GREY) { addRoomStart() })
        })

        // --- Aile bildirimi ---
        col.addView(card().apply {
            addView(label("Aile bildirimi"))
            addView(text("Ekran polisi kışkırtıcı bir şey yakalarsa, +18 bir siteye girersen ya da kalkanı kapatmaya çalışırsan bu numaralara otomatik mesaj gider. Klavyede yazdıkların için gitmez.", 13f, color = C.MUTED))
            waSwitch = Switch(this@MainActivity).apply {
                text = "WhatsApp'tan gönder"
                textSize = 15f; setTextColor(C.TEXT); setPadding(0, dp(10), 0, dp(2))
                isChecked = Store.familyWa(this@MainActivity)
                setOnCheckedChangeListener { _, on -> Store.setFamilyWa(this@MainActivity, on) }
            }
            smsSwitch = Switch(this@MainActivity).apply {
                text = "SMS olarak gönder"
                textSize = 15f; setTextColor(C.TEXT); setPadding(0, dp(2), 0, dp(6))
                isChecked = Store.familySms(this@MainActivity)
                setOnCheckedChangeListener { _, on ->
                    Store.setFamilySms(this@MainActivity, on)
                    if (on && !FamilyAlert.hasPermission(this@MainActivity)) askSms()
                }
            }
            addView(waSwitch); addView(smsSwitch)
            famNumIn = input("Her satıra bir numara (ör. 05321234567)", Store.familyNumbersText(this@MainActivity), 2,
                InputType.TYPE_CLASS_PHONE)
            addView(famNumIn)
            famNameIn = input("Senin adın (mesajda geçer)", Store.familyName(this@MainActivity), 1,
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS)
            addView(famNameIn)
            addView(text("Mesaj ({isim} ve {neden} otomatik doldurulur)", 13f, true, C.GOLD_SOFT).apply { setPadding(0, dp(10), 0, 0) })
            famMsgIn = input("", Store.familyTemplate(this@MainActivity), 3, multiLine)
            addView(famMsgIn)
            famInfo = text("", 13f, color = C.MUTED).apply { setPadding(0, dp(8), 0, 0) }
            addView(famInfo)
            addView(button("Aile ayarlarını kaydet") { saveFamily() })
            addView(button("Deneme mesajı gönder", C.GREY) {
                if (Store.familySms(this@MainActivity) && !Store.familyWa(this@MainActivity) &&
                    !FamilyAlert.hasPermission(this@MainActivity)) { askSms(); return@button }
                val ok = FamilyAlert.test(this@MainActivity)
                Toast.makeText(this@MainActivity, if (ok) "Deneme mesajı gönderildi" else "Gönderilemedi: numara kayıtlı mı?", Toast.LENGTH_LONG).show()
            })
        })

        // --- Gemini ---
        col.addView(card().apply {
            addView(label("Gemini site kontrolü"))
            addView(text("aistudio.google.com'dan ücretsiz anahtar al. Her satıra bir anahtar yaz; biri dolunca sıradakine geçer. Sadece site adı gönderilir.", 13f, color = C.MUTED))
            keyIn = input("Her satıra bir API anahtarı", Store.apiKeyText(this@MainActivity), 2, multiLine)
            addView(keyIn)
            addView(text("Modeller (yukarıdan aşağı denenir)", 13f, true, C.GOLD_SOFT).apply { setPadding(0, dp(12), 0, 0) })
            modelIn = input(Store.DEFAULT_MODELS.joinToString("\n"), Store.modelText(this@MainActivity), 3, multiLine)
            addView(modelIn)
            geminiStatus = text("", 13f, color = C.MUTED).apply { setPadding(0, dp(8), 0, 0) }
            addView(geminiStatus)
        })

        // --- Kelimeler ve izinli siteler ---
        col.addView(card().apply {
            addView(label("Ekstra yasaklı kelimeler"))
            wordsIn = input("ör: kelime1, kelime2", Store.extraWords(this@MainActivity), 1,
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
            addView(wordsIn)
            addView(label("İzin verilen siteler").apply { setPadding(0, dp(18), 0, dp(6)) })
            addView(text("Yanlışlıkla engellenen siteleri yaz (ör. vapi.ai). Klavye koruması orada da çalışır.", 13f, color = C.MUTED))
            allowIn = input("ör: vapi.ai", Store.allowText(this@MainActivity), 2, multiLine)
            addView(allowIn)
            saveBtn = button("Ayarları kaydet") {
                val k = keyIn.text.toString(); val m = modelIn.text.toString()
                val w = wordsIn.text.toString(); val a = allowIn.text.toString()
                if (Store.isSettingsUnlocked(this@MainActivity) || Store.isStricter(this@MainActivity, k, m, w, a)) {
                    save()
                    Toast.makeText(this@MainActivity, "Kaydedildi", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this@MainActivity, "Kilitliyken sadece ekleme yapabilirsin (anahtar, kelime). Silmek/değiştirmek için acil şifre ya da 1 günlük bekleme gerekiyor.", Toast.LENGTH_LONG).show()
                }
            }
            addView(saveBtn)
        })

        lastLockTv = text("", 13f, color = C.MUTED)
        col.addView(card().apply { addView(label("Son kilit neden oldu")); addView(lastLockTv) })

        col.addView(text("İffet Kalkanı sürüm " + try { packageManager.getPackageInfo(packageName, 0).versionName } catch (_: Exception) { "?" },
            12f, color = C.MUTED).apply { gravity = Gravity.CENTER; setPadding(0, dp(24), 0, 0) })

        setContentView(ScrollView(this).apply {
            background = gradientBg()
            addView(col)
        })
    }

    private fun doUpdate() {
        if (!Updater.canInstall(this)) {
            Toast.makeText(this, "Bir kereliğine \"Bu kaynaktan izin ver\"i aç, sonra geri gelip tekrar Güncelle'ye bas.", Toast.LENGTH_LONG).show()
            Updater.openInstallPermission(this)
            return
        }
        updating = true
        updateBtn.isEnabled = false
        Updater.start(this) { msg ->
            updateText.text = msg
            if (!msg.startsWith("İndiriliyor") && !msg.startsWith("Kuruluyor")) { updating = false; updateBtn.isEnabled = true }
        }
    }

    private fun canEditRooms() = Rooms.all(this).isEmpty() || Store.isSettingsUnlocked(this)

    /** 1) İsim ve "tuvalet mi" sor. */
    private fun addRoomStart() {
        if (!canEditRooms()) {
            Toast.makeText(this, "Oda eklemek/silmek için acil şifre ya da 1 günlük bekleme gerekiyor.", Toast.LENGTH_LONG).show()
            return
        }
        if (!ToiletWatcher.hasLocationPermission(this)) {
            requestPermissions(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION,
                android.Manifest.permission.ACCESS_COARSE_LOCATION), 8)
            Toast.makeText(this, "Wi-Fi ağlarını görmek için konum izni gerekiyor. İzin verip tekrar bas.", Toast.LENGTH_LONG).show()
            return
        }
        ToiletWatcher.requestScan(this) // isim yazılırken tarama başlasın
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0) }
        val nameIn = EditText(this).apply { hint = "Odanın adı (ör. Salon)"; setTextColor(C.TEXT); setHintTextColor(0x88FFFFFF.toInt()) }
        val toiletCb = android.widget.CheckBox(this).apply { text = "Bu oda tuvalet/banyo"; setTextColor(C.TEXT) }
        box.addView(nameIn); box.addView(toiletCb)
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Oda ekle")
            .setView(box)
            .setPositiveButton("Devam") { _, _ ->
                val name = nameIn.text.toString().trim().ifEmpty { if (toiletCb.isChecked) "Tuvalet" else "Oda" }
                addRoomPickNetworks(name, toiletCb.isChecked)
            }
            .setNegativeButton("Vazgeç", null)
            .show()
    }

    /**
     * 2) Görünen BÜTÜN ağlar otomatik kaydedilir (seçim yok: seçim yapınca odalar adil karşılaştırılamıyordu).
     * İki tarama yapılıp ortalaması alınır.
     */
    private fun addRoomPickNetworks(name: String, toilet: Boolean) {
        Toast.makeText(this, "Odanın içinde kıpırdamadan bekle, ağlar taranıyor (6 sn)...", Toast.LENGTH_LONG).show()
        h.postDelayed({
            val first = ToiletWatcher.scanMap(this)
            ToiletWatcher.requestScan(this)
            h.postDelayed({
                val second = ToiletWatcher.scanMap(this)
                val fp = (first.keys + second.keys).associateWith { b ->
                    listOfNotNull(first[b], second[b]).average().toInt()
                }.entries.sortedByDescending { it.value }.take(25).associate { it.key to it.value }
                if (fp.isEmpty()) {
                    Toast.makeText(this, "Hiç ağ görünmüyor. Wi-Fi'ı (bağlanmadan) ve konumu aç, hotspot açık mı bak.", Toast.LENGTH_LONG).show()
                    return@postDelayed
                }
                AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                    .setTitle("$name: ${fp.size} ağ kaydedilecek")
                    .setMessage("Şimdi odanın fotoğrafını çek (duvarlar, eşyalar, fayans görünsün).")
                    .setPositiveButton("Fotoğrafı çek") { _, _ ->
                        pendingRoom = Room(java.util.UUID.randomUUID().toString(), name, toilet, fp, null)
                        takeRoomPhoto()
                    }
                    .setNegativeButton("Vazgeç", null)
                    .show()
            }, 3000)
        }, 3000)
    }

    /** 3) Odanın fotoğrafı. */
    private fun takeRoomPhoto() {
        val i = Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE)
        try {
            roomPhotoUri = contentResolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                android.content.ContentValues().apply {
                    put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, "kalkan_oda_${System.nanoTime()}.jpg")
                    put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                })
            roomPhotoUri?.let { i.putExtra(android.provider.MediaStore.EXTRA_OUTPUT, it)
                i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            @Suppress("DEPRECATION")
            startActivityForResult(i, 31)
        } catch (_: Exception) { finishRoom(null) }
    }

    @Deprecated("Activity sonucu")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 31) return
        var b64: String? = null
        val uri = roomPhotoUri
        if (resultCode == RESULT_OK && uri != null) {
            try {
                val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) }
                var sample = 1
                while (bounds.outWidth / sample > 1000) sample *= 2
                val bmp = contentResolver.openInputStream(uri)?.use {
                    android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })
                }
                if (bmp != null) {
                    val scale = 480f / maxOf(bmp.width, bmp.height)
                    val small = if (scale < 1f) android.graphics.Bitmap.createScaledBitmap(bmp,
                        (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true) else bmp
                    val out = java.io.ByteArrayOutputStream()
                    small.compress(android.graphics.Bitmap.CompressFormat.JPEG, 60, out)
                    b64 = android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP)
                }
            } catch (_: Exception) {}
        }
        uri?.let { try { contentResolver.delete(it, null, null) } catch (_: Exception) {} }
        roomPhotoUri = null
        finishRoom(b64)
    }

    private fun finishRoom(photo: String?) {
        val r = pendingRoom ?: return
        pendingRoom = null
        Rooms.add(this, r.copy(photo = photo))
        if (r.toilet) askBackgroundLocation()
        Toast.makeText(this, "${r.name} kaydedildi" + if (photo == null) " (fotoğrafsız)" else "", Toast.LENGTH_LONG).show()
        roomsShown = ""
        refresh()
    }

    private fun renderRooms() {
        val rooms = Rooms.all(this)
        val key = rooms.joinToString { it.id }
        if (key == roomsShown) return
        roomsShown = key
        roomsBox.removeAllViews()
        rooms.forEach { room ->
            roomsBox.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(6), 0, dp(6))
                addView(text((if (room.toilet) "🚽 " else "🏠 ") + room.name +
                    (if (room.photo != null) "  📷" else ""), 15f).apply {
                    layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                })
                addView(text("Sil", 13f, true, 0xFFFFB4B0.toInt()).apply {
                    setPadding(dp(14), dp(6), dp(14), dp(6))
                    background = rounded(0x22C9534F, 50)
                    setOnClickListener {
                        if (!canEditRooms()) {
                            Toast.makeText(this@MainActivity, "Silmek için acil şifre ya da 1 günlük bekleme gerekiyor.", Toast.LENGTH_LONG).show()
                        } else {
                            Rooms.remove(this@MainActivity, room.id); roomsShown = ""; refresh()
                        }
                    }
                })
            })
        }
    }

    /** Arka planda da ağları görebilmek için "Her zaman izin ver" gerekir. */
    private fun askBackgroundLocation() {
        if (android.os.Build.VERSION.SDK_INT < 29) return
        if (checkSelfPermission(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED) return
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Bir izin daha")
            .setMessage("Uygulama kapalıyken de tuvalete girdiğini anlayabilmesi için konumda \"Her zaman izin ver\"i seçmen gerekiyor.")
            .setPositiveButton("Tamam") { _, _ ->
                requestPermissions(arrayOf(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION), 9)
            }
            .show()
    }

    private fun askSms() {
        requestPermissions(arrayOf(android.Manifest.permission.SEND_SMS), 7)
    }

    private fun saveFamily() {
        val n = famNumIn.text.toString(); val nm = famNameIn.text.toString(); val t = famMsgIn.text.toString()
        if (!Store.isUnlocked(this) && !Store.familyIsStricter(this, n, nm, t)) {
            Toast.makeText(this, "Kilitliyken sadece numara ekleyebilirsin. Silmek/değiştirmek için 1 günlük bekleme gerekiyor (acil şifre bunu açmaz).", Toast.LENGTH_LONG).show()
            return
        }
        Store.saveFamily(this, n, nm, t)
        famNumIn.setText(Store.familyNumbersText(this))
        if (Store.familySms(this) && !FamilyAlert.hasPermission(this)) askSms()
        Toast.makeText(this, "Aile ayarları kaydedildi", Toast.LENGTH_SHORT).show()
    }

    private fun askUnlock() {
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Kalkanı gevşetmek istiyor musun?")
            .setMessage("1 gün sonra kalkan 30 dakikalığına tamamen açılacak. Telefon bilgisayara USB ile bağlıysa 1 saat yeter." +
                (if (Store.familyNumbers(this).isNotEmpty()) "\n\nAilene bu istek hakkında SMS gidecek." else "") +
                "\n\nBu kararı dürtü anında veriyorsan vazgeç. “Kim Allah'tan sakınırsa Allah ona bir çıkış yolu açar.” (Talak, 2)")
            .setPositiveButton("Başlat") { _, _ ->
                Store.requestUnlock(this)
                FamilyAlert.important(this, "kalkanı kapatmak için 1 günlük bekleme başlattı")
                refresh()
            }
            .setNegativeButton("Vazgeçtim", null)
            .show()
    }

    private fun partnerAction() {
        // Bekleme sürerken buton "vazgeç" işlevi görür
        if (!Store.isUnlocked(this) && Store.settingsPendingMsLeft(this) > 0) {
            Store.closeSettings(this)
            Toast.makeText(this, "Helal olsun, vazgeçtin. Ayarlar açılmayacak.", Toast.LENGTH_LONG).show()
            refresh(); return
        }
        val pw = partnerIn.text.toString()
        // Şifre yoksa ilk kez koymak kilitliyken de serbest (değiştirmek/kaldırmak 48 saat)
        if (Store.isUnlocked(this) || (!Store.hasPartner(this) && pw.isNotBlank())) {
            // Kilit açıkken: arkadaş kendi şifresini koyar (boş bırakırsa şifre kaldırılır)
            Store.setPartner(this, pw)
            partnerIn.setText("")
            Toast.makeText(this, if (pw.isBlank()) "Arkadaş şifresi kaldırıldı" else "Arkadaş şifresi kaydedildi", Toast.LENGTH_SHORT).show()
        } else {
            if (Store.tryPartner(this, pw)) {
                partnerIn.setText("")
                FamilyAlert.important(this, "acil şifreyle kalkanın ayarlarını açma isteği başlattı (30 dk sonra açılacak)")
                Toast.makeText(this, "Ayarlar 30 dakika sonra açılacak. Dürtü geçerse vazgeç.", Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(this, "Şifre yanlış", Toast.LENGTH_SHORT).show()
            }
        }
        refresh()
    }

    private fun appName(pkg: String): String = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (_: Exception) { pkg }

    private fun askReset() {
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Günü sıfırla")
            .setMessage("Dürüst olman zaten kazanmanın başlangıcı. Sayaç sıfırlanacak, en uzun serin saklanacak.\n\nSıfırlansın mı?")
            .setPositiveButton("Sıfırla, yeniden başlıyorum") { _, _ ->
                Store.resetDays(this)
                refresh()
                AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                    .setTitle("Bismillah, yeni bir başlangıç")
                    .setMessage("“Ey nefislerine karşı aşırı giden kullarım! Allah'ın rahmetinden ümidinizi kesmeyin. Allah bütün günahları bağışlar.”\n— Zümer Suresi, 53\n\n“Ancak tövbe eden, iman edip salih amel işleyenler başka. Allah onların kötülüklerini iyiliklere çevirir.”\n— Furkan Suresi, 70\n\nKalk, abdest al, tövbe et. Düşmek değil, düştüğün yerde kalmak kaybettirir.")
                    .setPositiveButton("Amin, devam") { d, _ -> d.dismiss() }
                    .show()
            }
            .setNegativeButton("Vazgeç", null)
            .show()
    }

    override fun onResume() {
        super.onResume()
        TrustedClock.syncFromNetwork(this)
        Remote.refresh(this, force = true) { refresh() }
        h.post(tick)
    }
    override fun onPause() { h.removeCallbacks(tick); super.onPause() }

    private fun a11yOn(): Boolean =
        Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            ?.contains("$packageName/") == true

    private fun refresh() {
        val a11y = a11yOn()
        val adm = dpm.isAdminActive(admin)
        val setup = Store.setupDone(this)
        val unlocked = Store.isUnlocked(this)

        if (Updater.updateAvailable(this)) {
            updateCard.visibility = View.VISIBLE
            if (!updating) updateText.text = "Sürüm ${Remote.latestVersionName(this)}" +
                Remote.latestNotes(this).let { if (it.isBlank()) "" else "\n$it" }
        } else updateCard.visibility = View.GONE

        a11yRow.setChip(a11y)
        adminRow.setChip(adm)
        a11yBtn.visibility = if (a11y) View.GONE else View.VISIBLE
        adminBtn.visibility = if (adm) View.GONE else View.VISIBLE

        // Yürüyüş molası (kapatmak tam kilit açma ister, açmak serbest)
        walkSwitch.isEnabled = unlocked || !walkSwitch.isChecked
        walkSwitch.alpha = if (walkSwitch.isEnabled) 1f else 0.6f
        walkInfo.text = when {
            !Store.walkEnabled(this) -> ""
            !WalkCoach.hasPermission(this) -> "⚠️ Fiziksel aktivite izni yok. Anahtarı kapatıp açarak izin ver."
            else -> {
                val now = java.text.SimpleDateFormat("HH:mm", java.util.Locale("tr")).format(java.util.Date(TrustedClock.now(this)))
                "Kayıtlı saatler: %02d:00 – %02d:00 · Kalkanın saati: %s%s\nBugün %d kez yürüdün. %s%s".format(
                    Store.walkStart(this), Store.walkEnd(this), now,
                    if (TrustedClock.isAutoTime(this)) "" else " (⚠️ Otomatik saat kapalı, saat kayabilir)",
                    Store.walksToday(this),
                    if (WalkCoach.inActiveHours(this)) "Şu an aktif." else "Şu an aktif saat dışında, uyarmaz.",
                    if (WalkCoach.stillMinutes >= 0) "\n${WalkCoach.stillMinutes} dakikadır yürümedin." else "")
            }
        }

        // Tuvalet kontrolü durumu (kapatmak tam kilit açma ister, açmak serbest)
        toiletSwitch.isEnabled = unlocked || !toiletSwitch.isChecked
        toiletSwitch.alpha = if (toiletSwitch.isEnabled) 1f else 0.6f
        renderRooms()
        val rooms = Rooms.all(this)
        toiletInfo.text = when {
            rooms.none { it.toilet } -> "Henüz tuvalet eklenmedi. Tuvaletin içindeyken \"Oda ekle\"ye bas ve \"Bu oda tuvalet\"i işaretle."
            !ToiletWatcher.hasLocationPermission(this) -> "⚠️ Konum izni yok. \"Oda ekle\"ye basıp izin ver."
            else -> {
                val scan = ToiletWatcher.scanMap(this) // anlık (alarm kararı yumuşatılmış sinyalle verilir)
                val ranked = Rooms.ranked(this, scan)
                val inT = Rooms.inToilet(this, scan)
                val best = ranked.firstOrNull()
                val decision = when {
                    inT -> "TUVALET (2. kez görülünce 3 dk sayaç başlar)"
                    best?.first?.toilet == true -> "kararsız, fark az (alarm yok)"
                    else -> "${best?.first?.name ?: "?"} (alarm yok)"
                }
                if (scan.isEmpty()) "Şu an hiç ağ görünmüyor (Wi-Fi/konum açık mı?)"
                else "Benzerlik (küçük = daha benzer):\n" +
                    ranked.joinToString("  ·  ") { "${it.first.name} ${"%.0f".format(it.second)} dB" } +
                    "\nKarar: $decision"
            }
        }

        val wins = Store.urgeWins(this)
        urgeInfo.text = "Dürtün geldiğinde sesi tamamen kıs (%0), sonra ses kısma tuşuna hızlıca 3 kez daha bas: alarm çalar, mutfakta su bardağının fotoğrafını çekene kadar susmaz. Ses açıkken kısmak alarm çaldırmaz." +
            (if (wins > 0) "\nDürtüyü $wins kez yendin. Maşallah!" else "")

        val owner = Owner.isOwner(this)
        Owner.sync(this)
        ownerInfo.text = when {
            !owner && !Owner.hasGrant(this) -> "Kurulu değil. Bilgisayardan bir kez ayarlanması gerekiyor."
            !owner && !unlocked -> if (Owner.safeBootBlocked(this) == false) "⚠️ İzin var ama telefon güvenli modu kapatmadı."
                else "✓ Açık: kalkan kilitliyken güvenli mod kapalı."
            unlocked -> "Kurulu. Kilit açık olduğu için şu an engellemiyor."
            else -> "✓ Açık: kalkan kilitliyken güvenli mod ve silme kapalı."
        }
        ownerBtn.visibility = if (owner && unlocked) View.VISIBLE else View.GONE

        lastLockTv.text = Store.lastLock(this).ifBlank { "Henüz kayıt yok." }

        val saves = Store.saves(this)
        savesTv.text = if (saves == 0) "Kalkan hazır. Allah yardımcın olsun."
            else "Kalkan seni $saves kez korudu"

        geminiStatus.text = "Anahtar: ${Store.apiKeys(this).size} · Model: ${Store.models(this).size}\n${GeminiChecker.lastStatus}"

        val today = Store.scrollsToday(this)
        scrollNum.text = today.toString()
        scrollNum.setTextColor(when { today >= 100 -> 0xFFFF5A52.toInt(); today >= 50 -> 0xFFFFB347.toInt(); else -> C.GOLD })
        val apps = Store.scrollAppsToday(this).joinToString("\n") { (pkg, n) -> "${appName(pkg)}: $n" }
        scrollInfo.text = (if (apps.isEmpty()) "Bugün hiç kaydırmadın. Maşallah." else apps) +
            "\nDün: ${Store.scrollsYesterday(this)}"

        watchInfo.text = when {
            !ScreenWatcher.supported -> "Ekran polisi Android 11 ve üstünde çalışır."
            Store.apiKeys(this).isEmpty() -> "Ekran polisi için Gemini anahtarı lazım."
            else -> "Sadece TikTok, Instagram, YouTube, Facebook, Snapchat, Reddit gibi uygulamalarda ve tarayıcılarda 5 dk'da bir (gizli sekmede 2 dk) ekrana bakar. Müzik, mesaj vb. uygulamalara karışmaz. Görüntü Gemini'ye sorulur, kaydedilmez. Kışkırtıcı bir şey görürse alarm çalar, mutfağın fotoğrafını çekene kadar susmaz."
        }
        // Kapatmak kilide bağlı; açmak her zaman serbest
        watchSwitch.isEnabled = ScreenWatcher.supported && (unlocked || !watchSwitch.isChecked)
        watchSwitch.alpha = if (watchSwitch.isEnabled) 1f else 0.6f

        // Kilitliyken de yazılabilir; kaydederken sadece sıkılaştıran değişiklikler kabul edilir
        val settingsOpen = Store.isSettingsUnlocked(this)
        modelIn.isEnabled = settingsOpen; modelIn.alpha = if (settingsOpen) 1f else 0.45f
        val nameOpen = unlocked || Store.familyName(this).isBlank()
        famNameIn.isEnabled = nameOpen; famNameIn.alpha = if (nameOpen) 1f else 0.45f
        famMsgIn.isEnabled = unlocked; famMsgIn.alpha = if (unlocked) 1f else 0.45f

        val fams = Store.familyNumbers(this).size
        // Kapatmak 48 saat, açmak serbest
        waSwitch.isEnabled = unlocked || !waSwitch.isChecked
        smsSwitch.isEnabled = unlocked || !smsSwitch.isChecked
        waSwitch.alpha = if (waSwitch.isEnabled) 1f else 0.6f
        smsSwitch.alpha = if (smsSwitch.isEnabled) 1f else 0.6f
        val waOk = KalkanService.instance?.whatsApp?.installed == true
        val ways = buildList {
            if (Store.familyWa(this@MainActivity)) add(if (waOk) "WhatsApp" else "WhatsApp (yüklü değil)")
            if (Store.familySms(this@MainActivity)) add(if (FamilyAlert.hasPermission(this@MainActivity)) "SMS" else "SMS (izin yok)")
        }
        famInfo.text = when {
            fams == 0 -> "Henüz numara yok."
            ways.isEmpty() -> "⚠️ Gönderme yolu kapalı."
            else -> "✓ $fams numaraya ${ways.joinToString(" + ")} ile bildirim gidecek."
        }

        val hasP = Store.hasPartner(this)
        val pLock = Store.partnerLockMsLeft(this)
        if (unlocked) {
            partnerInfo.text = (if (hasP) "Şifre koyulu. " else "") +
                "Acil şifre SADECE uygulama içi ayarları (kelime, site, anahtar) 30 dk açar. Erişilebilirlik, silme, polis ve aile bildirimi kapatılamaz."
            partnerBtn.text = "Şifreyi kaydet (arkadaşın yazsın)"
            partnerBtn.isEnabled = true
            listOf(partnerLabel, partnerInfo, partnerIn, partnerBtn).forEach { it.visibility = View.VISIBLE }
        } else if (!hasP) {
            partnerInfo.text = "Acil şifre SADECE uygulama içi ayarları (kelime, site, anahtar) 30 dk açar. Erişilebilirlik, silme, polis ve aile bildirimi kapatılamaz. (İlk kez koymak serbest, değiştirmek için 30 dk bekleme.)"
            partnerBtn.text = "Şifreyi kaydet (arkadaşın yazsın)"
            partnerBtn.isEnabled = true
            listOf(partnerLabel, partnerInfo, partnerIn, partnerBtn).forEach { it.visibility = View.VISIBLE }
        } else {
            partnerInfo.text = if (pLock > 0) "3 yanlış deneme. ${fmtLong(pLock)} sonra tekrar dene."
                else if (Store.settingsOpenMsLeft(this) > 0) "Ayarlar açık: ${fmtLong(Store.settingsOpenMsLeft(this))}"
                else if (Store.settingsPendingMsLeft(this) > 0) "Ayarlar ${fmtLong(Store.settingsPendingMsLeft(this))} sonra açılacak. Dürtüyse vazgeç."
                else "Şifreyi girersen 30 dk bekledikten sonra uygulama içi ayarlar 30 dk açılır. Kalkan kapanmaz."
            partnerBtn.text = if (Store.settingsPendingMsLeft(this) > 0) "Vazgeçtim, açılmasın" else "Acil şifreyle ayarları aç"
            partnerBtn.isEnabled = pLock == 0L
            listOf(partnerLabel, partnerInfo, partnerIn, partnerBtn).forEach { it.visibility = View.VISIBLE }
        }

        if (!setup) {
            daysNum.text = "—"
            daysSub.text = "kurulum bekleniyor"
            bestTv.text = ""
            resetBtn.visibility = View.GONE
            lockIcon.text = "🛠️"
            lockTitle.text = "Kurulum"
            lockText.text = "İki izni aç, ayarları yap ve kilitle. Kilitledikten sonra kalkanı tamamen açmak için 1 gün (USB ile bilgisayara bağlıyken 1 saat) beklemen gerekecek. Sıkılaştırmak (anahtar, kelime, aile numarası eklemek) her zaman serbest."
            finishBtn.visibility = View.VISIBLE
            finishBtn.isEnabled = a11y && adm
            finishBtn.alpha = if (a11y && adm) 1f else 0.45f
            unlockBtn.visibility = View.GONE
            relockBtn.visibility = View.GONE
            return
        }

        val d = Store.currentDays(this)
        daysNum.text = d.toString()
        val best = Store.bestDays(this)
        bestTv.text = if (best > 0) "En uzun serin: $best gün" else ""
        daysSub.text = "gün temiz"
        resetBtn.visibility = View.VISIBLE
        finishBtn.visibility = View.GONE

        val pending = Store.pendingMsLeft(this)
        val open = Store.openMsLeft(this)
        when {
            pending > 0 -> {
                lockIcon.text = "⏳"; lockTitle.text = fmtLong(pending)
                lockText.text = (if (Store.usbConnected(this)) "USB bağlı: 1 saat kuralı geçerli. " else "Süre 1 gün (bilgisayara USB ile bağlarsan 1 saat). ") +
                    "Bitince 30 dakika boyunca kalkanı gevşetebilirsin. Dürtü geçtiyse vazgeç, hiçbir şey kaybetmezsin."
            }
            open > 0 -> {
                lockIcon.text = "🔓"; lockTitle.text = "Açık: ${fmtLong(open)}"
                lockText.text = "Süre bitince kendiliğinden kilitlenir."
            }
            else -> {
                lockIcon.text = "🔒"; lockTitle.text = "Kilitli"
                lockText.text = if (Store.settingsOpenMsLeft(this) > 0)
                    "Acil şifreyle ayarlar açık (${fmtLong(Store.settingsOpenMsLeft(this))}). Kalkan çalışmaya devam ediyor."
                    else "Kalkanı tamamen açmak 1 gün bekleme ister (USB ile bilgisayara bağlıyken 1 saat) ve ailene haber gider. Ekleme yapmak serbest."
            }
        }
        val busy = pending > 0 || open > 0
        unlockBtn.visibility = if (busy) View.GONE else View.VISIBLE
        relockBtn.visibility = if (busy) View.VISIBLE else View.GONE

        if (Remote.paused(this)) {
            lockIcon.text = "⏸️"; lockTitle.text = "Duraklatıldı"
            lockText.text = "Kalkan uzaktan duraklatıldı, şu an hiçbir şeyi engellemiyor. Yeniden açılınca kendiliğinden devreye girer."
            unlockBtn.visibility = View.GONE; relockBtn.visibility = View.GONE
        }
    }
}
