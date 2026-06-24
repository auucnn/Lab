package lab.app.data

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenAiCompatibleClientVertexTest {
    private val client = OpenAiCompatibleClient()

    @Test
    fun vertexRequestsStripFunctionIdsFromConversationPayload() = runBlocking {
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
                              { "text": "ok" }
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
                baseUrl = server.url("/v1").toString(),
                modelId = "gemini-2.5-flash",
            )
            val conversation = listOf(
                JSONObject(
                    """
                    {
                      "role": "user",
                      "parts": [
                        { "text": "Inspect README" }
                      ]
                    }
                    """.trimIndent()
                ),
                JSONObject(
                    """
                    {
                      "role": "model",
                      "parts": [
                        {
                          "functionCall": {
                            "id": "call-1",
                            "name": "read",
                            "args": { "path": "README.md" }
                          }
                        }
                      ]
                    }
                    """.trimIndent()
                ),
                JSONObject(
                    """
                    {
                      "role": "user",
                      "parts": [
                        {
                          "functionResponse": {
                            "id": "call-1",
                            "name": "read",
                            "response": {
                              "output": "hello"
                            }
                          }
                        }
                      ]
                    }
                    """.trimIndent()
                ),
            )

            val result = client.createChatCompletion(
                settings = settings,
                systemPrompt = "",
                conversation = conversation,
            ).getOrThrow()

            assertEquals("ok", result.assistantText)

            val request = server.takeRequest()
            val payload = JSONObject(request.body.readUtf8())
            val contents = payload.getJSONArray("contents")
            val functionCall = contents
                .getJSONObject(1)
                .getJSONArray("parts")
                .getJSONObject(0)
                .getJSONObject("functionCall")
            val functionResponse = contents
                .getJSONObject(2)
                .getJSONArray("parts")
                .getJSONObject(0)
                .getJSONObject("functionResponse")

            assertFalse(functionCall.has("id"))
            assertFalse(functionResponse.has("id"))
            assertEquals("read", functionCall.getString("name"))
            assertEquals("read", functionResponse.getString("name"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun vertexToolResultMessagesDoNotIncludeIdField() {
        val settings = AppSettings(
            provider = LlmProvider.VertexExpress,
            apiKey = "test-key",
            baseUrl = "https://aiplatform.googleapis.com/v1",
            modelId = "gemini-2.5-flash",
        )

        val message = client.buildToolResultMessage(
            settings = settings,
            callId = "call-1",
            name = "read",
            output = """{"text":"hello"}""",
        )

        val functionResponse = message
            .getJSONArray("parts")
            .getJSONObject(0)
            .getJSONObject("functionResponse")

        assertFalse(functionResponse.has("id"))
        assertEquals("read", functionResponse.getString("name"))
        assertEquals("hello", functionResponse.getJSONObject("response").getJSONObject("output").getString("text"))
    }

    @Test
    fun vertexRequestsDropEmptyInlineDataParts() = runBlocking {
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
                              { "text": "ok" }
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
                baseUrl = server.url("/v1").toString(),
                modelId = "gemini-2.5-flash",
            )
            val conversation = listOf(
                JSONObject(
                    """
                    {
                      "role": "user",
                      "parts": [
                        { "text": "Inspect this image" },
                        { "inlineData": { "mimeType": "image/png", "data": "" } },
                        { "inlineData": { "mimeType": "image/png", "data": "YWJj" } }
                      ]
                    }
                    """.trimIndent()
                )
            )

            val result = client.createChatCompletion(
                settings = settings,
                systemPrompt = "",
                conversation = conversation,
            ).getOrThrow()

            assertEquals("ok", result.assistantText)

            val request = server.takeRequest()
            val payload = JSONObject(request.body.readUtf8())
            val parts = payload
                .getJSONArray("contents")
                .getJSONObject(0)
                .getJSONArray("parts")

            assertEquals(2, parts.length())
            assertFalse(parts.getJSONObject(0).has("inlineData"))
            assertEquals("YWJj", parts.getJSONObject(1).getJSONObject("inlineData").getString("data"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun vertexRequestsDropBlankTextWhenPartCarriesFunctionCall() = runBlocking {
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
                              { "text": "ok" }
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
                baseUrl = server.url("/v1").toString(),
                modelId = "gemini-2.5-flash",
            )
            val conversation = listOf(
                JSONObject(
                    """
                    {
                      "role": "model",
                      "parts": [
                        {
                          "text": "",
                          "functionCall": {
                            "id": "call-1",
                            "name": "read",
                            "args": { "path": "README.md" }
                          }
                        }
                      ]
                    }
                    """.trimIndent()
                )
            )

            val result = client.createChatCompletion(
                settings = settings,
                systemPrompt = "",
                conversation = conversation,
            ).getOrThrow()

            assertEquals("ok", result.assistantText)

            val request = server.takeRequest()
            val payload = JSONObject(request.body.readUtf8())
            val parts = payload
                .getJSONArray("contents")
                .getJSONObject(0)
                .getJSONArray("parts")

            assertEquals(1, parts.length())
            assertFalse(parts.getJSONObject(0).has("text"))
            assertEquals("read", parts.getJSONObject(0).getJSONObject("functionCall").getString("name"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun vertexRequestsDropBlankTextWhenPartCarriesInlineData() = runBlocking {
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
                              { "text": "ok" }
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
                baseUrl = server.url("/v1").toString(),
                modelId = "gemini-2.5-flash",
            )
            val conversation = listOf(
                JSONObject(
                    """
                    {
                      "role": "user",
                      "parts": [
                        {
                          "text": "",
                          "inlineData": { "mimeType": "image/png", "data": "YWJj" }
                        }
                      ]
                    }
                    """.trimIndent()
                )
            )

            val result = client.createChatCompletion(
                settings = settings,
                systemPrompt = "",
                conversation = conversation,
            ).getOrThrow()

            assertEquals("ok", result.assistantText)

            val request = server.takeRequest()
            val payload = JSONObject(request.body.readUtf8())
            val parts = payload
                .getJSONArray("contents")
                .getJSONObject(0)
                .getJSONArray("parts")

            assertEquals(1, parts.length())
            assertFalse(parts.getJSONObject(0).has("text"))
            assertEquals("YWJj", parts.getJSONObject(0).getJSONObject("inlineData").getString("data"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun streamVertexReportsPromptFeedbackBlockReason() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "text/event-stream")
                .setBody(
                    """
                    data: {"promptFeedback":{"blockReason":"SAFETY","blockReasonMessage":"blocked by safety","safetyRatings":[{"category":"HARM_CATEGORY_DANGEROUS_CONTENT","probability":"HIGH","blocked":true}]}}

                    """.trimIndent()
                )
        )
        server.start()

        try {
            val settings = AppSettings(
                provider = LlmProvider.VertexExpress,
                apiKey = "test-key",
                baseUrl = server.url("/v1").toString(),
                modelId = "gemini-2.5-flash",
            )

            val result = client.streamChatCompletion(
                settings = settings,
                systemPrompt = "",
                conversation = listOf(
                    JSONObject(
                        """
                        {
                          "role": "user",
                          "parts": [
                            { "text": "Hi" }
                          ]
                        }
                        """.trimIndent()
                    )
                ),
            )

            assertTrue(result.isFailure)
            val message = result.exceptionOrNull()?.message.orEmpty()
            assertTrue(message.contains("gemini_prompt_feedback"))
            assertTrue(message.contains("SAFETY"))
            assertTrue(message.contains("blocked by safety"))
            assertTrue(message.contains("HARM_CATEGORY_DANGEROUS_CONTENT"))
            assertTrue(!message.contains("Stream disconnected before completion"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun streamVertexReportsBlockedCandidateFinishReason() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "text/event-stream")
                .setBody(
                    """
                    data: {"candidates":[{"finishReason":"PROHIBITED_CONTENT","finishMessage":"policy block","safetyRatings":[{"category":"HARM_CATEGORY_HARASSMENT","probability":"MEDIUM","blocked":true}]}]}

                    """.trimIndent()
                )
        )
        server.start()

        try {
            val settings = AppSettings(
                provider = LlmProvider.VertexExpress,
                apiKey = "test-key",
                baseUrl = server.url("/v1").toString(),
                modelId = "gemini-2.5-flash",
            )

            val result = client.streamChatCompletion(
                settings = settings,
                systemPrompt = "",
                conversation = listOf(
                    JSONObject(
                        """
                        {
                          "role": "user",
                          "parts": [
                            { "text": "Hi" }
                          ]
                        }
                        """.trimIndent()
                    )
                ),
            )

            assertTrue(result.isFailure)
            val message = result.exceptionOrNull()?.message.orEmpty()
            assertTrue(message.contains("gemini_finish_reason"))
            assertTrue(message.contains("PROHIBITED_CONTENT"))
            assertTrue(message.contains("policy block"))
            assertTrue(message.contains("HARM_CATEGORY_HARASSMENT"))
            assertTrue(!message.contains("Stream disconnected before completion"))
        } finally {
            server.shutdown()
        }
    }
}
