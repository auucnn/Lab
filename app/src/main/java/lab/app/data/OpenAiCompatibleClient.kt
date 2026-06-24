package lab.app.data

import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSource
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.net.URI
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToLong

class OpenAiCompatibleClient(
    private val diagnosticLogger: LabDiagnosticLogger = LabDiagnosticLogger.NoOp,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(DefaultHttpConnectTimeoutMillis, TimeUnit.MILLISECONDS)
        .readTimeout(DefaultHttpReadTimeoutMillis, TimeUnit.MILLISECONDS)
        .writeTimeout(DefaultHttpWriteTimeoutMillis, TimeUnit.MILLISECONDS)
        .callTimeout(DefaultHttpCallTimeoutMillis, TimeUnit.MILLISECONDS)
        .build(),
    private val codexCliExecutor: (suspend (CodexCliExecutionRequest) -> String)? = null,
    private val allowInsecureModelTransportForTesting: Boolean = false,
) {
    private val requestCounter = AtomicLong(1)
    private val anyRouterCodexInstallationId = UUID.randomUUID().toString()
    private val anyRouterCodexRouteIdentities = ConcurrentHashMap<String, AnyRouterCodexRouteIdentity>()
    private val anyRouterClaudeRouteIdentities = ConcurrentHashMap<String, AnyRouterClaudeRouteIdentity>()

    suspend fun createChatCompletion(
        settings: AppSettings,
        systemPrompt: String,
        conversation: List<JSONObject>,
        tools: List<JSONObject> = emptyList(),
        toolChoice: String? = null,
        parallelToolCalls: Boolean? = null,
        disableReasoning: Boolean = false,
        localWorkingDirectory: String? = null,
    ): Result<ChatCompletionResult> {
        val requestId = nextLlmRequestId()
        diagnosticLogger.event(
            category = "llm",
            event = "request_start",
            requestId = requestId,
            details = llmDiagnosticDetails(settings) + mapOf(
                "streaming" to false,
                "conversation_message_count" to conversation.size,
                "tool_count" to tools.size,
                "tool_choice" to toolChoice.orEmpty(),
                "parallel_tool_calls" to parallelToolCalls,
            ),
        )
        return try {
            if (settings.provider == LlmProvider.CodexCli) {
                val result = executeCodexCliCompletion(
                    settings = settings,
                    systemPrompt = systemPrompt,
                    conversation = conversation,
                    tools = tools,
                    localWorkingDirectory = localWorkingDirectory,
                )
                diagnosticLogger.event(
                    category = "llm",
                    event = "request_end",
                    requestId = requestId,
                    details = mapOf(
                        "transport" to "codex_cli",
                        "assistant_text_chars" to result.assistantText.length,
                        "tool_call_count" to result.toolCalls.size,
                    ) + result.tokenUsage.diagnosticDetails(),
                )
                return Result.success(result)
            }

            val maxAttempts = maxHttpAttempts(settings)
            var lastFailure: Throwable? = null
            for (attempt in 1..maxAttempts) {
                val request = when (settings.provider) {
                    LlmProvider.OpenAiResponses -> buildOpenAiResponsesRequest(
                        settings = settings,
                        systemPrompt = systemPrompt,
                        conversation = conversation,
                        tools = tools,
                        toolChoice = toolChoice,
                        parallelToolCalls = parallelToolCalls,
                        disableReasoning = disableReasoning,
                    )

                    LlmProvider.OpenAiCompatible,
                    LlmProvider.GrokChat,
                    LlmProvider.DeepSeekChat -> buildOpenAiRequest(
                        settings = settings,
                        systemPrompt = systemPrompt,
                        conversation = conversation,
                        tools = tools,
                        toolChoice = toolChoice,
                        parallelToolCalls = parallelToolCalls,
                        disableReasoning = disableReasoning,
                    )

                    LlmProvider.AnyRouter -> buildAnyRouterRequest(
                        settings = settings,
                        systemPrompt = systemPrompt,
                        conversation = conversation,
                        tools = tools,
                        toolChoice = toolChoice,
                        parallelToolCalls = parallelToolCalls,
                        stream = false,
                        disableReasoning = disableReasoning,
                    )

                    LlmProvider.VertexExpress -> buildVertexRequest(
                        settings = settings,
                        systemPrompt = systemPrompt,
                        conversation = conversation,
                        tools = tools,
                        toolChoice = toolChoice,
                    )

                    LlmProvider.AnthropicMessages -> buildAnthropicMessagesRequest(
                        settings = settings,
                        systemPrompt = systemPrompt,
                        conversation = conversation,
                        tools = tools,
                        toolChoice = toolChoice,
                    )

                    LlmProvider.CodexCli -> error("Codex CLI provider is handled before HTTP request creation.")
                }

                val responsePayload = executeRequest(request)
                val json = parseJsonObject(responsePayload.bodyString)

                if (!responsePayload.isSuccessful) {
                    val errorMessage = decorateLlmErrorMessage(
                        settings = settings,
                        responsePayload = responsePayload,
                        message = extractLlmErrorMessage(json, responsePayload),
                    )
                    val failure = buildLlmRequestException(responsePayload, errorMessage)
                    if (shouldRetryHttpRequest(settings, responsePayload, attempt, maxAttempts)) {
                        lastFailure = failure
                        diagnosticLogger.event(
                            category = "llm",
                            event = "request_retry",
                            requestId = requestId,
                            details = llmDiagnosticDetails(settings) + mapOf(
                                "streaming" to false,
                                "http_code" to responsePayload.code,
                                "attempt" to attempt,
                                "max_attempts" to maxAttempts,
                            ),
                        )
                        delay(httpRetryDelayMillis(responsePayload, attempt))
                        continue
                    }
                    throw failure
                }

                val sseResult = if (json == null) {
                    parseSuccessfulSseResponse(settings, responsePayload)
                } else {
                    null
                }
                if (json == null && sseResult == null) {
                    error(buildUnexpectedResponseMessage(responsePayload))
                }

                val result = sseResult ?: when (settings.provider) {
                    LlmProvider.OpenAiResponses -> parseOpenAiResponses(json!!)
                    LlmProvider.OpenAiCompatible,
                    LlmProvider.GrokChat,
                    LlmProvider.DeepSeekChat -> parseOpenAiChatCompletion(json!!)
                    LlmProvider.AnyRouter -> parseAnyRouterResponse(settings, json!!)
                    LlmProvider.VertexExpress -> parseVertexGenerateContent(json!!)
                    LlmProvider.AnthropicMessages -> parseAnthropicMessage(json!!)
                    LlmProvider.CodexCli -> error("Codex CLI provider is handled before HTTP response parsing.")
                }
                diagnosticLogger.event(
                    category = "llm",
                    event = "request_end",
                    requestId = requestId,
                    details = mapOf(
                        "http_code" to responsePayload.code,
                        "content_type" to responsePayload.contentType,
                        "request_url" to responsePayload.requestUrl,
                        "assistant_text_chars" to result.assistantText.length,
                        "tool_call_count" to result.toolCalls.size,
                        "attempt" to attempt,
                    ) + result.tokenUsage.diagnosticDetails(),
                )
                return Result.success(result)
            }
            throw lastFailure ?: IllegalStateException("LLM request failed.")
        } catch (cancellationException: CancellationException) {
            throw cancellationException
        } catch (throwable: Throwable) {
            diagnosticLogger.exception(
                category = "llm",
                event = "request_failed",
                requestId = requestId,
                throwable = throwable,
                details = llmDiagnosticDetails(settings) + mapOf("streaming" to false),
            )
            Result.failure(throwable)
        }
    }

    suspend fun streamChatCompletion(
        settings: AppSettings,
        systemPrompt: String,
        conversation: List<JSONObject>,
        tools: List<JSONObject> = emptyList(),
        toolChoice: String? = null,
        parallelToolCalls: Boolean? = null,
        onTextDelta: suspend (String) -> Unit = {},
        onReasoningDelta: suspend (String) -> Unit = {},
        onReasoningSummaryDelta: suspend (String) -> Unit = {},
        onStreamActivity: suspend () -> Unit = {},
        localWorkingDirectory: String? = null,
    ): Result<ChatCompletionResult> {
        val requestId = nextLlmRequestId()
        diagnosticLogger.event(
            category = "llm",
            event = "request_start",
            requestId = requestId,
            details = llmDiagnosticDetails(settings) + mapOf(
                "streaming" to true,
                "conversation_message_count" to conversation.size,
                "tool_count" to tools.size,
                "tool_choice" to toolChoice.orEmpty(),
                "parallel_tool_calls" to parallelToolCalls,
            ),
        )
        return try {
            val result = when (settings.provider) {
                LlmProvider.CodexCli -> {
                    onStreamActivity()
                    executeCodexCliCompletion(
                        settings = settings,
                        systemPrompt = systemPrompt,
                        conversation = conversation,
                        tools = tools,
                        localWorkingDirectory = localWorkingDirectory,
                    ).also { result ->
                        if (result.reasoningText.isNotBlank()) {
                            onReasoningDelta(result.reasoningText)
                        }
                        if (result.reasoningSummaryText.isNotBlank()) {
                            onReasoningSummaryDelta(result.reasoningSummaryText)
                        }
                        emitSyntheticTypingDeltas(
                            text = result.assistantText,
                            onTextDelta = onTextDelta,
                            onStreamActivity = onStreamActivity,
                        )
                        onStreamActivity()
                    }
                }

                LlmProvider.OpenAiResponses -> streamOpenAiResponses(
                    settings = settings,
                    systemPrompt = systemPrompt,
                    conversation = conversation,
                    tools = tools,
                    toolChoice = toolChoice,
                    parallelToolCalls = parallelToolCalls,
                    onTextDelta = onTextDelta,
                    onReasoningDelta = onReasoningDelta,
                    onReasoningSummaryDelta = onReasoningSummaryDelta,
                    onStreamActivity = onStreamActivity,
                )

                LlmProvider.OpenAiCompatible,
                LlmProvider.GrokChat,
                LlmProvider.DeepSeekChat -> streamOpenAiChatCompletion(
                    settings = settings,
                    systemPrompt = systemPrompt,
                    conversation = conversation,
                    tools = tools,
                    toolChoice = toolChoice,
                    parallelToolCalls = parallelToolCalls,
                    onTextDelta = onTextDelta,
                    onReasoningDelta = onReasoningDelta,
                    onReasoningSummaryDelta = onReasoningSummaryDelta,
                    onStreamActivity = onStreamActivity,
                )

                LlmProvider.AnyRouter -> streamAnyRouter(
                    settings = settings,
                    systemPrompt = systemPrompt,
                    conversation = conversation,
                    tools = tools,
                    toolChoice = toolChoice,
                    parallelToolCalls = parallelToolCalls,
                    onTextDelta = onTextDelta,
                    onReasoningDelta = onReasoningDelta,
                    onReasoningSummaryDelta = onReasoningSummaryDelta,
                    onStreamActivity = onStreamActivity,
                )

                LlmProvider.VertexExpress -> streamVertexGenerateContent(
                    settings = settings,
                    systemPrompt = systemPrompt,
                    conversation = conversation,
                    tools = tools,
                    toolChoice = toolChoice,
                    onTextDelta = onTextDelta,
                    onStreamActivity = onStreamActivity,
                )

                LlmProvider.AnthropicMessages -> streamAnthropicMessages(
                    settings = settings,
                    systemPrompt = systemPrompt,
                    conversation = conversation,
                    tools = tools,
                    toolChoice = toolChoice,
                    onTextDelta = onTextDelta,
                    onReasoningDelta = onReasoningDelta,
                    onReasoningSummaryDelta = onReasoningSummaryDelta,
                    onStreamActivity = onStreamActivity,
                )
            }
            diagnosticLogger.event(
                category = "llm",
                event = "request_end",
                requestId = requestId,
                details = mapOf(
                    "streaming" to true,
                    "assistant_text_chars" to result.assistantText.length,
                    "tool_call_count" to result.toolCalls.size,
                ) + result.tokenUsage.diagnosticDetails(),
            )
            Result.success(result)
        } catch (cancellationException: CancellationException) {
            throw cancellationException
        } catch (throwable: Throwable) {
            diagnosticLogger.exception(
                category = "llm",
                event = "request_failed",
                requestId = requestId,
                throwable = throwable,
                details = llmDiagnosticDetails(settings) + mapOf("streaming" to true),
            )
            Result.failure(throwable)
        }
    }

    fun buildConversation(
        settings: AppSettings,
        messages: List<LlmMessage>,
    ): List<JSONObject> = messages.map { message ->
        message.providerPayload?.takeIf { isProviderPayloadFor(settings, it) }?.let { payload ->
            return@map JSONObject(payload.toString())
        }
        when (settings.provider) {
            LlmProvider.OpenAiResponses -> serializeOpenAiResponsesConversationMessage(message)
            LlmProvider.OpenAiCompatible,
            LlmProvider.GrokChat,
            LlmProvider.DeepSeekChat,
            LlmProvider.CodexCli -> serializeOpenAiConversationMessage(message)
            LlmProvider.AnyRouter -> when (settings.anyRouterWire()) {
                AnyRouterWire.OpenAiResponses -> serializeOpenAiResponsesConversationMessage(message)
                AnyRouterWire.AnthropicMessages -> serializeAnthropicConversationMessage(message)
                AnyRouterWire.OpenAiChat -> serializeOpenAiConversationMessage(message)
            }
            LlmProvider.VertexExpress -> serializeVertexConversationMessage(message)
            LlmProvider.AnthropicMessages -> serializeAnthropicConversationMessage(message)
        }
    }

    suspend fun createOpenAiResponsesCompaction(
        settings: AppSettings,
        input: List<JSONObject>,
    ): Result<OpenAiResponsesCompactionResult> {
        if (settings.provider != LlmProvider.OpenAiResponses) {
            return Result.failure(IllegalArgumentException("Compaction endpoint requires OpenAI Responses provider."))
        }
        val requestId = nextLlmRequestId()
        diagnosticLogger.event(
            category = "llm",
            event = "compact_request_start",
            requestId = requestId,
            details = llmDiagnosticDetails(settings) + mapOf(
                "conversation_message_count" to input.size,
            ),
        )
        return try {
            val responsePayload = executeRequest(
                buildOpenAiResponsesCompactionRequest(
                    settings = settings,
                    input = input,
                )
            )
            val json = parseJsonObject(responsePayload.bodyString)
            if (!responsePayload.isSuccessful) {
                val errorMessage = extractLlmErrorMessage(json, responsePayload)
                throw buildLlmRequestException(responsePayload, errorMessage)
            }
            if (json == null) {
                error(buildUnexpectedResponseMessage(responsePayload))
            }
            val output = json.optJSONArray("output")
                ?: error("Missing compaction output in response.")
            val assistantText = extractOpenAiResponsesOutputText(output)
            val result = OpenAiResponsesCompactionResult(
                assistantText = assistantText,
                providerPayload = buildOpenAiResponsesProviderPayload(settings, output),
            )
            diagnosticLogger.event(
                category = "llm",
                event = "compact_request_end",
                requestId = requestId,
                details = mapOf(
                    "http_code" to responsePayload.code,
                    "content_type" to responsePayload.contentType,
                    "request_url" to responsePayload.requestUrl,
                    "output_item_count" to output.length(),
                    "assistant_text_chars" to assistantText.length,
                ),
            )
            Result.success(result)
        } catch (cancellationException: CancellationException) {
            throw cancellationException
        } catch (throwable: Throwable) {
            diagnosticLogger.exception(
                category = "llm",
                event = "compact_request_failed",
                requestId = requestId,
                throwable = throwable,
                details = llmDiagnosticDetails(settings),
            )
            Result.failure(throwable)
        }
    }

    fun buildToolResultMessage(
        settings: AppSettings,
        callId: String,
        name: String,
        output: String,
    ): JSONObject = when {
        settings.provider == LlmProvider.AnyRouter &&
            settings.anyRouterWire() == AnyRouterWire.OpenAiResponses -> JSONObject().apply {
                put("type", "function_call_output")
                put("call_id", callId)
                put("output", output)
            }

        settings.provider == LlmProvider.AnyRouter &&
            settings.anyRouterWire() == AnyRouterWire.AnthropicMessages -> JSONObject().apply {
                put("role", "user")
                put(
                    "content",
                    JSONArray().put(
                        JSONObject().apply {
                            put("type", "tool_result")
                            put("tool_use_id", callId)
                            put("content", output)
                        }
                    )
                )
            }

        else -> when (settings.provider) {
            LlmProvider.OpenAiResponses -> JSONObject().apply {
                put("type", "function_call_output")
                put("call_id", callId)
                put("output", output)
            }

            LlmProvider.OpenAiCompatible,
            LlmProvider.GrokChat,
            LlmProvider.DeepSeekChat,
            LlmProvider.AnyRouter,
            LlmProvider.CodexCli -> JSONObject().apply {
                put("role", "tool")
                put("tool_call_id", callId)
                put("name", name)
                put("content", output)
            }

            LlmProvider.VertexExpress -> JSONObject().apply {
                put("role", "user")
                put(
                    "parts",
                    JSONArray().put(
                        JSONObject().apply {
                            put(
                                "functionResponse",
                                JSONObject().apply {
                                    put("name", name)
                                    put(
                                        "response",
                                        JSONObject().apply {
                                            put("output", parseJsonValue(output))
                                        }
                                    )
                                }
                            )
                        }
                    )
                )
            }

            LlmProvider.AnthropicMessages -> JSONObject().apply {
                put("role", "user")
                put(
                    "content",
                    JSONArray().put(
                        JSONObject().apply {
                            put("type", "tool_result")
                            put("tool_use_id", callId)
                            put("content", output)
                        }
                    )
                )
            }
        }
    }

    fun buildToolResultMessages(
        settings: AppSettings,
        results: List<ChatCompletionToolResult>,
    ): List<JSONObject> = when {
        settings.provider == LlmProvider.AnyRouter &&
            settings.anyRouterWire() == AnyRouterWire.AnthropicMessages -> listOf(
                JSONObject().apply {
                    put("role", "user")
                    put(
                        "content",
                        JSONArray().apply {
                            results.forEach { result ->
                                put(
                                    JSONObject().apply {
                                        put("type", "tool_result")
                                        put("tool_use_id", result.callId)
                                        put("content", result.output)
                                    }
                                )
                            }
                        }
                    )
                }
            )

        else -> when (settings.provider) {
            LlmProvider.OpenAiResponses,
            LlmProvider.OpenAiCompatible,
            LlmProvider.GrokChat,
            LlmProvider.DeepSeekChat,
            LlmProvider.AnyRouter,
            LlmProvider.CodexCli -> results.map { result ->
                buildToolResultMessage(
                    settings = settings,
                    callId = result.callId,
                    name = result.name,
                    output = result.output,
                )
            }

            LlmProvider.VertexExpress -> listOf(
                JSONObject().apply {
                    put("role", "user")
                    put(
                        "parts",
                        JSONArray().apply {
                            results.forEach { result ->
                                put(
                                    JSONObject().apply {
                                        put(
                                            "functionResponse",
                                            JSONObject().apply {
                                                put("name", result.name)
                                                put(
                                                    "response",
                                                    JSONObject().apply {
                                                        put("output", parseJsonValue(result.output))
                                                    }
                                                )
                                            }
                                        )
                                    }
                                )
                            }
                        }
                    )
                }
            )

            LlmProvider.AnthropicMessages -> listOf(
                JSONObject().apply {
                    put("role", "user")
                    put(
                        "content",
                        JSONArray().apply {
                            results.forEach { result ->
                                put(
                                    JSONObject().apply {
                                        put("type", "tool_result")
                                        put("tool_use_id", result.callId)
                                        put("content", result.output)
                                    }
                                )
                            }
                        }
                    )
                }
            )
        }
    }

    private suspend fun executeCodexCliCompletion(
        settings: AppSettings,
        systemPrompt: String,
        conversation: List<JSONObject>,
        tools: List<JSONObject>,
        localWorkingDirectory: String?,
    ): ChatCompletionResult {
        val executor = codexCliExecutor ?: throw CodexCliBridgeUnavailableException()
        val prompt = CodexCliBridge.buildPrompt(
            systemPrompt = LabSystemInstructions.codexDeveloperInstructions(systemPrompt),
            conversation = conversation,
            tools = tools,
        )
        val imageAttachments = CodexCliBridge.imageAttachments(conversation)
        val request = CodexCliExecutionRequest(
            command = CodexCliBridge.buildCommand(
                settings = settings,
                prompt = prompt,
                imageAttachments = imageAttachments,
                systemPrompt = systemPrompt,
            ),
            workingDirectory = CodexCliBridge.workingDirectory(localWorkingDirectory),
            timeoutMillis = CodexCliBridge.timeoutMillis(settings),
        )
        val rawResult = executor(request)
        return CodexCliBridge.parseResult(rawResult)
    }

    private suspend fun emitSyntheticTypingDeltas(
        text: String,
        onTextDelta: suspend (String) -> Unit,
        onStreamActivity: suspend () -> Unit,
    ) {
        if (text.isBlank()) return
        val chunkSize = when {
            text.length <= 160 -> 8
            text.length <= 1_000 -> 16
            else -> 32
        }
        val delayMillis = if (text.length > 8_000) 1L else 8L
        var index = 0
        var delayedMillis = 0L
        while (index < text.length) {
            val nextIndex = (index + chunkSize).coerceAtMost(text.length)
            onTextDelta(text.substring(index, nextIndex))
            onStreamActivity()
            index = nextIndex
            if (index < text.length && delayedMillis < 1_800L) {
                delay(delayMillis)
                delayedMillis += delayMillis
            }
        }
    }

    private enum class AnyRouterWire {
        OpenAiResponses,
        AnthropicMessages,
        OpenAiChat,
    }

    private fun AppSettings.anyRouterWire(): AnyRouterWire {
        val normalizedModelId = latestAnyRouterRoutableModelId(modelId).lowercase()
        return when {
            isAnyRouterClaudeModel(normalizedModelId) -> AnyRouterWire.AnthropicMessages
            isAnyRouterCodexModel(normalizedModelId) -> AnyRouterWire.OpenAiResponses
            else -> AnyRouterWire.OpenAiChat
        }
    }

    private fun AppSettings.requestModelId(): String =
        if (provider == LlmProvider.AnyRouter) {
            latestAnyRouterRoutableModelId(modelId).trim()
        } else {
            modelId.trim()
        }

    private fun buildAnyRouterRequest(
        settings: AppSettings,
        systemPrompt: String,
        conversation: List<JSONObject>,
        tools: List<JSONObject>,
        toolChoice: String?,
        parallelToolCalls: Boolean?,
        stream: Boolean,
        disableReasoning: Boolean,
    ): Request = when (settings.anyRouterWire()) {
        AnyRouterWire.OpenAiResponses -> buildOpenAiResponsesRequest(
            settings = settings,
            systemPrompt = systemPrompt,
            conversation = conversation,
            tools = tools,
            toolChoice = toolChoice,
            parallelToolCalls = parallelToolCalls,
            stream = true,
            disableReasoning = disableReasoning,
        )

        AnyRouterWire.AnthropicMessages -> buildAnthropicMessagesRequest(
            settings = settings,
            systemPrompt = systemPrompt,
            conversation = conversation,
            tools = tools,
            toolChoice = toolChoice,
            stream = stream,
        )

        AnyRouterWire.OpenAiChat -> buildOpenAiRequest(
            settings = settings,
            systemPrompt = systemPrompt,
            conversation = conversation,
            tools = tools,
            toolChoice = toolChoice,
            parallelToolCalls = parallelToolCalls,
            stream = stream,
            disableReasoning = disableReasoning,
        )
    }

    private fun parseAnyRouterResponse(
        settings: AppSettings,
        json: JSONObject,
    ): ChatCompletionResult = when (settings.anyRouterWire()) {
        AnyRouterWire.OpenAiResponses -> parseOpenAiResponses(json)
        AnyRouterWire.AnthropicMessages -> parseAnthropicMessage(json)
        AnyRouterWire.OpenAiChat -> parseOpenAiChatCompletion(json)
    }

    private suspend fun streamAnyRouter(
        settings: AppSettings,
        systemPrompt: String,
        conversation: List<JSONObject>,
        tools: List<JSONObject>,
        toolChoice: String?,
        parallelToolCalls: Boolean?,
        onTextDelta: suspend (String) -> Unit,
        onReasoningDelta: suspend (String) -> Unit,
        onReasoningSummaryDelta: suspend (String) -> Unit,
        onStreamActivity: suspend () -> Unit,
    ): ChatCompletionResult = when (settings.anyRouterWire()) {
        AnyRouterWire.OpenAiResponses -> streamOpenAiResponses(
            settings = settings,
            systemPrompt = systemPrompt,
            conversation = conversation,
            tools = tools,
            toolChoice = toolChoice,
            parallelToolCalls = parallelToolCalls,
            onTextDelta = onTextDelta,
            onReasoningDelta = onReasoningDelta,
            onReasoningSummaryDelta = onReasoningSummaryDelta,
            onStreamActivity = onStreamActivity,
        )

        AnyRouterWire.AnthropicMessages -> streamAnthropicMessages(
            settings = settings,
            systemPrompt = systemPrompt,
            conversation = conversation,
            tools = tools,
            toolChoice = toolChoice,
            onTextDelta = onTextDelta,
            onReasoningDelta = onReasoningDelta,
            onReasoningSummaryDelta = onReasoningSummaryDelta,
            onStreamActivity = onStreamActivity,
        )

        AnyRouterWire.OpenAiChat -> streamOpenAiChatCompletion(
            settings = settings,
            systemPrompt = systemPrompt,
            conversation = conversation,
            tools = tools,
            toolChoice = toolChoice,
            parallelToolCalls = parallelToolCalls,
            onTextDelta = onTextDelta,
            onReasoningDelta = onReasoningDelta,
            onReasoningSummaryDelta = onReasoningSummaryDelta,
            onStreamActivity = onStreamActivity,
        )
    }

    private fun nextLlmRequestId(): String = "llm-${requestCounter.getAndIncrement()}"

    private fun llmDiagnosticDetails(settings: AppSettings): Map<String, Any?> =
        mapOf(
            "provider" to settings.provider.storageValue,
            "model" to settings.modelId,
            "base_url" to DiagnosticRedactor.sanitizedBaseUrl(settings.baseUrl),
            "inactivity_reconnect_timeout_seconds" to settings.llmInactivityReconnectTimeoutSeconds,
            "basic_tool_compatibility" to settings.basicFunctionCallingCompatibilityMode,
        )

    private fun maxHttpAttempts(settings: AppSettings): Int =
        if (settings.provider == LlmProvider.AnyRouter) 3 else 2

    private fun shouldRetryHttpRequest(
        settings: AppSettings,
        responsePayload: HttpResponsePayload,
        attempt: Int,
        maxAttempts: Int,
    ): Boolean {
        if (attempt >= maxAttempts) return false
        return when (responsePayload.code) {
            408, 409, 425, 429, 500, 502, 503, 504, 520, 522, 524 -> true
            else -> settings.provider == LlmProvider.AnyRouter &&
                settings.anyRouterWire() == AnyRouterWire.AnthropicMessages &&
                responsePayload.bodyString.contains("Service Unavailable", ignoreCase = true)
        }
    }

    private fun httpRetryDelayMillis(
        responsePayload: HttpResponsePayload,
        attempt: Int,
    ): Long =
        parseRetryAfterMillis(responsePayload.retryAfterHeader, responsePayload.bodyString)
            ?.coerceIn(0L, MaxHttpRetryDelayMillis)
            ?: (BaseHttpRetryDelayMillis * attempt).coerceAtMost(MaxHttpRetryDelayMillis)

    private fun decorateLlmErrorMessage(
        settings: AppSettings,
        responsePayload: HttpResponsePayload,
        message: String,
    ): String {
        if (settings.provider == LlmProvider.AnyRouter &&
            settings.anyRouterWire() == AnyRouterWire.AnthropicMessages &&
            (responsePayload.code == 503 || responsePayload.code == 520 || message.contains("Service Unavailable", ignoreCase = true))
        ) {
            val routeModel = latestAnyRouterRoutableModelId(settings.modelId)
            return "AnyRouter Claude Code route is temporarily unavailable for $routeModel. " +
                "Lab already used Claude Code /messages?beta=true with 1m context and claude-code/$AnyRouterClaudeCodeVersion headers. " +
                "Retry later or check AnyRouter model status. $message"
        }
        return message
    }

    private fun isProviderPayloadFor(
        settings: AppSettings,
        payload: JSONObject,
    ): Boolean {
        if (!payload.has(OpenAiResponsesProviderPayloadKey)) return false
        val source = payload.optJSONObject(OpenAiResponsesProviderPayloadSourceKey)
            ?: return settings.provider == LlmProvider.OpenAiResponses
        return source.optString(OpenAiResponsesProviderPayloadProviderKey) == settings.provider.storageValue &&
            source.optString(OpenAiResponsesProviderPayloadWireKey) == settings.providerPayloadWireValue() &&
            source.optString(OpenAiResponsesProviderPayloadEndpointKey) == settings.providerPayloadEndpointIdentity() &&
            source.optString(OpenAiResponsesProviderPayloadModelKey) == settings.requestModelId()
    }

    private fun buildOpenAiResponsesProviderPayload(
        settings: AppSettings,
        output: JSONArray,
    ): JSONObject = JSONObject().apply {
        put(OpenAiResponsesProviderPayloadKey, JSONArray(output.toString()))
        put(OpenAiResponsesProviderPayloadSourceKey, settings.providerPayloadSource())
    }

    private fun AppSettings.providerPayloadSource(): JSONObject = JSONObject().apply {
        put(OpenAiResponsesProviderPayloadProviderKey, provider.storageValue)
        put(OpenAiResponsesProviderPayloadWireKey, providerPayloadWireValue())
        put(OpenAiResponsesProviderPayloadEndpointKey, providerPayloadEndpointIdentity())
        put(OpenAiResponsesProviderPayloadModelKey, requestModelId())
    }

    private fun AppSettings.providerPayloadWireValue(): String = when (provider) {
        LlmProvider.AnyRouter -> "anyrouter:${anyRouterWire().name}"
        LlmProvider.OpenAiResponses -> LlmProvider.OpenAiResponses.storageValue
        else -> provider.storageValue
    }

    private fun AppSettings.providerPayloadEndpointIdentity(): String = when {
        provider == LlmProvider.OpenAiResponses ||
            provider == LlmProvider.AnyRouter && anyRouterWire() == AnyRouterWire.OpenAiResponses ->
            buildOpenAiResponsesEndpoint(baseUrl).normalizedProviderPayloadEndpoint()
        provider == LlmProvider.AnyRouter && anyRouterWire() == AnyRouterWire.AnthropicMessages ->
            buildAnyRouterClaudeCodeMessagesEndpoint(baseUrl).normalizedProviderPayloadEndpoint()
        provider == LlmProvider.AnthropicMessages ->
            buildAnthropicMessagesEndpoint(baseUrl).normalizedProviderPayloadEndpoint()
        else -> baseUrl.normalizedProviderPayloadEndpoint()
    }

    private fun String.normalizedProviderPayloadEndpoint(): String {
        val raw = trim()
        val parsed = raw.toHttpUrlOrNull()
        if (parsed != null) {
            return parsed.newBuilder()
                .query(null)
                .fragment(null)
                .build()
                .toString()
                .trimEnd('/')
        }
        return raw
            .substringBefore('?')
            .substringBefore('#')
            .trimEnd('/')
    }

    private fun parseOpenAiChatCompletion(json: JSONObject): ChatCompletionResult {
        val message = json.optJSONArray("choices")
            ?.optJSONObject(0)
            ?.optJSONObject("message")
            ?: error("Missing assistant message in response.")

        val assistantText = when (val content = message.opt("content")) {
            is String -> content
            is JSONArray -> buildString {
                for (index in 0 until content.length()) {
                    val item = content.opt(index)
                    if (item is JSONObject) {
                        append(
                            item.optString("text")
                                .ifBlank { item.optString("content") }
                        )
                    } else if (item is String) {
                        append(item)
                    }
                }
            }

            else -> ""
        }

        val toolCalls = buildList {
            // Guard against "tool_calls": null which some providers (e.g. mimo)
            // may include in non-streaming responses.
            val toolCallsArray = if (message.isNull("tool_calls")) JSONArray()
                else message.optJSONArray("tool_calls") ?: JSONArray()
            for (index in 0 until toolCallsArray.length()) {
                val toolCall = toolCallsArray.optJSONObject(index) ?: continue
                val function = toolCall.optJSONObject("function") ?: continue
                add(
                    ChatCompletionToolCall(
                        id = toolCall.optString("id"),
                        name = function.optString("name"),
                        arguments = function.optString("arguments"),
                    )
                )
            }
        }

        return ChatCompletionResult(
            assistantText = assistantText,
            toolCalls = toolCalls,
            assistantMessage = JSONObject(message.toString()),
            reasoningText = extractOpenAiReasoningText(message),
            reasoningSummaryText = extractReasoningDetailsSummary(message.optJSONArray("reasoning_details")),
            tokenUsage = parseOpenAiUsage(json),
        )
    }

    private fun parseOpenAiResponses(json: JSONObject): ChatCompletionResult {
        val output = json.optJSONArray("output") ?: JSONArray()
        return buildOpenAiResponsesResult(
            output = output,
            tokenUsage = parseOpenAiUsage(json),
        )
    }

    private suspend fun parseSuccessfulSseResponse(
        settings: AppSettings,
        responsePayload: HttpResponsePayload,
    ): ChatCompletionResult? {
        val isResponsesWire = settings.provider == LlmProvider.OpenAiResponses ||
            settings.provider == LlmProvider.AnyRouter &&
            settings.anyRouterWire() == AnyRouterWire.OpenAiResponses
        if (!isResponsesWire || !responsePayload.looksLikeSseEventStream()) {
            return null
        }

        val accumulator = OpenAiResponsesStreamAccumulator(
            onTextDelta = {},
            onReasoningDelta = {},
            onReasoningSummaryDelta = {},
        )
        var streamCompleted = false
        readSseString(responsePayload.bodyString) { eventData ->
            val trimmedEventData = eventData.trim()
            if (trimmedEventData.isBlank() || trimmedEventData == "[DONE]") {
                return@readSseString true
            }
            parseJsonObject(trimmedEventData)?.let { chunk ->
                streamingErrorException(chunk, responsePayload)?.let { throw it }
                if (openAiResponsesChunkSignalsCompletion(chunk)) {
                    streamCompleted = true
                }
                accumulator.consume(chunk)
            }
            true
        }
        if (!streamCompleted) {
            throw IOException("Stream closed before response.completed.")
        }
        return accumulator.buildResult()
    }

    private fun HttpResponsePayload.looksLikeSseEventStream(): Boolean {
        if (contentType.contains("text/event-stream", ignoreCase = true)) {
            return true
        }
        val firstLine = bodyString.lineSequence()
            .map(String::trim)
            .firstOrNull(String::isNotEmpty)
            .orEmpty()
        return firstLine.startsWith("event:") || firstLine.startsWith("data:")
    }

    private fun parseAnthropicMessage(json: JSONObject): ChatCompletionResult {
        val content = json.optJSONArray("content") ?: JSONArray()
        val assistantText = buildString {
            for (index in 0 until content.length()) {
                val block = content.optJSONObject(index) ?: continue
                if (block.optString("type") != "text") continue
                val text = block.optString("text")
                if (text.isBlank()) continue
                if (isNotEmpty()) append('\n')
                append(text)
            }
        }
        return buildAnthropicResultFromContent(
            assistantText = assistantText,
            content = content,
            tokenUsage = parseAnthropicUsage(json),
        )
    }

    private fun parseVertexGenerateContent(json: JSONObject): ChatCompletionResult {
        val candidate = json.optJSONArray("candidates")
            ?.optJSONObject(0)
            ?: error("Missing candidate in response.")
        val content = candidate.optJSONObject("content")
            ?: error("Missing model content in response.")
        val assistantMessage = sanitizeVertexConversationMessage(content).apply {
            if (optString("role").isBlank()) {
                put("role", "model")
            }
        }
        val parts = assistantMessage.optJSONArray("parts") ?: JSONArray()
        val assistantText = buildString {
            for (index in 0 until parts.length()) {
                val part = parts.optJSONObject(index) ?: continue
                val text = part.optString("text")
                if (text.isBlank()) continue
                if (isNotEmpty()) append('\n')
                append(text)
            }
        }
        val toolCalls = buildList {
            for (index in 0 until parts.length()) {
                val part = parts.optJSONObject(index) ?: continue
                val functionCall = part.optJSONObject("functionCall") ?: continue
                add(
                    ChatCompletionToolCall(
                        id = functionCall.optString("id").trim().ifBlank {
                            generatedToolCallId("vertex", index)
                        },
                        name = functionCall.optString("name"),
                        arguments = jsonValueToString(functionCall.opt("args")),
                    )
                )
            }
        }

        return ChatCompletionResult(
            assistantText = assistantText,
            toolCalls = toolCalls,
            assistantMessage = assistantMessage,
            tokenUsage = parseVertexUsage(json),
        )
    }

    private fun serializeOpenAiConversationMessage(message: LlmMessage): JSONObject {
        val onlyTextPart = message.contentParts.singleOrNull() as? LlmTextPart
        return JSONObject().apply {
            put("role", message.role)
            if (onlyTextPart != null) {
                put("content", onlyTextPart.text)
            } else {
                put(
                    "content",
                    JSONArray().apply {
                        message.contentParts.forEach { part -> put(serializeOpenAiContentPart(part)) }
                    }
                )
            }
        }
    }

    private fun serializeOpenAiResponsesConversationMessage(message: LlmMessage): JSONObject = JSONObject().apply {
        put("type", "message")
        put("role", message.role)
        put(
            "content",
            JSONArray().apply {
                message.contentParts.forEach { part -> put(serializeOpenAiResponsesContentPart(part, message.role)) }
            }
        )
    }

    private fun serializeAnthropicConversationMessage(message: LlmMessage): JSONObject = JSONObject().apply {
        put(
            "role",
            when (message.role) {
                "assistant" -> "assistant"
                else -> "user"
            }
        )
        put(
            "content",
            JSONArray().apply {
                message.contentParts.forEach { part -> put(serializeAnthropicContentPart(part)) }
            }
        )
    }

    private fun serializeVertexConversationMessage(message: LlmMessage): JSONObject = JSONObject().apply {
        put(
            "role",
            when (message.role) {
                "assistant" -> "model"
                else -> "user"
            }
        )
        put(
            "parts",
            JSONArray().apply {
                message.contentParts.forEach { part -> put(serializeVertexContentPart(part)) }
            }
        )
    }

    private fun serializeOpenAiContentPart(part: LlmContentPart): JSONObject = when (part) {
        is LlmTextPart -> JSONObject().apply {
            put("type", "text")
            put("text", part.text)
        }

        is LlmImagePart -> JSONObject().apply {
            put("type", "image_url")
            put(
                "image_url",
                JSONObject().apply {
                    put("url", "data:${part.mimeType};base64,${part.base64Data}")
                }
            )
        }
    }

    private fun serializeOpenAiResponsesContentPart(
        part: LlmContentPart,
        role: String,
    ): JSONObject = when (part) {
        is LlmTextPart -> JSONObject().apply {
            put("type", if (role == "assistant") "output_text" else "input_text")
            put("text", part.text)
        }

        is LlmImagePart -> JSONObject().apply {
            put("type", "input_image")
            put("image_url", "data:${part.mimeType};base64,${part.base64Data}")
        }
    }

    private fun serializeAnthropicContentPart(part: LlmContentPart): JSONObject = when (part) {
        is LlmTextPart -> JSONObject().apply {
            put("type", "text")
            put("text", part.text)
        }

        is LlmImagePart -> JSONObject().apply {
            put("type", "image")
            put(
                "source",
                JSONObject().apply {
                    put("type", "base64")
                    put("media_type", part.mimeType)
                    put("data", part.base64Data)
                }
            )
        }
    }

    private fun serializeVertexContentPart(part: LlmContentPart): JSONObject = when (part) {
        is LlmTextPart -> JSONObject().apply {
            put("text", part.text)
        }

        is LlmImagePart -> JSONObject().apply {
            put(
                "inlineData",
                JSONObject().apply {
                    put("mimeType", part.mimeType)
                    put("data", part.base64Data)
                }
            )
        }
    }

    private suspend fun streamOpenAiResponses(
        settings: AppSettings,
        systemPrompt: String,
        conversation: List<JSONObject>,
        tools: List<JSONObject>,
        toolChoice: String?,
        parallelToolCalls: Boolean?,
        onTextDelta: suspend (String) -> Unit,
        onReasoningDelta: suspend (String) -> Unit,
        onReasoningSummaryDelta: suspend (String) -> Unit,
        onStreamActivity: suspend () -> Unit,
    ): ChatCompletionResult {
        val accumulator = OpenAiResponsesStreamAccumulator(
            onTextDelta = onTextDelta,
            onReasoningDelta = onReasoningDelta,
            onReasoningSummaryDelta = onReasoningSummaryDelta,
        )
        return executeStreamingRequest(
            request = buildOpenAiResponsesRequest(
                settings = settings,
                systemPrompt = systemPrompt,
                conversation = conversation,
                tools = tools,
                toolChoice = toolChoice,
                parallelToolCalls = parallelToolCalls,
                stream = true,
            ),
            parseJsonResponse = ::parseOpenAiResponses,
            consumeSseChunk = accumulator::consume,
            buildStreamResult = accumulator::buildResult,
            inactivityTimeoutSeconds = settings.llmInactivityReconnectTimeoutSeconds,
            onStreamActivity = onStreamActivity,
            isTerminalEventData = { eventData -> eventData == "[DONE]" },
            isTerminalChunk = ::openAiResponsesChunkSignalsCompletion,
        )
    }

    private suspend fun streamOpenAiChatCompletion(
        settings: AppSettings,
        systemPrompt: String,
        conversation: List<JSONObject>,
        tools: List<JSONObject>,
        toolChoice: String?,
        parallelToolCalls: Boolean?,
        onTextDelta: suspend (String) -> Unit,
        onReasoningDelta: suspend (String) -> Unit,
        onReasoningSummaryDelta: suspend (String) -> Unit,
        onStreamActivity: suspend () -> Unit,
    ): ChatCompletionResult {
        val accumulator = OpenAiStreamAccumulator(
            onTextDelta = onTextDelta,
            onReasoningDelta = onReasoningDelta,
            onReasoningSummaryDelta = onReasoningSummaryDelta,
            includeEmptyReasoningContentForToolCalls = shouldIncludeEmptyReasoningContentForToolCalls(settings),
        )
        return executeStreamingRequest(
            request = buildOpenAiRequest(
                settings = settings,
                systemPrompt = systemPrompt,
                conversation = conversation,
                tools = tools,
                toolChoice = toolChoice,
                parallelToolCalls = parallelToolCalls,
                stream = true,
            ),
            parseJsonResponse = ::parseOpenAiChatCompletion,
            consumeSseChunk = accumulator::consume,
            buildStreamResult = accumulator::buildResult,
            inactivityTimeoutSeconds = settings.llmInactivityReconnectTimeoutSeconds,
            onStreamActivity = onStreamActivity,
            isTerminalEventData = { eventData -> eventData == "[DONE]" },
            isTerminalChunk = ::openAiChatChunkSignalsCompletion,
        )
    }

    private suspend fun streamAnthropicMessages(
        settings: AppSettings,
        systemPrompt: String,
        conversation: List<JSONObject>,
        tools: List<JSONObject>,
        toolChoice: String?,
        onTextDelta: suspend (String) -> Unit,
        onReasoningDelta: suspend (String) -> Unit,
        onReasoningSummaryDelta: suspend (String) -> Unit,
        onStreamActivity: suspend () -> Unit,
    ): ChatCompletionResult {
        val accumulator = AnthropicStreamAccumulator(
            onTextDelta = onTextDelta,
            onReasoningDelta = onReasoningDelta,
            onReasoningSummaryDelta = onReasoningSummaryDelta,
        )
        return executeStreamingRequest(
            request = buildAnthropicMessagesRequest(
                settings = settings,
                systemPrompt = systemPrompt,
                conversation = conversation,
                tools = tools,
                toolChoice = toolChoice,
                stream = true,
            ),
            parseJsonResponse = ::parseAnthropicMessage,
            consumeSseChunk = accumulator::consume,
            buildStreamResult = accumulator::buildResult,
            inactivityTimeoutSeconds = settings.llmInactivityReconnectTimeoutSeconds,
            onStreamActivity = onStreamActivity,
            isTerminalChunk = ::anthropicChunkSignalsCompletion,
        )
    }

    private suspend fun streamVertexGenerateContent(
        settings: AppSettings,
        systemPrompt: String,
        conversation: List<JSONObject>,
        tools: List<JSONObject>,
        toolChoice: String?,
        onTextDelta: suspend (String) -> Unit,
        onStreamActivity: suspend () -> Unit,
    ): ChatCompletionResult {
        val accumulator = VertexStreamAccumulator(onTextDelta)
        return executeStreamingRequest(
            request = buildVertexRequest(
                settings = settings,
                systemPrompt = systemPrompt,
                conversation = conversation,
                tools = tools,
                toolChoice = toolChoice,
                stream = true,
            ),
            parseJsonResponse = ::parseVertexGenerateContent,
            consumeSseChunk = accumulator::consume,
            buildStreamResult = accumulator::buildResult,
            inactivityTimeoutSeconds = settings.llmInactivityReconnectTimeoutSeconds,
            onStreamActivity = onStreamActivity,
            isTerminalChunk = ::vertexChunkSignalsCompletion,
        )
    }

    private fun buildOpenAiResponsesRequest(
        settings: AppSettings,
        systemPrompt: String,
        conversation: List<JSONObject>,
        tools: List<JSONObject>,
        toolChoice: String?,
        parallelToolCalls: Boolean?,
        stream: Boolean = false,
        disableReasoning: Boolean = false,
    ): Request {
        val endpoint = buildOpenAiResponsesEndpoint(settings.baseUrl)
        val trimmedApiKey = settings.apiKey.trim()
        val parameterModelId = settings.requestModelId()
        val parameterSupport = settings.effectiveModelParameterSupport(parameterModelId)
        val effectiveTools = tools.takeIf { parameterSupport.toolCalling } ?: emptyList()
        val effectiveToolChoice = toolChoice.takeIf { parameterSupport.toolCalling }
        val effectiveParallelToolCalls = parallelToolCalls.takeIf { parameterSupport.parallelToolCalls }
        if (settings.provider.requiresApiKey(settings.baseUrl) && trimmedApiKey.isBlank()) {
            error("API Key is required for ${settings.provider.displayName}.")
        }
        val payload = JSONObject().apply {
            put("model", settings.requestModelId())
            put("store", false)
            applyGenerationParameters(settings, responsesApi = true, anthropicApi = false)
            LabSystemInstructions.putOpenAiResponsesInstructions(this, systemPrompt)
            put(
                "input",
                JSONArray().apply {
                    conversation.forEach { item ->
                        appendOpenAiResponsesInputItem(item)
                    }
                }
            )
            if (effectiveTools.isNotEmpty()) {
                put(
                    "tools",
                    JSONArray().apply {
                        effectiveTools.forEach {
                            put(
                                convertOpenAiToolToResponsesTool(
                                    tool = it,
                                    includeStrict = !settings.basicFunctionCallingCompatibilityMode,
                                )
                            )
                        }
                    }
                )
                put("tool_choice", if (settings.basicFunctionCallingCompatibilityMode) "auto" else effectiveToolChoice ?: "auto")
                if (!settings.basicFunctionCallingCompatibilityMode) {
                    effectiveParallelToolCalls
                        ?.takeIf { settings.provider != LlmProvider.DeepSeekChat }
                        ?.let { put("parallel_tool_calls", it) }
                }
            }
            applyExtraBodyParameters(
                settings = settings,
                surface = LlmRequestParameterSurface.OpenAiResponses,
                hasTools = effectiveTools.isNotEmpty(),
            )
            applyAnyRouterCodexResponsesDefaults(settings, effectiveTools, effectiveToolChoice, effectiveParallelToolCalls)
            if (stream) {
                put("stream", true)
            }
            putReasoningDisabledIfNeeded(settings, disableReasoning)
        }

        return Request.Builder()
            .url(endpoint)
            .addHeader("Content-Type", "application/json")
            .apply {
                if (stream) {
                    addHeader("Accept", "text/event-stream")
                }
            }
            .apply {
                if (trimmedApiKey.isNotBlank()) {
                    addHeader("Authorization", "Bearer $trimmedApiKey")
                }
            }
            .applyLabLlmHeaders(settings.customHeaders)
            .applyAnyRouterCodexHeaders(settings)
            .post(payload.toString().toRequestBody(JsonMediaType))
            .build()
    }

    private fun buildOpenAiResponsesCompactionRequest(
        settings: AppSettings,
        input: List<JSONObject>,
    ): Request {
        val endpoint = buildOpenAiResponsesCompactionEndpoint(settings.baseUrl)
        val trimmedApiKey = settings.apiKey.trim()
        if (settings.provider.requiresApiKey(settings.baseUrl) && trimmedApiKey.isBlank()) {
            error("API Key is required for ${settings.provider.displayName}.")
        }
        val payload = JSONObject().apply {
            put("model", settings.requestModelId())
            put(
                "input",
                JSONArray().apply {
                    input.forEach { item ->
                        appendOpenAiResponsesInputItem(item)
                    }
                },
            )
        }

        return Request.Builder()
            .url(endpoint)
            .addHeader("Content-Type", "application/json")
            .apply {
                if (trimmedApiKey.isNotBlank()) {
                    addHeader("Authorization", "Bearer $trimmedApiKey")
                }
            }
            .applyLabLlmHeaders(settings.customHeaders)
            .post(payload.toString().toRequestBody(JsonMediaType))
            .build()
    }

    private fun buildOpenAiRequest(
        settings: AppSettings,
        systemPrompt: String,
        conversation: List<JSONObject>,
        tools: List<JSONObject>,
        toolChoice: String?,
        parallelToolCalls: Boolean?,
        stream: Boolean = false,
        disableReasoning: Boolean = false,
    ): Request {
        val endpoint = buildOpenAiChatCompletionEndpoint(settings.baseUrl)
        val trimmedApiKey = settings.apiKey.trim()
        val parameterModelId = settings.requestModelId()
        val parameterSupport = settings.effectiveModelParameterSupport(parameterModelId)
        val effectiveTools = tools.takeIf { parameterSupport.toolCalling } ?: emptyList()
        val effectiveToolChoice = toolChoice.takeIf { parameterSupport.toolCalling }
        val effectiveParallelToolCalls = parallelToolCalls.takeIf { parameterSupport.parallelToolCalls }
        if (settings.provider.requiresApiKey(settings.baseUrl) && trimmedApiKey.isBlank()) {
            error("API Key is required for ${settings.provider.displayName}.")
        }
        val payload = JSONObject().apply {
            put("model", settings.requestModelId())
            applyGenerationParameters(settings, responsesApi = false, anthropicApi = false)
            put(
                "messages",
                JSONArray().apply {
                    LabSystemInstructions.appendOpenAiChatInstruction(this, settings, systemPrompt)
                    conversation.forEach(::put)
                }
            )
            if (effectiveTools.isNotEmpty()) {
                put(
                    "tools",
                    JSONArray().apply {
                        effectiveTools.forEach { tool ->
                            put(
                                if (settings.basicFunctionCallingCompatibilityMode) {
                                    convertOpenAiToolToBasicFunctionTool(tool)
                                } else {
                                    tool
                                }
                            )
                        }
                    }
                )
                put("tool_choice", if (settings.basicFunctionCallingCompatibilityMode) "auto" else effectiveToolChoice ?: "auto")
                if (!settings.basicFunctionCallingCompatibilityMode) {
                    effectiveParallelToolCalls?.let { put("parallel_tool_calls", it) }
                }
            }
            applyExtraBodyParameters(
                settings = settings,
                surface = LlmRequestParameterSurface.OpenAiChat,
                hasTools = effectiveTools.isNotEmpty(),
            )
            if (stream) {
                put("stream", true)
                put(
                    "stream_options",
                    JSONObject().apply {
                        put("include_usage", true)
                    },
                )
            }
            putReasoningDisabledIfNeeded(settings, disableReasoning)
        }

        return Request.Builder()
            .url(endpoint)
            .addHeader("Content-Type", "application/json")
            .apply {
                if (stream) {
                    addHeader("Accept", "text/event-stream")
                }
            }
            .apply {
                if (trimmedApiKey.isNotBlank()) {
                    addHeader("Authorization", "Bearer $trimmedApiKey")
                }
            }
            .applyLabLlmHeaders(settings.customHeaders)
            .post(payload.toString().toRequestBody(JsonMediaType))
            .build()
    }

    private fun JSONObject.applyGenerationParameters(
        settings: AppSettings,
        responsesApi: Boolean,
        anthropicApi: Boolean,
    ) {
        val parameterModelId = if (settings.provider == LlmProvider.AnyRouter) {
            latestAnyRouterRoutableModelId(settings.modelId)
        } else {
            settings.modelId
        }
        val support = settings.effectiveModelParameterSupport(parameterModelId)
        val shouldPreferTemperatureOverTopP = anthropicApi &&
            isClaudeFourOrNewerModel(parameterModelId) &&
            settings.temperature != null &&
            settings.topP != null
        normalizeLlmTemperatureForModel(settings.provider, parameterModelId, settings.temperature)
            ?.takeIf { support.temperature }
            ?.let { put("temperature", it) }
        normalizeLlmTopP(settings.topP)
            ?.takeIf { support.topP && !shouldPreferTemperatureOverTopP }
            ?.let { put("top_p", it) }
        if (!anthropicApi) {
            normalizeLlmMaxTokensForModel(settings.provider, parameterModelId, settings.maxTokens)?.takeIf { support.maxTokens }?.let {
                val maxTokensKey = when {
                    responsesApi -> "max_output_tokens"
                    settings.usesOfficialOpenAiChatCompletions() -> "max_completion_tokens"
                    else -> "max_tokens"
                }
                put(maxTokensKey, it)
            }
        }
        normalizeReasoningEffortForModel(settings.provider, parameterModelId, settings.reasoningEffort)
            .takeIf { it.isNotEmpty() && support.reasoningEffort }
            ?.let { effort ->
                if (responsesApi) {
                    put("reasoning", JSONObject().put("effort", effort))
                } else if (anthropicApi) {
                    val outputConfig = optJSONObject("output_config")
                        ?: JSONObject().also { put("output_config", it) }
                    if (!outputConfig.has("effort")) {
                        outputConfig.put("effort", effort)
                    }
                } else if (!anthropicApi && settings.provider != LlmProvider.DeepSeekChat) {
                    put("reasoning_effort", effort)
                }
            }
        normalizeVerbosityForModel(settings.provider, parameterModelId, settings.verbosity)
            .takeIf { it.isNotEmpty() && support.verbosity }?.let { verbosity ->
            if (responsesApi) {
                val textConfig = optJSONObject("text") ?: JSONObject().also { put("text", it) }
                if (!textConfig.has("verbosity")) {
                    textConfig.put("verbosity", verbosity)
                }
            } else if (!anthropicApi) {
                put("verbosity", verbosity)
            }
        }
        if (!responsesApi && !anthropicApi) {
            normalizeLlmPenalty(settings.presencePenalty)?.takeIf { support.presencePenalty }?.let { put("presence_penalty", it) }
            normalizeLlmPenalty(settings.frequencyPenalty)?.takeIf { support.frequencyPenalty }?.let { put("frequency_penalty", it) }
            settings.seed?.takeIf { support.seed }?.let { put("seed", it) }
            putStopSequencesIfSupported(
                key = "stop",
                values = normalizeLlmStopSequencesForModel(settings.provider, parameterModelId, settings.stopSequences),
                supported = support.stopSequences,
                maxSequences = maxLlmStopSequencesForModel(settings.provider, parameterModelId),
            )
        }
        if (anthropicApi) {
            normalizeLlmTopK(settings.topK)?.takeIf { support.topK }?.let { put("top_k", it) }
            putStopSequencesIfSupported("stop_sequences", normalizeLlmStopSequences(settings.stopSequences), support.stopSequences)
        }
    }

    private fun JSONObject.applyAnyRouterCodexResponsesDefaults(
        settings: AppSettings,
        tools: List<JSONObject>,
        toolChoice: String?,
        parallelToolCalls: Boolean?,
    ) {
        if (settings.provider != LlmProvider.AnyRouter ||
            settings.anyRouterWire() != AnyRouterWire.OpenAiResponses
        ) {
            return
        }
        put(
            "include",
            mergeStringArrayParameter(
                existing = optJSONArray("include"),
                requiredValue = "reasoning.encrypted_content",
            )
        )
        val support = settings.effectiveModelParameterSupport(settings.requestModelId())
        if (support.toolCalling) {
            if (!has("tools")) {
                put("tools", JSONArray())
            }
            if (!has("tool_choice")) {
                put("tool_choice", toolChoice ?: "auto")
            }
            if (support.parallelToolCalls && !has("parallel_tool_calls")) {
                put("parallel_tool_calls", parallelToolCalls ?: tools.isNotEmpty())
            }
        } else {
            remove("tools")
            remove("tool_choice")
            remove("parallel_tool_calls")
        }
        if (!has("stream")) {
            put("stream", false)
        }
        if (!has("service_tier")) {
            put("service_tier", "priority")
        }
        val identity = anyRouterCodexRouteIdentity(settings)
        val reasoningConfig = optJSONObject("reasoning") ?: JSONObject().also { put("reasoning", it) }
        if (!reasoningConfig.has("summary")) {
            reasoningConfig.put("summary", "detailed")
        }
        if (!has("prompt_cache_key")) {
            put("prompt_cache_key", identity.promptCacheKey)
        }
        if (!has("client_metadata")) {
            put(
                "client_metadata",
                JSONObject().put("x-codex-installation-id", anyRouterCodexInstallationId)
            )
        }
        if (!has("text")) {
            put("text", JSONObject().put("verbosity", "high"))
        }
    }

    private fun mergeStringArrayParameter(
        existing: JSONArray?,
        requiredValue: String,
    ): JSONArray {
        val values = linkedSetOf<String>()
        if (existing != null) {
            for (index in 0 until existing.length()) {
                existing.optString(index).trim().takeIf(String::isNotEmpty)?.let(values::add)
            }
        }
        values.add(requiredValue)
        return JSONArray().apply { values.forEach(::put) }
    }

    private fun JSONObject.putStopSequencesIfSupported(
        key: String,
        values: List<String>,
        supported: Boolean,
        maxSequences: Int = MaxLlmStopSequences,
    ) {
        if (!supported) return
        val normalizedValues = normalizeLlmStopSequences(values, maxSequences)
        if (normalizedValues.isEmpty()) return
        put(key, JSONArray().apply { normalizedValues.forEach(::put) })
    }

    private enum class LlmRequestParameterSurface {
        OpenAiResponses,
        OpenAiChat,
        AnthropicMessages,
        VertexGenerateContent,
    }

    private fun JSONObject.applyExtraBodyParameters(
        settings: AppSettings,
        surface: LlmRequestParameterSurface,
        hasTools: Boolean = false,
    ) {
        val rawJson = settings.extraBodyJson.trim()
        if (rawJson.isNotBlank()) {
            mergeExtraBodyJsonObject(
                extraParameters = JSONObject(rawJson),
                protectedTopLevelKeys = protectedExtraBodyTopLevelKeys(surface),
            )
        }
        constrainKnownGenerationParameters(settings, surface, hasTools)
    }

    private fun protectedExtraBodyTopLevelKeys(
        surface: LlmRequestParameterSurface,
    ): Set<String> = when (surface) {
        LlmRequestParameterSurface.OpenAiResponses ->
            LabSystemInstructions.protectedTopLevelFieldsFor(LabSystemInstructionSurface.OpenAiResponses)
        LlmRequestParameterSurface.OpenAiChat ->
            LabSystemInstructions.protectedTopLevelFieldsFor(LabSystemInstructionSurface.OpenAiChat)
        LlmRequestParameterSurface.AnthropicMessages ->
            LabSystemInstructions.protectedTopLevelFieldsFor(LabSystemInstructionSurface.AnthropicMessages)
        LlmRequestParameterSurface.VertexGenerateContent ->
            LabSystemInstructions.protectedTopLevelFieldsFor(LabSystemInstructionSurface.GeminiGenerateContent)
    }.toSet()

    private fun JSONObject.constrainKnownGenerationParameters(
        settings: AppSettings,
        surface: LlmRequestParameterSurface,
        hasTools: Boolean,
    ) {
        val parameterModelId = if (settings.provider == LlmProvider.AnyRouter) {
            latestAnyRouterRoutableModelId(settings.modelId)
        } else {
            settings.modelId
        }
        val support = settings.effectiveModelParameterSupport(parameterModelId)
        when (surface) {
            LlmRequestParameterSurface.OpenAiResponses -> {
                constrainTemperatureField("temperature", settings, parameterModelId, support.temperature)
                constrainTopPField("top_p", support.topP)
                constrainMaxTokensField("max_output_tokens", settings, parameterModelId, support.maxTokens)
                remove("max_tokens")
                remove("max_completion_tokens")
                constrainPenaltyField("presence_penalty", support.presencePenalty)
                constrainPenaltyField("frequency_penalty", support.frequencyPenalty)
                constrainSeedField("seed", support.seed)
                constrainStopSequencesField("stop", support.stopSequences, maxLlmStopSequencesForModel(settings.provider, parameterModelId))
                remove("top_k")
                remove("stop_sequences")
                remove("verbosity")
                constrainOpenAiResponsesParameters(settings, parameterModelId, support)
                constrainOpenAiToolParameters(settings, support, hasTools)
            }

            LlmRequestParameterSurface.OpenAiChat -> {
                constrainTemperatureField("temperature", settings, parameterModelId, support.temperature)
                constrainTopPField("top_p", support.topP)
                constrainOpenAiChatMaxTokensFields(settings, parameterModelId, support.maxTokens)
                remove("max_output_tokens")
                constrainPenaltyField("presence_penalty", support.presencePenalty)
                constrainPenaltyField("frequency_penalty", support.frequencyPenalty)
                constrainSeedField("seed", support.seed)
                constrainStopSequencesField("stop", support.stopSequences, maxLlmStopSequencesForModel(settings.provider, parameterModelId))
                remove("top_k")
                remove("stop_sequences")
                constrainReasoningEffortField("reasoning_effort", settings, parameterModelId, support.reasoningEffort)
                constrainVerbosityField("verbosity", settings, parameterModelId, support.verbosity)
                constrainOpenAiToolParameters(settings, support, hasTools)
                if (settings.provider == LlmProvider.DeepSeekChat) {
                    constrainDeepSeekChatParameters()
                } else {
                    constrainOpenAiChatParameters()
                }
            }

            LlmRequestParameterSurface.AnthropicMessages -> {
                constrainTemperatureField("temperature", settings, parameterModelId, support.temperature)
                constrainTopPField("top_p", support.topP)
                constrainMaxTokensField("max_tokens", settings, parameterModelId, support.maxTokens)
                remove("max_output_tokens")
                remove("max_completion_tokens")
                constrainTopKField("top_k", support.topK)
                constrainStopSequencesField("stop_sequences", support.stopSequences, maxLlmStopSequencesForModel(settings.provider, parameterModelId))
                remove("presence_penalty")
                remove("frequency_penalty")
                remove("seed")
                remove("stop")
                constrainAnthropicToolParameters(support, hasTools)
                constrainAnthropicMessagesParameters(settings, parameterModelId, support)
            }

            LlmRequestParameterSurface.VertexGenerateContent -> {
                remove("temperature")
                remove("top_p")
                remove("top_k")
                remove("max_tokens")
                remove("max_output_tokens")
                remove("max_completion_tokens")
                remove("presence_penalty")
                remove("frequency_penalty")
                remove("seed")
                remove("stop")
                remove("responseMimeType")
                remove("response_mime_type")
                optJSONObject("generationConfig")?.constrainVertexGenerationConfig(settings, parameterModelId, support)
                constrainVertexToolParameters(support, hasTools)
            }
        }
    }

    private fun JSONObject.constrainOpenAiChatMaxTokensFields(
        settings: AppSettings,
        modelId: String,
        supported: Boolean,
    ) {
        if (settings.usesOfficialOpenAiChatCompletions()) {
            if (!has("max_completion_tokens") && has("max_tokens")) {
                put("max_completion_tokens", opt("max_tokens"))
            }
            constrainMaxTokensField("max_completion_tokens", settings, modelId, supported)
            remove("max_tokens")
            return
        }
        constrainMaxTokensField("max_tokens", settings, modelId, supported)
        constrainMaxTokensField("max_completion_tokens", settings, modelId, supported)
    }

    private fun JSONObject.constrainOpenAiResponsesParameters(
        settings: AppSettings,
        modelId: String,
        support: ModelParameterSupport,
    ) {
        optJSONObject("reasoning")?.let { reasoning ->
            val effort = normalizeReasoningEffortForModel(
                provider = settings.provider,
                modelId = modelId,
                requestedEffort = reasoning.optString("effort"),
            )
            if (support.reasoningEffort && effort.isNotEmpty()) {
                reasoning.put("effort", effort)
            } else {
                reasoning.remove("effort")
            }
            if (!support.reasoningEffort) {
                reasoning.remove("summary")
            }
            if (reasoning.length() == 0) {
                remove("reasoning")
            }
        }

        optJSONObject("text")?.let { text ->
            val verbosity = normalizeVerbosityForModel(
                provider = settings.provider,
                modelId = modelId,
                requestedVerbosity = text.optString("verbosity"),
            )
            if (support.verbosity && verbosity.isNotEmpty()) {
                text.put("verbosity", verbosity)
            } else {
                text.remove("verbosity")
            }
            text.constrainOpenAiTextFormat()
            if (text.length() == 0) {
                remove("text")
            }
        }

        remove("logprobs")
        if (has("top_logprobs")) {
            val normalized = intValue("top_logprobs")?.coerceIn(0, 20)
            if (normalized == null) {
                remove("top_logprobs")
            } else {
                put("top_logprobs", normalized)
                put(
                    "include",
                    mergeStringArrayParameter(
                        existing = optJSONArray("include"),
                        requiredValue = OpenAiResponsesLogprobsInclude,
                    )
                )
            }
        }
    }

    private fun JSONObject.constrainReasoningEffortField(
        name: String,
        settings: AppSettings,
        modelId: String,
        supported: Boolean,
    ) {
        if (!has(name)) return
        val effort = normalizeReasoningEffortForModel(
            provider = settings.provider,
            modelId = modelId,
            requestedEffort = optString(name),
        )
        if (supported && effort.isNotEmpty()) {
            put(name, effort)
        } else {
            remove(name)
        }
    }

    private fun JSONObject.constrainVerbosityField(
        name: String,
        settings: AppSettings,
        modelId: String,
        supported: Boolean,
    ) {
        if (!has(name)) return
        val verbosity = normalizeVerbosityForModel(
            provider = settings.provider,
            modelId = modelId,
            requestedVerbosity = optString(name),
        )
        if (supported && verbosity.isNotEmpty()) {
            put(name, verbosity)
        } else {
            remove(name)
        }
    }

    private fun JSONObject.constrainOpenAiToolParameters(
        settings: AppSettings,
        support: ModelParameterSupport,
        hasTools: Boolean,
    ) {
        val anyRouterCodex = settings.provider == LlmProvider.AnyRouter &&
            settings.anyRouterWire() == AnyRouterWire.OpenAiResponses
        if (!support.toolCalling || (!hasTools && !anyRouterCodex)) {
            remove("tools")
            remove("tool_choice")
            remove("parallel_tool_calls")
            return
        }
        if (!support.parallelToolCalls) {
            remove("parallel_tool_calls")
        } else {
            constrainBooleanField("parallel_tool_calls")
        }
        if (has("tool_choice")) {
            val toolChoice = optString("tool_choice").trim().lowercase()
            if (toolChoice !in setOf("auto", "required", "none")) {
                remove("tool_choice")
            } else {
                put("tool_choice", toolChoice)
            }
        }
    }

    private fun JSONObject.constrainOpenAiChatParameters() {
        constrainBooleanField("logprobs")
        constrainOpenAiResponseFormatObject()
        if (has("top_logprobs")) {
            val normalized = intValue("top_logprobs")?.coerceIn(0, 20)
            if (normalized == null) {
                remove("top_logprobs")
            } else {
                put("top_logprobs", normalized)
                if (opt("logprobs") != true) put("logprobs", true)
            }
        }
    }

    private fun JSONObject.constrainOpenAiTextFormat() {
        val format = optJSONObject("format") ?: return
        if (format.constrainOpenAiResponseFormatType(OpenAiResponseFormatTypes)) {
            if (format.length() == 0) remove("format")
        } else {
            remove("format")
        }
    }

    private fun JSONObject.constrainOpenAiResponseFormatObject(
        name: String = "response_format",
        allowedTypes: Set<String> = OpenAiResponseFormatTypes,
    ) {
        val format = optJSONObject(name) ?: return
        if (format.constrainOpenAiResponseFormatType(allowedTypes)) {
            if (format.length() == 0) remove(name)
        } else {
            remove(name)
        }
    }

    private fun JSONObject.constrainOpenAiResponseFormatType(
        allowedTypes: Set<String>,
    ): Boolean {
        val type = optString("type").trim().lowercase()
        if (type !in allowedTypes) return false
        if (type == "json_schema" && optJSONObject("json_schema") == null) return false
        put("type", type)
        return true
    }

    private fun JSONObject.constrainAnthropicToolParameters(
        support: ModelParameterSupport,
        hasTools: Boolean,
    ) {
        if (!support.toolCalling || !hasTools) {
            remove("tools")
            remove("tool_choice")
        }
    }

    private fun JSONObject.constrainVertexToolParameters(
        support: ModelParameterSupport,
        hasTools: Boolean,
    ) {
        if (!support.toolCalling || !hasTools) {
            remove("tools")
            remove("toolConfig")
        }
    }

    private fun JSONObject.constrainAnthropicMessagesParameters(
        settings: AppSettings,
        modelId: String,
        support: ModelParameterSupport,
    ) {
        optJSONObject("thinking")?.let { thinking ->
            val type = thinking.optString("type").trim().lowercase()
            if (supportsAnthropicMessagesAdaptiveThinking(modelId) && type == "adaptive") {
                thinking.put("type", "adaptive")
            } else {
                thinking.remove("type")
            }

            val display = thinking.optString("display").trim().lowercase()
            if (supportsAnthropicMessagesThinkingDisplay(modelId) && display == "summarized") {
                thinking.put("display", "summarized")
            } else {
                thinking.remove("display")
            }

            if (thinking.length() == 0) {
                remove("thinking")
            }
        }

        optJSONObject("output_config")?.let { outputConfig ->
            val effort = normalizeReasoningEffortForModel(
                provider = settings.provider,
                modelId = modelId,
                requestedEffort = outputConfig.optString("effort"),
            )
            if (support.reasoningEffort && effort.isNotEmpty()) {
                outputConfig.put("effort", effort)
            } else {
                outputConfig.remove("effort")
            }
            if (outputConfig.length() == 0) {
                remove("output_config")
            }
        }
    }

    private fun JSONObject.constrainVertexGenerationConfig(
        settings: AppSettings,
        parameterModelId: String,
        support: ModelParameterSupport,
    ) {
        constrainTemperatureField("temperature", settings, parameterModelId, support.temperature)
        constrainTopPField("topP", support.topP)
        constrainMaxTokensField("maxOutputTokens", settings, parameterModelId, support.maxTokens)
        constrainTopKField("topK", support.topK)
        constrainPenaltyField("presencePenalty", support.presencePenalty)
        constrainPenaltyField("frequencyPenalty", support.frequencyPenalty)
        constrainSeedField("seed", support.seed)
        constrainStopSequencesField("stopSequences", support.stopSequences, maxLlmStopSequencesForModel(settings.provider, parameterModelId))
        constrainVertexResponseMimeType()
    }

    private fun JSONObject.constrainVertexResponseMimeType() {
        if (!has("responseMimeType")) return
        val mimeType = optString("responseMimeType").trim().lowercase()
        if (mimeType in GeminiResponseMimeTypes) {
            put("responseMimeType", mimeType)
        } else {
            remove("responseMimeType")
        }
    }

    private fun JSONObject.constrainTemperatureField(
        name: String,
        settings: AppSettings,
        modelId: String,
        supported: Boolean,
    ) = constrainDoubleField(name, supported) { value ->
        normalizeLlmTemperatureForModel(settings.provider, modelId, value)
    }

    private fun JSONObject.constrainTopPField(
        name: String,
        supported: Boolean,
    ) = constrainDoubleField(name, supported, ::normalizeLlmTopP)

    private fun JSONObject.constrainPenaltyField(
        name: String,
        supported: Boolean,
    ) = constrainDoubleField(name, supported, ::normalizeLlmPenalty)

    private fun JSONObject.constrainDoubleField(
        name: String,
        supported: Boolean,
        normalize: (Double?) -> Double?,
    ) {
        if (!has(name)) return
        if (!supported || isNull(name)) {
            remove(name)
            return
        }
        val normalized = normalize(optDouble(name, Double.NaN))
        if (normalized == null) remove(name) else put(name, normalized)
    }

    private fun JSONObject.constrainMaxTokensField(
        name: String,
        settings: AppSettings,
        modelId: String,
        supported: Boolean,
    ) = constrainIntField(name, supported) { value ->
        normalizeLlmMaxTokensForModel(settings.provider, modelId, value)
    }

    private fun JSONObject.constrainTopKField(
        name: String,
        supported: Boolean,
    ) = constrainIntField(name, supported, ::normalizeLlmTopK)

    private fun JSONObject.constrainSeedField(
        name: String,
        supported: Boolean,
    ) {
        if (!has(name)) return
        if (!supported || isNull(name) || intValue(name) == null) {
            remove(name)
        }
    }

    private fun JSONObject.constrainIntField(
        name: String,
        supported: Boolean,
        normalize: (Int?) -> Int?,
    ) {
        if (!has(name)) return
        if (!supported || isNull(name)) {
            remove(name)
            return
        }
        val normalized = normalize(intValue(name))
        if (normalized == null) remove(name) else put(name, normalized)
    }

    private fun JSONObject.intValue(name: String): Int? {
        val raw = opt(name)
        val value = when (raw) {
            is Number -> raw.toLong()
            is String -> raw.trim().toLongOrNull()
            else -> null
        } ?: return null
        return value.coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
    }

    private fun JSONObject.constrainDeepSeekChatParameters() {
        remove("reasoning_effort")
        remove("parallel_tool_calls")
        optJSONObject("thinking")?.let { thinking ->
            val type = thinking.optString("type").trim().lowercase()
            if (type == "enabled" || type == "disabled") {
                thinking.put("type", type)
            } else {
                thinking.remove("type")
            }
            if (thinking.length() == 0) remove("thinking")
        }
        constrainOpenAiResponseFormatObject(allowedTypes = DeepSeekResponseFormatTypes)
        constrainBooleanField("logprobs")
        if (has("top_logprobs")) {
            val normalized = intValue("top_logprobs")?.coerceIn(0, 20)
            if (normalized == null) {
                remove("top_logprobs")
            } else {
                put("top_logprobs", normalized)
                if (opt("logprobs") != true) put("logprobs", true)
            }
        }
        if (has("user_id")) {
            val normalizedUserId = optString("user_id")
                .filter { char -> char.isLetterOrDigit() || char == '-' || char == '_' }
                .take(512)
            if (normalizedUserId.isBlank()) {
                remove("user_id")
            } else {
                put("user_id", normalizedUserId)
            }
        }
        optJSONObject("stream_options")?.let { streamOptions ->
            streamOptions.constrainBooleanField("include_usage")
            if (streamOptions.length() == 0) remove("stream_options")
        }
    }

    private fun JSONObject.constrainBooleanField(name: String) {
        if (!has(name)) return
        val value = when (val raw = opt(name)) {
            is Boolean -> raw
            is String -> when (raw.trim().lowercase()) {
                "true" -> true
                "false" -> false
                else -> null
            }
            else -> null
        }
        if (value == null) remove(name) else put(name, value)
    }

    private fun JSONObject.constrainStopSequencesField(
        name: String,
        supported: Boolean,
        maxSequences: Int = MaxLlmStopSequences,
    ) {
        if (!has(name)) return
        if (!supported || isNull(name)) {
            remove(name)
            return
        }
        val normalized = normalizeLlmStopSequences(stringArrayValue(name), maxSequences)
        if (normalized.isEmpty()) {
            remove(name)
        } else {
            put(name, JSONArray().apply { normalized.forEach(::put) })
        }
    }

    private fun JSONObject.stringArrayValue(name: String): List<String> {
        val raw = opt(name)
        return when (raw) {
            is JSONArray -> buildList {
                for (index in 0 until raw.length()) {
                    raw.optString(index).takeIf(String::isNotBlank)?.let(::add)
                }
            }
            is String -> listOf(raw)
            else -> emptyList()
        }
    }

    private fun JSONObject.mergeExtraBodyJsonObject(
        extraParameters: JSONObject,
        protectedTopLevelKeys: Set<String> = emptySet(),
    ) {
        val protectedNames = protectedTopLevelKeys.map { it.lowercase() }.toSet()
        extraParameters.keys().forEach { key ->
            if (key.lowercase() in protectedNames) return@forEach
            val incoming = extraParameters.get(key)
            val existing = optJSONObject(key)
            if (existing != null && incoming is JSONObject) {
                existing.mergeExtraBodyJsonObject(incoming)
            } else {
                put(key, incoming)
            }
        }
    }

    private fun AppSettings.usesOfficialOpenAiChatCompletions(): Boolean =
        provider == LlmProvider.OpenAiCompatible && usesOfficialOpenAiEndpoint(provider, baseUrl)

    private fun Request.Builder.applyAnyRouterCodexHeaders(settings: AppSettings): Request.Builder {
        if (settings.provider == LlmProvider.AnyRouter &&
            settings.anyRouterWire() == AnyRouterWire.OpenAiResponses
        ) {
            val requestId = UUID.randomUUID().toString()
            val identity = anyRouterCodexRouteIdentity(settings)
            header("originator", AnyRouterCodexOriginator)
            header("User-Agent", anyRouterCodexUserAgent())
            header("x-codex-beta-features", "terminal_resize_reflow")
            header("x-client-request-id", identity.threadId)
            header("x-codex-installation-id", anyRouterCodexInstallationId)
            header("session-id", identity.sessionId)
            header("thread-id", identity.threadId)
            header("x-codex-window-id", "${identity.threadId}:0")
            header(
                "x-codex-turn-metadata",
                JSONObject().apply {
                    put("session_id", identity.sessionId)
                    put("thread_id", identity.threadId)
                    put("thread_source", "user")
                    put("turn_id", requestId)
                    put("sandbox", "android")
                    put("turn_started_at_unix_ms", System.currentTimeMillis())
                    put("request_kind", "turn")
                    put("window_id", "${identity.threadId}:0")
                }.toString()
            )
        }
        return this
    }

    private fun anyRouterCodexRouteIdentity(settings: AppSettings): AnyRouterCodexRouteIdentity =
        anyRouterCodexRouteIdentities.computeIfAbsent(anyRouterCodexRouteKey(settings)) {
            AnyRouterCodexRouteIdentity(
                sessionId = UUID.randomUUID().toString(),
                threadId = UUID.randomUUID().toString(),
                promptCacheKey = UUID.randomUUID().toString(),
            )
        }

    private fun anyRouterCodexRouteKey(settings: AppSettings): String =
        listOf(
            settings.provider.storageValue,
            settings.anyRouterWire().name,
            settings.providerPayloadEndpointIdentity(),
            settings.requestModelId(),
        ).joinToString("|")

    private fun Request.Builder.applyAnyRouterClaudeHeaders(
        settings: AppSettings,
        apiKey: String,
    ): Request.Builder {
        if (settings.provider == LlmProvider.AnyRouter &&
            settings.anyRouterWire() == AnyRouterWire.AnthropicMessages
        ) {
            val identity = anyRouterClaudeRouteIdentity(settings)
            val requestId = UUID.randomUUID().toString()
            header("Authorization", "Bearer $apiKey")
            header("anthropic-beta", settings.anyRouterClaudeBetaHeader())
            header("User-Agent", anyRouterClaudeCodeUserAgent())
            header("x-app", "cli")
            header("X-Claude-Code-Session-Id", identity.claudeSessionId)
            header("x-client-request-id", requestId)
            header("anthropic-client-platform", "claude_code_cli")
            header("anthropic-dangerous-direct-browser-access", "true")
            header("x-anthropic-billing-header", anyRouterClaudeCodeBillingHeader())
            header("X-Stainless-Lang", "js")
            header("X-Stainless-Package-Version", AnyRouterClaudeCodeAnthropicSdkVersion)
            header("X-Stainless-Retry-Count", "0")
            header("X-Stainless-Timeout", (DefaultHttpCallTimeoutMillis / 1000L).toString())
        }
        return this
    }

    private fun anyRouterClaudeRouteIdentity(settings: AppSettings): AnyRouterClaudeRouteIdentity =
        anyRouterClaudeRouteIdentities.computeIfAbsent(anyRouterClaudeRouteKey(settings)) {
            AnyRouterClaudeRouteIdentity(
                claudeSessionId = UUID.randomUUID().toString(),
                deviceId = UUID.randomUUID().toString(),
                metadataSessionId = UUID.randomUUID().toString(),
            )
        }

    private fun anyRouterClaudeRouteKey(settings: AppSettings): String =
        listOf(
            settings.provider.storageValue,
            settings.anyRouterWire().name,
            settings.providerPayloadEndpointIdentity(),
            settings.requestModelId(),
        ).joinToString("|")

    private fun isClaudeFourOrNewerModel(modelId: String): Boolean {
        val normalizedModelId = modelId.trim().lowercase()
        return normalizedModelId.startsWith("claude-opus-4") ||
            normalizedModelId.startsWith("claude-sonnet-4") ||
            normalizedModelId.startsWith("claude-haiku-4")
    }

    private fun buildAnthropicMessagesRequest(
        settings: AppSettings,
        systemPrompt: String,
        conversation: List<JSONObject>,
        tools: List<JSONObject>,
        toolChoice: String?,
        stream: Boolean = false,
    ): Request {
        val endpoint = if (settings.provider == LlmProvider.AnyRouter &&
            settings.anyRouterWire() == AnyRouterWire.AnthropicMessages
        ) {
            buildAnyRouterClaudeCodeMessagesEndpoint(settings.baseUrl)
        } else {
            buildAnthropicMessagesEndpoint(settings.baseUrl)
        }
        val trimmedApiKey = settings.apiKey.trim()
        val parameterModelId = settings.requestModelId()
        val parameterSupport = settings.effectiveModelParameterSupport(parameterModelId)
        val effectiveTools = tools.takeIf { parameterSupport.toolCalling } ?: emptyList()
        if (trimmedApiKey.isBlank()) {
            error("API Key is required for ${settings.provider.displayName}.")
        }
        val payload = JSONObject().apply {
            put("model", settings.requestModelId())
            put("max_tokens", normalizeLlmMaxTokens(settings.maxTokens) ?: DefaultLlmAnthropicMaxTokens)
            applyGenerationParameters(settings, responsesApi = false, anthropicApi = true)
            LabSystemInstructions.putAnthropicSystem(this, systemPrompt)
            put(
                "messages",
                JSONArray().apply {
                    conversation.forEach(::put)
                }
            )
            if (effectiveTools.isNotEmpty()) {
                put("tools", JSONArray().apply { effectiveTools.forEach { put(convertOpenAiToolToAnthropicTool(it)) } })
                put(
                    "tool_choice",
                    JSONObject().apply {
                        put(
                            "type",
                            when (toolChoice) {
                                "required" -> "any"
                                else -> "auto"
                            }
                        )
                    }
                )
            }
            applyExtraBodyParameters(
                settings = settings,
                surface = LlmRequestParameterSurface.AnthropicMessages,
                hasTools = effectiveTools.isNotEmpty(),
            )
            applyClaudeMessagesModelDefaults(settings)
            if (stream) {
                put("stream", true)
            }
        }

        return Request.Builder()
            .url(endpoint)
            .addHeader("Content-Type", "application/json")
            .addHeader("Accept", if (stream) "text/event-stream" else "application/json")
            .apply {
                if (settings.provider != LlmProvider.AnyRouter) {
                    addHeader("x-api-key", trimmedApiKey)
                }
            }
            .addHeader("anthropic-version", AnthropicVersion)
            .applyLabLlmHeaders(settings.customHeaders)
            .applyAnyRouterClaudeHeaders(settings, trimmedApiKey)
            .post(payload.toString().toRequestBody(JsonMediaType))
            .build()
    }

    private fun JSONObject.applyClaudeMessagesModelDefaults(settings: AppSettings) {
        val normalizedModelId = if (settings.provider == LlmProvider.AnyRouter) {
            latestAnyRouterRoutableModelId(settings.modelId).lowercase()
        } else {
            canonicalAnyRouterModelId(settings.modelId).lowercase()
        }
        if (supportsAnthropicMessagesAdaptiveThinking(normalizedModelId) && !has("thinking")) {
            put(
                "thinking",
                JSONObject().apply {
                    put("type", "adaptive")
                    if (supportsAnthropicMessagesThinkingDisplay(normalizedModelId)) {
                        put("display", "summarized")
                    }
                }
            )
        }
        if (
            settings.provider != LlmProvider.AnyRouter ||
            settings.anyRouterWire() != AnyRouterWire.AnthropicMessages
        ) {
            return
        }
        if (supportsAnyRouterClaudeContextManagement(normalizedModelId) && !has("context_management")) {
            put(
                "context_management",
                JSONObject().put(
                    "edits",
                    JSONArray().put(
                        JSONObject().apply {
                            put("type", "clear_thinking_20251015")
                            put("keep", "all")
                        }
                    )
                )
            )
        }
        normalizeReasoningEffortForModel(settings.provider, settings.modelId, settings.reasoningEffort)
            .takeIf { it.isNotEmpty() && supportsAnyRouterClaudeEffort(normalizedModelId) }
            ?.let { effort ->
                val outputConfig = optJSONObject("output_config")
                    ?: JSONObject().also { put("output_config", it) }
                if (!outputConfig.has("effort")) {
                    outputConfig.put("effort", effort)
                }
            }
        if (!has("metadata")) {
            val identity = anyRouterClaudeRouteIdentity(settings)
            put(
                "metadata",
                JSONObject().put(
                    "user_id",
                    JSONObject().apply {
                        put("device_id", identity.deviceId)
                        put("account_uuid", "")
                        put("session_id", identity.metadataSessionId)
                    }.toString()
                )
            )
        }
    }

    private fun AppSettings.anyRouterClaudeBetaHeader(): String =
        anyRouterClaudeBetaHeaderForModel(modelId)

    private fun buildVertexRequest(
        settings: AppSettings,
        systemPrompt: String,
        conversation: List<JSONObject>,
        tools: List<JSONObject>,
        toolChoice: String?,
        stream: Boolean = false,
    ): Request {
        val endpoint = buildVertexEndpoint(
            baseUrl = settings.baseUrl,
            modelId = settings.modelId,
            apiKey = settings.apiKey,
            methodName = if (stream) "streamGenerateContent" else "generateContent",
            includeSseAlt = stream,
        )
        val vertexSupport = settings.effectiveModelParameterSupport(settings.modelId)
        val effectiveTools = tools.takeIf { vertexSupport.toolCalling } ?: emptyList()
        val payload = JSONObject().apply {
            put(
                "contents",
                JSONArray().apply {
                    conversation.forEach { message ->
                        put(sanitizeVertexConversationMessage(message))
                    }
                }
            )
            LabSystemInstructions.putGeminiSystemInstruction(this, systemPrompt)
            val generationConfig = JSONObject().apply {
                normalizeLlmTemperatureForModel(settings.provider, settings.modelId, settings.temperature)?.takeIf { vertexSupport.temperature }?.let { put("temperature", it) }
                normalizeLlmTopP(settings.topP)?.takeIf { vertexSupport.topP }?.let { put("topP", it) }
                normalizeLlmMaxTokens(settings.maxTokens)?.takeIf { vertexSupport.maxTokens }?.let { put("maxOutputTokens", it) }
                normalizeLlmTopK(settings.topK)?.takeIf { vertexSupport.topK }?.let { put("topK", it) }
                normalizeLlmPenalty(settings.presencePenalty)?.takeIf { vertexSupport.presencePenalty }?.let { put("presencePenalty", it) }
                normalizeLlmPenalty(settings.frequencyPenalty)?.takeIf { vertexSupport.frequencyPenalty }?.let { put("frequencyPenalty", it) }
                settings.seed?.takeIf { vertexSupport.seed }?.let { put("seed", it) }
                putStopSequencesIfSupported("stopSequences", normalizeLlmStopSequences(settings.stopSequences), vertexSupport.stopSequences)
            }
            if (generationConfig.length() > 0) {
                put("generationConfig", generationConfig)
            }
            if (effectiveTools.isNotEmpty()) {
                put(
                    "tools",
                    JSONArray().put(
                        JSONObject().apply {
                            put(
                                "functionDeclarations",
                                JSONArray().apply {
                                    effectiveTools.forEach { tool ->
                                        put(convertOpenAiToolToVertexFunctionDeclaration(tool))
                                    }
                                }
                            )
                        }
                    )
                )
                put(
                    "toolConfig",
                    JSONObject().apply {
                        put(
                            "functionCallingConfig",
                            JSONObject().apply {
                                put(
                                    "mode",
                                    when (toolChoice) {
                                        "required" -> "ANY"
                                        else -> "AUTO"
                                    }
                                )
                            }
                        )
                    }
                )
            }
            applyExtraBodyParameters(
                settings = settings,
                surface = LlmRequestParameterSurface.VertexGenerateContent,
                hasTools = effectiveTools.isNotEmpty(),
            )
        }

        return Request.Builder()
            .url(endpoint)
            .addHeader("Content-Type", "application/json")
            .apply {
                if (stream) {
                    addHeader("Accept", "text/event-stream")
                }
            }
            .applyLabLlmHeaders(settings.customHeaders)
            .post(payload.toString().toRequestBody(JsonMediaType))
            .build()
    }

    private fun buildOpenAiResponsesEndpoint(baseUrl: String): String {
        val normalizedBaseUrl = parseAbsoluteBaseUrl(baseUrl)
        val pathSegments = normalizedBaseUrl.pathSegments.filter { it.isNotBlank() }
        val builder = normalizedBaseUrl.newBuilder()
            .query(null)
            .fragment(null)

        if (pathSegments.lastOrNull() == "responses") {
            return builder.build().toString()
        }

        if (pathSegments.takeLast(2) == listOf("chat", "completions")) {
            builder.removePathSegment(builder.build().pathSize - 1)
            builder.removePathSegment(builder.build().pathSize - 1)
        }

        return builder
            .addPathSegment("responses")
            .build()
            .toString()
    }

    private fun buildOpenAiResponsesCompactionEndpoint(baseUrl: String): String =
        buildOpenAiResponsesEndpoint(baseUrl).trimEnd('/') + "/compact"

    private fun buildOpenAiChatCompletionEndpoint(baseUrl: String): String {
        val normalizedBaseUrl = parseAbsoluteBaseUrl(baseUrl)
        val pathSegments = normalizedBaseUrl.pathSegments.filter { it.isNotBlank() }
        val builder = normalizedBaseUrl.newBuilder()
            .query(null)
            .fragment(null)

        if (pathSegments.takeLast(2) == listOf("chat", "completions")) {
            return builder.build().toString()
        }

        return builder
            .addPathSegments("chat/completions")
            .build()
            .toString()
    }

    private fun buildAnthropicMessagesEndpoint(baseUrl: String): String {
        val normalizedBaseUrl = parseAbsoluteBaseUrl(baseUrl)
        val pathSegments = normalizedBaseUrl.pathSegments.filter { it.isNotBlank() }
        val builder = normalizedBaseUrl.newBuilder()
            .query(null)
            .fragment(null)

        if (pathSegments.lastOrNull() == "messages") {
            return builder.build().toString()
        }

        return builder
            .addPathSegment("messages")
            .build()
            .toString()
    }

    private fun buildAnyRouterClaudeCodeMessagesEndpoint(baseUrl: String): String {
        val normalizedBaseUrl = parseAbsoluteBaseUrl(baseUrl)
        val pathSegments = normalizedBaseUrl.pathSegments.filter { it.isNotBlank() }
        val builder = normalizedBaseUrl.newBuilder()
            .query(null)
            .fragment(null)
        val messagesUrl = if (pathSegments.lastOrNull() == "messages") {
            builder
        } else {
            builder.addPathSegment("messages")
        }
        return messagesUrl
            .addQueryParameter("beta", "true")
            .build()
            .toString()
    }

    private fun parseAbsoluteBaseUrl(baseUrl: String): HttpUrl =
        (baseUrl.trim()
            .ifBlank { error("Base URL is required.") }
            .toHttpUrlOrNull()
            ?: error("Base URL is not a valid absolute URL."))
            .requireEncryptedOrLocalModelTransport(allowInsecureModelTransportForTesting)

    private fun buildVertexEndpoint(
        baseUrl: String,
        modelId: String,
        apiKey: String,
        methodName: String,
        includeSseAlt: Boolean = false,
    ): String {
        val trimmedApiKey = apiKey.trim()
        if (trimmedApiKey.isBlank()) {
            error("API Key is required for Gemini GenerateContent.")
        }

        val normalizedBaseUrl = (baseUrl.trim()
            .ifBlank { error("Base URL is required.") }
            .toHttpUrlOrNull()
            ?: error("Base URL is not a valid absolute URL."))
            .requireEncryptedOrLocalModelTransport(allowInsecureModelTransportForTesting)

        return if (normalizedBaseUrl.isGeminiDeveloperEndpoint()) {
            buildGeminiDeveloperEndpoint(
                normalizedBaseUrl = normalizedBaseUrl,
                modelId = modelId,
                apiKey = trimmedApiKey,
                methodName = methodName,
                includeSseAlt = includeSseAlt,
            )
        } else {
            buildVertexPublishersEndpoint(
                normalizedBaseUrl = normalizedBaseUrl,
                modelId = modelId,
                apiKey = trimmedApiKey,
                methodName = methodName,
                includeSseAlt = includeSseAlt,
            )
        }
    }

    private fun buildGeminiDeveloperEndpoint(
        normalizedBaseUrl: HttpUrl,
        modelId: String,
        apiKey: String,
        methodName: String,
        includeSseAlt: Boolean,
    ): String {
        val normalizedModelPath = normalizeGeminiDeveloperModelPath(modelId)
        val currentPath = normalizedBaseUrl.encodedPath
            .trimEnd('/')
            .ifBlank { "/" }
        val normalizedCurrentPath = currentPath
            .removeSuffix(":generateContent")
            .removeSuffix(":streamGenerateContent")
        val targetPath = when {
            currentPath.endsWith(":generateContent") ||
                currentPath.endsWith(":streamGenerateContent") -> "$normalizedCurrentPath:$methodName"

            currentPath.contains("/models/") || currentPath.contains("/tunedModels/") -> "$currentPath:$methodName"
            currentPath.endsWith("/models") -> "$currentPath/${normalizedModelPath.substringAfterLast('/')}:$methodName"
            else -> "$currentPath/$normalizedModelPath:$methodName"
        }

        return normalizedBaseUrl.newBuilder().apply {
            encodedPath(targetPath)
            query(null)
            fragment(null)
            addQueryParameter("key", apiKey)
            if (includeSseAlt) {
                addQueryParameter("alt", "sse")
            }
        }.build().toString()
    }

    private fun buildVertexPublishersEndpoint(
        normalizedBaseUrl: HttpUrl,
        modelId: String,
        apiKey: String,
        methodName: String,
        includeSseAlt: Boolean,
    ): String {
        val normalizedModelPath = normalizeVertexModelPath(modelId)
        val currentPath = normalizedBaseUrl.encodedPath
            .trimEnd('/')
            .ifBlank { "/" }
        val normalizedCurrentPath = currentPath
            .removeSuffix(":generateContent")
            .removeSuffix(":streamGenerateContent")
        val targetPath = when {
            currentPath.endsWith(":generateContent") ||
                currentPath.endsWith(":streamGenerateContent") -> {
                "$normalizedCurrentPath:$methodName"
            }

            currentPath.contains("/publishers/google/models/") -> "$currentPath:$methodName"
            currentPath.endsWith("/publishers/google/models") -> {
                "$currentPath/${normalizedModelPath.substringAfterLast('/')}:$methodName"
            }

            else -> "$currentPath/$normalizedModelPath:$methodName"
        }

        return normalizedBaseUrl.newBuilder().apply {
            encodedPath(targetPath)
            query(null)
            fragment(null)
            addQueryParameter("key", apiKey)
            if (includeSseAlt) {
                addQueryParameter("alt", "sse")
            }
        }.build().toString()
    }

    private fun HttpUrl.isGeminiDeveloperEndpoint(): Boolean {
        val normalizedHost = host.lowercase()
        return normalizedHost == "generativelanguage.googleapis.com" ||
            normalizedHost.endsWith(".generativelanguage.googleapis.com") ||
            encodedPath.trimEnd('/').endsWith("/v1beta")
    }

    private fun normalizeGeminiDeveloperModelPath(modelId: String): String {
        val trimmedModelId = modelId.trim().ifBlank { error("Model ID is required.") }
        val withoutMethodSuffix = trimmedModelId
            .substringBefore(":generateContent")
            .substringBefore(":streamGenerateContent")
        return when {
            withoutMethodSuffix.startsWith("models/") -> withoutMethodSuffix
            withoutMethodSuffix.startsWith("tunedModels/") -> withoutMethodSuffix
            withoutMethodSuffix.startsWith("publishers/google/models/") -> "models/${withoutMethodSuffix.substringAfterLast('/')}"
            else -> "models/$withoutMethodSuffix"
        }
    }

    private fun normalizeVertexModelPath(modelId: String): String {
        val trimmedModelId = modelId.trim().ifBlank { error("Model ID is required.") }
        val withoutMethodSuffix = trimmedModelId
            .substringBefore(":generateContent")
            .substringBefore(":streamGenerateContent")
        return when {
            withoutMethodSuffix.startsWith("publishers/") -> withoutMethodSuffix
            withoutMethodSuffix.startsWith("models/") -> "publishers/google/$withoutMethodSuffix"
            withoutMethodSuffix.startsWith("google/") -> {
                "publishers/google/models/${withoutMethodSuffix.substringAfter('/')}"
            }

            else -> "publishers/google/models/$withoutMethodSuffix"
        }
    }

    private fun convertOpenAiToolToVertexFunctionDeclaration(tool: JSONObject): JSONObject {
        val function = tool.optJSONObject("function")
            ?: error("Tool definition is missing its function payload.")
        return JSONObject().apply {
            put("name", function.optString("name"))
            put("description", function.optString("description"))
            function.optJSONObject("parameters")?.let { parameters ->
                put("parametersJsonSchema", JSONObject(parameters.toString()))
            }
        }
    }

    private fun convertOpenAiToolToBasicFunctionTool(tool: JSONObject): JSONObject {
        val function = tool.optJSONObject("function")
            ?: error("Tool definition is missing its function payload.")
        return JSONObject().apply {
            put("type", "function")
            put(
                "function",
                JSONObject().apply {
                    put("name", function.optString("name"))
                    put("description", function.optString("description"))
                    put(
                        "parameters",
                        function.optJSONObject("parameters")?.let { JSONObject(it.toString()) } ?: emptyObjectSchema()
                    )
                }
            )
        }
    }

    private fun convertOpenAiToolToResponsesTool(
        tool: JSONObject,
        includeStrict: Boolean = true,
    ): JSONObject {
        val function = tool.optJSONObject("function")
            ?: error("Tool definition is missing its function payload.")
        return JSONObject().apply {
            put("type", "function")
            put("name", function.optString("name"))
            put("description", function.optString("description"))
            put(
                "parameters",
                function.optJSONObject("parameters")?.let { JSONObject(it.toString()) } ?: emptyObjectSchema()
            )
            if (includeStrict && function.has("strict")) {
                put("strict", function.optBoolean("strict"))
            }
        }
    }

    private fun convertOpenAiToolToAnthropicTool(tool: JSONObject): JSONObject {
        val function = tool.optJSONObject("function")
            ?: error("Tool definition is missing its function payload.")
        return JSONObject().apply {
            put("name", function.optString("name"))
            put("description", function.optString("description"))
            put(
                "input_schema",
                function.optJSONObject("parameters")?.let { JSONObject(it.toString()) } ?: emptyObjectSchema()
            )
        }
    }

    private fun JSONArray.appendOpenAiResponsesInputItem(item: JSONObject) {
        val providerPayloadItems = item.optJSONArray(OpenAiResponsesProviderPayloadKey)
        if (providerPayloadItems != null) {
            for (index in 0 until providerPayloadItems.length()) {
                providerPayloadItems.optJSONObject(index)?.let(::put)
            }
            return
        }
        val wrappedItems = item.optJSONArray(OpenAiResponsesItemsKey)
        if (wrappedItems != null) {
            for (index in 0 until wrappedItems.length()) {
                wrappedItems.optJSONObject(index)?.let(::put)
            }
            return
        }
        put(item)
    }

    private fun emptyObjectSchema(): JSONObject = JSONObject().apply {
        put("type", "object")
        put("properties", JSONObject())
    }

    private fun parseJsonObject(bodyString: String): JSONObject? {
        val trimmed = bodyString.trimStart()
        if (trimmed.isBlank()) {
            return JSONObject()
        }
        if (!trimmed.startsWith("{")) {
            return null
        }

        return runCatching { JSONObject(trimmed) }.getOrNull()
    }

    private fun parseJsonValue(rawValue: String): Any = runCatching {
        JSONTokener(rawValue).nextValue()
    }.getOrElse {
        rawValue
    }

    private fun jsonValueToString(value: Any?): String = when (value) {
        null -> "{}"
        JSONObject.NULL -> "null"
        is JSONObject -> value.toString()
        is JSONArray -> value.toString()
        else -> JSONObject.wrap(value)?.toString() ?: value.toString()
    }

    private fun buildUnexpectedResponseMessage(responsePayload: HttpResponsePayload): String {
        val responseType = when {
            responsePayload.contentType.contains("html", ignoreCase = true) -> "HTML"
            responsePayload.bodyString.trimStart().startsWith("<") -> "HTML"
            responsePayload.contentType.isBlank() -> "non-JSON"
            else -> responsePayload.contentType
        }
        val preview = responsePayload.bodyString
            .trim()
            .replace(Regex("\\s+"), " ")
            .take(160)
        val hint = when {
            responsePayload.code in 500..599 -> {
                "The upstream provider or gateway failed before returning JSON. Retry later or switch to a healthier endpoint."
            }

            responsePayload.code in 300..399 -> {
                "The request was redirected, which usually means Base URL points at a website instead of the API endpoint."
            }

            responsePayload.code == 404 -> {
                "The endpoint was not found. Check Base URL. Use either a /v1 base URL or a full endpoint for the selected provider."
            }

            else -> {
                "Check Base URL. Use either a /v1 base URL or a full endpoint for the selected provider."
            }
        }
        val details = if (preview.isBlank()) {
            ""
        } else {
            " Response preview: $preview"
        }

        return "HTTP ${responsePayload.code}: server returned $responseType instead of JSON from ${responsePayload.requestUrl}. " +
            "$hint$details"
    }

    private fun extractLlmErrorMessage(
        json: JSONObject?,
        responsePayload: HttpResponsePayload,
    ): String {
        if (json == null) return buildUnexpectedResponseMessage(responsePayload)

        json.optJSONObject("error")?.let { error ->
            error.optString("message").trim().ifBlank { null }?.let { return it }
            val type = error.optString("type").trim()
            val code = error.opt("code")?.toString()?.trim().orEmpty()
            val param = error.opt("param")?.toString()?.trim().orEmpty()
            return buildString {
                append("HTTP ${responsePayload.code}: upstream error")
                if (type.isNotBlank()) append(" type=$type")
                if (code.isNotBlank() && code != "null") append(" code=$code")
                if (param.isNotBlank() && param != "null") append(" param=$param")
                append(responsePreviewSuffix(responsePayload))
            }
        }

        json.optString("message").trim().ifBlank { null }?.let { return it }
        json.optString("error").trim().ifBlank { null }?.let { return it }
        json.optString("detail").trim().ifBlank { null }?.let { return it }

        return "HTTP ${responsePayload.code}: upstream returned an error without a message." +
            responsePreviewSuffix(responsePayload)
    }

    private fun responsePreviewSuffix(responsePayload: HttpResponsePayload): String {
        val preview = responsePayload.bodyString
            .trim()
            .replace(Regex("\\s+"), " ")
            .take(240)
        return if (preview.isBlank()) "" else " Response preview: $preview"
    }

    private fun shouldIncludeEmptyReasoningContentForToolCalls(settings: AppSettings): Boolean {
        if (settings.provider == LlmProvider.DeepSeekChat) return true
        if (settings.provider != LlmProvider.OpenAiCompatible && settings.provider != LlmProvider.GrokChat) return false
        val host = runCatching {
            URI(settings.baseUrl.trim()).host.orEmpty().lowercase()
        }.getOrDefault("")
        val model = settings.modelId.lowercase()
        return "deepseek" in host || "deepseek" in model
    }

    private fun JSONObject.putReasoningDisabledIfNeeded(
        settings: AppSettings,
        disableReasoning: Boolean,
    ) {
        if (!disableReasoning) return
        val host = runCatching {
            URI(settings.baseUrl.trim()).host.orEmpty().lowercase()
        }.getOrDefault("")
        val model = settings.requestModelId().lowercase()
        val lowestEffort = lowestReasoningEffortForModel(settings)
        val isAnyRouterCodexResponses = settings.provider == LlmProvider.AnyRouter &&
            settings.anyRouterWire() == AnyRouterWire.OpenAiResponses
        val isResponsesApi = settings.provider == LlmProvider.OpenAiResponses || isAnyRouterCodexResponses
        when {
            settings.provider == LlmProvider.DeepSeekChat || "deepseek" in host || "deepseek" in model -> {
                remove("reasoning")
                remove("reasoning_effort")
                put(
                    "thinking",
                    JSONObject().apply {
                        put("type", "disabled")
                    },
                )
            }

            "openrouter" in host || "openrouter" in model -> {
                remove("reasoning_effort")
                put("reasoning", JSONObject().put("effort", lowestEffort.ifBlank { "none" }))
                remove("thinking")
            }

            isResponsesApi -> {
                remove("reasoning_effort")
                remove("thinking")
                val reasoning = optJSONObject("reasoning")
                    ?: JSONObject().also { put("reasoning", it) }
                if (lowestEffort.isNotBlank()) {
                    reasoning.put("effort", lowestEffort)
                } else {
                    reasoning.remove("effort")
                }
                reasoning.remove("summary")
                if (reasoning.length() == 0) {
                    remove("reasoning")
                }
            }

            settings.provider == LlmProvider.OpenAiCompatible ||
                settings.provider == LlmProvider.GrokChat ||
                settings.provider == LlmProvider.AnyRouter && settings.anyRouterWire() == AnyRouterWire.OpenAiChat -> {
                remove("reasoning")
                remove("thinking")
                if (lowestEffort.isNotBlank()) {
                    put("reasoning_effort", lowestEffort)
                } else {
                    remove("reasoning_effort")
                }
            }
        }
    }

    private fun lowestReasoningEffortForModel(settings: AppSettings): String {
        val modelId = settings.requestModelId()
        if (!settings.effectiveModelParameterSupport(modelId).reasoningEffort) return ""
        val allowedEfforts = reasoningEffortOptionsForModel(settings.provider, modelId)
            .map { it.trim().lowercase() }
            .filter(String::isNotBlank)
            .toSet()
        if (allowedEfforts.isEmpty()) return ""
        return listOf("none", "minimal", "low", "medium", "high", "xhigh", "max")
            .firstOrNull { effort -> effort in allowedEfforts }
            ?: allowedEfforts.first()
    }

    private suspend fun executeStreamingRequest(
        request: Request,
        parseJsonResponse: (JSONObject) -> ChatCompletionResult,
        consumeSseChunk: suspend (JSONObject) -> Unit,
        buildStreamResult: () -> ChatCompletionResult,
        inactivityTimeoutSeconds: Int,
        onStreamActivity: suspend () -> Unit,
        isTerminalEventData: (String) -> Boolean = { false },
        isTerminalChunk: (JSONObject) -> Boolean = { false },
    ): ChatCompletionResult = withContext(Dispatchers.IO) {
        val timeoutMillis = inactivityTimeoutSeconds.coerceAtLeast(1) * 1000L
        val lastActivityAt = AtomicLong(monotonicTimeMillis())
        val inactivityFailure = AtomicReference<IOException?>(null)
        var streamCompleted = false
        val call = httpClientForStreaming(inactivityTimeoutSeconds).newCall(request)
        val cancellationHandle = currentCoroutineContext().job.invokeOnCompletion { cause ->
            if (cause is CancellationException) {
                call.cancel()
            }
        }
        val checkIntervalMillis = timeoutMillis.coerceAtMost(5_000L).coerceAtLeast(250L)
        val watchdogExecutor = Executors.newSingleThreadScheduledExecutor { runnable ->
            Thread(runnable, "LabStreamWatchdog").apply { isDaemon = true }
        }
        var watchdogTask: java.util.concurrent.ScheduledFuture<*>? = null
        fun startStreamWatchdog() {
            if (watchdogTask != null) return
            watchdogTask = watchdogExecutor.scheduleAtFixedRate(
                {
                    if (monotonicTimeMillis() - lastActivityAt.get() < timeoutMillis) {
                        return@scheduleAtFixedRate
                    }
                    inactivityFailure.compareAndSet(
                        null,
                        IOException(
                            "LLM inactivity timeout after ${timeoutMillis / 1000} seconds without any response activity."
                        ),
                    )
                    call.cancel()
                },
                checkIntervalMillis,
                checkIntervalMillis,
                TimeUnit.MILLISECONDS,
            )
        }

        try {
            call.execute().use { response ->
                lastActivityAt.set(monotonicTimeMillis())
                val responseBody = response.body ?: error("Missing response body.")
                val contentType = response.header("Content-Type").orEmpty()
                val requestUrl = sanitizeRequestUrl(response.request.url)

                if (!response.isSuccessful) {
                    val bodyString = responseBody.string()
                    val responsePayload = HttpResponsePayload(
                        code = response.code,
                        isSuccessful = response.isSuccessful,
                        bodyString = bodyString,
                        contentType = contentType,
                        requestUrl = requestUrl,
                        retryAfterHeader = response.header("Retry-After").orEmpty(),
                    )
                    val json = parseJsonObject(bodyString)
                    val errorMessage = extractLlmErrorMessage(json, responsePayload)
                    throw buildLlmRequestException(responsePayload, errorMessage)
                }

                if (!contentType.contains("text/event-stream", ignoreCase = true)) {
                    val bodyString = responseBody.string()
                    val responsePayload = HttpResponsePayload(
                        code = response.code,
                        isSuccessful = response.isSuccessful,
                        bodyString = bodyString,
                        contentType = contentType,
                        requestUrl = requestUrl,
                        retryAfterHeader = response.header("Retry-After").orEmpty(),
                    )
                    val json = parseJsonObject(bodyString)
                        ?: error(buildUnexpectedResponseMessage(responsePayload))
                    return@withContext parseJsonResponse(json)
                }

                val responsePayload = HttpResponsePayload(
                    code = response.code,
                    isSuccessful = response.isSuccessful,
                    bodyString = "",
                    contentType = contentType,
                    requestUrl = requestUrl,
                    retryAfterHeader = response.header("Retry-After").orEmpty(),
                )
                suspend fun markStreamActivity() {
                    lastActivityAt.set(monotonicTimeMillis())
                    onStreamActivity()
                }
                startStreamWatchdog()
                readSseStream(
                    source = responseBody.source(),
                    onLineActivity = ::markStreamActivity,
                ) { eventData ->
                    val trimmedEventData = eventData.trim()
                    if (trimmedEventData.isBlank()) {
                        return@readSseStream true
                    }
                    if (isTerminalEventData(trimmedEventData)) {
                        streamCompleted = true
                        return@readSseStream false
                    }

                    val json = parseJsonObject(trimmedEventData) ?: return@readSseStream true
                    streamingErrorException(json, responsePayload)?.let { throw it }
                    val terminalChunk = isTerminalChunk(json)
                    if (terminalChunk) {
                        streamCompleted = true
                    }
                    consumeSseChunk(json)
                    !terminalChunk
                }

                if (!streamCompleted) {
                    throw IOException("Stream disconnected before completion.")
                }
                buildStreamResult()
            }
        } catch (ioException: IOException) {
            throw inactivityFailure.get() ?: ioException
        } finally {
            watchdogTask?.cancel(true)
            watchdogExecutor.shutdownNow()
            cancellationHandle.dispose()
        }
    }

    private fun streamingErrorException(
        chunk: JSONObject,
        responsePayload: HttpResponsePayload,
    ): Throwable? {
        val errorPayload = streamingErrorPayload(chunk) ?: return null
        val message = streamingErrorMessage(
            chunk = chunk,
            errorPayload = errorPayload,
            responsePayload = responsePayload,
        )
        val statusCode = streamingErrorStatusCode(errorPayload, chunk, responsePayload.code)
        return LlmHttpException(
            statusCode = statusCode,
            message = message,
            retryAfterMillis = parseRetryAfterMillis(responsePayload.retryAfterHeader, message),
        )
    }

    private fun streamingErrorPayload(chunk: JSONObject): JSONObject? {
        vertexPromptFeedbackErrorPayload(chunk)?.let { return it }
        vertexCandidateFinishErrorPayload(chunk)?.let { return it }
        chunk.optJSONObject("error")?.let { return it }
        chunk.optJSONObject("response")?.optJSONObject("error")?.let { return it }
        val eventType = chunk.optString("type").trim().lowercase()
        return when {
            eventType == "error" ||
                eventType.endsWith(".error") ||
                eventType.endsWith(".failed") ||
                eventType == "response.incomplete" -> chunk

            else -> null
        }
    }

    private fun vertexPromptFeedbackErrorPayload(chunk: JSONObject): JSONObject? {
        val feedback = chunk.optJSONObject("promptFeedback") ?: return null
        val blockReason = feedback.optString("blockReason").trim()
        if (blockReason.isBlank()) return null
        val blockMessage = feedback.optString("blockReasonMessage").trim()
        return JSONObject().apply {
            put("type", "gemini_prompt_feedback")
            put("code", blockReason)
            put(
                "message",
                buildString {
                    append("Gemini prompt blocked")
                    append(" reason=")
                    append(blockReason)
                    if (blockMessage.isNotBlank()) {
                        append(": ")
                        append(blockMessage)
                    }
                    appendVertexSafetyRatings(feedback.optJSONArray("safetyRatings"))
                },
            )
        }
    }

    private fun vertexCandidateFinishErrorPayload(chunk: JSONObject): JSONObject? {
        val candidates = chunk.optJSONArray("candidates") ?: return null
        for (index in 0 until candidates.length()) {
            val candidate = candidates.optJSONObject(index) ?: continue
            val finishReason = candidate.optString("finishReason").trim().uppercase()
            if (finishReason !in VertexErrorFinishReasons) continue
            val finishMessage = candidate.optString("finishMessage").trim()
            return JSONObject().apply {
                put("type", "gemini_finish_reason")
                put("code", finishReason)
                put(
                    "message",
                    buildString {
                        append("Gemini candidate ")
                        append(index)
                        append(" stopped with ")
                        append(finishReason)
                        if (finishMessage.isNotBlank()) {
                            append(": ")
                            append(finishMessage)
                        }
                        appendVertexSafetyRatings(candidate.optJSONArray("safetyRatings"))
                    },
                )
            }
        }
        return null
    }

    private fun StringBuilder.appendVertexSafetyRatings(ratings: JSONArray?) {
        if (ratings == null || ratings.length() == 0) return
        val summary = buildList {
            for (index in 0 until ratings.length()) {
                val rating = ratings.optJSONObject(index) ?: continue
                val category = rating.optString("category").trim()
                val probability = rating.optString("probability").trim()
                val blocked = rating.opt("blocked")
                    ?.takeIf { it != JSONObject.NULL }
                    ?.toString()
                    .orEmpty()
                val item = listOf(category, probability, blocked.takeIf(String::isNotBlank)?.let { "blocked=$it" })
                    .filterNotNull()
                    .filter(String::isNotBlank)
                    .joinToString("/")
                if (item.isNotBlank()) add(item)
            }
        }
        if (summary.isNotEmpty()) {
            append(" safety=")
            append(summary.joinToString(","))
        }
    }

    private fun streamingErrorMessage(
        chunk: JSONObject,
        errorPayload: JSONObject,
        responsePayload: HttpResponsePayload,
    ): String {
        val eventType = chunk.optString("type").trim()
        val errorType = errorPayload.optString("type").trim()
        val code = errorPayload.opt("code")?.toString()?.trim().orEmpty()
        val param = errorPayload.opt("param")?.toString()?.trim().orEmpty()
        val status = chunk.optJSONObject("response")?.optString("status")?.trim().orEmpty()
        val incompleteReason = chunk.optJSONObject("response")
            ?.optJSONObject("incomplete_details")
            ?.optString("reason")
            ?.trim()
            .orEmpty()
        val message = errorPayload.optString("message").trim()
            .ifBlank { errorPayload.optString("error").trim() }
            .ifBlank { chunk.optString("message").trim() }
            .ifBlank { incompleteReason.takeIf(String::isNotBlank)?.let { "Response incomplete: $it" }.orEmpty() }
        return buildString {
            append("Streaming upstream error")
            if (eventType.isNotBlank()) append(" event=$eventType")
            if (errorType.isNotBlank() && errorType != eventType) append(" type=$errorType")
            if (code.isNotBlank() && code != "null") append(" code=$code")
            if (param.isNotBlank() && param != "null") append(" param=$param")
            if (status.isNotBlank()) append(" status=$status")
            if (incompleteReason.isNotBlank()) append(" reason=$incompleteReason")
            if (message.isNotBlank()) {
                append(": ")
                append(message)
            } else {
                append(responsePreviewSuffix(responsePayload.copy(bodyString = chunk.toString())))
            }
        }
    }

    private fun streamingErrorStatusCode(
        errorPayload: JSONObject,
        chunk: JSONObject,
        fallbackStatusCode: Int,
    ): Int {
        val joined = listOf(
            errorPayload.optString("type"),
            errorPayload.opt("code")?.toString().orEmpty(),
            errorPayload.optString("message"),
            chunk.optString("type"),
            chunk.optString("message"),
            chunk.optJSONObject("response")?.optString("status").orEmpty(),
            chunk.optJSONObject("response")?.optJSONObject("incomplete_details")?.optString("reason").orEmpty(),
        ).joinToString(" ").lowercase()
        return when {
            "rate" in joined || "quota" in joined || "too_many" in joined -> 429
            "auth" in joined || "api_key" in joined -> 401
            "permission" in joined || "forbidden" in joined -> 403
            "safety" in joined ||
                "blocked" in joined ||
                "prohibited" in joined ||
                "recitation" in joined ||
                "malformed_function_call" in joined -> 400
            "invalid" in joined || "bad_request" in joined -> 400
            "overload" in joined ||
                "service_unavailable" in joined ||
                "unavailable" in joined ||
                "server_error" in joined -> 503

            fallbackStatusCode in 400..599 -> fallbackStatusCode
            else -> 502
        }
    }

    private fun httpClientForStreaming(
        inactivityTimeoutSeconds: Int,
    ): OkHttpClient {
        val timeoutSeconds = inactivityTimeoutSeconds.coerceAtLeast(1).toLong()
        return httpClient.newBuilder()
            .connectTimeout(DefaultStreamingConnectTimeoutMillis, TimeUnit.MILLISECONDS)
            .readTimeout(timeoutSeconds, TimeUnit.SECONDS)
            .writeTimeout(DefaultStreamingWriteTimeoutMillis, TimeUnit.MILLISECONDS)
            .callTimeout(0, TimeUnit.MILLISECONDS)
            .build()
    }

    private suspend fun executeRequest(request: Request): HttpResponsePayload =
        suspendCancellableCoroutine { continuation ->
            val call = httpClient.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(
                object : Callback {
                    override fun onFailure(
                        call: Call,
                        e: IOException,
                    ) {
                        if (continuation.isCancelled) return
                        continuation.resumeWithException(e)
                    }

                    override fun onResponse(
                        call: Call,
                        response: Response,
                    ) {
                        response.use {
                            val bodyString = it.body?.string().orEmpty()
                            if (continuation.isCancelled) return
                            continuation.resume(
                                HttpResponsePayload(
                                    code = it.code,
                                    isSuccessful = it.isSuccessful,
                                    bodyString = bodyString,
                                    contentType = it.header("Content-Type").orEmpty(),
                                    requestUrl = sanitizeRequestUrl(it.request.url),
                                    retryAfterHeader = it.header("Retry-After").orEmpty(),
                                )
                            )
                        }
                    }
                }
            )
        }

    private suspend fun readSseStream(
        source: BufferedSource,
        onLineActivity: suspend () -> Unit = {},
        onEvent: suspend (String) -> Boolean,
    ) {
        val eventData = StringBuilder()

        while (true) {
            val line = source.readUtf8Line() ?: break
            onLineActivity()
            if (!appendSseLine(line, eventData, onEvent)) return
        }

        flushSseEvent(eventData, onEvent)
    }

    private suspend fun readSseString(
        bodyString: String,
        onEvent: suspend (String) -> Boolean,
    ) {
        val eventData = StringBuilder()
        for (line in bodyString.lineSequence()) {
            if (!appendSseLine(line, eventData, onEvent)) return
        }
        flushSseEvent(eventData, onEvent)
    }

    private suspend fun appendSseLine(
        line: String,
        eventData: StringBuilder,
        onEvent: suspend (String) -> Boolean,
    ): Boolean {
        val normalizedLine = line.trimEnd('\r')
        if (normalizedLine.isBlank()) {
            return flushSseEvent(eventData, onEvent)
        }

        if (normalizedLine.startsWith(":")) return true
        if (!normalizedLine.startsWith("data:")) return true

        if (eventData.isNotEmpty()) {
            eventData.append('\n')
        }
        eventData.append(normalizedLine.removePrefix("data:").trimStart())
        return true
    }

    private suspend fun flushSseEvent(
        eventData: StringBuilder,
        onEvent: suspend (String) -> Boolean,
    ): Boolean {
        if (eventData.isEmpty()) return true
        val shouldContinue = onEvent(eventData.toString())
        eventData.setLength(0)
        return shouldContinue
    }

    private fun sanitizeRequestUrl(url: HttpUrl): String =
        url.newBuilder()
            .query(null)
            .fragment(null)
            .build()
            .toString()

    private companion object {
        val JsonMediaType = "application/json".toMediaType()
    }
}

