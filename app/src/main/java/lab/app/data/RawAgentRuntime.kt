package lab.app.data

import kotlin.math.max
import org.json.JSONArray
import org.json.JSONObject

internal enum class RawAgentRuntimePhase(
    val storageValue: String,
    val label: String,
) {
    Phase1("phase_1", "Phase 1"),
    Phase2("phase_2", "Phase 2"),
}

internal enum class RawAgentRuntimeSurface(
    val storageValue: String,
) {
    Session("session"),
    Gui("gui"),
    Web("web"),
    Ssh("ssh"),
    Ftp("ftp"),
    Artifact("artifact"),
}

internal enum class RawAgentRuntimeDriver(
    val storageValue: String,
    val displayName: String,
    val surface: RawAgentRuntimeSurface,
    val implementation: String,
    val responsibility: String,
    val requiredPermission: String = "",
) {
    Orchestrator(
        storageValue = "built_in_orchestrator",
        displayName = "orchestrator",
        surface = RawAgentRuntimeSurface.Session,
        implementation = "Kotlin session store",
        responsibility = "Session, action validation, audit, stop, reset and local artifact routing.",
    ),
    AgentDisplay(
        storageValue = "built_in_agent_display",
        displayName = "agent-display",
        surface = RawAgentRuntimeSurface.Gui,
        implementation = "GUI Control display with privileged input and screenshot capture",
        responsibility = "GUI observe, screenshot, click, text input and supported keys inside the isolated virtual display only.",
        requiredPermission = "Root or Shizuku GUI Control authorization",
    ),
    Web(
        storageValue = "built_in_web",
        displayName = "web",
        surface = RawAgentRuntimeSurface.Web,
        implementation = "Android WebView rendered browser with OkHttp + Jsoup HTTP fallback",
        responsibility = "Live rendered web_read, web_state, URL/link navigation, DOM extraction, screenshot artifacts, form submission, HTTP request actions, Markdown snapshots and in-process cookie state. It is not Playwright on Android.",
        requiredPermission = "INTERNET",
    ),
    SshPty(
        storageValue = "built_in_ssh_pty",
        displayName = "ssh-pty",
        surface = RawAgentRuntimeSurface.Ssh,
        implementation = "JSch exec, SFTP and PTY channels",
        responsibility = "Authorized SSH command execution, PTY write/read and remote file operations.",
    ),
    Ftp(
        storageValue = "built_in_ftp",
        displayName = "ftp",
        surface = RawAgentRuntimeSurface.Ftp,
        implementation = "Apache Commons Net FTPClient",
        responsibility = "Authorized FTP check, list, read, write, transfer, mkdir, delete and move operations.",
        requiredPermission = "INTERNET",
    ),
    ArtifactStore(
        storageValue = "built_in_artifact_store",
        displayName = "artifact-store",
        surface = RawAgentRuntimeSurface.Artifact,
        implementation = "In-process session artifact store",
        responsibility = "Screenshots, logs, files and exported artifacts owned by the runtime session.",
    ),
}

internal enum class RawAgentFieldType {
    String,
    Integer,
    Boolean,
    Object,
    Array,
}

internal data class RawAgentActionField(
    val name: String,
    val type: RawAgentFieldType,
    val description: String,
    val required: Boolean = false,
    val minimum: Int? = null,
    val maximum: Int? = null,
    val enumValues: List<String> = emptyList(),
    val arrayItemType: RawAgentFieldType = RawAgentFieldType.Object,
) {
    fun toJsonSchema(): JSONObject = JSONObject().apply {
        put(
            "type",
            type.jsonType(),
        )
        put("description", description)
        minimum?.let { put("minimum", it) }
        maximum?.let { put("maximum", it) }
        if (enumValues.isNotEmpty()) {
            put("enum", JSONArray().apply { enumValues.forEach(::put) })
        }
        if (type == RawAgentFieldType.Object) {
            put("additionalProperties", true)
        }
        if (type == RawAgentFieldType.Array) {
            put("items", arrayItemType.itemJsonSchema())
        }
    }
}

private fun RawAgentFieldType.jsonType(): String = when (this) {
    RawAgentFieldType.String -> "string"
    RawAgentFieldType.Integer -> "integer"
    RawAgentFieldType.Boolean -> "boolean"
    RawAgentFieldType.Object -> "object"
    RawAgentFieldType.Array -> "array"
}

private fun RawAgentFieldType.itemJsonSchema(): JSONObject =
    JSONObject().put("type", jsonType()).apply {
        if (this@itemJsonSchema == RawAgentFieldType.Object) {
            put("additionalProperties", true)
        }
        if (this@itemJsonSchema == RawAgentFieldType.Array) {
            put("items", JSONObject().put("type", "object").put("additionalProperties", true))
        }
    }

