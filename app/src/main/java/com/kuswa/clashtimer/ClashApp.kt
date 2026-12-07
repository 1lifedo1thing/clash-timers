package com.kuswa.clashtimer

import android.app.Application
import android.content.Context
import com.kuswa.clashtimer.crash.CrashReporter
import com.kuswa.clashtimer.online.OnlineRefresher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Installs the crash catcher as early as possible: `attachBaseContext` runs before any
 * ContentProvider (androidx.startup) and before `onCreate`, so even start-up crashes are caught.
 * The `:crash` process (the crash screen itself) keeps the system handler, so a broken crash
 * screen can never loop.
 */
class ClashApp : Application() {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        // The crash catcher must never be the thing that stops the app from starting.
        try {
            if (!CrashReporter.isCrashProcess(this)) CrashReporter.install(this)
        } catch (_: Throwable) {
        }
    }

    override fun onCreate() {
        super.onCreate()
        if (CrashReporter.isCrashProcess(this)) return
        // Online data (1.2, opt-in): the periodic refresh only while an API key is saved, and a refresh on
        // unlock when the data is old (which does nothing without a key).
        try {
            OnlineRefresher.registerUnlock(this)
            CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
                runCatching { OnlineRefresher.applyKeyState(this@ClashApp) }
            }
        } catch (_: Throwable) {
        }
    }
}
