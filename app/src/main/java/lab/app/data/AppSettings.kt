package lab.app.data

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.util.Locale
import java.util.UUID

enum class LlmProvider(
    val storageValue: String,
    val displayName: String,
    val defaultBaseUrl: String,
    val defaultModelId: String,
) {
    OpenAiResponses(
        storageValue = "openai_responses",
        displayName = "OpenAI (Responses)",
        defaultBaseUrl = "https://api.openai.com/v1",
        defaultModelId = "gpt-5.4",
    ),
    OpenAiCompatible(
        storageValue = "openai_compatible",
        displayName = "OpenAI (Chat Completions)",
        defaultBaseUrl = "https://api.openai.com/v1",
        defaultModelId = "gpt-5.4",
    ),
    VertexExpress(
        storageValue = "vertex_express",
        displayName = "Gemini (GenerateContent)",
        defaultBaseUrl = "https://generativelanguage.googleapis.com/v1beta",
        defaultModelId = "gemini-2.5-flash",
    ),
    AnthropicMessages(
        storageValue = "anthropic_messages",
        displayName = "Anthropic Messages API",
        defaultBaseUrl = "https://api.anthropic.com/v1",
        defaultModelId = "claude-sonnet-4-5",
    ),
    GrokChat(
        storageValue = "grok",
        displayName = "Grok (xAI Chat)",
        defaultBaseUrl = "https://api.x.ai/v1",
        defaultModelId = "grok-4",
    ),
    DeepSeekChat(
        storageValue = "deepseek",
        displayName = "DeepSeek API",
        defaultBaseUrl = "https://api.deepseek.com",
        defaultModelId = "deepseek-v4-pro",
    ),
    AnyRouter(
        storageValue = "anyrouter",
        displayName = "AnyRouter (Codex/Claude)",
        defaultBaseUrl = "https://anyrouter.top/v1",
        defaultModelId = "gpt-5.5",
    ),
    CodexCli(
        storageValue = "codex_cli",
        displayName = "Codex CLI (native)",
        defaultBaseUrl = "codex://exec",
        defaultModelId = "gpt-5.5",
    );

    companion object {
        fun fromStorage(value: String?): LlmProvider =
            entries.firstOrNull { it.storageValue == value } ?: OpenAiCompatible
    }
}

fun defaultModelIdsForProvider(provider: LlmProvider): List<String> = when (provider) {
    LlmProvider.AnyRouter -> listOf("gpt-5.5", "claude-opus-4-8")
    LlmProvider.DeepSeekChat -> listOf("deepseek-v4-pro", "deepseek-v4-flash", "deepseek-reasoner", "deepseek-chat")
    else -> listOf(provider.defaultModelId)
}

enum class OpenAiChatInstructionRole(
    val storageValue: String,
    val displayName: String,
) {
    Auto(
        storageValue = "auto",
        displayName = "Auto",
    ),
    System(
        storageValue = "system",
        displayName = "System",
    ),
    Developer(
        storageValue = "developer",
        displayName = "Developer",
    );

    companion object {
        fun fromStorage(value: String?): OpenAiChatInstructionRole =
            entries.firstOrNull { it.storageValue == value } ?: Auto
    }
}

enum class AgentModeAuthorizationMethod(
    val storageValue: String,
    val displayName: String,
) {
    Root(
        storageValue = "root",
        displayName = "Root",
    ),
    Shizuku(
        storageValue = "shizuku",
        displayName = "Shizuku",
    );

    companion object {
        fun fromStorage(
            value: String?,
            defaultValue: AgentModeAuthorizationMethod = Shizuku,
        ): AgentModeAuthorizationMethod =
            entries.firstOrNull { it.storageValue == value } ?: defaultValue
    }
}

enum class AppLanguage(
    val storageValue: String,
    val languageTag: String,
) {
    English(
        storageValue = "en",
        languageTag = "en",
    ),
    SimplifiedChinese(
        storageValue = "zh-CN",
        languageTag = "zh-CN",
    );

    companion object {
        fun fromStorage(
            value: String?,
            defaultValue: AppLanguage = defaultAppLanguage(),
        ): AppLanguage = entries.firstOrNull { it.storageValue == value } ?: defaultValue
    }
}

enum class AppThemeMode(
    val storageValue: String,
) {
    System("system"),
    Light("light"),
    Dark("dark");

    companion object {
        fun fromStorage(value: String?): AppThemeMode =
            entries.firstOrNull { it.storageValue == value } ?: System
    }
}

enum class AgentWorkspaceMode(
    val storageValue: String,
    val displayName: String,
) {
    Shared(
        storageValue = "shared",
        displayName = "Single Workspace",
    ),
    PerSession(
        storageValue = "per_session",
        displayName = "Independent Workspaces",
    );

    companion object {
        fun fromStorage(value: String?): AgentWorkspaceMode =
            entries.firstOrNull { it.storageValue == value } ?: Shared
    }
}

data class AppSettings(
    val provider: LlmProvider = LlmProvider.OpenAiCompatible,
    val apiKey: String = "",
    val baseUrl: String = LlmProvider.OpenAiCompatible.defaultBaseUrl,
    val modelId: String = LlmProvider.OpenAiCompatible.defaultModelId,
    val customHeaders: List<LlmCustomHeader> = emptyList(),
    val systemPrompt: String = DefaultSystemPrompt,
    val tavilyApiKey: String = "",
    val tavilyBaseUrl: String = DefaultTavilyBaseUrl,
    val llmInactivityReconnectTimeoutSeconds: Int = DefaultLlmInactivityReconnectTimeoutSeconds,
    val keepTasksRunningInBackground: Boolean = true,
    val notifyOnTaskCompletion: Boolean = true,
    val agentWorkspaceMode: AgentWorkspaceMode = AgentWorkspaceMode.Shared,
    val termuxSetupCompleted: Boolean = false,
    val termuxSetupNoticeDismissed: Boolean = false,
    val termuxEnvironmentVariables: List<TermuxEnvironmentVariable> = emptyList(),
    val agentModeAuthorizationEnabled: Boolean = true,
    val agentModeAuthorizationMethod: AgentModeAuthorizationMethod = AgentModeAuthorizationMethod.Shizuku,
    val language: AppLanguage = defaultAppLanguage(),
    val themeMode: AppThemeMode = AppThemeMode.System,
    val defaultChatModelKey: String = "",
    val defaultTitleModelKey: String = "",
    val defaultNamingModelKey: String = "",
    val defaultCompactingModelKey: String = "",
    val unsupportedParallelToolCallProviderKeys: List<String> = emptyList(),
    val basicFunctionCallingCompatibilityMode: Boolean = false,
    val openAiChatInstructionRole: OpenAiChatInstructionRole = OpenAiChatInstructionRole.Auto,

    val temperature: Double? = null,
    val topP: Double? = null,
    val maxTokens: Int? = null,
    val reasoningEffort: String = DefaultReasoningEffort,
    val verbosity: String = DefaultVerbosity,
    val topK: Int? = null,
    val presencePenalty: Double? = null,
    val frequencyPenalty: Double? = null,
    val seed: Int? = null,
    val stopSequences: List<String> = emptyList(),
    val extraBodyJson: String = "",
    val modelParameterSupport: ModelParameterSupport? = null,
    val modelParameterSupportModelId: String = "",

    val onboardingSeenVersion: Int = 0,
    val onboardingCompletedVersion: Int = 0,
    val privacyPolicyAccepted: Boolean = false,
    val lastUpdateCheckAtMillis: Long = 0L,
)

data class LlmCustomHeader(
    val name: String,
    val value: String,
)

data class TermuxEnvironmentVariable(
    val name: String,
    val value: String,
)

const val CurrentOnboardingVersion = 2
const val DefaultSystemPrompt = ""
const val DefaultLlmInactivityReconnectTimeoutSeconds = 3600
const val DefaultReasoningEffort = "xhigh"
const val DefaultVerbosity = "high"
const val DefaultLlmAnthropicMaxTokens = 4096
const val MinLlmMaxTokens = 1
const val MaxLlmMaxTokens = 1_048_576
const val MaxLlmDeepSeekMaxTokens = 393_216
const val MinLlmTopK = 1
const val MaxLlmTopK = 1_000
const val MinLlmTemperature = 0.0
const val MaxLlmTemperature = 2.0
const val MaxLlmAnthropicTemperature = 1.0
const val MinLlmTopP = 0.0
const val MaxLlmTopP = 1.0
const val MinLlmPenalty = -2.0
const val MaxLlmPenalty = 2.0
const val MaxLlmStopSequences = 4
const val MaxLlmDeepSeekStopSequences = 16
const val MaxLlmStopSequenceChars = 1_024
const val LlmMaxTokensRangeLabel = "1-1048576"
const val LlmDeepSeekMaxTokensRangeLabel = "1-393216"
const val LlmTopKRangeLabel = "1-1000"
const val LlmTemperatureRangeLabel = "0-2"
const val LlmTopPRangeLabel = "0-1"
const val LlmPenaltyRangeLabel = "-2 to 2"
const val LlmStopSequencesRangeLabel = "up to 4"
const val LlmDeepSeekStopSequencesRangeLabel = "up to 16"
private const val MinLlmInactivityReconnectTimeoutSeconds = 30
private const val MaxLlmInactivityReconnectTimeoutSeconds = 3600
const val OnboardingStarterPrompt = "Hi"
const val LabWebsiteUrl = "https://lab.app"
const val LabPrivacyPolicyUrl = LabWebsiteUrl

