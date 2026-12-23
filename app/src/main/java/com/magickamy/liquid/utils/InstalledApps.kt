package com.magickamy.liquid.utils

import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import android.widget.Toast
import com.magickamy.liquid.R

/** One launchable app for the TV launcher's tray and library. */
class LauncherApp(
    val packageName: String,
    val label: String,
    val intent: Intent,
    /** 16:9 TV banner when the app ships one; otherwise null (use [icon]). */
    val banner: Drawable?,
    val icon: Drawable?
)

object InstalledApps {
    private const val PREFS = "launcher_apps"

    /** Converted tile art (banner or icon) by package + size, so scrolling never re-decodes it. */
    val artCache = android.util.LruCache<String, androidx.compose.ui.graphics.ImageBitmap>(64)

    /** Leanback (TV) entries win over plain launcher entries; this app itself is hidden. */
    fun load(context: Context): List<LauncherApp> {
        val pm = context.packageManager
        val leanback = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val infos = try {
            pm.queryIntentActivities(leanback, 0) + pm.queryIntentActivities(launcher, 0)
        } catch (_: Exception) {
            emptyList()
        }
        val byPackage = LinkedHashMap<String, LauncherApp>()
        for (info in infos) {
            val pkg = info.activityInfo?.packageName ?: continue
            if (pkg == context.packageName || byPackage.containsKey(pkg)) continue
            val intent = Intent(Intent.ACTION_MAIN)
                .setClassName(pkg, info.activityInfo.name)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            byPackage[pkg] = LauncherApp(
                packageName = pkg,
                label = info.loadLabel(pm)?.toString() ?: pkg,
                intent = intent,
                banner = try { info.activityInfo.loadBanner(pm) } catch (_: Exception) { null },
                icon = try { info.loadIcon(pm) } catch (_: Exception) { null }
            )
        }
        return byPackage.values.sortedBy { it.label.lowercase() }
    }

    fun launchCount(context: Context, packageName: String): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("launches_$packageName", 0)

    private fun savedOrder(context: Context): List<String> =
        (context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("tray_order", "") ?: "")
            .split(",").filter { it.isNotBlank() }

    /** Remember the tray order you arranged (package names, first to last). */
    fun saveOrder(context: Context, packages: List<String>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("tray_order", packages.joinToString(",")).apply()
    }

    /** Your own order first; apps you never placed follow, most-used first. */
    fun ordered(context: Context, apps: List<LauncherApp>): List<LauncherApp> {
        val position = savedOrder(context).withIndex().associate { it.value to it.index }
        return apps.sortedWith(
            compareBy<LauncherApp> { position[it.packageName] ?: Int.MAX_VALUE }
                .thenByDescending { launchCount(context, it.packageName) }
                .thenBy { it.label.lowercase() })
    }

    fun launch(context: Context, app: LauncherApp) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.edit().putInt("launches_${app.packageName}", launchCount(context, app.packageName) + 1).apply()
        try {
            context.startActivity(app.intent)
        } catch (_: Exception) {
            Toast.makeText(context, R.string.app_launch_failed, Toast.LENGTH_SHORT).show()
        }
    }
}
