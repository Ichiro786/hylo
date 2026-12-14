package us.snakepit.hylo.core.genui.state

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import us.snakepit.hylo.core.database.entity.MachineEntity
import us.snakepit.hylo.core.genui.model.GenUiBlock
import us.snakepit.hylo.core.genui.model.ParsedGenUiBoard
import us.snakepit.hylo.core.genui.parser.GenUiBlockParser
import us.snakepit.hylo.core.genui.parser.GenUiDirectiveParser
import us.snakepit.hylo.core.network.HermesGatewayRestClient
import us.snakepit.hylo.core.protocol.GenUiAckResponse
import us.snakepit.hylo.core.protocol.GenUiBoardResponse
import us.snakepit.hylo.core.protocol.GenUiBoardStatePayload
import us.snakepit.hylo.core.protocol.GenUiMarkdownResponse
import us.snakepit.hylo.core.protocol.GenUiVersionsResponse
import us.snakepit.hylo.core.protocol.HyloJson
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Lightweight gateway coordinates required to fetch and persist GenUI boards (`W2-D7`).
 */
@Immutable
data class GenUiGatewayTarget(
    val machineId: String,
    val baseUrl: String,
    val allowPrivateCleartext: Boolean,
    val profile: String? = null,
)

fun MachineEntity.toGenUiGatewayTarget(
    profileOverride: String? = null,
): GenUiGatewayTarget = GenUiGatewayTarget(
    machineId = machineId,
    baseUrl = baseUrl,
    allowPrivateCleartext = allowPrivateCleartext,
    profile = (profileOverride ?: activeProfileName).takeIf { it.isNotBlank() },
)

/**
 * Transport seam wrapping `HermesGatewayRestClient` GenUI endpoints (`W2-D7`).
 */
interface GenUiBoardDataSource {
    suspend fun getBoard(
        target: GenUiGatewayTarget,
        blockId: String,
        version: Int? = null,
    ): GenUiBoardResponse

    suspend fun getBoardState(
        target: GenUiGatewayTarget,
        blockId: String,
    ): GenUiBoardStatePayload

    suspend fun putBoardState(
        target: GenUiGatewayTarget,
        blockId: String,
        state: JsonObject,
    ): GenUiAckResponse

    suspend fun getBoardVersions(
        target: GenUiGatewayTarget,
        blockId: String,
    ): GenUiVersionsResponse

    suspend fun getBoardMarkdown(
        target: GenUiGatewayTarget,
        blockId: String,
        version: Int? = null,
    ): GenUiMarkdownResponse
}

class RestGenUiBoardDataSource(
    private val restClient: HermesGatewayRestClient,
) : GenUiBoardDataSource {
    override suspend fun getBoard(
        target: GenUiGatewayTarget,
        blockId: String,
        version: Int?,
    ): GenUiBoardResponse = restClient.getGenUiBoard(
        machineId = target.machineId,
        baseUrl = target.baseUrl,
        allowPrivateCleartext = target.allowPrivateCleartext,
        blockId = blockId,
        version = version,
        profile = target.profile,
    )

    override suspend fun getBoardState(
        target: GenUiGatewayTarget,
        blockId: String,
    ): GenUiBoardStatePayload = restClient.getGenUiBoardState(
        machineId = target.machineId,
        baseUrl = target.baseUrl,
        allowPrivateCleartext = target.allowPrivateCleartext,
        blockId = blockId,
        profile = target.profile,
    )

    override suspend fun putBoardState(
        target: GenUiGatewayTarget,
        blockId: String,
        state: JsonObject,
    ): GenUiAckResponse = restClient.putGenUiBoardState(
        machineId = target.machineId,
        baseUrl = target.baseUrl,
        allowPrivateCleartext = target.allowPrivateCleartext,
        blockId = blockId,
        payload = GenUiBoardStatePayload(state = state),
        profile = target.profile,
    )

    override suspend fun getBoardVersions(
        target: GenUiGatewayTarget,
        blockId: String,
    ): GenUiVersionsResponse = restClient.getGenUiBoardVersions(
        machineId = target.machineId,
        baseUrl = target.baseUrl,
        allowPrivateCleartext = target.allowPrivateCleartext,
        blockId = blockId,
        profile = target.profile,
    )

    override suspend fun getBoardMarkdown(
        target: GenUiGatewayTarget,
        blockId: String,
        version: Int?,
    ): GenUiMarkdownResponse = restClient.getGenUiBoardMarkdown(
        machineId = target.machineId,
        baseUrl = target.baseUrl,
        allowPrivateCleartext = target.allowPrivateCleartext,
        blockId = blockId,
        version = version,
        profile = target.profile,
    )
}

