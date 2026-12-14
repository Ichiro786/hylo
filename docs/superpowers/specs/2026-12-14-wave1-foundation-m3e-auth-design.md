# Wave 1 Design Specification: Foundation, M3 Expressive System & Canonical Gateway Auth

- **Date:** 2026-12-14
- **Project:** Hylo (`us.snakepit.hylo`)
- **Scope:** Wave 1 of 5 (see `docs/ROADMAP.md`)
- **Status:** Approved

---

## 1. Purpose & Success Criteria

Wave 1 establishes Hylo's multi-module Android architecture, Material 3 Expressive (`1.5.0`) design system, cryptographic credential storage, RFC 8252 Native PKCE + Session Token authentication against the Hermes Gateway Webapp, and resilient `/api/ws` (`hermes-gateway-v1`) connection engine inside an adaptive four-hub Studio Deck shell.

Wave 1 succeeds when:
1. All six Gradle modules compile cleanly against `compileSdk = 36` on JDK 21 and pass unit + Robolectric Compose tests in isolated invocations.
2. `HyloExpressiveTheme` renders light, dark, AMOLED, dynamic, and per-agent HCT palettes passing automated WCAG AA (`>= 4.5:1`) and light-container AAA (`>= 7.0:1`) contrast assertions, with variable `GoogleSansFlex` typography and a working `Calmer Motion` switch.
3. A user can add a Hermes Gateway Webapp host (`https://` tunnel/LAN or explicit opt-in private-IP `http://`), authenticate via RFC 8252 Chrome Custom Tab PKCE (covering Nous OAuth, Self-Hosted OIDC, and brokered Password login) or Deployment Session Token, mint a single-use `/api/auth/ws-ticket`, complete the `/api/ws` subprotocol upgrade + `client.hello` handshake, see live Machine + Agent status in the Studio Deck shell, and switch active Agent profiles with live per-agent M3E chromatic theming.

---

## 2. Numbered Architectural Decisions

- **D1 (Canonical Gateway Webapp Exclusivity):** Hylo targets only the Hermes Gateway Webapp (`hermes webapp` / `hermes gateway`), speaking `hermes-gateway-v1` over `/api/ws` and Webapp REST endpoints (`/auth/*`, `/api/*`). No legacy `hermes dashboard` (`:9119`), `hermes serve`, or `:8642` compatibility shims are included.
- **D2 (Pinned Toolchain & One-Way Module Graph):**
  - Gradle `8.14.6`, AGP `8.13.2`, Kotlin `2.3.20`, KSP `2.3.15`, Hilt `2.59.2`, Compose BOM `2026.12.00` (`androidx.compose.material3:material3:1.5.0`), MaterialKolor `4.1.1`, Room `2.7.2` + `sqlite-bundled:2.5.2`, OkHttp `4.12.0`, `kotlinx-serialization-json:1.9.0`, `kotlinx-coroutines:1.10.2`, `androidx.browser:browser:1.10.0`, Robolectric `4.18.1`, Turbine `1.2.1`.
  - Android SDK targets: `minSdk = 29`, `targetSdk = 36`, `compileSdk = 36`, `jvmTarget = 17` (executed under JDK 21).
  - Module graph:
    - `:core:protocol` (pure Kotlin/JVM library; zero Android dependencies)
    - `:core:designsystem` (Compose UI + M3E 1.5.0 + MaterialKolor; depends on nothing in project)
    - `:core:security` (Android library: Keystore, PKCE loopback server, IP validator; depends on `:core:protocol`)
    - `:core:database` (Android library: Room DB, entities, DAOs, DataStore preferences; depends on `:core:protocol`)
    - `:core:network` (Android library: OkHttp REST client + `/api/ws` JSON-RPC engine; depends on `:core:protocol`, `:core:security`, `:core:database`)
    - `:app` (Android application: Hilt wiring, `MainActivity`, Studio Deck shell, Onboarding/Connection screens; depends on all `:core:*` modules)
