package lab.app.data

import java.net.URI
import java.util.Locale
import okhttp3.HttpUrl

private val LoopbackModelHosts = setOf(
    "localhost",
    "127.0.0.1",
    "::1",
    "0:0:0:0:0:0:0:1",
)

fun isEncryptedOrLocalModelTransport(baseUrl: String): Boolean {
    val uri = runCatching { URI(baseUrl.trim()) }.getOrNull() ?: return false
    val scheme = uri.scheme?.lowercase(Locale.US).orEmpty()
    val host = uri.host?.lowercase(Locale.US)
        ?: uri.authority?.substringBefore('@')?.substringAfterLast(':')?.lowercase(Locale.US)
        ?: ""
    return when (scheme) {
        "https" -> true
        "http" -> isLocalModelHost(host)
        "codex" -> true
        else -> false
    }
}

internal fun requireEncryptedOrLocalModelTransport(
    url: String,
    allowInsecureForTesting: Boolean = false,
) {
    if (!allowInsecureForTesting && !isEncryptedOrLocalModelTransport(url)) {
        error("Model communication requires HTTPS/TLS. Cleartext HTTP is allowed only for local loopback development endpoints.")
    }
}

internal fun HttpUrl.requireEncryptedOrLocalModelTransport(
    allowInsecureForTesting: Boolean = false,
): HttpUrl {
    if (allowInsecureForTesting) return this
    if (scheme == "https" || (scheme == "http" && isLocalModelHost(host.lowercase(Locale.US)))) {
        return this
    }
    error("Model communication requires HTTPS/TLS. Cleartext HTTP is allowed only for local loopback development endpoints.")
}

private fun isLocalModelHost(host: String): Boolean {
    val normalized = host.trim().trim('[', ']').lowercase(Locale.US)
    return normalized in LoopbackModelHosts
}
