package us.snakepit.hylo.core.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

@Serializable
data class SkinPayload(
    val name: String = "",
    val description: String = "",
    val colors: Map<String, String> = emptyMap(),
    @SerialName("light_colors") val lightColors: Map<String, String> = emptyMap(),
    @SerialName("dark_colors") val darkColors: Map<String, String> = emptyMap(),
    val branding: Map<String, String> = emptyMap(),
    @SerialName("banner_logo") val bannerLogo: String = "",
    @SerialName("banner_hero") val bannerHero: String = "",
    @SerialName("tool_prefix") val toolPrefix: String = "",
    @SerialName("help_header") val helpHeader: String = "",
    val profile: String? = null,
)

@Serializable
data class GatewayReadyPayload(
    val skin: SkinPayload = SkinPayload(),
    @SerialName("change_events") val changeEvents: Boolean = false,
    @SerialName("replay_epoch") val replayEpoch: String = "",
    val heartbeat: Boolean? = null,
    @SerialName("session_authority") val sessionAuthority: Boolean? = null,
    @SerialName("skin_etag") val skinEtag: String = "",
    @SerialName("skin_profile") val skinProfile: String? = null,
    @SerialName("profile_skins") val profileSkins: Map<String, SkinPayload>? = null,
    @SerialName("resumed_handshake") val resumedHandshake: Boolean? = null,
)

sealed interface GatewayEvent {
    val eventName: String

    data class GatewayReady(
        val payload: GatewayReadyPayload,
    ) : GatewayEvent {
        override val eventName: String = EVENT_GATEWAY_READY
    }

    data class SkinChanged(
        val payload: SkinPayload,
    ) : GatewayEvent {
        override val eventName: String = EVENT_SKIN_CHANGED
    }

    data class Unknown(
        val name: String,
        val rawPayload: JsonElement,
    ) : GatewayEvent {
        override val eventName: String
            get() = name
    }

    companion object {
        const val EVENT_GATEWAY_READY: String = "gateway.ready"
        const val EVENT_SKIN_CHANGED: String = "skin.changed"
    }
}

fun decodeGatewayEvent(
    eventName: String,
    payloadElement: JsonElement,
    json: Json = HyloJson,
): GatewayEvent = when (eventName) {
    GatewayEvent.EVENT_GATEWAY_READY -> GatewayEvent.GatewayReady(
        payload = json.decodeFromJsonElement(GatewayReadyPayload.serializer(), payloadElement),
    )
    GatewayEvent.EVENT_SKIN_CHANGED -> GatewayEvent.SkinChanged(
        payload = json.decodeFromJsonElement(SkinPayload.serializer(), payloadElement),
    )
    else -> GatewayEvent.Unknown(
        name = eventName,
        rawPayload = payloadElement,
    )
}
