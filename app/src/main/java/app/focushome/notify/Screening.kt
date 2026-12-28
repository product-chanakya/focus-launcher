package app.focushome.notify

import android.annotation.SuppressLint
import android.app.Notification
import app.focushome.data.FocusSettings

/**
 * Decides whether a notification is held for the digest. No Android calls, so it is unit tested.
 * Calls, alarms, reminders, ongoing notifications, group summaries and one-time codes always come through.
 */
@SuppressLint("InlinedApi") // Category names are plain strings; older Android just never sends the newer ones.
object Screening {
    data class Note(
        val pkg: String,
        val ongoing: Boolean,
        val clearable: Boolean,
        val category: String?,
        val groupSummary: Boolean,
        val title: String,
        val text: String,
    )

    val alwaysThroughCategories = setOf(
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

    val alwaysThroughPackages = setOf(
        "android",
        "com.android.systemui",
        "com.android.phone",
        "com.android.server.telecom",
        "com.android.dialer",
        "com.google.android.dialer",
        "com.oplus.dialer",
        "com.android.incallui",
    )

    private val codePattern = Regex(
        """(otp|code|verification|verify|passcode)\D{0,30}\d{4,8}|\d{4,8}\D{0,30}(otp|code|verification)""",
        RegexOption.IGNORE_CASE,
    )

    fun looksLikeCode(text: String): Boolean = codePattern.containsMatchIn(text)

    fun shouldHold(n: Note, ownPkg: String, s: FocusSettings): Boolean {
        if (!s.screening) return false
        if (n.pkg == ownPkg || n.pkg in alwaysThroughPackages || n.pkg in s.vipApps) return false
        if (n.ongoing || !n.clearable) return false
        if (n.category != null && n.category in alwaysThroughCategories) return false
        // Leave group summaries alone; holding one can also remove a VIP message inside it.
        if (n.groupSummary) return false
        if (s.vipPeople.any { it.isNotBlank() && n.title.contains(it.trim(), ignoreCase = true) }) return false
        if (looksLikeCode("${n.title} ${n.text}")) return false
        return true
    }
}
