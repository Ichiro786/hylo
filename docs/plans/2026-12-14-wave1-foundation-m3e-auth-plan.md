# Hylo Wave 1: Foundation, M3E Design System & Gateway Auth Implementation Plan

> **For Hermes:** Use subagent-driven-development skill to implement this plan task-by-task.

**Goal:** Scaffold the six-module Hylo Android repository (`us.snakepit.hylo`), ship the Jetpack Compose Material 3 Expressive (`1.5.0`) design system with automated WCAG contrast verification, implement RFC 8252 Native PKCE + Deployment Session Token authentication and the `/api/ws` (`hermes-gateway-v1`) connection engine, and wire the adaptive four-hub Studio Deck shell.

**Architecture:** Clean one-way multi-module Android architecture (`:core:protocol`, `:core:designsystem`, `:core:security`, `:core:database`, `:core:network`, `:app`) governed by `docs/superpowers/specs/2026-12-14-wave1-foundation-m3e-auth-design.md` (`D1`-`D16`). Pure wire contracts and Keystore/cleartext boundaries are isolated from Compose UI so every module verifies via fast JVM or Robolectric unit tests.

**Tech Stack:** Kotlin `2.3.20`, KSP `2.3.15`, AGP `8.13.2`, Gradle `8.14.6`, JDK `21`, Compose BOM `2026.12.00` (`androidx.compose.material3:material3:1.5.0`), MaterialKolor `4.1.1`, Hilt `2.59.2`, Room `2.7.2` + `sqlite-bundled:2.5.2`, DataStore `1.1.7`, OkHttp `4.12.0`, `kotlinx-serialization-json:1.9.0`, `kotlinx-coroutines:1.10.2`, `androidx.browser:browser:1.10.0`, JUnit4, Robolectric `4.18.1`, Turbine `1.2.1`, MockWebServer `4.12.0`.

---

## Host Build & Gate Invariants

- **Pre-work baseline:** Greenfield repository (`0` source modules, `0` tests prior to Sub-Wave 1A).
- **Environment on every Gradle invocation (including `--stop`):**
  ```bash
  export JAVA_HOME="$HOME/.jdks/ms-21.0.9"
  export ANDROID_HOME="$HOME/Android/Sdk"
  ```
- **Resource cap (host also runs live services):** Always pass `--no-daemon --max-workers=1 -Dorg.gradle.parallel=false`. Run tests, assemble, and lint in **separate** `./gradlew` invocations so Robolectric Compose idle detection never flakes under concurrent dexing.
- **Git hygiene:** Task 1 writes `.gitignore` ignoring `build/`, `**/build/`, `.gradle/`, and `local.properties` **before** the first `./gradlew` invocation.

---

## Wave / Lane Structure for Subagent Execution

### Sub-Wave 1A: Multi-Module Gradle Scaffold & Font Assets (Serial Foundation)
- **Owned files:**
  - `.gitignore`, `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.properties`, `gradle/wrapper/gradle-wrapper.jar`, `gradle/libs.versions.toml`
  - `core/protocol/build.gradle.kts`
  - `core/designsystem/build.gradle.kts`, `core/designsystem/src/main/AndroidManifest.xml`, `core/designsystem/src/main/assets/fonts/GoogleSansFlex.ttf`, `core/designsystem/src/main/res/font/jetbrains_mono_regular.ttf`, `core/designsystem/src/main/res/font/jetbrains_mono_medium.ttf`
  - `core/security/build.gradle.kts`, `core/security/src/main/AndroidManifest.xml`
  - `core/database/build.gradle.kts`, `core/database/src/main/AndroidManifest.xml`
  - `core/network/build.gradle.kts`, `core/network/src/main/AndroidManifest.xml`
  - `app/build.gradle.kts`, `app/proguard-rules.pro`, `app/src/main/AndroidManifest.xml`, `app/src/main/res/xml/network_security_config.xml`, `app/src/main/res/values/strings.xml`, `app/src/main/kotlin/us/snakepit/hylo/HyloApplication.kt`
- **Gate:** `./gradlew help --no-daemon --max-workers=1 -Dorg.gradle.parallel=false` exits `0` and `git status --porcelain` shows zero untracked `build/` artifacts.

### Sub-Wave 1B: Core Domain Lanes (3 Parallel Lanes; read-only on `settings.gradle.kts` & `libs.versions.toml`)
- **Lane 1B-Design (`:core:designsystem`):**
  - **Owned files:** `core/designsystem/src/main/kotlin/us/snakepit/hylo/core/designsystem/**`, `core/designsystem/src/test/kotlin/us/snakepit/hylo/core/designsystem/**`
  - **Tasks:** Task 2, Task 3, Task 4
- **Lane 1B-ProtocolSecurity (`:core:protocol` + `:core:security`):**
  - **Owned files:** `core/protocol/src/main/kotlin/us/snakepit/hylo/core/protocol/**`, `core/protocol/src/test/kotlin/us/snakepit/hylo/core/protocol/**`, `core/security/src/main/kotlin/us/snakepit/hylo/core/security/**`, `core/security/src/test/kotlin/us/snakepit/hylo/core/security/**`
  - **Tasks:** Task 5, Task 6, Task 7
