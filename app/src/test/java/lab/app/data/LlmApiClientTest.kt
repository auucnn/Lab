package lab.app.data

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LlmApiClientTest {
    @Test
    fun fetchModelsIncludesLabUserAgentAndCustomHeaders() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody("""{"data":[{"id":"gpt-test"}]}""")
        )
        server.start()

        try {
            val result = LlmApiClient.fetchModels(
                LlmProviderConfig(
                    providerId = "openai",
                    name = "OpenAI",
                    providerType = LlmProvider.OpenAiCompatible,
                    apiKey = "test-key",
                    baseUrl = server.url("/v1").toString(),
                    modelId = "gpt-test",
                    customHeaders = listOf(LlmCustomHeader("X-Lab-Test", "models")),
                )
            )

            assertEquals(listOf("gpt-test"), result.models)
            val request = server.takeRequest()
            assertEquals(LabLlmUserAgent, request.getHeader("User-Agent"))
            assertEquals("models", request.getHeader("X-Lab-Test"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun fetchModelsDerivesCapabilitiesFromSupportedParameterMetadata() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "data": [
                        {
                          "id": "openrouter/model",
                          "supported_parameters": [
                            "tools",
                            "tool_choice",
                            "temperature",
                            "top_p",
                            "max_tokens",
                            "reasoning",
                            "stop"
                          ]
                        }
                      ]
                    }
                    """.trimIndent(),
                )
        )
        server.start()

        try {
            val result = LlmApiClient.fetchModels(
                LlmProviderConfig(
                    providerId = "openrouter",
                    name = "OpenRouter",
                    providerType = LlmProvider.OpenAiCompatible,
                    apiKey = "test-key",
                    baseUrl = server.url("/v1").toString(),
                    modelId = "openrouter/model",
                )
            )

            val support = result.capabilities.single().parameters

            assertEquals(listOf("openrouter/model"), result.models)
            assertTrue(support.temperature)
            assertTrue(support.topP)
            assertTrue(support.maxTokens)
            assertTrue(support.reasoningEffort)
            assertTrue(support.stopSequences)
            assertTrue(support.toolCalling)
            assertFalse(support.presencePenalty)
            assertFalse(support.frequencyPenalty)
            assertFalse(support.seed)
            assertFalse(support.parallelToolCalls)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun fetchModelsDerivesCapabilitiesFromNestedBooleanMetadata() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "data": [
                        {
                          "id": "gpt-meta",
                          "capabilities": {
                            "temperature": false,
                            "top_p": true,
                            "max_tokens": true,
                            "reasoning_effort": true,
                            "tools": true,
                            "parallel_tool_calls": false
                          }
                        }
                      ]
                    }
                    """.trimIndent(),
                )
        )
        server.start()

        try {
            val result = LlmApiClient.fetchModels(
                LlmProviderConfig(
                    providerId = "meta",
                    name = "Meta",
                    providerType = LlmProvider.OpenAiCompatible,
                    apiKey = "test-key",
                    baseUrl = server.url("/v1").toString(),
                    modelId = "gpt-meta",
                )
            )

            val support = result.capabilities.single().parameters

            assertFalse(support.temperature)
            assertTrue(support.topP)
            assertTrue(support.maxTokens)
            assertTrue(support.reasoningEffort)
            assertTrue(support.toolCalling)
            assertFalse(support.parallelToolCalls)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun openAiCompatibleFetchModelsReadsPaginatedCatalog() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "data": [{ "id": "gpt-a", "supported_parameters": ["temperature"] }],
                      "has_more": true,
                      "last_id": "gpt-a"
                    }
                    """.trimIndent(),
                )
        )
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "data": [{ "id": "gpt-b", "supported_parameters": ["tools", "parallel_tool_calls"] }],
                      "has_more": false
                    }
                    """.trimIndent(),
                )
        )
        server.start()

        try {
            val result = LlmApiClient.fetchModels(
                LlmProviderConfig(
                    providerId = "paged",
                    name = "Paged",
                    providerType = LlmProvider.OpenAiCompatible,
                    apiKey = "test-key",
                    baseUrl = server.url("/v1").toString(),
                    modelId = "gpt-a",
                )
            )

            assertEquals(listOf("gpt-a", "gpt-b"), result.models)
            assertTrue(result.capabilities.first { it.modelId == "gpt-a" }.parameters.temperature)
            assertFalse(result.capabilities.first { it.modelId == "gpt-a" }.parameters.toolCalling)
            assertTrue(result.capabilities.first { it.modelId == "gpt-b" }.parameters.toolCalling)
            assertTrue(result.capabilities.first { it.modelId == "gpt-b" }.parameters.parallelToolCalls)
            assertEquals("/v1/models", server.takeRequest().path)
            assertEquals("/v1/models?after=gpt-a", server.takeRequest().path)
        } finally {
            server.shutdown()
        }
    }


    @Test
    fun geminiDeveloperFetchesModelsFromModelsEndpoint() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "models": [
                        {
                          "name": "models/gemini-custom",
                          "supportedGenerationMethods": ["generateContent", "streamGenerateContent"]
                        },
                        {
                          "name": "models/embedding-only",
                          "supportedGenerationMethods": ["embedContent"]
                        }
                      ]
                    }
                    """.trimIndent()
                )
        )
        server.start()

        try {
            val result = LlmApiClient.fetchModels(
                LlmProviderConfig(
                    providerId = "gemini",
                    name = "Gemini",
                    providerType = LlmProvider.VertexExpress,
                    apiKey = "test-key",
                    baseUrl = server.url("/v1beta").toString(),
                    modelId = "gemini-2.5-flash",
                )
            )

            assertEquals(null, result.error)
            assertEquals(listOf("gemini-custom"), result.models)
            assertFalse(result.models.contains("embedding-only"))
            assertFalse(result.models.contains("gemini-2.5-flash"))
            assertTrue(result.capabilities.first { it.modelId == "gemini-custom" }.parameters.temperature)
            assertFalse(result.capabilities.first { it.modelId == "gemini-custom" }.parameters.reasoningEffort)
            val request = server.takeRequest()
            assertEquals("/v1beta/models?key=test-key", request.path)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun grokFetchModelsFallsBackToConfiguredModelsWhenEndpointFails() = runBlocking {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(404).setBody("not found"))
        server.start()

        try {
            val result = LlmApiClient.fetchModels(
                LlmProviderConfig(
                    providerId = "grok",
                    name = "Grok",
                    providerType = LlmProvider.GrokChat,
                    apiKey = "test-key",
                    baseUrl = server.url("/v1").toString(),
                    modelId = "grok-4",
                    manualModelIds = listOf("grok-custom"),
                )
            )

            assertEquals(listOf("grok-4", "grok-custom"), result.models)
            assertEquals("not found", result.error)
            assertTrue(result.capabilities.first { it.modelId == "grok-4" }.parameters.reasoningEffort)
            assertEquals("/v1/models", server.takeRequest().path)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun deepSeekFetchModelsUsesOfficialModelsEndpointAndCapabilities() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "object": "list",
                      "data": [
                        { "id": "deepseek-chat", "object": "model", "owned_by": "deepseek" },
                        { "id": "deepseek-v4-flash", "object": "model", "owned_by": "deepseek" },
                        { "id": "deepseek-v4-pro", "object": "model", "owned_by": "deepseek" }
                      ]
                    }
                    """.trimIndent()
                )
        )
        server.start()

        try {
            val result = LlmApiClient.fetchModels(
                LlmProviderConfig(
                    providerId = "deepseek",
                    name = "DeepSeek",
                    providerType = LlmProvider.DeepSeekChat,
                    apiKey = "test-key",
                    baseUrl = server.url("/").toString(),
                    modelId = "deepseek-v4-pro",
                )
            )

            assertEquals(listOf("deepseek-v4-pro", "deepseek-v4-flash", "deepseek-chat"), result.models)
            assertFalse(result.capabilities.first { it.modelId == "deepseek-v4-pro" }.parameters.reasoningEffort)
            assertFalse(result.capabilities.first { it.modelId == "deepseek-v4-pro" }.parameters.parallelToolCalls)
            assertEquals("/models", server.takeRequest().path)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun anyRouterFetchModelsKeepsOnlyLatestRollingAliases() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "data": [
                        { "id": "claude-opus-4-5-20251101" },
                        { "id": "claude-opus-4-7" },
                        { "id": "opus4.8" },
                        { "id": "claude-opus-4-8" },
                        { "id": "gpt-5.4" },
                        { "id": "gpt-5-codex" },
                        { "id": "gpt-5.5" },
                        { "id": "claude-haiku-4-5-20251001" }
                      ]
                    }
                    """.trimIndent()
                )
        )
        server.start()

        try {
            val result = LlmApiClient.fetchModels(
                LlmProviderConfig(
                    providerId = "anyrouter",
                    name = "AnyRouter",
                    providerType = LlmProvider.AnyRouter,
                    apiKey = "test-key",
                    baseUrl = server.url("/v1").toString(),
                    modelId = "gpt-5.5",
                )
            )

            assertEquals(null, result.error)
            assertEquals("gpt-5.5", result.models[0])
            assertEquals("claude-opus-4-8", result.models[1])
            assertFalse(result.models.contains("gpt-5.4"))
            assertFalse(result.models.contains("gpt-5-codex"))
            assertFalse(result.models.contains("claude-opus-4-5-20251101"))
            assertFalse(result.models.contains("claude-opus-4-7"))
            assertTrue(result.capabilities.first { it.modelId == "claude-opus-4-8" }.parameters.reasoningEffort)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun anyRouterFetchModelsFallsBackToCodexAndClaudeDefaults() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .setResponseCode(500)
                .addHeader("Content-Type", "application/json")
                .setBody("""{"error":"catalog unavailable"}""")
        )
        server.start()

        try {
            val result = LlmApiClient.fetchModels(
                LlmProviderConfig(
                    providerId = "anyrouter",
                    name = "AnyRouter",
                    providerType = LlmProvider.AnyRouter,
                    apiKey = "test-key",
                    baseUrl = server.url("/v1").toString(),
                    modelId = "gpt-5.5",
                )
            )

            assertEquals(listOf("gpt-5.5", "claude-opus-4-8"), result.models)
            assertEquals("{\"error\":\"catalog unavailable\"}", result.error)
            assertTrue(result.capabilities.first { it.modelId == "gpt-5.5" }.parameters.verbosity)
            assertTrue(result.capabilities.first { it.modelId == "claude-opus-4-8" }.parameters.reasoningEffort)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun openAiCompatibleFetchModelsReadsNextLinkHeader() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .addHeader("Link", """</v1/models?page=2>; rel="next"""")
                .setBody("""{ "data": [{ "id": "gpt-a" }] }""")
        )
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody("""{ "data": [{ "id": "gpt-b" }] }""")
        )
        server.start()

        try {
            val result = LlmApiClient.fetchModels(
                LlmProviderConfig(
                    providerId = "link",
                    name = "Link",
                    providerType = LlmProvider.OpenAiCompatible,
                    apiKey = "test-key",
                    baseUrl = server.url("/v1").toString(),
                    modelId = "gpt-a",
                )
            )

            assertEquals(listOf("gpt-a", "gpt-b"), result.models)
            assertEquals("/v1/models", server.takeRequest().path)
            assertEquals("/v1/models?page=2", server.takeRequest().path)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun anthropicFetchModelsReadsAfterIdPagination() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "data": [{ "id": "claude-a" }],
                      "has_more": true,
                      "last_id": "claude-a"
                    }
                    """.trimIndent(),
                )
        )
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody("""{ "data": [{ "id": "claude-b" }], "has_more": false }""")
        )
        server.start()

        try {
            val result = LlmApiClient.fetchModels(
                LlmProviderConfig(
                    providerId = "anthropic",
                    name = "Anthropic",
                    providerType = LlmProvider.AnthropicMessages,
                    apiKey = "test-key",
                    baseUrl = server.url("/v1").toString(),
                    modelId = "claude-a",
                )
            )

            assertEquals(listOf("claude-a", "claude-b"), result.models)
            assertEquals("/v1/models", server.takeRequest().path)
            assertEquals("/v1/models?after_id=claude-a", server.takeRequest().path)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun geminiDeveloperFetchModelsReadsPageTokens() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "models": [
                        {
                          "name": "models/gemini-2.5-flash",
                          "supportedGenerationMethods": ["generateContent"]
                        }
                      ],
                      "nextPageToken": "page-2"
                    }
                    """.trimIndent(),
                )
        )
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "models": [
                        {
                          "name": "models/gemini-3-pro-preview",
                          "supportedGenerationMethods": ["streamGenerateContent"]
                        }
                      ]
                    }
                    """.trimIndent(),
                )
        )
        server.start()

        try {
            val result = LlmApiClient.fetchModels(
                LlmProviderConfig(
                    providerId = "gemini",
                    name = "Gemini",
                    providerType = LlmProvider.VertexExpress,
                    apiKey = "test-key",
                    baseUrl = server.url("/v1beta").toString(),
                    modelId = "gemini-2.5-flash",
                )
            )

            assertEquals(listOf("gemini-3-pro-preview", "gemini-2.5-flash"), result.models)
            assertEquals("/v1beta/models?key=test-key", server.takeRequest().path)
            assertEquals("/v1beta/models?key=test-key&pageToken=page-2", server.takeRequest().path)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun vertexOfficialEndpointUsesConfiguredModelsWithoutStaticCatalog() = runBlocking {
        val result = LlmApiClient.fetchModels(
            LlmProviderConfig(
                providerId = "vertex",
                name = "Vertex",
                providerType = LlmProvider.VertexExpress,
                apiKey = "test-key",
                baseUrl = "https://aiplatform.googleapis.com/v1/",
                modelId = "gemini-2.5-flash",
            )
        )

        assertEquals(null, result.error)
        assertEquals(listOf("gemini-2.5-flash"), result.models)
        assertFalse(result.models.contains("gemini-3.1-pro-preview"))
    }

    @Test
    fun vertexRegionalOfficialEndpointUsesConfiguredModelsWithoutStaticCatalog() = runBlocking {
        val result = LlmApiClient.fetchModels(
            LlmProviderConfig(
                providerId = "vertex",
                name = "Vertex",
                providerType = LlmProvider.VertexExpress,
                apiKey = "test-key",
                baseUrl = "https://us-central1-aiplatform.googleapis.com/v1",
                modelId = "gemini-2.5-flash",
            )
        )

        assertEquals(listOf("gemini-2.5-flash"), result.models)
        assertFalse(result.models.contains("gemini-3.1-flash-lite-preview"))
    }

    @Test
    fun vertexCustomEndpointDoesNotIncludeOfficialPreviewPatch() = runBlocking {
        val result = LlmApiClient.fetchModels(
            LlmProviderConfig(
                providerId = "vertex",
                name = "Vertex",
                providerType = LlmProvider.VertexExpress,
                apiKey = "test-key",
                baseUrl = "https://vertex-proxy.example.com/v1",
                modelId = "gemini-2.5-flash",
            )
        )

        assertFalse(result.models.contains("gemini-3.1-pro-preview"))
        assertFalse(result.models.contains("gemini-3-flash-preview"))
        assertFalse(result.models.contains("gemini-3.1-flash-lite-preview"))
    }
}