fun defaultAppLanguage(
    locale: Locale = Locale.getDefault(),
): AppLanguage = if (locale.language.equals("zh", ignoreCase = true)) {
    AppLanguage.SimplifiedChinese
} else {
    AppLanguage.English
}

fun normalizeLlmInactivityReconnectTimeoutSeconds(
    value: Int?,
): Int = when (value) {
    null -> DefaultLlmInactivityReconnectTimeoutSeconds
    else -> value.coerceIn(
        MinLlmInactivityReconnectTimeoutSeconds,
        MaxLlmInactivityReconnectTimeoutSeconds,
    )
}

fun normalizeTavilyBaseUrl(value: String): String =
    value.trim().ifBlank { DefaultTavilyBaseUrl }

fun normalizeLlmMaxTokens(value: Int?): Int? = value
    ?.coerceIn(MinLlmMaxTokens, MaxLlmMaxTokens)

fun normalizeLlmMaxTokensForModel(
    provider: LlmProvider,
    modelId: String,
    value: Int?,
): Int? = value
    ?.coerceIn(MinLlmMaxTokens, maxLlmMaxTokensForModel(provider, modelId))

fun maxLlmMaxTokensForModel(
    provider: LlmProvider,
    @Suppress("UNUSED_PARAMETER") modelId: String,
): Int = when (provider) {
    LlmProvider.DeepSeekChat -> MaxLlmDeepSeekMaxTokens
    else -> MaxLlmMaxTokens
}

fun llmMaxTokensRangeLabelForModel(
    provider: LlmProvider,
    modelId: String,
): String = if (maxLlmMaxTokensForModel(provider, modelId) == MaxLlmDeepSeekMaxTokens) {
    LlmDeepSeekMaxTokensRangeLabel
} else {
    LlmMaxTokensRangeLabel
}

fun normalizeLlmTopK(value: Int?): Int? = value
    ?.coerceIn(MinLlmTopK, MaxLlmTopK)

fun normalizeLlmTemperature(
    value: Double?,
    maxTemperature: Double = MaxLlmTemperature,
): Double? = value
    ?.takeIf { it.isFinite() }
    ?.coerceIn(MinLlmTemperature, maxTemperature.coerceAtLeast(MinLlmTemperature))

fun normalizeLlmTemperatureForModel(
    provider: LlmProvider,
    modelId: String,
    value: Double?,
): Double? = normalizeLlmTemperature(
    value = value,
    maxTemperature = maxLlmTemperatureForModel(provider, modelId),
)

fun maxLlmTemperatureForModel(
    provider: LlmProvider,
    modelId: String,
): Double {
    val normalizedModelId = if (provider == LlmProvider.AnyRouter) {
        canonicalAnyRouterModelId(modelId).lowercase(Locale.US)
    } else {
        modelId.lowercase(Locale.US)
    }
    return when {
        provider == LlmProvider.AnthropicMessages -> MaxLlmAnthropicTemperature
        provider == LlmProvider.AnyRouter && isAnyRouterClaudeModel(normalizedModelId) -> MaxLlmAnthropicTemperature
        else -> MaxLlmTemperature
    }
}

fun normalizeLlmTopP(value: Double?): Double? = value
    ?.takeIf { it.isFinite() }
    ?.coerceIn(MinLlmTopP, MaxLlmTopP)

fun normalizeLlmPenalty(value: Double?): Double? = value
    ?.takeIf { it.isFinite() }
    ?.coerceIn(MinLlmPenalty, MaxLlmPenalty)

fun normalizeLlmStopSequences(
    values: List<String>,
    maxSequences: Int = MaxLlmStopSequences,
): List<String> = normalizeStringList(
    values.map { value -> value.take(MaxLlmStopSequenceChars) }
).take(maxSequences.coerceAtLeast(0))

fun maxLlmStopSequencesForModel(
    provider: LlmProvider,
    @Suppress("UNUSED_PARAMETER") modelId: String,
): Int = when (provider) {
    LlmProvider.DeepSeekChat -> MaxLlmDeepSeekStopSequences
    else -> MaxLlmStopSequences
}

fun normalizeLlmStopSequencesForModel(
    provider: LlmProvider,
    modelId: String,
    values: List<String>,
): List<String> = normalizeLlmStopSequences(
    values = values,
    maxSequences = maxLlmStopSequencesForModel(provider, modelId),
)

fun llmStopSequencesRangeLabelForModel(
    provider: LlmProvider,
    modelId: String,
): String = if (maxLlmStopSequencesForModel(provider, modelId) == MaxLlmDeepSeekStopSequences) {
    LlmDeepSeekStopSequencesRangeLabel
} else {
    LlmStopSequencesRangeLabel
}

fun AppSettings.shouldLaunchOnboarding(
    onboardingVersion: Int = CurrentOnboardingVersion,
): Boolean = onboardingCompletedVersion < onboardingVersion

fun AppSettings.isOnboardingComplete(
    onboardingVersion: Int = CurrentOnboardingVersion,
): Boolean = onboardingCompletedVersion >= onboardingVersion

fun AppSettings.parallelToolCallSupportKey(): String {
    val normalizedBaseUrl = runCatching {
        val uri = URI(baseUrl.trim())
        val scheme = uri.scheme?.lowercase(Locale.US).orEmpty()
        val host = uri.host?.lowercase(Locale.US).orEmpty()
        val port = if (uri.port >= 0) ":${uri.port}" else ""
        val path = uri.path.orEmpty().trimEnd('/')
        "$scheme://$host$port$path"
    }.getOrDefault(baseUrl.trim().trimEnd('/').lowercase(Locale.US))
    return listOf(
        provider.storageValue,
        normalizedBaseUrl,
        modelId.trim().lowercase(Locale.US),
    ).joinToString("|")
}

fun AppSettings.supportsParallelToolCalls(): Boolean =
    !basicFunctionCallingCompatibilityMode &&
        parallelToolCallSupportKey() !in unsupportedParallelToolCallProviderKeys

fun AppSettings.parameterSupportForActiveModel(): ModelParameterSupport =
    effectiveModelParameterSupport(
        if (provider == LlmProvider.AnyRouter) {
            latestAnyRouterRoutableModelId(modelId)
        } else {
            modelId
        }
    )

fun AppSettings.effectiveModelParameterSupport(modelId: String): ModelParameterSupport {
    val supportModelId = if (provider == LlmProvider.AnyRouter) {
        latestAnyRouterRoutableModelId(modelId)
    } else {
        modelId.trim()
    }
    val cachedSupportModelId = modelParameterSupportModelId
        .trim()
        .takeIf(String::isNotBlank)
        ?.let { candidate ->
            if (provider == LlmProvider.AnyRouter) {
                latestAnyRouterRoutableModelId(candidate)
            } else {
                candidate
            }
        }
    return modelParameterSupport
        ?.takeIf { cachedSupportModelId == null || cachedSupportModelId == supportModelId }
        ?: inferModelParameterSupport(provider, supportModelId)
}

fun isProviderSetupValid(
    provider: LlmProvider,
    apiKey: String,
    baseUrl: String,
    modelId: String,
): Boolean {
    if (baseUrl.trim().isEmpty() || modelId.trim().isEmpty()) return false
    if (provider != LlmProvider.CodexCli && !isEncryptedOrLocalModelTransport(baseUrl)) return false
    if (provider.requiresApiKey(baseUrl) && apiKey.trim().isEmpty()) return false
    return true
}

val LlmProvider.requiresApiKey: Boolean
    get() = this == LlmProvider.VertexExpress ||
        this == LlmProvider.AnthropicMessages ||
        this == LlmProvider.GrokChat ||
        this == LlmProvider.DeepSeekChat ||
        this == LlmProvider.AnyRouter

fun LlmProvider.requiresApiKey(baseUrl: String): Boolean =
    requiresApiKey || usesOfficialOpenAiEndpoint(this, baseUrl)

fun usesOfficialOpenAiEndpoint(
    provider: LlmProvider,
    baseUrl: String,
): Boolean {
    if (provider != LlmProvider.OpenAiResponses && provider != LlmProvider.OpenAiCompatible) return false
    val host = runCatching {
        URI(baseUrl.trim()).host.orEmpty().lowercase(Locale.US)
    }.getOrDefault("")
    return host == "api.openai.com"
}

