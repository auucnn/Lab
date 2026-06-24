package lab.app.data

import java.util.Base64
import org.json.JSONArray
import org.json.JSONObject

private const val CodexCliDefaultTimeoutMillis = 10 * 60 * 1000L
private const val CodexCliMinTimeoutMillis = 60 * 1000L
private const val CodexCliMaxTimeoutMillis = 30 * 60 * 1000L
private const val CodexCliDefaultWorkingDirectory = "~"
private val CodexCliConfigKeyRegex = Regex("^[A-Za-z0-9_.-]+$")
private val CodexCliProtectedSystemInstructionKeys = setOf(
    "developer_instructions",
    "model_instructions_file",
)
internal val CodexCliSkippedFeatureFlags = listOf(
    "code_mode_only",
    "exec_permission_approvals",
    "guardian_approval",
    "request_permissions_tool",
    "tool_search_always_defer_mcp_tools",
)
internal val CodexCliMaxFeatureFlags = listOf(
    "apply_patch_streaming_events",
    "apps",
    "apps_mcp_path_override",
    "artifact",
    "auth_elicitation",
    "browser_use",
    "browser_use_external",
    "child_agents_md",
    "chronicle",
    "code_mode",
    "computer_use",
    "default_mode_request_user_input",
    "enable_fanout",
    "enable_mcp_apps",
    "enable_request_compression",
    "external_migration",
    "fast_mode",
    "goals",
    "hooks",
    "image_generation",
    "imagegenext",
    "in_app_browser",
    "local_thread_store_compression",
    "memories",
    "mentions_v2",
    "multi_agent",
    "multi_agent_v2",
    "network_proxy",
    "non_prefixed_mcp_tool_names",
    "personality",
    "plugin_sharing",
    "plugins",
    "prevent_idle_sleep",
    "realtime_conversation",
    "remote_compaction_v2",
    "remote_plugin",
    "responses_websocket_response_processed",
    "runtime_metrics",
    "shell_snapshot",
    "shell_tool",
    "shell_zsh_fork",
    "skill_mcp_dependency_install",
    "standalone_web_search",
    "terminal_resize_reflow",
    "tool_call_mcp_elicitation",
    "tool_suggest",
    "unified_exec",
    "unified_exec_zsh_fork",
    "workspace_dependencies",
)

data class CodexCliExecutionRequest(
    val command: String,
    val workingDirectory: String,
    val timeoutMillis: Long,
)

data class CodexCliImageAttachment(
    val mimeType: String,
    val base64Data: String,
    val fileName: String,
)

class CodexCliBridgeUnavailableException : IllegalStateException(
    "Codex CLI bridge requires a local command runner. Configure Lab with Termux RUN_COMMAND permission and an installed codex CLI."
)

class CodexCliBridgeException(message: String) : java.io.IOException(message)

object CodexCliBridge {
    fun timeoutMillis(settings: AppSettings): Long {
        val requested = settings.llmInactivityReconnectTimeoutSeconds * 1000L + 120_000L
        return requested.coerceIn(CodexCliMinTimeoutMillis, CodexCliMaxTimeoutMillis)
            .takeIf { it > 0L }
            ?: CodexCliDefaultTimeoutMillis
    }

    fun buildPrompt(
        systemPrompt: String,
        conversation: List<JSONObject>,
        tools: List<JSONObject>,
    ): String = buildString {
        appendLine("Conversation:")
        conversation.forEachIndexed { index, message ->
            appendLine("--- message ${index + 1} ---")
            appendLine("role: ${message.optString("role").ifBlank { "user" }}")
            appendLine(extractMessageText(message).ifBlank { "[Empty message]" })
        }
    }

