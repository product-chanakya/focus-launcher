package app.focushome.data

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.store by preferencesDataStore(name = "focus")

/** Everything the user sets. Times are minutes after midnight. */
data class FocusSettings(
    val focusLine: String = "",
    val focusDate: String = "",
    val budgetMinutes: Int = 180,
    /** Watched app package to its daily limit in minutes. */
    val watched: Map<String, Int> = emptyMap(),
    /** Up to 6 apps shown on the home screen. */
    val pinned: List<String> = emptyList(),
    /** Apps whose notifications always come through. */
    val vipApps: Set<String> = emptySet(),
    /** Names matched against a notification's title, like a WhatsApp sender. */
    val vipPeople: Set<String> = emptySet(),
    val screening: Boolean = false,
    val digestTimes: List<Int> = listOf(13 * 60, 19 * 60),
    /** Apps offered by the assistant picker. Empty means Gemini and Claude if installed. */
    val assistants: List<String> = emptyList(),
)

class Prefs(private val context: Context) {
    private object K {
        val focusLine = stringPreferencesKey("focus_line")
        val focusDate = stringPreferencesKey("focus_date")
        val budget = intPreferencesKey("budget_minutes")
        val watched = stringPreferencesKey("watched")
        val pinned = stringPreferencesKey("pinned")
        val vipApps = stringPreferencesKey("vip_apps")
        val vipPeople = stringPreferencesKey("vip_people")
        val screening = booleanPreferencesKey("screening")
        val digestTimes = stringPreferencesKey("digest_times")
        val assistants = stringPreferencesKey("assistants")
    }

    val settings: Flow<FocusSettings> = context.store.data.map { decode(it) }

    suspend fun update(change: (FocusSettings) -> FocusSettings) {
        context.store.edit { p -> encode(change(decode(p)), p) }
    }

    private fun decode(p: Preferences) = FocusSettings(
        focusLine = p[K.focusLine] ?: "",
        focusDate = p[K.focusDate] ?: "",
        budgetMinutes = p[K.budget] ?: 180,
        watched = Codec.decodeWatched(p[K.watched]),
        pinned = Codec.list(p[K.pinned]),
        vipApps = Codec.list(p[K.vipApps]).toSet(),
        vipPeople = Codec.list(p[K.vipPeople]).toSet(),
        screening = p[K.screening] ?: false,
        digestTimes = Codec.decodeTimes(p[K.digestTimes]),
        assistants = Codec.list(p[K.assistants]),
    )

    private fun encode(s: FocusSettings, p: MutablePreferences) {
        p[K.focusLine] = s.focusLine
        p[K.focusDate] = s.focusDate
        p[K.budget] = s.budgetMinutes
        p[K.watched] = Codec.encodeWatched(s.watched)
        p[K.pinned] = Codec.join(s.pinned)
        p[K.vipApps] = Codec.join(s.vipApps)
        p[K.vipPeople] = Codec.join(s.vipPeople)
        p[K.screening] = s.screening
        p[K.digestTimes] = Codec.join(s.digestTimes.map { it.toString() })
        p[K.assistants] = Codec.join(s.assistants)
    }
}

/** How lists are stored as one string. Pure, so it can be unit tested. */
object Codec {
    val defaultDigestTimes = listOf(13 * 60, 19 * 60)

    fun list(value: String?): List<String> =
        value.orEmpty().split(";").map { it.trim() }.filter { it.isNotEmpty() }

    /** ";" separates items, so it is dropped from names (a VIP name with ";" in it would split). */
    fun join(items: Iterable<String>): String =
        items.map { it.replace(";", " ").trim() }.filter { it.isNotEmpty() }.joinToString(";")

    fun encodeWatched(watched: Map<String, Int>): String =
        join(watched.entries.map { "${it.key}=${it.value}" })

    fun decodeWatched(value: String?): Map<String, Int> =
        list(value).filter { it.contains("=") }.associate {
            val (pkg, limit) = it.split("=", limit = 2)
            pkg to (limit.toIntOrNull() ?: 30)
        }

    fun decodeTimes(value: String?): List<Int> =
        list(value).mapNotNull { it.toIntOrNull() }.filter { it in 0 until 24 * 60 }
            .distinct().sorted().ifEmpty { defaultDigestTimes }
}
