package lab.app.data

import lab.app.termux.TermuxBashTool
import lab.app.termux.TermuxSetupState
import java.util.Locale
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject

private const val DefaultDiagnosticsLogTailChars = 20_000
private const val MaxDiagnosticsLogTailChars = 80_000

class LabSelfManagementTool(
    private val settingsRepository: SettingsRepository,
    private val extensionsRepository: AgentExtensionsRepository,
    private val skillManager: AgentSkillManager,
    private val bashTool: TermuxBashTool,
    private val rootSetupController: RootSetupController,
    private val agentModeController: AgentModeController,
    private val mcpClientManager: McpClientManager,
    private val scheduledTaskManager: ScheduledTaskManager,
    private val diagnosticLogger: LabDiagnosticLogger = LabDiagnosticLogger.NoOp,
) {
    fun toolDefinitions(): List<JSONObject> = listOf(
        buildLabToolDefinition(
            name = "lab_config_get",
            description = "Read safe Lab configuration and model-interface metadata: general app preferences, web tools, reliability, model interface, skills, MCP servers, Termux, GUI Control, scheduled tasks, and diagnostics. API keys, base URLs, custom headers, and system-instruction text are omitted.",
            properties = JSONObject().apply {
                put(
                    "categories",
                    JSONObject().apply {
                        put("type", "array")
                        put("description", "Optional categories to read. Omit or pass an empty array to read all supported categories.")
                        put(
                            "items",
                            JSONObject().apply {
                                put("type", "string")
                                put(
                                    "enum",
                                    JSONArray(
                                        listOf(
                                            "general",
                                            "web_tools",
                                            "reliability",
                                            "system_instruction",
                                            "model_interface",
                                            "agent_skills",
                                            "mcp_servers",
                                            "termux",
                                            "agent_mode",
                                            "scheduled_tasks",
                                            "diagnostics",
                                        )
                                    ),
                                )
                            },
                        )
                    },
                )
            },
        ),
        buildLabToolDefinition(
            name = "lab_config_set",
            description = "Modify allowed Lab settings. This tool can tune safe model-interface generation parameters for the active settings or an existing provider_config_id, but cannot modify LLM provider, model, base URL, provider API keys, default model selections, or system-instruction text.",
            properties = JSONObject().apply {
                put(
                    "category",
                    JSONObject().apply {
                        put("type", "string")
                        put("enum", JSONArray(listOf("general", "web_tools", "reliability", "model_interface", "termux", "agent_mode")))
                        put("description", "Allowed settings category to update.")
                    },
                )
                put(
                    "settings",
                    JSONObject().apply {
                        put("type", "object")
                        put("description", "Patch object for the selected category.")
                        put("additionalProperties", true)
                    },
                )
            },
            required = listOf("category", "settings"),
        ),
        buildLabToolDefinition(
            name = "lab_skill_manage",
            description = "List, install, enable, disable, or remove Lab Agent Skills. Remote installs accept GitHub repository URLs or zip URLs supported by Lab.",
            properties = JSONObject().apply {
                put(
                    "action",
                    JSONObject().apply {
                        put("type", "string")
                        put("enum", JSONArray(listOf("list", "install_remote", "remove", "set_enabled")))
                    },
                )
                put("skill_id", JSONObject().apply { put("type", "string") })
                put("url", JSONObject().apply { put("type", "string") })
                put("enabled", JSONObject().apply { put("type", "boolean") })
            },
            required = listOf("action"),
        ),
        buildLabToolDefinition(
            name = "lab_mcp_manage",
            description = "List, add, update, enable, disable, or remove Lab MCP server configurations. Supports streamable HTTP and stdio MCP servers.",
            properties = JSONObject().apply {
                put(
                    "action",
                    JSONObject().apply {
                        put("type", "string")
                        put(
                            "enum",
                            JSONArray(
                                listOf(
                                    "list",
                                    "upsert_streamable_http",
                                    "upsert_stdio",
                                    "remove",
                                    "set_enabled",
                                )
                            ),
                        )
                    },
                )
                put("server_id", JSONObject().apply { put("type", "string") })
                put("display_name", JSONObject().apply { put("type", "string") })
                put("url", JSONObject().apply { put("type", "string") })
                put("command", JSONObject().apply { put("type", "string") })
                put("arguments", stringArraySchema("Command-line arguments for stdio MCP servers."))
                put("args", stringArraySchema("Alias for arguments."))
                put("working_directory", JSONObject().apply { put("type", "string") })
                put("enabled", JSONObject().apply { put("type", "boolean") })
                put(
                    "connect_timeout_millis",
                    mcpTimeoutMillisSchema("Connection timeout in milliseconds. Valid range is $McpTimeoutRangeLabel. Defaults to $DefaultMcpConnectTimeoutMillis."),
                )
                put(
                    "request_timeout_millis",
                    mcpTimeoutMillisSchema("Request timeout in milliseconds. Valid range is $McpTimeoutRangeLabel. Defaults to $DefaultMcpRequestTimeoutMillis."),
                )
                put("headers", keyValueArraySchema("HTTP headers for streamable HTTP MCP servers."))
                put("environment", keyValueArraySchema("Environment variables for stdio MCP servers."))
            },
            required = listOf("action"),
        ),
        buildLabToolDefinition(
            name = "lab_termux_manage",
            description = "Inspect or repair Lab's Termux integration without using the bash tool. Root setup may trigger a system su request.",
            properties = JSONObject().apply {
                put(
                    "action",
                    JSONObject().apply {
                        put("type", "string")
                        put("enum", JSONArray(listOf("inspect_setup", "inspect_root_setup", "configure_root_access")))
                    },
                )
            },
            required = listOf("action"),
        ),
        buildLabToolDefinition(
            name = "lab_agent_mode_manage",
            description = "Read or change GUI Control authorization settings, refresh status, request Shizuku permission, and manage the current virtual display. Does not operate the display UI; use agent_display for that when GUI Control is enabled for the chat.",
            properties = JSONObject().apply {
                put(
                    "action",
                    JSONObject().apply {
                        put("type", "string")
                        put(
                            "enum",
                            JSONArray(
                                listOf(
                                    "inspect_authorization",
                                    "set_authorization",
                                    "refresh_authorization",
                                    "request_shizuku_permission",
                                    "stop_display",
                                    "refresh_displays",
                                )
                            ),
                        )
                    },
                )
                put("enabled", JSONObject().apply { put("type", "boolean") })
                put(
                    "method",
                    JSONObject().apply {
                        put("type", "string")
                        put("enum", JSONArray(listOf("root", "shizuku")))
                    },
                )
            },
            required = listOf("action"),
        ),
        buildLabToolDefinition(
            name = "lab_scheduled_task_manage",
            description = "List, create, update, enable, disable, or remove Lab scheduled tasks. Scheduled tasks wake Lab at the next matching time and run the prompt as an automated Agent turn.",
            properties = JSONObject().apply {
                put(
                    "action",
                    JSONObject().apply {
                        put("type", "string")
                        put("enum", JSONArray(listOf("list", "create", "update", "remove", "set_enabled")))
                    },
                )
                put("task_id", JSONObject().apply { put("type", "string") })
                put("name", JSONObject().apply { put("type", "string") })
                put("prompt", JSONObject().apply { put("type", "string") })
                put("session_id", JSONObject().apply { put("type", "string") })
                put("enabled", JSONObject().apply { put("type", "boolean") })
                put(
                    "schedule",
                    JSONObject().apply {
                        put("type", "object")
                        put(
                            "description",
                            "Schedule object. interval: {type:'interval', interval_minutes:30, active_start_time:'13:00', active_end_time:'18:00'}; daily: {type:'daily', times:['09:00','17:30']}; weekly: {type:'weekly', days_of_week:['mon','fri'], time:'10:00'}.",
                        )
                        put("additionalProperties", true)
                    },
                )
            },
            required = listOf("action"),
        ),
        buildLabToolDefinition(
            name = "lab_diagnostics_manage",
            description = "Read or clear diagnostics such as recent diagnostic events or last crash details. Sensitive values are redacted.",
            properties = JSONObject().apply {
                put(
                    "action",
                    JSONObject().apply {
                        put("type", "string")
                        put("enum", JSONArray(listOf("read_diagnostics", "clear_diagnostics")))
                    },
                )
                put(
                    "include",
                    JSONObject().apply {
                        put("type", "string")
                        put("description", "Diagnostics scope for read or clear actions. Omit to use both.")
                        put("enum", JSONArray(listOf("events", "last_crash", "both")))
                    },
                )
                put("max_chars", JSONObject().apply { put("type", "integer") })
            },
            required = listOf("action"),
        ),
    )

    suspend fun execute(
        toolName: String,
        argumentsJson: String,
    ): String = when (toolName) {
        "lab_config_get" -> executeConfigGet(argumentsJson)
        "lab_config_set" -> executeConfigSet(argumentsJson)
        "lab_skill_manage" -> executeSkillManage(argumentsJson)
        "lab_mcp_manage" -> executeMcpManage(argumentsJson)
        "lab_termux_manage" -> executeTermuxManage(argumentsJson)
        "lab_agent_mode_manage" -> executeAgentModeManage(argumentsJson)
        "lab_scheduled_task_manage" -> executeScheduledTaskManage(argumentsJson)
        "lab_diagnostics_manage",
        "lab_developer_manage" -> executeDiagnosticsManage(argumentsJson)
        else -> failure("Unknown Lab self-management tool '$toolName'.")
    }

    private suspend fun executeConfigGet(argumentsJson: String): String {
        val arguments = parseArguments(argumentsJson) ?: return invalidJson()
        val requestedCategories = parseCategories(arguments.optJSONArray("categories"))
        val categories = if (requestedCategories.isEmpty()) {
            SupportedConfigCategories
        } else {
            requestedCategories
        }
        val settings = settingsRepository.settings.first()
        val extensionState = extensionsRepository.extensionState.first()
        val providerConfigs = if ("model_interface" in categories || "system_instruction" in categories) {
            settingsRepository.providerConfigs.first()
        } else {
            emptyList()
        }
        val payload = JSONObject()
        categories.forEach { category ->
            when (category) {
                "general" -> payload.put("general", generalSettingsJson(settings))
                "web_tools" -> payload.put("web_tools", webToolsSettingsJson(settings))
                "reliability" -> payload.put("reliability", reliabilitySettingsJson(settings))
                "system_instruction" -> payload.put(
                    "system_instruction",
                    systemInstructionSettingsJson(settings, providerConfigs),
                )
                "model_interface" -> payload.put("model_interface", modelInterfaceSettingsJson(settings, providerConfigs))
                "agent_skills" -> payload.put("agent_skills", skillsJson(extensionState.installedSkills))
                "mcp_servers" -> payload.put("mcp_servers", mcpServersJson(extensionState.mcpServers))
                "termux" -> payload.put("termux", termuxStatusJson())
                "agent_mode" -> payload.put("agent_mode", agentModeSettingsJson(settings))
                "scheduled_tasks" -> payload.put("scheduled_tasks", scheduledTasksJson(scheduledTaskManager.snapshot()))
                "diagnostics" -> payload.put("diagnostics", diagnosticsSummaryJson())
                else -> return failure("Unsupported category '$category'.")
            }
        }
        return success(payload) {
            put("stdout", "Read ${categories.size} Lab configuration categories.")
        }
    }

    private suspend fun executeConfigSet(argumentsJson: String): String {
        val arguments = parseArguments(argumentsJson) ?: return invalidJson()
        val category = arguments.optString("category").trim().lowercase(Locale.US)
        val patch = arguments.optJSONObject("settings") ?: return failure("settings must be an object.")
        val current = settingsRepository.settings.first()
        if (category == "model_interface") {
            return executeModelInterfaceConfigSet(current, patch)
        }
        val updated = when (category) {
            "general" -> current.copy(
                language = if (patch.hasAny("language", "app_language")) {
                    AppLanguage.fromStorage(patch.optStringAny("language", "app_language"), current.language)
                } else {
                    current.language
                },
                themeMode = if (patch.hasAny("theme_mode", "themeMode")) {
                    AppThemeMode.fromStorage(patch.optStringAny("theme_mode", "themeMode"))
                } else {
                    current.themeMode
                },
            )

            "web_tools" -> current.copy(
                tavilyApiKey = if (patch.hasAny("tavily_api_key", "tavilyApiKey")) {
                    patch.optStringAny("tavily_api_key", "tavilyApiKey").trim()
                } else {
                    current.tavilyApiKey
                },
                tavilyBaseUrl = if (patch.hasAny("tavily_base_url", "tavilyBaseUrl")) {
                    normalizeTavilyBaseUrl(patch.optStringAny("tavily_base_url", "tavilyBaseUrl"))
                } else {
                    current.tavilyBaseUrl
                },
            )

            "reliability" -> current.copy(
                llmInactivityReconnectTimeoutSeconds = if (
                    patch.hasAny(
                            "llm_inactivity_reconnect_timeout_seconds",
                            "llmInactivityReconnectTimeoutSeconds",
                        )
                ) {
                    normalizeLlmInactivityReconnectTimeoutSeconds(
                        patch.optIntAny(
                            "llm_inactivity_reconnect_timeout_seconds",
                            "llmInactivityReconnectTimeoutSeconds",
                        )
                    )
                } else {
                    current.llmInactivityReconnectTimeoutSeconds
                },
                keepTasksRunningInBackground = if (
                    patch.hasAny("keep_tasks_running_in_background", "keepTasksRunningInBackground")
                ) {
                    patch.optBooleanAny(
                        "keep_tasks_running_in_background",
                        "keepTasksRunningInBackground",
                        current.keepTasksRunningInBackground,
                    )
                } else {
                    current.keepTasksRunningInBackground
                },
                notifyOnTaskCompletion = if (
                    patch.hasAny("notify_on_task_completion", "notifyOnTaskCompletion")
                ) {
                    patch.optBooleanAny(
                        "notify_on_task_completion",
                        "notifyOnTaskCompletion",
                        current.notifyOnTaskCompletion,
                    )
                } else {
                    current.notifyOnTaskCompletion
                },
            )

            "termux" -> current.copy(
                termuxEnvironmentVariables = if (patch.hasAny("environment_variables", "environmentVariables")) {
                    parseTermuxEnvironmentVariablesPatch(
                        patch.optJSONArray("environment_variables")
                            ?: patch.optJSONArray("environmentVariables")
                    )
                } else {
                    current.termuxEnvironmentVariables
                },
            )

            "agent_mode" -> current.copy(
                agentModeAuthorizationEnabled = if (
                    patch.hasAny("agent_mode_authorization_enabled", "authorization_enabled", "enabled")
                ) {
                    patch.optBooleanAny(
                        "agent_mode_authorization_enabled",
                        "authorization_enabled",
                        current.agentModeAuthorizationEnabled,
                    )
                } else {
                    current.agentModeAuthorizationEnabled
                },
                agentModeAuthorizationMethod = if (
                    patch.hasAny("agent_mode_authorization_method", "authorization_method", "method")
                ) {
                    AgentModeAuthorizationMethod.fromStorage(
                        patch.optStringAny(
                            "agent_mode_authorization_method",
                            "authorization_method",
                            "method",
                        ),
                        defaultValue = current.agentModeAuthorizationMethod,
                    )
                } else {
                    current.agentModeAuthorizationMethod
                },
            )

            else -> return failure("Unsupported or read-only category '$category'.")
        }
        settingsRepository.updateSettings(updated)
        if (category == "agent_mode") {
            agentModeController.refreshAuthorization(updated)
        }
        return success(JSONObject().put(category, configCategoryJson(category, updated))) {
            put("stdout", "Updated Lab $category settings.")
        }
    }

    private suspend fun executeModelInterfaceConfigSet(
        current: AppSettings,
        patch: JSONObject,
    ): String {
        val providerConfigId = optLabString(patch, "provider_config_id", "providerConfigId")
        if (providerConfigId.isBlank()) {
            val updated = applyModelInterfaceSettingsPatch(current, patch)
                .getOrElse { throwable ->
                    return failure(throwable.message ?: "Invalid model_interface settings.")
                }
            settingsRepository.updateSettings(updated)
            return success(JSONObject().put("model_interface", modelInterfaceSettingsJson(updated))) {
                put("stdout", "Updated Lab model_interface settings.")
            }
        }

        val providerConfigs = settingsRepository.providerConfigs.first()
        val existing = providerConfigs.firstOrNull { it.id == providerConfigId }
            ?: return failure("provider_config_id '$providerConfigId' was not found.")
        val updatedConfig = applyModelInterfaceProviderConfigPatch(existing, patch)
            .getOrElse { throwable ->
                return failure(throwable.message ?: "Invalid provider model_interface settings.")
            }
        settingsRepository.upsertProviderConfig(updatedConfig)
        val updatedProviderConfigs = providerConfigs.map { config ->
            if (config.id == updatedConfig.id) updatedConfig else config
        }
        return success(
            JSONObject()
                .put("provider_config_id", providerConfigId)
                .put("model_interface", modelInterfaceSettingsJson(current, updatedProviderConfigs))
        ) {
            put("stdout", "Updated Lab model_interface settings for provider '$providerConfigId'.")
        }
    }

    private suspend fun executeSkillManage(argumentsJson: String): String {
        val arguments = parseArguments(argumentsJson) ?: return invalidJson()
        return when (val action = arguments.optString("action").trim().lowercase(Locale.US)) {
            "list" -> {
                val skills = extensionsRepository.extensionState.first().installedSkills
                success(JSONObject().put("skills", skillsJson(skills))) {
                    put("stdout", "Listed ${skills.size} installed skills.")
                }
            }

            "install_remote" -> {
                val url = arguments.optString("url").trim()
                if (url.isBlank()) return failure("url is required for install_remote.")
                val installed = skillManager.installSkillFromRemote(url)
                    .getOrElse { throwable -> return failure(throwable.message ?: "Skill install failed.") }
                success(JSONObject().put("skill", installedSkillJson(installed))) {
                    put("stdout", "Installed skill '${installed.name}'.")
                }
            }

            "remove" -> {
                val skillId = arguments.optString("skill_id").trim()
                    .ifBlank { arguments.optString("skillId").trim() }
                if (skillId.isBlank()) return failure("skill_id is required for remove.")
                skillManager.uninstallSkill(skillId)
                    .getOrElse { throwable -> return failure(throwable.message ?: "Skill removal failed.") }
                success(JSONObject().put("skill_id", skillId)) {
                    put("stdout", "Removed skill '$skillId'.")
                }
            }

            "set_enabled" -> {
                val skillId = arguments.optString("skill_id").trim()
                    .ifBlank { arguments.optString("skillId").trim() }
                if (skillId.isBlank()) return failure("skill_id is required for set_enabled.")
                if (!arguments.has("enabled")) return failure("enabled is required for set_enabled.")
                val enabled = arguments.optBoolean("enabled")
                extensionsRepository.setSkillEnabled(skillId, enabled)
                success(JSONObject().put("skill_id", skillId).put("enabled", enabled)) {
                    put("stdout", "Set skill '$skillId' enabled=$enabled.")
                }
            }

            else -> failure("Unsupported skill action '$action'.")
        }
    }

    private suspend fun executeMcpManage(argumentsJson: String): String {
        val arguments = parseArguments(argumentsJson) ?: return invalidJson()
        return when (val action = arguments.optString("action").trim().lowercase(Locale.US)) {
            "list" -> {
                val servers = extensionsRepository.extensionState.first().mcpServers
                success(JSONObject().put("servers", mcpServersJson(servers))) {
                    put("stdout", "Listed ${servers.size} MCP servers.")
                }
            }

            "upsert_streamable_http" -> upsertMcpServer(arguments, McpTransportType.StreamableHttp)
            "upsert_stdio" -> upsertMcpServer(arguments, McpTransportType.StdIo)

            "remove" -> {
                val serverId = mcpServerId(arguments)
                if (serverId.isBlank()) return failure("server_id is required for remove.")
                extensionsRepository.removeMcpServer(serverId)
                mcpClientManager.disconnect(serverId)
                success(JSONObject().put("server_id", serverId)) {
                    put("stdout", "Removed MCP server '$serverId'.")
                }
            }

            "set_enabled" -> {
                val serverId = mcpServerId(arguments)
                if (serverId.isBlank()) return failure("server_id is required for set_enabled.")
                if (!arguments.has("enabled")) return failure("enabled is required for set_enabled.")
                val enabled = arguments.optBoolean("enabled")
                extensionsRepository.setMcpServerEnabled(serverId, enabled)
                if (!enabled) {
                    mcpClientManager.disconnect(serverId)
                }
                success(JSONObject().put("server_id", serverId).put("enabled", enabled)) {
                    put("stdout", "Set MCP server '$serverId' enabled=$enabled.")
                }
            }

            else -> failure("Unsupported MCP action '$action'.")
        }
    }

    private suspend fun upsertMcpServer(
        arguments: JSONObject,
        transportType: McpTransportType,
    ): String {
        val existing = mcpServerId(arguments)
            .takeIf(String::isNotBlank)
            ?.let { serverId ->
                extensionsRepository.extensionState.first().mcpServers.firstOrNull { it.id == serverId }
            }
        val now = System.currentTimeMillis()
        val displayName = arguments.optString("display_name").trim()
            .ifBlank { arguments.optString("displayName").trim() }
            .ifBlank { existing?.displayName.orEmpty() }
        if (displayName.isBlank()) return failure("display_name is required.")

        val transport = when (transportType) {
            McpTransportType.StreamableHttp -> {
                val url = arguments.optString("url").trim()
                    .ifBlank {
                        (existing?.transport as? McpTransportConfig.StreamableHttp)?.url.orEmpty()
                    }
                if (url.isBlank()) return failure("url is required for upsert_streamable_http.")
                McpTransportConfig.StreamableHttp(
                    url = url,
                    headers = parseKeyValues(arguments.optJSONArray("headers")),
                )
            }

            McpTransportType.StdIo -> {
                val command = arguments.optString("command").trim()
                    .ifBlank {
                        (existing?.transport as? McpTransportConfig.StdIo)?.command.orEmpty()
                    }
                if (command.isBlank()) return failure("command is required for upsert_stdio.")
                McpTransportConfig.StdIo(
                    command = command,
                    arguments = if (arguments.hasAny("arguments", "args")) {
                        parseStringArray(arguments.optJSONArray("arguments"))
                            .ifEmpty { parseStringArray(arguments.optJSONArray("args")) }
                    } else {
                        (existing?.transport as? McpTransportConfig.StdIo)?.arguments.orEmpty()
                    },
                    workingDirectory = arguments.optString("working_directory").trim()
                        .ifBlank { arguments.optString("workingDirectory").trim() }
                        .ifBlank {
                            (existing?.transport as? McpTransportConfig.StdIo)?.workingDirectory.orEmpty()
                        },
                    environment = parseKeyValues(arguments.optJSONArray("environment")),
                )
            }
        }

        val server = McpServerConfig(
            id = existing?.id ?: mcpServerId(arguments).ifBlank { "mcp-$now" },
            displayName = displayName,
            actionLabel = generateQuickActionLabel(displayName, transport.quickActionSource()),
            transport = transport,
            isEnabled = arguments.optNullableBoolean("enabled") ?: existing?.isEnabled ?: true,
            connectTimeoutMillis = normalizeMcpConnectTimeoutMillis(
                arguments.optNullableLong("connect_timeout_millis")
                    ?: arguments.optNullableLong("connectTimeoutMillis")
                    ?: existing?.connectTimeoutMillis,
            ),
            requestTimeoutMillis = normalizeMcpRequestTimeoutMillis(
                arguments.optNullableLong("request_timeout_millis")
                    ?: arguments.optNullableLong("requestTimeoutMillis")
                    ?: existing?.requestTimeoutMillis,
            ),
            createdAtMillis = existing?.createdAtMillis ?: now,
            updatedAtMillis = now,
        )
        extensionsRepository.upsertMcpServer(server)
        if (existing != null) {
            mcpClientManager.disconnect(existing.id)
        }
        return success(JSONObject().put("server", mcpServerJson(server))) {
            put("stdout", "Saved MCP server '${server.displayName}'.")
        }
    }

    private suspend fun executeTermuxManage(argumentsJson: String): String {
        val arguments = parseArguments(argumentsJson) ?: return invalidJson()
        return when (val action = arguments.optString("action").trim().lowercase(Locale.US)) {
            "inspect_setup" -> success(JSONObject().put("termux", termuxSetupStateJson(bashTool.inspectSetup())))
            "inspect_root_setup" -> success(JSONObject().put("root_setup", rootSetupStateJson(rootSetupController.inspect())))
            "configure_root_access" -> {
                val rootState = rootSetupController.configureLocalAccess()
                success(JSONObject().put("root_setup", rootSetupStateJson(rootState))) {
                    put(
                        "stdout",
                        if (rootState.isReady) {
                            "Root setup completed."
                        } else {
                            "Root setup did not complete: ${rootState.detail.ifBlank { rootState.issue.name }}"
                        },
                    )
                }
            }

            else -> failure("Unsupported Termux action '$action'.")
        }
    }

    private suspend fun executeAgentModeManage(argumentsJson: String): String {
        val arguments = parseArguments(argumentsJson) ?: return invalidJson()
        val current = settingsRepository.settings.first()
        return when (val action = arguments.optString("action").trim().lowercase(Locale.US)) {
            "inspect_authorization" -> success(JSONObject().put("agent_mode", agentModeSettingsJson(current)))

            "set_authorization" -> {
                val updated = current.copy(
                    agentModeAuthorizationEnabled = arguments.optNullableBoolean("enabled")
                        ?: current.agentModeAuthorizationEnabled,
                    agentModeAuthorizationMethod = arguments.optString("method").trim()
                        .takeIf(String::isNotBlank)
                        ?.let {
                            AgentModeAuthorizationMethod.fromStorage(
                                it,
                                defaultValue = current.agentModeAuthorizationMethod,
                            )
                        }
                        ?: current.agentModeAuthorizationMethod,
                )
                settingsRepository.updateSettings(updated)
                agentModeController.refreshAuthorization(updated)
                success(JSONObject().put("agent_mode", agentModeSettingsJson(updated))) {
                    put("stdout", "Updated GUI Control authorization settings.")
                }
            }

            "refresh_authorization" -> {
                agentModeController.refreshAuthorization(current)
                success(JSONObject().put("agent_mode", agentModeSettingsJson(current))) {
                    put("stdout", "Refreshed GUI Control authorization.")
                }
            }

            "request_shizuku_permission" -> {
                val state = agentModeController.requestShizukuPermission()
                success(JSONObject().put("authorization", agentModeAuthorizationStateJson(state))) {
                    put("stdout", state.detail.ifBlank { state.issue.name })
                }
            }

            "stop_display" -> {
                agentModeController.stopDisplay()
                success(JSONObject().put("display", agentModeDisplayStateJson(agentModeController.displayState.value))) {
                    put("stdout", "Stopped GUI Control display if one was active.")
                }
            }

            "refresh_displays" -> {
                agentModeController.refreshDisplays(current)
                success(JSONObject().put("display", agentModeDisplayStateJson(agentModeController.displayState.value))) {
                    put("stdout", "Refreshed GUI Control display list.")
                }
            }

            else -> failure("Unsupported GUI Control action '$action'.")
        }
    }

    private suspend fun executeScheduledTaskManage(argumentsJson: String): String {
        val arguments = parseArguments(argumentsJson) ?: return invalidJson()
        return when (val action = arguments.optString("action").trim().lowercase(Locale.US)) {
            "list" -> {
                val tasks = scheduledTaskManager.snapshot()
                success(JSONObject().put("tasks", scheduledTasksJson(tasks))) {
                    put("stdout", "Listed ${tasks.size} scheduled tasks.")
                }
            }

            "create" -> {
                val name = arguments.optString("name").trim().ifBlank { "Scheduled task" }
                val prompt = arguments.optString("prompt").trim()
                if (prompt.isBlank()) return failure("prompt is required for create.")
                val schedule = parseScheduledTaskSchedule(arguments.optJSONObject("schedule"))
                    ?: return failure("schedule is required and must be a valid interval, daily, or weekly schedule.")
                val task = scheduledTaskManager.upsertTask(
                    ScheduledTask(
                        name = name,
                        prompt = prompt,
                        schedule = schedule,
                        isEnabled = arguments.optNullableBoolean("enabled") ?: true,
                        sessionId = optLabString(arguments, "session_id", "sessionId"),
                        createdBy = ScheduledTaskCreator.Agent,
                    )
                )
                success(JSONObject().put("task", task.toPublicJson())) {
                    put("stdout", "Created scheduled task '${task.name}'.")
                }
            }

            "update" -> {
                val taskId = optLabString(arguments, "task_id", "taskId")
                if (taskId.isBlank()) return failure("task_id is required for update.")
                val existing = scheduledTaskManager.findTask(taskId)
                    ?: return failure("Scheduled task '$taskId' was not found.")
                val schedule = if (arguments.has("schedule") && !arguments.isNull("schedule")) {
                    parseScheduledTaskSchedule(arguments.optJSONObject("schedule"))
                        ?: return failure("schedule must be a valid interval, daily, or weekly schedule.")
                } else {
                    existing.schedule
                }
                val enabled = arguments.optNullableBoolean("enabled") ?: existing.isEnabled
                val updated = scheduledTaskManager.upsertTask(
                    existing.copy(
                        name = arguments.optString("name").trim().ifBlank { existing.name },
                        prompt = arguments.optString("prompt").trim().ifBlank { existing.prompt },
                        schedule = schedule,
                        isEnabled = enabled,
                        sessionId = optLabString(arguments, "session_id", "sessionId").ifBlank { existing.sessionId },
                    )
                )
                success(JSONObject().put("task", updated.toPublicJson())) {
                    put("stdout", "Updated scheduled task '${updated.name}'.")
                }
            }

            "remove" -> {
                val taskId = optLabString(arguments, "task_id", "taskId")
                if (taskId.isBlank()) return failure("task_id is required for remove.")
                scheduledTaskManager.removeTask(taskId)
                success(JSONObject().put("task_id", taskId)) {
                    put("stdout", "Removed scheduled task '$taskId'.")
                }
            }

            "set_enabled" -> {
                val taskId = optLabString(arguments, "task_id", "taskId")
                if (taskId.isBlank()) return failure("task_id is required for set_enabled.")
                if (!arguments.has("enabled")) return failure("enabled is required for set_enabled.")
                val task = scheduledTaskManager.setTaskEnabled(taskId, arguments.optBoolean("enabled"))
                    ?: return failure("Scheduled task '$taskId' was not found.")
                success(JSONObject().put("task", task.toPublicJson())) {
                    put("stdout", "Set scheduled task '${task.name}' enabled=${task.isEnabled}.")
                }
            }

            else -> failure("Unsupported scheduled task action '$action'.")
        }
    }

    private fun executeDiagnosticsManage(argumentsJson: String): String {
        val arguments = parseArguments(argumentsJson) ?: return invalidJson()
        return when (val action = arguments.optString("action").trim().lowercase(Locale.US)) {
            "read_diagnostics" -> {
                val include = arguments.optString("include").trim().lowercase(Locale.US).ifBlank { "both" }
                if (include !in setOf("events", "last_crash", "both")) {
                    return failure("Unsupported diagnostics include '$include'.")
                }
                val maxChars = arguments.optInt("max_chars", DefaultDiagnosticsLogTailChars)
                    .coerceIn(1_000, MaxDiagnosticsLogTailChars)
                val output = JSONObject()
                if (include == "events" || include == "both") {
                    output.put("events_tail", diagnosticLogger.readEventsText().takeLast(maxChars))
                }
                if (include == "last_crash" || include == "both") {
                    output.put("last_crash", diagnosticLogger.readLastCrashText().takeLast(maxChars))
                }
                success(output) {
                    put("stdout", "Read diagnostics.")
                }
            }

            "clear_diagnostics" -> {
                val include = arguments.optString("include").trim().lowercase(Locale.US).ifBlank { "both" }
                if (include !in setOf("events", "last_crash", "both")) {
                    return failure("Unsupported diagnostics include '$include'.")
                }
                val clearedEvents = include == "events" || include == "both"
                val clearedLastCrash = include == "last_crash" || include == "both"
                val output = JSONObject()
                    .put("cleared_events", if (clearedEvents) diagnosticLogger.clearEvents() else false)
                    .put("cleared_last_crash", if (clearedLastCrash) diagnosticLogger.clearLastCrash() else false)
                success(output) {
                    put("stdout", "Cleared diagnostics.")
                }
            }

            else -> failure("Unsupported diagnostics action '$action'.")
        }
    }

    private suspend fun termuxStatusJson(): JSONObject =
        JSONObject()
            .put("setup", termuxSetupStateJson(bashTool.inspectSetup()))
            .put("root_setup", rootSetupStateJson(rootSetupController.inspect()))
            .put(
                "environment_variables",
                JSONArray().apply {
                    settingsRepository.settings.first().termuxEnvironmentVariables.forEach { variable ->
                        put(
                            JSONObject()
                                .put("name", variable.name)
                                .put(
                                    "value",
                                    if (shouldRedactKey(variable.name)) redactSecret(variable.value) else variable.value,
                                )
                        )
                    }
                },
            )

    private fun generalSettingsJson(settings: AppSettings): JSONObject =
        JSONObject()
            .put("language", settings.language.storageValue)
            .put("theme_mode", settings.themeMode.storageValue)

    private fun webToolsSettingsJson(settings: AppSettings): JSONObject =
        JSONObject()
            .put("tavily_configured", settings.tavilyApiKey.isNotBlank())
            .put("tavily_api_key", redactSecret(settings.tavilyApiKey))
            .put("tavily_base_url", settings.tavilyBaseUrl)

    private fun reliabilitySettingsJson(settings: AppSettings): JSONObject =
        JSONObject()
            .put("llm_inactivity_reconnect_timeout_seconds", settings.llmInactivityReconnectTimeoutSeconds)
            .put("keep_tasks_running_in_background", settings.keepTasksRunningInBackground)
            .put("notify_on_task_completion", settings.notifyOnTaskCompletion)

    private fun agentModeSettingsJson(settings: AppSettings): JSONObject =
        JSONObject()
            .put("authorization_enabled", settings.agentModeAuthorizationEnabled)
            .put("authorization_method", settings.agentModeAuthorizationMethod.storageValue)
            .put("authorization", agentModeAuthorizationStateJson(agentModeController.authorizationState.value))
            .put("display", agentModeDisplayStateJson(agentModeController.displayState.value))

    private fun configCategoryJson(
        category: String,
        settings: AppSettings,
    ): JSONObject = when (category) {
        "general" -> generalSettingsJson(settings)
        "web_tools" -> webToolsSettingsJson(settings)
        "reliability" -> reliabilitySettingsJson(settings)
        "system_instruction" -> systemInstructionSettingsJson(settings)
        "model_interface" -> modelInterfaceSettingsJson(settings)
        "agent_mode" -> agentModeSettingsJson(settings)
        else -> JSONObject()
    }

    private fun diagnosticsSummaryJson(): JSONObject =
        JSONObject()
            .put("diagnostic_events_available", diagnosticLogger.readEventsText().isNotBlank())
            .put("last_crash_available", diagnosticLogger.readLastCrashText().isNotBlank())
            .put("tools", JSONArray(listOf("lab_diagnostics_manage")))

    private fun scheduledTasksJson(tasks: List<ScheduledTask>): JSONArray =
        JSONArray().apply {
            tasks.sortedWith(compareBy<ScheduledTask> { it.nextRunAtMillis ?: Long.MAX_VALUE }.thenBy { it.name.lowercase(Locale.US) })
                .forEach { put(it.toPublicJson()) }
        }

    private fun skillsJson(skills: List<InstalledSkill>): JSONArray =
        JSONArray().apply {
            skills.sortedBy { it.name.lowercase(Locale.US) }.forEach { put(installedSkillJson(it)) }
        }

    private fun installedSkillJson(skill: InstalledSkill): JSONObject =
        JSONObject()
            .put("id", skill.id)
            .put("name", skill.name)
            .put("description", skill.description)
            .put("action_label", skill.quickActionLabel())
            .put("is_enabled", skill.isEnabled)
            .put("source", JSONObject().apply {
                put("kind", skill.source.kind.storageValue)
                put("label", skill.source.label)
                put("uri", skill.source.uri)
                put("ref", skill.source.ref)
                put("subpath", skill.source.subpath)
            })
            .put("allowed_tools", JSONArray().apply { skill.allowedTools.forEach(::put) })
            .put("diagnostics", JSONArray().apply { skill.diagnostics.forEach(::put) })
            .put("resource_count", skill.resourceEntries.size)
            .put("installed_at_millis", skill.installedAtMillis)
            .put("updated_at_millis", skill.updatedAtMillis)

    private fun mcpServersJson(servers: List<McpServerConfig>): JSONArray =
        JSONArray().apply {
            servers.sortedBy { it.displayName.lowercase(Locale.US) }.forEach { put(mcpServerJson(it)) }
        }

    private fun mcpServerJson(server: McpServerConfig): JSONObject =
        JSONObject()
            .put("id", server.id)
            .put("display_name", server.displayName)
            .put("action_label", server.quickActionLabel())
            .put("is_enabled", server.isEnabled)
            .put("transport", mcpTransportJson(server.transport))
            .put("connect_timeout_millis", server.connectTimeoutMillis)
            .put("request_timeout_millis", server.requestTimeoutMillis)
            .put("created_at_millis", server.createdAtMillis)
            .put("updated_at_millis", server.updatedAtMillis)

    private fun mcpTransportJson(transport: McpTransportConfig): JSONObject =
        JSONObject().apply {
            put("type", transport.transportType.storageValue)
            when (transport) {
                is McpTransportConfig.StreamableHttp -> {
                    put("url", transport.url)
                    put("headers", keyValuesJson(transport.headers, redactValues = true))
                }

                is McpTransportConfig.StdIo -> {
                    put("command", transport.command)
                    put("arguments", JSONArray().apply { transport.arguments.forEach(::put) })
                    put("working_directory", transport.workingDirectory)
                    put("environment", keyValuesJson(transport.environment, redactValues = true))
                }
            }
        }

    private fun keyValuesJson(
        values: List<McpKeyValue>,
        redactValues: Boolean,
    ): JSONArray = JSONArray().apply {
        values.forEach { item ->
            put(
                JSONObject()
                    .put("key", item.key)
                    .put(
                        "value",
                        if (redactValues && shouldRedactKey(item.key)) redactSecret(item.value) else item.value,
                    )
            )
        }
    }

    private fun parseTermuxEnvironmentVariablesPatch(
        array: JSONArray?,
    ): List<TermuxEnvironmentVariable> {
        if (array == null) return emptyList()
        return normalizeTermuxEnvironmentVariables(
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    add(
                        TermuxEnvironmentVariable(
                            name = item.optString("name").ifBlank { item.optString("key") },
                            value = item.optString("value"),
                        )
                    )
                }
            }
        )
    }

    private fun termuxSetupStateJson(state: TermuxSetupState): JSONObject =
        JSONObject()
            .put("issue", state.issue.name)
            .put("detail", state.detail)
            .put("previously_configured", state.previouslyConfigured)
            .put("is_ready", state.isReady)

    private fun rootSetupStateJson(state: RootSetupState): JSONObject =
        JSONObject()
            .put("issue", state.issue.name)
            .put("detail", state.detail)
            .put("root_available", state.rootAvailable)
            .put("su_path", state.suPath)
            .put("did_launch_termux_for_background", state.didLaunchTermuxForBackground)
            .put("last_updated_millis", state.lastUpdatedMillis)
            .put("is_ready", state.isReady)
            .put("is_running", state.isRunning)
            .put("permission_pending", state.isPermissionPending)

    private fun agentModeAuthorizationStateJson(state: AgentModeAuthorizationState): JSONObject =
        JSONObject()
            .put("issue", state.issue.name)
            .put("detail", state.detail)
            .put("is_ready", state.isReady)

    private fun agentModeDisplayStateJson(state: AgentModeDisplayState): JSONObject =
        JSONObject()
            .put("is_active", state.isActive)
            .put("display_id", state.displayId ?: JSONObject.NULL)
            .put("width", state.width)
            .put("height", state.height)
            .put("is_live_preview_active", state.isLivePreviewActive)
            .put("status", state.status)
            .put("last_updated_millis", state.lastUpdatedMillis)
            .put(
                "displays",
                JSONArray().apply {
                    state.displays.forEach { display ->
                        put(
                            JSONObject()
                                .put("display_id", display.displayId)
                                .put("name", display.name)
                                .put("width", display.width)
                                .put("height", display.height)
                                .put("is_lab_display", display.isLabDisplay)
                        )
                    }
                },
            )

    private fun buildLabToolDefinition(
        name: String,
        description: String,
        properties: JSONObject,
        required: List<String> = emptyList(),
    ): JSONObject = JSONObject().apply {
        put("type", "function")
        put(
            "function",
            JSONObject().apply {
                put("name", name)
                put("description", description)
                put("parameters", buildStrictToolParameters(properties, required))
            },
        )
    }

    private fun mcpTimeoutMillisSchema(description: String): JSONObject = JSONObject().apply {
        put("type", "integer")
        put("description", description)
        put("minimum", MinMcpTimeoutMillis)
        put("maximum", MaxMcpTimeoutMillis)
    }

    private fun keyValueArraySchema(description: String): JSONObject =
        JSONObject().apply {
            put("type", "array")
            put("description", description)
            put(
                "items",
                JSONObject().apply {
                    put("type", "object")
                    put(
                        "properties",
                        JSONObject().apply {
                            put("key", JSONObject().apply { put("type", "string") })
                            put("value", JSONObject().apply { put("type", "string") })
                        },
                    )
                    put("required", JSONArray(listOf("key", "value")))
                    put("additionalProperties", false)
                },
            )
        }

    private fun stringArraySchema(description: String): JSONObject =
        JSONObject().apply {
            put("type", "array")
            put("description", description)
            put(
                "items",
                JSONObject().apply {
                    put("type", "string")
                },
            )
        }

    private fun parseArguments(argumentsJson: String): JSONObject? =
        runCatching { JSONObject(argumentsJson) }.getOrNull()

    private fun parseCategories(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        return buildList {
            for (index in 0 until array.length()) {
                val rawCategory = array.optString(index).trim().lowercase(Locale.US)
                val category = when (rawCategory) {
                    "developer" -> "diagnostics"
                    "llm",
                    "model",
                    "models",
                    "model_interfaces" -> "model_interface"
                    "system",
                    "system_instruction",
                    "system_instructions",
                    "instructions" -> "system_instruction"
                    else -> rawCategory
                }
                if (category.isNotBlank()) add(category)
            }
        }.distinct()
    }

    private fun parseKeyValues(array: JSONArray?): List<McpKeyValue> {
        if (array == null) return emptyList()
        return buildList {
            for (index in 0 until array.length()) {
                val json = array.optJSONObject(index) ?: continue
                val key = json.optString("key").trim()
                if (key.isBlank()) continue
                add(McpKeyValue(key = key, value = json.optString("value")))
            }
        }
    }

    private fun parseStringArray(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        return buildList {
            for (index in 0 until array.length()) {
                val value = array.optString(index).trim()
                if (value.isNotBlank()) {
                    add(value)
                }
            }
        }
    }

    private fun mcpServerId(arguments: JSONObject): String =
        arguments.optString("server_id").trim().ifBlank {
            arguments.optString("serverId").trim()
        }

    private fun McpTransportConfig.quickActionSource(): String = when (this) {
        is McpTransportConfig.StreamableHttp -> url
        is McpTransportConfig.StdIo -> command
    }

    private fun success(
        payload: JSONObject = JSONObject(),
        configure: JSONObject.() -> Unit = {},
    ): String = JSONObject().apply {
        put("ok", true)
        payload.keys().forEach { key -> put(key, payload.opt(key)) }
        configure()
    }.toString()

    private fun failure(message: String): String =
        JSONObject()
            .put("ok", false)
            .put("errmsg", message)
            .toString()

    private fun invalidJson(): String = failure("Arguments were not valid JSON.")

    private fun redactSecret(value: String): String =
        if (value.isBlank()) "" else "[REDACTED]"

    private fun shouldRedactKey(key: String): Boolean {
        val normalized = key.lowercase(Locale.US)
        return SensitiveKeyFragments.any { it in normalized }
    }

    private fun JSONObject.hasAny(vararg names: String): Boolean =
        names.any(::has)

    private fun JSONObject.optStringAny(vararg names: String): String =
        names.firstOrNull(::has)?.let(::optString).orEmpty()

    private fun JSONObject.optIntAny(vararg names: String): Int? =
        names.firstOrNull(::has)?.let { optInt(it) }

    private fun JSONObject.optBooleanAny(
        primary: String,
        secondary: String,
        defaultValue: Boolean,
    ): Boolean = when {
        has(primary) -> optBoolean(primary, defaultValue)
        has(secondary) -> optBoolean(secondary, defaultValue)
        else -> defaultValue
    }

    private fun JSONObject.optBooleanAny(
        first: String,
        second: String,
        third: String,
        defaultValue: Boolean,
    ): Boolean = when {
        has(first) -> optBoolean(first, defaultValue)
        has(second) -> optBoolean(second, defaultValue)
        has(third) -> optBoolean(third, defaultValue)
        else -> defaultValue
    }

    private fun JSONObject.optNullableBoolean(name: String): Boolean? =
        if (has(name)) optBoolean(name) else null

    private fun JSONObject.optNullableLong(name: String): Long? =
        if (has(name)) optLong(name) else null

    private fun optLabString(
        arguments: JSONObject,
        primary: String,
        secondary: String,
    ): String = arguments.optString(primary).trim().ifBlank {
        arguments.optString(secondary).trim()
    }

    private companion object {
        val SupportedConfigCategories = listOf(
            "general",
            "web_tools",
            "reliability",
            "system_instruction",
            "model_interface",
            "agent_skills",
            "mcp_servers",
            "termux",
            "agent_mode",
            "scheduled_tasks",
            "diagnostics",
        )
        val SensitiveKeyFragments = listOf(
            "apikey",
            "api_key",
            "authorization",
            "auth",
            "bearer",
            "token",
            "secret",
            "password",
            "key",
        )
    }
}

