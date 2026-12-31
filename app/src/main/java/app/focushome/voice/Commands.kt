package app.focushome.voice

/**
 * Layer 1 of voice: plain rules that turn what was heard into one launcher action.
 * Anything no rule matches becomes [Command.Unknown] and is handed to another assistant.
 * Pure Kotlin, so it is unit tested on the computer.
 */
sealed class Command {
    data class OpenApp(val name: String) : Command()
    data class Screen(val route: String) : Command()
    data class Call(val name: String) : Command()
    data class Message(val name: String) : Command()
    data class WhatsApp(val name: String) : Command()
    data class SetFocus(val text: String) : Command()
    data class Screening(val on: Boolean) : Command()
    data class Timer(val seconds: Int) : Command()
    data class Alarm(val hour: Int, val minute: Int) : Command()
    data class Torch(val on: Boolean) : Command()
    data class Search(val query: String) : Command()
    data class Navigate(val place: String) : Command()
    data class Play(val query: String) : Command()
    data object Home : Command()
    data class Unknown(val heard: String) : Command()
}

object Commands {
    private val leading = listOf(
        "hey focus", "ok focus", "okay focus", "hey", "ok", "okay", "please", "can you", "could you",
        "would you", "i want to", "i wanna", "i would like to", "i'd like to", "just", "now",
    )
    private val trailing = listOf("please", "for me", "now", "right now", "thanks", "thank you")

