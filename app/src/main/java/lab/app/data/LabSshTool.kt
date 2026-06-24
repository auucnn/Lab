package lab.app.data

import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.ChannelDirectTCPIP
import com.jcraft.jsch.ChannelShell
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Proxy
import com.jcraft.jsch.Session
import com.jcraft.jsch.SftpATTRS
import com.jcraft.jsch.SocketFactory
import com.jcraft.jsch.UserInfo
import com.jcraft.jsch.UIKeyboardInteractive
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.Socket
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Base64
import java.util.Properties
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private const val DefaultSshPort = 22
private const val MinSshPort = 1
private const val MaxSshPort = 65_535
private const val DefaultSshTimeoutMillis = 30_000
private const val MinSshTimeoutMillis = 1_000
private const val MaxSshTimeoutMillis = 300_000
private const val DefaultSshMaxOutputChars = 20_000
private const val MinSshMaxOutputChars = 1_000
private const val MaxSshMaxOutputChars = 200_000
private const val DefaultSshMaxListEntries = 200
private const val MaxSshListEntries = 1_000
private const val MaxSftpPermissions = 0x0fff

class LabSshTool {
    fun toolDefinition(): JSONObject = buildSshToolDefinition(
        name = "ssh",
        description = "Built-in SSH/SFTP/TTY protocol tool. Connect to a remote machine, run commands, keep a live PTY, transfer files, hash/list/stat paths, create directories, move, chmod, or delete paths without Termux ssh, MCP, plugins, or shell wrappers.",
        properties = JSONObject().apply {
            put("action", enumProperty("Operation: check, exec, tty_open, tty_write, tty_read, tty_close, read_file, write_file, append_file, upload_file, download_file, upload_directory, download_directory, hash_file, list, stat, mkdir, move, chmod, or delete.", listOf("check", "exec", "tty_open", "tty_write", "tty_read", "tty_close", "read_file", "write_file", "append_file", "upload_file", "download_file", "upload_directory", "download_directory", "hash_file", "list", "stat", "mkdir", "move", "chmod", "delete")))
            put("target", stringProperty("Search-like SSH target. Accepts user@host, user@host:port, ssh://user:password@host:port, or a pasted OpenSSH command line such as 'ssh -i key -J jump@host -oPort=2222 user@host'."))
            put("uri", stringProperty("Alias of target for ssh:// connection URIs."))
            put("connection", stringProperty("Alias of target for pasted SSH connection text."))
            put("host", stringProperty("Remote SSH host name or IP address."))
            put("hostname", stringProperty("Alias of host."))
            put("port", integerProperty("Remote SSH port. Valid range is 1 to 65535. Defaults to 22.", MinSshPort, MaxSshPort))
            put("user", stringProperty("Remote SSH username."))
            put("username", stringProperty("Alias of user."))
            put("auth_method", enumProperty("Authentication mode: auto tries built-in public key, password, keyboard-interactive, GSSAPI-with-MIC, then none; password uses password only; public_key uses inline/base64/path private key; keyboard_interactive answers prompts from keyboard_interactive_answers or password; gssapi_with_mic uses platform Kerberos/GSSAPI when available; none uses no authentication.", listOf("auto", "password", "public_key", "keyboard_interactive", "gssapi_with_mic", "none")))
            put("password", stringProperty("One-shot SSH password. Lab uses it only in memory and never writes it to disk. Also used as a keyboard-interactive fallback answer."))
            put("private_key", stringProperty("Inline PEM/OpenSSH private key content. Lab uses it only in memory and never writes it to disk."))
            put("key", stringProperty("Alias of private_key."))
            put("private_key_base64", stringProperty("Base64-encoded inline private key content for paste-safe key transfer. Lab decodes it in memory only."))
            put("key_base64", stringProperty("Alias of private_key_base64."))
            put("private_key_path", stringProperty("Local private key file path on this Android device. Use private_key or private_key_base64 when possible to avoid requiring file access."))
            put("identity_file", stringProperty("Alias of private_key_path, matching OpenSSH naming."))
            put("key_path", stringProperty("Alias of private_key_path."))
            put("public_key", stringProperty("Optional inline public key paired with private_key/private_key_base64. Usually not required."))
            put("passphrase", stringProperty("Private key passphrase. Lab uses it only in memory."))
            put("keyboard_interactive_answers", stringArrayProperty("Ordered one-shot answers for keyboard-interactive prompts. Lab uses them only in memory."))
            put("known_hosts", enumProperty("Host key mode: accept_new accepts unknown keys and rejects changed keys when known, strict requires a matching known host key, insecure skips host key checks.", listOf("accept_new", "strict", "insecure")))
            put("known_hosts_path", stringProperty("Optional local known_hosts path."))
            put("known_hosts_data", stringProperty("Optional inline OpenSSH known_hosts text. Use this for strict host-key pinning without writing a file."))
            put("ssh_config_data", stringProperty("Optional inline OpenSSH config text. Lab parses Host, HostName, User, Port, IdentityFile, ProxyJump, StrictHostKeyChecking, PreferredAuthentications, and UserKnownHostsFile in memory."))
            put("ssh_config_path", stringProperty("Optional local OpenSSH config path, also used when a pasted command includes -F."))
            put("config_path", stringProperty("Alias of ssh_config_path."))
            put("jump_target", stringProperty("Optional built-in jump host target. Accepts the same forms as target and uses direct-tcpip inside the app, not ProxyCommand or external ssh."))
            put("proxy_jump", stringProperty("Alias of jump_target, matching OpenSSH ProxyJump naming."))
            put("jump_host", stringProperty("Optional jump host name or IP when not using jump_target."))
            put("jump_port", integerProperty("Jump SSH port. Valid range is 1 to 65535. Defaults to 22.", MinSshPort, MaxSshPort))
            put("jump_user", stringProperty("Jump SSH username. Defaults to the main user when omitted."))
            put("jump_password", stringProperty("One-shot jump host password. Lab uses it only in memory."))
            put("jump_private_key", stringProperty("Inline jump host private key content. Lab uses it only in memory."))
            put("jump_private_key_base64", stringProperty("Base64-encoded inline jump private key content."))
            put("jump_private_key_path", stringProperty("Local jump private key file path on this Android device."))
            put("jump_passphrase", stringProperty("Jump private key passphrase. Lab uses it only in memory."))
            put("jump_known_hosts", enumProperty("Jump host-key mode: accept_new, strict, or insecure.", listOf("accept_new", "strict", "insecure")))
            put("jump_known_hosts_path", stringProperty("Optional jump known_hosts path."))
            put("jump_known_hosts_data", stringProperty("Optional inline jump known_hosts text."))
            put("command", stringProperty("Remote command. Required for action=exec."))
            put("workdir", stringProperty("Remote working directory for action=exec."))
            put("tty_id", stringProperty("Live PTY id returned by action=tty_open. Required for tty_write, tty_read, and tty_close."))
            put("text", stringProperty("Text to write to the live PTY. Required for action=tty_write."))
            put("path", stringProperty("Remote path. Required for read_file, write_file, append_file, upload_file, download_file, upload_directory, download_directory, hash_file, list, stat, mkdir, move, chmod, and delete."))
            put("destination_path", stringProperty("Destination remote path. Required for action=move."))
            put("to_path", stringProperty("Alias of destination_path."))
            put("new_path", stringProperty("Alias of destination_path."))
            put("local_path", stringProperty("Local Android file path. For upload_file/upload_directory it is the source path; for download_file/download_directory it is the destination path."))
            put("local_source_path", stringProperty("Alias of local_path for action=upload_file and action=upload_directory."))
            put("local_destination_path", stringProperty("Alias of local_path for action=download_file and action=download_directory."))
            put("download_path", stringProperty("Alias of local_path for action=download_file and action=download_directory."))
            put("content", stringProperty("UTF-8 content to write or append. Required for action=write_file and action=append_file."))
            put("content_base64", stringProperty("Base64 binary content to write or append. Prefer this for non-text files. Lab decodes it in memory only."))
            put("encoding", enumProperty("Read output encoding for action=read_file. utf8 returns content, base64 returns content_base64.", listOf("utf8", "base64")))
            put("hash_algorithm", enumProperty("Hash algorithm for action=hash_file and transfer verification. Currently sha256.", listOf("sha256")))
            put("permissions", stringProperty("Remote chmod mode. Required for action=chmod. Accepts octal strings like 755, 0644, or 0o600; JSON numbers such as 755 are treated as octal-style modes when possible."))
            put("recursive", booleanProperty("When action=delete and path is a directory, delete its contents recursively. Root paths are refused for recursive delete."))
            put("timeout_ms", integerProperty("Connection and operation timeout in milliseconds. Valid range is 1000 to 300000. Defaults to 30000.", MinSshTimeoutMillis, MaxSshTimeoutMillis))
            put("max_output_chars", integerProperty("Maximum UTF-8 characters returned for stdout, stderr, file content, or directory listings. Valid range is 1000 to 200000. Defaults to 20000.", MinSshMaxOutputChars, MaxSshMaxOutputChars))
            put("max_entries", integerProperty("Maximum entries for action=list and maximum files for recursive directory transfer. Valid range is 1 to 1000. Defaults to 200.", 1, MaxSshListEntries))
        },
        required = listOf("action"),
    )

    suspend fun execute(argumentsJson: String): String = withContext(Dispatchers.IO) {
        runCatching {
            executeLiveTtyAction(argumentsJson)?.let { return@runCatching it }
            val request = parseLabSshRequest(argumentsJson)
            val startedAt = System.currentTimeMillis()
            val session = request.connect()
            if (request.action == LabSshAction.TtyOpen) {
                return@runCatching request.openTty(session, startedAt)
            }
            try {
                when (request.action) {
                    LabSshAction.Check -> request.check(startedAt)
                    LabSshAction.Exec -> request.exec(session, startedAt)
                    LabSshAction.TtyOpen -> error("tty_open was not initialized.")
                    LabSshAction.TtyWrite,
                    LabSshAction.TtyRead,
                    LabSshAction.TtyClose -> error("${request.action.storageValue} requires tty_id only.")
                    LabSshAction.ReadFile -> request.readFile(session, startedAt)
                    LabSshAction.WriteFile -> request.writeFile(session, startedAt)
                    LabSshAction.AppendFile -> request.appendFile(session, startedAt)
                    LabSshAction.UploadFile -> request.uploadFile(session, startedAt)
                    LabSshAction.DownloadFile -> request.downloadFile(session, startedAt)
                    LabSshAction.UploadDirectory -> request.uploadDirectory(session, startedAt)
                    LabSshAction.DownloadDirectory -> request.downloadDirectory(session, startedAt)
                    LabSshAction.HashFile -> request.hashFile(session, startedAt)
                    LabSshAction.List -> request.list(session, startedAt)
                    LabSshAction.Stat -> request.stat(session, startedAt)
                    LabSshAction.Mkdir -> request.mkdir(session, startedAt)
                    LabSshAction.Move -> request.move(session, startedAt)
                    LabSshAction.Chmod -> request.chmod(session, startedAt)
                    LabSshAction.Delete -> request.delete(session, startedAt)
                }
            } finally {
                session.disconnect()
            }
        }.getOrElse { throwable ->
            JSONObject().apply {
                put("ok", false)
                put("errmsg", throwable.message ?: "SSH operation failed.")
            }.toString()
        }
    }