internal enum class RawAgentRuntimeTool(
    val wireName: String,
    val phase: RawAgentRuntimePhase,
    val surface: RawAgentRuntimeSurface,
    val description: String,
    val fields: List<RawAgentActionField>,
) {
    SessionCreate(
        wireName = "session_create",
        phase = RawAgentRuntimePhase.Phase1,
        surface = RawAgentRuntimeSurface.Session,
        description = "Create a runtime session. Credentials and transport binding stay in the orchestrator.",
        fields = listOf(
            RawAgentActionField(
                name = "label",
                type = RawAgentFieldType.String,
                description = "Optional short human-readable session label.",
            ),
            RawAgentActionField(
                name = "surfaces",
                type = RawAgentFieldType.Array,
                description = "Optional requested surfaces, such as gui, web, or ssh.",
                arrayItemType = RawAgentFieldType.String,
            ),
            RawAgentActionField(
                name = "ssh",
                type = RawAgentFieldType.Object,
                description = "Optional user/UI-provided SSH binding kept inside the orchestrator. Use the same built-in SSH fields as the ssh tool, such as target, host, user, password, private_key, known_hosts, ssh_config_data, or jump_target. Later ssh_exec and ssh_tty_* actions must not repeat credentials.",
            ),
            RawAgentActionField(
                name = "ftp",
                type = RawAgentFieldType.Object,
                description = "Optional user/UI-provided FTP binding kept inside the orchestrator. Use the same built-in FTP fields as the ftp tool, such as host, port, user, password, passive and timeout_ms. Later ftp_action calls must not repeat credentials.",
            ),
        ),
    ),
    SessionObserve(
        wireName = "session_observe",
        phase = RawAgentRuntimePhase.Phase1,
        surface = RawAgentRuntimeSurface.Session,
        description = "Read current session state and latest live observations.",
        fields = listOf(
            RawAgentActionField(
                name = "include_audit",
                type = RawAgentFieldType.Boolean,
                description = "Whether to include audit events in observation.session.audit. Defaults to true.",
            ),
            RawAgentActionField(
                name = "max_audit",
                type = RawAgentFieldType.Integer,
                description = "Maximum latest audit events to return. Valid range is 0 to 200. Omit for the full retained audit window.",
                minimum = 0,
                maximum = 200,
            ),
        ),
    ),
    SessionDestroy(
        wireName = "session_destroy",
        phase = RawAgentRuntimePhase.Phase2,
        surface = RawAgentRuntimeSurface.Session,
        description = "Destroy a runtime session and release attached local driver or remote adapter resources.",
        fields = emptyList(),
    ),
    SessionStop(
        wireName = "session_stop",
        phase = RawAgentRuntimePhase.Phase2,
        surface = RawAgentRuntimeSurface.Session,
        description = "Stop the current runtime session loop. Driver work should stop or refuse new actions until reset.",
        fields = listOf(
            RawAgentActionField(
                name = "reason",
                type = RawAgentFieldType.String,
                description = "Optional short reason for stopping the session.",
            ),
        ),
    ),
    SessionReset(
        wireName = "session_reset",
        phase = RawAgentRuntimePhase.Phase2,
        surface = RawAgentRuntimeSurface.Session,
        description = "Reset a stopped or active runtime session back to active state and optionally clear local artifacts.",
        fields = listOf(
            RawAgentActionField(
                name = "clear_artifacts",
                type = RawAgentFieldType.Boolean,
                description = "Whether to clear local session artifacts. Defaults to true.",
            ),
            RawAgentActionField(
                name = "reason",
                type = RawAgentFieldType.String,
                description = "Optional short reason for resetting the session.",
            ),
        ),
    ),
    GuiObserve(
        wireName = "gui_observe",
        phase = RawAgentRuntimePhase.Phase2,
        surface = RawAgentRuntimeSurface.Gui,
        description = "Observe the isolated GUI Control display and return a fresh screenshot observation.",
        fields = emptyList(),
    ),
    GuiScreenshot(
        wireName = "gui_screenshot",
        phase = RawAgentRuntimePhase.Phase1,
        surface = RawAgentRuntimeSurface.Gui,
        description = "Capture the isolated GUI Control display. The user's current screen is never captured for model actions.",
        fields = emptyList(),
    ),
    GuiClick(
        wireName = "gui_click",
        phase = RawAgentRuntimePhase.Phase1,
        surface = RawAgentRuntimeSurface.Gui,
        description = "Click a point inside the isolated GUI Control display and return the post-action screenshot.",
        fields = listOf(
            RawAgentActionField(
                name = "x",
                type = RawAgentFieldType.Integer,
                description = "Screen X coordinate in pixels. Valid range is 0 to Int.MAX_VALUE before driver screen-bound checks.",
                required = true,
                minimum = 0,
                maximum = Int.MAX_VALUE,
            ),
            RawAgentActionField(
                name = "y",
                type = RawAgentFieldType.Integer,
                description = "Screen Y coordinate in pixels. Valid range is 0 to Int.MAX_VALUE before driver screen-bound checks.",
                required = true,
                minimum = 0,
                maximum = Int.MAX_VALUE,
            ),
            RawAgentActionField(
                name = "button",
                type = RawAgentFieldType.String,
                description = "Mouse button. Defaults to left.",
                enumValues = listOf("left", "right", "middle"),
            ),
        ),
    ),
    GuiType(
        wireName = "gui_type",
        phase = RawAgentRuntimePhase.Phase2,
        surface = RawAgentRuntimeSurface.Gui,
        description = "Type text into the focused element inside the isolated GUI Control display.",
        fields = listOf(
            RawAgentActionField(
                name = "text",
                type = RawAgentFieldType.String,
                description = "Text to type.",
                required = true,
            ),
        ),
    ),
    GuiKey(
        wireName = "gui_key",
        phase = RawAgentRuntimePhase.Phase2,
        surface = RawAgentRuntimeSurface.Gui,
        description = "Press a supported key inside the isolated GUI Control display.",
        fields = listOf(
            RawAgentActionField(
                name = "key",
                type = RawAgentFieldType.String,
                description = "Key name, such as BACK, HOME, RECENTS, NOTIFICATIONS, or a driver-supported key.",
                required = true,
            ),
        ),
    ),
    GuiHotkey(
        wireName = "gui_hotkey",
        phase = RawAgentRuntimePhase.Phase2,
        surface = RawAgentRuntimeSurface.Gui,
        description = "Press a key combination inside the isolated GUI Control display.",
        fields = listOf(
            RawAgentActionField(
                name = "keys",
                type = RawAgentFieldType.Array,
                description = "Ordered hotkey parts, such as ctrl, shift, and p.",
                required = true,
                arrayItemType = RawAgentFieldType.String,
            ),
        ),
    ),
    SshExec(
        wireName = "ssh_exec",
        phase = RawAgentRuntimePhase.Phase1,
        surface = RawAgentRuntimeSurface.Ssh,
        description = "Execute a command in an already authorized SSH session.",
        fields = listOf(
            RawAgentActionField(
                name = "command",
                type = RawAgentFieldType.String,
                description = "Remote command to execute inside the runtime-managed session.",
                required = true,
            ),
            RawAgentActionField(
                name = "cwd",
                type = RawAgentFieldType.String,
                description = "Optional remote working directory.",
            ),
            RawAgentActionField(
                name = "timeout_ms",
                type = RawAgentFieldType.Integer,
                description = "Optional command timeout in milliseconds. Valid range is 1000 to 300000.",
                minimum = 1_000,
                maximum = 300_000,
            ),
        ),
    ),
    SshTtyWrite(
        wireName = "ssh_tty_write",
        phase = RawAgentRuntimePhase.Phase2,
        surface = RawAgentRuntimeSurface.Ssh,
        description = "Write bytes or text to an attached SSH PTY.",
        fields = listOf(
            RawAgentActionField(
                name = "text",
                type = RawAgentFieldType.String,
                description = "Text to write to the PTY.",
                required = true,
            ),
        ),
    ),
    SshTtyRead(
        wireName = "ssh_tty_read",
        phase = RawAgentRuntimePhase.Phase2,
        surface = RawAgentRuntimeSurface.Ssh,
        description = "Read buffered output from an attached SSH PTY.",
        fields = listOf(
            RawAgentActionField(
                name = "max_chars",
                type = RawAgentFieldType.Integer,
                description = "Maximum characters to return. Valid range is 1 to 200000.",
                minimum = 1,
                maximum = 200_000,
            ),
        ),
    ),
    WebRead(
        wireName = "web_read",
        phase = RawAgentRuntimePhase.Phase1,
        surface = RawAgentRuntimeSurface.Web,
        description = "Read the current or requested HTTP/HTML page through the built-in web session and return a Markdown snapshot.",
        fields = listOf(
            RawAgentActionField(
                name = "url",
                type = RawAgentFieldType.String,
                description = "Optional HTTP or HTTPS URL. Omit to read the current web session page.",
            ),
            RawAgentActionField(
                name = "max_chars",
                type = RawAgentFieldType.Integer,
                description = "Maximum text characters to return. Valid range is 1 to 200000.",
                minimum = 1,
                maximum = 200_000,
            ),
        ),
    ),
    WebAction(
        wireName = "web_action",
        phase = RawAgentRuntimePhase.Phase2,
        surface = RawAgentRuntimeSurface.Web,
        description = "Submit a built-in web-session action such as URL navigation, link follow, form submit, or HTTP request.",
        fields = listOf(
            RawAgentActionField(
                name = "action",
                type = RawAgentFieldType.String,
                description = "Driver-supported web action name.",
                required = true,
            ),
            RawAgentActionField(
                name = "target",
                type = RawAgentFieldType.String,
                description = "Optional selector, locator, or element id owned by the web driver.",
            ),
            RawAgentActionField(
                name = "url",
                type = RawAgentFieldType.String,
                description = "Optional URL for navigate/open/goto/read actions, or a direct fallback URL for flexible actions.",
            ),
            RawAgentActionField(
                name = "value",
                type = RawAgentFieldType.String,
                description = "Optional input value.",
            ),
            RawAgentActionField(
                name = "method",
                type = RawAgentFieldType.String,
                description = "Optional HTTP method for request, submit, post, put, patch or delete actions.",
            ),
            RawAgentActionField(
                name = "headers",
                type = RawAgentFieldType.Object,
                description = "Optional HTTP headers for the built-in web driver request.",
            ),
            RawAgentActionField(
                name = "fields",
                type = RawAgentFieldType.Object,
                description = "Optional form fields for submit/request actions. Values are encoded by the built-in web driver.",
            ),
            RawAgentActionField(
                name = "form_index",
                type = RawAgentFieldType.Integer,
                description = "Optional 1-based form index from observation.web.forms.",
                minimum = 1,
                maximum = 100,
            ),
            RawAgentActionField(
                name = "form",
                type = RawAgentFieldType.String,
                description = "Optional form target text, input label, or action URL.",
            ),
            RawAgentActionField(
                name = "body",
                type = RawAgentFieldType.String,
                description = "Optional raw request body for request/post/put/patch/delete actions.",
            ),
            RawAgentActionField(
                name = "body_base64",
                type = RawAgentFieldType.String,
                description = "Optional Base64 raw request body for binary-safe request actions.",
            ),
            RawAgentActionField(
                name = "content_type",
                type = RawAgentFieldType.String,
                description = "Optional content type for raw request body.",
            ),
            RawAgentActionField(
                name = "max_chars",
                type = RawAgentFieldType.Integer,
                description = "Maximum text characters returned after the action. Valid range is 1 to 200000.",
                minimum = 1,
                maximum = 200_000,
            ),
        ),
    ),
    WebState(
        wireName = "web_state",
        phase = RawAgentRuntimePhase.Phase2,
        surface = RawAgentRuntimeSurface.Web,
        description = "Read current built-in web-session state and latest Markdown snapshot.",
        fields = emptyList(),
    ),
    FtpAction(
        wireName = "ftp_action",
        phase = RawAgentRuntimePhase.Phase2,
        surface = RawAgentRuntimeSurface.Ftp,
        description = "Run a FTP operation in an already authorized runtime FTP session.",
        fields = listOf(
            RawAgentActionField(
                name = "action",
                type = RawAgentFieldType.String,
                description = "FTP operation.",
                required = true,
                enumValues = listOf("check", "list", "read_file", "write_file", "upload_file", "download_file", "mkdir", "delete", "move"),
            ),
            RawAgentActionField(
                name = "path",
                type = RawAgentFieldType.String,
                description = "Remote path for list, read_file, write_file, upload_file, download_file, mkdir, delete, or move.",
            ),
            RawAgentActionField(
                name = "destination_path",
                type = RawAgentFieldType.String,
                description = "Destination remote path for move.",
            ),
            RawAgentActionField(
                name = "local_path",
                type = RawAgentFieldType.String,
                description = "Local Android file path for upload_file or download_file.",
            ),
            RawAgentActionField(
                name = "content",
                type = RawAgentFieldType.String,
                description = "UTF-8 content for write_file.",
            ),
            RawAgentActionField(
                name = "content_base64",
                type = RawAgentFieldType.String,
                description = "Base64 content for write_file.",
            ),
            RawAgentActionField(
                name = "passive",
                type = RawAgentFieldType.Boolean,
                description = "Use passive mode for this operation. Defaults to the session binding.",
            ),
            RawAgentActionField(
                name = "timeout_ms",
                type = RawAgentFieldType.Integer,
                description = "Timeout in milliseconds. Valid range is 1000 to 300000.",
                minimum = 1_000,
                maximum = 300_000,
            ),
            RawAgentActionField(
                name = "max_output_chars",
                type = RawAgentFieldType.Integer,
                description = "Maximum returned content characters. Valid range is 1000 to 200000.",
                minimum = 1_000,
                maximum = 200_000,
            ),
            RawAgentActionField(
                name = "max_entries",
                type = RawAgentFieldType.Integer,
                description = "Maximum list entries. Valid range is 1 to 1000.",
                minimum = 1,
                maximum = 1_000,
            ),
        ),
    ),
    ArtifactList(
        wireName = "artifact_list",
        phase = RawAgentRuntimePhase.Phase2,
        surface = RawAgentRuntimeSurface.Artifact,
        description = "List artifacts produced by the current session.",
        fields = emptyList(),
    ),
    ArtifactRead(
        wireName = "artifact_read",
        phase = RawAgentRuntimePhase.Phase2,
        surface = RawAgentRuntimeSurface.Artifact,
        description = "Read a session artifact by artifact URI.",
        fields = listOf(
            RawAgentActionField(
                name = "uri",
                type = RawAgentFieldType.String,
                description = "Artifact URI, such as artifact://screenshots/1.png.",
                required = true,
            ),
        ),
    ),
    ArtifactWrite(
        wireName = "artifact_write",
        phase = RawAgentRuntimePhase.Phase2,
        surface = RawAgentRuntimeSurface.Artifact,
        description = "Write a session artifact and return an artifact URI.",
        fields = listOf(
            RawAgentActionField(
                name = "path",
                type = RawAgentFieldType.String,
                description = "Artifact path relative to the session artifact root.",
                required = true,
            ),
            RawAgentActionField(
                name = "content",
                type = RawAgentFieldType.String,
                description = "Text content to write.",
            ),
            RawAgentActionField(
                name = "content_base64",
                type = RawAgentFieldType.String,
                description = "Base64 content to write.",
            ),
        ),
    ),
    ArtifactExport(
        wireName = "artifact_export",
        phase = RawAgentRuntimePhase.Phase2,
        surface = RawAgentRuntimeSurface.Artifact,
        description = "Export session artifacts as a downloadable bundle.",
        fields = listOf(
            RawAgentActionField(
                name = "format",
                type = RawAgentFieldType.String,
                description = "Export format.",
                enumValues = listOf("zip", "tar"),
            ),
        ),
    );

    fun actionSchemaJson(): JSONObject = JSONObject().apply {
        put("tool", wireName)
        put("phase", phase.storageValue)
        put("surface", surface.storageValue)
        put("driver", driver.storageValue)
        put("description", description)
        put("arguments_schema", buildStrictToolParameters(argumentPropertiesJson(), requiredFieldNames()))
    }

    fun functionSchemaJson(): JSONObject = JSONObject().apply {
        put("type", "function")
        put(
            "function",
            JSONObject().apply {
                put("name", wireName)
                put("description", description)
                put("parameters", buildStrictToolParameters(callPropertiesJson(), callRequiredFieldNames()))
                put("strict", true)
            },
        )
    }

    private fun callPropertiesJson(): JSONObject =
        argumentPropertiesJson().apply {
            put(
                "session_id",
                RawAgentActionField(
                    name = "session_id",
                    type = RawAgentFieldType.String,
                    description = "Runtime session id returned by session_create. Required except for session_create.",
                    required = this@RawAgentRuntimeTool != SessionCreate,
                ).toJsonSchema(),
            )
        }

    private fun argumentPropertiesJson(): JSONObject = JSONObject().apply {
        fields.forEach { field -> put(field.name, field.toJsonSchema()) }
    }

    private fun requiredFieldNames(): List<String> =
        fields.filter { it.required }.map { it.name }

    private fun callRequiredFieldNames(): List<String> = buildList {
        if (this@RawAgentRuntimeTool != SessionCreate) add("session_id")
        addAll(requiredFieldNames())
    }

    fun compactSignature(): String {
        val args = if (fields.isEmpty()) {
            ""
        } else {
            fields.joinToString(", ") { field ->
                buildString {
                    append(field.name)
                    if (field.required) append("*")
                    append(":")
                    append(field.type.jsonType())
                    if (field.enumValues.isNotEmpty()) {
                        append("[")
                        append(field.enumValues.joinToString("|"))
                        append("]")
                    }
                }
            }
        }
        return "$wireName($args)"
    }
}

