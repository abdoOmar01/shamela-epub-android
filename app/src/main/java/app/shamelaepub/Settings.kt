package app.shamelaepub

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import app.shamelaepub.library.ConvertOptions
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore("settings")

/** The four conversion options, remembered between launches (same defaults as the web app). */
class Settings(private val context: Context) {
    private val markers = booleanPreferencesKey("pageMarkers")
    private val tashkeel = booleanPreferencesKey("noTashkeel")
    private val split = booleanPreferencesKey("splitVolumes")
    private val breakNotes = booleanPreferencesKey("breakAfterNotes")

    val options: Flow<ConvertOptions> = context.dataStore.data.map { p ->
        val d = ConvertOptions()
        ConvertOptions(
            pageMarkers = p[markers] ?: d.pageMarkers,
            noTashkeel = p[tashkeel] ?: d.noTashkeel,
            splitVolumes = p[split] ?: d.splitVolumes,
            breakAfterNotes = p[breakNotes] ?: d.breakAfterNotes,
        )
    }

    suspend fun current(): ConvertOptions = options.first()

    suspend fun save(o: ConvertOptions) {
        context.dataStore.edit { p ->
            p[markers] = o.pageMarkers
            p[tashkeel] = o.noTashkeel
            p[split] = o.splitVolumes
            p[breakNotes] = o.breakAfterNotes
        }
    }
}
