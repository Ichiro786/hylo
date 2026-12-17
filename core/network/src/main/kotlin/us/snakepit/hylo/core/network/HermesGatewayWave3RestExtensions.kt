package us.snakepit.hylo.core.network

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import us.snakepit.hylo.core.database.entity.MachineEntity
import us.snakepit.hylo.core.protocol.ApprovalRuleCompileRequest
import us.snakepit.hylo.core.protocol.ApprovalRuleCompileResponse
import us.snakepit.hylo.core.protocol.ApprovalRuleMutationResponse
import us.snakepit.hylo.core.protocol.ApprovalRuleSimulateRequest
import us.snakepit.hylo.core.protocol.ApprovalRuleSimulateResponse
import us.snakepit.hylo.core.protocol.ApprovalRuleUpsertRequest
import us.snakepit.hylo.core.protocol.ApprovalRulesListResponse
import us.snakepit.hylo.core.protocol.AuxiliaryModelsResponse
import us.snakepit.hylo.core.protocol.BackgroundActionStartResponse
import us.snakepit.hylo.core.protocol.BackgroundActionStatusResponse
import us.snakepit.hylo.core.protocol.CredentialPoolAddRequest
import us.snakepit.hylo.core.protocol.CredentialPoolMutationResponse
import us.snakepit.hylo.core.protocol.CredentialPoolResponse
import us.snakepit.hylo.core.protocol.GatewayConfigUpdateRequest
import us.snakepit.hylo.core.protocol.GatewayCloudMachinesResponse
import us.snakepit.hylo.core.protocol.GatewayOAuthPollResponse
import us.snakepit.hylo.core.protocol.GatewayOAuthProvidersListResponse
import us.snakepit.hylo.core.protocol.GatewayOAuthStartResponse
import us.snakepit.hylo.core.protocol.GatewayOkResponse
import us.snakepit.hylo.core.protocol.InstalledSkillItem
import us.snakepit.hylo.core.protocol.McpEnabledToggleRequest
import us.snakepit.hylo.core.protocol.McpOAuthFlowSnapshot
import us.snakepit.hylo.core.protocol.McpServerConfigItem
import us.snakepit.hylo.core.protocol.McpServerCreateRequest
import us.snakepit.hylo.core.protocol.McpServerTestResponse
import us.snakepit.hylo.core.protocol.McpServersListResponse
import us.snakepit.hylo.core.protocol.MoaConfigResponse
import us.snakepit.hylo.core.protocol.MoaConfigUpdateRequest
import us.snakepit.hylo.core.protocol.ModelInfoResponse
import us.snakepit.hylo.core.protocol.ModelOptionsResult
import us.snakepit.hylo.core.protocol.ModelSetRequest
import us.snakepit.hylo.core.protocol.ModelSetResponse
import us.snakepit.hylo.core.protocol.PluginsHubResponse
import us.snakepit.hylo.core.protocol.ProfileActiveRequest
import us.snakepit.hylo.core.protocol.ProfileActiveResponse
import us.snakepit.hylo.core.protocol.ProfileCreateRequest
import us.snakepit.hylo.core.protocol.ProfileCreateResponse
import us.snakepit.hylo.core.protocol.ProfileDeleteResponse
import us.snakepit.hylo.core.protocol.ProfileDescriptionUpdateRequest
import us.snakepit.hylo.core.protocol.ProfileDescriptionUpdateResponse
import us.snakepit.hylo.core.protocol.ProfileExportRequest
import us.snakepit.hylo.core.protocol.ProfileExportResponse
import us.snakepit.hylo.core.protocol.ProfileImportRequest
import us.snakepit.hylo.core.protocol.ProfileImportResponse
import us.snakepit.hylo.core.protocol.ProfileModelUpdateRequest
import us.snakepit.hylo.core.protocol.ProfileModelUpdateResponse
import us.snakepit.hylo.core.protocol.ProfileRenameRequest
import us.snakepit.hylo.core.protocol.ProfileRenameResponse
import us.snakepit.hylo.core.protocol.ProfileSoulResponse
import us.snakepit.hylo.core.protocol.ProfileSoulUpdateRequest
import us.snakepit.hylo.core.protocol.SkillContentResponse
import us.snakepit.hylo.core.protocol.SkillContentUpdateRequest
import us.snakepit.hylo.core.protocol.SkillCreateRequest
import us.snakepit.hylo.core.protocol.SkillHubOfficialResponse
import us.snakepit.hylo.core.protocol.SkillHubSearchResponse
import us.snakepit.hylo.core.protocol.SkillHubUpdatesResponse
import us.snakepit.hylo.core.protocol.SkillInstallRequest
import us.snakepit.hylo.core.protocol.SkillLockRequest
import us.snakepit.hylo.core.protocol.SkillToggleRequest
import us.snakepit.hylo.core.protocol.SkillUninstallRequest
import us.snakepit.hylo.core.protocol.SkillWriteResponse
import us.snakepit.hylo.core.protocol.SkillsUpdateRequest
import us.snakepit.hylo.core.protocol.ToolsetSummaryItem
import us.snakepit.hylo.core.protocol.ToolsetToggleRequest
import us.snakepit.hylo.core.protocol.ToolsetToggleResponse

