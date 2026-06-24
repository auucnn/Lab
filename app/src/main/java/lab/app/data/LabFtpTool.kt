package lab.app.data

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.Base64
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import org.json.JSONArray
import org.json.JSONObject

private const val DefaultFtpPort = 21
private const val MinFtpPort = 1
private const val MaxFtpPort = 65_535
private const val DefaultFtpTimeoutMillis = 30_000
private const val MinFtpTimeoutMillis = 1_000
private const val MaxFtpTimeoutMillis = 300_000
private const val DefaultFtpMaxOutputChars = 20_000
private const val MinFtpMaxOutputChars = 1_000
private const val MaxFtpMaxOutputChars = 200_000
private const val DefaultFtpMaxEntries = 200
private const val MaxFtpMaxEntries = 1_000

class LabFtpTool {
    fun toolDefinition(): JSONObject = JSONObject()
        .put("type", "function")
        .put(
            "function",
            JSONObject()
                .put("name", "ftp")
                .put(
                    "description",
                    "Built-in FTP tool for check, list, read_file, write_file, upload_file, download_file, mkdir, delete, and move without external shell programs.",
                )
                .put(
                    "parameters",
                    buildStrictToolParameters(
                        properties = JSONObject()
                            .put("action", enumProperty("Operation.", listOf("check", "list", "read_file", "write_file", "upload_file", "download_file", "mkdir", "delete", "move")))
                            .put("host", stringProperty("FTP host name or IP address."))
                            .put("port", integerProperty("FTP port. Valid range is 1 to 65535. Defaults to 21.", MinFtpPort, MaxFtpPort))
                            .put("user", stringProperty("FTP username."))
                            .put("username", stringProperty("Alias of user."))
                            .put("password", stringProperty("FTP password. Used only in memory."))
                            .put("path", stringProperty("Remote path."))
                            .put("destination_path", stringProperty("Destination remote path for action=move."))
                            .put("local_path", stringProperty("Local Android file path for upload_file or download_file."))
                            .put("content", stringProperty("UTF-8 content for write_file."))
                            .put("content_base64", stringProperty("Base64 content for write_file."))
                            .put("passive", booleanProperty("Use passive mode. Defaults to true."))
                            .put("timeout_ms", integerProperty("Timeout in milliseconds. Valid range is 1000 to 300000.", MinFtpTimeoutMillis, MaxFtpTimeoutMillis))
                            .put("max_output_chars", integerProperty("Maximum returned content characters. Valid range is 1000 to 200000.", MinFtpMaxOutputChars, MaxFtpMaxOutputChars))
                            .put("max_entries", integerProperty("Maximum list entries. Valid range is 1 to 1000.", 1, MaxFtpMaxEntries)),
                        required = listOf("action", "host", "user", "password"),
                    ),
                )
                .put("strict", true),
        )

    suspend fun execute(argumentsJson: String): String = withContext(Dispatchers.IO) {
        runCatching {
            val request = parseFtpRequest(argumentsJson)
            val startedAt = System.currentTimeMillis()
            val client = request.connect()
            try {
                when (request.action) {
                    FtpAction.Check -> request.check(client, startedAt)
                    FtpAction.List -> request.list(client, startedAt)
                    FtpAction.ReadFile -> request.readFile(client, startedAt)
                    FtpAction.WriteFile -> request.writeFile(client, startedAt)
                    FtpAction.UploadFile -> request.uploadFile(client, startedAt)
                    FtpAction.DownloadFile -> request.downloadFile(client, startedAt)
                    FtpAction.Mkdir -> request.mkdir(client, startedAt)
                    FtpAction.Delete -> request.delete(client, startedAt)
                    FtpAction.Move -> request.move(client, startedAt)
                }
            } finally {
                runCatching { client.logout() }
                runCatching { client.disconnect() }
            }
        }.getOrElse { throwable ->
            JSONObject()
                .put("ok", false)
                .put("errmsg", throwable.message ?: "FTP operation failed.")
                .toString()
        }
    }

    private fun FtpRequest.connect(): FTPClient =
        FTPClient().also { client ->
            client.connectTimeout = timeoutMillis
            client.defaultTimeout = timeoutMillis
            client.dataTimeout = java.time.Duration.ofMillis(timeoutMillis.toLong())
            client.connect(host, port)
            if (!client.login(user, password)) {
                error("FTP login failed.")
            }
            if (passive) {
                client.enterLocalPassiveMode()
            }
            client.setFileType(FTP.BINARY_FILE_TYPE)
        }

    private fun FtpRequest.check(client: FTPClient, startedAt: Long): String =
        commonJson(startedAt)
            .put("ok", true)
            .put("status", "connected")
            .put("cwd", client.printWorkingDirectory())
            .toString()