    private fun LabSshRequest.connect(): Session {
        val jumpSession = jump?.let { jump ->
            buildSession(jump.connection, timeoutMillis).also { session ->
                session.connect(timeoutMillis)
            }
        }
        val session = buildSession(connection, timeoutMillis)
        if (jumpSession != null) {
            session.setProxy(JSchJumpProxy(jumpSession))
        }
        return try {
            session.connect(timeoutMillis)
            session
        } catch (throwable: Throwable) {
            jumpSession?.disconnect()
            throw throwable
        }
    }

    private fun buildSession(
        connection: LabSshConnection,
        timeoutMillis: Int,
    ): Session {
        val jsch = JSch()
        connection.knownHostsData.trim().takeIf(String::isNotBlank)?.let { data ->
            jsch.setKnownHosts(ByteArrayInputStream(data.toByteArray(StandardCharsets.UTF_8)))
        }
        val knownHostsFile = connection.knownHostsPath?.trim()?.takeIf(String::isNotBlank)?.let(::File)
        if (knownHostsFile != null) {
            jsch.setKnownHosts(knownHostsFile.absolutePath)
        }

        connection.addIdentity(jsch)

        val session = jsch.getSession(connection.user, connection.host, connection.port)
        connection.password?.takeIf(String::isNotEmpty)?.toByteArray(StandardCharsets.UTF_8)?.let(session::setPassword)
        session.userInfo = AcceptNewUserInfo(
            password = connection.password,
            passphrase = connection.passphrase,
            keyboardInteractiveAnswers = connection.keyboardInteractiveAnswers,
            knownHostsMode = connection.knownHostsMode,
        )
        session.setConfig(Properties().apply {
            put("PreferredAuthentications", connection.authMethod.preferredAuthentications)
            put(
                "StrictHostKeyChecking",
                when (connection.knownHostsMode) {
                    LabSshKnownHostsMode.AcceptNew -> "ask"
                    LabSshKnownHostsMode.Strict -> "yes"
                    LabSshKnownHostsMode.Insecure -> "no"
                },
            )
        })
        return session
    }

    private fun LabSshConnection.addIdentity(jsch: JSch) {
        val passphraseBytes = passphrase?.toByteArray(StandardCharsets.UTF_8)
        val inlinePrivateKeyBytes = privateKeyBytes()
        when {
            inlinePrivateKeyBytes.isNotEmpty() -> jsch.addIdentity(
                "lab-inline-key",
                inlinePrivateKeyBytes,
                publicKey.trim().takeIf(String::isNotBlank)?.toByteArray(StandardCharsets.UTF_8),
                passphraseBytes,
            )

            privateKeyPath.isNotBlank() -> {
                if (passphrase == null) {
                    jsch.addIdentity(File(privateKeyPath).absolutePath)
                } else {
                    jsch.addIdentity(File(privateKeyPath).absolutePath, passphrase.toByteArray(StandardCharsets.UTF_8))
                }
            }
        }
    }

    private fun LabSshRequest.check(startedAt: Long): String = JSONObject().apply {
        put("ok", true)
        putCommonFields(this@check, startedAt)
        jump?.let { put("jump_host", it.connection.host) }
        put("status", "connected")
    }.toString()

    private fun LabSshRequest.exec(session: Session, startedAt: Long): String {
        val commandText = command?.trim()?.takeIf(String::isNotBlank)
            ?: error("command is required for ssh action=exec.")
        val effectiveCommand = workdir
            ?.trim()
            ?.takeIf(String::isNotBlank)
            ?.let { "cd -- ${shellQuote(it)} && $commandText" }
            ?: commandText
        val channel = session.openChannel("exec") as ChannelExec
        val stdout = CappedByteArrayOutputStream(maxCapturedSshOutputBytes(maxOutputChars))
        val stderr = CappedByteArrayOutputStream(maxCapturedSshOutputBytes(maxOutputChars))
        val output = channel.inputStream
        channel.setErrStream(stderr, true)
        channel.setCommand(effectiveCommand)
        val deadline = System.currentTimeMillis() + timeoutMillis
        channel.connect(timeoutMillis)

        var timedOut = false
        val buffer = ByteArray(8192)
        while (!channel.isClosed || output.available() > 0) {
            while (output.available() > 0) {
                val read = output.read(buffer, 0, min(buffer.size, output.available()))
                if (read < 0) break
                stdout.write(buffer, 0, read)
            }
            if (System.currentTimeMillis() > deadline) {
                timedOut = true
                channel.disconnect()
                break
            }
            if (!channel.isClosed) Thread.sleep(25)
        }
        while (output.available() > 0) {
            val read = output.read(buffer, 0, min(buffer.size, output.available()))
            if (read < 0) break
            stdout.write(buffer, 0, read)
        }
        val exitCode = if (timedOut) JSONObject.NULL else channel.exitStatus
        if (!timedOut) channel.disconnect()

        return JSONObject().apply {
            put("ok", !timedOut && channel.exitStatus == 0)
            putCommonFields(this@exec, startedAt)
            put("command", effectiveCommand)
            put("exit_code", exitCode)
            put("timed_out", timedOut)
            put("stdout", truncateForOutput(stdout.toString(StandardCharsets.UTF_8.name()), maxOutputChars))
            put("stderr", truncateForOutput(stderr.toString(StandardCharsets.UTF_8.name()), maxOutputChars))
            put("stdout_truncated", stdout.truncated)
            put("stderr_truncated", stderr.truncated)
        }.toString()
    }

    private fun executeLiveTtyAction(argumentsJson: String): String? {
        val arguments = runCatching { JSONObject(argumentsJson) }.getOrNull()
            ?: error("SSH arguments must be a JSON object.")
        return when (LabSshAction.from(arguments.requiredString("action"))) {
            LabSshAction.TtyWrite -> {
                val ttyId = arguments.requiredString("tty_id")
                val text = arguments.requiredString("text")
                val result = LabSshLiveTtys.write(ttyId, text)
                JSONObject().apply {
                    put("ok", result.ok)
                    put("action", "tty_write")
                    put("tty_id", ttyId)
                    put("running", result.running)
                    put("bytes_written", result.bytesWritten)
                    put("errmsg", result.reason)
                }.toString()
            }
            LabSshAction.TtyRead -> {
                val ttyId = arguments.requiredString("tty_id")
                val maxChars = arguments.optionalInt("max_output_chars", DefaultSshMaxOutputChars)
                    .coerceIn(MinSshMaxOutputChars, MaxSshMaxOutputChars)
                val result = LabSshLiveTtys.read(ttyId, maxChars)
                JSONObject().apply {
                    put("ok", result.ok)
                    put("action", "tty_read")
                    put("tty_id", ttyId)
                    put("running", result.running)
                    put("stdout", result.stdout)
                    put("stderr", "")
                    put("stdout_truncated", result.truncated)
                    put("errmsg", result.reason)
                }.toString()
            }
            LabSshAction.TtyClose -> {
                val ttyId = arguments.requiredString("tty_id")
                val result = LabSshLiveTtys.close(ttyId)
                JSONObject().apply {
                    put("ok", result.ok)
                    put("action", "tty_close")
                    put("tty_id", ttyId)
                    put("running", false)
                    put("errmsg", result.reason)
                }.toString()
            }
            else -> null
        }
    }

    private fun LabSshRequest.openTty(session: Session, startedAt: Long): String {
        val channel = session.openChannel("shell") as ChannelShell
        val stdout = channel.inputStream
        val stdin = channel.outputStream
        return try {
            channel.setPty(true)
            channel.connect(timeoutMillis)
            val ttyId = LabSshLiveTtys.add(
                session = session,
                channel = channel,
                stdin = stdin,
                stdout = stdout,
            )
            JSONObject().apply {
                put("ok", true)
                putCommonFields(this@openTty, startedAt)
                put("action", "tty_open")
                put("tty_id", ttyId)
                put("running", true)
            }.toString()
        } catch (throwable: Throwable) {
            runCatching { channel.disconnect() }
            runCatching { session.disconnect() }
            throw throwable
        }
    }

    private fun LabSshRequest.readFile(session: Session, startedAt: Long): String {
        val remotePath = requiredPath("read_file")
        val channel = connectSftp(session)
        return try {
            val attrs = channel.lstat(remotePath)
            if (attrs.isDir) {
                error("path must be a file for ssh action=read_file.")
            }
            val read = readSftpBytes(
                channel = channel,
                path = remotePath,
                maxBytes = maxCapturedSshOutputBytes(maxOutputChars),
            )
            JSONObject().apply {
                put("ok", true)
                putCommonFields(this@readFile, startedAt)
                put("path", remotePath)
                if (encoding == LabSshReadEncoding.Base64) {
                    val output = boundedBase64Output(
                        bytes = read.bytes,
                        maxChars = maxOutputChars,
                    )
                    put("encoding", "base64")
                    put("content_base64", output.text)
                    put("content_truncated", read.truncated || output.truncated)
                } else {
                    val output = boundedOutputText(
                        text = read.bytes.toString(StandardCharsets.UTF_8),
                        maxChars = maxOutputChars,
                    )
                    put("encoding", "utf8")
                    put("content", output.text)
                    put("content_truncated", read.truncated || output.truncated)
                }
                put("size_bytes", attrs.size)
                put("bytes_read", read.bytes.size)
                put("bytes_truncated", read.truncated)
                put("sha256_complete", !read.truncated)
                if (read.truncated) {
                    put("sha256_available_via", "hash_file")
                } else {
                    put("sha256", sha256Bytes(read.bytes))
                }
            }.toString()
        } finally {
            channel.disconnect()
        }
    }

