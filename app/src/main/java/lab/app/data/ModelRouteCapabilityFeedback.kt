package lab.app.data

import java.util.Locale

internal data class ModelRouteCapabilityFeedbackResult(
    val config: LlmProviderConfig,
    val changed: Boolean,
    val modelId: String,
    val disabledParameters: List<String> = emptyList(),
)

internal fun applyModelRouteCapabilityFeedback(
    config: LlmProviderConfig,
    routeSucceeded: Boolean,
    failureMessage: String = "",
): ModelRouteCapabilityFeedbackResult {
    val routeModelId = config.routeCapabilityModelId()
    if (routeModelId.isBlank()) {
        return ModelRouteCapabilityFeedbackResult(
            config = config,
            changed = false,
            modelId = routeModelId,
        )
    }

    val currentCapability = config.modelCapabilities.firstOrNull { capability ->
        capability.modelId == routeModelId
    }
    val currentSupport = currentCapability?.parameters
        ?: inferModelParameterSupport(config.providerType, routeModelId)

    if (routeSucceeded) {
        if (currentCapability != null) {
            return ModelRouteCapabilityFeedbackResult(
                config = config,
                changed = false,
                modelId = routeModelId,
            )
        }
        return ModelRouteCapabilityFeedbackResult(
            config = config.withRouteCapability(routeModelId, currentSupport),
            changed = true,
            modelId = routeModelId,
        )
    }

    val disabledParameters = unsupportedModelParameterNames(failureMessage)
    if (disabledParameters.isEmpty()) {
        return ModelRouteCapabilityFeedbackResult(
            config = config,
            changed = false,
            modelId = routeModelId,
        )
    }

    val updatedSupport = currentSupport.withDisabledParameters(disabledParameters.toSet())
    val changed = currentCapability == null || updatedSupport != currentSupport
    return ModelRouteCapabilityFeedbackResult(
        config = if (changed) {
            config.withRouteCapability(routeModelId, updatedSupport)
        } else {
            config
        },
        changed = changed,
        modelId = routeModelId,
        disabledParameters = disabledParameters,
    )
}

internal fun unsupportedModelParameterNames(message: String): List<String> {
    val normalizedMessage = message.normalizeRouteErrorText()
    if (normalizedMessage.isBlank() || !normalizedMessage.looksLikeUnsupportedParameterError()) {
        return emptyList()
    }
    return RouteParameterAliases.mapNotNull { parameter ->
        parameter.name.takeIf {
            parameter.matches(normalizedMessage)
        }
    }
}

private fun LlmProviderConfig.routeCapabilityModelId(): String {
    return effectiveRoutableModelId()
}

private fun LlmProviderConfig.withRouteCapability(
    modelId: String,
    support: ModelParameterSupport,
): LlmProviderConfig {
    val updatedCapability = ModelCapability(
        modelId = modelId,
        parameters = support,
    )
    val updatedCapabilities = if (modelCapabilities.any { it.modelId == modelId }) {
        modelCapabilities.map { capability ->
            if (capability.modelId == modelId) updatedCapability else capability
        }
    } else {
        modelCapabilities + updatedCapability
    }
    return copy(modelCapabilities = updatedCapabilities)
}

private fun ModelParameterSupport.withDisabledParameters(
    names: Set<String>,
): ModelParameterSupport = copy(
    temperature = temperature && "temperature" !in names,
    topP = topP && "topP" !in names,
    maxTokens = maxTokens && "maxTokens" !in names,
    reasoningEffort = reasoningEffort && "reasoningEffort" !in names,
    verbosity = verbosity && "verbosity" !in names,
    topK = topK && "topK" !in names,
    presencePenalty = presencePenalty && "presencePenalty" !in names,
    frequencyPenalty = frequencyPenalty && "frequencyPenalty" !in names,
    seed = seed && "seed" !in names,
    stopSequences = stopSequences && "stopSequences" !in names,
    toolCalling = toolCalling && "toolCalling" !in names,
    parallelToolCalls = parallelToolCalls && "parallelToolCalls" !in names,
)

private data class RouteParameterAlias(
    val name: String,
    val aliases: List<String>,
) {
    fun matches(normalizedMessage: String): Boolean =
        aliases.any { alias ->
            val normalizedAlias = alias.normalizeRouteErrorText()
            if (name == "toolCalling" && normalizedAlias == "tools") {
                normalizedMessage.containsStandaloneRouteToken(
                    token = normalizedAlias,
                    excludedPreviousTokens = setOf("parallel"),
                )
            } else {
                normalizedMessage.containsRoutePhrase(normalizedAlias)
            }
        }
}

private val RouteParameterAliases = listOf(
    RouteParameterAlias("temperature", listOf("temperature", "temp")),
    RouteParameterAlias("topP", listOf("top_p", "top p", "topp")),
    RouteParameterAlias("maxTokens", listOf("max_tokens", "max tokens", "max_completion_tokens", "max_output_tokens", "maxOutputTokens")),
    RouteParameterAlias("reasoningEffort", listOf("reasoning_effort", "reasoning effort", "reasoning.effort", "effort", "thinking")),
    RouteParameterAlias("verbosity", listOf("verbosity", "text.verbosity", "text_verbosity")),
    RouteParameterAlias("topK", listOf("top_k", "top k", "topK")),
    RouteParameterAlias("presencePenalty", listOf("presence_penalty", "presence penalty", "presencePenalty")),
    RouteParameterAlias("frequencyPenalty", listOf("frequency_penalty", "frequency penalty", "frequencyPenalty")),
    RouteParameterAlias("seed", listOf("seed")),
    RouteParameterAlias("stopSequences", listOf("stop_sequences", "stop sequence", "stopSequences", "stop parameter")),
    RouteParameterAlias("toolCalling", listOf("tools", "tool_choice", "tool choice", "tool_calling", "function_calling", "function calling")),
    RouteParameterAlias("parallelToolCalls", listOf("parallel_tool_calls", "parallel tool calls", "parallel tools")),
)

private fun String.normalizeRouteErrorText(): String = trim()
    .replace(Regex("([a-z0-9])([A-Z])"), "$1_$2")
    .replace(Regex("[^A-Za-z0-9]+"), "_")
    .trim('_')
    .lowercase(Locale.US)

private fun String.containsRoutePhrase(normalizedPhrase: String): Boolean {
    if (normalizedPhrase.isBlank()) return false
    return this == normalizedPhrase ||
        startsWith("${normalizedPhrase}_") ||
        endsWith("_$normalizedPhrase") ||
        contains("_${normalizedPhrase}_")
}

private fun String.containsStandaloneRouteToken(
    token: String,
    excludedPreviousTokens: Set<String> = emptySet(),
): Boolean {
    if (token.isBlank()) return false
    val tokens = split('_').filter(String::isNotBlank)
    return tokens.withIndex().any { (index, value) ->
        value == token && tokens.getOrNull(index - 1) !in excludedPreviousTokens
    }
}

private fun String.looksLikeUnsupportedParameterError(): Boolean = listOf(
    "unsupported",
    "not_supported",
    "does_not_support",
    "unrecognized",
    "unknown_parameter",
    "invalid_parameter",
    "invalid_request",
    "extra_forbidden",
    "not_allowed",
    "forbidden",
    "cannot_use",
    "not_compatible",
).any(::contains)
