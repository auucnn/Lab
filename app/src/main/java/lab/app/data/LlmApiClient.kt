package lab.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

private const val MaxModelCatalogPages = 20

object LlmApiClient {

    data class FetchModelsResult(
        val models: List<String>,
        val capabilities: List<ModelCapability> = emptyList(),
        val error: String? = null,
    )

    suspend fun fetchModels(config: LlmProviderConfig): FetchModelsResult = withContext(Dispatchers.IO) {
        try {
            when (config.providerType) {
                LlmProvider.OpenAiResponses -> fetchOpenAiModels(config)
                LlmProvider.OpenAiCompatible -> fetchOpenAiModels(config)
                LlmProvider.GrokChat -> fetchGrokModels(config)
                LlmProvider.DeepSeekChat -> fetchDeepSeekModels(config)
                LlmProvider.AnyRouter -> fetchAnyRouterModels(config)
                LlmProvider.VertexExpress -> fetchVertexModels(config)
                LlmProvider.AnthropicMessages -> fetchAnthropicModels(config)
                LlmProvider.CodexCli -> fetchCodexCliModels(config)
            }
        } catch (e: Exception) {
            FetchModelsResult(emptyList(), error = e.message ?: "Unknown error")
        }
    }

    private fun fetchOpenAiModels(config: LlmProviderConfig): FetchModelsResult {
        val baseUrl = config.baseUrl.trimEnd('/')
        val modelsUrl = when {
            baseUrl.endsWith("/responses") -> baseUrl.replace("/responses", "/models")
            baseUrl.endsWith("/chat/completions") -> baseUrl.replace("/chat/completions", "/models")
            baseUrl.endsWith("/v1") -> "$baseUrl/models"
            else -> "$baseUrl/models"
        }

        val catalog = fetchOpenAiStyleModelCatalog(
            config = config,
            modelsUrl = modelsUrl,
            cursorParameterName = "after",
        ) { connection ->
            connection.setRequestProperty("Authorization", "Bearer ${config.apiKey}")
            connection.setRequestProperty("Content-Type", "application/json")
            connection.applyLabLlmHeaders(config.customHeaders)
        }
        if (catalog.error != null && catalog.entries.isEmpty()) {
            return FetchModelsResult(emptyList(), error = catalog.error)
        }
        val models = catalog.entries.map { it.modelId }.toMutableList()
        // Sort models: prefer chat/gpt models first
        models.sortWith(compareBy(
            { if (it.contains("gpt") || it.contains("chat")) 0 else 1 },
            { it }
        ))
        return FetchModelsResult(
            models = models,
            capabilities = buildCapabilitiesFromEntries(
                config = config,
                entries = catalog.entries.sortedBy { models.indexOf(it.modelId).takeIf { index -> index >= 0 } ?: Int.MAX_VALUE },
            ),
            error = catalog.error,
        )
    }

    private fun fetchGrokModels(config: LlmProviderConfig): FetchModelsResult {
        val result = fetchOpenAiModels(config)
        return if (result.models.isEmpty()) {
            val fallbackModels = configuredCatalogModels(config)
            FetchModelsResult(
                fallbackModels,
                capabilities = buildCapabilities(config, fallbackModels),
                error = result.error,
            )
        } else {
            result
        }
    }

    private fun fetchDeepSeekModels(config: LlmProviderConfig): FetchModelsResult {
        val result = fetchOpenAiModels(config)
        return if (result.models.isEmpty()) {
            val fallbackModels = configuredCatalogModels(config)
            FetchModelsResult(
                fallbackModels,
                capabilities = buildCapabilities(config, fallbackModels),
                error = result.error,
            )
        } else {
            val sortedModels = prioritizeDeepSeekModels(result.models)
            val capabilityByModel = result.capabilities.associateBy { it.modelId }
            FetchModelsResult(
                sortedModels,
                capabilities = sortedModels.map { modelId ->
                    capabilityByModel[modelId] ?: ModelCapability(
                        modelId = modelId,
                        parameters = inferModelParameterSupport(config.providerType, modelId),
                    )
                },
                error = result.error,
            )
        }
    }

