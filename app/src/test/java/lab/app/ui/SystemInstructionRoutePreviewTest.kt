package lab.app.ui

import lab.app.data.LlmProviderConfig
import lab.app.data.LlmProvider
import lab.app.data.OpenAiChatInstructionRole
import lab.app.data.availableModelOptions
import org.junit.Assert.assertEquals
import org.junit.Test

class SystemInstructionRoutePreviewTest {
    @Test
    fun previewUsesOpenAiOfficialDeveloperField() {
        val preview = buildSystemInstructionRoutePreview(
            provider = LlmProvider.OpenAiCompatible,
            baseUrl = "https://api.openai.com/v1",
            modelId = "gpt-5.4",
        )

        assertEquals("OpenAI (Chat Completions)", preview.providerName)
        assertEquals("gpt-5.4", preview.modelId)
        assertEquals("direct", preview.routingReason)
        assertEquals("", preview.routeText)
        assertEquals("messages.developer", preview.fieldName)
        assertEquals("messages[{role=developer,content}]", preview.payloadShape)
        assertEquals("openai_chat_completions", preview.wireProtocol)
        assertEquals("/chat/completions", preview.requestEndpoint)
        assertEquals("/chat/completions stream=true", preview.streamEndpoint)
        assertEquals("Android Keystore AES-GCM", preview.storageName)
    }

    @Test
    fun previewUsesConfiguredChatInstructionRoleOverride() {
        val forcedDeveloper = buildSystemInstructionRoutePreview(
            provider = LlmProvider.OpenAiCompatible,
            baseUrl = "https://proxy.example.com/v1",
            modelId = "gpt-compatible",
            openAiChatInstructionRole = OpenAiChatInstructionRole.Developer,
        )
        val forcedSystem = buildSystemInstructionRoutePreview(
            provider = LlmProvider.OpenAiCompatible,
            baseUrl = "https://api.openai.com/v1",
            modelId = "gpt-5.4",
            openAiChatInstructionRole = OpenAiChatInstructionRole.System,
        )

        assertEquals("messages.developer", forcedDeveloper.fieldName)
        assertEquals("messages.system", forcedSystem.fieldName)
    }

    @Test
    fun previewUsesProviderStandardFields() {
        assertEquals(
            "instructions",
            buildSystemInstructionRoutePreview(
                provider = LlmProvider.OpenAiResponses,
                baseUrl = "https://api.openai.com/v1",
                modelId = "gpt-5.4",
            ).fieldName,
        )
        assertEquals(
            "system",
            buildSystemInstructionRoutePreview(
                provider = LlmProvider.AnthropicMessages,
                baseUrl = "https://api.anthropic.com/v1",
                modelId = "claude-sonnet-4-5",
            ).fieldName,
        )
        assertEquals(
            "systemInstruction",
            buildSystemInstructionRoutePreview(
                provider = LlmProvider.VertexExpress,
                baseUrl = "https://generativelanguage.googleapis.com/v1beta",
                modelId = "gemini-2.5-flash",
            ).fieldName,
        )
    }

    @Test
    fun previewShowsAnyRouterEffectiveRoutes() {
        val codexPreview = buildSystemInstructionRoutePreview(
            provider = LlmProvider.AnyRouter,
            baseUrl = "https://anyrouter.top/v1",
            modelId = "gpt5.5",
        )
        val claudePreview = buildSystemInstructionRoutePreview(
            provider = LlmProvider.AnyRouter,
            baseUrl = "https://anyrouter.top/v1",
            modelId = "opus4.8",
        )

        assertEquals("gpt-5.5", codexPreview.modelId)
        assertEquals("canonical_alias", codexPreview.routingReason)
        assertEquals("gpt5.5 → gpt-5.5 · Alias", codexPreview.routeText)
        assertEquals("instructions", codexPreview.fieldName)
        assertEquals("instructions", codexPreview.payloadShape)
        assertEquals("anyrouter_codex_responses", codexPreview.wireProtocol)
        assertEquals("/responses", codexPreview.requestEndpoint)
        assertEquals("claude-opus-4-8", claudePreview.modelId)
        assertEquals("canonical_alias", claudePreview.routingReason)
        assertEquals("system", claudePreview.fieldName)
        assertEquals("system", claudePreview.payloadShape)
        assertEquals("anyrouter_claude_code_messages", claudePreview.wireProtocol)
        assertEquals("/messages?beta=true", claudePreview.requestEndpoint)
    }


    @Test
    fun previewUsesFetchedAnyRouterNewestRouteForOldConfiguredModel() {
        val preview = buildSystemInstructionRoutePreview(
            provider = LlmProvider.AnyRouter,
            baseUrl = "https://anyrouter.top/v1",
            modelId = "gpt5.4-mini",
            availableModelIds = listOf("gpt-5.5", "gpt-5.6", "claude-opus-4-9"),
        )

        assertEquals("gpt-5.6", preview.modelId)
        assertEquals("newest_available", preview.routingReason)
        assertEquals("gpt5.4-mini → gpt-5.6 · Newest available", preview.routeText)
        assertEquals("instructions", preview.fieldName)
        assertEquals("anyrouter_codex_responses", preview.wireProtocol)
    }

    @Test
    fun previewBuildsEveryEnabledModelRouteOnce() {
        val previews = listOf(
            LlmProviderConfig(
                id = "openai",
                providerId = "openai",
                name = "OpenAI",
                providerType = LlmProvider.OpenAiCompatible,
                apiKey = "key",
                baseUrl = "https://api.openai.com/v1",
                modelId = "gpt-5.4",
                manualModelIds = listOf("gpt-5.4"),
                cachedModels = listOf("gpt-5.4"),
                enabledModelIds = listOf("gpt-5.4"),
                openAiChatInstructionRole = OpenAiChatInstructionRole.System,
            ),
            LlmProviderConfig(
                id = "anyrouter",
                providerId = "anyrouter",
                name = "AnyRouter",
                providerType = LlmProvider.AnyRouter,
                apiKey = "key",
                baseUrl = "https://anyrouter.top/v1",
                modelId = "gpt5.5",
                manualModelIds = listOf("gpt5.5", "opus4.8"),
                cachedModels = listOf("gpt5.5", "opus4.8"),
                enabledModelIds = listOf("gpt5.5", "opus4.8"),
            ),
        ).availableModelOptions()
            .let(::buildSystemInstructionRoutePreviews)

        assertEquals(
            listOf(
                "anyrouter/claude-opus-4-8:system:system:anyrouter_claude_code_messages",
                "anyrouter/gpt-5.5:instructions:instructions:anyrouter_codex_responses",
                "openai/gpt-5.4:messages.system:messages[{role=system,content}]:openai_chat_completions",
            ),
            previews
                .map { preview -> "${preview.providerName}/${preview.modelId}:${preview.fieldName}:${preview.payloadShape}:${preview.wireProtocol}" }
                .sorted(),
        )
    }
}
