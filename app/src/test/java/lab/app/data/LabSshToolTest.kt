package lab.app.data

import java.io.File
import java.net.Socket
import java.security.MessageDigest
import java.util.Base64
import kotlin.io.path.createTempDirectory
import kotlin.io.path.pathString
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class LabSshToolTest {
    @Test
    fun parserClampsPortsTimeoutsAndOutputLimits() {
        val request = parseLabSshRequest(
            JSONObject()
                .put("action", "exec")
                .put("host", "127.0.0.1")
                .put("user", "tester")
                .put("port", 70_000)
                .put("timeout_ms", 1)
                .put("max_output_chars", 999_999)
                .put("max_entries", 9_999)
                .put("command", "whoami")
                .put("destination_path", "/tmp/next")
                .put("local_path", "~/upload.bin")
                .put("permissions", "0755")
                .put("content_base64", Base64.getEncoder().encodeToString(byteArrayOf(0, 1, 2, 3)))
                .put("encoding", "base64")
                .put("recursive", true)
                .toString()
        )

        assertEquals(LabSshAction.Exec, request.action)
        assertEquals(65_535, request.connection.port)
        assertEquals(1_000, request.timeoutMillis)
        assertEquals(200_000, request.maxOutputChars)
        assertEquals(1_000, request.maxEntries)
        assertEquals("whoami", request.command)
        assertEquals("/tmp/next", request.destinationPath)
        assertEquals("~/upload.bin", request.localPath)
        assertEquals(493, request.permissions)
        assertEquals(LabSshReadEncoding.Base64, request.encoding)
        assertEquals(Base64.getEncoder().encodeToString(byteArrayOf(0, 1, 2, 3)), request.contentBase64)
        assertTrue(request.recursive)
    }

    @Test
    fun cappedOutputStreamDrainsLargeSshOutputWithoutGrowingPastLimit() {
        val output = CappedByteArrayOutputStream(maxBytes = 8)
        val payload = "abcdefghijklmnop".toByteArray()

        output.write(payload, 0, payload.size)
        output.write('z'.code)

        assertEquals(8, output.size())
        assertEquals("abcdefgh", output.toString(Charsets.UTF_8.name()))
        assertTrue(output.truncated)
        assertEquals(4_000, maxCapturedSshOutputBytes(1_000))
    }


    @Test
    fun parserSupportsAllBuiltInAuthInputsWithoutPersistingSecrets() {
        val keyText = "-----BEGIN OPENSSH PRIVATE KEY-----\nkey\n-----END OPENSSH PRIVATE KEY-----"
        val request = parseLabSshRequest(
            JSONObject()
                .put("action", "check")
                .put("host", "server.example.com")
                .put("user", "root")
                .put("auth_method", "keyboard_interactive")
                .put("password", "temporary-password")
                .put("private_key_base64", Base64.getEncoder().encodeToString(keyText.toByteArray()))
                .put("private_key_path", "~/.ssh/id_ed25519")
                .put("public_key", "ssh-ed25519 AAAA")
                .put("passphrase", "temporary-passphrase")
                .put("keyboard_interactive_answers", org.json.JSONArray().put("otp").put("answer"))
                .put("known_hosts", "strict")
                .put("known_hosts_data", "server.example.com ssh-ed25519 AAAA")
                .toString()
        )

        assertEquals(LabSshAuthMethod.KeyboardInteractive, request.connection.authMethod)
        assertEquals("temporary-password", request.connection.password)
        assertTrue(request.connection.privateKeyBase64.isNotBlank())
        assertEquals("~/.ssh/id_ed25519", request.connection.privateKeyPath)
        assertEquals("ssh-ed25519 AAAA", request.connection.publicKey)
        assertEquals("temporary-passphrase", request.connection.passphrase)
        assertEquals(listOf("otp", "answer"), request.connection.keyboardInteractiveAnswers)
        assertEquals(LabSshKnownHostsMode.Strict, request.connection.knownHostsMode)
        assertTrue(request.connection.knownHostsData.contains("server.example.com"))
        assertEquals(LabSshAuthMethod.GssapiWithMic, LabSshAuthMethod.from("gssapi-with-mic"))
    }

    @Test
    fun parserAcceptsSearchLikeTargetsAliasesAndJumpHost() {
        val direct = parseLabSshRequest(
            JSONObject()
                .put("action", "check")
                .put("target", "ssh -p 2201 deploy@example.com")
                .put("identity_file", "~/.ssh/id_ed25519")
                .put("jump_target", "ssh://jump:%23secret@bastion.example.com:2202")
                .toString()
        )

        assertEquals("example.com", direct.connection.host)
        assertEquals(2201, direct.connection.port)
        assertEquals("deploy", direct.connection.user)
        assertEquals("~/.ssh/id_ed25519", direct.connection.privateKeyPath)
        assertEquals("bastion.example.com", direct.jump?.connection?.host)
        assertEquals(2202, direct.jump?.connection?.port)
        assertEquals("jump", direct.jump?.connection?.user)
        assertEquals("#secret", direct.jump?.connection?.password)

        val uri = parseSshTarget("ssh://alice:p%40ss@example.net:2222")
        assertEquals("alice", uri.user)
        assertEquals("p@ss", uri.password)
        assertEquals("example.net", uri.host)
        assertEquals(2222, uri.port)
    }

    @Test
    fun parserUnderstandsQuotedOpenSshCommandOptions() {
        val request = parseLabSshRequest(
            JSONObject()
                .put("action", "check")
                .put(
                    "target",
                    "ssh -i '~/.ssh/lab key' -o StrictHostKeyChecking=no " +
                        "-o PreferredAuthentications=publickey -J jump@bastion.example.com:2202 " +
                        "-p 2201 deploy@example.com"
                )
                .toString()
        )

        assertEquals("example.com", request.connection.host)
        assertEquals(2201, request.connection.port)
        assertEquals("deploy", request.connection.user)
        assertEquals("~/.ssh/lab key", request.connection.privateKeyPath)
        assertEquals(LabSshAuthMethod.PublicKey, request.connection.authMethod)
        assertEquals(LabSshKnownHostsMode.Insecure, request.connection.knownHostsMode)
        assertEquals("bastion.example.com", request.jump?.connection?.host)
        assertEquals(2202, request.jump?.connection?.port)
        assertEquals("jump", request.jump?.connection?.user)
    }

    @Test
    fun parserUnderstandsOpenSshEqualsOptions() {
        val request = parseLabSshRequest(
            JSONObject()
                .put("action", "check")
                .put(
                    "target",
                    "ssh -oPort=2022 -oUser=admin -oIdentityFile=~/.ssh/id_ed25519 " +
                        "-oProxyJump=jump.example.com -oStrictHostKeyChecking=accept-new host.example.com"
                )
                .toString()
        )

        assertEquals("host.example.com", request.connection.host)
        assertEquals(2022, request.connection.port)
        assertEquals("admin", request.connection.user)
        assertEquals("~/.ssh/id_ed25519", request.connection.privateKeyPath)
        assertEquals(LabSshKnownHostsMode.AcceptNew, request.connection.knownHostsMode)
        assertEquals("jump.example.com", request.jump?.connection?.host)
        assertEquals("admin", request.jump?.connection?.user)
    }

    @Test
    fun parserKeepsOpenSshDestinationWhenPastedCommandIncludesRemoteCommand() {
        val parsed = parseSshTarget(
            "ssh -i '~/.ssh/lab key' -p 2201 deploy@example.com " +
                "cd /srv/app && ./deploy --fast"
        )

        assertEquals("example.com", parsed.host)
        assertEquals(2201, parsed.port)
        assertEquals("deploy", parsed.user)
        assertEquals("~/.ssh/lab key", parsed.privateKeyPath)
        assertEquals("cd /srv/app && ./deploy --fast", parsed.remoteCommand)

        val request = parseLabSshRequest(
            JSONObject()
                .put("action", "exec")
                .put("target", "ssh admin@example.net 'uname -a'")
                .toString()
        )

        assertEquals("example.net", request.connection.host)
        assertEquals("admin", request.connection.user)
        assertEquals("uname -a", request.command)
    }

    @Test
    fun parserResolvesInlineOpenSshConfigAliasesAndJumpHosts() {
        val request = parseLabSshRequest(
            JSONObject()
                .put("action", "exec")
                .put("target", "ssh -F ~/.ssh/config prod uptime")
                .put(
                    "ssh_config_data",
                    """
                    Host prod
                      HostName prod.example.com
                      User deploy
                      Port 2201
                      IdentityFile "~/.ssh/prod key"
                      ProxyJump jump
                      StrictHostKeyChecking no
                      PreferredAuthentications publickey
                      UserKnownHostsFile ~/.ssh/known_hosts.prod

                    Host jump
                      HostName bastion.example.com
                      User jumpuser
                      Port 2202
                      StrictHostKeyChecking accept-new
                    """.trimIndent(),
                )
                .toString()
        )

        assertEquals("prod.example.com", request.connection.host)
        assertEquals(2201, request.connection.port)
        assertEquals("deploy", request.connection.user)
        assertEquals("~/.ssh/prod key", request.connection.privateKeyPath)
        assertEquals(LabSshAuthMethod.PublicKey, request.connection.authMethod)
        assertEquals(LabSshKnownHostsMode.Insecure, request.connection.knownHostsMode)
        assertEquals("~/.ssh/known_hosts.prod", request.connection.knownHostsPath)
        assertEquals("uptime", request.command)
        assertEquals("bastion.example.com", request.jump?.connection?.host)
        assertEquals(2202, request.jump?.connection?.port)
        assertEquals("jumpuser", request.jump?.connection?.user)
        assertEquals(LabSshKnownHostsMode.AcceptNew, request.jump?.connection?.knownHostsMode)
    }

    @Test
    fun toolSchemaExposesBuiltInProtocolActions() {
        val function = LabSshTool()
            .toolDefinition()
            .getJSONObject("function")
        val parameters = function.getJSONObject("parameters")
        val actionEnum = parameters
            .getJSONObject("properties")
            .getJSONObject("action")
            .getJSONArray("enum")

        assertEquals("ssh", function.getString("name"))
        assertTrue(function.getString("description").contains("without Termux ssh"))
        val properties = parameters.getJSONObject("properties")
        val authEnum = properties.getJSONObject("auth_method").getJSONArray("enum")

        assertTrue((0 until actionEnum.length()).map(actionEnum::getString).contains("exec"))
        assertTrue((0 until actionEnum.length()).map(actionEnum::getString).contains("tty_open"))
        assertTrue((0 until actionEnum.length()).map(actionEnum::getString).contains("tty_write"))
        assertTrue((0 until actionEnum.length()).map(actionEnum::getString).contains("tty_read"))
        assertTrue((0 until actionEnum.length()).map(actionEnum::getString).contains("tty_close"))
        assertTrue((0 until actionEnum.length()).map(actionEnum::getString).contains("write_file"))
        assertTrue((0 until actionEnum.length()).map(actionEnum::getString).contains("append_file"))
        assertTrue((0 until actionEnum.length()).map(actionEnum::getString).contains("upload_file"))
        assertTrue((0 until actionEnum.length()).map(actionEnum::getString).contains("download_file"))
        assertTrue((0 until actionEnum.length()).map(actionEnum::getString).contains("upload_directory"))
        assertTrue((0 until actionEnum.length()).map(actionEnum::getString).contains("download_directory"))
        assertTrue((0 until actionEnum.length()).map(actionEnum::getString).contains("hash_file"))
        assertTrue((0 until actionEnum.length()).map(actionEnum::getString).contains("stat"))
        assertTrue((0 until actionEnum.length()).map(actionEnum::getString).contains("move"))
        assertTrue((0 until actionEnum.length()).map(actionEnum::getString).contains("chmod"))
        assertTrue((0 until authEnum.length()).map(authEnum::getString).contains("password"))
        assertTrue((0 until authEnum.length()).map(authEnum::getString).contains("public_key"))
        assertTrue((0 until authEnum.length()).map(authEnum::getString).contains("keyboard_interactive"))
        assertTrue((0 until authEnum.length()).map(authEnum::getString).contains("gssapi_with_mic"))
        assertTrue((0 until authEnum.length()).map(authEnum::getString).contains("none"))
        assertTrue(properties.has("private_key_base64"))
        assertTrue(properties.has("target"))
        assertTrue(properties.has("tty_id"))
        assertTrue(properties.has("text"))
        assertTrue(properties.has("identity_file"))
        assertTrue(properties.has("ssh_config_data"))
        assertTrue(properties.has("ssh_config_path"))
        assertTrue(properties.has("jump_target"))
        assertTrue(properties.has("proxy_jump"))
        assertTrue(properties.has("known_hosts_data"))
        assertTrue(properties.has("destination_path"))
        assertTrue(properties.has("local_path"))
        assertTrue(properties.has("local_source_path"))
        assertTrue(properties.has("local_destination_path"))
        assertTrue(properties.has("download_path"))
        assertTrue(properties.has("permissions"))
        assertTrue(properties.has("content_base64"))
        assertTrue(properties.has("encoding"))
        assertTrue(properties.has("hash_algorithm"))
        assertTrue(properties.has("recursive"))
        assertFalse(parameters.getBoolean("additionalProperties"))
    }

    @Test
    fun localSshdExecAndSftpRoundTrip() {
        assumeTrue(
            "local sshd round-trip is an opt-in integration test on CI",
            System.getenv("CI")?.equals("true", ignoreCase = true) != true ||
                System.getenv("LAB_RUN_LOCAL_SSHD_TESTS") == "true",
        )
        assumeTrue(commandExists("sshd"))
        assumeTrue(commandExists("ssh-keygen"))
        runBlocking {
            val tempDir = File(createTempDirectory(prefix = "lab-ssh-test-").pathString)
            var sshd: Process? = null
            try {
                val fixture = startLocalSshd(tempDir)
                sshd = fixture.process
                val tool = LabSshTool()

            val execOutput = JSONObject(
                tool.execute(
                    JSONObject()
                        .put("action", "exec")
                        .put("host", "127.0.0.1")
                        .put("port", fixture.port)
                        .put("user", fixture.user)
                        .put("private_key_path", fixture.clientKey.absolutePath)
                        .put("known_hosts", "insecure")
                        .put("command", "printf lab-ssh-ok")
                        .toString()
                )
            )
            assertTrue(execOutput.toString(), execOutput.getBoolean("ok"))
            assertEquals("lab-ssh-ok", execOutput.getString("stdout"))

            val remoteFile = File(tempDir, "remote/nested/file.txt").absolutePath
            val writeOutput = JSONObject(
                tool.execute(
                    JSONObject()
                        .put("action", "write_file")
                        .put("host", "127.0.0.1")
                        .put("port", fixture.port)
                        .put("user", fixture.user)
                        .put("private_key_path", fixture.clientKey.absolutePath)
                        .put("known_hosts", "insecure")
                        .put("path", remoteFile)
                        .put("content", "hello from lab ssh")
                        .toString()
                )
            )
            assertTrue(writeOutput.toString(), writeOutput.getBoolean("ok"))

            val readOutput = JSONObject(
                tool.execute(
                    JSONObject()
                        .put("action", "read_file")
                        .put("host", "127.0.0.1")
                        .put("port", fixture.port)
                        .put("user", fixture.user)
                        .put("private_key_path", fixture.clientKey.absolutePath)
                        .put("known_hosts", "insecure")
                        .put("path", remoteFile)
                        .toString()
                )
            )
            assertTrue(readOutput.toString(), readOutput.getBoolean("ok"))
            assertEquals("hello from lab ssh", readOutput.getString("content"))
            assertFalse(readOutput.getBoolean("content_truncated"))
            assertFalse(readOutput.getBoolean("bytes_truncated"))
            assertTrue(readOutput.getBoolean("sha256_complete"))
            assertEquals("hello from lab ssh".toByteArray().size.toLong(), readOutput.getLong("size_bytes"))
            assertEquals("hello from lab ssh".toByteArray().size, readOutput.getInt("bytes_read"))

            val appendOutput = JSONObject(
                tool.execute(
                    JSONObject()
                        .put("action", "append_file")
                        .put("host", "127.0.0.1")
                        .put("port", fixture.port)
                        .put("user", fixture.user)
                        .put("private_key_path", fixture.clientKey.absolutePath)
                        .put("known_hosts", "insecure")
                        .put("path", remoteFile)
                        .put("content", "\nappended")
                        .toString()
                )
            )
            assertTrue(appendOutput.toString(), appendOutput.getBoolean("ok"))

            val appendedReadOutput = JSONObject(
                tool.execute(
                    JSONObject()
                        .put("action", "read_file")
                        .put("host", "127.0.0.1")
                        .put("port", fixture.port)
                        .put("user", fixture.user)
                        .put("private_key_path", fixture.clientKey.absolutePath)
                        .put("known_hosts", "insecure")
                        .put("path", remoteFile)
                        .toString()
                )
            )
            assertEquals("hello from lab ssh\nappended", appendedReadOutput.getString("content"))

            val statOutput = JSONObject(
                tool.execute(
                    JSONObject()
                        .put("action", "stat")
                        .put("host", "127.0.0.1")
                        .put("port", fixture.port)
                        .put("user", fixture.user)
                        .put("private_key_path", fixture.clientKey.absolutePath)
                        .put("known_hosts", "insecure")
                        .put("path", remoteFile)
                        .toString()
                )
            )
            assertTrue(statOutput.toString(), statOutput.getBoolean("ok"))
            assertEquals("file", statOutput.getString("type"))
            assertTrue(statOutput.getLong("size") > 0L)

            val movedFile = File(tempDir, "remote/moved/file.txt").absolutePath
            val moveOutput = JSONObject(
                tool.execute(
                    JSONObject()
                        .put("action", "move")
                        .put("host", "127.0.0.1")
                        .put("port", fixture.port)
                        .put("user", fixture.user)
                        .put("private_key_path", fixture.clientKey.absolutePath)
                        .put("known_hosts", "insecure")
                        .put("path", remoteFile)
                        .put("destination_path", movedFile)
                        .toString()
                )
            )
            assertTrue(moveOutput.toString(), moveOutput.getBoolean("ok"))

            val chmodOutput = JSONObject(
                tool.execute(
                    JSONObject()
                        .put("action", "chmod")
                        .put("host", "127.0.0.1")
                        .put("port", fixture.port)
                        .put("user", fixture.user)
                        .put("private_key_path", fixture.clientKey.absolutePath)
                        .put("known_hosts", "insecure")
                        .put("path", movedFile)
                        .put("permissions", 600)
                        .toString()
                )
            )
            assertTrue(chmodOutput.toString(), chmodOutput.getBoolean("ok"))
            assertEquals("600", chmodOutput.getString("permissions_octal").takeLast(3))

            val listOutput = JSONObject(
                tool.execute(
                    JSONObject()
                        .put("action", "list")
                        .put("host", "127.0.0.1")
                        .put("port", fixture.port)
                        .put("user", fixture.user)
                        .put("private_key_path", fixture.clientKey.absolutePath)
                        .put("known_hosts", "insecure")
                        .put("path", File(tempDir, "remote/moved").absolutePath)
                        .toString()
                )
            )
            assertTrue(listOutput.toString(), listOutput.getBoolean("ok"))
            assertTrue(listOutput.getJSONArray("entries").length() >= 1)

            val deleteOutput = JSONObject(
                tool.execute(
                    JSONObject()
                        .put("action", "delete")
                        .put("host", "127.0.0.1")
                        .put("port", fixture.port)
                        .put("user", fixture.user)
                        .put("private_key_path", fixture.clientKey.absolutePath)
                        .put("known_hosts", "insecure")
                        .put("path", movedFile)
                        .toString()
                )
            )
            assertTrue(deleteOutput.toString(), deleteOutput.getBoolean("ok"))

            val binaryFile = File(tempDir, "remote/binary/blob.bin").absolutePath
            val binaryBytes = byteArrayOf(0, 1, 2, 3, 4, 5, 127, -1)
            val writeBinaryOutput = JSONObject(
                tool.execute(
                    JSONObject()
                        .put("action", "write_file")
                        .put("host", "127.0.0.1")
                        .put("port", fixture.port)
                        .put("user", fixture.user)
                        .put("private_key_path", fixture.clientKey.absolutePath)
                        .put("known_hosts", "insecure")
                        .put("path", binaryFile)
                        .put("content_base64", Base64.getEncoder().encodeToString(binaryBytes))
                        .toString()
                )
            )
            assertTrue(writeBinaryOutput.toString(), writeBinaryOutput.getBoolean("ok"))

            val readBinaryOutput = JSONObject(
                tool.execute(
                    JSONObject()
                        .put("action", "read_file")
                        .put("host", "127.0.0.1")
                        .put("port", fixture.port)
                        .put("user", fixture.user)
                        .put("private_key_path", fixture.clientKey.absolutePath)
                        .put("known_hosts", "insecure")
                        .put("path", binaryFile)
                        .put("encoding", "base64")
                        .toString()
                )
            )
            assertTrue(readBinaryOutput.toString(), readBinaryOutput.getBoolean("ok"))
            assertEquals("base64", readBinaryOutput.getString("encoding"))
            assertEquals(
                Base64.getEncoder().encodeToString(binaryBytes),
                readBinaryOutput.getString("content_base64"),
            )
            assertFalse(readBinaryOutput.getBoolean("content_truncated"))
            assertFalse(readBinaryOutput.getBoolean("bytes_truncated"))
            assertTrue(readBinaryOutput.getBoolean("sha256_complete"))

            val exactLimitFile = File(tempDir, "remote/large/exact.txt").absolutePath
            val exactLimitContent = "y".repeat(4_000)
            val exactLimitSha256 = sha256Hex(exactLimitContent.toByteArray())
            JSONObject(
                tool.execute(
                    JSONObject()
                        .put("action", "write_file")
                        .put("host", "127.0.0.1")
                        .put("port", fixture.port)
                        .put("user", fixture.user)
                        .put("private_key_path", fixture.clientKey.absolutePath)
                        .put("known_hosts", "insecure")
                        .put("path", exactLimitFile)
                        .put("content", exactLimitContent)
                        .toString()
                )
            ).also { output -> assertTrue(output.toString(), output.getBoolean("ok")) }

            val exactLimitReadOutput = JSONObject(
                tool.execute(
                    JSONObject()
                        .put("action", "read_file")
                        .put("host", "127.0.0.1")
                        .put("port", fixture.port)
                        .put("user", fixture.user)
                        .put("private_key_path", fixture.clientKey.absolutePath)
                        .put("known_hosts", "insecure")
                        .put("path", exactLimitFile)
                        .put("max_output_chars", 1_000)
                        .toString()
                )
            )
            assertTrue(exactLimitReadOutput.toString(), exactLimitReadOutput.getBoolean("ok"))
            assertEquals(4_000L, exactLimitReadOutput.getLong("size_bytes"))
            assertEquals(4_000, exactLimitReadOutput.getInt("bytes_read"))
            assertFalse(exactLimitReadOutput.getBoolean("bytes_truncated"))
            assertTrue(exactLimitReadOutput.getBoolean("content_truncated"))
            assertTrue(exactLimitReadOutput.getBoolean("sha256_complete"))
            assertEquals(exactLimitSha256, exactLimitReadOutput.getString("sha256"))

            val exactLimitBase64ReadOutput = JSONObject(
                tool.execute(
                    JSONObject()
                        .put("action", "read_file")
                        .put("host", "127.0.0.1")
                        .put("port", fixture.port)
                        .put("user", fixture.user)
                        .put("private_key_path", fixture.clientKey.absolutePath)
                        .put("known_hosts", "insecure")
                        .put("path", exactLimitFile)
                        .put("encoding", "base64")
                        .put("max_output_chars", 1_000)
                        .toString()
                )
            )
            assertTrue(exactLimitBase64ReadOutput.toString(), exactLimitBase64ReadOutput.getBoolean("ok"))
            assertFalse(exactLimitBase64ReadOutput.getBoolean("bytes_truncated"))
            assertTrue(exactLimitBase64ReadOutput.getBoolean("content_truncated"))
            assertTrue(exactLimitBase64ReadOutput.getBoolean("sha256_complete"))
            assertEquals(exactLimitSha256, exactLimitBase64ReadOutput.getString("sha256"))
            val exactBase64Preview = exactLimitBase64ReadOutput.getString("content_base64")
            assertEquals(0, exactBase64Preview.length % 4)
            assertTrue(exactBase64Preview.length <= 1_000)
            assertFalse(exactBase64Preview.contains("truncated"))
            assertTrue(Base64.getDecoder().decode(exactBase64Preview).isNotEmpty())

            val largeFile = File(tempDir, "remote/large/large.txt").absolutePath
            val largeContent = "x".repeat(5_000)
            JSONObject(
                tool.execute(
                    JSONObject()
                        .put("action", "write_file")
                        .put("host", "127.0.0.1")
                        .put("port", fixture.port)
                        .put("user", fixture.user)
                        .put("private_key_path", fixture.clientKey.absolutePath)
                        .put("known_hosts", "insecure")
                        .put("path", largeFile)
                        .put("content", largeContent)
                        .toString()
                )
            ).also { output -> assertTrue(output.toString(), output.getBoolean("ok")) }

            val largeReadOutput = JSONObject(
                tool.execute(
                    JSONObject()
                        .put("action", "read_file")
                        .put("host", "127.0.0.1")
                        .put("port", fixture.port)
                        .put("user", fixture.user)
                        .put("private_key_path", fixture.clientKey.absolutePath)
                        .put("known_hosts", "insecure")
                        .put("path", largeFile)
                        .put("max_output_chars", 1_000)
                        .toString()
                )
            )
            assertTrue(largeReadOutput.toString(), largeReadOutput.getBoolean("ok"))
            assertEquals(5_000L, largeReadOutput.getLong("size_bytes"))
            assertEquals(4_000, largeReadOutput.getInt("bytes_read"))
            assertTrue(largeReadOutput.getBoolean("bytes_truncated"))
            assertTrue(largeReadOutput.getBoolean("content_truncated"))
            assertFalse(largeReadOutput.getBoolean("sha256_complete"))
            assertFalse(largeReadOutput.has("sha256"))
            assertEquals("hash_file", largeReadOutput.getString("sha256_available_via"))
            assertTrue(largeReadOutput.getString("content").startsWith("x".repeat(1_000)))
            assertTrue(largeReadOutput.getString("content").contains("truncated"))

            val largeBase64ReadOutput = JSONObject(
                tool.execute(
                    JSONObject()
                        .put("action", "read_file")
                        .put("host", "127.0.0.1")
                        .put("port", fixture.port)
                        .put("user", fixture.user)
                        .put("private_key_path", fixture.clientKey.absolutePath)
                        .put("known_hosts", "insecure")
                        .put("path", largeFile)
                        .put("encoding", "base64")
                        .put("max_output_chars", 1_000)
                        .toString()
                )
            )
            assertTrue(largeBase64ReadOutput.toString(), largeBase64ReadOutput.getBoolean("ok"))
            assertEquals("base64", largeBase64ReadOutput.getString("encoding"))
            assertEquals(5_000L, largeBase64ReadOutput.getLong("size_bytes"))
            assertEquals(4_000, largeBase64ReadOutput.getInt("bytes_read"))
            assertTrue(largeBase64ReadOutput.getBoolean("bytes_truncated"))
            assertTrue(largeBase64ReadOutput.getBoolean("content_truncated"))
            assertFalse(largeBase64ReadOutput.getBoolean("sha256_complete"))
            assertFalse(largeBase64ReadOutput.has("sha256"))
            val largeBase64Preview = largeBase64ReadOutput.getString("content_base64")
            assertEquals(0, largeBase64Preview.length % 4)
            assertTrue(largeBase64Preview.length <= 1_000)
            assertFalse(largeBase64Preview.contains("truncated"))
            assertTrue(Base64.getDecoder().decode(largeBase64Preview).isNotEmpty())

            val recursiveRoot = File(tempDir, "remote/tree").absolutePath
            JSONObject(
                tool.execute(
                    JSONObject()
                        .put("action", "write_file")
                        .put("host", "127.0.0.1")
                        .put("port", fixture.port)
                        .put("user", fixture.user)
                        .put("private_key_path", fixture.clientKey.absolutePath)
                        .put("known_hosts", "insecure")
                        .put("path", "$recursiveRoot/a/b/c.txt")
                        .put("content", "nested")
                        .toString()
                )
            ).also { output -> assertTrue(output.toString(), output.getBoolean("ok")) }

            val recursiveDeleteOutput = JSONObject(
                tool.execute(
                    JSONObject()
                        .put("action", "delete")
                        .put("host", "127.0.0.1")
                        .put("port", fixture.port)
                        .put("user", fixture.user)
                        .put("private_key_path", fixture.clientKey.absolutePath)
                        .put("known_hosts", "insecure")
                        .put("path", recursiveRoot)
                        .put("recursive", true)
                        .toString()
                )
            )
            assertTrue(recursiveDeleteOutput.toString(), recursiveDeleteOutput.getBoolean("ok"))
            assertTrue(recursiveDeleteOutput.getBoolean("recursive"))

            val deletedStatOutput = JSONObject(
                tool.execute(
                    JSONObject()
                        .put("action", "stat")
                        .put("host", "127.0.0.1")
                        .put("port", fixture.port)
                        .put("user", fixture.user)
                        .put("private_key_path", fixture.clientKey.absolutePath)
                        .put("known_hosts", "insecure")
                        .put("path", recursiveRoot)
                        .toString()
                )
            )
            assertFalse(deletedStatOutput.toString(), deletedStatOutput.getBoolean("ok"))

            val uploadSource = File(tempDir, "local/upload.bin")
            uploadSource.parentFile?.mkdirs()
            val uploadBytes = byteArrayOf(10, 20, 30, 40, 50, 60, 70)
            val uploadSha256 = sha256Hex(uploadBytes)
            uploadSource.writeBytes(uploadBytes)
            val uploadedRemoteFile = File(tempDir, "remote/uploaded/blob.bin").absolutePath
            val uploadOutput = JSONObject(
                tool.execute(
                    JSONObject()
                        .put("action", "upload_file")
                        .put("host", "127.0.0.1")
                        .put("port", fixture.port)
                        .put("user", fixture.user)
                        .put("private_key_path", fixture.clientKey.absolutePath)
                        .put("known_hosts", "insecure")
                        .put("path", uploadedRemoteFile)
                        .put("local_path", uploadSource.absolutePath)
                        .toString()
                )
            )
            assertTrue(uploadOutput.toString(), uploadOutput.getBoolean("ok"))
            assertEquals(uploadBytes.size.toLong(), uploadOutput.getLong("bytes_uploaded"))
            assertEquals(uploadSha256, uploadOutput.getString("local_sha256"))
            assertEquals(uploadSha256, uploadOutput.getString("remote_sha256"))
            assertTrue(uploadOutput.getBoolean("sha256_verified"))

            val uploadedReadOutput = JSONObject(
                tool.execute(
                    JSONObject()
                        .put("action", "read_file")
                        .put("host", "127.0.0.1")
                        .put("port", fixture.port)
                        .put("user", fixture.user)
                        .put("private_key_path", fixture.clientKey.absolutePath)
                        .put("known_hosts", "insecure")
                        .put("path", uploadedRemoteFile)
                        .put("encoding", "base64")
                        .toString()
                )
            )
            assertEquals(
                Base64.getEncoder().encodeToString(uploadBytes),
                uploadedReadOutput.getString("content_base64"),
            )
            assertEquals(uploadSha256, uploadedReadOutput.getString("sha256"))

            val hashOutput = JSONObject(
                tool.execute(
                    JSONObject()
                        .put("action", "hash_file")
                        .put("host", "127.0.0.1")
                        .put("port", fixture.port)
                        .put("user", fixture.user)
                        .put("private_key_path", fixture.clientKey.absolutePath)
                        .put("known_hosts", "insecure")
                        .put("path", uploadedRemoteFile)
                        .toString()
                )
            )
            assertTrue(hashOutput.toString(), hashOutput.getBoolean("ok"))
            assertEquals("sha256", hashOutput.getString("hash_algorithm"))
            assertEquals(uploadSha256, hashOutput.getString("sha256"))

            val downloadTarget = File(tempDir, "local/downloaded/blob.bin")
            val downloadOutput = JSONObject(
                tool.execute(
                    JSONObject()
                        .put("action", "download_file")
                        .put("host", "127.0.0.1")
                        .put("port", fixture.port)
                        .put("user", fixture.user)
                        .put("private_key_path", fixture.clientKey.absolutePath)
                        .put("known_hosts", "insecure")
                        .put("path", uploadedRemoteFile)
                        .put("local_path", downloadTarget.absolutePath)
                        .toString()
                )
            )
            assertTrue(downloadOutput.toString(), downloadOutput.getBoolean("ok"))
            assertEquals(uploadBytes.size.toLong(), downloadOutput.getLong("bytes_downloaded"))
            assertEquals(uploadSha256, downloadOutput.getString("remote_sha256"))
            assertEquals(uploadSha256, downloadOutput.getString("local_sha256"))
            assertTrue(downloadOutput.getBoolean("sha256_verified"))
            assertTrue(uploadBytes.contentEquals(downloadTarget.readBytes()))

            val directorySource = File(tempDir, "local/tree-source")
            val firstFile = File(directorySource, "a/first.txt")
            val secondFile = File(directorySource, "a/b/second.bin")
            firstFile.parentFile?.mkdirs()
            secondFile.parentFile?.mkdirs()
            firstFile.writeText("first")
            secondFile.writeBytes(byteArrayOf(9, 8, 7, 6))
            val remoteDirectory = File(tempDir, "remote/tree-uploaded").absolutePath
            val uploadDirectoryOutput = JSONObject(
                tool.execute(
                    JSONObject()
                        .put("action", "upload_directory")
                        .put("host", "127.0.0.1")
                        .put("port", fixture.port)
                        .put("user", fixture.user)
                        .put("private_key_path", fixture.clientKey.absolutePath)
                        .put("known_hosts", "insecure")
                        .put("path", remoteDirectory)
                        .put("local_path", directorySource.absolutePath)
                        .toString()
                )
            )
            assertTrue(uploadDirectoryOutput.toString(), uploadDirectoryOutput.getBoolean("ok"))
            assertEquals(2, uploadDirectoryOutput.getInt("files_uploaded"))
            assertEquals(9L, uploadDirectoryOutput.getLong("bytes_uploaded"))
            assertEquals(2, uploadDirectoryOutput.getJSONArray("sha256_manifest").length())
            assertTrue(
                uploadDirectoryOutput
                    .getJSONArray("sha256_manifest")
                    .let { manifest -> (0 until manifest.length()).all { index -> manifest.getJSONObject(index).getBoolean("sha256_verified") } },
            )

            val downloadDirectoryTarget = File(tempDir, "local/tree-downloaded")
            val downloadDirectoryOutput = JSONObject(
                tool.execute(
                    JSONObject()
                        .put("action", "download_directory")
                        .put("host", "127.0.0.1")
                        .put("port", fixture.port)
                        .put("user", fixture.user)
                        .put("private_key_path", fixture.clientKey.absolutePath)
                        .put("known_hosts", "insecure")
                        .put("path", remoteDirectory)
                        .put("local_path", downloadDirectoryTarget.absolutePath)
                        .toString()
                )
            )
            assertTrue(downloadDirectoryOutput.toString(), downloadDirectoryOutput.getBoolean("ok"))
            assertEquals(2, downloadDirectoryOutput.getInt("files_downloaded"))
            assertEquals(9L, downloadDirectoryOutput.getLong("bytes_downloaded"))
            assertEquals("first", File(downloadDirectoryTarget, "a/first.txt").readText())
            assertTrue(byteArrayOf(9, 8, 7, 6).contentEquals(File(downloadDirectoryTarget, "a/b/second.bin").readBytes()))
            assertTrue(
                downloadDirectoryOutput
                    .getJSONArray("sha256_manifest")
                    .let { manifest -> (0 until manifest.length()).all { index -> manifest.getJSONObject(index).getBoolean("sha256_verified") } },
            )
            } finally {
                sshd?.destroy()
                sshd?.waitFor()
                tempDir.deleteRecursively()
            }
        }
    }
}