// ── Pillar 1: Profiles CRUD, SOUL.md, Model & Export/Import ─────────────────────────────────────

suspend fun HermesGatewayRestClient.createProfile(
    machine: MachineEntity,
    request: ProfileCreateRequest,
): ProfileCreateResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "profiles")),
    method = "POST",
    bodyFactory = { encodeJsonBody(ProfileCreateRequest.serializer(), request) },
    serializer = ProfileCreateResponse.serializer(),
)

suspend fun HermesGatewayRestClient.setActiveProfileOnHost(
    machine: MachineEntity,
    profileName: String,
): ProfileActiveResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "profiles", "active")),
    method = "POST",
    bodyFactory = { encodeJsonBody(ProfileActiveRequest.serializer(), ProfileActiveRequest(profileName)) },
    serializer = ProfileActiveResponse.serializer(),
)

suspend fun HermesGatewayRestClient.renameProfile(
    machine: MachineEntity,
    profileName: String,
    newName: String,
): ProfileRenameResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "profiles", profileName)),
    method = "PATCH",
    bodyFactory = { encodeJsonBody(ProfileRenameRequest.serializer(), ProfileRenameRequest(newName)) },
    serializer = ProfileRenameResponse.serializer(),
)

suspend fun HermesGatewayRestClient.deleteProfile(
    machine: MachineEntity,
    profileName: String,
): ProfileDeleteResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "profiles", profileName)),
    method = "DELETE",
    bodyFactory = { null },
    serializer = ProfileDeleteResponse.serializer(),
)

suspend fun HermesGatewayRestClient.getProfileSoul(
    machine: MachineEntity,
    profileName: String,
): ProfileSoulResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "profiles", profileName, "soul")),
    method = "GET",
    bodyFactory = { null },
    serializer = ProfileSoulResponse.serializer(),
)

suspend fun HermesGatewayRestClient.updateProfileSoul(
    machine: MachineEntity,
    profileName: String,
    content: String,
): GatewayOkResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "profiles", profileName, "soul")),
    method = "PUT",
    bodyFactory = { encodeJsonBody(ProfileSoulUpdateRequest.serializer(), ProfileSoulUpdateRequest(content)) },
    serializer = GatewayOkResponse.serializer(),
)

suspend fun HermesGatewayRestClient.updateProfileDescription(
    machine: MachineEntity,
    profileName: String,
    description: String,
): ProfileDescriptionUpdateResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "profiles", profileName, "description")),
    method = "PUT",
    bodyFactory = {
        encodeJsonBody(
            ProfileDescriptionUpdateRequest.serializer(),
            ProfileDescriptionUpdateRequest(description),
        )
    },
    serializer = ProfileDescriptionUpdateResponse.serializer(),
)

suspend fun HermesGatewayRestClient.updateProfileModel(
    machine: MachineEntity,
    profileName: String,
    provider: String,
    model: String,
): ProfileModelUpdateResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "profiles", profileName, "model")),
    method = "PUT",
    bodyFactory = {
        encodeJsonBody(
            ProfileModelUpdateRequest.serializer(),
            ProfileModelUpdateRequest(provider = provider, model = model),
        )
    },
    serializer = ProfileModelUpdateResponse.serializer(),
)