internal val RawAgentRuntimeTool.driver: RawAgentRuntimeDriver
    get() = when (surface) {
        RawAgentRuntimeSurface.Session -> RawAgentRuntimeDriver.Orchestrator
        RawAgentRuntimeSurface.Gui -> RawAgentRuntimeDriver.AgentDisplay
        RawAgentRuntimeSurface.Web -> RawAgentRuntimeDriver.Web
        RawAgentRuntimeSurface.Ssh -> RawAgentRuntimeDriver.SshPty
        RawAgentRuntimeSurface.Ftp -> RawAgentRuntimeDriver.Ftp
        RawAgentRuntimeSurface.Artifact -> RawAgentRuntimeDriver.ArtifactStore
    }

internal data class RawAgentActionValidation(
    val ok: Boolean,
    val reason: String,
    val tool: RawAgentRuntimeTool? = null,
    val sessionId: String = "",
    val arguments: JSONObject = JSONObject(),
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("ok", ok)
        put("reason", reason)
        put("tool", tool?.wireName ?: "")
        put("session_id", sessionId)
    }
}

internal object RawAgentRuntimeStandard {
    private val toolsByName: Map<String, RawAgentRuntimeTool> =
        RawAgentRuntimeTool.entries.associateBy { it.wireName }

    val phaseOneTools: List<RawAgentRuntimeTool> =
        RawAgentRuntimeTool.entries.filter { it.phase == RawAgentRuntimePhase.Phase1 }

