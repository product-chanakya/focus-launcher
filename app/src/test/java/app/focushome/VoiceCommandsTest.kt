package app.focushome

import app.focushome.voice.Command
import app.focushome.voice.CommandRunner
import app.focushome.voice.Commands
import app.focushome.voice.Contacts
import app.focushome.voice.NameMatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCommandsTest {
    private fun p(s: String) = Commands.parse(s)

    @Test fun openApps() {
        assertEquals(Command.OpenApp("settings"), p("Open Settings."))
        assertEquals(Command.OpenApp("whatsapp"), p("Hey, can you open WhatsApp please?"))
        assertEquals(Command.OpenApp("calculator"), p("Open the calculator app"))
        assertEquals(Command.OpenApp("youtube"), p("launch YouTube"))
    }

    @Test fun ownScreens() {
        assertEquals(Command.Screen("insights"), p("Show my screen time."))
        assertEquals(Command.Screen("drawer"), p("Open all apps"))
        assertEquals(Command.Screen("digest"), p("show notifications"))
        assertEquals(Command.Screen("setup"), p("open setup"))
        assertEquals(Command.Home, p("go home"))
    }

    @Test fun people() {
        assertEquals(Command.Call("mom"), p("Call Mom."))
        assertEquals(Command.Call("rahul"), p("please call rahul now"))
        assertEquals(Command.Message("priya"), p("Send a message to Priya"))
        assertEquals(Command.Message("rahul"), p("text Rahul"))
        assertEquals(Command.WhatsApp("pragnya"), p("WhatsApp Pragnya"))
    }

    @Test fun timersAndAlarms() {
        assertEquals(Command.Timer(300), p("Set a timer for five minutes."))
        assertEquals(Command.Timer(600), p("set a timer for 10 minutes"))
        assertEquals(Command.Timer(1500), p("timer twenty five minutes"))
        assertEquals(Command.Timer(4200), p("Set a timer for one hour and ten minutes"))
        assertEquals(Command.Timer(1800), p("set a timer for half an hour"))
        assertEquals(Command.Timer(1200), p("remind me in 20 minutes"))
        assertEquals(Command.Alarm(7, 30), p("Set an alarm for 7:30 a.m."))
        assertEquals(Command.Alarm(19, 30), p("set alarm for seven thirty pm"))
        assertEquals(Command.Alarm(6, 0), p("wake me up at six in the morning"))
    }

    @Test fun switches() {
        assertEquals(Command.Torch(true), p("Turn on the torch."))
        assertEquals(Command.Torch(false), p("flashlight off"))
        assertEquals(Command.Screening(false), p("turn off screening"))
        assertEquals(Command.Screening(true), p("turn on focus mode"))
        assertEquals(Command.Screening(true), p("hold notifications"))
    }

    @Test fun focusAndSearch() {
        assertEquals(Command.SetFocus("Ship the launcher"), p("Set focus to ship the launcher"))
        assertEquals(Command.SetFocus("Finishing the cv"), p("My focus today is finishing the CV"))
        // A focus about flash cards is a focus, not the torch.
        assertEquals(Command.SetFocus("Flash cards"), p("set focus to flash cards"))
        assertEquals(Command.Navigate("indiranagar"), p("Navigate to Indiranagar"))
        assertEquals(Command.Search("best biryani near me"), p("search for best biryani near me"))
        assertEquals(Command.Play("lofi beats"), p("play lofi beats"))
    }

    @Test fun anythingElseIsHandedOff() {
        assertTrue(p("What's the weather like?") is Command.Unknown)
        assertTrue(p("what is the meaning of life") is Command.Unknown)
        assertTrue(p("") is Command.Unknown)
    }

    @Test fun numbersAndClock() {
        assertEquals(25, Commands.number("twenty five"))
        assertEquals(7, Commands.number("seven"))
        assertEquals(12, Commands.number("12"))
        assertNull(Commands.number("banana"))
        assertEquals(0 to 0, Commands.clock("12 am"))
        assertEquals(12 to 15, Commands.clock("12:15 pm"))
        assertNull(Commands.clock("25:00"))
    }

    @Test fun matchesAppNamesLoosely() {
        val apps = listOf("YouTube", "WhatsApp", "Settings", "Calculator", "Chrome", "Google Pay")
        assertEquals("YouTube", NameMatch.best("you tube", apps, { it }))
        assertEquals("WhatsApp", NameMatch.best("whats app", apps, { it }))
        assertEquals("Google Pay", NameMatch.best("google pay", apps, { it }))
        assertEquals("Google Pay", NameMatch.best("pay", apps, { it }))
        assertNull(NameMatch.best("handings", apps, { it }))
        assertNull(NameMatch.best("spotify", apps, { it }))
    }

    @Test fun indianNumbersForWhatsApp() {
        assertEquals("919876543210", Contacts.international("98765 43210"))
        assertEquals("919876543210", Contacts.international("098765 43210"))
        assertEquals("447700900123", Contacts.international("+44 7700 900123"))
    }

    @Test fun spokenDurations() {
        assertEquals("5 minutes", CommandRunner.spoken(300))
        assertEquals("1 hour 10 minutes", CommandRunner.spoken(4200))
        assertEquals("45 seconds", CommandRunner.spoken(45))
    }
}
