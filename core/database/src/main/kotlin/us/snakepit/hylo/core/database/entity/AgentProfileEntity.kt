package us.snakepit.hylo.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import us.snakepit.hylo.core.protocol.ProfileDescriptor

/**
 * Deterministic defaults for per-Agent HCT seed color and MaterialShapes polygon ID,
 * aligned with Hylo Wave 1 Atelier Switchboard tokens (`docs/creative/DIRECTION-wave1-m3e.md`).
 */
object AgentIdentityDefaults {
    const val IRIS_RELAY_ARGB: Int = 0xFF6246EA.toInt()
    const val COPPER_SPARK_ARGB: Int = 0xFFD15B24.toInt()
    const val OCHRE_SIGNAL_ARGB: Int = 0xFFB86B00.toInt()
    const val MOSS_STUDIO_ARGB: Int = 0xFF4B7A1F.toInt()
    const val JADE_CANOPY_ARGB: Int = 0xFF1F7A5A.toInt()
    const val PETROL_TEAL_ARGB: Int = 0xFF007A87.toInt()
    const val PLUM_EDITORIAL_ARGB: Int = 0xFF9E2A6B.toInt()
    const val SLATE_DAEMON_ARGB: Int = 0xFF4F5D75.toInt()

    val CuratedSeedArgbs: List<Int> = listOf(
        IRIS_RELAY_ARGB,
        COPPER_SPARK_ARGB,
        OCHRE_SIGNAL_ARGB,
        MOSS_STUDIO_ARGB,
        JADE_CANOPY_ARGB,
        PETROL_TEAL_ARGB,
        PLUM_EDITORIAL_ARGB,
        SLATE_DAEMON_ARGB,
    )

    const val DEFAULT_SHAPE_ID: String = "COOKIE_9"

    val CuratedShapeIds: List<String> = listOf(
        "COOKIE_9",
        "SUNNY",
        "SOFT_BURST",
        "CLOVER_4",
        "PILL",
        "PENTAGON",
        "GEM",
        "ARCH",
        "OVAL",
        "SLANTED",
        "FLOWER",
        "HEART",
    )

    fun defaultSeedArgbForProfile(profileName: String): Int {
        if (profileName == MachineEntity.DEFAULT_PROFILE_NAME) {
            return IRIS_RELAY_ARGB
        }
        val bucket = (profileName.hashCode() and Int.MAX_VALUE) % CuratedSeedArgbs.size
        return CuratedSeedArgbs[bucket]
    }

    fun defaultShapeIdForProfile(profileName: String): String {
        if (profileName == MachineEntity.DEFAULT_PROFILE_NAME) {
            return DEFAULT_SHAPE_ID
        }
        val bucket = (profileName.hashCode() and Int.MAX_VALUE) % CuratedShapeIds.size
        return CuratedShapeIds[bucket]
    }
}

/**
 * Room v1 cached Agent profile for a paired machine (`Section 4`).
 * Composite primary key `(machineId, profileName)` with `ON DELETE CASCADE` on `machines`.
 */
@Entity(
    tableName = "agent_profiles",
    primaryKeys = ["machineId", "profileName"],
    foreignKeys = [
        ForeignKey(
            entity = MachineEntity::class,
            parentColumns = ["machineId"],
            childColumns = ["machineId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["machineId"]),
    ],
)
data class AgentProfileEntity(
    val machineId: String,
    val profileName: String,
    val displayName: String,
    val description: String,
    val modelName: String,
    val providerName: String,
    val seedColorArgb: Int,
    val shapeId: String,
    val isActiveOnHost: Boolean,
    val updatedAtEpochMs: Long,
) {
    companion object {
        fun fromProtocolDescriptor(
            machineId: String,
            descriptor: ProfileDescriptor,
            updatedAtEpochMs: Long = System.currentTimeMillis(),
        ): AgentProfileEntity {
            val resolvedDisplayName = descriptor.displayName.ifBlank {
                descriptor.name.replaceFirstChar { ch -> ch.uppercase() }
            }
            return AgentProfileEntity(
                machineId = machineId,
                profileName = descriptor.name,
                displayName = resolvedDisplayName,
                description = descriptor.description,
                modelName = descriptor.model.orEmpty(),
                providerName = descriptor.provider.orEmpty(),
                seedColorArgb = AgentIdentityDefaults.defaultSeedArgbForProfile(descriptor.name),
                shapeId = AgentIdentityDefaults.defaultShapeIdForProfile(descriptor.name),
                isActiveOnHost = descriptor.gatewayRunning || descriptor.isDefault,
                updatedAtEpochMs = updatedAtEpochMs,
            )
        }
    }
}
