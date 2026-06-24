package lab.app.data

import lab.app.ui.ChatMessage
import lab.app.ui.syncActiveBranches

internal class QueuedTurnRequestBuilder(
    private val chatStateStore: ChatStateStore,
) {
    fun build(
        sessionId: String,
        queuedInput: ChatMessage,
        baseSettings: AppSettings,
        providerConfigs: List<LlmProviderConfig>,
    ): SessionTurnRequest? {
        var selection = QueuedTurnSelection()

        chatStateStore.update { persisted ->
            val sessionIndex = persisted.sessions.indexOfFirst { it.id == sessionId }
            if (sessionIndex < 0) return@update persisted

            val updatedSessions = persisted.sessions.toMutableList()
            val session = updatedSessions.removeAt(sessionIndex)
            val updatedSession = session.withDerivedMessages(
                syncActiveBranches(session.messages + queuedInput)
            ).withRetainedGoalForTurn()
            selection = QueuedTurnSelection(
                requestMessages = updatedSession.messages,
                selectedSkillIds = updatedSession.selectedSkillIds,
                activeSkills = updatedSession.activeSkills,
                activeMcpServerIds = updatedSession.activeMcpServerIds,
                agentModeEnabled = updatedSession.agentModeEnabled,
                agentGoal = updatedSession.agentGoal,
                selectedModelKey = updatedSession.selectedModelKey,
            )
            updatedSessions.add(0, updatedSession)
            persisted.copy(sessions = updatedSessions)
        }

        if (selection.requestMessages.isEmpty()) return null

        return SessionTurnRequest(
            sessionId = sessionId,
            settings = resolveModelSettings(
                baseSettings = baseSettings,
                providerConfigs = providerConfigs,
                preferredModelKey = selection.selectedModelKey,
                fallbackModelKey = resolveDefaultChatModelKey(baseSettings, providerConfigs),
            ),
            requestMessages = selection.requestMessages,
            selectedSkillIds = selection.selectedSkillIds,
            activeSkills = selection.activeSkills,
            activeMcpServerIds = selection.activeMcpServerIds,
            agentModeEnabled = selection.agentModeEnabled,
            agentGoal = selection.agentGoal,
            providerConfigs = providerConfigs,
        )
    }

    private data class QueuedTurnSelection(
        val requestMessages: List<ChatMessage> = emptyList(),
        val selectedSkillIds: List<String> = emptyList(),
        val activeSkills: List<ActiveSkillContext> = emptyList(),
        val activeMcpServerIds: List<String> = emptyList(),
        val agentModeEnabled: Boolean = false,
        val agentGoal: AgentGoal? = null,
        val selectedModelKey: String = "",
    )
}
