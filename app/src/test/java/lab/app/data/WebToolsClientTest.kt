package lab.app.data

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebToolsClientTest {
    @Test
    fun fetchUrlAsMarkdownConvertsHtmlIntoMarkdown() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "text/html; charset=utf-8")
                .setBody(
                    """
                    <html>
                      <head>
                        <title>Example Page</title>
                      </head>
                      <body>
                        <header>Top nav</header>
                        <main>
                          <article>
                            <h1>Hello from Lab</h1>
                            <p>Read the <a href="/docs">relative link</a>.</p>
                            <form action="/search" method="post">
                              <label for="q">Query</label>
                              <input id="q" name="q" value="lab runtime" required>
                              <select name="scope">
                                <option value="all">All</option>
                                <option value="docs" selected>Docs</option>
                              </select>
                              <button type="submit">Search</button>
                            </form>
                          </article>
                        </main>
                      </body>
                    </html>
                    """.trimIndent(),
                ),
        )
        server.start()

        try {
            val client = WebToolsClient()
            val result = client.fetchUrlAsMarkdown(server.url("/page").toString()).getOrThrow()

            assertEquals("Example Page", result.title)
            assertEquals(server.url("/page").toString(), result.finalUrl)
            assertEquals(200, result.statusCode)
            assertEquals("GET", result.requestMethod)
            assertTrue(result.markdown.contains("Example Page"))
            assertTrue(result.markdown.contains("Hello from Lab"))
            assertTrue(result.markdown.contains("relative link"))
            assertTrue(result.markdown.contains(server.url("/docs").toString()))
            assertEquals(1, result.links.size)
            assertEquals(1, result.links.first().index)
            assertEquals("relative link", result.links.first().text)
            assertEquals(server.url("/docs").toString(), result.links.first().url)
            assertEquals(1, result.forms.size)
            assertEquals(1, result.forms.first().index)
            assertEquals("POST", result.forms.first().method)
            assertEquals(server.url("/search").toString(), result.forms.first().action)
            assertEquals("q", result.forms.first().inputs.first().name)
            assertEquals("Query", result.forms.first().inputs.first().label)
            assertTrue(result.forms.first().inputs.first().required)
            assertEquals("docs", result.forms.first().inputs[1].value)
            assertEquals(listOf("All", "Docs"), result.forms.first().inputs[1].options)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun separateClientsKeepCookiesIsolated() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "text/html")
                .addHeader("Set-Cookie", "lab_session=client-a; Path=/")
                .setBody("<html><body>Client A ready</body></html>"),
        )
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "text/html")
                .setBody("<html><body>Client B echo</body></html>"),
        )
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "text/html")
                .setBody("<html><body>Client A echo</body></html>"),
        )
        server.start()

        try {
            val clientA = WebToolsClient()
            val clientB = WebToolsClient()
            clientA.fetchUrlAsMarkdown(server.url("/start").toString()).getOrThrow()
            clientB.fetchUrlAsMarkdown(server.url("/echo-b").toString()).getOrThrow()
            clientA.fetchUrlAsMarkdown(server.url("/echo-a").toString()).getOrThrow()

            server.takeRequest()
            val clientBRequest = server.takeRequest()
            val clientARequest = server.takeRequest()

            assertEquals("/echo-b", clientBRequest.path)
            assertNull(clientBRequest.getHeader("Cookie"))
            assertEquals("/echo-a", clientARequest.path)
            assertEquals("lab_session=client-a", clientARequest.getHeader("Cookie"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun requestUrlAsMarkdownSubmitsFormFieldsAndKeepsCookies() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "text/html")
                .addHeader("Set-Cookie", "lab_session=abc; Path=/")
                .setBody("<html><body>Ready</body></html>"),
        )
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "text/html")
                .setBody("<html><head><title>Done</title></head><body>Saved</body></html>"),
        )
        server.start()

        try {
            val client = WebToolsClient()
            client.fetchUrlAsMarkdown(server.url("/start").toString()).getOrThrow()
            val result = client.requestUrlAsMarkdown(
                WebFetchRequest(
                    url = server.url("/submit").toString(),
                    method = "POST",
                    fields = mapOf("name" to "Lab Runtime", "mode" to "live"),
                    headers = mapOf("X-Lab-Test" to "ok"),
                ),
            ).getOrThrow()

            assertEquals("Done", result.title)
            assertEquals("POST", result.requestMethod)
            assertTrue(result.markdown.contains("Saved"))

            server.takeRequest()
            val submitRequest = server.takeRequest()
            assertEquals("/submit", submitRequest.path)
            assertEquals("POST", submitRequest.method)
            assertEquals("ok", submitRequest.getHeader("X-Lab-Test"))
            assertEquals("lab_session=abc", submitRequest.getHeader("Cookie"))
            assertEquals("name=Lab+Runtime&mode=live", submitRequest.body.readUtf8())
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun tavilySearchUsesBearerAuthAndSearchEndpoint() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "query": "android agent",
                      "answer": "summary",
                      "results": [
                        {
                          "title": "Result One",
                          "url": "https://example.com/result",
                          "content": "Snippet"
                        }
                      ],
                      "response_time": "0.42",
                      "usage": { "credits": 1 },
                      "request_id": "req-123"
                    }
                    """.trimIndent(),
                ),
        )
        server.start()

        try {
            val client = WebToolsClient(tavilyBaseUrl = server.url("/").toString())
            val response = client.searchTavily(
                apiKey = "tvly-test",
                request = TavilySearchRequest(
                    query = "android agent",
                    searchDepth = "advanced",
                    includeRawContent = true,
                    includeDomains = listOf("example.com"),
                ),
            ).getOrThrow()

            assertEquals("summary", response.getString("answer"))

            val request = server.takeRequest()
            assertEquals("/search", request.path)
            assertEquals("Bearer tvly-test", request.getHeader("Authorization"))

            val payload = JSONObject(request.body.readUtf8())
            assertEquals("android agent", payload.getString("query"))
            assertEquals("advanced", payload.getString("search_depth"))
            assertEquals("markdown", payload.getString("include_raw_content"))
            assertEquals("basic", payload.getString("include_answer"))
            assertEquals(true, payload.getBoolean("include_favicon"))
            assertEquals("example.com", payload.getJSONArray("include_domains").getString(0))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun tavilySearchAcceptsFullSearchEndpoint() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody("""{"query":"android agent","results":[]}"""),
        )
        server.start()

        try {
            val client = WebToolsClient()
            client.searchTavily(
                apiKey = "tvly-test",
                baseUrl = server.url("/proxy/tavily/search").toString(),
                request = TavilySearchRequest(query = "android agent"),
            ).getOrThrow()

            val request = server.takeRequest()
            assertEquals("/proxy/tavily/search", request.path)
        } finally {
            server.shutdown()
        }
    }
}