private data class LocalSshdFixture(
    val process: Process,
    val port: Int,
    val user: String,
    val clientKey: File,
)

private fun startLocalSshd(tempDir: File): LocalSshdFixture {
    val hostKey = File(tempDir, "host_ed25519")
    val clientKey = File(tempDir, "client_ed25519")
    runCommand("ssh-keygen", "-q", "-t", "ed25519", "-N", "", "-f", hostKey.absolutePath)
    runCommand("ssh-keygen", "-q", "-t", "ed25519", "-N", "", "-f", clientKey.absolutePath)
    val authorizedKeys = File(tempDir, "authorized_keys")
    authorizedKeys.writeText(File("${clientKey.absolutePath}.pub").readText())
    val port = freeLocalPort()
    val config = File(tempDir, "sshd_config")
    config.writeText(
        """
        Port $port
        ListenAddress 127.0.0.1
        HostKey ${hostKey.absolutePath}
        AuthorizedKeysFile ${authorizedKeys.absolutePath}
        PidFile ${File(tempDir, "sshd.pid").absolutePath}
        PasswordAuthentication no
        PubkeyAuthentication yes
        ChallengeResponseAuthentication no
        StrictModes no
        Subsystem sftp internal-sftp
        """.trimIndent()
    )
    val process = ProcessBuilder("sshd", "-D", "-e", "-f", config.absolutePath)
        .redirectErrorStream(true)
        .start()
    waitForPort(process, port)
    return LocalSshdFixture(
        process = process,
        port = port,
        user = runCommand("id", "-un").trim(),
        clientKey = clientKey,
    )
}

private fun waitForPort(process: Process, port: Int) {
    repeat(80) {
        runCatching {
            Socket("127.0.0.1", port).use { return }
        }
        if (!process.isAlive) {
            error("sshd exited before listening: ${process.inputStream.bufferedReader().readText()}")
        }
        Thread.sleep(100)
    }
    error("sshd did not listen on port $port")
}

private fun freeLocalPort(): Int = java.net.ServerSocket(0).use { it.localPort }

private fun commandExists(command: String): Boolean =
    runCatching { runCommand("sh", "-c", "command -v $command") }.getOrNull()?.isNotBlank() == true

private fun runCommand(vararg command: String): String {
    val process = ProcessBuilder(*command).redirectErrorStream(true).start()
    val output = process.inputStream.bufferedReader().readText()
    val exitCode = process.waitFor()
    if (exitCode != 0) {
        error("${command.joinToString(" ")} failed with $exitCode: $output")
    }
    return output
}

private fun sha256Hex(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256")
        .digest(bytes)
        .joinToString(separator = "") { byte -> "%02x".format(byte.toInt() and 0xff) }
