package io.github.first_uninteresting_username.ahoy.data

import android.content.Context
import androidx.core.content.edit
import io.github.first_uninteresting_username.ahoy.logic.ScreenAction
import io.github.first_uninteresting_username.ahoy.logic.ScreeningRules
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class Settings(
    val screening: ScreeningRules = ScreeningRules(),
    val sortByLastName: Boolean = false,
    val dialpadTones: Boolean = true,
    /** The user chose to use Ahoy without making it the phone app. */
    val setupSkipped: Boolean = false,
)

class Prefs(context: Context) {
    private val store = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(
        Settings(
            screening = ScreeningRules(action("unknown"), action("hidden")),
            sortByLastName = store.getBoolean("sortByLastName", false),
            dialpadTones = store.getBoolean("dialpadTones", true),
            setupSkipped = store.getBoolean("setupSkipped", false),
        ),
    )
    val settings = _settings.asStateFlow()

    private fun action(key: String) =
        ScreenAction.entries.firstOrNull { it.name == store.getString(key, null) } ?: ScreenAction.ALLOW

    fun update(change: (Settings) -> Settings) {
        val new = change(_settings.value)
        _settings.value = new
        store.edit {
            putString("unknown", new.screening.unknown.name)
            putString("hidden", new.screening.hidden.name)
            putBoolean("sortByLastName", new.sortByLastName)
            putBoolean("dialpadTones", new.dialpadTones)
            putBoolean("setupSkipped", new.setupSkipped)
        }
    }

    /** When this phone last called an emergency number, so a call back is never screened. */
    var lastEmergencyCall: Long
        get() = store.getLong("lastEmergencyCall", 0)
        set(value) = store.edit { putLong("lastEmergencyCall", value) }
}