- **Lane 1B-Database (`:core:database`):**
  - **Owned files:** `core/database/src/main/kotlin/us/snakepit/hylo/core/database/**`, `core/database/src/test/kotlin/us/snakepit/hylo/core/database/**`, `core/database/schemas/**`
  - **Tasks:** Task 8
- **Gate:** `./gradlew :core:protocol:test :core:designsystem:testDebugUnitTest :core:security:testDebugUnitTest :core:database:testDebugUnitTest --no-daemon --max-workers=1 -Dorg.gradle.parallel=false` exits `0`.

### Sub-Wave 1C: Canonical Gateway REST, Refresh & WebSocket Engine (Serial Integration)
- **Owned files:** `core/network/src/main/kotlin/us/snakepit/hylo/core/network/**`, `core/network/src/test/kotlin/us/snakepit/hylo/core/network/**`
- **Tasks:** Task 9, Task 10
- **Gate:** `./gradlew :core:network:testDebugUnitTest --no-daemon --max-workers=1 -Dorg.gradle.parallel=false` exits `0`.

### Sub-Wave 1D: Adaptive Studio Deck Shell & Native Onboarding UI (Serial App Integration)
- **Owned files:** `app/src/main/kotlin/us/snakepit/hylo/**`, `app/src/test/kotlin/us/snakepit/hylo/**`
- **Tasks:** Task 11, Task 12
- **Gate (3 isolated stages):**
  1. `./gradlew :core:protocol:test :core:designsystem:testDebugUnitTest :core:security:testDebugUnitTest :core:database:testDebugUnitTest :core:network:testDebugUnitTest :app:testDebugUnitTest --no-daemon --max-workers=1 -Dorg.gradle.parallel=false`
  2. `./gradlew :app:assembleDebug --no-daemon --max-workers=1 -Dorg.gradle.parallel=false`
  3. `./gradlew :app:lintDebug --no-daemon --max-workers=1 -Dorg.gradle.parallel=false`

---

### Task 1: Multi-Module Gradle Scaffold, Network Security Config & OFL Font Assets

**Objective:** Create the root Gradle `8.14.6` build, version catalog, `.gitignore`, network security config (`D11`, `D12`), bundled OFL fonts (`GoogleSansFlex.ttf`, `JetBrainsMono`), and six module `build.gradle.kts` files (`D2`).

**Files:**
- Create: `.gitignore`
- Create: `gradle/libs.versions.toml`
- Create: `settings.gradle.kts`
- Create: `build.gradle.kts`
- Create: `gradle.properties`
- Create: `core/protocol/build.gradle.kts`
- Create: `core/designsystem/build.gradle.kts`
- Create: `core/security/build.gradle.kts`
- Create: `core/database/build.gradle.kts`
- Create: `core/network/build.gradle.kts`
- Create: `app/build.gradle.kts`
- Create: `app/src/main/res/xml/network_security_config.xml`
- Create: `app/src/main/AndroidManifest.xml`
- Create: `app/src/main/kotlin/us/snakepit/hylo/HyloApplication.kt`

**Step 1: Write `.gitignore` and `gradle/libs.versions.toml`**

```gitignore
.gradle/
build/
**/build/
local.properties
*.iml
.idea/
*.jks
*.keystore
```

