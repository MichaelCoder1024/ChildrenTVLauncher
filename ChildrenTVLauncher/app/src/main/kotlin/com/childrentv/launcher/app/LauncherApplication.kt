package com.childrentv.launcher.app

import android.app.Application
import com.childrentv.launcher.data.CrashGuard

/**
 * Application entry point.
 *
 * Installs [CrashGuard.onProcessLaunch] at the very top of [onCreate] before any UI, JSON,
 * or dependency container initialization (REQ-060, DEC-013 P6-4).
 */
class LauncherApplication : Application() {
    lateinit var container: AppContainer
        private set

    var recoveredOnLaunch: Boolean = false
        private set

    override fun onCreate() {
        super.onCreate()
        recoveredOnLaunch = CrashGuard.onProcessLaunch(this)
        container = AppContainer(applicationContext)
    }
}
