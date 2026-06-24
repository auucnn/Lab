package lab.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelRouteCapabilityFeedbackTest {
    @Test
    fun effectiveRoutableModelIdUsesNewestAnyRouterCatalogEntry() {
        val config = LlmProviderConfig(
            providerId = "anyrouter",
            name = "AnyRouter",
            providerType = LlmProvider.AnyRouter,
            apiKey = "test-key",
            baseUrl = LlmProvider.AnyRouter.defaultBaseUrl,
            modelId = "gpt-5.4",
            manualModelIds = listOf("gpt-5.4"),
            cachedModels = listOf("gpt-5.5", "gpt-5.6", "claude-opus-4-9"),
            enabledModelIds = listOf("gpt-5.4", "gpt-5.5", "gpt-5.6", "claude-opus-4-9"),
        )

        assertEquals("gpt-5.6", config.effectiveRoutableModelId())
        assertEquals("claude-opus-4-9", config.effectiveRoutableModelId("opus4.8"))
    }

    @Test
    fun routeSuccessAddsMissingModelCapabilityCache() {
        val config = LlmProviderConfig(
            providerId = "openai",
            name = "OpenAI",
            providerType = LlmProvider.OpenAiCompatible,
            apiKey = "test-key",
            baseUrl = "https://api.example.com/v1",
            modelId = "gpt-route",
            manualModelIds = listOf("gpt-route"),
            modelCapabilities = emptyList(),
        )

        val feedback = applyModelRouteCapabilityFeedback(
            config = config,
            routeSucceeded = true,
        )

        assertTrue(feedback.changed)
        assertEquals("gpt-route", feedback.modelId)
        assertEquals("gpt-route", feedback.config.modelCapabilities.single().modelId)
        assertTrue(feedback.config.modelCapabilities.single().parameters.toolCalling)
    }

    @Test
    fun unsupportedParameterFailureDisablesOnlyMatchedParameters() {
        val config = LlmProviderConfig(
            providerId = "openrouter",
            name = "OpenRouter",
            providerType = LlmProvider.OpenAiCompatible,
            apiKey = "test-key",
            baseUrl = "https://openrouter.ai/api/v1",
            modelId = "provider/model",
            manualModelIds = listOf("provider/model"),
            modelCapabilities = listOf(
                ModelCapability(
                    modelId = "provider/model",
                    parameters = ModelParameterSupport(
                        temperature = true,
                        topP = true,
                        maxTokens = true,
                        reasoningEffort = true,
                        presencePenalty = true,
                        frequencyPenalty = true,
                        seed = true,
                        stopSequences = true,
                        toolCalling = true,
                        parallelToolCalls = true,
                    ),
                )
            ),
        )

        val feedback = applyModelRouteCapabilityFeedback(
            config = config,
            routeSucceeded = false,
            failureMessage = "Unsupported parameter: 'parallel_tool_calls'. Invalid parameter: 'temperature'.",
        )
        val support = feedback.config.modelCapabilities.single().parameters

        assertTrue(feedback.changed)
        assertEquals(listOf("temperature", "parallelToolCalls"), feedback.disabledParameters)
        assertFalse(support.temperature)
        assertFalse(support.parallelToolCalls)
        assertTrue(support.topP)
        assertTrue(support.maxTokens)
        assertTrue(support.toolCalling)
    }

    @Test
    fun anyRouterFailureWritesCapabilityToLatestRoutableModel() {
        val config = LlmProviderConfig(
            providerId = "anyrouter",
            name = "AnyRouter",
            providerType = LlmProvider.AnyRouter,
            apiKey = "test-key",
            baseUrl = LlmProvider.AnyRouter.defaultBaseUrl,
            modelId = "gpt-5.4",
            manualModelIds = listOf("gpt-5.4"),
            cachedModels = listOf("gpt-5.6"),
            enabledModelIds = listOf("gpt-5.4", "gpt-5.6"),
        )

        val feedback = applyModelRouteCapabilityFeedback(
            config = config,
            routeSucceeded = false,
            failureMessage = "Unsupported parameter: max_output_tokens",
        )

        assertTrue(feedback.changed)
        assertEquals("gpt-5.6", feedback.modelId)
        assertEquals("gpt-5.6", feedback.config.modelCapabilities.single().modelId)
        assertFalse(feedback.config.modelCapabilities.single().parameters.maxTokens)
    }

    @Test
    fun unrelatedRouteFailureDoesNotChangeCapabilityCache() {
        val config = LlmProviderConfig(
            providerId = "openai",
            name = "OpenAI",
            providerType = LlmProvider.OpenAiCompatible,
            apiKey = "test-key",
            baseUrl = "https://api.example.com/v1",
            modelId = "gpt-route",
        )

        val feedback = applyModelRouteCapabilityFeedback(
            config = config,
            routeSucceeded = false,
            failureMessage = "HTTP 401: bad api key",
        )

        assertFalse(feedback.changed)
        assertTrue(feedback.config.modelCapabilities.isEmpty())
    }

    @Test
    fun unsupportedParameterParserRequiresUnsupportedFailureWords() {
        assertEquals(
            listOf("reasoningEffort", "verbosity"),
            unsupportedModelParameterNames("Invalid request: reasoning.effort and text.verbosity are not supported."),
        )
        assertEquals(
            listOf("parallelToolCalls"),
            unsupportedModelParameterNames("Unsupported parameter: parallel tools are not allowed for this route."),
        )
        assertEquals(
            listOf("toolCalling"),
            unsupportedModelParameterNames("Unsupported parameter: tools are not allowed for this route."),
        )
        assertEquals(
            emptyList<String>(),
            unsupportedModelParameterNames("Request stopped after finishing normally."),
        )
    }
}
