package lab.app.data

import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.io.path.pathString
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LabDiagnosticLoggerTest {
    @Test
    fun redactorRemovesSensitiveValuesAndLargeContent() {
        val sanitized = DiagnosticRedactor.sanitizeMap(
            mapOf(
                "apiKey" to "sk-secret-value",
                "authorization" to "Bearer abc123",
                "message" to "failed with Authorization: Bearer token-value and api_key=another-secret",
                "screenshot_base64" to "abcd".repeat(200),
                "nested" to JSONObject().put("password", "hunter2").put("status", "failed"),
            )
        )

        assertEquals("[REDACTED]", sanitized.getString("apiKey"))
        assertEquals("[REDACTED]", sanitized.getString("authorization"))
        assertFalse(sanitized.toString().contains("sk-secret-value"))
        assertFalse(sanitized.toString().contains("token-value"))
        assertFalse(sanitized.toString().contains("another-secret"))
        assertFalse(sanitized.toString().contains("hunter2"))
        assertTrue(sanitized.getString("screenshot_base64").startsWith("[OMITTED"))
        assertEquals("failed", sanitized.getJSONObject("nested").getString("status"))
    }

    @Test
    fun sanitizedBaseUrlDropsQuerySecrets() {
        val sanitized = DiagnosticRedactor.sanitizedBaseUrl(
            "https://example.com/v1/chat/completions?api_key=secret-token"
        )

        assertEquals("https://example.com/v1/chat/completions", sanitized)
    }

    @Test
    fun clearDiagnosticsDeletesOnlySelectedFiles() {
        val tempDir = File(createTempDirectory(prefix = "lab-diagnostics-test-").pathString)
        try {
            val logger = LabDiagnosticLogger(tempDir)
            logger.event(
                category = "test",
                event = "event_recorded",
                details = mapOf("status" to "ok"),
            )
            logger.recordCrash(
                thread = Thread.currentThread(),
                throwable = IllegalStateException("failed with api_key=secret-token"),
            )

            assertTrue(logger.readEventsText().contains("event_recorded"))
            assertTrue(logger.readLastCrashText().contains("IllegalStateException"))
            assertFalse(logger.readLastCrashText().contains("secret-token"))

            assertTrue(logger.clearLastCrash())
            assertTrue(logger.readLastCrashText().isBlank())
            assertTrue(logger.readEventsText().contains("event_recorded"))

            assertTrue(logger.clearEvents())
            assertTrue(logger.readEventsText().isBlank())
            assertFalse(logger.clearEvents())
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
