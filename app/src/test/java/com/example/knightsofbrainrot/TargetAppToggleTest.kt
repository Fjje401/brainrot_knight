package com.example.knightsofbrainrot

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TargetAppToggleTest {

    private class FakeContext : ContextWrapper(null) {
        private val prefsStore = mutableMapOf<String, Any?>()

        private val fakePrefs = object : SharedPreferences {
            override fun getBoolean(key: String, defValue: Boolean): Boolean {
                return (prefsStore[key] as? Boolean) ?: defValue
            }

            override fun getString(key: String, defValue: String?): String? = defValue
            override fun getStringSet(key: String, defValues: MutableSet<String>?): MutableSet<String>? = defValues
            override fun getInt(key: String, defValue: Int): Int = defValue
            override fun getLong(key: String, defValue: Long): Long = defValue
            override fun getFloat(key: String, defValue: Float): Float = defValue
            override fun getAll(): MutableMap<String, *> = prefsStore
            override fun contains(key: String): Boolean = prefsStore.containsKey(key)
            override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
            override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}

            override fun edit(): SharedPreferences.Editor {
                return object : SharedPreferences.Editor {
                    private val pendingMap = mutableMapOf<String, Any?>()

                    override fun putString(key: String, value: String?): SharedPreferences.Editor = apply { pendingMap[key] = value }
                    override fun putStringSet(key: String, values: MutableSet<String>?): SharedPreferences.Editor = apply { pendingMap[key] = values }
                    override fun putInt(key: String, value: Int): SharedPreferences.Editor = apply { pendingMap[key] = value }
                    override fun putLong(key: String, value: Long): SharedPreferences.Editor = apply { pendingMap[key] = value }
                    override fun putFloat(key: String, value: Float): SharedPreferences.Editor = apply { pendingMap[key] = value }
                    override fun putBoolean(key: String, value: Boolean): SharedPreferences.Editor = apply { pendingMap[key] = value }
                    override fun remove(key: String): SharedPreferences.Editor = apply { pendingMap[key] = null }
                    override fun clear(): SharedPreferences.Editor = apply { pendingMap.clear() }
                    override fun commit(): Boolean {
                        prefsStore.putAll(pendingMap)
                        return true
                    }
                    override fun apply() {
                        prefsStore.putAll(pendingMap)
                    }
                }
            }
        }

        override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences {
            return fakePrefs
        }

        override fun getPackageName(): String {
            return "com.example.knightsofbrainrot"
        }
    }

    @Test
    fun testEnableDisableEnableFlow() {
        val context = FakeContext()
        val pkg = "com.instagram.android"

        // 1. Initial state: default disabled
        assertFalse(TargetApps.isAppEnabled(context, pkg))
        assertFalse(TargetApps.getEnabledAppPackages(context).contains(pkg))

        // 2. Enable app
        TargetApps.setAppEnabled(context, pkg, true)
        assertTrue(TargetApps.isAppEnabled(context, pkg))
        assertTrue(TargetApps.getEnabledAppPackages(context).contains(pkg))

        // Simulate session start
        AppDetectorService.startSession(pkg, 10)
        assertEquals(pkg, AppDetectorService.activeSessionPackage)

        // 3. Disable app: must immediately cancel session and timers
        TargetApps.setAppEnabled(context, pkg, false)
        assertFalse(TargetApps.isAppEnabled(context, pkg))
        assertFalse(TargetApps.getEnabledAppPackages(context).contains(pkg))
        assertNull(AppDetectorService.activeSessionPackage)
        assertEquals(0L, AppDetectorService.sessionEndTimeMillis)

        // 4. Re-enable app: starts fresh (activeSessionPackage is still null)
        TargetApps.setAppEnabled(context, pkg, true)
        assertTrue(TargetApps.isAppEnabled(context, pkg))
        assertTrue(TargetApps.getEnabledAppPackages(context).contains(pkg))
        assertNull(AppDetectorService.activeSessionPackage)
    }
}