```toml
[versions]
agp = "8.13.2"
kotlin = "2.3.20"
ksp = "2.3.15"
composeBom = "2026.12.00"
material3 = "1.5.0"
material3Adaptive = "1.3.0"
materialKolor = "4.1.1"
hilt = "2.59.2"
hiltNavigationCompose = "1.2.0"
room = "2.7.2"
sqliteBundled = "2.5.2"
datastore = "1.1.7"
okhttp = "4.12.0"
coroutines = "1.10.2"
serialization = "1.9.0"
browser = "1.10.0"
lifecycle = "2.9.0"
activityCompose = "1.10.1"
navigationCompose = "2.9.6"
coreKtx = "1.16.0"
junit4 = "4.13.2"
robolectric = "4.18.1"
turbine = "1.2.1"
androidxTestCore = "1.6.1"

[libraries]
androidx-core-ktx = { group = "androidx.core", name = "core-ktx", version.ref = "coreKtx" }
androidx-activity-compose = { group = "androidx.activity", name = "activity-compose", version.ref = "activityCompose" }
androidx-browser = { group = "androidx.browser", name = "browser", version.ref = "browser" }
androidx-lifecycle-runtime-compose = { group = "androidx.lifecycle", name = "lifecycle-runtime-compose", version.ref = "lifecycle" }
androidx-lifecycle-viewmodel-compose = { group = "androidx.lifecycle", name = "lifecycle-viewmodel-compose", version.ref = "lifecycle" }
androidx-navigation-compose = { group = "androidx.navigation", name = "navigation-compose", version.ref = "navigationCompose" }
androidx-compose-bom = { group = "androidx.compose", name = "compose-bom", version.ref = "composeBom" }
androidx-compose-ui = { group = "androidx.compose.ui", name = "ui" }
androidx-compose-ui-graphics = { group = "androidx.compose.ui", name = "ui-graphics" }
androidx-compose-ui-tooling = { group = "androidx.compose.ui", name = "ui-tooling" }
androidx-compose-ui-tooling-preview = { group = "androidx.compose.ui", name = "ui-tooling-preview" }
androidx-compose-ui-test-junit4 = { group = "androidx.compose.ui", name = "ui-test-junit4" }
androidx-compose-ui-test-manifest = { group = "androidx.compose.ui", name = "ui-test-manifest" }
androidx-compose-material3 = { group = "androidx.compose.material3", name = "material3", version.ref = "material3" }
androidx-compose-material3-windowsize = { group = "androidx.compose.material3", name = "material3-window-size-class", version.ref = "material3" }
androidx-compose-material3-adaptive = { group = "androidx.compose.material3.adaptive", name = "adaptive", version.ref = "material3Adaptive" }
androidx-compose-material-icons-extended = { group = "androidx.compose.material", name = "material-icons-extended" }
material-kolor = { group = "com.materialkolor", name = "material-kolor", version.ref = "materialKolor" }
hilt-android = { group = "com.google.dagger", name = "hilt-android", version.ref = "hilt" }
hilt-compiler = { group = "com.google.dagger", name = "hilt-android-compiler", version.ref = "hilt" }
androidx-hilt-navigation-compose = { group = "androidx.hilt", name = "hilt-navigation-compose", version.ref = "hiltNavigationCompose" }
room-runtime = { group = "androidx.room", name = "room-runtime", version.ref = "room" }
room-ktx = { group = "androidx.room", name = "room-ktx", version.ref = "room" }
room-compiler = { group = "androidx.room", name = "room-compiler", version.ref = "room" }
room-testing = { group = "androidx.room", name = "room-testing", version.ref = "room" }
sqlite-bundled = { group = "androidx.sqlite", name = "sqlite-bundled", version.ref = "sqliteBundled" }
datastore-preferences = { group = "androidx.datastore", name = "datastore-preferences", version.ref = "datastore" }
okhttp = { group = "com.squareup.okhttp3", name = "okhttp", version.ref = "okhttp" }
okhttp-mockwebserver = { group = "com.squareup.okhttp3", name = "mockwebserver", version.ref = "okhttp" }
kotlinx-coroutines-core = { group = "org.jetbrains.kotlinx", name = "kotlinx-coroutines-core", version.ref = "coroutines" }
kotlinx-coroutines-android = { group = "org.jetbrains.kotlinx", name = "kotlinx-coroutines-android", version.ref = "coroutines" }
kotlinx-coroutines-test = { group = "org.jetbrains.kotlinx", name = "kotlinx-coroutines-test", version.ref = "coroutines" }
kotlinx-serialization-json = { group = "org.jetbrains.kotlinx", name = "kotlinx-serialization-json", version.ref = "serialization" }
junit4 = { group = "junit", name = "junit", version.ref = "junit4" }
robolectric = { group = "org.robolectric", name = "robolectric", version.ref = "robolectric" }
turbine = { group = "app.cash.turbine", name = "turbine", version.ref = "turbine" }
androidx-test-core = { group = "androidx.test", name = "core-ktx", version.ref = "androidxTestCore" }

[plugins]
android-application = { id = "com.android.application", version.ref = "agp" }
android-library = { id = "com.android.library", version.ref = "agp" }
kotlin-android = { id = "org.jetbrains.kotlin.android", version.ref = "kotlin" }
kotlin-jvm = { id = "org.jetbrains.kotlin.jvm", version.ref = "kotlin" }
kotlin-compose = { id = "org.jetbrains.kotlin.plugin.compose", version.ref = "kotlin" }
kotlin-serialization = { id = "org.jetbrains.kotlin.plugin.serialization", version.ref = "kotlin" }
ksp = { id = "com.google.devtools.ksp", version.ref = "ksp" }
hilt = { id = "com.google.dagger.hilt.android", version.ref = "hilt" }
room = { id = "androidx.room", version.ref = "room" }
```

**Step 2: Write `settings.gradle.kts`, root `build.gradle.kts`, `gradle.properties`, wrapper (`8.14.6`), module `build.gradle.kts` files, `network_security_config.xml`, and `AndroidManifest.xml`**

Ensure `network_security_config.xml` sets `<base-config cleartextTrafficPermitted="false" />` with a debug/opt-in domain override handled only after `EndpointSecurityValidator` passes, and `AndroidManifest.xml` declares `android:allowBackup="false"`, `android:enableOnBackInvokedCallback="true"`, and the `hylo://auth-complete` deep-link `<intent-filter>` on `MainActivity` (`launchMode="singleTop"`). Fetch OFL `GoogleSansFlex.ttf` and `JetBrainsMono` TTFs into `core/designsystem`.

**Step 3: Verify Gradle graph resolution**

Run:
```bash
export JAVA_HOME="$HOME/.jdks/ms-21.0.9" ANDROID_HOME="$HOME/Android/Sdk"
./gradlew projects --no-daemon --max-workers=1 -Dorg.gradle.parallel=false
```
Expected: Lists `:app`, `:core:database`, `:core:designsystem`, `:core:network`, `:core:protocol`, `:core:security` and exits `0`.

**Step 4: Commit**

```bash
git add .
git commit -m "chore: scaffold multi-module Gradle 8.14.6 project and M3E 1.5.0 catalog"
```

---

### Task 2: Three-Tier HCT Palette Engine & WCAG Contrast Suite (`:core:designsystem`)

