package lab.app.ui

import lab.app.data.LlmProvider
import lab.app.data.ModelParameterSupport
import lab.app.data.OpenAiChatInstructionRole
import lab.app.data.ProviderModelOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelOptionSummaryTest {
    @Test
    fun routeSummaryShowsProviderAndEndpointWithoutSecret() {
        val option = modelOption(
            baseUrl = "https://anyrouter.top/v1/",
            apiKey = "sk-secret-value",
        )

        val summary = option.routeSummaryLabel(isChinese = true)

        assertEquals("路由：anyrouter.top/v1 · Codex /responses · instructions", summary)
        assertTrue(!summary.contains("sk-secret-value"))
    }

    @Test
    fun routeSummaryRemovesUrlSecretsAndFragments() {
        val summary = modelOption(
            baseUrl = "https://user:pass@generativelanguage.googleapis.com:443/v1beta?key=secret-value#frag",
            apiKey = "sk-secret-value",
        ).routeSummaryLabel(isChinese = false)

        assertEquals(
            "Route: generativelanguage.googleapis.com/v1beta · Codex /responses · instructions",
            summary,
        )
        assertTrue(!summary.contains("user"))
        assertTrue(!summary.contains("pass"))
        assertTrue(!summary.contains("secret-value"))
        assertTrue(!summary.contains("frag"))
    }

    @Test
    fun routeSummaryShowsGeminiPayloadShape() {
        val summary = modelOption(
            providerType = LlmProvider.VertexExpress,
            baseUrl = "https://generativelanguage.googleapis.com/v1beta",
            modelId = "gemini-2.5-flash",
        ).routeSummaryLabel(isChinese = false)

        assertEquals(
            "Route: generativelanguage.googleapis.com/v1beta · GenerateContent · systemInstruction → systemInstruction.parts[].text",
            summary,
        )
    }

    @Test
    fun routeSummaryShowsAnyRouterClaudeProtocol() {
        val summary = modelOption(modelId = "opus4.8").routeSummaryLabel(isChinese = false)

        assertEquals(
            "Route: anyrouter.top/v1 · Claude Code /messages · system",
            summary,
        )
    }

    @Test
    fun routeSummaryShowsOpenAiOfficialDeveloperField() {
        val summary = modelOption(
            providerType = LlmProvider.OpenAiCompatible,
            baseUrl = "https://api.openai.com/v1",
            modelId = "gpt-5.4",
        ).routeSummaryLabel(isChinese = false)

        assertEquals(
            "Route: api.openai.com/v1 · Chat · messages.developer → messages[{role=developer,content}]",
            summary,
        )
    }

    @Test
    fun routeSummaryHonorsChatInstructionRoleOverride() {
        val forcedSystem = modelOption(
            providerType = LlmProvider.OpenAiCompatible,
            baseUrl = "https://api.openai.com/v1",
            modelId = "gpt-5.4",
            openAiChatInstructionRole = OpenAiChatInstructionRole.System,
        ).routeSummaryLabel(isChinese = false)
        val forcedDeveloper = modelOption(
            providerType = LlmProvider.OpenAiCompatible,
            baseUrl = "https://proxy.example.com/v1",
            modelId = "gpt-compatible",
            openAiChatInstructionRole = OpenAiChatInstructionRole.Developer,
        ).routeSummaryLabel(isChinese = false)

        assertEquals(
            "Route: api.openai.com/v1 · Chat · messages.system → messages[{role=system,content}]",
            forcedSystem,
        )
        assertEquals(
            "Route: proxy.example.com/v1 · Chat · messages.developer → messages[{role=developer,content}]",
            forcedDeveloper,
        )
    }

    @Test
    fun parameterSummaryShowsEffectiveSelectedValues() {
        val option = modelOption(
            temperature = 0.2,
            topP = 1.0,
            maxTokens = 8192,
            reasoningEffort = "high",
            verbosity = "low",
            stopSequences = listOf("END", "STOP"),
        )

        assertEquals(
            "参数：temp 0.2 · top_p 1 · 输出 8192 · 推理 high · 详略 low · 停止词 2",
            option.parameterSummaryLabel(isChinese = true),
        )
    }

    @Test
    fun parameterSummaryFallsBackToModelDefaults() {
        val option = modelOption(
            support = ModelParameterSupport(
                temperature = false,
                topP = false,
                maxTokens = false,
                reasoningEffort = false,
                verbosity = false,
                toolCalling = false,
                parallelToolCalls = false,
            ),
            toolCalling = false,
            parallelToolCalls = false,
        )

        assertEquals("Params: model defaults", option.parameterSummaryLabel(isChinese = false))
    }

    private fun modelOption(
        support: ModelParameterSupport = ModelParameterSupport(verbosity = true, stopSequences = true),
        providerType: LlmProvider = LlmProvider.AnyRouter,
        apiKey: String = "",
        baseUrl: String = "https://anyrouter.top/v1",
        modelId: String = "gpt-5.5",
        openAiChatInstructionRole: OpenAiChatInstructionRole = OpenAiChatInstructionRole.Auto,
        temperature: Double? = null,
        topP: Double? = null,
        maxTokens: Int? = null,
        reasoningEffort: String = "",
        verbosity: String = "",
        stopSequences: List<String> = emptyList(),
        toolCalling: Boolean = support.toolCalling,
        parallelToolCalls: Boolean = support.parallelToolCalls,
    ): ProviderModelOption = ProviderModelOption(
        key = "provider::$modelId",
        providerConfigId = "provider",
        providerId = "anyrouter",
        providerName = "AnyRouter (Codex/Claude)",
        providerType = providerType,
        apiKey = apiKey,
        baseUrl = baseUrl,
        modelId = modelId,
        customHeaders = emptyList(),
        parameters = support,
        basicFunctionCallingCompatibilityMode = false,
        openAiChatInstructionRole = openAiChatInstructionRole,
        temperature = temperature,
        topP = topP,
        maxTokens = maxTokens,
        reasoningEffort = reasoningEffort,
        verbosity = verbosity,
        stopSequences = stopSequences,
        toolCalling = toolCalling,
        parallelToolCalls = parallelToolCalls,
        fullLabel = "anyrouter/$modelId",
        chatLabel = modelId,
    )
}
