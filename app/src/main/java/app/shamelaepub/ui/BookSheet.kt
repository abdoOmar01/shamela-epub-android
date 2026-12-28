package app.shamelaepub.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.shamelaepub.library.ConvertOptions
import app.shamelaepub.library.LibraryEntry

/** Everything about one book: what it is, how to download it, and what to do with it once it is here. */
@Composable
fun BookSheet(
    title: String,
    author: String,
    section: String?,
    /** The book in the library, if it was downloaded before. */
    entry: LibraryEntry?,
    pending: Boolean,
    defaults: ConvertOptions,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onShowInLibrary: () -> Unit,
    onDownload: (options: ConvertOptions, fresh: Boolean) -> Unit,
) {
    // Changes here are for this book only; the defaults are in the settings.
    var changed by remember { mutableStateOf<ConvertOptions?>(null) }
    val options = changed ?: entry?.options ?: defaults
    var showOptions by rememberSaveable { mutableStateOf(false) }

    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (author.isNotBlank()) Text(author, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (section != null) {
                Text(section, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
        }

        if (entry != null) {
            Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (entry.files.size == 1) {
                    Button(onClick = onOpen, modifier = Modifier.weight(1f)) { Text("فتح") }
                } else {
                    Button(onClick = onShowInLibrary, modifier = Modifier.weight(1f)) { Text("عرض الأجزاء") }
                }
                OutlinedButton(onClick = onShare, modifier = Modifier.weight(1f)) { Text("مشاركة") }
            }
            HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.outlineVariant)
        }

        Column {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { showOptions = !showOptions }
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("خيارات التنزيل", fontWeight = FontWeight.SemiBold)
                    Text(
                        optionsSummary(options),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(if (showOptions) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, if (showOptions) "إخفاء" else "عرض")
            }
            AnimatedVisibility(showOptions) {
                DownloadOptions(options) { change -> changed = change(options) }
            }
        }

        Column(Modifier.padding(horizontal = 20.dp)) {
            val content: @Composable () -> Unit = {
                Icon(Icons.Outlined.Download, null, Modifier.padding(end = 8.dp))
                Text(if (pending) "جارٍ التنزيل…" else if (entry != null) "إعادة التنزيل بهذه الخيارات" else "تنزيل")
            }
            if (entry == null) {
                Button({ onDownload(options, false) }, Modifier.fillMaxWidth(), enabled = !pending) { content() }
            } else {
                OutlinedButton({ onDownload(options, false) }, Modifier.fillMaxWidth(), enabled = !pending) { content() }
                TextButton({ onDownload(options, true) }, Modifier.fillMaxWidth(), enabled = !pending) {
                    Text("تنزيل أحدث نسخة من الموقع")
                }
            }
        }
    }
}