    private fun LabSshRequest.writeFile(session: Session, startedAt: Long): String {
        val remotePath = requiredPath("write_file")
        val bytes = contentBytes("write_file")
        val channel = connectSftp(session)
        return try {
            ensureRemoteParent(channel, remotePath)
            channel.put(ByteArrayInputStream(bytes), remotePath)
            JSONObject().apply {
                put("ok", true)
                putCommonFields(this@writeFile, startedAt)
                put("path", remotePath)
                put("bytes_written", bytes.size)
                put("sha256", sha256RemoteFile(channel, remotePath))
            }.toString()
        } finally {
            channel.disconnect()
        }
    }

    private fun LabSshRequest.appendFile(session: Session, startedAt: Long): String {
        val remotePath = requiredPath("append_file")
        val bytes = contentBytes("append_file")
        val channel = connectSftp(session)
        return try {
            ensureRemoteParent(channel, remotePath)
            channel.put(ByteArrayInputStream(bytes), remotePath, ChannelSftp.APPEND)
            JSONObject().apply {
                put("ok", true)
                putCommonFields(this@appendFile, startedAt)
                put("path", remotePath)
                put("bytes_appended", bytes.size)
                put("sha256", sha256RemoteFile(channel, remotePath))
            }.toString()
        } finally {
            channel.disconnect()
        }
    }

    private fun LabSshRequest.uploadFile(session: Session, startedAt: Long): String {
        val remotePath = requiredPath("upload_file")
        val localFile = File(expandLocalPath(requiredLocalPath("upload_file")))
        if (!localFile.isFile) {
            error("local_path must be an existing file for ssh action=upload_file.")
        }
        val localSha256 = sha256LocalFile(localFile)
        val channel = connectSftp(session)
        return try {
            ensureRemoteParent(channel, remotePath)
            channel.put(localFile.absolutePath, remotePath)
            val remoteSha256 = sha256RemoteFile(channel, remotePath)
            JSONObject().apply {
                put("ok", true)
                putCommonFields(this@uploadFile, startedAt)
                put("path", remotePath)
                put("local_path", localFile.absolutePath)
                put("bytes_uploaded", localFile.length())
                put("local_sha256", localSha256)
                put("remote_sha256", remoteSha256)
                put("sha256_verified", localSha256 == remoteSha256)
            }.toString()
        } finally {
            channel.disconnect()
        }
    }

    private fun LabSshRequest.downloadFile(session: Session, startedAt: Long): String {
        val remotePath = requiredPath("download_file")
        val localFile = File(expandLocalPath(requiredLocalPath("download_file")))
        localFile.parentFile?.mkdirs()
        val channel = connectSftp(session)
        return try {
            val remoteSha256 = sha256RemoteFile(channel, remotePath)
            channel.get(remotePath, localFile.absolutePath)
            val localSha256 = sha256LocalFile(localFile)
            JSONObject().apply {
                put("ok", true)
                putCommonFields(this@downloadFile, startedAt)
                put("path", remotePath)
                put("local_path", localFile.absolutePath)
                put("bytes_downloaded", localFile.length())
                put("remote_sha256", remoteSha256)
                put("local_sha256", localSha256)
                put("sha256_verified", localSha256 == remoteSha256)
            }.toString()
        } finally {
            channel.disconnect()
        }
    }

    private fun LabSshRequest.uploadDirectory(session: Session, startedAt: Long): String {
        val remotePath = requiredPath("upload_directory")
        val localDirectory = File(expandLocalPath(requiredLocalPath("upload_directory")))
        if (!localDirectory.isDirectory) {
            error("local_path must be an existing directory for ssh action=upload_directory.")
        }
        val channel = connectSftp(session)
        return try {
            val result = uploadLocalDirectory(
                channel = channel,
                localRoot = localDirectory,
                remoteRoot = remotePath,
                maxFiles = maxEntries,
            )
            JSONObject().apply {
                put("ok", true)
                putCommonFields(this@uploadDirectory, startedAt)
                put("path", normalizeRemoteDirectoryPath(remotePath))
                put("local_path", localDirectory.absolutePath)
                put("files_uploaded", result.fileCount)
                put("directories_created", result.directoryCount)
                put("bytes_uploaded", result.byteCount)
                put("sha256_manifest", result.manifest)
            }.toString()
        } finally {
            channel.disconnect()
        }
    }

    private fun LabSshRequest.downloadDirectory(session: Session, startedAt: Long): String {
        val remotePath = requiredPath("download_directory")
        val localDirectory = File(expandLocalPath(requiredLocalPath("download_directory")))
        if (localDirectory.exists() && !localDirectory.isDirectory) {
            error("local_path must be a directory for ssh action=download_directory.")
        }
        val channel = connectSftp(session)
        return try {
            val result = downloadRemoteDirectory(
                channel = channel,
                remoteRoot = remotePath,
                localRoot = localDirectory,
                maxFiles = maxEntries,
            )
            JSONObject().apply {
                put("ok", true)
                putCommonFields(this@downloadDirectory, startedAt)
                put("path", normalizeRemoteDirectoryPath(remotePath))
                put("local_path", localDirectory.absolutePath)
                put("files_downloaded", result.fileCount)
                put("directories_created", result.directoryCount)
                put("bytes_downloaded", result.byteCount)
                put("sha256_manifest", result.manifest)
            }.toString()
        } finally {
            channel.disconnect()
        }
    }

    private fun LabSshRequest.hashFile(session: Session, startedAt: Long): String {
        val remotePath = requiredPath("hash_file")
        val channel = connectSftp(session)
        return try {
            val attrs = channel.lstat(remotePath)
            if (attrs.isDir) {
                error("path must be a file for ssh action=hash_file.")
            }
            JSONObject().apply {
                put("ok", true)
                putCommonFields(this@hashFile, startedAt)
                put("path", remotePath)
                put("hash_algorithm", "sha256")
                put("sha256", sha256RemoteFile(channel, remotePath))
                put("size", attrs.size)
            }.toString()
        } finally {
            channel.disconnect()
        }
    }

    private fun LabSshRequest.list(session: Session, startedAt: Long): String {
        val remotePath = requiredPath("list")
        val channel = connectSftp(session)
        return try {
            val rawEntries = channel.ls(remotePath)
            val entries = JSONArray()
            for (index in 0 until min(rawEntries.size, maxEntries)) {
                val entry = rawEntries[index] as ChannelSftp.LsEntry
                entries.put(JSONObject().apply {
                    put("name", entry.filename)
                    put("type", entry.attrs.remoteType())
                    put("size", entry.attrs.size)
                    put("permissions", entry.attrs.permissionsString)
                    put("mtime", entry.attrs.mTime)
                })
            }
            JSONObject().apply {
                put("ok", true)
                putCommonFields(this@list, startedAt)
                put("path", remotePath)
                put("entries", entries)
                put("truncated", rawEntries.size > maxEntries)
            }.toString()
        } finally {
            channel.disconnect()
        }
    }

    private fun LabSshRequest.stat(session: Session, startedAt: Long): String {
        val remotePath = requiredPath("stat")
        val channel = connectSftp(session)
        return try {
            val attrs = channel.lstat(remotePath)
            JSONObject().apply {
                put("ok", true)
                putCommonFields(this@stat, startedAt)
                put("path", remotePath)
                putSftpAttrs(attrs)
            }.toString()
        } finally {
            channel.disconnect()
        }
    }

    private fun LabSshRequest.mkdir(session: Session, startedAt: Long): String {
        val remotePath = requiredPath("mkdir")
        val channel = connectSftp(session)
        return try {
            mkdirs(channel, remotePath)
            JSONObject().apply {
                put("ok", true)
                putCommonFields(this@mkdir, startedAt)
                put("path", remotePath)
            }.toString()
        } finally {
            channel.disconnect()
        }
    }

    private fun LabSshRequest.move(session: Session, startedAt: Long): String {
        val remotePath = requiredPath("move")
        val targetPath = requiredDestinationPath("move")
        val channel = connectSftp(session)
        return try {
            ensureRemoteParent(channel, targetPath)
            channel.rename(remotePath, targetPath)
            JSONObject().apply {
                put("ok", true)
                putCommonFields(this@move, startedAt)
                put("path", remotePath)
                put("destination_path", targetPath)
            }.toString()
        } finally {
            channel.disconnect()
        }
    }

    private fun LabSshRequest.chmod(session: Session, startedAt: Long): String {
        val remotePath = requiredPath("chmod")
        val mode = permissions ?: error("permissions is required for ssh action=chmod.")
        val channel = connectSftp(session)
        return try {
            channel.chmod(mode, remotePath)
            val attrs = channel.lstat(remotePath)
            JSONObject().apply {
                put("ok", true)
                putCommonFields(this@chmod, startedAt)
                put("path", remotePath)
                put("permissions_octal", Integer.toOctalString(mode))
                putSftpAttrs(attrs)
            }.toString()
        } finally {
            channel.disconnect()
        }
    }

    private fun LabSshRequest.delete(session: Session, startedAt: Long): String {
        val remotePath = requiredPath("delete")
        val channel = connectSftp(session)
        return try {
            val attrs = channel.lstat(remotePath)
            if (attrs.isDir) {
                if (recursive) {
                    deleteSftpDirectoryRecursive(channel, remotePath)
                } else {
                    channel.rmdir(remotePath)
                }
            } else {
                channel.rm(remotePath)
            }
            JSONObject().apply {
                put("ok", true)
                putCommonFields(this@delete, startedAt)
                put("path", remotePath)
                put("deleted_type", attrs.remoteType())
                put("recursive", recursive)
            }.toString()
        } finally {
            channel.disconnect()
        }
    }

    private fun LabSshRequest.connectSftp(session: Session): ChannelSftp {
        val channel = session.openChannel("sftp") as ChannelSftp
        channel.connect(timeoutMillis)
        return channel
    }

    private fun LabSshRequest.requiredPath(actionName: String): String =
        path?.trim()?.takeIf(String::isNotBlank)
            ?: error("path is required for ssh action=$actionName.")

    private fun LabSshRequest.requiredDestinationPath(actionName: String): String =
        destinationPath?.trim()?.takeIf(String::isNotBlank)
            ?: error("destination_path is required for ssh action=$actionName.")

    private fun LabSshRequest.requiredLocalPath(actionName: String): String =
        localPath?.trim()?.takeIf(String::isNotBlank)
            ?: error("local_path is required for ssh action=$actionName.")

