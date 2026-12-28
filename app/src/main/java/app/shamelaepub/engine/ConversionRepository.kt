package app.shamelaepub.engine

import app.shamelaepub.library.ConvertOptions
import app.shamelaepub.library.LibraryEntry
import app.shamelaepub.util.ArabicFormat
import app.shamelaepub.util.ArabicFormat.ar
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** One book to download. [title] is only for display and may be unknown until the book's page is read. */
data class ConversionJob(
    val bookId: Int,
    val options: ConvertOptions,
    val fresh: Boolean = false,
    val title: String = "",
) {
    val displayTitle get() = title.ifBlank { "كتاب رقم ${ar(bookId)}" }

    fun sameWork(o: ConversionJob) = bookId == o.bookId && options == o.options && fresh == o.fresh
}

/** The book being worked on. */
data class Running(
    val job: ConversionJob,
    val phase: String = "info",
    val done: Int = 0,
    val total: Int = 0,
    /** Cancel was requested; the engine has yet to stop. */
    val cancelling: Boolean = false,
) {
    /** Same bands as the web UI: info 1%, TOC 2–8%, pages 8–95%, building 97%. Null = indeterminate. */
    val fraction: Float?
        get() = when {
            cancelling -> null
            phase == "info" -> 0.01f
            phase == "toc" -> 0.02f + 0.06f * (if (total > 0) done.toFloat() / total else 0f)
            phase == "pages" -> if (total > 0) 0.08f + 0.87f * done / total else null
            phase == "build" -> 0.97f
            else -> null
        }

    val text: String
        get() = when {
            cancelling -> "جارٍ الإلغاء…"
            phase == "info" -> "جارٍ قراءة بيانات الكتاب…"
            phase == "toc" -> "جارٍ تنزيل الفهرس… ${ar(done)} من ${ar(total)}"
            phase == "pages" && total > 0 -> "جارٍ تنزيل الصفحات… ${ar(done)} من ${ar(total)}"
            phase == "pages" -> "جارٍ تنزيل الصفحات… ${ar(done)}"
            phase == "build" -> "جارٍ إنشاء ملف الكتاب…"
            else -> "جارٍ التحضير…"
        }
}

data class Failure(val job: ConversionJob, val code: String, val detail: String = "") {
    /** Whether trying again could help. */
    val retryable get() = code != "not_found" && code != "no_pages"

    val text: String
        get() = when (code) {
            "not_found" -> "لم يُعثر على هذا الكتاب في المكتبة الشاملة. تحقق من الرابط."
            "no_pages" -> "لم يُعثر على صفحات لهذا الكتاب."
            "offline" -> "لا يوجد اتصال بالإنترنت. أعد المحاولة عند عودته؛ سيُستكمل التنزيل من حيث توقف."
            "unreachable" -> "تعذر الوصول إلى المكتبة الشاملة الآن. أعد المحاولة بعد قليل؛ سيُستكمل التنزيل من حيث توقف."
            "storage" -> "تعذر حفظ الكتاب على الجهاز. تأكد من وجود مساحة كافية."
            "engine" -> "توقفت أداة إنشاء الكتب فجأة. أعد المحاولة، وإن تكرر ذلك فحدّث «Android System WebView» من متجر Play."
            "time_limit" -> "أوقف النظام التنزيل في الخلفية لطول مدته. افتح التطبيق وأعد المحاولة؛ سيُستكمل من حيث توقف."
            "interrupted" -> "توقف التنزيل قبل اكتماله. أعد المحاولة؛ سيُستكمل من حيث توقف."
            else -> "حدث خطأ غير متوقع" + if (detail.isNotBlank()) ": $detail" else "."
        }
}

/** `source`: network | resumed | saved | memory — where the book's pages came from. */
data class Finished(val entry: LibraryEntry, val source: String, val splitRequested: Boolean) {
    val text: String
        get() = when {
            entry.files.size > 1 -> "«${entry.title}» جاهز في مكتبتك (${ArabicFormat.count(entry.files.size, ArabicFormat.FILE)})."
            splitRequested && entry.volumes < 2 -> "«${entry.title}» جاهز. الكتاب مجلد واحد، فأُنشئ ملف واحد."
            else -> "«${entry.title}» جاهز في مكتبتك."
        }
}