**Objective:** Implement `HyloPaletteEngine` (`D3`) supporting `Dynamic`, `Signature`, and `AgentSeed` HCT palettes with M3E tone-30-on-90 light containers and AMOLED dark override, backed by automated WCAG contrast unit tests.

**Files:**
- Create: `core/designsystem/src/main/kotlin/us/snakepit/hylo/core/designsystem/color/HyloColorTokens.kt`
- Create: `core/designsystem/src/main/kotlin/us/snakepit/hylo/core/designsystem/color/HyloPaletteEngine.kt`
- Test: `core/designsystem/src/test/kotlin/us/snakepit/hylo/core/designsystem/color/HyloPaletteContrastTest.kt`

**Step 1: Write failing contrast test (`HyloPaletteContrastTest.kt`)**

```kotlin
package us.snakepit.hylo.core.designsystem.color

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min

class HyloPaletteContrastTest {

    private fun contrastRatio(fg: Color, bg: Color): Double {
        val l1 = fg.luminance().toDouble()
        val l2 = bg.luminance().toDouble()
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    @Test
    fun lightSchemes_enforceExpressiveTone30ContainersClearingAaa() {
        val seeds = HyloColorTokens.CuratedAgentSeeds + HyloColorTokens.HyloSignatureSeed
        for (seed in seeds) {
            val scheme = HyloPaletteEngine.buildColorScheme(
                seed = seed,
                darkTheme = false,
                amoledBlack = false,
            )
            assertTrue("primaryContainer AAA failed for $seed",
                contrastRatio(scheme.onPrimaryContainer, scheme.primaryContainer) >= 7.0)
            assertTrue("secondaryContainer AA+ failed for $seed",
                contrastRatio(scheme.onSecondaryContainer, scheme.secondaryContainer) >= 6.5)
            assertTrue("surface AA failed for $seed",
                contrastRatio(scheme.onSurface, scheme.surface) >= 4.5)
        }
    }

    @Test
    fun darkAndAmoledSchemes_clearWcagAaAcrossAllSeeds() {
        val seeds = HyloColorTokens.CuratedAgentSeeds + HyloColorTokens.HyloSignatureSeed
        for (amoled in listOf(false, true)) {
            for (seed in seeds) {
                val scheme = HyloPaletteEngine.buildColorScheme(
                    seed = seed,
                    darkTheme = true,
                    amoledBlack = amoled,
                )
                if (amoled) {
                    assertTrue(scheme.surface == Color.Black)
                }
                assertTrue("dark onSurface AA failed (amoled=$amoled)",
                    contrastRatio(scheme.onSurface, scheme.surface) >= 4.5)
                assertTrue("dark primaryContainer AA failed (amoled=$amoled)",
                    contrastRatio(scheme.onPrimaryContainer, scheme.primaryContainer) >= 4.5)
            }
        }
    }
}
```

**Step 2: Run test to verify failure**

Run: `./gradlew :core:designsystem:testDebugUnitTest --tests '*.HyloPaletteContrastTest' --no-daemon --max-workers=1 -Dorg.gradle.parallel=false`
Expected: FAIL (`Unresolved reference: HyloPaletteEngine`).

**Step 3: Implement `HyloColorTokens.kt` and `HyloPaletteEngine.kt`**

Use `com.materialkolor.dynamicColorScheme` + HCT tone clamping so light schemes guarantee tone-30 `on*Container` over tone-90 `*Container` (`>= 7.0:1`), and dark schemes apply optional `Color.Black` / `#0A0A0C` AMOLED surfaces while keeping `onSurface` and container pairs `>= 4.5:1`. Include deterministic `defaultSeedForProfile(profileName: String): Color` hashing across 8 curated vibrant seeds.

**Step 4: Run test to verify pass**

Run: `./gradlew :core:designsystem:testDebugUnitTest --tests '*.HyloPaletteContrastTest' --no-daemon --max-workers=1 -Dorg.gradle.parallel=false`
Expected: PASS (`2 tests passed`).

**Step 5: Commit**

```bash
git add core/designsystem
git commit -m "feat(designsystem): add HCT expressive palette engine and WCAG contrast tests"
```

---

### Task 3: Variable Typography (`Google Sans Flex`) & 9-Step Shape Scale (`:core:designsystem`)

**Objective:** Implement the 30-style M3E `Typography` (`15` baseline + `15` `*Emphasized` twins with zero line-height drift, `D4`) and shapes tokens.

**Files:**
- Create: `core/designsystem/src/main/kotlin/us/snakepit/hylo/core/designsystem/type/HyloTypography.kt`
- Create: `core/designsystem/src/main/kotlin/us/snakepit/hylo/core/designsystem/shape/HyloShapes.kt`
- Test: `core/designsystem/src/test/kotlin/us/snakepit/hylo/core/designsystem/type/HyloTypographyTest.kt`

**Step 1: Write failing test asserting zero layout-metric drift between base and `*Emphasized` pairs**

Verify all 15 pairs (`displayLarge` vs `displayLargeEmphasized`, ..., `labelSmall` vs `labelSmallEmphasized`) share identical `fontSize` and `lineHeight` while `*Emphasized` carries strictly greater `fontWeight`.

**Step 2: Run test to verify failure, then implement `HyloTypography.kt` & `HyloShapes.kt`**

