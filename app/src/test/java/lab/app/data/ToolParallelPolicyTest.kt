package lab.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolParallelPolicyTest {
    @Test
    fun readOnlyLocalToolsCanRunInParallel() {
        assertTrue(canRunToolCallInParallel("read", "{}"))
        assertTrue(canRunToolCallInParallel("grep", "{}"))
        assertTrue(canRunToolCallInParallel("find", "{}"))
        assertTrue(canRunToolCallInParallel("ls", "{}"))
        assertTrue(canRunToolCallInParallel("fetch_web_url", "{}"))
        assertTrue(canRunToolCallInParallel("tavily_search", "{}"))
        assertTrue(canRunToolCallInParallel("get_time", "{}"))
        assertTrue(canRunToolCallInParallel("analyze_image", "{}"))
    }

    @Test
    fun mutatingLocalToolsAreSequentialOnly() {
        assertFalse(canRunToolCallInParallel("edit", "{}"))
        assertFalse(canRunToolCallInParallel("write", "{}"))
        assertFalse(canRunToolCallInParallel("bash", "{}"))
        assertFalse(canRunToolCallInParallel("kill_bash", "{}"))
        assertFalse(canRunToolCallInParallel("mcp_call_tool", "{}"))
        assertFalse(canRunToolCallInParallel("unknown_tool", "{}"))
    }

    @Test
    fun sshParallelSafetyUsesAction() {
        assertTrue(canRunToolCallInParallel("ssh", """{"action":"check"}"""))
        assertTrue(canRunToolCallInParallel("ssh", """{"action":"read_file"}"""))
        assertTrue(canRunToolCallInParallel("ssh", """{"action":"list"}"""))

        assertFalse(canRunToolCallInParallel("ssh", """{"action":"exec"}"""))
        assertFalse(canRunToolCallInParallel("ssh", """{"action":"write_file"}"""))
        assertFalse(canRunToolCallInParallel("ssh", """{"action":"mkdir"}"""))
        assertFalse(canRunToolCallInParallel("ssh", """{"action":"delete"}"""))
    }

    @Test
    fun managementToolParallelSafetyUsesAction() {
        assertTrue(canRunToolCallInParallel("lab_config_get", "{}"))
        assertTrue(canRunToolCallInParallel("lab_skill_manage", """{"action":"list"}"""))
        assertTrue(canRunToolCallInParallel("lab_mcp_manage", """{"action":"list"}"""))
        assertTrue(canRunToolCallInParallel("lab_termux_manage", """{"action":"inspect_setup"}"""))
        assertTrue(canRunToolCallInParallel("lab_agent_mode_manage", """{"action":"inspect_authorization"}"""))
        assertTrue(canRunToolCallInParallel("lab_scheduled_task_manage", """{"action":"list"}"""))
        assertTrue(canRunToolCallInParallel("lab_diagnostics_manage", """{"action":"read_diagnostics"}"""))
        assertTrue(canRunToolCallInParallel("lab_developer_manage", """{"action":"read_diagnostics"}"""))

        assertFalse(canRunToolCallInParallel("lab_config_set", "{}"))
        assertFalse(canRunToolCallInParallel("lab_skill_manage", """{"action":"install_remote"}"""))
        assertFalse(canRunToolCallInParallel("lab_mcp_manage", """{"action":"upsert_stdio"}"""))
        assertFalse(canRunToolCallInParallel("lab_termux_manage", """{"action":"configure_root_access"}"""))
        assertFalse(canRunToolCallInParallel("lab_agent_mode_manage", """{"action":"set_authorization"}"""))
        assertFalse(canRunToolCallInParallel("lab_scheduled_task_manage", """{"action":"create"}"""))
        assertFalse(canRunToolCallInParallel("lab_diagnostics_manage", """{"action":"clear_diagnostics"}"""))
        assertFalse(canRunToolCallInParallel("update_goal", "{}"))
    }

    @Test
    fun safetyLabelShowsActionForSequentialOnlyTools() {
        assertEquals("parallel_safe", toolParallelSafetyLabel("ssh", """{"action":"list"}"""))
        assertEquals("sequential_only:delete", toolParallelSafetyLabel("ssh", """{"action":"delete"}"""))
        assertEquals("sequential_only", toolParallelSafetyLabel("edit", "{}"))
    }
}