internal fun applyModelInterfaceSettingsPatch(
    current: AppSettings,
    patch: JSONObject,
): Result<AppSettings> = runCatching {
    val effectiveModelId = LabSystemInstructions.effectiveModelIdFor(
        provider = current.provider,
        modelId = current.modelId,
    )
    val support = current.effectiveModelParameterSupport(effectiveModelId)
    current.copy(
        temperature = if (patch.hasAnyModelPatchKey("temperature")) {
            patch.optNullableDoubleModelPatch("temperature")
                ?.let { normalizeLlmTemperatureForModel(current.provider, effectiveModelId, it) }
                ?.takeIf { support.temperature }
        } else {
            current.temperature
        },
        topP = if (patch.hasAnyModelPatchKey("top_p", "topP")) {
            patch.optNullableDoubleModelPatch("top_p", "topP")
                ?.let(::normalizeLlmTopP)
                ?.takeIf { support.topP }
        } else {
            current.topP
        },
        maxTokens = if (patch.hasAnyModelPatchKey("max_tokens", "maxTokens")) {
            patch.optNullableIntModelPatch("max_tokens", "maxTokens")
                ?.let { normalizeLlmMaxTokensForModel(current.provider, effectiveModelId, it) }
                ?.takeIf { support.maxTokens }
        } else {
            current.maxTokens
        },
        reasoningEffort = if (patch.hasAnyModelPatchKey("reasoning_effort", "reasoningEffort")) {
            patch.optStringModelPatch("reasoning_effort", "reasoningEffort")
                .let { normalizeReasoningEffortForModel(current.provider, effectiveModelId, it) }
                .takeIf { support.reasoningEffort }
                .orEmpty()
        } else {
            current.reasoningEffort
        },
        verbosity = if (patch.hasAnyModelPatchKey("verbosity")) {
            patch.optStringModelPatch("verbosity")
                .let { normalizeVerbosityForModel(current.provider, effectiveModelId, it) }
                .takeIf { support.verbosity }
                .orEmpty()
        } else {
            current.verbosity
        },
        topK = if (patch.hasAnyModelPatchKey("top_k", "topK")) {
            patch.optNullableIntModelPatch("top_k", "topK")
                ?.let(::normalizeLlmTopK)
                ?.takeIf { support.topK }
        } else {
            current.topK
        },
        presencePenalty = if (patch.hasAnyModelPatchKey("presence_penalty", "presencePenalty")) {
            patch.optNullableDoubleModelPatch("presence_penalty", "presencePenalty")
                ?.let(::normalizeLlmPenalty)
                ?.takeIf { support.presencePenalty }
        } else {
            current.presencePenalty
        },
        frequencyPenalty = if (patch.hasAnyModelPatchKey("frequency_penalty", "frequencyPenalty")) {
            patch.optNullableDoubleModelPatch("frequency_penalty", "frequencyPenalty")
                ?.let(::normalizeLlmPenalty)
                ?.takeIf { support.frequencyPenalty }
        } else {
            current.frequencyPenalty
        },
        seed = if (patch.hasAnyModelPatchKey("seed")) {
            patch.optNullableIntModelPatch("seed")
                ?.takeIf { support.seed }
        } else {
            current.seed
        },
        stopSequences = if (patch.hasAnyModelPatchKey("stop_sequences", "stopSequences", "stop")) {
            normalizeLlmStopSequencesForModel(
                provider = current.provider,
                modelId = effectiveModelId,
                values = patch.optStringListModelPatch("stop_sequences", "stopSequences", "stop"),
            ).takeIf { support.stopSequences }.orEmpty()
        } else {
            current.stopSequences
        },
        extraBodyJson = if (patch.hasAnyModelPatchKey("extra_body_json", "extraBodyJson")) {
            patch.optExtraBodyJsonModelPatch("extra_body_json", "extraBodyJson")
        } else {
            current.extraBodyJson
        },
    )
}

