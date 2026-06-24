package lab.app.data

import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

internal val LlmReconnectDelayScheduleMillis = listOf(5_000L, 10_000L, 12_000L, 15_000L, 20_000L)
internal val TextSkillResourceExtensions = setOf(
    "md",
    "markdown",
    "txt",
    "json",
    "yaml",
    "yml",
    "toml",
    "xml",
    "html",
    "css",
    "csv",
    "tsv",
    "py",
    "sh",
    "js",
    "ts",
    "kt",
    "java",
    "rs",
    "rb",
    "pl",
    "ps1",
)

internal class LlmInactivityTimeoutException(
    timeoutMillis: Long,
) : java.io.IOException(
    "LLM inactivity timeout after ${timeoutMillis / 1000} seconds without any response activity."
)

internal class LlmInactivityTimeoutCancellationException(
    message: String,
) : CancellationException(message)
internal data class IndexedToolCall(
    val toolCall: ChatCompletionToolCall,
    val id: String,
)

internal data class BatchToolCall(
    val toolName: String,
    val argumentsJson: String,
)

internal data class RunToolBatchParseResult(
    val calls: List<BatchToolCall> = emptyList(),
    val errorMessage: String = "",
)

internal data class ExecutedToolCallResult(
    val id: String,
    val name: String,
    val argumentsJson: String,
    val rawOutput: String,
    val visibleOutput: String,
)

internal class ParallelToolCallsUnsupportedRestart : RuntimeException()

data class AgentToolEvent(
    val id: String,
    val name: String,
    val argumentsJson: String,
    val outputJson: String? = null,
)

data class StreamingStatus(
    val text: String,
    val detail: String = "",
)

internal fun malformedToolArgumentsOutput(
    toolName: String,
    argumentsJson: String,
): String? {
    val normalizedArguments = argumentsJson.trim().ifBlank { "{}" }
    val parsed = runCatching { JSONObject(normalizedArguments) }.getOrNull()
    if (parsed != null) return null
    return JSONObject().apply {
        put("ok", false)
        put("error", "malformed_tool_arguments")
        put(
            "errmsg",
            "Tool '${toolName.trim().ifBlank { "unknown" }}' arguments must be a valid JSON object.",
        )
    }.toString()
}

internal fun parseRunToolBatchCalls(calls: JSONArray?): RunToolBatchParseResult {
    if (calls == null) {
        return RunToolBatchParseResult(errorMessage = "calls must be an array of tool calls.")
    }
    val parsedCalls = mutableListOf<BatchToolCall>()
    for (index in 0 until calls.length()) {
        val call = calls.optJSONObject(index)
            ?: return RunToolBatchParseResult(errorMessage = "calls[$index] must be an object.")
        val toolName = call.optString("tool_name").trim().ifBlank {
            call.optString("toolName").trim()
        }
        if (toolName.isBlank()) {
            return RunToolBatchParseResult(errorMessage = "calls[$index].tool_name is required.")
        }
        val argumentsJson = normalizedRunToolBatchArguments(call, index)
            .getOrElse { throwable ->
                return RunToolBatchParseResult(
                    errorMessage = throwable.message.orEmpty()
                        .ifBlank { "calls[$index].arguments_json must be a valid JSON object." },
                )
            }
        parsedCalls += BatchToolCall(
            toolName = toolName,
            argumentsJson = argumentsJson,
        )
    }
    return RunToolBatchParseResult(calls = parsedCalls)
}

private fun normalizedRunToolBatchArguments(
    call: JSONObject,
    index: Int,
): Result<String> = runCatching {
    val argumentsJson = call.optString("arguments_json").trim().ifBlank {
        call.optString("argumentsJson").trim()
    }
    if (argumentsJson.isNotBlank()) {
        return@runCatching normalizeJsonObjectString(
            rawValue = argumentsJson,
            fieldName = "calls[$index].arguments_json",
        )
    }

    when (val rawArguments = call.opt("arguments")) {
        null,
        JSONObject.NULL -> "{}"
        is JSONObject -> rawArguments.toString()
        is String -> normalizeJsonObjectString(
            rawValue = rawArguments.ifBlank { "{}" },
            fieldName = "calls[$index].arguments",
        )
        else -> throw IllegalArgumentException("calls[$index].arguments must be a JSON object or JSON object string.")
    }
}

private fun normalizeJsonObjectString(
    rawValue: String,
    fieldName: String,
): String {
    val normalized = rawValue.trim().ifBlank { "{}" }
    val parsed = runCatching { JSONObject(normalized) }.getOrElse { throwable ->
        throw IllegalArgumentException("$fieldName must be a valid JSON object: ${throwable.message.orEmpty()}")
    }
    return parsed.toString()
}

