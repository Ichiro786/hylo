package us.snakepit.hylo.core.genui.state

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Immutable
sealed interface LivingBoardRole {
    data object Owner : LivingBoardRole

    @Immutable
    data class DuplicatePointer(
        val ownerOccurrenceKey: String,
    ) : LivingBoardRole
}

/**
 * Per-conversation registry enforcing `hermes-genui` Living Board single-live-view semantics (`W2-D7`).
 *
 * - The first occurrence (`occurrenceKey`) of a `blockId` inside a `sessionId` claims ownership and
 *   renders the interactive live board.
 * - Any subsequent tag with the same `blockId` in that conversation triggers an in-place refresh
 *   pulse on the owner and renders a compact `"Updated above · vN"` jump pill pointing back to
 *   `ownerOccurrenceKey`.
 * - Ownership survives `LazyColumn` off-screen recycling so scrolling down to a duplicate tag never
 *   steals ownership from the earlier turn above.
 */
@Singleton
class GenUiLivingBoardRegistry @Inject constructor() {

    private data class AddressKey(
        val sessionId: String,
        val blockId: String,
    )

    private class AddressRecord(
        var ownerOccurrenceKey: String,
    ) {
        val seenDuplicateKeys: MutableSet<String> = LinkedHashSet()
        val refreshPulse = MutableStateFlow(0)
        val knownVersion = MutableStateFlow(1)
    }

    private val lock = Any()
    private val records = ConcurrentHashMap<AddressKey, AddressRecord>()

    /**
     * Registers [occurrenceKey] for `([sessionId], [blockId])` and returns whether this slot is the
     * [LivingBoardRole.Owner] or a [LivingBoardRole.DuplicatePointer].
     */
    fun registerOccurrence(
        sessionId: String,
        blockId: String,
        occurrenceKey: String,
    ): LivingBoardRole {
        val normalizedBlockId = blockId.trim().lowercase()
        val key = AddressKey(sessionId = sessionId, blockId = normalizedBlockId)
        synchronized(lock) {
            val existing = records[key]
            if (existing == null) {
                records[key] = AddressRecord(ownerOccurrenceKey = occurrenceKey)
                return LivingBoardRole.Owner
            }
            if (existing.ownerOccurrenceKey == occurrenceKey) {
                return LivingBoardRole.Owner
            }
            if (existing.seenDuplicateKeys.add(occurrenceKey)) {
                existing.refreshPulse.value += 1
            }
            return LivingBoardRole.DuplicatePointer(ownerOccurrenceKey = existing.ownerOccurrenceKey)
        }
    }

    fun observeRefreshPulse(
        sessionId: String,
        blockId: String,
    ): StateFlow<Int> {
        val key = AddressKey(sessionId = sessionId, blockId = blockId.trim().lowercase())
        val record = synchronized(lock) {
            records.getOrPut(key) { AddressRecord(ownerOccurrenceKey = "") }
        }
        return record.refreshPulse.asStateFlow()
    }

    fun observeKnownVersion(
        sessionId: String,
        blockId: String,
    ): StateFlow<Int> {
        val key = AddressKey(sessionId = sessionId, blockId = blockId.trim().lowercase())
        val record = synchronized(lock) {
            records.getOrPut(key) { AddressRecord(ownerOccurrenceKey = "") }
        }
        return record.knownVersion.asStateFlow()
    }

    fun recordKnownVersion(
        sessionId: String,
        blockId: String,
        version: Int,
    ) {
        if (version < 1) return
        val key = AddressKey(sessionId = sessionId, blockId = blockId.trim().lowercase())
        synchronized(lock) {
            val record = records[key] ?: return
            if (version > record.knownVersion.value) {
                record.knownVersion.value = version
            }
        }
    }

    /**
     * Reconciles active transcript occurrences (e.g., after `session.undo` or `reset = true`).
     */
    fun retainOccurrences(
        sessionId: String,
        activeOccurrenceKeys: Set<String>,
    ) {
        synchronized(lock) {
            val iterator = records.entries.iterator()
            while (iterator.hasNext()) {
                val (key, record) = iterator.next()
                if (key.sessionId != sessionId) continue
                record.seenDuplicateKeys.retainAll(activeOccurrenceKeys)
                if (record.ownerOccurrenceKey !in activeOccurrenceKeys) {
                    val promoted = record.seenDuplicateKeys.firstOrNull()
                    if (promoted != null) {
                        record.seenDuplicateKeys.remove(promoted)
                        record.ownerOccurrenceKey = promoted
                    } else {
                        iterator.remove()
                    }
                }
            }
        }
    }

    fun clearSession(sessionId: String) {
        synchronized(lock) {
            records.keys.removeIf { it.sessionId == sessionId }
        }
    }

    fun clearAll() {
        synchronized(lock) {
            records.clear()
        }
    }
}