internal fun applyModelInterfaceProviderConfigPatch(
    current: LlmProviderConfig,
    patch: JSONObject,
): Result<LlmProviderConfig> = runCatching {
    val effectiveModelId = current.effectiveRoutableModelId()
        .ifBlank { current.modelId.trim().ifBlank { current.providerType.defaultModelId } }
    val tunedSettings = applyModelInterfaceSettingsPatch(
        current = AppSettings(
            provider = current.providerType,
            apiKey = current.apiKey,
            baseUrl = current.baseUrl,
            modelId = effectiveModelId,
            customHeaders = current.customHeaders,
            basicFunctionCallingCompatibilityMode = current.basicFunctionCallingCompatibilityMode,
            openAiChatInstructionRole = current.openAiChatInstructionRole,
            temperature = current.temperature,
            topP = current.topP,
            maxTokens = current.maxTokens,
            reasoningEffort = current.reasoningEffort,
            verbosity = current.verbosity,
            topK = current.topK,
            presencePenalty = current.presencePenalty,
            frequencyPenalty = current.frequencyPenalty,
            seed = current.seed,
            stopSequences = current.stopSequences,
            extraBodyJson = current.extraBodyJson,
            modelParameterSupport = current.parameterSupportForModel(effectiveModelId),
            modelParameterSupportModelId = effectiveModelId,
        ),
        patch = patch,
    ).getOrThrow()

    current.copy(
        temperature = tunedSettings.temperature,
        topP = tunedSettings.topP,
        maxTokens = tunedSettings.maxTokens,
        reasoningEffort = tunedSettings.reasoningEffort,
        verbosity = tunedSettings.verbosity,
        topK = tunedSettings.topK,
        presencePenalty = tunedSettings.presencePenalty,
        frequencyPenalty = tunedSettings.frequencyPenalty,
        seed = tunedSettings.seed,
        stopSequences = tunedSettings.stopSequences,
        extraBodyJson = tunedSettings.extraBodyJson,
    )
}