    private fun LabSshRequest.contentBytes(actionName: String): ByteArray {
        contentBase64?.takeIf(String::isNotBlank)?.let { encoded ->
            return runCatching { Base64.getDecoder().decode(encoded.trim()) }
                .getOrElse { error("content_base64 is not valid Base64.") }
        }
        return content
            ?.toByteArray(StandardCharsets.UTF_8)
            ?: error("content or content_base64 is required for ssh action=$actionName.")
    }

    private fun JSONObject.putCommonFields(request: LabSshRequest, startedAt: Long) {
        put("action", request.action.storageValue)
        put("host", request.connection.host)
        put("port", request.connection.port)
        put("user", request.connection.user)
        put("duration_ms", max(0L, System.currentTimeMillis() - startedAt))
        request.jump?.let { jump -> put("jump_host", jump.connection.host) }
    }

    private fun JSONObject.putSftpAttrs(attrs: SftpATTRS) {
        put("type", attrs.remoteType())
        put("size", attrs.size)
        put("permissions", attrs.permissionsString)
        put("permissions_octal", Integer.toOctalString(attrs.permissions and MaxSftpPermissions))
        put("mtime", attrs.mTime)
        put("atime", attrs.aTime)
    }
}

internal enum class LabSshAction(val storageValue: String) {
    Check("check"),
    Exec("exec"),
    TtyOpen("tty_open"),
    TtyWrite("tty_write"),
    TtyRead("tty_read"),
    TtyClose("tty_close"),
    ReadFile("read_file"),
    WriteFile("write_file"),
    AppendFile("append_file"),
    UploadFile("upload_file"),
    DownloadFile("download_file"),
    UploadDirectory("upload_directory"),
    DownloadDirectory("download_directory"),
    HashFile("hash_file"),
    List("list"),
    Stat("stat"),
    Mkdir("mkdir"),
    Move("move"),
    Chmod("chmod"),
    Delete("delete");

    companion object {
        fun from(value: String): LabSshAction = entries.firstOrNull {
            it.storageValue == value.trim().lowercase()
        } ?: error("Unsupported ssh action '$value'.")
    }
}

private object LabSshLiveTtys {
    private val sessions = ConcurrentHashMap<String, LabSshLiveTty>()

    fun add(
        session: Session,
        channel: ChannelShell,
        stdin: OutputStream,
        stdout: InputStream,
    ): String {
        val id = "tty_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        sessions[id] = LabSshLiveTty(
            session = session,
            channel = channel,
            stdin = stdin,
            stdout = stdout,
        )
        return id
    }

    fun write(
        id: String,
        text: String,
    ): LabSshLiveTtyWriteResult {
        val tty = sessions[id] ?: return LabSshLiveTtyWriteResult(
            ok = false,
            reason = "tty_not_found",
            running = false,
        )
        return synchronized(tty) {
            if (!tty.running) {
                return@synchronized LabSshLiveTtyWriteResult(
                    ok = false,
                    reason = "tty_closed",
                    running = false,
                )
            }
            val bytes = text.toByteArray(StandardCharsets.UTF_8)
            tty.stdin.write(bytes)
            tty.stdin.flush()
            LabSshLiveTtyWriteResult(
                ok = true,
                reason = "ok",
                running = tty.running,
                bytesWritten = bytes.size,
            )
        }
    }

    fun read(
        id: String,
        maxChars: Int,
    ): LabSshLiveTtyReadResult {
        val tty = sessions[id] ?: return LabSshLiveTtyReadResult(
            ok = false,
            reason = "tty_not_found",
            running = false,
        )
        return synchronized(tty) {
            val output = CappedByteArrayOutputStream(maxCapturedSshOutputBytes(maxChars))
            val buffer = ByteArray(8192)
            while (tty.stdout.available() > 0) {
                val read = tty.stdout.read(buffer, 0, min(buffer.size, tty.stdout.available()))
                if (read < 0) break
                output.write(buffer, 0, read)
            }
            LabSshLiveTtyReadResult(
                ok = true,
                reason = "ok",
                running = tty.running,
                stdout = truncateForOutput(output.toString(StandardCharsets.UTF_8.name()), maxChars),
                truncated = output.truncated,
            )
        }
    }

    fun close(id: String): LabSshLiveTtySimpleResult {
        val tty = sessions.remove(id) ?: return LabSshLiveTtySimpleResult(
            ok = false,
            reason = "tty_not_found",
            running = false,
        )
        synchronized(tty) {
            runCatching { tty.channel.disconnect() }
            runCatching { tty.session.disconnect() }
        }
        return LabSshLiveTtySimpleResult(
            ok = true,
            reason = "ok",
            running = false,
        )
    }
}

private data class LabSshLiveTty(
    val session: Session,
    val channel: ChannelShell,
    val stdin: OutputStream,
    val stdout: InputStream,
) {
    val running: Boolean
        get() = session.isConnected && channel.isConnected && !channel.isClosed
}

private data class LabSshLiveTtyWriteResult(
    val ok: Boolean,
    val reason: String,
    val running: Boolean,
    val bytesWritten: Int = 0,
)

private data class LabSshLiveTtyReadResult(
    val ok: Boolean,
    val reason: String,
    val running: Boolean,
    val stdout: String = "",
    val truncated: Boolean = false,
)

private data class LabSshLiveTtySimpleResult(
    val ok: Boolean,
    val reason: String,
    val running: Boolean,
)

internal enum class LabSshAuthMethod(
    val storageValue: String,
    val preferredAuthentications: String,
) {
    Auto("auto", "publickey,password,keyboard-interactive,gssapi-with-mic,none"),
    Password("password", "password"),
    PublicKey("public_key", "publickey"),
    KeyboardInteractive("keyboard_interactive", "keyboard-interactive"),
    GssapiWithMic("gssapi_with_mic", "gssapi-with-mic"),
    None("none", "none");

    companion object {
        fun from(value: String?): LabSshAuthMethod {
            val normalized = value
                ?.trim()
                ?.lowercase()
                ?.replace('-', '_')
                ?.takeIf(String::isNotBlank)
                ?: "auto"
            val aliased = when (normalized) {
                "publickey", "key", "private_key" -> "public_key"
                "keyboardinteractive", "keyboard_interactive" -> "keyboard_interactive"
                "gssapi", "gssapi_with_mic", "gssapiwithmic" -> "gssapi_with_mic"
                "no_auth", "none_auth" -> "none"
                else -> normalized
            }
            return entries.firstOrNull { it.storageValue == aliased }
                ?: error("auth_method must be auto, password, public_key, keyboard_interactive, gssapi_with_mic, or none.")
        }

        fun fromPreferredAuthentications(value: String): LabSshAuthMethod? {
            val methods = value
                .split(',', ' ', ';')
                .map { method ->
                    method
                        .trim()
                        .lowercase()
                        .replace('-', '_')
                }
                .filter(String::isNotBlank)
            return when {
                methods.contains("publickey") || methods.contains("public_key") -> PublicKey
                methods.contains("password") -> Password
                methods.contains("keyboard_interactive") || methods.contains("keyboardinteractive") -> KeyboardInteractive
                methods.contains("gssapi_with_mic") || methods.contains("gssapiwithmic") || methods.contains("gssapi") -> GssapiWithMic
                methods.contains("none") -> None
                else -> null
            }
        }
    }
}

private fun LabSshConnection.privateKeyBytes(): ByteArray {
    privateKey.takeIf(String::isNotBlank)?.let { return it.toByteArray(StandardCharsets.UTF_8) }
    privateKeyBase64.takeIf(String::isNotBlank)?.let { encoded ->
        return runCatching { Base64.getDecoder().decode(encoded.trim()) }
            .getOrElse { error("private_key_base64 is not valid Base64.") }
    }
    return ByteArray(0)
}

internal enum class LabSshKnownHostsMode(val storageValue: String) {
    AcceptNew("accept_new"),
    Strict("strict"),
    Insecure("insecure");

    companion object {
        fun from(value: String?): LabSshKnownHostsMode {
            val normalized = value?.trim()?.lowercase()?.takeIf(String::isNotBlank) ?: "accept_new"
            return entries.firstOrNull { it.storageValue == normalized }
                ?: error("known_hosts must be accept_new, strict, or insecure.")
        }

        fun fromStrictHostKeyChecking(value: String): LabSshKnownHostsMode? {
            val normalized = value
                .trim()
                .lowercase()
                .replace("_", "-")
            return when (normalized) {
                "yes", "true", "on" -> Strict
                "no", "false", "off" -> Insecure
                "accept-new", "ask" -> AcceptNew
                else -> null
            }
        }
    }
}

internal data class LabSshRequest(
    val action: LabSshAction,
    val connection: LabSshConnection,
    val jump: LabSshJump?,
    val command: String?,
    val workdir: String?,
    val path: String?,
    val destinationPath: String?,
    val localPath: String?,
    val content: String?,
    val contentBase64: String?,
    val encoding: LabSshReadEncoding,
    val permissions: Int?,
    val recursive: Boolean,
    val timeoutMillis: Int,
    val maxOutputChars: Int,
    val maxEntries: Int,
)

internal enum class LabSshReadEncoding(val storageValue: String) {
    Utf8("utf8"),
    Base64("base64");

    companion object {
        fun from(value: String?): LabSshReadEncoding {
            val normalized = value?.trim()?.lowercase()?.takeIf(String::isNotBlank) ?: "utf8"
            return entries.firstOrNull { it.storageValue == normalized }
                ?: error("encoding must be utf8 or base64.")
        }
    }
}

internal data class LabSshJump(
    val connection: LabSshConnection,
)

internal data class LabSshConnection(
    val host: String,
    val port: Int,
    val user: String,
    val authMethod: LabSshAuthMethod,
    val password: String?,
    val privateKey: String,
    val privateKeyBase64: String,
    val privateKeyPath: String,
    val publicKey: String,
    val passphrase: String?,
    val keyboardInteractiveAnswers: List<String>,
    val knownHostsMode: LabSshKnownHostsMode,
    val knownHostsPath: String?,
    val knownHostsData: String,
)

