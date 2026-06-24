package lab.app.ui

import lab.app.data.LlmProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class OnboardingScreenTest {
    @Test
    fun anyRouterOnboardingShowsCodexAndClaudeDefaultsBeforeFetch() {
        val choices = prioritizedModelOptions(
            provider = LlmProvider.AnyRouter,
            baseUrl = LlmProvider.AnyRouter.defaultBaseUrl,
            cachedModels = emptyList(),
        )

        assertEquals(listOf("gpt-5.5", "claude-opus-4-8"), choices)
    }

    @Test
    fun anyRouterOnboardingModelChoicesUseRoutableModelsOnly() {
        val choices = prioritizedModelOptions(
            provider = LlmProvider.AnyRouter,
            baseUrl = LlmProvider.AnyRouter.defaultBaseUrl,
            cachedModels = listOf("gpt-5.4", "opus4.7"),
        )

        assertEquals("gpt-5.5", choices.first())
        assertEquals(listOf("gpt-5.5", "claude-opus-4-8"), choices)
        assertFalse(choices.contains("gpt-5.4"))
        assertFalse(choices.contains("claude-opus-4-7"))
    }

    @Test
    fun anyRouterOnboardingPrefersFetchedNewestRoute() {
        val choices = prioritizedModelOptions(
            provider = LlmProvider.AnyRouter,
            baseUrl = LlmProvider.AnyRouter.defaultBaseUrl,
            cachedModels = listOf("gpt-5.4", "gpt-5.6", "opus4.7", "claude-opus-4-9"),
        )

        assertEquals(listOf("gpt-5.6", "claude-opus-4-9"), choices)
    }

    @Test
    fun nonAnyRouterOnboardingModelChoicesKeepProviderIds() {
        val choices = prioritizedModelOptions(
            provider = LlmProvider.OpenAiCompatible,
            baseUrl = LlmProvider.OpenAiCompatible.defaultBaseUrl,
            cachedModels = listOf("custom-model", "gpt-5.4"),
        )

        assertEquals(listOf("gpt-5.4", "custom-model"), choices.take(2))
    }
}