suspend fun HermesGatewayRestClient.exportProfile(
    machine: MachineEntity,
    profileName: String,
    outputPath: String = "",
): ProfileExportResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "profiles", profileName, "export")),
    method = "POST",
    bodyFactory = { encodeJsonBody(ProfileExportRequest.serializer(), ProfileExportRequest(output = outputPath)) },
    serializer = ProfileExportResponse.serializer(),
)

suspend fun HermesGatewayRestClient.importProfile(
    machine: MachineEntity,
    archivePath: String,
    targetName: String? = null,
): ProfileImportResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "profiles", "import")),
    method = "POST",
    bodyFactory = {
        encodeJsonBody(
            ProfileImportRequest.serializer(),
            ProfileImportRequest(archive = archivePath, name = targetName?.takeIf { it.isNotBlank() }),
        )
    },
    serializer = ProfileImportResponse.serializer(),
)

// ── Pillar 3: Model & Routing Studio, MoA, Fallback & Credential Pool ───────────────────────────

suspend fun HermesGatewayRestClient.getModelOptions(
    machine: MachineEntity,
    profile: String?,
    refresh: Boolean = false,
): ModelOptionsResult = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(
        listOf("api", "model", "options"),
        listOf(
            "profile" to profile,
            "refresh" to if (refresh) "true" else null,
        ),
    ),
    method = "GET",
    bodyFactory = { null },
    serializer = ModelOptionsResult.serializer(),
)

suspend fun HermesGatewayRestClient.getModelInfo(
    machine: MachineEntity,
    profile: String?,
): ModelInfoResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "model", "info"), listOf("profile" to profile)),
    method = "GET",
    bodyFactory = { null },
    serializer = ModelInfoResponse.serializer(),
)

suspend fun HermesGatewayRestClient.getAuxiliaryModels(
    machine: MachineEntity,
    profile: String?,
): AuxiliaryModelsResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "model", "auxiliary"), listOf("profile" to profile)),
    method = "GET",
    bodyFactory = { null },
    serializer = AuxiliaryModelsResponse.serializer(),
)

suspend fun HermesGatewayRestClient.setModelAssignment(
    machine: MachineEntity,
    profile: String?,
    request: ModelSetRequest,
): ModelSetResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "model", "set"), listOf("profile" to profile)),
    method = "POST",
    bodyFactory = { encodeJsonBody(ModelSetRequest.serializer(), request.copy(profile = profile)) },
    serializer = ModelSetResponse.serializer(),
)

suspend fun HermesGatewayRestClient.getMoaConfig(
    machine: MachineEntity,
    profile: String?,
): MoaConfigResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "model", "moa"), listOf("profile" to profile)),
    method = "GET",
    bodyFactory = { null },
    serializer = MoaConfigResponse.serializer(),
)

suspend fun HermesGatewayRestClient.updateMoaConfig(
    machine: MachineEntity,
    profile: String?,
    request: MoaConfigUpdateRequest,
): MoaConfigResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "model", "moa"), listOf("profile" to profile)),
    method = "PUT",
    bodyFactory = { encodeJsonBody(MoaConfigUpdateRequest.serializer(), request.copy(profile = profile)) },
    serializer = MoaConfigResponse.serializer(),
)

suspend fun HermesGatewayRestClient.getCredentialPool(
    machine: MachineEntity,
    profile: String?,
): CredentialPoolResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "credentials", "pool"), listOf("profile" to profile)),
    method = "GET",
    bodyFactory = { null },
    serializer = CredentialPoolResponse.serializer(),
)

suspend fun HermesGatewayRestClient.addCredentialPoolEntry(
    machine: MachineEntity,
    profile: String?,
    request: CredentialPoolAddRequest,
): CredentialPoolMutationResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "credentials", "pool"), listOf("profile" to profile)),
    method = "POST",
    bodyFactory = { encodeJsonBody(CredentialPoolAddRequest.serializer(), request) },
    serializer = CredentialPoolMutationResponse.serializer(),
)

suspend fun HermesGatewayRestClient.deleteCredentialPoolEntry(
    machine: MachineEntity,
    profile: String?,
    provider: String,
    index: Int,
): CredentialPoolMutationResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(
        listOf("api", "credentials", "pool", provider, index.toString()),
        listOf("profile" to profile),
    ),
    method = "DELETE",
    bodyFactory = { null },
    serializer = CredentialPoolMutationResponse.serializer(),
)

