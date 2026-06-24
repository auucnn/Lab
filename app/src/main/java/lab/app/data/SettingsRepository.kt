package lab.app.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.dataStore by preferencesDataStore(name = "lab_settings")

class SettingsRepository(
    private val context: Context,
    private val textProtector: SensitiveTextProtector = AndroidKeystoreSensitiveTextProtector,
) {
    val settings: Flow<AppSettings> = context.dataStore.data.map { preferences ->
        val defaults = AppSettings()
        val storedWorkspaceMode = AgentWorkspaceMode.fromStorage(preferences[AGENT_WORKSPACE_MODE])
        AppSettings(
            provider = LlmProvider.fromStorage(preferences[PROVIDER]),
            apiKey = revealPreference(preferences[API_KEY]),
            baseUrl = preferences[BASE_URL] ?: defaults.baseUrl,
            modelId = preferences[MODEL_ID] ?: defaults.modelId,
            systemPrompt = revealPreference(preferences[SYSTEM_PROMPT], defaults.systemPrompt),
            tavilyApiKey = revealPreference(preferences[TAVILY_API_KEY]),
            tavilyBaseUrl = normalizeTavilyBaseUrl(preferences[TAVILY_BASE_URL] ?: defaults.tavilyBaseUrl),
            llmInactivityReconnectTimeoutSeconds = normalizeLlmInactivityReconnectTimeoutSeconds(
                preferences[LLM_INACTIVITY_RECONNECT_TIMEOUT_SECONDS]
            ),
            keepTasksRunningInBackground = preferences[KEEP_TASKS_RUNNING_IN_BACKGROUND] ?: true,
            notifyOnTaskCompletion = preferences[NOTIFY_ON_TASK_COMPLETION] ?: true,
            agentWorkspaceMode = if (preferences[WORKSPACE_MODE_INITIALIZED] == true) {
                storedWorkspaceMode
            } else {
                defaults.agentWorkspaceMode
            },
            termuxSetupCompleted = preferences[TERMUX_SETUP_COMPLETED] ?: false,
            termuxSetupNoticeDismissed = preferences[TERMUX_SETUP_NOTICE_DISMISSED] ?: false,
            termuxEnvironmentVariables = parseTermuxEnvironmentVariables(
                revealPreference(preferences[TERMUX_ENVIRONMENT_VARIABLES])
            ),
            agentModeAuthorizationEnabled =
                preferences[AGENT_MODE_AUTHORIZATION_ENABLED] ?: defaults.agentModeAuthorizationEnabled,
            agentModeAuthorizationMethod = AgentModeAuthorizationMethod.fromStorage(
                preferences[AGENT_MODE_AUTHORIZATION_METHOD],
                defaultValue = defaultAgentModeAuthorizationMethod(context),
            ),
            language = AppLanguage.fromStorage(preferences[LANGUAGE]),
            themeMode = AppThemeMode.fromStorage(preferences[THEME_MODE]),
            defaultChatModelKey = preferences[DEFAULT_CHAT_MODEL_KEY].orEmpty(),
            defaultTitleModelKey = preferences[DEFAULT_TITLE_MODEL_KEY].orEmpty(),
            defaultNamingModelKey = preferences[DEFAULT_NAMING_MODEL_KEY].orEmpty(),
            defaultCompactingModelKey = preferences[DEFAULT_COMPACTING_MODEL_KEY].orEmpty(),
            unsupportedParallelToolCallProviderKeys = parseStoredStringList(
                preferences[UNSUPPORTED_PARALLEL_TOOL_CALL_PROVIDER_KEYS].orEmpty()
            ),
            basicFunctionCallingCompatibilityMode =
                preferences[BASIC_FUNCTION_CALLING_COMPATIBILITY_MODE] ?: false,
            openAiChatInstructionRole = OpenAiChatInstructionRole.fromStorage(
                preferences[OPENAI_CHAT_INSTRUCTION_ROLE]
            ),
            temperature = preferences[TEMPERATURE]?.toDoubleOrNull(),
            topP = preferences[TOP_P]?.toDoubleOrNull(),
            maxTokens = preferences[MAX_TOKENS]?.toIntOrNull(),
            reasoningEffort = preferences[REASONING_EFFORT]?.takeIf(String::isNotBlank) ?: defaults.reasoningEffort,
            verbosity = preferences[VERBOSITY]?.takeIf(String::isNotBlank) ?: defaults.verbosity,
            topK = preferences[TOP_K]?.toIntOrNull(),
            presencePenalty = preferences[PRESENCE_PENALTY]?.toDoubleOrNull(),
            frequencyPenalty = preferences[FREQUENCY_PENALTY]?.toDoubleOrNull(),
            seed = preferences[SEED]?.toIntOrNull(),
            stopSequences = parseStoredStringList(preferences[STOP_SEQUENCES].orEmpty()),
            extraBodyJson = revealPreference(preferences[EXTRA_BODY_JSON]),
            onboardingSeenVersion = preferences[ONBOARDING_SEEN_VERSION] ?: 0,
            onboardingCompletedVersion = preferences[ONBOARDING_COMPLETED_VERSION] ?: 0,
            privacyPolicyAccepted = preferences[PRIVACY_POLICY_ACCEPTED] ?: false,
            lastUpdateCheckAtMillis = preferences[LAST_UPDATE_CHECK_AT_MILLIS] ?: 0L,
        )
    }

    // ── Multi-Provider support ───────────────────────────────────────────────
    val providerConfigs: Flow<List<LlmProviderConfig>> = context.dataStore.data.map { preferences ->
        parseProviderConfigs(revealPreference(preferences[PROVIDER_CONFIGS]))
    }

    suspend fun upsertProviderConfig(config: LlmProviderConfig) {
        context.dataStore.edit { prefs ->
            val current = parseStoredProviderConfigs(prefs).toMutableList()
            val existingIndex = current.indexOfFirst { it.id == config.id }
            val updatedConfig = config.copy(updatedAtMillis = System.currentTimeMillis())
            if (existingIndex >= 0) {
                current[existingIndex] = updatedConfig
            } else {
                current.add(updatedConfig)
            }
            prefs[PROVIDER_CONFIGS] = protectPreference(serializeProviderConfigs(current))
        }
    }

    suspend fun removeProviderConfig(id: String) {
        context.dataStore.edit { prefs ->
            val current = parseStoredProviderConfigs(prefs)
            val updated = current.filter { it.id != id }
            prefs[PROVIDER_CONFIGS] = protectPreference(serializeProviderConfigs(updated))
        }
    }

    suspend fun setProviderEnabled(
        id: String,
        enabled: Boolean,
    ) {
        context.dataStore.edit { prefs ->
            val current = parseStoredProviderConfigs(prefs)
            val currentProvider = LlmProvider.fromStorage(prefs[PROVIDER])
            val currentApiKey = revealPreference(prefs[API_KEY])
            val currentBaseUrl = prefs[BASE_URL] ?: AppSettings().baseUrl
            val currentModelId = prefs[MODEL_ID] ?: AppSettings().modelId
            val toggledConfigWasCurrent = current
                .firstOrNull { it.id == id }
                ?.matchesStoredModel(
                    provider = currentProvider,
                    apiKey = currentApiKey,
                    baseUrl = currentBaseUrl,
                    modelId = currentModelId,
                ) == true
            val updated = current.map { config ->
                if (config.id == id) config.copy(isEnabled = enabled) else config
            }
            prefs[PROVIDER_CONFIGS] = protectPreference(serializeProviderConfigs(updated))

            val availableOptions = updated.availableModelOptions()
            val currentStillAvailable = availableOptions.any {
                it.matchesStoredModel(
                    provider = currentProvider,
                    apiKey = currentApiKey,
                    baseUrl = currentBaseUrl,
                    modelId = currentModelId,
                )
            }
            val fallbackOption = availableOptions.firstOrNull()
            if (!enabled && toggledConfigWasCurrent && !currentStillAvailable && fallbackOption != null) {
                prefs[PROVIDER] = fallbackOption.providerType.storageValue
                prefs[API_KEY] = protectPreference(fallbackOption.apiKey)
                prefs[BASE_URL] = fallbackOption.baseUrl
                prefs[MODEL_ID] = fallbackOption.modelId
                prefs[OPENAI_CHAT_INSTRUCTION_ROLE] = fallbackOption.openAiChatInstructionRole.storageValue
                fallbackOption.temperature?.let { prefs[TEMPERATURE] = it.toString() } ?: prefs.remove(TEMPERATURE)
                fallbackOption.topP?.let { prefs[TOP_P] = it.toString() } ?: prefs.remove(TOP_P)
                fallbackOption.maxTokens?.let { prefs[MAX_TOKENS] = it.toString() } ?: prefs.remove(MAX_TOKENS)
                prefs[REASONING_EFFORT] = fallbackOption.reasoningEffort
                prefs[VERBOSITY] = fallbackOption.verbosity
                fallbackOption.topK?.let { prefs[TOP_K] = it.toString() } ?: prefs.remove(TOP_K)
                fallbackOption.presencePenalty?.let { prefs[PRESENCE_PENALTY] = it.toString() } ?: prefs.remove(PRESENCE_PENALTY)
                fallbackOption.frequencyPenalty?.let { prefs[FREQUENCY_PENALTY] = it.toString() } ?: prefs.remove(FREQUENCY_PENALTY)
                fallbackOption.seed?.let { prefs[SEED] = it.toString() } ?: prefs.remove(SEED)
                prefs[STOP_SEQUENCES] = serializeStoredStringList(fallbackOption.stopSequences)
                prefs[EXTRA_BODY_JSON] = protectPreference(fallbackOption.extraBodyJson)
            }
        }
    }

    suspend fun protectStoredSensitiveSettings() {
        context.dataStore.edit { prefs ->
            prefs.protectStringIfPlain(API_KEY)
            prefs.protectStringIfPlain(SYSTEM_PROMPT)
            prefs.protectStringIfPlain(TAVILY_API_KEY)
            prefs.protectStringIfPlain(TERMUX_ENVIRONMENT_VARIABLES)
            prefs.protectStringIfPlain(EXTRA_BODY_JSON)
            prefs.protectStringIfPlain(PROVIDER_CONFIGS)
        }
    }

    private fun parseStoredProviderConfigs(preferences: Preferences): List<LlmProviderConfig> =
        parseProviderConfigs(revealPreference(preferences[PROVIDER_CONFIGS]))

    private fun revealPreference(
        value: String?,
        defaultValue: String = "",
    ): String = value?.let(textProtector::reveal) ?: defaultValue

    private fun protectPreference(value: String): String = textProtector.protect(value)

    private fun androidx.datastore.preferences.core.MutablePreferences.protectStringIfPlain(
        key: Preferences.Key<String>,
    ) {
        val value = this[key] ?: return
        if (value.isNotBlank() && !textProtector.isProtected(value)) {
            this[key] = protectPreference(value)
        }
    }

    // ── Legacy single-provider methods ───────────────────────────────────────

    suspend fun replaceImportedSettings(
        settings: AppSettings,
        providerConfigs: List<LlmProviderConfig>,
    ) {
        context.dataStore.edit {
            it[PROVIDER] = settings.provider.storageValue
            it[API_KEY] = protectPreference(settings.apiKey)
            it[BASE_URL] = settings.baseUrl
            it[MODEL_ID] = settings.modelId
            it[SYSTEM_PROMPT] = protectPreference(settings.systemPrompt)
            it[TAVILY_API_KEY] = protectPreference(settings.tavilyApiKey)
            it[TAVILY_BASE_URL] = normalizeTavilyBaseUrl(settings.tavilyBaseUrl)
            it[LLM_INACTIVITY_RECONNECT_TIMEOUT_SECONDS] =
                normalizeLlmInactivityReconnectTimeoutSeconds(
                    settings.llmInactivityReconnectTimeoutSeconds
                )
            it[KEEP_TASKS_RUNNING_IN_BACKGROUND] = settings.keepTasksRunningInBackground
            it[NOTIFY_ON_TASK_COMPLETION] = settings.notifyOnTaskCompletion
            it[AGENT_WORKSPACE_MODE] = settings.agentWorkspaceMode.storageValue
            it[WORKSPACE_MODE_INITIALIZED] = true
            it[TERMUX_SETUP_COMPLETED] = settings.termuxSetupCompleted
            it[TERMUX_SETUP_NOTICE_DISMISSED] = settings.termuxSetupNoticeDismissed
            it[TERMUX_ENVIRONMENT_VARIABLES] =
                protectPreference(serializeTermuxEnvironmentVariables(settings.termuxEnvironmentVariables))
            it[AGENT_MODE_AUTHORIZATION_ENABLED] = settings.agentModeAuthorizationEnabled
            it[AGENT_MODE_AUTHORIZATION_METHOD] = settings.agentModeAuthorizationMethod.storageValue
            it[LANGUAGE] = settings.language.storageValue
            it[THEME_MODE] = settings.themeMode.storageValue
            it[DEFAULT_CHAT_MODEL_KEY] = settings.defaultChatModelKey
            it[DEFAULT_TITLE_MODEL_KEY] = settings.defaultTitleModelKey
            it[DEFAULT_NAMING_MODEL_KEY] = settings.defaultNamingModelKey
            it[DEFAULT_COMPACTING_MODEL_KEY] = settings.defaultCompactingModelKey
            it[UNSUPPORTED_PARALLEL_TOOL_CALL_PROVIDER_KEYS] =
                serializeStoredStringList(settings.unsupportedParallelToolCallProviderKeys)
            it[BASIC_FUNCTION_CALLING_COMPATIBILITY_MODE] = settings.basicFunctionCallingCompatibilityMode
            it[OPENAI_CHAT_INSTRUCTION_ROLE] = settings.openAiChatInstructionRole.storageValue
            settings.temperature?.let { value -> it[TEMPERATURE] = value.toString() } ?: it.remove(TEMPERATURE)
            settings.topP?.let { value -> it[TOP_P] = value.toString() } ?: it.remove(TOP_P)
            settings.maxTokens?.let { value -> it[MAX_TOKENS] = value.toString() } ?: it.remove(MAX_TOKENS)
            it[REASONING_EFFORT] = settings.reasoningEffort
            it[VERBOSITY] = settings.verbosity
            settings.topK?.let { value -> it[TOP_K] = value.toString() } ?: it.remove(TOP_K)
            settings.presencePenalty?.let { value -> it[PRESENCE_PENALTY] = value.toString() } ?: it.remove(PRESENCE_PENALTY)
            settings.frequencyPenalty?.let { value -> it[FREQUENCY_PENALTY] = value.toString() } ?: it.remove(FREQUENCY_PENALTY)
            settings.seed?.let { value -> it[SEED] = value.toString() } ?: it.remove(SEED)
            it[STOP_SEQUENCES] = serializeStoredStringList(settings.stopSequences)
            it[EXTRA_BODY_JSON] = protectPreference(settings.extraBodyJson)
            it[ONBOARDING_SEEN_VERSION] = settings.onboardingSeenVersion
            it[ONBOARDING_COMPLETED_VERSION] = settings.onboardingCompletedVersion
            it[PRIVACY_POLICY_ACCEPTED] = settings.privacyPolicyAccepted
            it[LAST_UPDATE_CHECK_AT_MILLIS] = settings.lastUpdateCheckAtMillis
            it[PROVIDER_CONFIGS] = protectPreference(serializeProviderConfigs(providerConfigs))
        }
    }

    suspend fun updateApiKey(value: String) {
        context.dataStore.edit { it[API_KEY] = protectPreference(value) }
    }

    suspend fun updateBaseUrl(value: String) {
        context.dataStore.edit { it[BASE_URL] = value }
    }

    suspend fun updateModelId(value: String) {
        context.dataStore.edit { it[MODEL_ID] = value }
    }

    suspend fun updateSystemPrompt(value: String) {
        context.dataStore.edit { it[SYSTEM_PROMPT] = protectPreference(value) }
    }

    suspend fun updateTavilyApiKey(value: String) {
        context.dataStore.edit { it[TAVILY_API_KEY] = protectPreference(value) }
    }

    suspend fun updateTavilyBaseUrl(value: String) {
        context.dataStore.edit { it[TAVILY_BASE_URL] = normalizeTavilyBaseUrl(value) }
    }

    suspend fun updateLanguage(language: AppLanguage) {
        context.dataStore.edit { it[LANGUAGE] = language.storageValue }
    }

    suspend fun updateThemeMode(themeMode: AppThemeMode) {
        context.dataStore.edit { it[THEME_MODE] = themeMode.storageValue }
    }

    suspend fun updateSettings(settings: AppSettings) {
        context.dataStore.edit {
            it[PROVIDER] = settings.provider.storageValue
            it[API_KEY] = protectPreference(settings.apiKey)
            it[BASE_URL] = settings.baseUrl
            it[MODEL_ID] = settings.modelId
            it[SYSTEM_PROMPT] = protectPreference(settings.systemPrompt)
            it[TAVILY_API_KEY] = protectPreference(settings.tavilyApiKey)
            it[TAVILY_BASE_URL] = normalizeTavilyBaseUrl(settings.tavilyBaseUrl)
            it[LLM_INACTIVITY_RECONNECT_TIMEOUT_SECONDS] =
                normalizeLlmInactivityReconnectTimeoutSeconds(
                    settings.llmInactivityReconnectTimeoutSeconds
                )
            it[KEEP_TASKS_RUNNING_IN_BACKGROUND] = settings.keepTasksRunningInBackground
            it[NOTIFY_ON_TASK_COMPLETION] = settings.notifyOnTaskCompletion
            it[AGENT_WORKSPACE_MODE] = settings.agentWorkspaceMode.storageValue
            it[WORKSPACE_MODE_INITIALIZED] = true
            it[TERMUX_SETUP_COMPLETED] = settings.termuxSetupCompleted
            it[TERMUX_SETUP_NOTICE_DISMISSED] = settings.termuxSetupNoticeDismissed
            it[TERMUX_ENVIRONMENT_VARIABLES] =
                protectPreference(serializeTermuxEnvironmentVariables(settings.termuxEnvironmentVariables))
            it[AGENT_MODE_AUTHORIZATION_ENABLED] = settings.agentModeAuthorizationEnabled
            it[AGENT_MODE_AUTHORIZATION_METHOD] = settings.agentModeAuthorizationMethod.storageValue
            it[LANGUAGE] = settings.language.storageValue
            it[THEME_MODE] = settings.themeMode.storageValue
            it[DEFAULT_CHAT_MODEL_KEY] = settings.defaultChatModelKey
            it[DEFAULT_TITLE_MODEL_KEY] = settings.defaultTitleModelKey
            it[DEFAULT_NAMING_MODEL_KEY] = settings.defaultNamingModelKey
            it[DEFAULT_COMPACTING_MODEL_KEY] = settings.defaultCompactingModelKey
            it[UNSUPPORTED_PARALLEL_TOOL_CALL_PROVIDER_KEYS] =
                serializeStoredStringList(settings.unsupportedParallelToolCallProviderKeys)
            it[BASIC_FUNCTION_CALLING_COMPATIBILITY_MODE] = settings.basicFunctionCallingCompatibilityMode
            it[OPENAI_CHAT_INSTRUCTION_ROLE] = settings.openAiChatInstructionRole.storageValue
            settings.temperature?.let { value -> it[TEMPERATURE] = value.toString() } ?: it.remove(TEMPERATURE)
            settings.topP?.let { value -> it[TOP_P] = value.toString() } ?: it.remove(TOP_P)
            settings.maxTokens?.let { value -> it[MAX_TOKENS] = value.toString() } ?: it.remove(MAX_TOKENS)
            it[REASONING_EFFORT] = settings.reasoningEffort
            it[VERBOSITY] = settings.verbosity
            settings.topK?.let { value -> it[TOP_K] = value.toString() } ?: it.remove(TOP_K)
            settings.presencePenalty?.let { value -> it[PRESENCE_PENALTY] = value.toString() } ?: it.remove(PRESENCE_PENALTY)
            settings.frequencyPenalty?.let { value -> it[FREQUENCY_PENALTY] = value.toString() } ?: it.remove(FREQUENCY_PENALTY)
            settings.seed?.let { value -> it[SEED] = value.toString() } ?: it.remove(SEED)
            it[STOP_SEQUENCES] = serializeStoredStringList(settings.stopSequences)
            it[EXTRA_BODY_JSON] = protectPreference(settings.extraBodyJson)
            it[PRIVACY_POLICY_ACCEPTED] = settings.privacyPolicyAccepted
            it[LAST_UPDATE_CHECK_AT_MILLIS] = settings.lastUpdateCheckAtMillis
        }
    }

    suspend fun markParallelToolCallsUnsupported(providerKey: String) {
        val normalizedProviderKey = providerKey.trim()
        if (normalizedProviderKey.isBlank()) return
        context.dataStore.edit { prefs ->
            val current = parseStoredStringList(
                prefs[UNSUPPORTED_PARALLEL_TOOL_CALL_PROVIDER_KEYS].orEmpty()
            )
            if (normalizedProviderKey !in current) {
                prefs[UNSUPPORTED_PARALLEL_TOOL_CALL_PROVIDER_KEYS] =
                    serializeStoredStringList((current + normalizedProviderKey).takeLast(MaxUnsupportedParallelToolCallKeys))
            }
        }
    }

    suspend fun updatePrivacyPolicyAccepted(accepted: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[PRIVACY_POLICY_ACCEPTED] = accepted
        }
    }

    suspend fun updateOnboardingSeenVersion(version: Int) {
        context.dataStore.edit { prefs ->
            prefs[ONBOARDING_SEEN_VERSION] = version
        }
    }

    suspend fun updateOnboardingCompletedVersion(version: Int) {
        context.dataStore.edit { prefs ->
            prefs[ONBOARDING_COMPLETED_VERSION] = version
        }
    }

    suspend fun updateLastUpdateCheckAtMillis(value: Long) {
        context.dataStore.edit { prefs ->
            prefs[LAST_UPDATE_CHECK_AT_MILLIS] = value
        }
    }

    suspend fun isWorkspaceModeInitialized(): Boolean =
        context.dataStore.data.map { preferences ->
            preferences[WORKSPACE_MODE_INITIALIZED] ?: false
        }.first()

    private companion object {
        val PROVIDER = stringPreferencesKey("provider")
        val API_KEY = stringPreferencesKey("api_key")
        val BASE_URL = stringPreferencesKey("base_url")
        val MODEL_ID = stringPreferencesKey("model_id")
        val SYSTEM_PROMPT = stringPreferencesKey("system_prompt")
        val TAVILY_API_KEY = stringPreferencesKey("tavily_api_key")
        val TAVILY_BASE_URL = stringPreferencesKey("tavily_base_url")
        val LLM_INACTIVITY_RECONNECT_TIMEOUT_SECONDS =
            intPreferencesKey("llm_inactivity_reconnect_timeout_seconds")
        val KEEP_TASKS_RUNNING_IN_BACKGROUND =
            booleanPreferencesKey("keep_tasks_running_in_background")
        val NOTIFY_ON_TASK_COMPLETION =
            booleanPreferencesKey("notify_on_task_completion")
        val AGENT_WORKSPACE_MODE = stringPreferencesKey("agent_workspace_mode")
        val WORKSPACE_MODE_INITIALIZED =
            booleanPreferencesKey("workspace_mode_initialized")
        val TERMUX_SETUP_COMPLETED =
            booleanPreferencesKey("termux_setup_completed")
        val TERMUX_SETUP_NOTICE_DISMISSED =
            booleanPreferencesKey("termux_setup_notice_dismissed")
        val TERMUX_ENVIRONMENT_VARIABLES =
            stringPreferencesKey("termux_environment_variables")
        val AGENT_MODE_AUTHORIZATION_ENABLED =
            booleanPreferencesKey("agent_mode_authorization_enabled")
        val AGENT_MODE_AUTHORIZATION_METHOD =
            stringPreferencesKey("agent_mode_authorization_method")
        val LANGUAGE = stringPreferencesKey("language")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DEFAULT_CHAT_MODEL_KEY = stringPreferencesKey("default_chat_model_key")
        val DEFAULT_TITLE_MODEL_KEY = stringPreferencesKey("default_title_model_key")
        val DEFAULT_NAMING_MODEL_KEY = stringPreferencesKey("default_naming_model_key")
        val DEFAULT_COMPACTING_MODEL_KEY = stringPreferencesKey("default_compacting_model_key")
        val UNSUPPORTED_PARALLEL_TOOL_CALL_PROVIDER_KEYS =
            stringPreferencesKey("unsupported_parallel_tool_call_provider_keys")
        val BASIC_FUNCTION_CALLING_COMPATIBILITY_MODE =
            booleanPreferencesKey("basic_function_calling_compatibility_mode")
        val OPENAI_CHAT_INSTRUCTION_ROLE = stringPreferencesKey("openai_chat_instruction_role")
        val TEMPERATURE = stringPreferencesKey("temperature")
        val TOP_P = stringPreferencesKey("top_p")
        val MAX_TOKENS = stringPreferencesKey("max_tokens")
        val REASONING_EFFORT = stringPreferencesKey("reasoning_effort")
        val VERBOSITY = stringPreferencesKey("verbosity")
        val TOP_K = stringPreferencesKey("top_k")
        val PRESENCE_PENALTY = stringPreferencesKey("presence_penalty")
        val FREQUENCY_PENALTY = stringPreferencesKey("frequency_penalty")
        val SEED = stringPreferencesKey("seed")
        val STOP_SEQUENCES = stringPreferencesKey("stop_sequences")
        val EXTRA_BODY_JSON = stringPreferencesKey("extra_body_json")
        val PROVIDER_CONFIGS = stringPreferencesKey("provider_configs")
        val ONBOARDING_SEEN_VERSION = intPreferencesKey("onboarding_seen_version")
        val ONBOARDING_COMPLETED_VERSION = intPreferencesKey("onboarding_completed_version")
        val PRIVACY_POLICY_ACCEPTED = booleanPreferencesKey("privacy_policy_accepted")
        val LAST_UPDATE_CHECK_AT_MILLIS = longPreferencesKey("last_update_check_at_millis")
        const val MaxUnsupportedParallelToolCallKeys = 128
    }
}