fun usesOfficialGeminiEndpoint(
    provider: LlmProvider,
    baseUrl: String,
): Boolean {
    if (provider != LlmProvider.VertexExpress) return false
    val uri = runCatching { URI(baseUrl.trim()) }.getOrNull()
    val host = uri?.host.orEmpty().lowercase(Locale.US)
    val path = uri?.path.orEmpty().trimEnd('/')
    return host == "generativelanguage.googleapis.com" ||
        host.endsWith(".generativelanguage.googleapis.com") ||
        path.endsWith("/v1beta")
}

fun usesOfficialVertexEndpoint(
    provider: LlmProvider,
    baseUrl: String,
): Boolean {
    if (provider != LlmProvider.VertexExpress) return false
    val host = runCatching {
        URI(baseUrl.trim()).host.orEmpty().lowercase(Locale.US)
    }.getOrDefault("")
    return host == "aiplatform.googleapis.com" ||
        host.endsWith("-aiplatform.googleapis.com")
}

fun usesOfficialGeminiOrVertexEndpoint(
    provider: LlmProvider,
    baseUrl: String,
): Boolean = usesOfficialGeminiEndpoint(provider, baseUrl) ||
    usesOfficialVertexEndpoint(provider, baseUrl)

fun shouldMarkOnboardingCompleted(
    settings: AppSettings,
    isSuccessfulAssistantReply: Boolean,
): Boolean = isSuccessfulAssistantReply && !settings.isOnboardingComplete()

fun shouldRevealFollowUpTourCard(
    isAwaitingFollowUpTour: Boolean,
    isSuccessfulAssistantReply: Boolean,
): Boolean = isAwaitingFollowUpTour && isSuccessfulAssistantReply

// ──────────────────────────────────────────────────────────────────────────────
// Multi-Provider Configuration
// ──────────────────────────────────────────────────────────────────────────────


data class ModelParameterSupport(
    val temperature: Boolean = true,
    val topP: Boolean = true,
    val maxTokens: Boolean = true,
    val reasoningEffort: Boolean = true,
    val verbosity: Boolean = false,
    val topK: Boolean = false,
    val presencePenalty: Boolean = false,
    val frequencyPenalty: Boolean = false,
    val seed: Boolean = false,
    val stopSequences: Boolean = false,
    val toolCalling: Boolean = true,
    val parallelToolCalls: Boolean = true,
) {
    fun supportedParameterNames(): List<String> = buildList {
        if (temperature) add("Temperature")
        if (topP) add("Top P")
        if (maxTokens) add("Max tokens")
        if (reasoningEffort) add("Reasoning effort")
        if (verbosity) add("Verbosity")
        if (topK) add("Top K")
        if (presencePenalty) add("Presence penalty")
        if (frequencyPenalty) add("Frequency penalty")
        if (seed) add("Seed")
        if (stopSequences) add("Stop sequences")
        if (toolCalling) add("Tool calling")
        if (parallelToolCalls) add("Parallel tool calls")
    }
}

data class ModelCapability(
    val modelId: String,
    val parameters: ModelParameterSupport
)

fun reasoningEffortOptionsForProvider(provider: LlmProvider): List<String> =
    when (provider) {
        LlmProvider.CodexCli,
        LlmProvider.AnyRouter -> listOf("", "low", "medium", "high", "xhigh")
        LlmProvider.AnthropicMessages -> listOf("", "low", "medium", "high", "xhigh", "max")
        LlmProvider.DeepSeekChat -> listOf("", "high", "max")
        else -> listOf("", "none", "minimal", "low", "medium", "high", "xhigh")
    }

fun reasoningEffortOptionsForModel(
    provider: LlmProvider,
    modelId: String,
): List<String> {
    val normalizedModelId = if (provider == LlmProvider.AnyRouter) {
        canonicalAnyRouterModelId(modelId).lowercase(Locale.US)
    } else {
        modelId.lowercase(Locale.US)
    }
    return when {
        provider == LlmProvider.AnyRouter && isAnyRouterCodexModel(normalizedModelId) ->
            listOf("", "none", "minimal", "low", "medium", "high", "xhigh")

        provider == LlmProvider.AnyRouter && supportsAnyRouterClaudeEffort(normalizedModelId) ->
            anyRouterClaudeEffortOptions(normalizedModelId)

        provider == LlmProvider.AnthropicMessages && supportsAnthropicMessagesEffort(normalizedModelId) ->
            anthropicMessagesEffortOptions(normalizedModelId)

        provider == LlmProvider.DeepSeekChat && supportsDeepSeekThinking(normalizedModelId) ->
            listOf("", "high", "max")

        provider == LlmProvider.OpenAiResponses || provider == LlmProvider.OpenAiCompatible ->
            openAiReasoningEffortOptionsForModel(normalizedModelId)

        else -> reasoningEffortOptionsForProvider(provider)
    }
}

fun normalizeReasoningEffortForModel(
    provider: LlmProvider,
    modelId: String,
    requestedEffort: String,
): String {
    val normalizedRequest = requestedEffort.trim().lowercase(Locale.US)
    if (normalizedRequest.isBlank()) return ""
    if (provider == LlmProvider.DeepSeekChat) {
        return when (normalizedRequest) {
            "high", "low", "medium" -> "high"
            "max", "xhigh" -> "max"
            else -> ""
        }
    }
    val allowed = reasoningEffortOptionsForModel(provider, modelId)
        .map { it.lowercase(Locale.US) }
        .filter(String::isNotBlank)
    if (allowed.isEmpty()) return ""
    if (normalizedRequest in allowed) return normalizedRequest
    return when {
        "xhigh" in allowed -> "xhigh"
        "max" in allowed -> "max"
        "high" in allowed -> "high"
        "medium" in allowed -> "medium"
        "low" in allowed -> "low"
        "minimal" in allowed -> "minimal"
        "none" in allowed -> "none"
        else -> allowed.last()
    }
}

fun normalizeVerbosityForModel(
    provider: LlmProvider,
    modelId: String,
    requestedVerbosity: String,
): String {
    val normalizedRequest = requestedVerbosity.trim().lowercase(Locale.US)
    if (normalizedRequest.isBlank()) return ""
    val allowed = verbosityOptionsForModel(provider, modelId)
        .map { it.lowercase(Locale.US) }
        .filter(String::isNotBlank)
    if (allowed.isEmpty()) return ""
    if (normalizedRequest in allowed) return normalizedRequest
    return when {
        "high" in allowed -> "high"
        "medium" in allowed -> "medium"
        "low" in allowed -> "low"
        else -> allowed.last()
    }
}

private fun openAiReasoningEffortOptionsForModel(normalizedModelId: String): List<String> {
    if (!looksLikeOpenAiReasoningModel(normalizedModelId)) {
        return reasoningEffortOptionsForProvider(LlmProvider.OpenAiResponses)
    }
    if (normalizedModelId.startsWith("gpt-5-pro")) {
        return listOf("", "high")
    }
    val gpt5MinorVersion = parseGpt5MinorVersion(normalizedModelId)
    if (gpt5MinorVersion != null) {
        return when {
            normalizedModelId.startsWith("gpt-5.1-codex-max") ||
                normalizedModelId.startsWith("gpt-5-1-codex-max") ||
                gpt5MinorVersion > 1 -> listOf("", "none", "minimal", "low", "medium", "high", "xhigh")

            gpt5MinorVersion == 1 -> listOf("", "none", "low", "medium", "high")

            else -> listOf("", "minimal", "low", "medium", "high")
        }
    }
    return when {
        normalizedModelId.startsWith("gpt-5") ||
            normalizedModelId.startsWith("o1") ||
            normalizedModelId.startsWith("o3") ||
            normalizedModelId.startsWith("o4") -> listOf("", "minimal", "low", "medium", "high")

        else -> reasoningEffortOptionsForProvider(LlmProvider.OpenAiResponses)
    }
}

private fun looksLikeOpenAiReasoningModel(normalizedModelId: String): Boolean =
    normalizedModelId.startsWith("gpt-5") ||
        normalizedModelId.startsWith("o1") ||
        normalizedModelId.startsWith("o3") ||
        normalizedModelId.startsWith("o4")

private fun parseGpt5MinorVersion(normalizedModelId: String): Int? {
    if (!normalizedModelId.startsWith("gpt-5")) return null
    val separator = normalizedModelId.getOrNull("gpt-5".length) ?: return 0
    if (separator != '.' && separator != '-') return 0
    val start = "gpt-5".length + 1
    val digits = normalizedModelId
        .drop(start)
        .takeWhile { it.isDigit() }
    return digits.toIntOrNull() ?: 0
}

fun verbosityOptionsForModel(
    provider: LlmProvider,
    modelId: String,
): List<String> = if (inferModelParameterSupport(provider, modelId).verbosity) {
    listOf("", "low", "medium", "high")
} else {
    listOf("")
}