    val minimumTools: List<RawAgentRuntimeTool> =
        RawAgentRuntimeTool.entries.filter { it != RawAgentRuntimeTool.ArtifactExport }

    fun toolByName(name: String): RawAgentRuntimeTool? =
        toolsByName[name.trim()]

    fun validateAction(actionJson: String): RawAgentActionValidation {
        val action = runCatching { JSONObject(actionJson) }.getOrElse {
            return RawAgentActionValidation(ok = false, reason = "action_json_invalid")
        }
        return validateAction(action)
    }

    fun validateAction(action: JSONObject): RawAgentActionValidation {
        val toolName = action.cleanString("tool")
        if (toolName.isBlank()) {
            return RawAgentActionValidation(ok = false, reason = "tool_required")
        }
        val tool = toolByName(toolName)
            ?: return RawAgentActionValidation(ok = false, reason = "tool_unknown")
        val sessionId = action.cleanString("session_id", "sessionId")
        if (tool != RawAgentRuntimeTool.SessionCreate && sessionId.isBlank()) {
            return RawAgentActionValidation(ok = false, reason = "session_id_required", tool = tool)
        }
        val rawArguments = action.opt("arguments")
        if (rawArguments != null && rawArguments != JSONObject.NULL && rawArguments !is JSONObject) {
            return RawAgentActionValidation(
                ok = false,
                reason = "arguments_must_be_object",
                tool = tool,
                sessionId = sessionId,
            )
        }
        val arguments = rawArguments as? JSONObject ?: JSONObject()
        if (tool.surface == RawAgentRuntimeSurface.Ssh && arguments.hasAnySensitiveSshConnectionKey()) {
            return RawAgentActionValidation(
                ok = false,
                reason = "ssh_credentials_must_stay_in_session",
                tool = tool,
                sessionId = sessionId,
                arguments = arguments,
            )
        }
        if (tool.surface == RawAgentRuntimeSurface.Ftp && arguments.hasAnySensitiveFtpConnectionKey()) {
            return RawAgentActionValidation(
                ok = false,
                reason = "ftp_credentials_must_stay_in_session",
                tool = tool,
                sessionId = sessionId,
                arguments = arguments,
            )
        }
        tool.fields.forEach { field ->
            val fieldValidation = validateField(arguments, field)
            if (fieldValidation != null) {
                return RawAgentActionValidation(
                    ok = false,
                    reason = fieldValidation,
                    tool = tool,
                    sessionId = sessionId,
                    arguments = arguments,
                )
            }
        }
        val allowedFields = tool.fields.map { it.name }.toSet()
        val argumentKeys = arguments.keys()
        while (argumentKeys.hasNext()) {
            val key = argumentKeys.next()
            if (key !in allowedFields) {
                return RawAgentActionValidation(
                    ok = false,
                    reason = "argument_unknown",
                    tool = tool,
                    sessionId = sessionId,
                    arguments = arguments,
                )
            }
        }
        return RawAgentActionValidation(
            ok = true,
            reason = "ok",
            tool = tool,
            sessionId = sessionId,
            arguments = arguments,
        )
    }

