package okhttp3.mockwebserver

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okio.Buffer
import java.io.BufferedInputStream
import java.io.EOFException
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

enum class SocketPolicy {
    NO_RESPONSE,
    DISCONNECT_AT_END,
    SHUTDOWN_OUTPUT_AT_END,
}

class MockResponse {
    internal var code: Int = 200
    internal var body: String = ""
    internal var socketPolicy: SocketPolicy? = null
    internal val headers = linkedMapOf<String, MutableList<String>>()

    fun setResponseCode(code: Int): MockResponse = apply {
        this.code = code
    }

    fun setBody(body: String): MockResponse = apply {
        this.body = body
    }

    fun addHeader(name: String, value: String): MockResponse = apply {
        headers.getOrPut(name) { mutableListOf() }.add(value)
    }

    fun addHeader(header: String): MockResponse = apply {
        val separator = header.indexOf(':')
        if (separator > 0) {
            addHeader(header.substring(0, separator).trim(), header.substring(separator + 1).trim())
        }
    }

    fun setHeader(name: String, value: String): MockResponse = apply {
        headers[name] = mutableListOf(value)
    }

    fun setSocketPolicy(socketPolicy: SocketPolicy): MockResponse = apply {
        this.socketPolicy = socketPolicy
    }
}

class RecordedRequest(
    val requestLine: String,
    val method: String,
    val path: String?,
    private val requestHeaders: Map<String, List<String>>,
    val body: Buffer,
) {
    fun getHeader(name: String): String? {
        val normalizedName = name.lowercase(Locale.US)
        return requestHeaders.entries
            .lastOrNull { it.key.lowercase(Locale.US) == normalizedName }
            ?.value
            ?.lastOrNull()
    }
}

class MockWebServer {
    private val responses = LinkedBlockingQueue<MockResponse>()
    private val requests = LinkedBlockingQueue<RecordedRequest>()
    private val closed = AtomicBoolean(false)
    private val requestCounter = AtomicInteger(0)
    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null

    val hostName: String = "127.0.0.1"
    val port: Int
        get() = serverSocket?.localPort ?: 0
    val requestCount: Int
        get() = requestCounter.get()

    fun enqueue(response: MockResponse) {
        responses.put(response)
    }

    fun start() {
        if (serverSocket != null) return
        serverSocket = ServerSocket(0).apply {
            reuseAddress = true
        }
        acceptThread = Thread(::acceptLoop, "LocalMockWebServer").apply {
            isDaemon = true
            start()
        }
    }

    fun url(path: String): HttpUrl {
        start()
        val normalizedPath = when {
            path.startsWith("/") -> path
            path.isBlank() -> "/"
            else -> "/$path"
        }
        return "http://$hostName:${serverSocket?.localPort}$normalizedPath".toHttpUrl()
    }

    fun takeRequest(): RecordedRequest = requests.take()

    fun takeRequest(timeout: Long, unit: TimeUnit): RecordedRequest? =
        requests.poll(timeout, unit)

    fun shutdown() {
        closed.set(true)
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
    }

    private fun acceptLoop() {
        while (!closed.get()) {
            val socket = try {
                serverSocket?.accept()
            } catch (_: Exception) {
                null
            } ?: break
            Thread({ handle(socket) }, "LocalMockWebServer-client").apply {
                isDaemon = true
                start()
            }
        }
    }

    private fun handle(socket: Socket) {
        socket.use { client ->
            client.tcpNoDelay = true
            val input = BufferedInputStream(client.getInputStream())
            val requestLine = readAsciiLine(input) ?: return
            val parts = requestLine.split(' ', limit = 3)
            val method = parts.getOrElse(0) { "" }
            val path = parts.getOrNull(1)
            val headers = readHeaders(input)
            val bodyBytes = readBody(input, headers)
            requests.put(
                RecordedRequest(
                    requestLine = requestLine,
                    method = method,
                    path = path,
                    requestHeaders = headers,
                    body = Buffer().write(bodyBytes),
                )
            )
            requestCounter.incrementAndGet()

            val response = responses.poll() ?: MockResponse().setResponseCode(404).setBody("No mock response enqueued.")
            if (response.socketPolicy == SocketPolicy.NO_RESPONSE) {
                while (!closed.get()) {
                    Thread.sleep(100)
                }
                return
            }

            val output = client.getOutputStream()
            val responseBytes = response.body.toByteArray(StandardCharsets.UTF_8)
            val headerBuilder = StringBuilder()
            headerBuilder.append("HTTP/1.1 ").append(response.code).append(' ').append(reasonPhrase(response.code)).append("\r\n")
            val hasContentLength = response.headers.keys.any { it.equals("Content-Length", ignoreCase = true) }
            val hasConnection = response.headers.keys.any { it.equals("Connection", ignoreCase = true) }
            response.headers.forEach { (name, values) ->
                values.forEach { value ->
                    headerBuilder.append(name).append(": ").append(value).append("\r\n")
                }
            }
            if (!hasContentLength) {
                headerBuilder.append("Content-Length: ").append(responseBytes.size).append("\r\n")
            }
            if (!hasConnection) {
                headerBuilder.append("Connection: close\r\n")
            }
            headerBuilder.append("\r\n")
            output.write(headerBuilder.toString().toByteArray(StandardCharsets.ISO_8859_1) + responseBytes)
            output.flush()
            Thread.sleep(500)
            try {
                client.shutdownOutput()
            } catch (_: Exception) {
            }
        }
    }

    private fun readHeaders(input: BufferedInputStream): Map<String, List<String>> {
        val headers = linkedMapOf<String, MutableList<String>>()
        while (true) {
            val line = readAsciiLine(input) ?: throw EOFException("HTTP headers ended unexpectedly.")
            if (line.isEmpty()) break
            val separator = line.indexOf(':')
            if (separator > 0) {
                val name = line.substring(0, separator).trim()
                val value = line.substring(separator + 1).trim()
                headers.getOrPut(name) { mutableListOf() }.add(value)
            }
        }
        return headers
    }

    private fun readBody(input: BufferedInputStream, headers: Map<String, List<String>>): ByteArray {
        val contentLength = headers.entries
            .firstOrNull { it.key.equals("Content-Length", ignoreCase = true) }
            ?.value
            ?.lastOrNull()
            ?.toIntOrNull()
            ?: return ByteArray(0)
        val bytes = ByteArray(contentLength)
        var offset = 0
        while (offset < contentLength) {
            val read = input.read(bytes, offset, contentLength - offset)
            if (read < 0) throw EOFException("HTTP request body ended unexpectedly.")
            offset += read
        }
        return bytes
    }

    private fun readAsciiLine(input: BufferedInputStream): String? {
        val bytes = ArrayList<Byte>()
        while (true) {
            val value = input.read()
            if (value < 0) {
                return if (bytes.isEmpty()) null else String(bytes.toByteArray(), StandardCharsets.ISO_8859_1)
            }
            if (value == '\n'.code) {
                if (bytes.lastOrNull() == '\r'.code.toByte()) {
                    bytes.removeAt(bytes.lastIndex)
                }
                return String(bytes.toByteArray(), StandardCharsets.ISO_8859_1)
            }
            bytes.add(value.toByte())
        }
    }

    private fun reasonPhrase(code: Int): String = when (code) {
        200 -> "OK"
        400 -> "Bad Request"
        404 -> "Not Found"
        500 -> "Internal Server Error"
        503 -> "Service Unavailable"
        else -> "Mock"
    }
}
