# Hylo Wave 1 Creative Direction: Material 3 Expressive

**Scope:** Wave 1 (`:core:designsystem` M3E 1.5.0 tokens, Onboarding & Machine Sign-In, adaptive Studio Deck shell across `Chats`, `Agents`, `Routines`, `Host`).
**Governing Spec:** `docs/superpowers/specs/2026-12-14-wave1-foundation-m3e-auth-design.md` (Decisions D3-D6, D15-D16).

---

**Reading the brief:** Turn a multi-agent Hermes Gateway host into a tactile handheld studio where each agent feels like its own physical module mounted on a calm, legible operator bench.

---

## Directions

### 1. Atelier Switchboard (Chromatic Instrument Panel)
- **One-line pitch:** Each Agent acts as a swappable hardware cartridge with its own `MaterialShapes` stamp and HCT pigment, snapping into a sober, dense Studio Deck chassis.
- **How it works:**
  - **Two-plane chromatic split:** Shell chrome (`ShortNavigationBar` / `WideNavigationRail`, operational list rows, host diagnostics) stays anchored on tonal `surface` and `surfaceContainerLow`. The single expressive hero element per screen (Onboarding host-probe card, Active Agent header stamp, empty-hub emblem) carries full `primaryContainer` / `tertiaryContainer` HCT saturation (`tone 30` ink on `tone 90` container in light mode; `tone 80` on `tone 30` in dark/AMOLED).
  - **Tactile state changes:** Switching agents in the `AgentSwitcherSheet` drives an `effectsDefault()` (`damping = 1.0`) color wash across the theme without overshoot, while the avatar silhouette runs a `spatialDefault()` (`damping = 0.8`) `Morph` transition in `ExpressivePrimitives.kt`. Provider auth buttons and hub filters use `ButtonGroup` / `SegmentedListItem` corner-radius compression (`20dp` outer corners, `4dp` inner seams, `48dp` pill on press).
  - **Shape tension:** Crisp `4dp`/`8dp` (`extraSmall`/`small`) corners frame `JetBrains Mono` telemetry (URLs, ports, latency, profile slugs), creating deliberate visual friction against `20dp`/`32dp` (`largeIncreased`/`extraLargeIncreased`) hero panels and `MaterialShapes` polygons.
- **Precedent:** **Tomato (`nsh07/Tomato`)** for per-topic color + `MaterialShapes` pairing and `Google Sans Flex` axis discipline (`ss02`, `dlig`, `ROND`), **Google Fitbit (2026 M3E redesign)** for calm operational surfaces paired with high-contrast hero metric cards, and **Teenage Engineering OP-1 / Field** for hardware-bench restraint where one vivid control anchors an otherwise dense grid.
- **Risk:** If `Routines` and `Host` inherit full per-Agent hue shifts on error or warning states, switching to a copper or amber agent could make gateway failures look routine. Mitigated by keeping `error`/`errorContainer` pinned and restricting full `primaryContainer` saturation to the screen's single hero element and active selection indicators.
- **Buildable first step:** Define the 8-seed HCT palette and 12-polygon `AgentShapeId` vocabulary in `:core:designsystem`, wire the 3-slot detached Studio Deck top bar (`Machine Pill` + `titleLargeEmphasized` hub + `AgentPolygonAvatar`), and frame Onboarding around one `extraLargeIncreased` (`32dp`) host-probe card above `SegmentedListItem` provider rows.

### 2. Sheet-Stage Telemetry (Fitbit Horizon)
- **One-line pitch:** Dedicate the top 28% of every hub to a tinted atmospheric stage housing the active Machine + Agent hero behind a rising `32dp`-radius operational sheet.
- **How it works:**
  - **Backdrop and rising card:** Behind the detached top bar, a tinted `primaryContainer` horizon holds live connection state or the onboarding emblem. All hub content lives inside a full-width `surface` sheet with `extraLargeIncreased` (`32dp`) top corners that slides upward toward edge-to-edge on scroll (`slowSpatialSpec()`).
  - **Pull-to-sync signature:** Dragging down reveals `HyloContainedLoadingIndicator` cycling `MaterialShapes` inside the horizon gap, echoing Fitbit 2026's watch-sync gesture.