    private fun FtpRequest.list(client: FTPClient, startedAt: Long): String {
        val remotePath = path.ifBlank { "." }
        val files = client.listFiles(remotePath)
        val entries = JSONArray()
        for (index in 0 until min(files.size, maxEntries)) {
            val file = files[index]
            entries.put(
                JSONObject()
                    .put("name", file.name)
                    .put("type", if (file.isDirectory) "directory" else "file")
                    .put("size", file.size)
                    .put("timestamp", file.timestamp?.timeInMillis ?: 0L),
            )
        }
        return commonJson(startedAt)
            .put("ok", true)
            .put("path", remotePath)
            .put("entries", entries)
            .put("truncated", files.size > maxEntries)
            .toString()
    }

    private fun FtpRequest.readFile(client: FTPClient, startedAt: Long): String {
        val remotePath = requiredPath()
        val output = CappedByteArrayOutputStream(maxCapturedFtpOutputBytes(maxOutputChars))
        client.retrieveFile(remotePath, output)
        return commonJson(startedAt)
            .put("ok", true)
            .put("path", remotePath)
            .put("content", truncateFtpOutput(output.toString(StandardCharsets.UTF_8.name()), maxOutputChars))
            .put("content_truncated", output.truncated)
            .toString()
    }

    private fun FtpRequest.writeFile(client: FTPClient, startedAt: Long): String {
        val remotePath = requiredPath()
        val bytes = contentBytes()
        val ok = client.storeFile(remotePath, ByteArrayInputStream(bytes))
        return commonJson(startedAt)
            .put("ok", ok)
            .put("path", remotePath)
            .put("bytes_written", bytes.size)
            .toString()
    }

    private fun FtpRequest.uploadFile(client: FTPClient, startedAt: Long): String {
        val remotePath = requiredPath()
        val localFile = File(expandFtpLocalPath(requiredLocalPath()))
        if (!localFile.isFile) error("local_path must be an existing file for ftp upload_file.")
        val ok = localFile.inputStream().use { input -> client.storeFile(remotePath, input) }
        return commonJson(startedAt)
            .put("ok", ok)
            .put("path", remotePath)
            .put("local_path", localFile.absolutePath)
            .put("bytes_uploaded", localFile.length())
            .toString()
    }

    private fun FtpRequest.downloadFile(client: FTPClient, startedAt: Long): String {
        val remotePath = requiredPath()
        val localFile = File(expandFtpLocalPath(requiredLocalPath()))
        localFile.parentFile?.mkdirs()
        val ok = localFile.outputStream().use { output -> client.retrieveFile(remotePath, output) }
        return commonJson(startedAt)
            .put("ok", ok)
            .put("path", remotePath)
            .put("local_path", localFile.absolutePath)
            .put("bytes_downloaded", localFile.length())
            .toString()
    }

    private fun FtpRequest.mkdir(client: FTPClient, startedAt: Long): String {
        val remotePath = requiredPath()
        return commonJson(startedAt)
            .put("ok", client.makeDirectory(remotePath))
            .put("path", remotePath)
            .toString()
    }

    private fun FtpRequest.delete(client: FTPClient, startedAt: Long): String {
        val remotePath = requiredPath()
        val ok = client.deleteFile(remotePath) || client.removeDirectory(remotePath)
        return commonJson(startedAt)
            .put("ok", ok)
            .put("path", remotePath)
            .toString()
    }

    private fun FtpRequest.move(client: FTPClient, startedAt: Long): String {
        val remotePath = requiredPath()
        val destination = destinationPath.ifBlank { error("destination_path is required for ftp move.") }
        return commonJson(startedAt)
            .put("ok", client.rename(remotePath, destination))
            .put("path", remotePath)
            .put("destination_path", destination)
            .toString()
    }
}

private data class FtpRequest(
    val action: FtpAction,
    val host: String,
    val port: Int,
    val user: String,
    val password: String,
    val path: String,
    val destinationPath: String,
    val localPath: String,
    val content: String,
    val contentBase64: String,
    val passive: Boolean,
    val timeoutMillis: Int,
    val maxOutputChars: Int,
    val maxEntries: Int,
) {
    fun requiredPath(): String = path.ifBlank { error("path is required for ftp ${action.storageValue}.") }

    fun requiredLocalPath(): String = localPath.ifBlank { error("local_path is required for ftp ${action.storageValue}.") }

    fun contentBytes(): ByteArray {
        if (contentBase64.isNotBlank()) {
            return runCatching { Base64.getDecoder().decode(contentBase64.trim()) }
                .getOrElse { error("content_base64 is not valid Base64.") }
        }
        return content.toByteArray(StandardCharsets.UTF_8)
    }

    fun commonJson(startedAt: Long): JSONObject =
        JSONObject()
            .put("action", action.storageValue)
            .put("host", host)
            .put("port", port)
            .put("user", user)
            .put("duration_ms", (System.currentTimeMillis() - startedAt).coerceAtLeast(0L))
}