private fun JSONObject.hasAnyModelPatchKey(vararg names: String): Boolean =
    names.any(::has)

private fun JSONObject.firstModelPatchKey(vararg names: String): String? =
    names.firstOrNull(::has)

private fun JSONObject.optNullableDoubleModelPatch(vararg names: String): Double? {
    val key = firstModelPatchKey(*names) ?: return null
    if (isNull(key)) return null
    return when (val value = opt(key)) {
        is Number -> value.toDouble()
        is String -> value.trim().toDoubleOrNull()
        else -> null
    }?.takeIf { it.isFinite() }
}

private fun JSONObject.optNullableIntModelPatch(vararg names: String): Int? {
    val key = firstModelPatchKey(*names) ?: return null
    if (isNull(key)) return null
    val value = when (val raw = opt(key)) {
        is Number -> raw.toLong()
        is String -> raw.trim().toLongOrNull()
        else -> null
    } ?: return null
    return value.coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
}

private fun JSONObject.optStringModelPatch(vararg names: String): String =
    firstModelPatchKey(*names)
        ?.takeUnless(::isNull)
        ?.let { key -> optString(key).trim() }
        .orEmpty()

private fun JSONObject.optStringListModelPatch(vararg names: String): List<String> {
    val key = firstModelPatchKey(*names) ?: return emptyList()
    if (isNull(key)) return emptyList()
    return when (val value = opt(key)) {
        is JSONArray -> buildList {
            for (index in 0 until value.length()) {
                value.optString(index).trim().takeIf(String::isNotEmpty)?.let(::add)
            }
        }
        is String -> value
            .split('\n')
            .map(String::trim)
            .filter(String::isNotEmpty)
        else -> emptyList()
    }
}