data class LlmProviderConfig(
    val id: String = UUID.randomUUID().toString(),
    val providerId: String,
    val name: String,
    val providerType: LlmProvider,
    val apiKey: String,
    val baseUrl: String,
    val modelId: String,
    val manualModelIds: List<String> = listOf(modelId),
    val customHeaders: List<LlmCustomHeader> = emptyList(),
    val cachedModels: List<String> = emptyList(),
    val modelCapabilities: List<ModelCapability> = emptyList(),
    val enabledModelIds: List<String> = cachedModels + manualModelIds,
    val isEnabled: Boolean = true,
    val basicFunctionCallingCompatibilityMode: Boolean = false,
    val openAiChatInstructionRole: OpenAiChatInstructionRole = OpenAiChatInstructionRole.Auto,

    val temperature: Double? = null,
    val topP: Double? = null,
    val maxTokens: Int? = null,
    val reasoningEffort: String = DefaultReasoningEffort,
    val verbosity: String = DefaultVerbosity,
    val topK: Int? = null,
    val presencePenalty: Double? = null,
    val frequencyPenalty: Double? = null,
    val seed: Int? = null,
    val stopSequences: List<String> = emptyList(),
    val extraBodyJson: String = "",

    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = createdAtMillis,
)

internal fun LlmProviderConfig.toJson(): JSONObject = JSONObject().apply {
    put("id", id)
    put("providerId", providerId)
    put("name", name)
    put("providerType", providerType.storageValue)
    put("apiKey", apiKey)
    put("baseUrl", baseUrl)
    put("modelId", modelId)
    put("manualModelIds", JSONArray().apply { manualModelIds.forEach(::put) })
    put("customHeaders", customHeaders.toJsonArray())
    put("cachedModels", JSONArray().apply { cachedModels.forEach(::put) })
    put("modelCapabilities", modelCapabilities.toModelCapabilitiesJsonArray())
    put("enabledModelIds", JSONArray().apply { enabledModelIds.forEach(::put) })
    put("isEnabled", isEnabled)
    put("basicFunctionCallingCompatibilityMode", basicFunctionCallingCompatibilityMode)
    put("openAiChatInstructionRole", openAiChatInstructionRole.storageValue)
    put("temperature", temperature ?: JSONObject.NULL)
    put("topP", topP ?: JSONObject.NULL)
    put("maxTokens", maxTokens ?: JSONObject.NULL)
    put("reasoningEffort", reasoningEffort)
    put("verbosity", verbosity)
    put("topK", topK ?: JSONObject.NULL)
    put("presencePenalty", presencePenalty ?: JSONObject.NULL)
    put("frequencyPenalty", frequencyPenalty ?: JSONObject.NULL)
    put("seed", seed ?: JSONObject.NULL)
    put("stopSequences", JSONArray().apply { stopSequences.forEach(::put) })
    put("extraBodyJson", extraBodyJson)
    put("createdAtMillis", createdAtMillis)
    put("updatedAtMillis", updatedAtMillis)
}

internal fun parseProviderConfigs(rawValue: String): List<LlmProviderConfig> {
    if (rawValue.isBlank()) return emptyList()
    return runCatching {
        val array = JSONArray(rawValue)
        buildList {
            for (index in 0 until array.length()) {
                val json = array.optJSONObject(index) ?: continue
                val providerType = LlmProvider.fromStorage(json.optString("providerType"))
                val providerName = json.optString("name").trim()
                    .ifBlank { providerType.displayName }
                val baseUrl = json.optString("baseUrl").trim()
                    .ifBlank { providerType.defaultBaseUrl }
                val rawModelId = json.optString("modelId").trim()
                    .ifBlank { providerType.defaultModelId }
                val enabledModelIds = json.optJSONArray("enabledModelIds").toStringListSafe()
                val rawManualModelIds = if (json.has("manualModelIds")) {
                    json.optJSONArray("manualModelIds").toStringListSafe()
                } else {
                    listOf(rawModelId)
                }
                val rawCachedModels = normalizeStringList(
                    buildList {
                        addAll(json.optJSONArray("cachedModels").toStringListSafe())
                        if (!json.has("manualModelIds")) {
                            removeAll(rawManualModelIds)
                        }
                    }
                )
                val rawAvailableModels = normalizeRoutableModelIds(
                    providerType = providerType,
                    modelIds = rawCachedModels + rawManualModelIds,
                )
                val manualModelIds = normalizeEnabledRoutableModelIds(
                    providerType = providerType,
                    enabledModelIds = rawManualModelIds.ifEmpty { listOf(rawModelId) },
                    availableModelIds = rawAvailableModels,
                )
                    .filter(rawAvailableModels::contains)
                    .ifEmpty { normalizeRoutableModelIds(providerType, listOf(rawModelId)) }
                val cachedModels = normalizeRoutableModelIds(providerType, rawCachedModels)
                val availableModels = normalizeRoutableModelIds(providerType, cachedModels + manualModelIds)
                val modelId = if (providerType == LlmProvider.AnyRouter) {
                    latestAnyRouterRoutableModelId(rawModelId, availableModels)
                } else {
                    rawModelId
                }
                val routableEnabledModelIds = normalizeEnabledRoutableModelIds(
                    providerType = providerType,
                    enabledModelIds = enabledModelIds,
                    availableModelIds = availableModels,
                )
                val inferredProviderId = providerName
                    .sanitizeProviderId()
                    .ifBlank { "${providerType.storageValue}_${index + 1}" }
                add(
                    LlmProviderConfig(
                        id = json.optString("id").trim().ifBlank { UUID.randomUUID().toString() },
                        providerId = json.optString("providerId").trim().ifBlank { inferredProviderId },
                        name = providerName,
                        providerType = providerType,
                        apiKey = json.optString("apiKey"),
                        baseUrl = baseUrl,
                        modelId = modelId,
                        manualModelIds = manualModelIds,
                        customHeaders = parseCustomHeaders(json.optJSONArray("customHeaders")),
                        cachedModels = cachedModels,
                        modelCapabilities = normalizeModelCapabilitiesForProvider(
                            providerType = providerType,
                            capabilities = parseModelCapabilities(json.optJSONArray("modelCapabilities")),
                            availableModelIds = availableModels,
                        ),
                        basicFunctionCallingCompatibilityMode = json.optBoolean("basicFunctionCallingCompatibilityMode", false),
                        temperature = normalizeLlmTemperatureForModel(providerType, modelId, if (json.has("temperature") && !json.isNull("temperature")) json.optDouble("temperature") else null),
                        topP = normalizeLlmTopP(if (json.has("topP") && !json.isNull("topP")) json.optDouble("topP") else null),
                        maxTokens = normalizeLlmMaxTokensForModel(providerType, modelId, if (json.has("maxTokens") && !json.isNull("maxTokens")) json.optInt("maxTokens") else null),
                        reasoningEffort = json.optString("reasoningEffort", DefaultReasoningEffort).ifBlank { DefaultReasoningEffort },
                        verbosity = json.optString("verbosity", DefaultVerbosity).ifBlank { DefaultVerbosity },
                        topK = normalizeLlmTopK(if (json.has("topK") && !json.isNull("topK")) json.optInt("topK") else null),
                        presencePenalty = normalizeLlmPenalty(if (json.has("presencePenalty") && !json.isNull("presencePenalty")) json.optDouble("presencePenalty") else null),
                        frequencyPenalty = normalizeLlmPenalty(if (json.has("frequencyPenalty") && !json.isNull("frequencyPenalty")) json.optDouble("frequencyPenalty") else null),
                        seed = if (json.has("seed") && !json.isNull("seed")) json.optInt("seed") else null,
                        stopSequences = normalizeLlmStopSequencesForModel(providerType, modelId, json.optJSONArray("stopSequences").toStringListSafe()),
                        extraBodyJson = json.optString("extraBodyJson", ""),

                        enabledModelIds = if (json.has("enabledModelIds")) {
                            normalizeStringList(routableEnabledModelIds.filter(availableModels::contains))
                        } else {
                            availableModels
                        },
                        isEnabled = if (json.has("isEnabled")) {
                            json.optBoolean("isEnabled", true)
                        } else {
                            true
                        },
                        openAiChatInstructionRole = OpenAiChatInstructionRole.fromStorage(
                            json.optString("openAiChatInstructionRole", OpenAiChatInstructionRole.Auto.storageValue)
                        ),
                        createdAtMillis = json.optLong("createdAtMillis", System.currentTimeMillis()),
                        updatedAtMillis = json.optLong("updatedAtMillis", System.currentTimeMillis()),
                    )
                )
            }
        }
    }.getOrDefault(emptyList())
}

internal fun serializeProviderConfigs(configs: List<LlmProviderConfig>): String =
    JSONArray().apply { configs.forEach { put(it.toJson()) } }.toString()