suspend fun HermesGatewayRestClient.getGatewayConfig(
    machine: MachineEntity,
    profile: String?,
): JsonObject = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "config"), listOf("profile" to profile)),
    method = "GET",
    bodyFactory = { null },
    serializer = JsonObject.serializer(),
)

suspend fun HermesGatewayRestClient.updateGatewayConfig(
    machine: MachineEntity,
    profile: String?,
    partialConfig: JsonObject,
): GatewayOkResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "config"), listOf("profile" to profile)),
    method = "PUT",
    bodyFactory = {
        encodeJsonBody(
            GatewayConfigUpdateRequest.serializer(),
            GatewayConfigUpdateRequest(config = partialConfig, profile = profile),
        )
    },
    serializer = GatewayOkResponse.serializer(),
)

// ── Pillar 4: Skills Hub, Toolsets, Plugins & MCP + OAuth ────────────────────────────────────────

suspend fun HermesGatewayRestClient.listInstalledSkills(
    machine: MachineEntity,
    profile: String?,
): List<InstalledSkillItem> = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "skills"), listOf("profile" to profile)),
    method = "GET",
    bodyFactory = { null },
    serializer = ListSerializer(InstalledSkillItem.serializer()),
)

suspend fun HermesGatewayRestClient.toggleSkill(
    machine: MachineEntity,
    profile: String?,
    skillName: String,
    enabled: Boolean,
): GatewayOkResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "skills", "toggle"), listOf("profile" to profile)),
    method = "PUT",
    bodyFactory = {
        encodeJsonBody(
            SkillToggleRequest.serializer(),
            SkillToggleRequest(name = skillName, enabled = enabled, profile = profile),
        )
    },
    serializer = GatewayOkResponse.serializer(),
)

suspend fun HermesGatewayRestClient.lockSkill(
    machine: MachineEntity,
    profile: String?,
    skillName: String,
    locked: Boolean,
): GatewayOkResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "skills", "lock"), listOf("profile" to profile)),
    method = "PUT",
    bodyFactory = {
        encodeJsonBody(
            SkillLockRequest.serializer(),
            SkillLockRequest(name = skillName, locked = locked, profile = profile),
        )
    },
    serializer = GatewayOkResponse.serializer(),
)

suspend fun HermesGatewayRestClient.getSkillContent(
    machine: MachineEntity,
    profile: String?,
    skillName: String,
): SkillContentResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(
        listOf("api", "skills", "content"),
        listOf("name" to skillName, "profile" to profile),
    ),
    method = "GET",
    bodyFactory = { null },
    serializer = SkillContentResponse.serializer(),
)

suspend fun HermesGatewayRestClient.createSkill(
    machine: MachineEntity,
    profile: String?,
    name: String,
    content: String,
    category: String? = null,
): SkillWriteResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "skills"), listOf("profile" to profile)),
    method = "POST",
    bodyFactory = {
        encodeJsonBody(
            SkillCreateRequest.serializer(),
            SkillCreateRequest(
                name = name,
                content = content,
                category = category?.takeIf { it.isNotBlank() },
                profile = profile,
            ),
        )
    },
    serializer = SkillWriteResponse.serializer(),
)

suspend fun HermesGatewayRestClient.updateSkillContent(
    machine: MachineEntity,
    profile: String?,
    name: String,
    content: String,
): SkillWriteResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "skills", "content"), listOf("profile" to profile)),
    method = "PUT",
    bodyFactory = {
        encodeJsonBody(
            SkillContentUpdateRequest.serializer(),
            SkillContentUpdateRequest(name = name, content = content, profile = profile),
        )
    },
    serializer = SkillWriteResponse.serializer(),
)

suspend fun HermesGatewayRestClient.getSkillHubOfficial(
    machine: MachineEntity,
    profile: String?,
): SkillHubOfficialResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "skills", "hub", "official"), listOf("profile" to profile)),
    method = "GET",
    bodyFactory = { null },
    serializer = SkillHubOfficialResponse.serializer(),
)

suspend fun HermesGatewayRestClient.searchSkillHub(
    machine: MachineEntity,
    profile: String?,
    query: String,
    limit: Int = 20,
): SkillHubSearchResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(
        listOf("api", "skills", "hub", "search"),
        listOf("q" to query, "limit" to limit.toString(), "profile" to profile),
    ),
    method = "GET",
    bodyFactory = { null },
    serializer = SkillHubSearchResponse.serializer(),
)