- **Precedent:** **Google Fitbit (2026 M3E redesign)**'s Today/Fitness/Sleep sheet-over-tinted-horizon motif and **Pixel Weather**'s layered forecast header.
- **Risk:** On `320dp-360dp` compact phones and medium landscape `WideNavigationRail` split panes, a persistent 28% top stage steals vertical room needed by Wave 2 chat transcripts and Wave 4 file trees unless aggressively collapsed.
- **Buildable first step:** Wrap `StudioDeckShell` in a tinted header backdrop with a `32dp` top-cornered scrollable `Surface` sheet that docks the inline `ConnectionStatus` banner at its lip.

### 3. Kinetic Foundry (Type-First Editorial)
- **One-line pitch:** Replace card decoration with oversized `Google Sans Flex` variable-axis swings (`wdth 25..151`, `ROND 0..100`), `JetBrains Mono` technical captions, and `48dp`-radius (`extraExtraLarge`) primary pills.
- **How it works:**
  - **Typography as layout:** Onboarding and empty hub states anchor on `displayMediumEmphasized` (`wght = 800, wdth = 125, ROND = 80`) headlines with tight negative tracking, paired with near-monochrome `surfaceContainerLowest` / `#000000` AMOLED planes and a single vibrant `primary` pigment.
  - **Minimal containment:** `MaterialShapes` appears strictly at `88dp` in empty hub states and `40dp` on the top-bar agent stamp; lists and forms drop container fills in favor of `1dp` `outlineVariant` hairlines and generous vertical rhythm.
- **Precedent:** **Backdrops v6.0**'s bold `*Emphasized` editorial search headers and **Androidify**'s `TextAutoSize.StepBased` expressive display lockups.
- **Risk:** Decision D4 locks identical `fontSize` and `lineHeight` between baseline and `*Emphasized` styles and reserves `wdth = 125f` for `display*Emphasized` / `headline*Emphasized`. Pushing wide expanded display type onto compact `320dp` viewports risks mid-word wrapping on longer gateway hostnames or hub labels without strict `TextAutoSize` guards.
- **Buildable first step:** Author the 30-style `HyloTypography` scale with `ss02` + `dlig` OpenType features and ship typographic hero lockups on Onboarding and empty hub states.

### 4. Dock-Grown Modular Deck (Origin-Bound Morphs)
- **One-line pitch:** Grow sheets, agent pickers, and connection diagnostics physically out of their triggering pill using M3E `Morph` clips and `SharedTransitionLayout`.
- **How it works:**
  - **Spatial continuity:** Tapping the trailing `AgentPolygonAvatar` in the detached top bar morphs its `RoundedPolygon` silhouette into the `extraLarge` (`28dp`) `AgentSwitcherSheet` header (`slowSpatialSpec()`). Tapping the leading Machine Connection pill expands in place into the connection health sheet or re-auth card.
  - **Predictive back parity:** Swiping back reverses the polygon-to-sheet morph along the gesture progress.
- **Precedent:** **Androidify (`android/androidify`)**'s `sharedBoundsRevealWithShapeMorph` (`Cookie9Sided` to `Square` via `MorphOverlayClip`) and **Gramophone / Vibra**'s dock-originated expanding controls.
- **Risk:** Coordinating `SharedTransitionLayout` + `MorphOverlayClip` across `ModalBottomSheet` and `ShortNavigationBar` / `WideNavigationRail` transitions adds Wave 1 complexity and still requires a clean non-morph fallback under `Calmer Motion` (`MotionScheme.standard()`).
- **Buildable first step:** Add a `MorphingPolygonBox` helper inside `ExpressivePrimitives.kt` and bind the `AgentPolygonAvatar` button to the `AgentSwitcherSheet` header.

---

## The safe one I'm refusing

**"Stock Monolith Blue":** Leaving `#4B5CC4` fixed across every hub, wrapping everything in uniform `16dp` `RoundedCornerShape` cards, mounting a standard attached `TopAppBar` with a three-dot overflow menu, using `40dp` circular avatars, and writing generic "Welcome to Hylo / Connect to your server / No chats yet" copy. It passes every compilation gate, looks indistinguishable from a generic SaaS admin shell, and wastes both M3E's 4x faster action fixation and Hermes's multi-agent identity.

---

## Pick: Atelier Switchboard

