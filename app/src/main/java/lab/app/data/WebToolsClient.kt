package lab.app.data

import com.vladsch.flexmark.html2md.converter.FlexmarkHtmlConverter
import java.util.Base64
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

private const val DefaultFetchMarkdownChars = 20_000
private const val MinFetchMarkdownChars = 500
private const val MaxFetchMarkdownChars = 200_000
private const val DefaultUserAgent =
    "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36"
const val DefaultTavilyBaseUrl = "https://api.tavily.com/"

data class FetchedWebPage(
    val requestUrl: String,
    val finalUrl: String,
    val title: String,
    val contentType: String,
    val statusCode: Int,
    val requestMethod: String,
    val markdown: String,
    val wasTruncated: Boolean,
    val links: List<FetchedWebLink> = emptyList(),
    val forms: List<FetchedWebForm> = emptyList(),
    val engine: String = "okhttp_jsoup",
    val renderedBrowser: Boolean = false,
    val playwright: Boolean = false,
    val javascriptExecution: Boolean = false,
    val screenshotBase64: String = "",
    val screenshotMimeType: String = "",
)

data class FetchedWebLink(
    val index: Int,
    val text: String,
    val url: String,
)

data class FetchedWebForm(
    val index: Int,
    val method: String,
    val action: String,
    val text: String,
    val inputs: List<FetchedWebInput> = emptyList(),
)

data class FetchedWebInput(
    val index: Int,
    val name: String,
    val type: String,
    val value: String,
    val label: String,
    val required: Boolean,
    val options: List<String> = emptyList(),
)

data class WebFetchRequest(
    val url: String,
    val method: String = "GET",
    val headers: Map<String, String> = emptyMap(),
    val body: String = "",
    val bodyBase64: String = "",
    val contentType: String = "",
    val fields: Map<String, String> = emptyMap(),
    val maxChars: Int = DefaultFetchMarkdownChars,
)

data class TavilySearchRequest(
    val query: String,
    val topic: String = "general",
    val searchDepth: String = "basic",
    val maxResults: Int = 5,
    val timeRange: String? = null,
    val includeAnswer: Boolean = true,
    val includeRawContent: Boolean = false,
    val includeFavicon: Boolean = true,
    val includeDomains: List<String> = emptyList(),
    val excludeDomains: List<String> = emptyList(),
    val country: String? = null,
    val startDate: String? = null,
    val endDate: String? = null,
)

class WebToolsClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .callTimeout(45, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .cookieJar(MemoryCookieJar())
        .build(),
    private val tavilyBaseUrl: String = DefaultTavilyBaseUrl,
) {
    private val htmlToMarkdownConverter = FlexmarkHtmlConverter.builder().build()

    suspend fun fetchUrlAsMarkdown(
        url: String,
        maxChars: Int = DefaultFetchMarkdownChars,
    ): Result<FetchedWebPage> = requestUrlAsMarkdown(
        WebFetchRequest(
            url = url,
            maxChars = maxChars,
        ),
    )

    suspend fun requestUrlAsMarkdown(
        request: WebFetchRequest,
    ): Result<FetchedWebPage> = runCatching {
        withContext(Dispatchers.IO) {
            val method = normalizeHttpMethod(request.method)
            val normalizedUrl = normalizeUrl(request.url)
            val sanitizedFields = request.fields.sanitizedWebFields()
            val urlWithFields = if (method in QueryFieldMethods && sanitizedFields.isNotEmpty()) {
                appendQueryFields(normalizedUrl, sanitizedFields)
            } else {
                normalizedUrl
            }
            val body = buildRequestBody(
                method = method,
                body = request.body,
                bodyBase64 = request.bodyBase64,
                contentType = request.contentType,
                fields = sanitizedFields,
            )
            val requestBuilder = Request.Builder()
                .url(urlWithFields)
                .header("User-Agent", DefaultUserAgent)
                .header(
                    "Accept",
                    "text/html,application/xhtml+xml,text/markdown,text/plain,application/xml;q=0.9,*/*;q=0.8",
                )
            request.headers.forEach { (name, value) ->
                val trimmedName = name.trim()
                if (trimmedName.isNotBlank()) {
                    requestBuilder.header(trimmedName, value)
                }
            }
            requestBuilder.applyHttpMethod(method, body)
            val httpRequest = requestBuilder.build()

            httpClient.newCall(httpRequest).execute().use { response ->
                val contentType = response.header("Content-Type").orEmpty()
                val finalUrl = response.request.url.toString()
                val bodyString = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    error("HTTP ${response.code} while fetching $urlWithFields.")
                }

                val markdown = convertResponseToMarkdown(
                    bodyString = bodyString,
                    contentType = contentType,
                    finalUrl = finalUrl,
                )
                val normalizedMarkdown = normalizeMarkdown(markdown)
                val boundedMaxChars = request.maxChars.coerceIn(MinFetchMarkdownChars, MaxFetchMarkdownChars)
                val truncatedMarkdown = normalizedMarkdown.truncateAtWordBoundary(boundedMaxChars)

                FetchedWebPage(
                    requestUrl = urlWithFields,
                    finalUrl = finalUrl,
                    title = extractTitle(bodyString, contentType),
                    contentType = contentType,
                    statusCode = response.code,
                    requestMethod = response.request.method,
                    markdown = truncatedMarkdown,
                    wasTruncated = truncatedMarkdown.length < normalizedMarkdown.length,
                    links = extractLinks(bodyString, contentType, finalUrl),
                    forms = extractForms(bodyString, contentType, finalUrl),
                )
            }
        }
    }

    suspend fun searchTavily(
        apiKey: String,
        request: TavilySearchRequest,
        baseUrl: String = tavilyBaseUrl,
    ): Result<JSONObject> = runCatching {
        withContext(Dispatchers.IO) {
            val trimmedApiKey = apiKey.trim()
            if (trimmedApiKey.isBlank()) {
                error("Tavily API key is not configured.")
            }

            val payload = JSONObject().apply {
                put("query", request.query.trim())
                put("topic", request.topic)
                put("search_depth", request.searchDepth)
                put("max_results", request.maxResults.coerceIn(1, 20))
                put("include_answer", if (request.includeAnswer) "basic" else false)
                put("include_raw_content", if (request.includeRawContent) "markdown" else false)
                put("include_favicon", request.includeFavicon)
                put("include_usage", true)
                request.timeRange?.takeIf { it.isNotBlank() }?.let { put("time_range", it) }
                request.country?.takeIf { it.isNotBlank() }?.let { put("country", it) }
                request.startDate?.takeIf { it.isNotBlank() }?.let { put("start_date", it) }
                request.endDate?.takeIf { it.isNotBlank() }?.let { put("end_date", it) }
                if (request.includeDomains.isNotEmpty()) {
                    put(
                        "include_domains",
                        JSONArray().apply { request.includeDomains.forEach(::put) },
                    )
                }
                if (request.excludeDomains.isNotEmpty()) {
                    put(
                        "exclude_domains",
                        JSONArray().apply { request.excludeDomains.forEach(::put) },
                    )
                }
            }

            val searchEndpoint = buildEndpoint(baseUrl, "search")
            val httpRequest = Request.Builder()
                .url(searchEndpoint)
                .header("Authorization", "Bearer $trimmedApiKey")
                .header("Content-Type", "application/json")
                .post(payload.toString().toRequestBody(JsonMediaType))
                .build()

            httpClient.newCall(httpRequest).execute().use { response ->
                val bodyString = response.body?.string().orEmpty()
                val json = bodyString.toJsonObjectOrNull()
                if (!response.isSuccessful) {
                    val detail = json?.optString("detail").orEmpty()
                        .ifBlank { json?.optString("message").orEmpty() }
                        .ifBlank { "HTTP ${response.code} from Tavily." }
                    error(detail)
                }
                json ?: error("Tavily returned non-JSON content.")
            }
        }
    }

    private fun buildEndpoint(
        baseUrl: String,
        pathSegment: String,
    ): String {
        val parsedBaseUrl = baseUrl.trim().toHttpUrlOrNull()
            ?: error("Tavily base URL is invalid.")
        val pathSegments = parsedBaseUrl.pathSegments.filter { it.isNotBlank() }
        val builder = parsedBaseUrl.newBuilder()
        if (pathSegments.lastOrNull() == pathSegment) {
            return builder.build().toString()
        }
        return builder
            .addPathSegments(pathSegment)
            .build()
            .toString()
    }

    private fun normalizeUrl(url: String): String {
        val trimmed = url.trim()
        if (trimmed.isBlank()) error("URL is required.")
        val candidate = if (trimmed.contains("://")) trimmed else "https://$trimmed"
        val httpUrl = candidate.toHttpUrlOrNull()
            ?: error("URL must be an absolute HTTP or HTTPS URL.")
        if (httpUrl.scheme != "http" && httpUrl.scheme != "https") {
            error("URL must use HTTP or HTTPS.")
        }
        return httpUrl.toString()
    }

    private fun convertResponseToMarkdown(
        bodyString: String,
        contentType: String,
        finalUrl: String,
    ): String {
        val trimmedBody = bodyString.trim()
        return when {
            isHtmlContent(contentType, trimmedBody) -> convertHtmlToMarkdown(trimmedBody, finalUrl)
            isStructuredTextContent(contentType, trimmedBody) -> {
                buildString {
                    append("```")
                    append('\n')
                    append(trimmedBody)
                    append('\n')
                    append("```")
                }
            }
            else -> trimmedBody
        }
    }

    private fun convertHtmlToMarkdown(
        html: String,
        finalUrl: String,
    ): String {
        val document = Jsoup.parse(html, finalUrl).apply {
            outputSettings().prettyPrint(false)
        }
        absolutizeDocumentUrls(document)

        val selectedRoot = selectContentRoot(document)
        val cleanedRoot = selectedRoot.clone().apply {
            select(
                "script,style,noscript,svg,canvas,iframe,form,input,button,nav,footer,aside," +
                    ".sidebar,.breadcrumbs,.advertisement,.ads,.social-share,[aria-hidden=true]",
            ).remove()
        }

        val title = document.title().trim()
        val markdownBody = htmlToMarkdownConverter.convert(cleanedRoot.outerHtml()).trim()
        if (title.isBlank()) {
            return markdownBody
        }
        if (markdownBody.startsWith("# ")) {
            return markdownBody
        }
        return "# $title\n\n$markdownBody".trim()
    }

    private fun selectContentRoot(document: Document): Element {
        val candidates = buildList {
            addAll(document.select("main article"))
            addAll(document.select("article"))
            addAll(document.select("main"))
            addAll(document.select("[role=main]"))
            addAll(document.select("#content"))
            addAll(document.select(".content"))
            addAll(document.select("#main-content"))
            addAll(document.select(".main-content"))
        }.filter { it.text().length >= 120 }

        return candidates.maxByOrNull { it.text().length } ?: document.body()
    }

    private fun extractLinks(
        bodyString: String,
        contentType: String,
        finalUrl: String,
    ): List<FetchedWebLink> {
        val trimmedBody = bodyString.trim()
        if (!isHtmlContent(contentType, trimmedBody)) return emptyList()
        val document = Jsoup.parse(trimmedBody, finalUrl)
        return document
            .select("a[href]")
            .asSequence()
            .mapNotNull { element ->
                val url = element.absUrl("href").trim()
                if (url.isBlank()) return@mapNotNull null
                val text = element.text().trim()
                    .ifBlank { element.attr("aria-label").trim() }
                    .ifBlank { element.attr("title").trim() }
                    .ifBlank { url }
                text to url
            }
            .distinctBy { it.second }
            .take(100)
            .mapIndexed { index, (text, url) ->
                FetchedWebLink(
                    index = index + 1,
                    text = text.take(240),
                    url = url,
                )
            }
            .toList()
    }

    private fun extractForms(
        bodyString: String,
        contentType: String,
        finalUrl: String,
    ): List<FetchedWebForm> {
        val trimmedBody = bodyString.trim()
        if (!isHtmlContent(contentType, trimmedBody)) return emptyList()
        val document = Jsoup.parse(trimmedBody, finalUrl)
        return document
            .select("form")
            .asSequence()
            .take(50)
            .mapIndexed { formIndex, form ->
                val method = form.attr("method")
                    .trim()
                    .ifBlank { "GET" }
                    .uppercase(Locale.US)
                FetchedWebForm(
                    index = formIndex + 1,
                    method = method,
                    action = form.absUrl("action").ifBlank { finalUrl },
                    text = form.text().trim().take(500),
                    inputs = extractFormInputs(form, document),
                )
            }
            .toList()
    }

    private fun extractFormInputs(
        form: Element,
        document: Document,
    ): List<FetchedWebInput> =
        form
            .select("input, textarea, select, button")
            .asSequence()
            .take(200)
            .mapIndexed { inputIndex, input ->
                FetchedWebInput(
                    index = inputIndex + 1,
                    name = input.attr("name").trim(),
                    type = input.inputType(),
                    value = input.formValue(),
                    label = input.formLabel(document),
                    required = input.hasAttr("required") ||
                        input.attr("aria-required").equals("true", ignoreCase = true),
                    options = input.formOptions(),
                )
            }
            .toList()

    private fun absolutizeDocumentUrls(document: Document) {
        document.select("a[href]").forEach { anchor ->
            val absoluteUrl = anchor.absUrl("href")
            if (absoluteUrl.isNotBlank()) {
                anchor.attr("href", absoluteUrl)
            }
        }
        document.select("img[src]").forEach { image ->
            val absoluteUrl = image.absUrl("src")
            if (absoluteUrl.isNotBlank()) {
                image.attr("src", absoluteUrl)
            }
        }
    }

    private fun extractTitle(
        bodyString: String,
        contentType: String,
    ): String = when {
        isHtmlContent(contentType, bodyString) -> Jsoup.parse(bodyString).title().trim()
        else -> ""
    }

    private fun isHtmlContent(
        contentType: String,
        bodyString: String,
    ): Boolean {
        val trimmedBody = bodyString.trimStart()
        return contentType.contains("html", ignoreCase = true) ||
            trimmedBody.startsWith("<!DOCTYPE", ignoreCase = true) ||
            trimmedBody.startsWith("<html", ignoreCase = true) ||
            trimmedBody.startsWith("<body", ignoreCase = true)
    }

    private fun isStructuredTextContent(
        contentType: String,
        bodyString: String,
    ): Boolean {
        val trimmedBody = bodyString.trimStart()
        return contentType.contains("json", ignoreCase = true) ||
            contentType.contains("xml", ignoreCase = true) ||
            trimmedBody.startsWith("{") ||
            trimmedBody.startsWith("[") ||
            trimmedBody.startsWith("<?xml", ignoreCase = true)
    }

    private fun normalizeMarkdown(markdown: String): String =
        markdown
            .replace("\r\n", "\n")
            .replace('\u00A0', ' ')
            .replace(Regex("\n{4,}"), "\n\n\n")
            .trim()

    private fun normalizeHttpMethod(method: String): String {
        val normalized = method.trim().ifBlank { "GET" }.uppercase(Locale.US)
        if (!Regex("[A-Z][A-Z0-9_-]{0,31}").matches(normalized)) {
            error("HTTP method is invalid.")
        }
        return normalized
    }

    private fun appendQueryFields(
        url: String,
        fields: Map<String, String>,
    ): String {
        val builder = url.toHttpUrlOrNull()?.newBuilder()
            ?: error("URL must be an absolute HTTP or HTTPS URL.")
        fields.forEach { (name, value) -> builder.addQueryParameter(name, value) }
        return builder.build().toString()
    }

    private fun buildRequestBody(
        method: String,
        body: String,
        bodyBase64: String,
        contentType: String,
        fields: Map<String, String>,
    ): RequestBody? {
        if (method in NoBodyMethods) {
            if (body.isNotBlank() || bodyBase64.isNotBlank()) {
                error("$method requests cannot include a body.")
            }
            return null
        }
        if (fields.isNotEmpty()) {
            return FormBody.Builder().apply {
                fields.forEach { (name, value) -> add(name, value) }
            }.build()
        }
        val bytes = when {
            bodyBase64.isNotBlank() -> Base64.getDecoder().decode(bodyBase64.trim())
            body.isNotEmpty() -> body.toByteArray(Charsets.UTF_8)
            method in BodyRequiredMethods -> ByteArray(0)
            else -> return null
        }
        val mediaType = contentType.trim().ifBlank { "text/plain; charset=utf-8" }.toMediaType()
        return bytes.toRequestBody(mediaType)
    }

    private fun Request.Builder.applyHttpMethod(
        method: String,
        body: RequestBody?,
    ): Request.Builder = when (method) {
        "GET" -> get()
        "HEAD" -> head()
        "POST" -> post(body ?: ByteArray(0).toRequestBody(null))
        "PUT" -> put(body ?: ByteArray(0).toRequestBody(null))
        "PATCH" -> patch(body ?: ByteArray(0).toRequestBody(null))
        "DELETE" -> if (body == null) delete() else delete(body)
        else -> method(method, body)
    }

    private fun Map<String, String>.sanitizedWebFields(): Map<String, String> =
        entries
            .asSequence()
            .map { it.key.trim() to it.value }
            .filter { (name, _) -> name.isNotBlank() }
            .toMap()

    private fun Element.inputType(): String {
        val tag = tagName().lowercase(Locale.US)
        return when (tag) {
            "input" -> attr("type").trim().ifBlank { "text" }.lowercase(Locale.US)
            "textarea" -> "textarea"
            "select" -> if (hasAttr("multiple")) "select-multiple" else "select-one"
            "button" -> attr("type").trim().ifBlank { "button" }.lowercase(Locale.US)
            else -> tag
        }
    }

    private fun Element.formValue(): String =
        when (tagName().lowercase(Locale.US)) {
            "textarea" -> text().trim()
            "select" -> select("option[selected]").firstOrNull()?.attr("value")?.trim()
                ?.ifBlank { select("option[selected]").firstOrNull()?.text()?.trim().orEmpty() }
                ?: select("option").firstOrNull()?.attr("value")?.trim()
                    ?.ifBlank { select("option").firstOrNull()?.text()?.trim().orEmpty() }
                    .orEmpty()
            "button" -> attr("value").trim().ifBlank { text().trim() }
            else -> attr("value").trim()
        }

    private fun Element.formLabel(document: Document): String {
        val id = id().trim()
        val byFor = if (id.isBlank()) {
            ""
        } else {
            document.select("label[for]")
                .firstOrNull { it.attr("for") == id }
                ?.text()
                ?.trim()
                .orEmpty()
        }
        if (byFor.isNotBlank()) return byFor.take(240)
        return parents()
            .firstOrNull { it.tagName().equals("label", ignoreCase = true) }
            ?.text()
            ?.trim()
            ?.takeIf(String::isNotBlank)
            ?.take(240)
            ?: attr("aria-label").trim().takeIf(String::isNotBlank)?.take(240)
            ?: attr("placeholder").trim().takeIf(String::isNotBlank)?.take(240)
            ?: attr("title").trim().takeIf(String::isNotBlank)?.take(240)
            ?: attr("name").trim().take(240)
    }

    private fun Element.formOptions(): List<String> =
        if (!tagName().equals("select", ignoreCase = true)) {
            emptyList()
        } else {
            select("option")
                .asSequence()
                .map { option -> option.text().trim().ifBlank { option.attr("value").trim() } }
                .filter(String::isNotBlank)
                .take(50)
                .toList()
        }

    private fun String.truncateAtWordBoundary(maxChars: Int): String {
        if (length <= maxChars) return this
        val candidate = substring(0, maxChars)
        val lastBreak = candidate.lastIndexOfAny(charArrayOf(' ', '\n', '\t'))
        val safeCutoff = if (lastBreak >= maxChars / 2) lastBreak else maxChars
        return candidate.substring(0, safeCutoff).trimEnd() + "\n\n...[truncated]"
    }

    private fun String.toJsonObjectOrNull(): JSONObject? = runCatching {
        JSONObject(this)
    }.getOrNull()

    private companion object {
        val JsonMediaType = "application/json".toMediaType()
        val QueryFieldMethods = setOf("GET", "HEAD")
        val NoBodyMethods = setOf("GET", "HEAD")
        val BodyRequiredMethods = setOf("POST", "PUT", "PATCH")
    }
}

private class MemoryCookieJar : CookieJar {
    private val cookies = mutableListOf<Cookie>()

    @Synchronized
    override fun saveFromResponse(
        url: HttpUrl,
        cookies: List<Cookie>,
    ) {
        val now = System.currentTimeMillis()
        this.cookies.removeAll { existing ->
            existing.expiresAt < now ||
                cookies.any { incoming ->
                    incoming.name == existing.name &&
                        incoming.domain == existing.domain &&
                        incoming.path == existing.path
                }
        }
        this.cookies.addAll(cookies.filter { it.expiresAt >= now })
    }

    @Synchronized
    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        cookies.removeAll { it.expiresAt < now }
        return cookies.filter { it.matches(url) }
    }
}
