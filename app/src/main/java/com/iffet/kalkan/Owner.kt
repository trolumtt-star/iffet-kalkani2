package com.iffet.kalkan

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import android.os.UserManager

/**
 * CİHAZ SAHİBİ (isteğe bağlı, bilgisayardan bir kez ayarlanır):
 *   adb shell dpm set-device-owner com.iffet.kalkan/.AdminReceiver
 *
 * Kalkan KİLİTLİYKEN güvenli mod ve uygulamanın silinmesi kapalıdır; kilit açılınca ikisi de geri açılır.
 * Fabrika ayarlarına dönmek BİLEREK engellenmez: her zaman açık kalan acil çıkış odur.
 */
object Owner {
    private fun dpm(c: Context) = c.getSystemService(DevicePolicyManager::class.java)
    private fun admin(c: Context) = ComponentName(c, AdminReceiver::class.java)

    fun isOwner(c: Context) = try { dpm(c).isDeviceOwnerApp(c.packageName) } catch (_: Exception) { false }

    // --- Hesap silmeden: "adb shell pm grant com.iffet.kalkan android.permission.WRITE_SECURE_SETTINGS" ---
    private const val SAFE_BOOT = "safe_boot_disallowed"

    fun hasGrant(c: Context) = c.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS) ==
        android.content.pm.PackageManager.PERMISSION_GRANTED

    /** Güvenli mod şu an telefonda gerçekten kapalı mı? (okunamazsa null) */
    fun safeBootBlocked(c: Context): Boolean? = try {
        android.provider.Settings.Global.getInt(c.contentResolver, SAFE_BOOT, 0) == 1
    } catch (_: Exception) { null }

    private fun syncGrant(c: Context) {
        if (!hasGrant(c)) return
        try {
            val want = !Store.isUnlocked(c)
            if (safeBootBlocked(c) != want)
                android.provider.Settings.Global.putInt(c.contentResolver, SAFE_BOOT, if (want) 1 else 0)
        } catch (_: Exception) {}
    }

    @Volatile private var last = 0L

    /** Kısıtlamaları kilit durumuna göre ayarlar (30 sn'de bir). */
    fun sync(c: Context, force: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        if (!force && last != 0L && now - last < 30_000L) return
        last = now
        syncGrant(c)
        if (!isOwner(c)) return
        try {
            val locked = !Store.isUnlocked(c)
            if (locked) dpm(c).addUserRestriction(admin(c), UserManager.DISALLOW_SAFE_BOOT)
            else dpm(c).clearUserRestriction(admin(c), UserManager.DISALLOW_SAFE_BOOT)
            dpm(c).setUninstallBlocked(admin(c), c.packageName, locked)
        } catch (_: Exception) {}
    }

    /** Cihaz sahipliğini tamamen bırakır. Sadece kilit açıkken. */
    @Suppress("DEPRECATION")
    fun release(c: Context): Boolean {
        if (!isOwner(c) || !Store.isUnlocked(c)) return false
        return try {
            sync(c, force = true)
            dpm(c).clearDeviceOwnerApp(c.packageName)
            !isOwner(c)
        } catch (_: Exception) { false }
    }
}
