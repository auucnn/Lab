package lab.app

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import lab.app.data.SessionExecutionState
import lab.app.ui.ChatSession
import lab.app.ui.compactAgentGoalStatusLabel

private const val ForegroundChannelId = "lab_background_runs"
private const val CompletionChannelId = "lab_completed_runs"
internal const val ForegroundNotificationMinUpdateIntervalMillis = 800L
const val ForegroundNotificationId = 1001
private const val ForegroundNotificationMaxSessions = 3

internal class ForegroundNotificationGate(
    private val minUpdateIntervalMillis: Long = ForegroundNotificationMinUpdateIntervalMillis,
) {
    private var lastKey: String? = null
    private var lastPostedAtMillis: Long = Long.MIN_VALUE

    fun shouldPost(
        key: String,
        nowMillis: Long,
        force: Boolean = false,
    ): Boolean {
        if (force) {
            markPosted(key, nowMillis)
            return true
        }

        if (lastKey == key) {
            return false
        }

        val elapsedMillis = nowMillis - lastPostedAtMillis
        if (lastPostedAtMillis != Long.MIN_VALUE && elapsedMillis >= 0 && elapsedMillis < minUpdateIntervalMillis) {
            return false
        }

        markPosted(key, nowMillis)
        return true
    }

    private fun markPosted(
        key: String,
        nowMillis: Long,
    ) {
        lastKey = key
        lastPostedAtMillis = nowMillis
    }
}

internal data class ForegroundNotificationText(
    val title: String,
    val body: String,
    val bigText: String,
)

internal data class CompletionNotificationText(
    val title: String,
    val body: String,
    val bigText: String,
)

internal fun foregroundNotificationKey(
    sessions: List<ChatSession>,
    executionStates: Map<String, SessionExecutionState>,
): String {
    val activeSessions = sessions
        .filter { executionStates[it.id]?.isRunning == true }
        .sortedBy { it.id }
    if (activeSessions.isEmpty()) return "idle"
    return activeSessions.joinToString(separator = "|") { session ->
        val executionState = executionStates[session.id]
        "${session.id}:${foregroundSessionNotificationLine(session, executionState)}"
    }
}

internal fun foregroundNotificationText(
    sessions: List<ChatSession>,
    executionStates: Map<String, SessionExecutionState>,
): ForegroundNotificationText {
    val activeSessions = sessions.filter { executionStates[it.id]?.isRunning == true }
    val title = when (activeSessions.size) {
        0 -> "Lab is ready"
        1 -> "Lab is running 1 session"
        else -> "Lab is running ${activeSessions.size} sessions"
    }
    val lines = activeSessions.map { session ->
        foregroundSessionNotificationLine(
            session = session,
            executionState = executionStates[session.id],
        )
    }
    val body = lines
        .take(ForegroundNotificationMaxSessions)
        .joinToString(separator = ", ")
        .ifBlank { "No active session is running." }
    return ForegroundNotificationText(
        title = title,
        body = body,
        bigText = lines
            .joinToString(separator = "\n") { line -> "- $line" }
            .ifBlank { body },
    )
}

internal fun foregroundSessionNotificationLine(
    session: ChatSession,
    executionState: SessionExecutionState?,
): String {
    val title = session.title.ifBlank { "Untitled chat" }
    val goalLabel = compactAgentGoalStatusLabel(
        goal = session.agentGoal,
        autoResumeEnabled = session.agentGoalAutoResumeEnabled,
        isRunning = executionState?.isRunning == true,
        isChinese = false,
    )
    val recovery = session.agentGoal
        ?.recoveryAttemptCount
        ?.takeIf { it > 0 }
        ?.let { "recovery $it" }
    val status = executionState
        ?.pendingStatusText
        .orEmpty()
        .trim()
        .take(80)
        .ifBlank { null }
    val details = listOfNotNull(goalLabel, recovery, status)
    return if (details.isEmpty()) {
        title
    } else {
        "$title · ${details.joinToString(" · ")}"
    }
}