private fun monotonicTimeMillis(): Long = System.nanoTime() / 1_000_000L

internal class LlmHttpException(
    val statusCode: Int,
    override val message: String,
    val retryAfterMillis: Long? = null,
) : IOException(message) {
    fun isRetryable(): Boolean =
        statusCode == 408 ||
            statusCode == 409 ||
            statusCode == 425 ||
            statusCode == 429 ||
            statusCode in 500..599
}

internal fun preferredRetryDelayMillis(throwable: Throwable): Long? {
    var current: Throwable? = throwable
    while (current != null) {
        if (current is LlmHttpException && current.retryAfterMillis != null) {
            return current.retryAfterMillis
        }
        parseRetryAfterMessageMillis(current.message).let { delayMillis ->
            if (delayMillis != null) return delayMillis
        }
        current = current.cause
    }
    return null
}

private class OpenAiStreamAccumulator(
    private val onTextDelta: suspend (String) -> Unit,
    private val onReasoningDelta: suspend (String) -> Unit,
    private val onReasoningSummaryDelta: suspend (String) -> Unit,
    private val includeEmptyReasoningContentForToolCalls: Boolean,
) {
    private val assistantText = StringBuilder()
    private val reasoningContent = StringBuilder()
    private var sawReasoningContent = false
    private val reasoning = StringBuilder()
    private val reasoningDetailsText = StringBuilder()
    private val reasoningSummary = StringBuilder()
    private val reasoningDetails = mutableListOf<JSONObject>()
    private val toolCalls = linkedMapOf<Int, MutableToolCallAccumulator>()
    private var tokenUsage: LlmTokenUsage? = null

    suspend fun consume(chunk: JSONObject) {
        parseOpenAiUsage(chunk)?.let { usage ->
            tokenUsage = usage
        }
        val choices = chunk.optJSONArray("choices") ?: return
        for (choiceIndex in 0 until choices.length()) {
            val choice = choices.optJSONObject(choiceIndex) ?: continue
            val delta = choice.optJSONObject("delta")
                ?: choice.optJSONObject("message")
                ?: continue

            val reasoningDelta = extractReasoningDelta(delta)
            if (reasoningDelta.isNotEmpty()) {
                reasoning.append(reasoningDelta)
                onReasoningDelta(reasoningDelta)
            }
            val reasoningContentDelta = delta.optNullableString("reasoning_content")
            if (reasoningContentDelta != null) {
                sawReasoningContent = true
            }
            if (!reasoningContentDelta.isNullOrEmpty()) {
                reasoningContent.append(reasoningContentDelta)
                onReasoningDelta(reasoningContentDelta)
            }
            val reasoningDetailsDelta = delta.optJSONArray("reasoning_details")
            if (reasoningDetailsDelta != null) {
                for (index in 0 until reasoningDetailsDelta.length()) {
                    val detail = reasoningDetailsDelta.optJSONObject(index) ?: continue
                    reasoningDetails += JSONObject(detail.toString())
                }
                val reasoningDetailsSummaryDelta = extractReasoningDetailsSummary(reasoningDetailsDelta)
                if (reasoningDetailsSummaryDelta.isNotEmpty()) {
                    reasoningSummary.append(reasoningDetailsSummaryDelta)
                    onReasoningSummaryDelta(reasoningDetailsSummaryDelta)
                }
                if (reasoningDelta.isEmpty() && reasoningContentDelta.isNullOrEmpty()) {
                    val reasoningDetailsTextDelta = extractReasoningDetailsText(reasoningDetailsDelta)
                    if (reasoningDetailsTextDelta.isNotEmpty()) {
                        reasoningDetailsText.append(reasoningDetailsTextDelta)
                        onReasoningDelta(reasoningDetailsTextDelta)
                    }
                }
            }

            val textDelta = extractTextDelta(delta)
            if (textDelta.isNotEmpty()) {
                assistantText.append(textDelta)
                onTextDelta(textDelta)
            }

            // Skip when tool_calls is explicitly null (e.g. mimo-v2.5-pro sends
            // "tool_calls": null in deltas that carry no tool invocation). Without
            // this guard, has("tool_calls") returns true even for a null value and
            // getJSONArray("tool_calls") would throw JSONException, dropping the
            // entire chunk so that real tool_calls never accumulate.
            if (delta.isNull("tool_calls")) continue
            val toolCallDeltas = delta.optJSONArray("tool_calls") ?: continue
            for (toolCallIndex in 0 until toolCallDeltas.length()) {
                val toolCallDelta = toolCallDeltas.optJSONObject(toolCallIndex) ?: continue
                val index = if (toolCallDelta.has("index")) {
                    toolCallDelta.optInt("index")
                } else {
                    toolCallIndex
                }
                val accumulator = toolCalls.getOrPut(index) { MutableToolCallAccumulator() }
                val id = toolCallDelta.optString("id").trim()
                if (id.isNotEmpty()) {
                    accumulator.id = id
                }

                val function = toolCallDelta.optJSONObject("function") ?: continue
                val name = function.optString("name").trim()
                if (name.isNotEmpty()) {
                    accumulator.name = name
                }
                accumulator.arguments.append(function.optString("arguments"))
            }
        }
    }

    fun buildResult(): ChatCompletionResult {
        val resolvedToolCalls = toolCalls.entries
            .sortedBy { it.key }
            .mapIndexed { index, (_, accumulator) ->
                ChatCompletionToolCall(
                    id = accumulator.id.ifBlank { generatedToolCallId("openai", index) },
                    name = accumulator.name,
                    arguments = accumulator.arguments.toString(),
                )
            }
        val resolvedText = assistantText.toString()
        return ChatCompletionResult(
            assistantText = resolvedText,
            toolCalls = resolvedToolCalls,
            assistantMessage = buildOpenAiAssistantMessage(
                assistantText = resolvedText,
                toolCalls = resolvedToolCalls,
                reasoningContent = reasoningContent.toString().takeIf { it.isNotBlank() }
                    ?: if (includeEmptyReasoningContentForToolCalls && sawReasoningContent && resolvedToolCalls.isNotEmpty()) "" else null,
                reasoning = reasoning.toString(),
                reasoningDetails = reasoningDetails,
            ),
            reasoningText = reasoningContent.toString()
                .ifBlank { reasoning.toString() }
                .ifBlank { reasoningDetailsText.toString() }
                .ifBlank { reasoningSummary.toString() },
            reasoningSummaryText = reasoningSummary.toString(),
            tokenUsage = tokenUsage,
        )
    }
}

