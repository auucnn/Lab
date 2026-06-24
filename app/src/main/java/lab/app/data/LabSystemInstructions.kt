package lab.app.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

internal enum class LabSystemInstructionSurface(
    val standardField: String,
) {
    OpenAiResponses("instructions"),
    OpenAiChatDeveloper("messages.developer"),
    OpenAiChat("messages.system"),
    AnthropicMessages("system"),
    GeminiGenerateContent("systemInstruction"),
    CodexCliPrompt("developer_instructions"),
}

internal data class LabSystemInstruction(
    val text: String,
) {
    fun asOpenAiResponsesInstructions(): String? =
        text.takeIf(String::isNotBlank)

    fun asOpenAiChatMessage(role: String = OpenAiChatSystemRole): JSONObject? =
        text
            .takeIf(String::isNotBlank)
            ?.let { instruction ->
                JSONObject().apply {
                    put("role", normalizeOpenAiChatSystemRole(role))
                    put("content", instruction)
                }
            }

    fun asAnthropicSystem(): String? =
        text.takeIf(String::isNotBlank)

    fun asGeminiSystemInstruction(): JSONObject? =
        text
            .takeIf(String::isNotBlank)
            ?.let { instruction ->
                JSONObject().apply {
                    put(
                        "parts",
                        JSONArray().put(
                            JSONObject().apply {
                                put("text", instruction)
                            }
                        ),
                    )
                }
            }

    fun asCodexPromptPrefix(): String? =
        text.takeIf(String::isNotBlank)
}

internal data class LabSystemInstructionPlaceholder(
    val name: String,
    val value: String,
)

internal data class LabModelInterfaceRoute(
    val configuredModelId: String,
    val effectiveModelId: String,
    val requestSurface: LabSystemInstructionSurface,
    val wireProtocol: String,
    val requestEndpoint: String,
    val streamEndpoint: String,
    val systemInstructionField: String,
    val systemInstructionPayloadShape: String,
    val routingReason: String,
)

internal fun modelRouteReasonLabel(
    reason: String,
    isChinese: Boolean = false,
): String = when (reason) {
    ModelRouteCanonicalAlias -> if (isChinese) "别名规范化" else "Alias"
    ModelRouteNewestAvailable -> if (isChinese) "目录最新可用" else "Newest available"
    ModelRouteMinimumSupported -> if (isChinese) "最低可用兜底" else "Minimum supported"
    else -> if (isChinese) "直接命中" else "Direct"
}

internal object LabSystemInstructions {
    fun normalize(
        raw: String,
        now: ZonedDateTime = ZonedDateTime.now(),
    ): LabSystemInstruction =
        LabSystemInstruction(expandDynamicPlaceholders(raw, now).trim())

    fun putOpenAiResponsesInstructions(
        payload: JSONObject,
        raw: String,
        now: ZonedDateTime = ZonedDateTime.now(),
    ): JSONObject = payload.apply {
        normalize(raw, now)
            .asOpenAiResponsesInstructions()
            ?.let { instructions -> put("instructions", instructions) }
    }

    fun appendOpenAiChatInstruction(
        messages: JSONArray,
        settings: AppSettings,
        raw: String,
        now: ZonedDateTime = ZonedDateTime.now(),
    ): JSONArray = messages.apply {
        normalize(raw, now)
            .asOpenAiChatMessage(role = openAiChatRoleFor(settings))
            ?.let { systemMessage -> put(systemMessage) }
    }

    fun putAnthropicSystem(
        payload: JSONObject,
        raw: String,
        now: ZonedDateTime = ZonedDateTime.now(),
    ): JSONObject = payload.apply {
        normalize(raw, now)
            .asAnthropicSystem()
            ?.let { system -> put("system", system) }
    }

    fun putGeminiSystemInstruction(
        payload: JSONObject,
        raw: String,
        now: ZonedDateTime = ZonedDateTime.now(),
    ): JSONObject = payload.apply {
        normalize(raw, now)
            .asGeminiSystemInstruction()
            ?.let { systemInstruction -> put("systemInstruction", systemInstruction) }
    }

    fun codexDeveloperInstructions(
        raw: String,
        now: ZonedDateTime = ZonedDateTime.now(),
    ): String =
        normalize(raw, now)
            .asCodexPromptPrefix()
            .orEmpty()