    fun runtimeActionToolDefinition(): JSONObject = JSONObject().apply {
        put("type", "function")
        put(
            "function",
            JSONObject().apply {
                put("name", "runtime_action")
                put(
                    "description",
                    "Submit one Raw Agent Runtime action. The orchestrator validates tool, session_id, and arguments, then calls the matching built-in driver or optional remote adapter and returns one unified observation.\n\n${modelInstructionSection()}",
                )
                put(
                    "parameters",
                    buildStrictToolParameters(
                        properties = JSONObject().apply {
                            put(
                                "tool",
                                JSONObject()
                                    .put("type", "string")
                                    .put("description", "Runtime tool name.")
                                    .put(
                                        "enum",
                                        JSONArray().apply {
                                            RawAgentRuntimeTool.entries.forEach { put(it.wireName) }
                                        },
                                    ),
                            )
                            put(
                                "session_id",
                                JSONObject()
                                    .put("type", "string")
                                    .put("description", "Runtime session id. Omit only for session_create."),
                            )
                            put(
                                "arguments",
                                JSONObject()
                                    .put("type", "object")
                                    .put("description", "Tool arguments. Must match the selected tool schema.")
                                    .put("additionalProperties", true),
                            )
                        },
                        required = listOf("tool"),
                    ),
                )
            },
        )
    }

    fun modelInstructionSection(): String = buildString {
        appendLine("Raw Agent Runtime contract:")
        appendLine("- AI outputs action only through runtime_action.")
        appendLine("- Start with session_create, then use session_observe and one action per observation loop.")
        appendLine("- Orchestrator validates action, session_id, and arguments before calling any driver.")
        appendLine("- Use only arguments declared by the selected tool schema; unknown argument keys are rejected.")
        appendLine("- The runtime_action function schema is intentionally non-strict because arguments depend on tool; Orchestrator enforces the selected tool schema after the call.")
        appendLine("- GUI actions run only inside the Lab GUI Control display; the user's current screen must not be clicked, typed into, or captured by model actions.")
        appendLine("- GUI virtual-display control, WEB, TTY, SSH/FTP credentials, and web session state stay behind Lab built-in drivers.")
        appendLine("- Every GUI observe/action returns a fresh virtual-display screenshot artifact and screenshot_base64 when capture succeeds.")
        appendLine("- session_observe returns latest retained GUI virtual-display screenshot state, SSH/TTY stdout, stderr, tty_id, running state, and exit metadata.")
        appendLine("- session.audit is a low-load replay timeline: seq, time, surface, driver, action summary, observation summary, ok, reason and duration.")
        appendLine("- Never put SSH or FTP host, user, password, private key, key path, or jump host credentials in action arguments.")
        appendLine("- Use session_stop to stop the runtime loop and session_reset to return a stopped session to active state.")
        appendLine("- Driver and adapter results must return the unified observation envelope with ok, reason, session_id, tool, observation, and duration_ms.")
        appendLine("- Phase 1 tools: ${phaseOneTools.joinToString(", ") { it.wireName }}.")
        appendLine("- Tool arguments: ${compactToolManifest()}.")
        append("- Treat ok=false reason values as runtime state; do not bypass orchestrator or driver policy.")
    }

    fun modelInterfaceJson(): JSONObject = JSONObject()
        .put("protocol_version", "raw_agent_runtime.v1")
        .put("tool_name", "runtime_action")
        .put("runtime_action_function_strict", false)
        .put("runtime_action_arguments_schema", "tool_selected_object")
        .put("contract", modelInstructionSection())
        .put(
            "runtime_loop",
            JSONArray(
                listOf(
                    "session_create",
                    "session_observe",
                    "runtime_action",
                    "observation",
                    "next_action",
                    "final_result",
                ),
            ),
        )
        .put("phase_1_tools", JSONArray().apply { phaseOneTools.forEach { put(it.wireName) } })
        .put("minimum_tools", JSONArray().apply { minimumTools.forEach { put(it.wireName) } })
        .put("compact_tool_manifest", compactToolManifestJson())
        .put("phase_1_tool_schemas", phaseOneToolSchemasJson())
        .put("minimum_tool_schemas", minimumToolSchemasJson())
        .put("all_tool_schemas", allToolSchemasJson())
        .put("model_function_schemas", modelFunctionSchemasJson())
        .put("function_tool_schemas", modelFunctionSchemasJson())
        .put("direct_runtime_function_tools_exposed", false)
        .put("argument_tool_schemas_field", "all_tool_schemas")
        .put("action_envelope", actionEnvelopeJson())
        .put("driver_policy", driverPolicyJson())
        .put("audit_event_shape", auditEventShapeJson())
        .put("web_driver_capabilities", webDriverCapabilitiesJson())
        .put("drivers", driverTopologyJson())
        .put("tool_drivers", toolDriversJson())
        .put(
            "credential_policy",
            JSONObject()
                .put("ai_gets_system_credentials", false)
                .put("ai_connects_ssh_directly", false)
                .put("ai_controls_browser_directly", false)
                .put("ai_controls_local_gui_directly", false)
                .put("ssh_sensitive_argument_keys", JSONArray().apply {
                    SensitiveSshConnectionKeys.sorted().forEach(::put)
                })
                .put("ftp_sensitive_argument_keys", JSONArray().apply {
                    SensitiveFtpConnectionKeys.sorted().forEach(::put)
                }),
        )
        .put(
            "observation_shape",
            JSONObject()
                .put("unified", true)
                .put("live", true)
                .put("top_level", JSONArray(listOf("ok", "reason", "session_id", "tool", "observation", "duration_ms")))
                .put("observation", JSONArray(listOf("session", "tty", "gui", "web", "ftp", "artifacts"))),
        )

