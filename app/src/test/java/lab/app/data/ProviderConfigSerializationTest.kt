package lab.app.data

import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderConfigSerializationTest {
    @Test
    fun defaultSettingsUseMaxNonRestrictedPerformance() {
        val settings = AppSettings()
        val config = LlmProviderConfig(
            providerId = "max",
            name = "Max",
            providerType = LlmProvider.OpenAiResponses,
            apiKey = "test-key",
            baseUrl = "https://api.openai.com/v1",
            modelId = "gpt-5.5",
        )

        assertEquals(3600, settings.llmInactivityReconnectTimeoutSeconds)
        assertFalse(settings.basicFunctionCallingCompatibilityMode)
        assertTrue(settings.keepTasksRunningInBackground)
        assertTrue(settings.notifyOnTaskCompletion)
        assertTrue(settings.agentModeAuthorizationEnabled)
        assertEquals(DefaultReasoningEffort, settings.reasoningEffort)
        assertEquals(DefaultVerbosity, settings.verbosity)
        assertEquals(DefaultReasoningEffort, config.reasoningEffort)
        assertEquals(DefaultVerbosity, config.verbosity)
        assertTrue(settings.supportsParallelToolCalls())
    }


    @Test
    fun providerDefaultModelsExposePrimaryRoutesWithoutFetch() {
        assertEquals(listOf("gpt-5.5", "claude-opus-4-8"), defaultModelIdsForProvider(LlmProvider.AnyRouter))
        assertEquals(
            listOf("deepseek-v4-pro", "deepseek-v4-flash", "deepseek-reasoner", "deepseek-chat"),
            defaultModelIdsForProvider(LlmProvider.DeepSeekChat),
        )
    }

    @Test
    fun providerConfigJsonWritesExtraBodyOnce() {
        val raw = serializeProviderConfigs(
            listOf(
                LlmProviderConfig(
                    providerId = "openai",
                    name = "OpenAI",
                    providerType = LlmProvider.OpenAiCompatible,
                    apiKey = "test-key",
                    baseUrl = "https://api.openai.com/v1",
                    modelId = "gpt-5.5",
                    extraBodyJson = "{\"service_tier\":\"priority\"}",
                )
            )
        )

        assertEquals(1, Regex("\"extraBodyJson\"").findAll(raw).count())
    }

    @Test
    fun defaultSystemPromptIsEmptyWithoutPromptInjection() {
        val settings = AppSettings()

        assertEquals("", settings.systemPrompt)
        assertFalse(settings.systemPrompt.contains("交付前"))
        assertFalse(settings.systemPrompt.contains("{{current_datetime}}"))
        assertFalse(settings.systemPrompt.contains("{{unix_timestamp_ms}}"))
    }

    @Test
    fun defaultModelInstructionsAreEmptyWithoutAgentInjection() {
        val prompt = buildLabModelInstructions(systemPrompt = "")

        assertEquals("", prompt)
        assertFalse(prompt.contains("You are running inside Lab"))
        assertFalse(prompt.contains("default workspace"))
        assertFalse(prompt.contains("交付前"))
        assertFalse(prompt.contains(AgentGoalRecoveryPhrase))
    }

    @Test
    fun explicitModelInstructionsStayExact() {
        val prompt = buildLabModelInstructions(systemPrompt = "  Be concise.  ")

        assertEquals("Be concise.", prompt)
        assertFalse(prompt.contains("You are running inside Lab"))
        assertFalse(prompt.contains("交付前"))
        assertFalse(prompt.contains(AgentGoalRecoveryPhrase))
    }

    @Test
    fun highestPriorityPromptDoesNotInjectDefaultPrompt() {
        val prompt = highestPriorityLabSystemPrompt("Be concise.")

        assertEquals("Be concise.", prompt)
        assertFalse(prompt.contains("交付前"))
        assertFalse(prompt.contains(AgentGoalRecoveryPhrase))
    }

    @Test
    fun modelTransportValidationRequiresRemoteHttps() {
        assertTrue(isEncryptedOrLocalModelTransport("https://api.example.com/v1"))
        assertTrue(isEncryptedOrLocalModelTransport("http://localhost:11434/v1"))
        assertTrue(isEncryptedOrLocalModelTransport("http://127.0.0.1:11434/v1"))
        assertTrue(isEncryptedOrLocalModelTransport("http://[::1]:11434/v1"))
        assertTrue(isEncryptedOrLocalModelTransport("http://[0:0:0:0:0:0:0:1]:11434/v1"))
        assertFalse(isEncryptedOrLocalModelTransport("http://127.0.0.2:11434/v1"))
        assertFalse(isEncryptedOrLocalModelTransport("http://10.0.2.2:11434/v1"))
        assertFalse(isEncryptedOrLocalModelTransport("http://api.example.com/v1"))
    }

    @Test
    fun localCleartextModelHostsMatchNetworkSecurityConfig() {
        val networkSecurityConfig = listOf(
            File("src/main/res/xml/network_security_config.xml"),
            File("app/src/main/res/xml/network_security_config.xml"),
        ).first(File::isFile).readText()
        val allowedHosts = Regex("<domain[^>]*>([^<]+)</domain>")
            .findAll(networkSecurityConfig)
            .map { match -> match.groupValues[1].trim() }
            .toSet()

        val candidateHosts = listOf(
            "localhost" to "localhost",
            "127.0.0.1" to "127.0.0.1",
            "127.0.0.2" to "127.0.0.2",
            "[::1]" to "::1",
            "[0:0:0:0:0:0:0:1]" to "0:0:0:0:0:0:0:1",
            "10.0.2.2" to "10.0.2.2",
        )
        val acceptedCleartextHosts = candidateHosts.mapNotNull { (urlHost, configHost) ->
            configHost.takeIf {
                isEncryptedOrLocalModelTransport("http://$urlHost:11434/v1")
            }
        }.toSet()

        assertEquals(allowedHosts, acceptedCleartextHosts)
    }

    @Test
    fun anyRouterShortModelAliasesResolveCapabilities() {
        val opusSupport = inferModelParameterSupport(LlmProvider.AnyRouter, "opus4.8")
        val codexSupport = inferModelParameterSupport(LlmProvider.AnyRouter, "gpt5.5")
        val openAiChatSupport = inferModelParameterSupport(LlmProvider.OpenAiCompatible, "gpt-5.5")
        val anthropicOpusSupport = inferModelParameterSupport(LlmProvider.AnthropicMessages, "claude-opus-4-8")
        val anyRouterFutureOpusSupport = inferModelParameterSupport(LlmProvider.AnyRouter, "claude-opus-4-9")

        assertEquals("claude-opus-4-8", canonicalAnyRouterModelId("opus4.8"))
        assertEquals("gpt-5.5", canonicalAnyRouterModelId("gpt5.5"))
        assertEquals("gpt-5.4", canonicalAnyRouterModelId("gpt5.4"))
        assertEquals("claude-opus-4-8", latestAnyRouterRoutableModelId("claude-opus-4-6"))
        assertEquals("claude-opus-4-8", latestAnyRouterRoutableModelId("opus4.7"))
        assertEquals("gpt-5.5", latestAnyRouterRoutableModelId("gpt-5-codex"))
        assertEquals("gpt-5.5", latestAnyRouterRoutableModelId("gpt-5.4"))
        assertEquals("gpt-5.5", latestAnyRouterRoutableModelId("gpt5.4-mini"))
        assertEquals("gpt-5.6", latestAnyRouterRoutableModelId("gpt-5.6"))
        assertEquals("claude-opus-4-9", latestAnyRouterRoutableModelId("claude-opus-4-9"))
        assertEquals("claude-sonnet-4-6", latestAnyRouterRoutableModelId("claude-sonnet-4-6"))
        assertEquals("claude-haiku-4-6", latestAnyRouterRoutableModelId("claude-haiku-4-6"))
        assertTrue(opusSupport.reasoningEffort)
        assertFalse(opusSupport.temperature)
        assertTrue(codexSupport.reasoningEffort)
        assertTrue(codexSupport.verbosity)
        assertFalse(codexSupport.topP)
        assertTrue(openAiChatSupport.verbosity)
        assertTrue(anthropicOpusSupport.reasoningEffort)
        assertFalse(anthropicOpusSupport.temperature)
        assertFalse(anthropicOpusSupport.topP)
        assertTrue(anyRouterFutureOpusSupport.reasoningEffort)
        assertFalse(anyRouterFutureOpusSupport.temperature)
        assertTrue(reasoningEffortOptionsForModel(LlmProvider.AnyRouter, "claude-opus-4-9").contains("xhigh"))
        assertTrue(reasoningEffortOptionsForModel(LlmProvider.AnyRouter, "claude-opus-4-9").contains("max"))
        assertTrue(anyRouterClaudeBetaHeaderForModel("claude-opus-4-9").contains("context-management-2025-06-27"))
        assertTrue(anyRouterClaudeBetaHeaderForModel("claude-opus-4-9").contains("effort-2025-11-24"))
        assertTrue(anyRouterClaudeBetaHeaderForModel("claude-opus-4-9").contains("mid-conversation-system-2026-04-07"))
        assertTrue(supportsAnthropicMessagesAdaptiveThinking("claude-opus-4-8"))
        assertTrue(supportsAnthropicMessagesThinkingDisplay("claude-opus-4-8"))
        assertTrue(supportsAnthropicMessagesAdaptiveThinking("claude-opus-4-9"))
        assertTrue(supportsAnthropicMessagesThinkingDisplay("claude-opus-4-9"))
        assertTrue(reasoningEffortOptionsForModel(LlmProvider.AnthropicMessages, "claude-opus-4-9").contains("xhigh"))
        assertTrue(reasoningEffortOptionsForModel(LlmProvider.AnthropicMessages, "claude-opus-4-9").contains("max"))
    }

    @Test
    fun anyRouterRoutesConfiguredOldModelsToFetchedLatestFamilyModel() {
        val availableModels = listOf(
            "gpt-5.4",
            "gpt-5.5",
            "gpt-5.6",
            "opus4.7",
            "claude-opus-4-8",
            "claude-opus-4-9",
        )

        assertEquals("gpt-5.6", latestAnyRouterRoutableModelId("gpt-5.4", availableModels))
        assertEquals("claude-opus-4-9", latestAnyRouterRoutableModelId("opus4.7", availableModels))
        assertEquals(
            listOf("gpt-5.6", "claude-opus-4-9"),
            prioritizeAnyRouterRoutableModels(availableModels).take(2),
        )
    }

    @Test
    fun anyRouterRoutesStaleOnlyCatalogToFallbackFloor() {
        val staleOnlyModels = listOf("gpt-5.4", "opus4.7")

        assertEquals("gpt-5.5", latestAnyRouterRoutableModelId("gpt-5.4", staleOnlyModels))
        assertEquals("claude-opus-4-8", latestAnyRouterRoutableModelId("opus4.7", staleOnlyModels))
        assertEquals(
            listOf("gpt-5.5", "claude-opus-4-8"),
            prioritizeAnyRouterRoutableModels(staleOnlyModels),
        )
    }

    @Test
    fun anyRouterModelOptionsHideOldEnabledModelsWhenFetchedLatestExists() {
        val config = LlmProviderConfig(
            providerId = "anyrouter",
            name = "AnyRouter",
            providerType = LlmProvider.AnyRouter,
            apiKey = "test-key",
            baseUrl = LlmProvider.AnyRouter.defaultBaseUrl,
            modelId = "gpt-5.4",
            manualModelIds = listOf("gpt-5.4", "opus4.7"),
            cachedModels = listOf("gpt-5.6", "claude-opus-4-9"),
            enabledModelIds = listOf("gpt-5.4", "opus4.7"),
        )

        val models = listOf(config).availableModelOptions().map { it.modelId }

        assertEquals(listOf("claude-opus-4-9", "gpt-5.6"), models.sorted())
        assertFalse(models.contains("gpt-5.4"))
        assertFalse(models.contains("claude-opus-4-7"))
    }

    @Test
    fun anyRouterModelOptionsUseFallbackFloorWhenOnlyOldModelsAreConfigured() {
        val config = LlmProviderConfig(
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

        val models = listOf(config).availableModelOptions().map { it.modelId }

        assertEquals(listOf("claude-opus-4-8", "gpt-5.5"), models.sorted())
        assertFalse(models.contains("gpt-5.4"))
        assertFalse(models.contains("claude-opus-4-7"))
    }

    @Test
    fun anyRouterAvailableAndEnabledModelsNormalizeToRoutableIds() {
        val config = LlmProviderConfig(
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

        assertEquals(listOf("gpt-5.5", "claude-opus-4-8"), config.availableModels())
        assertEquals(listOf("gpt-5.5", "claude-opus-4-8"), config.enabledModels())
        assertEquals(listOf("gpt-5.4", "opus4.7"), config.manualModelIds)
    }

    @Test
    fun anyRouterNormalizedRoutingUsesNewestAvailableModelEverywhere() {
        val config = LlmProviderConfig(
            providerId = "anyrouter",
            name = "AnyRouter",
            providerType = LlmProvider.AnyRouter,
            apiKey = "test-key",
            baseUrl = LlmProvider.AnyRouter.defaultBaseUrl,
            modelId = "gpt-5.4",
            manualModelIds = listOf("gpt-5.4"),
            cachedModels = listOf("gpt-5.6"),
            enabledModelIds = listOf("gpt-5.4"),
            modelCapabilities = listOf(
                ModelCapability(
                    modelId = "gpt-5.4",
                    parameters = ModelParameterSupport(temperature = false),
                )
            ),
        ).withNormalizedModelRouting()

        assertEquals("gpt-5.6", config.modelId)
        assertEquals(listOf("gpt-5.6"), config.manualModelIds)
        assertEquals(listOf("gpt-5.6"), config.cachedModels)
        assertEquals(listOf("gpt-5.6"), config.enabledModelIds)
        assertEquals("gpt-5.6", config.modelCapabilities.single().modelId)
        assertFalse(config.modelCapabilities.single().parameters.temperature)
    }

    @Test
    fun parseAnyRouterProviderConfigPreservesEnabledOldAliasesAsRoutableIds() {
        val config = parseProviderConfigs(
            JSONArray().put(
                JSONObject()
                    .put("providerId", "anyrouter")
                    .put("name", "AnyRouter")
                    .put("providerType", LlmProvider.AnyRouter.storageValue)
                    .put("apiKey", "test-key")
                    .put("baseUrl", LlmProvider.AnyRouter.defaultBaseUrl)
                    .put("modelId", "gpt-5.4")
                    .put("manualModelIds", JSONArray().put("gpt-5.4").put("opus4.7"))
                    .put("enabledModelIds", JSONArray().put("gpt-5.4").put("opus4.7"))
            ).toString()
        ).single()

        assertEquals("gpt-5.5", config.modelId)
        assertEquals(listOf("gpt-5.5", "claude-opus-4-8"), config.manualModelIds)
        assertEquals(listOf("gpt-5.5", "claude-opus-4-8"), config.enabledModels())
        assertEquals(listOf("claude-opus-4-8", "gpt-5.5"), listOf(config).availableModelOptions().map { it.modelId }.sorted())
    }

    @Test
    fun parseAnyRouterProviderConfigMigratesOldCapabilityIds() {
        val config = parseProviderConfigs(
            JSONArray().put(
                JSONObject()
                    .put("providerId", "anyrouter")
                    .put("name", "AnyRouter")
                    .put("providerType", LlmProvider.AnyRouter.storageValue)
                    .put("apiKey", "test-key")
                    .put("baseUrl", LlmProvider.AnyRouter.defaultBaseUrl)
                    .put("modelId", "gpt-5.4")
                    .put("manualModelIds", JSONArray().put("gpt-5.4"))
                    .put(
                        "modelCapabilities",
                        JSONArray().put(
                            JSONObject()
                                .put("modelId", "gpt-5.4")
                                .put(
                                    "parameters",
                                    JSONObject()
                                        .put("temperature", false)
                                        .put("toolCalling", true)
                                )
                        )
                    )
            ).toString()
        ).single()

        assertEquals("gpt-5.5", config.modelCapabilities.single().modelId)
        assertFalse(config.modelCapabilities.single().parameters.temperature)
    }

    @Test
    fun importedProviderConfigBackfillsMissingNameAndBaseUrl() {
        val configs = parseProviderConfigs(
            JSONArray().put(
                JSONObject()
                    .put("providerType", LlmProvider.AnthropicMessages.storageValue)
                    .put("name", "")
                    .put("baseUrl", "")
                    .put("modelId", "claude-test")
            ).toString()
        )

        val config = configs.single()
        assertEquals(LlmProvider.AnthropicMessages.displayName, config.name)
        assertEquals(LlmProvider.AnthropicMessages.defaultBaseUrl, config.baseUrl)

        val option = configs.availableModelOptions().single()
        assertEquals(LlmProvider.AnthropicMessages.defaultBaseUrl, option.baseUrl)
        assertEquals("claude-test", option.modelId)
    }

    @Test
    fun availableModelOptionsSkipsConfigsWithBlankBaseUrl() {
        val options = listOf(
            LlmProviderConfig(
                id = "bad-provider",
                providerId = "bad",
                name = "Bad",
                providerType = LlmProvider.OpenAiCompatible,
                apiKey = "",
                baseUrl = "",
                modelId = "model-a",
            )
        ).availableModelOptions()

        assertTrue(options.isEmpty())
    }

    @Test
    fun customHeadersCannotOverrideProtectedTransportHeaders() {
        val headers = listOf(
            LlmCustomHeader("Authorization", "Bearer evil"),
            LlmCustomHeader("Content-Type", "text/plain"),
            LlmCustomHeader("User-Agent", "evil"),
            LlmCustomHeader("X-Api-Key", "evil"),
            LlmCustomHeader("Anthropic-Version", "evil"),
            LlmCustomHeader("X-Lab-Test", "ok"),
        ).normalizedLlmHeaders()

        assertEquals(listOf(LlmCustomHeader("X-Lab-Test", "ok")), headers)
    }

    @Test
    fun providerConfigRoundTripsCustomHeaders() {
        val serialized = serializeProviderConfigs(
            listOf(
                LlmProviderConfig(
                    providerId = "openrouter",
                    name = "OpenRouter",
                    providerType = LlmProvider.OpenAiCompatible,
                    apiKey = "test-key",
                    baseUrl = "https://openrouter.ai/api/v1",
                    modelId = "openai/gpt-test",
                    customHeaders = listOf(
                        LlmCustomHeader("HTTP-Referer", "https://example.com"),
                        LlmCustomHeader("X-Title", "Lab"),
                    ),
                )
            )
        )

        val config = parseProviderConfigs(serialized).single()

        assertEquals("HTTP-Referer", config.customHeaders[0].name)
        assertEquals("https://example.com", config.customHeaders[0].value)
        assertEquals("X-Title", config.customHeaders[1].name)
        assertEquals("Lab", config.customHeaders[1].value)
        assertEquals(config.customHeaders, listOf(config).availableModelOptions().single().customHeaders)
    }

    @Test
    fun providerConfigRoundTripsManualModelIdsSeparatelyFromCachedModels() {
        val serialized = serializeProviderConfigs(
            listOf(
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
        )

        val config = parseProviderConfigs(serialized).single()

        assertEquals(listOf("manual-a", "manual-b"), config.manualModelIds)
        assertEquals(listOf("fetched-a"), config.cachedModels)
        assertEquals(listOf("fetched-a", "manual-a", "manual-b"), config.availableModels())
    }


    @Test
    fun providerConfigRoundTripsModelCapabilitiesAndGenerationParameters() {
        val serialized = serializeProviderConfigs(
            listOf(
                LlmProviderConfig(
                    providerId = "openai",
                    name = "OpenAI",
                    providerType = LlmProvider.OpenAiResponses,
                    apiKey = "test-key",
                    baseUrl = "https://api.openai.com/v1",
                    modelId = "gpt-5.4",
                    manualModelIds = listOf("gpt-5.4"),
                    cachedModels = listOf("gpt-5.4-mini"),
                    modelCapabilities = listOf(
                        ModelCapability(
                            modelId = "gpt-5.4",
                            parameters = ModelParameterSupport(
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
                    ),
                    enabledModelIds = listOf("gpt-5.4"),
                    temperature = 0.2,
                    topP = 0.9,
                    maxTokens = 8192,
                    reasoningEffort = "high",
                    verbosity = "low",
                    openAiChatInstructionRole = OpenAiChatInstructionRole.Developer,
                    presencePenalty = 0.3,
                    frequencyPenalty = 0.4,
                    seed = 123,
                    stopSequences = listOf("END", "STOP"),
                )
            )
        )

        val config = parseProviderConfigs(serialized).single()
        val option = listOf(config).availableModelOptions().single()

        assertEquals(0.2, config.temperature!!, 0.0)
        assertEquals(0.9, config.topP!!, 0.0)
        assertEquals(8192, config.maxTokens)
        assertEquals("high", config.reasoningEffort)
        assertEquals("low", config.verbosity)
        assertEquals(OpenAiChatInstructionRole.Developer, config.openAiChatInstructionRole)
        assertEquals(0.3, config.presencePenalty!!, 0.0)
        assertEquals(0.4, config.frequencyPenalty!!, 0.0)
        assertEquals(123, config.seed)
        assertEquals(listOf("END", "STOP"), config.stopSequences)
        assertEquals("gpt-5.4", config.modelCapabilities.single().modelId)
        assertTrue(config.modelCapabilities.single().parameters.reasoningEffort)
        assertTrue(config.modelCapabilities.single().parameters.verbosity)
        assertTrue(config.modelCapabilities.single().parameters.presencePenalty)
        assertTrue(config.modelCapabilities.single().parameters.stopSequences)
        assertEquals(0.2, option.temperature!!, 0.0)
        assertEquals(0.9, option.topP!!, 0.0)
        assertEquals(8192, option.maxTokens)
        assertEquals("high", option.reasoningEffort)
        assertEquals("low", option.verbosity)
        assertEquals(OpenAiChatInstructionRole.Developer, option.openAiChatInstructionRole)
        assertEquals(0.3, option.presencePenalty!!, 0.0)
        assertEquals(0.4, option.frequencyPenalty!!, 0.0)
        assertEquals(123, option.seed)
        assertEquals(listOf("END", "STOP"), option.stopSequences)
    }

    @Test
    fun providerConfigDropsEnabledManualModelWhenManualModelIdIsRemoved() {
        val config = LlmProviderConfig(
            providerId = "custom",
            name = "Custom",
            providerType = LlmProvider.OpenAiCompatible,
            apiKey = "test-key",
            baseUrl = "https://api.example.com/v1",
            modelId = "fetched-a",
            manualModelIds = emptyList(),
            cachedModels = listOf("fetched-a"),
            enabledModelIds = listOf("manual-a", "fetched-a"),
        )

        assertEquals(listOf("fetched-a"), config.availableModels())
        assertEquals(listOf("fetched-a"), config.enabledModels())
    }

    @Test
    fun reasoningEffortOptionsAreProviderSpecific() {
        assertEquals(
            listOf("", "low", "medium", "high", "xhigh"),
            reasoningEffortOptionsForProvider(LlmProvider.CodexCli),
        )
        assertTrue(reasoningEffortOptionsForProvider(LlmProvider.OpenAiResponses).contains("minimal"))
        assertTrue(reasoningEffortOptionsForProvider(LlmProvider.OpenAiResponses).contains("none"))
    }

    @Test
    fun anyRouterModelSpecificOptionsDriveVisualSelectors() {
        assertTrue(reasoningEffortOptionsForModel(LlmProvider.AnyRouter, "gpt5.5").contains("minimal"))
        assertTrue(reasoningEffortOptionsForModel(LlmProvider.AnyRouter, "gpt5.5").contains("none"))
        assertTrue(reasoningEffortOptionsForModel(LlmProvider.AnyRouter, "opus4.8").contains("xhigh"))
        assertTrue(reasoningEffortOptionsForModel(LlmProvider.AnyRouter, "opus4.8").contains("max"))
        assertEquals(
            listOf("", "low", "medium", "high", "xhigh", "max"),
            reasoningEffortOptionsForModel(LlmProvider.AnthropicMessages, "claude-opus-4-8"),
        )
        assertEquals(listOf("", "low", "medium", "high"), verbosityOptionsForModel(LlmProvider.AnyRouter, "gpt5.5"))
        assertEquals(listOf(""), verbosityOptionsForModel(LlmProvider.AnyRouter, "opus4.8"))
    }

    @Test
    fun openAiReasoningEffortOptionsFollowModelLimits() {
        assertFalse(inferModelParameterSupport(LlmProvider.OpenAiResponses, "gpt-4o").reasoningEffort)
        assertFalse(inferModelParameterSupport(LlmProvider.OpenAiCompatible, "gpt-4.1").reasoningEffort)
        assertEquals(
            listOf("", "none", "low", "medium", "high"),
            reasoningEffortOptionsForModel(LlmProvider.OpenAiResponses, "gpt-5.1"),
        )
        assertEquals(
            listOf("", "high"),
            reasoningEffortOptionsForModel(LlmProvider.OpenAiResponses, "gpt-5-pro"),
        )
        assertTrue(reasoningEffortOptionsForModel(LlmProvider.OpenAiResponses, "gpt-5.4").contains("xhigh"))
        assertEquals(
            "high",
            normalizeReasoningEffortForModel(
                provider = LlmProvider.OpenAiResponses,
                modelId = "gpt-5.1",
                requestedEffort = "xhigh",
            ),
        )
        assertEquals(
            "high",
            normalizeReasoningEffortForModel(
                provider = LlmProvider.OpenAiResponses,
                modelId = "gpt-5-pro",
                requestedEffort = "minimal",
            ),
        )
    }
}