internal fun parseLabSshRequest(argumentsJson: String): LabSshRequest {
    val arguments = runCatching { JSONObject(argumentsJson) }.getOrElse {
        error("SSH arguments must be a JSON object.")
    }
    val action = LabSshAction.from(arguments.requiredString("action"))
    val target = arguments.firstString("target", "uri", "connection")
    val parsedTarget = parseSshTarget(target)
    val sshConfigData = arguments.firstString("ssh_config_data", "config_data", "config")
        .ifBlank {
            arguments.firstString("ssh_config_path", "config_path")
                .ifBlank { parsedTarget.configPath }
                .takeIf(String::isNotBlank)
                ?.let(::readOpenSshConfigFile)
                .orEmpty()
        }
    val requestedHost = arguments.firstString("host", "hostname")
        .ifBlank { parsedTarget.host }
    val targetConfig = resolveOpenSshConfig(sshConfigData, requestedHost)
    val host = targetConfig.hostName
        .ifBlank { requestedHost }
        .ifBlank { error("host is required for ssh. Provide host, hostname, target, uri, or connection.") }
    val user = arguments.firstString("user", "username")
        .ifBlank { parsedTarget.user }
        .ifBlank { targetConfig.user }
        .ifBlank { error("user is required for ssh. Provide user, username, or a user@host target.") }
    val port = arguments
        .optionalIntOrNull("port")
        ?: parsedTarget.port
        ?: targetConfig.port
        ?: DefaultSshPort
    val timeoutMillis = arguments
        .optionalInt("timeout_ms", DefaultSshTimeoutMillis)
        .coerceIn(MinSshTimeoutMillis, MaxSshTimeoutMillis)
    val maxOutputChars = arguments
        .optionalInt("max_output_chars", DefaultSshMaxOutputChars)
        .coerceIn(MinSshMaxOutputChars, MaxSshMaxOutputChars)
    val maxEntries = arguments
        .optionalInt("max_entries", DefaultSshMaxListEntries)
        .coerceIn(1, MaxSshListEntries)
    val connection = LabSshConnection(
        host = host,
        port = port.coerceIn(MinSshPort, MaxSshPort),
        user = user,
        authMethod = arguments.optionalString("auth_method")
            .takeIf(String::isNotBlank)
            ?.let(LabSshAuthMethod::from)
            ?: parsedTarget.authMethod
            ?: targetConfig.authMethod
            ?: LabSshAuthMethod.Auto,
        password = arguments.optionalSecret("password") ?: parsedTarget.password,
        privateKey = arguments.firstString("private_key", "key"),
        privateKeyBase64 = arguments.firstString("private_key_base64", "key_base64"),
        privateKeyPath = arguments.firstString("private_key_path", "identity_file", "key_path")
            .ifBlank { parsedTarget.privateKeyPath }
            .ifBlank { targetConfig.privateKeyPath },
        publicKey = arguments.optionalString("public_key"),
        passphrase = arguments.optionalSecret("passphrase"),
        keyboardInteractiveAnswers = arguments.optionalStringList("keyboard_interactive_answers"),
        knownHostsMode = arguments.optionalString("known_hosts")
            .takeIf(String::isNotBlank)
            ?.let(LabSshKnownHostsMode::from)
            ?: parsedTarget.knownHostsMode
            ?: targetConfig.knownHostsMode
            ?: LabSshKnownHostsMode.AcceptNew,
        knownHostsPath = arguments.optionalString("known_hosts_path")
            .ifBlank { targetConfig.knownHostsPath }
            .takeIf(String::isNotBlank),
        knownHostsData = arguments.optionalString("known_hosts_data"),
    )

    return LabSshRequest(
        action = action,
        connection = connection,
        jump = parseLabSshJump(
            arguments = arguments,
            fallbackUser = user,
            fallbackTarget = parsedTarget.jumpTarget.ifBlank { targetConfig.jumpTarget },
            sshConfigData = sshConfigData,
        ),
        command = arguments.optionalString("command").takeIf(String::isNotBlank)
            ?: parsedTarget.remoteCommand.takeIf(String::isNotBlank),
        workdir = arguments.optionalString("workdir").takeIf(String::isNotBlank),
        path = arguments.optionalString("path").takeIf(String::isNotBlank),
        destinationPath = arguments.firstString("destination_path", "to_path", "new_path")
            .takeIf(String::isNotBlank),
        localPath = arguments.firstString(
            "local_path",
            "local_source_path",
            "local_destination_path",
            "download_path",
        ).takeIf(String::isNotBlank),
        content = if (arguments.has("content") && !arguments.isNull("content")) arguments.optString("content") else null,
        contentBase64 = arguments.optionalSecret("content_base64"),
        encoding = LabSshReadEncoding.from(arguments.optionalString("encoding")),
        permissions = arguments.optionalSftpPermissions(),
        recursive = arguments.optionalBoolean("recursive", false),
        timeoutMillis = timeoutMillis,
        maxOutputChars = maxOutputChars,
        maxEntries = maxEntries,
    )
}

private fun parseLabSshJump(
    arguments: JSONObject,
    fallbackUser: String,
    fallbackTarget: String = "",
    sshConfigData: String = "",
): LabSshJump? {
    val target = arguments.firstString("jump_target", "proxy_jump")
        .ifBlank { fallbackTarget }
    val hostText = arguments.firstString("jump_host", "bastion_host")
    if (target.isBlank() && hostText.isBlank()) return null
    val parsedTarget = parseSshTarget(target.ifBlank { hostText })
    val targetConfig = resolveOpenSshConfig(sshConfigData, parsedTarget.host)
    val host = hostText
        .takeIf { target.isBlank() && it.isNotBlank() && "@" !in it && !it.startsWith("ssh://", ignoreCase = true) }
        ?: targetConfig.hostName.ifBlank { parsedTarget.host }
    if (host.isBlank()) {
        error("jump_host or jump_target must include a jump host.")
    }
    val user = arguments.optionalString("jump_user")
        .ifBlank { parsedTarget.user }
        .ifBlank { targetConfig.user }
        .ifBlank { fallbackUser }
    val port = arguments
        .optionalIntOrNull("jump_port")
        ?: parsedTarget.port
        ?: targetConfig.port
        ?: DefaultSshPort
    return LabSshJump(
        connection = LabSshConnection(
            host = host,
            port = port.coerceIn(MinSshPort, MaxSshPort),
            user = user,
            authMethod = arguments.optionalString("jump_auth_method")
                .takeIf(String::isNotBlank)
                ?.let(LabSshAuthMethod::from)
                ?: parsedTarget.authMethod
                ?: targetConfig.authMethod
                ?: LabSshAuthMethod.Auto,
            password = arguments.optionalSecret("jump_password") ?: parsedTarget.password,
            privateKey = arguments.optionalString("jump_private_key"),
            privateKeyBase64 = arguments.optionalString("jump_private_key_base64"),
            privateKeyPath = arguments.optionalString("jump_private_key_path")
                .ifBlank { parsedTarget.privateKeyPath }
                .ifBlank { targetConfig.privateKeyPath },
            publicKey = arguments.optionalString("jump_public_key"),
            passphrase = arguments.optionalSecret("jump_passphrase"),
            keyboardInteractiveAnswers = arguments.optionalStringList("jump_keyboard_interactive_answers"),
            knownHostsMode = arguments.optionalString("jump_known_hosts")
                .takeIf(String::isNotBlank)
                ?.let(LabSshKnownHostsMode::from)
                ?: parsedTarget.knownHostsMode
                ?: targetConfig.knownHostsMode
                ?: LabSshKnownHostsMode.AcceptNew,
            knownHostsPath = arguments.optionalString("jump_known_hosts_path")
                .ifBlank { targetConfig.knownHostsPath }
                .takeIf(String::isNotBlank),
            knownHostsData = arguments.optionalString("jump_known_hosts_data"),
        ),
    )
}

internal data class ParsedSshTarget(
    val host: String = "",
    val port: Int? = null,
    val user: String = "",
    val password: String? = null,
    val privateKeyPath: String = "",
    val jumpTarget: String = "",
    val configPath: String = "",
    val remoteCommand: String = "",
    val authMethod: LabSshAuthMethod? = null,
    val knownHostsMode: LabSshKnownHostsMode? = null,
)

internal fun parseSshTarget(rawValue: String): ParsedSshTarget {
    val raw = rawValue.trim()
    if (raw.isBlank()) return ParsedSshTarget()
    parseSshUri(raw)?.let { return it }
    parseSshCommand(raw)?.let { return it }
    return parseSshPlainTarget(raw)
}

private fun parseSshUri(raw: String): ParsedSshTarget? {
    if (!raw.startsWith("ssh://", ignoreCase = true)) return null
    val uri = runCatching { URI(raw) }.getOrElse {
        error("ssh uri is not valid.")
    }
    val host = uri.host.orEmpty().trim('[', ']')
    if (host.isBlank()) error("ssh uri must include a host.")
    val userInfo = uri.rawUserInfo.orEmpty()
    val user = userInfo.substringBefore(':').urlDecode()
    val password = userInfo
        .substringAfter(':', "")
        .takeIf { ':' in userInfo }
        ?.urlDecode()
        ?.takeIf(String::isNotEmpty)
    return ParsedSshTarget(
        host = host,
        port = uri.port.takeIf { it in MinSshPort..MaxSshPort },
        user = user,
        password = password,
    )
}