**Reason:** Atelier Switchboard gives Hylo an unmistakable Material 3 Expressive signature in Wave 1 without sabotaging the high-density operational screens arriving in Waves 2-4. It pairs *Tomato*'s per-Agent `Google Sans Flex` + `MaterialShapes` + `MaterialKolor` identity with *Fitbit 2026*'s strict discipline of keeping dense surfaces calm while spending the screen's single hero budget where the eye needs to land. It also adopts the lowest-risk tactile wins from Directions 2 and 4 (`SegmentedListItem` corner seams, `HyloContainedLoadingIndicator` on probe/sync, and polygon `Morph` on agent switching).

---

## Wave 1 Concrete Design & Token Specification

This section is normative for `:core:designsystem` (Tasks 2-4) and `:app` (Tasks 11-12).

### 1. Color System & Curated 8-Seed HCT Palette (`HyloColorTokens.kt`, `HyloPaletteEngine.kt`)

**Three-tier source behavior (D3):**
- `PaletteSource.Signature`: Fixed house seed `#4B5CC4` (`HyloSignatureSeed`, Cobalt Indigo, `H = 232°`). Used during Onboarding (before a machine/agent is paired) and whenever the user selects Hylo Signature in Appearance settings.
- `PaletteSource.Dynamic`: Android 12+ (`API 31+`) system wallpaper `dynamicLightColorScheme` / `dynamicDarkColorScheme`, falling back to `Signature` on API 29-30.
- `PaletteSource.AgentSeed(argb)` (default once paired): Generates a full scheme via `MaterialKolor` (`PaletteStyle.TonalSpot` with HCT tone clamping) from the active `AgentProfileEntity.seedColorArgb`.

**8 Curated Vibrant Agent Seeds (`CuratedAgentSeeds`):**
Ordered for maximum hue separation across the wheel while avoiding muddy yellow-olive tones and error-red (`#BA1A1A`) collisions:

| Index | Token Name | Hex | Hue | Personality / Archetype |
| :--- | :--- | :--- | :--- | :--- |
| 0 | `IrisRelay` | `#6246EA` | `250°` | Default `default` agent, crisp electric violet |
| 1 | `CopperSpark` | `#D15B24` | `19°` | Builder / runner, warm burnt terracotta (clear of `#BA1A1A` error crimson) |
| 2 | `OchreSignal` | `#B86B00` | `35°` | Planner / triage, deep saffron amber |
| 3 | `MossStudio` | `#4B7A1F` | `91°` | Code / greenfield atelier, botanical olive-green (*Tomato* homage) |
| 4 | `JadeCanopy` | `#1F7A5A` | `159°` | Researcher / reader, deep jade sage |
| 5 | `PetrolTeal` | `#007A87` | `186°` | Host / ops daemon, abyssal cyan-teal |
| 6 | `PlumEditorial` | `#9E2A6B` | `326°` | Writer / creative, editorial berry-plum |
| 7 | `SlateDaemon` | `#4F5D75` | `218°` | Low-chroma steel slate for operators wanting a hushed agent |

**Contrast & AMOLED guarantees (verified by `HyloPaletteContrastTest`):**
- **Light mode:** Clamp `primaryContainer` / `secondaryContainer` / `tertiaryContainer` / `errorContainer` to HCT `tone >= 90` and their `on*Container` partners to HCT `tone <= 30`, clearing `>= 7.0:1` WCAG AAA on `primaryContainer` and `>= 6.5:1` on `secondaryContainer`.
- **Dark mode (Standard):** Tonal dark surfaces (`surface` ~ `tone 6`, `surfaceContainerLow` ~ `tone 10`, `surfaceContainer` ~ `tone 12`, `surfaceContainerHigh` ~ `tone 17`) so stacked sheets never disappear into flat gray.
- **Dark mode (AMOLED Black):** Override `background = #000000`, `surface = #000000`, `surfaceContainerLowest = #000000`, `surfaceContainerLow = #0A0A0C`, `surfaceContainer = #121216`, `surfaceContainerHigh = #1A1A20`. Keep `outlineVariant = #2A2A34` so card seams stay visible on OLED black while all `onSurface` and container pairs clear `>= 4.5:1` WCAG AA.
- **Deterministic hash:** `defaultSeedForProfile(profileName)` maps `"default"` to index `0` (`IrisRelay` `#6246EA`) or `abs(profileName.hashCode()) % 8` so the primary agent immediately feels distinct from Onboarding's `HyloSignatureSeed` (`#4B5CC4`).