suspend fun HermesGatewayRestClient.getSkillHubUpdates(
    machine: MachineEntity,
    profile: String?,
): SkillHubUpdatesResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "skills", "hub", "updates"), listOf("profile" to profile)),
    method = "GET",
    bodyFactory = { null },
    serializer = SkillHubUpdatesResponse.serializer(),
)

suspend fun HermesGatewayRestClient.installHubSkill(
    machine: MachineEntity,
    profile: String?,
    identifier: String,
): BackgroundActionStartResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "skills", "hub", "install"), listOf("profile" to profile)),
    method = "POST",
    bodyFactory = {
        encodeJsonBody(
            SkillInstallRequest.serializer(),
            SkillInstallRequest(identifier = identifier, profile = profile),
        )
    },
    serializer = BackgroundActionStartResponse.serializer(),
)

suspend fun HermesGatewayRestClient.uninstallHubSkill(
    machine: MachineEntity,
    profile: String?,
    skillName: String,
): BackgroundActionStartResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "skills", "hub", "uninstall"), listOf("profile" to profile)),
    method = "POST",
    bodyFactory = {
        encodeJsonBody(
            SkillUninstallRequest.serializer(),
            SkillUninstallRequest(name = skillName, profile = profile),
        )
    },
    serializer = BackgroundActionStartResponse.serializer(),
)

suspend fun HermesGatewayRestClient.updateHubSkills(
    machine: MachineEntity,
    profile: String?,
): BackgroundActionStartResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "skills", "hub", "update"), listOf("profile" to profile)),
    method = "POST",
    bodyFactory = {
        encodeJsonBody(
            SkillsUpdateRequest.serializer(),
            SkillsUpdateRequest(profile = profile),
        )
    },
    serializer = BackgroundActionStartResponse.serializer(),
)

suspend fun HermesGatewayRestClient.getBackgroundActionStatus(
    machine: MachineEntity,
    actionName: String,
    lines: Int = 100,
): BackgroundActionStatusResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(
        listOf("api", "actions", actionName, "status"),
        listOf("lines" to lines.toString()),
    ),
    method = "GET",
    bodyFactory = { null },
    serializer = BackgroundActionStatusResponse.serializer(),
)

suspend fun HermesGatewayRestClient.listToolsets(
    machine: MachineEntity,
    profile: String?,
): List<ToolsetSummaryItem> = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "tools", "toolsets"), listOf("profile" to profile)),
    method = "GET",
    bodyFactory = { null },
    serializer = ListSerializer(ToolsetSummaryItem.serializer()),
)

suspend fun HermesGatewayRestClient.toggleToolset(
    machine: MachineEntity,
    profile: String?,
    toolsetName: String,
    enabled: Boolean,
): ToolsetToggleResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "tools", "toolsets", toolsetName), listOf("profile" to profile)),
    method = "PUT",
    bodyFactory = {
        encodeJsonBody(
            ToolsetToggleRequest.serializer(),
            ToolsetToggleRequest(enabled = enabled, profile = profile),
        )
    },
    serializer = ToolsetToggleResponse.serializer(),
)

suspend fun HermesGatewayRestClient.getPluginsHub(
    machine: MachineEntity,
    profile: String?,
): PluginsHubResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "dashboard", "plugins", "hub"), listOf("profile" to profile)),
    method = "GET",
    bodyFactory = { null },
    serializer = PluginsHubResponse.serializer(),
)

suspend fun HermesGatewayRestClient.setAgentPluginEnabledRest(
    machine: MachineEntity,
    pluginName: String,
    enabled: Boolean,
): GatewayOkResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(
        listOf("api", "dashboard", "agent-plugins", pluginName, if (enabled) "enable" else "disable"),
    ),
    method = "POST",
    bodyFactory = { emptyRequestBody() },
    serializer = GatewayOkResponse.serializer(),
)

suspend fun HermesGatewayRestClient.listMcpServers(
    machine: MachineEntity,
    profile: String?,
): McpServersListResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "mcp", "servers"), listOf("profile" to profile)),
    method = "GET",
    bodyFactory = { null },
    serializer = McpServersListResponse.serializer(),
)