Configure `GoogleSansFlex` `FontVariation.Settings` (`wght`, `wdth`, `ROND`) for Android API 29+ (`minSdk = 29` natively supports variable `FontVariation` on `Font`!). Expose `HyloMonoFontFamily` (`JetBrainsMono`) and `HyloShapes` (including M3E `largeIncreased` `20.dp`, `extraLargeIncreased` `32.dp`, `extraExtraLarge` `48.dp` tokens).

**Step 3: Run test to verify pass & commit**

Run: `./gradlew :core:designsystem:testDebugUnitTest --tests '*.HyloTypographyTest' --no-daemon --max-workers=1 -Dorg.gradle.parallel=false`
Expected: PASS. Commit: `feat(designsystem): add Google Sans Flex variable typography and M3E shape tokens`.

---

### Task 4: `HyloExpressiveTheme`, Motion Physics & `ExpressivePrimitives` Quarantine (`:core:designsystem`)

**Objective:** Build `HyloExpressiveTheme` (`D3`, `D5`) and quarantine all `@ExperimentalMaterial3ExpressiveApi` calls inside `ExpressivePrimitives.kt` (`D6`).

**Files:**
- Create: `core/designsystem/src/main/kotlin/us/snakepit/hylo/core/designsystem/motion/HyloMotion.kt`
- Create: `core/designsystem/src/main/kotlin/us/snakepit/hylo/core/designsystem/theme/HyloExpressiveTheme.kt`
- Create: `core/designsystem/src/main/kotlin/us/snakepit/hylo/core/designsystem/component/ExpressivePrimitives.kt`
- Test: `core/designsystem/src/test/kotlin/us/snakepit/hylo/core/designsystem/theme/HyloExpressiveThemeTest.kt`

**Step 1: Write failing Robolectric Compose test (`HyloExpressiveThemeTest.kt`)**

Assert that `HyloExpressiveTheme(calmerMotion = false)` installs `MotionScheme.expressive()`, `HyloExpressiveTheme(calmerMotion = true)` switches `MaterialTheme.motionScheme` to `MotionScheme.standard()`, and `AgentPolygonAvatar` renders minimum `48.dp` interactive touch bounds with `contentDescription` across all 12 `AgentShapeId` values.

**Step 2: Run test to verify failure, implement theme + `ExpressivePrimitives.kt`, and verify no other file imports `ExperimentalMaterial3ExpressiveApi`**

Wrap `MaterialShapes` (`Cookie9Sided`, `Sunny`, `SoftBurst`, `Clover4Leaf`, `Pill`, `Pentagon`, `Gem`, `Arch`, `Oval`, `Slanted`, `Flower`, `Heart`), `Morph`, `LoadingIndicator`, and `ContainedLoadingIndicator` inside `ExpressivePrimitives.kt`.

**Step 3: Run test to verify pass & commit**

Run: `./gradlew :core:designsystem:testDebugUnitTest --no-daemon --max-workers=1 -Dorg.gradle.parallel=false`
Expected: PASS. Commit: `feat(designsystem): add HyloExpressiveTheme, calmer motion switch, and polygon avatar primitives`.

---

### Task 5: Canonical JSON-RPC 2.0 & `hermes-gateway-v1` Wire Contracts (`:core:protocol`)

**Objective:** Implement strict null-omitting JSON-RPC 2.0 framing (`D13`) and Wave 1 canonical Gateway DTOs (`client.hello`, `client.capabilities`, `runtime.describe`, `ping`, `profiles.list`, `gateway.ready`, `GatewayEvent`, `ServerRequestFrame`, and REST auth/status models).

**Files:**
- Create: `core/protocol/src/main/kotlin/us/snakepit/hylo/core/protocol/HyloJson.kt`
- Create: `core/protocol/src/main/kotlin/us/snakepit/hylo/core/protocol/JsonRpcFrames.kt`
- Create: `core/protocol/src/main/kotlin/us/snakepit/hylo/core/protocol/AuthAndStatusModels.kt`
- Create: `core/protocol/src/main/kotlin/us/snakepit/hylo/core/protocol/HandshakeAndProfileModels.kt`
- Create: `core/protocol/src/main/kotlin/us/snakepit/hylo/core/protocol/GatewayEvents.kt`
- Test: `core/protocol/src/test/kotlin/us/snakepit/hylo/core/protocol/CanonicalProtocolSerializationTest.kt`

**Step 1: Write failing JVM serialization tests (`CanonicalProtocolSerializationTest.kt`)**

Test that:
1. Optional `null` properties on `ClientHelloParams` are omitted from the encoded JSON string (never `"replay_epoch":null`, satisfying `extra="forbid"`).
2. `NativeTokenResponse` redacts `access_token` and `refresh_token` in `toString()`.
3. Incoming `gateway.ready` with `"resumed_handshake": true` decodes cleanly, unknown future event `"future.feature"` decodes to `GatewayEvent.Unknown("future.feature", ...)`, and incoming server->client request `{"jsonrpc":"2.0","id":"srq-1","method":"approval","params":{...}}` is distinguished from notifications/responses.

**Step 2: Run test to verify failure, implement protocol models, and re-run**

Run: `./gradlew :core:protocol:test --no-daemon --max-workers=1 -Dorg.gradle.parallel=false`
Expected: PASS.

**Step 3: Commit**

