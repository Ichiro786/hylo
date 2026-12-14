package us.snakepit.hylo.ui.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import us.snakepit.hylo.core.database.dao.MachineDao
import us.snakepit.hylo.core.database.entity.MachineEntity
import us.snakepit.hylo.core.network.GatewayNetworkError
import us.snakepit.hylo.core.network.GatewayNetworkException
import us.snakepit.hylo.core.network.GatewaySessionEngine
import us.snakepit.hylo.core.network.HermesGatewayRestClient
import us.snakepit.hylo.core.protocol.AuthKind
import us.snakepit.hylo.core.protocol.AuthProviderDescriptor
import us.snakepit.hylo.core.security.CredentialVault
import us.snakepit.hylo.core.security.EndpointRejectionReason
import us.snakepit.hylo.core.security.EndpointSecurityValidator
import us.snakepit.hylo.core.security.EndpointValidationResult
import us.snakepit.hylo.core.security.LoopbackCallbackResult
import us.snakepit.hylo.core.security.LoopbackPkceClosedException
import us.snakepit.hylo.core.security.LoopbackPkceServer
import us.snakepit.hylo.core.security.LoopbackPkceSession
import us.snakepit.hylo.core.security.LoopbackPkceTimeoutException
import java.net.URI
import java.util.UUID
import javax.inject.Inject

