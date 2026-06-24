package lab.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import lab.app.data.LlmProvider
import lab.app.data.AppLanguage
import lab.app.data.AppSettings
import lab.app.data.LlmProviderConfig
import lab.app.data.inferModelParameterSupport
import lab.app.data.ModelParameterSupport
import lab.app.data.ModelCapability
import lab.app.data.LlmCustomHeader
import lab.app.data.LabModelInterfaceRoute
import lab.app.data.LabSystemInstructions
import lab.app.data.normalizeLlmTopK
import lab.app.data.normalizeLlmMaxTokensForModel
import lab.app.data.normalizeLlmTemperatureForModel
import lab.app.data.normalizeLlmTopP
import lab.app.data.normalizeLlmPenalty
import lab.app.data.normalizeLlmStopSequencesForModel
import lab.app.data.maxLlmStopSequencesForModel
import lab.app.data.maxLlmTemperatureForModel
import lab.app.data.LlmTopKRangeLabel
import lab.app.data.llmMaxTokensRangeLabelForModel
import lab.app.data.LlmTemperatureRangeLabel
import lab.app.data.LlmTopPRangeLabel
import lab.app.data.LlmPenaltyRangeLabel
import lab.app.data.llmStopSequencesRangeLabelForModel
import lab.app.data.modelRouteReasonLabel
import lab.app.data.CodexCliMaxFeatureFlags
import lab.app.data.CodexCliSkippedFeatureFlags
import lab.app.data.DefaultLlmAnthropicMaxTokens
import lab.app.data.DefaultReasoningEffort
import lab.app.data.DefaultVerbosity
import lab.app.data.OpenAiChatInstructionRole
import lab.app.data.OpenAiResponsesLogprobsInclude
import lab.app.data.AnyRouterCodexOriginator
import lab.app.data.anyRouterClaudeBetaHeaderForModel
import lab.app.data.canonicalAnyRouterModelId
import lab.app.data.defaultModelIdsForProvider
import lab.app.data.isProviderSetupValid
import lab.app.data.isAnyRouterClaudeModel
import lab.app.data.isAnyRouterCodexModel
import lab.app.data.isValidProviderId
import lab.app.data.latestAnyRouterRoutableModelId
import lab.app.data.normalizeEnabledRoutableModelIds
import lab.app.data.normalizeRoutableModelIds
import lab.app.data.normalizeReasoningEffortForModel
import lab.app.data.reasoningEffortOptionsForModel
import lab.app.data.requiresApiKey
import lab.app.data.sanitizeProviderId
import lab.app.data.supportsAnthropicMessagesAdaptiveThinking
import lab.app.data.supportsAnthropicMessagesThinkingDisplay
import lab.app.data.supportsAnyRouterClaudeContextManagement
import lab.app.data.supportsAnyRouterClaudeEffort
import lab.app.data.supportsDeepSeekThinking
import lab.app.data.usesOfficialOpenAiEndpoint
import lab.app.data.verbosityOptionsForModel
import lab.app.data.withNormalizedModelRouting
import lab.app.ui.theme.LabOnSurface
import lab.app.ui.theme.LabOnSurfaceVariant
import lab.app.ui.theme.LabPrimary
import lab.app.ui.theme.LabOnPrimary
import lab.app.ui.theme.LabError
import lab.app.ui.theme.LabSurface
import lab.app.ui.theme.LabSurfaceHigh
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

private val OpenAiPreviewResponseFormatTypes = setOf("text", "json_object", "json_schema")
private val DeepSeekPreviewResponseFormatTypes = setOf("text", "json_object")
private val GeminiPreviewResponseMimeTypes = setOf("text/plain", "application/json")

internal data class ProviderParameterPreviewLine(
    val name: String,
    val value: String,
)

@Stable
class ProviderFormState internal constructor(
    private val existingConfig: LlmProviderConfig?,
    providerId: String,
    name: String,
    providerStorageValue: String,
    apiKey: String,
    baseUrl: String,
    modelId: String,
    customHeaders: List<LlmCustomHeader>,
    cachedModels: List<String>,
    modelCapabilities: List<ModelCapability>,
    enabledModelIds: List<String>,
    basicFunctionCallingCompatibilityMode: Boolean,
    openAiChatInstructionRole: OpenAiChatInstructionRole,
    temperature: String,
    topP: String,
    maxTokens: String,
    reasoningEffort: String,
    verbosity: String,
    topK: String,
    presencePenalty: String,
    frequencyPenalty: String,
    seed: String,
    stopSequences: String,
    extraBodyJson: String,
    providerIdManuallyEdited: Boolean = existingConfig != null,
    lastAutoGeneratedProviderId: String = providerId,
) {
    var providerId by mutableStateOf(providerId)
    var name by mutableStateOf(name)
    var providerStorageValue by mutableStateOf(providerStorageValue)
    var apiKey by mutableStateOf(apiKey)
    var baseUrl by mutableStateOf(baseUrl)
    var modelId by mutableStateOf(modelId)
    var customHeaders by mutableStateOf(customHeaders)
    var cachedModels by mutableStateOf(cachedModels)
    var modelCapabilities by mutableStateOf(modelCapabilities)
    var enabledModelIds by mutableStateOf(enabledModelIds)
    var basicFunctionCallingCompatibilityMode by mutableStateOf(basicFunctionCallingCompatibilityMode)
    var openAiChatInstructionRole by mutableStateOf(openAiChatInstructionRole)
    var temperature by mutableStateOf(temperature)
    var topP by mutableStateOf(topP)
    var maxTokens by mutableStateOf(maxTokens)
    var reasoningEffort by mutableStateOf(reasoningEffort)
    var verbosity by mutableStateOf(verbosity)
    var topK by mutableStateOf(topK)
    var presencePenalty by mutableStateOf(presencePenalty)
    var frequencyPenalty by mutableStateOf(frequencyPenalty)
    var seed by mutableStateOf(seed)
    var stopSequences by mutableStateOf(stopSequences)
    var extraBodyJson by mutableStateOf(extraBodyJson)
    var isFetchingModelsLocally by mutableStateOf(false)
    var isCheckingModelRoute by mutableStateOf(false)
    var modelRouteCheckResult by mutableStateOf("")
    private var providerIdManuallyEdited by mutableStateOf(providerIdManuallyEdited)
    private var lastAutoGeneratedProviderId by mutableStateOf(lastAutoGeneratedProviderId)

    val selectedProvider: LlmProvider
        get() = LlmProvider.fromStorage(providerStorageValue)

    val allModels: List<String>
        get() = normalizeRoutableModelIds(selectedProvider, cachedModels + manualModelIds)

    private val manualModelIds: List<String>
        get() = parseManualModelIds(modelId)

    private val enabledRoutableModelIds: List<String>
        get() = normalizeEnabledRoutableModelIds(
            providerType = selectedProvider,
            enabledModelIds = enabledModelIds,
            availableModelIds = allModels,
        )

    val effectiveModelId: String
        get() = enabledRoutableModelIds.firstOrNull { model -> allModels.contains(model) }
            ?: normalizeRoutableModelIds(selectedProvider, manualModelIds).firstOrNull()
            ?: allModels.firstOrNull().orEmpty()

    val effectiveParameterSupport: ModelParameterSupport
        get() {
            val supportModelId = if (selectedProvider == LlmProvider.AnyRouter) {
                latestAnyRouterRoutableModelId(effectiveModelId, allModels)
            } else {
                effectiveModelId
            }
            return modelCapabilities.firstOrNull { it.modelId == supportModelId }?.parameters
                ?: inferModelParameterSupport(selectedProvider, supportModelId)
        }

    val isCurrentlyEnabled: Boolean
        get() = existingConfig?.isEnabled ?: true

    val isProviderIdManuallyEdited: Boolean
        get() = providerIdManuallyEdited

    val currentAutoGeneratedProviderId: String
        get() = lastAutoGeneratedProviderId

    fun updateName(value: String) {
        name = value
        updateAutoGeneratedProviderId()
    }

    fun setProviderIdFromUser(value: String) {
        providerId = value
        providerIdManuallyEdited = value.isNotBlank() && value != lastAutoGeneratedProviderId
    }

    fun isValid(existingProviderIds: Set<String>): Boolean {
        val trimmedProviderId = providerId.trim()
        val currentProviderId = existingConfig?.providerId.orEmpty()
        val providerIdAvailable = trimmedProviderId !in (existingProviderIds - setOf(currentProviderId))
        return providerIdAvailable &&
            isValidProviderId(trimmedProviderId) &&
            isValidExtraBodyJson(extraBodyJson) &&
            isProviderSetupValid(
                provider = selectedProvider,
                apiKey = apiKey,
                baseUrl = baseUrl,
                modelId = effectiveModelId,
            )
    }

    fun providerIdError(
        existingProviderIds: Set<String>,
        isChinese: Boolean = false,
    ): String =
        providerIdValidationError(
            providerId = providerId,
            existingProviderIds = existingProviderIds,
            currentProviderId = existingConfig?.providerId.orEmpty(),
            isChinese = isChinese,
        )

    fun applyProviderDefaults(newProvider: LlmProvider) {
        val previousProvider = selectedProvider
        val previousDefaultModels = defaultModelIdsForProvider(previousProvider)
        val nextDefaultModels = defaultModelIdsForProvider(newProvider)
        val currentManualModels = parseManualModelIds(modelId)
        val shouldReplaceModels = currentManualModels.isEmpty() ||
            currentManualModels == previousDefaultModels ||
            currentManualModels == listOf(previousProvider.defaultModelId)

        providerStorageValue = newProvider.storageValue
        if (baseUrl.isBlank() || baseUrl.trim() == previousProvider.defaultBaseUrl) {
            baseUrl = newProvider.defaultBaseUrl
        }
        if (shouldReplaceModels) {
            modelId = nextDefaultModels.joinToString("\n")
            cachedModels = emptyList()
            modelCapabilities = emptyList()
            enabledModelIds = normalizeRoutableModelIds(newProvider, nextDefaultModels)
        }
        if (!providerIdManuallyEdited) {
            updateAutoGeneratedProviderId()
        } else if (providerId.isBlank() || providerId.trim() == previousProvider.storageValue) {
            providerId = newProvider.storageValue
        }
    }

    private fun updateAutoGeneratedProviderId() {
        if (providerIdManuallyEdited) return
        val generatedProviderId = name.sanitizeProviderId().ifBlank { selectedProvider.storageValue }
        providerId = generatedProviderId
        lastAutoGeneratedProviderId = generatedProviderId
    }

    fun setModelEnabled(
        model: String,
        enabled: Boolean,
    ) {
        val normalizedModel = model.trim()
        enabledModelIds = if (enabled) {
            normalizeModelIds(enabledModelIds + normalizedModel)
        } else {
            enabledModelIds.filterNot { it == normalizedModel }
        }
    }

    fun applyFetchedModels(
        models: List<String>,
        capabilities: List<ModelCapability>,
    ) {
        val normalizedCurrent = allModels.toSet()
        val normalizedModels = models
            .map(String::trim)
            .filter(String::isNotEmpty)
            .distinct()
        cachedModels = normalizedModels
        val capabilityMap = (modelCapabilities + capabilities).associateBy { it.modelId }
        modelCapabilities = normalizedModels.map { model ->
            capabilityMap[model] ?: ModelCapability(
                modelId = model,
                parameters = inferModelParameterSupport(selectedProvider, model),
            )
        }
        val availableModels = normalizeRoutableModelIds(selectedProvider, normalizedModels + manualModelIds)
        val newlyFetchedModels = normalizedModels.filter { model -> !normalizedCurrent.contains(model) }
        enabledModelIds = normalizeEnabledRoutableModelIds(
            providerType = selectedProvider,
            enabledModelIds = enabledModelIds + newlyFetchedModels,
            availableModelIds = availableModels,
        )
            .filter(availableModels::contains)
    }

    fun addCustomHeader() {
        customHeaders = customHeaders + LlmCustomHeader("", "")
    }

    fun updateCustomHeader(
        index: Int,
        name: String = customHeaders.getOrNull(index)?.name.orEmpty(),
        value: String = customHeaders.getOrNull(index)?.value.orEmpty(),
    ) {
        customHeaders = customHeaders.mapIndexed { headerIndex, header ->
            if (headerIndex == index) {
                header.copy(name = name, value = value)
            } else {
                header
            }
        }
    }

    fun removeCustomHeader(index: Int) {
        customHeaders = customHeaders.filterIndexed { headerIndex, _ -> headerIndex != index }
    }

    fun buildConfig(): LlmProviderConfig = LlmProviderConfig(
        id = existingConfig?.id ?: UUID.randomUUID().toString(),
        providerId = providerId.trim().sanitizeProviderId(),
        name = name.trim().ifBlank { selectedProvider.displayName },
        providerType = selectedProvider,
        apiKey = apiKey.trim(),
        baseUrl = baseUrl.trim(),
        modelId = effectiveModelId.ifBlank { selectedProvider.defaultModelId },
        manualModelIds = normalizeEnabledRoutableModelIds(
            providerType = selectedProvider,
            enabledModelIds = manualModelIds,
            availableModelIds = allModels,
        )
            .filter(allModels::contains),
        customHeaders = customHeaders
            .map { header -> LlmCustomHeader(header.name.trim(), header.value) }
            .filter { header -> header.name.isNotBlank() },
        cachedModels = normalizeRoutableModelIds(selectedProvider, cachedModels),
        modelCapabilities = allModels.map { model ->
            modelCapabilities.firstOrNull { it.modelId == model } ?: ModelCapability(
                modelId = model,
                parameters = inferModelParameterSupport(selectedProvider, model),
            )
        },
        enabledModelIds = enabledRoutableModelIds
            .filter { allModels.contains(it) }
            .distinct(),
        isEnabled = existingConfig?.isEnabled ?: true,
        basicFunctionCallingCompatibilityMode = basicFunctionCallingCompatibilityMode,
        openAiChatInstructionRole = openAiChatInstructionRole,
        temperature = normalizeLlmTemperatureForModel(selectedProvider, effectiveModelId.ifBlank { selectedProvider.defaultModelId }, temperature.toDoubleOrNull()).takeIf { effectiveParameterSupport.temperature },
        topP = normalizeLlmTopP(topP.toDoubleOrNull()).takeIf { effectiveParameterSupport.topP },
        maxTokens = normalizeLlmMaxTokensForModel(
            selectedProvider,
            effectiveModelId.ifBlank { selectedProvider.defaultModelId },
            maxTokens.toIntOrNull(),
        ).takeIf { effectiveParameterSupport.maxTokens },
        reasoningEffort = if (effectiveParameterSupport.reasoningEffort) {
            normalizeReasoningEffortForModel(
                provider = selectedProvider,
                modelId = effectiveModelId.ifBlank { selectedProvider.defaultModelId },
                requestedEffort = reasoningEffort,
            )
        } else {
            ""
        },
        verbosity = verbosity.trim().takeIf { effectiveParameterSupport.verbosity }.orEmpty(),
        topK = normalizeLlmTopK(topK.toIntOrNull()).takeIf { effectiveParameterSupport.topK },
        presencePenalty = normalizeLlmPenalty(presencePenalty.toDoubleOrNull()).takeIf { effectiveParameterSupport.presencePenalty },
        frequencyPenalty = normalizeLlmPenalty(frequencyPenalty.toDoubleOrNull()).takeIf { effectiveParameterSupport.frequencyPenalty },
        seed = seed.toIntOrNull()?.takeIf { effectiveParameterSupport.seed },
        stopSequences = normalizeLlmStopSequencesForModel(
            selectedProvider,
            effectiveModelId.ifBlank { selectedProvider.defaultModelId },
            parseStopSequences(stopSequences),
        ).takeIf { effectiveParameterSupport.stopSequences }.orEmpty(),
        extraBodyJson = extraBodyJson.trim(),
        createdAtMillis = existingConfig?.createdAtMillis ?: System.currentTimeMillis(),
    )

    companion object {
        fun fromConfig(existingConfig: LlmProviderConfig?): ProviderFormState {
            val normalizedExistingConfig = existingConfig?.withNormalizedModelRouting()
            val initialProvider = normalizedExistingConfig?.providerType ?: LlmProvider.OpenAiCompatible
            val initialModelId = normalizedExistingConfig?.modelId ?: initialProvider.defaultModelId
            val initialManualModels = normalizedExistingConfig?.manualModelIds
                ?.takeIf { it.isNotEmpty() }
                ?: defaultModelIdsForProvider(initialProvider)
            val initialModels = normalizeRoutableModelIds(
                providerType = initialProvider,
                modelIds = normalizedExistingConfig?.cachedModels.orEmpty() + initialManualModels,
            )
            val initialEnabledModels = if (normalizedExistingConfig != null) {
                normalizeEnabledRoutableModelIds(
                    providerType = initialProvider,
                    enabledModelIds = normalizedExistingConfig.enabledModelIds,
                    availableModelIds = initialModels,
                )
                    .filter { initialModels.contains(it) }
                    .distinct()
            } else {
                normalizeRoutableModelIds(initialProvider, initialManualModels)
            }
            return ProviderFormState(
                existingConfig = normalizedExistingConfig,
                providerId = normalizedExistingConfig?.providerId ?: initialProvider.storageValue,
                name = normalizedExistingConfig?.name.orEmpty(),
                providerStorageValue = initialProvider.storageValue,
                apiKey = normalizedExistingConfig?.apiKey.orEmpty(),
                baseUrl = normalizedExistingConfig?.baseUrl ?: initialProvider.defaultBaseUrl,
                modelId = initialManualModels.joinToString("\n"),
                customHeaders = normalizedExistingConfig?.customHeaders.orEmpty(),
                cachedModels = normalizedExistingConfig?.cachedModels.orEmpty(),
                modelCapabilities = normalizedExistingConfig?.modelCapabilities.orEmpty(),
                enabledModelIds = initialEnabledModels,
                basicFunctionCallingCompatibilityMode =
                    normalizedExistingConfig?.basicFunctionCallingCompatibilityMode ?: false,
                openAiChatInstructionRole =
                    normalizedExistingConfig?.openAiChatInstructionRole ?: OpenAiChatInstructionRole.Auto,
                temperature = normalizedExistingConfig?.temperature?.toString().orEmpty(),
                topP = normalizedExistingConfig?.topP?.toString().orEmpty(),
                maxTokens = normalizedExistingConfig?.maxTokens?.toString().orEmpty(),
                reasoningEffort = normalizedExistingConfig?.reasoningEffort ?: DefaultReasoningEffort,
                verbosity = normalizedExistingConfig?.verbosity ?: DefaultVerbosity,
                topK = normalizedExistingConfig?.topK?.toString().orEmpty(),
                presencePenalty = normalizedExistingConfig?.presencePenalty?.toString().orEmpty(),
                frequencyPenalty = normalizedExistingConfig?.frequencyPenalty?.toString().orEmpty(),
                seed = normalizedExistingConfig?.seed?.toString().orEmpty(),
                stopSequences = normalizedExistingConfig?.stopSequences.orEmpty().joinToString("\n"),
                extraBodyJson = normalizedExistingConfig?.extraBodyJson.orEmpty(),
            )
        }
    }
}