    private fun fetchAnyRouterModels(config: LlmProviderConfig): FetchModelsResult {
        val result = fetchOpenAiModels(config)
        val sourceModels = if (result.models.isEmpty()) {
            configuredCatalogModels(config)
        } else {
            result.models
        }
        val models = prioritizeAnyRouterRoutableModels(sourceModels)
        val exactCapabilityByModel = result.capabilities.associateBy { capability ->
            capability.modelId
        }
        val rollingCapabilityByModel = result.capabilities.associateBy { capability ->
            latestAnyRouterRoutableModelId(capability.modelId, sourceModels)
        }
        return FetchModelsResult(
            models = models,
            capabilities = models.map { modelId ->
                (exactCapabilityByModel[modelId] ?: rollingCapabilityByModel[modelId])
                    ?.copy(modelId = modelId)
                    ?: ModelCapability(
                        modelId = modelId,
                        parameters = inferModelParameterSupport(config.providerType, modelId),
                    )
            },
            error = result.error,
        )
    }

    private fun fetchVertexModels(config: LlmProviderConfig): FetchModelsResult {
        if (usesOfficialGeminiEndpoint(config.providerType, config.baseUrl) && config.apiKey.trim().isNotBlank()) {
            return fetchGeminiDeveloperModels(config)
        }
        val configuredModels = configuredCatalogModels(config)
        return FetchModelsResult(configuredModels, capabilities = buildCapabilities(config, configuredModels))
    }

    private fun fetchGeminiDeveloperModels(config: LlmProviderConfig): FetchModelsResult {
        val modelsUrl = buildGeminiModelsUrl(config)
        val fallbackModels = configuredCatalogModels(config)
        val catalog = fetchGeminiModelCatalog(config, modelsUrl)
        if (catalog.error != null && catalog.entries.isEmpty()) {
            return FetchModelsResult(fallbackModels, capabilities = buildCapabilities(config, fallbackModels), error = catalog.error)
        }
        val normalizedModels = prioritizeGeminiModels(catalog.entries.map { it.modelId })
        val capabilityByModel = buildCapabilitiesFromEntries(config, catalog.entries).associateBy { it.modelId }
        return FetchModelsResult(
            normalizedModels,
            capabilities = normalizedModels.map { modelId ->
                capabilityByModel[modelId] ?: ModelCapability(
                    modelId = modelId,
                    parameters = inferModelParameterSupport(config.providerType, modelId),
                )
            },
            error = catalog.error,
        )
    }

    private fun buildGeminiModelsUrl(config: LlmProviderConfig): String {
        val encodedKey = URLEncoder.encode(config.apiKey.trim(), StandardCharsets.UTF_8.name())
        val baseUrl = config.baseUrl.trimEnd('/')
            .substringBefore(":generateContent")
            .substringBefore(":streamGenerateContent")
        val root = when {
            baseUrl.contains("/models/") -> baseUrl.substringBeforeLast("/models/")
            baseUrl.endsWith("/models") -> baseUrl.removeSuffix("/models")
            else -> baseUrl
        }.trimEnd('/')
        return "$root/models?key=$encodedKey"
    }

    private fun prioritizeGeminiModels(models: List<String>): List<String> {
        return models
            .map(String::trim)
            .filter(String::isNotEmpty)
            .distinct()
            .sortedWith(
                compareByDescending<String> { geminiModelVersionScore(it) }
                    .thenBy { if (it.contains("pro", ignoreCase = true)) 0 else 1 }
                    .thenBy { it }
            )
    }

    private fun fetchAnthropicModels(config: LlmProviderConfig): FetchModelsResult {
        val baseUrl = config.baseUrl.trimEnd('/')
        val modelsUrl = when {
            baseUrl.endsWith("/messages") -> baseUrl.replace("/messages", "/models")
            baseUrl.endsWith("/v1") -> "$baseUrl/models"
            else -> "$baseUrl/models"
        }

        val catalog = fetchOpenAiStyleModelCatalog(
            config = config,
            modelsUrl = modelsUrl,
            cursorParameterName = "after_id",
        ) { connection ->
            connection.setRequestProperty("x-api-key", config.apiKey)
            connection.setRequestProperty("anthropic-version", "2023-06-01")
            connection.setRequestProperty("Content-Type", "application/json")
            connection.applyLabLlmHeaders(config.customHeaders)
        }
        val models = catalog.entries.map { it.modelId }
        if (models.isEmpty()) {
            val configuredModels = configuredCatalogModels(config)
            return FetchModelsResult(configuredModels, capabilities = buildCapabilities(config, configuredModels), error = catalog.error)
        }
        val sortedModels = models.sorted()
        val capabilityByModel = buildCapabilitiesFromEntries(config, catalog.entries).associateBy { it.modelId }
        return FetchModelsResult(
            sortedModels,
            capabilities = sortedModels.map { modelId ->
                capabilityByModel[modelId] ?: ModelCapability(
                    modelId = modelId,
                    parameters = inferModelParameterSupport(config.providerType, modelId),
                )
            },
            error = catalog.error,
        )
    }

