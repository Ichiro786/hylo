package us.snakepit.hylo.core.security

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable

/**
 * Per-machine secret bundle persisted exclusively in [CredentialVault] (`D11`, `D12`).
 * Never stored in Room entities or logged in cleartext.
 */
@Serializable
data class MachineCredentials(
    val accessToken: String? = null,
    val refreshToken: String? = null,
    val sessionToken: String? = null,
    val expiresAtEpochSeconds: Long? = null,
    val provider: String? = null,
    val userId: String? = null,
    val customHeaders: Map<String, String> = emptyMap(),
) {
    /** Active bearer credential for authenticated REST and `/api/auth/ws-ticket` requests. */
    val bearerToken: String?
        get() = accessToken?.takeIf { it.isNotEmpty() } ?: sessionToken?.takeIf { it.isNotEmpty() }

    val hasAuthCredentials: Boolean
        get() = !bearerToken.isNullOrEmpty() || !refreshToken.isNullOrEmpty()

    override fun toString(): String {
        val redactedHeaders = customHeaders.keys.associateWith { "[REDACTED]" }
        return "MachineCredentials(accessToken=[REDACTED], refreshToken=[REDACTED], sessionToken=[REDACTED], " +
            "expiresAtEpochSeconds=$expiresAtEpochSeconds, provider=$provider, userId=$userId, " +
            "customHeaders=$redactedHeaders)"
    }
}

interface CredentialVault {
    suspend fun getCredentials(machineId: String): MachineCredentials?

    suspend fun saveCredentials(machineId: String, credentials: MachineCredentials)

    suspend fun saveNativeTokens(
        machineId: String,
        accessToken: String,
        refreshToken: String,
        expiresAtEpochSeconds: Long? = null,
        provider: String? = null,
        userId: String? = null,
    )

    suspend fun saveSessionToken(
        machineId: String,
        sessionToken: String,
    )

    suspend fun saveCustomHeaders(
        machineId: String,
        customHeaders: Map<String, String>,
    )

    /**
     * Clears bearer/refresh tokens on terminal `401 session_expired` (`D10`) while preserving
     * any configured proxy custom headers (such as Cloudflare Access headers).
     */
    suspend fun clearAuthTokens(machineId: String)

    suspend fun deleteCredentials(machineId: String)
}

/**
 * Thread-safe in-memory [CredentialVault] for deterministic JVM & Robolectric unit tests (`D12`).
 */
class InMemoryCredentialVault : CredentialVault {
    private val mutex = Mutex()
    private val store = LinkedHashMap<String, MachineCredentials>()

    override suspend fun getCredentials(machineId: String): MachineCredentials? =
        mutex.withLock { store[machineId] }

    override suspend fun saveCredentials(machineId: String, credentials: MachineCredentials) {
        mutex.withLock {
            store[machineId] = credentials
        }
    }

    override suspend fun saveNativeTokens(
        machineId: String,
        accessToken: String,
        refreshToken: String,
        expiresAtEpochSeconds: Long?,
        provider: String?,
        userId: String?,
    ) {
        mutex.withLock {
            val existing = store[machineId]
            store[machineId] = MachineCredentials(
                accessToken = accessToken,
                refreshToken = refreshToken,
                sessionToken = null,
                expiresAtEpochSeconds = expiresAtEpochSeconds,
                provider = provider ?: existing?.provider,
                userId = userId ?: existing?.userId,
                customHeaders = existing?.customHeaders.orEmpty(),
            )
        }
    }

    override suspend fun saveSessionToken(
        machineId: String,
        sessionToken: String,
    ) {
        mutex.withLock {
            val existing = store[machineId]
            store[machineId] = MachineCredentials(
                accessToken = null,
                refreshToken = null,
                sessionToken = sessionToken,
                expiresAtEpochSeconds = null,
                provider = "session-token",
                userId = existing?.userId,
                customHeaders = existing?.customHeaders.orEmpty(),
            )
        }
    }

    override suspend fun saveCustomHeaders(
        machineId: String,
        customHeaders: Map<String, String>,
    ) {
        mutex.withLock {
            val existing = store[machineId] ?: MachineCredentials()
            store[machineId] = existing.copy(customHeaders = customHeaders.toMap())
        }
    }

    override suspend fun clearAuthTokens(machineId: String) {
        mutex.withLock {
            val existing = store[machineId] ?: return@withLock
            if (existing.customHeaders.isEmpty()) {
                store.remove(machineId)
            } else {
                store[machineId] = MachineCredentials(customHeaders = existing.customHeaders)
            }
        }
    }

    override suspend fun deleteCredentials(machineId: String) {
        mutex.withLock {
            store.remove(machineId)
        }
    }
}