@Composable
fun rememberProviderFormState(
    existingConfig: LlmProviderConfig?,
): ProviderFormState = rememberSaveable(
    existingConfig?.id,
    saver = providerFormStateSaver(existingConfig),
) {
    ProviderFormState.fromConfig(existingConfig)
}

internal fun providerIdValidationError(
    providerId: String,
    existingProviderIds: Set<String>,
    currentProviderId: String,
    isChinese: Boolean = false,
): String {
    val trimmedProviderId = providerId.trim()
    val providerIdAlreadyUsed = trimmedProviderId in (existingProviderIds - setOf(currentProviderId))
    return when {
        trimmedProviderId.isBlank() -> if (isChinese) "提供方 ID 必填。" else "Provider ID is required."
        !isValidProviderId(trimmedProviderId) -> if (isChinese) "只能使用小写字母、数字和下划线。" else "Use lowercase letters, numbers, and underscores only."
        providerIdAlreadyUsed -> if (isChinese) "此提供方 ID 已被使用。" else "This provider ID is already in use."
        else -> ""
    }
}

private fun providerFormText(
    isChinese: Boolean,
    english: String,
    chinese: String,
): String = if (isChinese) chinese else english

@Composable
fun ProviderConfigurationForm(
    state: ProviderFormState,
    existingProviderIds: Set<String>,
    isFetchingModels: Boolean,
    onFetchModels: (LlmProviderConfig, (List<String>, List<ModelCapability>) -> Unit) -> Unit,
    onTestModelRoute: (LlmProviderConfig, (String) -> Unit) -> Unit = { _, onComplete ->
        onComplete("Route check is available after saving this provider.")
    },
    modifier: Modifier = Modifier,
    cardColor: Color = LabSurfaceHigh,
) {
    val strings = rememberLabStrings()
    val isChinese = strings.appLanguage == AppLanguage.SimplifiedChinese
    val selectedProvider = state.selectedProvider
    val providerIdError = state.providerIdError(existingProviderIds, isChinese)
    val extraBodyJsonError = if (isValidExtraBodyJson(state.extraBodyJson)) {
        ""
    } else {
        providerFormText(
            isChinese,
            "Extra JSON body parameters must be a valid JSON object.",
            "额外 JSON 请求体参数必须是有效 JSON 对象。",
        )
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ProviderFormCard(cardColor = cardColor) {
            ProviderFormTextField(
                label = providerFormText(isChinese, "Provider name", "提供方名称"),
                value = state.name,
                onValueChange = state::updateName,
            )
            ProviderFormDivider()
            ProviderFormTextField(
                label = providerFormText(isChinese, "Provider ID", "提供方 ID"),
                value = state.providerId,
                onValueChange = state::setProviderIdFromUser,
            )
        }

        if (providerIdError.isNotBlank()) {
            Text(
                text = providerIdError,
                style = MaterialTheme.typography.bodySmall,
                color = LabError,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }

        ProviderFormCard(cardColor = cardColor) {
            ProviderFormDropdownField(
                label = providerFormText(isChinese, "Request format", "请求格式"),
                selectedValue = selectedProvider.displayName,
                options = LlmProvider.entries,
                onSelected = state::applyProviderDefaults,
                chooseProviderLabel = providerFormText(isChinese, "Choose provider", "选择提供方"),
            )
        }

        Text(
            text = when (selectedProvider) {
                LlmProvider.OpenAiResponses -> providerFormText(isChinese, "Use OpenAI-compatible /responses endpoints.", "使用 OpenAI 兼容的 /responses 端点。")
                LlmProvider.OpenAiCompatible -> providerFormText(isChinese, "Use OpenAI-compatible /chat/completions endpoints.", "使用 OpenAI 兼容的 /chat/completions 端点。")
                LlmProvider.VertexExpress -> providerFormText(isChinese, "Use Gemini GenerateContent endpoints.", "使用 Gemini GenerateContent 端点。")
                LlmProvider.AnthropicMessages -> providerFormText(isChinese, "Use Anthropic-compatible /messages endpoints.", "使用 Anthropic 兼容的 /messages 端点。")
                LlmProvider.GrokChat -> providerFormText(isChinese, "Use xAI Grok /chat/completions endpoints.", "使用 xAI Grok /chat/completions 端点。")
                LlmProvider.DeepSeekChat -> providerFormText(isChinese, "Use official DeepSeek /chat/completions endpoints.", "使用 DeepSeek 官方 /chat/completions 端点。")
                LlmProvider.AnyRouter -> providerFormText(isChinese, "Use AnyRouter for Codex, Claude, and chat-compatible routes.", "使用 AnyRouter 连接 Codex、Claude 和聊天兼容路由。")
                LlmProvider.CodexCli -> providerFormText(isChinese, "Use the installed Termux Codex CLI and its configured provider.", "使用已安装的 Termux Codex CLI 及其已配置提供方。")
            },
            style = MaterialTheme.typography.bodySmall,
            color = LabOnSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )

        ProviderFormCard(cardColor = cardColor) {
            ProviderCompatibilityModeField(
                enabled = state.basicFunctionCallingCompatibilityMode,
                onEnabledChange = { state.basicFunctionCallingCompatibilityMode = it },
                isChinese = isChinese,
            )
            ProviderFormDivider()
            ProviderChatInstructionRoleField(
                value = state.openAiChatInstructionRole,
                onValueChange = { state.openAiChatInstructionRole = it },
                isChinese = isChinese,
            )
        }

        Text(
            text = providerFormText(
                isChinese,
                "Compatibility mode adjusts tool schema. Chat instruction role controls messages.system or messages.developer on chat/completions routes.",
                "兼容模式调整工具结构。聊天指令角色控制 chat/completions 路由使用 messages.system 或 messages.developer。",
            ),
            style = MaterialTheme.typography.bodySmall,
            color = LabOnSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )

        ProviderFormCard(cardColor = cardColor) {
            ProviderFormTextField(
                label = providerFormText(isChinese, "API Key", "接口密钥"),
                value = state.apiKey,
                onValueChange = { state.apiKey = it },
            )
            ProviderFormDivider()
            ProviderFormTextField(
                label = providerFormText(isChinese, "Base URL", "基础地址"),
                value = state.baseUrl,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                onValueChange = { state.baseUrl = it },
            )
            ProviderFormDivider()
            ProviderFormTextField(
                label = providerFormText(isChinese, "Manual model IDs", "手动模型 ID"),
                value = state.modelId,
                onValueChange = { state.modelId = it },
            )
            ProviderFormDivider()
            ProviderGenerationParamsField(
                provider = selectedProvider,
                baseUrl = state.baseUrl,
                modelId = state.effectiveModelId,
                availableModelIds = state.allModels,
                openAiChatInstructionRole = state.openAiChatInstructionRole,
                temperature = state.temperature,
                onTemperatureChange = { state.temperature = it },
                topP = state.topP,
                onTopPChange = { state.topP = it },
                maxTokens = state.maxTokens,
                onMaxTokensChange = { state.maxTokens = it },
                reasoningEffort = state.reasoningEffort,
                onReasoningEffortChange = { state.reasoningEffort = it },
                verbosity = state.verbosity,
                onVerbosityChange = { state.verbosity = it },
                topK = state.topK,
                onTopKChange = { state.topK = it },
                presencePenalty = state.presencePenalty,
                onPresencePenaltyChange = { state.presencePenalty = it },
                frequencyPenalty = state.frequencyPenalty,
                onFrequencyPenaltyChange = { state.frequencyPenalty = it },
                seed = state.seed,
                onSeedChange = { state.seed = it },
                stopSequences = state.stopSequences,
                onStopSequencesChange = { state.stopSequences = it },
                extraBodyJson = state.extraBodyJson,
                onExtraBodyJsonChange = { state.extraBodyJson = it },
                support = state.effectiveParameterSupport,
                isChinese = isChinese,
            )
            ProviderFormDivider()
            ProviderFormTextField(
                label = providerFormText(isChinese, "Extra JSON body parameters (optional)", "额外 JSON 请求体参数（可选）"),
                value = state.extraBodyJson,
                onValueChange = { state.extraBodyJson = it },
            )
            if (extraBodyJsonError.isNotBlank()) {
                Text(
                    text = extraBodyJsonError,
                    style = MaterialTheme.typography.bodySmall,
                    color = LabError,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            ProviderFormDivider()
            ProviderModelListField(
                models = state.allModels,
                enabledModelIds = state.enabledModelIds,
                selectedModel = state.effectiveModelId,
                isFetchingModels = state.isFetchingModelsLocally || isFetchingModels,
                isCheckingModelRoute = state.isCheckingModelRoute,
                routeCheckResult = state.modelRouteCheckResult,
                parameterSupportForModel = { model ->
                    val supportModel = if (state.selectedProvider == LlmProvider.AnyRouter) {
                        latestAnyRouterRoutableModelId(model, state.allModels)
                    } else {
                        model
                    }
                    state.modelCapabilities.firstOrNull { it.modelId == supportModel }?.parameters
                        ?: inferModelParameterSupport(state.selectedProvider, supportModel)
                },
                onToggleModel = state::setModelEnabled,
                onFetchModels = {
                    state.isFetchingModelsLocally = true
                    onFetchModels(state.buildConfig()) { models, capabilities ->
                        state.applyFetchedModels(models, capabilities)
                        state.isFetchingModelsLocally = false
                    }
                },
                onTestModelRoute = {
                    val modelId = state.effectiveModelId
                    if (modelId.isBlank()) {
                        state.modelRouteCheckResult = providerFormText(
                            isChinese,
                            "Choose or enter a model before testing the route.",
                            "请先选择或输入模型，再测试路由。",
                        )
                        return@ProviderModelListField
                    }
                    state.isCheckingModelRoute = true
                    state.modelRouteCheckResult = providerFormText(
                        isChinese,
                        "Checking route for $modelId...",
                        "正在检查 $modelId 路由...",
                    )
                    onTestModelRoute(state.buildConfig()) { result ->
                        state.modelRouteCheckResult = result
                        state.isCheckingModelRoute = false
                    }
                },
                isChinese = isChinese,
            )
            ProviderFormDivider()
            ProviderCustomHeadersField(
                headers = state.customHeaders,
                onAddHeader = state::addCustomHeader,
                onUpdateHeader = state::updateCustomHeader,
                onRemoveHeader = state::removeCustomHeader,
                isChinese = isChinese,
            )
        }

        Text(
            text = if (selectedProvider.requiresApiKey(state.baseUrl)) {
                providerFormText(
                    isChinese,
                    "Enabled models appear in the chat model picker. This request format requires an API key.",
                    "已启用模型会显示在聊天模型选择器中。此请求格式需要接口密钥。",
                )
            } else {
                providerFormText(
                    isChinese,
                    "Enabled models appear in the chat model picker. Refresh loads models from the provider API.",
                    "已启用模型会显示在聊天模型选择器中。刷新会从提供方接口加载模型。",
                )
            },
            style = MaterialTheme.typography.bodySmall,
            color = LabOnSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}

private fun providerFormStateSaver(
    existingConfig: LlmProviderConfig?,
): Saver<ProviderFormState, Any> = listSaver(
    save = { state -> saveProviderFormStateForRestore(state) },
    restore = { restored -> restoreProviderFormStateFromSaved(existingConfig, restored) },
)

internal fun saveProviderFormStateForRestore(state: ProviderFormState): List<Any> = listOf(
    state.providerId,
    state.name,
    state.providerStorageValue,
    state.apiKey,
    state.baseUrl,
    state.modelId,
    state.customHeaders.map { listOf(it.name, it.value) },
    state.cachedModels,
    state.modelCapabilities.map { capability ->
        listOf(
            capability.modelId,
            capability.parameters.temperature,
            capability.parameters.topP,
            capability.parameters.maxTokens,
            capability.parameters.reasoningEffort,
            capability.parameters.topK,
            capability.parameters.presencePenalty,
            capability.parameters.frequencyPenalty,
            capability.parameters.seed,
            capability.parameters.stopSequences,
            capability.parameters.toolCalling,
            capability.parameters.parallelToolCalls,
            capability.parameters.verbosity,
        )
    },
    state.enabledModelIds,
    state.basicFunctionCallingCompatibilityMode,
    state.temperature,
    state.topP,
    state.maxTokens,
    state.reasoningEffort,
    state.topK,
    state.presencePenalty,
    state.frequencyPenalty,
    state.seed,
    state.stopSequences,
    state.extraBodyJson,
    state.verbosity,
    state.isProviderIdManuallyEdited,
    state.currentAutoGeneratedProviderId,
    state.openAiChatInstructionRole.storageValue,
)

internal fun restoreProviderFormStateFromSaved(
    existingConfig: LlmProviderConfig?,
    restored: List<Any>,
): ProviderFormState {
    @Suppress("UNCHECKED_CAST")
    val customHeadersIndex = 6
    val hasCustomHeaders = restored.size >= 12
    val hasModelCapabilities = restored.size >= 16 ||
        ((restored.getOrNull(8) as? List<*>)?.firstOrNull() is List<*>)
    val modelIndexOffset = if (hasCustomHeaders) 1 else 0
    val capabilityIndexOffset = if (hasModelCapabilities) 1 else 0
    val restoredCustomHeaders = if (hasCustomHeaders) {
        (restored[customHeadersIndex] as List<*>)
            .mapNotNull { item ->
                val values = item as? List<*> ?: return@mapNotNull null
                LlmCustomHeader(
                    name = values.getOrNull(0) as? String ?: "",
                    value = values.getOrNull(1) as? String ?: "",
                )
            }
    } else {
        existingConfig?.customHeaders.orEmpty()
    }
    val restoredCapabilities = if (hasModelCapabilities) {
        (restored[8] as List<*>)
            .mapNotNull { item ->
                val values = item as? List<*> ?: return@mapNotNull null
                val modelId = values.getOrNull(0) as? String ?: return@mapNotNull null
                val hasExtendedCapabilities = values.size >= 12
                ModelCapability(
                    modelId = modelId,
                    parameters = ModelParameterSupport(
                        temperature = values.getOrNull(1) as? Boolean ?: true,
                        topP = values.getOrNull(2) as? Boolean ?: true,
                        maxTokens = values.getOrNull(3) as? Boolean ?: true,
                        reasoningEffort = values.getOrNull(4) as? Boolean ?: true,
                        verbosity = if (values.size >= 13) values.getOrNull(12) as? Boolean ?: false else false,
                        topK = if (hasExtendedCapabilities) values.getOrNull(5) as? Boolean ?: false else false,
                        presencePenalty = if (hasExtendedCapabilities) values.getOrNull(6) as? Boolean ?: false else false,
                        frequencyPenalty = if (hasExtendedCapabilities) values.getOrNull(7) as? Boolean ?: false else false,
                        seed = if (hasExtendedCapabilities) values.getOrNull(8) as? Boolean ?: false else false,
                        stopSequences = if (hasExtendedCapabilities) values.getOrNull(9) as? Boolean ?: false else false,
                        toolCalling = values.getOrNull(if (hasExtendedCapabilities) 10 else 5) as? Boolean ?: true,
                        parallelToolCalls = values.getOrNull(if (hasExtendedCapabilities) 11 else 6) as? Boolean ?: true,
                    ),
                )
            }
    } else {
        existingConfig?.modelCapabilities.orEmpty()
    }
    val advancedGenerationStartIndex = 13 + modelIndexOffset + capabilityIndexOffset
    val hasAdvancedGenerationFields = restored.hasAdvancedGenerationFields(advancedGenerationStartIndex)
    val hasExtraBodyJsonField = hasAdvancedGenerationFields && restored.getOrNull(advancedGenerationStartIndex + 5) is String
    val hasVerbosityField = hasExtraBodyJsonField && restored.getOrNull(advancedGenerationStartIndex + 6) is String
    val providerIdManuallyEditedIndex = when {
        hasVerbosityField -> advancedGenerationStartIndex + 7
        hasExtraBodyJsonField -> advancedGenerationStartIndex + 6
        hasAdvancedGenerationFields -> advancedGenerationStartIndex + 5
        else -> advancedGenerationStartIndex
    }
    return ProviderFormState(
        existingConfig = existingConfig,
        providerId = restored[0] as String,
        name = restored[1] as String,
        providerStorageValue = restored[2] as String,
        apiKey = restored[3] as String,
        baseUrl = restored[4] as String,
        modelId = restored[5] as String,
        customHeaders = restoredCustomHeaders,
        cachedModels = restored.getOrNull(6 + modelIndexOffset).asRestoredStringList(),
        modelCapabilities = restoredCapabilities,
        enabledModelIds = restored.getOrNull(7 + modelIndexOffset + capabilityIndexOffset).asRestoredStringList(),
        basicFunctionCallingCompatibilityMode = restored.getOrNull(8 + modelIndexOffset + capabilityIndexOffset) as? Boolean
            ?: existingConfig?.basicFunctionCallingCompatibilityMode
            ?: false,
        openAiChatInstructionRole = OpenAiChatInstructionRole.fromStorage(
            restored.getOrNull(providerIdManuallyEditedIndex + 2) as? String
                ?: existingConfig?.openAiChatInstructionRole?.storageValue
        ),
        temperature = restored.getOrNull(9 + modelIndexOffset + capabilityIndexOffset) as? String ?: existingConfig?.temperature?.toString().orEmpty(),
        topP = restored.getOrNull(10 + modelIndexOffset + capabilityIndexOffset) as? String ?: existingConfig?.topP?.toString().orEmpty(),
        maxTokens = restored.getOrNull(11 + modelIndexOffset + capabilityIndexOffset) as? String ?: existingConfig?.maxTokens?.toString().orEmpty(),
        reasoningEffort = restored.getOrNull(12 + modelIndexOffset + capabilityIndexOffset) as? String ?: existingConfig?.reasoningEffort ?: DefaultReasoningEffort,
        verbosity = if (hasVerbosityField) {
            restored.getOrNull(advancedGenerationStartIndex + 6) as? String ?: existingConfig?.verbosity ?: DefaultVerbosity
        } else {
            existingConfig?.verbosity ?: DefaultVerbosity
        },
        topK = restored.getAdvancedGenerationString(advancedGenerationStartIndex, hasAdvancedGenerationFields, existingConfig?.topK?.toString().orEmpty()),
        presencePenalty = restored.getAdvancedGenerationString(advancedGenerationStartIndex + 1, hasAdvancedGenerationFields, existingConfig?.presencePenalty?.toString().orEmpty()),
        frequencyPenalty = restored.getAdvancedGenerationString(advancedGenerationStartIndex + 2, hasAdvancedGenerationFields, existingConfig?.frequencyPenalty?.toString().orEmpty()),
        seed = restored.getAdvancedGenerationString(advancedGenerationStartIndex + 3, hasAdvancedGenerationFields, existingConfig?.seed?.toString().orEmpty()),
        stopSequences = restored.getAdvancedGenerationString(advancedGenerationStartIndex + 4, hasAdvancedGenerationFields, existingConfig?.stopSequences.orEmpty().joinToString("\n")),
        extraBodyJson = restored.getAdvancedGenerationString(advancedGenerationStartIndex + 5, hasExtraBodyJsonField, existingConfig?.extraBodyJson.orEmpty()),
        providerIdManuallyEdited = restored.getOrNull(providerIdManuallyEditedIndex) as? Boolean
            ?: (existingConfig != null),
        lastAutoGeneratedProviderId = restored.getOrNull(providerIdManuallyEditedIndex + 1) as? String
            ?: restored[0] as String,
    )
}

internal fun parseManualModelIds(value: String): List<String> =
    normalizeModelIds(value.split('\n', ',', ';').map(String::trim))

internal fun parseStopSequences(value: String): List<String> =
    normalizeModelIds(value.split('\n', ',', ';').map(String::trim))

internal fun isValidExtraBodyJson(value: String): Boolean {
    val trimmed = value.trim()
    if (trimmed.isBlank()) return true
    return runCatching { JSONObject(trimmed) }.isSuccess
}

private fun Any?.asRestoredStringList(): List<String> =
    (this as? List<*>)
        ?.mapNotNull { it as? String }
        .orEmpty()

private fun List<Any>.hasAdvancedGenerationFields(firstAdvancedIndex: Int): Boolean =
    getOrNull(firstAdvancedIndex) is String &&
        getOrNull(firstAdvancedIndex + 1) is String &&
        getOrNull(firstAdvancedIndex + 2) is String &&
        getOrNull(firstAdvancedIndex + 3) is String &&
        getOrNull(firstAdvancedIndex + 4) is String

private fun List<Any>.getAdvancedGenerationString(
    index: Int,
    hasAdvancedGenerationFields: Boolean,
    fallback: String,
): String = if (hasAdvancedGenerationFields) {
    getOrNull(index) as? String ?: fallback
} else {
    fallback
}

private fun normalizeModelIds(values: List<String>): List<String> =
    values
        .map(String::trim)
        .filter(String::isNotEmpty)
        .distinct()

@Composable
private fun ProviderCompatibilityModeField(
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    isChinese: Boolean,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .labClickable(haptic = LabHaptic.Confirm) { onEnabledChange(!enabled) }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = providerFormText(isChinese, "Basic tool compatibility", "基础工具兼容"),
                style = MaterialTheme.typography.bodyLarge,
                color = LabOnSurface,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (enabled) {
                    providerFormText(isChinese, "On", "开启")
                } else {
                    providerFormText(isChinese, "Off", "关闭")
                },
                style = MaterialTheme.typography.bodySmall,
                color = LabOnSurfaceVariant,
            )
        }
        Switch(
            checked = enabled,
            onCheckedChange = onEnabledChange,
        )
    }
}

@Composable
private fun ProviderChatInstructionRoleField(
    value: OpenAiChatInstructionRole,
    onValueChange: (OpenAiChatInstructionRole) -> Unit,
    isChinese: Boolean,
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedLabel = chatInstructionRoleLabel(value, isChinese)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .labClickable(haptic = LabHaptic.Confirm) { expanded = true }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = providerFormText(isChinese, "Chat instruction role", "聊天指令角色"),
                style = MaterialTheme.typography.bodyLarge,
                color = LabOnSurface,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = selectedLabel,
                style = MaterialTheme.typography.bodySmall,
                color = LabOnSurfaceVariant,
            )
        }
        Box {
            Icon(
                imageVector = Icons.Rounded.ArrowDropDown,
                contentDescription = providerFormText(isChinese, "Choose role", "选择角色"),
                tint = LabOnSurfaceVariant,
            )
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier.background(LabSurface),
            ) {
                OpenAiChatInstructionRole.entries.forEach { role ->
                    DropdownMenuItem(
                        text = {
                            Column {
                                Text(chatInstructionRoleLabel(role, isChinese), color = LabOnSurface)
                                Text(
                                    text = chatInstructionRoleDescription(role, isChinese),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = LabOnSurfaceVariant,
                                )
                            }
                        },
                        trailingIcon = if (role == value) {
                            { Icon(Icons.Rounded.Check, contentDescription = null, tint = LabPrimary) }
                        } else {
                            null
                        },
                        onClick = {
                            expanded = false
                            onValueChange(role)
                        },
                    )
                }
            }
        }
    }
}

