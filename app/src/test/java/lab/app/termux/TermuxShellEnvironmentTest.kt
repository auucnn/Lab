package lab.app.termux

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TermuxShellEnvironmentTest {
    @Test
    fun dispatchEnvironmentIncludesTermuxAndCommonUserPathsWithoutStartupCapture() {
        val script = StringBuilder().also { builder ->
            appendTermuxShellEnvironment(
                builder = builder,
                includeShellStartupPath = false,
            )
        }.toString()

        assertTrue(script.contains("export PREFIX='${TermuxContract.PrefixDirectory}'"))
        assertTrue(script.contains("\$PREFIX/bin"))
        assertTrue(script.contains("\$HOME/.local/bin"))
        assertTrue(script.contains("\$HOME/.cargo/bin"))
        assertFalse(script.contains("lab_capture_shell_path"))
    }

    @Test
    fun managedRunnerEnvironmentCapturesLoginAndInteractiveShellPath() {
        val script = StringBuilder().also { builder ->
            appendTermuxShellEnvironment(
                builder = builder,
                includeShellStartupPath = true,
            )
        }.toString()

        assertTrue(script.contains("timeout 3 \"\$PREFIX/bin/bash\" \"\$mode\""))
        assertTrue(script.contains("lab_capture_shell_path -lc"))
        assertTrue(script.contains("lab_capture_shell_path -ic"))
    }

    @Test
    fun setupProbeCacheKeepsOnlyFreshReadyState() {
        val cache = TermuxSetupProbeCache(ttlMillis = 5_000L)
        val ready = TermuxSetupState(TermuxSetupIssue.Ready)

        cache.remember(ready, nowMillis = 1_000L)

        assertEquals(ready, cache.fresh(nowMillis = 6_000L))
        assertNull(cache.fresh(nowMillis = 6_001L))

        cache.remember(
            TermuxSetupState(
                issue = TermuxSetupIssue.PermissionMissing,
                detail = "Missing permission",
            ),
            nowMillis = 7_000L,
        )

        assertNull(cache.fresh(nowMillis = 7_001L))
    }
}