private fun parseSshCommand(raw: String): ParsedSshTarget? {
    val tokens = splitSshCommandLine(raw)
    if (tokens.firstOrNull()?.substringAfterLast('/') != "ssh") return null
    var index = 1
    var selected = ""
    var port: Int? = null
    var loginUser = ""
    var privateKeyPath = ""
    var jumpTarget = ""
    var configPath = ""
    val remoteCommandTokens = mutableListOf<String>()
    var authMethod: LabSshAuthMethod? = null
    var knownHostsMode: LabSshKnownHostsMode? = null
    while (index < tokens.size) {
        val token = tokens[index]
        if (selected.isNotBlank()) {
            remoteCommandTokens += token
            index += 1
            continue
        }
        when {
            token == "-p" -> {
                port = tokens.getOrNull(index + 1)?.toIntOrNull()
                index += 2
            }
            token == "-l" -> {
                loginUser = tokens.getOrNull(index + 1).orEmpty()
                index += 2
            }
            token == "-i" -> {
                privateKeyPath = tokens.getOrNull(index + 1).orEmpty()
                index += 2
            }
            token == "-J" -> {
                jumpTarget = normalizeSshJumpTarget(tokens.getOrNull(index + 1).orEmpty())
                index += 2
            }
            token == "-F" -> {
                configPath = normalizeSshConfigPath(tokens.getOrNull(index + 1).orEmpty())
                index += 2
            }
            token == "-o" -> {
                val option = tokens.getOrNull(index + 1).orEmpty()
                val parsedOption = parseOpenSshOption(option)
                port = parsedOption.port ?: port
                loginUser = parsedOption.user.ifBlank { loginUser }
                privateKeyPath = parsedOption.privateKeyPath.ifBlank { privateKeyPath }
                jumpTarget = parsedOption.jumpTarget.ifBlank { jumpTarget }
                authMethod = parsedOption.authMethod ?: authMethod
                knownHostsMode = parsedOption.knownHostsMode ?: knownHostsMode
                index += 2
            }
            token == "-S" || token == "-W" ||
                token == "-b" || token == "-c" || token == "-D" ||
                token == "-E" || token == "-I" || token == "-L" ||
                token == "-m" || token == "-O" || token == "-Q" ||
                token == "-R" || token == "-w" -> index += 2
            token.startsWith("-p") && token.length > 2 -> {
                port = token.drop(2).trimStart('=').toIntOrNull()
                index += 1
            }
            token.startsWith("-l") && token.length > 2 -> {
                loginUser = token.drop(2).trimStart('=')
                index += 1
            }
            token.startsWith("-i") && token.length > 2 -> {
                privateKeyPath = token.drop(2).trimStart('=')
                index += 1
            }
            token.startsWith("-J") && token.length > 2 -> {
                jumpTarget = normalizeSshJumpTarget(token.drop(2).trimStart('='))
                index += 1
            }
            token.startsWith("-F") && token.length > 2 -> {
                configPath = normalizeSshConfigPath(token.drop(2).trimStart('='))
                index += 1
            }
            token.startsWith("-o") && token.length > 2 -> {
                val parsedOption = parseOpenSshOption(token.drop(2).trimStart('='))
                port = parsedOption.port ?: port
                loginUser = parsedOption.user.ifBlank { loginUser }
                privateKeyPath = parsedOption.privateKeyPath.ifBlank { privateKeyPath }
                jumpTarget = parsedOption.jumpTarget.ifBlank { jumpTarget }
                authMethod = parsedOption.authMethod ?: authMethod
                knownHostsMode = parsedOption.knownHostsMode ?: knownHostsMode
                index += 1
            }
            token.startsWith("-") -> index += 1
            else -> {
                if (selected.isBlank()) {
                    selected = token
                } else {
                    remoteCommandTokens += token
                }
                index += 1
            }
        }
    }
    val parsed = parseSshPlainTarget(selected.ifBlank { raw.removePrefix("ssh").trim() })
    return parsed.copy(
        port = port?.takeIf { it in MinSshPort..MaxSshPort } ?: parsed.port,
        user = parsed.user.ifBlank { loginUser },
        privateKeyPath = parsed.privateKeyPath.ifBlank { privateKeyPath },
        jumpTarget = parsed.jumpTarget.ifBlank { jumpTarget },
        configPath = parsed.configPath.ifBlank { configPath },
        remoteCommand = parsed.remoteCommand.ifBlank { remoteCommandTokens.joinToString(" ") },
        authMethod = parsed.authMethod ?: authMethod,
        knownHostsMode = parsed.knownHostsMode ?: knownHostsMode,
    )
}

internal fun splitSshCommandLine(raw: String): List<String> {
    val tokens = mutableListOf<String>()
    val current = StringBuilder()
    var quote: Char? = null
    var escaped = false
    raw.forEach { char ->
        when {
            escaped -> {
                current.append(char)
                escaped = false
            }
            char == '\\' && quote != '\'' -> escaped = true
            quote != null -> {
                if (char == quote) {
                    quote = null
                } else {
                    current.append(char)
                }
            }
            char == '\'' || char == '"' -> quote = char
            char.isWhitespace() -> {
                if (current.isNotEmpty()) {
                    tokens += current.toString()
                    current.clear()
                }
            }
            else -> current.append(char)
        }
    }
    if (escaped) current.append('\\')
    if (current.isNotEmpty()) tokens += current.toString()
    return tokens
}

private data class ParsedOpenSshOption(
    val port: Int? = null,
    val user: String = "",
    val privateKeyPath: String = "",
    val jumpTarget: String = "",
    val authMethod: LabSshAuthMethod? = null,
    val knownHostsMode: LabSshKnownHostsMode? = null,
)

private fun parseOpenSshOption(raw: String): ParsedOpenSshOption {
    val text = raw.trim()
    if (text.isBlank()) return ParsedOpenSshOption()
    val key = text.substringBefore('=').trim()
    val value = text.substringAfter('=', "").trim()
    if (key.isBlank() || value.isBlank()) return ParsedOpenSshOption()
    val normalizedKey = key
        .lowercase()
        .replace("-", "")
        .replace("_", "")
    return when (normalizedKey) {
        "port" -> ParsedOpenSshOption(port = value.toIntOrNull()?.takeIf { it in MinSshPort..MaxSshPort })
        "user" -> ParsedOpenSshOption(user = value)
        "identityfile" -> ParsedOpenSshOption(privateKeyPath = value)
        "proxyjump" -> ParsedOpenSshOption(jumpTarget = normalizeSshJumpTarget(value))
        "preferredauthentications" -> ParsedOpenSshOption(
            authMethod = LabSshAuthMethod.fromPreferredAuthentications(value)
        )
        "stricthostkeychecking" -> ParsedOpenSshOption(
            knownHostsMode = LabSshKnownHostsMode.fromStrictHostKeyChecking(value)
        )
        else -> ParsedOpenSshOption()
    }
}

private data class OpenSshConfigBlock(
    val patterns: List<String>,
    val options: Map<String, String>,
)

private data class OpenSshConfigResolution(
    val hostName: String = "",
    val user: String = "",
    val port: Int? = null,
    val privateKeyPath: String = "",
    val jumpTarget: String = "",
    val authMethod: LabSshAuthMethod? = null,
    val knownHostsMode: LabSshKnownHostsMode? = null,
    val knownHostsPath: String = "",
)

private fun readOpenSshConfigFile(path: String): String {
    val file = File(expandLocalPath(path))
    return if (file.isFile) file.readText() else ""
}

private fun expandLocalPath(path: String): String {
    val trimmed = path.trim()
    if (!trimmed.startsWith("~/")) return trimmed
    val home = System.getProperty("user.home").orEmpty().ifBlank { File(".").absolutePath }
    return "$home/${trimmed.removePrefix("~/")}"
}

private fun resolveOpenSshConfig(
    configData: String,
    host: String,
): OpenSshConfigResolution {
    val lookupHost = host.trim()
    if (configData.isBlank() || lookupHost.isBlank()) return OpenSshConfigResolution()
    var hostName = ""
    var user = ""
    var port: Int? = null
    var privateKeyPath = ""
    var jumpTarget = ""
    var authMethod: LabSshAuthMethod? = null
    var knownHostsMode: LabSshKnownHostsMode? = null
    var knownHostsPath = ""

    parseOpenSshConfigBlocks(configData)
        .filter { block -> openSshHostPatternsMatch(block.patterns, lookupHost) }
        .forEach { block ->
            block.options["hostname"]?.let { if (hostName.isBlank()) hostName = it }
            block.options["user"]?.let { if (user.isBlank()) user = it }
            block.options["port"]?.toIntOrNull()?.takeIf { it in MinSshPort..MaxSshPort }?.let {
                if (port == null) port = it
            }
            block.options["identityfile"]?.let { if (privateKeyPath.isBlank() && !it.equals("none", ignoreCase = true)) privateKeyPath = it }
            block.options["proxyjump"]?.let { if (jumpTarget.isBlank()) jumpTarget = normalizeSshJumpTarget(it) }
            block.options["preferredauthentications"]?.let {
                if (authMethod == null) authMethod = LabSshAuthMethod.fromPreferredAuthentications(it)
            }
            block.options["stricthostkeychecking"]?.let {
                if (knownHostsMode == null) knownHostsMode = LabSshKnownHostsMode.fromStrictHostKeyChecking(it)
            }
            block.options["userknownhostsfile"]?.let {
                if (knownHostsPath.isBlank() && !it.equals("none", ignoreCase = true)) knownHostsPath = it
            }
        }

    return OpenSshConfigResolution(
        hostName = hostName,
        user = user,
        port = port,
        privateKeyPath = privateKeyPath,
        jumpTarget = jumpTarget,
        authMethod = authMethod,
        knownHostsMode = knownHostsMode,
        knownHostsPath = knownHostsPath,
    )
}

private fun parseOpenSshConfigBlocks(configData: String): List<OpenSshConfigBlock> {
    val blocks = mutableListOf<OpenSshConfigBlock>()
    var activePatterns = emptyList<String>()
    var activeOptions = linkedMapOf<String, String>()

    fun flush() {
        if (activePatterns.isNotEmpty()) {
            blocks += OpenSshConfigBlock(activePatterns, activeOptions.toMap())
        }
        activePatterns = emptyList()
        activeOptions = linkedMapOf()
    }

    configData.lineSequence().forEach { rawLine ->
        val line = stripOpenSshConfigComment(rawLine).trim()
        if (line.isBlank()) return@forEach
        val tokens = splitSshCommandLine(line)
        if (tokens.isEmpty()) return@forEach
        val rawKey = tokens.first()
        val key = rawKey.substringBefore('=')
            .trim()
            .lowercase()
            .replace("-", "")
            .replace("_", "")
        val inlineValue = rawKey.substringAfter('=', "").takeIf { '=' in rawKey }
        if (key == "host") {
            flush()
            activePatterns = if (inlineValue != null) {
                inlineValue.split(Regex("\\s+")).filter(String::isNotBlank)
            } else {
                tokens.drop(1)
            }
            return@forEach
        }
        if (key == "match") {
            flush()
            return@forEach
        }
        if (activePatterns.isEmpty()) return@forEach
        val value = inlineValue ?: tokens.drop(1).joinToString(" ")
        if (value.isNotBlank() && key !in activeOptions) {
            activeOptions[key] = value
        }
    }
    flush()
    return blocks
}

private fun stripOpenSshConfigComment(line: String): String {
    val result = StringBuilder()
    var quote: Char? = null
    var escaped = false
    line.forEach { char ->
        when {
            escaped -> {
                result.append(char)
                escaped = false
            }
            char == '\\' && quote != '\'' -> {
                result.append(char)
                escaped = true
            }
            quote != null -> {
                if (char == quote) quote = null
                result.append(char)
            }
            char == '\'' || char == '"' -> {
                quote = char
                result.append(char)
            }
            char == '#' -> return result.toString()
            else -> result.append(char)
        }
    }
    return result.toString()
}