data class ConversionState(
    val running: Running? = null,
    val queue: List<ConversionJob> = emptyList(),
    val failures: List<Failure> = emptyList(),
) {
    /** What to show as in progress: the running book, or the first queued one while the engine starts. */
    val current: Running? get() = running ?: queue.firstOrNull()?.let { Running(it, phase = "wait") }

    /** Books waiting behind [current]. */
    val waiting: List<ConversionJob> get() = if (running != null) queue else queue.drop(1)

    fun isPending(bookId: Int) = running?.job?.bookId == bookId || queue.any { it.bookId == bookId }
}

/**
 * The download queue and its results. The UI adds and cancels books; ConversionService
 * works through them one at a time. All changes are atomic, so any thread may call in.
 */
open class ConversionQueue {
    private val _state = MutableStateFlow(ConversionState())
    val state: StateFlow<ConversionState> = _state.asStateFlow()

    private val _finished = MutableSharedFlow<Finished>(extraBufferCapacity = 16)
    /** Books as they become ready (a one-time message for whoever is watching). */
    val finished: SharedFlow<Finished> = _finished.asSharedFlow()

    /** Add a book, unless the same work is already waiting or under way. */
    fun enqueue(job: ConversionJob) = _state.update { s ->
        val duplicate = s.queue.any { it.sameWork(job) } ||
            s.running?.let { it.job.sameWork(job) && !it.cancelling } == true
        s.copy(
            queue = if (duplicate) s.queue else s.queue + job,
            failures = s.failures.filterNot { it.job.bookId == job.bookId },
        )
    }

    /** Take the next book off the queue and mark it running; null when busy or empty. */
    fun startNext(): ConversionJob? {
        while (true) {
            val s = _state.value
            if (s.running != null) return null
            val job = s.queue.firstOrNull() ?: return null
            if (_state.compareAndSet(s, s.copy(running = Running(job), queue = s.queue.drop(1)))) return job
        }
    }

    fun progress(phase: String, done: Int, total: Int) = updateRunning { it.copy(phase = phase, done = done, total = total) }

    /** The book's real title, once its page has been read. */
    fun title(title: String) = updateRunning { if (title.isBlank()) it else it.copy(job = it.job.copy(title = title)) }

    /** A waiting book is dropped at once; the running one is marked, and the service stops it. */
    fun cancel(job: ConversionJob) = _state.update { s ->
        if (s.running?.job?.sameWork(job) == true) {
            s.copy(running = s.running.copy(cancelling = true))
        } else {
            s.copy(queue = s.queue.filterNot { it.sameWork(job) })
        }
    }

    fun cancelCurrent() {
        _state.value.current?.let { cancel(it.job) }
    }

    fun complete(result: Finished) {
        _state.update { it.copy(running = null) }
        _finished.tryEmit(result)
    }

    /** The running book stopped because the user cancelled it. */
    fun cancelled() = _state.update { it.copy(running = null) }

    /** Fail the running book, or the next one if none has started. Returns the failure. */
    fun fail(code: String, detail: String = ""): Failure? {
        val s = _state.value
        val job = s.running?.job ?: s.queue.firstOrNull() ?: return null
        val failure = Failure(job, code, detail)
        _state.update {
            it.copy(
                running = null,
                queue = if (s.running != null) it.queue else it.queue.filterNot { q -> q.sameWork(job) },
                failures = it.failures.filterNot { f -> f.job.bookId == job.bookId } + failure,
            )
        }
        return failure
    }

    /** Fail everything that is running or waiting. */
    fun failAll(code: String, detail: String = "") = _state.update { s ->
        val jobs = listOfNotNull(s.running?.takeUnless { it.cancelling }?.job) + s.queue
        val ids = jobs.map { it.bookId }.toSet()
        ConversionState(
            failures = s.failures.filterNot { it.job.bookId in ids } + jobs.map { Failure(it, code, detail) },
        )
    }

    fun dismiss(failure: Failure) = _state.update { it.copy(failures = it.failures - failure) }

    private fun updateRunning(change: (Running) -> Running) = _state.update { s ->
        s.running?.let { s.copy(running = change(it)) } ?: s
    }
}

/** The app's one queue, shared by ConversionService, the UI and the notification. */
object ConversionRepository : ConversionQueue()
