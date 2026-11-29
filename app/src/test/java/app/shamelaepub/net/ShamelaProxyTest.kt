package app.shamelaepub.net

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class ShamelaProxyTest {
    private val server = MockWebServer()
    private lateinit var proxy: ShamelaProxy
    private val calls = AtomicInteger()

    @Before
    fun setUp() {
        server.start()
        proxy = ShamelaProxy(base = server.url("/").toString(), backoffMs = 1)
    }

    @After
    fun tearDown() = server.close()

    private fun serve(handler: (path: String) -> MockResponse) {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                calls.incrementAndGet()
                return handler(request.url.encodedPath)
            }
        }
    }

    private fun json(code: Int, body: String) = MockResponse.Builder().code(code).body(body).build()

    private fun call(name: String, vararg params: Pair<String, String>) = proxy.handle(name) { k -> params.toMap()[k] }

    @Test
    fun pagesHaveTheWebProxyShape() {
        serve { path ->
            when (path) {
                "/ajax/pageContent/7/1" -> json(200, """{"nass":"<p>a</p>","part":2,"pageNum":5,"title":"t","nextId":2,"extra":1}""")
                "/ajax/pageContent/7/2" -> json(200, """{"nass":"<p>b</p>"}""")
                else -> json(404, "")
            }
        }
        val res = call("pages", "book" to "7", "from" to "1", "to" to "3")
        assertEquals(200, res.status)
        val pages = Json.parseToJsonElement(res.body).jsonObject["pages"]!!.jsonArray
        assertEquals(3, pages.size)
        val p1 = pages[0].jsonObject
        assertEquals("2", p1["part"]!!.jsonPrimitive.content) // String(d.part)
        assertEquals(5, p1["pageNum"]!!.jsonPrimitive.int)
        assertEquals(2, p1["nextId"]!!.jsonPrimitive.int)
        val p2 = pages[1].jsonObject
        assertEquals("", p2["part"]!!.jsonPrimitive.content)
        assertEquals(JsonNull, p2["pageNum"])
        assertEquals(JsonNull, p2["nextId"])
        assertEquals("true", pages[2].jsonObject["missing"]!!.jsonPrimitive.content)
    }

    @Test
    fun retriesThrottlingThenSucceeds() {
        val n = AtomicInteger()
        serve { if (n.incrementAndGet() < 3) json(429, "") else json(200, "<html>ok</html>") }
        val res = call("html", "book" to "9942")
        assertEquals(200, res.status)
        assertEquals("<html>ok</html>", res.body)
        assertEquals(3, calls.get())
    }

    @Test
    fun givesUpAfterFourAttemptsWith502() {
        serve { json(500, "") }
        val res = call("html", "book" to "9942", "page" to "3")
        assertEquals(502, res.status)
        assertEquals(4, calls.get())
        assertTrue(res.body.contains("shamela.ws responded 500"))
    }

    @Test
    fun notFoundIs404() {
        serve { json(404, "") }
        assertEquals(404, call("html", "book" to "1").status)
    }

    @Test
    fun validatesParameters() {
        serve { json(200, "") }
        assertEquals(400, call("html").status)
        assertEquals(400, call("html", "book" to "12a").status)
        assertEquals(400, call("pages", "book" to "1", "from" to "5", "to" to "4").status)
        assertEquals(400, call("pages", "book" to "1", "from" to "1", "to" to "51").status)
        assertEquals(400, call("toc", "book" to "1", "ids" to "1,,2").status)
        assertEquals(404, call("nope").status)
        assertEquals(0, calls.get())
    }

    @Test
    fun tocReturnsFragmentsById() {
        serve { path -> if (path.endsWith("/5")) json(200, "<ul><li>x</li></ul>") else json(404, "") }
        val res = call("toc", "book" to "7", "ids" to "5,6")
        val children = Json.parseToJsonElement(res.body).jsonObject["children"]!!.jsonObject
        assertEquals("<ul><li>x</li></ul>", children["5"]!!.jsonPrimitive.content)
        assertEquals("", children["6"]!!.jsonPrimitive.content)
    }
}