    fun phaseOneToolSchemasJson(): JSONArray = JSONArray().apply {
        phaseOneTools.forEach { put(it.actionSchemaJson()) }
    }

    fun minimumToolSchemasJson(): JSONArray = JSONArray().apply {
        minimumTools.forEach { put(it.actionSchemaJson()) }
    }

    fun allToolSchemasJson(): JSONArray = JSONArray().apply {
        RawAgentRuntimeTool.entries.forEach { put(it.actionSchemaJson()) }
    }

    fun modelFunctionSchemasJson(): JSONArray = JSONArray().put(runtimeActionToolDefinition())

    fun functionToolSchemasJson(): JSONArray = JSONArray().apply {
        RawAgentRuntimeTool.entries.forEach { put(it.functionSchemaJson()) }
    }

    fun compactToolManifest(): String =
        RawAgentRuntimeTool.entries.joinToString("; ") { it.compactSignature() }

    fun compactToolManifestJson(): JSONArray = JSONArray().apply {
        RawAgentRuntimeTool.entries.forEach { tool ->
            put(
                JSONObject()
                    .put("tool", tool.wireName)
                    .put("phase", tool.phase.storageValue)
                    .put("surface", tool.surface.storageValue)
                    .put("signature", tool.compactSignature()),
            )
        }
    }

    fun actionEnvelopeJson(): JSONObject = JSONObject()
        .put("tool", "Runtime tool name from all_tool_schemas[].tool.")
        .put("session_id", "Required for every tool except session_create.")
        .put("arguments", "JSON object matching the selected tool arguments_schema. Omit or null means empty object.")
        .put("unknown_arguments", "rejected")
        .put("ssh_credentials_in_arguments", "rejected")
        .put("ftp_credentials_in_arguments", "rejected")

    fun driverPolicyJson(): JSONObject = JSONObject()
        .put("built_in_first", true)
        .put("external_required", false)
        .put("remote_adapter_supported", false)
        .put("model_outputs_action_only", true)
        .put("gui_virtual_screen_required", true)
        .put("gui_current_screen_allowed", false)
        .put("gui_screenshot_per_action", true)
        .put("credential_binding_owner", "orchestrator")

    fun auditEventShapeJson(): JSONObject = JSONObject()
        .put("retained_events_per_session", 200)
        .put(
            "top_level",
            JSONArray(
                listOf(
                    "seq",
                    "at_ms",
                    "tool",
                    "surface",
                    "driver",
                    "ok",
                    "reason",
                    "duration_ms",
                    "action",
                    "observation",
                ),
            ),
        )
        .put(
            "action",
            JSONArray(
                listOf(
                    "tool",
                    "argument_keys",
                    "safe_summary_fields_only",
                ),
            ),
        )
        .put(
            "observation",
            JSONArray(
                listOf(
                    "session",
                    "tty",
                    "gui",
                    "web",
                    "ftp",
                    "artifacts",
                ),
            ),
        )
        .put("credential_values_stored", false)
        .put("artifact_content_stored", false)

    fun webDriverCapabilitiesJson(): JSONObject = JSONObject()
        .put("driver", RawAgentRuntimeDriver.Web.storageValue)
        .put("engine", "android_webview")
        .put("fallback_engine", "okhttp_jsoup")
        .put("rendered_browser", true)
        .put("playwright", false)
        .put("javascript_execution", true)
        .put("dom_after_script", true)
        .put("screenshot", true)
        .put("snapshot_artifact", true)
        .put("session_cookies", true)
        .put("supported_actions", JSONArray(listOf("read", "navigate", "open", "goto", "click", "follow", "reload", "refresh", "submit", "form", "request", "post", "put", "patch", "delete")))
        .put("observation", JSONArray(listOf("url", "title", "text", "links", "forms", "snapshot_uri", "screenshot_uri", "capabilities")))
        .put("upgrade_target", "playwright_when_android_runtime_supports_browser_binaries")

    fun driverTopologyJson(): JSONArray = JSONArray().apply {
        RawAgentRuntimeDriver.entries.forEach { driver ->
            put(
                JSONObject()
                    .put("name", driver.storageValue)
                    .put("display_name", driver.displayName)
                    .put("surface", driver.surface.storageValue)
                    .put("implementation", driver.implementation)
                    .put("responsibility", driver.responsibility)
                    .put("built_in", true)
                    .put("live_observation", true)
                    .put("required_permission", driver.requiredPermission)
                    .apply {
                        if (driver == RawAgentRuntimeDriver.Web) {
                            put("capabilities", webDriverCapabilitiesJson())
                        }
                    },
            )
        }
    }

    fun toolDriversJson(): JSONArray = JSONArray().apply {
        RawAgentRuntimeTool.entries.forEach { tool ->
            put(
                JSONObject()
                    .put("tool", tool.wireName)
                    .put("surface", tool.surface.storageValue)
                    .put("driver", tool.driver.storageValue)
                    .put("live_observation", true),
            )
        }
    }

    fun standardObservation(
        ok: Boolean,
        reason: String,
        sessionId: String,
        tool: String,
        session: JSONObject = JSONObject(),
        tty: JSONObject = JSONObject(),
        gui: JSONObject = JSONObject(),
        web: JSONObject = JSONObject(),
        ftp: JSONObject = JSONObject(),
        artifacts: JSONArray = JSONArray(),
        durationMs: Long = 0L,
    ): JSONObject = JSONObject().apply {
        put("ok", ok)
        put("reason", reason.ifBlank { if (ok) "ok" else "failed" })
        put("session_id", sessionId)
        put("tool", tool)
        put(
            "observation",
            JSONObject()
                .put("session", canonicalSessionObservation(session))
                .put("tty", canonicalTtyObservation(tty))
                .put("gui", canonicalGuiObservation(gui))
                .put("web", canonicalWebObservation(web))
                .put("ftp", canonicalFtpObservation(ftp))
                .put("artifacts", artifacts),
        )
        put("duration_ms", max(0L, durationMs))
    }

