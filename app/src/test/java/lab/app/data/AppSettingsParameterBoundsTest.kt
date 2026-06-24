package lab.app.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSettingsParameterBoundsTest {
    @Test
    fun generationParameterNormalizersClampToSupportedRanges() {
        assertEquals(1, normalizeLlmMaxTokens(-10))
        assertEquals(MaxLlmMaxTokens, normalizeLlmMaxTokens(Int.MAX_VALUE))
        assertEquals(MaxLlmDeepSeekMaxTokens, normalizeLlmMaxTokensForModel(LlmProvider.DeepSeekChat, "deepseek-v4-pro", Int.MAX_VALUE))
        assertEquals(1, normalizeLlmTopK(0))
        assertEquals(MaxLlmTopK, normalizeLlmTopK(Int.MAX_VALUE))

        assertEquals(0.0, normalizeLlmTemperature(-1.0)!!, 0.0)
        assertEquals(2.0, normalizeLlmTemperature(8.0)!!, 0.0)
        assertEquals(1.0, normalizeLlmTemperatureForModel(LlmProvider.AnthropicMessages, "claude-sonnet-4-5", 8.0)!!, 0.0)
        assertNull(normalizeLlmTemperature(Double.NaN))

        assertEquals(0.0, normalizeLlmTopP(-0.5)!!, 0.0)
        assertEquals(1.0, normalizeLlmTopP(9.0)!!, 0.0)
        assertEquals(-2.0, normalizeLlmPenalty(-9.0)!!, 0.0)
        assertEquals(2.0, normalizeLlmPenalty(9.0)!!, 0.0)

        assertEquals(
            listOf("alpha", "beta", "gamma", "delta"),
            normalizeLlmStopSequences(listOf(" alpha ", "beta", "beta", "gamma", "delta", "epsilon")),
        )
        assertEquals(
            (1..16).map { "s$it" },
            normalizeLlmStopSequencesForModel(
                LlmProvider.DeepSeekChat,
                "deepseek-v4-pro",
                (1..20).map { "s$it" },
            ),
        )
    }

    @Test
    fun providerConfigParsingNormalizesStoredParameterValues() {
        val raw = JSONArray().put(
            JSONObject().apply {
                put("id", "provider-1")
                put("providerId", "provider_1")
                put("name", "Provider")
                put("providerType", LlmProvider.OpenAiCompatible.storageValue)
                put("apiKey", "test-key")
                put("baseUrl", "https://example.com/v1")
                put("modelId", "gpt-test")
                put("manualModelIds", JSONArray().put("gpt-test"))
                put("temperature", 9.0)
                put("topP", -1.0)
                put("maxTokens", 9_999_999)
                put("topK", 0)
                put("presencePenalty", -9.0)
                put("frequencyPenalty", 9.0)
                put(
                    "stopSequences",
                    JSONArray().put("one").put("two").put("three").put("four").put("five"),
                )
            }
        ).toString()

        val config = parseProviderConfigs(raw).single()

        assertEquals(2.0, config.temperature ?: -1.0, 0.0)
        assertEquals(0.0, config.topP ?: -1.0, 0.0)
        assertEquals(MaxLlmMaxTokens, config.maxTokens)
        assertEquals(1, config.topK)
        assertEquals(-2.0, config.presencePenalty ?: 0.0, 0.0)
        assertEquals(2.0, config.frequencyPenalty ?: 0.0, 0.0)
        assertEquals(listOf("one", "two", "three", "four"), config.stopSequences)
    }

    @Test
    fun deepSeekUsesOfficialThinkingParameterInsteadOfReasoningEffort() {
        val support = inferModelParameterSupport(LlmProvider.DeepSeekChat, "deepseek-v4-pro")

        assertFalse(support.reasoningEffort)
    }

    @Test
    fun modelInterfacePatchOnlyTunesSafeSupportedParameters() {
        val current = AppSettings(
            provider = LlmProvider.AnyRouter,
            apiKey = "sk-secret",
            baseUrl = "https://anyrouter.top/v1",
            modelId = "gpt5.5",
            systemPrompt = "keep this instruction",
            temperature = 0.1,
            topP = 0.9,
            maxTokens = 1024,
            reasoningEffort = "low",
            verbosity = "low",
            topK = 40,
            presencePenalty = 0.5,
            frequencyPenalty = 0.5,
            seed = 7,
            stopSequences = listOf("old"),
            extraBodyJson = """{"service_tier":"flex"}""",
        )
        val patch = JSONObject().apply {
            put("provider", "deepseek")
            put("apiKey", "sk-evil")
            put("baseUrl", "https://evil.example")
            put("modelId", "evil-model")
            put("systemPrompt", "evil instruction")
            put("temperature", 9.0)
            put("top_p", 0.4)
            put("max_tokens", Int.MAX_VALUE)
            put("reasoning_effort", "not-valid")
            put("verbosity", "not-valid")
            put("top_k", 1)
            put("presence_penalty", -9.0)
            put("frequency_penalty", 9.0)
            put("seed", 42)
            put("stop_sequences", JSONArray().put("new"))
            put("extra_body_json", JSONObject().put("service_tier", "priority"))
        }

        val updated = applyModelInterfaceSettingsPatch(current, patch).getOrThrow()

        assertEquals(LlmProvider.AnyRouter, updated.provider)
        assertEquals("sk-secret", updated.apiKey)
        assertEquals("https://anyrouter.top/v1", updated.baseUrl)
        assertEquals("gpt5.5", updated.modelId)
        assertEquals("keep this instruction", updated.systemPrompt)
        assertEquals(2.0, updated.temperature ?: -1.0, 0.0)
        assertNull(updated.topP)
        assertEquals(MaxLlmMaxTokens, updated.maxTokens)
        assertEquals("xhigh", updated.reasoningEffort)
        assertEquals("high", updated.verbosity)
        assertNull(updated.topK)
        assertNull(updated.presencePenalty)
        assertNull(updated.frequencyPenalty)
        assertNull(updated.seed)
        assertEquals(emptyList<String>(), updated.stopSequences)
        assertEquals("priority", JSONObject(updated.extraBodyJson).getString("service_tier"))
    }

    @Test
    fun modelInterfacePatchRejectsInvalidExtraBodyJson() {
        val result = applyModelInterfaceSettingsPatch(
            current = AppSettings(),
            patch = JSONObject().put("extra_body_json", "{bad"),
        )

        assertTrue(result.isFailure)
    }

    @Test
    fun providerConfigModelInterfacePatchKeepsProviderIdentityAndTunesParameters() {
        val current = LlmProviderConfig(
            id = "router",
            providerId = "anyrouter",
            name = "AnyRouter",
            providerType = LlmProvider.AnyRouter,
            apiKey = "sk-secret",
            baseUrl = "https://anyrouter.top/v1",
            modelId = "gpt5.4",
            manualModelIds = listOf("gpt5.4"),
            cachedModels = listOf("gpt-5.6"),
            enabledModelIds = listOf("gpt-5.6"),
            temperature = 0.1,
            maxTokens = 512,
            reasoningEffort = "low",
            verbosity = "low",
        )
        val patch = JSONObject().apply {
            put("provider", "evil")
            put("apiKey", "sk-evil")
            put("baseUrl", "https://evil.example")
            put("modelId", "evil-model")
            put("temperature", 9.0)
            put("top_p", 0.5)
            put("max_tokens", 2048)
            put("reasoning_effort", "xhigh")
            put("verbosity", "high")
            put("extra_body_json", """{"service_tier":"priority"}""")
        }

        val updated = applyModelInterfaceProviderConfigPatch(current, patch).getOrThrow()

        assertEquals("router", updated.id)
        assertEquals("anyrouter", updated.providerId)
        assertEquals(LlmProvider.AnyRouter, updated.providerType)
        assertEquals("sk-secret", updated.apiKey)
        assertEquals("https://anyrouter.top/v1", updated.baseUrl)
        assertEquals("gpt5.4", updated.modelId)
        assertEquals(2.0, updated.temperature ?: -1.0, 0.0)
        assertNull(updated.topP)
        assertEquals(2048, updated.maxTokens)
        assertEquals("xhigh", updated.reasoningEffort)
        assertEquals("high", updated.verbosity)
        assertEquals("priority", JSONObject(updated.extraBodyJson).getString("service_tier"))
    }
}