    private data class ModelCatalogFetch(
        val entries: List<ModelCatalogEntry>,
        val error: String? = null,
    )

    private fun fetchOpenAiStyleModelCatalog(
        config: LlmProviderConfig,
        modelsUrl: String,
        cursorParameterName: String,
        configureConnection: (HttpURLConnection) -> Unit,
    ): ModelCatalogFetch {
        val entries = mutableListOf<ModelCatalogEntry>()
        var nextUrl = modelsUrl
        val visitedUrls = mutableSetOf<String>()
        var pageCount = 0
        var limitReached = false

        while (nextUrl.isNotBlank() && visitedUrls.add(nextUrl) && pageCount < MaxModelCatalogPages) {
            val pageUrl = nextUrl
            requireEncryptedOrLocalModelTransport(pageUrl)
            val connection = URL(pageUrl).openConnection() as HttpURLConnection
            connection.requestMethod = "GET"
            configureConnection(connection)
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000

            try {
                if (connection.responseCode != 200) {
                    val errorText = connection.errorStream?.bufferedReader()?.readText() ?: "HTTP ${connection.responseCode}"
                    return ModelCatalogFetch(entries.distinctBy { it.modelId }, errorText)
                }
                val responseText = connection.inputStream.bufferedReader().readText()
                val json = JSONObject(responseText)
                entries += parseOpenAiModelCatalogEntries(config, json.optJSONArray("data"))
                pageCount += 1
                nextUrl = nextModelCatalogPageUrl(
                    json = json,
                    currentUrl = pageUrl,
                    cursorParameterName = cursorParameterName,
                ).ifBlank {
                    nextCatalogLinkHeaderUrl(
                        currentUrl = pageUrl,
                        linkHeader = connection.getHeaderField("Link"),
                    )
                }
                limitReached = nextUrl.isNotBlank() && pageCount >= MaxModelCatalogPages
            } finally {
                connection.disconnect()
            }
        }

        return ModelCatalogFetch(
            entries = entries.distinctBy { it.modelId },
            error = if (limitReached) "Model catalog pagination stopped after $MaxModelCatalogPages pages." else null,
        )
    }

    private fun fetchGeminiModelCatalog(
        config: LlmProviderConfig,
        modelsUrl: String,
    ): ModelCatalogFetch {
        val entries = mutableListOf<ModelCatalogEntry>()
        var nextUrl = modelsUrl
        val visitedUrls = mutableSetOf<String>()
        var pageCount = 0
        var limitReached = false

        while (nextUrl.isNotBlank() && visitedUrls.add(nextUrl) && pageCount < MaxModelCatalogPages) {
            val pageUrl = nextUrl
            requireEncryptedOrLocalModelTransport(pageUrl)
            val connection = URL(pageUrl).openConnection() as HttpURLConnection
            connection.requestMethod = "GET"
            connection.setRequestProperty("Content-Type", "application/json")
            connection.applyLabLlmHeaders(config.customHeaders)
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000

            try {
                if (connection.responseCode != 200) {
                    val errorText = connection.errorStream?.bufferedReader()?.readText() ?: "HTTP ${connection.responseCode}"
                    return ModelCatalogFetch(entries.distinctBy { it.modelId }, errorText)
                }
                val responseText = connection.inputStream.bufferedReader().readText()
                val json = JSONObject(responseText)
                entries += parseGeminiModelCatalogEntries(json.optJSONArray("models"))
                pageCount += 1
                nextUrl = json.optString("nextPageToken")
                    .trim()
                    .takeIf(String::isNotBlank)
                    ?.let { token -> appendQueryParameter(pageUrl, "pageToken", token) }
                    .orEmpty()
                limitReached = nextUrl.isNotBlank() && pageCount >= MaxModelCatalogPages
            } finally {
                connection.disconnect()
            }
        }

        return ModelCatalogFetch(
            entries = entries.distinctBy { it.modelId },
            error = if (limitReached) "Model catalog pagination stopped after $MaxModelCatalogPages pages." else null,
        )
    }

