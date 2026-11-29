package app.shamelaepub.engine

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Runs conversions in the foreground (so they survive the screen turning off or the
 * app being closed). Owns a headless WebView that runs engine.js; jobs run one at a time.
 */
class ConversionService : LifecycleService(), EngineBridge.Listener {
    private val main = Handler(Looper.getMainLooper())
    private val library by lazy { (application as ShamelaApp).library }
    private val proxy = ShamelaProxy()
    private lateinit var bridge: EngineBridge
    private var webView: WebView? = null
    private var ready = false
    private val queue = ArrayDeque<ConversionJob>()
    private var current: ConversionJob? = null
    private var staging: File? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private val readyTimeout = Runnable { if (!ready) engineFailed("engine did not start") }

    override fun onCreate() {
        super.onCreate()
        Notifications.createChannels(this)
        bridge = EngineBridge(this)
        createEngine()
        lifecycleScope.launch {
            ConversionRepository.state.collect { s ->
                if (s is ConversionState.Running) Notifications.updateProgress(this@ConversionService, s)
                delay(500) // at most two notification updates per second
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createEngine() {
        ready = false
        val wv = WebView(this)
        wv.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            blockNetworkImage = true
        }
        wv.webViewClient = EngineWebViewClient(this, proxy) { reason -> main.post { engineFailed(reason) } }
        wv.addJavascriptInterface(bridge, "AndroidBridge")
        // Never attached to a window: give it a size and keep its timers running.
        wv.layout(0, 0, 1, 1)
        wv.onResume()
        wv.resumeTimers()
        wv.loadUrl(EngineWebViewClient.ENGINE_URL)
        webView = wv
        main.removeCallbacks(readyTimeout)
        main.postDelayed(readyTimeout, 20_000)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        ServiceCompat.startForeground(
            this,
            Notifications.PROGRESS_ID,
            Notifications.progress(this, ConversionRepository.state.value as? ConversionState.Running),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
        )
        when (intent?.action) {
            ACTION_ENQUEUE -> {
                val job = intent.getStringExtra(EXTRA_JOB)?.let { json.decodeFromString<JobData>(it).toJob() }
                if (job != null && job != current && job !in queue) queue.addLast(job)
                if (current == null && queue.isNotEmpty()) {
                    ConversionRepository.set(ConversionState.Running(queue.first(), phase = "wait", queued = queue.size - 1))
                }
                ConversionRepository.queued(queue.size)
                startNext()
            }
            ACTION_CANCEL -> cancelAll()
            else -> if (current == null && queue.isEmpty()) finish()
        }
        return START_NOT_STICKY
    }

    private fun startNext() {
        if (current != null || !ready) return
        val job = queue.removeFirstOrNull() ?: return finish()
        current = job
        val dir = library.stagingDir(job.bookId)
        staging = dir
        bridge.begin(dir)
        acquireWakeLock()
        ConversionRepository.set(ConversionState.Running(job, queued = queue.size))
        val o = job.options
        val opts = """{"pageMarkers":${o.pageMarkers},"noTashkeel":${o.noTashkeel},"splitVolumes":${o.splitVolumes},"breakAfterNotes":${o.breakAfterNotes}}"""
        val call = if (job.fresh) {
            "engine.clearBook(${job.bookId}).then(() => engine.convert(${job.bookId}, $opts));"
        } else {
            "engine.convert(${job.bookId}, $opts);"
        }
        webView?.evaluateJavascript(call, null)
    }

    private fun cancelAll() {
        queue.clear()
        if (current != null) {
            webView?.evaluateJavascript("engine.cancel();", null) // ends in onJobError("aborted")
        } else {
            ConversionRepository.set(ConversionState.Idle)
            finish()
        }
    }

    // ---- EngineBridge.Listener (called on the JavaBridge thread) ----

    override fun onEngineReady() = main.post {
        ready = true
        main.removeCallbacks(readyTimeout)
        startNext()
    }.let { }

    override fun onJobDone(meta: BookMeta, files: List<LibraryFile>) = main.post {
        val job = current ?: return@post
        val dir = staging ?: return@post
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
        try {
            library.commit(dir, entry)
            ConversionRepository.set(ConversionState.Done(entry, meta.source, job.options.splitVolumes))
            Notifications.done(this, library, entry)
        } catch (e: Exception) {
            ConversionRepository.set(ConversionState.Failed(job, "storage", e.message ?: e.toString()))
        }
        jobFinished()
    }.let { }

    override fun onJobError(code: String, message: String) = main.post {
        val job = current ?: return@post
        staging?.deleteRecursively()
        if (code == "aborted") {
            ConversionRepository.set(ConversionState.Idle)
        } else {
            Log.w(TAG, "conversion of ${job.bookId} failed: $code $message")
            ConversionRepository.set(ConversionState.Failed(job, code, message))
            Notifications.failed(this, job, ConversionState.Failed(job, code, message).text)
        }
        jobFinished()
    }.let { }

    private fun jobFinished() {
        current = null
        staging = null
        releaseWakeLock()
        startNext()
    }

    /** The engine page failed to load or its renderer died: fail what's pending and rebuild it. */
    private fun engineFailed(reason: String) {
        Log.e(TAG, "engine failure: $reason")
        val job = current ?: queue.firstOrNull()
        if (job != null) ConversionRepository.set(ConversionState.Failed(job, "engine", reason))
        queue.clear()
        staging?.deleteRecursively()
        current = null
        staging = null
        webView?.destroy()
        webView = null
        createEngine()
        finish()
    }

    private fun finish() {
        if (current != null || queue.isNotEmpty()) return
        releaseWakeLock()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Android 15+ limits dataSync services to 6 hours a day.
        cancelAll()
        stopSelf()
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        releaseWakeLock()
        webView?.destroy()
        webView = null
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

    @kotlinx.serialization.Serializable
    private data class JobData(val bookId: Int, val options: app.shamelaepub.library.ConvertOptions, val fresh: Boolean) {
        fun toJob() = ConversionJob(bookId, options, fresh)
    }

    companion object {
        private const val TAG = "ConversionService"
        const val ACTION_ENQUEUE = "app.shamelaepub.ENQUEUE"
        const val ACTION_CANCEL = "app.shamelaepub.CANCEL"
        private const val EXTRA_JOB = "job"
        private val json = Json { ignoreUnknownKeys = true }

        fun enqueue(context: Context, job: ConversionJob) {
            val data = json.encodeToString(JobData(job.bookId, job.options, job.fresh))
            val intent = Intent(context, ConversionService::class.java)
                .setAction(ACTION_ENQUEUE)
                .putExtra(EXTRA_JOB, data)
            ContextCompat.startForegroundService(context, intent)
        }

        fun cancel(context: Context) {
            context.startService(Intent(context, ConversionService::class.java).setAction(ACTION_CANCEL))
        }
    }
}
