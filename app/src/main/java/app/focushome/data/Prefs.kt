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
        watched = list(p[K.watched]).filter { it.contains("=") }.associate {
            val (pkg, limit) = it.split("=", limit = 2)
            pkg to (limit.toIntOrNull() ?: 30)
        },
        pinned = list(p[K.pinned]),
        vipApps = list(p[K.vipApps]).toSet(),
        vipPeople = list(p[K.vipPeople]).toSet(),
        screening = p[K.screening] ?: false,
        digestTimes = list(p[K.digestTimes]).mapNotNull { it.toIntOrNull() }.ifEmpty { listOf(13 * 60, 19 * 60) },
        assistants = list(p[K.assistants]),
    )

    private fun encode(s: FocusSettings, p: MutablePreferences) {
        p[K.focusLine] = s.focusLine
        p[K.focusDate] = s.focusDate
        p[K.budget] = s.budgetMinutes
        p[K.watched] = s.watched.entries.joinToString(";") { "${it.key}=${it.value}" }
        p[K.pinned] = s.pinned.joinToString(";")
        p[K.vipApps] = s.vipApps.joinToString(";")
        p[K.vipPeople] = s.vipPeople.joinToString(";")
        p[K.screening] = s.screening
        p[K.digestTimes] = s.digestTimes.joinToString(";")
        p[K.assistants] = s.assistants.joinToString(";")
    }

    private fun list(value: String?): List<String> =
        value.orEmpty().split(";").map { it.trim() }.filter { it.isNotEmpty() }
}