private class OpenAiResponsesStreamAccumulator(
    private val onTextDelta: suspend (String) -> Unit,
    private val onReasoningDelta: suspend (String) -> Unit,
    private val onReasoningSummaryDelta: suspend (String) -> Unit,
) {
    private val assistantText = StringBuilder()
    private val reasoningText = StringBuilder()
    private val reasoningSummaryText = StringBuilder()
    private val messageContent = mutableListOf<JSONObject>()
    private val reasoningItems = linkedMapOf<Int, JSONObject>()
    private val toolCalls = linkedMapOf<Int, MutableToolCallAccumulator>()
    private val completedFunctionCalls = linkedMapOf<Int, JSONObject>()
    private var tokenUsage: LlmTokenUsage? = null

    suspend fun consume(chunk: JSONObject) {
        parseOpenAiUsage(chunk)?.let { usage ->
            tokenUsage = usage
        }
        chunk.optJSONObject("response")?.let { response ->
            parseOpenAiUsage(response)?.let { usage ->
                tokenUsage = usage
            }
        }
        when (chunk.optString("type")) {
            "response.completed" -> {
                val output = chunk.optJSONObject("response")?.optJSONArray("output") ?: return
                for (index in 0 until output.length()) {
                    consumeOutputItem(
                        index = index,
                        item = output.optJSONObject(index),
                        overwriteArguments = true,
                    )
                }
            }

            "response.output_text.delta" -> {
                val delta = chunk.optString("delta")
                if (delta.isNotEmpty()) {
                    assistantText.append(delta)
                    onTextDelta(delta)
                }
            }

            "response.reasoning_text.delta" -> {
                val delta = chunk.optString("delta")
                if (delta.isNotEmpty()) {
                    reasoningText.append(delta)
                    onReasoningDelta(delta)
                }
            }

            "response.reasoning_summary_text.delta",
            "response.reasoning_summary.delta" -> {
                val delta = chunk.optString("delta")
                if (delta.isNotEmpty()) {
                    reasoningSummaryText.append(delta)
                    onReasoningSummaryDelta(delta)
                }
            }

            "response.reasoning_text.done" -> {
                val text = chunk.optString("text")
                if (text.isNotBlank() && reasoningText.isBlank()) {
                    reasoningText.append(text)
                }
            }

            "response.reasoning_summary_text.done",
            "response.reasoning_summary.done" -> {
                val text = chunk.optString("text").ifBlank { chunk.optString("summary") }
                if (text.isNotBlank() && reasoningSummaryText.isBlank()) {
                    reasoningSummaryText.append(text)
                }
            }

            "response.output_item.added" -> {
                consumeOutputItem(
                    index = chunk.optInt("output_index", completedFunctionCalls.size),
                    item = chunk.optJSONObject("item"),
                    overwriteArguments = false,
                )
            }

            "response.output_item.done" -> {
                consumeOutputItem(
                    index = chunk.optInt("output_index", completedFunctionCalls.size),
                    item = chunk.optJSONObject("item"),
                    overwriteArguments = true,
                )
            }

            "response.function_call_arguments.delta" -> {
                val index = chunk.optInt("output_index", toolCalls.size)
                val accumulator = toolCalls.getOrPut(index) { MutableToolCallAccumulator() }
                accumulator.arguments.append(chunk.optString("delta"))
                syncCompletedFunctionCallArguments(index, accumulator)
            }

            "response.function_call_arguments.done" -> {
                val index = chunk.optInt("output_index", toolCalls.size)
                val arguments = chunk.optString("arguments")
                if (arguments.isNotBlank()) {
                    val accumulator = toolCalls.getOrPut(index) { MutableToolCallAccumulator() }
                    accumulator.arguments.setLength(0)
                    accumulator.arguments.append(arguments)
                    syncCompletedFunctionCallArguments(index, accumulator)
                }
            }
        }
    }

    fun buildResult(): ChatCompletionResult {
        val resolvedMessageContent = if (assistantText.isNotBlank()) {
            listOf(
                JSONObject().apply {
                    put("type", "output_text")
                    put("text", assistantText.toString())
                }
            )
        } else {
            messageContent
        }
        val responseItems = JSONArray().apply {
            if (resolvedMessageContent.isNotEmpty()) {
                put(
                    JSONObject().apply {
                        put("type", "message")
                        put("role", "assistant")
                        put("content", JSONArray().apply { resolvedMessageContent.forEach(::put) })
                    }
                )
            }
            if (reasoningText.isNotBlank() || reasoningSummaryText.isNotBlank()) {
                put(
                    JSONObject().apply {
                        put("type", "reasoning")
                        if (reasoningText.isNotBlank()) {
                            put("text", reasoningText.toString())
                        }
                        if (reasoningSummaryText.isNotBlank()) {
                            put(
                                "summary",
                                JSONArray().put(
                                    JSONObject().apply {
                                        put("type", "summary_text")
                                        put("text", reasoningSummaryText.toString())
                                    }
                                )
                            )
                        }
                    }
                )
            } else {
                reasoningItems.toSortedMap().values.forEach(::put)
            }
            completedFunctionCalls.toSortedMap().values.forEach(::put)
        }
        return buildOpenAiResponsesResult(
            output = responseItems,
            tokenUsage = tokenUsage,
        )
    }

    private fun consumeOutputItem(
        index: Int,
        item: JSONObject?,
        overwriteArguments: Boolean,
    ) {
        if (item == null) return
        when (item.optString("type")) {
            "message" -> {
                val content = item.optJSONArray("content") ?: return
                for (contentIndex in 0 until content.length()) {
                    val block = content.optJSONObject(contentIndex) ?: continue
                    if (block.optString("type") == "output_text" && block.optString("text").isNotBlank()) {
                        messageContent += JSONObject(block.toString())
                    }
                }
            }

            "reasoning" -> {
                reasoningItems[index] = JSONObject(item.toString())
                val text = extractOpenAiResponsesReasoningText(item)
                if (text.isNotBlank() && reasoningText.isBlank()) {
                    reasoningText.append(text)
                }
                val summary = extractOpenAiResponsesReasoningSummary(item)
                if (summary.isNotBlank() && reasoningSummaryText.isBlank()) {
                    reasoningSummaryText.append(summary)
                }
            }

            "function_call" -> {
                val accumulator = toolCalls.getOrPut(index) { MutableToolCallAccumulator() }
                item.optString("call_id").trim().ifBlank { item.optString("id").trim() }.let { id ->
                    if (id.isNotBlank()) accumulator.id = id
                }
                item.optString("name").trim().let { name ->
                    if (name.isNotBlank()) accumulator.name = name
                }
                val arguments = item.optString("arguments")
                if (arguments.isNotBlank()) {
                    if (overwriteArguments) accumulator.arguments.setLength(0)
                    accumulator.arguments.append(arguments)
                }
                completedFunctionCalls[index] = JSONObject(item.toString()).apply {
                    if (!has("call_id") && accumulator.id.isNotBlank()) {
                        put("call_id", accumulator.id)
                    }
                    if (!has("name") && accumulator.name.isNotBlank()) {
                        put("name", accumulator.name)
                    }
                    if (!has("arguments") || optString("arguments").isBlank() && accumulator.arguments.isNotBlank()) {
                        put("arguments", accumulator.arguments.toString())
                    }
                }
            }
        }
    }

    private fun syncCompletedFunctionCallArguments(
        index: Int,
        accumulator: MutableToolCallAccumulator,
    ) {
        val item = completedFunctionCalls[index] ?: return
        item.put("arguments", accumulator.arguments.toString())
    }
}