    private fun parseGeminiModelCatalogEntries(modelsArray: JSONArray?): List<ModelCatalogEntry> {
        if (modelsArray == null) return emptyList()
        return buildList {
            for (i in 0 until modelsArray.length()) {
                val modelObj = modelsArray.optJSONObject(i) ?: continue
                val methods = modelObj.optJSONArray("supportedGenerationMethods")
                val supportsGenerateContent = methods == null || (0 until methods.length()).any { index ->
                    methods.optString(index) == "generateContent" ||
                        methods.optString(index) == "streamGenerateContent"
                }
                val modelId = modelObj.optString("name")
                    .removePrefix("models/")
                    .trim()
                if (supportsGenerateContent && modelId.isNotBlank()) {
                    add(ModelCatalogEntry(modelId, modelObj))
                }
            }
        }
    }

    private fun nextModelCatalogPageUrl(
        json: JSONObject,
        currentUrl: String,
        cursorParameterName: String,
    ): String {
        listOf("next_url", "nextUrl", "next_page", "nextPage", "next").forEach { key ->
            val value = json.optString(key).trim()
            if (value.isNotBlank() && !value.equals("null", ignoreCase = true)) {
                return resolveCatalogNextUrl(currentUrl, value, cursorParameterName)
            }
        }

        val hasMore = json.optBoolean("has_more", false) || json.optBoolean("hasMore", false)
        if (!hasMore) return ""
        val cursor = json.optString("last_id").trim()
            .ifBlank { json.optString("lastId").trim() }
            .ifBlank { lastCatalogModelId(json.optJSONArray("data")) }
        return cursor
            .takeIf(String::isNotBlank)
            ?.let { appendQueryParameter(currentUrl, cursorParameterName, it) }
            .orEmpty()
    }

    private fun nextCatalogLinkHeaderUrl(
        currentUrl: String,
        linkHeader: String?,
    ): String {
        val header = linkHeader?.trim().orEmpty()
        if (header.isBlank()) return ""
        val nextLink = header
            .split(',')
            .map(String::trim)
            .firstOrNull { part ->
                part.split(';')
                    .drop(1)
                    .map { it.trim().lowercase(Locale.US) }
                    .any { parameter -> parameter == "rel=\"next\"" || parameter == "rel=next" }
            }
            ?: return ""
        val target = nextLink
            .substringAfter('<', "")
            .substringBefore('>', "")
            .trim()
        if (target.isBlank()) return ""
        return resolveCatalogNextUrl(
            currentUrl = currentUrl,
            nextValue = target,
            cursorParameterName = "after",
        )
    }

    private fun resolveCatalogNextUrl(
        currentUrl: String,
        nextValue: String,
        cursorParameterName: String,
    ): String = when {
        nextValue.startsWith("http://", ignoreCase = true) || nextValue.startsWith("https://", ignoreCase = true) -> nextValue
        nextValue.startsWith("/") -> {
            val current = URL(currentUrl)
            "${current.protocol}://${current.host}${if (current.port >= 0) ":${current.port}" else ""}$nextValue"
        }
        else -> appendQueryParameter(currentUrl, cursorParameterName, nextValue)
    }

    private fun lastCatalogModelId(dataArray: JSONArray?): String {
        if (dataArray == null || dataArray.length() == 0) return ""
        val modelObj = dataArray.optJSONObject(dataArray.length() - 1) ?: return ""
        return modelObj.optString("id")
            .ifBlank { modelObj.optString("name") }
            .trim()
    }

    private fun appendQueryParameter(
        url: String,
        name: String,
        value: String,
    ): String {
        val encodedName = URLEncoder.encode(name, StandardCharsets.UTF_8.name())
        val encodedValue = URLEncoder.encode(value, StandardCharsets.UTF_8.name())
        val baseUrl = url.substringBefore('?')
        val query = url.substringAfter('?', "")
            .split('&')
            .filter { part -> part.isNotBlank() && part.substringBefore('=') != encodedName }
        return (query + "$encodedName=$encodedValue")
            .joinToString("&")
            .let { joinedQuery -> "$baseUrl?$joinedQuery" }
    }

    private fun fetchCodexCliModels(config: LlmProviderConfig): FetchModelsResult {
        val models = configuredCatalogModels(config)
        return FetchModelsResult(models, capabilities = buildCapabilities(config, models))
    }

