package lab.app.data

import lab.app.BuildConfig
import okhttp3.Request
import java.net.HttpURLConnection

private val HttpHeaderNamePattern = Regex("^[!#$%&'*+.^_`|~0-9A-Za-z-]+$")
private val ProtectedLlmHeaderNames = setOf(
    "accept",
    "authorization",
    "content-type",
    "user-agent",
    "x-api-key",
    "anthropic-version",
    "anthropic-beta",
)

internal val LabLlmUserAgent: String
    get() = "Lab/${BuildConfig.VERSION_NAME} (Android)"

internal fun Request.Builder.applyLabLlmHeaders(
    customHeaders: List<LlmCustomHeader>,
): Request.Builder = apply {
    header("User-Agent", LabLlmUserAgent)
    customHeaders.normalizedLlmHeaders().forEach { header ->
        header(header.name, header.value)
    }
}

internal fun HttpURLConnection.applyLabLlmHeaders(
    customHeaders: List<LlmCustomHeader>,
) {
    setRequestProperty("User-Agent", LabLlmUserAgent)
    customHeaders.normalizedLlmHeaders().forEach { header ->
        setRequestProperty(header.name, header.value)
    }
}

internal fun List<LlmCustomHeader>.normalizedLlmHeaders(): List<LlmCustomHeader> =
    map { header -> LlmCustomHeader(header.name.trim(), header.value) }
        .filter { header -> header.name.isNotBlank() && HttpHeaderNamePattern.matches(header.name) }
        .filter { header -> header.name.lowercase() !in ProtectedLlmHeaderNames }
        .distinctBy { header -> header.name.lowercase() }
