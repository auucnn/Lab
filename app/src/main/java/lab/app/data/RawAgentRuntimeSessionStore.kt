package lab.app.data

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.json.JSONArray
import org.json.JSONObject

internal data class RawAgentRuntimeStoreResult(
    val ok: Boolean,
    val reason: String,
    val artifacts: JSONArray = JSONArray(),
)

internal class RawAgentRuntimeSessionStore(
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val sessionIdFactory: () -> String = {
        "s_${UUID.randomUUID().toString().replace("-", "").take(12)}"
    },
) {
    private val sessions = ConcurrentHashMap<String, RawRuntimeSession>()

    fun createSession(
        label: String = "",
        surfaces: JSONArray? = null,
        action: JSONObject? = null,
    ): String {
        val sessionId = sessionIdFactory()
        val now = nowMillis()
        val session = RawRuntimeSession(
            id = sessionId,
            label = label.trim(),
            surfaces = surfaces.toStringList(),
            createdAtMillis = now,
        )
        sessions[sessionId] = session
        recordAction(
            sessionId = sessionId,
            tool = RawAgentRuntimeTool.SessionCreate.wireName,
            ok = true,
            reason = "ok",
            durationMs = 0L,
            action = action,
        )
        return sessionId
    }

    fun exists(sessionId: String): Boolean =
        sessions.containsKey(sessionId)

    fun isStopped(sessionId: String): Boolean =
        sessions[sessionId]?.let { session ->
            synchronized(session) { session.status == RuntimeSessionStatusStopped }
        } ?: false

    fun stopSession(
        sessionId: String,
        reason: String,
        action: JSONObject? = null,
    ): RawAgentRuntimeStoreResult {
        val session = sessions[sessionId]
            ?: return RawAgentRuntimeStoreResult(ok = false, reason = "session_unknown")
        synchronized(session) {
            session.status = RuntimeSessionStatusStopped
            session.stoppedAtMillis = nowMillis()
            session.stoppedReason = reason.trim()
        }
        recordAction(
            sessionId = sessionId,
            tool = RawAgentRuntimeTool.SessionStop.wireName,
            ok = true,
            reason = "ok",
            durationMs = 0L,
            action = action,
            sessionObservation = sessionStateJson(sessionId),
        )
        return RawAgentRuntimeStoreResult(ok = true, reason = "ok", artifacts = sessionStateArtifacts(sessionId))
    }

    fun resetSession(
        sessionId: String,
        clearArtifacts: Boolean,
        reason: String,
        action: JSONObject? = null,
    ): RawAgentRuntimeStoreResult {
        val session = sessions[sessionId]
            ?: return RawAgentRuntimeStoreResult(ok = false, reason = "session_unknown")
        synchronized(session) {
            if (clearArtifacts) {
                session.artifacts.clear()
            }
            session.audit.clear()
            session.status = RuntimeSessionStatusActive
            session.stoppedAtMillis = null
            session.stoppedReason = ""
            session.resetCount += 1
            session.lastResetReason = reason.trim()
        }
        recordAction(
            sessionId = sessionId,
            tool = RawAgentRuntimeTool.SessionReset.wireName,
            ok = true,
            reason = "ok",
            durationMs = 0L,
            action = action,
            sessionObservation = sessionStateJson(sessionId),
        )
        return RawAgentRuntimeStoreResult(ok = true, reason = "ok", artifacts = sessionStateArtifacts(sessionId))
    }

    fun destroySession(sessionId: String) {
        sessions.remove(sessionId)
    }

    fun recordAction(
        sessionId: String,
        tool: String,
        ok: Boolean,
        reason: String,
        durationMs: Long,
        action: JSONObject? = null,
        sessionObservation: JSONObject? = null,
        tty: JSONObject? = null,
        gui: JSONObject? = null,
        web: JSONObject? = null,
        ftp: JSONObject? = null,
        artifacts: JSONArray? = null,
    ) {
        val session = sessions[sessionId] ?: return
        val toolSpec = RawAgentRuntimeStandard.toolByName(tool)
        val event = JSONObject()
            .put("seq", synchronized(session) { session.nextAuditSeq++ })
            .put("at_ms", nowMillis())
            .put("tool", tool)
            .put("surface", toolSpec?.surface?.storageValue.orEmpty())
            .put("driver", toolSpec?.driver?.storageValue.orEmpty())
            .put("ok", ok)
            .put("reason", reason)
            .put("duration_ms", durationMs.coerceAtLeast(0L))
            .put("action", runtimeAuditActionSummary(tool, action))
            .put(
                "observation",
                runtimeAuditObservationSummary(
                    session = sessionObservation,
                    tty = tty,
                    gui = gui,
                    web = web,
                    ftp = ftp,
                    artifacts = artifacts,
                ),
            )
        synchronized(session) {
            session.audit += event
            while (session.audit.size > MaxRuntimeAuditEventsPerSession) {
                session.audit.removeAt(0)
            }
        }
    }

    fun sessionStateArtifacts(sessionId: String): JSONArray {
        val session = sessions[sessionId] ?: return JSONArray()
        return JSONArray().put(runtimeSessionStateArtifact(session))
    }

    fun sessionStateJson(sessionId: String): JSONObject {
        return sessionStateJson(
            sessionId = sessionId,
            includeAudit = true,
            maxAudit = null,
        )
    }

    fun sessionStateJson(
        sessionId: String,
        includeAudit: Boolean,
        maxAudit: Int?,
    ): JSONObject {
        val session = sessions[sessionId]
            ?: return JSONObject()
                .put("session_id", sessionId)
                .put("status", "unknown")
                .put("surfaces", JSONArray())
                .put("artifact_count", 0)
                .put("audit_count", 0)
                .put("audit_returned", 0)
                .put("audit", JSONArray())
        return sessionStateJson(
            session = session,
            includeAudit = includeAudit,
            maxAudit = maxAudit,
        )
    }

    fun listArtifacts(sessionId: String): RawAgentRuntimeStoreResult {
        val session = sessions[sessionId]
            ?: return RawAgentRuntimeStoreResult(ok = false, reason = "session_unknown")
        val artifacts = synchronized(session) {
            JSONArray().apply {
                session.artifacts.values
                    .sortedBy { it.createdAtMillis }
                    .forEach { put(it.metadataJson()) }
            }
        }
        return RawAgentRuntimeStoreResult(
            ok = true,
            reason = "ok",
            artifacts = JSONArray().put(runtimeArtifactListArtifact(session, artifacts)).appendAll(artifacts),
        )
    }

    fun readArtifact(
        sessionId: String,
        uri: String,
    ): RawAgentRuntimeStoreResult {
        val session = sessions[sessionId]
            ?: return RawAgentRuntimeStoreResult(ok = false, reason = "session_unknown")
        val trimmedUri = uri.trim()
        runtimeSyntheticArtifact(session, trimmedUri)?.let { artifact ->
            return RawAgentRuntimeStoreResult(
                ok = true,
                reason = "ok",
                artifacts = JSONArray().put(artifact),
            )
        }
        val artifact = synchronized(session) { session.artifacts[uri.trim()] }
            ?: return RawAgentRuntimeStoreResult(ok = false, reason = "artifact_not_found")
        return RawAgentRuntimeStoreResult(
            ok = true,
            reason = "ok",
            artifacts = JSONArray().put(artifact.toJson(includeContent = true)),
        )
    }

    fun writeArtifact(
        sessionId: String,
        path: String,
        content: String,
        contentBase64: String,
    ): RawAgentRuntimeStoreResult {
        val session = sessions[sessionId]
            ?: return RawAgentRuntimeStoreResult(ok = false, reason = "session_unknown")
        val normalizedPath = normalizeArtifactPath(path)
            ?: return RawAgentRuntimeStoreResult(ok = false, reason = "artifact_path_invalid")
        if (content.length > MaxRuntimeArtifactTextChars) {
            return RawAgentRuntimeStoreResult(ok = false, reason = "artifact_content_too_large")
        }
        if (contentBase64.length > MaxRuntimeArtifactBase64Chars) {
            return RawAgentRuntimeStoreResult(ok = false, reason = "artifact_content_base64_too_large")
        }
        if (contentBase64.isNotBlank() && !isValidBase64(contentBase64)) {
            return RawAgentRuntimeStoreResult(ok = false, reason = "artifact_content_base64_invalid")
        }
        val uri = "artifact://runtime/$sessionId/$normalizedPath"
        val artifact = RawRuntimeArtifact(
            uri = uri,
            path = normalizedPath,
            content = content,
            contentBase64 = contentBase64.trim(),
            createdAtMillis = nowMillis(),
        )
        synchronized(session) {
            if (session.artifacts.size >= MaxRuntimeArtifactsPerSession && !session.artifacts.containsKey(uri)) {
                return RawAgentRuntimeStoreResult(ok = false, reason = "artifact_limit_reached")
            }
            session.artifacts[uri] = artifact
        }
        return RawAgentRuntimeStoreResult(
            ok = true,
            reason = "ok",
            artifacts = JSONArray().put(artifact.metadataJson()),
        )
    }

    fun exportArtifacts(
        sessionId: String,
        format: String,
    ): RawAgentRuntimeStoreResult {
        val normalizedFormat = format.trim().lowercase().ifBlank { "zip" }
        val session = sessions[sessionId]
            ?: return RawAgentRuntimeStoreResult(ok = false, reason = "session_unknown")
        val artifacts = synchronized(session) {
            session.artifacts.values.sortedBy { it.path }
        }
        val exportArtifacts = syntheticExportArtifacts(session, artifacts) + artifacts
        val (path, contentBase64) = when (normalizedFormat) {
            "zip" -> "exports/runtime-artifacts.zip" to buildZipBase64(exportArtifacts)
            "tar" -> "exports/runtime-artifacts.tar" to buildTarBase64(exportArtifacts)
            else -> return RawAgentRuntimeStoreResult(ok = false, reason = "artifact_export_format_invalid")
        }
        return writeArtifact(
            sessionId = sessionId,
            path = path,
            content = "",
            contentBase64 = contentBase64,
        )
    }

    private fun sessionStateJson(
        session: RawRuntimeSession,
        includeAudit: Boolean = true,
        maxAudit: Int? = null,
    ): JSONObject = synchronized(session) {
        val audit = when {
            !includeAudit -> emptyList()
            maxAudit != null -> session.audit.takeLast(maxAudit.coerceIn(0, MaxRuntimeAuditEventsPerSession))
            else -> session.audit
        }
        JSONObject()
            .put("session_id", session.id)
            .put("label", session.label)
            .put("surfaces", JSONArray(session.surfaces))
            .put("status", session.status)
            .put("stopped_at_ms", session.stoppedAtMillis ?: JSONObject.NULL)
            .put("stopped_reason", session.stoppedReason)
            .put("reset_count", session.resetCount)
            .put("last_reset_reason", session.lastResetReason)
            .put("created_at_ms", session.createdAtMillis)
            .put("artifact_count", session.artifacts.size)
            .put("audit_count", session.audit.size)
            .put("audit_returned", audit.size)
            .put("audit", JSONArray().apply { audit.forEach(::put) })
    }

    private fun runtimeSyntheticArtifact(
        session: RawRuntimeSession,
        uri: String,
    ): JSONObject? {
        val sessionId = session.id
        return when (uri) {
            "artifact://runtime/$sessionId/session_state.json" -> runtimeSessionStateArtifact(session)
            "artifact://runtime/$sessionId/artifacts.json" -> runtimeArtifactListArtifact(
                session = session,
                artifacts = synchronized(session) {
                    JSONArray().apply {
                        session.artifacts.values
                            .sortedBy { it.createdAtMillis }
                            .forEach { put(it.metadataJson()) }
                    }
                },
            )
            else -> null
        }
    }

    private fun runtimeSessionStateArtifact(session: RawRuntimeSession): JSONObject =
        JSONObject()
            .put("uri", "artifact://runtime/${session.id}/session_state.json")
            .put("path", "runtime/session_state.json")
            .put("kind", "runtime_session_state")
            .put("mime_type", "application/json")
            .put("content", sessionStateJson(session).toString())

    private fun runtimeArtifactListArtifact(
        session: RawRuntimeSession,
        artifacts: JSONArray,
    ): JSONObject =
        JSONObject()
            .put("uri", "artifact://runtime/${session.id}/artifacts.json")
            .put("path", "runtime/artifacts.json")
            .put("kind", "runtime_artifact_list")
            .put("mime_type", "application/json")
            .put("content", artifacts.toString())

    private fun syntheticExportArtifacts(
        session: RawRuntimeSession,
        artifacts: List<RawRuntimeArtifact>,
    ): List<RawRuntimeArtifact> {
        val createdAtMillis = nowMillis()
        val artifactList = JSONArray().apply {
            artifacts.forEach { artifact -> put(artifact.metadataJson()) }
        }
        return listOf(
            RawRuntimeArtifact(
                uri = "artifact://runtime/${session.id}/session_state.json",
                path = "runtime/session_state.json",
                content = sessionStateJson(session).toString(),
                contentBase64 = "",
                createdAtMillis = createdAtMillis,
            ),
            RawRuntimeArtifact(
                uri = "artifact://runtime/${session.id}/artifacts.json",
                path = "runtime/artifacts.json",
                content = artifactList.toString(),
                contentBase64 = "",
                createdAtMillis = createdAtMillis,
            ),
        )
    }

    private fun buildZipBase64(artifacts: List<RawRuntimeArtifact>): String {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            artifacts.forEach { artifact ->
                zip.putNextEntry(ZipEntry(artifact.path))
                zip.write(artifact.bytes())
                zip.closeEntry()
            }
        }
        return Base64.getEncoder().encodeToString(output.toByteArray())
    }

    private fun buildTarBase64(artifacts: List<RawRuntimeArtifact>): String {
        val output = ByteArrayOutputStream()
        artifacts.forEach { artifact ->
            val bytes = artifact.bytes()
            output.write(
                tarHeader(
                    path = artifact.path,
                    size = bytes.size,
                    mtimeSeconds = artifact.createdAtMillis / 1_000L,
                )
            )
            output.write(bytes)
            val padding = (TarBlockSize - bytes.size % TarBlockSize) % TarBlockSize
            if (padding > 0) output.write(ByteArray(padding))
        }
        output.write(ByteArray(TarBlockSize * 2))
        return Base64.getEncoder().encodeToString(output.toByteArray())
    }

    private fun tarHeader(
        path: String,
        size: Int,
        mtimeSeconds: Long,
    ): ByteArray {
        val (name, prefix) = splitTarPath(path.trim('/').replace('\\', '/'))
        val header = ByteArray(TarBlockSize)
        writeTarText(header, offset = 0, length = 100, value = name)
        writeTarOctal(header, offset = 100, length = 8, value = 0b110_100_100L)
        writeTarOctal(header, offset = 108, length = 8, value = 0L)
        writeTarOctal(header, offset = 116, length = 8, value = 0L)
        writeTarOctal(header, offset = 124, length = 12, value = size.toLong())
        writeTarOctal(header, offset = 136, length = 12, value = mtimeSeconds.coerceAtLeast(0L))
        for (index in 148 until 156) header[index] = ' '.code.toByte()
        header[156] = '0'.code.toByte()
        writeTarText(header, offset = 257, length = 6, value = "ustar")
        writeTarText(header, offset = 263, length = 2, value = "00")
        writeTarText(header, offset = 265, length = 32, value = "lab")
        writeTarText(header, offset = 297, length = 32, value = "lab")
        writeTarText(header, offset = 345, length = 155, value = prefix)
        val checksum = header.sumOf { byte -> byte.toInt() and 0xff }
        writeTarOctal(header, offset = 148, length = 8, value = checksum.toLong())
        return header
    }

    private fun splitTarPath(path: String): Pair<String, String> {
        if (path.toByteArray(StandardCharsets.UTF_8).size <= 100) return path to ""
        val parts = path.split('/')
        for (index in parts.size - 1 downTo 1) {
            val prefix = parts.take(index).joinToString("/")
            val name = parts.drop(index).joinToString("/")
            if (
                prefix.toByteArray(StandardCharsets.UTF_8).size <= 155 &&
                name.toByteArray(StandardCharsets.UTF_8).size <= 100
            ) {
                return name to prefix
            }
        }
        error("artifact path is too long for tar export: $path")
    }

    private fun writeTarText(
        header: ByteArray,
        offset: Int,
        length: Int,
        value: String,
    ) {
        val bytes = value.toByteArray(StandardCharsets.UTF_8)
        require(bytes.size <= length) { "tar field is too long." }
        bytes.copyInto(header, destinationOffset = offset)
    }

    private fun writeTarOctal(
        header: ByteArray,
        offset: Int,
        length: Int,
        value: Long,
    ) {
        val text = value.toString(8).takeLast(length - 2).padStart(length - 2, '0')
        writeTarText(header, offset, length - 1, text)
        header[offset + length - 1] = 0
    }

    private data class RawRuntimeSession(
        val id: String,
        val label: String,
        val surfaces: List<String>,
        val createdAtMillis: Long,
        val artifacts: LinkedHashMap<String, RawRuntimeArtifact> = LinkedHashMap(),
        val audit: MutableList<JSONObject> = mutableListOf(),
        var status: String = RuntimeSessionStatusActive,
        var stoppedAtMillis: Long? = null,
        var stoppedReason: String = "",
        var resetCount: Int = 0,
        var lastResetReason: String = "",
        var nextAuditSeq: Long = 1L,
    )

    private data class RawRuntimeArtifact(
        val uri: String,
        val path: String,
        val content: String,
        val contentBase64: String,
        val createdAtMillis: Long,
    ) {
        fun metadataJson(): JSONObject = JSONObject()
            .put("uri", uri)
            .put("path", path)
            .put("kind", "runtime_artifact")
            .put("mime_type", mimeType())
            .put("created_at_ms", createdAtMillis)
            .put("content_chars", content.length)
            .put("content_base64_chars", contentBase64.length)

        fun toJson(includeContent: Boolean): JSONObject =
            metadataJson().apply {
                if (includeContent) {
                    put("content", content)
                    if (contentBase64.isNotBlank()) {
                        put("content_base64", contentBase64)
                    }
                }
            }

        fun bytes(): ByteArray =
            if (contentBase64.isNotBlank()) {
                Base64.getDecoder().decode(contentBase64)
            } else {
                content.toByteArray(StandardCharsets.UTF_8)
            }

        private fun mimeType(): String = when {
            path.endsWith(".json", ignoreCase = true) -> "application/json"
            path.endsWith(".zip", ignoreCase = true) -> "application/zip"
            path.endsWith(".tar", ignoreCase = true) -> "application/x-tar"
            else -> "text/plain"
        }
    }

    private companion object {
        const val RuntimeSessionStatusActive = "active"
        const val RuntimeSessionStatusStopped = "stopped"
        const val MaxRuntimeArtifactsPerSession = 256
        const val MaxRuntimeAuditEventsPerSession = 200
        const val MaxRuntimeArtifactTextChars = 200_000
        const val MaxRuntimeArtifactBase64Chars = 2_000_000
        const val TarBlockSize = 512
    }
}