private fun LlmProviderConfig.matchesStoredModel(
    provider: LlmProvider,
    apiKey: String,
    baseUrl: String,
    modelId: String,
): Boolean =
    providerType == provider &&
        this.apiKey.trim() == apiKey.trim() &&
        this.baseUrl.trim() == baseUrl.trim() &&
        enabledModels().contains(modelId.trim())

private fun ProviderModelOption.matchesStoredModel(
    provider: LlmProvider,
    apiKey: String,
    baseUrl: String,
    modelId: String,
): Boolean =
    providerType == provider &&
        this.apiKey.trim() == apiKey.trim() &&
        this.baseUrl.trim() == baseUrl.trim() &&
        this.modelId.trim() == modelId.trim()

private fun parseStoredStringList(rawValue: String): List<String> {
    if (rawValue.isBlank()) return emptyList()
    return runCatching {
        val array = JSONArray(rawValue)
        buildList {
            for (index in 0 until array.length()) {
                val value = array.optString(index).trim()
                if (value.isNotEmpty()) {
                    add(value)
                }
            }
        }.distinct()
    }.getOrDefault(emptyList())
}

private fun serializeStoredStringList(values: List<String>): String =
    JSONArray().apply {
        values.map(String::trim)
            .filter(String::isNotEmpty)
            .distinct()
            .forEach(::put)
    }.toString()

