package com.nixpix.visage.apps

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

/** Queries launchable apps and opens them by explicit launcher activity. */
class AppLauncher(private val context: Context) {

    private val pm: PackageManager get() = context.packageManager
    private var cache: List<AppEntry>? = null
    private var cacheAt = 0L

    fun installedApps(): List<AppEntry> {
        val now = System.currentTimeMillis()
        val cached = cache
        if (cached != null && now - cacheAt in 0..60_000L) return cached
        val result = try {
            val intent = Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, 0)
            }
            val seen = HashSet<String>()
            resolved.mapNotNull { ri ->
                val act = ri.activityInfo ?: return@mapNotNull null
                val label = try { ri.loadLabel(pm)?.toString()?.trim().orEmpty() } catch (_: Throwable) { "" }
                AppEntry(
                    label = label.ifBlank { act.packageName },
                    packageName = act.packageName,
                    activityName = act.name
                )
            }.filter { it.packageName != context.packageName && seen.add(it.packageName) }
                .sortedBy { it.label.lowercase() }
        } catch (_: Throwable) {
            emptyList()
        }
        cache = result
        cacheAt = now
        return result
    }

    fun open(entry: AppEntry): Boolean {
        try {
            val intent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
                setClassName(entry.packageName, entry.activityName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            }
            context.startActivity(intent)
            return true
        } catch (_: Throwable) {
            return openPackage(entry.packageName)
        }
    }

    fun openPackage(packageName: String): Boolean {
        return try {
            val intent = pm.getLaunchIntentForPackage(packageName) ?: return false
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        } catch (_: Throwable) {
            false
        }
    }
}
