package app.focushome.data

import android.Manifest
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Process
import android.provider.Settings
import java.time.LocalDate
import java.time.ZoneId

data class AppUsage(val pkg: String, val minutes: Int, val opens: Int)

data class DayUsage(
    val date: LocalDate,
    val totalMinutes: Int,
    val unlocks: Int,
    val apps: List<AppUsage>,
    val minutesByHour: List<Int>,
) {
    fun minutesFor(pkg: String): Int = apps.firstOrNull { it.pkg == pkg }?.minutes ?: 0

    companion object {
        fun empty(date: LocalDate) = DayUsage(date, 0, 0, emptyList(), List(24) { 0 })
    }
}

object Usage {
    fun hasAccess(ctx: Context): Boolean {
        val ops = ctx.getSystemService(AppOpsManager::class.java)
        val mode = ops.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName,
        )
        return if (mode == AppOpsManager.MODE_DEFAULT) {
            ctx.checkCallingOrSelfPermission(Manifest.permission.PACKAGE_USAGE_STATS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            mode == AppOpsManager.MODE_ALLOWED
        }
    }

    fun accessIntent(): Intent =
        Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /**
     * Rebuilds one day from Android's event log: time each app was on screen, how often it
     * was opened, unlocks, and minutes per hour. Apps in [excluded] (launchers) are skipped.
     */
    fun forDay(ctx: Context, date: LocalDate, excluded: Set<String>): DayUsage {
        if (!hasAccess(ctx)) return DayUsage.empty(date)
        val zone = ZoneId.systemDefault()
        val start = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val dayEnd = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val end = minOf(dayEnd, System.currentTimeMillis())
        if (end <= start) return DayUsage.empty(date)

        val usm = ctx.getSystemService(UsageStatsManager::class.java)
        val events = usm.queryEvents(start, end)
        val raw = UsageEvents.Event()
        val stream = generateSequence {
            if (!events.hasNextEvent()) return@generateSequence null
            events.getNextEvent(raw)
            val kind = when (raw.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> UsageCalc.Kind.RESUMED
                UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED -> UsageCalc.Kind.PAUSED
                UsageEvents.Event.SCREEN_NON_INTERACTIVE -> UsageCalc.Kind.SCREEN_OFF
                UsageEvents.Event.KEYGUARD_HIDDEN -> UsageCalc.Kind.UNLOCK
                else -> UsageCalc.Kind.OTHER
            }
            UsageCalc.Ev(kind, raw.packageName.orEmpty(), raw.timeStamp)
        }
        return UsageCalc.compute(date, start, end, stream, excluded)
    }
}