private fun runtimeAuditActionSummary(
    tool: String,
    action: JSONObject?,
): JSONObject {
    val summary = JSONObject()
        .put("tool", tool)
        .put("argument_keys", action.argumentKeyList())
    if (action == null) return summary
    when (tool) {
        "session_create" -> {
            summary.put("label", action.optString("label"))
            summary.put("surfaces", action.optJSONArray("surfaces") ?: JSONArray())
            summary.put("ssh_bound", action.optJSONObject("ssh") != null)
            summary.put("ftp_bound", action.optJSONObject("ftp") != null)
        }
        "session_observe" -> {
            if (action.has("include_audit")) summary.put("include_audit", action.optBoolean("include_audit"))
            if (action.has("max_audit")) summary.put("max_audit", action.optInt("max_audit"))
        }
        "session_stop",
        "session_reset" -> summary.put("reason", action.optString("reason").take(160))
        "gui_click" -> {
            summary.put("x", action.opt("x") ?: JSONObject.NULL)
            summary.put("y", action.opt("y") ?: JSONObject.NULL)
            summary.put("button", action.optString("button").ifBlank { "left" })
        }
        "gui_type" -> summary.put("text_chars", action.optString("text").length)
        "gui_key" -> summary.put("key", action.optString("key"))
        "gui_hotkey" -> summary.put("keys", action.optJSONArray("keys") ?: JSONArray())
        "gui_observe",
        "gui_screenshot" -> summary.put("capture", "screenshot")
        "ssh_exec" -> {
            summary.put("command_preview", action.optString("command").linePreview())
            summary.put("cwd", action.optString("cwd"))
            if (action.has("timeout_ms")) summary.put("timeout_ms", action.optInt("timeout_ms"))
        }
        "ssh_tty_write" -> summary.put("text_chars", action.optString("text").length)
        "ssh_tty_read" -> if (action.has("max_chars")) summary.put("max_chars", action.optInt("max_chars"))
        "web_read" -> {
            summary.put("url", action.optString("url"))
            if (action.has("max_chars")) summary.put("max_chars", action.optInt("max_chars"))
        }
        "web_action" -> {
            summary.put("action", action.optString("action"))
            summary.put("target", action.optString("target").linePreview())
            summary.put("url", action.optString("url"))
            summary.put("method", action.optString("method"))
            if (action.has("form_index")) summary.put("form_index", action.optInt("form_index"))
            if (action.has("max_chars")) summary.put("max_chars", action.optInt("max_chars"))
        }
        "web_state" -> summary.put("read", "state")
        "ftp_action" -> {
            summary.put("action", action.optString("action"))
            summary.put("path", action.optString("path"))
            summary.put("destination_path", action.optString("destination_path"))
            summary.put("local_path", action.optString("local_path"))
            if (action.has("max_entries")) summary.put("max_entries", action.optInt("max_entries"))
        }
        "artifact_read" -> summary.put("uri", action.optString("uri"))
        "artifact_write" -> {
            summary.put("path", action.optString("path"))
            summary.put("content_chars", action.optString("content").length)
            summary.put("content_base64_chars", action.optString("content_base64").length)
        }
        "artifact_export" -> summary.put("format", action.optString("format").ifBlank { "zip" })
        "artifact_list" -> summary.put("read", "list")
    }
    return summary
}

