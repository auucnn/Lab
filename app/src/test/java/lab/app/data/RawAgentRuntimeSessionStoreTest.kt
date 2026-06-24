package lab.app.data

import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.zip.ZipInputStream
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RawAgentRuntimeSessionStoreTest {
    @Test
    fun sessionStateIncludesAuditAndRequestedSurfaces() {
        var now = 1_000L
        val store = RawAgentRuntimeSessionStore(
            nowMillis = { now },
            sessionIdFactory = { "s_test" },
        )

        val sessionId = store.createSession(
            label = "local test",
            surfaces = JSONArray().put("gui").put("ssh"),
        )
        now = 1_120L
        store.recordAction(
            sessionId = sessionId,
            tool = "session_observe",
            ok = true,
            reason = "ok",
            durationMs = 12,
        )

        val stateArtifact = store.sessionStateArtifacts(sessionId).getJSONObject(0)
        val state = JSONObject(stateArtifact.getString("content"))

        assertEquals("s_test", sessionId)
        assertEquals("runtime_session_state", stateArtifact.getString("kind"))
        assertEquals("local test", state.getString("label"))
        assertEquals("""["gui","ssh"]""", state.getJSONArray("surfaces").toString())
        assertEquals("active", state.getString("status"))
        assertEquals(0, state.getInt("reset_count"))
        assertEquals(2, state.getInt("audit_count"))
        assertEquals(2, state.getInt("audit_returned"))
        assertTrue(state.getJSONArray("audit").toString().contains("session_create"))
        assertTrue(state.getJSONArray("audit").toString().contains("session_observe"))
    }

    @Test
    fun sessionStateCanLimitAuditForRealtimeObservation() {
        val store = RawAgentRuntimeSessionStore(sessionIdFactory = { "s_audit_limit" })
        val sessionId = store.createSession()
        repeat(5) { index ->
            store.recordAction(
                sessionId = sessionId,
                tool = "tool_$index",
                ok = true,
                reason = "ok",
                durationMs = index.toLong(),
            )
        }

        val limited = store.sessionStateJson(
            sessionId = sessionId,
            includeAudit = true,
            maxAudit = 2,
        )
        val hidden = store.sessionStateJson(
            sessionId = sessionId,
            includeAudit = false,
            maxAudit = null,
        )

        assertEquals(6, limited.getInt("audit_count"))
        assertEquals(2, limited.getInt("audit_returned"))
        assertTrue(limited.getJSONArray("audit").toString().contains("tool_4"))
        assertFalse(limited.getJSONArray("audit").toString().contains("tool_0"))
        assertEquals(6, hidden.getInt("audit_count"))
        assertEquals(0, hidden.getInt("audit_returned"))
        assertEquals(0, hidden.getJSONArray("audit").length())
    }

    @Test
    fun auditEventsCarryReplaySummaryWithoutSecretPayloads() {
        var now = 3_000L
        val store = RawAgentRuntimeSessionStore(
            nowMillis = { now },
            sessionIdFactory = { "s_replay" },
        )
        val sessionId = store.createSession(
            label = "replay",
            surfaces = JSONArray().put("web").put("ssh"),
            action = JSONObject()
                .put("label", "replay")
                .put("surfaces", JSONArray().put("web").put("ssh"))
                .put(
                    "ssh",
                    JSONObject()
                        .put("target", "root@example.com")
                        .put("password", "hidden secret"),
                ),
        )
        now = 3_120L
        store.recordAction(
            sessionId = sessionId,
            tool = "web_read",
            ok = true,
            reason = "ok",
            durationMs = 48,
            action = JSONObject()
                .put("url", "https://example.com")
                .put("max_chars", 2000),
            sessionObservation = store.sessionStateJson(sessionId),
            tty = JSONObject()
                .put("stdout", "ready\nhidden secret second line")
                .put("running", false)
                .put("exit_code", 0),
            web = JSONObject()
                .put("url", "https://example.com")
                .put("title", "Example")
                .put("status_code", 200)
                .put("text", "Rendered page\nhidden secret second line")
                .put("snapshot_uri", "artifact://runtime/s_replay/web/read.md")
                .put("screenshot_uri", "artifact://runtime/s_replay/web/read.jpg")
                .put("engine", "android_webview"),
            artifacts = JSONArray()
                .put(
                    JSONObject()
                        .put("uri", "artifact://runtime/s_replay/web/read.md")
                        .put("path", "web/read.md")
                        .put("content", "hidden secret content"),
                ),
        )

        val audit = store.sessionStateJson(sessionId)
            .getJSONArray("audit")
        val create = audit.getJSONObject(0)
        val webRead = audit.getJSONObject(1)

        assertEquals(1L, create.getLong("seq"))
        assertEquals("session_create", create.getString("tool"))
        assertEquals("session", create.getString("surface"))
        assertEquals("built_in_orchestrator", create.getString("driver"))
        assertTrue(create.getJSONObject("action").getBoolean("ssh_bound"))
        assertEquals(2L, webRead.getLong("seq"))
        assertEquals("web", webRead.getString("surface"))
        assertEquals("built_in_web", webRead.getString("driver"))
        assertEquals("https://example.com", webRead.getJSONObject("action").getString("url"))
        assertEquals("Example", webRead.getJSONObject("observation").getJSONObject("web").getString("title"))
        assertEquals("Rendered page", webRead.getJSONObject("observation").getJSONObject("web").getString("text_preview"))
        assertEquals("ready", webRead.getJSONObject("observation").getJSONObject("tty").getString("stdout_preview"))
        assertEquals(1, webRead.getJSONObject("observation").getJSONObject("artifacts").getInt("count"))
        assertTrue(
            webRead.getJSONObject("observation")
                .getJSONObject("artifacts")
                .getJSONArray("uris")
                .toString()
                .contains("artifact://runtime/s_replay/web/read.md"),
        )
        assertFalse(audit.toString().contains("hidden secret"))
        assertFalse(audit.toString().contains("root@example.com"))
    }

    @Test
    fun writeListAndReadTextArtifact() {
        val store = RawAgentRuntimeSessionStore(sessionIdFactory = { "s_artifacts" })
        val sessionId = store.createSession()

        val write = store.writeArtifact(
            sessionId = sessionId,
            path = "logs/result.txt",
            content = "done",
            contentBase64 = "",
        )
        val written = write.artifacts.getJSONObject(0)
        val uri = written.getString("uri")
        val list = store.listArtifacts(sessionId)
        val read = store.readArtifact(sessionId, uri)
        val contentArtifact = read.artifacts.getJSONObject(0)

        assertTrue(write.ok)
        assertEquals("artifact://runtime/s_artifacts/logs/result.txt", uri)
        assertTrue(list.ok)
        assertTrue(list.artifacts.toString().contains("logs/result.txt"))
        assertTrue(read.ok)
        assertEquals("done", contentArtifact.getString("content"))
    }

    @Test
    fun readSyntheticRuntimeArtifactsReturnedBySessionAndList() {
        val store = RawAgentRuntimeSessionStore(sessionIdFactory = { "s_synthetic" })
        val sessionId = store.createSession(label = "synthetic")
        store.writeArtifact(
            sessionId = sessionId,
            path = "logs/result.txt",
            content = "done",
            contentBase64 = "",
        )

        val sessionStateUri = store.sessionStateArtifacts(sessionId)
            .getJSONObject(0)
            .getString("uri")
        val artifactListUri = store.listArtifacts(sessionId)
            .artifacts
            .getJSONObject(0)
            .getString("uri")
        val sessionState = store.readArtifact(sessionId, sessionStateUri)
            .artifacts
            .getJSONObject(0)
        val artifactList = store.readArtifact(sessionId, artifactListUri)
            .artifacts
            .getJSONObject(0)
        val sessionJson = JSONObject(sessionState.getString("content"))
        val listJson = JSONArray(artifactList.getString("content"))

        assertEquals("runtime_session_state", sessionState.getString("kind"))
        assertEquals("synthetic", sessionJson.getString("label"))
        assertEquals(1, sessionJson.getInt("artifact_count"))
        assertEquals("runtime_artifact_list", artifactList.getString("kind"))
        assertTrue(listJson.toString().contains("logs/result.txt"))
    }

    @Test
    fun exportArtifactsCreatesReadableZipArtifact() {
        val store = RawAgentRuntimeSessionStore(sessionIdFactory = { "s_zip" })
        val sessionId = store.createSession()
        store.writeArtifact(
            sessionId = sessionId,
            path = "logs/result.txt",
            content = "done",
            contentBase64 = "",
        )

        val export = store.exportArtifacts(sessionId, "zip")
        val exportArtifact = export.artifacts.getJSONObject(0)
        val exported = store.readArtifact(sessionId, exportArtifact.getString("uri"))
            .artifacts
            .getJSONObject(0)
        val zipBytes = Base64.getDecoder().decode(exported.getString("content_base64"))
        val entries = buildList {
            ZipInputStream(ByteArrayInputStream(zipBytes)).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    add(entry.name)
                    zip.closeEntry()
                }
            }
        }

        assertTrue(export.ok)
        assertEquals("application/zip", exportArtifact.getString("mime_type"))
        assertTrue(entries.contains("runtime/session_state.json"))
        assertTrue(entries.contains("runtime/artifacts.json"))
        assertTrue(entries.contains("logs/result.txt"))
    }

    @Test
    fun exportArtifactsCreatesReadableTarArtifact() {
        val store = RawAgentRuntimeSessionStore(sessionIdFactory = { "s_tar" })
        val sessionId = store.createSession()
        store.writeArtifact(
            sessionId = sessionId,
            path = "logs/result.txt",
            content = "done",
            contentBase64 = "",
        )

        val export = store.exportArtifacts(sessionId, "tar")
        val exportArtifact = export.artifacts.getJSONObject(0)
        val exported = store.readArtifact(sessionId, exportArtifact.getString("uri"))
            .artifacts
            .getJSONObject(0)
        val tarBytes = Base64.getDecoder().decode(exported.getString("content_base64"))
        val entries = tarEntries(tarBytes)

        assertTrue(export.ok)
        assertEquals("application/x-tar", exportArtifact.getString("mime_type"))
        assertTrue(entries.containsKey("runtime/session_state.json"))
        assertTrue(entries.containsKey("runtime/artifacts.json"))
        assertEquals("done", entries["logs/result.txt"])
    }

    @Test
    fun stopAndResetSessionControlsStateAndArtifacts() {
        var now = 2_000L
        val store = RawAgentRuntimeSessionStore(
            nowMillis = { now },
            sessionIdFactory = { "s_stop" },
        )
        val sessionId = store.createSession(label = "stop test")
        store.writeArtifact(
            sessionId = sessionId,
            path = "logs/before-reset.txt",
            content = "keep until reset",
            contentBase64 = "",
        )

        now = 2_100L
        val stop = store.stopSession(sessionId, "manual stop")
        val stoppedState = JSONObject(
            stop.artifacts.getJSONObject(0).getString("content")
        )

        assertTrue(stop.ok)
        assertTrue(store.isStopped(sessionId))
        assertEquals("stopped", stoppedState.getString("status"))
        assertEquals(2_100L, stoppedState.getLong("stopped_at_ms"))
        assertEquals("manual stop", stoppedState.getString("stopped_reason"))
        assertEquals(1, stoppedState.getInt("artifact_count"))

        now = 2_200L
        val reset = store.resetSession(
            sessionId = sessionId,
            clearArtifacts = true,
            reason = "retry from clean state",
        )
        val resetState = JSONObject(
            reset.artifacts.getJSONObject(0).getString("content")
        )

        assertTrue(reset.ok)
        assertFalse(store.isStopped(sessionId))
        assertEquals("active", resetState.getString("status"))
        assertTrue(resetState.isNull("stopped_at_ms"))
        assertEquals("", resetState.getString("stopped_reason"))
        assertEquals(1, resetState.getInt("reset_count"))
        assertEquals("retry from clean state", resetState.getString("last_reset_reason"))
        assertEquals(0, resetState.getInt("artifact_count"))
        assertEquals(1, resetState.getInt("audit_count"))
        assertTrue(resetState.getJSONArray("audit").toString().contains("session_reset"))
    }

    @Test
    fun rejectsUnsafeArtifactInput() {
        val store = RawAgentRuntimeSessionStore(sessionIdFactory = { "s_safe" })
        val sessionId = store.createSession()

        val pathTraversal = store.writeArtifact(
            sessionId = sessionId,
            path = "../secret.txt",
            content = "no",
            contentBase64 = "",
        )
        val invalidBase64 = store.writeArtifact(
            sessionId = sessionId,
            path = "safe.bin",
            content = "",
            contentBase64 = "not base64",
        )
        val invalidExport = store.exportArtifacts(sessionId, "7z")

        assertFalse(pathTraversal.ok)
        assertEquals("artifact_path_invalid", pathTraversal.reason)
        assertFalse(invalidBase64.ok)
        assertEquals("artifact_content_base64_invalid", invalidBase64.reason)
        assertFalse(invalidExport.ok)
        assertEquals("artifact_export_format_invalid", invalidExport.reason)
    }

    private fun tarEntries(bytes: ByteArray): Map<String, String> {
        val entries = linkedMapOf<String, String>()
        var offset = 0
        while (offset + 512 <= bytes.size) {
            val name = String(bytes.copyOfRange(offset, offset + 100), StandardCharsets.UTF_8)
                .trimEnd('\u0000')
            if (name.isBlank()) break
            val prefix = String(bytes.copyOfRange(offset + 345, offset + 500), StandardCharsets.UTF_8)
                .trimEnd('\u0000')
            val path = if (prefix.isBlank()) name else "$prefix/$name"
            val sizeText = String(bytes.copyOfRange(offset + 124, offset + 136), StandardCharsets.UTF_8)
                .trim('\u0000', ' ')
            val size = sizeText.toIntOrNull(radix = 8) ?: 0
            val contentStart = offset + 512
            val contentEnd = contentStart + size
            entries[path] = String(bytes.copyOfRange(contentStart, contentEnd), StandardCharsets.UTF_8)
            val padding = (512 - size % 512) % 512
            offset = contentEnd + padding
        }
        return entries
    }
}