sealed interface OnboardingEffect {
    data class LaunchAuthTab(val authorizeUrl: String) : OnboardingEffect
    data class Completed(val machineId: String) : OnboardingEffect
}

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val restClient: HermesGatewayRestClient,
    private val endpointSecurityValidator: EndpointSecurityValidator,
    private val loopbackPkceServer: LoopbackPkceServer,
    private val credentialVault: CredentialVault,
    private val machineDao: MachineDao,
    private val gatewaySessionEngine: GatewaySessionEngine,
) : ViewModel() {

    private val _uiState = MutableStateFlow(OnboardingUiState())
    val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()

    private val _effects = Channel<OnboardingEffect>(Channel.BUFFERED)
    val effects: Flow<OnboardingEffect> = _effects.receiveAsFlow()

    private var activePkceSession: LoopbackPkceSession? = null
    private var activePkceJob: Job? = null
    private var reauthExistingMachine: MachineEntity? = null
    private var appliedOverlayRequestId: Long? = null

    /**
     * Applies an explicit overlay request from [us.snakepit.hylo.ui.shell.StudioDeckViewModel]
     * at most once per [requestId], so Activity recreation (rotation, foldable posture change, or
     * `hylo://auth-complete` resume) never resets an in-flight PKCE callback listener or typed URL.
     */
    fun applyOverlayRequest(requestId: Long?, existingMachine: MachineEntity?) {
        if (appliedOverlayRequestId == requestId) return
        appliedOverlayRequestId = requestId
        configureForMachine(existingMachine)
    }

    fun configureForMachine(existingMachine: MachineEntity?) {
        cancelActivePkceInternal(showNotice = false)
        reauthExistingMachine = existingMachine
        if (existingMachine == null) {
            _uiState.value = OnboardingUiState()
        } else {
            _uiState.value = OnboardingUiState(
                reauthMachineId = existingMachine.machineId,
                urlInput = existingMachine.baseUrl,
                displayNameInput = existingMachine.displayName,
                allowPrivateCleartext = existingMachine.allowPrivateCleartext,
                advancedOptionsExpanded = existingMachine.allowPrivateCleartext,
            )
        }
    }

    fun onUrlChanged(newUrl: String) {
        _uiState.update { current ->
            current.copy(
                urlInput = newUrl,
                urlError = null,
                probeError = null,
                statusNotice = null,
                probedHost = if (current.probedHost?.normalizedBaseUrl != newUrl.trim().trimEnd('/')) {
                    null
                } else {
                    current.probedHost
                },
            )
        }
    }

    fun onDisplayNameChanged(newDisplayName: String) {
        _uiState.update { it.copy(displayNameInput = newDisplayName) }
    }

    fun toggleAdvancedOptions() {
        _uiState.update { it.copy(advancedOptionsExpanded = !it.advancedOptionsExpanded) }
    }

    fun onAllowPrivateCleartextChanged(allowed: Boolean) {
        _uiState.update { current ->
            current.copy(
                allowPrivateCleartext = allowed,
                advancedOptionsExpanded = current.advancedOptionsExpanded || allowed,
                urlError = null,
                probeError = null,
            )
        }
    }

    fun dismissStatusNotice() {
        _uiState.update { it.copy(statusNotice = null) }
    }

    fun probeHost() {
        val snapshot = _uiState.value
        if (snapshot.isProbing || snapshot.isAuthenticating) return

        cancelActivePkceInternal(showNotice = false)

        when (val validation = endpointSecurityValidator.validate(snapshot.urlInput, snapshot.allowPrivateCleartext)) {
            is EndpointValidationResult.Invalid -> {
                val revealAdvanced = validation.reason == EndpointRejectionReason.CLEARTEXT_NOT_OPTED_IN ||
                    validation.reason == EndpointRejectionReason.PUBLIC_CLEARTEXT_FORBIDDEN
                _uiState.update { current ->
                    current.copy(
                        urlError = validation.message,
                        probeError = null,
                        probedHost = null,
                        isSessionTokenSheetOpen = false,
                        advancedOptionsExpanded = current.advancedOptionsExpanded || revealAdvanced,
                    )
                }
                return
            }

            is EndpointValidationResult.Valid -> {
                _uiState.update { current ->
                    current.copy(
                        urlError = null,
                        probeError = null,
                        statusNotice = null,
                        isProbing = true,
                        isSessionTokenSheetOpen = false,
                    )
                }

                viewModelScope.launch {
                    try {
                        val probe = restClient.probeHost(
                            baseUrl = validation.normalizedBaseUrl,
                            allowPrivateCleartext = snapshot.allowPrivateCleartext,
                        )
                        _uiState.update { current ->
                            current.copy(
                                isProbing = false,
                                probedHost = probe,
                                probeError = null,
                                isSessionTokenSheetOpen = probe.providers.isEmpty(),
                                sessionTokenInput = "",
                                sessionTokenError = null,
                            )
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (netEx: GatewayNetworkException) {
                        val endpointRejected = netEx.error as? GatewayNetworkError.EndpointRejected
                        _uiState.update { current ->
                            current.copy(
                                isProbing = false,
                                probedHost = null,
                                urlError = endpointRejected?.message,
                                probeError = if (endpointRejected == null) netEx.error.message else null,
                            )
                        }
                    } catch (unexpected: Throwable) {
                        _uiState.update { current ->
                            current.copy(
                                isProbing = false,
                                probedHost = null,
                                probeError = unexpected.message ?: "Unable to reach Hermes Gateway host.",
                            )
                        }
                    }
                }
            }
        }
    }

    fun startInteractivePkce(provider: AuthProviderDescriptor) {
        val snapshot = _uiState.value
        val probe = snapshot.probedHost ?: return
        if (snapshot.isAuthenticating || snapshot.isProbing) return

        cancelActivePkceInternal(showNotice = false)

        val pkceSession = try {
            loopbackPkceServer.start()
        } catch (startEx: Throwable) {
            _uiState.update {
                it.copy(
                    probeError = startEx.message ?: "Failed to bind local 127.0.0.1 PKCE callback port.",
                )
            }
            return
        }
        activePkceSession = pkceSession

        val authorizeUrl = try {
            restClient.buildNativeAuthorizeUrl(
                baseUrl = probe.normalizedBaseUrl,
                allowPrivateCleartext = snapshot.allowPrivateCleartext,
                provider = provider.name,
                codeChallenge = pkceSession.challenge.codeChallenge,
                redirectUri = pkceSession.redirectUri,
                state = pkceSession.challenge.state,
            )
        } catch (urlEx: Throwable) {
            pkceSession.close()
            activePkceSession = null
            _uiState.update {
                it.copy(
                    urlError = urlEx.message ?: "Invalid Gateway authorize URL.",
                )
            }
            return
        }

        _uiState.update { current ->
            current.copy(
                isAuthenticating = true,
                activeAuthProvider = provider,
                lastAttemptedProvider = provider,
                statusNotice = null,
                probeError = null,
            )
        }

        activePkceJob = viewModelScope.launch {
            try {
                _effects.send(OnboardingEffect.LaunchAuthTab(authorizeUrl))
                when (val callback = pkceSession.awaitCallback()) {
                    is LoopbackCallbackResult.Authorized -> {
                        val tokenResponse = restClient.redeemNativeCode(
                            baseUrl = probe.normalizedBaseUrl,
                            allowPrivateCleartext = snapshot.allowPrivateCleartext,
                            code = callback.code,
                            codeVerifier = callback.codeVerifier,
                        )
                        val machineId = resolveTargetMachineId()
                        val resolvedProvider = tokenResponse.provider.ifBlank { provider.name }
                        credentialVault.saveNativeTokens(
                            machineId = machineId,
                            accessToken = tokenResponse.accessToken,
                            refreshToken = tokenResponse.refreshToken,
                            expiresAtEpochSeconds = tokenResponse.expiresAtEpochSeconds.takeIf { it > 0L },
                            provider = resolvedProvider,
                            userId = tokenResponse.userId.ifBlank { null },
                        )
                        persistMachineAndConnect(
                            machineId = machineId,
                            normalizedBaseUrl = probe.normalizedBaseUrl,
                            allowPrivateCleartext = snapshot.allowPrivateCleartext,
                            authKind = AuthKind.NATIVE_PKCE,
                            authProviderName = resolvedProvider,
                        )
                    }

                    is LoopbackCallbackResult.OAuthError -> {
                        _uiState.update { current ->
                            current.copy(
                                isAuthenticating = false,
                                activeAuthProvider = null,
                                statusNotice = formatOAuthErrorNotice(callback),
                            )
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                pkceSession.close()
                throw cancelled
            } catch (_: LoopbackPkceTimeoutException) {
                _uiState.update { current ->
                    current.copy(
                        isAuthenticating = false,
                        activeAuthProvider = null,
                        statusNotice = SIGN_IN_CANCELLED_COPY,
                    )
                }
            } catch (_: LoopbackPkceClosedException) {
                _uiState.update { current ->
                    current.copy(
                        isAuthenticating = false,
                        activeAuthProvider = null,
                        statusNotice = SIGN_IN_CANCELLED_COPY,
                    )
                }
            } catch (failure: Throwable) {
                _uiState.update { current ->
                    current.copy(
                        isAuthenticating = false,
                        activeAuthProvider = null,
                        probeError = failure.message ?: "Native PKCE token exchange failed.",
                    )
                }
            } finally {
                pkceSession.close()
                if (activePkceSession === pkceSession) {
                    activePkceSession = null
                }
            }
        }
    }

    fun cancelActivePkce() {
        cancelActivePkceInternal(showNotice = true)
    }

    fun retryLastAuthAttempt() {
        val lastProvider = _uiState.value.lastAttemptedProvider
        if (lastProvider != null) {
            startInteractivePkce(lastProvider)
        } else if (_uiState.value.probedHost?.providers?.isEmpty() == true) {
            openSessionTokenSheet()
        } else {
            probeHost()
        }
    }

    fun openSessionTokenSheet() {
        _uiState.update { current ->
            current.copy(
                isSessionTokenSheetOpen = true,
                sessionTokenError = null,
                statusNotice = null,
            )
        }
    }

    fun dismissSessionTokenSheet() {
        if (_uiState.value.isAuthenticating) return
        _uiState.update { current ->
            current.copy(
                isSessionTokenSheetOpen = false,
                sessionTokenInput = "",
                sessionTokenVisible = false,
                sessionTokenError = null,
            )
        }
    }

    fun onSessionTokenChanged(token: String) {
        _uiState.update { current ->
            current.copy(
                sessionTokenInput = token,
                sessionTokenError = null,
            )
        }
    }

    fun toggleSessionTokenVisibility() {
        _uiState.update { it.copy(sessionTokenVisible = !it.sessionTokenVisible) }
    }

    fun verifyAndSaveSessionToken() {
        val snapshot = _uiState.value
        val probe = snapshot.probedHost ?: return
        if (snapshot.isAuthenticating) return

        val trimmedToken = snapshot.sessionTokenInput.trim()
        if (trimmedToken.isEmpty()) {
            _uiState.update {
                it.copy(sessionTokenError = "Paste a Deployment Session Token to continue.")
            }
            return
        }

        val candidateMachineId = resolveTargetMachineId()
        _uiState.update { current ->
            current.copy(
                isAuthenticating = true,
                sessionTokenError = null,
            )
        }

        viewModelScope.launch {
            try {
                restClient.verifySessionToken(
                    machineId = candidateMachineId,
                    baseUrl = probe.normalizedBaseUrl,
                    allowPrivateCleartext = snapshot.allowPrivateCleartext,
                    sessionToken = trimmedToken,
                )
                persistMachineAndConnect(
                    machineId = candidateMachineId,
                    normalizedBaseUrl = probe.normalizedBaseUrl,
                    allowPrivateCleartext = snapshot.allowPrivateCleartext,
                    authKind = AuthKind.SESSION_TOKEN,
                    authProviderName = SESSION_TOKEN_PROVIDER_NAME,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (netEx: GatewayNetworkException) {
                _uiState.update { current ->
                    current.copy(
                        isAuthenticating = false,
                        sessionTokenError = netEx.error.message,
                    )
                }
            } catch (unexpected: Throwable) {
                _uiState.update { current ->
                    current.copy(
                        isAuthenticating = false,
                        sessionTokenError = unexpected.message ?: "Session token verification failed.",
                    )
                }
            }
        }
    }

    private suspend fun persistMachineAndConnect(
        machineId: String,
        normalizedBaseUrl: String,
        allowPrivateCleartext: Boolean,
        authKind: AuthKind,
        authProviderName: String,
    ) {
        val nowMs = System.currentTimeMillis()
        val existing = reauthExistingMachine ?: machineDao.getMachineById(machineId)
        val resolvedDisplayName = _uiState.value.displayNameInput.trim().ifBlank {
            existing?.displayName?.takeIf { it.isNotBlank() } ?: deriveDisplayName(normalizedBaseUrl)
        }
        val entity = MachineEntity(
            machineId = machineId,
            displayName = resolvedDisplayName,
            baseUrl = normalizedBaseUrl,
            authKind = authKind,
            authProviderName = authProviderName,
            allowPrivateCleartext = allowPrivateCleartext,
            activeProfileName = existing?.activeProfileName ?: MachineEntity.DEFAULT_PROFILE_NAME,
            isPrimary = true,
            lastConnectedAtEpochMs = existing?.lastConnectedAtEpochMs,
            createdAtEpochMs = existing?.createdAtEpochMs ?: nowMs,
        )
        machineDao.upsertAsPrimary(entity)
        gatewaySessionEngine.connect(machineId = machineId, force = true)

        _uiState.update { current ->
            current.copy(
                isAuthenticating = false,
                activeAuthProvider = null,
                isSessionTokenSheetOpen = false,
                sessionTokenInput = "",
                sessionTokenVisible = false,
                sessionTokenError = null,
                completedMachineId = machineId,
            )
        }
        _effects.send(OnboardingEffect.Completed(machineId))
    }

    private fun resolveTargetMachineId(): String =
        reauthExistingMachine?.machineId
            ?: _uiState.value.reauthMachineId
            ?: UUID.randomUUID().toString()

    private fun cancelActivePkceInternal(showNotice: Boolean) {
        val session = activePkceSession
        activePkceSession = null
        session?.close()
        activePkceJob?.cancel()
        activePkceJob = null
        _uiState.update { current ->
            current.copy(
                isAuthenticating = false,
                activeAuthProvider = null,
                statusNotice = if (showNotice) SIGN_IN_CANCELLED_COPY else current.statusNotice,
            )
        }
    }

    override fun onCleared() {
        activePkceSession?.close()
        activePkceSession = null
        activePkceJob?.cancel()
        super.onCleared()
    }

    companion object {
        const val SIGN_IN_CANCELLED_COPY: String =
            "Sign-in cancelled. No credentials were saved."
        private const val SESSION_TOKEN_PROVIDER_NAME: String = "session-token"

        internal fun formatOAuthErrorNotice(callback: LoopbackCallbackResult.OAuthError): String {
            val errorCode = callback.error.trim().ifBlank { "oauth_error" }
            val description = callback.errorDescription
                ?.trim()
                ?.replace(Regex("\\s+"), " ")
                ?.take(120)
                ?.takeIf { it.isNotBlank() }
            return if (description != null) {
                "Sign-in declined: $errorCode ($description)"
            } else {
                "Sign-in declined: $errorCode"
            }
        }

        internal fun deriveDisplayName(normalizedBaseUrl: String): String {
            val host = runCatching { URI(normalizedBaseUrl).host }.getOrNull()
                ?.removeSurrounding("[", "]")
                ?.takeIf { it.isNotBlank() }
                ?: normalizedBaseUrl.substringAfter("://").substringBefore('/')
            return host
        }
    }
}