private fun openSshHostPatternsMatch(
    patterns: List<String>,
    host: String,
): Boolean {
    var matched = false
    patterns.forEach { pattern ->
        val negated = pattern.startsWith("!")
        val rawPattern = if (negated) pattern.drop(1) else pattern
        if (openSshHostPatternMatches(rawPattern, host)) {
            if (negated) return false
            matched = true
        }
    }
    return matched
}

private fun openSshHostPatternMatches(
    pattern: String,
    host: String,
): Boolean {
    val regex = buildString {
        append("^")
        pattern.forEach { char ->
            when (char) {
                '*' -> append(".*")
                '?' -> append(".")
                else -> append(Regex.escape(char.toString()))
            }
        }
        append("$")
    }.toRegex(RegexOption.IGNORE_CASE)
    return regex.matches(host)
}

private fun normalizeSshJumpTarget(value: String): String {
    val trimmed = value.trim()
    return if (trimmed.equals("none", ignoreCase = true)) "" else trimmed
}

private fun normalizeSshConfigPath(value: String): String {
    val trimmed = value.trim()
    return if (trimmed.equals("none", ignoreCase = true)) "" else trimmed
}

private fun parseSshPlainTarget(rawTarget: String): ParsedSshTarget {
    val raw = rawTarget.trim()
    if (raw.isBlank()) return ParsedSshTarget()
    val withoutScheme = raw.removePrefix("ssh://")
    val userPart = withoutScheme.substringBefore('@', "")
    val hostPart = if ('@' in withoutScheme) withoutScheme.substringAfter('@') else withoutScheme
    val user = userPart.substringBefore(':').urlDecode()
    val password = userPart
        .substringAfter(':', "")
        .takeIf { ':' in userPart }
        ?.urlDecode()
        ?.takeIf(String::isNotEmpty)
    val host: String
    val port: Int?
    if (hostPart.startsWith("[")) {
        host = hostPart.substringAfter('[').substringBefore(']')
        port = hostPart.substringAfter("]:", "").toIntOrNull()
    } else {
        val hasSingleColon = hostPart.count { it == ':' } == 1
        host = if (hasSingleColon) hostPart.substringBefore(':') else hostPart
        port = if (hasSingleColon) hostPart.substringAfter(':').toIntOrNull() else null
    }
    return ParsedSshTarget(
        host = host.trim(),
        port = port?.takeIf { it in MinSshPort..MaxSshPort },
        user = user,
        password = password,
    )
}

private fun String.urlDecode(): String =
    URLDecoder.decode(this, StandardCharsets.UTF_8.name())

internal fun shellQuote(value: String): String {
    if (value.isEmpty()) return "''"
    return "'" + value.replace("'", "'\"'\"'") + "'"
}

private class AcceptNewUserInfo(
    private val password: String?,
    private val passphrase: String?,
    private val keyboardInteractiveAnswers: List<String>,
    private val knownHostsMode: LabSshKnownHostsMode,
) : UserInfo, UIKeyboardInteractive {
    override fun getPassphrase(): String? = passphrase

    override fun getPassword(): String? = password

    override fun promptPassword(message: String?): Boolean = password != null

    override fun promptPassphrase(message: String?): Boolean = passphrase != null

    override fun promptYesNo(message: String?): Boolean {
        if (knownHostsMode != LabSshKnownHostsMode.AcceptNew) return false
        val lower = message?.lowercase().orEmpty()
        return "changed" !in lower && "man-in-the-middle" !in lower
    }

    override fun showMessage(message: String?) = Unit

    override fun promptKeyboardInteractive(
        destination: String?,
        name: String?,
        instruction: String?,
        prompt: Array<out String>?,
        echo: BooleanArray?,
    ): Array<String>? {
        val prompts = prompt ?: return emptyArray()
        if (keyboardInteractiveAnswers.isEmpty() && password == null) return null
        return Array(prompts.size) { index ->
            keyboardInteractiveAnswers.getOrNull(index) ?: password.orEmpty()
        }
    }
}

private class JSchJumpProxy(
    private val jumpSession: Session,
) : Proxy {
    private var channel: ChannelDirectTCPIP? = null
    private var input: InputStream? = null
    private var output: OutputStream? = null

    override fun connect(
        socketFactory: SocketFactory?,
        host: String,
        port: Int,
        timeout: Int,
    ) {
        if (!jumpSession.isConnected) {
            jumpSession.connect(timeout)
        }
        val directChannel = jumpSession.openChannel("direct-tcpip") as ChannelDirectTCPIP
        directChannel.setHost(host)
        directChannel.setPort(port)
        directChannel.setOrgIPAddress("127.0.0.1")
        directChannel.setOrgPort(0)
        input = directChannel.inputStream
        output = directChannel.outputStream
        channel = directChannel
        directChannel.connect(timeout)
    }

    override fun getInputStream(): InputStream? = input

    override fun getOutputStream(): OutputStream? = output

    override fun getSocket(): Socket? = null

    override fun close() {
        runCatching { channel?.disconnect() }
        runCatching { jumpSession.disconnect() }
        channel = null
        input = null
        output = null
    }
}

private data class SftpReadResult(
    val bytes: ByteArray,
    val truncated: Boolean,
)

private data class BoundedTextOutput(
    val text: String,
    val truncated: Boolean,
)

private fun readSftpBytes(
    channel: ChannelSftp,
    path: String,
    maxBytes: Int,
): SftpReadResult {
    channel.get(path).use { input ->
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var truncated = false
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            val allowed = min(read, maxBytes - output.size())
            if (allowed > 0) output.write(buffer, 0, allowed)
            if (allowed < read) {
                truncated = true
                break
            }
            if (output.size() >= maxBytes) {
                truncated = input.read() >= 0
                break
            }
        }
        return SftpReadResult(
            bytes = output.toByteArray(),
            truncated = truncated,
        )
    }
}

internal fun maxCapturedSshOutputBytes(maxChars: Int): Int =
    max(1, maxChars.coerceAtLeast(0)) * 4

internal class CappedByteArrayOutputStream(
    private val maxBytes: Int,
) : OutputStream() {
    private val buffer = ByteArrayOutputStream(maxBytes.coerceAtMost(8192).coerceAtLeast(1))

    var truncated: Boolean = false
        private set

    override fun write(b: Int) {
        if (buffer.size() < maxBytes) {
            buffer.write(b)
        } else {
            truncated = true
        }
    }

    override fun write(
        b: ByteArray,
        off: Int,
        len: Int,
    ) {
        if (len <= 0) return
        val remaining = maxBytes - buffer.size()
        if (remaining <= 0) {
            truncated = true
            return
        }
        val allowed = min(len, remaining)
        buffer.write(b, off, allowed)
        if (allowed < len) {
            truncated = true
        }
    }

    fun size(): Int = buffer.size()

    fun toByteArray(): ByteArray = buffer.toByteArray()

    fun toString(charsetName: String): String =
        buffer.toString(charsetName)
}

private fun sha256RemoteFile(channel: ChannelSftp, path: String): String {
    val digest = MessageDigest.getInstance("SHA-256")
    channel.get(path).use { input ->
        updateDigest(input, digest)
    }
    return digest.hexDigest()
}

private fun sha256LocalFile(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        updateDigest(input, digest)
    }
    return digest.hexDigest()
}

