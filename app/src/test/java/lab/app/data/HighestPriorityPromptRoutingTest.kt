package lab.app.data

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class HighestPriorityPromptRoutingTest {
    private val client = OpenAiCompatibleClient()

    @Test
    fun openAiChatCompatibleUsesOnlyExplicitSystemPrompt() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "choices": [
                        { "message": { "role": "assistant", "content": "ok" } }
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
            )
            val result = client.createChatCompletion(
                settings = settings,
                systemPrompt = "Model local check.",
                conversation = client.buildConversation(
                    settings = settings,
                    messages = listOf(LlmMessage("user", listOf(LlmTextPart("hello")))),
                ),
            ).getOrThrow()

            assertEquals("ok", result.assistantText)
            val payload = JSONObject(server.takeRequest().body.readUtf8())
            val systemMessage = payload.getJSONArray("messages").getJSONObject(0)
            assertEquals("system", systemMessage.getString("role"))
            val content = systemMessage.getString("content")
            assertEquals("Model local check.", content)
            assertFalse(content.contains("交付前"))
            assertFalse(content.contains(AgentGoalRecoveryPhrase))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun geminiVertexUsesOnlyExplicitSystemInstruction() = runBlocking {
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
                            "parts": [{ "text": "ok" }]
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
            )
            val result = client.createChatCompletion(
                settings = settings,
                systemPrompt = "Model local check.",
                conversation = client.buildConversation(
                    settings = settings,
                    messages = listOf(LlmMessage("user", listOf(LlmTextPart("hello")))),
                ),
            ).getOrThrow()

            assertEquals("ok", result.assistantText)
            val payload = JSONObject(server.takeRequest().body.readUtf8())
            val text = payload
                .getJSONObject("systemInstruction")
                .getJSONArray("parts")
                .getJSONObject(0)
                .getString("text")
            assertEquals("Model local check.", text)
            assertFalse(text.contains("交付前"))
            assertFalse(text.contains(AgentGoalRecoveryPhrase))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun codexCliPromptUsesOnlyExplicitSystemPrompt() {
        val systemPrompt = highestPriorityLabSystemPrompt("Model local check.")
        val prompt = CodexCliBridge.buildPrompt(
            systemPrompt = systemPrompt,
            conversation = listOf(JSONObject().put("role", "user").put("content", "hello")),
            tools = emptyList(),
        )
        val command = CodexCliBridge.buildCommand(
            settings = AppSettings(provider = LlmProvider.CodexCli, modelId = "gpt-5.5"),
            prompt = prompt,
            systemPrompt = systemPrompt,
        )
        val encodedPrompt = Regex("printf '%s' '([^']+)' \\| base64 -d > \"\\${'$'}prompt_file\"").find(command)
            ?.groupValues
            ?.get(1)
            .orEmpty()
        val decodedPrompt = String(Base64.getDecoder().decode(encodedPrompt), Charsets.UTF_8)
        val encodedSystemPrompt = Regex("printf '%s' '([^']+)' \\| base64 -d > \"\\${'$'}system_prompt_file\"").find(command)
            ?.groupValues
            ?.get(1)
            .orEmpty()
        val decodedSystemPrompt = String(Base64.getDecoder().decode(encodedSystemPrompt), Charsets.UTF_8)

        assertFalse(decodedPrompt.contains("交付前"))
        assertFalse(decodedPrompt.contains(AgentGoalRecoveryPhrase))
        assertFalse(decodedPrompt.contains("Model local check."))
        assertFalse(decodedSystemPrompt.contains("交付前"))
        assertFalse(decodedSystemPrompt.contains(AgentGoalRecoveryPhrase))
        assertTrue(decodedSystemPrompt.contains("Model local check."))
        assertTrue(command.contains("set -- exec --ephemeral"))
        assertTrue(command.contains("developer_instructions=\"${'$'}(toml_string_file \"${'$'}system_prompt_file\")\""))
    }
}