suspend fun HermesGatewayRestClient.createMcpServer(
    machine: MachineEntity,
    profile: String?,
    request: McpServerCreateRequest,
): McpServerConfigItem = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "mcp", "servers"), listOf("profile" to profile)),
    method = "POST",
    bodyFactory = { encodeJsonBody(McpServerCreateRequest.serializer(), request.copy(profile = profile)) },
    serializer = McpServerConfigItem.serializer(),
)

suspend fun HermesGatewayRestClient.deleteMcpServer(
    machine: MachineEntity,
    profile: String?,
    serverName: String,
): GatewayOkResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "mcp", "servers", serverName), listOf("profile" to profile)),
    method = "DELETE",
    bodyFactory = { null },
    serializer = GatewayOkResponse.serializer(),
)

suspend fun HermesGatewayRestClient.toggleMcpServer(
    machine: MachineEntity,
    profile: String?,
    serverName: String,
    enabled: Boolean,
): GatewayOkResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(
        listOf("api", "mcp", "servers", serverName, "enabled"),
        listOf("profile" to profile),
    ),
    method = "PUT",
    bodyFactory = {
        encodeJsonBody(
            McpEnabledToggleRequest.serializer(),
            McpEnabledToggleRequest(enabled = enabled, profile = profile),
        )
    },
    serializer = GatewayOkResponse.serializer(),
)

suspend fun HermesGatewayRestClient.testMcpServer(
    machine: MachineEntity,
    profile: String?,
    serverName: String,
    refresh: Boolean = true,
): McpServerTestResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(
        listOf("api", "mcp", "servers", serverName, "test"),
        listOf("profile" to profile, "refresh" to if (refresh) "true" else null),
    ),
    method = "POST",
    bodyFactory = { emptyRequestBody() },
    serializer = McpServerTestResponse.serializer(),
)

suspend fun HermesGatewayRestClient.startMcpOAuthFlow(
    machine: MachineEntity,
    profile: String?,
    serverName: String,
): McpOAuthFlowSnapshot = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(
        listOf("api", "mcp", "servers", serverName, "auth"),
        listOf("profile" to profile),
    ),
    method = "POST",
    bodyFactory = { emptyRequestBody() },
    serializer = McpOAuthFlowSnapshot.serializer(),
)

suspend fun HermesGatewayRestClient.pollMcpOAuthFlow(
    machine: MachineEntity,
    profile: String?,
    flowId: String,
): McpOAuthFlowSnapshot = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(
        listOf("api", "mcp", "oauth", "flows", flowId),
        listOf("profile" to profile),
    ),
    method = "GET",
    bodyFactory = { null },
    serializer = McpOAuthFlowSnapshot.serializer(),
)

suspend fun HermesGatewayRestClient.cancelMcpOAuthFlow(
    machine: MachineEntity,
    profile: String?,
    flowId: String,
): GatewayOkResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(
        listOf("api", "mcp", "oauth", "flows", flowId),
        listOf("profile" to profile),
    ),
    method = "DELETE",
    bodyFactory = { null },
    serializer = GatewayOkResponse.serializer(),
)

// ── Phase 4: Deterministic Standing Approval Rules (approval_rules_v1) ──────────────────────────

suspend fun HermesGatewayRestClient.listApprovalRules(
    machine: MachineEntity,
    profileName: String,
): ApprovalRulesListResponse {
    val cleanProfile = profileName.trim().ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
    return executeAuthenticatedJson(
        machineId = machine.machineId,
        baseUrl = machine.baseUrl,
        allowPrivateCleartext = machine.allowPrivateCleartext,
        path = buildApiPath(listOf("api", "profiles", cleanProfile, "approval-rules")),
        method = "GET",
        bodyFactory = { null },
        serializer = ApprovalRulesListResponse.serializer(),
    )
}

suspend fun HermesGatewayRestClient.createApprovalRule(
    machine: MachineEntity,
    profileName: String,
    request: ApprovalRuleUpsertRequest,
): ApprovalRuleMutationResponse {
    val cleanProfile = profileName.trim().ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
    return executeAuthenticatedJson(
        machineId = machine.machineId,
        baseUrl = machine.baseUrl,
        allowPrivateCleartext = machine.allowPrivateCleartext,
        path = buildApiPath(listOf("api", "profiles", cleanProfile, "approval-rules")),
        method = "POST",
        bodyFactory = { encodeJsonBody(ApprovalRuleUpsertRequest.serializer(), request) },
        serializer = ApprovalRuleMutationResponse.serializer(),
    )
}