```bash
git add core/protocol
git commit -m "feat(protocol): add strict null-omitting JSON-RPC 2.0 and hermes-gateway-v1 handshake models"
```

---

### Task 6: Cleartext Private-IP / Tailscale CGNAT Validator & Keystore Vault (`:core:security`)

**Objective:** Implement `EndpointSecurityValidator` (`D11`) and `KeystoreCredentialVault` (`D12`).

**Files:**
- Create: `core/security/src/main/kotlin/us/snakepit/hylo/core/security/EndpointSecurityValidator.kt`
- Create: `core/security/src/main/kotlin/us/snakepit/hylo/core/security/CredentialVault.kt`
- Create: `core/security/src/main/kotlin/us/snakepit/hylo/core/security/KeystoreCredentialVault.kt`
- Test: `core/security/src/test/kotlin/us/snakepit/hylo/core/security/EndpointSecurityValidatorTest.kt`

**Step 1: Write failing tests covering HTTPS, loopback, RFC1918, Tailscale CGNAT (`100.64.0.0/10`), public cleartext rejection, and URL normalization**

Assert `http://100.101.102.103:9120` passes when `allowPrivateCleartext = true`, `http://100.128.0.1:9120` (outside `/10`) fails closed, `http://192.168.1.67:9121` fails when `allowPrivateCleartext = false`, userinfo `https://user:pass@host` is rejected, and `InMemoryCredentialVault` / AES-GCM cipher round-trips machine credentials cleanly without leaking tokens in `toString()`.

**Step 2: Run test to verify failure, implement validator + vault, and verify pass**

Run: `./gradlew :core:security:testDebugUnitTest --tests '*.EndpointSecurityValidatorTest' --no-daemon --max-workers=1 -Dorg.gradle.parallel=false`
Expected: PASS.

**Step 3: Commit**

```bash
git add core/security
git commit -m "feat(security): add RFC1918/CGNAT cleartext IP guard and AES-GCM credential vault"
```

---

### Task 7: RFC 8252 Loopback PKCE Server & S256 Generator (`:core:security`)

**Objective:** Implement `PkceChallengeGenerator` (RFC 7636 `S256`) and `LoopbackPkceServer` (`D8`) binding `127.0.0.1:0` to capture `/auth/native/authorize` callbacks and bounce back via `hylo://auth-complete`.

**Files:**
- Create: `core/security/src/main/kotlin/us/snakepit/hylo/core/security/PkceChallenge.kt`
- Create: `core/security/src/main/kotlin/us/snakepit/hylo/core/security/LoopbackPkceServer.kt`
- Test: `core/security/src/test/kotlin/us/snakepit/hylo/core/security/LoopbackPkceServerTest.kt`

**Step 1: Write failing tests (`LoopbackPkceServerTest.kt`)**

Verify RFC 7636 Appendix B test vector for `S256`, verify `LoopbackPkceServer` binds `127.0.0.1:<ephemeralPort>`, produces `http://127.0.0.1:<port>/cb` (never `localhost`), accepts a real local HTTP `GET /cb?code=gw_123&state=<expected>` returning `200` HTML with `intent://auth-complete#Intent;scheme=hylo;package=us.snakepit.hylo;end`, rejects mismatched `state` with `400`, and closes cleanly on cancellation.

**Step 2: Run test to verify failure, implement `PkceChallenge.kt` + `LoopbackPkceServer.kt`, and verify pass**

Run: `./gradlew :core:security:testDebugUnitTest --tests '*.LoopbackPkceServerTest' --no-daemon --max-workers=1 -Dorg.gradle.parallel=false`
Expected: PASS.

**Step 3: Commit**

```bash
git add core/security
git commit -m "feat(security): add RFC 8252 127.0.0.1 loopback PKCE callback listener"
```

---

### Task 8: Room v1 Machine & Agent Profile Store + Preferences DataStore (`:core:database`)

**Objective:** Build `HyloDatabase` (`MachineEntity`, `AgentProfileEntity`, DAOs using `BundledSQLiteDriver`) and `HyloPreferencesRepository` (`themeMode`, `paletteSource`, `amoledDark`, `calmerMotion`) (`Section 4`, `D12`).

**Files:**
- Create: `core/database/src/main/kotlin/us/snakepit/hylo/core/database/entity/MachineEntity.kt`
- Create: `core/database/src/main/kotlin/us/snakepit/hylo/core/database/entity/AgentProfileEntity.kt`
- Create: `core/database/src/main/kotlin/us/snakepit/hylo/core/database/dao/MachineDao.kt`
- Create: `core/database/src/main/kotlin/us/snakepit/hylo/core/database/dao/AgentProfileDao.kt`
- Create: `core/database/src/main/kotlin/us/snakepit/hylo/core/database/HyloDatabase.kt`
- Create: `core/database/src/main/kotlin/us/snakepit/hylo/core/database/prefs/HyloPreferencesRepository.kt`
- Create: `core/database/src/main/kotlin/us/snakepit/hylo/core/database/di/DatabaseModule.kt`
- Test: `core/database/src/test/kotlin/us/snakepit/hylo/core/database/HyloDatabaseTest.kt`

**Step 1: Write failing DAO + cascade + preference Flow tests (`HyloDatabaseTest.kt`)**

Test primary-machine switching transaction, agent profile upsert preserving user-customized `seedColorArgb` and `shapeId` across host refreshes, FK cascade delete when a machine is removed, and preference mutations via Turbine.

