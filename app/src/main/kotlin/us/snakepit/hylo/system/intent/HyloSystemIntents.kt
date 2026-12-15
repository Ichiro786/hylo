package us.snakepit.hylo.system.intent

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import us.snakepit.hylo.MainActivity
import us.snakepit.hylo.ui.navigation.TopLevelDestination

sealed interface HyloSystemAction {
    data class OpenSession(
        val machineId: String,
        val profileName: String,
        val sessionId: String,
        val title: String = "",
        val model: String = "",
    ) : HyloSystemAction

    data class StartNewChat(
        val initialText: String? = null,
        val sharedImageUris: List<Uri> = emptyList(),
        val profileOverride: String? = null,
    ) : HyloSystemAction

    data class SelectDestination(
        val destination: TopLevelDestination,
    ) : HyloSystemAction
}

object HyloSystemIntents {
    const val ACTION_NEW_CHAT: String = "us.snakepit.hylo.action.NEW_CHAT"
    const val ACTION_OPEN_SESSION: String = "us.snakepit.hylo.action.OPEN_SESSION"
    const val ACTION_OPEN_DESTINATION: String = "us.snakepit.hylo.action.OPEN_DESTINATION"

    const val MAX_SHARED_TEXT_CHARS: Int = 16_000

    const val EXTRA_MACHINE_ID: String = "us.snakepit.hylo.extra.MACHINE_ID"
    const val EXTRA_PROFILE_NAME: String = "us.snakepit.hylo.extra.PROFILE_NAME"
    const val EXTRA_SESSION_ID: String = "us.snakepit.hylo.extra.SESSION_ID"
    const val EXTRA_SESSION_TITLE: String = "us.snakepit.hylo.extra.SESSION_TITLE"
    const val EXTRA_SESSION_MODEL: String = "us.snakepit.hylo.extra.SESSION_MODEL"
    const val EXTRA_DESTINATION: String = "us.snakepit.hylo.extra.DESTINATION"
    const val EXTRA_INITIAL_TEXT: String = "us.snakepit.hylo.extra.INITIAL_TEXT"

    fun newChatIntent(
        context: Context,
        profileOverride: String? = null,
        initialText: String? = null,
    ): Intent = Intent(context, MainActivity::class.java).apply {
        action = ACTION_NEW_CHAT
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (!profileOverride.isNullOrBlank()) putExtra(EXTRA_PROFILE_NAME, profileOverride)
        if (!initialText.isNullOrBlank()) putExtra(EXTRA_INITIAL_TEXT, initialText)
    }

    fun openSessionIntent(
        context: Context,
        machineId: String,
        profileName: String,
        sessionId: String,
        title: String = "",
        model: String = "",
    ): Intent = Intent(context, MainActivity::class.java).apply {
        action = ACTION_OPEN_SESSION
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        putExtra(EXTRA_MACHINE_ID, machineId)
        putExtra(EXTRA_PROFILE_NAME, profileName)
        putExtra(EXTRA_SESSION_ID, sessionId)
        if (title.isNotBlank()) putExtra(EXTRA_SESSION_TITLE, title)
        if (model.isNotBlank()) putExtra(EXTRA_SESSION_MODEL, model)
    }

    fun openDestinationIntent(
        context: Context,
        destination: TopLevelDestination,
    ): Intent = Intent(context, MainActivity::class.java).apply {
        action = ACTION_OPEN_DESTINATION
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        putExtra(EXTRA_DESTINATION, destination.name)
    }