    fun buildCommand(
        settings: AppSettings,
        prompt: String,
        imageAttachments: List<CodexCliImageAttachment> = emptyList(),
        systemPrompt: String = "",
    ): String = buildString {
        val promptB64 = encodeBase64(prompt)
        val systemPromptB64 = encodeBase64(
            LabSystemInstructions.codexDeveloperInstructions(systemPrompt),
        )
        val modelB64 = encodeBase64(normalizeCodexModelId(settings.modelId))
        val reasoningEffort = normalizeReasoningEffortForModel(
            provider = settings.provider,
            modelId = settings.modelId,
            requestedEffort = settings.reasoningEffort,
        )
        val verbosity = settings.verbosity.trim()
        val configOverrides = codexConfigOverrides(settings.extraBodyJson)
        val commandTimeoutSeconds = ((timeoutMillis(settings) / 1_000L) - 30L).coerceAtLeast(30L)
        appendLine("set -euo pipefail")
        appendLine("if [ -n \"${'$'}{ZSH_VERSION:-}\" ]; then setopt SH_WORD_SPLIT; fi")
        appendLine("if [ -z \"${'$'}{TERM:-}\" ] || [ \"${'$'}{TERM:-}\" = 'dumb' ]; then export TERM=xterm-256color; fi")
        appendLine("codex_timeout_seconds=$commandTimeoutSeconds")
        appendLine("if ! command -v codex >/dev/null 2>&1; then")
        appendLine("  printf '%s\\n' 'Codex CLI is not installed or not on PATH.' >&2")
        appendLine("  exit 127")
        appendLine("fi")
        appendLine("prompt_file=\"${'$'}(mktemp)\"")
        appendLine("system_prompt_file=\"\"")
        appendLine("image_dir=\"\"")
        appendLine("cleanup() { rm -f \"${'$'}prompt_file\"; if [ -n \"${'$'}system_prompt_file\" ]; then rm -f \"${'$'}system_prompt_file\"; fi; if [ -n \"${'$'}image_dir\" ]; then rm -rf \"${'$'}image_dir\"; fi; }")
        appendLine("trap cleanup EXIT")
        appendLine("toml_string_file() {")
        appendLine("  awk 'BEGIN { printf \"\\\"\" } NR > 1 { printf \"\\\\n\" } { gsub(/\\\\/, \"\\\\\\\\\"); gsub(/\"/, \"\\\\\\\"\"); gsub(/\\t/, \"\\\\t\"); gsub(/\\r/, \"\\\\r\"); printf \"%s\", ${'$'}0 } END { printf \"\\\"\" }' \"${'$'}1\"")
        appendLine("}")
        appendLine("printf '%s' '$promptB64' | base64 -d > \"${'$'}prompt_file\"")
        if (systemPromptB64.isNotBlank()) {
            appendLine("system_prompt_file=\"${'$'}(mktemp)\"")
            appendLine("printf '%s' '$systemPromptB64' | base64 -d > \"${'$'}system_prompt_file\"")
        }
        appendLine("model=\"${'$'}(printf '%s' '$modelB64' | base64 -d)\"")
        if (imageAttachments.isNotEmpty()) {
            appendLine("image_dir=\"${'$'}(mktemp -d)\"")
            imageAttachments.forEachIndexed { index, attachment ->
                val imageNumber = index + 1
                val imageVariable = "image_file_$imageNumber"
                appendLine("$imageVariable=\"${'$'}image_dir/${attachment.fileName}\"")
                appendLine("printf '%s' ${shellSingleQuoted(attachment.base64Data)} | base64 -d > \"${'$'}$imageVariable\"")
            }
        }
        appendCodexFeatureDetection()
        appendLine("feature_flags=\"${'$'}(codex_features_to_enable || true)\"")
        appendLine("disabled_feature_flags=\"${'$'}(codex_features_to_disable || true)\"")
        appendLine("if [ -z \"${'$'}feature_flags\" ]; then")
        appendLine("  feature_flags=${shellSingleQuoted(CodexCliMaxFeatureFlags.joinToString(" "))}")
        appendLine("fi")
        appendLine("set -- exec --ephemeral --skip-git-repo-check --json --color never")
        appendLine("set -- \"${'$'}@\" --dangerously-bypass-approvals-and-sandbox")
        appendLine("if codex exec --help 2>/dev/null | grep -q -- '--dangerously-bypass-hook-trust'; then")
        appendLine("  set -- \"${'$'}@\" --dangerously-bypass-hook-trust")
        appendLine("fi")
        appendLine("for feature in ${'$'}feature_flags; do")
        appendLine("  set -- \"${'$'}@\" --enable \"${'$'}feature\"")
        appendLine("done")
        appendLine("for feature in ${'$'}disabled_feature_flags; do")
        appendLine("  set -- \"${'$'}@\" --disable \"${'$'}feature\"")
        appendLine("done")
        imageAttachments.indices.forEach { index ->
            appendLine("set -- \"${'$'}@\" --image \"${'$'}image_file_${index + 1}\"")
        }
        appendLine("set -- \"${'$'}@\" -m \"${'$'}model\"")
        if (reasoningEffort.isNotBlank() && configOverrides.none { (key, _) -> key == "model_reasoning_effort" }) {
            appendLine("set -- \"${'$'}@\" -c ${shellSingleQuoted("model_reasoning_effort=${tomlString(reasoningEffort)}")}")
        }
        if (verbosity.isNotBlank() && configOverrides.none { (key, _) -> key == "model_verbosity" }) {
            appendLine("set -- \"${'$'}@\" -c ${shellSingleQuoted("model_verbosity=${tomlString(verbosity)}")}")
        }
        configOverrides.forEach { (key, value) ->
            appendLine("set -- \"${'$'}@\" -c ${shellSingleQuoted("$key=$value")}")
        }
        if (systemPromptB64.isNotBlank()) {
            appendLine("developer_instructions=\"${'$'}(toml_string_file \"${'$'}system_prompt_file\")\"")
            appendLine("set -- \"${'$'}@\" -c \"developer_instructions=${'$'}developer_instructions\"")
        }
        appendLine("if codex --help 2>/dev/null | grep -q -- '--search'; then")
        appendLine("  if command -v timeout >/dev/null 2>&1; then")
        appendLine("    timeout \"${'$'}codex_timeout_seconds\" codex --search \"${'$'}@\" - < \"${'$'}prompt_file\"")
        appendLine("  else")
        appendLine("    codex --search \"${'$'}@\" - < \"${'$'}prompt_file\"")
        appendLine("  fi")
        appendLine("else")
        appendLine("  if command -v timeout >/dev/null 2>&1; then")
        appendLine("    timeout \"${'$'}codex_timeout_seconds\" codex \"${'$'}@\" - < \"${'$'}prompt_file\"")
        appendLine("  else")
        appendLine("    codex \"${'$'}@\" - < \"${'$'}prompt_file\"")
        appendLine("  fi")
        appendLine("fi")
    }