private class AnthropicStreamAccumulator(
    private val onTextDelta: suspend (String) -> Unit,
    private val onReasoningDelta: suspend (String) -> Unit,
    private val onReasoningSummaryDelta: suspend (String) -> Unit,
) {
    private val assistantText = StringBuilder()
    private val contentBlocks = mutableListOf<JSONObject>()
    private val toolUseBlocks = linkedMapOf<Int, MutableAnthropicToolUseAccumulator>()
    private var tokenUsage: LlmTokenUsage? = null

    suspend fun consume(chunk: JSONObject) {
        parseAnthropicUsage(chunk)?.let { usage ->
            tokenUsage = mergePartialTokenUsage(tokenUsage, usage)
        }
        when (chunk.optString("type")) {
            "content_block_start" -> {
                val index = chunk.optInt("index", contentBlocks.size)
                val block = chunk.optJSONObject("content_block") ?: return
                ensureContentBlock(index, block)
                if (block.optString("type") == "tool_use") {
                    val accumulator = toolUseBlocks.getOrPut(index) { MutableAnthropicToolUseAccumulator() }
                    accumulator.id = block.optString("id")
                    accumulator.name = block.optString("name")
                    block.optJSONObject("input")?.let { input ->
                        accumulator.input.setLength(0)
                        accumulator.input.append(input.toString())
                    }
                }
            }

            "content_block_delta" -> {
                val index = chunk.optInt("index", contentBlocks.lastIndex.coerceAtLeast(0))
                val delta = chunk.optJSONObject("delta") ?: return
                when (delta.optString("type")) {
                    "text_delta" -> {
                        val textDelta = delta.optString("text")
                        if (textDelta.isNotEmpty()) {
                            assistantText.append(textDelta)
                            mergeAnthropicTextDelta(index, textDelta)
                            onTextDelta(textDelta)
                        }
                    }

                    "input_json_delta" -> {
                        val accumulator = toolUseBlocks.getOrPut(index) { MutableAnthropicToolUseAccumulator() }
                        if (!accumulator.hasInputJsonDeltas) {
                            accumulator.input.setLength(0)
                            accumulator.hasInputJsonDeltas = true
                        }
                        accumulator.input.append(delta.optString("partial_json"))
                    }

                    "thinking_delta" -> {
                        val thinkingDelta = delta.optString("thinking")
                            .ifBlank { delta.optString("text") }
                        if (thinkingDelta.isNotEmpty()) {
                            mergeAnthropicThinkingDelta(index, thinkingDelta)
                            onReasoningDelta(thinkingDelta)
                        }
                    }

                    "signature_delta" -> {
                        val signature = delta.optString("signature")
                        if (signature.isNotBlank()) {
                            mergeAnthropicBlockValue(index, "thinking", "signature", signature)
                        }
                    }

                    "redacted_thinking_delta" -> {
                        val data = delta.optString("data")
                        if (data.isNotBlank()) {
                            mergeAnthropicBlockValue(index, "redacted_thinking", "data", data)
                        }
                    }

                    "summary_delta",
                    "thinking_summary_delta" -> {
                        val summaryDelta = delta.optString("summary")
                            .ifBlank { delta.optString("text") }
                        if (summaryDelta.isNotEmpty()) {
                            mergeAnthropicSummaryDelta(index, summaryDelta)
                            onReasoningSummaryDelta(summaryDelta)
                        }
                    }
                }
            }

            "content_block_stop" -> {
                val index = chunk.optInt("index", contentBlocks.lastIndex.coerceAtLeast(0))
                toolUseBlocks[index]?.let { accumulator ->
                    val existingBlock = contentBlocks.getOrNull(index)
                    if (existingBlock?.optString("type") != "tool_use") {
                        throw IOException("Anthropic tool_use stream missing content_block_start for index $index.")
                    }
                    val toolName = accumulator.name.trim()
                    if (toolName.isBlank()) {
                        throw IOException("Anthropic tool_use stream missing tool name for index $index.")
                    }
                    contentBlocks[index] = JSONObject().apply {
                        put("type", "tool_use")
                        put("id", accumulator.id.trim())
                        put("name", toolName)
                        put(
                            "input",
                            parseAnthropicToolInputJson(
                                rawValue = accumulator.input.toString(),
                                toolId = accumulator.id,
                                index = index,
                            ),
                        )
                    }
                }
            }
        }
    }

    fun buildResult(): ChatCompletionResult {
        val normalizedBlocks = JSONArray().apply {
            contentBlocks.forEach { block ->
                if (block.optString("type") == "text" && block.optString("text").isBlank()) return@forEach
                put(block)
            }
        }
        return buildAnthropicResultFromContent(
            assistantText = assistantText.toString(),
            content = normalizedBlocks,
            tokenUsage = tokenUsage,
        )
    }

    private fun ensureContentBlock(index: Int, block: JSONObject): JSONObject {
        while (contentBlocks.size <= index) {
            contentBlocks += JSONObject()
        }
        contentBlocks[index] = JSONObject(block.toString())
        return contentBlocks[index]
    }

    private fun mergeAnthropicTextDelta(
        index: Int,
        textDelta: String,
    ) {
        val block = if (index in contentBlocks.indices) {
            contentBlocks[index]
        } else {
            ensureContentBlock(index, JSONObject().apply { put("type", "text") })
        }
        block.put("type", "text")
        block.put("text", block.optString("text") + textDelta)
    }

    private fun mergeAnthropicThinkingDelta(
        index: Int,
        thinkingDelta: String,
    ) {
        mergeAnthropicBlockValue(index, "thinking", "thinking", thinkingDelta)
    }

    private fun mergeAnthropicSummaryDelta(
        index: Int,
        summaryDelta: String,
    ) {
        mergeAnthropicBlockValue(index, "thinking", "summary", summaryDelta)
    }

    private fun mergeAnthropicBlockValue(
        index: Int,
        blockType: String,
        key: String,
        delta: String,
    ) {
        val block = if (index in contentBlocks.indices) {
            contentBlocks[index]
        } else {
            ensureContentBlock(index, JSONObject().apply { put("type", blockType) })
        }
        if (block.optString("type").isBlank()) {
            block.put("type", blockType)
        }
        block.put(key, block.optString(key) + delta)
    }
}