internal fun List<LlmCustomHeader>.toJsonArray(): JSONArray = JSONArray().apply {
    forEach { header ->
        put(
            JSONObject().apply {
                put("name", header.name)
                put("value", header.value)
            }
        )
    }
}

internal fun parseCustomHeaders(array: JSONArray?): List<LlmCustomHeader> {
    if (array == null) return emptyList()
    return buildList {
        for (index in 0 until array.length()) {
            val json = array.optJSONObject(index) ?: continue
            val name = json.optString("name").trim()
            if (name.isBlank()) continue
            add(
                LlmCustomHeader(
                    name = name,
                    value = json.optString("value"),
                )
            )
        }
    }.distinctBy { it.name.lowercase(Locale.US) }
}

private fun JSONArray?.toStringListSafe(): List<String> {
    if (this == null) return emptyList()
    return normalizeStringList(
        buildList {
            for (index in 0 until length()) {
                val value = optString(index).trim()
                if (value.isNotEmpty()) {
                    add(value)
                }
            }
        }
    )
}

private fun normalizeStringList(values: List<String>): List<String> =
    values
        .map(String::trim)
        .filter(String::isNotEmpty)
        .distinct()

private val ProviderIdPattern = Regex("^[a-z0-9_]+$")

fun isValidProviderId(value: String): Boolean = ProviderIdPattern.matches(value.trim())

fun String.sanitizeProviderId(): String =
    lowercase(Locale.US)
        .replace(Regex("[^a-z0-9_]+"), "_")
        .trim('_')

fun buildModelOptionKey(
    providerConfigId: String,
    modelId: String,
): String = "$providerConfigId::$modelId"

fun normalizeRoutableModelIds(
    providerType: LlmProvider,
    modelIds: List<String>,
): List<String> {
    val normalizedModelIds = normalizeStringList(modelIds)
    return if (providerType == LlmProvider.AnyRouter) {
        prioritizeAnyRouterRoutableModels(normalizedModelIds)
    } else {
        normalizedModelIds
    }
}

fun normalizeEnabledRoutableModelIds(
    providerType: LlmProvider,
    enabledModelIds: List<String>,
    availableModelIds: List<String>,
): List<String> {
    val availableModels = normalizeRoutableModelIds(providerType, availableModelIds)
    return if (providerType == LlmProvider.AnyRouter) {
        enabledModelIds
            .map { modelId -> latestAnyRouterRoutableModelId(modelId, availableModels) }
            .filter(String::isNotBlank)
            .distinct()
    } else {
        normalizeStringList(enabledModelIds)
    }
}

fun LlmProviderConfig.availableModels(): List<String> =
    normalizeRoutableModelIds(providerType, cachedModels + manualModelIds)

fun LlmProviderConfig.enabledModels(): List<String> {
    val availableModels = availableModels()
    return normalizeEnabledRoutableModelIds(providerType, enabledModelIds, availableModels)
        .filter(availableModels::contains)
}

fun LlmProviderConfig.effectiveRoutableModelId(
    candidateModelId: String = modelId,
): String {
    val trimmedModelId = candidateModelId.trim()
    if (trimmedModelId.isBlank()) return ""
    return if (providerType == LlmProvider.AnyRouter) {
        latestAnyRouterRoutableModelId(trimmedModelId, availableModels())
    } else {
        trimmedModelId
    }
}

fun LlmProviderConfig.withNormalizedModelRouting(): LlmProviderConfig {
    val rawManualModels = normalizeStringList(manualModelIds.ifEmpty { listOf(modelId) })
    val rawCachedModels = normalizeStringList(cachedModels)
    val rawAvailableModels = normalizeRoutableModelIds(providerType, rawCachedModels + rawManualModels)
    val normalizedManualModels = normalizeEnabledRoutableModelIds(
        providerType = providerType,
        enabledModelIds = rawManualModels.ifEmpty { listOf(modelId) },
        availableModelIds = rawAvailableModels,
    )
        .filter(rawAvailableModels::contains)
        .ifEmpty { normalizeRoutableModelIds(providerType, listOf(modelId.ifBlank { providerType.defaultModelId })) }
    val normalizedCachedModels = normalizeRoutableModelIds(providerType, rawCachedModels)
    val normalizedAvailableModels = normalizeRoutableModelIds(
        providerType = providerType,
        modelIds = normalizedCachedModels + normalizedManualModels,
    )
    val normalizedModelId = effectiveRoutableModelId(modelId)
        .takeIf { it.isNotBlank() && normalizedAvailableModels.contains(it) }
        ?: normalizedManualModels.firstOrNull()
        ?: normalizedCachedModels.firstOrNull()
        ?: providerType.defaultModelId
    val normalizedEnabledModels = normalizeEnabledRoutableModelIds(
        providerType = providerType,
        enabledModelIds = enabledModelIds,
        availableModelIds = normalizedAvailableModels,
    )
        .filter(normalizedAvailableModels::contains)
    return copy(
        modelId = normalizedModelId,
        manualModelIds = normalizedManualModels,
        cachedModels = normalizedCachedModels,
        modelCapabilities = normalizeModelCapabilitiesForProvider(
            providerType = providerType,
            capabilities = modelCapabilities,
            availableModelIds = normalizedAvailableModels,
        ),
        enabledModelIds = normalizedEnabledModels,
    )
}

data class ProviderModelOption(
    val key: String,
    val providerConfigId: String,
    val providerId: String,
    val providerName: String,
    val providerType: LlmProvider,
    val apiKey: String,
    val baseUrl: String,
    val modelId: String,
    val customHeaders: List<LlmCustomHeader>,
    val parameters: ModelParameterSupport,
    val basicFunctionCallingCompatibilityMode: Boolean,
    val openAiChatInstructionRole: OpenAiChatInstructionRole = OpenAiChatInstructionRole.Auto,

    val temperature: Double? = null,
    val topP: Double? = null,
    val maxTokens: Int? = null,
    val reasoningEffort: String = "",
    val verbosity: String = "",
    val topK: Int? = null,
    val presencePenalty: Double? = null,
    val frequencyPenalty: Double? = null,
    val seed: Int? = null,
    val stopSequences: List<String> = emptyList(),
    val extraBodyJson: String = "",
    val toolCalling: Boolean = true,
    val parallelToolCalls: Boolean = true,

    val fullLabel: String,
    val chatLabel: String,
)

enum class AutomaticModelPurpose {
    Chat,
    Title,
    Naming,
    Compacting,
}

fun List<LlmProviderConfig>.availableModelOptions(
    includeDisabledProviders: Boolean = false,
    includeDisabledModels: Boolean = false,
): List<ProviderModelOption> {
    val scopedConfigs = (if (includeDisabledProviders) this else filter { it.isEnabled })
        .filter { it.baseUrl.trim().isNotEmpty() && it.providerId.trim().isNotEmpty() }
    val modelCounts = scopedConfigs
        .flatMap { config ->
            val models = config.routableModelIds(includeDisabledModels)
            models.map { modelId -> modelId to config.id }
        }
        .groupingBy { it.first }
        .eachCount()

    return scopedConfigs.flatMap { config ->
        val models = config.routableModelIds(includeDisabledModels)
        models.map { modelId ->
            val providerId = config.providerId.trim()
            val providerName = config.name.trim().ifBlank { providerId }
            val normalizedModelId = modelId.trim()
            val fullLabel = "$providerId/$normalizedModelId"
            val parameterSupport = config.parameterSupportForModel(normalizedModelId)
            ProviderModelOption(
                key = buildModelOptionKey(config.id, normalizedModelId),
                providerConfigId = config.id,
                providerId = providerId,
                providerName = providerName,
                providerType = config.providerType,
                apiKey = config.apiKey,
                baseUrl = config.baseUrl.trim(),
                modelId = normalizedModelId,
                customHeaders = config.customHeaders,
                basicFunctionCallingCompatibilityMode = config.basicFunctionCallingCompatibilityMode,
                openAiChatInstructionRole = config.openAiChatInstructionRole,
                parameters = parameterSupport,
                temperature = normalizeLlmTemperatureForModel(config.providerType, normalizedModelId, config.temperature).takeIf { parameterSupport.temperature },
                topP = normalizeLlmTopP(config.topP).takeIf { parameterSupport.topP },
                maxTokens = normalizeLlmMaxTokensForModel(config.providerType, normalizedModelId, config.maxTokens).takeIf { parameterSupport.maxTokens },
                reasoningEffort = if (parameterSupport.reasoningEffort) {
                    normalizeReasoningEffortForModel(config.providerType, normalizedModelId, config.reasoningEffort)
                } else {
                    ""
                },
                verbosity = config.verbosity.takeIf { parameterSupport.verbosity }.orEmpty(),
                topK = normalizeLlmTopK(config.topK).takeIf { parameterSupport.topK },
                presencePenalty = normalizeLlmPenalty(config.presencePenalty).takeIf { parameterSupport.presencePenalty },
                frequencyPenalty = normalizeLlmPenalty(config.frequencyPenalty).takeIf { parameterSupport.frequencyPenalty },
                seed = config.seed.takeIf { parameterSupport.seed },
                stopSequences = normalizeLlmStopSequencesForModel(config.providerType, normalizedModelId, config.stopSequences).takeIf { parameterSupport.stopSequences }.orEmpty(),
                extraBodyJson = config.extraBodyJson,
                toolCalling = parameterSupport.toolCalling,
                parallelToolCalls = parameterSupport.parallelToolCalls,
                fullLabel = fullLabel,
                chatLabel = if ((modelCounts[normalizedModelId] ?: 0) > 1) fullLabel else normalizedModelId,
            )
        }
    }.sortedWith(compareBy(ProviderModelOption::providerId, ProviderModelOption::modelId))
}