suspend fun HermesGatewayRestClient.updateApprovalRule(
    machine: MachineEntity,
    profileName: String,
    ruleId: String,
    request: ApprovalRuleUpsertRequest,
): ApprovalRuleMutationResponse {
    val cleanProfile = profileName.trim().ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
    return executeAuthenticatedJson(
        machineId = machine.machineId,
        baseUrl = machine.baseUrl,
        allowPrivateCleartext = machine.allowPrivateCleartext,
        path = buildApiPath(listOf("api", "profiles", cleanProfile, "approval-rules", ruleId)),
        method = "PUT",
        bodyFactory = { encodeJsonBody(ApprovalRuleUpsertRequest.serializer(), request) },
        serializer = ApprovalRuleMutationResponse.serializer(),
    )
}

suspend fun HermesGatewayRestClient.deleteApprovalRule(
    machine: MachineEntity,
    profileName: String,
    ruleId: String,
): ApprovalRuleMutationResponse {
    val cleanProfile = profileName.trim().ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
    return executeAuthenticatedJson(
        machineId = machine.machineId,
        baseUrl = machine.baseUrl,
        allowPrivateCleartext = machine.allowPrivateCleartext,
        path = buildApiPath(listOf("api", "profiles", cleanProfile, "approval-rules", ruleId)),
        method = "DELETE",
        bodyFactory = { null },
        serializer = ApprovalRuleMutationResponse.serializer(),
    )
}

suspend fun HermesGatewayRestClient.compileApprovalRules(
    machine: MachineEntity,
    profileName: String,
    plainEnglish: String,
): ApprovalRuleCompileResponse {
    val cleanProfile = profileName.trim().ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
    return executeAuthenticatedJson(
        machineId = machine.machineId,
        baseUrl = machine.baseUrl,
        allowPrivateCleartext = machine.allowPrivateCleartext,
        path = buildApiPath(listOf("api", "profiles", cleanProfile, "approval-rules", "compile")),
        method = "POST",
        bodyFactory = {
            encodeJsonBody(
                ApprovalRuleCompileRequest.serializer(),
                ApprovalRuleCompileRequest(plainEnglish = plainEnglish),
            )
        },
        serializer = ApprovalRuleCompileResponse.serializer(),
    )
}

suspend fun HermesGatewayRestClient.simulateApprovalRule(
    machine: MachineEntity,
    profileName: String,
    request: ApprovalRuleSimulateRequest,
): ApprovalRuleSimulateResponse {
    val cleanProfile = profileName.trim().ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
    return executeAuthenticatedJson(
        machineId = machine.machineId,
        baseUrl = machine.baseUrl,
        allowPrivateCleartext = machine.allowPrivateCleartext,
        path = buildApiPath(listOf("api", "profiles", cleanProfile, "approval-rules", "simulate")),
        method = "POST",
        bodyFactory = { encodeJsonBody(ApprovalRuleSimulateRequest.serializer(), request) },
        serializer = ApprovalRuleSimulateResponse.serializer(),
    )
}

// ── Nous Portal OAuth Provider & Cloud Discovery on Hermes Gateway (`/api/providers/oauth`, `/api/cloud`) ─

suspend fun HermesGatewayRestClient.listGatewayOAuthProviders(
    machine: MachineEntity,
    profile: String? = null,
): GatewayOAuthProvidersListResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "providers", "oauth"), listOf("profile" to profile)),
    method = "GET",
    bodyFactory = { null },
    serializer = GatewayOAuthProvidersListResponse.serializer(),
)

suspend fun HermesGatewayRestClient.startGatewayOAuthLogin(
    machine: MachineEntity,
    providerId: String,
    profile: String? = null,
): GatewayOAuthStartResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "providers", "oauth", providerId, "start"), listOf("profile" to profile)),
    method = "POST",
    bodyFactory = { emptyRequestBody() },
    serializer = GatewayOAuthStartResponse.serializer(),
)