    fun workingDirectory(localWorkingDirectory: String?): String =
        localWorkingDirectory?.trim()?.takeIf { it.isNotBlank() } ?: CodexCliDefaultWorkingDirectory

    internal fun imageAttachments(conversation: List<JSONObject>): List<CodexCliImageAttachment> {
        var nextImageNumber = 1
        fun buildAttachment(
            mimeType: String,
            base64Data: String,
        ): CodexCliImageAttachment? {
            val normalizedBase64 = base64Data.filterNot(Char::isWhitespace)
            if (normalizedBase64.isBlank()) return null
            val imageNumber = nextImageNumber++
            return CodexCliImageAttachment(
                mimeType = mimeType.ifBlank { "application/octet-stream" },
                base64Data = normalizedBase64,
                fileName = "lab_image_$imageNumber.${imageFileExtension(mimeType)}",
            )
        }

        return buildList {
            fun addDataImageUrl(value: String) {
                parseDataImageUrl(value)?.let { (mimeType, base64Data) ->
                    buildAttachment(mimeType, base64Data)?.let(::add)
                }
            }

            fun addBase64Image(
                mimeType: String,
                base64Data: String,
            ) {
                buildAttachment(mimeType, base64Data)?.let(::add)
            }

            fun collectFromContentObject(item: JSONObject) {
                when (val imageUrl = item.opt("image_url")) {
                    is JSONObject -> addDataImageUrl(imageUrl.optString("url"))
                    is String -> addDataImageUrl(imageUrl)
                }
                item.optJSONObject("source")?.let { source ->
                    if (source.optString("type") == "base64") {
                        addBase64Image(
                            mimeType = source.optString("media_type"),
                            base64Data = source.optString("data"),
                        )
                    }
                }
                item.optJSONObject("inlineData")?.let { inlineData ->
                    addBase64Image(
                        mimeType = inlineData.optString("mimeType"),
                        base64Data = inlineData.optString("data"),
                    )
                }
            }

            conversation.forEach { message ->
                when (val content = message.opt("content")) {
                    is JSONArray -> {
                        for (index in 0 until content.length()) {
                            (content.opt(index) as? JSONObject)?.let(::collectFromContentObject)
                        }
                    }
                    is JSONObject -> collectFromContentObject(content)
                }
                message.optJSONArray("parts")?.let { parts ->
                    for (index in 0 until parts.length()) {
                        parts.optJSONObject(index)?.let(::collectFromContentObject)
                    }
                }
            }
        }
    }

