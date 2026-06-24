package lab.app.ui

import lab.app.data.AppLanguage
import lab.app.data.InstalledSkill
import lab.app.data.McpServerConfig
import lab.app.data.McpTransportConfig
import lab.app.data.SkillInstallKind
import org.json.JSONObject
import org.json.JSONArray
import java.net.URI
import java.util.Locale

internal fun agentModeActionSubtitle(isChinese: Boolean): String =
    if (isChinese) "本机 · 触控 · 屏幕 · 工具" else "Local · touch · screen · tools"

internal fun InstalledSkill.toolActionSubtitle(isChinese: Boolean): String {
    val parts = buildList {
        add(if (isChinese) "技能" else "Skill")
        add(sourceKindLabel(source.kind, isChinese))
        if (allowedTools.isNotEmpty()) {
            add(if (isChinese) "工具 ${allowedTools.size}" else "${allowedTools.size} tools")
        } else {
            add(if (isChinese) "工具按声明" else "declared tools")
        }
        if (diagnostics.isNotEmpty()) {
            add(if (isChinese) "诊断 ${diagnostics.size}" else "${diagnostics.size} notes")
        }
    }
    return parts.joinToString(" · ")
}

internal fun McpServerConfig.toolActionSubtitle(isChinese: Boolean): String {
    val parts = buildList {
        add("MCP")
        when (val currentTransport = transport) {
            is McpTransportConfig.StdIo -> {
                add(if (isChinese) "本机进程" else "local process")
                commandLabel(currentTransport.command).takeIf(String::isNotBlank)?.let(::add)
            }
            is McpTransportConfig.StreamableHttp -> {
                add("HTTP")
                endpointLabel(currentTransport.url).takeIf(String::isNotBlank)?.let(::add)
            }
        }
    }
    return parts.joinToString(" · ")
}

internal fun LabStrings.runToolBatchTitle(
    isRunning: Boolean,
    arguments: JSONObject?,
): String {
    val chinese = appLanguage == AppLanguage.SimplifiedChinese
    val count = arguments?.optJSONArray("calls")?.length()?.takeIf { it > 0 }
    val subject = count?.let { count ->
        if (chinese) "$count 个工具" else "$count tools"
    }.orEmpty()
    return formatArgumentDrivenTitle(
        isRunning = isRunning,
        progressiveVerb = if (chinese) "正在批量执行" else "Running batch",
        completedVerb = if (chinese) "已批量执行" else "Ran batch",
        subject = subject,
        fallback = if (chinese) "工具批处理" else "tool batch",
    )
}

internal fun LabStrings.runToolBatchCommandLabel(arguments: JSONObject?): String {
    val chinese = appLanguage == AppLanguage.SimplifiedChinese
    val mode = arguments?.optString("mode").orEmpty().trim()
        .ifBlank { if (chinese) "批处理" else "batch" }
    val count = arguments?.optJSONArray("calls")?.length()?.takeIf { it > 0 }
    val countLabel = count?.let { count ->
        if (chinese) "$count 个工具" else "$count tools"
    }
    return listOf(mode, countLabel)
        .filterNotNull()
        .filter(String::isNotBlank)
        .joinToString(" · ")
}

internal fun LabStrings.formatRunToolBatchResult(output: JSONObject): String {
    val chinese = appLanguage == AppLanguage.SimplifiedChinese
    val results = output.optJSONArray("results")
    if (results == null) {
        return output.optString("errmsg").trim()
            .ifBlank { output.optString("error").trim() }
            .ifBlank { noOutput }
    }
    val total = results.length()
    var okCount = 0
    val lines = mutableListOf<String>()
    for (index in 0 until total) {
        val result = results.optJSONObject(index) ?: continue
        val ok = result.optBoolean("ok", true)
        if (ok) okCount += 1
        lines += runToolBatchResultLine(result, ok)
    }
    val failedCount = total - okCount
    val mode = output.optString("mode").trim().ifBlank {
        if (chinese) "批处理" else "batch"
    }
    val header = if (chinese) {
        "批处理：$mode · $total 个工具 · 成功 $okCount · 失败 $failedCount"
    } else {
        "Batch: $mode · $total tools · $okCount ok · $failedCount failed"
    }
    return buildString {
        append(header)
        if (lines.isNotEmpty()) {
            appendLine()
            lines.forEachIndexed { index, line ->
                if (index > 0) appendLine()
                append(line)
            }
        }
    }
}