private class VertexStreamAccumulator(
    private val onTextDelta: suspend (String) -> Unit,
) {
    private val assistantText = StringBuilder()
    private val parts = mutableListOf<MutableVertexPartAccumulator>()
    private var tokenUsage: LlmTokenUsage? = null

    suspend fun consume(chunk: JSONObject) {
        parseVertexUsage(chunk)?.let { usage ->
            tokenUsage = usage
        }
        val candidates = chunk.optJSONArray("candidates") ?: return
        for (candidateIndex in 0 until candidates.length()) {
            val candidate = candidates.optJSONObject(candidateIndex) ?: continue
            val content = candidate.optJSONObject("content") ?: continue
            val parts = content.optJSONArray("parts") ?: continue

            for (partIndex in 0 until parts.length()) {
                val incomingPart = parts.optJSONObject(partIndex) ?: continue
                val accumulator = this.parts.getOrNull(partIndex) ?: MutableVertexPartAccumulator().also {
                    this.parts += it
                }
                val textDelta = accumulator.mergeFrom(incomingPart)
                if (textDelta.isNotEmpty()) {
                    assistantText.append(textDelta)
                    onTextDelta(textDelta)
                }
            }
        }
    }

    fun buildResult(): ChatCompletionResult {
        val resolvedText = assistantText.toString()
        val resolvedParts = parts
            .map { it.toJson() }
            .filter { it.length() > 0 }
        val resolvedToolCalls = resolvedParts.mapIndexedNotNull { index, part ->
            val functionCall = part.optJSONObject("functionCall") ?: return@mapIndexedNotNull null
            ChatCompletionToolCall(
                id = functionCall.optString("id").trim().ifBlank { generatedToolCallId("vertex", index) },
                name = functionCall.optString("name").trim(),
                arguments = when (val argsValue = functionCall.opt("args")) {
                    null,
                    JSONObject.NULL -> "{}"
                    else -> argsValue.toString()
                },
            )
        }
        return ChatCompletionResult(
            assistantText = resolvedText,
            toolCalls = resolvedToolCalls,
            assistantMessage = buildVertexAssistantMessage(resolvedParts),
            tokenUsage = tokenUsage,
        )
    }
}