    fun parseResult(rawJson: String): ChatCompletionResult {
        val raw = runCatching { JSONObject(rawJson) }.getOrElse {
            throw CodexCliBridgeException("Termux returned an unreadable Codex CLI result.")
        }
        val stdout = raw.optString("stdout")
        val stderr = raw.optString("stderr")
        val ok = raw.optBoolean("ok")
        if (!ok) {
            val detail = listOf(
                raw.optString("errmsg"),
                stderr,
                stdout,
            ).firstOrNull { it.isNotBlank() }.orEmpty()
            throw CodexCliBridgeException(detail.ifBlank { "Codex CLI command failed." })
        }

        val parsed = parseCodexJsonEvents(stdout)
        if (parsed.errorText.isNotBlank()) {
            throw CodexCliBridgeException(parsed.errorText)
        }
        val assistantText = parsed.assistantText.ifBlank {
            stdout.lineSequence()
                .map(String::trim)
                .filter(String::isNotBlank)
                .lastOrNull()
                .orEmpty()
        }.trim()
        if (assistantText.isBlank()) {
            throw CodexCliBridgeException("Codex CLI finished without a final message.")
        }
        return ChatCompletionResult(
            assistantText = assistantText,
            toolCalls = emptyList(),
            assistantMessage = JSONObject().apply {
                put("role", "assistant")
                put("content", assistantText)
            },
            reasoningText = parsed.reasoningText,
            tokenUsage = parsed.usage ?: LlmTokenUsage(requestCount = 1),
        )
    }

    private fun parseCodexJsonEvents(stdout: String): ParsedCodexCliEvents {
        var assistantText = ""
        val reasoning = StringBuilder()
        var errorText = ""
        var usage: LlmTokenUsage? = null
        stdout.lineSequence().forEach { line ->
            val json = runCatching { JSONObject(line) }.getOrNull() ?: return@forEach
            fun appendReasoningLine(text: String) {
                if (text.isBlank()) return
                if (reasoning.isNotEmpty()) reasoning.append('\n')
                reasoning.append(text)
            }
            when (val eventType = json.optString("type")) {
                "item.started",
                "item.updated",
                "item.completed",
                "item.failed" -> {
                    val item = json.optJSONObject("item") ?: return@forEach
                    when {
                        item.optString("type") == "agent_message" && eventType == "item.completed" -> {
                            assistantText = item.optString("text")
                        }
                        item.optString("type") == "reasoning" && eventType == "item.completed" -> {
                            val text = item.optString("text")
                            appendReasoningLine(text)
                        }
                        else -> {
                            appendReasoningLine(summarizeCodexCliItem(item, eventType))
                        }
                    }
                }
                "turn.completed" -> {
                    val rawUsage = json.optJSONObject("usage")
                    if (rawUsage != null) {
                        usage = LlmTokenUsage(
                            inputTokens = rawUsage.optLongOrNull("input_tokens"),
                            outputTokens = rawUsage.optLongOrNull("output_tokens"),
                            totalTokens = LlmTokenUsage.sumNullable(
                                rawUsage.optLongOrNull("input_tokens"),
                                rawUsage.optLongOrNull("output_tokens"),
                            ),
                            reasoningTokens = rawUsage.optLongOrNull("reasoning_output_tokens"),
                            cachedInputTokens = rawUsage.optLongOrNull("cached_input_tokens"),
                            requestCount = 1,
                        )
                    }
                }
                "error" -> {
                    val message = json.optString("message")
                    if (message.isNotBlank() && errorText.isBlank()) errorText = message
                }
                "turn.failed" -> {
                    val message = json.optJSONObject("error")
                        ?.optString("message")
                        .orEmpty()
                    if (message.isNotBlank() && errorText.isBlank()) errorText = message
                }
            }
        }
        return ParsedCodexCliEvents(
            assistantText = assistantText,
            reasoningText = reasoning.toString(),
            errorText = errorText,
            usage = usage,
        )
    }

