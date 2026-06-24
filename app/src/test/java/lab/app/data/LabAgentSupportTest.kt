package lab.app.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test

class LabAgentSupportTest {
    @Test
    fun chineseAndSshRequestsForceToolUse() {
        assertTrue(shouldForceLabToolUseForText("连接远程机器并执行 uname -a"))
        assertTrue(shouldForceLabToolUseForText("use ssh to inspect the remote server"))
        assertTrue(shouldForceLabToolUseForText("本机执行通过才交付"))
        assertFalse(shouldForceLabToolUseForText("解释一下这个概念，不需要查资料"))
    }

    @Test
    fun emptyMcpSelectionUsesAllEnabledServers() {
        val first = McpServerConfig(
            id = "docs",
            displayName = "Docs",
            transport = McpTransportConfig.StreamableHttp("https://docs.example/mcp"),
        )
        val second = McpServerConfig(
            id = "local",
            displayName = "Local",
            transport = McpTransportConfig.StdIo("mcp-server"),
        )
        val disabled = McpServerConfig(
            id = "disabled",
            displayName = "Disabled",
            transport = McpTransportConfig.StreamableHttp("https://disabled.example/mcp"),
            isEnabled = false,
        )

        assertEquals(
            listOf("docs", "local"),
            resolveTurnMcpServerIds(
                selectedServerIds = emptyList(),
                enabledServers = listOf(first, second, disabled),
            ),
        )
        assertEquals(
            listOf("local"),
            resolveTurnMcpServerIds(
                selectedServerIds = listOf("missing", "local", "local"),
                enabledServers = listOf(first, second, disabled),
            ),
        )
    }

    @Test
    fun nativeParallelToolCallsFollowActiveModelCapabilities() {
        assertTrue(
            AppSettings(
                provider = LlmProvider.AnyRouter,
                baseUrl = LlmProvider.AnyRouter.defaultBaseUrl,
                apiKey = "test-key",
                modelId = "gpt-5.5",
            ).supportsNativeParallelToolCallsForActiveModel()
        )

        assertFalse(
            AppSettings(
                provider = LlmProvider.AnyRouter,
                baseUrl = LlmProvider.AnyRouter.defaultBaseUrl,
                apiKey = "test-key",
                modelId = "claude-opus-4-8",
            ).supportsNativeParallelToolCallsForActiveModel()
        )

        assertFalse(
            AppSettings(
                provider = LlmProvider.VertexExpress,
                baseUrl = LlmProvider.VertexExpress.defaultBaseUrl,
                apiKey = "test-key",
                modelId = "gemini-3-flash-preview",
            ).supportsNativeParallelToolCallsForActiveModel()
        )

        assertFalse(
            AppSettings(
                provider = LlmProvider.OpenAiCompatible,
                baseUrl = LlmProvider.OpenAiCompatible.defaultBaseUrl,
                apiKey = "test-key",
                modelId = "gpt-5.5",
                basicFunctionCallingCompatibilityMode = true,
            ).supportsNativeParallelToolCallsForActiveModel()
        )
    }

    @Test
    fun parallelToolUnsupportedDetectionAcceptsProviderParameterVariants() {
        assertTrue(
            isParallelToolCallsUnsupportedFailure(
                IllegalArgumentException("Unsupported parameter: parallelToolCalls.")
            )
        )
        assertTrue(
            isParallelToolCallsUnsupportedFailure(
                IllegalArgumentException("Unrecognized request argument supplied: parallel_tool_calls.")
            )
        )
        assertTrue(
            isParallelToolCallsUnsupportedFailure(
                IllegalArgumentException("parallel tool calls are not allowed for this model.")
            )
        )
        assertFalse(
            isParallelToolCallsUnsupportedFailure(
                IllegalArgumentException("The tool call arguments are invalid.")
            )
        )
    }

    @Test
    fun customInstructionsAlwaysReachProvider() {
        val settings = AppSettings(systemPrompt = "secret instruction")

        assertEquals("secret instruction", systemInstructionsForProvider(settings))
    }

    @Test
    fun malformedToolArgumentsReturnVisibleToolErrorBeforeExecution() {
        assertNull(malformedToolArgumentsOutput("read", """{"path":"README.md"}"""))
        assertNull(malformedToolArgumentsOutput("get_time", ""))

        val output = JSONObject(
            malformedToolArgumentsOutput("bash", """{"command":""")
                ?: error("Expected malformed arguments output.")
        )

        assertFalse(output.getBoolean("ok"))
        assertEquals("malformed_tool_arguments", output.getString("error"))
        assertTrue(output.getString("errmsg").contains("bash"))
        assertTrue(output.getString("errmsg").contains("valid JSON object"))
    }

    @Test
    fun runToolBatchParserKeepsOnlyValidJsonObjectArguments() {
        val parsed = parseRunToolBatchCalls(
            JSONArray().put(
                JSONObject()
                    .put("tool_name", "read")
                    .put("arguments", JSONObject().put("path", "README.md"))
            ).put(
                JSONObject()
                    .put("toolName", "get_time")
                    .put("argumentsJson", "")
            )
        )

        assertEquals("", parsed.errorMessage)
        assertEquals(2, parsed.calls.size)
        assertEquals("read", parsed.calls[0].toolName)
        assertEquals("README.md", JSONObject(parsed.calls[0].argumentsJson).getString("path"))
        assertEquals("get_time", parsed.calls[1].toolName)
        assertEquals("{}", parsed.calls[1].argumentsJson)
    }

    @Test
    fun runToolBatchParserRejectsInvalidCallsInsteadOfSkippingThem() {
        val missingName = parseRunToolBatchCalls(
            JSONArray().put(JSONObject().put("arguments_json", "{}"))
        )
        assertTrue(missingName.errorMessage.contains("tool_name"))

        val malformedArguments = parseRunToolBatchCalls(
            JSONArray().put(
                JSONObject()
                    .put("tool_name", "bash")
                    .put("arguments_json", """{"command":""")
            )
        )
        assertTrue(malformedArguments.errorMessage.contains("arguments_json"))
        assertTrue(malformedArguments.errorMessage.contains("valid JSON object"))

        val arrayArguments = parseRunToolBatchCalls(
            JSONArray().put(
                JSONObject()
                    .put("tool_name", "read")
                    .put("arguments", JSONArray().put("README.md"))
            )
        )
        assertTrue(arrayArguments.errorMessage.contains("arguments must be a JSON object"))
    }
}