private fun runtimeAuditObservationSummary(
    session: JSONObject?,
    tty: JSONObject?,
    gui: JSONObject?,
    web: JSONObject?,
    ftp: JSONObject?,
    artifacts: JSONArray?,
): JSONObject = JSONObject().apply {
    session?.takeIf { it.length() > 0 }?.let { raw ->
        put(
            "session",
            JSONObject()
                .put("session_id", raw.optString("session_id"))
                .put("status", raw.optString("status"))
                .put("artifact_count", raw.optInt("artifact_count", 0))
                .put("audit_count", raw.optInt("audit_count", 0)),
        )
    }
    tty?.takeIf { it.length() > 0 }?.let { raw ->
        put(
            "tty",
            JSONObject()
                .put("tty_id", raw.optString("tty_id"))
                .put("running", raw.optBoolean("running", false))
                .put("exit_code", raw.opt("exit_code") ?: JSONObject.NULL)
                .put("cwd", raw.optString("cwd"))
                .put("stdout_preview", raw.optString("stdout").linePreview())
                .put("stderr_preview", raw.optString("stderr").linePreview()),
        )
    }
    gui?.takeIf { it.length() > 0 }?.let { raw ->
        put(
            "gui",
            JSONObject()
                .put("screenshot", raw.optString("screenshot").ifBlank { raw.optString("screenshot_uri") })
                .put("active_window", raw.optString("active_window"))
                .put("screen_size", raw.optJSONArray("screen_size") ?: JSONArray())
                .put("live", raw.optBoolean("live", false)),
        )
    }
    web?.takeIf { it.length() > 0 }?.let { raw ->
        put(
            "web",
            JSONObject()
                .put("url", raw.optString("url"))
                .put("title", raw.optString("title"))
                .put("status_code", raw.opt("status_code") ?: JSONObject.NULL)
                .put("snapshot", raw.optString("snapshot").ifBlank { raw.optString("snapshot_uri") })
                .put("screenshot", raw.optString("screenshot").ifBlank { raw.optString("screenshot_uri") })
                .put("engine", raw.optString("engine"))
                .put("text_preview", raw.optString("text").linePreview()),
        )
    }
    ftp?.takeIf { it.length() > 0 }?.let { raw ->
        put(
            "ftp",
            JSONObject()
                .put("action", raw.optString("action"))
                .put("status", raw.optString("status"))
                .put("path", raw.optString("path"))
                .put("entry_count", raw.optJSONArray("entries")?.length() ?: 0),
        )
    }
    artifacts?.takeIf { it.length() > 0 }?.let { raw ->
        put(
            "artifacts",
            JSONObject()
                .put("count", raw.length())
                .put("uris", JSONArray().apply {
                    for (index in 0 until minOf(raw.length(), 5)) {
                        val artifact = raw.optJSONObject(index) ?: continue
                        val uri = artifact.optString("uri")
                        if (uri.isNotBlank()) put(uri)
                    }
                }),
        )
    }
}

