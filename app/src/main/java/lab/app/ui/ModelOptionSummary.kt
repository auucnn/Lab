package lab.app.ui

import lab.app.data.AppSettings
import lab.app.data.LabModelInterfaceRoute
import lab.app.data.LabSystemInstructionSurface
import lab.app.data.LabSystemInstructions
import lab.app.data.ProviderModelOption
import java.net.URI

internal fun ProviderModelOption.routeSummaryLabel(isChinese: Boolean): String {
    val endpoint = endpointSummaryLabel(baseUrl)
    return if (endpoint.isBlank()) {
        if (isChinese) "路由：未配置" else "Route: not set"
    } else {
        val interfaceLabel = modelInterfaceSummaryLabel(isChinese)
        val route = listOf(endpoint, interfaceLabel)
            .filter(String::isNotBlank)
            .joinToString(" · ")
        if (isChinese) "路由：$route" else "Route: $route"
    }
}

internal fun ProviderModelOption.parameterSummaryLabel(isChinese: Boolean): String {
    val labels = parameterSummaryLabels(isChinese)
    return if (labels.isEmpty()) {
        if (isChinese) "参数：按模型默认" else "Params: model defaults"
    } else {
        val prefix = if (isChinese) "参数：" else "Params: "
        prefix + labels.joinToString(" · ")
    }
}

internal fun ProviderModelOption.parameterSummaryLabels(isChinese: Boolean): List<String> = buildList {
    temperature?.let { add("temp ${it.cleanParameterValue()}") }
    topP?.let { add("top_p ${it.cleanParameterValue()}") }
    maxTokens?.let { add(if (isChinese) "输出 $it" else "max $it") }
    reasoningEffort.trim().takeIf(String::isNotEmpty)?.let { add(if (isChinese) "推理 $it" else "reasoning $it") }
    verbosity.trim().takeIf(String::isNotEmpty)?.let { add(if (isChinese) "详略 $it" else "verbosity $it") }
    topK?.let { add("top_k $it") }
    presencePenalty?.let { add("presence ${it.cleanParameterValue()}") }
    frequencyPenalty?.let { add("frequency ${it.cleanParameterValue()}") }
    seed?.let { add("seed $it") }
    if (stopSequences.isNotEmpty()) {
        add(if (isChinese) "停止词 ${stopSequences.size}" else "stops ${stopSequences.size}")
    }
    if (extraBodyJson.trim().isNotEmpty()) {
        add(if (isChinese) "扩展 JSON" else "extra JSON")
    }
    if (parameters.toolCalling) {
        add(if (toolCalling) {
            if (isChinese) "工具开" else "tools on"
        } else {
            if (isChinese) "工具关" else "tools off"
        })
    }
    if (parameters.parallelToolCalls) {
        add(if (parallelToolCalls) {
            if (isChinese) "并行工具" else "parallel tools"
        } else {
            if (isChinese) "串行工具" else "serial tools"
        })
    }
}.take(6)

private fun endpointSummaryLabel(baseUrl: String): String {
    val value = baseUrl.trim().trimEnd('/')
    if (value.isBlank()) return ""
    if (value.startsWith("codex://", ignoreCase = true)) return value
    val parsed = runCatching { URI(value) }.getOrNull()
    if (parsed?.host?.isNotBlank() == true) {
        val normalizedScheme = parsed.scheme.orEmpty().lowercase()
        val isDefaultPort = normalizedScheme == "https" && parsed.port == 443 ||
            normalizedScheme == "http" && parsed.port == 80
        val port = parsed.port
            .takeIf { it >= 0 && !isDefaultPort }
            ?.let { ":$it" }
            .orEmpty()
        val path = parsed.rawPath
            .orEmpty()
            .trimEnd('/')
            .takeIf { it.isNotBlank() && it != "/" }
            .orEmpty()
        return "${parsed.host}$port$path"
    }
    return value
        .removePrefix("https://")
        .removePrefix("http://")
        .substringAfter('@')
        .substringBefore('?')
        .substringBefore('#')
}

private fun ProviderModelOption.modelInterfaceSummaryLabel(isChinese: Boolean): String {
    val route = LabSystemInstructions.interfaceRouteFor(
        settings = AppSettings(
            provider = providerType,
            baseUrl = baseUrl.trim().ifBlank { providerType.defaultBaseUrl },
            modelId = modelId,
            openAiChatInstructionRole = openAiChatInstructionRole,
        ),
        availableModelIds = listOf(modelId),
    )
    val instructionLabel = route.systemInstructionSummaryLabel()
    return when (route.requestSurface) {
        LabSystemInstructionSurface.OpenAiResponses -> when (route.wireProtocol) {
            "anyrouter_codex_responses" -> "Codex /responses · $instructionLabel"
            else -> "Responses · $instructionLabel"
        }
        LabSystemInstructionSurface.OpenAiChatDeveloper,
        LabSystemInstructionSurface.OpenAiChat -> "Chat · $instructionLabel"
        LabSystemInstructionSurface.AnthropicMessages -> when (route.wireProtocol) {
            "anyrouter_claude_code_messages" -> "Claude Code /messages · $instructionLabel"
            else -> "Messages · $instructionLabel"
        }
        LabSystemInstructionSurface.GeminiGenerateContent -> {
            val label = if (isChinese) "生成内容" else "GenerateContent"
            "$label · $instructionLabel"
        }
        LabSystemInstructionSurface.CodexCliPrompt -> "Codex CLI · $instructionLabel"
    }
}

private fun LabModelInterfaceRoute.systemInstructionSummaryLabel(): String =
    if (systemInstructionField == systemInstructionPayloadShape) {
        systemInstructionField
    } else {
        "$systemInstructionField → $systemInstructionPayloadShape"
    }

private fun Double.cleanParameterValue(): String {
    val longValue = toLong()
    return if (this == longValue.toDouble()) longValue.toString() else toString()
}
