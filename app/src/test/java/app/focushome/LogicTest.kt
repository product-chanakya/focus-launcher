package app.focushome

import app.focushome.data.Codec
import app.focushome.data.FocusSettings
import app.focushome.notify.Screening
import app.focushome.pause.PauseRules
import app.focushome.ui.fmt
import app.focushome.ui.parseTimes
import app.focushome.work.Digest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class CodecTest {
    @Test fun listsRoundTrip() {
        val items = listOf("com.a", "com.b")
        assertEquals(items, Codec.list(Codec.join(items)))
        assertEquals(emptyList<String>(), Codec.list(null))
        assertEquals(emptyList<String>(), Codec.list(""))
    }

    @Test fun separatorInNameDoesNotSplitIt() {
        assertEquals(listOf("Mom Dad"), Codec.list(Codec.join(listOf("Mom;Dad"))))
    }

    @Test fun watchedRoundTrip() {
        val w = mapOf("com.instagram.android" to 30, "com.google.android.youtube" to 60)
        assertEquals(w, Codec.decodeWatched(Codec.encodeWatched(w)))
    }

    @Test fun badWatchedLimitFallsBackTo30() {
        assertEquals(mapOf("x" to 30), Codec.decodeWatched("x=abc;junk"))
    }

    @Test fun digestTimesDefaultAndClean() {
        assertEquals(listOf(780, 1140), Codec.decodeTimes(null))
        assertEquals(listOf(60, 600), Codec.decodeTimes("600;60;60;9999;x"))
    }
}

class SetupParsingTest {
    @Test fun parsesTimes() {
        assertEquals(listOf(13 * 60, 19 * 60), parseTimes("19:00, 13:00"))
        assertEquals(listOf(9 * 60 + 5), parseTimes("9:05, 25:00, 10:60, abc, 7"))
        assertEquals(emptyList<Int>(), parseTimes(""))
    }

    @Test fun formatsMinutes() {
        assertEquals("40m", fmt(40))
        assertEquals("1h", fmt(60))
        assertEquals("1h 15m", fmt(75))
        assertEquals("0m", fmt(0))
    }
}

class DigestTest {
    private val day = LocalDateTime.of(2026, 12, 28, 0, 0)

    @Test fun nextTimeLaterToday() {
        assertEquals(day.withHour(13), Digest.nextTime(day.withHour(9), listOf(780, 1140)))
        assertEquals(day.withHour(19), Digest.nextTime(day.withHour(13), listOf(1140, 780)))
    }

    @Test fun nextTimeRollsToTomorrow() {
        assertEquals(day.plusDays(1).withHour(13), Digest.nextTime(day.withHour(22), listOf(780, 1140)))
    }

    @Test fun emptyTimesUseDefaults() {
        assertEquals(day.withHour(13), Digest.nextTime(day.withHour(8), emptyList()))
    }
}

class PauseRulesTest {
    @Test fun waitIsLongerPastTheLimit() {
        assertEquals(5, PauseRules.waitSeconds(10, 30))
        assertEquals(15, PauseRules.waitSeconds(30, 30))
        assertEquals(15, PauseRules.waitSeconds(45, 30))
        assertFalse(PauseRules.isOver(29, 30))
    }
}

class ScreeningTest {
    private val on = FocusSettings(screening = true, vipApps = setOf("com.whatsapp.vip"), vipPeople = setOf("Asha"))
    private fun note(
        pkg: String = "com.shop",
        title: String = "Sale",
        text: String = "50% off today",
        category: String? = null,
        ongoing: Boolean = false,
        clearable: Boolean = true,
        summary: Boolean = false,
    ) = Screening.Note(pkg, ongoing, clearable, category, summary, title, text)

    private fun held(n: Screening.Note, s: FocusSettings = on) = Screening.shouldHold(n, "app.focushome", s)

    @Test fun ordinaryNotificationIsHeld() = assertTrue(held(note()))
    @Test fun nothingHeldWhenScreeningOff() = assertFalse(held(note(), FocusSettings()))
    @Test fun ownNotificationsComeThrough() = assertFalse(held(note(pkg = "app.focushome")))
    @Test fun vipAppComesThrough() = assertFalse(held(note(pkg = "com.whatsapp.vip")))
    @Test fun vipPersonComesThrough() = assertFalse(held(note(pkg = "com.whatsapp", title = "asha k")))
    @Test fun callsAndAlarmsComeThrough() {
        assertFalse(held(note(category = "call")))
        assertFalse(held(note(category = "alarm")))
        assertFalse(held(note(category = "reminder")))
    }
    @Test fun messagesCategoryIsHeld() = assertTrue(held(note(category = "msg")))
    @Test fun ongoingAndStickyComeThrough() {
        assertFalse(held(note(ongoing = true)))
        assertFalse(held(note(clearable = false)))
    }
    @Test fun groupSummaryComesThrough() = assertFalse(held(note(summary = true)))
    @Test fun dialerComesThrough() = assertFalse(held(note(pkg = "com.google.android.dialer")))
    @Test fun oneTimeCodesComeThrough() {
        assertFalse(held(note(title = "HDFC Bank", text = "Your OTP is 482913. Do not share")))
        assertFalse(held(note(title = "Swiggy", text = "123456 is your verification code")))
        assertTrue(held(note(title = "Order 482913", text = "Shipped")))
    }
    @Test fun blankVipNameMatchesNobody() =
        assertTrue(held(note(), on.copy(vipPeople = setOf(" "))))
}