internal val LlmProvider.supportsParallelToolCallParameter: Boolean
    get() = this == LlmProvider.OpenAiResponses ||
        this == LlmProvider.OpenAiCompatible ||
        this == LlmProvider.GrokChat ||
        this == LlmProvider.AnyRouter

internal fun AppSettings.supportsNativeParallelToolCallsForActiveModel(): Boolean {
    if (basicFunctionCallingCompatibilityMode || !supportsParallelToolCalls()) return false
    return parameterSupportForActiveModel().parallelToolCalls
}

internal fun shouldReconnectLlmRequest(throwable: Throwable): Boolean {
    var current: Throwable? = throwable
    while (current != null) {
        when (current) {
            is LlmHttpException -> return current.isRetryable()
            is java.io.IOException -> return true
        }
        val message = current.message.orEmpty().lowercase()
        if (
            "timeout" in message ||
            "timed out" in message ||
            "connection reset" in message ||
            "unexpected end of stream" in message ||
            "stream was reset" in message ||
            "failed to connect" in message ||
            "network is unreachable" in message ||
            "broken pipe" in message ||
            "stream disconnected before completion" in message ||
            "stream closed before response.completed" in message ||
            "temporarily unavailable" in message ||
            "try again" in message ||
            "too many requests" in message ||
            "internal server error" in message ||
            "bad gateway" in message ||
            "gateway timeout" in message ||
            "service unavailable" in message ||
            "resource exhausted" in message ||
            "server overloaded" in message
        ) {
            return true
        }
        current = current.cause
    }
    return false
}

internal fun isParallelToolCallsUnsupportedFailure(throwable: Throwable): Boolean {
    var current: Throwable? = throwable
    while (current != null) {
        val message = current.message.orEmpty()
        val lowerMessage = message.lowercase()
        val normalizedMessage = message.normalizedParameterErrorText()
        if (
            (
                "parallel_tool_calls" in normalizedMessage ||
                    "parallel_tool" in normalizedMessage ||
                    "parallel tool" in lowerMessage
                ) &&
            (
                "unsupported" in normalizedMessage ||
                    "not_supported" in normalizedMessage ||
                    "unrecognized" in normalizedMessage ||
                    "unknown" in normalizedMessage ||
                    "invalid" in normalizedMessage ||
                    "extra" in normalizedMessage ||
                    "forbidden" in normalizedMessage ||
                    "not_allowed" in normalizedMessage
                )
        ) {
            return true
        }
        current = current.cause
    }
    return false
}

private fun String.normalizedParameterErrorText(): String = trim()
    .replace(Regex("([a-z0-9])([A-Z])"), "$1_$2")
    .replace(Regex("[^A-Za-z0-9]+"), "_")
    .trim('_')
    .lowercase()

internal fun buildStrictToolParameters(
    properties: JSONObject,
    required: List<String>,
): JSONObject {
    val requiredSet = required.toSet()
    val normalizedProperties = JSONObject()
    val normalizedRequired = JSONArray()
    val iterator = properties.keys()

    while (iterator.hasNext()) {
        val propertyName = iterator.next()
        normalizedRequired.put(propertyName)
        val propertySchema = JSONObject(properties.getJSONObject(propertyName).toString())
        normalizedProperties.put(
            propertyName,
            if (propertyName in requiredSet) {
                propertySchema
            } else {
                makeSchemaNullable(propertySchema)
            },
        )
    }

    return JSONObject().apply {
        put("type", "object")
        put("properties", normalizedProperties)
        put("required", normalizedRequired)
        put("additionalProperties", false)
    }
}

private fun makeSchemaNullable(schema: JSONObject): JSONObject =
    JSONObject(schema.toString()).apply {
        when (val typeValue = opt("type")) {
            is String -> {
                if (typeValue != "null") {
                    put("type", JSONArray().put(typeValue).put("null"))
                }
            }

            is JSONArray -> {
                var hasNull = false
                for (index in 0 until typeValue.length()) {
                    if (typeValue.optString(index) == "null") {
                        hasNull = true
                        break
                    }
                }
                if (!hasNull) {
                    typeValue.put("null")
                }
                put("type", typeValue)
            }
        }
    }

internal fun resolveReconnectDelayMillis(
    throwable: Throwable,
    reconnectFailureIndex: Int,
): Long = preferredRetryDelayMillis(throwable)
    ?.coerceAtLeast(0L)
    ?: LlmReconnectDelayScheduleMillis[
        reconnectFailureIndex.coerceIn(0, LlmReconnectDelayScheduleMillis.lastIndex)
    ]