/**
 * Coordinates GenUI board loading, recursive `include` expansion (depth <= 6 + cycle guard),
 * in-memory live state holders, version switching (`?version=N`), debounced 250ms
 * `PUT /blocks/{id}/state` checklist tick sync (`<= 20 KB` cap), and `/markdown` fallback (`W2-D7`).
 */
class GenUiBoardRepository(
    private val dataSource: GenUiBoardDataSource,
    private val scope: CoroutineScope,
    private val statePutDebounceMs: Long = DEFAULT_STATE_PUT_DEBOUNCE_MS,
    private val json: Json = HyloJson,
) {
    constructor(
        restClient: HermesGatewayRestClient,
        scope: CoroutineScope,
        statePutDebounceMs: Long = DEFAULT_STATE_PUT_DEBOUNCE_MS,
    ) : this(
        dataSource = RestGenUiBoardDataSource(restClient),
        scope = scope,
        statePutDebounceMs = statePutDebounceMs,
    )

    private data class HolderKey(
        val machineId: String,
        val profile: String,
        val blockId: String,
    )

    private val holders = ConcurrentHashMap<HolderKey, GenUiBoardStateHolder>()
    private val pendingPutJobs = ConcurrentHashMap<HolderKey, Job>()
    private val skippedOversizePutCount = AtomicInteger(0)

    val droppedOversizeStateWrites: Int
        get() = skippedOversizePutCount.get()

    fun stateHolderFor(
        target: GenUiGatewayTarget,
        blockId: String,
    ): GenUiBoardStateHolder {
        val normalizedId = GenUiDirectiveParser.normalizeBlockId(blockId) ?: blockId.trim().lowercase()
        val key = HolderKey(
            machineId = target.machineId,
            profile = target.profile.orEmpty(),
            blockId = normalizedId,
        )
        return holders.computeIfAbsent(key) {
            GenUiBoardStateHolder(
                blockId = normalizedId,
                onScheduleStatePut = { stateSnapshot ->
                    scheduleDebouncedStateWrite(
                        key = key,
                        target = target,
                        blockId = normalizedId,
                        stateSnapshot = stateSnapshot,
                    )
                },
            )
        }
    }

    /**
     * Loads [blockId] into its shared [GenUiBoardStateHolder] if not yet loaded, or refreshes it in
     * place when [forceRefresh] is `true` or [version] is specified (`?version=N`).
     */
    suspend fun loadOrRefreshBoard(
        target: GenUiGatewayTarget,
        blockId: String,
        forceRefresh: Boolean = false,
        version: Int? = null,
    ): GenUiBoardStateHolder {
        val normalizedId = GenUiDirectiveParser.normalizeBlockId(blockId)
        val holder = stateHolderFor(target, blockId)
        if (normalizedId == null) {
            holder.updateLoadState(GenUiBoardLoadState.Unavailable("Invalid board address"))
            return holder
        }

        val currentState = holder.loadState.value
        if (
            !forceRefresh &&
            version == null &&
            (currentState is GenUiBoardLoadState.Ready || currentState is GenUiBoardLoadState.MarkdownFallback)
        ) {
            return holder
        }

        if (currentState is GenUiBoardLoadState.Unavailable && !forceRefresh && version == null) {
            holder.updateLoadState(GenUiBoardLoadState.Loading)
        }

        val previousLatestVersion = (currentState as? GenUiBoardLoadState.Ready)?.latestVersion ?: 1

        try {
            val response = dataSource.getBoard(target, normalizedId, version = version)
            // Each board load expands `include` blocks with its own budget: the same nested board is
            // fetched once per load (memo) and a fan-out board stops after MAX_INCLUDE_FETCHES.
            val includeBudget = IncludeExpansionBudget()
            val parsed = resolveIncludesRecursively(
                target = target,
                board = GenUiBlockParser.parseResponse(response),
                visitedIds = setOf(normalizedId),
                depth = 0,
                budget = includeBudget,
            )

            val versionsList = runCatching {
                if ((response.version ?: 1) > 1 || version != null || previousLatestVersion > 1) {
                    dataSource.getBoardVersions(target, normalizedId).versions
                } else {
                    emptyList()
                }
            }.getOrDefault(emptyList())

            if (parsed.hasUnsupportedBlocks || parsed.supportedBlocks.isEmpty()) {
                val mdFallback = tryFetchMarkdown(target, normalizedId, version)
                if (!mdFallback.isNullOrBlank()) {
                    holder.updateLoadState(
                        GenUiBoardLoadState.MarkdownFallback(
                            markdown = mdFallback,
                            version = parsed.version,
                            viewingVersion = version,
                            availableVersions = versionsList,
                        ),
                    )
                    return holder
                }
                if (parsed.supportedBlocks.isEmpty()) {
                    holder.updateLoadState(GenUiBoardLoadState.Unavailable("Board unavailable"))
                    return holder
                }
            }

            val resolvedBoard = if (parsed.hasUnsupportedBlocks) {
                parsed.copy(blocks = parsed.supportedBlocks)
            } else {
                parsed
            }

            val latestVersion = if (version == null) {
                maxOf(resolvedBoard.version, previousLatestVersion)
            } else {
                maxOf(
                    previousLatestVersion,
                    versionsList.maxOfOrNull { it.version } ?: resolvedBoard.version,
                )
            }

            // Hydrate saved checklist ticks once on load/refresh (non-fatal if /state is absent).
            runCatching {
                dataSource.getBoardState(target, normalizedId)
            }.onSuccess { statePayload ->
                holder.applyRemoteBoardState(statePayload.state, resolvedBoard)
            }

            holder.updateLoadState(
                GenUiBoardLoadState.Ready(
                    board = resolvedBoard,
                    latestVersion = latestVersion,
                    viewingVersion = version,
                    availableVersions = versionsList,
                    isUpdatedInPlace = latestVersion > 1 || forceRefresh && currentState is GenUiBoardLoadState.Ready,
                ),
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            val mdFallback = tryFetchMarkdown(target, normalizedId, version)
            if (!mdFallback.isNullOrBlank()) {
                holder.updateLoadState(
                    GenUiBoardLoadState.MarkdownFallback(
                        markdown = mdFallback,
                        version = previousLatestVersion,
                        viewingVersion = version,
                    ),
                )
            } else if (currentState !is GenUiBoardLoadState.Ready) {
                holder.updateLoadState(GenUiBoardLoadState.Unavailable("Board unavailable"))
            }
        }

        return holder
    }

    suspend fun fetchMarkdownForExport(
        target: GenUiGatewayTarget,
        blockId: String,
        version: Int? = null,
    ): String? {
        val normalizedId = GenUiDirectiveParser.normalizeBlockId(blockId) ?: return null
        return tryFetchMarkdown(target, normalizedId, version)
    }

    fun clearCache() {
        for (job in pendingPutJobs.values) {
            job.cancel()
        }
        pendingPutJobs.clear()
        holders.clear()
    }

    private suspend fun resolveIncludesRecursively(
        target: GenUiGatewayTarget,
        board: ParsedGenUiBoard,
        visitedIds: Set<String>,
        depth: Int,
        budget: IncludeExpansionBudget,
    ): ParsedGenUiBoard {
        if (depth >= MAX_INCLUDE_DEPTH) {
            return board.copy(blocks = board.blocks.filterNot { it is GenUiBlock.Include })
        }
        val expanded = mutableListOf<GenUiBlock>()
        for (block in board.blocks) {
            when (block) {
                is GenUiBlock.Include -> {
                    val includeId = block.targetBoardId
                    if (includeId in visitedIds) {
                        // Cycle guard: skip self/ancestor reference cleanly.
                        continue
                    }
                    // Null once the per-load fetch cap is reached: the include slot is dropped.
                    val includedBoard = budget.resolve(includeId) {
                        runCatching {
                            val resp = dataSource.getBoard(target, includeId, version = null)
                            resolveIncludesRecursively(
                                target = target,
                                board = GenUiBlockParser.parseResponse(resp),
                                visitedIds = visitedIds + includeId,
                                depth = depth + 1,
                                budget = budget,
                            )
                        }.getOrNull()
                    }
                    if (includedBoard != null) {
                        expanded += includedBoard.blocks
                    }
                }
                is GenUiBlock.Section -> {
                    val sub = resolveIncludesRecursively(
                        target = target,
                        board = board.copy(blocks = block.children),
                        visitedIds = visitedIds,
                        depth = depth + 1,
                        budget = budget,
                    )
                    expanded += block.copy(children = sub.blocks)
                }
                is GenUiBlock.Row -> {
                    val sub = resolveIncludesRecursively(
                        target = target,
                        board = board.copy(blocks = block.children),
                        visitedIds = visitedIds,
                        depth = depth + 1,
                        budget = budget,
                    )
                    expanded += block.copy(children = sub.blocks)
                }
                is GenUiBlock.Columns -> {
                    val sub = resolveIncludesRecursively(
                        target = target,
                        board = board.copy(blocks = block.children),
                        visitedIds = visitedIds,
                        depth = depth + 1,
                        budget = budget,
                    )
                    expanded += block.copy(children = sub.blocks)
                }
                is GenUiBlock.Grid -> {
                    val sub = resolveIncludesRecursively(
                        target = target,
                        board = board.copy(blocks = block.children),
                        visitedIds = visitedIds,
                        depth = depth + 1,
                        budget = budget,
                    )
                    expanded += block.copy(children = sub.blocks)
                }
                is GenUiBlock.Tabs -> {
                    val expandedTabs = block.tabs.map { tab ->
                        val sub = resolveIncludesRecursively(
                            target = target,
                            board = board.copy(blocks = tab.children),
                            visitedIds = visitedIds,
                            depth = depth + 1,
                            budget = budget,
                        )
                        tab.copy(children = sub.blocks)
                    }
                    expanded += block.copy(tabs = expandedTabs)
                }
                else -> expanded += block
            }
        }
        return board.copy(blocks = expanded)
    }

    private fun scheduleDebouncedStateWrite(
        key: HolderKey,
        target: GenUiGatewayTarget,
        blockId: String,
        stateSnapshot: JsonObject,
    ) {
        val encodedBytes = json.encodeToString(JsonObject.serializer(), stateSnapshot)
            .toByteArray(Charsets.UTF_8)
            .size
        if (encodedBytes > HermesGatewayRestClient.MAX_GENUI_STATE_BYTES) {
            skippedOversizePutCount.incrementAndGet()
            return
        }

        pendingPutJobs.remove(key)?.cancel()
        val job = scope.launch {
            if (statePutDebounceMs > 0L) {
                delay(statePutDebounceMs)
            }
            try {
                dataSource.putBoardState(
                    target = target,
                    blockId = blockId,
                    state = stateSnapshot,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                // Optimistic UI tick remains on screen when offline or unreachable.
            }
        }
        pendingPutJobs[key] = job
    }

    private suspend fun tryFetchMarkdown(
        target: GenUiGatewayTarget,
        blockId: String,
        version: Int?,
    ): String? = try {
        dataSource.getBoardMarkdown(target, blockId, version).markdown.trim().takeIf { it.isNotEmpty() }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Throwable) {
        null
    }

    companion object {
        const val DEFAULT_STATE_PUT_DEBOUNCE_MS: Long = 250L
        const val MAX_INCLUDE_DEPTH: Int = 6
        const val MAX_INCLUDE_FETCHES: Int = 24
    }
}

/**
 * Per-load budget for `include` expansion: at most [GenUiBoardRepository.MAX_INCLUDE_FETCHES]
 * nested GETs, with each nested board fetched once however many slots include it.
 */
private class IncludeExpansionBudget {
    private val resolvedByBoardId = HashMap<String, ParsedGenUiBoard>()
    private var fetchCount = 0

    /** Returns the resolved board for [blockId], fetching it if this load has neither resolved it nor spent its budget. */
    suspend fun resolve(
        blockId: String,
        fetchAndResolve: suspend () -> ParsedGenUiBoard?,
    ): ParsedGenUiBoard? {
        resolvedByBoardId[blockId]?.let { return it }
        if (fetchCount >= GenUiBoardRepository.MAX_INCLUDE_FETCHES) return null
        fetchCount += 1
        val resolved = fetchAndResolve() ?: return null
        resolvedByBoardId[blockId] = resolved
        return resolved
    }
}
