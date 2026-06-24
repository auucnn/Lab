package lab.app.ui

import lab.app.data.AgentGoal
import lab.app.data.AgentGoalStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ConversationDrawerTest {
    @Test
    fun drawerGoalPillShowsAutoResumeActiveGoal() {
        val ui = drawerGoalPillUi(
            session = ChatSession(
                id = "s1",
                title = "Ship",
                preview = "",
                messages = emptyList(),
                agentGoal = AgentGoal(objective = "Ship"),
                agentGoalAutoResumeEnabled = true,
            ),
            isChinese = true,
        )

        assertEquals(DrawerGoalPillUi("目标自恢复", DrawerGoalTone.Active), ui)
    }

    @Test
    fun drawerGoalPillMapsTerminalAndLimitedStates() {
        val delivered = drawerGoalPillUi(
            session = ChatSession(
                id = "s2",
                title = "Done",
                preview = "",
                messages = emptyList(),
                agentGoal = AgentGoal(
                    objective = "Done",
                    status = AgentGoalStatus.Complete,
                ),
            ),
            isChinese = false,
        )
        val limited = drawerGoalPillUi(
            session = ChatSession(
                id = "s3",
                title = "Limited",
                preview = "",
                messages = emptyList(),
                agentGoal = AgentGoal(
                    objective = "Limited",
                    status = AgentGoalStatus.BudgetLimited,
                ),
            ),
            isChinese = true,
        )

        assertEquals(DrawerGoalPillUi("Delivered", DrawerGoalTone.Complete), delivered)
        assertEquals(DrawerGoalPillUi("目标受限", DrawerGoalTone.Limited), limited)
    }

    @Test
    fun drawerGoalPillIsHiddenWithoutGoal() {
        assertNull(
            drawerGoalPillUi(
                session = ChatSession(
                    id = "s4",
                    title = "Chat",
                    preview = "",
                    messages = emptyList(),
                ),
                isChinese = false,
            )
        )
    }
}