- **D3 (`HyloExpressiveTheme` & Three-Tier HCT Palette Engine):**
  - Wraps `MaterialExpressiveTheme(colorScheme, motionScheme, shapes, typography)`.
  - Supports three palette sources: `PaletteSource.Dynamic` (Android 12+ system wallpaper, falling back to `Signature` on API 29-30), `PaletteSource.Signature` (static Hylo cobalt-violet HCT seed `#4B5CC4`), and `PaletteSource.AgentSeed(argb)` (derives an HCT tonal scheme via `MaterialKolor` `rememberDynamicColorScheme` / `dynamicColorScheme` from the active Agent's chosen seed color).
  - Light schemes enforce M3E tone-30 `onPrimaryContainer`, `onSecondaryContainer`, `onTertiaryContainer`, and `onErrorContainer` over tone-90 containers (`>= 7.0:1` contrast). Dark schemes support an optional `amoledBlack` override (`background = #000000`, `surface = #000000`, `surfaceContainerLow = #0A0A0C`) while preserving container contrast `>= 4.5:1`.
- **D4 (Variable Typography & 30-Style `*Emphasized` Scale):**
  - Bundles `GoogleSansFlex.ttf` (OFL variable font) and `JetBrainsMono-Regular.ttf` / `JetBrainsMono-Medium.ttf` in `:core:designsystem/src/main/res/font/` (or `assets/fonts/` for `FontVariation.Settings`).
  - Populates all 15 baseline M3 styles (`wdth = 100f`, `wght = 400..500`) and all 15 `*Emphasized` twins (`display*Emphasized` and `headline*Emphasized` at `wght = 800, wdth = 125f, ROND = 80f`; `title*Emphasized`, `body*Emphasized`, and `label*Emphasized` at `wght = 650..700, wdth = 100f`) with identical `fontSize` and `lineHeight` per pair so emphasis switches never shift layout metrics.
- **D5 (Motion Physics & `Calmer Motion` Accessibility):**
  - `HyloExpressiveTheme(calmerMotion: Boolean)` passes `MotionScheme.standard()` when `calmerMotion == true` and `MotionScheme.expressive()` otherwise.
  - Helper tokens in `HyloMotion` expose `spatialFast()`, `spatialDefault()`, `spatialSlow()` (for movement/morphs) and `effectsFast()`, `effectsDefault()`, `effectsSlow()` (damping `1.0`, for color/alpha).
- **D6 (`@ExperimentalMaterial3ExpressiveApi` Quarantine):**
  - Only `ExpressivePrimitives.kt` in `:core:designsystem` may opt into `@ExperimentalMaterial3ExpressiveApi`. It exports stable domain wrappers: `AgentPolygonAvatar` (mapping an `AgentShapeId` enum of 12 curated `MaterialShapes` polygons such as `Cookie9Sided`, `Sunny`, `SoftBurst`, `Clover4Leaf`, `Gem`, `Pill`, `Pentagon`, `Arch` with optional `Morph` animation on active state), `HyloLoadingIndicator`, and `HyloContainedLoadingIndicator`.
- **D7 (Host Discovery & Pre-Auth Probe):**
  - Normalize user-entered host URL (strip trailing slashes, reject URL userinfo/fragments/query strings).
  - Probe `GET /api/status` (public endpoint) and `GET /api/auth/providers`.
  - Branch auth mode from `/api/auth/providers`:
    - Non-empty `providers` list -> offer interactive **Native Sign-In** per provider (`nous`, `self-hosted`, `basic` password).
    - Empty `providers` list -> offer **Deployment Session Token** sign-in (`HERMES_DASHBOARD_SESSION_TOKEN`).
- **D8 (Unified RFC 8252 Loopback Native PKCE Broker):**
  - Because `hermes_cli/dashboard_auth/routes.py` validates `redirect_uri` strictly against `http://127.0.0.1:<port>/...` or `http://[::1]:<port>/...` and marks standalone Bearer tokens valid via `webapp_sign_in.gave_native_app()` only on `POST /auth/native/token`, Hylo uses RFC 8252 loopback PKCE for all interactive providers (including `supports_password = true`).
  - `LoopbackPkceServer` binds `ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))` with a 10-minute timeout, generates a 32-byte random `code_verifier` (base64url no-pad), computes `code_challenge = S256(code_verifier)`, and generates a 32-byte `state`.
  - Launches a Chrome Custom Tab (`CustomTabsIntent`) to `{baseUrl}/auth/native/authorize?provider={id}&code_challenge={cc}&code_challenge_method=S256&redirect_uri=http://127.0.0.1:{port}/cb&state={state}`.
  - When `GET /cb?code=...&state=...` arrives on the loopback socket, `LoopbackPkceServer` verifies `state` in constant time, responds with minimal HTML containing an immediate `intent://auth-complete#Intent;scheme=hylo;package=us.snakepit.hylo;end` deep-link bounce (plus a fallback "Return to Hylo" button) to foreground `MainActivity`, closes the `ServerSocket`, and calls `POST /auth/native/token` (`{"code": code, "code_verifier": verifier}`) to receive `{access_token, refresh_token, token_type, expires_at, provider, user_id}`.
- **D9 (Deployment Session Token Mode):**
  - Accepts a user-pasted token inside a `FLAG_SECURE`-guarded sheet, stores it in `KeystoreCredentialVault`, and validates it against `GET /api/auth/me` with `Authorization: Bearer <token>`. On non-200, purges the stored candidate immediately.
- **D10 (Singleflight Token Refresh & Terminal Expiry Fencing):**
  - `TokenRefreshCoordinator` guards `POST /auth/native/refresh` (`{"refresh_token": rt, "provider": provider}`) behind a `Mutex` so concurrent `401` responses share one rotation flight.
  - `200 OK` atomically rotates both `access_token` and `refresh_token` in `KeystoreCredentialVault`.
  - `401` (`session_expired`) clears the machine's access/refresh tokens and transitions the machine's connection state to `ConnectionStatus.ReauthRequired` without deleting the saved `MachineEntity` or cached Room transcripts. `503` (upstream IdP temporarily unreachable) preserves tokens and schedules backoff retry.
- **D11 (Network Hardening & Private-IP Cleartext Policy):**
  - Because Android's declarative `network_security_config.xml` has no CIDR syntax for RFC1918, IPv6 ULA (`fc00::/7`), or Tailscale CGNAT (`100.64.0.0/10`) IP literals and OkHttp 4.12 queries `Platform.isCleartextTrafficPermitted`, `network_security_config.xml` sets `<base-config cleartextTrafficPermitted="true" />` at the OS layer while Hylo enforces its fail-closed cleartext policy in the shared OkHttp stack (`EndpointSecurityValidator` + `CleartextEnforcingInterceptor` + `CleartextEnforcingDns` + `CleartextPeerVerificationInterceptor`): `https://` is always allowed; `http://` / `ws://` is permitted only when `MachineEntity.allowPrivateCleartext == true` (explicitly tagged via `CleartextRequestPolicy`) AND every DNS-resolved `InetAddress` for the host — verified both pre-flight and at OkHttp connect-time DNS resolution to defeat DNS-rebinding TOCTOU — falls inside loopback (`127.0.0.0/8`, `::1`), RFC1918 (`10.0.0.0/8`, `172.16.0.0/12`, `192.168.0.0/16`), IPv6 ULA (`fc00::/7`), or Tailscale CGNAT (`100.64.0.0/10`). Unopted or public-IP cleartext requests fail closed before opening a socket.
  - OkHttp disables redirects (`followRedirects(false)`, `followSslRedirects(false)`) on all authenticated REST and ticket calls so Bearer headers never leak across a redirect.
  - `MachineEntity` supports optional custom headers (e.g., Cloudflare Access `CF-Access-Client-Id` / `CF-Access-Client-Secret` stored in Keystore, never Room).
- **D12 (Keystore AES-GCM Credential Vault & Zero-Secret Database):**
  - `KeystoreCredentialVault` encrypts per-machine secrets (`access_token`, `refresh_token`, `session_token`, custom header values) using an Android Keystore `AES/GCM/NoPadding` 256-bit master key into a private file (`noBackupFilesDir`), with an injectable `CredentialVault` interface for deterministic JVM tests.
  - `AndroidManifest.xml` sets `android:allowBackup="false"`. Room entities never store tokens, PKCE verifiers, or tickets, and all DTOs containing secrets override `toString()` with `[REDACTED]`.
- **D13 (Strict Null-Omitting JSON-RPC 2.0 Framing):**
  - `:core:protocol` configures `HyloJson` with `ignoreUnknownKeys = true`, `encodeDefaults = true`, and `explicitNulls = false` so optional request fields are omitted rather than serialized as `null` (satisfying `tui_gateway`'s Pydantic `extra="forbid"` / non-null optional checks).
  - Unrecognized incoming server events decode into `GatewayEvent.Unknown(name, rawPayload)` so newer gateway builds never crash the socket loop. Unknown `server_requests` answer JSON-RPC error `-32601` immediately per `programmatic-integration.md`.
- **D14 (WebSocket Subprotocol Ticket Upgrade & `client.hello` Bootstrap):**
  - For each WebSocket connection attempt, `GatewaySessionEngine` calls `POST /api/auth/ws-ticket` to obtain `{ticket, ttl_seconds}` and immediately dials `wss://{host}/api/ws` (or `ws://` when `D11` passes) with header `Sec-WebSocket-Protocol: hermes-gateway-v1, hermes-gateway-ticket.{ticket}`.
  - Upon receiving `gateway.ready`, inspects `resumed_handshake`:
    - If `true`, sends `client.hello({"capabilities": {"server_requests": true}, "watermarks": ..., "session_epochs": ...})`.
    - If `false` or if `client.hello` answers `-32601`, sends `client.capabilities({"server_requests": true})` on the same socket.
  - Fetches `runtime.describe` and `profiles.list` (`GET /api/profiles` + `profiles.list` RPC) to hydrate available Agent profiles into Room.
  - Maintains heartbeat liveness via `ping` every 25 seconds and reconnects with capped exponential backoff (`500ms` -> `30s` + 20% jitter). Close code `4401` triggers `D10` refresh before redialing.
- **D15 (Adaptive Studio Deck Shell & Detached M3E Top Bar):**
  - Uses `currentWindowAdaptiveInfo()` (`WindowWidthSizeClass`):
    - `COMPACT`: bottom `ShortNavigationBar` with four destinations (`Chats`, `Agents`, `Routines`, `Host`).
    - `MEDIUM` / `EXPANDED`: left `WideNavigationRail` with `rememberWideNavigationRailState()` collapse/expand toggle and two-pane content readiness.
  - Top bar uses M3E detached layout: leading Machine Connection pill (live spring-animated status dot + machine name), center hub title / search trigger (`titleLargeEmphasized`), trailing active Agent `AgentPolygonAvatar` button opening a quick Agent Switcher bottom sheet (tapping an agent switches active profile scope and morphs the app's HCT accent palette smoothly via `effectsDefault()`).
- **D16 (Non-Blocking Error Banner & Wave 1 Test Gate):**
  - When no machines exist, `AppRoot` shows the expressive Welcome & Add Machine onboarding flow.
  - Once at least one machine exists, `AppRoot` always renders the Studio Deck shell; offline, reconnecting, or `ReauthRequired` states appear as an inline tonal status banner below the top bar with a one-tap `Reconnect` or `Sign in again` action while cached agents and settings remain accessible.
  - Every module carries unit tests; `:core:designsystem` and `:app` carry Robolectric Compose tests verifying contrast ratios, motion scheme toggling, compact-vs-expanded navigation rail switching, 48dp minimum touch targets, and onboarding validation.

---

## 3. Component & Data Flow Summary

```
User -> OnboardingScreen (enter https://hermes.example.com)
     -> OnboardingViewModel -> GatewayProbeClient.probe()
        ├─ GET /api/status
        └─ GET /api/auth/providers
     -> [Interactive Provider Selected]
        ├─ LoopbackPkceServer.start() on 127.0.0.1:<ephemeralPort>
        ├─ Custom Tab -> /auth/native/authorize?...&redirect_uri=http://127.0.0.1:<port>/cb
        ├─ LoopbackPkceServer receives ?code & ?state -> HTML intent bounce to MainActivity
        ├─ POST /auth/native/token -> {access_token, refresh_token, expires_at}
        └─ KeystoreCredentialVault.saveTokens(machineId, ...) + MachineDao.upsert(machine)
     -> GatewaySessionEngine.connect(machineId)
        ├─ POST /api/auth/ws-ticket -> single-use ticket
        ├─ WS /api/ws [Sec-WebSocket-Protocol: hermes-gateway-v1, hermes-gateway-ticket.<ticket>]
        ├─ <- gateway.ready
        ├─ -> client.hello(capabilities={server_requests=true}) [fallback: client.capabilities]
        ├─ -> runtime.describe + profiles.list
        └─ AgentProfileDao.replaceForMachine(...) -> StudioDeckShell renders live state & Agent HCT theme
```

---

## 4. Database Schema (`:core:database`, Room v1)

1. **`machines` (`MachineEntity`):**
   - `machineId: String` (UUID PK)
   - `displayName: String`
   - `baseUrl: String` (canonical normalized origin, e.g. `https://hermes.snakepit.us`)
   - `authKind: AuthKind` (`NATIVE_PKCE`, `SESSION_TOKEN`, `LOOPBACK_OPEN`)
   - `authProviderName: String` (`nous`, `self-hosted`, `basic`, `session-token`, etc.)
   - `allowPrivateCleartext: Boolean`
   - `activeProfileName: String` (default `"default"`)
   - `isPrimary: Boolean`
   - `lastConnectedAtEpochMs: Long?`
   - `createdAtEpochMs: Long`
2. **`agent_profiles` (`AgentProfileEntity`, composite PK `(machineId, profileName)` with FK cascade on `machines`):**
   - `machineId: String`
   - `profileName: String`
   - `displayName: String`
   - `description: String`
   - `modelName: String`
   - `providerName: String`
   - `seedColorArgb: Int` (deterministic default hashed from `profileName` across 8 curated vibrant HCT seeds, user-overridable)
   - `shapeId: String` (maps to `AgentShapeId`, deterministic default per profile, user-overridable)
   - `isActiveOnHost: Boolean`
   - `updatedAtEpochMs: Long`
3. **`UserPreferences` (Jetpack DataStore Preferences):**
   - `themeMode`: `SYSTEM` | `LIGHT` | `DARK`
   - `paletteSource`: `AGENT_SEED` (default) | `DYNAMIC_WALLPAPER` | `HYLO_SIGNATURE`
   - `amoledDark`: `Boolean` (default `false`)
   - `calmerMotion`: `Boolean` (default `false`)

---

## 5. Error Handling Matrix

| Failure Condition | Layer | Behavior |
| :--- | :--- | :--- |
| Cleartext `http://` URL without private-IP opt-in or resolving to public IP | `:core:security` | Refused pre-flight with field-attached error explaining HTTPS requirement / private-LAN opt-in (`SemanticsPropertyReceiver.error`). |
| `/api/status` unreachable / TLS error / DNS failure | `:core:network` | Typed `GatewayNetworkError` surfaced inline on connection card with exact diagnostic (TLS, DNS, timeout, HTTP status). |
| User closes Chrome Custom Tab mid-login or PKCE 10m timeout expires | `:core:security` | `LoopbackPkceServer` closes socket cleanly; Onboarding returns to idle with "Sign-in cancelled" snackbar and retry button. |
| Access token expired (`401` on REST or `/api/auth/ws-ticket`) | `:core:network` | `TokenRefreshCoordinator` runs singleflight `POST /auth/native/refresh`; replays original request transparently on `200`. |
| Refresh token revoked/expired (`401 session_expired`) or WS `4401` after refresh | `:core:network` | Clears vault tokens for that machine, sets `ConnectionStatus.ReauthRequired`, renders inline "Sign in again" banner in Studio Deck. |
| Unknown JSON-RPC `server_request` received in Wave 1 (before Wave 2 UI cards) | `:core:network` | Immediately responds with JSON-RPC error `{code: -32601, message: "not implemented yet"}` so the agent never stalls waiting for a timeout. |
| Gateway older than `client.hello` answers `-32601` | `:core:network` | Transparently falls back on the same WebSocket to `client.capabilities({server_requests: true})` + `runtime.describe`. |