private fun JSONObject.optExtraBodyJsonModelPatch(vararg names: String): String {
    val key = firstModelPatchKey(*names) ?: return ""
    if (isNull(key)) return ""
    return when (val value = opt(key)) {
        is JSONObject -> value.toString()
        is String -> value.trim().also { raw ->
            if (raw.isNotBlank()) {
                JSONObject(raw)
            }
        }
        else -> ""
    }
}

internal fun modelInterfaceSettingsJson(
    settings: AppSettings,
    providerConfigs: List<LlmProviderConfig> = emptyList(),
): JSONObject {
    val route = LabSystemInstructions.interfaceRouteFor(
        settings = settings,
        availableModelIds = modelInterfaceAvailableModelIds(settings, providerConfigs),
    )
    val effectiveModelId = route.effectiveModelId
    val routeSettings = settings.copy(modelId = effectiveModelId)
    val support = settings.effectiveModelParameterSupport(effectiveModelId)
    val routes = providerConfigs
        .availableModelOptions()
        .map { option -> modelInterfaceRouteJson(settings, option) }
    return JSONObject()
        .put("provider_type", settings.provider.storageValue)
        .put("provider_name", settings.provider.displayName)
        .put("configured_model_id", settings.modelId.trim())
        .put("effective_model_id", effectiveModelId)
        .put("routing_reason", route.routingReason)
        .put("routing_label", modelRouteReasonLabel(route.routingReason))
        .put("request_surface", route.requestSurface.name)
        .put("wire_protocol", route.wireProtocol)
        .put("request_endpoint", route.requestEndpoint)
        .put("stream_endpoint", route.streamEndpoint)
        .put("request_shape", modelInterfaceRequestShapeJson(routeSettings, route, support))
        .put("route_check", modelInterfaceRouteCheckJson(route, support))
        .put("system_instruction_field", route.systemInstructionField)
        .put("system_instruction_payload_shape", route.systemInstructionPayloadShape)
        .put("system_instruction_configured", settings.systemPrompt.trim().isNotBlank())
        .put("system_instruction_module", systemInstructionModuleJson(settings, route))
        .put("standard_interfaces", modelInterfaceStandardInterfacesJson(settings))
        .put("raw_agent_runtime", RawAgentRuntimeStandard.modelInterfaceJson())
        .put("tool_calling", support.toolCalling)
        .put(
            "native_parallel_tool_calls",
            settings.copy(modelId = effectiveModelId).supportsNativeParallelToolCallsForActiveModel(),
        )
        .put("parameters", modelParameterSupportJson(support))
        .put("active_parameters", modelInterfaceActiveParametersJson(routeSettings, effectiveModelId, support))
        .put("wire_active_parameters", modelInterfaceWireActiveParametersJson(routeSettings, effectiveModelId, support))
        .put("parameter_names", JSONArray(support.supportedParameterNames()))
        .put(
            "reasoning_effort_options",
            JSONArray(reasoningEffortOptionsForModel(settings.provider, effectiveModelId)),
        )
        .put(
            "verbosity_options",
            JSONArray(verbosityOptionsForModel(settings.provider, effectiveModelId)),
        )
        .put(
            "limits",
            JSONObject()
                .put("max_tokens", llmMaxTokensRangeLabelForModel(settings.provider, effectiveModelId))
                .put("temperature", "0-${maxLlmTemperatureForModel(settings.provider, effectiveModelId)}")
                .put("top_p", LlmTopPRangeLabel)
                .put("top_k", LlmTopKRangeLabel)
                .put("penalty", LlmPenaltyRangeLabel)
                .put("stop_sequences", llmStopSequencesRangeLabelForModel(settings.provider, effectiveModelId)),
        )
        .put("route_count", routes.size)
        .put("routes", JSONArray().apply { routes.forEach(::put) })
}