private fun chatInstructionRoleLabel(
    role: OpenAiChatInstructionRole,
    isChinese: Boolean,
): String = when (role) {
    OpenAiChatInstructionRole.Auto -> providerFormText(isChinese, "Auto", "自动")
    OpenAiChatInstructionRole.System -> "system"
    OpenAiChatInstructionRole.Developer -> "developer"
}

private fun chatInstructionRoleDescription(
    role: OpenAiChatInstructionRole,
    isChinese: Boolean,
): String = when (role) {
    OpenAiChatInstructionRole.Auto -> providerFormText(
        isChinese,
        "Official OpenAI uses developer; compatible routes use system.",
        "OpenAI 官方使用 developer，兼容路由使用 system。",
    )
    OpenAiChatInstructionRole.System -> providerFormText(
        isChinese,
        "Force messages.system for strict compatible APIs.",
        "强制使用 messages.system，适合严格兼容接口。",
    )
    OpenAiChatInstructionRole.Developer -> providerFormText(
        isChinese,
        "Force messages.developer for APIs that support it.",
        "强制使用 messages.developer，适合支持该角色的接口。",
    )
}

@Composable
private fun ProviderFormCard(
    cardColor: Color,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(cardColor, RoundedCornerShape(20.dp)),
    ) {
        content()
    }
}

