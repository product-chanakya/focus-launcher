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
    private const val HOUR_MS = 3_600_000L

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
        val event = UsageEvents.Event()

        val ms = HashMap<String, Long>()
        val opens = HashMap<String, Int>()
        val byHour = LongArray(24)
        var unlocks = 0
        var current: String? = null
        var since = 0L
        var lastPkg: String? = null
        var lastClose = 0L

        fun close(at: Long) {
            val pkg = current ?: return
            if (pkg !in excluded && at > since) {
                ms[pkg] = (ms[pkg] ?: 0L) + (at - since)
                addToHours(byHour, since, at, start)
            }
            lastPkg = pkg
            lastClose = at
            current = null
        }

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val ts = event.timeStamp
            when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> {
                    val pkg = event.packageName
                    if (current != pkg) {
                        close(ts)
                        // Moving between screens of one app is not a new open.
                        val newOpen = pkg != lastPkg || ts - lastClose > 30_000L
                        if (newOpen && pkg !in excluded) opens[pkg] = (opens[pkg] ?: 0) + 1
                        current = pkg
                        since = ts
                    }
                }
                UsageEvents.Event.ACTIVITY_PAUSED,
                UsageEvents.Event.ACTIVITY_STOPPED -> if (event.packageName == current) close(ts)
                UsageEvents.Event.SCREEN_NON_INTERACTIVE -> close(ts)
                UsageEvents.Event.KEYGUARD_HIDDEN -> unlocks++
            }
        }
        close(end)

        val apps = (ms.keys + opens.keys).map { pkg ->
            AppUsage(pkg, ((ms[pkg] ?: 0L) / 60_000L).toInt(), opens[pkg] ?: 0)
        }.filter { it.minutes > 0 || it.opens > 0 }
            .sortedWith(compareByDescending<AppUsage> { it.minutes }.thenByDescending { it.opens })

        return DayUsage(
            date = date,
            totalMinutes = (ms.values.sum() / 60_000L).toInt(),
            unlocks = unlocks,
            apps = apps,
            minutesByHour = byHour.map { (it / 60_000L).toInt() },
        )
    }

    private fun addToHours(byHour: LongArray, from: Long, to: Long, dayStart: Long) {
        var a = from
        while (a < to) {
            val hour = ((a - dayStart) / HOUR_MS).toInt()
            if (hour !in 0..23) return
            val b = minOf(to, dayStart + (hour + 1) * HOUR_MS)
            byHour[hour] += b - a
            a = b
        }
    }
}