internal fun systemInstructionSettingsJson(
    settings: AppSettings,
    providerConfigs: List<LlmProviderConfig> = emptyList(),
): JSONObject {
    val route = LabSystemInstructions.interfaceRouteFor(
        settings = settings,
        availableModelIds = modelInterfaceAvailableModelIds(settings, providerConfigs),
    )
    return JSONObject()
        .put("provider_type", settings.provider.storageValue)
        .put("provider_name", settings.provider.displayName)
        .put("configured_model_id", route.configuredModelId)
        .put("effective_model_id", route.effectiveModelId)
        .put("routing_reason", route.routingReason)
        .put("routing_label", modelRouteReasonLabel(route.routingReason))
        .put("request_surface", route.requestSurface.name)
        .put("wire_protocol", route.wireProtocol)
        .put("request_endpoint", route.requestEndpoint)
        .put("stream_endpoint", route.streamEndpoint)
        .put("field", route.systemInstructionField)
        .put("payload_shape", route.systemInstructionPayloadShape)
        .put(
            "route_check",
            modelInterfaceRouteCheckJson(
                route = route,
                support = settings.copy(modelId = route.effectiveModelId)
                    .effectiveModelParameterSupport(route.effectiveModelId),
            ),
        )
        .put("module", systemInstructionModuleJson(settings, route))
}