internal fun LabStrings.runtimeActionTitle(
    isRunning: Boolean,
    arguments: JSONObject?,
): String {
    val chinese = appLanguage == AppLanguage.SimplifiedChinese
    val tool = runtimeActionToolName(arguments)
    val subject = listOf(tool, runtimeActionSubject(tool, arguments?.optJSONObject("arguments")))
        .filter(String::isNotBlank)
        .joinToString(" ")
    return formatArgumentDrivenTitle(
        isRunning = isRunning,
        progressiveVerb = if (chinese) "正在执行运行时" else "Running runtime",
        completedVerb = if (chinese) "已执行运行时" else "Ran runtime",
        subject = subject,
        fallback = if (chinese) "动作" else "action",
    )
}

internal fun LabStrings.runtimeActionCommandLabel(arguments: JSONObject?): String {
    val tool = runtimeActionToolName(arguments)
    val subject = runtimeActionSubject(tool, arguments?.optJSONObject("arguments"))
    return listOf("runtime", tool, subject)
        .filter(String::isNotBlank)
        .joinToString(" ")
}

internal fun LabStrings.formatRuntimeActionResult(output: JSONObject): String {
    val chinese = appLanguage == AppLanguage.SimplifiedChinese
    val ok = output.optBoolean("ok", false)
    val tool = output.optString("tool").trim().ifBlank { "runtime_action" }
    val reason = output.optString("reason").trim().ifBlank { if (ok) "ok" else "failed" }
    val durationLabel = output.takeIf { it.has("duration_ms") || it.has("durationMs") }
        ?.let {
            val durationMs = if (it.has("duration_ms")) it.optLong("duration_ms") else it.optLong("durationMs")
            "${durationMs.coerceAtLeast(0L)} ms"
        }
        .orEmpty()
    val observation = output.optJSONObject("observation")
    val lines = mutableListOf<String>()
    lines += listOf(
        if (chinese) "运行时：$tool" else "Runtime: $tool",
        if (ok) "ok" else "failed",
        reason.takeUnless { it == "ok" },
        durationLabel.takeIf(String::isNotBlank),
    )
        .filterNotNull()
        .filter(String::isNotBlank)
        .joinToString(" · ")

    observation?.optJSONObject("session")
        ?.let { runtimeSessionResultLine(it, chinese) }
        ?.takeIf(String::isNotBlank)
        ?.let(lines::add)
    observation?.optJSONObject("tty")
        ?.let { runtimeTtyResultLine(it, chinese) }
        ?.takeIf(String::isNotBlank)
        ?.let(lines::add)
    observation?.optJSONObject("gui")
        ?.let { runtimeGuiResultLine(it, output, chinese) }
        ?.takeIf(String::isNotBlank)
        ?.let(lines::add)
    observation?.optJSONObject("web")
        ?.let { runtimeWebResultLine(it, chinese) }
        ?.takeIf(String::isNotBlank)
        ?.let(lines::add)
    observation?.optJSONObject("ftp")
        ?.let { runtimeFtpResultLine(it, chinese) }
        ?.takeIf(String::isNotBlank)
        ?.let(lines::add)
    observation?.optJSONArray("artifacts")
        ?.let { runtimeArtifactsResultLine(it, chinese) }
        ?.takeIf(String::isNotBlank)
        ?.let(lines::add)

    return lines.joinToString("\n").ifBlank { noOutput }
}

private fun runtimeActionToolName(arguments: JSONObject?): String =
    arguments?.optString("tool").orEmpty().trim().ifBlank { "runtime_action" }

