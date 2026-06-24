package lab.app

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class FileProviderPathsTest {
    @Test
    fun fileProviderExposesAgentModePreviewCache() {
        val projectDir = generateSequence(File(System.getProperty("user.dir").orEmpty()).absoluteFile) { file: File -> file.parentFile }
            .first { dir -> File(dir, "src/main/res/xml/file_paths.xml").isFile || File(dir, "app/src/main/res/xml/file_paths.xml").isFile }
        val appDir = if (File(projectDir, "src/main/res/xml/file_paths.xml").isFile) {
            projectDir
        } else {
            File(projectDir, "app")
        }
        val filePathsXml = File(appDir, "src/main/res/xml/file_paths.xml").readText()
        val agentModeController = File(appDir, "src/main/java/lab/app/data/AgentModeController.kt").readText()

        assertTrue(agentModeController.contains("agent-mode"))
        assertTrue(filePathsXml.contains("name=\"agent_mode\""))
        assertTrue(filePathsXml.contains("path=\"agent-mode/\""))
    }
}