private fun modelInterfaceEffectiveModelId(settings: AppSettings): String =
    LabSystemInstructions.interfaceRouteFor(settings).effectiveModelId

private fun modelInterfaceAvailableModelIds(
    settings: AppSettings,
    providerConfigs: List<LlmProviderConfig>,
): List<String> {
    val providerConfigsForType = providerConfigs.filter { config ->
        config.providerType == settings.provider
    }
    if (providerConfigsForType.isEmpty()) return emptyList()
    val sameBaseUrlConfigs = providerConfigsForType.filter { config ->
        config.baseUrl.trim().equals(settings.baseUrl.trim(), ignoreCase = true)
    }
    return (sameBaseUrlConfigs.ifEmpty { providerConfigsForType })
        .flatMap { config -> config.availableModels() }
        .map(String::trim)
        .filter(String::isNotEmpty)
        .distinct()
}

private fun modelInterfaceRouteJson(
    baseSettings: AppSettings,
    option: ProviderModelOption,
): JSONObject {
    val optionSettings = baseSettings.withModelOption(option)
    val route = LabSystemInstructions.interfaceRouteFor(optionSettings)
    val routeSettings = optionSettings.copy(modelId = route.effectiveModelId)
    val effectiveModelId = route.effectiveModelId
    val support = routeSettings.effectiveModelParameterSupport(effectiveModelId)
    return JSONObject()
        .put("key", option.key)
        .put("provider_config_id", option.providerConfigId)
        .put("provider_id", option.providerId)
        .put("provider_name", option.providerName)
        .put("provider_type", option.providerType.storageValue)
        .put("model_id", option.modelId)
        .put("effective_model_id", effectiveModelId)
        .put("routing_reason", route.routingReason)
        .put("routing_label", modelRouteReasonLabel(route.routingReason))
        .put("chat_label", option.chatLabel)
        .put("request_surface", route.requestSurface.name)
        .put("wire_protocol", route.wireProtocol)
        .put("request_endpoint", route.requestEndpoint)
        .put("stream_endpoint", route.streamEndpoint)
        .put("request_shape", modelInterfaceRequestShapeJson(routeSettings, route, support))
        .put("route_check", modelInterfaceRouteCheckJson(route, support))
        .put("system_instruction_field", route.systemInstructionField)
        .put("system_instruction_payload_shape", route.systemInstructionPayloadShape)
        .put("system_instruction_module", systemInstructionModuleJson(routeSettings, route))
        .put("tool_calling", support.toolCalling)
        .put("native_parallel_tool_calls", routeSettings.supportsNativeParallelToolCallsForActiveModel())
        .put("active_parameters", modelInterfaceActiveParametersJson(routeSettings, effectiveModelId, support))
        .put("wire_active_parameters", modelInterfaceWireActiveParametersJson(routeSettings, effectiveModelId, support))
        .put("parameter_names", JSONArray(support.supportedParameterNames()))
        .put("reasoning_effort_options", JSONArray(reasoningEffortOptionsForModel(option.providerType, effectiveModelId)))
        .put("verbosity_options", JSONArray(verbosityOptionsForModel(option.providerType, effectiveModelId)))
}

private fun modelInterfaceStandardInterfacesJson(settings: AppSettings): JSONArray =
    JSONArray().apply {
        LlmProvider.entries.forEach { provider ->
            defaultModelIdsForProvider(provider).forEach { modelId ->
                put(
                    modelInterfaceStandardInterfaceJson(
                        settings = AppSettings(
                            provider = provider,
                            baseUrl = provider.defaultBaseUrl,
                            modelId = modelId,
                            openAiChatInstructionRole = settings.openAiChatInstructionRole,
                        )
                    )
                )
            }
        }
    }

private fun modelInterfaceStandardInterfaceJson(settings: AppSettings): JSONObject {
    val route = LabSystemInstructions.interfaceRouteFor(settings)
    val routeSettings = settings.copy(modelId = route.effectiveModelId)
    val support = routeSettings.effectiveModelParameterSupport(route.effectiveModelId)
    return JSONObject()
        .put("provider_type", settings.provider.storageValue)
        .put("provider_name", settings.provider.displayName)
        .put("model_id", settings.modelId.trim())
        .put("effective_model_id", route.effectiveModelId)
        .put("request_surface", route.requestSurface.name)
        .put("wire_protocol", route.wireProtocol)
        .put("request_endpoint", route.requestEndpoint)
        .put("stream_endpoint", route.streamEndpoint)
        .put("system_instruction_field", route.systemInstructionField)
        .put("system_instruction_payload_shape", route.systemInstructionPayloadShape)
        .put("request_shape", modelInterfaceRequestShapeJson(routeSettings, route, support))
        .put("route_check", modelInterfaceRouteCheckJson(route, support))
        .put("tool_calling", support.toolCalling)
        .put("native_parallel_tool_calls", routeSettings.supportsNativeParallelToolCallsForActiveModel())
        .put("parameter_names", JSONArray(support.supportedParameterNames()))
}

private fun systemInstructionModuleJson(
    settings: AppSettings,
    route: LabModelInterfaceRoute,
): JSONObject = LabSystemInstructions.moduleJson(settings, route)

private fun modelInterfaceRouteCheckJson(
    route: LabModelInterfaceRoute,
    support: ModelParameterSupport,
): JSONObject = LabSystemInstructions.routeCheckContractJson(route, support)


private fun modelInterfaceActiveParametersJson(
    settings: AppSettings,
    effectiveModelId: String,
    support: ModelParameterSupport,
): JSONObject {
    val json = JSONObject()
    normalizeLlmTemperatureForModel(settings.provider, effectiveModelId, settings.temperature)
        ?.takeIf { support.temperature }
        ?.let { json.put("temperature", it) }
    normalizeLlmTopP(settings.topP)
        ?.takeIf { support.topP }
        ?.let { json.put("top_p", it) }
    normalizeLlmMaxTokensForModel(settings.provider, effectiveModelId, settings.maxTokens)
        ?.takeIf { support.maxTokens }
        ?.let { json.put("max_tokens", it) }
    normalizeReasoningEffortForModel(settings.provider, effectiveModelId, settings.reasoningEffort)
        .takeIf { support.reasoningEffort && it.isNotBlank() }
        ?.let { json.put("reasoning_effort", it) }
    normalizeVerbosityForModel(settings.provider, effectiveModelId, settings.verbosity)
        .takeIf { support.verbosity && it.isNotBlank() }
        ?.let { json.put("verbosity", it) }
    normalizeLlmTopK(settings.topK)
        ?.takeIf { support.topK }
        ?.let { json.put("top_k", it) }
    normalizeLlmPenalty(settings.presencePenalty)
        ?.takeIf { support.presencePenalty }
        ?.let { json.put("presence_penalty", it) }
    normalizeLlmPenalty(settings.frequencyPenalty)
        ?.takeIf { support.frequencyPenalty }
        ?.let { json.put("frequency_penalty", it) }
    settings.seed
        ?.takeIf { support.seed }
        ?.let { json.put("seed", it) }
    if (support.stopSequences) {
        json.put(
            "stop_sequence_count",
            normalizeLlmStopSequencesForModel(
                settings.provider,
                effectiveModelId,
                settings.stopSequences,
            ).size,
        )
    }
    json.put("extra_body_configured", settings.extraBodyJson.trim().isNotBlank())
    return json
}

private fun modelInterfaceWireActiveParametersJson(
    settings: AppSettings,
    effectiveModelId: String,
    support: ModelParameterSupport,
): JSONObject {
    val json = JSONObject()
    val surface = modelInterfaceSurface(settings)
    val requestSettings = settings.copy(modelId = effectiveModelId)
    fun putField(
        field: String,
        value: Any?,
    ) {
        if (field.isNotBlank() && value != null) {
            json.put(field, value)
        }
    }

    normalizeLlmTemperatureForModel(settings.provider, effectiveModelId, settings.temperature)
        ?.takeIf { support.temperature }
        ?.let { putField(modelInterfaceTemperatureField(surface), it) }
    normalizeLlmTopP(settings.topP)
        ?.takeIf { support.topP }
        ?.let { putField(modelInterfaceTopPField(surface), it) }
    normalizeLlmMaxTokensForModel(settings.provider, effectiveModelId, settings.maxTokens)
        ?.takeIf { support.maxTokens }
        ?.let { putField(modelInterfaceMaxTokensField(requestSettings), it) }
    normalizeReasoningEffortForModel(settings.provider, effectiveModelId, settings.reasoningEffort)
        .takeIf { support.reasoningEffort && it.isNotBlank() }
        ?.let { putField(modelInterfaceReasoningField(surface), it) }
    normalizeVerbosityForModel(settings.provider, effectiveModelId, settings.verbosity)
        .takeIf { support.verbosity && it.isNotBlank() }
        ?.let { putField(modelInterfaceVerbosityField(surface), it) }
    normalizeLlmTopK(settings.topK)
        ?.takeIf { support.topK }
        ?.let { putField(modelInterfaceTopKField(surface), it) }
    normalizeLlmPenalty(settings.presencePenalty)
        ?.takeIf { support.presencePenalty }
        ?.let { putField(modelInterfacePresencePenaltyField(surface), it) }
    normalizeLlmPenalty(settings.frequencyPenalty)
        ?.takeIf { support.frequencyPenalty }
        ?.let { putField(modelInterfaceFrequencyPenaltyField(surface), it) }
    settings.seed
        ?.takeIf { support.seed }
        ?.let { putField(modelInterfaceSeedField(surface), it) }
    if (support.stopSequences) {
        putField(
            modelInterfaceStopCountField(surface),
            normalizeLlmStopSequencesForModel(
                settings.provider,
                effectiveModelId,
                settings.stopSequences,
            ).size,
        )
    }
    json.put("extra_body_configured", settings.extraBodyJson.trim().isNotBlank())
    json.put("sensitive_values_redacted", true)
    return json
}

