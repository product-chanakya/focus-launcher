package app.focushome

import android.content.Intent
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.focushome.assist.AssistPickerActivity
import app.focushome.data.Apps
import app.focushome.data.Usage
import app.focushome.pause.PauseActivity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class ServicesTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun waitText(text: String, timeout: Long = 10_000) =
        rule.waitUntil(timeout) { rule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    @Test fun usageStatsCountAnotherApp() {
        Shell.run("appops set app.focushome GET_USAGE_STATS allow")
        assertTrue(Usage.hasAccess(ctx))
        Shell.run("am start -W -a android.settings.SETTINGS")
        Thread.sleep(3_000)
        Shell.run("input keyevent KEYCODE_HOME")
        Thread.sleep(2_000)
        val day = Usage.forDay(ctx, LocalDate.now(), Apps.homePackages(ctx))
        assertTrue("Settings open was not counted: ${day.apps}", day.apps.any { it.pkg == "com.android.settings" && it.opens >= 1 })
        assertFalse("Our own launcher time was counted", day.apps.any { it.pkg == ctx.packageName })
    }

    @Test fun pauseScreenShowsAndLogsTurningBack() {
        Shell.resetSettings { it.copy(watched = mapOf("com.android.settings" to 30)) }
        val before = runBlocking { Shell.app.db.dao().turnedBackSince(0).first() }
        val intent = Intent(ctx, PauseActivity::class.java).putExtra(PauseActivity.EXTRA_PKG, "com.android.settings")
        ActivityScenario.launch<PauseActivity>(intent).use {
            waitText("Take a breath")
            rule.onNodeWithText("Open in", substring = true).assertExists()
            rule.onNodeWithText("Not now").performClick()
            val logged = Shell.waitFor { runBlocking { Shell.app.db.dao().turnedBackSince(0).first() } > before }
            assertTrue("Turning back was not logged", logged)
        }
    }

    @Test fun pauseOpenButtonUnlocksAfterWait() {
        Shell.resetSettings { it.copy(watched = mapOf("com.android.settings" to 600)) }
        val intent = Intent(ctx, PauseActivity::class.java).putExtra(PauseActivity.EXTRA_PKG, "com.android.settings")
        ActivityScenario.launch<PauseActivity>(intent).use {
            waitText("Take a breath")
            waitText("Open Settings", 12_000)
            rule.onNodeWithText("Open Settings").performClick()
        }
    }

    @Test fun assistantPickerOpens() {
        Shell.resetSettings()
        ActivityScenario.launch(AssistPickerActivity::class.java).use {
            waitText("Which assistant?")
        }
    }

    @Test fun digestRouteOpens() {
        val intent = Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_ROUTE, "digest")
        ActivityScenario.launch<MainActivity>(intent).use {
            waitText("Held notifications")
        }
    }

    @Test fun notificationScreeningHoldsAndLetsThrough() {
        Shell.resetSettings { it.copy(screening = true, vipPeople = setOf("Asha")) }
        Shell.run("cmd notification allow_listener app.focushome/app.focushome.notify.FocusNotificationListener")
        val dao = Shell.app.db.dao()
        val connected = Shell.waitFor(15_000) {
            Shell.run("dumpsys notification").contains("app.focushome/app.focushome.notify.FocusNotificationListener")
        }
        assertTrue("Listener never connected", connected)
        Thread.sleep(2_000)

        Shell.run("cmd notification post -t Sale held_tag Big_sale_today")
        Shell.run("cmd notification post -t Asha vip_tag Are_you_home")
        Shell.run("cmd notification post -t Bank otp_tag Your_OTP_is_482913")

        val held = Shell.waitFor(15_000) { runBlocking { dao.pendingNow() }.any { it.title == "Sale" } }
        assertTrue("Ordinary notification was not held", held)
        Thread.sleep(2_000)
        val titles = runBlocking { dao.pendingNow() }.map { it.title }
        assertFalse("VIP person was held", "Asha" in titles)
        assertFalse("One-time code was held", "Bank" in titles)

        runBlocking { dao.markAllShown() }
        Shell.resetSettings()
    }
}
