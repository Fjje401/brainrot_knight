package com.example.knightsofbrainrot

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager

class AppDetectorService : AccessibilityService() {

    companion object {
        private const val TAG = "PauseDebug"
        private const val TIMEOUT_MILLIS = 30_000L

        private val TARGET_PACKAGES = setOf(
            "com.instagram.android",
            "com.google.android.youtube",
        )

        private var activeSessionPackage: String? = null
        private var awayStartTimeMillis: Long? = null
    }

    private var isReceiverRegistered = false

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            when (action) {
                Intent.ACTION_SCREEN_OFF -> {
                    val now = SystemClock.elapsedRealtime()
                    if (awayStartTimeMillis == null && activeSessionPackage != null) {
                        awayStartTimeMillis = now
                    }
                    Log.d(TAG, "Package: screen_off, Class: system, Decision: Screen OFF recorded. activeSession=$activeSessionPackage, awayStart=$awayStartTimeMillis")
                }
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
                    val isExpired = checkAwayTimeout()
                    Log.d(TAG, "Package: screen_on, Class: system, Decision: Screen ON/USER_PRESENT. Session expired: $isExpired")
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        registerScreenReceiver()
    }

    override fun onDestroy() {
        super.onDestroy()
        unregisterScreenReceiver()
    }

    private fun registerScreenReceiver() {
        if (!isReceiverRegistered) {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(screenReceiver, filter, RECEIVER_NOT_EXPORTED)
            } else {
                registerReceiver(screenReceiver, filter)
            }
            isReceiverRegistered = true
        }
    }

    private fun unregisterScreenReceiver() {
        if (isReceiverRegistered) {
            try {
                unregisterReceiver(screenReceiver)
            } catch (_: Exception) {
            }
            isReceiverRegistered = false
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            return
        }

        val pkg = event.packageName?.toString() ?: return
        val cls = event.className?.toString() ?: "unknown"

        if (isIgnoredPackage(pkg)) {
            Log.d(TAG, "Package: $pkg, Class: $cls, Decision: Ignored system/keyboard/permission/own package")
            return
        }

        if (TARGET_PACKAGES.contains(pkg)) {
            checkAwayTimeout()
            if (activeSessionPackage == pkg) {
                awayStartTimeMillis = null
                Log.d(TAG, "Package: $pkg, Class: $cls, Decision: Session active for $pkg. Skipping pause.")
                return
            }

            activeSessionPackage = pkg
            awayStartTimeMillis = null

            if (PauseActivity.isShowing) {
                Log.d(TAG, "Package: $pkg, Class: $cls, Decision: PauseActivity already showing. Skipping launch.")
                return
            }

            Log.d(TAG, "Package: $pkg, Class: $cls, Decision: Target app $pkg detected. Launching PauseActivity.")
            launchPauseActivity()
        } else {
            if (isHomeLauncher(pkg) || isLaunchableApp(pkg)) {
                val activePkg = activeSessionPackage
                if (activePkg != null) {
                    if (awayStartTimeMillis == null) {
                        awayStartTimeMillis = SystemClock.elapsedRealtime()
                        Log.d(TAG, "Package: $pkg, Class: $cls, Decision: User away from $activePkg in $pkg. Away timer started.")
                    } else {
                        val isExpired = checkAwayTimeout()
                        if (isExpired) {
                            Log.d(TAG, "Package: $pkg, Class: $cls, Decision: User away from $activePkg for >30s. Session ended.")
                        } else {
                            val duration = SystemClock.elapsedRealtime() - awayStartTimeMillis!!
                            Log.d(TAG, "Package: $pkg, Class: $cls, Decision: User away from $activePkg in $pkg (away for ${duration}ms).")
                        }
                    }
                } else {
                    Log.d(TAG, "Package: $pkg, Class: $cls, Decision: Non-target package $pkg. No active session.")
                }
            } else {
                Log.d(TAG, "Package: $pkg, Class: $cls, Decision: Non-launchable/system package $pkg ignored.")
            }
        }
    }

    override fun onInterrupt() {
    }

    private fun checkAwayTimeout(): Boolean {
        if (activeSessionPackage == null) return false
        val awayStart = awayStartTimeMillis ?: return false
        val awayDuration = SystemClock.elapsedRealtime() - awayStart
        if (awayDuration > TIMEOUT_MILLIS) {
            activeSessionPackage = null
            awayStartTimeMillis = null
            return true
        }
        return false
    }

    private fun isIgnoredPackage(pkg: String): Boolean {
        if (pkg == packageName) return true
        if (pkg == "com.android.systemui" || pkg == "android") return true
        if (pkg == "com.google.android.permissioncontroller" || pkg == "com.android.permissioncontroller") return true

        val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
        val enabledImes = imm?.enabledInputMethodList?.map { it.packageName } ?: emptyList()
        return enabledImes.contains(pkg)
    }

    private fun isHomeLauncher(pkg: String): Boolean {
        val homeIntent = Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_HOME) }
        val resolveInfos = packageManager.queryIntentActivities(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
        return resolveInfos.any { it.activityInfo?.packageName == pkg }
    }

    private fun isLaunchableApp(pkg: String): Boolean {
        return packageManager.getLaunchIntentForPackage(pkg) != null
    }

    private fun launchPauseActivity() {
        val intent = Intent(this, PauseActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        startActivity(intent)
    }
}