private fun runtimeActionSubject(
    tool: String,
    arguments: JSONObject?,
): String {
    if (arguments == null) return ""
    return when (tool) {
        "session_create" -> {
            val label = arguments.optString("label").trim()
            val surfaces = jsonStringValues(arguments.optJSONArray("surfaces")).joinToString(",")
            listOf(label, surfaces.ifBlank { "session" }).filter(String::isNotBlank).joinToString(" ")
        }
        "session_observe" -> runtimeSessionSubject(arguments)
        "session_destroy" -> arguments.optString("session_id").trim()
        "session_stop", "session_reset" -> arguments.optString("reason").trim().take(72)
        "gui_click" -> "x=${arguments.optString("x").trim()} y=${arguments.optString("y").trim()}".trim()
        "gui_type" -> {
            val text = arguments.optString("text")
            if (text.isBlank()) "" else "text ${text.length} chars"
        }
        "gui_key" -> arguments.optString("key").trim()
        "gui_hotkey" -> jsonStringValues(arguments.optJSONArray("keys")).joinToString("+")
        "gui_observe", "gui_screenshot" -> "screenshot"
        "ssh_exec" -> {
            val command = arguments.optString("command").trim()
            val cwd = arguments.optString("cwd").trim()
            listOf(
                cwd.takeIf(String::isNotBlank)?.let { "cwd=$it" },
                command.takeIf(String::isNotBlank)?.let { "-- ${it.take(96)}${if (it.length > 96) "..." else ""}" },
            ).filterNotNull().joinToString(" ")
        }
        "ssh_tty_write" -> {
            val text = arguments.optString("text")
            if (text.isBlank()) "" else "write ${text.length} chars"
        }
        "ssh_tty_read" -> arguments.optString("max_chars").trim().takeIf(String::isNotBlank)?.let { "max=$it" }.orEmpty()
        "web_read" -> arguments.optString("url").trim()
        "web_action" -> runtimeWebActionSubject(arguments)
        "web_state" -> "state"
        "ftp_action" -> runtimeFtpActionSubject(arguments)
        "artifact_read" -> arguments.optString("uri").trim()
        "artifact_write" -> arguments.optString("path").trim()
        "artifact_export" -> arguments.optString("format").trim().ifBlank { "zip" }
        "artifact_list" -> "list"
        else -> ""
    }
}

private fun runtimeSessionSubject(arguments: JSONObject): String =
    listOf(
        arguments.optString("session_id").trim(),
        arguments.optString("max_audit").trim().takeIf(String::isNotBlank)?.let { "audit=$it" },
        arguments.takeIf { it.has("include_audit") }?.let { "include_audit=${it.optBoolean("include_audit")}" },
    ).filterNotNull().filter(String::isNotBlank).joinToString(" ")

private fun runtimeWebActionSubject(arguments: JSONObject): String {
    val action = arguments.optString("action").trim()
    val target = arguments.optString("target").trim()
        .ifBlank { arguments.optString("url").trim() }
        .ifBlank { arguments.optString("form").trim() }
        .ifBlank { arguments.optString("value").trim() }
    return listOf(action, target.take(96) + if (target.length > 96) "..." else "")
        .filter(String::isNotBlank)
        .joinToString(" ")
}

private fun runtimeFtpActionSubject(arguments: JSONObject): String {
    val action = arguments.optString("action").trim()
    val path = arguments.optString("path").trim()
    val destination = arguments.optString("destination_path").trim()
    return listOf(
        action,
        path,
        destination.takeIf(String::isNotBlank)?.let { "-> $it" },
    ).filterNotNull().filter(String::isNotBlank).joinToString(" ")
}

