package us.snakepit.hylo.core.database

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.useReaderConnection
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import us.snakepit.hylo.core.database.dao.AgentProfileDao
import us.snakepit.hylo.core.database.dao.MachineDao
import us.snakepit.hylo.core.database.entity.AgentIdentityDefaults
import us.snakepit.hylo.core.database.entity.AgentProfileEntity
import us.snakepit.hylo.core.database.entity.MachineEntity
import us.snakepit.hylo.core.database.prefs.HyloPreferencesRepository
import us.snakepit.hylo.core.database.prefs.PaletteSourceMode
import us.snakepit.hylo.core.database.prefs.ThemeMode
import us.snakepit.hylo.core.database.prefs.UserPreferences
import us.snakepit.hylo.core.protocol.AuthKind
import us.snakepit.hylo.core.protocol.ProfileDescriptor
import java.io.File

@RunWith(RobolectricTestRunner::class)
class HyloDatabaseTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var db: HyloDatabase
    private lateinit var machineDao: MachineDao
    private lateinit var agentProfileDao: AgentProfileDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = HyloDatabase.buildInMemory(context)
        machineDao = db.machineDao()
        agentProfileDao = db.agentProfileDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun schema_containsExactExpectedTablesAndZeroSecretColumns() = runTest {
        val userTables = mutableSetOf<String>()
        val machineColumns = mutableSetOf<String>()
        val profileColumns = mutableSetOf<String>()

        db.useReaderConnection { transactor ->
            transactor.usePrepared(
                "SELECT name FROM sqlite_master WHERE type = 'table' " +
                    "AND name NOT LIKE 'sqlite_%' " +
                    "AND name NOT LIKE 'room_%' " +
                    "AND name NOT LIKE 'android_%'",
            ) { stmt ->
                while (stmt.step()) {
                    userTables.add(stmt.getText(0))
                }
            }
            transactor.usePrepared("PRAGMA table_info(`machines`)") { stmt ->
                while (stmt.step()) {
                    machineColumns.add(stmt.getText(1))
                }
            }
            transactor.usePrepared("PRAGMA table_info(`agent_profiles`)") { stmt ->
                while (stmt.step()) {
                    profileColumns.add(stmt.getText(1))
                }
            }
        }

        assertEquals(setOf("machines", "agent_profiles"), userTables)
        assertEquals(
            setOf(
                "machineId",
                "displayName",
                "baseUrl",
                "authKind",
                "authProviderName",
                "allowPrivateCleartext",
                "activeProfileName",
                "isPrimary",
                "lastConnectedAtEpochMs",
                "createdAtEpochMs",
            ),
            machineColumns,
        )
        assertEquals(
            setOf(
                "machineId",
                "profileName",
                "displayName",
                "description",
                "modelName",
                "providerName",
                "seedColorArgb",
                "shapeId",
                "isActiveOnHost",
                "updatedAtEpochMs",
            ),
            profileColumns,
        )

        val allColumnsLower = (machineColumns + profileColumns).map { it.lowercase() }
        assertTrue(allColumnsLower.none { "token" in it || "secret" in it || "ticket" in it || "verifier" in it })
    }

    @Test
    fun primaryMachineSwitching_atomicallyDemotesPreviousPrimary() = runTest {
        val machineA = sampleMachine(id = "machine-a", name = "Aurora Studio", isPrimary = true, createdAt = 100L)
        val machineB = sampleMachine(id = "machine-b", name = "Cloud Relay", isPrimary = false, createdAt = 200L)

        machineDao.upsert(machineA)
        machineDao.upsert(machineB)

        machineDao.observePrimaryMachine().test {
            assertEquals("machine-a", awaitItem()?.machineId)

            machineDao.switchPrimaryMachine("machine-b")
            assertEquals("machine-b", awaitItem()?.machineId)

            cancelAndIgnoreRemainingEvents()
        }

        val all = machineDao.listMachines().associateBy { it.machineId }
        assertFalse(all.getValue("machine-a").isPrimary)
        assertTrue(all.getValue("machine-b").isPrimary)

        machineDao.updateActiveProfile("machine-b", "coder")
        assertEquals("coder", machineDao.getMachineById("machine-b")?.activeProfileName)
    }

    @Test
    fun replaceForMachine_preservesCustomSeedColorAndShapeAcrossHostRefreshes() = runTest {
        machineDao.upsert(sampleMachine(id = "machine-a", name = "Aurora Studio", isPrimary = true))

        val initialHostRoster = listOf(
            ProfileDescriptor(
                name = "default",
                displayName = "Hermes",
                description = "Default assistant",
                model = "claude-opus-4-7",
                provider = "anthropic",
                gatewayRunning = true,
            ),
            ProfileDescriptor(
                name = "coder",
                displayName = "Software Engineer",
                description = "Initial builder",
                model = "claude-sonnet-4-6",
                provider = "anthropic",
                gatewayRunning = false,
            ),
            ProfileDescriptor(
                name = "legacy",
                displayName = "Old Bot",
                description = "To be deleted on host",
                model = "gpt-4o",
                provider = "openrouter",
            ),
        )
        agentProfileDao.syncDescriptorsForMachine(
            machineId = "machine-a",
            descriptors = initialHostRoster,
            updatedAtEpochMs = 1_000L,
        )

        val defaultInitial = agentProfileDao.getProfile("machine-a", "default")
        assertNotNull(defaultInitial)
        assertEquals(AgentIdentityDefaults.IRIS_RELAY_ARGB, defaultInitial?.seedColorArgb)
        assertEquals(AgentIdentityDefaults.DEFAULT_SHAPE_ID, defaultInitial?.shapeId)

        // User customizes "coder" to PlumEditorial + GEM
        val customColor = 0xFF9E2A6B.toInt()
        val customShape = "GEM"
        agentProfileDao.updateAppearance(
            machineId = "machine-a",
            profileName = "coder",
            seedColorArgb = customColor,
            shapeId = customShape,
            updatedAtEpochMs = 2_000L,
        )

        // Host refreshes: "coder" changed model & description, "legacy" removed, "researcher" added
        val refreshedHostRoster = listOf(
            ProfileDescriptor(
                name = "default",
                displayName = "Hermes",
                description = "Default assistant",
                model = "claude-opus-4-7",
                provider = "anthropic",
                gatewayRunning = true,
            ),
            ProfileDescriptor(
                name = "coder",
                displayName = "Software Engineer v2",
                description = "Updated builder description",
                model = "gemini-4-carbon",
                provider = "google-ai-ultra",
                gatewayRunning = true,
            ),
            ProfileDescriptor(
                name = "researcher",
                displayName = "Deep Researcher",
                description = "Citations & synthesis",
                model = "o3",
                provider = "openrouter",
                gatewayRunning = false,
            ),
        )
        agentProfileDao.syncDescriptorsForMachine(
            machineId = "machine-a",
            descriptors = refreshedHostRoster,
            updatedAtEpochMs = 3_000L,
        )

        val profiles = agentProfileDao.getProfilesForMachine("machine-a").associateBy { it.profileName }
        assertEquals(setOf("default", "coder", "researcher"), profiles.keys)

        val refreshedCoder = profiles.getValue("coder")
        assertEquals("Software Engineer v2", refreshedCoder.displayName)
        assertEquals("Updated builder description", refreshedCoder.description)
        assertEquals("gemini-4-carbon", refreshedCoder.modelName)
        assertEquals("google-ai-ultra", refreshedCoder.providerName)
        assertTrue(refreshedCoder.isActiveOnHost)
        assertEquals("Custom seedColorArgb must survive host sync", customColor, refreshedCoder.seedColorArgb)
        assertEquals("Custom shapeId must survive host sync", customShape, refreshedCoder.shapeId)

        // Empty host roster guard: must NOT wipe cached profiles or user customizations
        agentProfileDao.syncDescriptorsForMachine(
            machineId = "machine-a",
            descriptors = emptyList(),
            updatedAtEpochMs = 4_000L,
        )
        val afterEmptyRoster = agentProfileDao.getProfilesForMachine("machine-a").associateBy { it.profileName }
        assertEquals(setOf("default", "coder", "researcher"), afterEmptyRoster.keys)
        assertEquals(customColor, afterEmptyRoster.getValue("coder").seedColorArgb)
        assertEquals(customShape, afterEmptyRoster.getValue("coder").shapeId)
    }

    @Test
    fun deletingMachine_cascadesToAgentProfilesWithoutTouchingSiblingMachines() = runTest {
        machineDao.upsert(sampleMachine(id = "machine-1", name = "Host One", isPrimary = true))
        machineDao.upsert(sampleMachine(id = "machine-2", name = "Host Two", isPrimary = false))

        agentProfileDao.upsertAll(
            listOf(
                sampleProfile(machineId = "machine-1", profileName = "default"),
                sampleProfile(machineId = "machine-1", profileName = "coder"),
                sampleProfile(machineId = "machine-2", profileName = "default"),
            ),
        )
        assertEquals(2, agentProfileDao.getProfilesForMachine("machine-1").size)
        assertEquals(1, agentProfileDao.getProfilesForMachine("machine-2").size)

        machineDao.deleteById("machine-1")

        assertEquals(emptyList<AgentProfileEntity>(), agentProfileDao.getProfilesForMachine("machine-1"))
        assertEquals(1, agentProfileDao.getProfilesForMachine("machine-2").size)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun preferencesRepository_emitsDefaultsAndPersistsMutationsViaTurbine() = runTest {
        val dsScope = TestScope(UnconfinedTestDispatcher(testScheduler) + Job())
        val dsFile = File(tempFolder.newFolder("datastore"), "test_prefs.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = dsScope,
            produceFile = { dsFile },
        )
        val repository = HyloPreferencesRepository(dataStore)

        repository.preferences.test {
            assertEquals(
                UserPreferences(
                    themeMode = ThemeMode.SYSTEM,
                    paletteSource = PaletteSourceMode.AGENT_SEED,
                    amoledDark = false,
                    calmerMotion = false,
                ),
                awaitItem(),
            )

            repository.setThemeMode(ThemeMode.DARK)
            assertEquals(ThemeMode.DARK, awaitItem().themeMode)

            repository.setPaletteSource(PaletteSourceMode.DYNAMIC_WALLPAPER)
            assertEquals(PaletteSourceMode.DYNAMIC_WALLPAPER, awaitItem().paletteSource)

            repository.setAmoledDark(true)
            assertTrue(awaitItem().amoledDark)

            repository.setCalmerMotion(true)
            val finalSnapshot = awaitItem()
            assertEquals(
                UserPreferences(
                    themeMode = ThemeMode.DARK,
                    paletteSource = PaletteSourceMode.DYNAMIC_WALLPAPER,
                    amoledDark = true,
                    calmerMotion = true,
                ),
                finalSnapshot,
            )

            cancelAndIgnoreRemainingEvents()
        }
    }

    private fun sampleMachine(
        id: String,
        name: String,
        isPrimary: Boolean,
        createdAt: Long = 1_000L,
    ): MachineEntity = MachineEntity(
        machineId = id,
        displayName = name,
        baseUrl = "https://$id.snakepit.us",
        authKind = AuthKind.NATIVE_PKCE,
        authProviderName = "nous",
        allowPrivateCleartext = false,
        activeProfileName = "default",
        isPrimary = isPrimary,
        lastConnectedAtEpochMs = null,
        createdAtEpochMs = createdAt,
    )

    private fun sampleProfile(
        machineId: String,
        profileName: String,
    ): AgentProfileEntity = AgentProfileEntity(
        machineId = machineId,
        profileName = profileName,
        displayName = profileName.replaceFirstChar { it.uppercase() },
        description = "Profile $profileName",
        modelName = "claude-opus-4-7",
        providerName = "anthropic",
        seedColorArgb = AgentIdentityDefaults.defaultSeedArgbForProfile(profileName),
        shapeId = AgentIdentityDefaults.defaultShapeIdForProfile(profileName),
        isActiveOnHost = true,
        updatedAtEpochMs = 1_000L,
    )
}