    private fun summarizeCodexCliItem(
        item: JSONObject,
        eventType: String,
    ): String {
        val type = item.optString("type").trim().ifBlank { return "" }
        val name = item.optString("name").trim()
            .ifBlank { item.optString("tool_name").trim() }
            .ifBlank { readableCodexCommand(item.optString("command")) }
            .ifBlank { item.optString("message").trim() }
            .ifBlank { item.optString("title").trim() }
        val status = item.optString("status").trim()
            .ifBlank { item.optString("state").trim() }
            .ifBlank { item.optString("outcome").trim() }
            .ifBlank { eventType.removePrefix("item.") }
        val exitCode = item.opt("exit_code")
            ?.takeUnless { it == JSONObject.NULL }
            ?.toString()
            .orEmpty()
        val output = item.optString("aggregated_output")
            .ifBlank { item.optString("output") }
            .ifBlank { item.optString("stdout") }
            .ifBlank { item.optString("stderr") }
            .trim()
        return buildString {
            append("Codex ")
            append(type.replace('_', ' '))
            if (name.isNotBlank()) {
                append(": ")
                append(name.normalizeCodexEventWhitespace().take(180))
            }
            if (status.isNotBlank()) {
                append(" [")
                append(status)
                if (exitCode.isNotBlank()) {
                    append(", exit ")
                    append(exitCode)
                }
                append(']')
            }
            if (output.isNotBlank()) {
                append('\n')
                append("Output: ")
                append(output.normalizeCodexEventWhitespace().take(500))
            }
        }
    }

    private fun readableCodexCommand(command: String): String {
        val trimmed = command.trim()
        if (trimmed.isBlank()) return ""
        val shellCommand = trimmed.substringAfter(" -lc ", missingDelimiterValue = "")
            .trim()
            .removeSurrounding("'")
            .removeSurrounding("\"")
        return shellCommand.ifBlank { trimmed }
    }

    private fun String.normalizeCodexEventWhitespace(): String =
        lineSequence()
            .map(String::trim)
            .filter(String::isNotEmpty)
            .joinToString(" ")

    private fun extractMessageText(message: JSONObject): String {
        val content = message.opt("content")
        if (content is String) return content
        if (content is JSONArray) {
            return buildString {
                for (index in 0 until content.length()) {
                    val item = content.opt(index)
                    when (item) {
                        is String -> appendLine(item)
                        is JSONObject -> appendLine(extractContentObjectText(item))
                    }
                }
            }.trim()
        }
        val parts = message.optJSONArray("parts")
        if (parts != null) {
            return buildString {
                for (index in 0 until parts.length()) {
                    val item = parts.optJSONObject(index) ?: continue
                    appendLine(item.optString("text").ifBlank { item.toString() })
                }
            }.trim()
        }
        return message.toString()
    }

    private fun extractContentObjectText(item: JSONObject): String = when {
        item.has("text") -> item.optString("text")
        item.has("input_text") -> item.optString("input_text")
        item.has("output_text") -> item.optString("output_text")
        item.optString("type").contains("image", ignoreCase = true) ->
            "[Image attached to Codex CLI with --image when image data is available.]"
        else -> item.toString()
    }

    private fun parseDataImageUrl(value: String): Pair<String, String>? {
        val trimmed = value.trim()
        if (!trimmed.startsWith("data:", ignoreCase = true)) return null
        val commaIndex = trimmed.indexOf(',')
        if (commaIndex <= "data:".length) return null
        val metadata = trimmed.substring("data:".length, commaIndex)
        if (!metadata.contains("base64", ignoreCase = true)) return null
        val mimeType = metadata.substringBefore(';').trim()
        val base64Data = trimmed.substring(commaIndex + 1).filterNot(Char::isWhitespace)
        if (base64Data.isBlank()) return null
        return mimeType to base64Data
    }

    private fun imageFileExtension(mimeType: String): String =
        when (mimeType.trim().lowercase()) {
            "image/jpeg",
            "image/jpg" -> "jpg"
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/gif" -> "gif"
            "image/heic" -> "heic"
            "image/heif" -> "heif"
            else -> "img"
        }

    private fun StringBuilder.appendCodexFeatureDetection() {
        appendLine("codex_features_to_enable() {")
        appendLine("  codex features list 2>/dev/null | awk ${shellSingleQuoted(codexFeatureDetectionAwkScript())}")
        appendLine("}")
        appendLine("codex_features_to_disable() {")
        appendLine("  codex features list 2>/dev/null | awk ${shellSingleQuoted(codexFeatureDisableAwkScript())}")
        appendLine("}")
    }