private fun runtimeSessionResultLine(
    session: JSONObject,
    chinese: Boolean,
): String {
    val status = session.optString("status").trim()
    val sessionId = session.optString("session_id").trim()
    val parts = buildList {
        add(status.ifBlank { "unknown" })
        if (sessionId.isNotBlank()) add(sessionId)
        if (session.has("artifact_count")) add(if (chinese) "产物 ${session.optInt("artifact_count")}" else "artifacts ${session.optInt("artifact_count")}")
        if (session.has("audit_count")) add(if (chinese) "审计 ${session.optInt("audit_count")}" else "audit ${session.optInt("audit_count")}")
        session.optJSONArray("audit")?.latestJsonObject()?.let { event ->
            val eventTool = event.optString("tool").trim()
            val eventReason = event.optString("reason").trim()
            if (eventTool.isNotBlank()) {
                add(
                    if (eventReason.isNotBlank() && eventReason != "ok") {
                        "$eventTool:$eventReason"
                    } else {
                        eventTool
                    },
                )
            }
        }
    }
    if (parts.isEmpty()) return ""
    return if (chinese) "session：${parts.joinToString(" · ")}" else "session: ${parts.joinToString(" · ")}"
}

private fun runtimeTtyResultLine(
    tty: JSONObject,
    chinese: Boolean,
): String {
    val active = tty.optBoolean("session_active", false)
    val hasContent = active ||
        tty.optString("stdout").isNotBlank() ||
        tty.optString("stderr").isNotBlank() ||
        tty.optString("command").isNotBlank() ||
        tty.optString("tty_id").isNotBlank() ||
        tty.has("exit_code")
    if (!hasContent) return ""
    val output = firstReadableLine(tty.optString("stdout"))
        .ifBlank { firstReadableLine(tty.optString("stderr")) }
        .ifBlank { tty.optString("command").trim().take(96) }
    val parts = buildList {
        add("running=${tty.optBoolean("running", false)}")
        if (tty.has("exit_code") && !tty.isNull("exit_code")) add("exit ${tty.opt("exit_code")}")
        if (tty.optBoolean("timed_out", false)) add(if (chinese) "超时" else "timed out")
        output.takeIf(String::isNotBlank)?.let { add(it) }
    }
    return if (chinese) "tty：${parts.joinToString(" · ")}" else "tty: ${parts.joinToString(" · ")}"
}

private fun runtimeGuiResultLine(
    gui: JSONObject,
    output: JSONObject,
    chinese: Boolean,
): String {
    val screenshot = gui.optString("screenshot").trim()
        .ifBlank { gui.optString("screenshot_uri").trim() }
    val hasScreenshotBase64 = output.optString("screenshot_base64").isNotBlank()
    val activeWindow = gui.optString("active_window").trim()
    val screenSize = jsonStringValues(gui.optJSONArray("screen_size")).joinToString("x")
    val parts = buildList {
        activeWindow.takeIf(String::isNotBlank)?.let(::add)
        if (screenshot.isNotBlank()) add(screenshot)
        if (hasScreenshotBase64) add(if (chinese) "截图已回传模型" else "screenshot returned")
        screenSize.takeIf(String::isNotBlank)?.let(::add)
    }
    if (parts.isEmpty()) return ""
    return if (chinese) "gui：${parts.joinToString(" · ")}" else "gui: ${parts.joinToString(" · ")}"
}

private fun runtimeWebResultLine(
    web: JSONObject,
    chinese: Boolean,
): String {
    val url = web.optString("url").trim()
    val title = web.optString("title").trim()
    val text = firstReadableLine(web.optString("text"))
    val status = web.takeIf { it.has("status_code") && !it.isNull("status_code") }
        ?.let { it.opt("status_code")?.toString().orEmpty() }
        .orEmpty()
    val parts = buildList {
        title.takeIf(String::isNotBlank)?.let(::add)
        url.takeIf(String::isNotBlank)?.let(::add)
        status.takeIf(String::isNotBlank)?.let(::add)
        text.takeIf { it.isNotBlank() && title.isBlank() }?.let(::add)
        if (web.optBoolean("truncated", false)) add(if (chinese) "已截断" else "truncated")
        web.optString("snapshot_uri").trim().takeIf(String::isNotBlank)?.let { add(if (chinese) "快照 $it" else "snapshot $it") }
        web.optString("screenshot_uri").trim().takeIf(String::isNotBlank)?.let { add(if (chinese) "截图 $it" else "screenshot $it") }
    }
    if (parts.isEmpty()) return ""
    return if (chinese) "web：${parts.joinToString(" · ")}" else "web: ${parts.joinToString(" · ")}"
}