internal fun completionNotificationText(
    sessionTitle: String,
    summary: String,
    failed: Boolean,
    goalStatusLine: String = "",
): CompletionNotificationText {
    val resolvedTitle = sessionTitle.ifBlank { "Untitled chat" }
    val status = goalStatusLine.trim()
    val title = when {
        failed && status.isNotBlank() -> "Lab Goal needs attention"
        failed -> "Lab task finished with an issue"
        status.isNotBlank() -> "Lab Goal update"
        else -> "Lab task finished"
    }
    val body = if (status.isBlank()) {
        resolvedTitle
    } else {
        "$resolvedTitle · $status"
    }
    val bigText = buildString {
        append(resolvedTitle)
        if (status.isNotBlank()) {
            append("\n")
            append(status)
        }
        val trimmedSummary = summary.trim()
        if (trimmedSummary.isNotBlank()) {
            append("\n")
            append(trimmedSummary)
        }
    }
    return CompletionNotificationText(
        title = title,
        body = body,
        bigText = bigText,
    )
}

class LabNotificationController(
    private val context: Context,
) {
    private val notificationManager = NotificationManagerCompat.from(context)
    private val foregroundNotificationGate = ForegroundNotificationGate()

    fun ensureChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return

        val manager = context.getSystemService(NotificationManager::class.java)
        val foregroundChannel = NotificationChannel(
            ForegroundChannelId,
            "Background tasks",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Shows active Lab sessions running in the background."
            setShowBadge(false)
        }
        val completionChannel = NotificationChannel(
            CompletionChannelId,
            "Task completion",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Alerts you when a background Lab session finishes."
        }
        manager.createNotificationChannel(foregroundChannel)
        manager.createNotificationChannel(completionChannel)
    }

    fun buildForegroundNotification(
        sessions: List<ChatSession>,
        executionStates: Map<String, SessionExecutionState>,
    ): Notification {
        val text = foregroundNotificationText(
            sessions = sessions,
            executionStates = executionStates,
        )

        val contentIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or pendingIntentMutabilityFlags(),
        )

        return NotificationCompat.Builder(context, ForegroundChannelId)
            .setSmallIcon(R.drawable.ic_notification_small)
            .setContentTitle(text.title)
            .setContentText(text.body)
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(text.bigText)
            )
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(contentIntent)
            .build()
    }

    fun updateForegroundNotificationIfNeeded(
        notification: Notification,
        sessions: List<ChatSession>,
        executionStates: Map<String, SessionExecutionState>,
        force: Boolean = false,
    ): Boolean {
        val key = foregroundNotificationKey(
            sessions = sessions,
            executionStates = executionStates,
        )
        val shouldPost = synchronized(foregroundNotificationGate) {
            foregroundNotificationGate.shouldPost(
                key = key,
                nowMillis = SystemClock.elapsedRealtime(),
                force = force,
            )
        }
        if (!shouldPost) return false

        return try {
            notificationManager.notify(ForegroundNotificationId, notification)
            true
        } catch (_: SecurityException) {
            // Foreground service notifications are started through the service itself.
            // Later visual refreshes can be skipped when notification permission changes.
            false
        }
    }

    fun notifyCompletion(
        sessionId: String,
        sessionTitle: String,
        summary: String,
        failed: Boolean,
        goalStatusLine: String = "",
    ) {
        if (!canPostUserNotifications()) return

        val contentIntent = PendingIntent.getActivity(
            context,
            sessionId.hashCode(),
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or pendingIntentMutabilityFlags(),
        )

        val text = completionNotificationText(
            sessionTitle = sessionTitle,
            summary = summary,
            failed = failed,
            goalStatusLine = goalStatusLine,
        )

        val notification = NotificationCompat.Builder(context, CompletionChannelId)
            .setSmallIcon(R.drawable.ic_notification_small)
            .setContentTitle(text.title)
            .setContentText(text.body)
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(text.bigText)
            )
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        try {
            notificationManager.notify(sessionId.hashCode(), notification)
        } catch (_: SecurityException) {
            // Notification permission can be revoked after the preflight check.
        }
    }

    private fun canPostUserNotifications(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return true
        }
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun pendingIntentMutabilityFlags(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_IMMUTABLE
        } else {
            0
        }
}
