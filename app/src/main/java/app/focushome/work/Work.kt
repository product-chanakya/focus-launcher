package app.focushome.work

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.focushome.FocusApp
import app.focushome.MainActivity
import app.focushome.data.Apps
import app.focushome.data.DailyUsageRow
import app.focushome.data.DaySummaryRow
import app.focushome.data.HeldRow
import app.focushome.data.Usage
import kotlinx.coroutines.flow.first
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

/** Copies today's and yesterday's usage into the database. Safe to run any number of times. */
class UsageSaveWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val app = ctx as FocusApp
        if (!Usage.hasAccess(ctx)) return Result.success()
        val settings = app.prefs.settings.first()
        val excluded = Apps.homePackages(ctx)
        val dao = app.db.dao()
        val today = LocalDate.now()
        for (day in listOf(today.minusDays(1), today)) {
            val key = day.toString()
            val usage = Usage.forDay(ctx, day, excluded)
            dao.upsertUsage(usage.apps.map { DailyUsageRow(key, it.pkg, it.minutes, it.opens) })
            val focus = if (settings.focusDate == key) settings.focusLine else dao.summary(key)?.focusLine ?: ""
            dao.upsertSummary(DaySummaryRow(key, usage.totalMinutes, usage.unlocks, settings.budgetMinutes, focus))
        }
        dao.pruneHeld(System.currentTimeMillis() - 7L * 24 * 3_600_000L)
        return Result.success()
    }
}

/** Posts one notification that sums up what is being held, then books the next digest. */
class DigestWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as FocusApp
        val settings = app.prefs.settings.first()
        if (settings.screening) Notifier.postDigest(applicationContext, app.db.dao().pendingNow())
        // APPEND_OR_REPLACE: REPLACE here would cancel this very worker.
        Digest.scheduleNext(applicationContext, settings.digestTimes, ExistingWorkPolicy.APPEND_OR_REPLACE)
        return Result.success()
    }
}

object Digest {
    /** The next digest time strictly after [now]. Times are minutes after midnight. */
    fun nextTime(now: LocalDateTime, times: List<Int>): LocalDateTime {
        val sorted = times.filter { it in 0 until 24 * 60 }.sorted().ifEmpty { listOf(13 * 60, 19 * 60) }
        val nowMinute = now.hour * 60 + now.minute
        val next = sorted.firstOrNull { it > nowMinute }
        return if (next != null) {
            now.toLocalDate().atStartOfDay().plusMinutes(next.toLong())
        } else {
            now.toLocalDate().plusDays(1).atStartOfDay().plusMinutes(sorted.first().toLong())
        }
    }

    /** WorkManager timing is approximate; OxygenOS battery rules can delay it further. */
    fun scheduleNext(ctx: Context, times: List<Int>, policy: ExistingWorkPolicy) {
        val now = LocalDateTime.now()
        val delay = Duration.between(now, nextTime(now, times)).toMillis().coerceAtLeast(60_000L)
        val request = OneTimeWorkRequestBuilder<DigestWorker>()
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(ctx).enqueueUniqueWork("digest", policy, request)
    }
}

object Notifier {
    private const val CHANNEL_DIGEST = "digest"
    private const val DIGEST_ID = 1001

    fun createChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_DIGEST, "Notification digest", NotificationManager.IMPORTANCE_DEFAULT),
        )
    }

    fun postDigest(ctx: Context, held: List<HeldRow>) {
        if (held.isEmpty()) return
        if (Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        val byApp = held.groupBy { it.pkg }.entries.sortedByDescending { it.value.size }
        val summary = byApp.take(4).joinToString(", ") { "${Apps.label(ctx, it.key)} ${it.value.size}" }
        val open = PendingIntent.getActivity(
            ctx,
            1,
            Intent(ctx, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_ROUTE, "digest")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = Notification.Builder(ctx, CHANNEL_DIGEST)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("${held.size} notifications waiting")
            .setContentText(summary)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(DIGEST_ID, notification)
    }
}