private fun runtimeFtpResultLine(
    ftp: JSONObject,
    chinese: Boolean,
): String {
    val active = ftp.optBoolean("session_active", false)
    val action = ftp.optString("action").trim()
    val status = ftp.optString("status").trim()
    val path = ftp.optString("path").trim()
    val entries = ftp.optJSONArray("entries")?.length()?.takeIf { it > 0 }
    if (!active && action.isBlank() && status.isBlank() && path.isBlank() && entries == null) return ""
    val parts = buildList {
        action.takeIf(String::isNotBlank)?.let(::add)
        status.takeIf(String::isNotBlank)?.let(::add)
        path.takeIf(String::isNotBlank)?.let(::add)
        entries?.let { add(if (chinese) "$it 项" else "$it entries") }
    }
    return if (chinese) "ftp：${parts.joinToString(" · ")}" else "ftp: ${parts.joinToString(" · ")}"
}

private fun runtimeArtifactsResultLine(
    artifacts: JSONArray,
    chinese: Boolean,
): String {
    if (artifacts.length() == 0) return ""
    val preview = buildList {
        for (index in 0 until minOf(3, artifacts.length())) {
            val artifact = artifacts.optJSONObject(index)
            val value = artifact?.optString("path").orEmpty()
                .ifBlank { artifact?.optString("uri").orEmpty() }
            if (value.isNotBlank()) add(value)
        }
    }.joinToString(", ")
    return if (chinese) {
        "artifacts：${artifacts.length()}${if (preview.isBlank()) "" else " · $preview"}"
    } else {
        "artifacts: ${artifacts.length()}${if (preview.isBlank()) "" else " · $preview"}"
    }
}

private fun firstReadableLine(value: String): String =
    value
        .lineSequence()
        .map(String::trim)
        .firstOrNull(String::isNotBlank)
        .orEmpty()
        .take(160)

private fun JSONArray.latestJsonObject(): JSONObject? {
    if (length() == 0) return null
    for (index in length() - 1 downTo 0) {
        optJSONObject(index)?.let { return it }
    }
    return null
}

private fun jsonStringValues(array: JSONArray?): List<String> {
    if (array == null) return emptyList()
    return buildList {
        for (index in 0 until array.length()) {
            val value = array.opt(index)
            when (value) {
                null, JSONObject.NULL -> Unit
                is Number, is Boolean -> add(value.toString())
                else -> value.toString().trim().takeIf(String::isNotBlank)?.let(::add)
            }
        }
    }
}

internal fun LabStrings.formatSshToolResult(output: JSONObject): String {
    val chinese = appLanguage == AppLanguage.SimplifiedChinese
    val error = output.optString("errmsg").trim()
        .ifBlank { output.optString("error").trim() }
    if (error.isNotBlank()) return error

    val content = output.optString("content").trimEnd()
    val contentBase64 = output.optString("content_base64").trim()
    val body = when {
        content.isNotBlank() -> content
        contentBase64.isNotBlank() -> buildString {
            append(if (chinese) "Base64 预览" else "Base64 preview")
            appendLine()
            append(contentBase64)
        }
        else -> ""
    }
    val meta = sshResultMeta(output, chinese)
    if (body.isNotBlank()) {
        return buildString {
            append(body)
            if (meta.isNotBlank()) {
                appendLine()
                appendLine()
                append(meta)
            }
        }.trim()
    }

    output.optString("stdout").trim().takeIf(String::isNotBlank)?.let { return it }
    output.optString("stderr").trim().takeIf(String::isNotBlank)?.let { return it }
    output.optString("hint").trim().takeIf(String::isNotBlank)?.let { return it }
    output.optString("status").trim().takeIf(String::isNotBlank)?.let { return it }
    return meta.ifBlank { noOutput }
}

