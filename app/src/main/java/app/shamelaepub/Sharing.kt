package app.shamelaepub

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/** Intents for opening and sharing EPUBs from the library through the FileProvider. */
object Sharing {
    const val EPUB = "application/epub+zip"

    fun uri(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.files", file)

    /** Opens the book in the user's reader. Throws ActivityNotFoundException when started without one. */
    fun openIntent(context: Context, file: File): Intent {
        val uri = uri(context, file)
        val view = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, EPUB)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        view.clipData = ClipData.newRawUri(file.name, uri)
        return view
    }

    fun shareIntent(context: Context, files: List<File>, title: String): Intent {
        val uris = ArrayList(files.map { uri(context, it) })
        val send = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        }
        send.type = EPUB
        send.putExtra(Intent.EXTRA_SUBJECT, title)
        // createChooser only carries the read grant over when the target has ClipData.
        send.clipData = ClipData.newRawUri(title, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(send, "مشاركة الكتاب")
    }
}
