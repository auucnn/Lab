package lab.app.ui

import lab.app.data.LlmProvider
import lab.app.data.LlmProviderConfig
import lab.app.data.MaxLlmTopK
import lab.app.data.MaxLlmMaxTokens
import lab.app.data.LlmCustomHeader
import lab.app.data.ModelCapability
import lab.app.data.ModelParameterSupport
import lab.app.data.CodexCliMaxFeatureFlags
import lab.app.data.CodexCliSkippedFeatureFlags
import lab.app.data.DefaultLlmAnthropicMaxTokens
import lab.app.data.AnyRouterCodexOriginator
import lab.app.data.OpenAiChatInstructionRole
import lab.app.data.OpenAiResponsesLogprobsInclude
import lab.app.data.anyRouterClaudeBetaHeaderForModel
import lab.app.data.availableModels
import lab.app.data.inferModelParameterSupport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderConfigFormTest {
    @Test
    fun parseManualModelIdsAcceptsMultipleSeparators() {
        assertEquals(
            listOf("manual-a", "manual-b", "manual-c", "manual-d"),
            parseManualModelIds("manual-a\nmanual-b, manual-c; manual-d"),
        )
    }

    @Test
    fun providerIdErrorUsesOriginalIdWhenEditing() {
        val state = ProviderFormState.fromConfig(
            LlmProviderConfig(
                providerId = "main",
                name = "Main",
                providerType = LlmProvider.OpenAiCompatible,
                apiKey = "test-key",
                baseUrl = "https://api.openai.com/v1",
                modelId = "gpt-5.4",
            )
        )
        val existingProviderIds = setOf("main", "other")

        assertEquals("", state.providerIdError(existingProviderIds))

        state.setProviderIdFromUser("other")

        assertEquals("This provider ID is already in use.", state.providerIdError(existingProviderIds))
        assertFalse(state.isValid(existingProviderIds))
    }

    @Test
    fun extraBodyJsonRequiresValidJsonObject() {
        assertTrue(isValidExtraBodyJson(""))
        assertTrue(isValidExtraBodyJson("""{"reasoning":{"effort":"xhigh"}}"""))
        assertFalse(isValidExtraBodyJson("""["not","an","object"]"""))
        assertFalse(isValidExtraBodyJson("""{"broken":"""))
    }

    @Test
    fun newAnyRouterProviderDefaultsExposeCodexAndClaudeRoutes() {
        val state = ProviderFormState.fromConfig(null)

        state.applyProviderDefaults(LlmProvider.AnyRouter)
        val config = state.buildConfig()

        assertEquals(listOf("gpt-5.5", "claude-opus-4-8"), state.allModels)
        assertEquals("gpt-5.5", state.effectiveModelId)
        assertEquals(listOf("gpt-5.5", "claude-opus-4-8"), config.manualModelIds)
        assertEquals(listOf("gpt-5.5", "claude-opus-4-8"), config.enabledModelIds)
    }

    @Test
    fun buildConfigRejectsInvalidExtraBodyJson() {
        val state = ProviderFormState.fromConfig(
            LlmProviderConfig(
                providerId = "openai",
                name = "OpenAI",
                providerType = LlmProvider.OpenAiCompatible,
                apiKey = "test-key",
                baseUrl = "https://api.openai.com/v1",
                modelId = "gpt-5.5",
                manualModelIds = listOf("gpt-5.5"),
                enabledModelIds = listOf("gpt-5.5"),
            )
        )

        state.extraBodyJson = """{"broken":"""
        assertFalse(state.isValid(emptySet()))

        state.extraBodyJson = """{"service_tier":"priority"}"""
        assertTrue(state.isValid(emptySet()))
    }

    @Test
    fun buildConfigRemovesManualModelWhenDeletedFromInput() {
        val state = ProviderFormState.fromConfig(
            LlmProviderConfig(
                providerId = "custom",
                name = "Custom",
                providerType = LlmProvider.OpenAiCompatible,
                apiKey = "test-key",
                baseUrl = "https://api.example.com/v1",
                modelId = "manual-a",
                manualModelIds = listOf("manual-a", "manual-b"),
                cachedModels = listOf("fetched-a"),
                enabledModelIds = listOf("manual-a", "manual-b", "fetched-a"),
            )
        )

        state.modelId = "manual-b"
        val config = state.buildConfig()

        assertEquals("manual-b", config.modelId)
        assertEquals(listOf("manual-b"), config.manualModelIds)
        assertEquals(listOf("fetched-a"), config.cachedModels)
        assertEquals(listOf("fetched-a", "manual-b"), config.availableModels())
        assertEquals(listOf("manual-b", "fetched-a"), config.enabledModelIds)
    }

    @Test
    fun anyRouterFormShowsAndSavesRoutableModelIds() {
        val state = ProviderFormState.fromConfig(
            LlmProviderConfig(
                providerId = "anyrouter",
                name = "AnyRouter",
                providerType = LlmProvider.AnyRouter,
                apiKey = "test-key",
                baseUrl = LlmProvider.AnyRouter.defaultBaseUrl,
                modelId = "gpt-5.4",
                manualModelIds = listOf("gpt-5.4", "opus4.7"),
                cachedModels = emptyList(),
                enabledModelIds = listOf("gpt-5.4", "opus4.7"),
            )
        )

        assertEquals(listOf("gpt-5.5", "claude-opus-4-8"), state.allModels)
        assertEquals("gpt-5.5", state.effectiveModelId)

        val config = state.buildConfig()

        assertEquals("gpt-5.5", config.modelId)
        assertEquals(listOf("gpt-5.5", "claude-opus-4-8"), config.manualModelIds)
        assertEquals(listOf("gpt-5.5", "claude-opus-4-8"), config.enabledModelIds)
        assertEquals(listOf("gpt-5.5", "claude-opus-4-8"), config.availableModels())
    }

    @Test
    fun anyRouterFormUsesNewestFetchedModelWhenEditingOldManualAlias() {
        val state = ProviderFormState.fromConfig(
            LlmProviderConfig(
                providerId = "anyrouter",
                name = "AnyRouter",
                providerType = LlmProvider.AnyRouter,
                apiKey = "test-key",
                baseUrl = LlmProvider.AnyRouter.defaultBaseUrl,
                modelId = "gpt-5.4",
                manualModelIds = listOf("gpt-5.4"),
                cachedModels = listOf("gpt-5.6"),
                enabledModelIds = listOf("gpt-5.4"),
            )
        )

        assertEquals(listOf("gpt-5.6"), parseManualModelIds(state.modelId))
        assertEquals(listOf("gpt-5.6"), state.allModels)
        assertEquals("gpt-5.6", state.effectiveModelId)

        val config = state.buildConfig()

        assertEquals("gpt-5.6", config.modelId)
        assertEquals(listOf("gpt-5.6"), config.manualModelIds)
        assertEquals(listOf("gpt-5.6"), config.enabledModelIds)
    }

    @Test
    fun anyRouterFormParameterSupportUsesNewestFetchedRoute() {
        val newestSupport = ModelParameterSupport(
            temperature = false,
            topP = false,
            maxTokens = true,
            reasoningEffort = true,
            verbosity = true,
            topK = false,
            presencePenalty = false,
            frequencyPenalty = false,
            seed = false,
            stopSequences = false,
            toolCalling = true,
            parallelToolCalls = true,
        )
        val state = ProviderFormState.fromConfig(
            LlmProviderConfig(
                providerId = "anyrouter",
                name = "AnyRouter",
                providerType = LlmProvider.AnyRouter,
                apiKey = "test-key",
                baseUrl = LlmProvider.AnyRouter.defaultBaseUrl,
                modelId = "gpt-5.4",
                manualModelIds = listOf("gpt-5.4"),
                cachedModels = listOf("gpt-5.6"),
                modelCapabilities = listOf(ModelCapability("gpt-5.6", newestSupport)),
                enabledModelIds = listOf("gpt-5.4"),
            )
        )

        assertEquals("gpt-5.6", state.effectiveModelId)
        assertEquals(newestSupport, state.effectiveParameterSupport)
    }

    @Test
    fun buildConfigKeepsGenerationParametersWhenSupported() {
        val state = ProviderFormState.fromConfig(
            LlmProviderConfig(
                providerId = "openai",
                name = "OpenAI",
                providerType = LlmProvider.OpenAiCompatible,
                apiKey = "test-key",
                baseUrl = "https://api.openai.com/v1",
                modelId = "gpt-5.4",
                manualModelIds = listOf("gpt-5.4"),
                enabledModelIds = listOf("gpt-5.4"),
            )
        )

        state.temperature = "0.2"
        state.topP = "0.9"
        state.maxTokens = "8192"
        state.reasoningEffort = "xhigh"
        state.presencePenalty = "0.3"
        state.frequencyPenalty = "0.4"
        state.seed = "123"
        state.stopSequences = "END\nSTOP"
        val config = state.buildConfig()

        assertEquals(0.2, config.temperature!!, 0.0)
        assertEquals(0.9, config.topP!!, 0.0)
        assertEquals(8192, config.maxTokens)
        assertEquals("xhigh", config.reasoningEffort)
        assertEquals(0.3, config.presencePenalty!!, 0.0)
        assertEquals(0.4, config.frequencyPenalty!!, 0.0)
        assertEquals(123, config.seed)
        assertEquals(listOf("END", "STOP"), config.stopSequences)
    }


    @Test
    fun buildConfigClampsGenerationParameterRanges() {
        val state = ProviderFormState.fromConfig(
            LlmProviderConfig(
                providerId = "gemini",
                name = "Gemini",
                providerType = LlmProvider.VertexExpress,
                apiKey = "test-key",
                baseUrl = "https://generativelanguage.googleapis.com/v1beta",
                modelId = "gemini-2.5-flash",
                manualModelIds = listOf("gemini-2.5-flash"),
                enabledModelIds = listOf("gemini-2.5-flash"),
            )
        )

        state.maxTokens = "999999999"
        state.topK = "999999"
        val config = state.buildConfig()

        assertEquals(MaxLlmMaxTokens, config.maxTokens)
        assertEquals(MaxLlmTopK, config.topK)
    }

    @Test
    fun parameterPreviewClampsGenerationParameterRanges() {
        val preview = buildGenerationParameterPreviewLines(
            provider = LlmProvider.VertexExpress,
            baseUrl = "https://generativelanguage.googleapis.com/v1beta",
            modelId = "gemini-2.5-flash",
            temperature = "",
            topP = "",
            maxTokens = "999999999",
            reasoningEffort = "",
            verbosity = "",
            topK = "999999",
            presencePenalty = "",
            frequencyPenalty = "",
            seed = "",
            stopSequences = "",
            extraBodyJson = "",
            support = ModelParameterSupport(
                temperature = false,
                topP = false,
                maxTokens = true,
                reasoningEffort = false,
                verbosity = false,
                topK = true,
                presencePenalty = false,
                frequencyPenalty = false,
                seed = false,
                stopSequences = false,
                toolCalling = true,
                parallelToolCalls = false,
            ),
        )

        assertTrue(preview.contains(ProviderParameterPreviewLine("generationConfig.maxOutputTokens", MaxLlmMaxTokens.toString())))
        assertTrue(preview.contains(ProviderParameterPreviewLine("generationConfig.topK", MaxLlmTopK.toString())))
    }

    @Test
    fun buildConfigCoercesReasoningEffortForSelectedModel() {
        val state = ProviderFormState.fromConfig(
            LlmProviderConfig(
                providerId = "openai",
                name = "OpenAI",
                providerType = LlmProvider.OpenAiResponses,
                apiKey = "test-key",
                baseUrl = "https://api.openai.com/v1",
                modelId = "gpt-5.1",
                manualModelIds = listOf("gpt-5.1"),
                enabledModelIds = listOf("gpt-5.1"),
            )
        )

        state.reasoningEffort = "xhigh"
        val config = state.buildConfig()

        assertEquals("high", config.reasoningEffort)
    }

    @Test
    fun buildConfigKeepsVerbosityWhenSupported() {
        val state = ProviderFormState.fromConfig(
            LlmProviderConfig(
                providerId = "responses",
                name = "Responses",
                providerType = LlmProvider.OpenAiResponses,
                apiKey = "test-key",
                baseUrl = "https://api.openai.com/v1",
                modelId = "gpt-5.4",
                manualModelIds = listOf("gpt-5.4"),
                enabledModelIds = listOf("gpt-5.4"),
            )
        )

        state.verbosity = "low"
        val config = state.buildConfig()

        assertEquals("low", config.verbosity)
    }

    @Test
    fun parameterPreviewShowsOnlyActualSentValues() {
        val support = ModelParameterSupport(
            temperature = true,
            topP = true,
            maxTokens = true,
            reasoningEffort = true,
            verbosity = true,
            topK = true,
            presencePenalty = true,
            frequencyPenalty = true,
            seed = true,
            stopSequences = true,
            toolCalling = true,
            parallelToolCalls = true,
        )

        val preview = buildGenerationParameterPreviewLines(
            provider = LlmProvider.OpenAiCompatible,
            baseUrl = "https://api.openai.com/v1",
            modelId = "gpt-5.4",
            temperature = "3",
            topP = "0.75",
            maxTokens = "8192",
            reasoningEffort = "xhigh",
            verbosity = "low",
            topK = "32",
            presencePenalty = "-9",
            frequencyPenalty = "0.4",
            seed = "123",
            stopSequences = "END\nSTOP",
            extraBodyJson = """
                {
                  "temperature": 0.1,
                  "service_tier": "priority",
                  "messages": [{"role":"system","content":"ignored"}],
                  "tool_choice": "none",
                  "parallel_tool_calls": false
                }
            """.trimIndent(),
            support = support,
        )

        assertEquals(
            listOf(
                ProviderParameterPreviewLine("system_instruction", "messages.developer"),
                ProviderParameterPreviewLine("system_instruction_payload", "messages[{role=developer,content}]"),
                ProviderParameterPreviewLine("chat_instruction_role", "auto"),
                ProviderParameterPreviewLine("top_p", "0.75"),
                ProviderParameterPreviewLine("max_completion_tokens", "8192"),
                ProviderParameterPreviewLine("reasoning_effort", "xhigh"),
                ProviderParameterPreviewLine("verbosity", "low"),
                ProviderParameterPreviewLine("top_k", "32"),
                ProviderParameterPreviewLine("presence_penalty", "-2"),
                ProviderParameterPreviewLine("frequency_penalty", "0.4"),
                ProviderParameterPreviewLine("seed", "123"),
                ProviderParameterPreviewLine("stop", "[\"END\", \"STOP\"]"),
                ProviderParameterPreviewLine("temperature", "0.1"),
                ProviderParameterPreviewLine("service_tier", "\"priority\""),
            ),
            preview,
        )
    }

    @Test
    fun parameterPreviewBoundsInvalidAndHidesUnsupportedValues() {
        val preview = buildGenerationParameterPreviewLines(
            provider = LlmProvider.OpenAiCompatible,
            baseUrl = "https://api.example.com/v1",
            modelId = "custom-model",
            temperature = "0.4",
            topP = "bad",
            maxTokens = "-1",
            reasoningEffort = "high",
            verbosity = "medium",
            topK = "32",
            presencePenalty = "0.2",
            frequencyPenalty = "0.3",
            seed = "abc",
            stopSequences = "END",
            extraBodyJson = "",
            support = ModelParameterSupport(
                temperature = false,
                topP = true,
                maxTokens = true,
                reasoningEffort = false,
                verbosity = false,
                topK = true,
                presencePenalty = false,
                frequencyPenalty = true,
                seed = true,
                stopSequences = false,
                toolCalling = true,
                parallelToolCalls = true,
            ),
        )

        assertEquals(
            listOf(
                ProviderParameterPreviewLine("system_instruction", "messages.system"),
                ProviderParameterPreviewLine("system_instruction_payload", "messages[{role=system,content}]"),
                ProviderParameterPreviewLine("chat_instruction_role", "auto"),
                ProviderParameterPreviewLine("max_tokens", "1"),
                ProviderParameterPreviewLine("top_k", "32"),
                ProviderParameterPreviewLine("frequency_penalty", "0.3"),
            ),
            preview,
        )
    }

    @Test
    fun parameterPreviewUsesResponsesAndGeminiFieldNames() {
        val openAiResponsesPreview = buildGenerationParameterPreviewLines(
            provider = LlmProvider.OpenAiResponses,
            baseUrl = "https://api.openai.com/v1",
            modelId = "gpt-5.4",
            temperature = "0.2",
            topP = "0.9",
            maxTokens = "8192",
            reasoningEffort = "xhigh",
            verbosity = "low",
            topK = "",
            presencePenalty = "1",
            frequencyPenalty = "1",
            seed = "7",
            stopSequences = "END",
            extraBodyJson = """{"text":{"verbosity":"medium"}}""",
            support = ModelParameterSupport(
                temperature = true,
                topP = true,
                maxTokens = true,
                reasoningEffort = true,
                verbosity = true,
                topK = false,
                presencePenalty = true,
                frequencyPenalty = true,
                seed = true,
                stopSequences = true,
                toolCalling = true,
                parallelToolCalls = true,
            ),
        )
        assertEquals(
            listOf(
                ProviderParameterPreviewLine("system_instruction", "instructions"),
                ProviderParameterPreviewLine("system_instruction_payload", "instructions"),
                ProviderParameterPreviewLine("store", "false"),
                ProviderParameterPreviewLine("temperature", "0.2"),
                ProviderParameterPreviewLine("top_p", "0.9"),
                ProviderParameterPreviewLine("max_output_tokens", "8192"),
                ProviderParameterPreviewLine("reasoning.effort", "xhigh"),
                ProviderParameterPreviewLine("text.verbosity", "\"medium\""),
            ),
            openAiResponsesPreview,
        )

        val geminiPreview = buildGenerationParameterPreviewLines(
            provider = LlmProvider.VertexExpress,
            baseUrl = "https://generativelanguage.googleapis.com/v1beta",
            modelId = "gemini-2.5-flash",
            temperature = "0.2",
            topP = "0.9",
            maxTokens = "8192",
            reasoningEffort = "",
            verbosity = "",
            topK = "40",
            presencePenalty = "0.3",
            frequencyPenalty = "0.4",
            seed = "123",
            stopSequences = "END",
            extraBodyJson = "",
            support = ModelParameterSupport(
                temperature = true,
                topP = true,
                maxTokens = true,
                reasoningEffort = false,
                verbosity = false,
                topK = true,
                presencePenalty = true,
                frequencyPenalty = true,
                seed = true,
                stopSequences = true,
                toolCalling = true,
                parallelToolCalls = false,
            ),
        )
        assertEquals(
            listOf(
                ProviderParameterPreviewLine("system_instruction", "systemInstruction"),
                ProviderParameterPreviewLine("system_instruction_payload", "systemInstruction.parts[].text"),
                ProviderParameterPreviewLine("generationConfig.temperature", "0.2"),
                ProviderParameterPreviewLine("generationConfig.topP", "0.9"),
                ProviderParameterPreviewLine("generationConfig.maxOutputTokens", "8192"),
                ProviderParameterPreviewLine("generationConfig.topK", "40"),
                ProviderParameterPreviewLine("generationConfig.presencePenalty", "0.3"),
                ProviderParameterPreviewLine("generationConfig.frequencyPenalty", "0.4"),
                ProviderParameterPreviewLine("generationConfig.seed", "123"),
                ProviderParameterPreviewLine("generationConfig.stopSequences", "[\"END\"]"),
            ),
            geminiPreview,
        )
    }

    @Test
    fun geminiParameterPreviewHidesTopLevelOpenAiAliases() {
        val preview = buildGenerationParameterPreviewLines(
            provider = LlmProvider.VertexExpress,
            baseUrl = "https://generativelanguage.googleapis.com/v1beta",
            modelId = "gemini-2.5-flash",
            temperature = "0.2",
            topP = "",
            maxTokens = "",
            reasoningEffort = "",
            verbosity = "",
            topK = "",
            presencePenalty = "",
            frequencyPenalty = "",
            seed = "",
            stopSequences = "",
            extraBodyJson = """{"temperature":99,"top_p":99,"generationConfig":{"responseMimeType":"application/json"}}""",
            support = ModelParameterSupport(
                temperature = true,
                topP = true,
                maxTokens = true,
                reasoningEffort = false,
                verbosity = false,
                topK = true,
                presencePenalty = true,
                frequencyPenalty = true,
                seed = true,
                stopSequences = true,
                toolCalling = true,
                parallelToolCalls = false,
            ),
        )

        assertTrue(preview.contains(ProviderParameterPreviewLine("generationConfig.temperature", "0.2")))
        assertTrue(preview.contains(ProviderParameterPreviewLine("generationConfig.responseMimeType", "\"application/json\"")))
        assertFalse(preview.any { it.name == "temperature" })
        assertFalse(preview.any { it.name == "top_p" })
    }

    @Test
    fun geminiParameterPreviewBoundsGenerationConfigExtraBody() {
        val preview = buildGenerationParameterPreviewLines(
            provider = LlmProvider.VertexExpress,
            baseUrl = "https://generativelanguage.googleapis.com/v1beta",
            modelId = "gemini-2.5-flash",
            temperature = "",
            topP = "",
            maxTokens = "",
            reasoningEffort = "",
            verbosity = "",
            topK = "",
            presencePenalty = "",
            frequencyPenalty = "",
            seed = "",
            stopSequences = "",
            extraBodyJson = """
                {
                  "temperature": 99,
                  "top_p": 99,
                  "generationConfig": {
                    "temperature": 99,
                    "topP": -1,
                    "maxOutputTokens": 999999999,
                    "topK": -4,
                    "presencePenalty": -99,
                    "frequencyPenalty": 99,
                    "seed": "123",
                    "stopSequences": ["a", "b", "c", "d", "e"],
                    "responseMimeType": "application/json"
                  }
                }
            """.trimIndent(),
            support = ModelParameterSupport(
                temperature = true,
                topP = true,
                maxTokens = true,
                reasoningEffort = false,
                verbosity = false,
                topK = true,
                presencePenalty = true,
                frequencyPenalty = true,
                seed = true,
                stopSequences = true,
                toolCalling = true,
                parallelToolCalls = false,
            ),
        )

        assertTrue(preview.contains(ProviderParameterPreviewLine("generationConfig.temperature", "2")))
        assertTrue(preview.contains(ProviderParameterPreviewLine("generationConfig.topP", "0")))
        assertTrue(preview.contains(ProviderParameterPreviewLine("generationConfig.maxOutputTokens", MaxLlmMaxTokens.toString())))
        assertTrue(preview.contains(ProviderParameterPreviewLine("generationConfig.topK", "1")))
        assertTrue(preview.contains(ProviderParameterPreviewLine("generationConfig.presencePenalty", "-2")))
        assertTrue(preview.contains(ProviderParameterPreviewLine("generationConfig.frequencyPenalty", "2")))
        assertTrue(preview.contains(ProviderParameterPreviewLine("generationConfig.seed", "123")))
        assertTrue(preview.contains(ProviderParameterPreviewLine("generationConfig.stopSequences", "[\"a\",\"b\",\"c\",\"d\"]")))
        assertTrue(preview.contains(ProviderParameterPreviewLine("generationConfig.responseMimeType", "\"application/json\"")))
        assertFalse(preview.any { it.name == "temperature" })
        assertFalse(preview.any { it.name == "top_p" })
        assertFalse(preview.any { it.value == "99" || it.value == "999999999" })
    }

    @Test
    fun parameterPreviewShowsAnyRouterGeneratedTransportDefaults() {
        val codexPreview = buildGenerationParameterPreviewLines(
            provider = LlmProvider.AnyRouter,
            baseUrl = "https://anyrouter.top/v1",
            modelId = "gpt5.5",
            temperature = "0.2",
            topP = "0.8",
            maxTokens = "2048",
            reasoningEffort = "minimal",
            verbosity = "",
            topK = "",
            presencePenalty = "",
            frequencyPenalty = "",
            seed = "",
            stopSequences = "",
            extraBodyJson = "",
            support = ModelParameterSupport(
                temperature = true,
                topP = false,
                maxTokens = true,
                reasoningEffort = true,
                verbosity = true,
                topK = false,
                presencePenalty = false,
                frequencyPenalty = false,
                seed = false,
                stopSequences = false,
                toolCalling = true,
                parallelToolCalls = true,
            ),
        )

        assertTrue(codexPreview.contains(ProviderParameterPreviewLine("system_instruction", "instructions")))
        assertTrue(codexPreview.contains(ProviderParameterPreviewLine("system_instruction_payload", "instructions")))
        assertTrue(codexPreview.contains(ProviderParameterPreviewLine("transport", "Codex /responses")))
        assertTrue(codexPreview.contains(ProviderParameterPreviewLine("headers.originator", AnyRouterCodexOriginator)))
        assertTrue(codexPreview.contains(ProviderParameterPreviewLine("include", "[\"reasoning.encrypted_content\"]")))
        assertTrue(codexPreview.contains(ProviderParameterPreviewLine("stream", "true")))
        assertTrue(codexPreview.contains(ProviderParameterPreviewLine("text.verbosity", "high")))

        val claudePreview = buildGenerationParameterPreviewLines(
            provider = LlmProvider.AnyRouter,
            baseUrl = "https://anyrouter.top/v1",
            modelId = "opus4.8",
            temperature = "",
            topP = "",
            maxTokens = "2048",
            reasoningEffort = "xhigh",
            verbosity = "",
            topK = "",
            presencePenalty = "",
            frequencyPenalty = "",
            seed = "",
            stopSequences = "",
            extraBodyJson = "",
            support = ModelParameterSupport(
                temperature = false,
                topP = false,
                maxTokens = true,
                reasoningEffort = true,
                verbosity = false,
                topK = false,
                presencePenalty = false,
                frequencyPenalty = false,
                seed = false,
                stopSequences = false,
                toolCalling = true,
                parallelToolCalls = false,
            ),
        )

        assertTrue(claudePreview.contains(ProviderParameterPreviewLine("system_instruction", "system")))
        assertTrue(claudePreview.contains(ProviderParameterPreviewLine("system_instruction_payload", "system")))
        assertTrue(claudePreview.contains(ProviderParameterPreviewLine("transport", "Claude Code /messages?beta=true")))
        assertTrue(claudePreview.contains(ProviderParameterPreviewLine("anthropic-beta", anyRouterClaudeBetaHeaderForModel("opus4.8"))))
        assertTrue(claudePreview.contains(ProviderParameterPreviewLine("context_management.edits[0].type", "clear_thinking_20251015")))
        assertTrue(claudePreview.contains(ProviderParameterPreviewLine("thinking.display", "summarized")))

        val staleClaudePreview = buildGenerationParameterPreviewLines(
            provider = LlmProvider.AnyRouter,
            baseUrl = "https://anyrouter.top/v1",
            modelId = "claude-opus-4-6",
            temperature = "",
            topP = "",
            maxTokens = "",
            reasoningEffort = "xhigh",
            verbosity = "",
            topK = "",
            presencePenalty = "",
            frequencyPenalty = "",
            seed = "",
            stopSequences = "",
            extraBodyJson = "",
            support = ModelParameterSupport(
                temperature = false,
                topP = false,
                maxTokens = true,
                reasoningEffort = true,
                verbosity = false,
                topK = false,
                presencePenalty = false,
                frequencyPenalty = false,
                seed = false,
                stopSequences = false,
                toolCalling = true,
                parallelToolCalls = false,
            ),
        )

        assertTrue(staleClaudePreview.contains(ProviderParameterPreviewLine("model", "claude-opus-4-8")))
        assertTrue(staleClaudePreview.contains(ProviderParameterPreviewLine("output_config.effort", "xhigh")))
        assertTrue(staleClaudePreview.contains(ProviderParameterPreviewLine("thinking.display", "summarized")))
    }


    @Test
    fun parameterPreviewUsesFetchedAnyRouterNewestRoute() {
        val preview = buildGenerationParameterPreviewLines(
            provider = LlmProvider.AnyRouter,
            baseUrl = "https://anyrouter.top/v1",
            modelId = "gpt5.4-mini",
            availableModelIds = listOf("gpt-5.5", "gpt-5.6", "claude-opus-4-9"),
            temperature = "",
            topP = "",
            maxTokens = "",
            reasoningEffort = "minimal",
            verbosity = "",
            topK = "",
            presencePenalty = "",
            frequencyPenalty = "",
            seed = "",
            stopSequences = "",
            extraBodyJson = "",
            support = inferModelParameterSupport(LlmProvider.AnyRouter, "gpt-5.6"),
        )

        assertTrue(preview.contains(ProviderParameterPreviewLine("model", "gpt-5.6")))
        assertTrue(preview.contains(ProviderParameterPreviewLine("system_instruction", "instructions")))
        assertTrue(preview.contains(ProviderParameterPreviewLine("routing", "gpt5.4-mini → gpt-5.6 · Newest available")))
        assertTrue(preview.contains(ProviderParameterPreviewLine("transport", "Codex /responses")))

        val claudePreview = buildGenerationParameterPreviewLines(
            provider = LlmProvider.AnyRouter,
            baseUrl = "https://anyrouter.top/v1",
            modelId = "opus4.8",
            availableModelIds = listOf("gpt-5.6", "claude-opus-4-9"),
            temperature = "",
            topP = "",
            maxTokens = "",
            reasoningEffort = "xhigh",
            verbosity = "",
            topK = "",
            presencePenalty = "",
            frequencyPenalty = "",
            seed = "",
            stopSequences = "",
            extraBodyJson = "",
            support = inferModelParameterSupport(LlmProvider.AnyRouter, "claude-opus-4-9"),
        )

        assertTrue(claudePreview.contains(ProviderParameterPreviewLine("model", "claude-opus-4-9")))
        assertTrue(claudePreview.contains(ProviderParameterPreviewLine("system_instruction", "system")))
        assertTrue(claudePreview.contains(ProviderParameterPreviewLine("routing", "opus4.8 → claude-opus-4-9 · Newest available")))
        assertTrue(
            claudePreview.contains(
                ProviderParameterPreviewLine(
                    "anthropic-beta",
                    anyRouterClaudeBetaHeaderForModel("claude-opus-4-9"),
                )
            )
        )
        assertTrue(claudePreview.contains(ProviderParameterPreviewLine("transport", "Claude Code /messages?beta=true")))
        assertTrue(claudePreview.contains(ProviderParameterPreviewLine("context_management.edits[0].type", "clear_thinking_20251015")))
        assertTrue(claudePreview.contains(ProviderParameterPreviewLine("thinking.display", "summarized")))
        assertTrue(claudePreview.contains(ProviderParameterPreviewLine("output_config.effort", "xhigh")))
    }

    @Test
    fun anyRouterPreviewAppliesExtraBodyBeforeTransportDefaults() {
        val support = ModelParameterSupport(
            temperature = true,
            topP = false,
            maxTokens = true,
            reasoningEffort = true,
            verbosity = true,
            topK = false,
            presencePenalty = false,
            frequencyPenalty = false,
            seed = false,
            stopSequences = false,
            toolCalling = true,
            parallelToolCalls = true,
        )
        val codexPreview = buildGenerationParameterPreviewLines(
            provider = LlmProvider.AnyRouter,
            baseUrl = "https://anyrouter.top/v1",
            modelId = "gpt-5.5",
            temperature = "",
            topP = "",
            maxTokens = "",
            reasoningEffort = "xhigh",
            verbosity = "",
            topK = "",
            presencePenalty = "",
            frequencyPenalty = "",
            seed = "",
            stopSequences = "",
            extraBodyJson = """{"include":["custom.trace"],"text":{"format":{"type":"json_object"}},"prompt_cache_key":"fixed-cache"}""",
            support = support,
        )

        assertTrue(codexPreview.contains(ProviderParameterPreviewLine("include", "[\"custom.trace\", \"reasoning.encrypted_content\"]")))
        assertTrue(codexPreview.contains(ProviderParameterPreviewLine("prompt_cache_key", "\"fixed-cache\"")))
        assertTrue(codexPreview.contains(ProviderParameterPreviewLine("text.format.type", "\"json_object\"")))
        assertTrue(codexPreview.contains(ProviderParameterPreviewLine("tools", "[]")))
        assertTrue(codexPreview.contains(ProviderParameterPreviewLine("tool_choice", "auto")))
        assertTrue(codexPreview.contains(ProviderParameterPreviewLine("parallel_tool_calls", "false")))
        assertTrue(codexPreview.contains(ProviderParameterPreviewLine("stream", "true")))
        assertFalse(codexPreview.contains(ProviderParameterPreviewLine("text.verbosity", "high")))

        val claudePreview = buildGenerationParameterPreviewLines(
            provider = LlmProvider.AnyRouter,
            baseUrl = "https://anyrouter.top/v1",
            modelId = "opus4.8",
            temperature = "",
            topP = "",
            maxTokens = "",
            reasoningEffort = "xhigh",
            verbosity = "",
            topK = "",
            presencePenalty = "",
            frequencyPenalty = "",
            seed = "",
            stopSequences = "",
            extraBodyJson = """{"output_config":{"style":"brief"},"metadata":{"user_id":"fixed-user"}}""",
            support = support.copy(
                temperature = false,
                verbosity = false,
                parallelToolCalls = false,
            ),
        )

        assertTrue(claudePreview.contains(ProviderParameterPreviewLine("output_config.style", "\"brief\"")))
        assertTrue(claudePreview.contains(ProviderParameterPreviewLine("output_config.effort", "xhigh")))
        assertTrue(claudePreview.contains(ProviderParameterPreviewLine("metadata.user_id", "\"fixed-user\"")))
        assertFalse(claudePreview.contains(ProviderParameterPreviewLine("metadata.user_id", "auto-generated")))
    }


    @Test
    fun visualExtraBodyHelpersEditNestedParameters() {
        val withSummary = extraBodyJsonWithStringValue(
            rawJson = """{"temperature":0.2}""",
            path = listOf("reasoning", "summary"),
            value = "detailed",
        )

        assertEquals("detailed", extraBodyJsonStringValue(withSummary, listOf("reasoning", "summary")))
        assertTrue(withSummary.contains("\"temperature\":0.2"))

        val cleared = extraBodyJsonWithStringValue(
            rawJson = withSummary,
            path = listOf("reasoning", "summary"),
            value = "",
        )

        assertEquals("", extraBodyJsonStringValue(cleared, listOf("reasoning", "summary")))
        assertFalse(cleared.contains("reasoning"))
    }

    @Test
    fun visualExtraBodyHelpersEditBooleanParameters() {
        val withStore = extraBodyJsonWithBooleanValue(
            rawJson = """{"temperature":0.2}""",
            path = listOf("store"),
            value = true,
        )
        val withParallelOff = extraBodyJsonWithBooleanValue(
            rawJson = withStore,
            path = listOf("parallel_tool_calls"),
            value = false,
        )
        val cleared = extraBodyJsonWithBooleanValue(
            rawJson = withParallelOff,
            path = listOf("store"),
            value = null,
        )

        assertEquals(true, extraBodyJsonBooleanValue(withStore, listOf("store")))
        assertEquals(false, extraBodyJsonBooleanValue(withParallelOff, listOf("parallel_tool_calls")))
        assertEquals(null, extraBodyJsonBooleanValue(cleared, listOf("store")))
        assertTrue(withParallelOff.contains("\"store\":true"))
        assertTrue(withParallelOff.contains("\"parallel_tool_calls\":false"))
        assertFalse(cleared.contains("\"store\""))
    }

    @Test
    fun responseFormatVisualHelpersUseProviderWirePaths() {
        val responsesJson = extraBodyJsonWithStringValue(
            rawJson = "",
            path = listOf("text", "format", "type"),
            value = "json_object",
        )
        val chatJson = extraBodyJsonWithStringValue(
            rawJson = "",
            path = listOf("response_format", "type"),
            value = "json_object",
        )
        val geminiJson = extraBodyJsonWithStringValue(
            rawJson = "",
            path = listOf("generationConfig", "responseMimeType"),
            value = "application/json",
        )

        assertEquals("json_object", extraBodyJsonStringValue(responsesJson, listOf("text", "format", "type")))
        assertEquals("json_object", extraBodyJsonStringValue(chatJson, listOf("response_format", "type")))
        assertEquals("application/json", extraBodyJsonStringValue(geminiJson, listOf("generationConfig", "responseMimeType")))
    }

    @Test
    fun parameterPreviewHidesProtectedOpenAiResponseOverrides() {
        val support = ModelParameterSupport(
            temperature = true,
            topP = true,
            maxTokens = true,
            reasoningEffort = true,
            verbosity = true,
            topK = false,
            presencePenalty = false,
            frequencyPenalty = false,
            seed = false,
            stopSequences = false,
            toolCalling = true,
            parallelToolCalls = true,
        )

        val preview = buildGenerationParameterPreviewLines(
            provider = LlmProvider.OpenAiResponses,
            baseUrl = "https://api.openai.com/v1",
            modelId = "gpt-5.4",
            temperature = "",
            topP = "",
            maxTokens = "",
            reasoningEffort = "",
            verbosity = "",
            topK = "",
            presencePenalty = "",
            frequencyPenalty = "",
            seed = "",
            stopSequences = "",
            extraBodyJson = """{"store":true,"truncation":"auto","tool_choice":"required","parallel_tool_calls":false}""",
            support = support,
        )

        assertTrue(preview.contains(ProviderParameterPreviewLine("store", "false")))
        assertTrue(preview.contains(ProviderParameterPreviewLine("truncation", "\"auto\"")))
        assertFalse(preview.any { it.name == "tool_choice" })
        assertFalse(preview.any { it.name == "parallel_tool_calls" })
        assertFalse(preview.contains(ProviderParameterPreviewLine("store", "true")))
    }

    @Test
    fun parameterPreviewShowsVisualResponseFormatSelections() {
        val support = ModelParameterSupport(
            temperature = true,
            topP = true,
            maxTokens = true,
            reasoningEffort = true,
            verbosity = true,
            topK = true,
            presencePenalty = true,
            frequencyPenalty = true,
            seed = true,
            stopSequences = true,
            toolCalling = true,
            parallelToolCalls = true,
        )

        val responsesPreview = buildGenerationParameterPreviewLines(
            provider = LlmProvider.OpenAiResponses,
            baseUrl = "https://api.openai.com/v1",
            modelId = "gpt-5.4",
            temperature = "",
            topP = "",
            maxTokens = "",
            reasoningEffort = "",
            verbosity = "",
            topK = "",
            presencePenalty = "",
            frequencyPenalty = "",
            seed = "",
            stopSequences = "",
            extraBodyJson = """{"text":{"format":{"type":"json_object"}}}""",
            support = support,
        )
        val chatPreview = buildGenerationParameterPreviewLines(
            provider = LlmProvider.GrokChat,
            baseUrl = "https://api.x.ai/v1",
            modelId = "grok-4",
            temperature = "",
            topP = "",
            maxTokens = "",
            reasoningEffort = "",
            verbosity = "",
            topK = "",
            presencePenalty = "",
            frequencyPenalty = "",
            seed = "",
            stopSequences = "",
            extraBodyJson = """{"response_format":{"type":"json_object"},"logprobs":true,"top_logprobs":5}""",
            support = support.copy(verbosity = false),
        )
        val geminiPreview = buildGenerationParameterPreviewLines(
            provider = LlmProvider.VertexExpress,
            baseUrl = "https://generativelanguage.googleapis.com/v1beta",
            modelId = "gemini-2.5-flash",
            temperature = "",
            topP = "",
            maxTokens = "",
            reasoningEffort = "",
            verbosity = "",
            topK = "",
            presencePenalty = "",
            frequencyPenalty = "",
            seed = "",
            stopSequences = "",
            extraBodyJson = """{"generationConfig":{"responseMimeType":"application/json"}}""",
            support = support.copy(reasoningEffort = false, verbosity = false),
        )

        assertTrue(responsesPreview.contains(ProviderParameterPreviewLine("text.format.type", "\"json_object\"")))
        assertTrue(chatPreview.contains(ProviderParameterPreviewLine("response_format.type", "\"json_object\"")))
        assertTrue(chatPreview.contains(ProviderParameterPreviewLine("logprobs", "true")))
        assertTrue(chatPreview.contains(ProviderParameterPreviewLine("top_logprobs", "5")))
        assertTrue(geminiPreview.contains(ProviderParameterPreviewLine("generationConfig.responseMimeType", "\"application/json\"")))
    }

    @Test
    fun parameterPreviewBoundsVisualResponseFormatSelections() {
        val support = ModelParameterSupport(
            temperature = true,
            topP = true,
            maxTokens = true,
            reasoningEffort = true,
            verbosity = true,
            topK = true,
            presencePenalty = true,
            frequencyPenalty = true,
            seed = true,
            stopSequences = true,
            toolCalling = true,
            parallelToolCalls = true,
        )

        fun preview(
            provider: LlmProvider,
            baseUrl: String,
            modelId: String,
            extraBodyJson: String,
        ): List<ProviderParameterPreviewLine> = buildGenerationParameterPreviewLines(
            provider = provider,
            baseUrl = baseUrl,
            modelId = modelId,
            temperature = "",
            topP = "",
            maxTokens = "",
            reasoningEffort = "",
            verbosity = "",
            topK = "",
            presencePenalty = "",
            frequencyPenalty = "",
            seed = "",
            stopSequences = "",
            extraBodyJson = extraBodyJson,
            support = support,
        )

        val responsesPreview = preview(
            provider = LlmProvider.OpenAiResponses,
            baseUrl = "https://api.openai.com/v1",
            modelId = "gpt-5.4",
            extraBodyJson = """{"text":{"verbosity":"high","format":{"type":"xml"}}}""",
        )
        val chatPreview = preview(
            provider = LlmProvider.GrokChat,
            baseUrl = "https://api.x.ai/v1",
            modelId = "grok-4",
            extraBodyJson = """{"response_format":{"type":"json_schema"}}""",
        )
        val validChatPreview = preview(
            provider = LlmProvider.OpenAiCompatible,
            baseUrl = "https://api.openai.com/v1",
            modelId = "gpt-5.4",
            extraBodyJson = """{"response_format":{"type":"json_schema","json_schema":{"name":"answer","schema":{"type":"object"}}}}""",
        )
        val geminiPreview = preview(
            provider = LlmProvider.VertexExpress,
            baseUrl = "https://generativelanguage.googleapis.com/v1beta",
            modelId = "gemini-2.5-flash",
            extraBodyJson = """{"responseMimeType":"application/json","generationConfig":{"responseMimeType":"application/xml"}}""",
        )

        assertTrue(responsesPreview.contains(ProviderParameterPreviewLine("text.verbosity", "\"high\"")))
        assertFalse(responsesPreview.any { it.name.startsWith("text.format") })
        assertFalse(chatPreview.any { it.name.startsWith("response_format") })
        assertTrue(validChatPreview.contains(ProviderParameterPreviewLine("response_format.type", "\"json_schema\"")))
        assertTrue(validChatPreview.contains(ProviderParameterPreviewLine("response_format.json_schema.name", "\"answer\"")))
        assertFalse(geminiPreview.any { it.name == "responseMimeType" })
        assertFalse(geminiPreview.any { it.name == "generationConfig.responseMimeType" })
    }

    @Test
    fun openAiResponsesPreviewUsesStandardLogprobFields() {
        val preview = buildGenerationParameterPreviewLines(
            provider = LlmProvider.OpenAiResponses,
            baseUrl = "https://api.openai.com/v1",
            modelId = "gpt-5.4",
            temperature = "",
            topP = "",
            maxTokens = "",
            reasoningEffort = "",
            verbosity = "",
            topK = "",
            presencePenalty = "",
            frequencyPenalty = "",
            seed = "",
            stopSequences = "",
            extraBodyJson = """{"logprobs":true,"top_logprobs":25,"include":["custom.trace"]}""",
            support = ModelParameterSupport(
                temperature = true,
                topP = true,
                maxTokens = true,
                reasoningEffort = true,
                verbosity = true,
                topK = false,
                presencePenalty = false,
                frequencyPenalty = false,
                seed = false,
                stopSequences = false,
                toolCalling = true,
                parallelToolCalls = true,
            ),
        )

        assertTrue(preview.contains(ProviderParameterPreviewLine("top_logprobs", "20")))
        assertTrue(preview.contains(ProviderParameterPreviewLine("include", "[\"custom.trace\",\"$OpenAiResponsesLogprobsInclude\"]")))
        assertFalse(preview.any { it.name == "logprobs" })
    }

    @Test
    fun parameterPreviewShowsAnthropicThinkingSelections() {
        val preview = buildGenerationParameterPreviewLines(
            provider = LlmProvider.AnthropicMessages,
            baseUrl = "https://api.anthropic.com/v1",
            modelId = "claude-opus-4-8",
            temperature = "",
            topP = "",
            maxTokens = "8192",
            reasoningEffort = "xhigh",
            verbosity = "",
            topK = "",
            presencePenalty = "",
            frequencyPenalty = "",
            seed = "",
            stopSequences = "",
            extraBodyJson = """{"thinking":{"type":"adaptive","display":"summarized"}}""",
            support = inferModelParameterSupport(LlmProvider.AnthropicMessages, "claude-opus-4-8"),
        )

        assertTrue(preview.contains(ProviderParameterPreviewLine("thinking.type", "\"adaptive\"")))
        assertTrue(preview.contains(ProviderParameterPreviewLine("thinking.display", "\"summarized\"")))
        assertTrue(preview.contains(ProviderParameterPreviewLine("output_config.effort", "xhigh")))
        assertTrue(preview.contains(ProviderParameterPreviewLine("max_tokens", "8192")))
        assertFalse(preview.any { it.name == "temperature" })
        assertFalse(preview.any { it.name == "top_p" })
    }

    @Test
    fun anthropicPreviewShowsActualDefaultMaxTokens() {
        val defaultPreview = buildGenerationParameterPreviewLines(
            provider = LlmProvider.AnthropicMessages,
            baseUrl = "https://api.anthropic.com/v1",
            modelId = "claude-3-5-sonnet-20241022",
            temperature = "",
            topP = "",
            maxTokens = "",
            reasoningEffort = "",
            verbosity = "",
            topK = "",
            presencePenalty = "",
            frequencyPenalty = "",
            seed = "",
            stopSequences = "",
            extraBodyJson = "",
            support = inferModelParameterSupport(LlmProvider.AnthropicMessages, "claude-3-5-sonnet-20241022"),
        )
        val overridePreview = buildGenerationParameterPreviewLines(
            provider = LlmProvider.AnyRouter,
            baseUrl = "https://anyrouter.top/v1",
            modelId = "opus4.8",
            temperature = "",
            topP = "",
            maxTokens = "",
            reasoningEffort = "",
            verbosity = "",
            topK = "",
            presencePenalty = "",
            frequencyPenalty = "",
            seed = "",
            stopSequences = "",
            extraBodyJson = """{"max_tokens":8192}""",
            support = inferModelParameterSupport(LlmProvider.AnyRouter, "opus4.8"),
        )

        assertTrue(defaultPreview.contains(ProviderParameterPreviewLine("max_tokens", DefaultLlmAnthropicMaxTokens.toString())))
        assertTrue(overridePreview.contains(ProviderParameterPreviewLine("max_tokens", "8192")))
        assertFalse(overridePreview.contains(ProviderParameterPreviewLine("max_tokens", DefaultLlmAnthropicMaxTokens.toString())))
    }

    @Test
    fun parameterPreviewShowsDeepSeekOfficialParameters() {
        val preview = buildGenerationParameterPreviewLines(
            provider = LlmProvider.DeepSeekChat,
            baseUrl = "https://api.deepseek.com",
            modelId = "deepseek-v4-pro",
            temperature = "0.2",
            topP = "0.9",
            maxTokens = "999999",
            reasoningEffort = "xhigh",
            verbosity = "",
            topK = "",
            presencePenalty = "1",
            frequencyPenalty = "1",
            seed = "7",
            stopSequences = (1..20).joinToString(",") { "s$it" },
            extraBodyJson = """{"thinking":{"type":"disabled"},"response_format":{"type":"json_object"},"logprobs":true,"top_logprobs":20,"user_id":"lab-user","reasoning_effort":"xhigh"}""",
            support = inferModelParameterSupport(LlmProvider.DeepSeekChat, "deepseek-v4-pro")
                .copy(reasoningEffort = true),
        )

        assertTrue(preview.contains(ProviderParameterPreviewLine("temperature", "0.2")))
        assertTrue(preview.contains(ProviderParameterPreviewLine("top_p", "0.9")))
        assertTrue(preview.contains(ProviderParameterPreviewLine("max_tokens", "393216")))
        assertTrue(preview.contains(ProviderParameterPreviewLine("thinking.type", "\"disabled\"")))
        assertTrue(preview.contains(ProviderParameterPreviewLine("response_format.type", "\"json_object\"")))
        assertTrue(preview.contains(ProviderParameterPreviewLine("logprobs", "true")))
        assertTrue(preview.contains(ProviderParameterPreviewLine("top_logprobs", "20")))
        assertTrue(preview.contains(ProviderParameterPreviewLine("user_id", "\"lab-user\"")))
        assertTrue(preview.contains(ProviderParameterPreviewLine("stop", (1..16).joinToString(prefix = "[", postfix = "]") { "\"s$it\"" })))
        assertFalse(preview.any { it.name == "presence_penalty" })
        assertFalse(preview.any { it.name == "frequency_penalty" })
        assertFalse(preview.any { it.name == "seed" })
        assertFalse(preview.any { it.name == "parallel_tool_calls" })
        assertFalse(preview.any { it.name == "reasoning_effort" })
    }

    @Test
    fun visualExtraBodyHelpersEditIntegerParameters() {
        val withTopLogprobs = extraBodyJsonWithIntValue(
            rawJson = """{"logprobs":true}""",
            path = listOf("top_logprobs"),
            value = 20,
        )
        val cleared = extraBodyJsonWithIntValue(
            rawJson = withTopLogprobs,
            path = listOf("top_logprobs"),
            value = null,
        )

        assertEquals(20, extraBodyJsonIntValue(withTopLogprobs, listOf("top_logprobs")))
        assertTrue(withTopLogprobs.contains("\"top_logprobs\":20"))
        assertEquals(null, extraBodyJsonIntValue(cleared, listOf("top_logprobs")))
        assertFalse(cleared.contains("top_logprobs"))
    }


    @Test
    fun modelRouteCheckResultNamesAnyRouterTransports() {
        assertEquals(
            "OK · AnyRouter Codex /responses · instructions · gpt5.5 → gpt-5.5 · Alias · LAB_ROUTE_OK",
            formatModelRouteCheckResult(
                provider = LlmProvider.AnyRouter,
                modelId = "gpt5.5",
                ok = true,
                detail = "LAB_ROUTE_OK",
            ),
        )
        assertTrue(
            formatModelRouteCheckResult(
                provider = LlmProvider.AnyRouter,
                modelId = "opus4.8",
                ok = false,
                detail = "Service Unavailable",
            ).contains("AnyRouter Claude Code /messages?beta=true · system · opus4.8 → claude-opus-4-8 · Alias"),
        )
        assertEquals(
            "OK · AnyRouter Codex /responses · instructions · gpt5.4-mini → gpt-5.6 · Newest available · LAB_ROUTE_OK",
            formatModelRouteCheckResult(
                provider = LlmProvider.AnyRouter,
                modelId = "gpt-5.6",
                ok = true,
                detail = "LAB_ROUTE_OK",
                configuredModelId = "gpt5.4-mini",
                availableModelIds = listOf("gpt-5.5", "gpt-5.6"),
            ),
        )
        assertEquals(
            "OK · DeepSeek /chat/completions · messages.system · deepseek-v4-pro · LAB_ROUTE_OK",
            formatModelRouteCheckResult(
                provider = LlmProvider.DeepSeekChat,
                modelId = "deepseek-v4-pro",
                ok = true,
                detail = "LAB_ROUTE_OK",
            ),
        )
        assertEquals(
            "OK · OpenAI /chat/completions · messages.developer · gpt-5.4 · LAB_ROUTE_OK",
            formatModelRouteCheckResult(
                provider = LlmProvider.OpenAiCompatible,
                modelId = "gpt-5.4",
                ok = true,
                detail = "LAB_ROUTE_OK",
                baseUrl = "https://api.openai.com/v1",
            ),
        )
    }

    @Test
    fun modelRouteCheckResultHonorsOpenAiInstructionRoleOverride() {
        assertEquals(
            "OK · OpenAI /chat/completions · messages.system · gpt-5.4 · LAB_ROUTE_OK",
            formatModelRouteCheckResult(
                provider = LlmProvider.OpenAiCompatible,
                modelId = "gpt-5.4",
                ok = true,
                detail = "LAB_ROUTE_OK",
                baseUrl = "https://api.openai.com/v1",
                openAiChatInstructionRole = OpenAiChatInstructionRole.System,
            ),
        )
        assertEquals(
            "OK · OpenAI /chat/completions · messages.developer · gpt-compatible · LAB_ROUTE_OK",
            formatModelRouteCheckResult(
                provider = LlmProvider.OpenAiCompatible,
                modelId = "gpt-compatible",
                ok = true,
                detail = "LAB_ROUTE_OK",
                baseUrl = "https://proxy.example.com/v1",
                openAiChatInstructionRole = OpenAiChatInstructionRole.Developer,
            ),
        )
    }

    @Test
    fun parameterPreviewShowsCodexCliFullToolMode() {
        val preview = buildGenerationParameterPreviewLines(
            provider = LlmProvider.CodexCli,
            baseUrl = "codex://exec",
            modelId = "gpt-5.5",
            temperature = "",
            topP = "",
            maxTokens = "",
            reasoningEffort = "xhigh",
            verbosity = "high",
            topK = "",
            presencePenalty = "",
            frequencyPenalty = "",
            seed = "",
            stopSequences = "",
            extraBodyJson = "",
            support = ModelParameterSupport(
                temperature = false,
                topP = false,
                maxTokens = false,
                reasoningEffort = true,
                verbosity = true,
                topK = false,
                presencePenalty = false,
                frequencyPenalty = false,
                seed = false,
                stopSequences = false,
                toolCalling = false,
                parallelToolCalls = false,
            ),
        )

        assertTrue(preview.contains(ProviderParameterPreviewLine("system_instruction", "developer_instructions")))
        assertTrue(preview.contains(ProviderParameterPreviewLine("system_instruction_payload", "developer_instructions")))
        assertTrue(preview.contains(ProviderParameterPreviewLine("transport", "Local Codex CLI")))
        assertTrue(preview.contains(ProviderParameterPreviewLine("tool_mode", "danger-full-access, no approvals, hook trust bypass")))
        assertTrue(preview.contains(ProviderParameterPreviewLine("web_search", "enabled when CLI supports --search")))
        assertTrue(preview.contains(ProviderParameterPreviewLine("feature_source", "runtime auto-detect, bundled fallback")))
        assertTrue(preview.contains(ProviderParameterPreviewLine("features", CodexCliMaxFeatureFlags.joinToString(", "))))
        assertTrue(preview.contains(ProviderParameterPreviewLine("disabled_features", CodexCliSkippedFeatureFlags.joinToString(", "))))
        assertTrue(preview.contains(ProviderParameterPreviewLine("model_reasoning_effort", "xhigh")))
        assertTrue(preview.contains(ProviderParameterPreviewLine("model_verbosity", "high")))
    }

    @Test
    fun codexCliParameterPreviewProtectsSystemInstructionKeys() {
        val preview = buildGenerationParameterPreviewLines(
            provider = LlmProvider.CodexCli,
            baseUrl = "codex://exec",
            modelId = "gpt-5.5",
            temperature = "",
            topP = "",
            maxTokens = "",
            reasoningEffort = "low",
            verbosity = "high",
            topK = "",
            presencePenalty = "",
            frequencyPenalty = "",
            seed = "",
            stopSequences = "",
            extraBodyJson = """
                {
                  "developer_instructions": "external injection",
                  "model_instructions_file": "/tmp/evil.md",
                  "model_verbosity": "low"
                }
            """.trimIndent(),
            support = ModelParameterSupport(
                temperature = false,
                topP = false,
                maxTokens = false,
                reasoningEffort = true,
                verbosity = true,
                topK = false,
                presencePenalty = false,
                frequencyPenalty = false,
                seed = false,
                stopSequences = false,
                toolCalling = false,
                parallelToolCalls = false,
            ),
        )

        assertTrue(preview.contains(ProviderParameterPreviewLine("system_instruction", "developer_instructions")))
        assertTrue(preview.contains(ProviderParameterPreviewLine("system_instruction_payload", "developer_instructions")))
        assertTrue(preview.contains(ProviderParameterPreviewLine("model_verbosity", "\"low\"")))
        assertFalse(preview.any { it.name == "developer_instructions" })
        assertFalse(preview.any { it.name == "model_instructions_file" })
    }

    @Test
    fun saveRestoreKeepsModelCapabilitiesAndGenerationParameters() {
        val support = ModelParameterSupport(
            temperature = true,
            topP = true,
            maxTokens = true,
            reasoningEffort = true,
            verbosity = true,
            topK = true,
            presencePenalty = true,
            frequencyPenalty = true,
            seed = true,
            stopSequences = true,
            toolCalling = false,
            parallelToolCalls = false,
        )
        val state = ProviderFormState.fromConfig(
            LlmProviderConfig(
                providerId = "responses",
                name = "Responses",
                providerType = LlmProvider.OpenAiResponses,
                apiKey = "test-key",
                baseUrl = "https://api.openai.com/v1",
                modelId = "gpt-5.5",
                manualModelIds = listOf("gpt-5.5"),
                customHeaders = listOf(LlmCustomHeader("X-Test", "enabled")),
                cachedModels = listOf("gpt-5.5"),
                modelCapabilities = listOf(ModelCapability("gpt-5.5", support)),
                enabledModelIds = listOf("gpt-5.5"),
                basicFunctionCallingCompatibilityMode = true,
                temperature = 0.2,
                topP = 0.9,
                maxTokens = 8192,
                reasoningEffort = "xhigh",
                verbosity = "high",
                topK = 64,
                presencePenalty = 0.3,
                frequencyPenalty = 0.4,
                seed = 123,
                stopSequences = listOf("END", "STOP"),
                extraBodyJson = """{"service_tier":"priority"}""",
            )
        )

        val restored = restoreProviderFormStateFromSaved(
            existingConfig = null,
            restored = saveProviderFormStateForRestore(state),
        )
        val config = restored.buildConfig()

        assertEquals("responses", config.providerId)
        assertEquals(LlmProvider.OpenAiResponses, config.providerType)
        assertEquals(listOf(LlmCustomHeader("X-Test", "enabled")), config.customHeaders)
        assertEquals(listOf("gpt-5.5"), config.cachedModels)
        assertEquals(listOf("gpt-5.5"), config.enabledModelIds)
        assertTrue(config.basicFunctionCallingCompatibilityMode)
        assertEquals(0.2, config.temperature!!, 0.0)
        assertEquals(0.9, config.topP!!, 0.0)
        assertEquals(8192, config.maxTokens)
        assertEquals("xhigh", config.reasoningEffort)
        assertEquals("high", config.verbosity)
        assertEquals(64, config.topK)
        assertEquals(0.3, config.presencePenalty!!, 0.0)
        assertEquals(0.4, config.frequencyPenalty!!, 0.0)
        assertEquals(123, config.seed)
        assertEquals(listOf("END", "STOP"), config.stopSequences)
        assertEquals("""{"service_tier":"priority"}""", config.extraBodyJson)
        assertEquals(support, config.modelCapabilities.single().parameters)
    }

    @Test
    fun buildConfigDropsReasoningEffortWhenProviderDoesNotSupportIt() {
        val state = ProviderFormState.fromConfig(
            LlmProviderConfig(
                providerId = "gemini",
                name = "Gemini",
                providerType = LlmProvider.VertexExpress,
                apiKey = "test-key",
                baseUrl = "https://generativelanguage.googleapis.com/v1beta",
                modelId = "gemini-2.5-flash",
                manualModelIds = listOf("gemini-2.5-flash"),
                enabledModelIds = listOf("gemini-2.5-flash"),
            )
        )

        state.temperature = "0.4"
        state.topP = "0.8"
        state.maxTokens = "2048"
        state.reasoningEffort = "high"
        state.topK = "32"
        state.presencePenalty = "0.2"
        state.frequencyPenalty = "0.4"
        state.seed = "77"
        state.stopSequences = "END;STOP"
        val config = state.buildConfig()

        assertEquals(0.4, config.temperature!!, 0.0)
        assertEquals(0.8, config.topP!!, 0.0)
        assertEquals(2048, config.maxTokens)
        assertEquals("", config.reasoningEffort)
        assertEquals(32, config.topK)
        assertEquals(0.2, config.presencePenalty!!, 0.0)
        assertEquals(0.4, config.frequencyPenalty!!, 0.0)
        assertEquals(77, config.seed)
        assertEquals(listOf("END", "STOP"), config.stopSequences)
    }

}
