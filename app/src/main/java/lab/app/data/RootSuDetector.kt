package lab.app.data

import java.io.File
import java.util.concurrent.TimeUnit

private val DefaultRootSuPaths = listOf(
    "/system/bin/su",
    "/system/xbin/su",
    "/sbin/su",
    "/su/bin/su",
    "/debug_ramdisk/su",
    "/data/adb/ksu/bin/su",
    "/data/adb/ap/bin/su",
    "/magisk/.core/bin/su",
)

internal data class RootSuCommandResult(
    val exitCode: Int,
    val stdout: String = "",
    val stderr: String = "",
    val timedOut: Boolean = false,
    val launchError: String = "",
) {
    fun combinedOutput(): String = listOf(stdout, stderr, launchError)
        .map(String::trim)
        .filter(String::isNotBlank)
        .joinToString("\n")
}

internal data class RootSuPathResult(
    val path: String = "",
    val available: Boolean = false,
    val authorized: Boolean = false,
    val permissionPending: Boolean = false,
    val detail: String = "",
    val checkedPaths: List<String> = emptyList(),
) {
    val isMissing: Boolean
        get() = !available || path.isBlank()
}

internal fun findRootSuPath(
    timeoutMillis: Long,
): RootSuPathResult =
    detectRootSuPath(
        commonPaths = DefaultRootSuPaths,
        pathCanExecute = { path -> File(path).let { it.exists() && it.canExecute() } },
        commandSuPath = {
            runRootSuProcess(
                command = listOf("sh", "-c", "command -v su 2>/dev/null || true"),
                timeoutMillis = timeoutMillis,
            ).stdout.lineSequence().firstOrNull()?.trim().orEmpty()
        },
        runProcess = ::runRootSuProcess,
        timeoutMillis = timeoutMillis,
    )

internal fun detectRootSuPath(
    commonPaths: List<String>,
    pathCanExecute: (String) -> Boolean,
    commandSuPath: () -> String,
    runProcess: (List<String>, Long) -> RootSuCommandResult,
    timeoutMillis: Long,
): RootSuPathResult {
    val candidates = buildList {
        commonPaths
            .map(String::trim)
            .filter(String::isNotBlank)
            .filter(pathCanExecute)
            .forEach(::add)
        commandSuPath().trim().takeIf(String::isNotBlank)?.let(::add)
    }.distinct()

    if (candidates.isEmpty()) {
        return RootSuPathResult(
            detail = "No su binary was detected on this device.",
            checkedPaths = emptyList(),
        )
    }

    var lastFailureDetail = ""
    for (candidate in candidates) {
        val probe = runProcess(listOf(candidate, "-c", "true"), timeoutMillis)
        val detail = probe.combinedOutput()
        when {
            probe.exitCode == 0 -> return RootSuPathResult(
                path = candidate,
                available = true,
                authorized = true,
                detail = "Root authorization is granted.",
                checkedPaths = candidates,
            )

            probe.timedOut -> return RootSuPathResult(
                path = candidate,
                available = true,
                permissionPending = true,
                detail = "Root authorization timed out. Grant su to Lab, then refresh this status.",
                checkedPaths = candidates,
            )

            probe.launchError.isNotBlank() -> {
                lastFailureDetail = "su at $candidate could not be started: ${probe.launchError}"
            }

            looksLikeMissingSuWrapper(detail) -> {
                lastFailureDetail = detail.ifBlank { "su at $candidate did not find a real root binary." }
            }

            else -> return RootSuPathResult(
                path = candidate,
                available = true,
                authorized = false,
                detail = detail.ifBlank {
                    "su at $candidate started but did not grant root. Grant su to Lab, then refresh this status."
                },
                checkedPaths = candidates,
            )
        }
    }

    return RootSuPathResult(
        available = false,
        detail = lastFailureDetail.ifBlank { "No working su binary was detected on this device." },
        checkedPaths = candidates,
    )
}

private fun runRootSuProcess(
    command: List<String>,
    timeoutMillis: Long,
): RootSuCommandResult {
    val process = runCatching {
        ProcessBuilder(command).start()
    }.getOrElse { throwable ->
        return RootSuCommandResult(
            exitCode = -1,
            launchError = throwable.message.orEmpty(),
        )
    }

    val finished = process.waitFor(timeoutMillis, TimeUnit.MILLISECONDS)
    if (!finished) {
        runCatching { process.destroy() }
        if (!process.waitFor(400, TimeUnit.MILLISECONDS)) {
            runCatching { process.destroyForcibly() }
            process.waitFor(400, TimeUnit.MILLISECONDS)
        }
    }

    val stdout = runCatching {
        process.inputStream.bufferedReader().readText()
    }.getOrDefault("")
    val stderr = runCatching {
        process.errorStream.bufferedReader().readText()
    }.getOrDefault("")
    return RootSuCommandResult(
        exitCode = if (finished) process.exitValue() else -1,
        stdout = stdout,
        stderr = stderr,
        timedOut = !finished,
    )
}

private fun looksLikeMissingSuWrapper(value: String): Boolean {
    val normalized = value.lowercase()
    return "no su program found" in normalized ||
        "does not supply tools for rooting" in normalized ||
        "not found on this device" in normalized
}