### 2. Polygon Shape Vocabulary & 9-Step Corner Scale (`HyloShapes.kt`, `ExpressivePrimitives.kt`)

**Allowed `MaterialShapes` budget (D6):**
Only `ExpressivePrimitives.kt` opts into `@ExperimentalMaterial3ExpressiveApi`. Polygons appear exclusively on:
1. **Agent avatars** (`AgentPolygonAvatar` in top bar, switcher sheet, and Agents hub)
2. **Milestone / status badges** (Onboarding "Connected" emblem, Wave 2+ run completion seals)
3. **Empty hub state hero marks** (`64dp-72dp` centered tonal stamps)

Never wrap chat bubbles, list rows, input fields, or dialog bodies in `MaterialShapes` polygons.

**12 Curated `AgentShapeId` Enum Entries (all verified in `material3:1.5.0` `MaterialShapes`):**

| `AgentShapeId` | `MaterialShapes` Source | Morph Pair (on Active/Selected) | Visual Character |
| :--- | :--- | :--- | :--- |
| `COOKIE_9` | `MaterialShapes.Cookie9Sided` | `MaterialShapes.Circle` | Signature active-agent stamp (default for `"default"`) |
| `SUNNY` | `MaterialShapes.Sunny` | `MaterialShapes.VerySunny` | High-energy orchestrator / scheduler |
| `SOFT_BURST` | `MaterialShapes.SoftBurst` | `MaterialShapes.Cookie12Sided` | Fast tool-runner / triage |
| `CLOVER_4` | `MaterialShapes.Clover4Leaf` | `MaterialShapes.Cookie4Sided` | Research / knowledge garden |
| `PILL` | `MaterialShapes.Pill` | `MaterialShapes.Oval` | Streamlined utility / relay |
| `PENTAGON` | `MaterialShapes.Pentagon` | `MaterialShapes.Cookie6Sided` | Host / security / infra profile |
| `GEM` | `MaterialShapes.Gem` | `MaterialShapes.Diamond` | Precision code / compiler profile |
| `ARCH` | `MaterialShapes.Arch` | `MaterialShapes.Bun` | Gateway / bridge profile |
| `OVAL` | `MaterialShapes.Oval` | `MaterialShapes.Circle` | Quiet daemon / low-noise observer |
| `SLANTED` | `MaterialShapes.Slanted` | `MaterialShapes.Square` | Kinetic builder / rapid execution |
| `FLOWER` | `MaterialShapes.Flower` | `MaterialShapes.Clover8Leaf` | Creative / writing persona |
| `HEART` | `MaterialShapes.Heart` | `MaterialShapes.Puffy` | Personal / companion profile |

**9-Step Corner Scale (`HyloShapes`):**
- `extraSmall = 4.dp`: Inner seams of `SegmentedListItem` groups, small metadata chips, `JetBrains Mono` badge pills.
- `small = 8.dp`: `OutlinedTextField` host URL / token inputs, inline error banners, menu popups.
- `medium = 12.dp`: Standard secondary cards, dense diagnostic readouts.
- `large = 16.dp`: Outer corners of `SegmentedListItem` groups (`topStart`/`topEnd` on first row, `bottomStart`/`bottomEnd` on last row, `4.dp` on adjacent inner edges), `FloatingActionButton` (`56.dp`), navigation rail active pill.
- `largeIncreased = 20.dp`: Hub status callout cards, Onboarding provider action containers.
- `extraLarge = 28.dp`: `ModalBottomSheet` (`AgentSwitcherSheet`, `AppearanceSheet`) top corners, dialogs.
- `extraLargeIncreased = 32.dp`: Single hero panel per screen (Onboarding probe hero card, Active Agent identity banner).
- `extraExtraLarge = 48.dp`: Large Onboarding artwork tile or empty-state showcase container.
- Nested radius rule: `innerRadius = max(4.dp, outerRadius - padding)`. A `32.dp` hero card with `16.dp` padding uses `16.dp` (`large`) corners on inner elements.

### 3. Variable Typography & Cadence (`HyloTypography.kt`)