private val TermuxEnvironmentVariableNamePattern = Regex("^[A-Za-z_][A-Za-z0-9_]*$")

fun normalizeTermuxEnvironmentVariables(
    variables: List<TermuxEnvironmentVariable>,
): List<TermuxEnvironmentVariable> =
    variables
        .mapNotNull { variable ->
            val name = variable.name.trim()
            if (!TermuxEnvironmentVariableNamePattern.matches(name)) {
                null
            } else {
                TermuxEnvironmentVariable(name = name, value = variable.value)
            }
        }
        .distinctBy { it.name }

private fun parseTermuxEnvironmentVariables(rawValue: String): List<TermuxEnvironmentVariable> {
    if (rawValue.isBlank()) return emptyList()
    return runCatching {
        val array = JSONArray(rawValue)
        normalizeTermuxEnvironmentVariables(
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    add(
                        TermuxEnvironmentVariable(
                            name = item.optString("name"),
                            value = item.optString("value"),
                        )
                    )
                }
            }
        )
    }.getOrDefault(emptyList())
}

private fun serializeTermuxEnvironmentVariables(
    variables: List<TermuxEnvironmentVariable>,
): String =
    JSONArray().apply {
        normalizeTermuxEnvironmentVariables(variables).forEach { variable ->
            put(
                JSONObject().apply {
                    put("name", variable.name)
                    put("value", variable.value)
                }
            )
        }
    }.toString()

private val ShizukuManagerPackages = listOf(
    "moe.shizuku.privileged.api",
    "moe.shizuku.manager",
)

private fun defaultAgentModeAuthorizationMethod(
    context: Context,
): AgentModeAuthorizationMethod =
    if (isAnyPackageInstalled(context, ShizukuManagerPackages)) {
        AgentModeAuthorizationMethod.Shizuku
    } else {
        AgentModeAuthorizationMethod.Root
    }

private fun isAnyPackageInstalled(
    context: Context,
    packageNames: List<String>,
): Boolean {
    val packageManager = context.packageManager
    return packageNames.any { packageName ->
        runCatching {
            packageManager.getPackageInfo(packageName, 0)
        }.isSuccess
    }
}
