package lab.app.data

import java.util.Locale
import org.json.JSONObject

internal enum class ToolParallelSafety {
    ParallelSafe,
    SequentialOnly,
}

internal fun toolParallelSafety(
    toolName: String,
    argumentsJson: String = "{}",
): ToolParallelSafety = if (canRunToolCallInParallel(toolName, argumentsJson)) {
    ToolParallelSafety.ParallelSafe
} else {
    ToolParallelSafety.SequentialOnly
}

internal fun canRunToolCallInParallel(
    toolName: String,
    argumentsJson: String = "{}",
): Boolean = when (toolName.trim()) {
    "read",
    "grep",
    "find",
    "ls",
    "fetch_bash_output",
    "get_time",
    "sleep",
    "analyze_image",
    "fetch_web_url",
    "tavily_search",
    "read_skill_resource",
    "lab_config_get",
    "mcp_list_tools",
    "mcp_list_resources",
    "mcp_read_resource",
    "mcp_list_prompts",
    "mcp_get_prompt" -> true

    "ssh" -> toolAction(argumentsJson) in setOf("check", "read_file", "list")
    "ftp" -> toolAction(argumentsJson) in setOf("check", "read_file", "list")
    "lab_skill_manage" -> toolAction(argumentsJson) == "list"
    "lab_mcp_manage" -> toolAction(argumentsJson) == "list"
    "lab_termux_manage" -> toolAction(argumentsJson) in setOf("inspect_setup", "inspect_root_setup")
    "lab_agent_mode_manage" -> toolAction(argumentsJson) == "inspect_authorization"
    "lab_scheduled_task_manage" -> toolAction(argumentsJson) == "list"
    "lab_diagnostics_manage",
    "lab_developer_manage" -> toolAction(argumentsJson) in setOf("", "read_diagnostics")

    else -> false
}

internal fun toolParallelSafetyLabel(
    toolName: String,
    argumentsJson: String = "{}",
): String = if (canRunToolCallInParallel(toolName, argumentsJson)) {
    "parallel_safe"
} else {
    val action = toolAction(argumentsJson)
    if (action.isBlank()) "sequential_only" else "sequential_only:$action"
}

private fun toolAction(argumentsJson: String): String = runCatching {
    JSONObject(argumentsJson).optString("action").trim().lowercase(Locale.US)
}.getOrDefault("")