private fun extractTextDelta(message: JSONObject): String =
    when (val content = message.opt("content")) {
        is String -> content
        is JSONArray -> buildString {
            for (index in 0 until content.length()) {
                when (val item = content.opt(index)) {
                    is JSONObject -> {
                        append(
                            item.optString("text")
                                .ifBlank { item.optString("content") }
                        )
                    }

                    is String -> append(item)
                }
            }
        }

        else -> ""
    }

private fun extractReasoningDelta(message: JSONObject): String =
    when (val value = message.opt("reasoning")) {
        is String -> value
        is JSONObject -> value.optNullableString("text")
            .orEmpty()
            .ifBlank { value.optNullableString("content").orEmpty() }
        is JSONArray -> buildString {
            for (index in 0 until value.length()) {
                when (val item = value.opt(index)) {
                    is JSONObject -> append(
                        item.optNullableString("text")
                            .orEmpty()
                            .ifBlank { item.optNullableString("content").orEmpty() }
                    )
                    is String -> append(item)
                }
            }
        }
        else -> ""
    }

private fun extractOpenAiReasoningText(message: JSONObject): String =
    message.optNullableString("reasoning_content").orEmpty()
        .ifBlank { extractReasoningDelta(message) }
        .ifBlank { extractReasoningDetailsText(message.optJSONArray("reasoning_details")) }
        .ifBlank { extractReasoningDetailsSummary(message.optJSONArray("reasoning_details")) }

