package app.shamelaepub

import android.app.Application
import app.shamelaepub.catalog.CatalogStore
import app.shamelaepub.library.LibraryStore

class ShamelaApp : Application() {
    val library by lazy { LibraryStore(this) }
    val settings by lazy { Settings(this) }
    val catalog by lazy { CatalogStore(this) }
}
