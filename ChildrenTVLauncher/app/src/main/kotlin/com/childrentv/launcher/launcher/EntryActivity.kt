package com.childrentv.launcher.launcher

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/**
 * Always-enabled Leanback app list entry point that forwards to [MainLauncherActivity].
 */
class EntryActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val intent =
            Intent(this, MainLauncherActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
        startActivity(intent)
        finish()
    }
}