private enum class FtpAction(val storageValue: String) {
    Check("check"),
    List("list"),
    ReadFile("read_file"),
    WriteFile("write_file"),
    UploadFile("upload_file"),
    DownloadFile("download_file"),
    Mkdir("mkdir"),
    Delete("delete"),
    Move("move");

    companion object {
        fun from(value: String): FtpAction =
            entries.firstOrNull { it.storageValue == value.trim().lowercase() }
                ?: error("Unsupported ftp action '$value'.")
    }
}

private fun parseFtpRequest(argumentsJson: String): FtpRequest {
    val json = runCatching { JSONObject(argumentsJson) }.getOrElse {
        error("FTP arguments must be a JSON object.")
    }
    return FtpRequest(
        action = FtpAction.from(json.requiredFtpString("action")),
        host = json.requiredFtpString("host"),
        port = json.optionalFtpInt("port", DefaultFtpPort).coerceIn(MinFtpPort, MaxFtpPort),
        user = json.firstFtpString("user", "username").ifBlank { error("user is required for ftp.") },
        password = json.requiredFtpString("password"),
        path = json.optionalFtpString("path"),
        destinationPath = json.optionalFtpString("destination_path"),
        localPath = json.optionalFtpString("local_path"),
        content = json.optionalFtpString("content"),
        contentBase64 = json.optionalFtpString("content_base64"),
        passive = json.optionalFtpBoolean("passive", true),
        timeoutMillis = json.optionalFtpInt("timeout_ms", DefaultFtpTimeoutMillis)
            .coerceIn(MinFtpTimeoutMillis, MaxFtpTimeoutMillis),
        maxOutputChars = json.optionalFtpInt("max_output_chars", DefaultFtpMaxOutputChars)
            .coerceIn(MinFtpMaxOutputChars, MaxFtpMaxOutputChars),
        maxEntries = json.optionalFtpInt("max_entries", DefaultFtpMaxEntries)
            .coerceIn(1, MaxFtpMaxEntries),
    )
}

private fun JSONObject.requiredFtpString(name: String): String =
    optionalFtpString(name).ifBlank { error("$name is required for ftp.") }

private fun JSONObject.optionalFtpString(name: String): String =
    if (!has(name) || isNull(name)) "" else optString(name).trim()

private fun JSONObject.firstFtpString(vararg names: String): String =
    names.firstNotNullOfOrNull { name -> optionalFtpString(name).takeIf(String::isNotBlank) }.orEmpty()

private fun JSONObject.optionalFtpInt(name: String, defaultValue: Int): Int =
    if (has(name) && !isNull(name)) optInt(name, defaultValue) else defaultValue

private fun JSONObject.optionalFtpBoolean(name: String, defaultValue: Boolean): Boolean =
    if (has(name) && !isNull(name)) optBoolean(name, defaultValue) else defaultValue

private fun maxCapturedFtpOutputBytes(maxChars: Int): Int =
    maxChars.coerceIn(MinFtpMaxOutputChars, MaxFtpMaxOutputChars) * 4

private fun truncateFtpOutput(text: String, maxChars: Int): String {
    if (text.length <= maxChars) return text
    return text.take(maxChars)
}

private fun expandFtpLocalPath(path: String): String {
    val trimmed = path.trim()
    if (trimmed == "~") return System.getProperty("user.home").orEmpty()
    if (trimmed.startsWith("~/")) {
        return File(System.getProperty("user.home").orEmpty(), trimmed.removePrefix("~/")).absolutePath
    }
    return trimmed
}

private fun enumProperty(description: String, values: List<String>): JSONObject =
    JSONObject()
        .put("type", "string")
        .put("description", description)
        .put("enum", JSONArray().apply { values.forEach(::put) })

private fun stringProperty(description: String): JSONObject =
    JSONObject()
        .put("type", "string")
        .put("description", description)

private fun integerProperty(description: String, minimum: Int, maximum: Int): JSONObject =
    JSONObject()
        .put("type", "integer")
        .put("description", description)
        .put("minimum", minimum)
        .put("maximum", maximum)

private fun booleanProperty(description: String): JSONObject =
    JSONObject()
        .put("type", "boolean")
        .put("description", description)