private fun sha256Bytes(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256")
        .digest(bytes)
        .toHexString()

private fun updateDigest(input: InputStream, digest: MessageDigest) {
    val buffer = ByteArray(8192)
    while (true) {
        val read = input.read(buffer)
        if (read < 0) break
        if (read > 0) {
            digest.update(buffer, 0, read)
        }
    }
}

private fun MessageDigest.hexDigest(): String =
    digest().toHexString()

private fun ByteArray.toHexString(): String =
    joinToString(separator = "") { byte -> "%02x".format(byte.toInt() and 0xff) }

private data class DirectoryTransferResult(
    val fileCount: Int,
    val directoryCount: Int,
    val byteCount: Long,
    val manifest: JSONArray,
)

private data class RemoteFileEntry(
    val path: String,
    val relativePath: String,
    val size: Long,
)

private fun uploadLocalDirectory(
    channel: ChannelSftp,
    localRoot: File,
    remoteRoot: String,
    maxFiles: Int,
): DirectoryTransferResult {
    val normalizedRemoteRoot = normalizeRemoteDirectoryPath(remoteRoot)
    val allFiles = localRoot
        .walkTopDown()
        .filter(File::isFile)
        .sortedBy { file -> localRelativePath(localRoot, file) }
        .toList()
    if (allFiles.size > maxFiles) {
        error("upload_directory file count ${allFiles.size} exceeds max_entries $maxFiles.")
    }
    val directories = localRoot
        .walkTopDown()
        .filter(File::isDirectory)
        .sortedBy { directory -> localRelativePath(localRoot, directory) }
        .toList()

    directories.forEach { directory ->
        val relativePath = localRelativePath(localRoot, directory)
        val remoteDirectory = if (relativePath.isBlank()) {
            normalizedRemoteRoot
        } else {
            remoteJoin(normalizedRemoteRoot, relativePath)
        }
        mkdirs(channel, remoteDirectory)
    }

    var bytesUploaded = 0L
    val manifest = JSONArray()
    allFiles.forEach { file ->
        val relativePath = localRelativePath(localRoot, file)
        val remoteFile = remoteJoin(normalizedRemoteRoot, relativePath)
        ensureRemoteParent(channel, remoteFile)
        val localSha256 = sha256LocalFile(file)
        channel.put(file.absolutePath, remoteFile)
        val remoteSha256 = sha256RemoteFile(channel, remoteFile)
        bytesUploaded += file.length()
        manifest.put(
            JSONObject()
                .put("path", relativePath)
                .put("size", file.length())
                .put("local_sha256", localSha256)
                .put("remote_sha256", remoteSha256)
                .put("sha256_verified", localSha256 == remoteSha256)
        )
    }

    return DirectoryTransferResult(
        fileCount = allFiles.size,
        directoryCount = directories.size,
        byteCount = bytesUploaded,
        manifest = manifest,
    )
}

private fun downloadRemoteDirectory(
    channel: ChannelSftp,
    remoteRoot: String,
    localRoot: File,
    maxFiles: Int,
): DirectoryTransferResult {
    val normalizedRemoteRoot = normalizeRemoteDirectoryPath(remoteRoot)
    val remoteFiles = mutableListOf<RemoteFileEntry>()
    val remoteDirectories = mutableListOf<String>()
    collectRemoteDirectory(
        channel = channel,
        currentPath = normalizedRemoteRoot,
        relativePath = "",
        files = remoteFiles,
        directories = remoteDirectories,
        maxFiles = maxFiles,
    )
    localRoot.mkdirs()
    remoteDirectories.sorted().forEach { relativePath ->
        File(localRoot, relativePath).mkdirs()
    }

    var bytesDownloaded = 0L
    val manifest = JSONArray()
    remoteFiles.sortedBy { it.relativePath }.forEach { entry ->
        val localFile = File(localRoot, entry.relativePath)
        localFile.parentFile?.mkdirs()
        val remoteSha256 = sha256RemoteFile(channel, entry.path)
        channel.get(entry.path, localFile.absolutePath)
        val localSha256 = sha256LocalFile(localFile)
        bytesDownloaded += localFile.length()
        manifest.put(
            JSONObject()
                .put("path", entry.relativePath)
                .put("size", localFile.length())
                .put("remote_sha256", remoteSha256)
                .put("local_sha256", localSha256)
                .put("sha256_verified", localSha256 == remoteSha256)
        )
    }

    return DirectoryTransferResult(
        fileCount = remoteFiles.size,
        directoryCount = remoteDirectories.size + 1,
        byteCount = bytesDownloaded,
        manifest = manifest,
    )
}

private fun collectRemoteDirectory(
    channel: ChannelSftp,
    currentPath: String,
    relativePath: String,
    files: MutableList<RemoteFileEntry>,
    directories: MutableList<String>,
    maxFiles: Int,
) {
    val entries = channel.ls(currentPath)
    for (index in 0 until entries.size) {
        val entry = entries[index] as ChannelSftp.LsEntry
        val name = entry.filename
        if (name == "." || name == "..") continue
        val childRemotePath = remoteJoin(currentPath, name)
        val childRelativePath = listOf(relativePath, name)
            .filter(String::isNotBlank)
            .joinToString("/")
        if (entry.attrs.isDir) {
            directories += childRelativePath
            collectRemoteDirectory(
                channel = channel,
                currentPath = childRemotePath,
                relativePath = childRelativePath,
                files = files,
                directories = directories,
                maxFiles = maxFiles,
            )
        } else {
            if (files.size >= maxFiles) {
                error("download_directory file count exceeds max_entries $maxFiles.")
            }
            files += RemoteFileEntry(
                path = childRemotePath,
                relativePath = childRelativePath,
                size = entry.attrs.size,
            )
        }
    }
}

private fun localRelativePath(root: File, file: File): String {
    val rootPath = root.canonicalFile.absolutePath.trimEnd(File.separatorChar)
    val filePath = file.canonicalFile.absolutePath
    return filePath
        .removePrefix(rootPath)
        .trimStart(File.separatorChar)
        .replace(File.separatorChar, '/')
}

private fun normalizeRemoteDirectoryPath(path: String): String {
    val trimmed = path.trim()
    if (trimmed == "/") return "/"
    return trimmed.trimEnd('/').ifBlank { "." }
}

private fun remoteJoin(parent: String, child: String): String {
    val normalizedChild = child.trim('/').replace('\\', '/')
    if (normalizedChild.isBlank()) return normalizeRemoteDirectoryPath(parent)
    val normalizedParent = normalizeRemoteDirectoryPath(parent)
    return if (normalizedParent == "/") {
        "/$normalizedChild"
    } else {
        "$normalizedParent/$normalizedChild"
    }
}

private fun ensureRemoteParent(channel: ChannelSftp, path: String) {
    val parent = remoteParent(path)
    if (parent.isNotBlank() && parent != ".") {
        mkdirs(channel, parent)
    }
}

private fun mkdirs(channel: ChannelSftp, path: String) {
    val normalized = path.trimEnd('/')
    if (normalized.isBlank() || normalized == ".") return
    val absolute = normalized.startsWith("/")
    val parts = normalized.split('/').filter(String::isNotBlank)
    var current = if (absolute) "/" else ""
    for (part in parts) {
        current = when {
            current.isBlank() -> part
            current == "/" -> "/$part"
            else -> "$current/$part"
        }
        runCatching { channel.lstat(current) }.getOrElse {
            channel.mkdir(current)
        }
    }
}

private fun deleteSftpDirectoryRecursive(channel: ChannelSftp, path: String) {
    val normalized = path.trimEnd('/').ifBlank { "/" }
    if (normalized == "/" || normalized == "." || normalized == "..") {
        error("recursive delete refuses root or relative parent paths.")
    }
    val entries = channel.ls(normalized)
    for (index in 0 until entries.size) {
        val entry = entries[index] as ChannelSftp.LsEntry
        val name = entry.filename
        if (name == "." || name == "..") continue
        val childPath = "$normalized/$name"
        if (entry.attrs.isDir) {
            deleteSftpDirectoryRecursive(channel, childPath)
        } else {
            channel.rm(childPath)
        }
    }
    channel.rmdir(normalized)
}

private fun remoteParent(path: String): String {
    val trimmed = path.trimEnd('/')
    if (trimmed.isBlank()) return "."
    val separator = trimmed.lastIndexOf('/')
    return when {
        separator < 0 -> "."
        separator == 0 -> "/"
        else -> trimmed.substring(0, separator)
    }
}

private fun SftpATTRS.remoteType(): String = when {
    isDir -> "directory"
    isLink -> "link"
    else -> "file"
}

private fun truncateForOutput(text: String, maxChars: Int): String =
    boundedOutputText(text, maxChars).text

private fun boundedOutputText(text: String, maxChars: Int): BoundedTextOutput =
    if (text.length <= maxChars) {
        BoundedTextOutput(text = text, truncated = false)
    } else {
        BoundedTextOutput(
            text = text.take(maxChars) + "\n...[truncated ${text.length - maxChars} chars]",
            truncated = true,
        )
    }

private fun boundedBase64Output(
    bytes: ByteArray,
    maxChars: Int,
): BoundedTextOutput {
    val encoded = Base64.getEncoder().encodeToString(bytes)
    if (encoded.length <= maxChars) {
        return BoundedTextOutput(text = encoded, truncated = false)
    }
    val safeLength = maxChars
        .coerceAtLeast(0)
        .let { length -> length - length % 4 }
    return BoundedTextOutput(
        text = encoded.take(safeLength),
        truncated = true,
    )
}

private fun JSONObject.requiredString(name: String): String =
    optionalString(name).ifBlank { error("$name is required for ssh.") }

private fun JSONObject.optionalString(name: String): String =
    if (has(name) && !isNull(name)) optString(name).trim() else ""

private fun JSONObject.firstString(vararg names: String): String =
    names.firstNotNullOfOrNull { name ->
        optionalString(name).takeIf(String::isNotBlank)
    }.orEmpty()

private fun JSONObject.optionalSecret(name: String): String? =
    if (has(name) && !isNull(name)) optString(name).takeIf(String::isNotEmpty) else null

private fun JSONObject.optionalInt(name: String, defaultValue: Int): Int =
    if (has(name) && !isNull(name)) optInt(name, defaultValue) else defaultValue

private fun JSONObject.optionalIntOrNull(name: String): Int? =
    if (has(name) && !isNull(name)) optInt(name) else null

private fun JSONObject.optionalBoolean(name: String, defaultValue: Boolean): Boolean =
    if (has(name) && !isNull(name)) {
        when (val raw = opt(name)) {
            is Boolean -> raw
            is String -> raw.trim().lowercase() == "true"
            else -> defaultValue
        }
    } else {
        defaultValue
    }

private fun JSONObject.optionalSftpPermissions(): Int? {
    val key = listOf("permissions", "mode", "chmod")
        .firstOrNull { name -> has(name) && !isNull(name) }
        ?: return null
    return parseSftpPermissions(opt(key))
        ?.coerceIn(0, MaxSftpPermissions)
}

private fun parseSftpPermissions(value: Any?): Int? = when (value) {
    is Number -> value.toInt().let { numeric ->
        val text = numeric.toString()
        if (text.length in 3..4 && text.all { char -> char in '0'..'7' }) {
            text.toInt(8)
        } else {
            numeric
        }
    }
    is String -> {
        val text = value.trim().lowercase()
        val octalText = when {
            text.startsWith("0o") -> text.removePrefix("0o")
            text.startsWith("0") && text.length > 1 -> text.drop(1)
            text.length in 3..4 && text.all { char -> char in '0'..'7' } -> text
            else -> ""
        }
        when {
            octalText.isNotBlank() -> octalText.toIntOrNull(8)
            else -> text.toIntOrNull()
        }
    }
    else -> null
}

private fun JSONObject.optionalStringList(name: String): List<String> {
    if (!has(name) || isNull(name)) return emptyList()
    val raw = opt(name)
    return when (raw) {
        is JSONArray -> buildList {
            for (index in 0 until raw.length()) {
                raw.optString(index).takeIf(String::isNotEmpty)?.let(::add)
            }
        }
        is String -> raw.takeIf(String::isNotEmpty)?.let(::listOf) ?: emptyList()
        else -> emptyList()
    }
}

private fun buildSshToolDefinition(
    name: String,
    description: String,
    properties: JSONObject,
    required: List<String>,
): JSONObject = JSONObject().apply {
    put("type", "function")
    put(
        "function",
        JSONObject().apply {
            put("name", name)
            put("description", description)
            put("parameters", buildStrictToolParameters(properties, required))
            put("strict", true)
        },
    )
}

private fun stringProperty(description: String): JSONObject = JSONObject().apply {
    put("type", "string")
    put("description", description)
}

private fun integerProperty(description: String, minimum: Int, maximum: Int): JSONObject =
    JSONObject().apply {
        put("type", "integer")
        put("description", description)
        put("minimum", minimum)
        put("maximum", maximum)
    }

private fun stringArrayProperty(description: String): JSONObject = JSONObject().apply {
    put("type", "array")
    put("description", description)
    put("items", JSONObject().put("type", "string"))
}

private fun booleanProperty(description: String): JSONObject = JSONObject().apply {
    put("type", "boolean")
    put("description", description)
}

private fun enumProperty(description: String, values: List<String>): JSONObject = JSONObject().apply {
    put("type", "string")
    put("description", description)
    put("enum", JSONArray().apply { values.forEach(::put) })
}
