package app.shamelaepub.ui

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.shamelaepub.MainActivity
import app.shamelaepub.Settings
import app.shamelaepub.engine.ConversionRepository
import app.shamelaepub.engine.ConversionService
import app.shamelaepub.engine.ConversionState
import app.shamelaepub.library.ConvertOptions
import app.shamelaepub.library.LibraryStore
import app.shamelaepub.util.UrlParser
import kotlinx.coroutines.launch

@Composable
fun ConvertScreen(
    ui: UiState,
    library: LibraryStore,
    settings: Settings,
    actions: FileActions,
    onConvert: (bookId: Int, fresh: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by ConversionRepository.state.collectAsStateWithLifecycle()
    val options by settings.options.collectAsStateWithLifecycle(initialValue = ConvertOptions())
    val busy = state is ConversionState.Running
    var url by ui.url

    fun submit() {
        val id = UrlParser.parseBookId(url)
        if (id == null) {
            // Not a link: treat it as a book name and look it up.
            if (url.isNotBlank() && !url.contains("://") && !url.contains("shamela.ws")) {
                ui.searchQuery.value = url.trim()
                url = ""
                ui.tab.value = MainActivity.TAB_SEARCH
            } else {
                ui.inputError.value = MainActivity.INVALID_URL
            }
            return
        }
        ConversionRepository.clear()
        onConvert(id, false)
    }

    fun setOptions(o: ConvertOptions) = scope.launch { settings.save(o) }

    Column(
        modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("الشاملة ← EPUB", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            "الصق رابط كتاب من المكتبة الشاملة واحصل على ملف EPUB خفيف للهاتف وكيندل.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        val clipboard = LocalClipboard.current
        // URLs read left-to-right even in the RTL layout.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            OutlinedTextField(
                value = url,
                onValueChange = {
                    url = it
                    ui.inputError.value = null
                },
                label = { Text("رابط الكتاب أو اسمه", style = LocalTextDirectionRtl()) },
                placeholder = { Text("https://shamela.ws/book/9942") },
                singleLine = true,
                enabled = !busy,
                isError = ui.inputError.value != null,
                supportingText = ui.inputError.value?.let { msg -> { Text(msg, style = LocalTextDirectionRtl()) } },
                trailingIcon = {
                    IconButton(onClick = {
                        scope.launch {
                            clipboard.getClipEntry()?.clipData?.takeIf { it.itemCount > 0 }
                                ?.getItemAt(0)?.coerceToText(context)?.toString()?.let {
                                    url = it.trim()
                                    ui.inputError.value = null
                                }
                        }
                    }, enabled = !busy) { Icon(Icons.Outlined.ContentPaste, "لصق") }
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { if (!busy) submit() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Column {
            OptionRow(
                "إظهار أرقام الصفحات",
                "يضع رقم الجزء والصفحة المطبوعة بعد كل صفحة، للعزو والتوثيق.",
                options.pageMarkers, !busy,
            ) { setOptions(options.copy(pageMarkers = it)) }
            OptionRow(
                "حذف التشكيل",
                "يجعل تقليب الصفحات أسرع على كيندل في الكتب المشكولة بالكامل.",
                options.noTashkeel, !busy,
            ) { setOptions(options.copy(noTashkeel = it)) }
            OptionRow(
                "ملف مستقل لكل مجلد",
                "للكتب متعددة المجلدات؛ الملفات الأصغر أخف على كيندل.",
                options.splitVolumes, !busy,
            ) { setOptions(options.copy(splitVolumes = it)) }
            OptionRow(
                "صفحة جديدة بعد الحواشي",
                "تبدأ كل صفحة مطبوعة لها حواشٍ على شاشة جديدة، كما في الكتاب الورقي. يزيد عدد التقليبات.",
                options.breakAfterNotes, !busy,
            ) { setOptions(options.copy(breakAfterNotes = it)) }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = ::submit, enabled = !busy) { Text(if (busy) "جارٍ التحويل…" else "تحويل") }
            if (busy) OutlinedButton(onClick = { ConversionService.cancel(context) }) { Text("إلغاء") }
        }

        when (val s = state) {
            is ConversionState.Running -> {
                val f = s.fraction
                if (f != null) {
                    LinearProgressIndicator(progress = { f }, modifier = Modifier.fillMaxWidth())
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                Text(s.text)
                if (s.queued > 0) {
                    Text(
                        "في الانتظار بعده: ${app.shamelaepub.util.ArabicFormat.ar(s.queued)}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    "يمكنك مغادرة التطبيق؛ يستمر التحويل في الخلفية.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            is ConversionState.Failed -> Text(s.text, color = MaterialTheme.colorScheme.error)
            is ConversionState.Done -> {
                Text(s.text)
                Text(s.entry.displayTitle, fontWeight = FontWeight.SemiBold)
                BookFiles(s.entry, library, actions)
                if (s.fromSavedCopy) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "استُخدمت نسخة الكتاب المحفوظة على هذا الجهاز.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = {
                            ConversionRepository.clear()
                            onConvert(s.entry.bookId, true)
                        }) { Text("تنزيل من جديد") }
                    }
                }
            }
            ConversionState.Idle -> Unit
        }

        Spacer(Modifier.height(8.dp))
        KindleHelp()
    }
}

@Composable
private fun LocalTextDirectionRtl() = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Rtl)

@Composable
private fun OptionRow(title: String, hint: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Checkbox(checked = checked, onCheckedChange = onChange, enabled = enabled)
        Column(Modifier.padding(top = 12.dp)) {
            Text(title, fontWeight = FontWeight.Medium)
            Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun KindleHelp() {
    var open by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { open = !open }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("كيف أرسل الكتاب إلى كيندل؟", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null)
        }
        AnimatedVisibility(open) {
            val muted = MaterialTheme.colorScheme.onSurfaceVariant
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("١. اضغط «مشاركة» على الكتاب واختر تطبيق Kindle، فيرسله مباشرة إلى مكتبتك.", color = muted)
                Text("٢. أو ارفع الملف في موقع Send to Kindle (الحد الأقصى ٢٠٠ ميغابايت)، أو أرسله إلى بريد كيندل الخاص بك.", color = muted)
                TextButton(onClick = {
                    context.startActivity(Intent(Intent.ACTION_VIEW, "https://www.amazon.com/sendtokindle".toUri()))
                }) { Text("فتح Send to Kindle") }
                Text("إن كان تقليب الصفحات بطيئًا في كتاب كبير، جرّب «حذف التشكيل» و«ملف مستقل لكل مجلد».", color = muted)
                Spacer(Modifier.width(0.dp))
                Text(
                    "لفتح روابط shamela.ws بهذا التطبيق مباشرة: إعدادات التطبيق ← الفتح افتراضيًا ← أضف الرابط. " +
                        "أو شارك رابط الكتاب من المتصفح إلى هذا التطبيق.",
                    color = muted,
                )
            }
        }
    }
}
