package app.focushome.notify

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import app.focushome.FocusApp
import app.focushome.data.FocusSettings
import app.focushome.data.HeldIntents
import app.focushome.data.HeldRow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Lets VIP people and apps through and holds everything else for the digest.
 * Calls, alarms, reminders, ongoing notifications and one-time codes always come through.
 */
class FocusNotificationListener : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var watchJob: Job? = null

    @Volatile private var settings = FocusSettings()

    override fun onListenerConnected() {
        val app = application as FocusApp
        watchJob?.cancel()
        watchJob = scope.launch { app.prefs.settings.collect { settings = it } }
    }

    override fun onListenerDisconnected() {
        watchJob?.cancel()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val s = settings
        val n = sbn.notification
        val title = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = n.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val note = Screening.Note(
            pkg = sbn.packageName,
            ongoing = sbn.isOngoing,
            clearable = sbn.isClearable,
            category = n.category,
            groupSummary = n.flags and Notification.FLAG_GROUP_SUMMARY != 0,
            title = title,
            text = text,
        )
        if (!Screening.shouldHold(note, packageName, s)) return
        val pkg = sbn.packageName

        cancelNotification(sbn.key)
        n.contentIntent?.let { HeldIntents.put(sbn.key, it) }
        val app = application as FocusApp
        scope.launch {
            app.db.dao().hold(HeldRow(notifKey = sbn.key, pkg = pkg, title = title, text = text, ts = sbn.postTime))
        }
    }
}