private fun LlmProviderConfig.routableModelIds(
    includeDisabledModels: Boolean,
): List<String> {
    val sourceModels = if (includeDisabledModels) availableModels() else enabledModels()
    if (providerType != LlmProvider.AnyRouter) return sourceModels
    val availableModels = availableModels()
    return sourceModels
        .map { modelId -> latestAnyRouterRoutableModelId(modelId, availableModels) }
        .filter(String::isNotBlank)
        .distinct()
}

fun AppSettings.withModelOption(option: ProviderModelOption): AppSettings = copy(
    provider = option.providerType,
    apiKey = option.apiKey.trim(),
    baseUrl = option.baseUrl.trim(),
    modelId = option.modelId.trim(),
    customHeaders = option.customHeaders,
    basicFunctionCallingCompatibilityMode = option.basicFunctionCallingCompatibilityMode,
    openAiChatInstructionRole = option.openAiChatInstructionRole,
    temperature = option.temperature,
    topP = option.topP,
    maxTokens = option.maxTokens,
    reasoningEffort = option.reasoningEffort,
    verbosity = option.verbosity,
    topK = option.topK,
    presencePenalty = option.presencePenalty,
    frequencyPenalty = option.frequencyPenalty,
    seed = option.seed,
    stopSequences = option.stopSequences,
    extraBodyJson = option.extraBodyJson,
    modelParameterSupport = option.parameters,
    modelParameterSupportModelId = option.modelId.trim(),
)

fun List<ProviderModelOption>.findModelOption(key: String?): ProviderModelOption? =
    firstOrNull { it.key == key }

fun List<ProviderModelOption>.resolveAutomaticModelKey(
    purpose: AutomaticModelPurpose,
): String {
    if (isEmpty()) return ""
    val rankedOption = mapNotNull { option ->
        automaticModelPriority(option.modelId, purpose)?.let { priority -> option to priority }
    }
        .minWithOrNull(compareBy<Pair<ProviderModelOption, Int>> { it.second }.thenBy { it.first.providerId }.thenBy { it.first.modelId })
        ?.first
    return rankedOption?.key ?: firstOrNull()?.key.orEmpty()
}

private fun automaticModelPriority(
    modelId: String,
    purpose: AutomaticModelPurpose,
): Int? {
    val normalized = modelId.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "")
    val isGemini31Pro = normalized.contains("gemini31pro")
    val isGemini3Flash = Regex("gemini3(?:0)?flash").containsMatchIn(normalized) ||
        normalized.contains("gemini3flashpreview")
    val isGemini31FlashLite = normalized.contains("gemini31flashlite")

    return when (purpose) {
        AutomaticModelPurpose.Chat -> when {
            normalized.contains("gpt55") -> 0
            normalized.contains("gpt54") -> 1
            normalized.contains("claude") && normalized.contains("opus") && normalized.contains("48") -> 2
            normalized.contains("claude") && normalized.contains("opus") && normalized.contains("47") -> 3
            normalized.contains("claude") && normalized.contains("sonnet") && normalized.contains("46") -> 4
            normalized.contains("deepseekv4pro") -> 5
            normalized.contains("deepseekv4flash") -> 6
            isGemini31Pro -> 7
            isGemini3Flash -> 8
            else -> null
        }

        AutomaticModelPurpose.Title,
        AutomaticModelPurpose.Naming,
        AutomaticModelPurpose.Compacting -> when {
            isGemini3Flash -> 0
            isGemini31FlashLite -> 1
            normalized.contains("deepseekv4flash") -> 2
            normalized.contains("gpt54mini") -> 3
            normalized.contains("claude") && normalized.contains("haiku") && normalized.contains("46") -> 4
            normalized.contains("gpt54") -> 5
            normalized.contains("claude") && normalized.contains("sonnet") -> 6
            else -> null
        }
    }
}


internal fun List<ModelCapability>.toModelCapabilitiesJsonArray(): JSONArray = JSONArray().apply {
    forEach { capability ->
        put(
            JSONObject().apply {
                put("modelId", capability.modelId)
                put(
                    "parameters",
                    JSONObject().apply {
                        put("temperature", capability.parameters.temperature)
                        put("topP", capability.parameters.topP)
                        put("maxTokens", capability.parameters.maxTokens)
                        put("reasoningEffort", capability.parameters.reasoningEffort)
                        put("verbosity", capability.parameters.verbosity)
                        put("topK", capability.parameters.topK)
                        put("presencePenalty", capability.parameters.presencePenalty)
                        put("frequencyPenalty", capability.parameters.frequencyPenalty)
                        put("seed", capability.parameters.seed)
                        put("stopSequences", capability.parameters.stopSequences)
                        put("toolCalling", capability.parameters.toolCalling)
                        put("parallelToolCalls", capability.parameters.parallelToolCalls)
                    }
                )
            }
        )
    }
}

internal fun parseModelCapabilities(array: JSONArray?): List<ModelCapability> {
    if (array == null) return emptyList()
    return buildList {
        for (index in 0 until array.length()) {
            val json = array.optJSONObject(index) ?: continue
            val modelId = json.optString("modelId").trim()
            if (modelId.isBlank()) continue
            val parameters = json.optJSONObject("parameters")
            add(
                ModelCapability(
                    modelId = modelId,
                    parameters = ModelParameterSupport(
                        temperature = parameters?.optBoolean("temperature", true) ?: true,
                        topP = parameters?.optBoolean("topP", true) ?: true,
                        maxTokens = parameters?.optBoolean("maxTokens", true) ?: true,
                        reasoningEffort = parameters?.optBoolean("reasoningEffort", true) ?: true,
                        verbosity = parameters?.optBoolean("verbosity", false) ?: false,
                        topK = parameters?.optBoolean("topK", false) ?: false,
                        presencePenalty = parameters?.optBoolean("presencePenalty", false) ?: false,
                        frequencyPenalty = parameters?.optBoolean("frequencyPenalty", false) ?: false,
                        seed = parameters?.optBoolean("seed", false) ?: false,
                        stopSequences = parameters?.optBoolean("stopSequences", false) ?: false,
                        toolCalling = parameters?.optBoolean("toolCalling", true) ?: true,
                        parallelToolCalls = parameters?.optBoolean("parallelToolCalls", true) ?: true,
                    )
                )
            )
        }
    }.distinctBy { it.modelId }
}

private fun normalizeModelCapabilitiesForProvider(
    providerType: LlmProvider,
    capabilities: List<ModelCapability>,
    availableModelIds: List<String>,
): List<ModelCapability> {
    if (providerType != LlmProvider.AnyRouter) return capabilities
    return capabilities
        .map { capability ->
            capability.copy(
                modelId = latestAnyRouterRoutableModelId(
                    modelId = capability.modelId,
                    availableModels = availableModelIds,
                )
            )
        }
        .distinctBy { capability -> capability.modelId }
}

