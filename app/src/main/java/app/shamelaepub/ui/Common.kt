package app.shamelaepub.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.shamelaepub.library.ConvertOptions

fun toast(context: Context, text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

/** Start another app's activity, or say [otherwise] when nothing on the device can handle it. */
fun launch(context: Context, intent: Intent, otherwise: String) {
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        toast(context, otherwise)
    }
}

/** The four download options. Used for the defaults (settings) and for one book (its sheet). */
@Composable
fun DownloadOptions(options: ConvertOptions, onChange: ((ConvertOptions) -> ConvertOptions) -> Unit) {
    Column {
        OptionRow(
            "إظهار أرقام الصفحات",
            "رقم الجزء والصفحة المطبوعة بعد كل صفحة، للعزو والتوثيق.",
            options.pageMarkers,
        ) { v -> onChange { it.copy(pageMarkers = v) } }
        OptionRow(
            "حذف التشكيل",
            "تقليب أسرع على كيندل في الكتب المشكولة بالكامل.",
            options.noTashkeel,
        ) { v -> onChange { it.copy(noTashkeel = v) } }
        OptionRow(
            "ملف مستقل لكل مجلد",
            "للكتب متعددة المجلدات؛ الملفات الأصغر أخف على كيندل.",
            options.splitVolumes,
        ) { v -> onChange { it.copy(splitVolumes = v) } }
        OptionRow(
            "شاشة جديدة بعد الحواشي",
            "تبدأ الصفحة التالية على شاشة جديدة بعد كل صفحة لها حواشٍ، كما في الكتاب الورقي.",
            options.breakAfterNotes,
        ) { v -> onChange { it.copy(breakAfterNotes = v) } }
    }
}

fun optionsSummary(o: ConvertOptions): String = buildList {
    add(if (o.pageMarkers) "بأرقام الصفحات" else "بلا أرقام صفحات")
    if (o.noTashkeel) add("بلا تشكيل")
    if (o.splitVolumes) add("ملف لكل مجلد")
    if (o.breakAfterNotes) add("شاشة جديدة بعد الحواشي")
}.joinToString("، ")

@Composable
private fun OptionRow(title: String, hint: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(checked, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

/** A whole-screen message: an icon, what is going on, and optionally what to do about it. */
@Composable
fun EmptyState(icon: ImageVector, title: String, text: String, action: (@Composable () -> Unit)? = null) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        action?.invoke()
    }
}