internal fun buildSshSubjectLabel(arguments: JSONObject?): String {
    if (arguments == null) return ""
    val action = arguments.optString("action").trim()
    val host = sshTargetLabel(arguments)
    val path = arguments.optString("path").trim()
    val command = arguments.optString("command").trim()
    val target = when {
        command.isNotBlank() -> command.take(48) + if (command.length > 48) "..." else ""
        path.isNotBlank() -> path
        else -> host
    }
    return listOf(action, host, target)
        .filter(String::isNotBlank)
        .distinct()
        .joinToString(" ")
}

internal fun buildSshCommandLabel(arguments: JSONObject): String {
    val action = arguments.optString("action").trim().ifBlank { "check" }
    val host = sshTargetLabel(arguments)
    val path = arguments.optString("path").trim()
    val command = arguments.optString("command").trim()
    return buildString {
        append("ssh ")
        append(action)
        if (host.isNotBlank()) append(' ').append(host)
        when {
            command.isNotBlank() -> {
                append(" -- ")
                append(command.take(96))
                if (command.length > 96) append("...")
            }
            path.isNotBlank() -> append(" ").append(path)
        }
    }.trim()
}

private fun LabStrings.sshResultMeta(
    output: JSONObject,
    chinese: Boolean,
): String {
    val parts = buildList {
        if (output.optBoolean("content_truncated")) {
            add(contentTruncated)
        }
        if (output.has("bytes_read") || output.has("size_bytes")) {
            val bytesRead = output.optLong("bytes_read", -1L)
            val sizeBytes = output.optLong("size_bytes", -1L)
            val label = when {
                bytesRead >= 0L && sizeBytes >= 0L -> {
                    if (chinese) {
                        "读取 ${formatCompactBytes(bytesRead)} / ${formatCompactBytes(sizeBytes)}"
                    } else {
                        "Read ${formatCompactBytes(bytesRead)} / ${formatCompactBytes(sizeBytes)}"
                    }
                }
                bytesRead >= 0L -> if (chinese) {
                    "读取 ${formatCompactBytes(bytesRead)}"
                } else {
                    "Read ${formatCompactBytes(bytesRead)}"
                }
                else -> if (chinese) {
                    "大小 ${formatCompactBytes(sizeBytes)}"
                } else {
                    "Size ${formatCompactBytes(sizeBytes)}"
                }
            }
            add(label)
        }
        if (output.optBoolean("bytes_truncated")) {
            add(if (chinese) "文件字节未读全" else "File bytes truncated")
        }
        if (output.has("sha256_complete")) {
            add(
                if (output.optBoolean("sha256_complete")) {
                    if (chinese) "SHA-256 完整" else "SHA-256 complete"
                } else {
                    output.optString("sha256_available_via").trim().takeIf(String::isNotBlank)?.let { tool ->
                        if (chinese) "完整 SHA-256 可用 $tool 获取" else "Full SHA-256 via $tool"
                    } ?: if (chinese) "SHA-256 非完整文件" else "SHA-256 not complete"
                }
            )
        }
    }
    return parts.filter(String::isNotBlank).joinToString(" · ")
}

private fun LabStrings.runToolBatchResultLine(
    result: JSONObject,
    ok: Boolean,
): String {
    val toolName = result.optString("tool_name").trim().ifBlank { "tool" }
    val arguments = result.optJSONObject("arguments")
    val command = toolInvocationCommandLabel(toolName, arguments)
        .ifBlank { toolName }
    val detail = runToolBatchResultDetail(result, ok)
    val marker = if (ok) "✓" else "✕"
    return if (detail.isBlank()) {
        "$marker $command"
    } else {
        "$marker $command — $detail"
    }
}