suspend fun HermesGatewayRestClient.pollGatewayOAuthSession(
    machine: MachineEntity,
    providerId: String,
    sessionId: String,
    profile: String? = null,
    waitSeconds: Int = 5,
): GatewayOAuthPollResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(
        listOf("api", "providers", "oauth", providerId, "poll", sessionId),
        listOf("profile" to profile, "wait" to waitSeconds.toString()),
    ),
    method = "GET",
    bodyFactory = { null },
    serializer = GatewayOAuthPollResponse.serializer(),
)

suspend fun HermesGatewayRestClient.cancelGatewayOAuthSession(
    machine: MachineEntity,
    sessionId: String,
    profile: String? = null,
): GatewayOkResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "providers", "oauth", "sessions", sessionId), listOf("profile" to profile)),
    method = "DELETE",
    bodyFactory = { null },
    serializer = GatewayOkResponse.serializer(),
)

suspend fun HermesGatewayRestClient.disconnectGatewayOAuthProvider(
    machine: MachineEntity,
    providerId: String,
    profile: String? = null,
): GatewayOkResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "providers", "oauth", providerId), listOf("profile" to profile)),
    method = "DELETE",
    bodyFactory = { null },
    serializer = GatewayOkResponse.serializer(),
)

suspend fun HermesGatewayRestClient.getGatewayCloudMachines(
    machine: MachineEntity,
): GatewayCloudMachinesResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "cloud", "machines")),
    method = "GET",
    bodyFactory = { null },
    serializer = GatewayCloudMachinesResponse.serializer(),
)

suspend fun HermesGatewayRestClient.refreshGatewayCloudMachines(
    machine: MachineEntity,
): GatewayCloudMachinesResponse = executeAuthenticatedJson(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    path = buildApiPath(listOf("api", "cloud", "machines", "refresh")),
    method = "POST",
    bodyFactory = { emptyRequestBody() },
    serializer = GatewayCloudMachinesResponse.serializer(),
)

// ── Phase 5: Optional Profile Pinned Board Sync (`PUT /api/profiles/{name}/pinned-board`) ──────

suspend fun HermesGatewayRestClient.putProfilePinnedBoard(
    machine: MachineEntity,
    profileName: String,
    pinnedBoardId: String?,
): Result<Boolean> {
    val cleanProfile = profileName.trim().ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
    val normalizedBoardId = pinnedBoardId?.trim()?.takeIf { it.isNotEmpty() }
    val payload = buildJsonObject {
        put("pinned_board_id", normalizedBoardId)
    }
    return try {
        val responseObj = executeAuthenticatedJson(
            machineId = machine.machineId,
            baseUrl = machine.baseUrl,
            allowPrivateCleartext = machine.allowPrivateCleartext,
            path = buildApiPath(listOf("api", "profiles", cleanProfile, "pinned-board")),
            method = "PUT",
            bodyFactory = { encodeJsonBody(JsonObject.serializer(), payload) },
            serializer = JsonObject.serializer(),
        )
        val rpcError = responseObj["error"] as? JsonObject
        if (rpcError != null) {
            val code = (rpcError["code"] as? JsonPrimitive)?.intOrNull
            if (code == -32601) {
                return Result.success(false)
            }
            val msg = (rpcError["message"] as? JsonPrimitive)?.content ?: "Gateway RPC error"
            return Result.failure(
                GatewayNetworkException(
                    GatewayNetworkError.HttpStatus(statusCode = 500, detail = msg),
                ),
            )
        }
        val okFlag = (responseObj["ok"] as? JsonPrimitive)?.booleanOrNull
        if (okFlag == false) {
            val detailText = (responseObj["detail"] as? JsonPrimitive)?.content
                ?: (responseObj["message"] as? JsonPrimitive)?.content
                ?: ""
            if (detailText.contains("-32601")) {
                return Result.success(false)
            }
            return Result.success(false)
        }
        Result.success(true)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (netEx: GatewayNetworkException) {
        val httpErr = netEx.error as? GatewayNetworkError.HttpStatus
        if (httpErr != null &&
            (httpErr.statusCode in UNSUPPORTED_PINNED_BOARD_STATUS_CODES || httpErr.detail.contains("-32601"))
        ) {
            Result.success(false)
        } else {
            Result.failure(netEx)
        }
    } catch (other: Throwable) {
        Result.failure(other)
    }
}

private val UNSUPPORTED_PINNED_BOARD_STATUS_CODES: Set<Int> = setOf(404, 405, 501)