    fun expandDynamicPlaceholders(
        raw: String,
        now: ZonedDateTime = ZonedDateTime.now(),
    ): String {
        if (!raw.contains("{{")) return raw
        val values = dynamicPlaceholderValues(now)
            .associate { placeholder -> placeholder.name to placeholder.value }
        return DynamicSystemInstructionPlaceholderRegex.replace(raw) { match ->
            values[match.groupValues[1].lowercase(Locale.US)] ?: match.value
        }
    }

    fun dynamicPlaceholderValues(
        now: ZonedDateTime = ZonedDateTime.now(),
    ): List<LabSystemInstructionPlaceholder> = listOf(
        LabSystemInstructionPlaceholder(
            name = "current_datetime",
            value = now.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME),
        ),
        LabSystemInstructionPlaceholder(
            name = "utc_datetime",
            value = now.toInstant().toString(),
        ),
        LabSystemInstructionPlaceholder(
            name = "current_date",
            value = now.toLocalDate().toString(),
        ),
        LabSystemInstructionPlaceholder(
            name = "current_time",
            value = now.toLocalTime().withNano(0).toString(),
        ),
        LabSystemInstructionPlaceholder(
            name = "timezone",
            value = now.zone.id,
        ),
        LabSystemInstructionPlaceholder(
            name = "unix_timestamp",
            value = now.toEpochSecond().toString(),
        ),
        LabSystemInstructionPlaceholder(
            name = "unix_timestamp_ms",
            value = now.toInstant().toEpochMilli().toString(),
        ),
    )

    fun surfaceFor(settings: AppSettings): LabSystemInstructionSurface =
        chatInstructionRoleOverrideSurface(
            baseSurface = when {
                settings.provider == LlmProvider.OpenAiCompatible &&
                    usesOfficialOpenAiEndpoint(settings.provider, settings.baseUrl) ->
                    LabSystemInstructionSurface.OpenAiChatDeveloper

                else -> surfaceFor(settings.provider, settings.modelId)
            },
            role = settings.openAiChatInstructionRole,
        )

    fun surfaceFor(
        provider: LlmProvider,
        modelId: String,
    ): LabSystemInstructionSurface = when (provider) {
        LlmProvider.OpenAiResponses -> LabSystemInstructionSurface.OpenAiResponses
        LlmProvider.OpenAiCompatible,
        LlmProvider.GrokChat,
        LlmProvider.DeepSeekChat -> LabSystemInstructionSurface.OpenAiChat
        LlmProvider.AnthropicMessages -> LabSystemInstructionSurface.AnthropicMessages
        LlmProvider.VertexExpress -> LabSystemInstructionSurface.GeminiGenerateContent
        LlmProvider.CodexCli -> LabSystemInstructionSurface.CodexCliPrompt
        LlmProvider.AnyRouter -> {
            val routeModelId = latestAnyRouterRoutableModelId(modelId)
            when {
                isAnyRouterClaudeModel(routeModelId) -> LabSystemInstructionSurface.AnthropicMessages
                isAnyRouterCodexModel(routeModelId) -> LabSystemInstructionSurface.OpenAiResponses
                else -> LabSystemInstructionSurface.OpenAiChat
            }
        }
    }

    fun standardFieldFor(
        provider: LlmProvider,
        modelId: String,
    ): String = surfaceFor(provider, modelId).standardField

    fun standardFieldFor(settings: AppSettings): String =
        surfaceFor(settings).standardField

    fun payloadShapeFor(surface: LabSystemInstructionSurface): String = when (surface) {
        LabSystemInstructionSurface.OpenAiResponses -> "instructions"
        LabSystemInstructionSurface.OpenAiChatDeveloper -> "messages[{role=developer,content}]"
        LabSystemInstructionSurface.OpenAiChat -> "messages[{role=system,content}]"
        LabSystemInstructionSurface.AnthropicMessages -> "system"
        LabSystemInstructionSurface.GeminiGenerateContent -> "systemInstruction.parts[].text"
        LabSystemInstructionSurface.CodexCliPrompt -> "developer_instructions"
    }

    fun payloadShapeFor(settings: AppSettings): String =
        payloadShapeFor(surfaceFor(settings))

    fun payloadShapeFor(
        provider: LlmProvider,
        modelId: String,
    ): String = payloadShapeFor(surfaceFor(provider, modelId))

    fun protectedTopLevelFieldsFor(surface: LabSystemInstructionSurface): List<String> =
        when (surface) {
            LabSystemInstructionSurface.OpenAiResponses -> listOf(
                "model",
                "input",
                "instructions",
                "tools",
                "tool_choice",
                "parallel_tool_calls",
                "stream",
                "store",
            )
            LabSystemInstructionSurface.OpenAiChatDeveloper,
            LabSystemInstructionSurface.OpenAiChat -> listOf(
                "model",
                "messages",
                "tools",
                "tool_choice",
                "parallel_tool_calls",
                "stream",
                "functions",
                "function_call",
            )
            LabSystemInstructionSurface.AnthropicMessages -> listOf(
                "model",
                "messages",
                "system",
                "tools",
                "tool_choice",
                "stream",
            )
            LabSystemInstructionSurface.GeminiGenerateContent -> listOf(
                "contents",
                "systemInstruction",
                "system_instruction",
                "tools",
                "toolConfig",
                "tool_config",
            )
            LabSystemInstructionSurface.CodexCliPrompt -> listOf(
                "developer_instructions",
            )
        }

    fun moduleJson(
        settings: AppSettings,
        route: LabModelInterfaceRoute,
    ): JSONObject = JSONObject()
        .put("name", SystemInstructionModuleName)
        .put("version", SystemInstructionModuleVersion)
        .put("configured", settings.systemPrompt.trim().isNotBlank())
        .put("text_policy", "redacted")
        .put("storage", "android_keystore_aes_gcm")
        .put("blank_policy", "omit")
        .put("injection_order", "before_conversation")
        .put("extra_body_override_policy", "protected_fields_win")
        .put("protected_top_level_fields", JSONArray(protectedTopLevelFieldsFor(route.requestSurface)))
        .put("field", route.systemInstructionField)
        .put("openai_chat_instruction_role", settings.openAiChatInstructionRole.storageValue)
        .put("configured_model_id", route.configuredModelId)
        .put("effective_model_id", route.effectiveModelId)
        .put("routing_reason", route.routingReason)
        .put("routing_label", modelRouteReasonLabel(route.routingReason))
        .put("payload_shape", route.systemInstructionPayloadShape)
        .put("request_surface", route.requestSurface.name)
        .put("wire_protocol", route.wireProtocol)
        .put("request_endpoint", route.requestEndpoint)
        .put("stream_endpoint", route.streamEndpoint)
        .put("standard_contract", moduleContractJson())
        .put("request_payload_contract", requestPayloadContractJson(route))
        .put("supported_surfaces", supportedSurfacesJson())
        .put("dynamic_placeholders", dynamicPlaceholderNamesJson())

    fun moduleContractJson(): JSONObject = JSONObject()
        .put("module", SystemInstructionModuleName)
        .put("version", SystemInstructionModuleVersion)
        .put("blank_text", "omit")
        .put("dynamic_placeholders", "expanded_when_request_is_built")
        .put("payload_owner", SystemInstructionModuleName)
        .put("extra_body_conflict", "ignored_for_protected_fields")
        .put("text_visible_to_model_config_tools", false)
        .put("supported_surface_count", LabSystemInstructionSurface.entries.size)

    fun requestPayloadContractJson(route: LabModelInterfaceRoute): JSONObject = JSONObject()
        .put("owner", SystemInstructionModuleName)
        .put("request_surface", route.requestSurface.name)
        .put("wire_protocol", route.wireProtocol)
        .put("field", route.systemInstructionField)
        .put("payload_shape", route.systemInstructionPayloadShape)
        .put("request_endpoint", route.requestEndpoint)
        .put("stream_endpoint", route.streamEndpoint)
        .put("blank_text", "omit")
        .put("text_policy", "redacted")
        .put("injection_order", "before_conversation")
        .put("extra_body_conflict", "protected_fields_win")
        .put("protected_top_level_fields", JSONArray(protectedTopLevelFieldsFor(route.requestSurface)))

    fun routeCheckContractJson(
        route: LabModelInterfaceRoute,
        support: ModelParameterSupport,
    ): JSONObject = JSONObject()
        .put("name", "model_route_check")
        .put("version", 1)
        .put("token", LabModelRouteCheckToken)
        .put("system_prompt", LabModelRouteCheckSystemPrompt)
        .put("user_prompt", labModelRouteCheckUserPrompt())
        .put("expected_assistant_text", LabModelRouteCheckToken)
        .put("success_rule", "assistant_text_normalized_equals_expected_assistant_text")
        .put("request_surface", route.requestSurface.name)
        .put("wire_protocol", route.wireProtocol)
        .put("request_endpoint", route.requestEndpoint)
        .put("stream_endpoint", route.streamEndpoint)
        .put("system_instruction_field", route.systemInstructionField)
        .put("system_instruction_payload_shape", route.systemInstructionPayloadShape)
        .put("uses_system_instruction_module", true)
        .put("tool_definitions", "none")
        .put("tool_choice", "none")
        .put("parallel_tool_calls", false)
        .put("max_tokens_cap", if (support.maxTokens) 64 else JSONObject.NULL)
        .put(
            "covers",
            JSONArray(
                listOf(
                    "provider_transport",
                    "model_resolution",
                    "system_instruction_injection",
                    "request_payload_shape",
                    "basic_completion",
                )
            ),
        )
        .put(
            "does_not_cover",
            JSONArray(
                listOf(
                    "tool_calling",
                    "parallel_tool_execution",
                    "raw_agent_runtime_driver_execution",
                    "provider_credentials_visibility",
                )
            ),
        )

    fun supportedSurfacesJson(): JSONArray = JSONArray().apply {
        LabSystemInstructionSurface.entries.forEach { surface ->
            put(
                JSONObject()
                    .put("surface", surface.name)
                    .put("field", surface.standardField)
                    .put("payload_shape", payloadShapeFor(surface))
                    .put(
                        "protected_top_level_fields",
                        JSONArray(protectedTopLevelFieldsFor(surface)),
                    ),
            )
        }
    }

    fun dynamicPlaceholderNamesJson(): JSONArray =
        JSONArray(dynamicPlaceholderValues().map { placeholder -> placeholder.name })

    fun interfaceRouteFor(
        settings: AppSettings,
        availableModelIds: List<String> = emptyList(),
    ): LabModelInterfaceRoute {
        val configuredModelId = settings.modelId.trim()
        val availableModels = availableModelIds
            .map(String::trim)
            .filter(String::isNotEmpty)
        val effectiveModelId = effectiveModelIdFor(settings.provider, settings.modelId, availableModels)
        val routeSettings = settings.copy(modelId = effectiveModelId)
        val surface = surfaceFor(routeSettings)
        return LabModelInterfaceRoute(
            configuredModelId = configuredModelId,
            effectiveModelId = effectiveModelId,
            requestSurface = surface,
            wireProtocol = wireProtocolFor(routeSettings, surface),
            requestEndpoint = requestEndpointFor(routeSettings, surface),
            streamEndpoint = streamEndpointFor(routeSettings, surface),
            systemInstructionField = surface.standardField,
            systemInstructionPayloadShape = payloadShapeFor(surface),
            routingReason = routingReasonFor(
                provider = settings.provider,
                configuredModelId = configuredModelId,
                effectiveModelId = effectiveModelId,
                availableModelIds = availableModels,
            ),
        )
    }

    fun effectiveModelIdFor(
        provider: LlmProvider,
        modelId: String,
        availableModelIds: List<String> = emptyList(),
    ): String = if (provider == LlmProvider.AnyRouter) {
        val availableModels = availableModelIds
            .map(String::trim)
            .filter(String::isNotEmpty)
        if (availableModels.isNotEmpty()) {
            latestAnyRouterRoutableModelId(modelId, availableModels)
        } else {
            latestAnyRouterRoutableModelId(modelId)
        }
    } else {
        modelId.trim()
    }.ifBlank { provider.defaultModelId }

    fun openAiChatRoleFor(settings: AppSettings): String =
        when (surfaceFor(settings)) {
            LabSystemInstructionSurface.OpenAiChatDeveloper -> OpenAiChatDeveloperRole
            else -> OpenAiChatSystemRole
        }

    private fun chatInstructionRoleOverrideSurface(
        baseSurface: LabSystemInstructionSurface,
        role: OpenAiChatInstructionRole,
    ): LabSystemInstructionSurface {
        val isChatSurface = baseSurface == LabSystemInstructionSurface.OpenAiChat ||
            baseSurface == LabSystemInstructionSurface.OpenAiChatDeveloper
        if (!isChatSurface) return baseSurface
        return when (role) {
            OpenAiChatInstructionRole.Auto -> baseSurface
            OpenAiChatInstructionRole.System -> LabSystemInstructionSurface.OpenAiChat
            OpenAiChatInstructionRole.Developer -> LabSystemInstructionSurface.OpenAiChatDeveloper
        }
    }

    private fun routingReasonFor(
        provider: LlmProvider,
        configuredModelId: String,
        effectiveModelId: String,
        availableModelIds: List<String>,
    ): String {
        if (provider != LlmProvider.AnyRouter) return ModelRouteDirect
        val configured = configuredModelId.trim()
        val effective = effectiveModelId.trim()
        if (configured.isBlank() || effective.isBlank()) return ModelRouteDirect
        val canonicalConfigured = canonicalAnyRouterModelId(configured)
        if (effective.equals(canonicalConfigured, ignoreCase = true)) {
            return if (configured == canonicalConfigured) ModelRouteDirect else ModelRouteCanonicalAlias
        }
        if (availableModelIds.isNotEmpty()) return ModelRouteNewestAvailable
        return ModelRouteMinimumSupported
    }

    private fun wireProtocolFor(
        settings: AppSettings,
        surface: LabSystemInstructionSurface,
    ): String = when (surface) {
        LabSystemInstructionSurface.OpenAiResponses -> if (settings.provider == LlmProvider.AnyRouter) {
            "anyrouter_codex_responses"
        } else {
            "openai_responses"
        }
        LabSystemInstructionSurface.OpenAiChatDeveloper,
        LabSystemInstructionSurface.OpenAiChat -> when (settings.provider) {
            LlmProvider.DeepSeekChat -> "deepseek_chat_completions"
            LlmProvider.GrokChat -> "grok_chat_completions"
            LlmProvider.AnyRouter -> "anyrouter_openai_chat_completions"
            else -> "openai_chat_completions"
        }
        LabSystemInstructionSurface.AnthropicMessages -> if (settings.provider == LlmProvider.AnyRouter) {
            "anyrouter_claude_code_messages"
        } else {
            "anthropic_messages"
        }
        LabSystemInstructionSurface.GeminiGenerateContent -> "gemini_generate_content"
        LabSystemInstructionSurface.CodexCliPrompt -> "codex_cli"
    }

    private fun requestEndpointFor(
        settings: AppSettings,
        surface: LabSystemInstructionSurface,
    ): String = when (surface) {
        LabSystemInstructionSurface.OpenAiResponses -> "/responses"
        LabSystemInstructionSurface.OpenAiChatDeveloper,
        LabSystemInstructionSurface.OpenAiChat -> "/chat/completions"
        LabSystemInstructionSurface.AnthropicMessages -> if (settings.provider == LlmProvider.AnyRouter) {
            "/messages?beta=true"
        } else {
            "/messages"
        }
        LabSystemInstructionSurface.GeminiGenerateContent -> "models/{model}:generateContent"
        LabSystemInstructionSurface.CodexCliPrompt -> "codex exec"
    }

    private fun streamEndpointFor(
        settings: AppSettings,
        surface: LabSystemInstructionSurface,
    ): String = when (surface) {
        LabSystemInstructionSurface.OpenAiResponses -> "/responses stream=true"
        LabSystemInstructionSurface.OpenAiChatDeveloper,
        LabSystemInstructionSurface.OpenAiChat -> "/chat/completions stream=true"
        LabSystemInstructionSurface.AnthropicMessages -> if (settings.provider == LlmProvider.AnyRouter) {
            "/messages?beta=true stream=true"
        } else {
            "/messages stream=true"
        }
        LabSystemInstructionSurface.GeminiGenerateContent -> "models/{model}:streamGenerateContent"
        LabSystemInstructionSurface.CodexCliPrompt -> "codex exec"
    }
}

