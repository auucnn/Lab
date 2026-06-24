package lab.app

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class BrandingTest {
    @Test
    fun sourceBrandingUsesLabOnly() {
        val root = findProjectRoot()
        val forbiddenTerms = listOf("A" + "ether", "a" + "ether", "A" + "ETHER")
        val textFiles = root.walkTopDown()
            .onEnter { file -> file.name !in skippedDirectories }
            .filter { file -> file.isFile && file.extension.lowercase() in checkedExtensions }
            .toList()

        val matches = textFiles.flatMap { file ->
            val relativePath = file.relativeTo(root).path
            val text = file.readText()
            forbiddenTerms.mapNotNull { term ->
                if (text.contains(term)) "$relativePath contains $term" else null
            }
        }

        assertTrue(matches.joinToString(separator = "\n"), matches.isEmpty())
    }

    @Test
    fun sourceNamingAvoidsBorrowedUiPrefixes() {
        val root = findProjectRoot()
        val forbiddenTerm = "Chat" + "Gpt"
        val matches = root.walkTopDown()
            .onEnter { file -> file.name !in skippedDirectories }
            .filter { file -> file.isFile && file.extension == "kt" }
            .mapNotNull { file ->
                val relativePath = file.relativeTo(root).path
                if (file.readText().contains(forbiddenTerm)) {
                    "$relativePath contains $forbiddenTerm"
                } else {
                    null
                }
            }
            .toList()

        assertTrue(matches.joinToString(separator = "\n"), matches.isEmpty())
    }

    @Test
    fun pathsUseLabNaming() {
        val root = findProjectRoot()
        val forbiddenFragments = listOf("a" + "ether", "A" + "ether")
        val matches = root.walkTopDown()
            .onEnter { file -> file.name !in skippedDirectories }
            .mapNotNull { file ->
                val relativePath = file.relativeTo(root).path
                forbiddenFragments.firstOrNull { fragment -> relativePath.contains(fragment) }?.let { fragment ->
                    "$relativePath contains $fragment"
                }
            }
            .toList()

        assertTrue(matches.joinToString(separator = "\n"), matches.isEmpty())
    }

    @Test
    fun developerIdentityUsesLabOnly() {
        val root = findProjectRoot()
        val forbiddenTerms = listOf(
            "Zh" + "ou",
            "Sh" + "ilin",
            "zh" + "ousl",
            "Bai" + "mo",
            "bai" + "mo",
            "ko" + "-fi",
            "af" + "dian",
            "103" + "9707054",
            "qun" + ".qq",
        )
        val matches = root.walkTopDown()
            .onEnter { file -> file.name !in skippedDirectories }
            .filter { file -> file.isFile && file.extension.lowercase() in checkedExtensions }
            .flatMap { file ->
                val relativePath = file.relativeTo(root).path
                val text = file.readText()
                forbiddenTerms.mapNotNull { term ->
                    if (text.contains(term, ignoreCase = true)) "$relativePath contains $term" else null
                }
            }
            .toList()

        assertTrue(matches.joinToString(separator = "\n"), matches.isEmpty())
    }

    @Test
    fun applicationIdUsesLabAppNamespace() {
        val root = findProjectRoot()
        val buildFile = File(root, "app/build.gradle.kts").readText()

        assertTrue(buildFile.contains("namespace = \"lab.app\""))
        assertTrue(buildFile.contains("applicationId = \"lab.app\""))
    }

    @Test
    fun visibleDiagnosticsEntryUsesLabNaming() {
        val root = findProjectRoot()
        val stringsFile = File(root, "app/src/main/java/lab/app/ui/LabStrings.kt").readText()
        val settingsFile = File(root, "app/src/main/java/lab/app/ui/SettingsScreen.kt").readText()

        assertTrue(stringsFile.contains("developerSettings = \"Diagnostics\""))
        assertTrue(stringsFile.contains("developerSettings = \"诊断\""))
        assertTrue(!stringsFile.contains("Developer Settings"))
        assertTrue(!stringsFile.contains("开发者设置"))
        assertTrue(settingsFile.contains("Logs, import, replay."))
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

    private companion object {
        val skippedDirectories = setOf(
            ".git",
            ".gradle",
            ".kotlin",
            "build",
            ".idea",
        )
        val checkedExtensions = setOf(
            "aidl",
            "gradle",
            "kt",
            "kts",
            "md",
            "properties",
            "pro",
            "txt",
            "xml",
            "yaml",
            "yml",
        )
    }
}
