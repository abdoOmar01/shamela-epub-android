package app.shamelaepub.ui

import android.os.Bundle
import androidx.compose.runtime.mutableStateOf
import app.shamelaepub.MainActivity

/**
 * Where the user is in the app. Kept outside the composition because intents (shared links,
 * notification taps) change it from MainActivity, which also saves it across rotation.
 */
class UiState {
    val tab = mutableStateOf(MainActivity.TAB_SEARCH)
    val query = mutableStateOf("")
    val category = mutableStateOf<Int?>(null)
    /** The book whose sheet is open. */
    val sheet = mutableStateOf<Int?>(null)
    val settings = mutableStateOf(false)
    /** The file waiting for the "save to" picker to return. */
    val pendingSave = mutableStateOf<String?>(null)

    /** Go to a tab, closing whatever is on top of it. */
    fun show(tab: String) {
        this.tab.value = tab
        sheet.value = null
        settings.value = false
    }

    fun save(out: Bundle) = out.putBundle(KEY, Bundle().apply {
        putString("tab", tab.value)
        putString("query", query.value)
        putInt("category", category.value ?: NONE)
        putInt("sheet", sheet.value ?: NONE)
        putBoolean("settings", settings.value)
        putString("pendingSave", pendingSave.value)
    })

    fun restore(from: Bundle) {
        val b = from.getBundle(KEY) ?: return
        tab.value = b.getString("tab") ?: MainActivity.TAB_SEARCH
        query.value = b.getString("query").orEmpty()
        category.value = b.getInt("category", NONE).takeIf { it != NONE }
        sheet.value = b.getInt("sheet", NONE).takeIf { it != NONE }
        settings.value = b.getBoolean("settings")
        pendingSave.value = b.getString("pendingSave")
    }

    private companion object {
        const val KEY = "ui"
        const val NONE = -1
    }
}
