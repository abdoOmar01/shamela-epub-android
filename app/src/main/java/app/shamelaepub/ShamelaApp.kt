package app.shamelaepub

import android.app.Application
import app.shamelaepub.catalog.CatalogStore
import app.shamelaepub.library.LibraryStore
import java.io.File

class ShamelaApp : Application() {
    val library by lazy { LibraryStore(File(filesDir, "library")) }
    val settings by lazy { Settings(this) }
    val catalog by lazy { CatalogStore(File(filesDir, "catalog.json")) }
}
