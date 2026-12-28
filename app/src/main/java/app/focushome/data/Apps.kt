package app.focushome.data

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import java.util.concurrent.ConcurrentHashMap

data class AppInfo(val pkg: String, val label: String)

object Apps {
    fun launchable(ctx: Context): List<AppInfo> {
        val pm = ctx.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, 0)
            .map { AppInfo(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
            .filter { it.pkg != ctx.packageName }
            .distinctBy { it.pkg }
            .sortedBy { it.label.lowercase() }
    }

    /** Launchers, ours included. Time spent in them is not counted as phone use. */
    fun homePackages(ctx: Context): Set<String> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        // Settings declares a fallback home screen with a negative priority; it is not a launcher.
        return ctx.packageManager.queryIntentActivities(intent, 0)
            .filter { it.priority >= 0 }
            .map { it.activityInfo.packageName }
            .toSet() + ctx.packageName
    }

    fun label(ctx: Context, pkg: String): String = try {
        val pm = ctx.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (e: PackageManager.NameNotFoundException) {
        pkg
    }

    fun isInstalled(ctx: Context, pkg: String): Boolean =
        ctx.packageManager.getLaunchIntentForPackage(pkg) != null

    fun open(ctx: Context, pkg: String): Boolean {
        val intent = ctx.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(intent)
        return true
    }
}

/** Tap actions of held notifications. Kept in memory only, so they are lost if the app restarts. */
object HeldIntents {
    private val map = ConcurrentHashMap<String, PendingIntent>()
    fun put(key: String, intent: PendingIntent) { map[key] = intent }
    fun get(key: String): PendingIntent? = map[key]
    fun clear() = map.clear()
}

object Assistants {
    private val defaults = listOf(
        "com.google.android.apps.bard", // Gemini
        "com.anthropic.claude",         // Claude
    )

    fun choices(ctx: Context, chosen: List<String>): List<AppInfo> =
        chosen.ifEmpty { defaults }
            .filter { Apps.isInstalled(ctx, it) }
            .map { AppInfo(it, Apps.label(ctx, it)) }

    /** Tries the app's own assistant or voice screen first, then its main screen. */
    fun open(ctx: Context, pkg: String) {
        val pm = ctx.packageManager
        for (action in listOf(Intent.ACTION_ASSIST, Intent.ACTION_VOICE_COMMAND)) {
            val intent = Intent(action).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (intent.resolveActivity(pm) != null) {
                try {
                    ctx.startActivity(intent)
                    return
                } catch (e: Exception) {
                    // Some apps declare the action but refuse outside callers; fall through.
                }
            }
        }
        Apps.open(ctx, pkg)
    }
}
