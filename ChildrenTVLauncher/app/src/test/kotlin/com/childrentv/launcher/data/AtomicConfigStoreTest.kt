package com.childrentv.launcher.data

import com.childrentv.launcher.domain.model.DailyTempGrant
import com.childrentv.launcher.domain.model.DailyTimeWindow
import com.childrentv.launcher.domain.model.DaySchedule
import com.childrentv.launcher.domain.model.HiddenEntryPreset
import com.childrentv.launcher.domain.model.PasswordHashRecord
import com.childrentv.launcher.domain.model.UsageSnapshot
import com.childrentv.launcher.domain.model.WeeklyTimeRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AtomicConfigStoreTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun saveAndLoadPreservesFullStateAndRecoversFromBackupOnCorruption() {
        val dir = tempFolder.newFolder("config_test")
        val store = AtomicConfigStore(dir)

        val expected =
            LauncherPersistedState(
                initialized = true,
                externalRecoveryVerified = true,
                slots = List(12) { idx -> if (idx == 2) "com.example.kids" else null },
                hiddenEntryPreset = HiddenEntryPreset.BACK_FIVE_TAPS,
                parentIdleTimeoutMinutes = 10,
                passwordRecord = PasswordHashRecord("c2FsdA==", "aGFzaA==", 120_000),
                activeLockByParent = true,
                weeklyTimeRules =
                    WeeklyTimeRules(
                        quotaEnabled = true,
                        windowEnabled = true,
                        days =
                            (1..7).associateWith {
                                DaySchedule(dailyQuotaMinutes = 45, windows = listOf(DailyTimeWindow(1080, 1140)))
                            },
                    ),
                tempGrant = DailyTempGrant(dateIso = "2026-12-10", extraQuotaMinutes = 15, windowExempt = true),
                usageSnapshot =
                    UsageSnapshot(
                        dateIso = "2026-12-10",
                        usedSeconds = 720,
                        lastKnownWallClockMs = 100_000L,
                    ),
            )

        store.save(expected)
        assertEquals(expected, store.load())

        // Corrupt primary file and verify automatic fallback recovery from .bak
        File(dir, "launcher_state_v1.json").writeText("{corrupted-json", Charsets.UTF_8)
        val recovered = store.load()
        assertEquals(expected, recovered)
        assertTrue(File(dir, "launcher_state_v1.json").readText().contains("com.example.kids"))
    }
}