**Step 2: Run test to verify failure, implement Room entities/DAOs/DataStore, and verify pass**

Run: `./gradlew :core:database:testDebugUnitTest --no-daemon --max-workers=1 -Dorg.gradle.parallel=false`
Expected: PASS.

**Step 3: Commit**

```bash
git add core/database
git commit -m "feat(database): add Room v1 machine/agent profile tables and preferences DataStore"
```

---

### Task 9: Gateway REST Client & Singleflight Token Refresh Coordinator (`:core:network`)

**Objective:** Implement `HermesGatewayRestClient` (`probeStatus`, `listAuthProviders`, `redeemNativeCode`, `fetchAuthMe`, `mintWsTicket`, `listProfiles`) and `TokenRefreshCoordinator` (`D7`, `D8`, `D9`, `D10`, `D11`) with zero redirects.

**Files:**
- Create: `core/network/src/main/kotlin/us/snakepit/hylo/core/network/TokenRefreshCoordinator.kt`
- Create: `core/network/src/main/kotlin/us/snakepit/hylo/core/network/HermesGatewayRestClient.kt`
- Test: `core/network/src/test/kotlin/us/snakepit/hylo/core/network/HermesGatewayRestClientTest.kt`

**Step 1: Write failing `MockWebServer` tests (`HermesGatewayRestClientTest.kt`)**

Test:
1. Pre-auth probe parses `/api/status` + `/api/auth/providers` (`nous`, `basic`, and empty session-token mode).
2. `302` redirect on an authenticated `/api/*` endpoint is refused (never followed with `Authorization: Bearer`).
3. Concurrent `401` calls coalesce into **one** `POST /auth/native/refresh` request, rotate tokens in `CredentialVault`, and replay both callers cleanly.
4. `401 {"error":"session_expired"}` on `/auth/native/refresh` clears stored tokens and emits `AuthRefreshOutcome.SessionExpired`.

**Step 2: Run test to verify failure, implement REST client + refresh coordinator, and verify pass**

Run: `./gradlew :core:network:testDebugUnitTest --tests '*.HermesGatewayRestClientTest' --no-daemon --max-workers=1 -Dorg.gradle.parallel=false`
Expected: PASS.

**Step 3: Commit**

```bash
git add core/network
git commit -m "feat(network): add Gateway Webapp REST client and singleflight native token refresh"
```

---

### Task 10: `/api/ws` Subprotocol Ticket Engine & `client.hello` Handshake (`:core:network`)

**Objective:** Implement `GatewaySessionEngine` (`D14`) handling single-use `/api/auth/ws-ticket` minting, `Sec-WebSocket-Protocol: hermes-gateway-v1, hermes-gateway-ticket.<ticket>` upgrade, `gateway.ready` -> `client.hello` (with `-32601` fallback to `client.capabilities`), `-32601` replies to unhandled Wave 1 `server_requests`, `ping` liveness, and `4401` refresh recovery.

**Files:**
- Create: `core/network/src/main/kotlin/us/snakepit/hylo/core/network/ConnectionStatus.kt`
- Create: `core/network/src/main/kotlin/us/snakepit/hylo/core/network/GatewaySessionEngine.kt`
- Create: `core/network/src/main/kotlin/us/snakepit/hylo/core/network/di/NetworkModule.kt`
- Test: `core/network/src/test/kotlin/us/snakepit/hylo/core/network/GatewaySessionEngineTest.kt`

**Step 1: Write failing `MockWebServer` WebSocket tests (`GatewaySessionEngineTest.kt`)**

Verify:
1. Upgrade request carries `Sec-WebSocket-Protocol: hermes-gateway-v1, hermes-gateway-ticket.<minted>` and zero query credentials in the URL.
2. After server sends `gateway.ready(resumed_handshake = true)`, engine sends `client.hello` with `capabilities.server_requests = true`, then `runtime.describe` + `profiles.list`, transitioning `connectionState` to `ConnectionStatus.Connected` and syncing profiles into `AgentProfileDao`.
3. When server responds `-32601` to `client.hello`, engine falls back on the same socket to `client.capabilities` + `runtime.describe`.
4. Incoming server request `{"jsonrpc":"2.0","id":"srq-9","method":"window.read","params":{}}` immediately receives a `-32601` JSON-RPC error response frame.

**Step 2: Run test to verify failure, implement `GatewaySessionEngine.kt` + Hilt `NetworkModule.kt`, and verify pass**

Run: `./gradlew :core:network:testDebugUnitTest --no-daemon --max-workers=1 -Dorg.gradle.parallel=false`
Expected: PASS.

**Step 3: Commit**

```bash
git add core/network
git commit -m "feat(network): add /api/ws subprotocol ticket dialer and client.hello authority engine"
```

---

### Task 11: Expressive Machine Onboarding & Native PKCE / Token Sign-In UI (`:app`)

**Objective:** Build `OnboardingViewModel` and `OnboardingScreen` (`D7`, `D8`, `D9`, `D11`) using M3E `LargeFlexibleTopAppBar`, field-attached semantics errors, `HyloContainedLoadingIndicator`, provider buttons launching Chrome Custom Tabs + `LoopbackPkceServer`, and `FLAG_SECURE` Session Token entry.

