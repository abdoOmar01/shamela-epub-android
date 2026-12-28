package app.shamelaepub

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import app.shamelaepub.library.ConvertOptions
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore("settings")

/** The default download options, remembered between launches (same defaults as the web app). */
class Settings(private val context: Context) {
    private val markers = booleanPreferencesKey("pageMarkers")
    private val tashkeel = booleanPreferencesKey("noTashkeel")
    private val split = booleanPreferencesKey("splitVolumes")
    private val breakNotes = booleanPreferencesKey("breakAfterNotes")
    private val notificationsAsked = booleanPreferencesKey("notificationsAsked")

    private fun read(p: Preferences): ConvertOptions {
        val d = ConvertOptions()
        return ConvertOptions(
            pageMarkers = p[markers] ?: d.pageMarkers,
            noTashkeel = p[tashkeel] ?: d.noTashkeel,
            splitVolumes = p[split] ?: d.splitVolumes,
            breakAfterNotes = p[breakNotes] ?: d.breakAfterNotes,
        )
    }

    val options: Flow<ConvertOptions> = context.dataStore.data.map(::read)

    suspend fun current(): ConvertOptions = options.first()

    /** Change the saved options; based on what is stored, so quick taps never undo one another. */
    suspend fun update(change: (ConvertOptions) -> ConvertOptions) {
        context.dataStore.edit { p ->
            val o = change(read(p))
            p[markers] = o.pageMarkers
            p[tashkeel] = o.noTashkeel
            p[split] = o.splitVolumes
            p[breakNotes] = o.breakAfterNotes
        }
    }

    /** True the first time only: the notification permission is asked for once, not on every download. */
    suspend fun shouldAskForNotifications(): Boolean {
        var first = false
        context.dataStore.edit { p ->
            first = p[notificationsAsked] != true
            p[notificationsAsked] = true
        }
        return first
    }
}
