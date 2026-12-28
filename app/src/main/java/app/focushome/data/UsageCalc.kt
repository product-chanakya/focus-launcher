package app.focushome.data

import java.time.LocalDate

/** The part of the usage rebuild that needs no Android, so it can be unit tested. */
object UsageCalc {
    private const val HOUR_MS = 3_600_000L

    /** A second resume of the same app within this gap counts as the same open. */
    const val SAME_OPEN_GAP_MS = 30_000L

    enum class Kind { RESUMED, PAUSED, SCREEN_OFF, UNLOCK, OTHER }

    data class Ev(val kind: Kind, val pkg: String, val ts: Long)

    fun compute(
        date: LocalDate,
        start: Long,
        end: Long,
        events: Sequence<Ev>,
        excluded: Set<String>,
    ): DayUsage {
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
            val to = minOf(at, end)
            if (pkg !in excluded && to > since) {
                ms[pkg] = (ms[pkg] ?: 0L) + (to - since)
                addToHours(byHour, since, to, start)
            }
            lastPkg = pkg
            lastClose = to
            current = null
        }

        for (e in events) {
            if (e.ts < start || e.ts > end) continue
            when (e.kind) {
                Kind.RESUMED -> if (current != e.pkg) {
                    close(e.ts)
                    // Moving between screens of one app is not a new open.
                    val newOpen = e.pkg != lastPkg || e.ts - lastClose > SAME_OPEN_GAP_MS
                    if (newOpen && e.pkg !in excluded) opens[e.pkg] = (opens[e.pkg] ?: 0) + 1
                    current = e.pkg
                    since = e.ts
                }
                Kind.PAUSED -> if (e.pkg == current) close(e.ts)
                Kind.SCREEN_OFF -> close(e.ts)
                Kind.UNLOCK -> unlocks++
                Kind.OTHER -> Unit
            }
        }
        close(end)

        val apps = (ms.keys + opens.keys).map { pkg ->
            AppUsage(pkg, ((ms[pkg] ?: 0L) / 60_000L).toInt(), opens[pkg] ?: 0)
        }.filter { it.minutes > 0 || it.opens > 0 }
            .sortedWith(compareByDescending<AppUsage> { it.minutes }.thenByDescending { it.opens }.thenBy { it.pkg })

        return DayUsage(
            date = date,
            totalMinutes = (ms.values.sum() / 60_000L).toInt(),
            unlocks = unlocks,
            apps = apps,
            minutesByHour = byHour.map { (it / 60_000L).toInt() },
        )
    }

    private fun addToHours(byHour: LongArray, from: Long, to: Long, dayStart: Long) {
        var a = maxOf(from, dayStart)
        while (a < to) {
            val hour = ((a - dayStart) / HOUR_MS).toInt()
            if (hour !in 0..23) return
            val b = minOf(to, dayStart + (hour + 1) * HOUR_MS)
            byHour[hour] += b - a
            a = b
        }
    }
}