    /** Lower case, no punctuation, single spaces, fillers trimmed. */
    fun normalize(heard: String): String {
        var t = heard.lowercase()
            .replace(Regex("[^\\p{L}\\p{N}':\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        var changed = true
        while (changed) {
            changed = false
            for (w in leading) if (t == w || t.startsWith("$w ")) { t = t.removePrefix(w).trim(); changed = true }
            for (w in trailing) if (t == w || t.endsWith(" $w")) { t = t.removeSuffix(w).trim(); changed = true }
        }
        return t
    }

    fun parse(heard: String): Command {
        val t = normalize(heard)
        if (t.isBlank()) return Command.Unknown(heard.trim())

        focus(t)?.let { return it }
        timer(t)?.let { return it }
        alarm(t)?.let { return it }
        torch(t)?.let { return it }
        screening(t)?.let { return it }
        screen(t)?.let { return it }

        after(t, "whatsapp", "send a whatsapp to", "send whatsapp to", "whatsapp message to")?.let {
            return Command.WhatsApp(cleanName(it))
        }
        after(t, "call", "phone", "dial", "ring", "make a call to")?.let { return Command.Call(cleanName(it)) }
        after(t, "send a message to", "send a text to", "send message to", "message", "text", "sms")?.let {
            return Command.Message(cleanName(it))
        }
        after(t, "navigate to", "directions to", "take me to", "drive to", "how do i get to")?.let {
            return Command.Navigate(it)
        }
        after(t, "search for", "search", "google", "look up")?.let { return Command.Search(it) }
        after(t, "play")?.let { return Command.Play(it) }
        if (t in setOf("go home", "home", "home screen", "close", "cancel", "never mind", "nevermind")) return Command.Home
        after(t, "open up", "open", "launch", "start", "go to", "show me", "show")?.let { return Command.OpenApp(cleanApp(it)) }

        return Command.Unknown(heard.trim())
    }

    /** The text after the first prefix that starts [t] as whole words, if not blank. */
    private fun after(t: String, vararg prefixes: String): String? {
        for (p in prefixes.sortedByDescending { it.length }) {
            if (t.startsWith("$p ")) return t.removePrefix(p).trim().ifBlank { null }
        }
        return null
    }

    private fun cleanName(s: String) = s.removePrefix("to ").removeSuffix(" on whatsapp").removeSuffix(" on mobile").trim()
    private fun cleanApp(s: String) = s.removePrefix("the ").removeSuffix(" app").removeSuffix(" application").trim()

    private fun onOff(t: String): Boolean? = when {
        Regex("\\b(on|enable|start)\\b").containsMatchIn(t) -> true
        Regex("\\b(off|disable|stop)\\b").containsMatchIn(t) -> false
        else -> null
    }

    private fun torch(t: String): Command? {
        if (!Regex("\\b(torch|flashlight|flash light|flash)\\b").containsMatchIn(t)) return null
        return Command.Torch(onOff(t) ?: true)
    }

    private fun screening(t: String): Command? {
        if (Regex("\\b(screening|focus mode)\\b").containsMatchIn(t)) {
            return onOff(t)?.let { Command.Screening(it) }
        }
        if (Regex("^(stop holding|let through|show all) notifications").containsMatchIn(t)) return Command.Screening(false)
        if (Regex("^hold (my )?notifications").containsMatchIn(t)) return Command.Screening(true)
        return null
    }

    private fun focus(t: String): Command? {
        val m = Regex("^(set (my )?focus( today)?( to| as)?|my focus( today)? is|today's focus is|focus on) (.+)$").find(t)
            ?: return null
        val text = m.groupValues.last().trim()
        return if (text.isBlank()) null else Command.SetFocus(text.replaceFirstChar { it.uppercase() })
    }

    private fun screen(t: String): Command? {
        val body = t.removePrefix("open ").removePrefix("show me ").removePrefix("show ").removePrefix("go to ")
            .removePrefix("my ").removePrefix("the ").trim()
        return when (body) {
            "digest", "notifications digest", "held notifications", "notifications", "my notifications" -> Command.Screen("digest")
            "insights", "screen time", "usage", "phone usage", "stats" -> Command.Screen("insights")
            "all apps", "apps", "app drawer", "drawer", "app list" -> Command.Screen("drawer")
            "setup", "focus setup", "focus home setup", "launcher settings", "focus settings" -> Command.Screen("setup")
            else -> null
        }
    }

    private fun timer(t: String): Command? {
        if (!Regex("\\btimer\\b").containsMatchIn(t) && !t.startsWith("remind me in ")) return null
        val secs = duration(t) ?: return null
        return if (secs > 0) Command.Timer(secs) else null
    }

    /** Total seconds in phrases like "5 minutes", "one hour and 10 minutes", "half an hour". */
    fun duration(t: String): Int? {
        if (Regex("\\bhalf an hour\\b").containsMatchIn(t)) return 30 * 60
        var total = 0
        var found = false
        val re = Regex("\\b(\\d+|[a-z]+(?:[ -][a-z]+)?) (seconds?|secs?|minutes?|mins?|hours?|hrs?)\\b")
        for (m in re.findAll(t)) {
            val n = number(m.groupValues[1]) ?: number(m.groupValues[1].substringAfterLast(' ')) ?: continue
            val unit = m.groupValues[2]
            total += n * when {
                unit.startsWith("h") -> 3600
                unit.startsWith("m") -> 60
                else -> 1
            }
            found = true
        }
        return if (found) total else null
    }

    private fun alarm(t: String): Command? {
        val m = Regex("^(set (an |the |a )?alarm( for| at)?|wake me up( at)?|alarm( for| at)?) (.+)$").find(t) ?: return null
        return clock(m.groupValues.last())?.let { (h, min) -> Command.Alarm(h, min) }
    }

    /** "7", "7 30", "7:30 am", "seven thirty pm", "6 in the morning" to 24-hour time. */
    fun clock(s: String): Pair<Int, Int>? {
        var t = s.replace(".", "").replace("a m", "am").replace("p m", "pm").trim()
        val pm = Regex("\\b(pm|in the evening|in the afternoon|at night|tonight)\\b").containsMatchIn(t)
        val am = Regex("\\b(am|in the morning)\\b").containsMatchIn(t)
        t = t.replace(Regex("\\b(am|pm|in the morning|in the evening|in the afternoon|at night|tonight|o'clock|oclock|tomorrow)\\b"), " ").trim()
        val parts = t.split(Regex("[:\\s]+")).filter { it.isNotBlank() }
        if (parts.isEmpty()) return null
        var hour = number(parts[0]) ?: return null
        val minute = when {
            parts.size >= 3 -> (number(parts[1]) ?: return null) + (number(parts[2]) ?: 0)
            parts.size == 2 -> number(parts[1]) ?: return null
            else -> 0
        }
        if (hour !in 0..23 || minute !in 0..59) return null
        if (pm && hour in 1..11) hour += 12
        if (am && hour == 12) hour = 0
        return hour to minute
    }

    private val ones = listOf(
        "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
        "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen",
    )
    private val tens = mapOf("twenty" to 20, "thirty" to 30, "forty" to 40, "fifty" to 50, "sixty" to 60)

    fun number(w: String): Int? {
        val s = w.trim()
        s.toIntOrNull()?.let { return it }
        if (s == "a" || s == "an") return 1
        if (s == "oh") return 0
        ones.indexOf(s).takeIf { it >= 0 }?.let { return it }
        tens[s]?.let { return it }
        val parts = s.split(' ', '-')
        if (parts.size == 2) {
            val t = tens[parts[0]] ?: return null
            val o = ones.indexOf(parts[1]).takeIf { it in 1..9 } ?: return null
            return t + o
        }
        return null
    }
}

/** Finds the installed app or contact a spoken name means. */
object NameMatch {
    fun key(s: String) = s.lowercase().replace(Regex("[^\\p{L}\\p{N}]"), "")

    /** 1.0 for the same name, down to 0 for nothing alike. */
    fun score(spoken: String, name: String): Double {
        val a = key(spoken)
        val b = key(name)
        if (a.isEmpty() || b.isEmpty()) return 0.0
        if (a == b) return 1.0
        if (b.startsWith(a) && a.length >= 3) return 0.92
        if (a.startsWith(b) && b.length >= 3) return 0.88
        val words = name.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotBlank() }
        if (words.any { key(it) == a }) return 0.9
        val d = levenshtein(a, b)
        return 1.0 - d.toDouble() / maxOf(a.length, b.length)
    }

    fun <T> best(spoken: String, items: List<T>, name: (T) -> String, threshold: Double = 0.72): T? =
        items.map { it to score(spoken, name(it)) }
            .filter { it.second >= threshold }
            .maxByOrNull { it.second }
            ?.first

    fun levenshtein(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            for (j in 1..b.length) {
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            }
            prev = cur
        }
        return prev[b.length]
    }
}