    private fun configuredCatalogModels(config: LlmProviderConfig): List<String> {
        val models = (defaultModelIdsForProvider(config.providerType) + listOf(config.modelId) + config.manualModelIds)
            .map { modelId -> normalizeCatalogModelId(config.providerType, modelId) }
            .filter(String::isNotBlank)
            .distinct()
            .ifEmpty { listOf(normalizeCatalogModelId(config.providerType, config.providerType.defaultModelId)) }
        return when (config.providerType) {
            LlmProvider.AnyRouter -> prioritizeAnyRouterRoutableModels(models)
            LlmProvider.VertexExpress -> prioritizeGeminiModels(models)
            LlmProvider.DeepSeekChat -> prioritizeDeepSeekModels(
                normalizeDeepSeekCatalogModels(models)
            )
            else -> models
        }
    }

    private fun normalizeDeepSeekCatalogModels(models: List<String>): List<String> =
        (models + defaultModelIdsForProvider(LlmProvider.DeepSeekChat))
            .map(String::trim)
            .filter(String::isNotBlank)
            .distinct()

    private fun prioritizeDeepSeekModels(models: List<String>): List<String> =
        models
            .map(String::trim)
            .filter(String::isNotBlank)
            .distinct()
            .sortedWith(
                compareBy<String> { model ->
                    when (model.lowercase(Locale.US)) {
                        "deepseek-v4-pro" -> 0
                        "deepseek-v4-flash" -> 1
                        "deepseek-reasoner" -> 2
                        "deepseek-chat" -> 3
                        else -> 4
                    }
                }.thenBy { it.lowercase(Locale.US) }
            )

