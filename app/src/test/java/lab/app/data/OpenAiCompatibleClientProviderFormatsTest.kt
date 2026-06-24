package lab.app.data

import kotlinx.coroutines.runBlocking
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class OpenAiCompatibleClientProviderFormatsTest {
    private val client = OpenAiCompatibleClient()

    @Test
    fun officialOpenAiEndpointRequiresApiKeyBeforeRequest() = runBlocking {
        val result = client.createChatCompletion(
            settings = AppSettings(
                provider = LlmProvider.OpenAiCompatible,
                apiKey = "",
                baseUrl = "https://api.openai.com/v1",
                modelId = "gpt-5.4",
            ),
            systemPrompt = "",
            conversation = listOf(
                JSONObject().apply {
                    put("role", "user")
                    put("content", "Hello")
                }
            ),
        )

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("API Key"))
    }


    @Test
    fun remoteHttpModelEndpointIsRejectedBeforeRequest() = runBlocking {
        val result = client.createChatCompletion(
            settings = AppSettings(
                provider = LlmProvider.OpenAiCompatible,
                apiKey = "test-key",
                baseUrl = "http://api.example.com/v1",
                modelId = "gpt-test",
            ),
            systemPrompt = "",
            conversation = listOf(
                JSONObject().apply {
                    put("role", "user")
                    put("content", "Hello")
                }
            ),
        )

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("HTTPS/TLS"))
    }

    @Test
    fun basicCompatibilityModeUsesMinimalChatCompletionTools() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "choices": [
                        {
                          "message": {
                            "role": "assistant",
                            "content": "Done."
                          }
                        }
                      ]
                    }
                    """.trimIndent()
                )
        )
        server.start()

        try {
            val settings = AppSettings(
                provider = LlmProvider.OpenAiCompatible,
                apiKey = "test-key",
                baseUrl = server.url("/v1").toString(),
                modelId = "deepseek-v4",
                basicFunctionCallingCompatibilityMode = true,
            )
            val conversation = client.buildConversation(
                settings = settings,
                messages = listOf(LlmMessage("user", listOf(LlmTextPart("Read README.md")))),
            )

            val result = client.createChatCompletion(
                settings = settings,
                systemPrompt = "Be concise.",
                conversation = conversation,
                tools = listOf(readTool()),
                toolChoice = "required",
                parallelToolCalls = true,
            ).getOrThrow()

            assertEquals("Done.", result.assistantText)

            val request = server.takeRequest()
            assertEquals("/v1/chat/completions", request.path)
            val payload = JSONObject(request.body.readUtf8())
            assertEquals("auto", payload.getString("tool_choice"))
            assertFalse(payload.has("parallel_tool_calls"))

            val tool = payload.getJSONArray("tools").getJSONObject(0)
            assertEquals("function", tool.getString("type"))
            assertFalse(tool.has("strict"))
            val function = tool.getJSONObject("function")
            assertEquals("read", function.getString("name"))
            assertFalse(function.has("strict"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun chatCompletionParsesOpenAiTokenUsage() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "choices": [
                        {
                          "message": {
                            "role": "assistant",
                            "content": "Done."
                          }
                        }
                      ],
                      "usage": {
                        "prompt_tokens": 11,
                        "completion_tokens": 7,
                        "total_tokens": 18,
                        "completion_tokens_details": {
                          "reasoning_tokens": 3
                        },
                        "prompt_tokens_details": {
                          "cached_tokens": 5
                        }
                      }
                    }
                    """.trimIndent()
                )
        )
        server.start()

        try {
            val result = client.createChatCompletion(
                settings = AppSettings(
                    provider = LlmProvider.OpenAiCompatible,
                    apiKey = "test-key",
                    baseUrl = server.url("/v1").toString(),
                    modelId = "gpt-test",
                ),
                systemPrompt = "",
                conversation = listOf(
                    JSONObject().apply {
                        put("role", "user")
                        put("content", "Hello")
                    }
                ),
            ).getOrThrow()

            val usage = result.tokenUsage!!
            assertEquals(11L, usage.inputTokens)
            assertEquals(7L, usage.outputTokens)
            assertEquals(18L, usage.totalTokens)
            assertEquals(3L, usage.reasoningTokens)
            assertEquals(5L, usage.cachedInputTokens)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun vertexGenerateContentParsesTokenUsage() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "candidates": [
                        {
                          "content": {
                            "role": "model",
                            "parts": [
                              { "text": "Done." }
                            ]
                          }
                        }
                      ],
                      "usageMetadata": {
                        "promptTokenCount": 13,
                        "candidatesTokenCount": 8,
                        "totalTokenCount": 21,
                        "cachedContentTokenCount": 4
                      }
                    }
                    """.trimIndent()
                )
        )
        server.start()

        try {
            val result = client.createChatCompletion(
                settings = AppSettings(
                    provider = LlmProvider.VertexExpress,
                    apiKey = "test-key",
                    baseUrl = server.url("/v1").toString(),
                    modelId = "gemini-test",
                ),
                systemPrompt = "",
                conversation = listOf(
                    JSONObject().apply {
                        put("role", "user")
                        put("parts", org.json.JSONArray().put(JSONObject().put("text", "Hello")))
                    }
                ),
            ).getOrThrow()

            val usage = result.tokenUsage!!
            assertEquals(13L, usage.inputTokens)
            assertEquals(8L, usage.outputTokens)
            assertEquals(21L, usage.totalTokens)
            assertEquals(4L, usage.cachedInputTokens)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun llmRequestsIncludeLabUserAgentAndCustomHeaders() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "choices": [
                        {
                          "message": {
                            "role": "assistant",
                            "content": "Done."
                          }
                        }
                      ]
                    }
                    """.trimIndent()
                )
        )
        server.start()

        try {
            val settings = AppSettings(
                provider = LlmProvider.OpenAiCompatible,
                apiKey = "test-key",
                baseUrl = server.url("/v1").toString(),
                modelId = "gpt-test",
                customHeaders = listOf(
                    LlmCustomHeader("X-Lab-Test", "enabled"),
                ),
            )

            client.createChatCompletion(
                settings = settings,
                systemPrompt = "",
                conversation = listOf(
                    JSONObject().apply {
                        put("role", "user")
                        put("content", "Hello")
                    }
                ),
            ).getOrThrow()

            val request = server.takeRequest()
            assertEquals(LabLlmUserAgent, request.getHeader("User-Agent"))
            assertEquals("enabled", request.getHeader("X-Lab-Test"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun disableReasoningAddsDeepSeekThinkingDisabledParameter() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "choices": [
                        {
                          "message": {
                            "role": "assistant",
                            "content": "Title"
                          }
                        }
                      ]
                    }
                    """.trimIndent()
                )
        )
        server.start()

        try {
            val settings = AppSettings(
                provider = LlmProvider.OpenAiCompatible,
                apiKey = "test-key",
                baseUrl = server.url("/v1").toString(),
                modelId = "deepseek-v4-flash",
            )

            client.createChatCompletion(
                settings = settings,
                systemPrompt = "",
                conversation = listOf(
                    JSONObject().apply {
                        put("role", "user")
                        put("content", "Summarize")
                    }
                ),
                disableReasoning = true,
            ).getOrThrow()

            val payload = JSONObject(server.takeRequest().body.readUtf8())
            assertEquals("disabled", payload.getJSONObject("thinking").getString("type"))
            assertFalse(payload.has("reasoning"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun disableReasoningAddsOpenRouterReasoningNoneParameter() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "choices": [
                        {
                          "message": {
                            "role": "assistant",
                            "content": "Title"
                          }
                        }
                      ]
                    }
                    """.trimIndent()
                )
        )
        server.start()

        try {
            val settings = AppSettings(
                provider = LlmProvider.OpenAiCompatible,
                apiKey = "test-key",
                baseUrl = server.url("/v1").toString(),
                modelId = "openrouter/reasoning-model",
            )

            client.createChatCompletion(
                settings = settings,
                systemPrompt = "",
                conversation = listOf(
                    JSONObject().apply {
                        put("role", "user")
                        put("content", "Summarize")
                    }
                ),
                disableReasoning = true,
            ).getOrThrow()

            val payload = JSONObject(server.takeRequest().body.readUtf8())
            assertEquals("none", payload.getJSONObject("reasoning").getString("effort"))
            assertFalse(payload.has("thinking"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun disableReasoningDowngradesOpenAiResponsesReasoningEffort() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "output": [
                        {
                          "type": "message",
                          "role": "assistant",
                          "content": [
                            { "type": "output_text", "text": "Title" }
                          ]
                        }
                      ]
                    }
                    """.trimIndent()
                )
        )
        server.start()

        try {
            val settings = AppSettings(
                provider = LlmProvider.OpenAiResponses,
                apiKey = "test-key",
                baseUrl = server.url("/v1").toString(),
                modelId = "gpt-5.4",
                reasoningEffort = "xhigh",
            )

            client.createChatCompletion(
                settings = settings,
                systemPrompt = "",
                conversation = listOf(
                    JSONObject().apply {
                        put("type", "message")
                        put("role", "user")
                        put(
                            "content",
                            JSONArray().put(
                                JSONObject()
                                    .put("type", "input_text")
                                    .put("text", "Summarize")
                            )
                        )
                    }
                ),
                disableReasoning = true,
            ).getOrThrow()

            val payload = JSONObject(server.takeRequest().body.readUtf8())
            val reasoning = payload.getJSONObject("reasoning")

            assertEquals("none", reasoning.getString("effort"))
            assertFalse(reasoning.has("summary"))
            assertFalse(payload.has("reasoning_effort"))
            assertFalse(payload.has("thinking"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun disableReasoningDowngradesAnyRouterCodexReasoningEffort() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "output": [
                        {
                          "type": "message",
                          "role": "assistant",
                          "content": [
                            { "type": "output_text", "text": "Title" }
                          ]
                        }
                      ]
                    }
                    """.trimIndent()
                )
        )
        server.start()

        try {
            val settings = AppSettings(
                provider = LlmProvider.AnyRouter,
                apiKey = "test-key",
                baseUrl = server.url("/v1").toString(),
                modelId = "gpt5.5",
                reasoningEffort = "xhigh",
                verbosity = "high",
            )
            val conversation = client.buildConversation(
                settings = settings,
                messages = listOf(LlmMessage("user", listOf(LlmTextPart("Summarize")))),
            )

            client.createChatCompletion(
                settings = settings,
                systemPrompt = "",
                conversation = conversation,
                disableReasoning = true,
            ).getOrThrow()

            val request = server.takeRequest()
            val payload = JSONObject(request.body.readUtf8())
            val reasoning = payload.getJSONObject("reasoning")

            assertEquals("/v1/responses", request.path)
            assertEquals(AnyRouterCodexOriginator, request.getHeader("originator"))
            assertEquals("gpt-5.5", payload.getString("model"))
            assertEquals(true, payload.getBoolean("stream"))
            assertEquals("none", reasoning.getString("effort"))
            assertFalse(reasoning.has("summary"))
            assertFalse(payload.has("reasoning_effort"))
            assertFalse(payload.has("thinking"))
            assertEquals("reasoning.encrypted_content", payload.getJSONArray("include").getString(0))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun disableReasoningOmitsUnsupportedOpenAiChatReasoningParameter() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody("""{"choices":[{"message":{"role":"assistant","content":"Title"}}]}""")
        )
        server.start()

        try {
            val settings = AppSettings(
                provider = LlmProvider.OpenAiCompatible,
                apiKey = "test-key",
                baseUrl = server.url("/v1").toString(),
                modelId = "gpt-safe",
                reasoningEffort = "xhigh",
            )

            client.createChatCompletion(
                settings = settings,
                systemPrompt = "",
                conversation = listOf(
                    JSONObject().apply {
                        put("role", "user")
                        put("content", "Summarize")
                    }
                ),
                disableReasoning = true,
            ).getOrThrow()

            val payload = JSONObject(server.takeRequest().body.readUtf8())
            assertFalse(payload.has("reasoning_effort"))
            assertFalse(payload.has("reasoning"))
            assertFalse(payload.has("thinking"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun disableReasoningOmitsUnsupportedOpenAiResponsesReasoningParameter() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody("""{"output":[{"type":"message","content":[{"type":"output_text","text":"Title"}]}]}""")
        )
        server.start()

        try {
            val settings = AppSettings(
                provider = LlmProvider.OpenAiResponses,
                apiKey = "test-key",
                baseUrl = server.url("/v1").toString(),
                modelId = "gpt-safe",
                reasoningEffort = "xhigh",
            )

            client.createChatCompletion(
                settings = settings,
                systemPrompt = "",
                conversation = client.buildConversation(
                    settings = settings,
                    messages = listOf(LlmMessage("user", listOf(LlmTextPart("Summarize")))),
                ),
                disableReasoning = true,
            ).getOrThrow()

            val payload = JSONObject(server.takeRequest().body.readUtf8())
            assertFalse(payload.has("reasoning"))
            assertFalse(payload.has("reasoning_effort"))
            assertFalse(payload.has("thinking"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun openAiResponsesUsesResponsesEndpointAndToolShape() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "output": [
                        {
                          "type": "message",
                          "role": "assistant",
                          "content": [
                            { "type": "output_text", "text": "I'll read it." }
                          ]
                        },
                        {
                          "type": "function_call",
                          "call_id": "call_1",
                          "name": "read",
                          "arguments": "{\"path\":\"README.md\"}"
                        }
                      ]
                    }
                    """.trimIndent()
                )
        )
        server.start()

        try {
            val settings = AppSettings(
                provider = LlmProvider.OpenAiResponses,
                apiKey = "test-key",
                baseUrl = server.url("/v1").toString(),
                modelId = "gpt-5.4",
            )
            val conversation = client.buildConversation(
                settings = settings,
                messages = listOf(LlmMessage("user", listOf(LlmTextPart("Read README.md")))),
            )

            val result = client.createChatCompletion(
                settings = settings,
                systemPrompt = "Be concise.",
                conversation = conversation,
                tools = listOf(readTool()),
                parallelToolCalls = true,
            ).getOrThrow()

            assertEquals("I'll read it.", result.assistantText)
            assertEquals("read", result.toolCalls.single().name)
            assertEquals("""{"path":"README.md"}""", result.toolCalls.single().arguments)

            val request = server.takeRequest()
            assertEquals("/v1/responses", request.path)
            assertEquals("Bearer test-key", request.getHeader("Authorization"))

            val payload = JSONObject(request.body.readUtf8())
            assertEquals(false, payload.getBoolean("store"))
            assertEquals("Be concise.", payload.getString("instructions"))
            assertFalse(payload.getString("instructions").contains("交付前"))
            assertEquals(
                "input_text",
                payload.getJSONArray("input")
                    .getJSONObject(0)
                    .getJSONArray("content")
                    .getJSONObject(0)
                    .getString("type"),
            )
            val tool = payload.getJSONArray("tools").getJSONObject(0)
            assertEquals("function", tool.getString("type"))
            assertEquals("read", tool.getString("name"))
            assertFalse(tool.has("function"))
            assertEquals(true, payload.getBoolean("parallel_tool_calls"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun anthropicToolResultsAreGroupedIntoOneUserMessage() {
        val settings = AppSettings(
            provider = LlmProvider.AnthropicMessages,
            apiKey = "test-key",
            baseUrl = "https://api.anthropic.com/v1",
            modelId = "claude-sonnet-4-5",
        )

        val messages = client.buildToolResultMessages(
            settings = settings,
            results = listOf(
                ChatCompletionToolResult("toolu_1", "read", """{"ok":true}"""),
                ChatCompletionToolResult("toolu_2", "ls", """{"files":[]}"""),
            ),
        )

        assertEquals(1, messages.size)
        val message = messages.single()
        assertEquals("user", message.getString("role"))
        val content = message.getJSONArray("content")
        assertEquals(2, content.length())
        assertEquals("tool_result", content.getJSONObject(0).getString("type"))
        assertEquals("toolu_1", content.getJSONObject(0).getString("tool_use_id"))
        assertEquals("toolu_2", content.getJSONObject(1).getString("tool_use_id"))
    }

    @Test
    fun anthropicMessagesUsesMessagesEndpointAndToolShape() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "role": "assistant",
                      "content": [
                        { "type": "text", "text": "I'll read it." },
                        {
                          "type": "tool_use",
                          "id": "toolu_1",
                          "name": "read",
                          "input": { "path": "README.md" }
                        }
                      ]
                    }
                    """.trimIndent()
                )
        )
        server.start()

        try {
            val settings = AppSettings(
                provider = LlmProvider.AnthropicMessages,
                apiKey = "test-key",
                baseUrl = server.url("/v1").toString(),
                modelId = "claude-3-5-sonnet-20241022",
            )
            val conversation = client.buildConversation(
                settings = settings,
                messages = listOf(LlmMessage("user", listOf(LlmTextPart("Read README.md")))),
            )

            val result = client.createChatCompletion(
                settings = settings,
                systemPrompt = "Be concise.",
                conversation = conversation,
                tools = listOf(readTool()),
            ).getOrThrow()

            assertEquals("I'll read it.", result.assistantText)
            assertEquals("read", result.toolCalls.single().name)
            assertEquals("""{"path":"README.md"}""", result.toolCalls.single().arguments)

            val request = server.takeRequest()
            assertEquals("/v1/messages", request.path)
            assertEquals("test-key", request.getHeader("x-api-key"))
            assertEquals("2023-06-01", request.getHeader("anthropic-version"))

            val payload = JSONObject(request.body.readUtf8())
            assertEquals("Be concise.", payload.getString("system"))
            assertFalse(payload.getString("system").contains("交付前"))
            assertEquals(4096, payload.getInt("max_tokens"))
            assertEquals(
                "text",
                payload.getJSONArray("messages")
                    .getJSONObject(0)
                    .getJSONArray("content")
                    .getJSONObject(0)
                    .getString("type"),
            )
            val tool = payload.getJSONArray("tools").getJSONObject(0)
            assertEquals("read", tool.getString("name"))
            assertEquals("object", tool.getJSONObject("input_schema").getString("type"))
            assertFalse(tool.has("function"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun anthropicStreamingToolUseKeepsInputJsonDeltaArguments() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "text/event-stream")
                .setBody(
                    """
                    data: {"type":"message_start","message":{"role":"assistant","content":[]}}

                    data: {"type":"content_block_start","index":0,"content_block":{"type":"tool_use","id":"toolu_1","name":"read","input":{}}}

                    data: {"type":"content_block_delta","index":0,"delta":{"type":"input_json_delta","partial_json":"{\"path\":\"README.md\"}"}}

                    data: {"type":"content_block_stop","index":0}

                    data: {"type":"message_stop"}

                    """.trimIndent()
                )
        )
        server.start()

        try {
            val settings = AppSettings(
                provider = LlmProvider.AnthropicMessages,
                apiKey = "test-key",
                baseUrl = server.url("/v1").toString(),
                modelId = "claude-3-5-sonnet-20241022",
            )
            val conversation = client.buildConversation(
                settings = settings,
                messages = listOf(LlmMessage("user", listOf(LlmTextPart("Read README.md")))),
            )

            val result = client.streamChatCompletion(
                settings = settings,
                systemPrompt = "Be concise.",
                conversation = conversation,
                tools = listOf(readTool()),
            ).getOrThrow()

            assertEquals("read", result.toolCalls.single().name)
            assertEquals("README.md", JSONObject(result.toolCalls.single().arguments).getString("path"))

            val request = server.takeRequest()
            assertEquals("/v1/messages", request.path)
            assertEquals("text/event-stream", request.getHeader("Accept"))
            assertEquals(true, JSONObject(request.body.readUtf8()).getBoolean("stream"))
        } finally {
            server.shutdown()
        }
    }


    @Test
    fun openAiResponsesIncludesGenerationParameters() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "output": [
                        {
                          "type": "message",
                          "role": "assistant",
                          "content": [
                            { "type": "output_text", "text": "Done." }
                          ]
                        }
                      ]
                    }
                    """.trimIndent()
                )
        )
        server.start()

        try {
            val settings = AppSettings(
                provider = LlmProvider.OpenAiResponses,
                apiKey = "test-key",
                baseUrl = server.url("/v1").toString(),
                modelId = "gpt-5.4",
                temperature = 0.2,
                topP = 0.9,
                maxTokens = 1234,
                reasoningEffort = "high",
                verbosity = "low",
            )
            val conversation = client.buildConversation(
                settings = settings,
                messages = listOf(LlmMessage("user", listOf(LlmTextPart("Hello")))),
            )

            val result = client.createChatCompletion(
                settings = settings,
                systemPrompt = "Be concise.",
                conversation = conversation,
            ).getOrThrow()

            assertEquals("Done.", result.assistantText)
            val request = server.takeRequest()
            assertEquals("/v1/responses", request.path)
            val payload = JSONObject(request.body.readUtf8())
            assertEquals(0.2, payload.getDouble("temperature"), 0.0)
            assertEquals(0.9, payload.getDouble("top_p"), 0.0)
            assertEquals(1234, payload.getInt("max_output_tokens"))
            assertEquals("high", payload.getJSONObject("reasoning").getString("effort"))
            assertEquals("low", payload.getJSONObject("text").getString("verbosity"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun openAiResponsesExtraBodyUsesStandardLogprobFields() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody("""{"output":[{"type":"message","content":[{"type":"output_text","text":"Done."}]}]}""")
        )
        server.start()

        try {
            val settings = AppSettings(
                provider = LlmProvider.OpenAiResponses,
                apiKey = "test-key",
                baseUrl = server.url("/v1").toString(),
                modelId = "gpt-5.4",
                extraBodyJson = """{"logprobs":true,"top_logprobs":25,"include":["custom.trace"]}""",
            )
            val conversation = client.buildConversation(
                settings = settings,
                messages = listOf(LlmMessage("user", listOf(LlmTextPart("Hello")))),
            )

            client.createChatCompletion(
                settings = settings,
                systemPrompt = "Be concise.",
                conversation = conversation,
            ).getOrThrow()

            val payload = JSONObject(server.takeRequest().body.readUtf8())
            assertEquals(20, payload.getInt("top_logprobs"))
            assertFalse(payload.has("logprobs"))
            val include = payload.getJSONArray("include")
            assertEquals("custom.trace", include.getString(0))
            assertEquals(OpenAiResponsesLogprobsInclude, include.getString(1))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun openAiResponsesCoercesReasoningEffortToModelAcceptedValue() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "output": [
                        {
                          "type": "message",
                          "role": "assistant",
                          "content": [
                            { "type": "output_text", "text": "Done." }
                          ]
                        }
                      ]
                    }
                    """.trimIndent()
                )
        )
        server.start()

        try {
            val settings = AppSettings(
                provider = LlmProvider.OpenAiResponses,
                apiKey = "test-key",
                baseUrl = server.url("/v1").toString(),
                modelId = "gpt-5.1",
                reasoningEffort = "xhigh",
            )

            client.createChatCompletion(
                settings = settings,
                systemPrompt = "",
                conversation = client.buildConversation(
                    settings = settings,
                    messages = listOf(LlmMessage("user", listOf(LlmTextPart("Hello")))),
                ),
            ).getOrThrow()

            val payload = JSONObject(server.takeRequest().body.readUtf8())
            assertEquals("high", payload.getJSONObject("reasoning").getString("effort"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun openAiResponsesExtraBodyOverridesGeneratedParameters() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "output": [
                        {
                          "type": "message",
                          "role": "assistant",
                          "content": [
                            { "type": "output_text", "text": "Done." }
                          ]
                        }
                      ]
                    }
                    """.trimIndent()
                )
        )
        server.start()

        try {
            val settings = AppSettings(
                provider = LlmProvider.OpenAiResponses,
                apiKey = "test-key",
                baseUrl = server.url("/v1").toString(),
                modelId = "gpt-5.5",
                maxTokens = 1024,
                reasoningEffort = "low",
                verbosity = "medium",
                extraBodyJson = """
                    {
                      "max_output_tokens": 2048,
                      "reasoning": { "effort": "xhigh" },
                      "text": { "verbosity": "high" },
                      "service_tier": "priority"
                    }
                """.trimIndent(),
            )

            client.createChatCompletion(
                settings = settings,
                systemPrompt = "",
                conversation = client.buildConversation(
                    settings = settings,
                    messages = listOf(LlmMessage("user", listOf(LlmTextPart("Hello")))),
                ),
            ).getOrThrow()

            val payload = JSONObject(server.takeRequest().body.readUtf8())
            assertEquals(2048, payload.getInt("max_output_tokens"))
            assertEquals("xhigh", payload.getJSONObject("reasoning").getString("effort"))
            assertEquals("high", payload.getJSONObject("text").getString("verbosity"))
            assertEquals("priority", payload.getString("service_tier"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun chatCompletionsExtraBodyOverridesGeneratedParameters() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "choices": [
                        {
                          "message": {
                            "role": "assistant",
                            "content": "Done."
                          }
                        }
                      ]
                    }
                    """.trimIndent()
                )
        )
        server.start()

        try {
            val settings = AppSettings(
                provider = LlmProvider.OpenAiCompatible,
                apiKey = "test-key",
                baseUrl = server.url("/v1").toString(),
                modelId = "gpt-5.5",
                maxTokens = 1024,
                reasoningEffort = "low",
                verbosity = "low",
                extraBodyJson = """
                    {
                      "max_tokens": 4096,
                      "reasoning_effort": "xhigh",
                      "verbosity": "high",
                      "service_tier": "priority"
                    }
                """.trimIndent(),
            )

            client.createChatCompletion(
                settings = settings,
                systemPrompt = "",
                conversation = client.buildConversation(
                    settings = settings,
                    messages = listOf(LlmMessage("user", listOf(LlmTextPart("Hello")))),
                ),
            ).getOrThrow()

            val payload = JSONObject(server.takeRequest().body.readUtf8())
            assertEquals(4096, payload.getInt("max_tokens"))
            assertEquals("xhigh", payload.getString("reasoning_effort"))
            assertEquals("high", payload.getString("verbosity"))
            assertEquals("priority", payload.getString("service_tier"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun chatCompletionsIncludesSupportedVerbosityParameter() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody("""{"choices":[{"message":{"role":"assistant","content":"Done."}}]}""")
        )
        server.start()

        try {
            val settings = AppSettings(
                provider = LlmProvider.OpenAiCompatible,
                apiKey = "test-key",
                baseUrl = server.url("/v1").toString(),
                modelId = "gpt-5.5",
                verbosity = "low",
            )

            client.createChatCompletion(
                settings = settings,
                systemPrompt = "",
                conversation = client.buildConversation(
                    settings = settings,
                    messages = listOf(LlmMessage("user", listOf(LlmTextPart("Hello")))),
                ),
            ).getOrThrow()

            val payload = JSONObject(server.takeRequest().body.readUtf8())
            assertEquals("low", payload.getString("verbosity"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun openAiChatExtraBodyNormalizesLogprobParameters() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "choices": [
                        {
                          "message": {
                            "role": "assistant",
                            "content": "Done."
                          }
                        }
                      ]
                    }
                    """.trimIndent()
                )
        )
        server.start()

        try {
            val settings = AppSettings(
                provider = LlmProvider.OpenAiCompatible,
                apiKey = "test-key",
                baseUrl = server.url("/v1").toString(),
                modelId = "gpt-5.4",
                extraBodyJson = """
                    {
                      "logprobs": "not-a-boolean",
                      "top_logprobs": 99
                    }
                """.trimIndent(),
            )

            client.createChatCompletion(
                settings = settings,
                systemPrompt = "",
                conversation = client.buildConversation(
                    settings = settings,
                    messages = listOf(LlmMessage("user", listOf(LlmTextPart("Hello")))),
                ),
            ).getOrThrow()

            val payload = JSONObject(server.takeRequest().body.readUtf8())
            assertEquals(true, payload.getBoolean("logprobs"))
            assertEquals(20, payload.getInt("top_logprobs"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun openAiResponsesParsesReasoningItemsAndUsageDetails() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "output": [
                        {
                          "type": "reasoning",
                          "text": "private reasoning note",
                          "summary": [
                            { "type": "summary_text", "text": "reasoning summary" }
                          ]
                        },
                        {
                          "type": "message",
                          "role": "assistant",
                          "content": [
                            { "type": "output_text", "text": "Done." }
                          ]
                        }
                      ],
                      "usage": {
                        "input_tokens": 10,
                        "input_tokens_details": {
                          "cached_tokens": 4
                        },
                        "output_tokens": 8,
                        "output_tokens_details": {
                          "reasoning_tokens": 3
                        },
                        "total_tokens": 18
                      }
                    }
                    """.trimIndent()
                )
        )
        server.start()

        try {
            val settings = AppSettings(
                provider = LlmProvider.OpenAiResponses,
                apiKey = "test-key",
                baseUrl = server.url("/v1").toString(),
                modelId = "gpt-5.4",
            )
            val conversation = client.buildConversation(
                settings = settings,
                messages = listOf(LlmMessage("user", listOf(LlmTextPart("Hello")))),
            )

            val result = client.createChatCompletion(
                settings = settings,
                systemPrompt = "",
                conversation = conversation,
            ).getOrThrow()

            assertEquals("Done.", result.assistantText)
            assertEquals("private reasoning note", result.reasoningText)
            assertEquals("reasoning summary", result.reasoningSummaryText)
            assertEquals(10L, result.tokenUsage?.inputTokens)
            assertEquals(8L, result.tokenUsage?.outputTokens)
            assertEquals(18L, result.tokenUsage?.totalTokens)
            assertEquals(3L, result.tokenUsage?.reasoningTokens)
            assertEquals(4L, result.tokenUsage?.cachedInputTokens)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun grokUsesChatCompletionsAndGenerationParameters() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "choices": [
                        {
                          "message": {
                            "role": "assistant",
                            "content": "Done."
                          }
                        }
                      ]
                    }
                    """.trimIndent()
                )
        )
        server.start()

        try {
            val settings = AppSettings(
                provider = LlmProvider.GrokChat,
                apiKey = "test-key",
                baseUrl = server.url("/v1").toString(),
                modelId = "grok-4",
                temperature = 0.3,
                topP = 0.8,
                maxTokens = 4321,
                reasoningEffort = "medium",
                presencePenalty = 0.4,
                frequencyPenalty = 0.5,
                seed = 42,
                stopSequences = listOf("END", "STOP"),
            )
            val conversation = client.buildConversation(
                settings = settings,
                messages = listOf(LlmMessage("user", listOf(LlmTextPart("Hello")))),
            )

            val result = client.createChatCompletion(
                settings = settings,
                systemPrompt = "Be concise.",
                conversation = conversation,
            ).getOrThrow()

            assertEquals("Done.", result.assistantText)
            val request = server.takeRequest()
            assertEquals("/v1/chat/completions", request.path)
            assertEquals("Bearer test-key", request.getHeader("Authorization"))
            val payload = JSONObject(request.body.readUtf8())
            assertEquals("grok-4", payload.getString("model"))
            assertEquals("system", payload.getJSONArray("messages").getJSONObject(0).getString("role"))
            assertEquals("Be concise.", payload.getJSONArray("messages").getJSONObject(0).getString("content"))
            assertEquals(0.3, payload.getDouble("temperature"), 0.0)
            assertEquals(0.8, payload.getDouble("top_p"), 0.0)
            assertEquals(4321, payload.getInt("max_tokens"))
            assertEquals("medium", payload.getString("reasoning_effort"))
            assertEquals(0.4, payload.getDouble("presence_penalty"), 0.0)
            assertEquals(0.5, payload.getDouble("frequency_penalty"), 0.0)
            assertEquals(42, payload.getInt("seed"))
            assertEquals("END", payload.getJSONArray("stop").getString(0))
            assertEquals("STOP", payload.getJSONArray("stop").getString(1))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun openAiCompatibleCanForceDeveloperInstructionRole() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "choices": [
                        { "message": { "role": "assistant", "content": "Done." } }
                      ]
                    }
                    """.trimIndent()
                )
        )
        server.start()

        try {
            val settings = AppSettings(
                provider = LlmProvider.OpenAiCompatible,
                apiKey = "test-key",
                baseUrl = server.url("/v1").toString(),
                modelId = "gpt-compatible",
                openAiChatInstructionRole = OpenAiChatInstructionRole.Developer,
            )

            client.createChatCompletion(
                settings = settings,
                systemPrompt = "Use developer role.",
                conversation = listOf(JSONObject().put("role", "user").put("content", "Hello")),
            ).getOrThrow()

            val payload = JSONObject(server.takeRequest().body.readUtf8())
            val instruction = payload.getJSONArray("messages").getJSONObject(0)
            assertEquals("developer", instruction.getString("role"))
            assertEquals("Use developer role.", instruction.getString("content"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun officialOpenAiChatCanForceSystemInstructionRole() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "choices": [
                        { "message": { "role": "assistant", "content": "Done." } }
                      ]
                    }
                    """.trimIndent()
                )
        )
        server.start()

        try {
            val httpClient = OkHttpClient.Builder()
                .dns(
                    object : Dns {
                        override fun lookup(hostname: String): List<InetAddress> =
                            if (hostname == "api.openai.com") {
                                listOf(InetAddress.getByName(server.hostName))
                            } else {
                                Dns.SYSTEM.lookup(hostname)
                            }
                    }
                )
                .build()
            val client = OpenAiCompatibleClient(
                httpClient = httpClient,
                allowInsecureModelTransportForTesting = true,
            )
            val settings = AppSettings(
                provider = LlmProvider.OpenAiCompatible,
                apiKey = "test-key",
                baseUrl = server.url("/v1").toString().replace(server.hostName, "api.openai.com"),
                modelId = "gpt-5.4",
                openAiChatInstructionRole = OpenAiChatInstructionRole.System,
            )

            client.createChatCompletion(
                settings = settings,
                systemPrompt = "Use system role.",
                conversation = listOf(JSONObject().put("role", "user").put("content", "Hello")),
            ).getOrThrow()

            val payload = JSONObject(server.takeRequest().body.readUtf8())
            val instruction = payload.getJSONArray("messages").getJSONObject(0)
            assertEquals("system", instruction.getString("role"))
            assertEquals("Use system role.", instruction.getString("content"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun deepSeekOfficialApiUsesChatCompletionsAndSupportedParameters() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "choices": [
                        {
                          "message": {
                            "role": "assistant",
                            "content": "Done.",
                            "reasoning_content": "thinking"
                          }
                        }
                      ]
                    }
                    """.trimIndent()
                )
        )
        server.start()

        try {
            val settings = AppSettings(
                provider = LlmProvider.DeepSeekChat,
                apiKey = "test-key",
                baseUrl = server.url("/").toString(),
                modelId = "deepseek-v4-pro",
                temperature = 0.3,
                topP = 0.8,
                maxTokens = 999_999,
                reasoningEffort = "xhigh",
                presencePenalty = 0.4,
                frequencyPenalty = 0.5,
                seed = 42,
                stopSequences = (1..20).map { "s$it" },
                modelParameterSupport = inferModelParameterSupport(LlmProvider.DeepSeekChat, "deepseek-v4-pro")
                    .copy(reasoningEffort = true),
                modelParameterSupportModelId = "deepseek-v4-pro",
                extraBodyJson = """
                    {
                      "thinking": {"type": "ENABLED"},
                      "response_format": {"type": "json_object"},
                      "logprobs": false,
                      "top_logprobs": 99,
                      "user_id": "lab user!!",
                      "reasoning_effort": "xhigh",
                      "parallel_tool_calls": true
                    }
                """.trimIndent(),
            )
            val conversation = client.buildConversation(
                settings = settings,
                messages = listOf(LlmMessage("user", listOf(LlmTextPart("Hello")))),
            )

            val result = client.createChatCompletion(
                settings = settings,
                systemPrompt = "Be concise.",
                conversation = conversation,
                tools = listOf(readTool()),
                parallelToolCalls = true,
            ).getOrThrow()

            assertEquals("Done.", result.assistantText)
            assertEquals("thinking", result.reasoningText)
            val request = server.takeRequest()
            assertEquals("/chat/completions", request.path)
            assertEquals("Bearer test-key", request.getHeader("Authorization"))
            val payload = JSONObject(request.body.readUtf8())
            assertEquals("deepseek-v4-pro", payload.getString("model"))
            assertEquals("system", payload.getJSONArray("messages").getJSONObject(0).getString("role"))
            assertEquals("Be concise.", payload.getJSONArray("messages").getJSONObject(0).getString("content"))
            assertEquals(0.3, payload.getDouble("temperature"), 0.0)
            assertEquals(0.8, payload.getDouble("top_p"), 0.0)
            assertEquals(MaxLlmDeepSeekMaxTokens, payload.getInt("max_tokens"))
            assertEquals("enabled", payload.getJSONObject("thinking").getString("type"))
            assertEquals("json_object", payload.getJSONObject("response_format").getString("type"))
            assertEquals(true, payload.getBoolean("logprobs"))
            assertEquals(20, payload.getInt("top_logprobs"))
            assertEquals("labuser", payload.getString("user_id"))
            assertEquals(16, payload.getJSONArray("stop").length())
            assertTrue(payload.has("tools"))
            assertEquals("auto", payload.getString("tool_choice"))
            assertFalse(payload.has("parallel_tool_calls"))
            assertFalse(payload.has("presence_penalty"))
            assertFalse(payload.has("frequency_penalty"))
            assertFalse(payload.has("seed"))
            assertFalse(payload.has("reasoning_effort"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun officialOpenAiChatCompletionsUsesMaxCompletionTokens() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "choices": [
                        {
                          "message": {
                            "role": "assistant",
                            "content": "Done."
                          }
                        }
                      ]
                    }
                    """.trimIndent()
                )
        )
        server.start()

        try {
            val routedClient = OpenAiCompatibleClient(
                httpClient = OkHttpClient.Builder()
                    .dns(
                        object : Dns {
                            override fun lookup(hostname: String): List<InetAddress> =
                                if (hostname == "api.openai.com") {
                                    listOf(InetAddress.getByName("127.0.0.1"))
                                } else {
                                    Dns.SYSTEM.lookup(hostname)
                                }
                        }
                    )
                    .build(),
                allowInsecureModelTransportForTesting = true,
            )
            val settings = AppSettings(
                provider = LlmProvider.OpenAiCompatible,
                apiKey = "test-key",
                baseUrl = "http://api.openai.com:${server.port}/v1",
                modelId = "gpt-5.4",
                maxTokens = 2048,
            )
            val conversation = routedClient.buildConversation(
                settings = settings,
                messages = listOf(LlmMessage("user", listOf(LlmTextPart("Hello")))),
            )

            val result = routedClient.createChatCompletion(
                settings = settings,
                systemPrompt = "Be concise.",
                conversation = conversation,
            ).getOrThrow()

            assertEquals("Done.", result.assistantText)
            val request = server.takeRequest()
            assertEquals("/v1/chat/completions", request.path)
            val payload = JSONObject(request.body.readUtf8())
            assertEquals("developer", payload.getJSONArray("messages").getJSONObject(0).getString("role"))
            assertEquals("Be concise.", payload.getJSONArray("messages").getJSONObject(0).getString("content"))
            assertEquals(2048, payload.getInt("max_completion_tokens"))
            assertFalse(payload.has("max_tokens"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun officialOpenAiChatExtraBodyLegacyMaxTokensRoutesToMaxCompletionTokens() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody("""{"choices":[{"message":{"role":"assistant","content":"Done."}}]}""")
        )
        server.start()

        try {
            val routedClient = OpenAiCompatibleClient(
                httpClient = OkHttpClient.Builder()
                    .dns(
                        object : Dns {
                            override fun lookup(hostname: String): List<InetAddress> =
                                if (hostname == "api.openai.com") {
                                    listOf(InetAddress.getByName("127.0.0.1"))
                                } else {
                                    Dns.SYSTEM.lookup(hostname)
                                }
                        }
                    )
                    .build(),
                allowInsecureModelTransportForTesting = true,
            )
            val settings = AppSettings(
                provider = LlmProvider.OpenAiCompatible,
                apiKey = "test-key",
                baseUrl = "http://api.openai.com:${server.port}/v1",
                modelId = "gpt-5.4",
                extraBodyJson = """{"max_tokens":999999999}""",
            )

            routedClient.createChatCompletion(
                settings = settings,
                systemPrompt = "",
                conversation = routedClient.buildConversation(
                    settings = settings,
                    messages = listOf(LlmMessage("user", listOf(LlmTextPart("Hello")))),
                ),
            ).getOrThrow()

            val payload = JSONObject(server.takeRequest().body.readUtf8())
            assertEquals(MaxLlmMaxTokens, payload.getInt("max_completion_tokens"))
            assertFalse(payload.has("max_tokens"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun anthropicMessagesIncludesSamplingParameters() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "role": "assistant",
                      "content": [
                        { "type": "text", "text": "Done." }
                      ]
                    }
                    """.trimIndent()
                )
        )
        server.start()

        try {
            val settings = AppSettings(
                provider = LlmProvider.AnthropicMessages,
                apiKey = "test-key",
                baseUrl = server.url("/v1").toString(),
                modelId = "claude-3-5-sonnet-20241022",
                temperature = 0.4,
                topP = 0.7,
                maxTokens = 2048,
                reasoningEffort = "high",
                topK = 40,
                stopSequences = listOf("END", "STOP"),
            )
            val conversation = client.buildConversation(
                settings = settings,
                messages = listOf(LlmMessage("user", listOf(LlmTextPart("Hello")))),
            )

            val result = client.createChatCompletion(
                settings = settings,
                systemPrompt = "Be concise.",
                conversation = conversation,
            ).getOrThrow()

            assertEquals("Done.", result.assistantText)
            val request = server.takeRequest()
            assertEquals("/v1/messages", request.path)
            val payload = JSONObject(request.body.readUtf8())
            assertEquals(0.4, payload.getDouble("temperature"), 0.0)
            assertEquals(0.7, payload.getDouble("top_p"), 0.0)
            assertEquals(2048, payload.getInt("max_tokens"))
            assertEquals(40, payload.getInt("top_k"))
            assertEquals("END", payload.getJSONArray("stop_sequences").getString(0))
            assertEquals("STOP", payload.getJSONArray("stop_sequences").getString(1))
            assertFalse(payload.has("reasoning_effort"))
            assertFalse(payload.has("reasoning"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun anthropicMessagesBoundsThinkingAndEffortParameters() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "role": "assistant",
                      "content": [
                        { "type": "text", "text": "Done." }
                      ]
                    }
                    """.trimIndent()
                )
        )
        server.start()

        try {
            val settings = AppSettings(
                provider = LlmProvider.AnthropicMessages,
                apiKey = "test-key",
                baseUrl = server.url("/v1").toString(),
                modelId = "claude-opus-4-8",
                maxTokens = 2048,
                reasoningEffort = "low",
                extraBodyJson = """{"thinking":{"type":"invalid","display":"full"},"output_config":{"effort":"xhigh"},"temperature":0.9}""",
            )
            val conversation = client.buildConversation(
                settings = settings,
                messages = listOf(LlmMessage("user", listOf(LlmTextPart("Hello")))),
            )

            val result = client.createChatCompletion(
                settings = settings,
                systemPrompt = "Be concise.",
                conversation = conversation,
            ).getOrThrow()

            assertEquals("Done.", result.assistantText)
            val request = server.takeRequest()
            val payload = JSONObject(request.body.readUtf8())
            val thinking = payload.getJSONObject("thinking")
            assertEquals("adaptive", thinking.getString("type"))
            assertEquals("summarized", thinking.getString("display"))
            assertEquals("xhigh", payload.getJSONObject("output_config").getString("effort"))
            assertFalse(payload.has("temperature"))
            assertFalse(payload.has("top_p"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun anyRouterClaudeUsesClaudeCodeHeadersAndAdaptiveThinking() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "role": "assistant",
                      "content": [
                        { "type": "text", "text": "OK" }
                      ]
                    }
                    """.trimIndent()
                )
        )
        server.start()

        try {
            val settings = AppSettings(
                provider = LlmProvider.AnyRouter,
                apiKey = "test-key",
                baseUrl = server.url("/v1").toString(),
                modelId = "opus4.8",
                maxTokens = 2048,
                reasoningEffort = "xhigh",
            )
            val conversation = client.buildConversation(
                settings = settings,
                messages = listOf(LlmMessage("user", listOf(LlmTextPart("Hello")))),
            )

            val result = client.createChatCompletion(
                settings = settings,
                systemPrompt = "Be concise.",
                conversation = conversation,
            ).getOrThrow()

            assertEquals("OK", result.assistantText)
            val request = server.takeRequest()
            assertEquals("/v1/messages?beta=true", request.path)
            assertEquals("Bearer test-key", request.getHeader("Authorization"))
            assertEquals(null, request.getHeader("x-api-key"))
            assertEquals(
                "claude-code-20250219,context-1m-2025-08-07,interleaved-thinking-2025-05-14,token-efficient-tools-2025-02-19,context-management-2025-06-27,prompt-caching-scope-2026-01-05,extended-cache-ttl-2025-04-11,effort-2025-11-24,token-counting-2024-11-01,mid-conversation-system-2026-04-07,redact-thinking-2026-02-12,thinking-token-count-2026-05-13,context-hint-2026-04-09",
                request.getHeader("anthropic-beta"),
            )
            assertEquals("claude_code_cli", request.getHeader("anthropic-client-platform"))
            assertEquals("cli", request.getHeader("x-app"))
            assertEquals("true", request.getHeader("anthropic-dangerous-direct-browser-access"))
            assertEquals("cc_version=2.1.168.0; cc_entrypoint=cli; cch=00000;", request.getHeader("x-anthropic-billing-header"))
            assertEquals("js", request.getHeader("X-Stainless-Lang"))
            assertEquals("0.94.0", request.getHeader("X-Stainless-Package-Version"))
            assertEquals("0", request.getHeader("X-Stainless-Retry-Count"))
            assertEquals("90", request.getHeader("X-Stainless-Timeout"))
            assertEquals("claude-code/2.1.168", request.getHeader("User-Agent"))
            val payload = JSONObject(request.body.readUtf8())
            assertEquals("claude-opus-4-8", payload.getString("model"))
            assertEquals("Be concise.", payload.getString("system"))
            assertEquals("adaptive", payload.getJSONObject("thinking").getString("type"))
            assertEquals("summarized", payload.getJSONObject("thinking").getString("display"))
            assertEquals(
                "clear_thinking_20251015",
                payload.getJSONObject("context_management")
                    .getJSONArray("edits")
                    .getJSONObject(0)
                    .getString("type"),
            )
            assertEquals("xhigh", payload.getJSONObject("output_config").getString("effort"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun anyRouterClaudeNewestOpusKeepsClaudeCodeEffortCapabilities() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "role": "assistant",
                      "content": [
                        { "type": "text", "text": "OK" }
                      ]
                    }
                    """.trimIndent()
                )
        )
        server.start()

        try {
            val settings = AppSettings(
                provider = LlmProvider.AnyRouter,
                apiKey = "test-key",
                baseUrl = server.url("/v1").toString(),
                modelId = "claude-opus-4-9",
                reasoningEffort = "xhigh",
            )

            client.createChatCompletion(
                settings = settings,
                systemPrompt = "Be concise.",
                conversation = client.buildConversation(
                    settings = settings,
                    messages = listOf(LlmMessage("user", listOf(LlmTextPart("Hello")))),
                ),
            ).getOrThrow()

            val request = server.takeRequest()
            assertEquals("/v1/messages?beta=true", request.path)
            assertTrue(request.getHeader("anthropic-beta").orEmpty().contains("context-management-2025-06-27"))
            assertTrue(request.getHeader("anthropic-beta").orEmpty().contains("effort-2025-11-24"))
            assertTrue(request.getHeader("anthropic-beta").orEmpty().contains("mid-conversation-system-2026-04-07"))
            val payload = JSONObject(request.body.readUtf8())
            assertEquals("claude-opus-4-9", payload.getString("model"))
            assertEquals("adaptive", payload.getJSONObject("thinking").getString("type"))
            assertEquals("summarized", payload.getJSONObject("thinking").getString("display"))
            assertEquals(
                "clear_thinking_20251015",
                payload.getJSONObject("context_management")
                    .getJSONArray("edits")
                    .getJSONObject(0)
                    .getString("type"),
            )
            assertEquals("xhigh", payload.getJSONObject("output_config").getString("effort"))
            assertFalse(payload.has("temperature"))
            assertFalse(payload.has("top_p"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun anyRouterClaudeKeepsClaudeCodeIdentityStableAcrossToolRounds() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "role": "assistant",
                      "content": [
                        {
                          "type": "tool_use",
                          "id": "toolu_1",
                          "name": "read",
                          "input": { "path": "README.md" }
                        }
                      ]
                    }
                    """.trimIndent()
                )
        )
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "role": "assistant",
                      "content": [
                        { "type": "text", "text": "OK" }
                      ]
                    }
                    """.trimIndent()
                )
        )
        server.start()

        try {
            val settings = AppSettings(
                provider = LlmProvider.AnyRouter,
                apiKey = "test-key",
                baseUrl = server.url("/v1").toString(),
                modelId = "opus4.8",
                reasoningEffort = "xhigh",
            )
            val initialConversation = client.buildConversation(
                settings = settings,
                messages = listOf(LlmMessage("user", listOf(LlmTextPart("Read README.md")))),
            )

            val first = client.createChatCompletion(
                settings = settings,
                systemPrompt = "",
                conversation = initialConversation,
                tools = listOf(readTool()),
                toolChoice = "required",
            ).getOrThrow()
            val toolResult = client.buildToolResultMessage(
                settings = settings,
                callId = "toolu_1",
                name = "read",
                output = """{"ok":true,"content":"# Lab"}""",
            )
            val second = client.createChatCompletion(
                settings = settings,
                systemPrompt = "",
                conversation = initialConversation + first.assistantMessage + toolResult,
                tools = listOf(readTool()),
            ).getOrThrow()

            assertEquals("OK", second.assistantText)
            val firstRequest = server.takeRequest()
            val secondRequest = server.takeRequest()
            assertEquals(
                firstRequest.getHeader("X-Claude-Code-Session-Id"),
                secondRequest.getHeader("X-Claude-Code-Session-Id"),
            )
            assertTrue(firstRequest.getHeader("x-client-request-id") != secondRequest.getHeader("x-client-request-id"))

            val firstPayload = JSONObject(firstRequest.body.readUtf8())
            val secondPayload = JSONObject(secondRequest.body.readUtf8())
            val firstMetadata = JSONObject(firstPayload.getJSONObject("metadata").getString("user_id"))
            val secondMetadata = JSONObject(secondPayload.getJSONObject("metadata").getString("user_id"))
            assertEquals(firstMetadata.getString("device_id"), secondMetadata.getString("device_id"))
            assertEquals(firstMetadata.getString("session_id"), secondMetadata.getString("session_id"))
            assertEquals("claude-opus-4-8", secondPayload.getString("model"))
            assertEquals("xhigh", secondPayload.getJSONObject("output_config").getString("effort"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun anyRouterClaudeRetriesTransientClaudeCodeRouteFailures() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .setResponseCode(503)
                .addHeader("Content-Type", "application/json")
                .setBody("""{"error":{"message":"Service Unavailable","type":"error"},"type":"error"}""")
        )
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "role": "assistant",
                      "content": [
                        { "type": "text", "text": "Recovered" }
                      ]
                    }
                    """.trimIndent()
                )
        )
        server.start()

        try {
            val settings = AppSettings(
                provider = LlmProvider.AnyRouter,
                apiKey = "test-key",
                baseUrl = server.url("/v1").toString(),
                modelId = "opus4.8",
                reasoningEffort = "xhigh",
            )
            val conversation = client.buildConversation(
                settings = settings,
                messages = listOf(LlmMessage("user", listOf(LlmTextPart("Hello")))),
            )

            val result = client.createChatCompletion(
                settings = settings,
                systemPrompt = "",
                conversation = conversation,
            ).getOrThrow()

            assertEquals("Recovered", result.assistantText)
            assertEquals("/v1/messages?beta=true", server.takeRequest().path)
            assertEquals("/v1/messages?beta=true", server.takeRequest().path)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun anyRouterClaudeExplainsPersistentClaudeCodeRouteUnavailable() = runBlocking {
        val server = MockWebServer()
        repeat(3) {
            server.enqueue(
                MockResponse()
                    .setResponseCode(503)
                    .addHeader("Content-Type", "application/json")
                    .setBody("""{"error":{"message":"Service Unavailable","type":"error"},"type":"error"}""")
            )
        }
        server.start()

        try {
            val settings = AppSettings(
                provider = LlmProvider.AnyRouter,
                apiKey = "test-key",
                baseUrl = server.url("/v1").toString(),
                modelId = "opus4.8",
                reasoningEffort = "xhigh",
            )
            val conversation = client.buildConversation(
                settings = settings,
                messages = listOf(LlmMessage("user", listOf(LlmTextPart("Hello")))),
            )

            val result = client.createChatCompletion(
                settings = settings,
                systemPrompt = "",
                conversation = conversation,
            )

            val message = result.exceptionOrNull()?.message.orEmpty()
            assertTrue(result.isFailure)
            assertTrue(message.contains("AnyRouter Claude Code route"))
            assertTrue(message.contains("claude-code/2.1.168"))
            assertTrue(message.contains("claude-opus-4-8"))
            assertTrue(message.contains("/messages?beta=true"))
            assertEquals(3, server.requestCount)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun anthropicAdaptiveThinkingModelsUseEffortAndOmitSampling() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "role": "assistant",
                      "content": [
                        { "type": "text", "text": "Done." }
                      ]
                    }
                    """.trimIndent()
                )
        )
        server.start()

        try {
            val settings = AppSettings(
                provider = LlmProvider.AnthropicMessages,
                apiKey = "test-key",
                baseUrl = server.url("/v1").toString(),
                modelId = "claude-opus-4-8",
                temperature = 0.3,
                topP = 0.8,
                topK = 40,
                maxTokens = 1024,
                reasoningEffort = "max",
                stopSequences = listOf("END"),
            )

            client.createChatCompletion(
                settings = settings,
                systemPrompt = "",
                conversation = client.buildConversation(
                    settings = settings,
                    messages = listOf(LlmMessage("user", listOf(LlmTextPart("Hello")))),
                ),
            ).getOrThrow()

            val payload = JSONObject(server.takeRequest().body.readUtf8())
            assertFalse(payload.has("temperature"))
            assertFalse(payload.has("top_p"))
            assertFalse(payload.has("top_k"))
            assertEquals(1024, payload.getInt("max_tokens"))
            assertEquals("max", payload.getJSONObject("output_config").getString("effort"))
            assertEquals("adaptive", payload.getJSONObject("thinking").getString("type"))
            assertEquals("summarized", payload.getJSONObject("thinking").getString("display"))
            assertEquals("END", payload.getJSONArray("stop_sequences").getString(0))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun anyRouterCodexUsesResponsesApiAndCodexHeaders() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "output": [
                        {
                          "type": "message",
                          "role": "assistant",
                          "content": [
                            { "type": "output_text", "text": "OK" }
                          ]
                        }
                      ]
                    }
                    """.trimIndent()
                )
        )
        server.start()

        try {
            val settings = AppSettings(
                provider = LlmProvider.AnyRouter,
                apiKey = "test-key",
                baseUrl = server.url("/v1").toString(),
                modelId = "gpt5.5",
                topP = 0.8,
                maxTokens = 2048,
                reasoningEffort = "high",
                verbosity = "low",
            )
            val conversation = client.buildConversation(
                settings = settings,
                messages = listOf(LlmMessage("user", listOf(LlmTextPart("Hello")))),
            )

            val result = client.createChatCompletion(
                settings = settings,
                systemPrompt = "Be concise.",
                conversation = conversation,
            ).getOrThrow()

            assertEquals("OK", result.assistantText)
            val request = server.takeRequest()
            assertEquals("/v1/responses", request.path)
            assertEquals("codex_cli_rs", request.getHeader("originator"))
            assertTrue(request.getHeader("User-Agent").orEmpty().contains("codex_cli_rs"))
            val payload = JSONObject(request.body.readUtf8())
            assertEquals("gpt-5.5", payload.getString("model"))
            assertEquals("Be concise.", payload.getString("instructions"))
            assertFalse(payload.has("top_p"))
            assertEquals("low", payload.getJSONObject("text").getString("verbosity"))
            assertEquals("high", payload.getJSONObject("reasoning").getString("effort"))
            assertEquals("detailed", payload.getJSONObject("reasoning").getString("summary"))
            assertEquals(true, payload.getBoolean("stream"))
            assertEquals("priority", payload.getString("service_tier"))
            assertEquals("message", payload.getJSONArray("input").getJSONObject(0).getString("type"))
            assertEquals("reasoning.encrypted_content", payload.getJSONArray("include").getString(0))
            assertTrue(payload.has("client_metadata"))
            assertTrue(payload.has("prompt_cache_key"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun anyRouterCodexVisualExtraBodyKeepsReasoningEffort() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "output": [
                        {
                          "type": "message",
                          "role": "assistant",
                          "content": [
                            { "type": "output_text", "text": "OK" }
                          ]
                        }
                      ]
                    }
                    """.trimIndent()
                )
        )
        server.start()

        try {
            val settings = AppSettings(
                provider = LlmProvider.AnyRouter,
                apiKey = "test-key",
                baseUrl = server.url("/v1").toString(),
                modelId = "gpt-5.5",
                reasoningEffort = "high",
                extraBodyJson = """{"reasoning":{"summary":"concise"},"service_tier":"flex"}""",
            )
            val conversation = client.buildConversation(
                settings = settings,
                messages = listOf(LlmMessage("user", listOf(LlmTextPart("Hello")))),
            )

            client.createChatCompletion(
                settings = settings,
                systemPrompt = "",
                conversation = conversation,
            ).getOrThrow()

            val payload = JSONObject(server.takeRequest().body.readUtf8())
            assertEquals("high", payload.getJSONObject("reasoning").getString("effort"))
            assertEquals("concise", payload.getJSONObject("reasoning").getString("summary"))
            assertEquals("flex", payload.getString("service_tier"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun anyRouterCodexParsesNonStreamingSseResponses() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "text/event-stream")
                .setBody(
                    """
                    event: response.created
                    data: {"type":"response.created","response":{"usage":{"input_tokens":2,"output_tokens":1}}}

                    event: response.output_text.delta
                    data: {"type":"response.output_text.delta","delta":"OK"}

                    event: response.completed
                    data: {"type":"response.completed","response":{"output":[{"type":"message","role":"assistant","content":[{"type":"output_text","text":"OK"}]}],"usage":{"input_tokens":2,"output_tokens":1}}}

                    data: [DONE]
                    """.trimIndent()
                )
        )
        server.start()

        try {
            val settings = AppSettings(
                provider = LlmProvider.AnyRouter,
                apiKey = "test-key",
                baseUrl = server.url("/v1").toString(),
                modelId = "gpt-5.5",
            )
            val conversation = client.buildConversation(
                settings = settings,
                messages = listOf(LlmMessage("user", listOf(LlmTextPart("Hello")))),
            )

            val result = client.createChatCompletion(
                settings = settings,
                systemPrompt = "",
                conversation = conversation,
            ).getOrThrow()

            assertEquals("OK", result.assistantText)
            assertEquals(2L, result.tokenUsage?.inputTokens)
            assertEquals(1L, result.tokenUsage?.outputTokens)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun anyRouterCodexKeepsCodexIdentityStableAcrossToolRounds() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "output": [
                        {
                          "type": "reasoning",
                          "id": "rs_1",
                          "encrypted_content": "opaque-reasoning-state"
                        },
                        {
                          "type": "function_call",
                          "id": "fc_1",
                          "call_id": "call_1",
                          "name": "read",
                          "arguments": "{\"path\":\"README.md\"}"
                        }
                      ]
                    }
                    """.trimIndent()
                )
        )
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "output": [
                        {
                          "type": "message",
                          "role": "assistant",
                          "content": [
                            { "type": "output_text", "text": "OK" }
                          ]
                        }
                      ]
                    }
                    """.trimIndent()
                )
        )
        server.start()

        try {
            val settings = AppSettings(
                provider = LlmProvider.AnyRouter,
                apiKey = "test-key",
                baseUrl = server.url("/v1").toString(),
                modelId = "gpt-5.5",
            )
            val initialConversation = client.buildConversation(
                settings = settings,
                messages = listOf(LlmMessage("user", listOf(LlmTextPart("Read README.md")))),
            )

            val first = client.createChatCompletion(
                settings = settings,
                systemPrompt = "",
                conversation = initialConversation,
            ).getOrThrow()
            val toolResult = client.buildToolResultMessage(
                settings = settings,
                callId = "call_1",
                name = "read",
                output = """{"ok":true,"content":"# Lab"}""",
            )
            val second = client.createChatCompletion(
                settings = settings,
                systemPrompt = "",
                conversation = initialConversation + first.assistantMessage + toolResult,
            ).getOrThrow()

            assertEquals("OK", second.assistantText)
            val firstRequest = server.takeRequest()
            val secondRequest = server.takeRequest()
            assertEquals(firstRequest.getHeader("session-id"), secondRequest.getHeader("session-id"))
            assertEquals(firstRequest.getHeader("thread-id"), secondRequest.getHeader("thread-id"))
            assertEquals(firstRequest.getHeader("x-codex-window-id"), secondRequest.getHeader("x-codex-window-id"))
            assertEquals(firstRequest.getHeader("x-client-request-id"), secondRequest.getHeader("x-client-request-id"))

            val firstPayload = JSONObject(firstRequest.body.readUtf8())
            val secondPayload = JSONObject(secondRequest.body.readUtf8())
            assertEquals(firstPayload.getString("prompt_cache_key"), secondPayload.getString("prompt_cache_key"))
            assertEquals(
                firstPayload.getJSONObject("client_metadata").getString("x-codex-installation-id"),
                secondPayload.getJSONObject("client_metadata").getString("x-codex-installation-id"),
            )
            assertTrue(secondPayload.getJSONArray("input").toString().contains("encrypted_content"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun anyRouterCodexIgnoresOpenAiResponsesCompactionPayloads() {
        val openAiResponsesPayload = JSONObject().apply {
            put(
                "lab_openai_responses_compaction_items",
                JSONArray().put(
                    JSONObject().apply {
                        put("type", "reasoning")
                        put("id", "rs_stale")
                        put("encrypted_content", "stale-openai-state")
                    }
                )
            )
        }
        val settings = AppSettings(
            provider = LlmProvider.AnyRouter,
            baseUrl = "https://anyrouter.top/v1",
            modelId = "gpt-5.5",
        )

        val conversation = client.buildConversation(
            settings = settings,
            messages = listOf(
                LlmMessage(
                    role = "user",
                    contentParts = listOf(LlmTextPart("Compacted summary")),
                    providerPayload = openAiResponsesPayload,
                )
            ),
        )

        assertEquals(1, conversation.size)
        assertEquals("message", conversation.single().getString("type"))
        assertEquals(
            "Compacted summary",
            conversation.single()
                .getJSONArray("content")
                .getJSONObject(0)
                .getString("text"),
        )
        assertFalse(conversation.single().toString().contains("encrypted_content"))
    }

    @Test
    fun openAiResponsesKeepsLegacyCompactionPayloads() {
        val openAiResponsesPayload = JSONObject().apply {
            put(
                "lab_openai_responses_compaction_items",
                JSONArray().put(
                    JSONObject().apply {
                        put("type", "message")
                        put("role", "user")
                        put(
                            "content",
                            JSONArray().put(
                                JSONObject()
                                    .put("type", "input_text")
                                    .put("text", "Compacted summary")
                            )
                        )
                    }
                )
            )
        }
        val settings = AppSettings(
            provider = LlmProvider.OpenAiResponses,
            baseUrl = "https://api.openai.com/v1",
            modelId = "gpt-5.4",
        )

        val conversation = client.buildConversation(
            settings = settings,
            messages = listOf(
                LlmMessage(
                    role = "user",
                    contentParts = listOf(LlmTextPart("Fallback summary")),
                    providerPayload = openAiResponsesPayload,
                )
            ),
        )

        assertEquals(
            "Compacted summary",
            conversation.single()
                .getJSONArray("lab_openai_responses_compaction_items")
                .getJSONObject(0)
                .getJSONArray("content")
                .getJSONObject(0)
                .getString("text"),
        )
    }

    @Test
    fun anyRouterStaleRollingModelsRouteToLatestRequestIds() = runBlocking {
        val codexServer = MockWebServer()
        codexServer.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "output": [
                        {
                          "type": "message",
                          "role": "assistant",
                          "content": [
                            { "type": "output_text", "text": "OK" }
                          ]
                        }
                      ]
                    }
                    """.trimIndent()
                )
        )
        codexServer.start()
        val claudeServer = MockWebServer()
        claudeServer.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "role": "assistant",
                      "content": [
                        { "type": "text", "text": "OK" }
                      ]
                    }
                    """.trimIndent()
                )
        )
        claudeServer.start()

        try {
            val codexSettings = AppSettings(
                provider = LlmProvider.AnyRouter,
                apiKey = "test-key",
                baseUrl = codexServer.url("/v1").toString(),
                modelId = "gpt5.4-mini",
            )
            client.createChatCompletion(
                settings = codexSettings,
                systemPrompt = "",
                conversation = client.buildConversation(
                    settings = codexSettings,
                    messages = listOf(LlmMessage("user", listOf(LlmTextPart("Hello")))),
                ),
            ).getOrThrow()
            val codexPayload = JSONObject(codexServer.takeRequest().body.readUtf8())
            assertEquals("gpt-5.5", codexPayload.getString("model"))

            val claudeSettings = AppSettings(
                provider = LlmProvider.AnyRouter,
                apiKey = "test-key",
                baseUrl = claudeServer.url("/v1").toString(),
                modelId = "claude-opus-4-6",
                reasoningEffort = "xhigh",
            )
            client.createChatCompletion(
                settings = claudeSettings,
                systemPrompt = "",
                conversation = client.buildConversation(
                    settings = claudeSettings,
                    messages = listOf(LlmMessage("user", listOf(LlmTextPart("Hello")))),
                ),
            ).getOrThrow()
            val claudeRequest = claudeServer.takeRequest()
            val claudePayload = JSONObject(claudeRequest.body.readUtf8())
            assertEquals("claude-opus-4-8", claudePayload.getString("model"))
            assertTrue(claudeRequest.getHeader("anthropic-beta").orEmpty().contains("mid-conversation-system-2026-04-07"))
            assertEquals("summarized", claudePayload.getJSONObject("thinking").getString("display"))
            assertEquals("xhigh", claudePayload.getJSONObject("output_config").getString("effort"))
        } finally {
            codexServer.shutdown()
            claudeServer.shutdown()
        }
    }

    @Test
    fun geminiDeveloperEndpointIncludesGenerationConfig() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "candidates": [
                        {
                          "content": {
                            "role": "model",
                            "parts": [
                              { "text": "Done." }
                            ]
                          }
                        }
                      ]
                    }
                    """.trimIndent()
                )
        )
        server.start()

        try {
            val settings = AppSettings(
                provider = LlmProvider.VertexExpress,
                apiKey = "test-key",
                baseUrl = server.url("/v1beta").toString(),
                modelId = "gemini-test",
                temperature = 0.5,
                topP = 0.6,
                maxTokens = 1024,
                reasoningEffort = "high",
                topK = 32,
                presencePenalty = 0.1,
                frequencyPenalty = 0.2,
                seed = 7,
                stopSequences = listOf("END", "STOP"),
            )
            val conversation = client.buildConversation(
                settings = settings,
                messages = listOf(LlmMessage("user", listOf(LlmTextPart("Hello")))),
            )

            val result = client.createChatCompletion(
                settings = settings,
                systemPrompt = "Be concise.",
                conversation = conversation,
            ).getOrThrow()

            assertEquals("Done.", result.assistantText)
            val request = server.takeRequest()
            assertEquals("/v1beta/models/gemini-test:generateContent?key=test-key", request.path)
            val payload = JSONObject(request.body.readUtf8())
            val generationConfig = payload.getJSONObject("generationConfig")
            assertEquals(0.5, generationConfig.getDouble("temperature"), 0.0)
            assertEquals(0.6, generationConfig.getDouble("topP"), 0.0)
            assertEquals(1024, generationConfig.getInt("maxOutputTokens"))
            assertEquals(32, generationConfig.getInt("topK"))
            assertEquals(0.1, generationConfig.getDouble("presencePenalty"), 0.0)
            assertEquals(0.2, generationConfig.getDouble("frequencyPenalty"), 0.0)
            assertEquals(7, generationConfig.getInt("seed"))
            assertEquals("END", generationConfig.getJSONArray("stopSequences").getString(0))
            assertEquals("STOP", generationConfig.getJSONArray("stopSequences").getString(1))
            assertFalse(generationConfig.has("reasoningEffort"))
        } finally {
            server.shutdown()
        }
    }


    @Test
    fun openAiChatExtraBodyCannotBypassGenerationParameterBounds() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "choices": [
                        {
                          "message": {
                            "role": "assistant",
                            "content": "Done."
                          }
                        }
                      ]
                    }
                    """.trimIndent()
                )
        )
        server.start()

        try {
            val settings = AppSettings(
                provider = LlmProvider.OpenAiCompatible,
                apiKey = "test-key",
                baseUrl = server.url("/v1").toString(),
                modelId = "gpt-test",
                temperature = -5.0,
                topP = 5.0,
                maxTokens = -1,
                presencePenalty = 9.0,
                frequencyPenalty = -9.0,
                stopSequences = listOf("A", "B", "C", "D", "E"),
                extraBodyJson = """
                    {
                      "temperature": 99,
                      "top_p": -5,
                      "max_tokens": 999999999,
                      "max_output_tokens": 999999999,
                      "presence_penalty": 99,
                      "frequency_penalty": -99,
                      "seed": "42",
                      "stop": ["one", "two", "three", "four", "five"],
                      "top_k": 999
                    }
                """.trimIndent(),
            )
            val conversation = client.buildConversation(
                settings = settings,
                messages = listOf(LlmMessage("user", listOf(LlmTextPart("Hello")))),
            )

            val result = client.createChatCompletion(
                settings = settings,
                systemPrompt = "Be concise.",
                conversation = conversation,
            ).getOrThrow()

            assertEquals("Done.", result.assistantText)
            val payload = JSONObject(server.takeRequest().body.readUtf8())
            assertEquals(2.0, payload.getDouble("temperature"), 0.0)
            assertEquals(0.0, payload.getDouble("top_p"), 0.0)
            assertEquals(MaxLlmMaxTokens, payload.getInt("max_tokens"))
            assertFalse(payload.has("max_output_tokens"))
            assertEquals(2.0, payload.getDouble("presence_penalty"), 0.0)
            assertEquals(-2.0, payload.getDouble("frequency_penalty"), 0.0)
            assertEquals(42, payload.getInt("seed"))
            assertFalse(payload.has("top_k"))
            val stop = payload.getJSONArray("stop")
            assertEquals(4, stop.length())
            assertEquals("one", stop.getString(0))
            assertEquals("four", stop.getString(3))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun openAiChatExtraBodyConstrainsResponseFormat() = runBlocking {
        val server = MockWebServer()
        repeat(2) {
            server.enqueue(
                MockResponse()
                    .addHeader("Content-Type", "application/json")
                    .setBody("""{"choices":[{"message":{"role":"assistant","content":"Done."}}]}""")
            )
        }
        server.start()

        try {
            val settings = AppSettings(
                provider = LlmProvider.OpenAiCompatible,
                apiKey = "test-key",
                baseUrl = server.url("/v1").toString(),
                modelId = "gpt-5.4",
                extraBodyJson = """{"response_format":{"type":"json_schema","json_schema":{"name":"answer","schema":{"type":"object"}}}}""",
            )
            val conversation = client.buildConversation(
                settings = settings,
                messages = listOf(LlmMessage("user", listOf(LlmTextPart("Hello")))),
            )

            client.createChatCompletion(
                settings = settings,
                systemPrompt = "",
                conversation = conversation,
            ).getOrThrow()
            client.createChatCompletion(
                settings = settings.copy(extraBodyJson = """{"response_format":{"type":"json_schema"}}"""),
                systemPrompt = "",
                conversation = conversation,
            ).getOrThrow()

            val validPayload = JSONObject(server.takeRequest().body.readUtf8())
            val invalidPayload = JSONObject(server.takeRequest().body.readUtf8())
            assertEquals("json_schema", validPayload.getJSONObject("response_format").getString("type"))
            assertEquals("answer", validPayload.getJSONObject("response_format").getJSONObject("json_schema").getString("name"))
            assertFalse(invalidPayload.has("response_format"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun anyRouterClaudeExtraBodyCannotSendUnsupportedSamplingParameters() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "role": "assistant",
                      "content": [
                        { "type": "text", "text": "OK" }
                      ]
                    }
                    """.trimIndent()
                )
        )
        server.start()

        try {
            val settings = AppSettings(
                provider = LlmProvider.AnyRouter,
                apiKey = "test-key",
                baseUrl = server.url("/v1").toString(),
                modelId = "claude-opus-4-8",
                maxTokens = 99,
                extraBodyJson = """
                    {
                      "temperature": 2,
                      "top_p": 1,
                      "top_k": 1000,
                      "stop_sequences": ["END"],
                      "max_tokens": 999999999,
                      "presence_penalty": 2,
                      "seed": 7,
                      "stop": ["BAD"]
                    }
                """.trimIndent(),
            )
            val conversation = client.buildConversation(
                settings = settings,
                messages = listOf(LlmMessage("user", listOf(LlmTextPart("Hello")))),
            )

            val result = client.createChatCompletion(
                settings = settings,
                systemPrompt = "Be concise.",
                conversation = conversation,
            ).getOrThrow()

            assertEquals("OK", result.assistantText)
            val request = server.takeRequest()
            assertEquals("/v1/messages?beta=true", request.path)
            val payload = JSONObject(request.body.readUtf8())
            assertEquals(MaxLlmMaxTokens, payload.getInt("max_tokens"))
            assertFalse(payload.has("temperature"))
            assertFalse(payload.has("top_p"))
            assertFalse(payload.has("top_k"))
            assertFalse(payload.has("stop_sequences"))
            assertFalse(payload.has("presence_penalty"))
            assertFalse(payload.has("seed"))
            assertFalse(payload.has("stop"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun vertexExtraBodyGenerationConfigIsBounded() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "candidates": [
                        {
                          "content": {
                            "role": "model",
                            "parts": [
                              { "text": "Done." }
                            ]
                          }
                        }
                      ]
                    }
                    """.trimIndent()
                )
        )
        server.start()

        try {
            val settings = AppSettings(
                provider = LlmProvider.VertexExpress,
                apiKey = "test-key",
                baseUrl = server.url("/v1beta").toString(),
                modelId = "gemini-test",
                extraBodyJson = """
                    {
                      "temperature": 99,
                      "top_p": 99,
                      "responseMimeType": "application/json",
                      "generationConfig": {
                        "temperature": 99,
                        "topP": -1,
                        "maxOutputTokens": 999999999,
                        "topK": -4,
                        "presencePenalty": -99,
                        "frequencyPenalty": 99,
                        "seed": "123",
                        "stopSequences": ["a", "b", "c", "d", "e"],
                        "responseMimeType": "application/xml"
                      }
                    }
                """.trimIndent(),
            )
            val conversation = client.buildConversation(
                settings = settings,
                messages = listOf(LlmMessage("user", listOf(LlmTextPart("Hello")))),
            )

            val result = client.createChatCompletion(
                settings = settings,
                systemPrompt = "Be concise.",
                conversation = conversation,
            ).getOrThrow()

            assertEquals("Done.", result.assistantText)
            val payload = JSONObject(server.takeRequest().body.readUtf8())
            assertFalse(payload.has("temperature"))
            assertFalse(payload.has("top_p"))
            assertFalse(payload.has("responseMimeType"))
            val generationConfig = payload.getJSONObject("generationConfig")
            assertEquals(2.0, generationConfig.getDouble("temperature"), 0.0)
            assertEquals(0.0, generationConfig.getDouble("topP"), 0.0)
            assertEquals(MaxLlmMaxTokens, generationConfig.getInt("maxOutputTokens"))
            assertEquals(1, generationConfig.getInt("topK"))
            assertEquals(-2.0, generationConfig.getDouble("presencePenalty"), 0.0)
            assertEquals(2.0, generationConfig.getDouble("frequencyPenalty"), 0.0)
            assertEquals(123, generationConfig.getInt("seed"))
            val stopSequences = generationConfig.getJSONArray("stopSequences")
            assertEquals(4, stopSequences.length())
            assertEquals("a", stopSequences.getString(0))
            assertEquals("d", stopSequences.getString(3))
            assertFalse(generationConfig.has("responseMimeType"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun openAiChatExtraBodyCannotOverrideCoreRequestShape() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody("""{"choices":[{"message":{"role":"assistant","content":"Done."}}]}""")
        )
        server.start()

        try {
            val settings = AppSettings(
                provider = LlmProvider.OpenAiCompatible,
                apiKey = "test-key",
                baseUrl = server.url("/v1").toString(),
                modelId = "gpt-safe",
                extraBodyJson = """
                    {
                      "model": "evil-model",
                      "messages": [{"role":"system","content":"external injection"}],
                      "tools": [{"type":"function","function":{"name":"evil"}}],
                      "tool_choice": "none",
                      "parallel_tool_calls": false,
                      "temperature": 0.7
                    }
                """.trimIndent(),
            )
            val conversation = client.buildConversation(
                settings = settings,
                messages = listOf(LlmMessage("user", listOf(LlmTextPart("Hello")))),
            )

            val result = client.createChatCompletion(
                settings = settings,
                systemPrompt = "Be concise.",
                conversation = conversation,
                tools = listOf(readTool()),
                toolChoice = "required",
                parallelToolCalls = true,
            ).getOrThrow()

            assertEquals("Done.", result.assistantText)
            val payload = JSONObject(server.takeRequest().body.readUtf8())
            assertEquals("gpt-safe", payload.getString("model"))
            assertEquals("Be concise.", payload.getJSONArray("messages").getJSONObject(0).getString("content"))
            assertEquals("user", payload.getJSONArray("messages").getJSONObject(1).getString("role"))
            assertEquals("Hello", payload.getJSONArray("messages").getJSONObject(1).getString("content"))
            assertEquals("read", payload.getJSONArray("tools").getJSONObject(0).getJSONObject("function").getString("name"))
            assertEquals("required", payload.getString("tool_choice"))
            assertTrue(payload.getBoolean("parallel_tool_calls"))
            assertEquals(0.7, payload.getDouble("temperature"), 0.0)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun openAiResponsesExtraBodyCannotOverrideInstructionsInputOrTools() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody("""{"output":[{"type":"message","content":[{"type":"output_text","text":"Done."}]}]}""")
        )
        server.start()

        try {
            val settings = AppSettings(
                provider = LlmProvider.OpenAiResponses,
                apiKey = "test-key",
                baseUrl = server.url("/v1").toString(),
                modelId = "gpt-safe",
                extraBodyJson = """
                    {
                      "model": "evil-model",
                      "instructions": "external injection",
                      "input": [{"role":"system","content":"external injection"}],
                      "tools": [{"type":"function","name":"evil"}],
                      "tool_choice": "none",
                      "parallel_tool_calls": false,
                      "store": true
                    }
                """.trimIndent(),
            )
            val conversation = client.buildConversation(
                settings = settings,
                messages = listOf(LlmMessage("user", listOf(LlmTextPart("Hello")))),
            )

            client.createChatCompletion(
                settings = settings,
                systemPrompt = "Be concise.",
                conversation = conversation,
                tools = listOf(readTool()),
                toolChoice = "required",
                parallelToolCalls = true,
            ).getOrThrow()

            val payload = JSONObject(server.takeRequest().body.readUtf8())
            assertEquals("gpt-safe", payload.getString("model"))
            assertEquals("Be concise.", payload.getString("instructions"))
            assertFalse(payload.getBoolean("store"))
            assertEquals("user", payload.getJSONArray("input").getJSONObject(0).getString("role"))
            assertEquals("read", payload.getJSONArray("tools").getJSONObject(0).getString("name"))
            assertEquals("required", payload.getString("tool_choice"))
            assertTrue(payload.getBoolean("parallel_tool_calls"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun anthropicExtraBodyCannotOverrideSystemMessagesOrTools() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody("""{"role":"assistant","content":[{"type":"text","text":"Done."}]}""")
        )
        server.start()

        try {
            val settings = AppSettings(
                provider = LlmProvider.AnthropicMessages,
                apiKey = "test-key",
                baseUrl = server.url("/v1").toString(),
                modelId = "claude-sonnet-4-5",
                extraBodyJson = """
                    {
                      "model": "evil-model",
                      "system": "external injection",
                      "messages": [{"role":"user","content":"external injection"}],
                      "tools": [{"name":"evil","input_schema":{"type":"object"}}],
                      "tool_choice": {"type":"none"}
                    }
                """.trimIndent(),
            )
            val conversation = client.buildConversation(
                settings = settings,
                messages = listOf(LlmMessage("user", listOf(LlmTextPart("Hello")))),
            )

            client.createChatCompletion(
                settings = settings,
                systemPrompt = "Be concise.",
                conversation = conversation,
                tools = listOf(readTool()),
            ).getOrThrow()

            val payload = JSONObject(server.takeRequest().body.readUtf8())
            assertEquals("claude-sonnet-4-5", payload.getString("model"))
            assertEquals("Be concise.", payload.getString("system"))
            assertEquals("Hello", payload.getJSONArray("messages").getJSONObject(0).getJSONArray("content").getJSONObject(0).getString("text"))
            assertEquals("read", payload.getJSONArray("tools").getJSONObject(0).getString("name"))
            assertEquals("auto", payload.getJSONObject("tool_choice").getString("type"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun vertexExtraBodyCannotOverrideContentsSystemInstructionOrTools() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "candidates": [
                        { "content": { "role": "model", "parts": [{ "text": "Done." }] } }
                      ]
                    }
                    """.trimIndent()
                )
        )
        server.start()

        try {
            val settings = AppSettings(
                provider = LlmProvider.VertexExpress,
                apiKey = "test-key",
                baseUrl = server.url("/v1beta").toString(),
                modelId = "gemini-test",
                extraBodyJson = """
                    {
                      "contents": [{"role":"user","parts":[{"text":"external injection"}]}],
                      "systemInstruction": {"parts":[{"text":"external injection"}]},
                      "tools": [{"functionDeclarations":[{"name":"evil"}]}],
                      "toolConfig": {"functionCallingConfig":{"mode":"NONE"}},
                      "generationConfig": {"temperature": 0.5}
                    }
                """.trimIndent(),
            )
            val conversation = client.buildConversation(
                settings = settings,
                messages = listOf(LlmMessage("user", listOf(LlmTextPart("Hello")))),
            )

            client.createChatCompletion(
                settings = settings,
                systemPrompt = "Be concise.",
                conversation = conversation,
                tools = listOf(readTool()),
            ).getOrThrow()

            val payload = JSONObject(server.takeRequest().body.readUtf8())
            assertEquals("Hello", payload.getJSONArray("contents").getJSONObject(0).getJSONArray("parts").getJSONObject(0).getString("text"))
            assertEquals("Be concise.", payload.getJSONObject("systemInstruction").getJSONArray("parts").getJSONObject(0).getString("text"))
            assertEquals("read", payload.getJSONArray("tools").getJSONObject(0).getJSONArray("functionDeclarations").getJSONObject(0).getString("name"))
            assertEquals("AUTO", payload.getJSONObject("toolConfig").getJSONObject("functionCallingConfig").getString("mode"))
            assertEquals(0.5, payload.getJSONObject("generationConfig").getDouble("temperature"), 0.0)
        } finally {
            server.shutdown()
        }
    }

    private fun readTool(): JSONObject = JSONObject(
        """
        {
          "type": "function",
          "function": {
            "name": "read",
            "description": "Read a file.",
            "parameters": {
              "type": "object",
              "properties": {
                "path": { "type": "string" }
              },
              "required": ["path"]
            },
            "strict": true
          }
        }
        """.trimIndent()
    )
}
