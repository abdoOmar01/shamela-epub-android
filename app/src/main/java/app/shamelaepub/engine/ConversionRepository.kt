package app.shamelaepub.engine

import app.shamelaepub.library.ConvertOptions
import app.shamelaepub.library.LibraryEntry
import app.shamelaepub.util.ArabicFormat.ar
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class ConversionJob(val bookId: Int, val options: ConvertOptions, val fresh: Boolean = false)

sealed interface ConversionState {
    data object Idle : ConversionState

    data class Running(
        val job: ConversionJob,
        val phase: String = "info",
        val done: Int = 0,
        val total: Int = 0,
        val queued: Int = 0,
    ) : ConversionState {
        /** Same bands as the web UI: info 1%, TOC 2–8%, pages 8–95%, building 97%. Null = indeterminate. */
        val fraction: Float?
            get() = when (phase) {
                "info" -> 0.01f
                "toc" -> 0.02f + 0.06f * (if (total > 0) done.toFloat() / total else 0f)
                "pages" -> if (total > 0) 0.08f + 0.87f * done / total else null
                "build" -> 0.97f
                else -> null
            }

        val text: String
            get() = when (phase) {
                "info" -> "جارٍ قراءة بيانات الكتاب…"
                "toc" -> "جارٍ تحميل الفهرس… ${ar(done)} / ${ar(total)}"
                "pages" -> if (total > 0) "جارٍ تحميل الصفحات… ${ar(done)} / ${ar(total)}" else "جارٍ تحميل الصفحات… ${ar(done)}"
                "build" -> "جارٍ إنشاء ملف EPUB…"
                "wait" -> "جارٍ التحضير…"
                else -> ""
            }
    }

    /** `source`: network | resumed | saved | memory — where the book's pages came from. */
    data class Done(val entry: LibraryEntry, val source: String, val splitRequested: Boolean) : ConversionState {
        val text: String
            get() = when {
                entry.files.size > 1 -> "تم. ${ar(entry.files.size)} ملفات محفوظة في المكتبة."
                splitRequested && entry.volumes < 2 -> "تم. الكتاب مجلد واحد، فأُنشئ ملف واحد."
                else -> "تم. الملف محفوظ في المكتبة."
            }
        val fromSavedCopy get() = source == "saved" || source == "memory"
    }

    data class Failed(val job: ConversionJob, val code: String, val detail: String) : ConversionState {
        val text: String
            get() = when (code) {
                "not_found" -> "لم يُعثر على هذا الكتاب في المكتبة الشاملة. تحقق من الرابط."
                "no_pages" -> "لم يُعثر على صفحات لهذا الكتاب."
                "offline" -> "تعذر الاتصال. تحقق من اتصالك بالإنترنت ثم أعد المحاولة؛ سيُستكمل التنزيل من حيث توقف."
                "unreachable" -> "تعذر الوصول إلى المكتبة الشاملة الآن. أعد المحاولة بعد قليل؛ سيُستكمل التنزيل من حيث توقف."
                "storage" -> "تعذر حفظ الملف على الجهاز: $detail"
                "engine" -> "تعذر تشغيل محرك التحويل: $detail"
                else -> "حدث خطأ غير متوقع: $detail"
            }
    }
}

/** Shared state between ConversionService (writer) and the UI / notification (readers). */
object ConversionRepository {
    private val _state = MutableStateFlow<ConversionState>(ConversionState.Idle)
    val state: StateFlow<ConversionState> = _state.asStateFlow()

    fun set(s: ConversionState) {
        _state.value = s
    }

    fun progress(phase: String, done: Int, total: Int) = _state.update {
        if (it is ConversionState.Running) it.copy(phase = phase, done = done, total = total) else it
    }

    fun queued(n: Int) = _state.update {
        if (it is ConversionState.Running) it.copy(queued = n) else it
    }

    /** Dismiss a finished / failed result. */
    fun clear() = _state.update { if (it is ConversionState.Running) it else ConversionState.Idle }
}
