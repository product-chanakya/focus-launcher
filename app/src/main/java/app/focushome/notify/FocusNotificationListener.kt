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

    private val alwaysThroughCategories = setOf(
        Notification.CATEGORY_CALL,
        Notification.CATEGORY_ALARM,
        Notification.CATEGORY_REMINDER,
        Notification.CATEGORY_EVENT,
        Notification.CATEGORY_NAVIGATION,
        Notification.CATEGORY_TRANSPORT,
        Notification.CATEGORY_STOPWATCH,
        Notification.CATEGORY_PROGRESS,
        Notification.CATEGORY_SYSTEM,
    )
    private val alwaysThroughPackages = setOf(
        "android",
        "com.android.systemui",
        "com.android.phone",
        "com.android.server.telecom",
        "com.android.dialer",
        "com.google.android.dialer",
    )
    private val codePattern = Regex("""(otp|code|verification|verify|passcode)\D{0,20}\d{4,8}|\d{4,8}\D{0,20}(otp|code)""", RegexOption.IGNORE_CASE)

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
        if (!s.screening) return
        val pkg = sbn.packageName
        if (pkg == packageName || pkg in alwaysThroughPackages || pkg in s.vipApps) return
        if (sbn.isOngoing || !sbn.isClearable) return

        val n = sbn.notification
        if (n.category?.let { it in alwaysThroughCategories } == true) return
        // Leave group summaries alone; holding one can also remove a VIP message inside it.
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return

        val title = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = n.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        if (s.vipPeople.any { title.contains(it, ignoreCase = true) }) return
        if (codePattern.containsMatchIn("$title $text")) return

        cancelNotification(sbn.key)
        n.contentIntent?.let { HeldIntents.put(sbn.key, it) }
        val app = application as FocusApp
        scope.launch {
            app.db.dao().hold(HeldRow(notifKey = sbn.key, pkg = pkg, title = title, text = text, ts = sbn.postTime))
        }
    }
}