fun inferModelParameterSupport(providerType: LlmProvider, modelId: String): ModelParameterSupport {
    @Suppress("UNUSED_VARIABLE")
    val normalizedModelId = if (providerType == LlmProvider.AnyRouter) {
        canonicalAnyRouterModelId(modelId).lowercase(Locale.US)
    } else {
        modelId.lowercase(Locale.US)
    }
    return when (providerType) {
        LlmProvider.OpenAiResponses -> ModelParameterSupport(
            temperature = true,
            topP = true,
            maxTokens = true,
            reasoningEffort = looksLikeOpenAiReasoningModel(normalizedModelId),
            verbosity = supportsOpenAiVerbosity(normalizedModelId),
            topK = false,
            presencePenalty = false,
            frequencyPenalty = false,
            seed = false,
            stopSequences = false,
            toolCalling = true,
            parallelToolCalls = true,
        )

        LlmProvider.OpenAiCompatible -> ModelParameterSupport(
            temperature = true,
            topP = true,
            maxTokens = true,
            reasoningEffort = supportsOpenAiCompatibleReasoningEffort(providerType, normalizedModelId),
            verbosity = supportsOpenAiVerbosity(normalizedModelId),
            topK = false,
            presencePenalty = true,
            frequencyPenalty = true,
            seed = true,
            stopSequences = true,
            toolCalling = true,
            parallelToolCalls = true,
        )

        LlmProvider.GrokChat -> ModelParameterSupport(
            temperature = true,
            topP = true,
            maxTokens = true,
            reasoningEffort = supportsOpenAiCompatibleReasoningEffort(providerType, normalizedModelId),
            topK = false,
            presencePenalty = true,
            frequencyPenalty = true,
            seed = true,
            stopSequences = true,
            toolCalling = true,
            parallelToolCalls = true,
        )

        LlmProvider.DeepSeekChat -> inferDeepSeekModelParameterSupport(normalizedModelId)

        LlmProvider.AnyRouter -> inferAnyRouterModelParameterSupport(normalizedModelId)

        LlmProvider.VertexExpress -> ModelParameterSupport(
            temperature = true,
            topP = true,
            maxTokens = true,
            reasoningEffort = false,
            topK = true,
            presencePenalty = true,
            frequencyPenalty = true,
            seed = true,
            stopSequences = true,
            toolCalling = true,
            parallelToolCalls = false,
        )

        LlmProvider.AnthropicMessages -> ModelParameterSupport(
            temperature = supportsAnthropicMessagesSampling(normalizedModelId),
            topP = supportsAnthropicMessagesSampling(normalizedModelId),
            maxTokens = true,
            reasoningEffort = supportsAnthropicMessagesEffort(normalizedModelId),
            topK = supportsAnthropicMessagesSampling(normalizedModelId),
            presencePenalty = false,
            frequencyPenalty = false,
            seed = false,
            stopSequences = true,
            toolCalling = true,
            parallelToolCalls = false,
        )

        LlmProvider.CodexCli -> ModelParameterSupport(
            temperature = false,
            topP = false,
            maxTokens = false,
            reasoningEffort = true,
            verbosity = true,
            topK = false,
            presencePenalty = false,
            frequencyPenalty = false,
            seed = false,
            stopSequences = false,
            toolCalling = false,
            parallelToolCalls = false,
        )
    }
}

private fun supportsOpenAiVerbosity(normalizedModelId: String): Boolean =
    normalizedModelId.startsWith("gpt-5")

private fun supportsOpenAiCompatibleReasoningEffort(
    providerType: LlmProvider,
    normalizedModelId: String,
): Boolean =
    providerType == LlmProvider.GrokChat ||
        looksLikeOpenAiReasoningModel(normalizedModelId) ||
        normalizedModelId.contains("reasoner") ||
        normalizedModelId.contains("reasoning") ||
        normalizedModelId.contains("thinking")

fun supportsDeepSeekThinking(modelId: String): Boolean {
    val normalizedModelId = modelId.lowercase(Locale.US)
    return normalizedModelId.startsWith("deepseek-v4") ||
        normalizedModelId.contains("reasoner")
}

private fun inferDeepSeekModelParameterSupport(normalizedModelId: String): ModelParameterSupport {
    val isReasonerAlias = normalizedModelId == "deepseek-reasoner"
    return ModelParameterSupport(
        temperature = !isReasonerAlias,
        topP = !isReasonerAlias,
        maxTokens = true,
        reasoningEffort = false,
        verbosity = false,
        topK = false,
        presencePenalty = false,
        frequencyPenalty = false,
        seed = false,
        stopSequences = true,
        toolCalling = true,
        parallelToolCalls = false,
    )
}

private fun inferAnyRouterModelParameterSupport(normalizedModelId: String): ModelParameterSupport =
    when {
        isAnyRouterClaudeModel(normalizedModelId) -> ModelParameterSupport(
            temperature = supportsAnyRouterClaudeSampling(normalizedModelId),
            topP = supportsAnyRouterClaudeSampling(normalizedModelId),
            maxTokens = true,
            reasoningEffort = supportsAnyRouterClaudeEffort(normalizedModelId),
            topK = supportsAnyRouterClaudeSampling(normalizedModelId),
            presencePenalty = false,
            frequencyPenalty = false,
            seed = false,
            stopSequences = supportsAnyRouterClaudeSampling(normalizedModelId),
            toolCalling = true,
            parallelToolCalls = false,
        )

        isAnyRouterCodexModel(normalizedModelId) -> ModelParameterSupport(
            temperature = true,
            topP = false,
            maxTokens = true,
            reasoningEffort = true,
            verbosity = true,
            topK = false,
            presencePenalty = false,
            frequencyPenalty = false,
            seed = false,
            stopSequences = false,
            toolCalling = true,
            parallelToolCalls = true,
        )

        else -> ModelParameterSupport(
            temperature = true,
            topP = true,
            maxTokens = true,
            reasoningEffort = false,
            topK = false,
            presencePenalty = true,
            frequencyPenalty = true,
            seed = true,
            stopSequences = true,
            toolCalling = true,
            parallelToolCalls = true,
        )
    }

private val AnyRouterGpt55AliasRegex = Regex(
    pattern = "^gpt[-_ ]?5[._-]?5$",
    option = RegexOption.IGNORE_CASE,
)

private val AnyRouterGpt5RollingRegex = Regex(
    pattern = "^gpt[-_ ]?5(?:$|[._\\- ].*)",
    option = RegexOption.IGNORE_CASE,
)

private val AnyRouterClaudeShortAliasRegex = Regex(
    pattern = "^(?:claude[-_ ]?)?(opus|sonnet|haiku)[-_ ]?4[._-]?(\\d+)$",
    option = RegexOption.IGNORE_CASE,
)

fun canonicalAnyRouterModelId(modelId: String): String {
    val trimmed = modelId.trim()
    if (trimmed.isBlank()) return trimmed

    val normalizedSeparators = trimmed
        .replace('_', '-')
        .replace(Regex("\\s+"), "-")
    if (AnyRouterGpt55AliasRegex.matches(trimmed)) {
        return "gpt-5.5"
    }
    val normalizedGpt5 = normalizedSeparators.replace(
        Regex("^gpt5(?=$|[.\\-])", RegexOption.IGNORE_CASE),
        "gpt-5",
    )
    if (AnyRouterGpt5RollingRegex.matches(normalizedGpt5)) {
        return normalizedGpt5.lowercase(Locale.US)
    }
    AnyRouterClaudeShortAliasRegex.matchEntire(trimmed)?.let { match ->
        val family = match.groupValues[1].lowercase(Locale.US)
        val minor = match.groupValues[2]
        return "claude-$family-4-$minor"
    }
    if (normalizedSeparators.startsWith("claude-", ignoreCase = true)) {
        return normalizedSeparators.lowercase(Locale.US)
    }

    return normalizedSeparators
}

fun latestAnyRouterRoutableModelId(modelId: String): String {
    val canonical = canonicalAnyRouterModelId(modelId)
    val fallbackFloor = anyRouterFallbackFloorModelId(canonical) ?: return canonical
    return if (anyRouterModelVersionScore(canonical) >= anyRouterModelVersionScore(fallbackFloor)) {
        canonical
    } else {
        fallbackFloor
    }
}

private fun anyRouterFallbackFloorModelId(modelId: String): String? {
    val normalizedModelId = canonicalAnyRouterModelId(modelId).lowercase(Locale.US)
    return when {
        isAnyRouterCodexModel(normalizedModelId) -> "gpt-5.5"
        normalizedModelId.startsWith("claude-opus-4") -> "claude-opus-4-8"
        normalizedModelId.startsWith("claude-sonnet-4") -> "claude-sonnet-4-5-20250929"
        normalizedModelId.startsWith("claude-haiku-4") -> "claude-haiku-4-5-20251001"
        else -> null
    }
}

fun latestAnyRouterRoutableModelId(
    modelId: String,
    availableModels: List<String>,
): String {
    val fallback = latestAnyRouterRoutableModelId(modelId)
    val canonical = canonicalAnyRouterModelId(modelId)
    val familyKey = anyRouterRollingFamilyKey(canonical) ?: return fallback
    val newestAvailable = availableModels
        .map(::canonicalAnyRouterModelId)
        .filter(String::isNotBlank)
        .distinct()
        .filter { candidate -> anyRouterRollingFamilyKey(candidate) == familyKey }
        .maxWithOrNull(compareBy(::anyRouterModelVersionScore).thenBy { it })
    return listOfNotNull(fallback, newestAvailable)
        .maxWithOrNull(compareBy(::anyRouterModelVersionScore).thenBy { it })
        ?: fallback
}