**Bundled typefaces (D4):**
- Primary UI: `GoogleSansFlex.ttf` (axes: `wght 1..1000`, `wdth 25..151`, `ROND 0..100`, `opsz 1..144`, `slnt -10..0`, `GRAD 0..100`) with `fontFeatureSettings = "ss02, dlig"` on display/headline/title styles so alternate glyphs and discretionary ligatures give Hylo an unmistakable craft signature.
- Technical strings: `JetBrainsMono-Regular.ttf` (`400`) and `JetBrainsMono-Medium.ttf` (`500`) for host origins (`https://...`), port numbers, latency (`42 ms`), token prefixes, HTTP/WS status codes, and profile slugs (`@default`). Never render prose headings in monospace.

**30-Style Scale Rules (zero layout-shift invariant):**
All 15 `*Emphasized` twins MUST keep identical `fontSize`, `lineHeight`, and `letterSpacing` to their base style:
- **Base styles:** `wdth = 100f`, `ROND = 0f` (`wght = 400` for body/display/headline, `wght = 500` for `titleMedium`/`titleSmall`/`label*`).
- **Hero `*Emphasized` (`display*Emphasized`, `headline*Emphasized`):** `wght = 800`, `wdth = 125f`, `ROND = 80f`. Reserve strictly for 1-3 word focal headers (Onboarding title, Empty Hub headline, Active Agent display name). Keep copy brief or apply `TextAutoSize.StepBased` on `320dp` viewports so `wdth = 125f` never wraps awkwardly mid-word.
- **UI `*Emphasized` (`title*Emphasized`, `body*Emphasized`, `label*Emphasized`):** `wght = 700` (titles/labels) or `wght = 650` (body), `wdth = 100f`, `ROND = 35f` (matching *Tomato*'s subtle roundedness on active UI labels without inflating character width).

**Surface-by-Surface Type Hierarchy:**
- **Onboarding Hero:** `headlineLargeEmphasized` (`32sp`, `wght 800, wdth 125, ROND 80`) for the 2-word hook, `bodyLarge` for the one-sentence subcopy, `JetBrains Mono` `bodyMedium` inside the URL input, `labelLargeEmphasized` on the primary CTA.
- **Detached Top Bar:** `labelLargeEmphasized` (`wght 700, wdth 100`) inside the Machine Connection pill; `titleLargeEmphasized` (`22sp`, `wght 700, wdth 100, ROND 35`) for the centered active hub name.
- **Agent Switcher Sheet:** `headlineSmallEmphasized` sheet header (`"Switch agent"`), `titleMediumEmphasized` for the active agent name (`titleMedium` for inactive agents), `JetBrains Mono` `labelMedium` for `@profile_name` + `provider/model`.
- **Empty Hub States:** `headlineSmallEmphasized` focal title + `bodyMedium` quiet explanation (`<= 2` lines) + `labelLargeEmphasized` single action pill.

### 4. Motion Choreography (`HyloMotion.kt`)

Default root: `MaterialExpressiveTheme(motionScheme = if (calmerMotion) MotionScheme.standard() else MotionScheme.expressive())`.

**Strict Spatial vs. Effects Split (D5):**
- **Spatial specs (geometry, position, size, corner radius, `Morph` progress):**
  - `spatialFast()` (`Expressive: damping 0.6, stiffness 800` | `Standard: 0.9, 1400`): Toggle button corner-to-pill morphs, status dot pulse on reconnect, `IconButton` press scale (`0.94f`).
  - `spatialDefault()` (`Expressive: damping 0.8, stiffness 380` | `Standard: 0.9, 700`): `AgentPolygonAvatar` active-shape `Morph`, `SegmentedListItem` press shape bounce, inline `ConnectionStatus` banner expand/collapse, `WideNavigationRail` expand/collapse.
  - `spatialSlow()` (`Expressive: damping 0.8, stiffness 200` | `Standard: 0.9, 300`): Full-height `ModalBottomSheet` entrance and predictive-back collapse.
- **Effects specs (color, container fill, tint, alpha — zero overshoot `damping = 1.0`):**
  - `effectsFast()` (`1.0, 3800`): Icon/label selection color crossfade in `ShortNavigationBar` / `WideNavigationRail`.
  - `effectsDefault()` (`1.0, 1600`): Whole-theme HCT palette transition when switching active Agents (`primary`, `primaryContainer`, `surfaceContainer*`), ensuring colors glide cleanly without flashing past their target.
  - `effectsSlow()` (`1.0, 800`): Scrim fade and empty-state crossfade.
- **Calmer Motion:** Toggling `calmerMotion = true` in Appearance switches the root `MotionScheme` to `MotionScheme.standard()`, turning polygon morphs and sheet opens into crisp, zero-bounce `0.9`-damped settles while keeping spatial/effects separation intact.

### 5. Wave 1 Surface Blueprints, Layout Budgets & Microcopy

#### A. Onboarding & Machine Sign-In (`OnboardingScreen.kt`)
- **Expressive Hero:** One `extraLargeIncreased` (`32.dp`) `primaryContainer` card at the top housing a `64.dp` `MaterialShapes.Cookie9Sided` Hylo emblem (or `HyloContainedLoadingIndicator` during host probe), `headlineLargeEmphasized` title, and one-line subtitle.
- **Copy Direction (direct, non-marketing, zero fluff):**
  - Title: `"Link your gateway"`
  - Subtitle: `"Connect Hylo to a Hermes Gateway Webapp host on your LAN, Tailscale, or HTTPS tunnel."`
  - URL field label: `"Gateway URL"` | placeholder: `"https://hermes.example.com"`
  - Private-IP opt-in switch label: `"Allow private LAN or Tailscale HTTP"` | helper: `"Permits cleartext http:// only on loopback, RFC1918, ULA, or 100.64.0.0/10."`
  - Primary probe button: `"Check host"` (morphs width/label to `"Checking..."` with `HyloLoadingIndicator` inline or inside hero).
  - Provider group header (when `/api/auth/providers` returns providers): `"Sign-in methods"` using `SegmentedListItem` cards (`16.dp` outer / `4.dp` inner gap = `2.dp` spacing between items):
    - `nous`: `"Nous Account"` / `"Sign in via Chrome Custom Tab (PKCE)"`
    - `self-hosted`: `"Self-hosted OIDC"` / `"Single sign-on via gateway identity provider"`
    - `basic`: `"Gateway password"` / `"Brokered via native loopback PKCE"`
  - Token fallback (when `/api/auth/providers` is empty): `"Deployment Session Token"` (`FLAG_SECURE` sheet/field, `JetBrains Mono` masked input) + `"Verify & connect"`.
  - Cancel/error copy: `"Sign-in cancelled. No credentials were saved."` (snackbar with `"Retry"`).

#### B. Adaptive Studio Deck Shell & Detached Top Bar (`StudioDeckShell.kt`)
- **Viewport budget (`320dp` minimum width safety):**
  - Outer horizontal padding: `16.dp` on `COMPACT`, `24.dp` on `MEDIUM`/`EXPANDED`.
  - Detached top bar (`height >= 56.dp`, vertical padding `8.dp` below status bar insets) uses a 3-zone row with `8.dp` minimum gaps:
    1. **Leading Machine Connection Pill (`weight(1f, fill = false)` or `widthIn(min = 48.dp, max = 128.dp)`, `heightIn(min = 48.dp)` touch box around a `36.dp` visual pill):** `8.dp` spring-animated status dot (`tertiary`/`primary` live, `secondary` reconnecting, `error` offline/reauth) + `machine.displayName` in `labelLargeEmphasized` (`maxLines = 1, overflow = TextOverflow.Ellipsis`). Tapping opens Machine / Connection Diagnostics sheet (or switches machine).
    2. **Center Hub Title (`wrapContentWidth()`):** `titleLargeEmphasized` (`Chats`, `Agents`, `Routines`, `Host`). On `320dp` screens, capping the leading pill at `116.dp` and trailing avatar at `48.dp` leaves `>= 112.dp` for the centered hub title without overlap or clipping.
    3. **Trailing Active Agent Button (`48.dp` minimum touch box, `40.dp` `AgentPolygonAvatar`):** Renders the active profile's `AgentShapeId` polygon tinted in `primaryContainer` / `onPrimaryContainer` with initial monogram in `titleSmallEmphasized`, plus `contentDescription = "Active agent: {displayName}. Switch agent"`.
- **Inline Non-Blocking Status Banner (D16):**
  - Sits directly below the detached top bar with `12.dp` horizontal margin and `large` (`16.dp`) corners when `ConnectionStatus` is `Connecting`, `Reconnecting`, `Disconnected`, or `ReauthRequired`.
  - `ReauthRequired` uses `errorContainer` / `onErrorContainer` with a `48.dp`-tall `"Sign in again"` tonal button; `Reconnecting` uses `secondaryContainer` with `HyloLoadingIndicator` (`24.dp`) and `"Reconnect"`.
- **Adaptive Navigation (`ShortNavigationBar` vs `WideNavigationRail`):**
  - `COMPACT` (`< 600dp`): `ShortNavigationBar` (`64.dp` container) with 4 concise destinations: `Chats`, `Agents`, `Routines`, `Host`.
  - `MEDIUM` / `EXPANDED` (`>= 600dp`): `WideNavigationRail` (`rememberWideNavigationRailState()`) with a `48.dp` collapse/expand toggle in the rail header and Appearance/Motion settings shortcut at the rail footer.

#### C. Agent Switcher Sheet & Quick Appearance Controls (`AgentSwitcherSheet.kt`)
- Opens in a `ModalBottomSheet` (`extraLarge` `28.dp` top corners) with `16.dp` horizontal padding.
- **Agent list:** Each `AgentProfileEntity` renders as a `SegmentedListItem` (`16.dp` outer / `4.dp` inner seams, `2.dp` vertical gap, minimum `64.dp` row height) showing its `44.dp` `AgentPolygonAvatar`, `displayName` (`titleMediumEmphasized` when active, `titleMedium` otherwise), and `@profileName • modelName` in `JetBrains Mono` `labelMedium`. Active row carries `primaryContainer` fill and a morphing check indicator.
- **Appearance & Motion Footer (`SegmentedListItem` group):**
  - **Palette Source (`ButtonGroup`):** `Agent` | `Dynamic` | `Hylo` (`ToggleButton` square-to-pill morph on selection).
  - **Theme (`ButtonGroup`):** `System` | `Light` | `Dark` + `AMOLED Black` toggle switch (enabled when dark).
  - **Calmer Motion (`Switch` row):** Label `"Calmer motion"` | Subtitle `"Replace spring bounce with standard damping"`.

#### D. Empty Hub States (Wave 1 Studio Deck Placeholders)
Each hub holds **one** expressive hero empty state (`64.dp` `MaterialShapes` polygon stamp in `primaryContainer` + `headlineSmallEmphasized` title + concise `bodyMedium` status copy) so the four destinations already teach Hylo's spatial and visual language before Waves 2-4 populate them:

| Hub | Polygon Stamp | Headline (`headlineSmallEmphasized`) | Body (`bodyMedium`) | Primary Action / Telemetry |
| :--- | :--- | :--- | :--- | :--- |
| **Chats** | `MaterialShapes.Cookie9Sided` | `"Ready when you are"` | `"Connected as @{activeProfile} on {machineName}. Live transcripts arrive in Wave 2."` | `"Switch agent"` pill (`FilledTonalButton`, `48dp` min height) |
| **Agents** | `MaterialShapes.Clover4Leaf` | `"{N} profiles synced"` | `"Active workspace uses {activeAgent.displayName} ({modelName}). Tap to inspect or switch."` | Active agent `SegmentedListItem` summary card + `"Open switcher"` |
| **Routines** | `MaterialShapes.Sunny` | `"Schedules stand by"` | `"Cron jobs, blueprints, and Kanban pipelines from {machineName} unlock in Wave 4."` | Quiet `JetBrains Mono` gateway protocol badge (`hermes-gateway-v1`) |
| **Host** | `MaterialShapes.Pentagon` | `"{machineName}"` | `"Gateway {statusText}. Appearance, motion, and host security live here."` | `"Appearance & motion"` + `"Add machine"` `SegmentedListItem` controls |

---

## Anti-Patterns Refused for Wave 1

1. **No polygon soup:** Never apply `MaterialShapes` to text fields, chat messages, or multi-row lists.
2. **No layout-shifting emphasis:** Never alter `fontSize` or `lineHeight` between base and `*Emphasized` text styles.
3. **No bouncy colors:** Never pass `spatial*()` to `animateColorAsState`; use `effects*()` (`damping = 1.0`) exclusively.
4. **No sub-48dp touch traps:** Every pill, status badge button, and `AgentPolygonAvatar` button MUST enforce `Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)`.
5. **No fake-connected chrome:** Never hide `ReauthRequired` or offline diagnostics behind a blocking modal dialog; keep cached agents and Appearance/Calmer Motion settings reachable via the inline banner.
