package us.snakepit.hylo.ui.onboarding

import us.snakepit.hylo.core.network.GatewayHostProbe
import us.snakepit.hylo.core.protocol.AuthProviderDescriptor

object OnboardingTestTags {
    const val HERO_CARD = "onboarding_hero_card"
    const val HERO_LOADER = "onboarding_hero_loader"
    const val URL_INPUT = "gateway_url_input"
    const val URL_ERROR_TEXT = "gateway_url_error"
    const val DISPLAY_NAME_INPUT = "machine_display_name_input"
    const val ADVANCED_NETWORK_TOGGLE = "toggle_advanced_network_options"
    const val ALLOW_CLEARTEXT_SWITCH = "allow_private_cleartext_switch"
    const val CHECK_HOST_BUTTON = "check_host_button"
    const val BATTERY_OPTIMIZATION_CARD = "onboarding_battery_optimization_card"
    const val BATTERY_OPTIMIZATION_BUTTON = "onboarding_battery_optimization_button"
    const val PROBE_ERROR_CARD = "onboarding_probe_error_card"
    const val PROVIDER_CARD_PREFIX = "provider_card_"
    const val CANCEL_PKCE_BUTTON = "cancel_pkce_button"
    const val OPEN_SESSION_TOKEN_SHEET_BUTTON = "open_session_token_sheet_button"
    const val SESSION_TOKEN_INPUT = "session_token_input"
    const val VERIFY_SESSION_TOKEN_BUTTON = "verify_session_token_button"
    const val DISMISS_SESSION_TOKEN_SHEET_BUTTON = "dismiss_session_token_sheet_button"
}

data class OnboardingProviderPresentation(
    val title: String,
    val subtitle: String,
)

fun AuthProviderDescriptor.toOnboardingPresentation(): OnboardingProviderPresentation {
    val normalized = name.trim().lowercase()
    return when {
        normalized == "nous" -> OnboardingProviderPresentation(
            title = "Nous Account",
            subtitle = "Sign in via Chrome Custom Tab (PKCE)",
        )
        normalized == "self-hosted" || normalized == "oidc" -> OnboardingProviderPresentation(
            title = "Self-hosted OIDC",
            subtitle = "Single sign-on via gateway identity provider",
        )
        normalized == "basic" || supportsPassword -> OnboardingProviderPresentation(
            title = "Gateway password",
            subtitle = "Brokered via native loopback PKCE",
        )
        else -> OnboardingProviderPresentation(
            title = displayName.ifBlank { name },
            subtitle = "Sign in via Chrome Custom Tab (PKCE)",
        )
    }
}

/**
 * Immutable UI state for Gateway Onboarding & Re-authentication (`D7`, `D8`, `D9`, `D11`, `D12`).
 *
 * Redacts [sessionTokenInput] in [toString] so typed or pasted credentials never enter logs.
 */
data class OnboardingUiState(
    val reauthMachineId: String? = null,
    val urlInput: String = "",
    val displayNameInput: String = "",
    val allowPrivateCleartext: Boolean = false,
    val advancedOptionsExpanded: Boolean = false,
    val urlError: String? = null,
    val isProbing: Boolean = false,
    val probeError: String? = null,
    val probedHost: GatewayHostProbe? = null,
    val isAuthenticating: Boolean = false,
    val activeAuthProvider: AuthProviderDescriptor? = null,
    val isSessionTokenSheetOpen: Boolean = false,
    val sessionTokenInput: String = "",
    val sessionTokenVisible: Boolean = false,
    val sessionTokenError: String? = null,
    val statusNotice: String? = null,
    val lastAttemptedProvider: AuthProviderDescriptor? = null,
    val completedMachineId: String? = null,
) {
    override fun toString(): String =
        "OnboardingUiState(reauthMachineId=$reauthMachineId, urlInput=$urlInput, " +
            "displayNameInput=$displayNameInput, allowPrivateCleartext=$allowPrivateCleartext, " +
            "advancedOptionsExpanded=$advancedOptionsExpanded, urlError=$urlError, " +
            "isProbing=$isProbing, probeError=$probeError, probedHost=$probedHost, " +
            "isAuthenticating=$isAuthenticating, activeAuthProvider=$activeAuthProvider, " +
            "isSessionTokenSheetOpen=$isSessionTokenSheetOpen, sessionTokenInput=[REDACTED], " +
            "sessionTokenVisible=$sessionTokenVisible, sessionTokenError=$sessionTokenError, " +
            "statusNotice=$statusNotice, completedMachineId=$completedMachineId)"
}
