package app.shamelaepub.catalog

import app.shamelaepub.net.ShamelaProxy
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

/** Downloads the book list from shamela.ws's public section pages. */
class CatalogFetcher(
    private val client: OkHttpClient = ShamelaProxy.defaultClient(),
    private val base: String = ShamelaProxy.BASE,
    private val backoffMs: Long = 500,
) {
    /** Home page → sections → each section's books (4 requests at a time, politely). */
    suspend fun download(onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }): CatalogData = coroutineScope {
        val categories = CatalogParser.categories(get(""))
        if (categories.isEmpty()) throw IllegalStateException("no sections found on shamela.ws")
        onProgress(0, categories.size)
        val done = AtomicInteger()
        val gate = Semaphore(CONCURRENCY)
        val lists = categories.map { c ->
            async {
                gate.withPermit {
                    CatalogParser.books(get("category/${c.id}"), c.id).also {
                        onProgress(done.incrementAndGet(), categories.size)
                    }
                }
            }
        }.awaitAll()
        val books = lists.flatten().distinctBy { it.id }
        if (books.isEmpty()) throw IllegalStateException("no books found on shamela.ws")
        CatalogData(System.currentTimeMillis(), categories, books)
    }

    private suspend fun get(path: String): String {
        var last: IOException? = null
        for (attempt in 0 until 3) {
            if (attempt > 0) delay(backoffMs shl attempt)
            val req = Request.Builder().url(base + path)
                .header("User-Agent", ShamelaProxy.USER_AGENT)
                .header("Accept", ShamelaProxy.ACCEPT)
                .build()
            val code = try {
                client.newCall(req).execute().use { res ->
                    if (res.isSuccessful) return res.body.string()
                    res.code
                }
            } catch (e: IOException) {
                last = e
                continue // network error: retry
            }
            last = IOException("shamela.ws responded $code")
            if (code < 500 && code != 429) break // not found etc.: retrying won't help
        }
        throw last ?: IOException("unknown error")
    }

    companion object {
        private const val CONCURRENCY = 4
    }
}