private fun extractReasoningDetailsText(details: JSONArray?): String {
    if (details == null) return ""
    return buildString {
        for (index in 0 until details.length()) {
            val detail = details.optJSONObject(index) ?: continue
            if (detail.optString("type") != "reasoning.text") continue
            appendReasoningTextValue(detail.opt("text"))
            appendReasoningTextValue(detail.opt("content"))
        }
    }
}

private fun extractReasoningDetailsSummary(details: JSONArray?): String {
    if (details == null) return ""
    return buildString {
        for (index in 0 until details.length()) {
            val detail = details.optJSONObject(index) ?: continue
            if (detail.optString("type") != "reasoning.summary") continue
            appendReasoningSummaryValue(detail.opt("summary"))
        }
    }
}

private fun extractOpenAiResponsesReasoningText(item: JSONObject): String = buildString {
    appendReasoningTextValue(item.optNullableString("text"))
    appendReasoningTextValue(item.opt("content"))
    appendReasoningTextValue(item.opt("reasoning_text"))
}

private fun extractOpenAiResponsesReasoningSummary(item: JSONObject): String = buildString {
    appendReasoningSummaryValue(item.opt("summary"))
    appendReasoningSummaryValue(item.opt("summary_text"))
}

private fun StringBuilder.appendReasoningTextValue(value: Any?) {
    when (value) {
        is String -> append(value)
        is JSONObject -> {
            val text = value.optNullableString("text")
                .orEmpty()
                .ifBlank { value.optNullableString("content").orEmpty() }
            append(text)
        }
        is JSONArray -> {
            for (index in 0 until value.length()) {
                appendReasoningTextValue(value.opt(index))
            }
        }
    }
}

private fun StringBuilder.appendReasoningSummaryValue(value: Any?) {
    when (value) {
        is String -> append(value)
        is JSONObject -> {
            val text = value.optNullableString("text")
                .orEmpty()
                .ifBlank { value.optNullableString("content").orEmpty() }
            append(text)
        }
        is JSONArray -> {
            for (index in 0 until value.length()) {
                appendReasoningSummaryValue(value.opt(index))
            }
        }
    }
}

private fun JSONObject.optNullableString(key: String): String? {
    if (!has(key) || isNull(key)) return null
    val value = opt(key) ?: return null
    return when (value) {
        JSONObject.NULL -> null
        is String -> value
        else -> value.toString()
    }
}

private fun buildOpenAiResponsesResult(
    output: JSONArray,
    tokenUsage: LlmTokenUsage? = null,
): ChatCompletionResult {
    val assistantText = StringBuilder()
    val reasoningText = StringBuilder()
    val reasoningSummaryText = StringBuilder()
    val toolCalls = mutableListOf<ChatCompletionToolCall>()
    val assistantItems = JSONArray()

    for (index in 0 until output.length()) {
        val item = output.optJSONObject(index) ?: continue
        when (item.optString("type")) {
            "message" -> {
                assistantItems.put(JSONObject(item.toString()))
                val content = item.optJSONArray("content") ?: JSONArray()
                for (contentIndex in 0 until content.length()) {
                    val block = content.optJSONObject(contentIndex) ?: continue
                    val text = when (block.optString("type")) {
                        "output_text", "text" -> block.optString("text")
                        else -> ""
                    }
                    if (text.isBlank()) continue
                    if (assistantText.isNotEmpty()) assistantText.append('\n')
                    assistantText.append(text)
                }
            }

            "reasoning" -> {
                assistantItems.put(JSONObject(item.toString()))
                val text = extractOpenAiResponsesReasoningText(item)
                if (text.isNotBlank()) {
                    if (reasoningText.isNotEmpty()) reasoningText.append('\n')
                    reasoningText.append(text)
                }
                val summary = extractOpenAiResponsesReasoningSummary(item)
                if (summary.isNotBlank()) {
                    if (reasoningSummaryText.isNotEmpty()) reasoningSummaryText.append('\n')
                    reasoningSummaryText.append(summary)
                }
            }

            "function_call" -> {
                assistantItems.put(JSONObject(item.toString()))
                toolCalls += ChatCompletionToolCall(
                    id = item.optString("call_id")
                        .ifBlank { item.optString("id") }
                        .ifBlank { generatedToolCallId("responses", index) },
                    name = item.optString("name"),
                    arguments = item.optString("arguments").ifBlank { "{}" },
                )
            }
        }
    }

    return ChatCompletionResult(
        assistantText = assistantText.toString(),
        toolCalls = toolCalls,
        assistantMessage = JSONObject().apply {
            put(OpenAiResponsesItemsKey, assistantItems)
        },
        reasoningText = reasoningText.toString(),
        reasoningSummaryText = reasoningSummaryText.toString(),
        tokenUsage = tokenUsage,
    )
}

private fun extractOpenAiResponsesOutputText(output: JSONArray): String = buildString {
    for (index in 0 until output.length()) {
        val item = output.optJSONObject(index) ?: continue
        when (item.optString("type")) {
            "message" -> {
                val content = item.optJSONArray("content") ?: JSONArray()
                for (contentIndex in 0 until content.length()) {
                    val block = content.optJSONObject(contentIndex) ?: continue
                    val text = when (block.optString("type")) {
                        "output_text", "text" -> block.optString("text")
                        else -> ""
                    }
                    if (text.isBlank()) continue
                    if (isNotEmpty()) append('\n')
                    append(text)
                }
            }

            "compaction" -> {
                val text = item.optString("summary")
                    .ifBlank { item.optString("text") }
                    .ifBlank { item.optString("content") }
                if (text.isNotBlank()) {
                    if (isNotEmpty()) append('\n')
                    append(text)
                }
            }
        }
    }
}

