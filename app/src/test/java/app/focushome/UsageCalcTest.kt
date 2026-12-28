package app.focushome

import app.focushome.data.UsageCalc
import app.focushome.data.UsageCalc.Ev
import app.focushome.data.UsageCalc.Kind
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class UsageCalcTest {
    private val date = LocalDate.of(2026, 12, 28)
    private val start = 0L
    private val min = 60_000L
    private val hour = 60 * min
    private val end = 24 * hour
    private val home = setOf("app.focushome")

    private fun run(vararg ev: Ev, endAt: Long = end) =
        UsageCalc.compute(date, start, endAt, ev.asSequence(), home)

    @Test fun emptyDay() {
        val d = run()
        assertEquals(0, d.totalMinutes)
        assertEquals(0, d.unlocks)
        assertEquals(24, d.minutesByHour.size)
        assertEquals(emptyList<Any>(), d.apps)
    }

    @Test fun oneSessionCountsMinutesAndOneOpen() {
        val d = run(Ev(Kind.RESUMED, "yt", 10 * min), Ev(Kind.PAUSED, "yt", 40 * min))
        assertEquals(30, d.totalMinutes)
        assertEquals(30, d.minutesFor("yt"))
        assertEquals(1, d.apps.single().opens)
    }

    @Test fun launcherTimeIsNotCounted() {
        val d = run(
            Ev(Kind.RESUMED, "app.focushome", 0),
            Ev(Kind.RESUMED, "yt", 10 * min),
            Ev(Kind.RESUMED, "app.focushome", 20 * min),
            Ev(Kind.SCREEN_OFF, "", 50 * min),
        )
        assertEquals(10, d.totalMinutes)
        assertEquals(listOf("yt"), d.apps.map { it.pkg })
    }

    @Test fun quickReturnToSameAppIsOneOpen() {
        val d = run(
            Ev(Kind.RESUMED, "wa", 0),
            Ev(Kind.PAUSED, "wa", 5 * min),
            Ev(Kind.RESUMED, "wa", 5 * min + 10_000),
            Ev(Kind.PAUSED, "wa", 10 * min),
        )
        assertEquals(1, d.apps.single().opens)
    }

    @Test fun returnAfterAGapIsANewOpen() {
        val d = run(
            Ev(Kind.RESUMED, "wa", 0),
            Ev(Kind.PAUSED, "wa", 5 * min),
            Ev(Kind.RESUMED, "wa", 10 * min),
            Ev(Kind.PAUSED, "wa", 12 * min),
        )
        assertEquals(2, d.apps.single().opens)
        assertEquals(7, d.totalMinutes)
    }

    @Test fun screenOffClosesTheSession() {
        val d = run(Ev(Kind.RESUMED, "ig", 0), Ev(Kind.SCREEN_OFF, "", 15 * min), Ev(Kind.UNLOCK, "", 2 * hour))
        assertEquals(15, d.totalMinutes)
        assertEquals(1, d.unlocks)
    }

    @Test fun pauseFromAnotherAppDoesNotCloseCurrent() {
        val d = run(Ev(Kind.RESUMED, "a", 0), Ev(Kind.PAUSED, "b", 5 * min), Ev(Kind.SCREEN_OFF, "", 20 * min))
        assertEquals(20, d.minutesFor("a"))
    }

    @Test fun openAppIsCountedUpToNow() {
        val d = run(Ev(Kind.RESUMED, "yt", 10 * min), endAt = 25 * min)
        assertEquals(15, d.totalMinutes)
    }

    @Test fun sessionAcrossAnHourIsSplitByHour() {
        val d = run(Ev(Kind.RESUMED, "yt", 50 * min), Ev(Kind.PAUSED, "yt", 70 * min))
        assertEquals(10, d.minutesByHour[0])
        assertEquals(10, d.minutesByHour[1])
        assertEquals(20, d.minutesByHour.sum())
    }

    @Test fun eventsOutsideTheDayAreIgnored() {
        val d = run(Ev(Kind.RESUMED, "yt", -10 * min), Ev(Kind.UNLOCK, "", -5 * min))
        assertEquals(0, d.totalMinutes)
        assertEquals(0, d.unlocks)
    }

    @Test fun appsSortedByMinutesThenOpens() {
        val d = run(
            Ev(Kind.RESUMED, "small", 0), Ev(Kind.PAUSED, "small", 5 * min),
            Ev(Kind.RESUMED, "big", 10 * min), Ev(Kind.PAUSED, "big", 50 * min),
            Ev(Kind.RESUMED, "mid", 60 * min), Ev(Kind.PAUSED, "mid", 80 * min),
        )
        assertEquals(listOf("big", "mid", "small"), d.apps.map { it.pkg })
    }
}
