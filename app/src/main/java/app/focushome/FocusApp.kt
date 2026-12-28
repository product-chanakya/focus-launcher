package app.focushome

import android.app.Application
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import app.focushome.data.FocusDb
import app.focushome.data.Prefs
import app.focushome.work.Digest
import app.focushome.work.Notifier
import app.focushome.work.UsageSaveWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

class FocusApp : Application() {
    lateinit var prefs: Prefs
        private set
    lateinit var db: FocusDb
        private set

    /** Lives as long as the process; for short writes that must outlive a screen. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        db = FocusDb.get(this)
        Notifier.createChannels(this)

        // Saves usage into the database every 6 hours, so history outlives Android's own log.
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "usage-save",
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<UsageSaveWorker>(6, TimeUnit.HOURS).build(),
        )
        // KEEP so a digest that is about to run is never cancelled by this process starting.
        appScope.launch {
            Digest.scheduleNext(this@FocusApp, prefs.settings.first().digestTimes, ExistingWorkPolicy.KEEP)
        }
    }
}
