package lab.app.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchTest {
    @Test
    fun searchMatchesEveryQueryTokenAcrossTitleSubtitleAndKeywords() {
        assertTrue(
            settingsSearchMatches(
                title = "GUI Control",
                subtitle = "Local screen control",
                keywords = listOf("agent", "ssh", "remote"),
                query = "agent ssh",
            )
        )
        assertTrue(
            settingsSearchMatches(
                title = "模型提供商",
                subtitle = "AnyRouter",
                keywords = listOf("接口", "API", "provider"),
                query = "模型 api",
            )
        )
    }

    @Test
    fun searchRejectsBlankOrMissingTokens() {
        assertFalse(
            settingsSearchMatches(
                title = "Reliability",
                subtitle = "Reconnect",
                keywords = listOf("logs"),
                query = "",
            )
        )
        assertFalse(
            settingsSearchMatches(
                title = "Reliability",
                subtitle = "Reconnect",
                keywords = listOf("logs"),
                query = "reconnect ssh",
            )
        )
    }
}
