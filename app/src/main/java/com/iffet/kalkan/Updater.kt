package com.iffet.kalkan

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/**
 * Uygulama içinden tek tuşla güncelleme: yeni APK'yı indirir ve eskisinin üstüne kurar (silmeye gerek yok).
 * Kurulum ekranı açıkken kalkan kilidi bu ekranı engellemez (sadece güncelleme sırasında, 5 dakika).
 */
object Updater {
    private val main = Handler(Looper.getMainLooper())

    fun installedCode(c: Context): Long = try {
        c.packageManager.getPackageInfo(c.packageName, 0).longVersionCode
    } catch (_: Exception) { 0L }

    fun updateAvailable(c: Context) = Remote.latestVersionCode(c) > installedCode(c)

    /** İlk seferde "bilinmeyen uygulamaları yükle" izni gerekir. */
    fun canInstall(c: Context) = c.packageManager.canRequestPackageInstalls()

    fun openInstallPermission(c: Context) {
        Store.allowSelfUpdate(c)
        c.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${c.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun start(c: Context, progress: (String) -> Unit) {
        val app = c.applicationContext
        progress("İndiriliyor...")
        thread {
            val file = File(app.cacheDir, "update.apk")
            val ok = download(Remote.APK_URL, file) { pct -> main.post { progress("İndiriliyor... %$pct") } }
            if (!ok) { main.post { progress("İndirilemedi. İnternetini kontrol et.") }; return@thread }
            main.post { progress("Kuruluyor...") }
            try {
                Store.allowSelfUpdate(app)
                val pi = app.packageManager.packageInstaller
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
                    .apply { setAppPackageName(app.packageName) }
                val id = pi.createSession(params)
                pi.openSession(id).use { s ->
                    s.openWrite("app.apk", 0, file.length()).use { out ->
                        file.inputStream().use { it.copyTo(out) }
                        s.fsync(out)
                    }
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                        (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                    val pending = PendingIntent.getBroadcast(app, id,
                        Intent(app, UpdateReceiver::class.java), flags)
                    s.commit(pending.intentSender)
                }
            } catch (e: Exception) {
                main.post { progress("Kurulamadı: ${e.message}") }
            }
        }
    }

    private fun download(url: String, out: File, onPct: (Int) -> Unit): Boolean { return try {
        var u = URL(url)
        var conn: HttpURLConnection
        var hops = 0
        while (true) { // GitHub başka adrese yönlendirir
            conn = (u.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false; connectTimeout = 15000; readTimeout = 30000
            }
            val code = conn.responseCode
            if (code in 300..399 && hops++ < 5) {
                u = URL(u, conn.getHeaderField("Location")); conn.disconnect(); continue
            }
            if (code != 200) { conn.disconnect(); return false }
            break
        }
        val total = conn.contentLengthLong
        conn.inputStream.use { input ->
            out.outputStream().use { o ->
                val buf = ByteArray(64 * 1024)
                var read = 0L; var last = -1
                while (true) {
                    val n = input.read(buf); if (n < 0) break
                    o.write(buf, 0, n); read += n
                    if (total > 0) { val pct = (read * 100 / total).toInt(); if (pct != last) { last = pct; onPct(pct) } }
                }
            }
        }
        conn.disconnect()
        out.length() > 100_000
    } catch (_: Exception) { false } }
}

/** Kurulum sonucu: onay ekranını açar. */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        when (i.getIntExtra(PackageInstaller.EXTRA_STATUS, -999)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                Store.allowSelfUpdate(c)
                c.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }
}
