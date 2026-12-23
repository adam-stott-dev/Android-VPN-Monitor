package io.github.adamstottdev.vpnmonitor.settings

import android.content.Context
import android.content.Intent

/** An app the user can open, or a home screen. */
internal class InstalledApp(val packageName: String, val label: String)

/** Every app with a launcher icon on a TV or phone, by name. Slow: call it off the main thread. */
internal fun installedApps(context: Context): List<InstalledApp> {
    val pm = context.packageManager
    return listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER, Intent.CATEGORY_HOME)
        .flatMap { pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(it), 0) }
        .map { it.activityInfo.applicationInfo }
        .distinctBy { it.packageName }
        .filter { it.packageName != context.packageName }
        .map { InstalledApp(it.packageName, it.loadLabel(pm).toString()) }
        .sortedBy { it.label.lowercase() }
}
