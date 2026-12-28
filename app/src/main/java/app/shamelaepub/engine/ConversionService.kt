package app.shamelaepub.engine

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import android.webkit.WebView
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import app.shamelaepub.ShamelaApp
import app.shamelaepub.library.LibraryEntry
import app.shamelaepub.library.LibraryFile
import app.shamelaepub.net.ShamelaProxy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Works through [ConversionRepository]'s queue in the foreground (so downloads survive the
 * screen turning off or the app being closed). Owns a headless WebView that runs engine.js;
 * books run one at a time.
 */
class ConversionService : LifecycleService(), EngineBridge.Listener {
    private val main = Handler(Looper.getMainLooper())
    private val library by lazy { (application as ShamelaApp).library }
    private val queue = ConversionRepository
    private val proxy = ShamelaProxy()
    private lateinit var bridge: EngineBridge
    private var webView: WebView? = null
    private var ready = false

    /** The engine has been told to convert and has not reported back yet. */
    internal var engineBusy = false
        private set
    private var staging: File? = null
    private var crashes = 0
    private var lastStartId = 0
    private var stopping = false
    private var wakeLock: PowerManager.WakeLock? = null
    private val readyTimeout = Runnable { if (!ready) engineFailed("engine did not start") }

    override fun onCreate() {
        super.onCreate()
        Notifications.createChannels(this)
        bridge = EngineBridge(this)
        createEngine()
        lifecycleScope.launch {
            // Everything that can call for action: a book added, finished or cancelled.
            queue.state.map { Triple(it.running?.job?.bookId, it.running?.cancelling, it.queue) }
                .distinctUntilChanged()
                .collect { pump() }
        }
        lifecycleScope.launch {
            queue.state.collect { s ->
                if (s.current != null && lastStartId != 0 && !stopping) Notifications.updateProgress(this@ConversionService, s)
                delay(500) // at most two notification updates per second
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        lastStartId = startId
        try {
            ServiceCompat.startForeground(
                this,
                Notifications.PROGRESS_ID,
                Notifications.progress(this, queue.state.value),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
            )
        } catch (e: IllegalStateException) {
            // ForegroundServiceStartNotAllowedException: today's background allowance is used up.
            Log.w(TAG, "could not run in the foreground", e)
            abandon("time_limit")
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_CANCEL) queue.cancelCurrent()
        pump()
        return START_NOT_STICKY
    }

    /** Do whatever the queue's state calls for: stop a cancelled book, start the next one, or finish. */
    private fun pump() {
        if (stopping) return
        val s = queue.state.value
        when {
            s.running != null -> if (s.running.cancelling && engineBusy) webView?.evaluateJavascript("engine.cancel();", null)
            s.queue.isEmpty() -> finish()
            webView == null -> createEngine() // the last one died
            ready -> queue.startNext()?.let(::start)
        }
    }

    private fun start(job: ConversionJob) {
        acquireWakeLock()
        lifecycleScope.launch {
            val dir = try {
                withContext(Dispatchers.IO) { library.stagingDir(job.bookId) }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                return@launch jobFailed("storage", e.message.orEmpty())
            }
            val running = queue.state.value.running
            val wv = webView
            if (running?.job != job || wv == null || !ready) {
                return@launch library.discard(dir) // the engine died meanwhile; engineFailed took over
            }
            staging = dir
            if (running.cancelling) return@launch jobCancelled()
            bridge.begin(dir)
            engineBusy = true
            val o = job.options
            val opts = """{"pageMarkers":${o.pageMarkers},"noTashkeel":${o.noTashkeel},"splitVolumes":${o.splitVolumes},"breakAfterNotes":${o.breakAfterNotes}}"""
            wv.evaluateJavascript("engine.convert(${job.bookId}, $opts, ${job.fresh});", null)
        }
    }

    // ---- EngineBridge.Listener (called on the JavaBridge thread) ----

    override fun onEngineReady() {
        main.post {
            ready = true
            main.removeCallbacks(readyTimeout)
            pump()
        }
    }

    override fun onJobDone(meta: BookMeta, files: List<LibraryFile>) {
        main.post {
            val running = queue.state.value.running
            val dir = staging
            if (!engineBusy || running == null || dir == null) return@post
            engineBusy = false
            crashes = 0
            val job = running.job
            val entry = LibraryEntry(
                bookId = job.bookId,
                title = meta.title.ifBlank { "كتاب ${job.bookId}" },
                author = meta.author,
                shortAuthor = meta.shortAuthor,
                volumes = meta.volumes,
                createdAt = System.currentTimeMillis(),
                options = job.options,
                files = files,
            )
            lifecycleScope.launch {
                // Building can't be interrupted, so a cancel pressed during it lands here.
                if (queue.state.value.running?.cancelling == true) return@launch jobCancelled()
                try {
                    withContext(Dispatchers.IO) { library.commit(dir, entry) }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    return@launch jobFailed("storage", e.message ?: e.toString())
                }
                staging = null
                releaseWakeLock()
                // The book is safely in the library: trouble announcing it must not hold up the queue.
                runCatching { Notifications.done(this@ConversionService, library, entry) }
                    .onFailure { Log.w(TAG, "could not announce ${entry.bookId}", it) }
                queue.complete(Finished(entry, meta.source, job.options.splitVolumes))
            }
        }
    }

    override fun onJobError(code: String, message: String) {
        main.post {
            val running = queue.state.value.running
            if (!engineBusy || running == null) return@post
            engineBusy = false
            crashes = 0
            if (code == "aborted" || running.cancelling) jobCancelled()
            else jobFailed(if (code == "unreachable" && !isOnline()) "offline" else code, message)
        }
    }

    // The state changes last in each of these: it is what sets off the next book (see pump).

    private fun jobCancelled() {
        dropStaging()
        releaseWakeLock()
        queue.cancelled()
    }

    private fun jobFailed(code: String, detail: String) {
        Log.w(TAG, "download of ${queue.state.value.running?.job?.bookId} failed: $code $detail")
        dropStaging()
        releaseWakeLock()
        queue.fail(code, detail)?.let { Notifications.failed(this, it) }
    }

    private fun dropStaging() {
        staging?.let(library::discard)
        staging = null
    }

    private fun isOnline() = getSystemService(ConnectivityManager::class.java)?.activeNetwork != null

    // ---- Engine ----

    @SuppressLint("SetJavaScriptEnabled")
    private fun createEngine() {
        ready = false
        engineBusy = false
        val wv = try {
            WebView(this)
        } catch (e: Exception) { // WebView is missing, disabled or being updated
            Log.e(TAG, "no WebView", e)
            crashes = MAX_CRASHES
            main.post { engineFailed(e.message ?: "no WebView") }
            return
        }
        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            blockNetworkImage = true
        }
        wv.webViewClient = EngineWebViewClient(this, proxy) { reason ->
            main.post { if (webView === wv) engineFailed(reason) }
        }
        wv.addJavascriptInterface(bridge, "AndroidBridge")
        // Never attached to a window: give it a size and keep its timers running.
        wv.layout(0, 0, 1, 1)
        wv.onResume()
        wv.resumeTimers()
        webView = wv
        wv.loadUrl(EngineWebViewClient.ENGINE_URL)
        main.removeCallbacks(readyTimeout)
        main.postDelayed(readyTimeout, 20_000)
    }

    private fun destroyEngine() {
        main.removeCallbacks(readyTimeout)
        ready = false
        engineBusy = false
        webView?.destroy()
        webView = null
    }

    /** The engine page failed to load or its renderer died: fail that book; pump() starts a new engine for the rest. */
    private fun engineFailed(reason: String) {
        if (stopping) return
        Log.e(TAG, "engine failure: $reason")
        crashes++
        destroyEngine()
        if (crashes >= MAX_CRASHES) return abandon("engine", reason)
        if (queue.state.value.running?.cancelling == true) jobCancelled() else jobFailed("engine", reason)
    }

    // ---- Stopping ----

    /** Nothing left to do. A start that is already on its way keeps the service alive. */
    private fun finish() {
        // Before the first onStartCommand there is no foreground notification yet; stopping now would crash.
        if (lastStartId == 0 || !stopSelfResult(lastStartId)) return
        stopping = true
        releaseWakeLock()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }

    /** Give up on the whole queue, leaving every book marked as failed rather than stuck. */
    private fun abandon(code: String, detail: String = "") {
        stopping = true
        dropStaging()
        releaseWakeLock()
        val before = queue.state.value.failures
        queue.failAll(code, detail)
        (queue.state.value.failures - before.toSet()).forEach { Notifications.failed(this, it) }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /** Android 15+ limits dataSync services to 6 hours a day. */
    override fun onTimeout(startId: Int, fgsType: Int) = abandon("time_limit")

    override fun onDestroy() {
        if (!stopping) abandon("interrupted")
        main.removeCallbacksAndMessages(null)
        destroyEngine()
        super.onDestroy()
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "shamelaepub:convert").apply {
            setReferenceCounted(false)
            acquire(4 * 60 * 60 * 1000L)
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
    }

    companion object {
        private const val TAG = "ConversionService"
        private const val MAX_CRASHES = 2
        const val ACTION_CANCEL = "app.shamelaepub.CANCEL"

        /** Add a book to the queue and make sure the service is running to work on it. */
        fun enqueue(context: Context, job: ConversionJob) {
            ConversionRepository.enqueue(job)
            try {
                ContextCompat.startForegroundService(context, Intent(context, ConversionService::class.java))
            } catch (e: IllegalStateException) {
                // The app went to the background before the service could start.
                Log.w(TAG, "could not start", e)
                if (ConversionRepository.state.value.running == null) ConversionRepository.failAll("interrupted")
            }
        }
    }
}
