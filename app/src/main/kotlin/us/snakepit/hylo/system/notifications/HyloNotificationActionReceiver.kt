package us.snakepit.hylo.system.notifications

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.core.app.RemoteInput
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import us.snakepit.hylo.core.network.GatewaySessionEngine
import us.snakepit.hylo.core.network.di.GatewayEngineScope
import us.snakepit.hylo.core.network.sendRpc
import us.snakepit.hylo.core.protocol.ApprovalChoice
import us.snakepit.hylo.core.protocol.ApprovalResult
import us.snakepit.hylo.core.protocol.CanonicalSubmitParams
import us.snakepit.hylo.core.protocol.ClarifyResult
import us.snakepit.hylo.core.protocol.GatewayMethods
import us.snakepit.hylo.core.protocol.PromptSubmitResult
import us.snakepit.hylo.core.protocol.ServerRequestPayload
import us.snakepit.hylo.system.intent.HyloSystemIntents
import java.util.UUID
import javax.inject.Inject

/**
 * Handles inline notification actions (`Approve once` / `Deny`, inline `Clarify` reply,
 * and background completion `RemoteInput` quick-reply) authenticated by [HyloSystemIntents.EXTRA_INTERNAL_TOKEN].
 */
@AndroidEntryPoint
class HyloNotificationActionReceiver : BroadcastReceiver() {

    @Inject
    lateinit var gatewaySessionEngine: GatewaySessionEngine

    @Inject
    @GatewayEngineScope
    lateinit var engineScope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        if (!HyloSystemIntents.hasValidInternalToken(context, intent)) return
        val remoteResults = RemoteInput.getResultsFromIntent(intent)
        val pendingResult = goAsync()
        engineScope.launch {
            try {
                handleAction(context, intent, remoteResults)
            } finally {
                pendingResult.finish()
            }
        }
    }

    internal suspend fun handleAction(
        context: Context,
        intent: Intent,
        remoteInputResults: Bundle? = RemoteInput.getResultsFromIntent(intent),
    ): Boolean {
        if (!HyloSystemIntents.hasValidInternalToken(context, intent)) return false
        val notificationId = intent.getIntExtra(HyloSystemIntents.EXTRA_NOTIFICATION_ID, -1)
        val notificationManager = context.getSystemService(NotificationManager::class.java)

        return when (intent.action) {
            HyloSystemIntents.ACTION_NOTIFICATION_APPROVAL -> {
                val requestId = intent.getStringExtra(HyloSystemIntents.EXTRA_REQUEST_ID)?.trim().orEmpty()
                if (requestId.isEmpty()) return false
                val approveOnce = intent.getBooleanExtra(HyloSystemIntents.EXTRA_APPROVED_ONCE, false)

                val pending = gatewaySessionEngine.pendingServerRequests.value
                    .firstOrNull { it.id == requestId }
                    ?.payload as? ServerRequestPayload.Approval
                    ?: return false

                // Security invariant: never allow one-tap notification approval on high-risk commands.
                if (approveOnce && pending.params.isHighRiskApproval()) {
                    return false
                }

                val sent = gatewaySessionEngine.respondServerRequest(
                    id = requestId,
                    result = ApprovalResult(
                        choice = if (approveOnce) ApprovalChoice.ONCE else ApprovalChoice.DENY,
                    ),
                    serializer = ApprovalResult.serializer(),
                )
                if (sent && notificationId > 0) {
                    notificationManager?.cancel(notificationId)
                }
                sent
            }

            HyloSystemIntents.ACTION_NOTIFICATION_CLARIFY_REPLY -> {
                val requestId = intent.getStringExtra(HyloSystemIntents.EXTRA_REQUEST_ID)?.trim().orEmpty()
                val questionId = intent.getStringExtra(HyloSystemIntents.EXTRA_QUESTION_ID)?.trim().orEmpty()
                val replyText = remoteInputResults
                    ?.getCharSequence(HyloSystemIntents.KEY_REMOTE_INPUT_REPLY)
                    ?.toString()
                    ?.trim()
                    .orEmpty()
                if (requestId.isEmpty() || questionId.isEmpty() || replyText.isEmpty()) return false

                val pending = gatewaySessionEngine.pendingServerRequests.value
                    .firstOrNull { it.id == requestId }
                    ?.payload as? ServerRequestPayload.Clarify
                    ?: return false
                val question = pending.params.questions.singleOrNull() ?: return false
                if (question.multiSelect || question.qid != questionId) return false

                val sent = gatewaySessionEngine.respondServerRequest(
                    id = requestId,
                    result = ClarifyResult(answers = mapOf(questionId to replyText)),
                    serializer = ClarifyResult.serializer(),
                )
                if (sent && notificationId > 0) {
                    notificationManager?.cancel(notificationId)
                }
                sent
            }

            HyloSystemIntents.ACTION_NOTIFICATION_QUICK_REPLY -> {
                val machineId = intent.getStringExtra(HyloSystemIntents.EXTRA_MACHINE_ID)?.trim().orEmpty()
                val profileName = intent.getStringExtra(HyloSystemIntents.EXTRA_PROFILE_NAME)
                    ?.trim()
                    ?.ifBlank { "default" }
                    ?: "default"
                val sessionId = intent.getStringExtra(HyloSystemIntents.EXTRA_SESSION_ID)?.trim().orEmpty()
                val replyText = remoteInputResults
                    ?.getCharSequence(HyloSystemIntents.KEY_REMOTE_INPUT_REPLY)
                    ?.toString()
                    ?.trim()
                    .orEmpty()
                if (machineId.isEmpty() || sessionId.isEmpty() || replyText.isEmpty()) return false

                val sent = try {
                    gatewaySessionEngine.sendRpc<CanonicalSubmitParams, PromptSubmitResult>(
                        machineId = machineId,
                        method = GatewayMethods.PROMPT_SUBMIT,
                        params = CanonicalSubmitParams(
                            sessionId = sessionId,
                            profile = profileName,
                            text = replyText,
                            submissionId = UUID.randomUUID().toString(),
                        ),
                    )
                    true
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                    false
                }
                if (notificationId > 0) {
                    notificationManager?.cancel(notificationId)
                }
                sent
            }

            else -> false
        }
    }
}
