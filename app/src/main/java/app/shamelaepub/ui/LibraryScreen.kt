package app.shamelaepub.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.shamelaepub.catalog.ArabicSearch
import app.shamelaepub.library.LibraryEntry
import app.shamelaepub.library.LibraryStore
import app.shamelaepub.util.ArabicFormat
import app.shamelaepub.util.ArabicFormat.count
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** What can be done with a book's files. */
class FileActions(
    val open: (File) -> Unit,
    val share: (List<File>, String) -> Unit,
    val save: (File) -> Unit,
)

/** The filter appears once the library is too long to take in at a glance. */
private const val FILTER_FROM = 6

@Composable
fun LibraryScreen(
    /** Null while the library is still being read. */
    entries: List<LibraryEntry>?,
    library: LibraryStore,
    actions: FileActions,
    onDetails: (bookId: Int) -> Unit,
    onDelete: (LibraryEntry) -> Unit,
    onFindBooks: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var filter by rememberSaveable { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf<LibraryEntry?>(null) }
    Column(modifier.fillMaxSize()) {
        Text(
            "مكتبتي",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 8.dp),
        )
        if (entries == null) return@Column
        if (entries.isEmpty()) {
            EmptyState(
                Icons.AutoMirrored.Outlined.LibraryBooks,
                "مكتبتك فارغة",
                "ابحث عن كتاب ونزّله، وستجده هنا جاهزًا للقراءة أو الإرسال إلى كيندل.",
            ) { Button(onClick = onFindBooks) { Text("البحث عن كتاب") } }
            return@Column
        }
        val filterable = entries.size >= FILTER_FROM
        if (filterable) {
            OutlinedTextField(
                value = filter,
                onValueChange = { filter = it },
                placeholder = { Text("ابحث في مكتبتك") },
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                trailingIcon = {
                    if (filter.isNotEmpty()) IconButton(onClick = { filter = "" }) { Icon(Icons.Outlined.Clear, "مسح") }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            )
        }
        val shown = remember(entries, filter, filterable) {
            val words = ArabicSearch.normalize(filter).split(' ').filter { it.isNotEmpty() }
            if (!filterable || words.isEmpty()) entries
            else entries.filter { e -> ArabicSearch.normalize("${e.title} ${e.author}").let { t -> words.all { it in t } } }
        }
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (shown.isEmpty()) {
                item {
                    Text(
                        "لا يوجد كتاب بهذا الاسم في مكتبتك.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(4.dp),
                    )
                }
            }
            items(shown, key = { it.bookId }) { entry ->
                BookCard(entry, library, actions, { onDetails(entry.bookId) }, { confirmDelete = entry }, Modifier.animateItem())
            }
        }
    }
    confirmDelete?.let { entry ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("حذف الكتاب؟") },
            text = { Text("سيُحذف «${entry.title}» من مكتبتك. يمكنك تنزيله مرة أخرى متى شئت.") },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(entry)
                    confirmDelete = null
                }) { Text("حذف", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("إلغاء") } },
        )
    }
}

@Composable
private fun BookCard(
    entry: LibraryEntry,
    library: LibraryStore,
    actions: FileActions,
    onDetails: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val single = entry.files.singleOrNull()?.let { library.file(entry, it) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    val main: () -> Unit = { if (single != null) actions.open(single) else expanded = !expanded }
    Card(
        onClick = main,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Cover(entry.files.firstOrNull()?.let { library.cover(entry, it) }, entry.createdAt)
            Column(Modifier.weight(1f)) {
                Text(
                    entry.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val author = entry.shortAuthor.ifBlank { entry.author }
                if (author.isNotBlank()) {
                    Text(
                        author,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    listOfNotNull(
                        if (entry.files.size > 1) count(entry.files.size, ArabicFormat.PART) else null,
                        count(entry.files.sumOf { it.pages }, ArabicFormat.PAGE),
                        ArabicFormat.size(entry.files.sumOf { it.size }),
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalButton(onClick = main) {
                        Text(if (single != null) "فتح" else if (expanded) "إخفاء الأجزاء" else "عرض الأجزاء")
                    }
                    IconButton(onClick = { actions.share(library.files(entry), entry.title) }) { Icon(Icons.Outlined.Share, "مشاركة") }
                    BookMenu(single?.let { { actions.save(it) } }, onDetails, onDelete)
                }
            }
        }
        if (expanded) {
            entry.files.forEach { f ->
                val file = library.file(entry, f)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { actions.open(file) }
                        .padding(start = 16.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(f.label.ifBlank { entry.title }, fontWeight = FontWeight.Medium)
                        Text(
                            "${count(f.pages, ArabicFormat.PAGE)} · ${ArabicFormat.size(f.size)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { actions.share(listOf(file), "${entry.title} ${f.label}".trim()) }) {
                        Icon(Icons.Outlined.Share, "مشاركة ${f.label}")
                    }
                    IconButton(onClick = { actions.save(file) }) { Icon(Icons.Outlined.SaveAlt, "حفظ ${f.label} في…") }
                }
            }
        }
    }
}

@Composable
private fun BookMenu(onSave: (() -> Unit)?, onDetails: () -> Unit, onDelete: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Outlined.MoreVert, "المزيد") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (onSave != null) {
                DropdownMenuItem(
                    text = { Text("حفظ نسخة في…") },
                    leadingIcon = { Icon(Icons.Outlined.SaveAlt, null) },
                    onClick = { open = false; onSave() },
                )
            }
            DropdownMenuItem(
                text = { Text("إعادة التنزيل بخيارات أخرى") },
                leadingIcon = { Icon(Icons.Outlined.Refresh, null) },
                onClick = { open = false; onDetails() },
            )
            DropdownMenuItem(
                text = { Text("حذف") },
                leadingIcon = { Icon(Icons.Outlined.Delete, null) },
                onClick = { open = false; onDelete() },
            )
        }
    }
}

/** [version] changes when the book is downloaded again, so a new cover replaces the old one. */
@Composable
private fun Cover(file: File?, version: Long) {
    val bitmap by produceState<Bitmap?>(null, file, version) {
        value = file?.let {
            withContext(Dispatchers.IO) {
                // Covers are 1200×1600; this makes them 300×400.
                runCatching { BitmapFactory.decodeFile(it.path, BitmapFactory.Options().apply { inSampleSize = 4 }) }.getOrNull()
            }
        }
    }
    val mod = Modifier
        .size(width = 78.dp, height = 104.dp)
        .clip(RoundedCornerShape(6.dp))
    val bmp = bitmap
    if (bmp != null) {
        Image(remember(bmp) { bmp.asImageBitmap() }, null, mod, contentScale = ContentScale.Crop)
    } else {
        Box(mod.background(MaterialTheme.colorScheme.primaryContainer))
    }
}
