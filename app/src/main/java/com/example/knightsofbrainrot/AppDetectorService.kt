package com.example.knightsofbrainrot

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager

class AppDetectorService : AccessibilityService() {

    companion object {
        private const val TAG = "PauseDebug"
        private const val TIMEOUT_MILLIS = 30_000L

        private var instance: AppDetectorService? = null

        var activeSessionPackage: String? = null
            private set
        var sessionEndTimeMillis: Long = 0L
            private set
        var awayStartTimeMillis: Long? = null
            private set

        fun startSession(pkg: String, durationMinutes: Int) {
            activeSessionPackage = pkg
            sessionEndTimeMillis = SystemClock.elapsedRealtime() + durationMinutes * 60 * 1000L
            awayStartTimeMillis = null
            Log.d(TAG, "Started session for $pkg ($durationMinutes min). End time: $sessionEndTimeMillis")
            instance?.scheduleTimeUpCheck()
        }

        fun extendSession(durationMinutes: Int) {
            val now = SystemClock.elapsedRealtime()
            val base = if (sessionEndTimeMillis > now) sessionEndTimeMillis else now
            sessionEndTimeMillis = base + durationMinutes * 60 * 1000L
            awayStartTimeMillis = null
            Log.d(TAG, "Extended session for $activeSessionPackage (+${durationMinutes} min). New end time: $sessionEndTimeMillis")
            instance?.scheduleTimeUpCheck()
        }

        fun endSession() {
            Log.d(TAG, "Ending session for $activeSessionPackage")
            activeSessionPackage = null
            sessionEndTimeMillis = 0L
            awayStartTimeMillis = null
            instance?.cancelTimeUpCheck()
        }
    }

    private var isReceiverRegistered = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private val timeUpRunnable = Runnable {
        checkSessionTimeUp()
    }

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
        instance = this
        registerScreenReceiver()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (instance == this) {
            instance = null
        }
        unregisterScreenReceiver()
        cancelTimeUpCheck()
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

    private fun scheduleTimeUpCheck() {
        cancelTimeUpCheck()
        if (activeSessionPackage == null || sessionEndTimeMillis <= 0L) return
        val remaining = sessionEndTimeMillis - SystemClock.elapsedRealtime()
        val delay = maxOf(0L, remaining)
        mainHandler.postDelayed(timeUpRunnable, delay)
        Log.d(TAG, "Scheduled time up check in ${delay}ms")
    }

    private fun cancelTimeUpCheck() {
        mainHandler.removeCallbacks(timeUpRunnable)
    }

    private fun checkSessionTimeUp() {
        val pkg = activeSessionPackage ?: return
        if (!TargetApps.isAppEnabled(this, pkg)) {
            Log.d(TAG, "Time up check: App $pkg is disabled in settings. Cancelling session and timers.")
            endSession()
            PauseActivity.closeIfPackage(pkg)
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (now >= sessionEndTimeMillis) {
            if (awayStartTimeMillis == null && (!PauseActivity.isShowing || PauseActivity.currentPackage != pkg || !PauseActivity.isTimesUp)) {
                if (TargetApps.isAppEnabled(this, pkg)) {
                    Log.d(TAG, "Time is up while user in target app $pkg. Launching Time's Up screen.")
                    launchPauseActivity(isTimesUp = true, pkg = pkg)
                } else {
                    Log.d(TAG, "Pre-launch check: App $pkg is disabled. Cancelling.")
                    endSession()
                    PauseActivity.closeIfPackage(pkg)
                }
            }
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

        val isTargetApp = TargetApps.ALL.any { it.packageName == pkg }
        if (isTargetApp) {
            if (!TargetApps.isAppEnabled(this, pkg)) {
                Log.d(TAG, "Package: $pkg, Class: $cls, Decision: Target app $pkg is disabled in settings. Cancelling active session if any.")
                if (activeSessionPackage == pkg) {
                    endSession()
                }
                if (PauseActivity.currentPackage == pkg) {
                    PauseActivity.closeIfPackage(pkg)
                }
                return
            }

            val wasAwayExpired = checkAwayTimeout()
            val now = SystemClock.elapsedRealtime()

            if (activeSessionPackage == pkg) {
                awayStartTimeMillis = null

                // Check if session time has expired
                if (now >= sessionEndTimeMillis) {
                    Log.d(TAG, "Package: $pkg, Class: $cls, Decision: Session time expired for $pkg.")
                    if (!PauseActivity.isShowing || PauseActivity.currentPackage != pkg || !PauseActivity.isTimesUp) {
                        if (TargetApps.isAppEnabled(this, pkg)) {
                            launchPauseActivity(isTimesUp = true, pkg = pkg)
                        } else {
                            endSession()
                        }
                    }
                    return
                }

                Log.d(TAG, "Package: $pkg, Class: $cls, Decision: Session active for $pkg. Skipping pause.")
                return
            }

            if (activeSessionPackage != null && activeSessionPackage != pkg) {
                Log.d(TAG, "User switched from active session $activeSessionPackage to $pkg. Ending previous session.")
                endSession()
            }

            if (wasAwayExpired || activeSessionPackage == null) {
                if (PauseActivity.isShowing && PauseActivity.currentPackage == pkg && !PauseActivity.isTimesUp) {
                    Log.d(TAG, "Package: $pkg, Class: $cls, Decision: PauseActivity already showing for $pkg. Skipping duplicate launch.")
                    return
                }

                if (TargetApps.isAppEnabled(this, pkg)) {
                    Log.d(TAG, "Package: $pkg, Class: $cls, Decision: Target app $pkg detected with no active session. Launching fresh PauseActivity.")
                    launchPauseActivity(isTimesUp = false, pkg = pkg)
                }
            }
        } else {
            if (isHomeLauncher(pkg) || isLaunchableApp(pkg)) {
                val activePkg = activeSessionPackage
                if (activePkg != null) {
                    if (!TargetApps.isAppEnabled(this, activePkg)) {
                        Log.d(TAG, "Active session package $activePkg is disabled. Cancelling session.")
                        endSession()
                        PauseActivity.finishIfShowing()
                    } else if (awayStartTimeMillis == null) {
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
            endSession()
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

    private fun launchPauseActivity(isTimesUp: Boolean, pkg: String) {
        if (!TargetApps.isAppEnabled(this, pkg)) {
            Log.d(TAG, "Pre-launch check: App $pkg is disabled in settings. Cancelling launch.")
            endSession()
            PauseActivity.closeIfPackage(pkg)
            return
        }
        val intent = Intent(this, PauseActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(PauseActivity.EXTRA_TIMES_UP, isTimesUp)
            putExtra(PauseActivity.EXTRA_TARGET_PACKAGE, pkg)
        }
        startActivity(intent)
    }
}
