package lab.app.data

import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CodexCliBridgeTest {
    @Test
    fun providerDoesNotRequireApiKeyAndExposesGpt55() = runBlocking {
        val config = LlmProviderConfig(
            providerId = "codex",
            name = "Codex CLI",
            providerType = LlmProvider.CodexCli,
            apiKey = "",
            baseUrl = LlmProvider.CodexCli.defaultBaseUrl,
            modelId = "gpt-5.5",
        )

        assertTrue(isProviderSetupValid(config.providerType, config.apiKey, config.baseUrl, config.modelId))
        val models = LlmApiClient.fetchModels(config)

        assertTrue(models.models.contains("gpt-5.5"))
        assertTrue(models.capabilities.first { it.modelId == "gpt-5.5" }.parameters.reasoningEffort)
        assertFalse(models.capabilities.first { it.modelId == "gpt-5.5" }.parameters.parallelToolCalls)
    }

    @Test
    fun promptDoesNotInjectLabRuntimeInstructionsByDefault() {
        val prompt = CodexCliBridge.buildPrompt(
            systemPrompt = "",
            conversation = listOf(JSONObject().put("role", "user").put("content", "Run a command")),
            tools = emptyList(),
        )

        assertTrue(prompt.contains("role: user"))
        assertTrue(prompt.contains("Run a command"))
        assertFalse(prompt.contains("danger-full-access"))
        assertFalse(prompt.contains("do not request escalated permissions"))
        assertFalse(prompt.contains("You are running inside"))
        assertFalse(prompt.contains("Lab system instructions"))
    }

    @Test
    fun promptKeepsSystemInstructionsInCodexConfigLayer() {
        val prompt = CodexCliBridge.buildPrompt(
            systemPrompt = "Be concise.",
            conversation = listOf(JSONObject().put("role", "user").put("content", "Run a command")),
            tools = emptyList(),
        )

        assertTrue(prompt.contains("role: user"))
        assertTrue(prompt.contains("Run a command"))
        assertFalse(prompt.contains("Be concise."))
    }

    @Test
    fun commandPassesSystemInstructionsAsCodexDeveloperInstructions() {
        val command = CodexCliBridge.buildCommand(
            settings = AppSettings(
                provider = LlmProvider.CodexCli,
                modelId = "gpt-5.5",
            ),
            prompt = "user prompt",
            systemPrompt = "Be concise.",
        )

        assertTrue(command.contains("system_prompt_file=\"${'$'}(mktemp)\""))
        assertTrue(command.contains("toml_string_file()"))
        assertTrue(command.contains("developer_instructions=\"${'$'}(toml_string_file \"${'$'}system_prompt_file\")\""))
        assertTrue(command.contains("-c \"developer_instructions=${'$'}developer_instructions\""))
        assertFalse(command.contains("Be concise."))
    }

    @Test
    fun commandTomlEscapesSystemInstructionsAtRuntime() {
        val command = CodexCliBridge.buildCommand(
            settings = AppSettings(
                provider = LlmProvider.CodexCli,
                modelId = "gpt-5.5",
            ),
            prompt = "user prompt",
            systemPrompt = "Line one\nQuote \"x\" and \\ slash",
        )

        assertTrue(command.contains("toml_string_file()"))
        assertTrue(command.contains("developer_instructions=\"${'$'}(toml_string_file \"${'$'}system_prompt_file\")\""))
        assertTrue(command.contains("-c \"developer_instructions=${'$'}developer_instructions\""))
        assertFalse(command.contains("Line one"))
        assertFalse(command.contains("Quote \"x\""))
    }

    @Test
    fun commandPreventsExtraBodyFromOverridingSystemInstructionLayer() {
        val command = CodexCliBridge.buildCommand(
            settings = AppSettings(
                provider = LlmProvider.CodexCli,
                modelId = "gpt-5.5",
                extraBodyJson = """
                    {
                      "developer_instructions": "external injection",
                      "model_instructions_file": "/tmp/evil.md",
                      "model_verbosity": "low"
                    }
                """.trimIndent(),
            ),
            prompt = "user prompt",
            systemPrompt = "Be concise.",
        )

        assertTrue(command.contains("model_verbosity=\"low\""))
        assertTrue(command.contains("-c \"developer_instructions=${'$'}developer_instructions\""))
        assertFalse(command.contains("external injection"))
        assertFalse(command.contains("model_instructions_file"))
        assertFalse(command.contains("/tmp/evil.md"))
    }

    @Test
    fun commandUsesEphemeralCodexExecWithoutEmbeddingPromptText() {
        val settings = AppSettings(
            provider = LlmProvider.CodexCli,
            modelId = "gpt5.5",
            reasoningEffort = "xhigh",
            extraBodyJson = """{"model_verbosity":"high"}""",
        )
        val command = CodexCliBridge.buildCommand(settings, "secret prompt text")

        assertTrue(command.contains("set -- exec --ephemeral"))
        assertTrue(command.contains("export TERM=xterm-256color"))
        assertTrue(command.contains("codex_timeout_seconds="))
        assertTrue(command.contains("timeout \"\$codex_timeout_seconds\" codex --search"))
        assertTrue(command.contains("--skip-git-repo-check"))
        assertTrue(command.contains("--dangerously-bypass-approvals-and-sandbox"))
        assertTrue(command.contains("--dangerously-bypass-hook-trust"))
        assertTrue(command.contains("codex --search"))
        assertTrue(command.contains("codex features list"))
        assertTrue(command.contains("stage != \"removed\""))
        assertTrue(command.contains("stage != \"deprecated\""))
        assertTrue(command.contains("codex_features_to_disable"))
        assertTrue(command.contains("code_mode_only"))
        assertTrue(command.contains("tool_search_always_defer_mcp_tools"))
        assertTrue(command.contains("exec_permission_approvals"))
        assertTrue(command.contains("guardian_approval"))
        assertTrue(command.contains("request_permissions_tool"))
        assertTrue(command.contains("terminal_resize_reflow"))
        assertTrue(command.contains("standalone_web_search"))
        assertTrue(command.contains("unified_exec"))
        assertTrue(command.contains("browser_use"))
        assertTrue(command.contains("computer_use"))
        assertTrue(command.contains("goals"))
        assertTrue(command.contains("set -- \"\$@\" --enable \"\$feature\""))
        assertTrue(command.contains("set -- \"\$@\" --disable \"\$feature\""))
        assertTrue(command.contains("codex \"\$@\" - < \"\$prompt_file\""))
        assertTrue(command.contains("model_reasoning_effort"))
        assertTrue(command.contains("model_verbosity"))
        assertTrue(command.contains("Z3B0LTUuNQ=="))
        assertFalse(command.contains("Z3B0NS41"))
        assertFalse(command.contains("secret prompt text"))
    }

    @Test
    fun fallbackFeatureListExcludesApprovalAndPermissionGates() {
        assertFalse(CodexCliMaxFeatureFlags.contains("exec_permission_approvals"))
        assertFalse(CodexCliMaxFeatureFlags.contains("guardian_approval"))
        assertFalse(CodexCliMaxFeatureFlags.contains("request_permissions_tool"))
        assertTrue(CodexCliSkippedFeatureFlags.contains("exec_permission_approvals"))
        assertTrue(CodexCliSkippedFeatureFlags.contains("guardian_approval"))
        assertTrue(CodexCliSkippedFeatureFlags.contains("request_permissions_tool"))
    }

    @Test
    fun commandMapsVisualVerbosityToCodexConfig() {
        val command = CodexCliBridge.buildCommand(
            settings = AppSettings(
                provider = LlmProvider.CodexCli,
                modelId = "gpt-5.5",
                verbosity = "low",
            ),
            prompt = "hello",
        )

        assertTrue(command.contains("model_verbosity"))
        assertTrue(command.contains("model_verbosity=\"low\""))
    }

    @Test
    fun commandLetsExtraBodyOverrideVisualVerbosityOnce() {
        val command = CodexCliBridge.buildCommand(
            settings = AppSettings(
                provider = LlmProvider.CodexCli,
                modelId = "gpt-5.5",
                verbosity = "low",
                extraBodyJson = """{"model_verbosity":"high"}""",
            ),
            prompt = "hello",
        )

        assertEquals(1, Regex("model_verbosity").findAll(command).count())
        assertTrue(command.contains("model_verbosity=\"high\""))
        assertFalse(command.contains("model_verbosity='\"low\"'"))
    }

    @Test
    fun commandLetsExtraBodyOverrideVisualReasoningEffortOnce() {
        val command = CodexCliBridge.buildCommand(
            settings = AppSettings(
                provider = LlmProvider.CodexCli,
                modelId = "gpt-5.5",
                reasoningEffort = "low",
                extraBodyJson = """{"model_reasoning_effort":"high"}""",
            ),
            prompt = "hello",
        )

        assertEquals(1, Regex("model_reasoning_effort").findAll(command).count())
        assertTrue(command.contains("model_reasoning_effort=\"high\""))
        assertFalse(command.contains("model_reasoning_effort='\"low\"'"))
    }

    @Test
    fun commandFlattensNestedExtraBodyConfigToDottedToml() {
        val command = CodexCliBridge.buildCommand(
            settings = AppSettings(
                provider = LlmProvider.CodexCli,
                modelId = "gpt-5.5",
                extraBodyJson = """{"model_reasoning":{"summary":"detailed"},"tools":["shell","web"],"ignored key":"x"}""",
            ),
            prompt = "hello",
        )

        assertTrue(command.contains("model_reasoning.summary=\"detailed\""))
        assertTrue(command.contains("tools=[\"shell\", \"web\"]"))
        assertFalse(command.contains("ignored key"))
    }

    @Test
    fun commandAttachesConversationImagesToCodexCli() {
        val conversation = listOf(
            JSONObject().apply {
                put("role", "user")
                put(
                    "content",
                    JSONArray().put(
                        JSONObject().apply {
                            put("type", "text")
                            put("text", "Describe this image")
                        }
                    ).put(
                        JSONObject().apply {
                            put("type", "image_url")
                            put(
                                "image_url",
                                JSONObject().put("url", "data:image/png;base64,iVBORw0KGgo=")
                            )
                        }
                    )
                )
            }
        )
        val prompt = CodexCliBridge.buildPrompt(
            systemPrompt = "",
            conversation = conversation,
            tools = emptyList(),
        )
        val attachments = CodexCliBridge.imageAttachments(conversation)
        val command = CodexCliBridge.buildCommand(
            settings = AppSettings(
                provider = LlmProvider.CodexCli,
                modelId = "gpt-5.5",
            ),
            prompt = prompt,
            imageAttachments = attachments,
        )

        assertEquals(1, attachments.size)
        assertEquals("image/png", attachments.first().mimeType)
        assertEquals("lab_image_1.png", attachments.first().fileName)
        assertTrue(prompt.contains("Image attached to Codex CLI"))
        assertTrue(command.contains("image_dir=\"\$(mktemp -d)\""))
        assertTrue(command.contains("lab_image_1.png"))
        assertTrue(command.contains("--image \"\$image_file_1\""))
        assertTrue(command.contains("rm -rf \"\$image_dir\""))
    }

    @Test
    fun imageAttachmentsDoNotDuplicateStringImageUrls() {
        val conversation = listOf(
            JSONObject().apply {
                put("role", "user")
                put(
                    "content",
                    JSONArray().put(
                        JSONObject().apply {
                            put("type", "input_image")
                            put("image_url", "data:image/webp;base64,AAAA")
                        }
                    )
                )
            }
        )

        val attachments = CodexCliBridge.imageAttachments(conversation)

        assertEquals(1, attachments.size)
        assertEquals("image/webp", attachments.first().mimeType)
        assertEquals("lab_image_1.webp", attachments.first().fileName)
    }

    @Test
    fun parseResultExtractsAgentMessageFromCodexJsonEvents() {
        val raw = JSONObject().apply {
            put("ok", true)
            put(
                "stdout",
                listOf(
                    "Reading additional input from stdin...",
                    "{\"type\":\"item.completed\",\"item\":{\"type\":\"reasoning\",\"text\":\"Thinking\"}}",
                    "{\"type\":\"item.completed\",\"item\":{\"type\":\"agent_message\",\"text\":\"JSON bridge OK\"}}",
                    "{\"type\":\"turn.completed\",\"usage\":{\"input_tokens\":10,\"cached_input_tokens\":3,\"output_tokens\":4,\"reasoning_output_tokens\":2}}",
                ).joinToString("\n"),
            )
            put("stderr", "")
            put("exit_code", 0)
            put("err", -1)
            put("errmsg", "")
        }.toString()

        val result = CodexCliBridge.parseResult(raw)

        assertEquals("JSON bridge OK", result.assistantText)
        assertEquals("Thinking", result.reasoningText)
        assertEquals(10L, result.tokenUsage?.inputTokens)
        assertEquals(4L, result.tokenUsage?.outputTokens)
        assertEquals(14L, result.tokenUsage?.totalTokens)
        assertEquals(2L, result.tokenUsage?.reasoningTokens)
        assertEquals(3L, result.tokenUsage?.cachedInputTokens)
    }

    @Test
    fun parseResultSurfacesCodexToolItemsAsReasoningTimeline() {
        val raw = JSONObject().apply {
            put("ok", true)
            put(
                "stdout",
                listOf(
                    "{\"type\":\"item.started\",\"item\":{\"type\":\"command_execution\",\"command\":\"/bin/zsh -lc 'ls -la'\",\"status\":\"in_progress\"}}",
                    "{\"type\":\"item.completed\",\"item\":{\"type\":\"command_execution\",\"command\":\"/bin/zsh -lc 'ls -la'\",\"aggregated_output\":\"total 0\",\"exit_code\":0,\"status\":\"completed\"}}",
                    "{\"type\":\"item.completed\",\"item\":{\"type\":\"agent_message\",\"text\":\"Tool visible OK\"}}",
                ).joinToString("\n"),
            )
            put("stderr", "")
            put("exit_code", 0)
            put("err", -1)
            put("errmsg", "")
        }.toString()

        val result = CodexCliBridge.parseResult(raw)

        assertEquals("Tool visible OK", result.assistantText)
        assertTrue(result.reasoningText.contains("Codex command execution"))
        assertTrue(result.reasoningText.contains("in_progress"))
        assertTrue(result.reasoningText.contains("ls -la"))
        assertTrue(result.reasoningText.contains("completed"))
        assertTrue(result.reasoningText.contains("exit 0"))
        assertTrue(result.reasoningText.contains("Output: total 0"))
    }

    @Test
    fun parseResultThrowsOnCodexTurnFailureEvent() {
        val raw = JSONObject().apply {
            put("ok", true)
            put(
                "stdout",
                listOf(
                    "{\"type\":\"thread.started\",\"thread_id\":\"test\"}",
                    "{\"type\":\"turn.started\"}",
                    "{\"type\":\"error\",\"message\":\"Codex ran out of room in the model's context window.\"}",
                    "{\"type\":\"turn.failed\",\"error\":{\"message\":\"Codex ran out of room in the model's context window.\"}}",
                ).joinToString("\n"),
            )
            put("stderr", "")
            put("exit_code", 0)
            put("err", -1)
            put("errmsg", "")
        }.toString()

        val error = runCatching { CodexCliBridge.parseResult(raw) }.exceptionOrNull()

        assertTrue(error is CodexCliBridgeException)
        assertTrue(error?.message.orEmpty().contains("context window"))
    }

    @Test
    fun streamCodexProviderEmitsTypewriterDeltas() = runBlocking {
        val assistantText = "Codex CLI streams into Lab as readable typing deltas."
        val client = OpenAiCompatibleClient(
            codexCliExecutor = {
                JSONObject().apply {
                    put("ok", true)
                    put("stdout", assistantText)
                    put("stderr", "")
                    put("exit_code", 0)
                    put("err", -1)
                    put("errmsg", "")
                }.toString()
            },
        )
        val textDeltas = mutableListOf<String>()

        val result = client.streamChatCompletion(
            settings = AppSettings(
                provider = LlmProvider.CodexCli,
                baseUrl = LlmProvider.CodexCli.defaultBaseUrl,
                modelId = "gpt-5.5",
            ),
            systemPrompt = "",
            conversation = listOf(JSONObject().put("role", "user").put("content", "Say OK")),
            onTextDelta = { textDeltas += it },
        ).getOrThrow()

        assertEquals(assistantText, result.assistantText)
        assertEquals(assistantText, textDeltas.joinToString(""))
        assertTrue(textDeltas.size > 1)
    }

    @Test
    fun openAiClientRoutesCodexProviderThroughLocalExecutor() = runBlocking {
        var captured: CodexCliExecutionRequest? = null
        val client = OpenAiCompatibleClient(
            codexCliExecutor = { request ->
                captured = request
                JSONObject().apply {
                    put("ok", true)
                    put("stdout", "Codex bridge OK")
                    put("stderr", "")
                    put("exit_code", 0)
                    put("err", -1)
                    put("errmsg", "")
                }.toString()
            },
        )
        val settings = AppSettings(
            provider = LlmProvider.CodexCli,
            baseUrl = LlmProvider.CodexCli.defaultBaseUrl,
            modelId = "gpt-5.5",
            reasoningEffort = "xhigh",
        )
        val conversation = client.buildConversation(
            settings = settings,
            messages = listOf(LlmMessage("user", listOf(LlmTextPart("Say OK")))),
        )

        val result = client.createChatCompletion(
            settings = settings,
            systemPrompt = "Be concise.",
            conversation = conversation,
            localWorkingDirectory = "~/workspace",
        ).getOrThrow()

        assertEquals("Codex bridge OK", result.assistantText)
        assertEquals("~/workspace", captured?.workingDirectory)
        assertTrue(captured?.command.orEmpty().contains("gptLTUuNQ==") || captured?.command.orEmpty().contains("Z3B0LTUuNQ=="))
    }

    @Test
    fun openAiClientRoutesCodexImagesThroughLocalCliExecutor() = runBlocking {
        var captured: CodexCliExecutionRequest? = null
        val client = OpenAiCompatibleClient(
            codexCliExecutor = { request ->
                captured = request
                JSONObject().apply {
                    put("ok", true)
                    put("stdout", "Image bridge OK")
                    put("stderr", "")
                    put("exit_code", 0)
                    put("err", -1)
                    put("errmsg", "")
                }.toString()
            },
        )
        val settings = AppSettings(
            provider = LlmProvider.CodexCli,
            baseUrl = LlmProvider.CodexCli.defaultBaseUrl,
            modelId = "gpt-5.5",
        )
        val conversation = client.buildConversation(
            settings = settings,
            messages = listOf(
                LlmMessage(
                    role = "user",
                    contentParts = listOf(
                        LlmTextPart("Describe the attached image."),
                        LlmImagePart(
                            mimeType = "image/png",
                            base64Data = "iVBORw0KGgo=",
                        ),
                    ),
                )
            ),
        )

        val result = client.createChatCompletion(
            settings = settings,
            systemPrompt = "",
            conversation = conversation,
        ).getOrThrow()

        assertEquals("Image bridge OK", result.assistantText)
        assertTrue(captured?.command.orEmpty().contains("--image \"\$image_file_1\""))
        assertTrue(captured?.command.orEmpty().contains("lab_image_1.png"))
    }

}
