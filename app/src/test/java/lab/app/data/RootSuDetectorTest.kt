package lab.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RootSuDetectorTest {
    @Test
    fun statOnlySystemSuIsNotTreatedAsAvailableWhenLaunchFails() {
        val result = detectRootSuPath(
            commonPaths = listOf("/system/bin/su"),
            pathCanExecute = { path -> path == "/system/bin/su" },
            commandSuPath = { "/data/data/com.termux/files/usr/bin/su" },
            runProcess = { command, _ ->
                when (command.first()) {
                    "/system/bin/su" -> RootSuCommandResult(
                        exitCode = -1,
                        launchError = "Cannot run program \"/system/bin/su\": error=2, No such file or directory",
                    )
                    "/data/data/com.termux/files/usr/bin/su" -> RootSuCommandResult(
                        exitCode = 1,
                        stdout = "No su program found on this device. Termux",
                    )
                    else -> RootSuCommandResult(exitCode = 127)
                }
            },
            timeoutMillis = 1500,
        )

        assertFalse(result.available)
        assertTrue(result.isMissing)
        assertEquals("", result.path)
        assertTrue(result.detail.contains("No su program found"))
    }

    @Test
    fun launchableDeniedSuIsAvailableButNotAuthorized() {
        val result = detectRootSuPath(
            commonPaths = listOf("/system/bin/su"),
            pathCanExecute = { true },
            commandSuPath = { "" },
            runProcess = { _, _ ->
                RootSuCommandResult(
                    exitCode = 1,
                    stderr = "su: permission denied",
                )
            },
            timeoutMillis = 1500,
        )

        assertTrue(result.available)
        assertFalse(result.authorized)
        assertFalse(result.permissionPending)
        assertEquals("/system/bin/su", result.path)
        assertTrue(result.detail.contains("permission denied"))
    }

    @Test
    fun timedOutSuIsReportedAsPendingAuthorization() {
        val result = detectRootSuPath(
            commonPaths = listOf("/system/bin/su"),
            pathCanExecute = { true },
            commandSuPath = { "" },
            runProcess = { _, _ ->
                RootSuCommandResult(
                    exitCode = -1,
                    timedOut = true,
                )
            },
            timeoutMillis = 1500,
        )

        assertTrue(result.available)
        assertFalse(result.authorized)
        assertTrue(result.permissionPending)
        assertEquals("/system/bin/su", result.path)
    }

    @Test
    fun inspectStatePreservesPendingAndDeniedRootAuthorization() {
        val pending = rootSetupInspectStateFromSuProbe(
            RootSuPathResult(
                path = "/system/bin/su",
                available = true,
                authorized = false,
                permissionPending = true,
                detail = "Root authorization timed out.",
            ),
            nowMillis = 123L,
        )
        val denied = rootSetupInspectStateFromSuProbe(
            RootSuPathResult(
                path = "/system/bin/su",
                available = true,
                authorized = false,
                detail = "su: permission denied",
            ),
            nowMillis = 456L,
        )

        assertEquals(RootSetupIssue.PermissionPending, pending.issue)
        assertTrue(pending.rootAvailable)
        assertTrue(pending.isPermissionPending)
        assertEquals("/system/bin/su", pending.suPath)
        assertEquals(123L, pending.lastUpdatedMillis)
        assertEquals(RootSetupIssue.PermissionDenied, denied.issue)
        assertTrue(denied.rootAvailable)
        assertFalse(denied.isPermissionPending)
        assertEquals("su: permission denied", denied.detail)
        assertEquals(456L, denied.lastUpdatedMillis)
    }

    @Test
    fun authorizedSuReturnsReadyPath() {
        val result = detectRootSuPath(
            commonPaths = listOf("/debug_ramdisk/su"),
            pathCanExecute = { true },
            commandSuPath = { "" },
            runProcess = { _, _ -> RootSuCommandResult(exitCode = 0) },
            timeoutMillis = 1500,
        )

        assertTrue(result.available)
        assertTrue(result.authorized)
        assertEquals("/debug_ramdisk/su", result.path)
    }
}