fun highestPriorityLabSystemPrompt(systemPrompt: String): String =
    LabSystemInstructions.normalize(systemPrompt).text

internal const val LabModelRouteCheckToken = "LAB_ROUTE_OK"
internal const val LabModelRouteCheckSystemPrompt = "Reply with the exact requested check token only."

internal fun labModelRouteCheckUserPrompt(token: String = LabModelRouteCheckToken): String =
    "Reply exactly $token"

private val DynamicSystemInstructionPlaceholderRegex = Regex("""\{\{\s*([A-Za-z0-9_-]+)\s*\}\}""")
private const val SystemInstructionModuleName = "system_instruction"
private const val SystemInstructionModuleVersion = 2
private const val OpenAiChatDeveloperRole = "developer"
private const val OpenAiChatSystemRole = "system"
internal const val ModelRouteDirect = "direct"
internal const val ModelRouteCanonicalAlias = "canonical_alias"
internal const val ModelRouteNewestAvailable = "newest_available"
internal const val ModelRouteMinimumSupported = "minimum_supported"

private fun normalizeOpenAiChatSystemRole(role: String): String =
    when (role.trim().lowercase()) {
        OpenAiChatDeveloperRole -> OpenAiChatDeveloperRole
        else -> OpenAiChatSystemRole
    }