fun prioritizeAnyRouterRoutableModels(models: List<String>): List<String> {
    val normalizedModels = models
        .map(::latestAnyRouterRoutableModelId)
        .filter(String::isNotEmpty)
        .distinct()
    val latestRollingFamilyModels = normalizedModels
        .mapNotNull { model -> anyRouterRollingFamilyKey(model)?.let { key -> key to model } }
        .groupBy({ it.first }, { it.second })
        .mapValues { (_, familyModels) ->
            familyModels.maxWithOrNull(compareBy(::anyRouterModelVersionScore).thenBy { it })
        }
    val staleRollingFamilyModels = normalizedModels
        .filter { model ->
            anyRouterRollingFamilyKey(model)?.let { key ->
                latestRollingFamilyModels[key] != model
            } == true
        }
        .toSet()
    return normalizedModels
        .filterNot { it in staleRollingFamilyModels }
        .sortedWith(
            compareBy<String> { model ->
                when {
                    model.equals(latestRollingFamilyModels["gpt-codex"], ignoreCase = true) -> 0
                    model.equals(latestRollingFamilyModels["claude-opus-4"], ignoreCase = true) -> 1
                    model.equals(latestRollingFamilyModels["claude-sonnet-4"], ignoreCase = true) -> 2
                    model.equals(latestRollingFamilyModels["claude-haiku-4"], ignoreCase = true) -> 3
                    model.startsWith("claude-", ignoreCase = true) -> 4
                    model.startsWith("gemini-", ignoreCase = true) -> 5
                    else -> 6
                }
            }.thenBy { it }
        )
}

internal fun anyRouterRollingFamilyKey(modelId: String): String? {
    val normalized = canonicalAnyRouterModelId(modelId).lowercase(Locale.US)
    return when {
        isAnyRouterCodexModel(normalized) -> "gpt-codex"
        normalized.startsWith("claude-opus-4") -> "claude-opus-4"
        normalized.startsWith("claude-sonnet-4") -> "claude-sonnet-4"
        normalized.startsWith("claude-haiku-4") -> "claude-haiku-4"
        else -> null
    }
}

internal fun anyRouterModelVersionScore(modelId: String): Long {
    val normalized = canonicalAnyRouterModelId(modelId).lowercase(Locale.US)
    if (normalized.startsWith("gpt-")) {
        return normalized
            .removePrefix("gpt-")
            .split('-', '.', '_')
            .mapNotNull { it.toIntOrNull() }
            .let { parts ->
                val majorVersion = parts.getOrNull(0)?.coerceIn(0, 9999) ?: 0
                val minorVersion = parts.getOrNull(1)?.coerceIn(0, 9999) ?: 0
                val patchVersion = parts.getOrNull(2)?.coerceIn(0, 9999) ?: 0
                majorVersion * 100_000_000L + minorVersion * 10_000L + patchVersion
            }
    }
    return normalized
        .replace("claude-opus-4", "")
        .replace("claude-sonnet-4", "")
        .replace("claude-haiku-4", "")
        .trim('-', '.', '_')
        .split('-', '.', '_')
        .mapNotNull { it.toIntOrNull() }
        .let { parts ->
            val firstPart = parts.firstOrNull()
            val minorVersion = firstPart
                ?.takeIf { it < 10_000 }
                ?: 0
            val dateOrPatch = if (firstPart != null && firstPart >= 10_000) {
                firstPart
            } else {
                parts.drop(1).firstOrNull()
            }
                ?.coerceIn(0, 99_999_999)
                ?: 0
            minorVersion * 100_000_000L + dateOrPatch
        }
}

fun isAnyRouterCodexModel(modelId: String): Boolean {
    val normalizedModelId = canonicalAnyRouterModelId(modelId).lowercase(Locale.US)
    return AnyRouterGpt5RollingRegex.matches(normalizedModelId) ||
        normalizedModelId.contains("codex")
}

fun isAnyRouterClaudeModel(modelId: String): Boolean =
    canonicalAnyRouterModelId(modelId).lowercase(Locale.US).startsWith("claude-")

fun supportsAnyRouterClaudeEffort(modelId: String): Boolean {
    val version = claudeFourVersion(modelId) ?: return false
    return when (version.family) {
        "opus" -> version.minor >= 6
        "sonnet" -> version.minor >= 6
        else -> false
    }
}

private fun anyRouterClaudeEffortOptions(modelId: String): List<String> {
    val normalizedModelId = canonicalAnyRouterModelId(modelId).lowercase(Locale.US)
    return buildList {
        add("")
        add("low")
        add("medium")
        add("high")
        if (supportsAnyRouterClaudeXHighEffort(normalizedModelId)) {
            add("xhigh")
        }
        if (supportsAnyRouterClaudeMaxEffort(normalizedModelId)) {
            add("max")
        }
    }
}

private fun supportsAnyRouterClaudeXHighEffort(modelId: String): Boolean {
    val version = claudeFourVersion(modelId) ?: return false
    return version.family == "opus" && version.minor >= 7
}

private fun supportsAnyRouterClaudeMaxEffort(modelId: String): Boolean {
    val version = claudeFourVersion(modelId) ?: return false
    return version.family == "opus" && version.minor >= 6
}

private fun supportsAnyRouterClaudeSampling(modelId: String): Boolean =
    !supportsAnyRouterClaudeEffort(modelId)

fun supportsAnyRouterClaudeContextManagement(modelId: String): Boolean {
    val version = claudeFourVersion(modelId)
    return supportsAnyRouterClaudeEffort(modelId) ||
        (version?.family == "haiku" && version.minor >= 5)
}

fun supportsAnyRouterClaudeMidConversationSystem(modelId: String): Boolean {
    val version = claudeFourVersion(modelId) ?: return false
    return version.family == "opus" && version.minor >= 8
}

fun anyRouterClaudeBetaHeadersForModel(modelId: String): List<String> {
    val normalizedModelId = latestAnyRouterRoutableModelId(modelId).lowercase(Locale.US)
    return buildList {
        add("claude-code-20250219")
        add("context-1m-2025-08-07")
        add("interleaved-thinking-2025-05-14")
        add("token-efficient-tools-2025-02-19")
        if (supportsAnyRouterClaudeContextManagement(normalizedModelId)) {
            add("context-management-2025-06-27")
        }
        add("prompt-caching-scope-2026-01-05")
        add("extended-cache-ttl-2025-04-11")
        if (supportsAnyRouterClaudeEffort(normalizedModelId)) {
            add("effort-2025-11-24")
        }
        add("token-counting-2024-11-01")
        if (supportsAnyRouterClaudeMidConversationSystem(normalizedModelId)) {
            add("mid-conversation-system-2026-04-07")
            add("redact-thinking-2026-02-12")
            add("thinking-token-count-2026-05-13")
            add("context-hint-2026-04-09")
        }
    }
}

fun anyRouterClaudeBetaHeaderForModel(modelId: String): String =
    anyRouterClaudeBetaHeadersForModel(modelId).joinToString(",")

fun supportsAnthropicMessagesEffort(modelId: String): Boolean {
    val version = claudeFourVersion(modelId) ?: return false
    return when (version.family) {
        "opus" -> version.minor >= 5
        "sonnet" -> version.minor >= 6
        else -> false
    }
}

fun supportsAnthropicMessagesAdaptiveThinking(modelId: String): Boolean {
    val version = claudeFourVersion(modelId) ?: return false
    return when (version.family) {
        "opus" -> version.minor >= 6
        "sonnet" -> version.minor >= 6
        else -> false
    }
}

fun supportsAnthropicMessagesThinkingDisplay(modelId: String): Boolean {
    val version = claudeFourVersion(modelId) ?: return false
    return version.family == "opus" && version.minor >= 7
}

private fun supportsAnthropicMessagesSampling(modelId: String): Boolean =
    !supportsAnthropicMessagesAdaptiveThinking(modelId)

private fun anthropicMessagesEffortOptions(modelId: String): List<String> {
    val version = claudeFourVersion(modelId)
    return buildList {
        add("")
        add("low")
        add("medium")
        add("high")
        if (version?.family == "opus" && version.minor >= 7) {
            add("xhigh")
        }
        if (version?.family == "opus" && version.minor >= 6) {
            add("max")
        }
    }
}

private fun canonicalAnthropicModelId(modelId: String): String =
    canonicalAnyRouterModelId(modelId).lowercase(Locale.US)

private data class ClaudeFourVersion(
    val family: String,
    val minor: Int,
)

private val ClaudeFourVersionRegex = Regex("^claude-(opus|sonnet|haiku)-4-(\\d+)(?:$|[-.].*)")

private fun claudeFourVersion(modelId: String): ClaudeFourVersion? {
    val normalizedModelId = canonicalAnthropicModelId(modelId)
    val match = ClaudeFourVersionRegex.find(normalizedModelId) ?: return null
    return ClaudeFourVersion(
        family = match.groupValues[1],
        minor = match.groupValues[2].toIntOrNull() ?: return null,
    )
}

fun LlmProviderConfig.parameterSupportForModel(modelId: String): ModelParameterSupport {
    val supportModelId = if (providerType == LlmProvider.AnyRouter) {
        latestAnyRouterRoutableModelId(modelId)
    } else {
        modelId
    }
    return modelCapabilities.find { it.modelId == supportModelId }?.parameters
        ?: inferModelParameterSupport(providerType, supportModelId)
}