    fun normalizeObservationEnvelope(
        raw: JSONObject,
        fallbackSessionId: String,
        fallbackTool: String,
        fallbackDurationMs: Long = 0L,
    ): JSONObject {
        val observation = raw.optJSONObject("observation") ?: JSONObject()
        val ok = raw.opt("ok") as? Boolean ?: false
        val reason = raw.optString("reason").ifBlank { if (ok) "ok" else "failed" }
        val sessionId = raw.optString("session_id")
            .ifBlank { raw.optString("sessionId") }
            .ifBlank { fallbackSessionId }
        val tool = raw.optString("tool").ifBlank { fallbackTool }
        val durationMs = when {
            raw.has("duration_ms") -> raw.optLong("duration_ms")
            raw.has("durationMs") -> raw.optLong("durationMs")
            else -> fallbackDurationMs
        }
        return standardObservation(
            ok = ok,
            reason = reason,
            sessionId = sessionId,
            tool = tool,
            session = observation.optJSONObject("session") ?: raw.optJSONObject("session") ?: JSONObject(),
            tty = observation.optJSONObject("tty") ?: raw.optJSONObject("tty") ?: JSONObject(),
            gui = observation.optJSONObject("gui") ?: raw.optJSONObject("gui") ?: JSONObject(),
            web = observation.optJSONObject("web") ?: raw.optJSONObject("web") ?: JSONObject(),
            ftp = observation.optJSONObject("ftp") ?: raw.optJSONObject("ftp") ?: JSONObject(),
            artifacts = observation.optJSONArray("artifacts") ?: raw.optJSONArray("artifacts") ?: JSONArray(),
            durationMs = durationMs,
        )
    }

    private fun validateField(
        arguments: JSONObject,
        field: RawAgentActionField,
    ): String? {
        val rawValue = arguments.opt(field.name)
        if (rawValue == null || rawValue == JSONObject.NULL) {
            return if (field.required) "${field.name}_required" else null
        }
        return when (field.type) {
            RawAgentFieldType.String -> {
                if (rawValue !is String) "${field.name}_must_be_string"
                else if (field.required && rawValue.trim().isBlank()) "${field.name}_required"
                else if (field.enumValues.isNotEmpty() && rawValue !in field.enumValues) "${field.name}_invalid"
                else null
            }
            RawAgentFieldType.Integer -> {
                val number = rawValue as? Number ?: return "${field.name}_must_be_integer"
                val value = number.toLong()
                val minimum = field.minimum?.toLong()
                val maximum = field.maximum?.toLong()
                when {
                    minimum != null && value < minimum -> "${field.name}_below_minimum"
                    maximum != null && value > maximum -> "${field.name}_above_maximum"
                    else -> null
                }
            }
            RawAgentFieldType.Boolean -> {
                if (rawValue !is Boolean) "${field.name}_must_be_boolean" else null
            }
            RawAgentFieldType.Object -> {
                if (rawValue !is JSONObject) "${field.name}_must_be_object" else null
            }
            RawAgentFieldType.Array -> {
                if (rawValue !is JSONArray) {
                    "${field.name}_must_be_array"
                } else if (field.required && rawValue.length() == 0) {
                    "${field.name}_required"
                } else {
                    validateArrayItems(rawValue, field)
                }
            }
        }
    }

    private fun validateArrayItems(
        array: JSONArray,
        field: RawAgentActionField,
    ): String? {
        for (index in 0 until array.length()) {
            val item = array.opt(index)
            val invalid = when (field.arrayItemType) {
                RawAgentFieldType.String -> item !is String
                RawAgentFieldType.Integer -> item !is Number
                RawAgentFieldType.Boolean -> item !is Boolean
                RawAgentFieldType.Object -> item !is JSONObject
                RawAgentFieldType.Array -> item !is JSONArray
            }
            if (invalid) return "${field.name}_items_must_be_${field.arrayItemType.jsonType()}"
        }
        return null
    }

    private fun canonicalSessionObservation(raw: JSONObject): JSONObject = JSONObject().apply {
        put("session_id", raw.optString("session_id").ifBlank { raw.optString("sessionId") })
        put("label", raw.optString("label"))
        put("status", raw.optString("status"))
        put("surfaces", raw.optJSONArray("surfaces") ?: JSONArray())
        put(
            "created_at_ms",
            when {
                raw.has("created_at_ms") -> raw.opt("created_at_ms")
                raw.has("createdAtMs") -> raw.opt("createdAtMs")
                else -> JSONObject.NULL
            },
        )
        put(
            "stopped_at_ms",
            when {
                raw.has("stopped_at_ms") -> raw.opt("stopped_at_ms")
                raw.has("stoppedAtMs") -> raw.opt("stoppedAtMs")
                else -> JSONObject.NULL
            },
        )
        put("stopped_reason", raw.optString("stopped_reason").ifBlank { raw.optString("stoppedReason") })
        put("reset_count", if (raw.has("reset_count")) raw.optInt("reset_count") else raw.optInt("resetCount", 0))
        put("last_reset_reason", raw.optString("last_reset_reason").ifBlank { raw.optString("lastResetReason") })
        put("artifact_count", if (raw.has("artifact_count")) raw.optInt("artifact_count") else raw.optInt("artifactCount", 0))
        put("audit_count", if (raw.has("audit_count")) raw.optInt("audit_count") else raw.optInt("auditCount", 0))
        put("audit_returned", if (raw.has("audit_returned")) raw.optInt("audit_returned") else raw.optInt("auditReturned", 0))
        put("audit", raw.optJSONArray("audit") ?: JSONArray())
        put("ssh_bound", raw.optBoolean("ssh_bound", raw.optBoolean("sshBound", false)))
        put("ftp_bound", raw.optBoolean("ftp_bound", raw.optBoolean("ftpBound", false)))
        put("web_active", raw.optBoolean("web_active", raw.optBoolean("webActive", false)))
        put("live", raw.optBoolean("live", false))
        put("observed_at_ms", if (raw.has("observed_at_ms")) raw.opt("observed_at_ms") else JSONObject.NULL)
    }

    private fun canonicalTtyObservation(raw: JSONObject): JSONObject = JSONObject().apply {
        put("action", raw.optString("action"))
        put("tty_id", raw.optString("tty_id").ifBlank { raw.optString("ttyId") })
        put("command", raw.optString("command"))
        put("stdout", raw.optString("stdout"))
        put("stderr", raw.optString("stderr"))
        put("cwd", raw.optString("cwd").ifBlank { raw.optString("working_directory") })
        put("running", raw.optBoolean("running", false))
        put("session_active", raw.optBoolean("session_active", raw.optBoolean("sessionActive", false)))
        put("timed_out", raw.optBoolean("timed_out", raw.optBoolean("timedOut", false)))
        put("stdout_truncated", raw.optBoolean("stdout_truncated", raw.optBoolean("stdoutTruncated", false)))
        put("stderr_truncated", raw.optBoolean("stderr_truncated", raw.optBoolean("stderrTruncated", false)))
        put("bytes_written", raw.optLong("bytes_written", raw.optLong("bytesWritten", 0L)))
        put("driver", raw.optString("driver"))
        put("live", raw.optBoolean("live", false))
        put("observed_at_ms", if (raw.has("observed_at_ms")) raw.opt("observed_at_ms") else JSONObject.NULL)
        put(
            "exit_code",
            when {
                raw.has("exit_code") -> raw.opt("exit_code")
                raw.has("exitCode") -> raw.opt("exitCode")
                else -> JSONObject.NULL
            },
        )
    }

