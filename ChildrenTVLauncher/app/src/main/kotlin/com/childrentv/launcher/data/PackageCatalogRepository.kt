package com.childrentv.launcher.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build

/**
 * Real installed TV app metadata from PackageManager (REQ-008, REQ-012).
 * Strictly contains only real label + banner/icon with zero fictional category subtitles.
 */
data class InstalledTvApp(
    val packageName: String,
    val label: String,
    val banner: Drawable?,
    val icon: Drawable?,
)

/**
 * Queries installed launchable TV & standard Android apps, deduplicating by packageName
 * and excluding self, high-risk system management entries, and already-slotted apps (DEC-008).
 */
class PackageCatalogRepository(
    private val context: Context,
) {
    private val pm: PackageManager = context.packageManager

    fun loadSelectableApps(alreadyAddedPackages: Set<String>): List<InstalledTvApp> {
        val excluded = buildExcludedSet(alreadyAddedPackages)
        val candidates = linkedMapOf<String, InstalledTvApp>()

        queryLauncherCategory(Intent.CATEGORY_LEANBACK_LAUNCHER, excluded, candidates)
        queryLauncherCategory(Intent.CATEGORY_LAUNCHER, excluded, candidates)

        return candidates.values.sortedBy { it.label.lowercase() }
    }

    fun resolveApp(packageName: String): InstalledTvApp? =
        runCatching {
            val appInfo =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getApplicationInfo(packageName, 0)
                }
            val label = pm.getApplicationLabel(appInfo).toString().ifBlank { packageName }
            val banner = runCatching { pm.getApplicationBanner(appInfo) }.getOrNull()
            val icon = runCatching { pm.getApplicationIcon(appInfo) }.getOrNull()
            InstalledTvApp(
                packageName = packageName,
                label = label,
                banner = banner,
                icon = icon,
            )
        }.getOrNull()

    fun buildLaunchIntent(packageName: String): Intent? =
        pm.getLeanbackLaunchIntentForPackage(packageName)
            ?: pm.getLaunchIntentForPackage(packageName)

    private fun queryLauncherCategory(
        category: String,
        excluded: Set<String>,
        outMap: MutableMap<String, InstalledTvApp>,
    ) {
        val intent =
            Intent(Intent.ACTION_MAIN).apply {
                addCategory(category)
            }
        val resolved =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, 0)
            }
        for (info in resolved) {
            val pkg = info.activityInfo?.packageName
            if (pkg != null && pkg !in excluded && pkg !in outMap) {
                val label = info.loadLabel(pm).toString().ifBlank { pkg }
                val banner =
                    runCatching { info.activityInfo.loadBanner(pm) ?: pm.getApplicationBanner(pkg) }.getOrNull()
                val icon = runCatching { info.loadIcon(pm) }.getOrNull()
                outMap[pkg] = InstalledTvApp(packageName = pkg, label = label, banner = banner, icon = icon)
            }
        }
    }

    private fun buildExcludedSet(alreadyAddedPackages: Set<String>): Set<String> =
        HIGH_RISK_SYSTEM_PACKAGES + context.packageName + alreadyAddedPackages

    companion object {
        private val HIGH_RISK_SYSTEM_PACKAGES =
            setOf(
                "com.android.settings",
                "com.android.tv.settings",
                "com.android.packageinstaller",
                "com.google.android.packageinstaller",
                "com.android.permissioncontroller",
                "com.google.android.permissioncontroller",
                "com.android.vending",
            )
    }
}