private fun LabStrings.runToolBatchResultDetail(
    result: JSONObject,
    ok: Boolean,
): String {
    val outputText = result.optString("output").trim()
    val output = runCatching { JSONObject(outputText) }.getOrNull()
    if (output == null) {
        return outputText.lineSequence().firstOrNull()?.trim().orEmpty().take(160)
    }
    val value = if (ok) {
        output.optString("stdout").trim()
            .ifBlank { output.optString("message").trim() }
            .ifBlank { output.optString("status").trim() }
    } else {
        output.optString("errmsg").trim()
            .ifBlank { output.optString("error").trim() }
            .ifBlank { output.optString("stderr").trim() }
            .ifBlank {
                output.takeIf { it.has("exit_code") }
                    ?.let {
                        if (appLanguage == AppLanguage.SimplifiedChinese) {
                            "退出代码 ${it.optInt("exit_code")}"
                        } else {
                            "exit ${it.optInt("exit_code")}"
                        }
                    }
                    .orEmpty()
            }
    }
    return value.lineSequence().firstOrNull()?.trim().orEmpty().take(160)
}

private fun sourceKindLabel(
    kind: SkillInstallKind,
    isChinese: Boolean,
): String = when (kind) {
    SkillInstallKind.GitHub -> "GitHub"
    SkillInstallKind.DocumentTree -> if (isChinese) "本地文件" else "local files"
    SkillInstallKind.ZipUri -> "ZIP"
    SkillInstallKind.RemoteZip -> if (isChinese) "远程 ZIP" else "remote ZIP"
    SkillInstallKind.Unknown -> if (isChinese) "来源未知" else "unknown source"
}

private fun commandLabel(command: String): String = command
    .trim()
    .substringBefore(' ')
    .substringAfterLast('/')
    .take(36)

private fun endpointLabel(url: String): String {
    val value = url.trim()
    if (value.isBlank()) return ""
    return runCatching {
        val uri = URI(value)
        val host = uri.host.orEmpty().ifBlank {
            value.removePrefix("https://")
                .removePrefix("http://")
                .substringBefore('?')
                .substringBefore('#')
                .trimEnd('/')
        }
        val path = uri.rawPath.orEmpty().trimEnd('/')
        listOf(host, path.takeIf { it.isNotBlank() && it != "/" })
            .filterNotNull()
            .joinToString("")
            .ifBlank { value.substringBefore('?').substringBefore('#').trimEnd('/') }
    }.getOrElse {
        value.substringBefore('?').substringBefore('#').trimEnd('/')
    }
        .lowercase(Locale.US)
        .take(48)
}

private fun formatCompactBytes(bytes: Long): String {
    if (bytes < 0L) return ""
    val units = listOf("B", "KB", "MB", "GB")
    var value = bytes.toDouble()
    var unitIndex = 0
    while (value >= 1024.0 && unitIndex < units.lastIndex) {
        value /= 1024.0
        unitIndex += 1
    }
    return if (unitIndex == 0) {
        "$bytes ${units[unitIndex]}"
    } else {
        val rounded = String.format(Locale.US, "%.1f", value).removeSuffix(".0")
        "$rounded ${units[unitIndex]}"
    }
}

private fun sshTargetLabel(arguments: JSONObject): String {
    val explicitHost = arguments.optString("host").trim()
        .ifBlank { arguments.optString("hostname").trim() }
    if (explicitHost.isNotBlank()) {
        val port = arguments.takeIf { it.has("port") }
            ?.optInt("port", -1)
            ?.takeIf { it in 1..65_535 }
        return explicitHost.withPortLabel(port)
    }
    val target = arguments.optString("target").trim()
        .ifBlank { arguments.optString("uri").trim() }
        .ifBlank { arguments.optString("connection").trim() }
    return sshTargetTextLabel(target)
}

private fun sshTargetTextLabel(target: String): String {
    val value = target.trim()
    if (value.isBlank()) return ""
    parseSshUriTargetLabel(value)?.let { return it }
    val tokens = splitSshCommandTokens(value)
    val port = sshCommandPort(tokens)
    val destinationToken = sshCommandDestinationToken(tokens)
        ?: tokens
            .asReversed()
            .firstOrNull { token ->
                val cleaned = token.trim()
                cleaned.isNotBlank() &&
                    !cleaned.startsWith("-") &&
                    ("@" in cleaned || "." in cleaned || ":" in cleaned)
            }
        ?: tokens.firstOrNull { token -> token.isNotBlank() && token != "ssh" && !token.startsWith("-") }
        ?: value
    return sanitizeSshDestinationToken(destinationToken).withPortLabel(port)
}

