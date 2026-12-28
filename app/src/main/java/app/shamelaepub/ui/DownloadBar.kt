package app.shamelaepub.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.shamelaepub.engine.ConversionJob
import app.shamelaepub.engine.ConversionState
import app.shamelaepub.engine.Failure
import app.shamelaepub.engine.Running
import app.shamelaepub.util.ArabicFormat
import app.shamelaepub.util.ArabicFormat.ar

/** Sits above the tabs while something is downloading, or after a download failed. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadBar(
    state: ConversionState,
    onCancel: (ConversionJob) -> Unit,
    onRetry: (ConversionJob) -> Unit,
    onDismiss: (Failure) -> Unit,
) {
    var showQueue by rememberSaveable { mutableStateOf(false) }
    val failure = state.failures.lastOrNull()
    val current = state.current
    Column {
        if (failure != null) FailureRow(failure, state.failures.size - 1, onRetry, onDismiss)
        if (current != null) {
            Surface(color = MaterialTheme.colorScheme.primaryContainer) {
                CurrentRow(
                    current,
                    state.waiting.size,
                    onCancel,
                    if (state.waiting.isEmpty()) Modifier else Modifier.clickable(onClickLabel = "عرض قائمة الانتظار") { showQueue = true },
                )
            }
        }
    }
    if (showQueue && state.waiting.isNotEmpty()) {
        ModalBottomSheet(onDismissRequest = { showQueue = false }) {
            QueueList(state.waiting, onCancel)
        }
    }
}

@Composable
private fun CurrentRow(r: Running, waiting: Int, onCancel: (ConversionJob) -> Unit, modifier: Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    r.job.displayTitle,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                r.fraction?.let { Text("${ar((it * 100).toInt())}٪", style = MaterialTheme.typography.labelLarge) }
            }
            val bar = Modifier.fillMaxWidth()
            val track = MaterialTheme.colorScheme.surface
            val f = r.fraction
            if (f != null) LinearProgressIndicator({ f }, bar, trackColor = track) else LinearProgressIndicator(bar, trackColor = track)
            Text(
                if (waiting > 0) "${r.text} · في الانتظار: ${ArabicFormat.count(waiting, ArabicFormat.BOOK)}" else r.text,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = { onCancel(r.job) }, enabled = !r.cancelling) { Icon(Icons.Outlined.Close, "إلغاء التنزيل") }
    }
}

@Composable
private fun FailureRow(f: Failure, others: Int, onRetry: (ConversionJob) -> Unit, onDismiss: (Failure) -> Unit) {
    Surface(color = MaterialTheme.colorScheme.errorContainer) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "لم يكتمل تنزيل «${f.job.displayTitle}»",
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(f.text, style = MaterialTheme.typography.bodySmall)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (f.retryable) {
                        TextButton(
                            onClick = { onRetry(f.job) },
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onErrorContainer),
                            contentPadding = PaddingValues(end = 12.dp),
                        ) { Text("إعادة المحاولة", fontWeight = FontWeight.Bold) }
                    }
                    if (others > 0) {
                        Text("و${ArabicFormat.count(others, ArabicFormat.BOOK)} أيضًا", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            IconButton(onClick = { onDismiss(f) }) { Icon(Icons.Outlined.Close, "إخفاء") }
        }
    }
}

@Composable
private fun QueueList(waiting: List<ConversionJob>, onCancel: (ConversionJob) -> Unit) {
    Column(Modifier.padding(bottom = 24.dp)) {
        Text(
            "في الانتظار",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )
        waiting.forEach { job ->
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(job.displayTitle, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                IconButton(onClick = { onCancel(job) }) { Icon(Icons.Outlined.Close, "إزالة من الانتظار") }
            }
        }
    }
}
