package lab.app.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LabAppDesignTest {
    @Test
    fun labAppUsesSingleConversationDesign() {
        val source = File(
            findProjectRoot(),
            "app/src/main/java/lab/app/ui/LabApp.kt",
        ).readText()

        assertTrue(source.contains("ConversationScreen("))
        assertFalse(source.contains("private fun ChatScreen("))
        assertFalse(source.contains("private fun AppDrawer("))
        assertFalse(source.contains("private fun SearchBarStub("))
        assertFalse(source.contains("defaultPreviewMessages"))
    }

    @Test
    fun conversationControlsUseInlinePanelsInsteadOfCoveringPopups() {
        val source = File(
            findProjectRoot(),
            "app/src/main/java/lab/app/ui/ConversationUi.kt",
        ).readText()

        assertTrue(source.contains("ModelSelectorPanel("))
        assertTrue(source.contains("ComposerActionPanel("))
        assertTrue(source.contains("ComposerFollowUpPanel("))
        assertTrue(source.contains("Add context for Agent"))
        assertTrue(source.contains("给智能体添加上下文"))
        assertTrue(source.contains("Chat sends directly; Goal can resume."))
        assertTrue(source.contains("聊天直接发送；目标可恢复。"))
        assertTrue(source.contains("Optional objective"))
        assertTrue(source.contains("可选目标"))
        assertFalse(source.contains("Popup("))
        assertFalse(source.contains("PopupProperties("))
        assertFalse(source.contains("sshComposerPromptTemplate"))
        assertFalse(source.contains("timeComposerPromptTemplate"))
        assertFalse(source.contains("Ask with selected tools"))
        assertFalse(source.contains("使用所选工具提问"))
    }

    @Test
    fun modelGoalInterfaceUsesCodexStandardToolsOnly() {
        val source = File(
            findProjectRoot(),
            "app/src/main/java/lab/app/data/LabAgent.kt",
        ).readText()

        assertTrue(source.contains("name = \"get_goal\""))
        assertTrue(source.contains("name = \"create_goal\""))
        assertTrue(source.contains("name = \"update_goal\""))
        assertFalse(source.contains("lab_goal_manage"))
        assertFalse(source.contains("buildAgentGoalToolDefinition"))
        assertFalse(source.contains("executeAgentGoalManage"))
    }

    @Test
    fun conversationScreenNoLongerAcceptsManualToolSelections() {
        val source = File(
            findProjectRoot(),
            "app/src/main/java/lab/app/ui/ConversationUi.kt",
        ).readText()
        val signature = source.substringAfter("fun ConversationScreen(")
            .substringBefore(") {")

        assertFalse(signature.contains("availableSkills"))
        assertFalse(signature.contains("availableMcpServers"))
        assertFalse(signature.contains("selectedSkillIds"))
        assertFalse(signature.contains("selectedMcpServerIds"))
        assertFalse(signature.contains("onSetSkillSelected"))
        assertFalse(signature.contains("onSetMcpServerSelected"))
    }

    @Test
    fun quickActionsExposeOnlyGoalChoice() {
        val source = File(
            findProjectRoot(),
            "app/src/main/java/lab/app/ui/ConversationUi.kt",
        ).readText()
        val quickDock = source.substringAfter("private fun ComposerQuickActionDock(")
            .substringBefore("@Composable\nprivate fun ComposerQuickActionChip")

        assertTrue(quickDock.contains("label = if (isChinese) \"目标\" else \"Goal\""))
        assertFalse(quickDock.contains("label = \"Agent\""))
        assertFalse(quickDock.contains("onPickImages"))
        assertFalse(quickDock.contains("onPickFiles"))
        assertFalse(quickDock.contains("onSsh"))
        assertFalse(quickDock.contains("onTime"))
        assertFalse(quickDock.contains("onToggleAgentMode"))
    }

    @Test
    fun termuxNoticeUsesCompactPermissionCopy() {
        val source = File(
            findProjectRoot(),
            "app/src/main/java/lab/app/ui/ConversationMessages.kt",
        ).readText()

        assertTrue(source.contains("\"授权命令\""))
        assertTrue(source.contains("\"本地命令需要 Termux。\""))
        assertTrue(source.contains("\"复制命令\""))
        assertTrue(source.contains("\"Allow Lab to run Termux commands.\""))
        assertFalse(source.contains("Open Termux and keep it running in the background"))
        assertFalse(source.contains("Run commands in Termux environment"))
        assertFalse(source.contains("Lab 使用 Termux 在设备上运行 shell 命令。"))
        assertFalse(source.contains("打开 Termux，粘贴 Lab 配置命令，然后返回刷新状态。"))
    }

    @Test
    fun setupCopyUsesPureCompactLanguage() {
        val root = findProjectRoot()
        val stringsSource = File(root, "app/src/main/java/lab/app/ui/LabStrings.kt").readText()
        val onboardingSource = File(root, "app/src/main/java/lab/app/ui/OnboardingScreen.kt").readText()
        val settingsSource = File(root, "app/src/main/java/lab/app/ui/SettingsScreen.kt").readText()
        val conversationSource = File(root, "app/src/main/java/lab/app/ui/ConversationUi.kt").readText()
        val sessionSource = File(root, "app/src/main/java/lab/app/data/SessionExecutionManager.kt").readText()
        val agentSource = File(root, "app/src/main/java/lab/app/data/LabAgent.kt").readText()
        val runtimeSource = File(root, "app/src/main/java/lab/app/data/RawAgentRuntime.kt").readText()
        val viewModelSource = File(root, "app/src/main/java/lab/app/ui/LabViewModel.kt").readText()

        assertTrue(stringsSource.contains("agentMode = \"图形控制\""))
        assertTrue(stringsSource.contains("agentMode = \"GUI Control\""))
        assertTrue(stringsSource.contains("agentSkills = \"技能\""))
        assertTrue(stringsSource.contains("agentSkills = \"Skills\""))
        assertTrue(stringsSource.contains("developerSettings = \"诊断\""))
        assertTrue(stringsSource.contains("developerSettings = \"Diagnostics\""))
        assertTrue(stringsSource.contains("workspaceModeDescription = \"选择共享或独立工作区。\""))
        assertTrue(settingsSource.contains("title = tr(strings, \"Shared workspace\", \"共享工作区\")"))
        assertTrue(settingsSource.contains("title = tr(strings, \"Session workspace\", \"独立工作区\")"))
        assertTrue(settingsSource.contains("title = tr(strings, \"Runtime\", \"运行时\")"))
        assertTrue(settingsSource.contains("统一动作、会话、观察"))
        assertTrue(settingsSource.contains("Logs, import, replay."))
        assertTrue(settingsSource.contains("日志、导入、重播。"))
        assertTrue(settingsSource.contains("图形、网页、终端内置运行。"))
        assertTrue(settingsSource.contains("会话、观察、图形、网页、终端闭环。"))
        assertTrue(settingsSource.contains("输入、终端、浏览器、产物、停止、重置。"))
        assertTrue(settingsSource.contains("统一动作、观察、会话、审计、产物。"))
        assertTrue(settingsSource.contains("网页读取和导航由内置 WebView 执行"))
        assertTrue(settingsSource.contains("title = tr(strings, \"Action\", \"动作\")"))
        assertTrue(settingsSource.contains("title = tr(strings, \"Observation\", \"观察\")"))
        assertTrue(settingsSource.contains("title = tr(strings, \"Audit\", \"审计\")"))
        assertTrue(settingsSource.contains("Used for Skills and MCP naming."))
        assertTrue(settingsSource.contains("用于技能和 MCP 命名。"))
        assertTrue(settingsSource.contains("Keep only the skills Lab should use."))
        assertTrue(settingsSource.contains("仅保留 Lab 可用的技能。"))
        assertTrue(settingsSource.contains("Import skills from folder, zip, or URL."))
        assertTrue(settingsSource.contains("从文件夹、压缩包或地址导入技能。"))
        assertTrue(settingsSource.contains("GitHub and zip links are supported."))
        assertTrue(settingsSource.contains("title = tr(strings, \"Root setup\", \"根配置\")"))
        assertTrue(settingsSource.contains("Termux 命令可用，根配置可选。"))
        assertTrue(settingsSource.contains("使用提权命令行输入。"))
        assertTrue(onboardingSource.contains("GUI Control needs Root or Shizuku."))
        assertTrue(onboardingSource.contains("图形控制需要根权限或 Shizuku。"))
        assertTrue(onboardingSource.contains("Search is optional."))
        assertTrue(onboardingSource.contains("搜索可选。"))
        assertTrue(onboardingSource.contains("\"授予本机访问权限，让工具可在设备上运行。\""))
        assertTrue(conversationSource.contains("text = strings.virtualDisplayPreview"))
        assertTrue(sessionSource.contains("GUI Control needs authorization. Enable it in Settings > GUI Control first."))
        assertTrue(agentSource.contains(".put(\"active_window\", \"GUI Control display\")"))
        assertTrue(runtimeSource.contains("GUI Control display with privileged input and screenshot capture"))
        assertTrue(viewModelSource.contains("uiText(\"Root setup completed.\", \"根配置已完成。\")"))
        assertTrue(settingsSource.contains("\"根权限图形控制\""))
        assertTrue(onboardingSource.contains("label = tr(strings, \"Root\", \"根权限\")"))
        assertFalse(onboardingSource.contains("Great. Now let’s give Lab access"))
        assertFalse(settingsSource.contains("Root environment control"))
        assertFalse(settingsSource.contains("GUI" + " control"))
        assertFalse(onboardingSource.contains("GUI" + " control"))
        assertFalse(settingsSource.contains("\"单一工作区\", \"单一 Workspace\""))
        assertFalse(settingsSource.contains("\"独立工作区\", \"独立 Workspace\""))
        assertFalse(stringsSource.contains("Environment" + " Control"))
        assertFalse(conversationSource.contains("环境控制" + "启动后会显示虚拟屏幕预览。"))
        assertFalse(settingsSource.contains("Root" + " 图形控制"))
        assertFalse(settingsSource.contains("Root" + " 自动配置"))
        assertFalse(settingsSource.contains("Root automatic" + " setup"))
        assertFalse(settingsSource.contains("根权限" + "自动配置"))
        assertFalse(onboardingSource.contains("根权限可" + "自动完成"))
        assertFalse(onboardingSource.contains("如果你" + "之后想"))
        assertFalse(onboardingSource.contains("这是" + "可选项"))
        assertFalse(onboardingSource.contains("Root" + " 配置"))
        assertFalse(onboardingSource.contains("Root" + " 访问"))
        assertFalse(settingsSource.contains("GUI、" + "WEB、TTY"))
        assertFalse(settingsSource.contains("统一 " + "action"))
        assertFalse(settingsSource.contains("action、" + "observation"))
        assertFalse(settingsSource.contains("PTY、" + "浏览器动作"))
        assertFalse(settingsSource.contains("web_read" + " 和导航"))
        assertFalse(settingsSource.contains("使用应用内 SSH" + " exec"))
        assertFalse(stringsSource.contains("Agent" + " Skills"))
        assertFalse(settingsSource.contains("代理" + "技能"))
        assertFalse(settingsSource.contains("direct" + " zip links"))
        assertFalse(sessionSource.contains("Agent" + " Mode needs authorization"))
        assertFalse(agentSource.contains("Agent" + " Mode virtual display"))
        assertFalse(runtimeSource.contains("Agent" + " Mode virtual display"))
        assertFalse(viewModelSource.contains("emitTransientMessage(\""))
    }

    @Test
    fun personalizationDoesNotExposeProviderZeroKnowledge() {
        val root = findProjectRoot()
        val settingsSource = File(root, "app/src/main/java/lab/app/ui/SettingsScreen.kt").readText()
        val settingsModelSource = File(root, "app/src/main/java/lab/app/data/AppSettings.kt").readText()
        val agentSource = File(root, "app/src/main/java/lab/app/data/LabAgent.kt").readText()
        val oldEnglishLabel = listOf("Provider", "zero-knowledge").joinToString(" ")
        val oldChineseLabel = "提供方" + "零知识"
        val oldFlagName = "protectCustomInstructions" + "FromProviders"

        assertTrue(agentSource.contains("fun systemInstructionsForProvider(settings: AppSettings): String = settings.systemPrompt"))
        assertFalse(settingsSource.contains(oldEnglishLabel))
        assertFalse(settingsSource.contains(oldChineseLabel))
        assertFalse(settingsSource.contains(oldFlagName))
        assertFalse(settingsModelSource.contains(oldFlagName))
    }

    @Test
    fun settingsExposeRawRuntimeAsStandardDrivenPage() {
        val root = findProjectRoot()
        val settingsSource = File(root, "app/src/main/java/lab/app/ui/SettingsScreen.kt").readText()
        val runtimeSource = File(root, "app/src/main/java/lab/app/data/RawAgentRuntime.kt").readText()
        val agentSource = File(root, "app/src/main/java/lab/app/data/LabAgent.kt").readText()
        val manifestSource = File(root, "app/src/main/AndroidManifest.xml").readText()

        assertTrue(settingsSource.contains("SettingsPage.Runtime"))
        assertTrue(settingsSource.contains("RawAgentRuntimeSettingsPage("))
        assertTrue(settingsSource.contains("RawAgentRuntimeStandard.phaseOneTools"))
        assertTrue(settingsSource.contains("RuntimeWorkflowSection("))
        assertTrue(settingsSource.contains("audit_event_shape"))
        assertTrue(settingsSource.contains("runtime_action_function_strict"))
        assertTrue(settingsSource.contains("runtime_action_arguments_schema"))
        assertTrue(runtimeSource.contains("runtimeActionToolDefinition"))
        assertTrue(runtimeSource.contains("standardObservation"))
        assertTrue(runtimeSource.contains("auditEventShapeJson"))
        assertTrue(runtimeSource.contains("\"runtime_action\""))
        assertTrue(runtimeSource.contains("\"tool_selected_object\""))
        assertTrue(runtimeSource.contains("built_in_agent_display"))
        assertTrue(runtimeSource.contains("live_observation"))
        assertTrue(agentSource.contains("RawAgentRuntimeStandard.runtimeActionToolDefinition()"))
        assertTrue(agentSource.contains("\"runtime_action\" -> executeRuntimeAction"))
        assertTrue(agentSource.contains("runtimeSshBindings"))
        assertTrue(agentSource.contains("executeRuntimeSshExec"))
        assertFalse(agentSource.contains("ssh_session_not_bound"))
        assertTrue(manifestSource.contains(".runtime.LabAccessibilityService"))
        assertTrue(manifestSource.contains("android.permission.BIND_ACCESSIBILITY_SERVICE"))
        assertFalse(settingsSource.contains("\"gui_click\""))
        assertFalse(settingsSource.contains("\"ssh_exec\""))
    }

    private fun findProjectRoot(): File {
        var current = File(System.getProperty("user.dir").orEmpty()).canonicalFile
        repeat(8) {
            if (File(current, "settings.gradle.kts").isFile && File(current, "app").isDirectory) {
                return current
            }
            current = current.parentFile ?: current
        }
        error("Project root not found from ${System.getProperty("user.dir")}")
    }
}
