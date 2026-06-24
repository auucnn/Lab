package lab.app.ui

import lab.app.data.AppLanguage
import lab.app.data.InstalledSkill
import lab.app.data.McpServerConfig
import lab.app.data.McpTransportConfig
import lab.app.data.SkillInstallKind
import lab.app.data.SkillInstallSource
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolActionSummaryTest {
    @Test
    fun agentModeSubtitleShowsLocalCapabilities() {
        assertEquals("本机 · 触控 · 屏幕 · 工具", agentModeActionSubtitle(isChinese = true))
        assertEquals("Local · touch · screen · tools", agentModeActionSubtitle(isChinese = false))
    }

    @Test
    fun skillSubtitleShowsSourceAndToolCount() {
        val skill = InstalledSkill(
            id = "skill-1",
            name = "Repo Helper",
            description = "Work with code",
            allowedTools = listOf("bash", "edit"),
            skillRootPath = "/skills/repo",
            skillMdPath = "/skills/repo/SKILL.md",
            source = SkillInstallSource(kind = SkillInstallKind.GitHub),
        )

        assertEquals("技能 · GitHub · 工具 2", skill.toolActionSubtitle(isChinese = true))
    }

    @Test
    fun stdioMcpSubtitleShowsLocalCommandOnly() {
        val server = McpServerConfig(
            id = "mcp-1",
            displayName = "Local MCP",
            transport = McpTransportConfig.StdIo(
                command = "/data/data/com.termux/files/usr/bin/python",
                arguments = listOf("server.py"),
                environment = emptyList(),
            ),
        )

        assertEquals("MCP · 本机进程 · python", server.toolActionSubtitle(isChinese = true))
    }

    @Test
    fun httpMcpSubtitleShowsEndpointWithoutQuerySecret() {
        val server = McpServerConfig(
            id = "mcp-2",
            displayName = "Remote MCP",
            transport = McpTransportConfig.StreamableHttp(
                url = "https://example.com/mcp?token=secret",
                headers = emptyList(),
            ),
        )

        val summary = server.toolActionSubtitle(isChinese = false)

        assertEquals("MCP · HTTP · example.com/mcp", summary)
        assertTrue(!summary.contains("secret"))
    }


    @Test
    fun agentDisplayGestureLabelsAreDirect() {
        val strings = labStringsFor(AppLanguage.SimplifiedChinese)
        val longTap = JSONObject()
            .put("action", "long_tap")
            .put("x", 250)
            .put("y", 600)
            .put("duration_ms", 900)
        val doubleTap = JSONObject()
            .put("action", "double_tap")
            .put("x", 500)
            .put("y", 500)

        assertEquals("正在长按图形控制屏幕", strings.toolInvocationTitleLabel("agent_display", true, longTap))
        assertEquals("已双击图形控制屏幕", strings.toolInvocationTitleLabel("agent_display", false, doubleTap))
        assertEquals("agent_display long_tap x=250 y=600 900ms", strings.toolInvocationCommandLabel("agent_display", longTap))
        assertEquals("agent_display double_tap x=500 y=500", strings.toolInvocationCommandLabel("agent_display", doubleTap))
    }

    @Test
    fun timeToolLabelsAreReadable() {
        val strings = labStringsFor(AppLanguage.English)
        val arguments = JSONObject().put("timezone", "UTC")

        assertEquals("Getting time UTC", strings.toolInvocationTitleLabel("get_time", true, arguments))
        assertEquals("Got time UTC", strings.toolInvocationTitleLabel("get_time", false, arguments))
        assertEquals("time UTC", strings.toolInvocationCommandLabel("get_time", arguments))
    }

    @Test
    fun runToolBatchLabelsShowModeAndCount() {
        val strings = labStringsFor(AppLanguage.English)
        val arguments = JSONObject()
            .put("mode", "parallel")
            .put(
                "calls",
                JSONArray()
                    .put(JSONObject().put("tool_name", "read"))
                    .put(JSONObject().put("tool_name", "grep")),
            )

        assertEquals("Running batch 2 tools", strings.toolInvocationTitleLabel("run_tool_batch", true, arguments))
        assertEquals("Ran batch 2 tools", strings.toolInvocationTitleLabel("run_tool_batch", false, arguments))
        assertEquals("parallel · 2 tools", strings.toolInvocationCommandLabel("run_tool_batch", arguments))
    }

    @Test
    fun runToolBatchResultSummarizesFailureReasons() {
        val strings = labStringsFor(AppLanguage.English)
        val output = JSONObject()
            .put("ok", false)
            .put("mode", "sequential")
            .put(
                "results",
                JSONArray()
                    .put(
                        JSONObject()
                            .put("ok", true)
                            .put("tool_name", "read")
                            .put("arguments", JSONObject().put("path", "README.md"))
                            .put("output", JSONObject().put("stdout", "file content").toString())
                    )
                    .put(
                        JSONObject()
                            .put("ok", false)
                            .put("tool_name", "bash")
                            .put("arguments", JSONObject().put("command", "false"))
                            .put("output", JSONObject().put("errmsg", "Command failed").toString())
                    ),
            )

        val summary = strings.formatRunToolBatchResult(output)

        assertTrue(summary.contains("Batch: sequential · 2 tools · 1 ok · 1 failed"))
        assertTrue(summary.contains("✓ read README.md"))
        assertTrue(summary.contains("✕ false — Command failed"))
    }

    @Test
    fun runtimeActionLabelsUseSelectedToolWithoutCredentialNoise() {
        val strings = labStringsFor(AppLanguage.English)
        val webRead = JSONObject()
            .put("tool", "web_read")
            .put("arguments", JSONObject().put("url", "https://example.com?q=runtime"))
        val sessionCreate = JSONObject()
            .put("tool", "session_create")
            .put(
                "arguments",
                JSONObject()
                    .put("label", "deploy")
                    .put("surfaces", JSONArray().put("ssh").put("web"))
                    .put(
                        "ssh",
                        JSONObject()
                            .put("target", "root@example.com")
                            .put("password", "secret"),
                    ),
            )

        assertEquals(
            "Ran runtime web_read https://example.com?q=runtime",
            strings.toolInvocationTitleLabel("runtime_action", false, webRead),
        )
        assertEquals(
            "runtime web_read https://example.com?q=runtime",
            strings.toolInvocationCommandLabel("runtime_action", webRead),
        )

        val command = strings.toolInvocationCommandLabel("runtime_action", sessionCreate)
        assertEquals("runtime session_create deploy ssh,web", command)
        assertFalse(command.contains("secret"))
        assertFalse(command.contains("root@example.com"))
    }

    @Test
    fun runtimeActionResultSummarizesUnifiedObservation() {
        val strings = labStringsFor(AppLanguage.English)
        val output = JSONObject()
            .put("ok", true)
            .put("reason", "ok")
            .put("tool", "web_read")
            .put("session_id", "s_123")
            .put("duration_ms", 120)
            .put("screenshot_base64", "YWJj")
            .put(
                "observation",
                JSONObject()
                    .put(
                        "session",
                        JSONObject()
                            .put("session_id", "s_123")
                            .put("status", "active")
                            .put("artifact_count", 2)
                            .put("audit_count", 3),
                    )
                    .put(
                        "tty",
                        JSONObject()
                            .put("session_active", true)
                            .put("running", false)
                            .put("exit_code", 0)
                            .put("stdout", "ready\nnext"),
                    )
                    .put(
                        "gui",
                        JSONObject()
                            .put("active_window", "GUI Control display")
                            .put("screenshot", "artifact://runtime/s_123/screenshots/gui.jpg")
                            .put("screen_size", JSONArray().put(1080).put(2400)),
                    )
                    .put(
                        "web",
                        JSONObject()
                            .put("title", "Example")
                            .put("url", "https://example.com")
                            .put("status_code", 200)
                            .put("snapshot_uri", "artifact://runtime/s_123/web/read.md")
                            .put("screenshot_uri", "artifact://runtime/s_123/web/read.jpg"),
                    )
                    .put(
                        "artifacts",
                        JSONArray()
                            .put(JSONObject().put("path", "web/read.md"))
                            .put(JSONObject().put("path", "web/read.jpg")),
                    ),
            )

        val summary = strings.formatRuntimeActionResult(output)

        assertTrue(summary.contains("Runtime: web_read · ok · 120 ms"))
        assertTrue(summary.contains("session: active · s_123 · artifacts 2 · audit 3"))
        assertTrue(summary.contains("tty: running=false · exit 0 · ready"))
        assertTrue(summary.contains("gui: GUI Control display · artifact://runtime/s_123/screenshots/gui.jpg · screenshot returned · 1080x2400"))
        assertFalse(summary.contains("Agent" + " Mode virtual display"))
        assertTrue(summary.contains("web: Example · https://example.com · 200"))
        assertTrue(summary.contains("snapshot artifact://runtime/s_123/web/read.md"))
        assertTrue(summary.contains("artifacts: 2 · web/read.md, web/read.jpg"))
        assertFalse(summary.contains(strings.noOutput))
    }

    @Test
    fun sshReadFileResultShowsContentAndTruthfulMetadata() {
        val strings = labStringsFor(AppLanguage.English)
        val output = JSONObject()
            .put("ok", true)
            .put("path", "/srv/app/config.yaml")
            .put("encoding", "utf8")
            .put("content", "name: lab\nmode: agent")
            .put("content_truncated", true)
            .put("size_bytes", 5_000)
            .put("bytes_read", 4_000)
            .put("bytes_truncated", true)
            .put("sha256_complete", false)
            .put("sha256_available_via", "hash_file")

        val summary = strings.formatSshToolResult(output)

        assertTrue(summary.startsWith("name: lab\nmode: agent"))
        assertTrue(summary.contains("Content truncated for readability."))
        assertTrue(summary.contains("Read 3.9 KB / 4.9 KB"))
        assertTrue(summary.contains("File bytes truncated"))
        assertTrue(summary.contains("Full SHA-256 via hash_file"))
        assertFalse(summary.contains("No output"))
    }

    @Test
    fun sshBase64ResultKeepsDataSeparateFromTruncationLabel() {
        val strings = labStringsFor(AppLanguage.SimplifiedChinese)
        val output = JSONObject()
            .put("ok", true)
            .put("encoding", "base64")
            .put("content_base64", "QUJDRA==")
            .put("content_truncated", true)
            .put("size_bytes", 4)
            .put("bytes_read", 4)
            .put("bytes_truncated", false)
            .put("sha256_complete", true)
            .put("sha256", "hash")

        val summary = strings.formatSshToolResult(output)

        assertTrue(summary.startsWith("Base64 预览\nQUJDRA=="))
        assertTrue(summary.contains("内容已截断，便于阅读。"))
        assertTrue(summary.contains("读取 4 B / 4 B"))
        assertTrue(summary.contains("SHA-256 完整"))
        assertFalse(summary.lines().first { it == "QUJDRA==" }.contains("截断"))
    }

    @Test
    fun sshLabelsUseSearchLikeTargetWithoutLeakingSecrets() {
        val strings = labStringsFor(AppLanguage.English)
        val uriArguments = JSONObject()
            .put("action", "exec")
            .put("target", "ssh://deploy:secret@example.com:2222")
            .put("command", "uptime")

        assertEquals(
            "Using SSH exec example.com:2222 uptime",
            strings.toolInvocationTitleLabel("ssh", true, uriArguments),
        )
        assertEquals(
            "ssh exec example.com:2222 -- uptime",
            strings.toolInvocationCommandLabel("ssh", uriArguments),
        )
        assertFalse(strings.toolInvocationTitleLabel("ssh", true, uriArguments).contains("secret"))
        assertFalse(strings.toolInvocationCommandLabel("ssh", uriArguments).contains("secret"))

        val commandArguments = JSONObject()
            .put("action", "check")
            .put("connection", "ssh -i '~/.ssh/lab key' -p 2201 deploy@example.net")

        assertEquals(
            "ssh check example.net:2201",
            strings.toolInvocationCommandLabel("ssh", commandArguments),
        )
    }
}
