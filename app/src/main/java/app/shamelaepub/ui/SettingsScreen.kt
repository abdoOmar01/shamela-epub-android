package app.shamelaepub.ui

import android.content.Intent
import android.os.Build
import android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS
import android.provider.Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import app.shamelaepub.R
import app.shamelaepub.catalog.CatalogStore
import app.shamelaepub.library.ConvertOptions
import app.shamelaepub.util.ArabicFormat
import app.shamelaepub.util.ArabicFormat.ar
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen(
    options: ConvertOptions,
    onOptions: ((ConvertOptions) -> ConvertOptions) -> Unit,
    catalog: CatalogStore.State,
    onReloadCatalog: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    Column(modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "رجوع") }
            Text("الإعدادات", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Heading("خيارات التنزيل المعتادة")
            DownloadOptions(options, onOptions)

            Section("قائمة الكتب") {
                val data = catalog.index?.data
                if (data != null) {
                    val date = DateFormat.getDateInstance(DateFormat.LONG, Locale.forLanguageTag("ar")).format(Date(data.fetchedAt))
                    Muted("${ArabicFormat.count(data.books.size, ArabicFormat.BOOK)}. آخر تحديث: ${ar(date)}. تُحدَّث تلقائيًا كل أسبوع.")
                }
                catalog.loading?.let { (done, total) ->
                    LinearProgressIndicator({ if (total > 0) done.toFloat() / total else 0f }, Modifier.fillMaxWidth())
                }
                if (catalog.loading == null) catalog.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                OutlinedButton(onClick = onReloadCatalog, enabled = catalog.loading == null) {
                    Text(if (catalog.loading == null) "تحديث الآن" else "جارٍ التحديث…")
                }
            }

            Section("إرسال الكتب إلى كيندل") {
                Muted("١. اضغط «مشاركة» على الكتاب واختر تطبيق Kindle، فيصل إلى مكتبتك مباشرة.")
                Muted("٢. أو احفظ نسخة من الكتاب وارفعها في موقع Send to Kindle (حتى ٢٠٠ ميغابايت).")
                Muted("إن كان التقليب بطيئًا في كتاب كبير، فجرّب «حذف التشكيل» و«ملف مستقل لكل مجلد».")
                OutlinedButton(onClick = {
                    launch(
                        context,
                        Intent(Intent.ACTION_VIEW, "https://www.amazon.com/sendtokindle".toUri()),
                        "لا يوجد متصفح على هذا الجهاز.",
                    )
                }) { Text("فتح موقع Send to Kindle") }
            }

            Section("فتح روابط المكتبة الشاملة هنا") {
                Muted("شارك رابط أي كتاب من المتصفح إلى هذا التطبيق فيبدأ تنزيله. ولفتح الروابط هنا مباشرة، أضف shamela.ws من إعدادات الروابط.")
                OutlinedButton(onClick = {
                    val action = if (Build.VERSION.SDK_INT >= 31) ACTION_APP_OPEN_BY_DEFAULT_SETTINGS else ACTION_APPLICATION_DETAILS_SETTINGS
                    launch(context, Intent(action, "package:${context.packageName}".toUri()), "تعذر فتح الإعدادات.")
                }) { Text("إعدادات الروابط") }
            }

            Section("عن التطبيق") {
                val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
                Muted("${stringResource(R.string.app_name)} ${ar(version)}")
                Muted("الكتب من موقع المكتبة الشاملة (shamela.ws). هذا التطبيق مستقل ولا يتبع الموقع.")
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun Heading(text: String) = Text(
    text,
    style = MaterialTheme.typography.titleSmall,
    fontWeight = FontWeight.Bold,
    color = MaterialTheme.colorScheme.primary,
    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
)

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
    Heading(title)
    Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

@Composable
private fun Muted(text: String) = Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