    fun activityPendingIntent(
        context: Context,
        requestCode: Int,
        intent: Intent,
    ): PendingIntent = PendingIntent.getActivity(
        context,
        requestCode,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun parseSystemAction(intent: Intent?): HyloSystemAction? {
        if (intent == null) return null
        return when (intent.action) {
            ACTION_NEW_CHAT -> HyloSystemAction.StartNewChat(
                initialText = sanitizeSharedText(intent.getStringExtra(EXTRA_INITIAL_TEXT)),
                profileOverride = intent.getStringExtra(EXTRA_PROFILE_NAME)?.trim()?.takeIf { it.isNotBlank() },
            )

            ACTION_OPEN_SESSION -> {
                val sessionId = intent.getStringExtra(EXTRA_SESSION_ID)?.trim().orEmpty()
                if (sessionId.isBlank()) {
                    null
                } else {
                    HyloSystemAction.OpenSession(
                        machineId = intent.getStringExtra(EXTRA_MACHINE_ID)?.trim().orEmpty(),
                        profileName = intent.getStringExtra(EXTRA_PROFILE_NAME)?.trim().orEmpty().ifBlank { "default" },
                        sessionId = sessionId,
                        title = intent.getStringExtra(EXTRA_SESSION_TITLE).orEmpty(),
                        model = intent.getStringExtra(EXTRA_SESSION_MODEL).orEmpty(),
                    )
                }
            }

            ACTION_OPEN_DESTINATION -> {
                val rawDest = intent.getStringExtra(EXTRA_DESTINATION).orEmpty()
                val destination = TopLevelDestination.entries.firstOrNull { it.name == rawDest }
                    ?: return null
                HyloSystemAction.SelectDestination(destination)
            }

            Intent.ACTION_SEND -> parseShareSendIntent(intent)
            Intent.ACTION_SEND_MULTIPLE -> parseShareMultipleIntent(intent)
            else -> null
        }
    }

    fun clearConsumedSystemAction(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            ACTION_NEW_CHAT,
            ACTION_OPEN_SESSION,
            ACTION_OPEN_DESTINATION,
            Intent.ACTION_SEND,
            Intent.ACTION_SEND_MULTIPLE,
            -> {
                intent.action = null
                intent.removeExtra(EXTRA_MACHINE_ID)
                intent.removeExtra(EXTRA_PROFILE_NAME)
                intent.removeExtra(EXTRA_SESSION_ID)
                intent.removeExtra(EXTRA_SESSION_TITLE)
                intent.removeExtra(EXTRA_SESSION_MODEL)
                intent.removeExtra(EXTRA_DESTINATION)
                intent.removeExtra(EXTRA_INITIAL_TEXT)
                intent.removeExtra(Intent.EXTRA_TEXT)
                intent.removeExtra(Intent.EXTRA_SUBJECT)
                intent.removeExtra(Intent.EXTRA_STREAM)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun parseShareSendIntent(intent: Intent): HyloSystemAction? {
        val combinedText = combineSubjectAndBody(
            subject = intent.getStringExtra(Intent.EXTRA_SUBJECT),
            body = intent.getStringExtra(Intent.EXTRA_TEXT),
        )
        val streamUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }
        val imageUris = if (streamUri != null && (intent.type?.startsWith("image/") == true || combinedText == null)) {
            listOf(streamUri)
        } else {
            emptyList()
        }
        if (combinedText.isNullOrBlank() && imageUris.isEmpty()) return null
        return HyloSystemAction.StartNewChat(
            initialText = combinedText,
            sharedImageUris = imageUris,
        )
    }

    @Suppress("DEPRECATION")
    private fun parseShareMultipleIntent(intent: Intent): HyloSystemAction? {
        val uris: List<Uri> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
        } else {
            intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
        }
        val combinedText = combineSubjectAndBody(
            subject = intent.getStringExtra(Intent.EXTRA_SUBJECT),
            body = intent.getStringExtra(Intent.EXTRA_TEXT),
        )
        if (uris.isEmpty() && combinedText == null) return null
        return HyloSystemAction.StartNewChat(
            initialText = combinedText,
            sharedImageUris = uris,
        )
    }

    private fun combineSubjectAndBody(subject: String?, body: String?): String? {
        val cleanSubject = subject?.trim().orEmpty()
        val cleanBody = body?.trim().orEmpty()
        val combined = when {
            cleanSubject.isNotBlank() && cleanBody.isNotBlank() && !cleanBody.contains(cleanSubject) ->
                "$cleanSubject\n$cleanBody"
            cleanBody.isNotBlank() -> cleanBody
            cleanSubject.isNotBlank() -> cleanSubject
            else -> null
        }
        return sanitizeSharedText(combined)
    }

    private fun sanitizeSharedText(raw: String?): String? = raw
        ?.trim()
        ?.takeIf { it.isNotBlank() }
        ?.take(MAX_SHARED_TEXT_CHARS)
}
