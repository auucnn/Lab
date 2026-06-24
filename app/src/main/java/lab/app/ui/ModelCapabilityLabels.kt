package lab.app.ui

import lab.app.data.ModelParameterSupport

internal fun ModelParameterSupport.parameterPillLabels(
    fallback: String = "No optional parameters",
    isChinese: Boolean = false,
): List<String> = buildList {
    if (temperature) add(if (isChinese) "温度" else "Temperature")
    if (topP) add(if (isChinese) "Top P" else "Top P")
    if (maxTokens) add(if (isChinese) "最大输出" else "Max tokens")
    if (reasoningEffort) add(if (isChinese) "推理强度" else "Reasoning effort")
    if (verbosity) add(if (isChinese) "详略" else "Verbosity")
    if (topK) add(if (isChinese) "Top K" else "Top K")
    if (presencePenalty) add(if (isChinese) "存在惩罚" else "Presence penalty")
    if (frequencyPenalty) add(if (isChinese) "频率惩罚" else "Frequency penalty")
    if (seed) add(if (isChinese) "随机种子" else "Seed")
    if (stopSequences) add(if (isChinese) "停止序列" else "Stop sequences")
    if (toolCalling) add(if (isChinese) "工具调用" else "Tool calling")
    if (parallelToolCalls) add(if (isChinese) "并行工具" else "Parallel tool calls")
}.ifEmpty {
    listOf(
        if (isChinese && fallback == "No optional parameters") {
            "无可选参数"
        } else {
            fallback
        }
    )
}

internal fun ModelParameterSupport.modelCapabilityPillLabels(
    isChinese: Boolean,
): List<String> = buildList {
    if (toolCalling) add(if (isChinese) "工具" else "Tools")
    if (reasoningEffort) add(if (isChinese) "推理" else "Reasoning")
    if (verbosity) add(if (isChinese) "详略" else "Verbosity")
    val count = visualParameterCount()
    if (count > 0) {
        add(if (isChinese) "${count}项参数" else "$count params")
    }
}

internal fun ModelParameterSupport.visualParameterCount(): Int = supportedParameterNames()
    .count { name ->
        name != "Tool calling" &&
            name != "Parallel tool calls" &&
            name != "Reasoning effort" &&
            name != "Verbosity"
    }