private fun JSONObject?.argumentKeyList(): JSONArray {
    if (this == null) return JSONArray()
    return JSONArray().apply {
        val keys = buildList {
            this@argumentKeyList.keys().forEach { key -> add(key) }
        }.sorted()
        keys.forEach(::put)
    }
}

private fun String.linePreview(maxChars: Int = 180): String =
    lineSequence()
        .map(String::trim)
        .firstOrNull(String::isNotBlank)
        .orEmpty()
        .take(maxChars)

private fun JSONArray?.toStringList(): List<String> {
    if (this == null) return emptyList()
    return buildList {
        for (index in 0 until length()) {
            optString(index).trim().takeIf(String::isNotEmpty)?.let(::add)
        }
    }.distinct()
}

private fun JSONArray.appendAll(items: JSONArray): JSONArray = apply {
    for (index in 0 until items.length()) {
        put(items.get(index))
    }
}

private fun normalizeArtifactPath(path: String): String? {
    val normalized = path.trim()
        .replace('\\', '/')
        .trim('/')
    if (normalized.isBlank() || normalized.length > 240) return null
    val parts = normalized.split('/')
    if (parts.any { it.isBlank() || it == "." || it == ".." }) return null
    return parts.joinToString("/")
}

private fun isValidBase64(value: String): Boolean =
    runCatching {
        Base64.getDecoder().decode(value.trim())
        true
    }.getOrDefault(false)
