package com.patternguard.capture

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import android.provider.Settings
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

object UsageAccessStatus {
    /** AppOps check only; cheap enough for the UI thread. */
    fun isGrantedFast(context: Context): Boolean {
        val appOps = context.getSystemService(AppOpsManager::class.java)
        val mode = if (Build.VERSION.SDK_INT >= 29) {
            appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /** Authoritative check with a query probe fallback; call off the main thread (the service's IO worker). */
    fun isGranted(context: Context): Boolean {
        if (isGrantedFast(context)) return true
        val usage = context.getSystemService(UsageStatsManager::class.java)
        val now = System.currentTimeMillis()
        return usage?.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 3_600_000L, now)?.isNotEmpty() == true
    }

    fun settingsIntent(): Intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)

    /**
     * Opaque per-package key (HMAC-SHA256 with a random per-install salt, first
     * 16 hex chars). Raw package names are never persisted and the key cannot be
     * reversed with a public package list; it is only stable within an install.
     */
    fun appKey(context: Context, packageName: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(salt(context), "HmacSHA256"))
        return mac.doFinal(packageName.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }.take(16)
    }

    @Volatile private var cachedSalt: ByteArray? = null

    private fun salt(context: Context): ByteArray = cachedSalt ?: synchronized(this) {
        cachedSalt ?: run {
            val prefs = context.applicationContext.getSharedPreferences("usage_key", Context.MODE_PRIVATE)
            val stored = prefs.getString("salt", null)
            val bytes = stored?.let { android.util.Base64.decode(it, android.util.Base64.NO_WRAP) }
                ?: ByteArray(32).also {
                    SecureRandom().nextBytes(it)
                    prefs.edit().putString("salt", android.util.Base64.encodeToString(it, android.util.Base64.NO_WRAP)).apply()
                }
            bytes.also { cachedSalt = it }
        }
    }
}
