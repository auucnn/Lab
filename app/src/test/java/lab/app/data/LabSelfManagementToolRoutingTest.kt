package lab.app.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LabSelfManagementToolRoutingTest {
    @Test
    fun scheduledTaskToolIsRoutedByAgentExecutor() {
        val source = File("src/main/java/lab/app/data/LabAgent.kt").readText()
        val routeStart = source.indexOf("private suspend fun executeFunctionCall")
        val routeEnd = source.indexOf("private fun sanitizeToolOutputForConversation")
        val routeSource = source.substring(routeStart, routeEnd)

        assertTrue(routeSource.contains("\"lab_scheduled_task_manage\""))
        assertTrue(routeSource.contains("selfManagementTool.execute"))
    }

    @Test
    fun diagnosticsToolIsPublicAndOldDeveloperToolStaysCompatible() {
        val toolSource = File("src/main/java/lab/app/data/LabSelfManagementTool.kt").readText()
        val definitionsStart = toolSource.indexOf("fun toolDefinitions")
        val definitionsEnd = toolSource.indexOf("suspend fun execute")
        val definitionsSource = toolSource.substring(definitionsStart, definitionsEnd)
        val executeStart = toolSource.indexOf("suspend fun execute")
        val executeEnd = toolSource.indexOf("private suspend fun executeConfigGet")
        val executeSource = toolSource.substring(executeStart, executeEnd)
        val agentSource = File("src/main/java/lab/app/data/LabAgent.kt").readText()
        val routeStart = agentSource.indexOf("private suspend fun executeFunctionCall")
        val routeEnd = agentSource.indexOf("private fun sanitizeToolOutputForConversation")
        val routeSource = agentSource.substring(routeStart, routeEnd)

        assertTrue(definitionsSource.contains("name = \"lab_diagnostics_manage\""))
        assertTrue(!definitionsSource.contains("name = \"lab_developer_manage\""))
        assertTrue(definitionsSource.contains("clear_diagnostics"))
        assertTrue(executeSource.contains("\"lab_developer_manage\" -> executeDiagnosticsManage"))
        assertTrue(routeSource.contains("\"lab_diagnostics_manage\""))
        assertTrue(routeSource.contains("\"lab_developer_manage\""))
    }

    @Test
    fun mcpManageToolExposesBoundedTimeouts() {
        val toolSource = File("src/main/java/lab/app/data/LabSelfManagementTool.kt").readText()
        val definitionsStart = toolSource.indexOf("fun toolDefinitions")
        val definitionsEnd = toolSource.indexOf("suspend fun execute")
        val definitionsSource = toolSource.substring(definitionsStart, definitionsEnd)
        val upsertStart = toolSource.indexOf("private suspend fun executeMcpManage")
        val upsertEnd = toolSource.indexOf("private suspend fun executeTermuxManage")
        val upsertSource = toolSource.substring(upsertStart, upsertEnd)

        assertTrue(definitionsSource.contains("connect_timeout_millis"))
        assertTrue(definitionsSource.contains("request_timeout_millis"))
        assertTrue(definitionsSource.contains("mcpTimeoutMillisSchema"))
        assertTrue(upsertSource.contains("normalizeMcpConnectTimeoutMillis"))
        assertTrue(upsertSource.contains("normalizeMcpRequestTimeoutMillis"))
    }

    @Test
    fun configGetExposesSafeModelInterfaceMetadata() {
        val toolSource = File("src/main/java/lab/app/data/LabSelfManagementTool.kt").readText()
        val definitionsStart = toolSource.indexOf("fun toolDefinitions")
        val definitionsEnd = toolSource.indexOf("suspend fun execute")
        val definitionsSource = toolSource.substring(definitionsStart, definitionsEnd)
        val getStart = toolSource.indexOf("private suspend fun executeConfigGet")
        val getEnd = toolSource.indexOf("private suspend fun executeConfigSet")
        val getSource = toolSource.substring(getStart, getEnd)
        val setStart = toolSource.indexOf("private suspend fun executeConfigSet")
        val setEnd = toolSource.indexOf("private suspend fun executeSkillManage")
        val setSource = toolSource.substring(setStart, setEnd)

        assertTrue(definitionsSource.contains("\"model_interface\""))
        assertTrue(definitionsSource.contains("\"system_instruction\""))
        assertTrue(getSource.contains("\"system_instruction\" -> payload.put("))
        assertTrue(getSource.contains("\"model_interface\" -> payload.put(\"model_interface\""))
        assertTrue(setSource.contains("executeModelInterfaceConfigSet"))
        assertTrue(setSource.contains("applyModelInterfaceSettingsPatch"))
        assertTrue(setSource.contains("provider_config_id"))
        assertTrue(setSource.contains("applyModelInterfaceProviderConfigPatch"))
        assertTrue(definitionsSource.contains("system-instruction text"))

        val metadata = modelInterfaceSettingsJson(
            AppSettings(
                provider = LlmProvider.AnyRouter,
                apiKey = "sk-secret-value",
                baseUrl = "https://anyrouter.top/v1",
                modelId = "gpt5.4-mini",
                systemPrompt = "secret system instruction",
                temperature = 0.2,
                maxTokens = 2048,
                reasoningEffort = "high",
                verbosity = "low",
                stopSequences = listOf("hidden-stop"),
                extraBodyJson = """{"service_tier":"secret-extra"}""",
            ),
            providerConfigs = listOf(
                LlmProviderConfig(
                    id = "router",
                    providerId = "anyrouter",
                    name = "AnyRouter",
                    providerType = LlmProvider.AnyRouter,
                    apiKey = "sk-secret-value",
                    baseUrl = "https://anyrouter.top/v1",
                    modelId = "gpt5.4-mini",
                    manualModelIds = listOf("gpt5.4-mini", "opus4.8"),
                    cachedModels = listOf("gpt5.4-mini", "gpt-5.6", "opus4.8"),
                    enabledModelIds = listOf("gpt5.4-mini", "gpt-5.6", "opus4.8"),
                    maxTokens = 1024,
                    reasoningEffort = "xhigh",
                    verbosity = "high",
                    extraBodyJson = """{"service_tier":"route-secret"}""",
                    stopSequences = listOf("route-hidden-stop"),
                ),
            ),
        )

        assertEquals("anyrouter", metadata.getString("provider_type"))
        assertEquals("gpt5.4-mini", metadata.getString("configured_model_id"))
        assertEquals("gpt-5.6", metadata.getString("effective_model_id"))
        assertEquals(ModelRouteNewestAvailable, metadata.getString("routing_reason"))
        assertEquals("Newest available", metadata.getString("routing_label"))
        assertEquals("OpenAiResponses", metadata.getString("request_surface"))
        assertEquals("anyrouter_codex_responses", metadata.getString("wire_protocol"))
        assertEquals("/responses", metadata.getString("request_endpoint"))
        assertEquals("/responses stream=true", metadata.getString("stream_endpoint"))
        assertEquals("instructions", metadata.getString("system_instruction_field"))
        assertEquals("instructions", metadata.getString("system_instruction_payload_shape"))
        assertTrue(metadata.getBoolean("system_instruction_configured"))
        val routeCheck = metadata.getJSONObject("route_check")
        assertEquals("model_route_check", routeCheck.getString("name"))
        assertEquals("LAB_ROUTE_OK", routeCheck.getString("token"))
        assertEquals("Reply with the exact requested check token only.", routeCheck.getString("system_prompt"))
        assertEquals("Reply exactly LAB_ROUTE_OK", routeCheck.getString("user_prompt"))
        assertEquals("LAB_ROUTE_OK", routeCheck.getString("expected_assistant_text"))
        assertEquals("anyrouter_codex_responses", routeCheck.getString("wire_protocol"))
        assertEquals("instructions", routeCheck.getString("system_instruction_field"))
        assertEquals("none", routeCheck.getString("tool_definitions"))
        assertFalse(routeCheck.getBoolean("parallel_tool_calls"))
        assertTrue(routeCheck.getJSONArray("covers").toString().contains("basic_completion"))
        assertTrue(routeCheck.getJSONArray("does_not_cover").toString().contains("tool_calling"))
        val systemInstructionModule = metadata.getJSONObject("system_instruction_module")
        assertEquals("system_instruction", systemInstructionModule.getString("name"))
        assertEquals(2, systemInstructionModule.getInt("version"))
        assertTrue(systemInstructionModule.getBoolean("configured"))
        assertEquals("redacted", systemInstructionModule.getString("text_policy"))
        assertEquals("android_keystore_aes_gcm", systemInstructionModule.getString("storage"))
        assertEquals("omit", systemInstructionModule.getString("blank_policy"))
        assertEquals("before_conversation", systemInstructionModule.getString("injection_order"))
        assertEquals("protected_fields_win", systemInstructionModule.getString("extra_body_override_policy"))
        assertEquals(
            """["model","input","instructions","tools","tool_choice","parallel_tool_calls","stream","store"]""",
            systemInstructionModule.getJSONArray("protected_top_level_fields").toString(),
        )
        assertEquals("instructions", systemInstructionModule.getString("field"))
        assertEquals("gpt5.4-mini", systemInstructionModule.getString("configured_model_id"))
        assertEquals("gpt-5.6", systemInstructionModule.getString("effective_model_id"))
        assertEquals(ModelRouteNewestAvailable, systemInstructionModule.getString("routing_reason"))
        assertEquals("Newest available", systemInstructionModule.getString("routing_label"))
        assertEquals("instructions", systemInstructionModule.getString("payload_shape"))
        assertEquals("anyrouter_codex_responses", systemInstructionModule.getString("wire_protocol"))
        assertEquals("omit", systemInstructionModule.getJSONObject("standard_contract").getString("blank_text"))
        assertEquals(
            "system_instruction",
            systemInstructionModule.getJSONObject("standard_contract").getString("payload_owner"),
        )
        assertFalse(systemInstructionModule.getJSONObject("standard_contract").getBoolean("text_visible_to_model_config_tools"))
        val payloadContract = systemInstructionModule.getJSONObject("request_payload_contract")
        assertEquals("system_instruction", payloadContract.getString("owner"))
        assertEquals("instructions", payloadContract.getString("field"))
        assertEquals("instructions", payloadContract.getString("payload_shape"))
        assertEquals("protected_fields_win", payloadContract.getString("extra_body_conflict"))
        assertEquals(
            systemInstructionModule.getJSONArray("protected_top_level_fields").toString(),
            payloadContract.getJSONArray("protected_top_level_fields").toString(),
        )
        assertTrue(systemInstructionModule.getJSONArray("supported_surfaces").toString().contains("GeminiGenerateContent"))
        assertTrue(systemInstructionModule.getJSONArray("dynamic_placeholders").toString().contains("current_datetime"))
        val rawRuntime = metadata.getJSONObject("raw_agent_runtime")
        assertEquals("runtime_action", rawRuntime.getString("tool_name"))
        assertTrue(rawRuntime.getString("contract").contains("AI outputs action only"))
        assertTrue(rawRuntime.getJSONArray("phase_1_tools").toString().contains("session_create"))
        assertTrue(rawRuntime.getJSONArray("phase_1_tools").toString().contains("ssh_exec"))
        assertTrue(rawRuntime.getJSONArray("phase_1_tool_schemas").toString().contains("gui_click"))
        assertTrue(rawRuntime.getJSONArray("minimum_tool_schemas").toString().contains("artifact_write"))
        assertFalse(rawRuntime.getBoolean("runtime_action_function_strict"))
        assertEquals("tool_selected_object", rawRuntime.getString("runtime_action_arguments_schema"))
        assertEquals(1, rawRuntime.getJSONArray("model_function_schemas").length())
        assertEquals(1, rawRuntime.getJSONArray("function_tool_schemas").length())
        assertTrue(rawRuntime.getJSONArray("model_function_schemas").toString().contains("runtime_action"))
        assertFalse(rawRuntime.getJSONArray("function_tool_schemas").toString().contains("\"name\":\"ssh_exec\""))
        assertFalse(rawRuntime.getBoolean("direct_runtime_function_tools_exposed"))
        assertEquals("rejected", rawRuntime.getJSONObject("action_envelope").getString("unknown_arguments"))
        assertTrue(rawRuntime.getJSONObject("credential_policy").getJSONArray("ssh_sensitive_argument_keys").toString().contains("private_key"))
        assertTrue(rawRuntime.getJSONObject("observation_shape").getBoolean("unified"))
        assertTrue(metadata.getBoolean("tool_calling"))
        assertTrue(metadata.getBoolean("native_parallel_tool_calls"))
        assertTrue(metadata.getJSONObject("parameters").getBoolean("reasoning_effort"))
        val requestShape = metadata.getJSONObject("request_shape")
        assertEquals("input", requestShape.getString("input_field"))
        assertEquals("instructions", requestShape.getString("system_instruction_field"))
        assertEquals("instructions", requestShape.getString("system_instruction_payload_shape"))
        assertEquals(
            systemInstructionModule.getJSONArray("protected_top_level_fields").toString(),
            requestShape.getJSONArray("protected_top_level_fields").toString(),
        )
        assertEquals("tools", requestShape.getString("tool_definitions_field"))
        assertEquals("tool_choice", requestShape.getString("tool_choice_field"))
        assertEquals("parallel_tool_calls", requestShape.getString("parallel_tool_calls_field"))
        assertEquals("max_output_tokens", requestShape.getString("max_tokens_field"))
        assertEquals("reasoning.effort", requestShape.getString("reasoning_field"))
        assertEquals("text.verbosity", requestShape.getString("verbosity_field"))
        assertEquals("temperature", requestShape.getString("temperature_field"))
        val activeParameters = metadata.getJSONObject("active_parameters")
        assertEquals(0.2, activeParameters.getDouble("temperature"), 0.0)
        assertEquals(2048, activeParameters.getInt("max_tokens"))
        assertEquals("high", activeParameters.getString("reasoning_effort"))
        assertEquals("low", activeParameters.getString("verbosity"))
        assertTrue(activeParameters.getBoolean("extra_body_configured"))
        val wireActiveParameters = metadata.getJSONObject("wire_active_parameters")
        assertEquals(0.2, wireActiveParameters.getDouble("temperature"), 0.0)
        assertEquals(2048, wireActiveParameters.getInt("max_output_tokens"))
        assertEquals("high", wireActiveParameters.getString("reasoning.effort"))
        assertEquals("low", wireActiveParameters.getString("text.verbosity"))
        assertTrue(wireActiveParameters.getBoolean("extra_body_configured"))
        assertTrue(wireActiveParameters.getBoolean("sensitive_values_redacted"))
        assertFalse(wireActiveParameters.has("top_p"))
        assertTrue(metadata.getJSONArray("reasoning_effort_options").toString().contains("xhigh"))
        assertTrue(metadata.getJSONArray("verbosity_options").toString().contains("high"))
        assertEquals(2, metadata.getInt("route_count"))
        val routes = metadata.getJSONArray("routes")
        val routeText = routes.toString()
        assertTrue(routeText.contains("gpt-5.6"))
        assertTrue(routeText.contains("claude-opus-4-8"))
        assertTrue(routeText.contains("OpenAiResponses"))
        assertTrue(routeText.contains("AnthropicMessages"))
        assertTrue(routeText.contains("anyrouter_codex_responses"))
        assertTrue(routeText.contains("anyrouter_claude_code_messages"))
        assertTrue(routeText.contains("/messages?beta=true"))
        assertTrue(routeText.contains("\"active_parameters\""))
        assertTrue(routeText.contains("\"wire_active_parameters\""))
        assertTrue(routeText.contains("\"request_shape\""))
        assertTrue(routeText.contains("\"route_check\""))
        assertTrue(routeText.contains("\"expected_assistant_text\":\"LAB_ROUTE_OK\""))
        assertTrue(routeText.contains("\"system_instruction_module\""))
        assertTrue(routeText.contains("\"system_instruction_payload_shape\""))
        assertTrue(routeText.contains("\"protected_top_level_fields\""))
        assertTrue(routeText.contains("tool_choice.type"))
        assertTrue(routeText.contains("output_config.effort"))
        assertTrue(routeText.contains("\"max_tokens\":1024"))
        assertTrue(routeText.contains("\"extra_body_configured\":true"))

        val publicText = metadata.toString()
        assertFalse(publicText.contains("sk-secret-value"))
        assertFalse(publicText.contains("https://anyrouter.top"))
        assertFalse(publicText.contains("secret system instruction"))
        assertFalse(publicText.contains("secret-extra"))
        assertFalse(publicText.contains("route-secret"))
        assertFalse(publicText.contains("hidden-stop"))
        assertFalse(publicText.contains("route-hidden-stop"))
    }

    @Test
    fun systemInstructionCategoryReturnsNarrowSafeModuleMetadata() {
        val metadata = systemInstructionSettingsJson(
            settings = AppSettings(
                provider = LlmProvider.AnyRouter,
                apiKey = "sk-secret-value",
                baseUrl = "https://anyrouter.top/v1",
                modelId = "gpt5.4-mini",
                systemPrompt = "secret system instruction",
            ),
            providerConfigs = listOf(
                LlmProviderConfig(
                    id = "router",
                    providerId = "anyrouter",
                    name = "AnyRouter",
                    providerType = LlmProvider.AnyRouter,
                    apiKey = "sk-secret-value",
                    baseUrl = "https://anyrouter.top/v1",
                    modelId = "gpt5.4-mini",
                    manualModelIds = listOf("gpt5.4-mini"),
                    cachedModels = listOf("gpt-5.6", "claude-opus-4-9"),
                    enabledModelIds = listOf("gpt-5.6", "claude-opus-4-9"),
                ),
            ),
        )
        val module = metadata.getJSONObject("module")
        val publicText = metadata.toString()

        assertEquals("anyrouter", metadata.getString("provider_type"))
        assertEquals("gpt5.4-mini", metadata.getString("configured_model_id"))
        assertEquals("gpt-5.6", metadata.getString("effective_model_id"))
        assertEquals("instructions", metadata.getString("field"))
        assertEquals("instructions", metadata.getString("payload_shape"))
        assertEquals("anyrouter_codex_responses", metadata.getString("wire_protocol"))
        val routeCheck = metadata.getJSONObject("route_check")
        assertEquals("model_route_check", routeCheck.getString("name"))
        assertEquals("LAB_ROUTE_OK", routeCheck.getString("expected_assistant_text"))
        assertEquals("instructions", routeCheck.getString("system_instruction_field"))
        assertEquals("system_instruction", module.getString("name"))
        assertEquals(2, module.getInt("version"))
        assertTrue(module.getBoolean("configured"))
        assertEquals("redacted", module.getString("text_policy"))
        assertEquals("expanded_when_request_is_built", module.getJSONObject("standard_contract").getString("dynamic_placeholders"))
        assertEquals("system_instruction", module.getJSONObject("request_payload_contract").getString("owner"))
        assertEquals("instructions", module.getJSONObject("request_payload_contract").getString("field"))
        assertEquals(
            """["model","input","instructions","tools","tool_choice","parallel_tool_calls","stream","store"]""",
            module.getJSONArray("protected_top_level_fields").toString(),
        )
        assertTrue(module.getJSONArray("supported_surfaces").toString().contains("CodexCliPrompt"))
        assertTrue(module.getJSONArray("supported_surfaces").toString().contains("protected_top_level_fields"))
        assertFalse(publicText.contains("secret system instruction"))
        assertFalse(publicText.contains("sk-secret-value"))
        assertFalse(publicText.contains("https://anyrouter.top"))
    }

    @Test
    fun modelInterfaceReportsStandardInterfacesForEveryProvider() {
        val metadata = modelInterfaceSettingsJson(
            AppSettings(
                provider = LlmProvider.AnyRouter,
                apiKey = "sk-secret-value",
                baseUrl = "https://anyrouter.top/v1",
                modelId = "gpt5.4-mini",
                systemPrompt = "secret system instruction",
                extraBodyJson = """{"service_tier":"secret-extra"}""",
            )
        )

        val standardInterfaces = metadata.getJSONArray("standard_interfaces")
        val expectedCount = LlmProvider.entries.sumOf { provider ->
            defaultModelIdsForProvider(provider).size
        }
        val matrixText = standardInterfaces.toString()

        assertEquals(expectedCount, standardInterfaces.length())
        assertTrue(matrixText.contains("\"provider_type\":\"openai_responses\""))
        assertTrue(matrixText.contains("\"provider_type\":\"openai_compatible\""))
        assertTrue(matrixText.contains("\"provider_type\":\"vertex_express\""))
        assertTrue(matrixText.contains("\"provider_type\":\"anthropic_messages\""))
        assertTrue(matrixText.contains("\"provider_type\":\"grok\""))
        assertTrue(matrixText.contains("\"provider_type\":\"deepseek\""))
        assertTrue(matrixText.contains("\"provider_type\":\"anyrouter\""))
        assertTrue(matrixText.contains("\"provider_type\":\"codex_cli\""))
        assertTrue(matrixText.contains("\"wire_protocol\":\"openai_responses\""))
        assertTrue(matrixText.contains("\"wire_protocol\":\"openai_chat_completions\""))
        assertTrue(matrixText.contains("\"wire_protocol\":\"gemini_generate_content\""))
        assertTrue(matrixText.contains("\"wire_protocol\":\"anthropic_messages\""))
        assertTrue(matrixText.contains("\"wire_protocol\":\"anyrouter_codex_responses\""))
        assertTrue(matrixText.contains("\"wire_protocol\":\"anyrouter_claude_code_messages\""))
        assertTrue(matrixText.contains("\"wire_protocol\":\"codex_cli\""))
        assertTrue(matrixText.contains("systemInstruction.parts[].text"))
        assertTrue(matrixText.contains("tools.functionDeclarations"))
        assertTrue(matrixText.contains("toolConfig.functionCallingConfig.mode"))
        assertTrue(matrixText.contains("developer_instructions"))
        assertTrue(matrixText.contains("generationConfig.maxOutputTokens"))
        assertTrue(matrixText.contains("max_output_tokens"))
        assertTrue(matrixText.contains("max_tokens"))
        assertTrue(matrixText.contains("\"route_check\""))
        assertTrue(matrixText.contains("\"success_rule\":\"assistant_text_normalized_equals_expected_assistant_text\""))
        assertFalse(matrixText.contains("sk-secret-value"))
        assertFalse(matrixText.contains("https://anyrouter.top"))
        assertFalse(matrixText.contains("secret system instruction"))
        assertFalse(matrixText.contains("secret-extra"))
    }

    @Test
    fun modelInterfaceWireParametersUseProviderFieldNamesWithoutSecretStopText() {
        val openAi = modelInterfaceSettingsJson(
            AppSettings(
                provider = LlmProvider.OpenAiCompatible,
                apiKey = "sk-secret-value",
                baseUrl = "https://api.openai.com/v1",
                modelId = "gpt-5.4",
                temperature = 0.3,
                topP = 0.9,
                maxTokens = 1234,
                presencePenalty = 0.4,
                frequencyPenalty = -0.5,
                seed = 42,
                stopSequences = listOf("secret-stop"),
            )
        )
        val openAiShape = openAi.getJSONObject("request_shape")
        val openAiWire = openAi.getJSONObject("wire_active_parameters")

        assertEquals("messages[{role=developer,content}]", openAi.getString("system_instruction_payload_shape"))
        assertEquals("messages[{role=developer,content}]", openAiShape.getString("system_instruction_payload_shape"))
        assertEquals("max_completion_tokens", openAiShape.getString("max_tokens_field"))
        assertEquals("stop", openAiShape.getString("stop_field"))
        assertEquals(0.3, openAiWire.getDouble("temperature"), 0.0)
        assertEquals(0.9, openAiWire.getDouble("top_p"), 0.0)
        assertEquals(1234, openAiWire.getInt("max_completion_tokens"))
        assertEquals(0.4, openAiWire.getDouble("presence_penalty"), 0.0)
        assertEquals(-0.5, openAiWire.getDouble("frequency_penalty"), 0.0)
        assertEquals(42, openAiWire.getInt("seed"))
        assertEquals(1, openAiWire.getInt("stop.count"))
        assertTrue(openAiWire.getBoolean("sensitive_values_redacted"))
        assertFalse(openAi.toString().contains("secret-stop"))
        assertFalse(openAi.toString().contains("sk-secret-value"))

        val gemini = modelInterfaceSettingsJson(
            AppSettings(
                provider = LlmProvider.VertexExpress,
                apiKey = "secret-key",
                baseUrl = "https://generativelanguage.googleapis.com/v1beta",
                modelId = "gemini-2.5-flash",
                temperature = 0.4,
                topP = 0.8,
                maxTokens = 2048,
                topK = 40,
                presencePenalty = 0.2,
                frequencyPenalty = 0.3,
                seed = 7,
                stopSequences = listOf("hidden-stop"),
            )
        )
        val geminiShape = gemini.getJSONObject("request_shape")
        val geminiWire = gemini.getJSONObject("wire_active_parameters")

        assertEquals("systemInstruction.parts[].text", gemini.getString("system_instruction_payload_shape"))
        assertEquals("systemInstruction.parts[].text", geminiShape.getString("system_instruction_payload_shape"))
        assertEquals("generationConfig", geminiShape.getString("generation_config_field"))
        assertEquals("generationConfig.maxOutputTokens", geminiShape.getString("max_tokens_field"))
        assertEquals("generationConfig.temperature", geminiShape.getString("temperature_field"))
        assertEquals("generationConfig.topP", geminiShape.getString("top_p_field"))
        assertEquals("generationConfig.topK", geminiShape.getString("top_k_field"))
        assertEquals("generationConfig.presencePenalty", geminiShape.getString("presence_penalty_field"))
        assertEquals("generationConfig.frequencyPenalty", geminiShape.getString("frequency_penalty_field"))
        assertEquals("generationConfig.seed", geminiShape.getString("seed_field"))
        assertEquals(0.4, geminiWire.getDouble("generationConfig.temperature"), 0.0)
        assertEquals(0.8, geminiWire.getDouble("generationConfig.topP"), 0.0)
        assertEquals(2048, geminiWire.getInt("generationConfig.maxOutputTokens"))
        assertEquals(40, geminiWire.getInt("generationConfig.topK"))
        assertEquals(0.2, geminiWire.getDouble("generationConfig.presencePenalty"), 0.0)
        assertEquals(0.3, geminiWire.getDouble("generationConfig.frequencyPenalty"), 0.0)
        assertEquals(7, geminiWire.getInt("generationConfig.seed"))
        assertEquals(1, geminiWire.getInt("generationConfig.stopSequences.count"))
        assertFalse(gemini.toString().contains("hidden-stop"))
        assertFalse(gemini.toString().contains("secret-key"))
    }

    @Test
    fun modelInterfaceReportsCodexCliInstructionAndConfigFields() {
        val metadata = modelInterfaceSettingsJson(
            AppSettings(
                provider = LlmProvider.CodexCli,
                apiKey = "",
                baseUrl = LlmProvider.CodexCli.defaultBaseUrl,
                modelId = "gpt-5.5",
                systemPrompt = "secret system instruction",
                reasoningEffort = "xhigh",
                verbosity = "high",
            )
        )

        assertEquals("codex_cli", metadata.getString("wire_protocol"))
        assertEquals("developer_instructions", metadata.getString("system_instruction_field"))
        assertEquals("developer_instructions", metadata.getString("system_instruction_payload_shape"))
        val module = metadata.getJSONObject("system_instruction_module")
        assertEquals("developer_instructions", module.getString("field"))
        assertEquals("developer_instructions", module.getString("payload_shape"))
        val requestShape = metadata.getJSONObject("request_shape")
        assertEquals("prompt", requestShape.getString("input_field"))
        assertEquals("developer_instructions", requestShape.getString("system_instruction_field"))
        assertEquals("developer_instructions", requestShape.getString("system_instruction_payload_shape"))
        assertEquals("model_reasoning_effort", requestShape.getString("reasoning_field"))
        assertEquals("model_verbosity", requestShape.getString("verbosity_field"))
        val wire = metadata.getJSONObject("wire_active_parameters")
        assertEquals("xhigh", wire.getString("model_reasoning_effort"))
        assertEquals("high", wire.getString("model_verbosity"))
        assertFalse(metadata.toString().contains("secret system instruction"))
    }
}
