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
    private lateinit var urgeInfo: TextView
    private lateinit var toiletSwitch: Switch
    private lateinit var toiletInfo: TextView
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
            unlockBtn = button("Kalkanı tamamen açma isteği (30 dk)", C.GREY) { askUnlock() }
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
            addView(label("Dürtü butonu").apply { setPadding(0, dp(16), 0, dp(4)) })
            urgeInfo = text("", 14f); addView(urgeInfo)
            addView(text("Telegram, X (Twitter) ve gizli sekme her zaman engelli.", 13f, color = C.MUTED).apply {
                setPadding(0, dp(10), 0, 0)
            })
        })

        // --- Tuvalet kontrolü ---
        col.addView(card().apply {
            addView(label("Tuvalet kontrolü"))
            addView(text("Tuvalete yakın SABİT duran bir telefonun hotspot'unu aç (bağlanmana gerek yok). Tuvalette \"Burası tuvalet\"e bas ve o ağı seç. Telefonu kullanırken 1 dakika o bölgede kalırsan alarm çalar: oturduğun yeri çekersin. Tuvaletse mutfağa gönderir; 60 sn içinde çekmezsen telefon 10 dakika kilitlenir.", 13f, color = C.MUTED))
            toiletSwitch = Switch(this@MainActivity).apply {
                text = "Tuvalet kontrolü"
                textSize = 15f; setTextColor(C.TEXT); setPadding(0, dp(10), 0, dp(4))
                isChecked = Store.toiletEnabled(this@MainActivity)
                setOnCheckedChangeListener { _, on -> Store.setToiletEnabled(this@MainActivity, on) }
            }
            addView(toiletSwitch)
            toiletInfo = text("", 14f, color = C.GOLD_SOFT); addView(toiletInfo)
            addView(button("🚽  Burası tuvalet (hotspot'u seç)", C.GREY) { calibrateToilet() })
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
                    Toast.makeText(this@MainActivity, "Kilitliyken sadece ekleme yapabilirsin (anahtar, kelime). Silmek/değiştirmek için acil şifre ya da 30 dk bekleme gerekiyor.", Toast.LENGTH_LONG).show()
                }
            }
            addView(saveBtn)
        })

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

    private fun calibrateToilet() {
        if (Store.toiletBssid(this) != null && !Store.isSettingsUnlocked(this)) {
            Toast.makeText(this, "Tuvalet zaten ayarlı. Değiştirmek için acil şifre ya da 30 dk bekleme gerekiyor.", Toast.LENGTH_LONG).show()
            return
        }
        if (!ToiletWatcher.hasLocationPermission(this)) {
            requestPermissions(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION,
                android.Manifest.permission.ACCESS_COARSE_LOCATION), 8)
            Toast.makeText(this, "Wi-Fi ağlarını görmek için konum izni gerekiyor. İzin verip tekrar bas.", Toast.LENGTH_LONG).show()
            return
        }
        Toast.makeText(this, "Ağlar taranıyor...", Toast.LENGTH_SHORT).show()
        ToiletWatcher.requestScan(this)
        h.postDelayed({
            val nets = ToiletWatcher.visibleNetworks(this).distinctBy { it.first }.take(15)
            if (nets.isEmpty()) {
                Toast.makeText(this, "Hiç ağ görünmüyor. Wi-Fi'ı (bağlanmadan) ve konumu aç, hotspot'un açık olduğundan emin ol.", Toast.LENGTH_LONG).show()
                return@postDelayed
            }
            AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Tuvaletteki hotspot hangisi?")
                .setItems(nets.map { "${it.second}   (${it.third} dBm)" }.toTypedArray()) { _, i ->
                    val n = nets[i]
                    Store.setToilet(this, n.first, n.second, n.third)
                    askBackgroundLocation()
                    Toast.makeText(this, "Tuvalet kaydedildi: ${n.second}", Toast.LENGTH_LONG).show()
                    refresh()
                }
                .setNegativeButton("Vazgeç", null)
                .show()
        }, 3000)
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
            Toast.makeText(this, "Kilitliyken sadece numara ekleyebilirsin. Silmek/değiştirmek için 30 dk bekleme gerekiyor (acil şifre bunu açmaz).", Toast.LENGTH_LONG).show()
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
            .setMessage("30 dakika sonra kalkan 30 dakikalığına tamamen açılacak." +
                (if (Store.familyNumbers(this).isNotEmpty()) "\n\nAilene bu istek hakkında SMS gidecek." else "") +
                "\n\nBu kararı dürtü anında veriyorsan vazgeç. “Kim Allah'tan sakınırsa Allah ona bir çıkış yolu açar.” (Talak, 2)")
            .setPositiveButton("Başlat") { _, _ ->
                Store.requestUnlock(this)
                FamilyAlert.important(this, "kalkanı kapatmak için 30 dakikalık bekleme başlattı")
                refresh()
            }
            .setNegativeButton("Vazgeçtim", null)
            .show()
    }

    private fun partnerAction() {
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
                FamilyAlert.important(this, "acil şifreyle kalkanın ayarlarını açtı (kalkan açık kalmaya devam ediyor)")
                Toast.makeText(this, "Ayarlar 30 dakikalığına açıldı. Kalkan çalışmaya devam ediyor.", Toast.LENGTH_LONG).show()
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

        // Tuvalet kontrolü durumu (kapatmak tam kilit açma ister, açmak serbest)
        toiletSwitch.isEnabled = unlocked || !toiletSwitch.isChecked
        toiletSwitch.alpha = if (toiletSwitch.isEnabled) 1f else 0.6f
        toiletInfo.text = when {
            Store.toiletBssid(this) == null -> "Henüz tuvalet ayarlanmadı."
            !ToiletWatcher.hasLocationPermission(this) -> "⚠️ Konum izni yok. Butona basıp izin ver."
            else -> {
                val rssi = ToiletWatcher.currentRssi(this)
                val th = Store.toiletRssi(this) - ToiletWatcher.MARGIN_DBM
                "Hotspot: ${Store.toiletSsid(this)}\nŞu an: ${rssi?.let { "$it dBm" } ?: "görünmüyor"} · eşik: $th dBm → " +
                    (if (rssi != null && rssi >= th) "YAKIN (tuvalet)" else "uzak")
            }
        }

        val wins = Store.urgeWins(this)
        urgeInfo.text = "Dürtün geldiğinde sesi tamamen kıs (%0), sonra ses kısma tuşuna hızlıca 3 kez daha bas: alarm çalar, mutfakta su bardağının fotoğrafını çekene kadar susmaz. Ses açıkken kısmak alarm çaldırmaz." +
            (if (wins > 0) "\nDürtüyü $wins kez yendin. Maşallah!" else "")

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
                else "Şifreyi girersen uygulama içi ayarlar 30 dk açılır. Kalkan kapanmaz."
            partnerBtn.text = "Acil şifreyle ayarları aç"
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
            lockText.text = "İki izni aç, ayarları yap ve kilitle. Kilitledikten sonra kalkanı tamamen açmak için 30 dk beklemen gerekecek. Sıkılaştırmak (anahtar, kelime, aile numarası eklemek) her zaman serbest."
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
                lockText.text = "Bitince 30 dakika boyunca kalkanı gevşetebilirsin. Dürtü geçtiyse vazgeç, hiçbir şey kaybetmezsin."
            }
            open > 0 -> {
                lockIcon.text = "🔓"; lockTitle.text = "Açık: ${fmtLong(open)}"
                lockText.text = "Süre bitince kendiliğinden kilitlenir."
            }
            else -> {
                lockIcon.text = "🔒"; lockTitle.text = "Kilitli"
                lockText.text = if (Store.settingsOpenMsLeft(this) > 0)
                    "Acil şifreyle ayarlar açık (${fmtLong(Store.settingsOpenMsLeft(this))}). Kalkan çalışmaya devam ediyor."
                    else "Kalkanı tamamen açmak 30 dk bekleme ister ve ailene haber gider. Ekleme yapmak serbest."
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