    private fun canonicalGuiObservation(raw: JSONObject): JSONObject = JSONObject().apply {
        put("screenshot", raw.optString("screenshot").ifBlank { raw.optString("screenshot_uri") })
        put("active_window", raw.optString("active_window").ifBlank { raw.optString("activeWindow") })
        put("driver", raw.optString("driver"))
        put("display_active", raw.optBoolean("display_active", raw.optBoolean("displayActive", false)))
        put("session_active", raw.optBoolean("session_active", raw.optBoolean("sessionActive", false)))
        put("virtual_screen_required", raw.optBoolean("virtual_screen_required", raw.optBoolean("virtualScreenRequired", false)))
        put("screenshot_after_action", raw.optBoolean("screenshot_after_action", raw.optBoolean("screenshotAfterAction", false)))
        put("live", raw.optBoolean("live", false))
        put("observed_at_ms", if (raw.has("observed_at_ms")) raw.opt("observed_at_ms") else JSONObject.NULL)
        put(
            "screen_size",
            raw.optJSONArray("screen_size")
                ?: raw.optJSONArray("screenSize")
                ?: JSONArray(),
        )
    }

    private fun canonicalWebObservation(raw: JSONObject): JSONObject = JSONObject().apply {
        val capabilities = raw.optJSONObject("capabilities") ?: webDriverCapabilitiesJson()
        put("url", raw.optString("url").ifBlank { raw.optString("final_url") })
        put("request_url", raw.optString("request_url").ifBlank { raw.optString("requestUrl") })
        put("title", raw.optString("title"))
        put("text", raw.optString("text").ifBlank { raw.optString("markdown") })
        put("content_type", raw.optString("content_type").ifBlank { raw.optString("contentType") })
        put("status_code", if (raw.has("status_code")) raw.opt("status_code") else raw.opt("statusCode") ?: JSONObject.NULL)
        put("method", raw.optString("method").ifBlank { raw.optString("request_method") })
        put("action", raw.optString("action"))
        put("truncated", raw.optBoolean("truncated", false))
        put("links", raw.optJSONArray("links") ?: JSONArray())
        put("forms", raw.optJSONArray("forms") ?: JSONArray())
        put("screenshot", raw.optString("screenshot").ifBlank { raw.optString("screenshot_uri") })
        put("snapshot", raw.optString("snapshot").ifBlank { raw.optString("snapshot_uri") })
        put("snapshot_uri", raw.optString("snapshot_uri").ifBlank { raw.optString("snapshot") })
        put("driver", raw.optString("driver").ifBlank { RawAgentRuntimeDriver.Web.storageValue })
        put("engine", raw.optString("engine").ifBlank { capabilities.getString("engine") })
        put("rendered_browser", raw.optBoolean("rendered_browser", capabilities.optBoolean("rendered_browser", false)))
        put("playwright", raw.optBoolean("playwright", false))
        put("javascript_execution", raw.optBoolean("javascript_execution", capabilities.optBoolean("javascript_execution", false)))
        put("dom_after_script", raw.optBoolean("dom_after_script", capabilities.optBoolean("dom_after_script", false)))
        put("capabilities", capabilities)
        put("session_active", raw.optBoolean("session_active", false))
        put("live", raw.optBoolean("live", false))
        put("observed_at_ms", if (raw.has("observed_at_ms")) raw.opt("observed_at_ms") else JSONObject.NULL)
    }

    private fun canonicalFtpObservation(raw: JSONObject): JSONObject = JSONObject().apply {
        put("action", raw.optString("action"))
        put("status", raw.optString("status"))
        put("cwd", raw.optString("cwd"))
        put("path", raw.optString("path"))
        put("destination_path", raw.optString("destination_path"))
        put("local_path", raw.optString("local_path"))
        put("content", raw.optString("content"))
        put("content_truncated", raw.optBoolean("content_truncated", false))
        put("entries", raw.optJSONArray("entries") ?: JSONArray())
        put("truncated", raw.optBoolean("truncated", false))
        put("bytes_written", raw.optLong("bytes_written", 0L))
        put("bytes_uploaded", raw.optLong("bytes_uploaded", 0L))
        put("bytes_downloaded", raw.optLong("bytes_downloaded", 0L))
        put("driver", raw.optString("driver"))
        put("session_active", raw.optBoolean("session_active", false))
        put("live", raw.optBoolean("live", false))
        put("observed_at_ms", if (raw.has("observed_at_ms")) raw.opt("observed_at_ms") else JSONObject.NULL)
    }
}

private val SensitiveSshConnectionKeys = setOf(
    "target",
    "uri",
    "connection",
    "host",
    "hostname",
    "port",
    "user",
    "username",
    "password",
    "private_key",
    "key",
    "private_key_base64",
    "key_base64",
    "private_key_path",
    "identity_file",
    "key_path",
    "passphrase",
    "known_hosts_data",
    "ssh_config_data",
    "jump_target",
    "proxy_jump",
    "jump_host",
    "jump_password",
    "jump_private_key",
    "jump_private_key_base64",
    "jump_private_key_path",
    "jump_passphrase",
)

private fun JSONObject.hasAnySensitiveSshConnectionKey(): Boolean =
    SensitiveSshConnectionKeys.any { has(it) && opt(it) != JSONObject.NULL }

private val SensitiveFtpConnectionKeys = setOf(
    "host",
    "hostname",
    "port",
    "user",
    "username",
    "password",
)

private fun JSONObject.hasAnySensitiveFtpConnectionKey(): Boolean =
    SensitiveFtpConnectionKeys.any { has(it) && opt(it) != JSONObject.NULL }

private fun JSONObject.cleanString(
    primaryKey: String,
    aliasKey: String? = null,
): String {
    val primary = optString(primaryKey).trim()
    if (primary.isNotBlank()) return primary
    return aliasKey?.let { optString(it).trim() }.orEmpty()
}