private fun buildAnthropicResultFromContent(
    assistantText: String,
    content: JSONArray,
    tokenUsage: LlmTokenUsage? = null,
): ChatCompletionResult {
    val toolCalls = buildList {
        for (index in 0 until content.length()) {
            val block = content.optJSONObject(index) ?: continue
            if (block.optString("type") != "tool_use") continue
            add(
                ChatCompletionToolCall(
                    id = block.optString("id").ifBlank { generatedToolCallId("anthropic", index) },
                    name = block.optString("name"),
                    arguments = jsonValueToStringTopLevel(block.opt("input")),
                )
            )
        }
    }
    val reasoning = extractAnthropicReasoning(content)
    return ChatCompletionResult(
        assistantText = assistantText,
        toolCalls = toolCalls,
        assistantMessage = JSONObject().apply {
            put("role", "assistant")
            put("content", JSONArray(content.toString()))
        },
        reasoningText = reasoning.text,
        reasoningSummaryText = reasoning.summary,
        tokenUsage = tokenUsage,
    )
}

private data class AnthropicReasoningText(
    val text: String,
    val summary: String,
)

private fun extractAnthropicReasoning(content: JSONArray): AnthropicReasoningText {
    val reasoningText = StringBuilder()
    val reasoningSummary = StringBuilder()
    for (index in 0 until content.length()) {
        val block = content.optJSONObject(index) ?: continue
        when (block.optString("type")) {
            "thinking" -> {
                appendSeparated(reasoningText, block.optString("thinking").ifBlank { block.optString("text") })
                appendSeparated(reasoningSummary, block.optString("summary"))
            }

            "redacted_thinking" -> {
                if (reasoningText.isBlank() && block.has("data")) {
                    appendSeparated(reasoningText, "[redacted thinking]")
                }
            }
        }
    }
    val summary = reasoningSummary.toString()
    return AnthropicReasoningText(
        text = reasoningText.toString().ifBlank { summary },
        summary = summary,
    )
}

private fun appendSeparated(
    builder: StringBuilder,
    value: String,
) {
    val text = value.trim()
    if (text.isBlank()) return
    if (builder.isNotEmpty()) builder.append('\n')
    builder.append(text)
}

private fun buildOpenAiAssistantMessage(
    assistantText: String,
    toolCalls: List<ChatCompletionToolCall>,
    reasoningContent: String? = null,
    reasoning: String = "",
    reasoningDetails: List<JSONObject> = emptyList(),
): JSONObject = JSONObject().apply {
    put("role", "assistant")
    if (assistantText.isBlank() && toolCalls.isNotEmpty()) {
        put("content", JSONObject.NULL)
    } else {
        put("content", assistantText)
    }
    if (reasoningContent != null) {
        put("reasoning_content", reasoningContent)
    }
    if (reasoning.isNotBlank()) {
        put("reasoning", reasoning)
    }
    if (reasoningDetails.isNotEmpty()) {
        put(
            "reasoning_details",
            JSONArray().apply {
                reasoningDetails.forEach { detail -> put(JSONObject(detail.toString())) }
            }
        )
    }
    if (toolCalls.isNotEmpty()) {
        put(
            "tool_calls",
            JSONArray().apply {
                toolCalls.forEach { toolCall ->
                    put(
                        JSONObject().apply {
                            put("id", toolCall.id)
                            put("type", "function")
                            put(
                                "function",
                                JSONObject().apply {
                                    put("name", toolCall.name)
                                    put("arguments", toolCall.arguments)
                                }
                            )
                        }
                    )
                }
            }
        )
    }
}

private fun buildVertexAssistantMessage(
    assistantParts: List<JSONObject>,
): JSONObject = JSONObject().apply {
    put("role", "model")
    put(
        "parts",
        JSONArray().apply {
            assistantParts.forEach { part ->
                sanitizeVertexConversationParts(part).forEach(::put)
            }
        }
    )
}

private fun parseOpenAiUsage(json: JSONObject): LlmTokenUsage? {
    val usage = json.optJSONObject("usage") ?: return null
    val inputTokens = usage.optPositiveLong(
        "input_tokens",
        "prompt_tokens",
    )
    val outputTokens = usage.optPositiveLong(
        "output_tokens",
        "completion_tokens",
    )
    val completionDetails = usage.optJSONObject("completion_tokens_details")
    val outputDetails = usage.optJSONObject("output_tokens_details")
    val promptDetails = usage.optJSONObject("prompt_tokens_details")
    val inputDetails = usage.optJSONObject("input_tokens_details")
    return LlmTokenUsage(
        inputTokens = inputTokens,
        outputTokens = outputTokens,
        totalTokens = usage.optPositiveLong("total_tokens")
            ?: LlmTokenUsage.sumNullable(inputTokens, outputTokens),
        reasoningTokens = completionDetails?.optPositiveLong("reasoning_tokens")
            ?: outputDetails?.optPositiveLong("reasoning_tokens")
            ?: usage.optPositiveLong("reasoning_tokens"),
        cachedInputTokens = promptDetails?.optPositiveLong("cached_tokens")
            ?: inputDetails?.optPositiveLong("cached_tokens")
            ?: usage.optPositiveLong("cached_input_tokens"),
    ).takeIfMeaningful()
}

private fun parseAnthropicUsage(json: JSONObject): LlmTokenUsage? {
    val usage = when (json.optString("type")) {
        "message_delta" -> json.optJSONObject("usage")
        "message_start" -> json.optJSONObject("message")?.optJSONObject("usage")
        else -> json.optJSONObject("usage")
    } ?: return null
    val inputTokens = usage.optPositiveLong("input_tokens")
    val outputTokens = usage.optPositiveLong("output_tokens")
    return LlmTokenUsage(
        inputTokens = inputTokens,
        outputTokens = outputTokens,
        totalTokens = LlmTokenUsage.sumNullable(inputTokens, outputTokens),
        cachedInputTokens = usage.optPositiveLong(
            "cache_read_input_tokens",
            "cache_creation_input_tokens",
        ),
    ).takeIfMeaningful()
}

private fun parseVertexUsage(json: JSONObject): LlmTokenUsage? {
    val usage = json.optJSONObject("usageMetadata") ?: return null
    val inputTokens = usage.optPositiveLong("promptTokenCount")
    val outputTokens = usage.optPositiveLong("candidatesTokenCount")
    return LlmTokenUsage(
        inputTokens = inputTokens,
        outputTokens = outputTokens,
        totalTokens = usage.optPositiveLong("totalTokenCount")
            ?: LlmTokenUsage.sumNullable(inputTokens, outputTokens),
        cachedInputTokens = usage.optPositiveLong("cachedContentTokenCount"),
    ).takeIfMeaningful()
}

private fun JSONObject.optPositiveLong(vararg keys: String): Long? {
    keys.forEach { key ->
        if (!has(key) || isNull(key)) return@forEach
        val value = when (val raw = opt(key)) {
            is Number -> raw.toLong()
            is String -> raw.toLongOrNull()
            else -> null
        }
        if (value != null && value >= 0L) return value
    }
    return null
}

private fun LlmTokenUsage.takeIfMeaningful(): LlmTokenUsage? =
    if (
        inputTokens != null ||
        outputTokens != null ||
        totalTokens != null ||
        reasoningTokens != null ||
        cachedInputTokens != null
    ) {
        withMissingTotalResolved()
    } else {
        null
    }

private fun mergePartialTokenUsage(
    existing: LlmTokenUsage?,
    incoming: LlmTokenUsage,
): LlmTokenUsage = LlmTokenUsage(
    inputTokens = incoming.inputTokens ?: existing?.inputTokens,
    outputTokens = incoming.outputTokens ?: existing?.outputTokens,
    totalTokens = null,
    reasoningTokens = incoming.reasoningTokens ?: existing?.reasoningTokens,
    cachedInputTokens = incoming.cachedInputTokens ?: existing?.cachedInputTokens,
    requestCount = existing?.requestCount ?: incoming.requestCount,
).withMissingTotalResolved()

private fun LlmTokenUsage?.diagnosticDetails(): Map<String, Any> {
    val usage = this ?: return emptyMap()
    return buildMap {
        usage.inputTokens?.let { put("input_tokens", it) }
        usage.outputTokens?.let { put("output_tokens", it) }
        usage.totalTokens?.let { put("total_tokens", it) }
        usage.reasoningTokens?.let { put("reasoning_tokens", it) }
        usage.cachedInputTokens?.let { put("cached_input_tokens", it) }
    }
}

private fun sanitizeVertexConversationMessage(message: JSONObject): JSONObject =
    JSONObject(message.toString()).apply {
        val parts = optJSONArray("parts") ?: return@apply
        val sanitizedParts = JSONArray()
        for (index in 0 until parts.length()) {
            val part = parts.optJSONObject(index) ?: continue
            sanitizeVertexConversationParts(part).forEach(sanitizedParts::put)
        }
        put("parts", sanitizedParts)
    }

private fun sanitizeVertexConversationPart(part: JSONObject): JSONObject =
    JSONObject(part.toString()).apply {
        if (optString("text").isBlank()) {
            remove("text")
        }
        optJSONObject("functionCall")?.remove("id")
        optJSONObject("functionResponse")?.remove("id")
        optJSONObject("inlineData")?.let { inlineData ->
            if (inlineData.optString("data").isBlank() || inlineData.optString("mimeType").isBlank()) {
                remove("inlineData")
            }
        }
        optJSONObject("fileData")?.let { fileData ->
            if (fileData.optString("fileUri").isBlank()) {
                remove("fileData")
            }
        }
    }

private fun sanitizeVertexConversationParts(part: JSONObject): List<JSONObject> {
    val sanitizedPart = sanitizeVertexConversationPart(part)
    val dataKeys = VertexPartDataKeys.filter(sanitizedPart::hasMeaningfulVertexData)
    if (dataKeys.isEmpty()) return emptyList()

    val metadata = JSONObject().apply {
        VertexPartMetadataKeys.forEach { key ->
            if (sanitizedPart.has(key)) {
                put(key, deepCopyJsonValue(sanitizedPart.opt(key)))
            }
        }
    }

    return dataKeys.map { key ->
        JSONObject().apply {
            VertexPartMetadataKeys.forEach { metadataKey ->
                if (metadata.has(metadataKey)) {
                    put(metadataKey, deepCopyJsonValue(metadata.opt(metadataKey)))
                }
            }
            put(key, deepCopyJsonValue(sanitizedPart.opt(key)))
        }
    }
}

private class MutableVertexPartAccumulator {
    private val part = JSONObject()

    fun mergeFrom(incomingPart: JSONObject): String {
        if (incomingPart.has("thought")) {
            part.put("thought", incomingPart.optBoolean("thought"))
        }
        if (incomingPart.has("thoughtSignature")) {
            part.put("thoughtSignature", incomingPart.optString("thoughtSignature"))
        }

        copyOptionalField("mediaResolution", incomingPart)
        copyOptionalField("inlineData", incomingPart)
        copyOptionalField("fileData", incomingPart)
        copyOptionalField("functionResponse", incomingPart)
        copyOptionalField("executableCode", incomingPart)
        copyOptionalField("codeExecutionResult", incomingPart)
        copyOptionalField("videoMetadata", incomingPart)

        val textDelta = if (incomingPart.has("text")) {
            val incomingText = incomingPart.optString("text")
            val existingText = part.optString("text")
            if (existingText.isNotEmpty() && incomingText.startsWith(existingText)) {
                part.put("text", incomingText)
                incomingText.removePrefix(existingText)
            } else {
                part.put("text", existingText + incomingText)
                incomingText
            }
        } else {
            ""
        }

        incomingPart.optJSONObject("functionCall")?.let { incomingFunctionCall ->
            val functionCall = part.optJSONObject("functionCall") ?: JSONObject()
            if (incomingFunctionCall.has("id")) {
                functionCall.put("id", incomingFunctionCall.optString("id"))
            }
            if (incomingFunctionCall.has("name")) {
                functionCall.put("name", incomingFunctionCall.optString("name"))
            }
            if (incomingFunctionCall.has("args")) {
                functionCall.put("args", deepCopyJsonValue(incomingFunctionCall.opt("args")))
            }
            if (incomingFunctionCall.has("partialArgs")) {
                functionCall.put("partialArgs", deepCopyJsonValue(incomingFunctionCall.opt("partialArgs")))
            }
            if (incomingFunctionCall.has("willContinue")) {
                functionCall.put("willContinue", incomingFunctionCall.optBoolean("willContinue"))
            }
            part.put("functionCall", functionCall)
        }

        return textDelta
    }

    fun toJson(): JSONObject = JSONObject(part.toString())

    private fun copyOptionalField(
        key: String,
        incomingPart: JSONObject,
    ) {
        if (incomingPart.hasMeaningfulVertexData(key)) {
            part.put(key, deepCopyJsonValue(incomingPart.opt(key)))
        }
    }
}

private fun JSONObject.hasMeaningfulVertexData(key: String): Boolean = when (key) {
    "text" -> optString("text").isNotBlank()
    "inlineData" -> optJSONObject("inlineData")?.let { inlineData ->
        inlineData.optString("data").isNotBlank() && inlineData.optString("mimeType").isNotBlank()
    } == true
    "fileData" -> optJSONObject("fileData")?.optString("fileUri")?.isNotBlank() == true
    "functionCall" -> optJSONObject("functionCall")?.let { functionCall ->
        functionCall.optString("name").isNotBlank() ||
            functionCall.has("args") ||
            functionCall.has("partialArgs") ||
            functionCall.has("willContinue")
    } == true
    "functionResponse" -> optJSONObject("functionResponse")?.let { functionResponse ->
        functionResponse.optString("name").isNotBlank() || functionResponse.has("response")
    } == true
    "executableCode" -> optJSONObject("executableCode")?.length()?.let { it > 0 } == true
    "codeExecutionResult" -> optJSONObject("codeExecutionResult")?.length()?.let { it > 0 } == true
    else -> has(key)
}

private fun deepCopyJsonValue(value: Any?): Any = when (value) {
    null,
    JSONObject.NULL -> JSONObject.NULL
    is JSONObject -> JSONObject(value.toString())
    is JSONArray -> JSONArray(value.toString())
    else -> value
}

private val VertexPartDataKeys = listOf(
    "text",
    "inlineData",
    "fileData",
    "functionCall",
    "functionResponse",
    "executableCode",
    "codeExecutionResult",
)

private val VertexPartMetadataKeys = listOf(
    "thought",
    "thoughtSignature",
    "videoMetadata",
    "mediaResolution",
)

private fun generatedToolCallId(
    providerPrefix: String,
    index: Int,
): String = "$providerPrefix-tool-$index-${UUID.randomUUID()}"

private data class MutableToolCallAccumulator(
    var id: String = "",
    var name: String = "",
    val arguments: StringBuilder = StringBuilder(),
)

private data class MutableAnthropicToolUseAccumulator(
    var id: String = "",
    var name: String = "",
    val input: StringBuilder = StringBuilder(),
    var hasInputJsonDeltas: Boolean = false,
)

private data class HttpResponsePayload(
    val code: Int,
    val isSuccessful: Boolean,
    val bodyString: String,
    val contentType: String,
    val requestUrl: String,
    val retryAfterHeader: String = "",
)

private fun buildLlmRequestException(
    responsePayload: HttpResponsePayload,
    message: String,
): Throwable = LlmHttpException(
    statusCode = responsePayload.code,
    message = message,
    retryAfterMillis = parseRetryAfterMillis(responsePayload.retryAfterHeader, message),
)

private fun parseRetryAfterMillis(
    retryAfterHeader: String,
    message: String,
): Long? = parseRetryAfterHeaderMillis(retryAfterHeader) ?: parseRetryAfterMessageMillis(message)

private fun parseRetryAfterHeaderMillis(rawValue: String): Long? {
    val trimmed = rawValue.trim()
    if (trimmed.isBlank()) return null
    trimmed.toLongOrNull()?.let { seconds ->
        if (seconds >= 0L) return seconds * 1000L
    }
    trimmed.toDoubleOrNull()?.let { seconds ->
        if (seconds >= 0.0) return (seconds * 1000.0).roundToLong()
    }
    return null
}

private fun parseRetryAfterMessageMillis(message: String?): Long? {
    val match = RetryAfterMessageRegex.find(message.orEmpty()) ?: return null
    val amount = match.groupValues.getOrNull(1)?.toDoubleOrNull() ?: return null
    val unit = match.groupValues.getOrNull(2).orEmpty().lowercase()
    val multiplier = when {
        unit == "ms" || unit.startsWith("millisecond") -> 1.0
        unit == "s" || unit.startsWith("sec") || unit.startsWith("second") -> 1000.0
        unit == "m" || unit == "min" || unit.startsWith("minute") -> 60_000.0
        unit == "h" || unit == "hr" || unit.startsWith("hour") -> 3_600_000.0
        else -> return null
    }
    return (amount * multiplier).roundToLong()
}

private fun vertexChunkSignalsCompletion(chunk: JSONObject): Boolean {
    val candidates = chunk.optJSONArray("candidates")
    if (candidates != null) {
        for (index in 0 until candidates.length()) {
            val candidate = candidates.optJSONObject(index) ?: continue
            if (candidate.optString("finishReason").isNotBlank()) {
                return true
            }
        }
    }
    return chunk.has("promptFeedback")
}

private fun openAiResponsesChunkSignalsCompletion(chunk: JSONObject): Boolean =
    chunk.optString("type") == "response.completed"

private fun openAiChatChunkSignalsCompletion(chunk: JSONObject): Boolean {
    val choices = chunk.optJSONArray("choices") ?: return false
    for (index in 0 until choices.length()) {
        val choice = choices.optJSONObject(index) ?: continue
        val finishReason = choice.optString("finish_reason")
            .ifBlank { choice.optString("finishReason") }
            .trim()
        if (finishReason.isNotBlank() && !finishReason.equals("null", ignoreCase = true)) {
            return true
        }
    }
    return false
}

private fun anthropicChunkSignalsCompletion(chunk: JSONObject): Boolean =
    chunk.optString("type") == "message_stop"

private fun parseJsonValueSafe(rawValue: String): Any = runCatching {
    JSONTokener(rawValue.ifBlank { "{}" }).nextValue()
}.getOrDefault(JSONObject())

private fun parseAnthropicToolInputJson(
    rawValue: String,
    toolId: String,
    index: Int,
): JSONObject {
    val normalized = rawValue.trim().ifBlank { "{}" }
    return runCatching {
        JSONObject(normalized)
    }.getOrElse { throwable ->
        throw IOException(
            buildString {
                append("Malformed Anthropic tool_use input JSON")
                append(" index=")
                append(index)
                toolId.trim().takeIf(String::isNotBlank)?.let { id ->
                    append(" id=")
                    append(id)
                }
                append(": ")
                append(throwable.message.orEmpty().ifBlank { "invalid JSON object" })
            },
            throwable,
        )
    }
}

private fun jsonValueToStringTopLevel(value: Any?): String = when (value) {
    null -> "{}"
    JSONObject.NULL -> "null"
    is JSONObject -> value.toString()
    is JSONArray -> value.toString()
    else -> JSONObject.wrap(value)?.toString() ?: value.toString()
}

private val RetryAfterMessageRegex = Regex(
    "try again in\\s+(\\d+(?:\\.\\d+)?)\\s*(milliseconds?|ms|seconds?|secs?|s|minutes?|mins?|m|hours?|hrs?|h)",
    RegexOption.IGNORE_CASE,
)

private const val DefaultHttpConnectTimeoutMillis = 30_000L
private const val DefaultHttpReadTimeoutMillis = 90_000L
private const val DefaultHttpWriteTimeoutMillis = 30_000L
private const val DefaultHttpCallTimeoutMillis = 90_000L
private const val BaseHttpRetryDelayMillis = 250L
private const val MaxHttpRetryDelayMillis = 2_000L
private const val DefaultStreamingConnectTimeoutMillis = 30_000L
private const val DefaultStreamingWriteTimeoutMillis = 30_000L
private const val AnthropicVersion = "2023-06-01"
private const val AnyRouterCodexVersion = "0.137.0"
internal const val AnyRouterCodexOriginator = "codex_cli_rs"
private const val AnyRouterClaudeCodeVersion = "2.1.168"
private const val AnyRouterClaudeCodeAnthropicSdkVersion = "0.94.0"
internal const val OpenAiResponsesLogprobsInclude = "message.output_text.logprobs"
private val OpenAiResponseFormatTypes = setOf("text", "json_object", "json_schema")
private val DeepSeekResponseFormatTypes = setOf("text", "json_object")
private val GeminiResponseMimeTypes = setOf("text/plain", "application/json")
private val VertexErrorFinishReasons = setOf(
    "SAFETY",
    "RECITATION",
    "BLOCKLIST",
    "PROHIBITED_CONTENT",
    "SPII",
    "MALFORMED_FUNCTION_CALL",
)
private data class AnyRouterCodexRouteIdentity(
    val sessionId: String,
    val threadId: String,
    val promptCacheKey: String,
)
private data class AnyRouterClaudeRouteIdentity(
    val claudeSessionId: String,
    val deviceId: String,
    val metadataSessionId: String,
)
private fun anyRouterCodexUserAgent(): String =
    "$AnyRouterCodexOriginator/$AnyRouterCodexVersion (Android; aarch64) Lab"
private fun anyRouterClaudeCodeUserAgent(): String =
    "claude-code/$AnyRouterClaudeCodeVersion"
private fun anyRouterClaudeCodeBillingHeader(): String =
    "cc_version=$AnyRouterClaudeCodeVersion.0; cc_entrypoint=cli; cch=00000;"
private const val OpenAiResponsesItemsKey = "lab_response_items"
private const val OpenAiResponsesProviderPayloadKey = "lab_openai_responses_compaction_items"
private const val OpenAiResponsesProviderPayloadSourceKey = "lab_provider_payload_source"
private const val OpenAiResponsesProviderPayloadProviderKey = "provider"
private const val OpenAiResponsesProviderPayloadWireKey = "wire"
private const val OpenAiResponsesProviderPayloadEndpointKey = "endpoint"
private const val OpenAiResponsesProviderPayloadModelKey = "model"