    private fun geminiModelVersionScore(modelId: String): Long {
        val normalized = modelId.lowercase(Locale.US)
        val numbers = Regex("""gemini[-_ ]?(\d+)(?:[._-](\d+))?""")
            .find(normalized)
            ?.groupValues
            .orEmpty()
        val major = numbers.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 9999) ?: 0
        val minor = numbers.getOrNull(2)?.toIntOrNull()?.coerceIn(0, 9999) ?: 0
        val previewBoost = if (normalized.contains("preview")) 1L else 0L
        return major * 10_000L + minor * 10L + previewBoost
    }

    private data class ModelCatalogEntry(
        val modelId: String,
        val metadata: JSONObject = JSONObject(),
    )

    private fun parseOpenAiModelCatalogEntries(
        config: LlmProviderConfig,
        dataArray: JSONArray?,
    ): List<ModelCatalogEntry> {
        if (dataArray == null) return emptyList()
        return buildList {
            for (index in 0 until dataArray.length()) {
                val modelObj = dataArray.optJSONObject(index) ?: continue
                val rawModelId = modelObj.optString("id")
                    .ifBlank { modelObj.optString("name") }
                    .trim()
                if (rawModelId.isBlank()) continue
                add(
                    ModelCatalogEntry(
                        modelId = normalizeCatalogModelId(config.providerType, rawModelId),
                        metadata = modelObj,
                    )
                )
            }
        }.distinctBy { it.modelId }
    }

    private fun normalizeCatalogModelId(
        providerType: LlmProvider,
        modelId: String,
    ): String = if (providerType == LlmProvider.AnyRouter) {
        canonicalAnyRouterModelId(modelId)
    } else {
        modelId.trim()
    }

    private fun buildCapabilities(
        config: LlmProviderConfig,
        models: List<String>,
    ): List<ModelCapability> = buildCapabilitiesFromEntries(
        config = config,
        entries = models.map { modelId -> ModelCatalogEntry(modelId.trim()) },
    )

    private fun buildCapabilitiesFromEntries(
        config: LlmProviderConfig,
        entries: List<ModelCatalogEntry>,
    ): List<ModelCapability> = entries
        .map { entry -> entry.copy(modelId = normalizeCatalogModelId(config.providerType, entry.modelId)) }
        .filter { it.modelId.isNotEmpty() }
        .distinctBy { it.modelId }
        .map { entry ->
            ModelCapability(
                modelId = entry.modelId,
                parameters = inferModelParameterSupport(config.providerType, entry.modelId)
                    .refineWithCatalogMetadata(entry.metadata),
            )
        }

    private fun ModelParameterSupport.refineWithCatalogMetadata(metadata: JSONObject): ModelParameterSupport {
        val supportedNames = metadata.supportedParameterNameSet()
        return copy(
            temperature = metadata.refinedParameterSupport(temperature, supportedNames, "temperature"),
            topP = metadata.refinedParameterSupport(topP, supportedNames, "top_p", "topP"),
            maxTokens = metadata.refinedParameterSupport(
                maxTokens,
                supportedNames,
                "max_tokens",
                "maxTokens",
                "max_completion_tokens",
                "max_output_tokens",
                "maxOutputTokens",
            ),
            reasoningEffort = metadata.refinedParameterSupport(
                reasoningEffort,
                supportedNames,
                "reasoning_effort",
                "reasoning",
                "thinking",
                "effort",
            ),
            verbosity = metadata.refinedParameterSupport(verbosity, supportedNames, "verbosity", "text_verbosity"),
            topK = metadata.refinedParameterSupport(topK, supportedNames, "top_k", "topK"),
            presencePenalty = metadata.refinedParameterSupport(
                presencePenalty,
                supportedNames,
                "presence_penalty",
                "presencePenalty",
            ),
            frequencyPenalty = metadata.refinedParameterSupport(
                frequencyPenalty,
                supportedNames,
                "frequency_penalty",
                "frequencyPenalty",
            ),
            seed = metadata.refinedParameterSupport(seed, supportedNames, "seed"),
            stopSequences = metadata.refinedParameterSupport(
                stopSequences,
                supportedNames,
                "stop",
                "stop_sequences",
                "stopSequences",
            ),
            toolCalling = metadata.refinedParameterSupport(
                toolCalling,
                supportedNames,
                "tools",
                "tool_choice",
                "tool_calling",
                "function_calling",
                "functionCalling",
            ),
            parallelToolCalls = metadata.refinedParameterSupport(
                parallelToolCalls,
                supportedNames,
                "parallel_tool_calls",
                "parallelToolCalls",
            ),
        )
    }

    private fun JSONObject.refinedParameterSupport(
        defaultSupported: Boolean,
        supportedNames: Set<String>,
        vararg aliases: String,
    ): Boolean {
        if (supportedNames.isNotEmpty()) {
            return aliases.any { alias -> normalizeCatalogParameterName(alias) in supportedNames }
        }
        return explicitParameterBoolean(*aliases) ?: defaultSupported
    }

    private fun JSONObject.supportedParameterNameSet(): Set<String> {
        val arrays = buildList {
            supportedParameterArrayKeys.forEach { key -> optJSONArray(key)?.let(::add) }
            supportedParameterObjectKeys.forEach { key ->
                optJSONObject(key)?.supportedParameterNameSet()?.takeIf(Set<String>::isNotEmpty)?.let { names ->
                    add(JSONArray().apply { names.forEach(::put) })
                }
            }
        }
        return arrays
            .flatMap { array ->
                buildList {
                    for (index in 0 until array.length()) {
                        array.optString(index).trim().takeIf(String::isNotEmpty)?.let(::add)
                    }
                }
            }
            .map(::normalizeCatalogParameterName)
            .filter(String::isNotEmpty)
            .toSet()
    }

    private fun JSONObject.explicitParameterBoolean(vararg aliases: String): Boolean? {
        val normalizedAliases = aliases
            .flatMap { alias -> listOf(alias, "supports_$alias") }
            .map(::normalizeCatalogParameterName)
            .toSet()
        keys().forEach { key ->
            val normalizedKey = normalizeCatalogParameterName(key)
            if (normalizedKey in normalizedAliases) {
                when (val value = opt(key)) {
                    is Boolean -> return value
                    is String -> value.trim().lowercase(Locale.US).let { text ->
                        if (text == "true") return true
                        if (text == "false") return false
                    }
                }
            }
        }
        supportedParameterObjectKeys.forEach { key ->
            optJSONObject(key)?.explicitParameterBoolean(*aliases)?.let { return it }
        }
        return null
    }

    private fun normalizeCatalogParameterName(value: String): String = value
        .trim()
        .replace(Regex("([a-z0-9])([A-Z])"), "$1_$2")
        .replace(Regex("[^A-Za-z0-9]+"), "_")
        .trim('_')
        .lowercase(Locale.US)

    private val supportedParameterArrayKeys = listOf(
        "supported_parameters",
        "supportedParameters",
        "parameters",
    )

    private val supportedParameterObjectKeys = listOf(
        "parameter_support",
        "parameterSupport",
        "capabilities",
        "supported",
    )

}
