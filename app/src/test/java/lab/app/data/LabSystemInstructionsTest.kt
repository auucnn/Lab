package lab.app.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class LabSystemInstructionsTest {
    @Test
    fun systemInstructionModuleBuildsStandardProviderPayloads() {
        val instruction = LabSystemInstructions.normalize("  Be concise.  ")

        assertEquals("Be concise.", instruction.text)
        assertEquals("Be concise.", instruction.asOpenAiResponsesInstructions())
        assertEquals("system", instruction.asOpenAiChatMessage()?.getString("role"))
        assertEquals("Be concise.", instruction.asOpenAiChatMessage()?.getString("content"))
        assertEquals("developer", instruction.asOpenAiChatMessage(role = "developer")?.getString("role"))
        assertEquals("Be concise.", instruction.asAnthropicSystem())
        assertEquals(
            "Be concise.",
            instruction.asGeminiSystemInstruction()
                ?.getJSONArray("parts")
                ?.getJSONObject(0)
                ?.getString("text"),
        )
        assertEquals("Be concise.", instruction.asCodexPromptPrefix())
    }

    @Test
    fun systemInstructionModuleAppliesStandardRequestContainers() {
        val now = ZonedDateTime.of(2026, 6, 11, 12, 34, 56, 0, ZoneId.of("UTC"))
        val raw = "Time {{current_time}}"

        val responsesPayload = JSONObject()
        LabSystemInstructions.putOpenAiResponsesInstructions(responsesPayload, raw, now)
        assertEquals("Time 12:34:56", responsesPayload.getString("instructions"))

        val chatMessages = JSONArray()
        LabSystemInstructions.appendOpenAiChatInstruction(
            messages = chatMessages,
            settings = AppSettings(
                provider = LlmProvider.OpenAiCompatible,
                baseUrl = "https://api.openai.com/v1",
                modelId = "gpt-5.4",
            ),
            raw = raw,
            now = now,
        )
        assertEquals("developer", chatMessages.getJSONObject(0).getString("role"))
        assertEquals("Time 12:34:56", chatMessages.getJSONObject(0).getString("content"))

        val anthropicPayload = JSONObject()
        LabSystemInstructions.putAnthropicSystem(anthropicPayload, raw, now)
        assertEquals("Time 12:34:56", anthropicPayload.getString("system"))

        val geminiPayload = JSONObject()
        LabSystemInstructions.putGeminiSystemInstruction(geminiPayload, raw, now)
        assertEquals(
            "Time 12:34:56",
            geminiPayload
                .getJSONObject("systemInstruction")
                .getJSONArray("parts")
                .getJSONObject(0)
                .getString("text"),
        )

        assertEquals("Time 12:34:56", LabSystemInstructions.codexDeveloperInstructions(raw, now))
    }

    @Test
    fun blankSystemInstructionDoesNotCreateProviderPayloads() {
        val instruction = LabSystemInstructions.normalize("   ")

        assertEquals("", instruction.text)
        assertNull(instruction.asOpenAiResponsesInstructions())
        assertNull(instruction.asOpenAiChatMessage())
        assertNull(instruction.asAnthropicSystem())
        assertNull(instruction.asGeminiSystemInstruction())
        assertNull(instruction.asCodexPromptPrefix())
    }

    @Test
    fun everyProviderResolvesToStandardSystemInstructionSurface() {
        assertEquals(
            LabSystemInstructionSurface.OpenAiResponses,
            LabSystemInstructions.surfaceFor(LlmProvider.OpenAiResponses, "gpt-5.4"),
        )
        assertEquals(
            LabSystemInstructionSurface.OpenAiChat,
            LabSystemInstructions.surfaceFor(LlmProvider.OpenAiCompatible, "gpt-5.4"),
        )
        assertEquals(
            LabSystemInstructionSurface.OpenAiChatDeveloper,
            LabSystemInstructions.surfaceFor(
                AppSettings(
                    provider = LlmProvider.OpenAiCompatible,
                    baseUrl = "https://api.openai.com/v1",
                    modelId = "gpt-5.4",
                )
            ),
        )
        assertEquals(
            LabSystemInstructionSurface.OpenAiChat,
            LabSystemInstructions.surfaceFor(LlmProvider.GrokChat, "grok-4"),
        )
        assertEquals(
            LabSystemInstructionSurface.OpenAiChat,
            LabSystemInstructions.surfaceFor(LlmProvider.DeepSeekChat, "deepseek-v4-pro"),
        )
        assertEquals(
            LabSystemInstructionSurface.AnthropicMessages,
            LabSystemInstructions.surfaceFor(LlmProvider.AnthropicMessages, "claude-sonnet-4-5"),
        )
        assertEquals(
            LabSystemInstructionSurface.GeminiGenerateContent,
            LabSystemInstructions.surfaceFor(LlmProvider.VertexExpress, "gemini-2.5-flash"),
        )
        assertEquals(
            LabSystemInstructionSurface.CodexCliPrompt,
            LabSystemInstructions.surfaceFor(LlmProvider.CodexCli, "gpt-5.5"),
        )
        assertEquals(
            LabSystemInstructionSurface.OpenAiResponses,
            LabSystemInstructions.surfaceFor(LlmProvider.AnyRouter, "gpt5.5"),
        )
        assertEquals(
            LabSystemInstructionSurface.AnthropicMessages,
            LabSystemInstructions.surfaceFor(LlmProvider.AnyRouter, "opus4.8"),
        )
        assertEquals(
            LabSystemInstructionSurface.OpenAiChat,
            LabSystemInstructions.surfaceFor(LlmProvider.AnyRouter, "openai-compatible-model"),
        )
    }

    @Test
    fun standardFieldNamesMatchProviderInterfaces() {
        assertEquals(
            "instructions",
            LabSystemInstructions.standardFieldFor(LlmProvider.OpenAiResponses, "gpt-5.4"),
        )
        assertEquals(
            "messages.system",
            LabSystemInstructions.standardFieldFor(LlmProvider.DeepSeekChat, "deepseek-v4-pro"),
        )
        assertEquals(
            "messages.developer",
            LabSystemInstructions.standardFieldFor(
                AppSettings(
                    provider = LlmProvider.OpenAiCompatible,
                    baseUrl = "https://api.openai.com/v1",
                    modelId = "gpt-5.4",
                )
            ),
        )
        assertEquals(
            "developer",
            LabSystemInstructions.openAiChatRoleFor(
                AppSettings(
                    provider = LlmProvider.OpenAiCompatible,
                    baseUrl = "https://api.openai.com/v1",
                    modelId = "gpt-5.4",
                )
            ),
        )
        assertEquals(
            "system",
            LabSystemInstructions.standardFieldFor(LlmProvider.AnyRouter, "opus4.8"),
        )
        assertEquals(
            "systemInstruction",
            LabSystemInstructions.standardFieldFor(LlmProvider.VertexExpress, "gemini-2.5-flash"),
        )
        assertEquals(
            "developer_instructions",
            LabSystemInstructions.standardFieldFor(LlmProvider.CodexCli, "gpt-5.5"),
        )
    }

    @Test
    fun payloadShapeNamesMatchWirePayloads() {
        assertEquals(
            "instructions",
            LabSystemInstructions.payloadShapeFor(LlmProvider.OpenAiResponses, "gpt-5.4"),
        )
        assertEquals(
            "messages[{role=system,content}]",
            LabSystemInstructions.payloadShapeFor(LlmProvider.OpenAiCompatible, "gpt-5.4"),
        )
        assertEquals(
            "messages[{role=developer,content}]",
            LabSystemInstructions.payloadShapeFor(
                AppSettings(
                    provider = LlmProvider.OpenAiCompatible,
                    baseUrl = "https://api.openai.com/v1",
                    modelId = "gpt-5.4",
                )
            ),
        )
        assertEquals(
            "systemInstruction.parts[].text",
            LabSystemInstructions.payloadShapeFor(LlmProvider.VertexExpress, "gemini-2.5-flash"),
        )
        assertEquals(
            "developer_instructions",
            LabSystemInstructions.payloadShapeFor(LlmProvider.CodexCli, "gpt-5.5"),
        )
    }

    @Test
    fun protectedTopLevelFieldsMatchStandardRequestSurfaces() {
        assertEquals(
            listOf(
                "model",
                "input",
                "instructions",
                "tools",
                "tool_choice",
                "parallel_tool_calls",
                "stream",
                "store",
            ),
            LabSystemInstructions.protectedTopLevelFieldsFor(LabSystemInstructionSurface.OpenAiResponses),
        )
        assertEquals(
            listOf(
                "model",
                "messages",
                "tools",
                "tool_choice",
                "parallel_tool_calls",
                "stream",
                "functions",
                "function_call",
            ),
            LabSystemInstructions.protectedTopLevelFieldsFor(LabSystemInstructionSurface.OpenAiChatDeveloper),
        )
        assertEquals(
            LabSystemInstructions.protectedTopLevelFieldsFor(LabSystemInstructionSurface.OpenAiChatDeveloper),
            LabSystemInstructions.protectedTopLevelFieldsFor(LabSystemInstructionSurface.OpenAiChat),
        )
        assertEquals(
            listOf("model", "messages", "system", "tools", "tool_choice", "stream"),
            LabSystemInstructions.protectedTopLevelFieldsFor(LabSystemInstructionSurface.AnthropicMessages),
        )
        assertEquals(
            listOf("contents", "systemInstruction", "system_instruction", "tools", "toolConfig", "tool_config"),
            LabSystemInstructions.protectedTopLevelFieldsFor(LabSystemInstructionSurface.GeminiGenerateContent),
        )
        assertEquals(
            listOf("developer_instructions"),
            LabSystemInstructions.protectedTopLevelFieldsFor(LabSystemInstructionSurface.CodexCliPrompt),
        )
    }

    @Test
    fun chatInstructionRoleOverrideControlsChatCompletionSurface() {
        val compatibleDeveloper = AppSettings(
            provider = LlmProvider.OpenAiCompatible,
            baseUrl = "https://proxy.example.com/v1",
            modelId = "gpt-compatible",
            openAiChatInstructionRole = OpenAiChatInstructionRole.Developer,
        )
        assertEquals(
            LabSystemInstructionSurface.OpenAiChatDeveloper,
            LabSystemInstructions.surfaceFor(compatibleDeveloper),
        )
        assertEquals("developer", LabSystemInstructions.openAiChatRoleFor(compatibleDeveloper))
        assertEquals("messages.developer", LabSystemInstructions.standardFieldFor(compatibleDeveloper))

        val officialSystem = AppSettings(
            provider = LlmProvider.OpenAiCompatible,
            baseUrl = "https://api.openai.com/v1",
            modelId = "gpt-5.4",
            openAiChatInstructionRole = OpenAiChatInstructionRole.System,
        )
        assertEquals(
            LabSystemInstructionSurface.OpenAiChat,
            LabSystemInstructions.surfaceFor(officialSystem),
        )
        assertEquals("system", LabSystemInstructions.openAiChatRoleFor(officialSystem))
        assertEquals("messages.system", LabSystemInstructions.standardFieldFor(officialSystem))
    }

    @Test
    fun chatInstructionRoleOverrideDoesNotChangeNonChatSurfaces() {
        val responses = AppSettings(
            provider = LlmProvider.OpenAiResponses,
            baseUrl = "https://api.openai.com/v1",
            modelId = "gpt-5.4",
            openAiChatInstructionRole = OpenAiChatInstructionRole.Developer,
        )
        val anyRouterClaude = AppSettings(
            provider = LlmProvider.AnyRouter,
            baseUrl = "https://anyrouter.top/v1",
            modelId = "opus4.8",
            openAiChatInstructionRole = OpenAiChatInstructionRole.Developer,
        )

        assertEquals(LabSystemInstructionSurface.OpenAiResponses, LabSystemInstructions.surfaceFor(responses))
        assertEquals("instructions", LabSystemInstructions.standardFieldFor(responses))
        assertEquals(LabSystemInstructionSurface.AnthropicMessages, LabSystemInstructions.surfaceFor(anyRouterClaude))
        assertEquals("system", LabSystemInstructions.standardFieldFor(anyRouterClaude))
    }


    @Test
    fun interfaceRouteMetadataMatchesStandardProviderInterfaces() {
        val openAiRoute = LabSystemInstructions.interfaceRouteFor(
            AppSettings(
                provider = LlmProvider.OpenAiCompatible,
                baseUrl = "https://api.openai.com/v1",
                modelId = "gpt-5.4",
            )
        )
        assertEquals("gpt-5.4", openAiRoute.effectiveModelId)
        assertEquals(LabSystemInstructionSurface.OpenAiChatDeveloper, openAiRoute.requestSurface)
        assertEquals("messages.developer", openAiRoute.systemInstructionField)
        assertEquals("openai_chat_completions", openAiRoute.wireProtocol)
        assertEquals("messages[{role=developer,content}]", openAiRoute.systemInstructionPayloadShape)
        assertEquals("/chat/completions", openAiRoute.requestEndpoint)
        assertEquals("/chat/completions stream=true", openAiRoute.streamEndpoint)

        val anyRouterCodexRoute = LabSystemInstructions.interfaceRouteFor(
            AppSettings(
                provider = LlmProvider.AnyRouter,
                baseUrl = "https://anyrouter.top/v1",
                modelId = "gpt5.4-mini",
            )
        )
        assertEquals("gpt-5.5", anyRouterCodexRoute.effectiveModelId)
        assertEquals(
            "gpt-5.6",
            LabSystemInstructions.interfaceRouteFor(
                settings = AppSettings(
                    provider = LlmProvider.AnyRouter,
                    baseUrl = "https://anyrouter.top/v1",
                    modelId = "gpt5.4-mini",
                ),
                availableModelIds = listOf("gpt-5.5", "gpt-5.6", "claude-opus-4-9"),
            ).effectiveModelId,
        )
        assertEquals(ModelRouteMinimumSupported, anyRouterCodexRoute.routingReason)
        assertEquals("Minimum supported", modelRouteReasonLabel(anyRouterCodexRoute.routingReason))
        assertEquals("最低可用兜底", modelRouteReasonLabel(anyRouterCodexRoute.routingReason, isChinese = true))
        assertEquals(
            ModelRouteNewestAvailable,
            LabSystemInstructions.interfaceRouteFor(
                settings = AppSettings(
                    provider = LlmProvider.AnyRouter,
                    baseUrl = "https://anyrouter.top/v1",
                    modelId = "gpt5.4-mini",
                ),
                availableModelIds = listOf("gpt-5.5", "gpt-5.6", "claude-opus-4-9"),
            ).routingReason,
        )
        assertEquals(LabSystemInstructionSurface.OpenAiResponses, anyRouterCodexRoute.requestSurface)
        assertEquals("instructions", anyRouterCodexRoute.systemInstructionField)
        assertEquals("instructions", anyRouterCodexRoute.systemInstructionPayloadShape)
        assertEquals("anyrouter_codex_responses", anyRouterCodexRoute.wireProtocol)
        assertEquals("/responses", anyRouterCodexRoute.requestEndpoint)

        val anyRouterClaudeRoute = LabSystemInstructions.interfaceRouteFor(
            AppSettings(
                provider = LlmProvider.AnyRouter,
                baseUrl = "https://anyrouter.top/v1",
                modelId = "opus4.8",
            )
        )
        assertEquals("claude-opus-4-8", anyRouterClaudeRoute.effectiveModelId)
        assertEquals(LabSystemInstructionSurface.AnthropicMessages, anyRouterClaudeRoute.requestSurface)
        assertEquals("system", anyRouterClaudeRoute.systemInstructionField)
        assertEquals("system", anyRouterClaudeRoute.systemInstructionPayloadShape)
        assertEquals("anyrouter_claude_code_messages", anyRouterClaudeRoute.wireProtocol)
        assertEquals("/messages?beta=true", anyRouterClaudeRoute.requestEndpoint)
        assertEquals("/messages?beta=true stream=true", anyRouterClaudeRoute.streamEndpoint)

        val geminiRoute = LabSystemInstructions.interfaceRouteFor(
            AppSettings(
                provider = LlmProvider.VertexExpress,
                baseUrl = "https://generativelanguage.googleapis.com/v1beta",
                modelId = "gemini-2.5-flash",
            )
        )
        assertEquals(LabSystemInstructionSurface.GeminiGenerateContent, geminiRoute.requestSurface)
        assertEquals("systemInstruction", geminiRoute.systemInstructionField)
        assertEquals("gemini_generate_content", geminiRoute.wireProtocol)
        assertEquals("models/{model}:generateContent", geminiRoute.requestEndpoint)
    }

    @Test
    fun systemInstructionModuleJsonCarriesVersionedStandardContract() {
        val settings = AppSettings(
            provider = LlmProvider.OpenAiResponses,
            baseUrl = "https://api.openai.com/v1",
            modelId = "gpt-5.4",
            systemPrompt = "Be concise.",
        )
        val route = LabSystemInstructions.interfaceRouteFor(settings)
        val module = LabSystemInstructions.moduleJson(settings, route)

        assertEquals("system_instruction", module.getString("name"))
        assertEquals(2, module.getInt("version"))
        assertTrue(module.getBoolean("configured"))
        assertEquals("redacted", module.getString("text_policy"))
        assertEquals("instructions", module.getString("field"))
        assertEquals("instructions", module.getString("payload_shape"))
        assertEquals("openai_responses", module.getString("wire_protocol"))
        assertEquals(
            """["model","input","instructions","tools","tool_choice","parallel_tool_calls","stream","store"]""",
            module.getJSONArray("protected_top_level_fields").toString(),
        )

        val contract = module.getJSONObject("standard_contract")
        assertEquals("system_instruction", contract.getString("module"))
        assertEquals(2, contract.getInt("version"))
        assertEquals("omit", contract.getString("blank_text"))
        assertEquals("system_instruction", contract.getString("payload_owner"))
        assertFalse(contract.getBoolean("text_visible_to_model_config_tools"))

        val payloadContract = module.getJSONObject("request_payload_contract")
        assertEquals("system_instruction", payloadContract.getString("owner"))
        assertEquals("OpenAiResponses", payloadContract.getString("request_surface"))
        assertEquals("instructions", payloadContract.getString("field"))
        assertEquals("instructions", payloadContract.getString("payload_shape"))
        assertEquals("protected_fields_win", payloadContract.getString("extra_body_conflict"))
        assertEquals(
            module.getJSONArray("protected_top_level_fields").toString(),
            payloadContract.getJSONArray("protected_top_level_fields").toString(),
        )

        assertTrue(module.getJSONArray("supported_surfaces").toString().contains("CodexCliPrompt"))
        assertTrue(module.getJSONArray("dynamic_placeholders").toString().contains("unix_timestamp_ms"))
        assertFalse(module.toString().contains("Be concise."))
    }

    @Test
    fun routeCheckContractUsesTheSameStandardInstructionConstantsAsRuntimeCheck() {
        val settings = AppSettings(
            provider = LlmProvider.OpenAiCompatible,
            baseUrl = "https://api.openai.com/v1",
            modelId = "gpt-5.4",
        )
        val route = LabSystemInstructions.interfaceRouteFor(settings)
        val contract = LabSystemInstructions.routeCheckContractJson(
            route = route,
            support = settings.effectiveModelParameterSupport(route.effectiveModelId),
        )

        assertEquals("model_route_check", contract.getString("name"))
        assertEquals(1, contract.getInt("version"))
        assertEquals(LabModelRouteCheckToken, contract.getString("token"))
        assertEquals(LabModelRouteCheckSystemPrompt, contract.getString("system_prompt"))
        assertEquals(labModelRouteCheckUserPrompt(), contract.getString("user_prompt"))
        assertEquals(LabModelRouteCheckToken, contract.getString("expected_assistant_text"))
        assertEquals("assistant_text_normalized_equals_expected_assistant_text", contract.getString("success_rule"))
        assertEquals("OpenAiChatDeveloper", contract.getString("request_surface"))
        assertEquals("openai_chat_completions", contract.getString("wire_protocol"))
        assertEquals("messages.developer", contract.getString("system_instruction_field"))
        assertEquals("messages[{role=developer,content}]", contract.getString("system_instruction_payload_shape"))
        assertTrue(contract.getBoolean("uses_system_instruction_module"))
        assertEquals("none", contract.getString("tool_definitions"))
        assertEquals("none", contract.getString("tool_choice"))
        assertFalse(contract.getBoolean("parallel_tool_calls"))
        assertEquals(64, contract.getInt("max_tokens_cap"))
        assertTrue(contract.getJSONArray("covers").toString().contains("system_instruction_injection"))
        assertTrue(contract.getJSONArray("does_not_cover").toString().contains("tool_calling"))
    }

    @Test
    fun dynamicPlaceholdersResolveFromProvidedTime() {
        val now = ZonedDateTime.of(
            2026,
            6,
            10,
            21,
            18,
            19,
            123_000_000,
            ZoneId.of("Asia/Shanghai"),
        )

        val expanded = LabSystemInstructions.expandDynamicPlaceholders(
            raw = "Time={{ current_datetime }} UTC={{utc_datetime}} Zone={{timezone}} Date={{current_date}} Clock={{current_time}} S={{unix_timestamp}} Ms={{unix_timestamp_ms}} Unknown={{unknown}}",
            now = now,
        )

        assertEquals(
            "Time=2026-06-10T21:18:19.123+08:00 UTC=2026-06-10T13:18:19.123Z Zone=Asia/Shanghai Date=2026-06-10 Clock=21:18:19 S=1781097499 Ms=1781097499123 Unknown={{unknown}}",
            expanded,
        )
    }

    @Test
    fun normalizeExpandsDynamicPlaceholdersInsideSystemInstructionModule() {
        val now = ZonedDateTime.of(
            2026,
            6,
            10,
            21,
            18,
            19,
            0,
            ZoneId.of("Asia/Shanghai"),
        )

        val instruction = LabSystemInstructions.normalize(
            raw = "  Today {{current_date}} at {{current_time}} in {{timezone}}.  ",
            now = now,
        )

        assertEquals("Today 2026-06-10 at 21:18:19 in Asia/Shanghai.", instruction.text)
        assertEquals("Today 2026-06-10 at 21:18:19 in Asia/Shanghai.", instruction.asOpenAiResponsesInstructions())
        assertEquals(
            "Today 2026-06-10 at 21:18:19 in Asia/Shanghai.",
            instruction.asGeminiSystemInstruction()
                ?.getJSONArray("parts")
                ?.getJSONObject(0)
                ?.getString("text"),
        )
    }

    @Test
    fun dynamicPlaceholderValuesUseSameNamesAsDocumented() {
        val now = ZonedDateTime.of(
            2026,
            6,
            10,
            21,
            18,
            19,
            0,
            ZoneId.of("UTC"),
        )

        assertEquals(
            listOf(
                "current_datetime",
                "utc_datetime",
                "current_date",
                "current_time",
                "timezone",
                "unix_timestamp",
                "unix_timestamp_ms",
            ),
            LabSystemInstructions.dynamicPlaceholderValues(now).map { it.name },
        )
    }
}
