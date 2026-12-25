package com.example.knightsofbrainrot

import android.content.Context
import android.content.pm.PackageManager
import android.util.Log

data class TargetAppInfo(
    val id: String,
    val name: String,
    val packageName: String
)

object TargetApps {
    private const val TAG = "PauseDebug"

    val ALL = listOf(
        TargetAppInfo("instagram", "Instagram", "com.instagram.android"),
        TargetAppInfo("youtube", "YouTube", "com.google.android.youtube"),
        TargetAppInfo("snapchat", "Snapchat", "com.snapchat.android"),
        TargetAppInfo("facebook", "Facebook", "com.facebook.katana"),
        TargetAppInfo("facebook_lite", "Facebook Lite", "com.facebook.lite"),
        TargetAppInfo("tiktok", "TikTok", "com.zhiliaoapp.musically")
    )

    private const val PREFS_NAME = "app_toggles_prefs"
    private const val PREF_PREFIX = "enabled_"

    fun isInstalled(context: Context, packageName: String): Boolean {
        return try {
            context.packageManager.getPackageInfo(packageName, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    fun getInstalledApps(context: Context): List<TargetAppInfo> {
        return ALL.filter { isInstalled(context, it.packageName) }
    }

    fun isAppEnabled(context: Context, packageName: String): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(PREF_PREFIX + packageName, false)
    }

    fun getEnabledAppPackages(context: Context): Set<String> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return ALL.map { it.packageName }.filterTo(HashSet()) { prefs.getBoolean(PREF_PREFIX + it, false) }
    }

    fun setAppEnabled(context: Context, packageName: String, enabled: Boolean) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(PREF_PREFIX + packageName, enabled).apply()

        val enabledSet = getEnabledAppPackages(context)
        Log.d(TAG, "Toggle changed for $packageName: enabled=$enabled. Enabled set: $enabledSet")

        if (!enabled) {
            if (AppDetectorService.activeSessionPackage == packageName) {
                Log.d(TAG, "App $packageName was disabled during active session. Cancelling session and timers.")
                AppDetectorService.endSession()
            }
            PauseActivity.closeIfPackage(packageName)
        }
    }
}