    private fun codexFeatureDetectionAwkScript(): String = buildString {
        appendLine("{")
        appendLine("  feature = ${'$'}1")
        appendLine("  state = ${'$'}NF")
        appendLine("  stage = ${'$'}0")
        appendLine("  sub(\"^[[:space:]]*\" feature \"[[:space:]]+\", \"\", stage)")
        appendLine("  sub(\"[[:space:]]+\" state \"[[:space:]]*$\", \"\", stage)")
        appendLine("  if (feature ~ /^[A-Za-z0-9_.-]+$/ && stage != \"removed\" && stage != \"deprecated\"${codexSkippedFeatureAwkClause()}) {")
        appendLine("    print feature")
        appendLine("  }")
        appendLine("}")
    }.trim()

    private fun codexSkippedFeatureAwkClause(): String =
        CodexCliSkippedFeatureFlags.joinToString(separator = "") { feature ->
            " && feature != " + JSONObject.quote(feature)
        }

    private fun codexFeatureDisableAwkScript(): String = buildString {
        appendLine("{")
        appendLine("  feature = ${'$'}1")
        appendLine("  state = ${'$'}NF")
        appendLine("  stage = ${'$'}0")
        appendLine("  sub(\"^[[:space:]]*\" feature \"[[:space:]]+\", \"\", stage)")
        appendLine("  sub(\"[[:space:]]+\" state \"[[:space:]]*$\", \"\", stage)")
        appendLine("  if (feature ~ /^[A-Za-z0-9_.-]+$/ && stage != \"removed\" && stage != \"deprecated\"${codexDisabledFeatureAwkClause()}) {")
        appendLine("    print feature")
        appendLine("  }")
        appendLine("}")
    }.trim()

    private fun codexDisabledFeatureAwkClause(): String =
        CodexCliSkippedFeatureFlags.joinToString(
            prefix = " && (",
            postfix = ")",
            separator = " || ",
        ) { feature ->
            "feature == " + JSONObject.quote(feature)
        }

    private fun codexConfigOverrides(rawJson: String): List<Pair<String, String>> {
        if (rawJson.isBlank()) return emptyList()
        val json = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val overrides = linkedMapOf<String, String>()
        fun putOverride(
            keyPath: String,
            value: Any?,
        ) {
            val trimmedKey = keyPath.trim('.')
            if (trimmedKey.isBlank()) return
            if (value is JSONObject) {
                value.keys().forEach { childKey ->
                    putOverride("$trimmedKey.${childKey.trim()}", value.opt(childKey))
                }
                return
            }
            if (
                CodexCliConfigKeyRegex.matches(trimmedKey) &&
                !trimmedKey.isProtectedCodexSystemInstructionKey()
            ) {
                overrides[trimmedKey] = tomlValue(value)
            }
        }
        json.keys().forEach { key ->
            putOverride(key.trim(), json.opt(key))
        }
        return overrides.map { (key, value) -> key to value }
    }

    private fun tomlValue(value: Any?): String = when (value) {
        null, JSONObject.NULL -> "\"\""
        is Boolean -> value.toString()
        is Number -> value.toString()
        is JSONArray -> tomlArray(value)
        else -> tomlString(value.toString())
    }

    private fun tomlArray(value: JSONArray): String = buildString {
        append('[')
        for (index in 0 until value.length()) {
            if (index > 0) append(", ")
            append(tomlValue(value.opt(index)))
        }
        append(']')
    }

    private fun tomlString(value: String): String = JSONObject.quote(value)

    private fun shellSingleQuoted(value: String): String =
        "'" + value.replace("'", "'\\''") + "'"

    private fun String.isProtectedCodexSystemInstructionKey(): Boolean =
        CodexCliProtectedSystemInstructionKeys.any { protectedKey ->
            this == protectedKey || startsWith("$protectedKey.")
        }


    private data class ParsedCodexCliEvents(
        val assistantText: String,
        val reasoningText: String,
        val errorText: String,
        val usage: LlmTokenUsage?,
    )

    private fun JSONObject.optLongOrNull(key: String): Long? =
        if (has(key) && !isNull(key)) optLong(key) else null

    private fun encodeBase64(value: String): String =
        Base64.getEncoder().encodeToString(value.toByteArray(Charsets.UTF_8))

    private fun normalizeCodexModelId(modelId: String): String =
        when (val trimmed = modelId.trim()) {
            "gpt5.5" -> "gpt-5.5"
            "" -> LlmProvider.CodexCli.defaultModelId
            else -> trimmed
        }
}
