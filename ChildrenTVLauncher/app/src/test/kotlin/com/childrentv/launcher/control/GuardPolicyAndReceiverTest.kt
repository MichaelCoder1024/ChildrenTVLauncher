package com.childrentv.launcher.control

import android.content.Intent
import android.view.KeyEvent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GuardPolicyAndReceiverTest {
    @After
    fun tearDown() {
        RuntimeGuardState.resetForTest()
    }

    @Test
    fun keyInterceptPolicyAlwaysAllowsPowerAndVolumeAndBlocksSystemKeysInChildMode() {
        val alwaysAllowed =
            listOf(
                KeyEvent.KEYCODE_POWER,
                KeyEvent.KEYCODE_SLEEP,
                KeyEvent.KEYCODE_WAKEUP,
                KeyEvent.KEYCODE_VOLUME_UP,
                KeyEvent.KEYCODE_VOLUME_DOWN,
                KeyEvent.KEYCODE_VOLUME_MUTE,
            )
        for (key in alwaysAllowed) {
            assertFalse(KeyInterceptPolicy.shouldConsumeKey(key, isParentMode = false))
            assertFalse(KeyInterceptPolicy.shouldConsumeKey(key, isParentMode = true))
        }

        assertTrue(KeyInterceptPolicy.shouldConsumeKey(KeyEvent.KEYCODE_SETTINGS, isParentMode = false))
        assertTrue(KeyInterceptPolicy.shouldConsumeKey(KeyEvent.KEYCODE_VOICE_ASSIST, isParentMode = false))
        assertTrue(KeyInterceptPolicy.shouldConsumeKey(KeyEvent.KEYCODE_TV_INPUT, isParentMode = false))
        assertTrue(KeyInterceptPolicy.shouldConsumeKey(999, isParentMode = false, extraBlockedKeyCodes = setOf(999)))

        // Parent mode does not block system keys
        assertFalse(KeyInterceptPolicy.shouldConsumeKey(KeyEvent.KEYCODE_SETTINGS, isParentMode = true))
        assertFalse(KeyInterceptPolicy.shouldConsumeKey(999, isParentMode = true, extraBlockedKeyCodes = setOf(999)))
    }

    @Test
    fun runtimeGuardStateEnforcesSingleSessionAndBlocksCrossAppJump() {
        val selfPkg = "com.childrentv.launcher"
        RuntimeGuardState.setAllowedActivePackage("com.kids.appA")

        assertTrue(RuntimeGuardState.isForegroundPackagePermitted(selfPkg, selfPkg))
        assertTrue(RuntimeGuardState.isForegroundPackagePermitted("com.kids.appA", selfPkg))
        assertTrue(RuntimeGuardState.isForegroundPackagePermitted("com.android.systemui", selfPkg))

        // Jumping from whitelisted App A to another App B must be blocked
        assertFalse(RuntimeGuardState.isForegroundPackagePermitted("com.kids.appB", selfPkg))

        // When locked, even previously launched App A is blocked
        RuntimeGuardState.isChildLocked = true
        assertFalse(RuntimeGuardState.isForegroundPackagePermitted("com.kids.appA", selfPkg))
        assertTrue(RuntimeGuardState.isForegroundPackagePermitted(selfPkg, selfPkg))
    }

    @Test
    fun packageChangeReceiverIgnoresUpdatesAndExtractsTrueUninstalls() {
        assertEquals(
            "com.example.kids",
            PackageChangeReceiver.extractUninstalledPackage(
                action = Intent.ACTION_PACKAGE_FULLY_REMOVED,
                schemeSpecificPart = "com.example.kids",
                isReplacing = false,
            ),
        )
        assertNull(
            PackageChangeReceiver.extractUninstalledPackage(
                action = Intent.ACTION_PACKAGE_FULLY_REMOVED,
                schemeSpecificPart = "com.example.kids",
                isReplacing = true,
            ),
        )
        assertNull(
            PackageChangeReceiver.extractUninstalledPackage(
                action = Intent.ACTION_PACKAGE_REMOVED,
                schemeSpecificPart = "com.example.kids",
                isReplacing = false,
            ),
        )
    }
}
