package com.childrentv.launcher.app

import android.content.Context
import android.os.SystemClock
import com.childrentv.launcher.data.AtomicConfigStore
import com.childrentv.launcher.data.PackageCatalogRepository
import com.childrentv.launcher.domain.auth.HiddenSequenceMatcher
import com.childrentv.launcher.domain.auth.PasswordAuthEngine
import com.childrentv.launcher.domain.layout.SlotLayoutEngine
import com.childrentv.launcher.domain.state.ClockProvider
import com.childrentv.launcher.domain.state.IdentityStateMachine
import com.childrentv.launcher.domain.state.UsagePolicyEngine
import com.childrentv.launcher.domain.timing.ReminderScheduler
import com.childrentv.launcher.domain.timing.TimeRuleMerger
import com.childrentv.launcher.domain.timing.UsageClockEngine
import com.childrentv.launcher.launcher.HomeSwitchManager

/**
 * Manual dependency container (DEC-013: zero reflection / annotation-processor DI).
 */
class AppContainer(
    val appContext: Context,
) {
    val clockProvider: ClockProvider =
        object : ClockProvider {
            override fun elapsedRealtimeMs(): Long = SystemClock.elapsedRealtime()

            override fun wallClockMs(): Long = System.currentTimeMillis()
        }

    val homeSwitchManager: HomeSwitchManager = HomeSwitchManager(appContext)
    val configStore: AtomicConfigStore = AtomicConfigStore(appContext.filesDir)
    val packageCatalog: PackageCatalogRepository = PackageCatalogRepository(appContext)

    val slotLayoutEngine: SlotLayoutEngine = SlotLayoutEngine()
    val passwordAuthEngine: PasswordAuthEngine = PasswordAuthEngine()
    val hiddenSequenceMatcher: HiddenSequenceMatcher = HiddenSequenceMatcher()
    val identityStateMachine: IdentityStateMachine = IdentityStateMachine()
    val usagePolicyEngine: UsagePolicyEngine = UsagePolicyEngine()
    val timeRuleMerger: TimeRuleMerger = TimeRuleMerger()
    val reminderScheduler: ReminderScheduler = ReminderScheduler()
    val usageClockEngine: UsageClockEngine = UsageClockEngine()
}