**Files:**
- Create: `app/src/main/kotlin/us/snakepit/hylo/ui/onboarding/OnboardingUiState.kt`
- Create: `app/src/main/kotlin/us/snakepit/hylo/ui/onboarding/OnboardingViewModel.kt`
- Create: `app/src/main/kotlin/us/snakepit/hylo/ui/onboarding/OnboardingScreen.kt`
- Test: `app/src/test/kotlin/us/snakepit/hylo/ui/onboarding/OnboardingScreenTest.kt`

**Step 1: Write failing Robolectric Compose UI tests (`OnboardingScreenTest.kt`)**

Assert:
1. Entering `http://192.168.1.67:9121` with `allowPrivateCleartext = false` attaches the error inside the URL field's `SemanticsProperties.Error` (`supportingText`) and keeps touch targets `>= 48.dp`.
2. Probing a host returning `providers = [nous, basic]` renders M3E sign-in action cards; probing an empty-provider host switches cleanly to Deployment Session Token entry.
3. Completing the PKCE flow saves the machine and transitions out of onboarding.

**Step 2: Run test to verify failure, implement Onboarding ViewModel + Screen, and verify pass**

Run: `./gradlew :app:testDebugUnitTest --tests '*.OnboardingScreenTest' --no-daemon --max-workers=1 -Dorg.gradle.parallel=false`
Expected: PASS.

**Step 3: Commit**

```bash
git add app
git commit -m "feat(app): add M3E gateway onboarding screen with native PKCE and token flows"
```

---

### Task 12: Adaptive Studio Deck Shell, Agent Switcher Sheet & Full Wave 1 Gate (`:app`)

**Objective:** Build `StudioDeckViewModel`, `StudioDeckShell` (`ShortNavigationBar` on compact widths, `WideNavigationRail` on medium/expanded widths across **Chats**, **Agents**, **Routines**, **Host**), detached M3E top bar with Machine Connection Health pill + `AgentPolygonAvatar` switcher sheet, Appearance/Motion quick settings sheet, and `MainActivity` wiring (`D15`, `D16`).

**Files:**
- Create: `app/src/main/kotlin/us/snakepit/hylo/ui/navigation/TopLevelDestination.kt`
- Create: `app/src/main/kotlin/us/snakepit/hylo/ui/shell/StudioDeckUiState.kt`
- Create: `app/src/main/kotlin/us/snakepit/hylo/ui/shell/StudioDeckViewModel.kt`
- Create: `app/src/main/kotlin/us/snakepit/hylo/ui/shell/AgentSwitcherSheet.kt`
- Create: `app/src/main/kotlin/us/snakepit/hylo/ui/shell/StudioDeckShell.kt`
- Create: `app/src/main/kotlin/us/snakepit/hylo/MainActivity.kt`
- Test: `app/src/test/kotlin/us/snakepit/hylo/ui/shell/StudioDeckShellTest.kt`

**Step 1: Write failing Robolectric Compose tests (`StudioDeckShellTest.kt`)**

Test:
1. At `360dp` width (`@Config(qualifiers = "w360dp-h800dp")`), `StudioDeckShell` renders `ShortNavigationBar` (`testTag = "studio_short_nav"`) and hides `WideNavigationRail`.
2. At `840dp` width (`@Config(qualifiers = "w840dp-h900dp")`), `StudioDeckShell` renders `WideNavigationRail` (`testTag = "studio_wide_rail"`) and hides `ShortNavigationBar`.
3. `ConnectionStatus.ReauthRequired` displays the non-blocking inline re-auth banner (`testTag = "connection_status_banner"`) while keeping hub content interactive.
4. Selecting a sibling Agent in `AgentSwitcherSheet` updates `activeProfileName` and shifts the active `MaterialTheme.colorScheme.primary` to that Agent's HCT seed palette.

**Step 2: Run test to verify failure, implement `StudioDeckShell`, `AgentSwitcherSheet`, and `MainActivity`, and verify pass**

Run: `./gradlew :app:testDebugUnitTest --tests '*.StudioDeckShellTest' --no-daemon --max-workers=1 -Dorg.gradle.parallel=false`
Expected: PASS.

**Step 3: Run the 3-stage full Wave 1 Verification Gate (isolated Gradle invocations)**

```bash
export JAVA_HOME="$HOME/.jdks/ms-21.0.9" ANDROID_HOME="$HOME/Android/Sdk"
./gradlew :core:protocol:test :core:designsystem:testDebugUnitTest :core:security:testDebugUnitTest :core:database:testDebugUnitTest :core:network:testDebugUnitTest :app:testDebugUnitTest --no-daemon --max-workers=1 -Dorg.gradle.parallel=false
./gradlew :app:assembleDebug --no-daemon --max-workers=1 -Dorg.gradle.parallel=false
./gradlew :app:lintDebug --no-daemon --max-workers=1 -Dorg.gradle.parallel=false
./gradlew --stop
```
Expected: All 6 module unit/Robolectric test suites green (`exit 0`), `app/build/outputs/apk/debug/app-debug.apk` built (`exit 0`), and `lintDebug` `0` errors (`exit 0`).

**Step 4: Commit**

```bash
git add app
git commit -m "feat(app): wire adaptive M3E Studio Deck shell, agent switcher, and MainActivity"
```
