package app.focushome.voice

import android.Manifest
import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.focushome.FocusApp
import app.focushome.MainActivity
import app.focushome.data.Apps
import app.focushome.ui.Launch
import kotlinx.coroutines.flow.first
import java.time.LocalDate

/** What happened when a command ran. */
sealed class Outcome {
    data class Done(val message: String) : Outcome()
    data class Failed(val message: String) : Outcome()
    /** The command needs these permissions first; ask, then run it again. */
    data class NeedsPermission(val permissions: List<String>) : Outcome()
    /** No rule matched; offer other assistants. */
    data class HandOff(val heard: String) : Outcome()
}

object CommandRunner {
    suspend fun run(ctx: Context, cmd: Command): Outcome {
        val app = ctx.applicationContext as FocusApp
        return when (cmd) {
            is Command.Unknown -> Outcome.HandOff(cmd.heard)
            is Command.Home -> start(ctx, Intent(ctx, MainActivity::class.java), "Home")
            is Command.Screen -> start(
                ctx,
                Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_ROUTE, cmd.route),
                "Opened ${screenName(cmd.route)}",
            )
            is Command.OpenApp -> openApp(ctx, app, cmd.name)
            is Command.SetFocus -> {
                app.prefs.update { it.copy(focusLine = cmd.text, focusDate = LocalDate.now().toString()) }
                Outcome.Done("Today's focus: ${cmd.text}")
            }
            is Command.Screening -> {
                app.prefs.update { it.copy(screening = cmd.on) }
                val access = NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)
                when {
                    !cmd.on -> Outcome.Done("Notifications come straight through now")
                    access -> Outcome.Done("Holding notifications for your digests")
                    else -> Outcome.Done("Screening is on, but notification access is off, so nothing is held yet")
                }
            }
            is Command.Timer -> start(
                ctx,
                Intent(AlarmClock.ACTION_SET_TIMER)
                    .putExtra(AlarmClock.EXTRA_LENGTH, cmd.seconds)
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, true),
                "Timer set for ${spoken(cmd.seconds)}",
                "No clock app can set timers",
            )
            is Command.Alarm -> start(
                ctx,
                Intent(AlarmClock.ACTION_SET_ALARM)
                    .putExtra(AlarmClock.EXTRA_HOUR, cmd.hour)
                    .putExtra(AlarmClock.EXTRA_MINUTES, cmd.minute)
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, true),
                "Alarm set for %d:%02d".format(cmd.hour, cmd.minute),
                "No clock app can set alarms",
            )
            is Command.Torch -> torch(ctx, cmd.on)
            is Command.Search -> {
                val web = Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, cmd.query)
                if (canStart(ctx, web)) start(ctx, web, "Searching for ${cmd.query}")
                else start(ctx, view("https://www.google.com/search?q=" + Uri.encode(cmd.query)), "Searching for ${cmd.query}")
            }
            is Command.Navigate -> {
                val maps = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + Uri.encode(cmd.place)))
                if (canStart(ctx, maps)) start(ctx, maps, "Directions to ${cmd.place}")
                else start(ctx, view("https://www.google.com/maps/search/?api=1&query=" + Uri.encode(cmd.place)), "Directions to ${cmd.place}")
            }
            is Command.Play -> {
                val play = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).putExtra(SearchManager.QUERY, cmd.query)
                if (canStart(ctx, play)) start(ctx, play, "Playing ${cmd.query}")
                else start(ctx, view("https://www.youtube.com/results?search_query=" + Uri.encode(cmd.query)), "Playing ${cmd.query}")
            }
            is Command.Call -> {
                val missing = missing(ctx, Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE)
                if (Manifest.permission.READ_CONTACTS in missing) return Outcome.NeedsPermission(missing)
                val c = Contacts.find(ctx, cmd.name) ?: return Outcome.Failed("No contact called ${cmd.name}")
                val canCall = ContextCompat.checkSelfPermission(ctx, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
                val action = if (canCall) Intent.ACTION_CALL else Intent.ACTION_DIAL
                start(ctx, Intent(action, Uri.parse("tel:" + c.number)), "Calling ${c.name}")
            }
            is Command.Message -> {
                if (!granted(ctx, Manifest.permission.READ_CONTACTS)) return Outcome.NeedsPermission(listOf(Manifest.permission.READ_CONTACTS))
                val c = Contacts.find(ctx, cmd.name) ?: return Outcome.Failed("No contact called ${cmd.name}")
                start(ctx, Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + c.number)), "Message to ${c.name}")
            }
            is Command.WhatsApp -> {
                if (!granted(ctx, Manifest.permission.READ_CONTACTS)) return Outcome.NeedsPermission(listOf(Manifest.permission.READ_CONTACTS))
                val c = Contacts.find(ctx, cmd.name) ?: return Outcome.Failed("No contact called ${cmd.name}")
                start(ctx, view("https://wa.me/" + Contacts.international(c.number)), "WhatsApp to ${c.name}")
            }
        }
    }

    private suspend fun openApp(ctx: Context, app: FocusApp, name: String): Outcome {
        val apps = Apps.launchable(ctx)
        val hit = NameMatch.best(name, apps, { it.label })
        if (hit != null) {
            val watched = app.prefs.settings.first().watched
            Launch.open(ctx, hit.pkg, watched)
            return Outcome.Done("Opened ${hit.label}")
        }
        if (NameMatch.score(name, "settings") >= 0.8) return start(ctx, Intent(Settings.ACTION_SETTINGS), "Opened Settings")
        return Outcome.HandOff("open $name")
    }

    private fun torch(ctx: Context, on: Boolean): Outcome {
        return try {
            val cm = ctx.getSystemService(CameraManager::class.java)
            val id = cm.cameraIdList.firstOrNull {
                cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return Outcome.Failed("This phone has no torch")
            cm.setTorchMode(id, on)
            Outcome.Done(if (on) "Torch on" else "Torch off")
        } catch (e: Exception) {
            Outcome.Failed("Could not switch the torch")
        }
    }

    private fun screenName(route: String) = when (route) {
        "digest" -> "the digest"
        "insights" -> "Insights"
        "drawer" -> "All apps"
        "setup" -> "Setup"
        else -> route
    }

    fun spoken(seconds: Int): String {
        fun part(n: Int, unit: String) = if (n == 0) null else if (n == 1) "1 $unit" else "$n ${unit}s"
        return listOfNotNull(
            part(seconds / 3600, "hour"),
            part(seconds % 3600 / 60, "minute"),
            part(seconds % 60, "second"),
        ).joinToString(" ")
    }

    private fun view(url: String) = Intent(Intent.ACTION_VIEW, Uri.parse(url))

    private fun canStart(ctx: Context, intent: Intent) = intent.resolveActivity(ctx.packageManager) != null

    private fun start(ctx: Context, intent: Intent, done: String, failed: String = "No app can do that"): Outcome =
        try {
            ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            Outcome.Done(done)
        } catch (e: ActivityNotFoundException) {
            Outcome.Failed(failed)
        } catch (e: SecurityException) {
            Outcome.Failed(failed)
        }

    private fun granted(ctx: Context, p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED
    private fun missing(ctx: Context, vararg ps: String) = ps.filterNot { granted(ctx, it) }
}

object Contacts {
    data class Contact(val name: String, val number: String)

    fun find(ctx: Context, spoken: String): Contact? {
        val digits = spoken.filter { it.isDigit() }
        if (digits.length >= 6) return Contact(digits, digits)
        val all = mutableListOf<Contact>()
        ctx.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
            ),
            null, null, null,
        )?.use { c ->
            while (c.moveToNext()) {
                val name = c.getString(0) ?: continue
                val number = c.getString(1) ?: continue
                all += Contact(name, number)
            }
        }
        return NameMatch.best(spoken, all.distinctBy { it.name }, { it.name })
    }

    /** wa.me wants the number with its country code and no plus; numbers without one are taken as Indian. */
    fun international(number: String): String {
        val d = number.filter { it.isDigit() }
        return when {
            number.trim().startsWith("+") -> d
            d.startsWith("00") -> d.drop(2)
            d.length == 11 && d.startsWith("0") -> "91" + d.drop(1)
            d.length == 10 -> "91$d"
            else -> d
        }
    }
}
