package lab.app.ui

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsScreenMcpTimeoutTest {
    @Test
    fun mcpServerFormShowsTimeoutControls() {
        val source = File("src/main/java/lab/app/ui/SettingsScreen.kt").readText()
        val pageStart = source.indexOf("private fun AddMcpServerPage")
        val pageEnd = source.indexOf("private fun TermuxSettingsPage")
        val pageSource = source.substring(pageStart, pageEnd)

        assertTrue(pageSource.contains("Connect timeout seconds"))
        assertTrue(pageSource.contains("Request timeout seconds"))
        assertTrue(pageSource.contains("McpTimeoutSecondsRangeLabel"))
        assertTrue(pageSource.contains("connectTimeoutSecondsValue.text"))
        assertTrue(pageSource.contains("requestTimeoutSecondsValue.text"))
    }
}