@Composable
private fun ProviderFormDivider() {
    Spacer(modifier = Modifier.height(8.dp))
}

@Composable
private fun ProviderFormTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
) {
    var fieldValue by rememberSaveable(label, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(value, selection = TextRange(value.length)))
    }

    LaunchedEffect(value) {
        if (value != fieldValue.text) {
            fieldValue = TextFieldValue(value, selection = TextRange(value.length))
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = LabOnSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(6.dp))
        BasicTextField(
            value = fieldValue,
            onValueChange = {
                fieldValue = it
                onValueChange(it.text)
            },
            modifier = Modifier.fillMaxWidth(),
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = LabOnSurface),
            cursorBrush = SolidColor(LabPrimary),
            keyboardOptions = keyboardOptions,
            decorationBox = { innerTextField ->
                Box {
                    if (fieldValue.text.isEmpty()) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyLarge,
                            color = LabOnSurfaceVariant.copy(alpha = 0.5f),
                        )
                    }
                    innerTextField()
                }
            },
        )
    }
}

@Composable
private fun ProviderFormDropdownField(
    label: String,
    selectedValue: String,
    options: List<LlmProvider>,
    onSelected: (LlmProvider) -> Unit,
    chooseProviderLabel: String,
) {
    var expanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .labClickable { expanded = true }
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = LabOnSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = selectedValue,
                style = MaterialTheme.typography.bodyLarge,
                color = LabOnSurface,
            )
            Icon(
                imageVector = Icons.Rounded.ArrowDropDown,
                contentDescription = chooseProviderLabel,
                tint = LabOnSurfaceVariant,
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.background(LabSurface),
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.displayName, color = LabOnSurface) },
                    trailingIcon = if (option.displayName == selectedValue) {
                        { Icon(Icons.Rounded.Check, contentDescription = null, tint = LabPrimary) }
                    } else {
                        null
                    },
                    onClick = {
                        expanded = false
                        onSelected(option)
                    },
                )
            }
        }
    }
}