private fun modelInterfaceRequestShapeJson(
    settings: AppSettings,
    route: LabModelInterfaceRoute,
    support: ModelParameterSupport,
): JSONObject {
    val surface = route.requestSurface
    val shape = JSONObject()
        .put("input_field", modelInterfaceInputField(surface))
        .put("system_instruction_field", route.systemInstructionField)
        .put("system_instruction_payload_shape", route.systemInstructionPayloadShape)
        .put("protected_top_level_fields", JSONArray(LabSystemInstructions.protectedTopLevelFieldsFor(surface)))
        .put("openai_chat_instruction_role", settings.openAiChatInstructionRole.storageValue)
        .put("stream_field", modelInterfaceStreamField(surface))
        .put("tool_definitions_field", modelInterfaceToolDefinitionsField(surface).takeIf { support.toolCalling }.orEmpty())
        .put("tool_choice_field", modelInterfaceToolChoiceField(surface).takeIf { support.toolCalling }.orEmpty())
        .put(
            "parallel_tool_calls_field",
            modelInterfaceParallelToolCallsField(surface).takeIf { support.parallelToolCalls }.orEmpty(),
        )
        .put("max_tokens_field", modelInterfaceMaxTokensField(settings).takeIf { support.maxTokens }.orEmpty())
        .put("reasoning_field", modelInterfaceReasoningField(surface).takeIf { support.reasoningEffort }.orEmpty())
        .put("verbosity_field", modelInterfaceVerbosityField(surface).takeIf { support.verbosity }.orEmpty())
        .put("temperature_field", modelInterfaceTemperatureField(surface).takeIf { support.temperature }.orEmpty())
        .put("top_p_field", modelInterfaceTopPField(surface).takeIf { support.topP }.orEmpty())
        .put("top_k_field", modelInterfaceTopKField(surface).takeIf { support.topK }.orEmpty())
        .put("presence_penalty_field", modelInterfacePresencePenaltyField(surface).takeIf { support.presencePenalty }.orEmpty())
        .put("frequency_penalty_field", modelInterfaceFrequencyPenaltyField(surface).takeIf { support.frequencyPenalty }.orEmpty())
        .put("seed_field", modelInterfaceSeedField(surface).takeIf { support.seed }.orEmpty())
        .put("stop_field", modelInterfaceStopField(surface).takeIf { support.stopSequences }.orEmpty())
    if (surface == LabSystemInstructionSurface.GeminiGenerateContent) {
        shape.put("generation_config_field", "generationConfig")
    }
    return shape
}

private fun modelInterfaceInputField(surface: LabSystemInstructionSurface): String = when (surface) {
    LabSystemInstructionSurface.OpenAiResponses -> "input"
    LabSystemInstructionSurface.OpenAiChatDeveloper,
    LabSystemInstructionSurface.OpenAiChat,
    LabSystemInstructionSurface.AnthropicMessages -> "messages"
    LabSystemInstructionSurface.GeminiGenerateContent -> "contents"
    LabSystemInstructionSurface.CodexCliPrompt -> "prompt"
}

private fun modelInterfaceStreamField(surface: LabSystemInstructionSurface): String = when (surface) {
    LabSystemInstructionSurface.CodexCliPrompt -> ""
    else -> "stream"
}

private fun modelInterfaceToolDefinitionsField(surface: LabSystemInstructionSurface): String = when (surface) {
    LabSystemInstructionSurface.OpenAiResponses,
    LabSystemInstructionSurface.OpenAiChatDeveloper,
    LabSystemInstructionSurface.OpenAiChat,
    LabSystemInstructionSurface.AnthropicMessages -> "tools"
    LabSystemInstructionSurface.GeminiGenerateContent -> "tools.functionDeclarations"
    LabSystemInstructionSurface.CodexCliPrompt -> ""
}

private fun modelInterfaceToolChoiceField(surface: LabSystemInstructionSurface): String = when (surface) {
    LabSystemInstructionSurface.OpenAiResponses,
    LabSystemInstructionSurface.OpenAiChatDeveloper,
    LabSystemInstructionSurface.OpenAiChat -> "tool_choice"
    LabSystemInstructionSurface.AnthropicMessages -> "tool_choice.type"
    LabSystemInstructionSurface.GeminiGenerateContent -> "toolConfig.functionCallingConfig.mode"
    LabSystemInstructionSurface.CodexCliPrompt -> ""
}

private fun modelInterfaceParallelToolCallsField(surface: LabSystemInstructionSurface): String = when (surface) {
    LabSystemInstructionSurface.OpenAiResponses,
    LabSystemInstructionSurface.OpenAiChatDeveloper,
    LabSystemInstructionSurface.OpenAiChat -> "parallel_tool_calls"
    else -> ""
}

private fun modelInterfaceMaxTokensField(settings: AppSettings): String = when (modelInterfaceSurface(settings)) {
    LabSystemInstructionSurface.OpenAiResponses -> "max_output_tokens"
    LabSystemInstructionSurface.OpenAiChatDeveloper,
    LabSystemInstructionSurface.OpenAiChat -> if (
        settings.provider == LlmProvider.OpenAiCompatible &&
        usesOfficialOpenAiEndpoint(settings.provider, settings.baseUrl)
    ) {
        "max_completion_tokens"
    } else {
        "max_tokens"
    }
    LabSystemInstructionSurface.AnthropicMessages -> "max_tokens"
    LabSystemInstructionSurface.GeminiGenerateContent -> "generationConfig.maxOutputTokens"
    LabSystemInstructionSurface.CodexCliPrompt -> ""
}

private fun modelInterfaceReasoningField(surface: LabSystemInstructionSurface): String = when (surface) {
    LabSystemInstructionSurface.OpenAiResponses -> "reasoning.effort"
    LabSystemInstructionSurface.OpenAiChatDeveloper,
    LabSystemInstructionSurface.OpenAiChat -> "reasoning_effort"
    LabSystemInstructionSurface.AnthropicMessages -> "output_config.effort"
    LabSystemInstructionSurface.GeminiGenerateContent -> ""
    LabSystemInstructionSurface.CodexCliPrompt -> "model_reasoning_effort"
}

private fun modelInterfaceVerbosityField(surface: LabSystemInstructionSurface): String = when (surface) {
    LabSystemInstructionSurface.OpenAiResponses -> "text.verbosity"
    LabSystemInstructionSurface.OpenAiChatDeveloper,
    LabSystemInstructionSurface.OpenAiChat -> "verbosity"
    LabSystemInstructionSurface.CodexCliPrompt -> "model_verbosity"
    else -> ""
}

private fun modelInterfaceTemperatureField(surface: LabSystemInstructionSurface): String = when (surface) {
    LabSystemInstructionSurface.GeminiGenerateContent -> "generationConfig.temperature"
    LabSystemInstructionSurface.CodexCliPrompt -> ""
    else -> "temperature"
}

private fun modelInterfaceTopPField(surface: LabSystemInstructionSurface): String = when (surface) {
    LabSystemInstructionSurface.GeminiGenerateContent -> "generationConfig.topP"
    LabSystemInstructionSurface.CodexCliPrompt -> ""
    else -> "top_p"
}

private fun modelInterfaceTopKField(surface: LabSystemInstructionSurface): String = when (surface) {
    LabSystemInstructionSurface.GeminiGenerateContent -> "generationConfig.topK"
    LabSystemInstructionSurface.AnthropicMessages -> "top_k"
    else -> ""
}

private fun modelInterfacePresencePenaltyField(surface: LabSystemInstructionSurface): String = when (surface) {
    LabSystemInstructionSurface.GeminiGenerateContent -> "generationConfig.presencePenalty"
    LabSystemInstructionSurface.OpenAiChatDeveloper,
    LabSystemInstructionSurface.OpenAiChat -> "presence_penalty"
    else -> ""
}

private fun modelInterfaceFrequencyPenaltyField(surface: LabSystemInstructionSurface): String = when (surface) {
    LabSystemInstructionSurface.GeminiGenerateContent -> "generationConfig.frequencyPenalty"
    LabSystemInstructionSurface.OpenAiChatDeveloper,
    LabSystemInstructionSurface.OpenAiChat -> "frequency_penalty"
    else -> ""
}

private fun modelInterfaceSeedField(surface: LabSystemInstructionSurface): String = when (surface) {
    LabSystemInstructionSurface.GeminiGenerateContent -> "generationConfig.seed"
    LabSystemInstructionSurface.OpenAiChatDeveloper,
    LabSystemInstructionSurface.OpenAiChat -> "seed"
    else -> ""
}

private fun modelInterfaceStopField(surface: LabSystemInstructionSurface): String = when (surface) {
    LabSystemInstructionSurface.OpenAiChatDeveloper,
    LabSystemInstructionSurface.OpenAiChat -> "stop"
    LabSystemInstructionSurface.AnthropicMessages -> "stop_sequences"
    LabSystemInstructionSurface.GeminiGenerateContent -> "generationConfig.stopSequences"
    else -> ""
}

private fun modelInterfaceStopCountField(surface: LabSystemInstructionSurface): String =
    modelInterfaceStopField(surface)
        .takeIf(String::isNotBlank)
        ?.let { "$it.count" }
        .orEmpty()

private fun modelInterfaceSurface(settings: AppSettings): LabSystemInstructionSurface =
    LabSystemInstructions.interfaceRouteFor(settings).requestSurface

private fun modelParameterSupportJson(support: ModelParameterSupport): JSONObject =
    JSONObject()
        .put("temperature", support.temperature)
        .put("top_p", support.topP)
        .put("max_tokens", support.maxTokens)
        .put("reasoning_effort", support.reasoningEffort)
        .put("verbosity", support.verbosity)
        .put("top_k", support.topK)
        .put("presence_penalty", support.presencePenalty)
        .put("frequency_penalty", support.frequencyPenalty)
        .put("seed", support.seed)
        .put("stop_sequences", support.stopSequences)
        .put("tool_calling", support.toolCalling)
        .put("parallel_tool_calls", support.parallelToolCalls)