private fun sshCommandDestinationToken(tokens: List<String>): String? {
    val commandTokens = if (tokens.firstOrNull() == "ssh") tokens.drop(1) else tokens
    var skipNext = false
    commandTokens.forEach { token ->
        if (skipNext) {
            skipNext = false
            return@forEach
        }
        val trimmed = token.trim()
        if (trimmed.isBlank()) return@forEach
        if (trimmed.startsWith("-")) {
            skipNext = sshOptionTakesSeparateValue(trimmed)
            return@forEach
        }
        return trimmed
    }
    return null
}

private fun sshOptionTakesSeparateValue(option: String): Boolean =
    option in setOf(
        "-B", "-b", "-c", "-D", "-E", "-e", "-F", "-I", "-i",
        "-J", "-L", "-l", "-m", "-O", "-o", "-p", "-Q", "-R",
        "-S", "-W", "-w",
    )

private fun sshCommandPort(tokens: List<String>): Int? {
    val commandTokens = if (tokens.firstOrNull() == "ssh") tokens.drop(1) else tokens
    commandTokens.forEachIndexed { index, token ->
        when {
            token == "-p" -> return commandTokens.getOrNull(index + 1)?.toIntOrNull()?.takeIf { it in 1..65_535 }
            token.startsWith("-p") && token.length > 2 -> return token.drop(2).toIntOrNull()?.takeIf { it in 1..65_535 }
            token == "-o" -> parseOpenSshPortOption(commandTokens.getOrNull(index + 1))?.let { return it }
            token.startsWith("-o") -> parseOpenSshPortOption(token.drop(2))?.let { return it }
        }
    }
    return null
}

private fun parseOpenSshPortOption(option: String?): Int? {
    val value = option?.trim().orEmpty()
    if (!value.startsWith("Port", ignoreCase = true)) return null
    return value
        .substringAfter('=', "")
        .ifBlank { value.substringAfter(' ', "") }
        .trim()
        .toIntOrNull()
        ?.takeIf { it in 1..65_535 }
}

private fun parseSshUriTargetLabel(value: String): String? {
    val uriText = value.takeIf { it.startsWith("ssh://", ignoreCase = true) } ?: return null
    val uri = runCatching { URI(uriText) }.getOrNull() ?: return null
    val host = uri.host?.takeIf(String::isNotBlank) ?: return null
    return host.withPortLabel(uri.port.takeIf { it in 1..65_535 })
}

private fun sanitizeSshDestinationToken(token: String): String {
    val cleaned = token
        .trim()
        .trim('\'', '"')
        .substringAfterLast('@')
        .substringBefore('/')
        .substringBefore(',')
        .trim()
    if (cleaned.isBlank()) return ""
    parseSshUriTargetLabel(cleaned)?.let { return it }
    return cleaned
}

private fun String.withPortLabel(port: Int?): String =
    if (port != null && port != 22 && !contains(":$port")) {
        "$this:$port"
    } else {
        this
    }

private fun splitSshCommandTokens(value: String): List<String> {
    val tokens = mutableListOf<String>()
    val current = StringBuilder()
    var quote: Char? = null
    var escaped = false
    value.forEach { char ->
        when {
            escaped -> {
                current.append(char)
                escaped = false
            }
            char == '\\' && quote != '\'' -> {
                escaped = true
            }
            quote != null -> {
                if (char == quote) {
                    quote = null
                } else {
                    current.append(char)
                }
            }
            char == '\'' || char == '"' -> {
                quote = char
            }
            char.isWhitespace() -> {
                if (current.isNotEmpty()) {
                    tokens += current.toString()
                    current.clear()
                }
            }
            else -> current.append(char)
        }
    }
    if (current.isNotEmpty()) {
        tokens += current.toString()
    }
    return tokens
}