@Composable
private fun ProviderGenerationParamsField(
    provider: LlmProvider,
    baseUrl: String,
    modelId: String,
    availableModelIds: List<String>,
    openAiChatInstructionRole: OpenAiChatInstructionRole,
    temperature: String,
    onTemperatureChange: (String) -> Unit,
    topP: String,
    onTopPChange: (String) -> Unit,
    maxTokens: String,
    onMaxTokensChange: (String) -> Unit,
    reasoningEffort: String,
    onReasoningEffortChange: (String) -> Unit,
    verbosity: String,
    onVerbosityChange: (String) -> Unit,
    topK: String,
    onTopKChange: (String) -> Unit,
    presencePenalty: String,
    onPresencePenaltyChange: (String) -> Unit,
    frequencyPenalty: String,
    onFrequencyPenaltyChange: (String) -> Unit,
    seed: String,
    onSeedChange: (String) -> Unit,
    stopSequences: String,
    onStopSequencesChange: (String) -> Unit,
    extraBodyJson: String,
    onExtraBodyJsonChange: (String) -> Unit,
    support: ModelParameterSupport,
    isChinese: Boolean,
) {
    val previewRoute = LabSystemInstructions.interfaceRouteFor(
        settings = AppSettings(
            provider = provider,
            baseUrl = baseUrl.trim().ifBlank { provider.defaultBaseUrl },
            modelId = modelId,
            openAiChatInstructionRole = openAiChatInstructionRole,
        ),
        availableModelIds = availableModelIds,
    )
    val previewModelId = previewRoute.effectiveModelId
    val wire = provider.resolveRequestPreviewWire(previewModelId)
    val previewLines = buildGenerationParameterPreviewLines(
        provider = provider,
        baseUrl = baseUrl,
        modelId = modelId,
        availableModelIds = availableModelIds,
        openAiChatInstructionRole = openAiChatInstructionRole,
        temperature = temperature,
        topP = topP,
        maxTokens = maxTokens,
        reasoningEffort = reasoningEffort,
        verbosity = verbosity,
        topK = topK,
        presencePenalty = presencePenalty,
        frequencyPenalty = frequencyPenalty,
        seed = seed,
        stopSequences = stopSequences,
        extraBodyJson = extraBodyJson,
        support = support,
    )
    val temperatureRangeLabel = if (maxLlmTemperatureForModel(provider, previewModelId) <= 1.0) {
        LlmTopPRangeLabel
    } else {
        LlmTemperatureRangeLabel
    }
    val temperatureOptions = if (maxLlmTemperatureForModel(provider, previewModelId) <= 1.0) {
        listOf("", "0", "0.2", "0.7", "1")
    } else {
        listOf("", "0", "0.2", "0.7", "1", "1.5", "2")
    }
    val maxTokensRangeLabel = llmMaxTokensRangeLabelForModel(provider, previewModelId)
    val maxTokensOptions = if (provider == LlmProvider.DeepSeekChat) {
        listOf("", "1024", "4096", "8192", "16384", "32768", "65536", "131072", "262144", "393216")
    } else {
        listOf("", "1024", "4096", "8192", "16384", "32768", "65536", "131072", "262144", "1048576")
    }
    val stopSequencesRangeLabel = llmStopSequencesRangeLabelForModel(provider, previewModelId)
    ProviderParameterSupportSummary(support = support, isChinese = isChinese)
    if (support.temperature) {
        ProviderPresetChoiceRow(
            label = providerFormText(isChinese, "Temperature presets", "温度预设"),
            selectedValue = temperature,
            options = temperatureOptions,
            onSelected = onTemperatureChange,
            isChinese = isChinese,
        )
        ProviderFormDivider()
        ProviderFormTextField(
            label = providerFormText(isChinese, "Temperature custom ($temperatureRangeLabel, optional)", "自定义温度（$temperatureRangeLabel，可选）"),
            value = temperature,
            onValueChange = onTemperatureChange,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
        ProviderFormDivider()
    }
    if (support.topP) {
        ProviderPresetChoiceRow(
            label = providerFormText(isChinese, "Top P presets", "Top P 预设"),
            selectedValue = topP,
            options = listOf("", "0.5", "0.8", "0.9", "1"),
            onSelected = onTopPChange,
            isChinese = isChinese,
        )
        ProviderFormDivider()
        ProviderFormTextField(
            label = providerFormText(isChinese, "Top P custom ($LlmTopPRangeLabel, optional)", "自定义 Top P（$LlmTopPRangeLabel，可选）"),
            value = topP,
            onValueChange = onTopPChange,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
        ProviderFormDivider()
    }
    if (support.maxTokens) {
        ProviderPresetChoiceRow(
            label = providerFormText(isChinese, "Max output presets", "最大输出预设"),
            selectedValue = maxTokens,
            options = maxTokensOptions,
            onSelected = onMaxTokensChange,
            isChinese = isChinese,
        )
        ProviderFormDivider()
        ProviderFormTextField(
            label = providerFormText(isChinese, "Max tokens custom ($maxTokensRangeLabel, optional)", "自定义最大 token（$maxTokensRangeLabel，可选）"),
            value = maxTokens,
            onValueChange = onMaxTokensChange,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        ProviderFormDivider()
    }
    if (support.reasoningEffort) {
        ProviderReasoningEffortField(
            provider = provider,
            modelId = modelId,
            value = reasoningEffort,
            onValueChange = onReasoningEffortChange,
            isChinese = isChinese,
        )
        ProviderFormDivider()
    }
    if (wire.supportsVisualDeepSeekThinking() && supportsDeepSeekThinking(previewModelId)) {
        val path = listOf("thinking", "type")
        ProviderStringDropdownField(
            label = providerFormText(isChinese, "Thinking mode", "思考模式"),
            selectedValue = extraBodyJsonStringValue(extraBodyJson, path).ifBlank { providerFormText(isChinese, "Default enabled", "默认开启") },
            options = listOf("", "enabled", "disabled"),
            optionLabel = { it.ifBlank { providerFormText(isChinese, "Default enabled", "默认开启") } },
            onSelected = { value ->
                onExtraBodyJsonChange(extraBodyJsonWithStringValue(extraBodyJson, path, value))
            },
            chooseValueLabel = providerFormText(isChinese, "Choose value", "选择值"),
        )
        ProviderFormDivider()
    }
    if (support.verbosity) {
        ProviderVerbosityField(
            provider = provider,
            modelId = modelId,
            value = verbosity,
            onValueChange = onVerbosityChange,
            isChinese = isChinese,
        )
        ProviderFormDivider()
    }
    if (wire.supportsVisualReasoningSummary()) {
        val path = wire.reasoningSummaryExtraPath()
        ProviderStringDropdownField(
            label = providerFormText(isChinese, "Reasoning summary", "推理摘要"),
            selectedValue = extraBodyJsonStringValue(extraBodyJson, path).ifBlank { providerFormText(isChinese, "Default", "默认") },
            options = listOf("", "auto", "concise", "detailed"),
            optionLabel = { it.ifBlank { providerFormText(isChinese, "Default", "默认") } },
            onSelected = { value ->
                onExtraBodyJsonChange(extraBodyJsonWithStringValue(extraBodyJson, path, value))
            },
            chooseValueLabel = providerFormText(isChinese, "Choose value", "选择值"),
        )
        ProviderFormDivider()
    }
    if (wire.supportsVisualAnthropicThinking() && supportsAnthropicMessagesAdaptiveThinking(previewModelId)) {
        ProviderStringDropdownField(
            label = providerFormText(isChinese, "Thinking mode", "思考模式"),
            selectedValue = extraBodyJsonStringValue(extraBodyJson, listOf("thinking", "type")).ifBlank {
                providerFormText(isChinese, "Default adaptive", "默认自适应")
            },
            options = listOf("", "adaptive"),
            optionLabel = { value ->
                value.ifBlank { providerFormText(isChinese, "Default adaptive", "默认自适应") }
            },
            onSelected = { value ->
                onExtraBodyJsonChange(extraBodyJsonWithStringValue(extraBodyJson, listOf("thinking", "type"), value))
            },
            chooseValueLabel = providerFormText(isChinese, "Choose value", "选择值"),
        )
        ProviderFormDivider()
        if (supportsAnthropicMessagesThinkingDisplay(previewModelId)) {
            ProviderStringDropdownField(
                label = providerFormText(isChinese, "Thinking display", "思考显示"),
                selectedValue = extraBodyJsonStringValue(extraBodyJson, listOf("thinking", "display")).ifBlank {
                    providerFormText(isChinese, "Default summarized", "默认摘要")
                },
                options = listOf("", "summarized"),
                optionLabel = { value ->
                    value.ifBlank { providerFormText(isChinese, "Default summarized", "默认摘要") }
                },
                onSelected = { value ->
                    onExtraBodyJsonChange(extraBodyJsonWithStringValue(extraBodyJson, listOf("thinking", "display"), value))
                },
                chooseValueLabel = providerFormText(isChinese, "Choose value", "选择值"),
            )
            ProviderFormDivider()
        }
    }
    if (wire.supportsVisualServiceTier()) {
        val path = listOf("service_tier")
        ProviderStringDropdownField(
            label = providerFormText(isChinese, "Service tier", "服务等级"),
            selectedValue = extraBodyJsonStringValue(extraBodyJson, path).ifBlank { providerFormText(isChinese, "Default", "默认") },
            options = wire.serviceTierOptions(),
            optionLabel = { it.ifBlank { providerFormText(isChinese, "Default", "默认") } },
            onSelected = { value ->
                onExtraBodyJsonChange(extraBodyJsonWithStringValue(extraBodyJson, path, value))
            },
            chooseValueLabel = providerFormText(isChinese, "Choose value", "选择值"),
        )
        ProviderFormDivider()
    }
    if (wire.supportsVisualResponseFormat()) {
        val path = wire.responseFormatExtraPath()
        ProviderStringDropdownField(
            label = providerFormText(isChinese, "Output format", "输出格式"),
            selectedValue = extraBodyJsonStringValue(extraBodyJson, path).ifBlank { providerFormText(isChinese, "Default", "默认") },
            options = wire.responseFormatOptions(),
            optionLabel = { wire.responseFormatOptionLabel(it, isChinese) },
            onSelected = { value ->
                onExtraBodyJsonChange(extraBodyJsonWithStringValue(extraBodyJson, path, value))
            },
            chooseValueLabel = providerFormText(isChinese, "Choose value", "选择值"),
        )
        ProviderFormDivider()
    }
    if (wire.supportsVisualTruncation()) {
        val path = listOf("truncation")
        ProviderStringDropdownField(
            label = providerFormText(isChinese, "Context truncation", "上下文截断"),
            selectedValue = extraBodyJsonStringValue(extraBodyJson, path).ifBlank { providerFormText(isChinese, "Default", "默认") },
            options = listOf("", "auto", "disabled"),
            optionLabel = { it.ifBlank { providerFormText(isChinese, "Default", "默认") } },
            onSelected = { value ->
                onExtraBodyJsonChange(extraBodyJsonWithStringValue(extraBodyJson, path, value))
            },
            chooseValueLabel = providerFormText(isChinese, "Choose value", "选择值"),
        )
        ProviderFormDivider()
    }
    if (wire.supportsVisualResponsesTopLogprobs()) {
        ProviderIntDropdownField(
            label = providerFormText(isChinese, "Top logprobs", "Top logprobs"),
            selectedValue = extraBodyJsonIntValue(extraBodyJson, listOf("top_logprobs")),
            options = listOf(null, 0, 1, 5, 10, 20),
            optionLabel = { value -> value?.toString() ?: providerFormText(isChinese, "Default", "默认") },
            onSelected = { value ->
                onExtraBodyJsonChange(extraBodyJsonWithIntValue(extraBodyJson, listOf("top_logprobs"), value))
            },
            chooseValueLabel = providerFormText(isChinese, "Choose value", "选择值"),
        )
        ProviderFormDivider()
    }
    if (wire.supportsVisualTokenLogprobs()) {
        ProviderBooleanDropdownField(
            label = providerFormText(isChinese, "Log probabilities", "输出概率"),
            selectedValue = extraBodyJsonBooleanValue(extraBodyJson, listOf("logprobs")),
            defaultLabel = providerFormText(isChinese, "Default off", "默认关闭"),
            onSelected = { value ->
                onExtraBodyJsonChange(extraBodyJsonWithBooleanValue(extraBodyJson, listOf("logprobs"), value))
            },
            chooseValueLabel = providerFormText(isChinese, "Choose value", "选择值"),
            isChinese = isChinese,
        )
        ProviderFormDivider()
        ProviderIntDropdownField(
            label = providerFormText(isChinese, "Top logprobs", "Top logprobs"),
            selectedValue = extraBodyJsonIntValue(extraBodyJson, listOf("top_logprobs")),
            options = listOf(null, 0, 1, 5, 10, 20),
            optionLabel = { value -> value?.toString() ?: providerFormText(isChinese, "Default", "默认") },
            onSelected = { value ->
                onExtraBodyJsonChange(extraBodyJsonWithIntValue(extraBodyJson, listOf("top_logprobs"), value))
            },
            chooseValueLabel = providerFormText(isChinese, "Choose value", "选择值"),
        )
        ProviderFormDivider()
    }
    if (wire.supportsVisualDeepSeekLogprobs()) {
        ProviderFormTextField(
            label = providerFormText(isChinese, "User ID (optional)", "用户 ID（可选）"),
            value = extraBodyJsonStringValue(extraBodyJson, listOf("user_id")),
            onValueChange = { value ->
                onExtraBodyJsonChange(extraBodyJsonWithStringValue(extraBodyJson, listOf("user_id"), value.toDeepSeekUserId()))
            },
        )
        ProviderFormDivider()
    }
    if (support.topK) {
        ProviderPresetChoiceRow(
            label = providerFormText(isChinese, "Top K presets", "Top K 预设"),
            selectedValue = topK,
            options = listOf("", "20", "32", "40", "64", "100"),
            onSelected = onTopKChange,
            isChinese = isChinese,
        )
        ProviderFormDivider()
        ProviderFormTextField(
            label = providerFormText(isChinese, "Top K custom ($LlmTopKRangeLabel, optional)", "自定义 Top K（$LlmTopKRangeLabel，可选）"),
            value = topK,
            onValueChange = onTopKChange,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        ProviderFormDivider()
    }
    if (support.presencePenalty) {
        ProviderPresetChoiceRow(
            label = providerFormText(isChinese, "Presence penalty presets", "存在惩罚预设"),
            selectedValue = presencePenalty,
            options = listOf("", "-2", "-1", "0", "0.5", "1", "2"),
            onSelected = onPresencePenaltyChange,
            isChinese = isChinese,
        )
        ProviderFormDivider()
        ProviderFormTextField(
            label = providerFormText(isChinese, "Presence penalty custom ($LlmPenaltyRangeLabel, optional)", "自定义存在惩罚（$LlmPenaltyRangeLabel，可选）"),
            value = presencePenalty,
            onValueChange = onPresencePenaltyChange,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
        ProviderFormDivider()
    }
    if (support.frequencyPenalty) {
        ProviderPresetChoiceRow(
            label = providerFormText(isChinese, "Frequency penalty presets", "频率惩罚预设"),
            selectedValue = frequencyPenalty,
            options = listOf("", "-2", "-1", "0", "0.5", "1", "2"),
            onSelected = onFrequencyPenaltyChange,
            isChinese = isChinese,
        )
        ProviderFormDivider()
        ProviderFormTextField(
            label = providerFormText(isChinese, "Frequency penalty custom ($LlmPenaltyRangeLabel, optional)", "自定义频率惩罚（$LlmPenaltyRangeLabel，可选）"),
            value = frequencyPenalty,
            onValueChange = onFrequencyPenaltyChange,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
        ProviderFormDivider()
    }
    if (support.seed) {
        ProviderPresetChoiceRow(
            label = providerFormText(isChinese, "Seed presets", "随机种子预设"),
            selectedValue = seed,
            options = listOf("", "1", "42", "1234"),
            onSelected = onSeedChange,
            isChinese = isChinese,
        )
        ProviderFormDivider()
        ProviderFormTextField(
            label = providerFormText(isChinese, "Seed custom (optional)", "自定义随机种子（可选）"),
            value = seed,
            onValueChange = onSeedChange,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        ProviderFormDivider()
    }
    if (support.stopSequences) {
        ProviderFormTextField(
            label = providerFormText(isChinese, "Stop sequences ($stopSequencesRangeLabel, newline/comma/semicolon)", "停止序列（$stopSequencesRangeLabel，换行/逗号/分号）"),
            value = stopSequences,
            onValueChange = onStopSequencesChange,
        )
    }
    ProviderFormDivider()
    ProviderGenerationPreviewCard(previewLines, isChinese)
}


@Composable
private fun ProviderParameterSupportSummary(
    support: ModelParameterSupport,
    isChinese: Boolean,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = providerFormText(isChinese, "Available parameters", "可用参数"),
            style = MaterialTheme.typography.bodySmall,
            color = LabOnSurfaceVariant,
        )
        ProviderParameterChipRow(labels = support.parameterPillLabels(isChinese = isChinese))
    }
}

@Composable
private fun ProviderParameterChipRow(
    labels: List<String>,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        labels.forEach { label ->
            ProviderParameterChip(label = label)
        }
    }
}

@Composable
private fun ProviderParameterChip(
    label: String,
) {
    Box(
        modifier = Modifier
            .widthIn(min = 54.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(LabSurfaceHigh.copy(alpha = 0.92f))
            .padding(horizontal = 11.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = LabOnSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

internal fun buildGenerationParameterPreviewLines(
    provider: LlmProvider,
    baseUrl: String,
    modelId: String,
    availableModelIds: List<String> = emptyList(),
    openAiChatInstructionRole: OpenAiChatInstructionRole = OpenAiChatInstructionRole.Auto,
    temperature: String,
    topP: String,
    maxTokens: String,
    reasoningEffort: String,
    verbosity: String,
    topK: String,
    presencePenalty: String,
    frequencyPenalty: String,
    seed: String,
    stopSequences: String,
    extraBodyJson: String,
    support: ModelParameterSupport,
): List<ProviderParameterPreviewLine> {
    val previewRoute = LabSystemInstructions.interfaceRouteFor(
        settings = AppSettings(
            provider = provider,
            baseUrl = baseUrl.trim().ifBlank { provider.defaultBaseUrl },
            modelId = modelId,
            openAiChatInstructionRole = openAiChatInstructionRole,
        ),
        availableModelIds = availableModelIds,
    )
    val previewModelId = previewRoute.effectiveModelId
    val wire = provider.resolveRequestPreviewWire(previewModelId)
    val rawExtraBody = extraBodyJson.trim()
        .takeIf(String::isNotBlank)
        ?.let { rawJson -> runCatching { JSONObject(rawJson) }.getOrNull() }
    val anyRouterCodexPreview = provider == LlmProvider.AnyRouter && isAnyRouterCodexModel(previewModelId)
    val anyRouterClaudePreview = provider == LlmProvider.AnyRouter && isAnyRouterClaudeModel(previewModelId)
    val anyRouterDefaultsAfterExtra = anyRouterCodexPreview || anyRouterClaudePreview
    val extraBody = rawExtraBody?.sanitizedProviderExtraBodyPreview(
        provider = provider,
        modelId = previewModelId,
        wire = wire,
        support = support,
    )
    val lines = mutableListOf<ProviderParameterPreviewLine>()
    fun putLine(
        name: String,
        value: String,
        replaceRoot: Boolean = false,
    ) {
        if (replaceRoot) {
            val rootName = name.substringBefore('.')
            lines.removeAll { line ->
                line.name == rootName || line.name.startsWith("$rootName.")
            }
        } else {
            lines.removeAll { line -> line.name == name }
        }
        lines += ProviderParameterPreviewLine(name, value)
    }
    putLine(
        name = "system_instruction",
        value = LabSystemInstructions.standardFieldFor(
            AppSettings(
                provider = provider,
                baseUrl = baseUrl,
                modelId = previewModelId,
                openAiChatInstructionRole = openAiChatInstructionRole,
            )
        ),
    )
    putLine(
        name = "system_instruction_payload",
        value = previewRoute.systemInstructionPayloadShape,
    )
    if (previewRoute.systemInstructionField.startsWith("messages.")) {
        putLine(
            name = "chat_instruction_role",
            value = openAiChatInstructionRole.storageValue,
        )
    }
    providerParameterRoutePreview(previewRoute)
        .takeIf(String::isNotBlank)
        ?.let { routePreview -> putLine("routing", routePreview) }
    fun hasLine(name: String): Boolean =
        lines.any { line -> line.name == name }

    fun hasLineRoot(rootName: String): Boolean =
        lines.any { line -> line.name == rootName || line.name.startsWith("$rootName.") }

    fun putExtraObjectPreviewLines(
        prefix: String,
        value: JSONObject,
    ) {
        value.keys().forEach { key ->
            val child = value.get(key)
            val childName = "$prefix.$key"
            if (child is JSONObject) {
                putExtraObjectPreviewLines(childName, child)
            } else {
                putLine(childName, jsonPreviewValue(child))
            }
        }
    }

    fun applyExtraBodyPreviewLines() {
        val protectedKeys = wire.protectedExtraBodyPreviewRootKeys()
        extraBody?.keys()?.forEach { key ->
            if (key in protectedKeys) return@forEach
            val value = extraBody.get(key)
            if (value is JSONObject) {
                putExtraObjectPreviewLines(key, value)
            } else {
                putLine(key, jsonPreviewValue(value), replaceRoot = true)
            }
        }
    }

    fun extraObjectHas(
        rootName: String,
        childName: String,
    ): Boolean = extraBody?.optJSONObject(rootName)?.has(childName) == true

    fun mergedStringArrayPreview(
        key: String,
        requiredValue: String,
    ): String {
        val values = linkedSetOf<String>()
        extraBody?.optJSONArray(key)?.let { array ->
            for (index in 0 until array.length()) {
                array.optString(index).trim().takeIf(String::isNotEmpty)?.let(values::add)
            }
        }
        values.add(requiredValue)
        return values.joinToString(prefix = "[", postfix = "]") { value -> JSONObject.quote(value) }
    }

    if (wire == ProviderRequestPreviewWire.OpenAiResponses) {
        putLine("store", "false")
    }
    normalizeLlmTemperatureForModel(provider, previewModelId, temperature.toDoubleOrNull())
        ?.takeIf { support.temperature }
        ?.let {
            putLine(
                name = if (wire == ProviderRequestPreviewWire.VertexGenerateContent) {
                    "generationConfig.temperature"
                } else {
                    "temperature"
                },
                value = it.toCleanParameterString(),
            )
        }
    normalizeLlmTopP(topP.toDoubleOrNull())
        ?.takeIf {
            support.topP &&
                !wire.shouldPreferTemperatureOverTopPForClaude(
                    modelId = previewModelId,
                    hasTemperature = temperature.toDoubleOrNull() != null,
                )
        }
        ?.let {
            putLine(
                name = if (wire == ProviderRequestPreviewWire.VertexGenerateContent) "generationConfig.topP" else "top_p",
                value = it.toCleanParameterString(),
            )
        }
    normalizeLlmMaxTokensForModel(provider, previewModelId, maxTokens.toIntOrNull())
        ?.takeIf { support.maxTokens && wire != ProviderRequestPreviewWire.CodexCli }
        ?.let {
            putLine(
                name = when (wire) {
                    ProviderRequestPreviewWire.OpenAiResponses -> "max_output_tokens"
                    ProviderRequestPreviewWire.OpenAiChat -> if (
                        provider == LlmProvider.OpenAiCompatible &&
                        usesOfficialOpenAiEndpoint(provider, baseUrl)
                    ) {
                        "max_completion_tokens"
                    } else {
                        "max_tokens"
                    }
                    ProviderRequestPreviewWire.DeepSeekChat -> "max_tokens"
                    ProviderRequestPreviewWire.AnthropicMessages -> "max_tokens"
                    ProviderRequestPreviewWire.VertexGenerateContent -> "generationConfig.maxOutputTokens"
                    ProviderRequestPreviewWire.CodexCli -> "max_tokens"
                },
                value = it.toString(),
            )
        }
    if (wire == ProviderRequestPreviewWire.AnthropicMessages && support.maxTokens && !hasLine("max_tokens")) {
        putLine("max_tokens", DefaultLlmAnthropicMaxTokens.toString())
    }
    normalizeReasoningEffortForModel(provider, previewModelId, reasoningEffort)
        .takeIf { it.isNotEmpty() && support.reasoningEffort && wire != ProviderRequestPreviewWire.DeepSeekChat }
        ?.let { effort ->
            when (wire) {
                ProviderRequestPreviewWire.OpenAiResponses -> putLine("reasoning.effort", effort)
                ProviderRequestPreviewWire.OpenAiChat -> putLine("reasoning_effort", effort)
                ProviderRequestPreviewWire.DeepSeekChat -> Unit
                ProviderRequestPreviewWire.AnthropicMessages -> putLine("output_config.effort", effort)
                ProviderRequestPreviewWire.VertexGenerateContent -> Unit
                ProviderRequestPreviewWire.CodexCli -> putLine("model_reasoning_effort", effort)
            }
        }
    verbosity.trim()
        .takeIf { it.isNotEmpty() && support.verbosity }
        ?.let { verbosityValue ->
            when (wire) {
                ProviderRequestPreviewWire.OpenAiResponses -> putLine("text.verbosity", verbosityValue)
                ProviderRequestPreviewWire.OpenAiChat -> putLine("verbosity", verbosityValue)
                ProviderRequestPreviewWire.CodexCli -> putLine("model_verbosity", verbosityValue)
                else -> Unit
            }
        }
    normalizeLlmTopK(topK.toIntOrNull())
        ?.takeIf { support.topK }
        ?.let {
            putLine(
                name = when (wire) {
                    ProviderRequestPreviewWire.VertexGenerateContent -> "generationConfig.topK"
                    else -> "top_k"
                },
                value = it.toString(),
            )
        }
    normalizeLlmPenalty(presencePenalty.toDoubleOrNull())
        ?.takeIf { support.presencePenalty && wire != ProviderRequestPreviewWire.OpenAiResponses }
        ?.let {
            putLine(
                name = when (wire) {
                    ProviderRequestPreviewWire.VertexGenerateContent -> "generationConfig.presencePenalty"
                    else -> "presence_penalty"
                },
                value = it.toCleanParameterString(),
            )
        }
    normalizeLlmPenalty(frequencyPenalty.toDoubleOrNull())
        ?.takeIf { support.frequencyPenalty && wire != ProviderRequestPreviewWire.OpenAiResponses }
        ?.let {
            putLine(
                name = when (wire) {
                    ProviderRequestPreviewWire.VertexGenerateContent -> "generationConfig.frequencyPenalty"
                    else -> "frequency_penalty"
                },
                value = it.toCleanParameterString(),
            )
        }
    seed.toIntOrNull()
        ?.takeIf { support.seed && wire != ProviderRequestPreviewWire.OpenAiResponses }
        ?.let {
            putLine(
                name = when (wire) {
                    ProviderRequestPreviewWire.VertexGenerateContent -> "generationConfig.seed"
                    else -> "seed"
                },
                value = it.toString(),
            )
        }
    normalizeLlmStopSequencesForModel(provider, previewModelId, parseStopSequences(stopSequences))
        .takeIf { it.isNotEmpty() && support.stopSequences && wire != ProviderRequestPreviewWire.OpenAiResponses }
        ?.let { sequences ->
            putLine(
                name = when (wire) {
                    ProviderRequestPreviewWire.AnthropicMessages -> "stop_sequences"
                    ProviderRequestPreviewWire.VertexGenerateContent -> "generationConfig.stopSequences"
                    else -> "stop"
                },
                value = sequences.joinToString(prefix = "[", postfix = "]") { "\"$it\"" },
            )
        }

    if (anyRouterDefaultsAfterExtra) {
        applyExtraBodyPreviewLines()
    }

    if (
        wire == ProviderRequestPreviewWire.AnthropicMessages &&
        supportsAnthropicMessagesAdaptiveThinking(previewModelId) &&
        !hasLineRoot("thinking")
    ) {
        putLine("thinking.type", "adaptive")
        if (supportsAnthropicMessagesThinkingDisplay(previewModelId)) {
            putLine("thinking.display", "summarized")
        }
    }
    if (anyRouterClaudePreview) {
        putLine("transport", "Claude Code /messages?beta=true")
        previewModelId.takeIf { it != canonicalAnyRouterModelId(modelId) }?.let { putLine("model", it) }
        putLine("anthropic-beta", anyRouterClaudeBetaHeaderForModel(previewModelId))
        if (supportsAnyRouterClaudeContextManagement(previewModelId) && !hasLineRoot("context_management")) {
            putLine("context_management.edits[0].type", "clear_thinking_20251015")
            putLine("context_management.edits[0].keep", "all")
        }
        normalizeReasoningEffortForModel(provider, previewModelId, reasoningEffort)
            .takeIf {
                it.isNotEmpty() &&
                    supportsAnyRouterClaudeEffort(previewModelId) &&
                    !hasLine("output_config.effort") &&
                    !extraObjectHas("output_config", "effort")
            }
            ?.let { effort -> putLine("output_config.effort", effort) }
        if (!hasLineRoot("metadata")) {
            putLine("metadata.user_id", "auto-generated")
        }
    }
    if (anyRouterCodexPreview) {
        putLine("transport", "Codex /responses")
        previewModelId.takeIf { it != canonicalAnyRouterModelId(modelId) }?.let { putLine("model", it) }
        putLine("headers.originator", AnyRouterCodexOriginator)
        putLine(
            name = "include",
            value = mergedStringArrayPreview("include", "reasoning.encrypted_content"),
            replaceRoot = true,
        )
        if (!hasLineRoot("tools")) {
            putLine("tools", "[]")
        }
        if (!hasLineRoot("tool_choice")) {
            putLine("tool_choice", "auto")
        }
        if (!hasLineRoot("parallel_tool_calls")) {
            putLine("parallel_tool_calls", "false")
        }
        if (!hasLineRoot("stream")) {
            putLine("stream", "true")
        }
        if (!hasLineRoot("service_tier")) {
            putLine("service_tier", "priority")
        }
        if (!hasLine("reasoning.summary") && !hasLine("reasoning")) {
            putLine("reasoning.summary", "detailed")
        }
        if (!hasLineRoot("prompt_cache_key")) {
            putLine("prompt_cache_key", "auto-generated")
        }
        if (!hasLineRoot("client_metadata")) {
            putLine("client_metadata.x-codex-installation-id", "auto-generated")
        }
        if (!hasLineRoot("text")) {
            putLine("text.verbosity", "high")
        }
    }
    if (provider == LlmProvider.CodexCli) {
        putLine("transport", "Local Codex CLI")
        putLine("tool_mode", "danger-full-access, no approvals, hook trust bypass")
        putLine("web_search", "enabled when CLI supports --search")
        putLine("feature_source", "runtime auto-detect, bundled fallback")
        putLine("features", CodexCliMaxFeatureFlags.joinToString(", "))
        putLine("disabled_features", CodexCliSkippedFeatureFlags.joinToString(", "))
    }

    if (!anyRouterDefaultsAfterExtra) {
        applyExtraBodyPreviewLines()
    }

    return lines
}

private fun providerParameterRoutePreview(route: LabModelInterfaceRoute): String {
    if (route.configuredModelId.isBlank()) return ""
    if (route.configuredModelId == route.effectiveModelId && route.routingReason == "direct") return ""
    return "${route.configuredModelId} → ${route.effectiveModelId} · ${modelRouteReasonLabel(route.routingReason)}"
}

private fun resolveProviderPreviewModelId(
    provider: LlmProvider,
    baseUrl: String,
    modelId: String,
    availableModelIds: List<String> = emptyList(),
): String = LabSystemInstructions.interfaceRouteFor(
    settings = AppSettings(
        provider = provider,
        baseUrl = baseUrl.trim().ifBlank { provider.defaultBaseUrl },
        modelId = modelId,
    ),
    availableModelIds = availableModelIds,
).effectiveModelId

private enum class ProviderRequestPreviewWire {
    OpenAiResponses,
    OpenAiChat,
    DeepSeekChat,
    AnthropicMessages,
    VertexGenerateContent,
    CodexCli,
}

private fun LlmProvider.resolveRequestPreviewWire(modelId: String): ProviderRequestPreviewWire =
    when (this) {
        LlmProvider.OpenAiResponses -> ProviderRequestPreviewWire.OpenAiResponses
        LlmProvider.OpenAiCompatible,
        LlmProvider.GrokChat -> ProviderRequestPreviewWire.OpenAiChat
        LlmProvider.DeepSeekChat -> ProviderRequestPreviewWire.DeepSeekChat
        LlmProvider.VertexExpress -> ProviderRequestPreviewWire.VertexGenerateContent
        LlmProvider.AnthropicMessages -> ProviderRequestPreviewWire.AnthropicMessages
        LlmProvider.CodexCli -> ProviderRequestPreviewWire.CodexCli
        LlmProvider.AnyRouter -> when {
            isAnyRouterClaudeModel(modelId) -> ProviderRequestPreviewWire.AnthropicMessages
            isAnyRouterCodexModel(modelId) -> ProviderRequestPreviewWire.OpenAiResponses
            else -> ProviderRequestPreviewWire.OpenAiChat
        }
    }

private fun ProviderRequestPreviewWire.supportsVisualReasoningSummary(): Boolean =
    this == ProviderRequestPreviewWire.OpenAiResponses || this == ProviderRequestPreviewWire.CodexCli

private fun ProviderRequestPreviewWire.supportsVisualAnthropicThinking(): Boolean =
    this == ProviderRequestPreviewWire.AnthropicMessages

private fun ProviderRequestPreviewWire.supportsVisualServiceTier(): Boolean =
    this == ProviderRequestPreviewWire.OpenAiResponses || this == ProviderRequestPreviewWire.CodexCli

private fun ProviderRequestPreviewWire.supportsVisualResponseFormat(): Boolean =
    this == ProviderRequestPreviewWire.OpenAiResponses ||
        this == ProviderRequestPreviewWire.OpenAiChat ||
        this == ProviderRequestPreviewWire.DeepSeekChat ||
        this == ProviderRequestPreviewWire.VertexGenerateContent

private fun ProviderRequestPreviewWire.supportsVisualTruncation(): Boolean =
    this == ProviderRequestPreviewWire.OpenAiResponses

private fun ProviderRequestPreviewWire.protectedExtraBodyPreviewRootKeys(): Set<String> =
    when (this) {
        ProviderRequestPreviewWire.OpenAiResponses -> setOf(
            "model",
            "input",
            "instructions",
            "tools",
            "tool_choice",
            "parallel_tool_calls",
            "stream",
            "store",
        )
        ProviderRequestPreviewWire.OpenAiChat -> setOf(
            "model",
            "messages",
            "tools",
            "tool_choice",
            "parallel_tool_calls",
            "stream",
            "functions",
            "function_call",
        )
        ProviderRequestPreviewWire.DeepSeekChat -> setOf(
            "model",
            "messages",
            "tools",
            "tool_choice",
            "parallel_tool_calls",
            "stream",
            "functions",
            "function_call",
            "reasoning_effort",
        )
        ProviderRequestPreviewWire.AnthropicMessages -> setOf(
            "model",
            "messages",
            "system",
            "tools",
            "tool_choice",
            "stream",
        )
        ProviderRequestPreviewWire.VertexGenerateContent -> setOf(
            "contents",
            "systemInstruction",
            "system_instruction",
            "tools",
            "toolConfig",
            "tool_config",
            "temperature",
            "top_p",
            "top_k",
            "max_tokens",
            "max_output_tokens",
            "max_completion_tokens",
            "presence_penalty",
            "frequency_penalty",
            "seed",
            "stop",
        )
        ProviderRequestPreviewWire.CodexCli -> setOf(
            "developer_instructions",
            "model_instructions_file",
        )
    }

private fun JSONObject.sanitizedProviderExtraBodyPreview(
    provider: LlmProvider,
    modelId: String,
    wire: ProviderRequestPreviewWire,
    support: ModelParameterSupport,
): JSONObject {
    val sanitized = JSONObject(toString())
    val protectedKeys = wire.protectedExtraBodyPreviewRootKeys()
        .map(String::lowercase)
        .toSet()
    sanitized.keys().asSequence().toList().forEach { key ->
        if (key.lowercase() in protectedKeys) {
            sanitized.remove(key)
        }
    }
    sanitized.constrainProviderExtraBodyPreview(
        provider = provider,
        modelId = modelId,
        wire = wire,
        support = support,
    )
    return sanitized
}

private fun JSONObject.constrainProviderExtraBodyPreview(
    provider: LlmProvider,
    modelId: String,
    wire: ProviderRequestPreviewWire,
    support: ModelParameterSupport,
) {
    when (wire) {
        ProviderRequestPreviewWire.OpenAiResponses -> {
            constrainPreviewTemperature("temperature", provider, modelId, support.temperature)
            constrainPreviewTopP("top_p", support.topP)
            constrainPreviewMaxTokens("max_output_tokens", provider, modelId, support.maxTokens)
            remove("max_tokens")
            remove("max_completion_tokens")
            constrainPreviewPenalty("presence_penalty", support.presencePenalty)
            constrainPreviewPenalty("frequency_penalty", support.frequencyPenalty)
            constrainPreviewSeed("seed", support.seed)
            constrainPreviewStopSequences(
                name = "stop",
                provider = provider,
                modelId = modelId,
                supported = support.stopSequences,
            )
            remove("top_k")
            remove("stop_sequences")
            remove("verbosity")
            optJSONObject("reasoning")?.let { reasoning ->
                val effort = normalizeReasoningEffortForModel(
                    provider = provider,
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
                val verbosity = lab.app.data.normalizeVerbosityForModel(
                    provider = provider,
                    modelId = modelId,
                    requestedVerbosity = text.optString("verbosity"),
                )
                if (support.verbosity && verbosity.isNotEmpty()) {
                    text.put("verbosity", verbosity)
                } else {
                    text.remove("verbosity")
                }
                text.constrainPreviewOpenAiTextFormat()
                if (text.length() == 0) {
                    remove("text")
                }
            }
            remove("logprobs")
            constrainPreviewTopLogprobs(addResponsesInclude = true)
        }

        ProviderRequestPreviewWire.OpenAiChat -> {
            constrainPreviewOpenAiChatGeneration(provider, modelId, support)
            constrainPreviewOpenAiLogprobs()
        }

        ProviderRequestPreviewWire.DeepSeekChat -> {
            constrainPreviewOpenAiChatGeneration(provider, modelId, support)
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
            constrainPreviewOpenAiResponseFormatObject(allowedTypes = DeepSeekPreviewResponseFormatTypes)
            constrainPreviewOpenAiLogprobs()
            if (has("user_id")) {
                val userId = optString("user_id")
                    .filter { char -> char.isLetterOrDigit() || char == '-' || char == '_' }
                    .take(512)
                if (userId.isBlank()) {
                    remove("user_id")
                } else {
                    put("user_id", userId)
                }
            }
            optJSONObject("stream_options")?.let { streamOptions ->
                streamOptions.constrainPreviewBoolean("include_usage")
                if (streamOptions.length() == 0) remove("stream_options")
            }
        }

        ProviderRequestPreviewWire.AnthropicMessages -> {
            constrainPreviewTemperature("temperature", provider, modelId, support.temperature)
            constrainPreviewTopP("top_p", support.topP)
            constrainPreviewMaxTokens("max_tokens", provider, modelId, support.maxTokens)
            remove("max_output_tokens")
            remove("max_completion_tokens")
            constrainPreviewTopK("top_k", support.topK)
            constrainPreviewStopSequences(
                name = "stop_sequences",
                provider = provider,
                modelId = modelId,
                supported = support.stopSequences,
            )
            remove("presence_penalty")
            remove("frequency_penalty")
            remove("seed")
            remove("stop")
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
                    provider = provider,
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

        ProviderRequestPreviewWire.VertexGenerateContent -> {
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
            optJSONObject("generationConfig")?.let { generationConfig ->
                generationConfig.constrainPreviewTemperature("temperature", provider, modelId, support.temperature)
                generationConfig.constrainPreviewTopP("topP", support.topP)
                generationConfig.constrainPreviewMaxTokens("maxOutputTokens", provider, modelId, support.maxTokens)
                generationConfig.constrainPreviewTopK("topK", support.topK)
                generationConfig.constrainPreviewPenalty("presencePenalty", support.presencePenalty)
                generationConfig.constrainPreviewPenalty("frequencyPenalty", support.frequencyPenalty)
                generationConfig.constrainPreviewSeed("seed", support.seed)
                generationConfig.constrainPreviewStopSequences(
                    name = "stopSequences",
                    provider = provider,
                    modelId = modelId,
                    supported = support.stopSequences,
                )
                generationConfig.constrainPreviewVertexResponseMimeType()
                if (generationConfig.length() == 0) {
                    remove("generationConfig")
                }
            }
        }

        ProviderRequestPreviewWire.CodexCli -> Unit
    }
}

private fun JSONObject.constrainPreviewOpenAiChatGeneration(
    provider: LlmProvider,
    modelId: String,
    support: ModelParameterSupport,
) {
    constrainPreviewTemperature("temperature", provider, modelId, support.temperature)
    constrainPreviewTopP("top_p", support.topP)
    constrainPreviewMaxTokens("max_tokens", provider, modelId, support.maxTokens)
    constrainPreviewMaxTokens("max_completion_tokens", provider, modelId, support.maxTokens)
    remove("max_output_tokens")
    constrainPreviewPenalty("presence_penalty", support.presencePenalty)
    constrainPreviewPenalty("frequency_penalty", support.frequencyPenalty)
    constrainPreviewSeed("seed", support.seed)
    constrainPreviewStopSequences(
        name = "stop",
        provider = provider,
        modelId = modelId,
        supported = support.stopSequences,
    )
    remove("top_k")
    remove("stop_sequences")
    constrainPreviewOpenAiResponseFormatObject()
    val effort = normalizeReasoningEffortForModel(
        provider = provider,
        modelId = modelId,
        requestedEffort = optString("reasoning_effort"),
    )
    if (has("reasoning_effort")) {
        if (support.reasoningEffort && effort.isNotEmpty()) {
            put("reasoning_effort", effort)
        } else {
            remove("reasoning_effort")
        }
    }
    if (has("verbosity")) {
        val verbosity = lab.app.data.normalizeVerbosityForModel(
            provider = provider,
            modelId = modelId,
            requestedVerbosity = optString("verbosity"),
        )
        if (support.verbosity && verbosity.isNotEmpty()) {
            put("verbosity", verbosity)
        } else {
            remove("verbosity")
        }
    }
}

private fun JSONObject.constrainPreviewOpenAiTextFormat() {
    val format = optJSONObject("format") ?: return
    if (format.constrainPreviewOpenAiResponseFormatType(OpenAiPreviewResponseFormatTypes)) {
        if (format.length() == 0) remove("format")
    } else {
        remove("format")
    }
}

private fun JSONObject.constrainPreviewOpenAiResponseFormatObject(
    name: String = "response_format",
    allowedTypes: Set<String> = OpenAiPreviewResponseFormatTypes,
) {
    val format = optJSONObject(name) ?: return
    if (format.constrainPreviewOpenAiResponseFormatType(allowedTypes)) {
        if (format.length() == 0) remove(name)
    } else {
        remove(name)
    }
}

private fun JSONObject.constrainPreviewOpenAiResponseFormatType(
    allowedTypes: Set<String>,
): Boolean {
    val type = optString("type").trim().lowercase()
    if (type !in allowedTypes) return false
    if (type == "json_schema" && optJSONObject("json_schema") == null) return false
    put("type", type)
    return true
}

private fun JSONObject.constrainPreviewVertexResponseMimeType() {
    if (!has("responseMimeType")) return
    val mimeType = optString("responseMimeType").trim().lowercase()
    if (mimeType in GeminiPreviewResponseMimeTypes) {
        put("responseMimeType", mimeType)
    } else {
        remove("responseMimeType")
    }
}

private fun JSONObject.constrainPreviewTemperature(
    name: String,
    provider: LlmProvider,
    modelId: String,
    supported: Boolean,
) {
    constrainPreviewDouble(name, supported) { value ->
        normalizeLlmTemperatureForModel(provider, modelId, value)
    }
}

private fun JSONObject.constrainPreviewTopP(
    name: String,
    supported: Boolean,
) {
    constrainPreviewDouble(name, supported, ::normalizeLlmTopP)
}

private fun JSONObject.constrainPreviewPenalty(
    name: String,
    supported: Boolean,
) {
    constrainPreviewDouble(name, supported, ::normalizeLlmPenalty)
}

private fun JSONObject.constrainPreviewDouble(
    name: String,
    supported: Boolean,
    normalize: (Double?) -> Double?,
) {
    if (!has(name)) return
    if (!supported || isNull(name)) {
        remove(name)
        return
    }
    val normalized = normalize(previewDoubleValue(name))
    if (normalized == null) {
        remove(name)
    } else {
        put(name, normalized)
    }
}

private fun JSONObject.constrainPreviewMaxTokens(
    name: String,
    provider: LlmProvider,
    modelId: String,
    supported: Boolean,
) {
    constrainPreviewInt(name, supported) { value ->
        normalizeLlmMaxTokensForModel(provider, modelId, value)
    }
}

private fun JSONObject.constrainPreviewTopK(
    name: String,
    supported: Boolean,
) {
    constrainPreviewInt(name, supported, ::normalizeLlmTopK)
}

private fun JSONObject.constrainPreviewSeed(
    name: String,
    supported: Boolean,
) {
    if (!has(name)) return
    val value = previewIntValue(name)
    if (!supported || value == null) {
        remove(name)
    } else {
        put(name, value)
    }
}

private fun JSONObject.constrainPreviewInt(
    name: String,
    supported: Boolean,
    normalize: (Int?) -> Int?,
) {
    if (!has(name)) return
    if (!supported || isNull(name)) {
        remove(name)
        return
    }
    val normalized = normalize(previewIntValue(name))
    if (normalized == null) {
        remove(name)
    } else {
        put(name, normalized)
    }
}

private fun JSONObject.constrainPreviewStopSequences(
    name: String,
    provider: LlmProvider,
    modelId: String,
    supported: Boolean,
) {
    if (!has(name)) return
    if (!supported || isNull(name)) {
        remove(name)
        return
    }
    val normalized = normalizeLlmStopSequencesForModel(
        provider = provider,
        modelId = modelId,
        values = previewStringArrayValue(name),
    )
        .take(maxLlmStopSequencesForModel(provider, modelId))
    if (normalized.isEmpty()) {
        remove(name)
    } else {
        put(name, JSONArray().apply { normalized.forEach(::put) })
    }
}

private fun JSONObject.constrainPreviewOpenAiLogprobs() {
    constrainPreviewBoolean("logprobs")
    constrainPreviewTopLogprobs(addResponsesInclude = false)
}

private fun JSONObject.constrainPreviewTopLogprobs(addResponsesInclude: Boolean) {
    if (!has("top_logprobs")) return
    val normalized = previewIntValue("top_logprobs")?.coerceIn(0, 20)
    if (normalized == null) {
        remove("top_logprobs")
        return
    }
    put("top_logprobs", normalized)
    if (addResponsesInclude) {
        put(
            "include",
            previewMergedStringArray(
                existing = optJSONArray("include"),
                requiredValue = OpenAiResponsesLogprobsInclude,
            )
        )
    } else if (opt("logprobs") != true) {
        put("logprobs", true)
    }
}

private fun JSONObject.constrainPreviewBoolean(name: String) {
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
    if (value == null) {
        remove(name)
    } else {
        put(name, value)
    }
}

private fun JSONObject.previewDoubleValue(name: String): Double? =
    when (val raw = opt(name)) {
        is Number -> raw.toDouble()
        is String -> raw.trim().toDoubleOrNull()
        else -> null
    }?.takeIf(Double::isFinite)

private fun JSONObject.previewIntValue(name: String): Int? {
    val value = when (val raw = opt(name)) {
        is Number -> raw.toLong()
        is String -> raw.trim().toLongOrNull()
        else -> null
    } ?: return null
    return value.coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
}

private fun JSONObject.previewStringArrayValue(name: String): List<String> =
    when (val raw = opt(name)) {
        is JSONArray -> buildList {
            for (index in 0 until raw.length()) {
                raw.optString(index).takeIf(String::isNotBlank)?.let(::add)
            }
        }
        is String -> listOf(raw)
        else -> emptyList()
    }

private fun previewMergedStringArray(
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

private fun ProviderRequestPreviewWire.supportsVisualDeepSeekThinking(): Boolean =
    this == ProviderRequestPreviewWire.DeepSeekChat

private fun ProviderRequestPreviewWire.supportsVisualResponsesTopLogprobs(): Boolean =
    this == ProviderRequestPreviewWire.OpenAiResponses

private fun ProviderRequestPreviewWire.supportsVisualTokenLogprobs(): Boolean =
    this == ProviderRequestPreviewWire.OpenAiChat || this == ProviderRequestPreviewWire.DeepSeekChat

private fun ProviderRequestPreviewWire.supportsVisualDeepSeekLogprobs(): Boolean =
    this == ProviderRequestPreviewWire.DeepSeekChat

private fun ProviderRequestPreviewWire.reasoningSummaryExtraPath(): List<String> =
    if (this == ProviderRequestPreviewWire.CodexCli) {
        listOf("model_reasoning_summary")
    } else {
        listOf("reasoning", "summary")
    }

private fun ProviderRequestPreviewWire.serviceTierOptions(): List<String> =
    if (this == ProviderRequestPreviewWire.CodexCli) {
        listOf("", "standard", "fast")
    } else {
        listOf("", "auto", "default", "flex", "priority")
    }

private fun ProviderRequestPreviewWire.responseFormatExtraPath(): List<String> =
    when (this) {
        ProviderRequestPreviewWire.OpenAiResponses -> listOf("text", "format", "type")
        ProviderRequestPreviewWire.OpenAiChat,
        ProviderRequestPreviewWire.DeepSeekChat -> listOf("response_format", "type")
        ProviderRequestPreviewWire.VertexGenerateContent -> listOf("generationConfig", "responseMimeType")
        ProviderRequestPreviewWire.AnthropicMessages,
        ProviderRequestPreviewWire.CodexCli -> emptyList()
    }

private fun ProviderRequestPreviewWire.responseFormatOptions(): List<String> =
    when (this) {
        ProviderRequestPreviewWire.VertexGenerateContent -> listOf("", "text/plain", "application/json")
        ProviderRequestPreviewWire.OpenAiResponses,
        ProviderRequestPreviewWire.OpenAiChat,
        ProviderRequestPreviewWire.DeepSeekChat -> listOf("", "text", "json_object")
        ProviderRequestPreviewWire.AnthropicMessages,
        ProviderRequestPreviewWire.CodexCli -> listOf("")
    }

private fun ProviderRequestPreviewWire.responseFormatOptionLabel(
    value: String,
    isChinese: Boolean = false,
): String =
    when (value) {
        "" -> providerFormText(isChinese, "Default", "默认")
        "text" -> providerFormText(isChinese, "Text", "文本")
        "json_object" -> providerFormText(isChinese, "JSON object", "JSON 对象")
        "text/plain" -> providerFormText(isChinese, "Plain text", "纯文本")
        "application/json" -> "JSON"
        else -> value
    }

internal fun extraBodyJsonStringValue(
    rawJson: String,
    path: List<String>,
): String {
    val value = extraBodyJsonValue(rawJson, path) ?: return ""
    return when (value) {
        JSONObject.NULL -> ""
        is JSONObject -> ""
        is org.json.JSONArray -> ""
        else -> value.toString()
    }
}

internal fun extraBodyJsonWithStringValue(
    rawJson: String,
    path: List<String>,
    value: String,
): String {
    val trimmedValue = value.trim()
    val root = rawJson.trim()
        .takeIf(String::isNotBlank)
        ?.let { runCatching { JSONObject(it) }.getOrNull() }
        ?: JSONObject()
    if (trimmedValue.isBlank()) {
        root.removeNestedPath(path)
    } else {
        root.putNestedPath(path, trimmedValue)
    }
    return if (root.length() == 0) "" else root.toString()
}

internal fun extraBodyJsonBooleanValue(
    rawJson: String,
    path: List<String>,
): Boolean? = when (val value = extraBodyJsonValue(rawJson, path)) {
    is Boolean -> value
    is String -> value.trim().lowercase().let { text ->
        when (text) {
            "true" -> true
            "false" -> false
            else -> null
        }
    }
    else -> null
}

internal fun extraBodyJsonWithBooleanValue(
    rawJson: String,
    path: List<String>,
    value: Boolean?,
): String {
    val root = rawJson.trim()
        .takeIf(String::isNotBlank)
        ?.let { runCatching { JSONObject(it) }.getOrNull() }
        ?: JSONObject()
    if (value == null) {
        root.removeNestedPath(path)
    } else {
        root.putNestedPath(path, value)
    }
    return if (root.length() == 0) "" else root.toString()
}

internal fun extraBodyJsonIntValue(
    rawJson: String,
    path: List<String>,
): Int? = when (val value = extraBodyJsonValue(rawJson, path)) {
    is Number -> value.toInt()
    is String -> value.trim().toIntOrNull()
    else -> null
}

internal fun extraBodyJsonWithIntValue(
    rawJson: String,
    path: List<String>,
    value: Int?,
): String {
    val root = rawJson.trim()
        .takeIf(String::isNotBlank)
        ?.let { runCatching { JSONObject(it) }.getOrNull() }
        ?: JSONObject()
    if (value == null) {
        root.removeNestedPath(path)
    } else {
        root.putNestedPath(path, value)
    }
    return if (root.length() == 0) "" else root.toString()
}

private fun String.toDeepSeekUserId(): String =
    filter { char -> char.isLetterOrDigit() || char == '-' || char == '_' }
        .take(512)

private fun extraBodyJsonValue(
    rawJson: String,
    path: List<String>,
): Any? {
    if (path.isEmpty()) return null
    val root = rawJson.trim().takeIf(String::isNotBlank)
        ?.let { runCatching { JSONObject(it) }.getOrNull() }
        ?: return null
    var current: Any? = root
    path.forEach { key ->
        current = (current as? JSONObject)?.opt(key) ?: return null
    }
    return current
}

private fun JSONObject.putNestedPath(
    path: List<String>,
    value: Any,
) {
    if (path.isEmpty()) return
    var current = this
    path.dropLast(1).forEach { key ->
        val child = current.optJSONObject(key) ?: JSONObject().also { current.put(key, it) }
        current = child
    }
    current.put(path.last(), value)
}

private fun JSONObject.removeNestedPath(path: List<String>) {
    if (path.isEmpty()) return
    val parents = mutableListOf<Pair<JSONObject, String>>()
    var current = this
    path.dropLast(1).forEach { key ->
        val child = current.optJSONObject(key) ?: return
        parents += current to key
        current = child
    }
    current.remove(path.last())
    parents.asReversed().forEach { (parent, key) ->
        val child = parent.optJSONObject(key) ?: return@forEach
        if (child.length() == 0) {
            parent.remove(key)
        }
    }
}

private fun ProviderRequestPreviewWire.shouldPreferTemperatureOverTopPForClaude(
    modelId: String,
    hasTemperature: Boolean,
): Boolean =
    this == ProviderRequestPreviewWire.AnthropicMessages &&
        hasTemperature &&
        canonicalAnyRouterModelId(modelId).lowercase().let { normalized ->
            normalized.startsWith("claude-opus-4") ||
                normalized.startsWith("claude-sonnet-4") ||
                normalized.startsWith("claude-haiku-4")
        }

private fun jsonPreviewValue(value: Any?): String = when (value) {
    null,
    JSONObject.NULL -> "null"
    is String -> JSONObject.quote(value)
    is Double -> value.toCleanParameterString()
    is Float -> value.toDouble().toCleanParameterString()
    else -> value.toString()
}

private fun Double.toCleanParameterString(): String {
    val longValue = toLong()
    return if (this == longValue.toDouble()) longValue.toString() else toString()
}

@Composable
private fun ProviderGenerationPreviewCard(
    lines: List<ProviderParameterPreviewLine>,
    isChinese: Boolean,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .background(
                color = LabOnSurfaceVariant.copy(alpha = 0.08f),
                shape = RoundedCornerShape(18.dp),
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = providerFormText(isChinese, "Request preview", "请求预览"),
            style = MaterialTheme.typography.labelLarge,
            color = LabOnSurface,
        )
        if (lines.isEmpty()) {
            Text(
                text = providerFormText(
                    isChinese,
                    "No optional generation parameters will be sent. The model will use provider defaults.",
                    "不会发送可选生成参数，模型将使用提供方默认值。",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = LabOnSurfaceVariant,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                lines.forEach { line ->
                    Text(
                        text = "${line.name}: ${line.value}",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = LabOnSurface,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProviderPresetChoiceRow(
    label: String,
    selectedValue: String,
    options: List<String>,
    onSelected: (String) -> Unit,
    isChinese: Boolean,
    optionLabel: (String) -> String = { value -> value.ifBlank { providerFormText(isChinese, "Default", "默认") } },
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = LabOnSurfaceVariant,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            options.distinct().forEach { option ->
                val selected = option == selectedValue.trim()
                Box(
                    modifier = Modifier
                        .background(
                            color = if (selected) LabPrimary else LabOnSurfaceVariant.copy(alpha = 0.10f),
                            shape = RoundedCornerShape(18.dp),
                        )
                        .labClickable(haptic = LabHaptic.Confirm) { onSelected(option) }
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                ) {
                    Text(
                        text = optionLabel(option),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) LabOnPrimary else LabOnSurface,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProviderReasoningEffortField(
    provider: LlmProvider,
    modelId: String,
    value: String,
    onValueChange: (String) -> Unit,
    isChinese: Boolean,
) {
    val options = reasoningEffortOptionsForModel(provider, modelId)
    val normalizedValue = normalizeReasoningEffortForModel(provider, modelId, value)
    ProviderStringDropdownField(
        label = providerFormText(isChinese, "Reasoning effort", "推理强度"),
        selectedValue = normalizedValue.ifBlank { providerFormText(isChinese, "Default", "默认") },
        options = options,
        optionLabel = { it.ifBlank { providerFormText(isChinese, "Default", "默认") } },
        onSelected = onValueChange,
        chooseValueLabel = providerFormText(isChinese, "Choose value", "选择值"),
    )
}

@Composable
private fun ProviderVerbosityField(
    provider: LlmProvider,
    modelId: String,
    value: String,
    onValueChange: (String) -> Unit,
    isChinese: Boolean,
) {
    val options = verbosityOptionsForModel(provider, modelId)
    ProviderStringDropdownField(
        label = providerFormText(isChinese, "Verbosity", "详略"),
        selectedValue = value.ifBlank { providerFormText(isChinese, "Default", "默认") },
        options = options,
        optionLabel = { it.ifBlank { providerFormText(isChinese, "Default", "默认") } },
        onSelected = onValueChange,
        chooseValueLabel = providerFormText(isChinese, "Choose value", "选择值"),
    )
}

@Composable
private fun ProviderBooleanDropdownField(
    label: String,
    selectedValue: Boolean?,
    defaultLabel: String,
    onSelected: (Boolean?) -> Unit,
    chooseValueLabel: String,
    isChinese: Boolean,
) {
    ProviderStringDropdownField(
        label = label,
        selectedValue = selectedValue?.let { booleanOptionLabel(it, isChinese) } ?: defaultLabel,
        options = listOf("", "true", "false"),
        optionLabel = { option ->
            when (option) {
                "" -> defaultLabel
                "true" -> booleanOptionLabel(true, isChinese)
                "false" -> booleanOptionLabel(false, isChinese)
                else -> option
            }
        },
        onSelected = { option ->
            onSelected(
                when (option) {
                    "true" -> true
                    "false" -> false
                    else -> null
                }
            )
        },
        chooseValueLabel = chooseValueLabel,
    )
}

@Composable
private fun ProviderIntDropdownField(
    label: String,
    selectedValue: Int?,
    options: List<Int?>,
    optionLabel: (Int?) -> String,
    onSelected: (Int?) -> Unit,
    chooseValueLabel: String,
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedLabel = optionLabel(selectedValue)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .labClickable { expanded = true }
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = LabOnSurfaceVariant)
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(selectedLabel, style = MaterialTheme.typography.bodyLarge, color = LabOnSurface)
            Icon(Icons.Rounded.ArrowDropDown, contentDescription = chooseValueLabel, tint = LabOnSurfaceVariant)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.background(LabSurface),
        ) {
            options.forEach { option ->
                val labelText = optionLabel(option)
                DropdownMenuItem(
                    text = { Text(labelText, color = LabOnSurface) },
                    trailingIcon = if (labelText == selectedLabel) {
                        { Icon(Icons.Rounded.Check, contentDescription = null, tint = LabPrimary) }
                    } else null,
                    onClick = {
                        expanded = false
                        onSelected(option)
                    },
                )
            }
        }
    }
}

private fun booleanOptionLabel(
    value: Boolean,
    isChinese: Boolean,
): String = if (value) {
    providerFormText(isChinese, "On", "开启")
} else {
    providerFormText(isChinese, "Off", "关闭")
}

@Composable
private fun ProviderStringDropdownField(
    label: String,
    selectedValue: String,
    options: List<String>,
    optionLabel: (String) -> String,
    onSelected: (String) -> Unit,
    chooseValueLabel: String,
) {
    var expanded by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .labClickable { expanded = true }
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = LabOnSurfaceVariant)
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(selectedValue, style = MaterialTheme.typography.bodyLarge, color = LabOnSurface)
            Icon(Icons.Rounded.ArrowDropDown, contentDescription = chooseValueLabel, tint = LabOnSurfaceVariant)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.background(LabSurface),
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(optionLabel(option), color = LabOnSurface) },
                    trailingIcon = if (optionLabel(option) == selectedValue) {
                        { Icon(Icons.Rounded.Check, contentDescription = null, tint = LabPrimary) }
                    } else null,
                    onClick = {
                        expanded = false
                        onSelected(option)
                    },
                )
            }
        }
    }
}

@Composable
private fun ProviderModelListField(
    models: List<String>,
    enabledModelIds: List<String>,
    selectedModel: String,
    isFetchingModels: Boolean,
    isCheckingModelRoute: Boolean,
    routeCheckResult: String,
    parameterSupportForModel: (String) -> ModelParameterSupport,
    onToggleModel: (String, Boolean) -> Unit,
    onFetchModels: () -> Unit,
    onTestModelRoute: () -> Unit,
    isChinese: Boolean,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = providerFormText(isChinese, "Model list", "模型列表"),
                    style = MaterialTheme.typography.bodySmall,
                    color = LabOnSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (models.isEmpty()) {
                        providerFormText(isChinese, "No models loaded yet.", "暂未加载模型。")
                    } else {
                        if (isChinese) {
                            "已启用 ${enabledModelIds.size}/${models.size}"
                        } else {
                            "${enabledModelIds.size}/${models.size} enabled"
                        }
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = LabOnSurface,
                )
            }
            if (isFetchingModels || isCheckingModelRoute) {
                CircularProgressIndicator(
                    modifier = Modifier.size(24.dp),
                    strokeWidth = 2.dp,
                    color = LabPrimary,
                )
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onTestModelRoute, enabled = selectedModel.isNotBlank()) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = providerFormText(isChinese, "Test model route", "测试模型路由"),
                            tint = if (selectedModel.isNotBlank()) LabPrimary else LabOnSurfaceVariant,
                        )
                    }
                    IconButton(onClick = onFetchModels) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = providerFormText(isChinese, "Fetch models", "获取模型"),
                            tint = LabPrimary,
                        )
                    }
                }
            }
        }

        if (routeCheckResult.isNotBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = routeCheckResult,
                style = MaterialTheme.typography.bodySmall,
                color = if (routeCheckResult.startsWith("OK")) LabPrimary else LabOnSurfaceVariant,
            )
        }

        if (models.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                models.forEach { model ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .labClickable(haptic = LabHaptic.Confirm) { onToggleModel(model, !enabledModelIds.contains(model)) }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = enabledModelIds.contains(model),
                            onCheckedChange = { checked -> onToggleModel(model, checked) },
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = model,
                                style = MaterialTheme.typography.bodyMedium,
                                color = LabOnSurface,
                            )
                            ProviderParameterChipRow(
                                labels = parameterSupportForModel(model).parameterPillLabels(isChinese = isChinese),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProviderCustomHeadersField(
    headers: List<LlmCustomHeader>,
    onAddHeader: () -> Unit,
    onUpdateHeader: (Int, String, String) -> Unit,
    onRemoveHeader: (Int) -> Unit,
    isChinese: Boolean,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = providerFormText(isChinese, "Custom request headers", "自定义请求头"),
                    style = MaterialTheme.typography.bodySmall,
                    color = LabOnSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (headers.isEmpty()) {
                        providerFormText(isChinese, "Optional", "可选")
                    } else if (isChinese) {
                        "已配置 ${headers.size} 个"
                    } else {
                        "${headers.size} configured"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = LabOnSurface,
                )
            }
            IconButton(onClick = onAddHeader) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = providerFormText(isChinese, "Add header", "添加请求头"),
                    tint = LabPrimary,
                )
            }
        }

        if (headers.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                headers.forEachIndexed { index, header ->
                    ProviderCustomHeaderRow(
                        header = header,
                        onNameChange = { name -> onUpdateHeader(index, name, header.value) },
                        onValueChange = { value -> onUpdateHeader(index, header.name, value) },
                        onRemove = { onRemoveHeader(index) },
                        isChinese = isChinese,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProviderCustomHeaderRow(
    header: LlmCustomHeader,
    onNameChange: (String) -> Unit,
    onValueChange: (String) -> Unit,
    onRemove: () -> Unit,
    isChinese: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ProviderFormTextField(
            label = providerFormText(isChinese, "Header", "请求头"),
            value = header.name,
            onValueChange = onNameChange,
            modifier = Modifier.weight(0.42f),
        )
        ProviderFormTextField(
            label = providerFormText(isChinese, "Value", "值"),
            value = header.value,
            onValueChange = onValueChange,
            modifier = Modifier.weight(0.58f),
        )
        IconButton(onClick = onRemove) {
            Icon(
                imageVector = Icons.Rounded.Delete,
                contentDescription = providerFormText(isChinese, "Remove header", "删除请求头"),
                tint = LabOnSurfaceVariant,
            )
        }
    }
}
