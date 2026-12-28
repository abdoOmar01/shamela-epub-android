package app.shamelaepub.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.shamelaepub.R
import app.shamelaepub.catalog.CatalogBook
import app.shamelaepub.catalog.CatalogStore
import app.shamelaepub.catalog.SearchIndex
import app.shamelaepub.engine.ConversionState
import app.shamelaepub.library.LibraryEntry
import app.shamelaepub.util.ArabicFormat
import app.shamelaepub.util.ArabicFormat.ar
import app.shamelaepub.util.UrlParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A finished search, with the question it answers. */
private class Results(val key: String, val books: List<CatalogBook>)

/** The home screen: find a book by name, author, section or link. */
@Composable
fun SearchScreen(
    ui: UiState,
    catalog: CatalogStore.State,
    entries: List<LibraryEntry>,
    downloads: ConversionState,
    onReloadCatalog: () -> Unit,
    onPick: (bookId: Int) -> Unit,
    onDownload: (bookId: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var query by ui.query
    var category by ui.category
    val index = catalog.index
    val inLibrary = remember(entries) { entries.map { it.bookId }.toSet() }
    val focus = LocalFocusManager.current
    val linked = remember(query, index) {
        UrlParser.parseBookId(query)?.let { index?.book(it) ?: CatalogBook(it, "كتاب رقم ${ar(it)}") }
    }

    // Debounced search off the main thread (8k titles is quick, but typing should never stutter).
    val results by produceState<Results?>(null, index, query, category) {
        if (index == null) return@produceState
        if (value != null) delay(150)
        value = withContext(Dispatchers.Default) { Results("$category|$query", index.search(query, category)) }
    }

    Column(modifier.fillMaxSize()) {
        Row(
            Modifier.padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { focus.clearFocus(); ui.settings.value = true }) { Icon(Icons.Outlined.Settings, "الإعدادات") }
        }
        SearchField(
            query = query,
            onChange = { query = it },
            onSubmit = { focus.clearFocus(); linked?.let { onPick(it.id) } },
        )
        CatalogStatus(catalog)

        if (index != null) CategoryChips(index, category) { category = it }

        val listState = rememberLazyListState()
        val shown = results
        // Start at the top for a new question, but keep the place when coming back to the same one.
        var shownKey by rememberSaveable { mutableStateOf<String?>(null) }
        LaunchedEffect(shown?.key) {
            val key = shown?.key ?: return@LaunchedEffect
            if (shownKey != null && shownKey != key) listState.scrollToItem(0)
            shownKey = key
        }

        when {
            linked == null && UrlParser.looksLikeLink(query) -> EmptyState(
                Icons.Outlined.LinkOff, "هذا ليس رابط كتاب", "الرابط الصحيح مثل: shamela.ws/book/9942",
            )
            index == null && linked == null -> when {
                catalog.error != null && catalog.loading == null -> EmptyState(
                    Icons.Outlined.CloudOff, "لم تُنزَّل قائمة الكتب", catalog.error,
                ) { Button(onClick = onReloadCatalog) { Text("إعادة المحاولة") } }
                else -> EmptyState(
                    Icons.AutoMirrored.Outlined.MenuBook,
                    "جارٍ تجهيز قائمة الكتب",
                    "تُنزَّل القائمة مرة واحدة، ثم يعمل البحث دون إنترنت.",
                )
            }
            linked == null && shown == null -> Unit // the first search takes a moment
            linked == null && query.isBlank() && category == null -> EmptyState(
                Icons.Outlined.Search,
                "ابحث في ${ArabicFormat.count(index?.size ?: 0, ArabicFormat.BOOK)}",
                "اكتب اسم كتاب أو مؤلف، أو اختر قسمًا لتصفحه، أو الصق رابطًا من المكتبة الشاملة.",
            )
            else -> {
                val books = listOfNotNull(linked) + shown?.books.orEmpty().filter { it.id != linked?.id }
                if (books.isEmpty()) {
                    EmptyState(Icons.Outlined.SearchOff, "لا توجد نتائج", "جرّب كلمات أقل أو جزءًا من الاسم.") {
                        if (category != null) Button(onClick = { category = null }) { Text("البحث في كل الأقسام") }
                    }
                } else {
                    LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 16.dp)) {
                        items(books, key = { it.id }) { book ->
                            ResultRow(
                                book = book,
                                categoryName = if (category == null) index?.categoryNames?.get(book.category) else null,
                                inLibrary = book.id in inLibrary,
                                pending = downloads.isPending(book.id),
                                onClick = { focus.clearFocus(); onPick(book.id) },
                                onDownload = { focus.clearFocus(); onDownload(book.id) },
                            )
                            HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchField(query: String, onChange: (String) -> Unit, onSubmit: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    OutlinedTextField(
        value = query,
        onValueChange = onChange,
        placeholder = { Text("اسم الكتاب أو المؤلف أو الرابط", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(Icons.Outlined.Search, null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onChange("") }) { Icon(Icons.Outlined.Clear, "مسح") }
            } else {
                IconButton(onClick = {
                    scope.launch {
                        clipboard.getClipEntry()?.clipData?.takeIf { it.itemCount > 0 }
                            ?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()?.take(500)
                            ?.let { onChange(it.replace('\n', ' ')) }
                    }
                }) { Icon(Icons.Outlined.ContentPaste, "لصق") }
            }
        },
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        // A link reads left to right even here.
        textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.ContentOrRtl),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
    )
}

/** Progress of the book list download, or a quiet note when refreshing an existing list failed. */
@Composable
private fun CatalogStatus(catalog: CatalogStore.State) {
    val loading = catalog.loading
    val note = when {
        loading != null && loading.second > 0 -> "جارٍ تنزيل قائمة الكتب… ${ar(loading.first)} من ${ar(loading.second)} قسمًا"
        loading != null -> "جارٍ تنزيل قائمة الكتب…"
        catalog.error != null && catalog.index != null -> "تعذر تحديث قائمة الكتب؛ البحث يعمل بالقائمة المحفوظة."
        else -> return
    }
    Column(
        Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (loading != null) {
            val (done, total) = loading
            LinearProgressIndicator({ if (total > 0) done.toFloat() / total else 0f }, Modifier.fillMaxWidth())
        }
        Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun CategoryChips(index: SearchIndex, selected: Int?, onSelect: (Int?) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { FilterChip(selected = selected == null, onClick = { onSelect(null) }, label = { Text("الكل") }) }
        items(index.data.categories, key = { it.id }) { c ->
            FilterChip(
                selected = selected == c.id,
                onClick = { onSelect(if (selected == c.id) null else c.id) },
                label = { Text(c.name) },
            )
        }
    }
}

@Composable
private fun ResultRow(
    book: CatalogBook,
    categoryName: String?,
    inLibrary: Boolean,
    pending: Boolean,
    onClick: () -> Unit,
    onDownload: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(book.title, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val sub = listOfNotNull(book.author.ifBlank { null }, categoryName).joinToString(" · ")
            if (sub.isNotEmpty()) {
                Text(
                    sub,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        // All three take the same 48dp, so titles line up.
        when {
            pending -> CircularProgressIndicator(Modifier.padding(14.dp).size(20.dp), strokeWidth = 2.dp)
            inLibrary -> Icon(
                Icons.Outlined.CheckCircle, "في مكتبتك", Modifier.padding(12.dp), tint = MaterialTheme.colorScheme.primary,
            )
            else -> IconButton(onClick = onDownload) { Icon(Icons.Outlined.Download, "تنزيل ${book.title}") }
        }
    }
}
