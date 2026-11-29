package app.shamelaepub.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.shamelaepub.catalog.CatalogBook
import app.shamelaepub.catalog.CatalogStore
import app.shamelaepub.library.LibraryEntry
import app.shamelaepub.util.ArabicFormat.ar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Find a book by title or author in the saved list of shamela.ws books, then convert it. */
@Composable
fun SearchScreen(
    catalog: CatalogStore,
    queryState: MutableState<String>,
    entries: List<LibraryEntry>,
    onPick: (bookId: Int) -> Unit,
    onConvertNow: (bookId: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(Unit) { catalog.ensure() }
    val state by catalog.state.collectAsStateWithLifecycle()
    var query by queryState
    var category by rememberSaveable { mutableStateOf<Int?>(null) }
    val index = state.index
    val inLibrary = remember(entries) { entries.map { it.bookId }.toSet() }
    val focus = LocalFocusManager.current

    // Debounced search off the main thread (8k titles is quick, but typing should never stutter).
    val results by produceState<List<CatalogBook>?>(null, index, query, category) {
        if (index == null) return@produceState
        delay(150)
        value = withContext(Dispatchers.Default) { index.search(query, category) }
    }

    Column(modifier.fillMaxSize()) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "البحث عن كتاب",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { catalog.ensure(force = true) }, enabled = state.loading == null) {
                    Icon(Icons.Outlined.Refresh, "تحديث فهرس الكتب")
                }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("اسم الكتاب أو المؤلف") },
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                trailingIcon = {
                    if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Outlined.Clear, "مسح") }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                modifier = Modifier.fillMaxWidth(),
            )
            state.loading?.let { (done, total) ->
                LinearProgressIndicator(
                    progress = { if (total > 0) done.toFloat() / total else 0f },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    if (total > 0) "جارٍ تحميل فهرس الكتب… ${ar(done)} / ${ar(total)} قسمًا" else "جارٍ تحميل فهرس الكتب…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            state.error?.let { msg ->
                Text(msg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        }

        if (index == null) {
            Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                if (state.loading == null && state.error != null) {
                    Button(onClick = { catalog.ensure(force = true) }) { Text("إعادة المحاولة") }
                } else {
                    Text(
                        "يُحمَّل فهرس الكتب مرة واحدة ثم يعمل البحث دون إنترنت.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            return@Column
        }

        val categoryListState = rememberLazyListState()
        LazyRow(
            state = categoryListState,
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                FilterChip(selected = category == null, onClick = { category = null }, label = { Text("كل الأقسام") })
            }
            items(index.data.categories, key = { it.id }) { c ->
                FilterChip(
                    selected = category == c.id,
                    onClick = { category = if (category == c.id) null else c.id },
                    label = { Text(c.name) },
                )
            }
        }

        val list = results
        val listState = rememberLazyListState()
        LaunchedEffect(query, category) { listState.scrollToItem(0) }
        when {
            list == null -> Unit
            query.isBlank() && category == null -> Hint(
                "اكتب جزءًا من اسم الكتاب أو المؤلف، أو اختر قسمًا لتصفح كتبه.\n" +
                    "في الفهرس ${ar(index.size)} كتاب.",
            )
            list.isEmpty() -> Hint("لا توجد كتب بهذا الاسم.")
            else -> LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 16.dp)) {
                items(list, key = { it.id }) { book ->
                    ResultRow(
                        book = book,
                        categoryName = if (category == null) index.categoryNames[book.category] else null,
                        inLibrary = book.id in inLibrary,
                        onClick = { focus.clearFocus(); onPick(book.id) },
                        onConvert = { focus.clearFocus(); onConvertNow(book.id) },
                    )
                    HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(
        text,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
    )
}

@Composable
private fun ResultRow(
    book: CatalogBook,
    categoryName: String?,
    inLibrary: Boolean,
    onClick: () -> Unit,
    onConvert: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 20.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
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
        if (inLibrary) {
            Icon(
                Icons.Outlined.CheckCircle,
                "في المكتبة",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
        IconButton(onClick = onConvert) { Icon(Icons.Outlined.Download, "تحويل الآن") }
    }
}
