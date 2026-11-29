package app.shamelaepub.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.shamelaepub.library.LibraryEntry
import app.shamelaepub.library.LibraryFile
import app.shamelaepub.library.LibraryStore
import app.shamelaepub.util.ArabicFormat
import app.shamelaepub.util.ArabicFormat.ar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LibraryScreen(
    entries: List<LibraryEntry>,
    library: LibraryStore,
    actions: FileActions,
    onReconvert: (bookId: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (entries.isEmpty()) {
        Box(modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
            Text(
                "لا توجد كتب بعد. حوّل كتابًا وسيظهر هنا.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    var confirmDelete by remember { mutableStateOf<LibraryEntry?>(null) }
    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("المكتبة", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }
        items(entries, key = { it.bookId }) { entry ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.Top) {
                        Column(Modifier.weight(1f)) {
                            Text(entry.title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
                            if (entry.author.isNotBlank()) {
                                Text(
                                    entry.author,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                ar(DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.forLanguageTag("ar")).format(Date(entry.createdAt))) +
                                    " · " + optionsSummary(entry),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        EntryMenu(
                            onShareAll = { actions.share(entry.files.map { library.file(entry, it) }, entry.title) },
                            multiple = entry.files.size > 1,
                            onReconvert = { onReconvert(entry.bookId) },
                            onDelete = { confirmDelete = entry },
                        )
                    }
                    BookFiles(entry, library, actions)
                }
            }
        }
    }
    confirmDelete?.let { entry ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("حذف الكتاب؟") },
            text = { Text("سيُحذف «${entry.title}» من المكتبة.") },
            confirmButton = {
                TextButton(onClick = {
                    library.delete(entry.bookId)
                    confirmDelete = null
                }) { Text("حذف", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("إلغاء") } },
        )
    }
}

private fun optionsSummary(e: LibraryEntry): String = buildList {
    add(if (e.options.pageMarkers) "بأرقام الصفحات" else "بلا أرقام صفحات")
    if (e.options.noTashkeel) add("بلا تشكيل")
    if (e.options.breakAfterNotes) add("صفحة بعد الحواشي")
}.joinToString("، ")

@Composable
private fun EntryMenu(onShareAll: () -> Unit, multiple: Boolean, onReconvert: () -> Unit, onDelete: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Outlined.MoreVert, "المزيد") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (multiple) {
                DropdownMenuItem(
                    text = { Text("مشاركة كل الأجزاء") },
                    leadingIcon = { Icon(Icons.Outlined.Share, null) },
                    onClick = { open = false; onShareAll() },
                )
            }
            DropdownMenuItem(
                text = { Text("تحويل بخيارات أخرى") },
                leadingIcon = { Icon(Icons.Outlined.Refresh, null) },
                onClick = { open = false; onReconvert() },
            )
            DropdownMenuItem(
                text = { Text("حذف") },
                leadingIcon = { Icon(Icons.Outlined.Delete, null) },
                onClick = { open = false; onDelete() },
            )
        }
    }
}

/** One card per EPUB file: cover, label, pages and size; tap to open, plus share and save. */
@Composable
fun BookFiles(entry: LibraryEntry, library: LibraryStore, actions: FileActions) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        entry.files.forEach { f -> FileCard(entry, f, library, actions) }
    }
}

@Composable
private fun FileCard(entry: LibraryEntry, f: LibraryFile, library: LibraryStore, actions: FileActions) {
    val file = library.file(entry, f)
    OutlinedCard(onClick = { actions.open(file) }, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(library.cover(entry, f))
            Column(
                Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp),
            ) {
                Text(
                    if (f.label.isNotBlank()) f.label else "الكتاب (EPUB)",
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    "${ar(f.pages)} صفحة · ${ArabicFormat.size(f.size)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { actions.share(listOf(file), entry.title) }) { Icon(Icons.Outlined.Share, "مشاركة") }
            IconButton(onClick = { actions.save(file) }) { Icon(Icons.Outlined.SaveAlt, "حفظ في…") }
        }
    }
}

@Composable
private fun Cover(file: File?) {
    val bitmap by produceState<Bitmap?>(null, file) {
        value = file?.let {
            withContext(Dispatchers.IO) {
                runCatching {
                    BitmapFactory.decodeFile(it.path, BitmapFactory.Options().apply { inSampleSize = 8 })
                }.getOrNull()
            }
        }
    }
    val shape = RoundedCornerShape(4.dp)
    val mod = Modifier
        .size(width = 45.dp, height = 60.dp)
        .clip(shape)
    val bmp = bitmap
    if (bmp != null) {
        Image(bmp.asImageBitmap(), null, mod, contentScale = ContentScale.Crop)
    } else {
        Box(mod.background(MaterialTheme.colorScheme.primaryContainer))
    }
}
