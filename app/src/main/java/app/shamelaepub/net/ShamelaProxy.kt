package app.shamelaepub.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Kotlin port of the web app's lib/proxy.mjs. The JS core calls /api/html, /api/pages
 * and /api/toc on its own origin; EngineWebViewClient answers those calls with this.
 * Same upstream URLs, headers, retries, concurrency and response shapes as the web proxy,
 * so the unchanged JS (core/api.js, cache.js) sees exactly what it sees in the browser.
 */
class ShamelaProxy(
    private val client: OkHttpClient = defaultClient(),
    private val base: String = BASE,
    private val backoffMs: Long = 300,
) {
    data class Response(val status: Int, val contentType: String, val body: String)

    private class HttpError(val status: Int, message: String) : Exception(message)

    /** Handle one API call; `name` is "html" | "pages" | "toc". Never throws. */
    fun handle(name: String, param: (String) -> String?): Response = try {
        when (name) {
            "html" -> html(param)
            "pages" -> pages(param)
            "toc" -> toc(param)
            else -> error(404, "unknown endpoint")
        }
    } catch (e: HttpError) {
        error(e.status, e.message ?: "error")
    } catch (e: Exception) {
        error(500, e.message ?: "internal error")
    }

    private fun upstreamOnce(path: String): okhttp3.Response {
        val req = Request.Builder()
            .url(base + path)
            .header("User-Agent", USER_AGENT)
            .header("Accept", ACCEPT)
            .build()
        return client.newCall(req).execute()
    }

    /** Fetch a shamela path, retrying on throttling / server errors / network errors. */
    private suspend fun <T> upstream(path: String, read: (status: Int, body: String) -> T): T {
        var lastErr: HttpError? = null
        for (attempt in 0 until 4) {
            if (attempt > 0) delay(backoffMs * (1L shl attempt))
            try {
                upstreamOnce(path).use { res ->
                    if (res.code == 429 || res.code >= 500) {
                        lastErr = HttpError(502, "shamela.ws responded ${res.code}")
                    } else {
                        return read(res.code, res.body.string())
                    }
                }
            } catch (e: IOException) {
                lastErr = HttpError(502, "could not reach shamela.ws (${e.message})")
            }
        }
        throw lastErr!!
    }

    private fun html(param: (String) -> String?): Response {
        val book = intParam(param, "book")!!
        val page = intParam(param, "page", optional = true)
        val body = runBlocking(Dispatchers.IO) {
            upstream(if (page == null) "book/$book" else "book/$book/$page") { status, text ->
                if (status == 404) throw HttpError(404, "not found on shamela.ws")
                if (status !in 200..299) throw HttpError(502, "shamela.ws responded $status")
                text
            }
        }
        return Response(200, "text/html", body)
    }

    private suspend fun fetchPage(book: Long, id: Long): JsonObject =
        upstream("ajax/pageContent/$book/$id") { status, text ->
            if (status == 404) return@upstream buildJsonObject { put("id", id); put("missing", true) }
            if (status !in 200..299) throw HttpError(502, "shamela.ws responded $status")
            val d = try {
                json.parseToJsonElement(text).jsonObject
            } catch (e: Exception) {
                throw HttpError(502, "unexpected response from shamela.ws")
            }
            buildJsonObject {
                put("id", id)
                put("nass", d.stringOr("nass", ""))
                put("part", d.stringOr("part", ""))
                put("pageNum", d.valueOrNull("pageNum"))
                put("title", d.stringOr("title", ""))
                put("nextId", d.valueOrNull("nextId"))
            }
        }

    private fun pages(param: (String) -> String?): Response {
        val book = intParam(param, "book")!!
        val from = intParam(param, "from")!!
        val to = intParam(param, "to")!!
        if (to < from || to - from + 1 > MAX_IDS) throw HttpError(400, "range must cover 1..$MAX_IDS pages")
        val ids = (from..to).toList()
        val result = runBlocking(Dispatchers.IO) { mapPool(ids) { fetchPage(book, it) } }
        return ok(buildJsonObject { putJsonArray("pages") { result.forEach { add(it) } } })
    }

    private fun toc(param: (String) -> String?): Response {
        val book = intParam(param, "book")!!
        val raw = param("ids") ?: ""
        if (!IDS_RE.matches(raw)) throw HttpError(400, "invalid parameter: ids")
        val ids = raw.split(',')
        if (ids.size > MAX_IDS) throw HttpError(400, "at most $MAX_IDS ids")
        val fragments = runBlocking(Dispatchers.IO) {
            mapPool(ids) { id ->
                upstream("ajax/titlechilds/$book/$id") { status, text ->
                    when {
                        status == 404 -> ""
                        status !in 200..299 -> throw HttpError(502, "shamela.ws responded $status")
                        else -> text
                    }
                }
            }
        }
        return ok(buildJsonObject {
            putJsonObject("children") { ids.forEachIndexed { i, id -> put(id, fragments[i]) } }
        })
    }

    private suspend fun <A, B> mapPool(items: List<A>, fn: suspend (A) -> B): List<B> =
        kotlinx.coroutines.coroutineScope {
            val gate = Semaphore(CONCURRENCY)
            items.map { item -> async { gate.withPermit { fn(item) } } }.awaitAll()
        }

    private fun intParam(param: (String) -> String?, name: String, optional: Boolean = false): Long? {
        val v = param(name)
        if (v.isNullOrEmpty()) {
            if (optional) return null
            throw HttpError(400, "missing parameter: $name")
        }
        if (!INT_RE.matches(v)) throw HttpError(400, "invalid parameter: $name")
        return v.toLong()
    }

    private fun ok(data: JsonObject) = Response(200, "application/json", data.toString())

    private fun error(status: Int, message: String) =
        Response(status, "application/json", buildJsonObject { put("error", message) }.toString())

    companion object {
        const val BASE = "https://shamela.ws/"
        const val USER_AGENT = "Mozilla/5.0 (compatible; shamela-epub/1.0)"
        const val ACCEPT = "text/html,application/json;q=0.9,*/*;q=0.8"
        const val MAX_IDS = 50
        const val CONCURRENCY = 8
        private val INT_RE = Regex("""^\d{1,9}$""")
        private val IDS_RE = Regex("""^\d{1,9}(,\d{1,9})*$""")
        private val json = Json { ignoreUnknownKeys = true }

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .callTimeout(20, TimeUnit.SECONDS)
            .build()

        /** `d.x ?? fallback`, with non-string primitives stringified like JS `String(x)`. */
        private fun JsonObject.stringOr(key: String, fallback: String): String {
            val v = this[key]
            return if (v == null || v is JsonNull) fallback else (v as? JsonPrimitive)?.content ?: v.toString()
        }

        /** `d.x ?? null`, keeping the original JSON type (number or string). */
        private fun JsonObject.valueOrNull(key: String): JsonElement = this[key] ?: JsonNull
    }
}
