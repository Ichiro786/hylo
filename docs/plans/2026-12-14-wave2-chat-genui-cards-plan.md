# Hylo Wave 2: Expressive Chat, Turn Authority, Native GenUI & Agent Cards Implementation Plan

> **For Hermes:** Execute via Kanban cards on board `hylo` following strict TDD, REDCHECKs, serialized Gradle builds on `/var/home/jason/projects/Hylo`, and dual blind review + creative critique gates.

**Goal:** Deliver live daily-driver Hermes Agent chat on Android with canonical `hermes-gateway-v1` turn authority, crash-durable prompt submission, native Material 3 Expressive inline **Hermes GenUI (`::blocks{id="..."}`)** rendering & checklist tick persistence, and interactive `approval` / `clarify` / `FLAG_SECURE` secret-vault cards.

**Architecture:** Extends the verified Wave 1 six-module repo (`40991f5`) with a new `:core:genui` module (`:core:protocol` -> `:core:database` v2 -> `:core:network` -> `:core:genui` -> `:app`), governed by `docs/superpowers/specs/2026-12-14-wave2-chat-genui-cards-design.md` (`W2-D1`-`W2-D10`) and Maddox's `docs/creative/DIRECTION-wave2-chat.md`.

**Tech Stack Additions:** `io.coil-kt.coil3:coil-compose:3.4.0`, `io.coil-kt.coil3:coil-network-okhttp:3.4.0` (Kotlin `2.3.10` metadata, compatible with Kotlin `2.3.20`), `org.commonmark:commonmark:0.33.0`, `commonmark-ext-gfm-tables:0.33.0`, `commonmark-ext-gfm-strikethrough:0.33.0`.

---

## Host Build & Gate Invariants
- Always export: `export JAVA_HOME="$HOME/.jdks/ms-21.0.9" ANDROID_HOME="$HOME/Android/Sdk"`
- Always pass `--no-daemon --max-workers=1 -Dorg.gradle.parallel=false` and run `./gradlew --stop` afterward.
- Run tests, `:app:assembleDebug`, and `:app:lintDebug` in **separate** Gradle invocations.
- Keep `@ExperimentalMaterial3ExpressiveApi` quarantined strictly to `core/designsystem/.../ExpressivePrimitives.kt`.

---

## Kanban Execution Graph (Board: `hylo`)

### Card 1: `W2-DIR` (`designer`, Maddox) — Parallel with `W2-2A`
- **Owned files:** `docs/creative/DIRECTION-wave2-chat.md` (read-only on code; zero Gradle commands)
- **Deliverable:** Creative direction extending Atelier Switchboard across Chats roster, active thread prose & grouped wavy tool-call pills, Floating M3E Composer Dock (`HorizontalFloatingToolbar` + `SplitButtonLayout`), native GenUI inline board chrome, and Approval/Clarify/Vault cards.

### Card 2: `W2-2A` (`coder`) — Module Scaffold + Protocol, Database v2 & Multiplexed Network Engine
- **Owned files:** `settings.gradle.kts`, `gradle/libs.versions.toml`, `core/genui/build.gradle.kts`, `core/genui/src/main/AndroidManifest.xml`, `core/protocol/src/**`, `core/database/src/**`, `core/database/schemas/**`, `core/network/src/**`
- **Tasks:**
  1. Add `:core:genui` module scaffold and Coil `3.4.0` + CommonMark `0.33.0` catalog entries.
  2. Add Wave 2 canonical `:core:protocol` DTOs (`session.list`/`create`/`resume`/`transcript`/`title`/`archive`/`delete`/`undo`/`events.since`, `prompt.submit`/`steer_queued`/`replace_queued`/`resume_queue`, `session.steer`/`interrupt`, `image.attach_bytes`, `GenUiBoardResponse`/`GenUiStateRequest`/`GenUiVersionsResponse`, streaming turn/tool/reasoning/usage events, and `approval`/`clarify`/`sudo`/`secret`/`vault.*`/`request.cancel` contracts). Red-check: null-omitting `prompt.submit` & `image.attach_bytes` base64 redaction.
  3. Room v2 migration (`SessionSummaryEntity`, `PendingSubmissionEntity`, `Migration(1, 2)`, exported `2.json` schema, migration + outbox DAO tests).
  4. Upgrade `GatewaySessionEngine` (`sendRpc` correlation, typed event `SharedFlow`, `(turn_id, segment, offset)` delta dedup helper, per-session replay watermark tracking + `client.hello` catch-up, live `server_requests` routing + `respondServerRequest`/`rejectServerRequest`, `-32601` for desktop-only bridges) and `HermesGatewayRestClient` (GenUI `/api/plugins/hermes-genui/blocks/{id}`, `/state`, `/versions`, `/markdown` endpoints).
- **Gate:** `./gradlew :core:protocol:test :core:security:testDebugUnitTest :core:database:testDebugUnitTest :core:network:testDebugUnitTest --no-daemon --max-workers=1 -Dorg.gradle.parallel=false && ./gradlew --stop`

### Card 3: `W2-2B` (`coder`, parents=`[W2-2A, W2-DIR]`) — `:core:designsystem` Wave 2 Primitives & `:core:genui` Native M3E Renderer
- **Owned files:** `core/designsystem/src/**`, `core/genui/src/**`
- **Tasks:**
  1. Extend `ExpressivePrimitives.kt` (keeping `@ExperimentalMaterial3ExpressiveApi` strictly quarantined in that single file!) with Wave 2 wrappers needed by `:core:genui` and `:app` (`HyloSplitSendButton`, `HyloFabMenu`, `HyloWavyProgressBar`, `HyloFloatingComposerBar`).
  2. Build `:core:genui`:
     - `GenUiDirectiveParser`: extracts standalone `::blocks{id="<8hex>"}` segments from assistant prose (plus streaming partial-tag detection) and `plugin.card` blocks directives.
     - `GenUiBlockModels` + tolerant JSON reader (never crashes on unknown block types or non-finite numbers; safe `http://`/`https://` URL filter; safe recursive arithmetic formula evaluator for `calculator`/`simulate` with zero JS/WebView).
     - `GenUiBoardRepository` & `GenUiLivingBoardRegistry` (first tag owns mounted state; duplicate IDs refresh in place and render `"Updated above · vN"` pointer; debounced 250ms `PUT /blocks/{id}/state` checklist sync; version history `?version=N`; `/markdown` fallback).
     - Native Compose M3E block renderers covering all GenUI block types (`heading`, `text`, `callout`, `kpis`, `stat`, `badge`, `divider`, `link`, `bar`, `button`, `list`, `table` [legacy + structured + search/sort/paginate/pick], `checklist`, `section`, `tabs`, `row`, `columns`, `grid`, `include`, `actions`, `follow_ups`, `tiles`, `form`, `progress`, `streak`, `timeline`, `calendar`, `upnext`, `weather`, `flow` + `steps`, `layers`, `flip`, `images` [Coil 3 + lightbox], `chart` [Canvas M3E charts], `calculator` [live M3E sliders + chart], `heatmap`, `simulate`, `source`) + Full-Screen Expand dialog preserving live state.
  3. Unit + Robolectric Compose tests verifying directive parsing, checklist tick persistence, interactive action/form/table/calculator callbacks, Living Board duplicate pointer & expand state preservation, unknown-block markdown fallback, and URL sanitization.
- **Gate:** `./gradlew :core:designsystem:testDebugUnitTest :core:genui:testDebugUnitTest --no-daemon --max-workers=1 -Dorg.gradle.parallel=false && ./gradlew --stop`

### Card 4: `W2-2C` (`coder`, parent=`[W2-2B]`) — `:app` Chats Hub, Active Chat Timeline, Composer Dock, Agent Cards & Full 7-Module Gate
- **Owned files:** `app/build.gradle.kts`, `app/src/**`
- **Tasks:**
  1. Wire Coil `ImageLoader` backed by Hylo's shared cleartext-enforcing OkHttp client (`HyloApplication` / Hilt DI).
  2. **Chats Hub (`ChatsHubScreen` + `ChatsHubViewModel`):** Replaces placeholder Chats hub with live + stored session list (`session.list(picker = true)`), search filter, pinned rows, running pulse badge, swipe-to-pin/archive pills, `FloatingActionButtonMenu` (`New chat` / `New chat with agent...`), and adaptive two-pane split on `>= 600dp`.
  3. **Active Chat (`ChatThreadScreen` + `ChatThreadViewModel`):**
     - Creates sessions with `source = "gui"` (`W2-D2`) and attaches stored sessions via `session.resume(omit_messages = true)` + `session.transcript(order = "latest")`.
     - Renders streaming Markdown (CommonMark AST -> Compose rich text + syntax-tinted copyable code blocks + GFM tables + compaction dividers), collapsible reasoning foldout, grouped live tool-call pills with `HyloWavyProgressBar`, live context-usage chip, and inline `GenUiBoardHost` for every `::blocks{id="..."}` tag (wiring `onSendPrompt` directly to `prompt.submit`!).
     - Floating M3E Composer Dock (`HyloFloatingComposerBar` + `HyloSplitSendButton`: Send/Stop lead, Queue/Steer/Undo split menu), Photo Picker (`PickVisualMedia` -> `image.attach_bytes`), per-session draft persistence, crash-durable Room outbox (`PendingSubmissionEntity`), and queued-admissions strip (`Steer now` / `Edit` / `Resume queue`).
  4. **Interactive `server_requests` Deck:** `ApprovalCard` (arming guard on `Always`), `ClarifyCard` (1-5 questions), and `FLAG_SECURE` `SecretVaultSheet` (`sudo`/`secret`/`vault.*`) with `request.cancel` removal & `open_requests` replay.
  5. **Onboarding polish:** Fix `Advanced network options` left-indent alignment on `OnboardingScreen.kt`.
  6. Robolectric Compose tests covering Chats Hub + New Chat creation, streaming timeline + inline `::blocks{id="..."}` GenUI rendering & follow-up prompt send, crash-durable outbox retry, Approval arming guard, Clarify submit, and `FLAG_SECURE` SecretVaultSheet cleanup.
- **Gate (3 isolated stages):**
  1. `./gradlew :core:protocol:test :core:designsystem:testDebugUnitTest :core:security:testDebugUnitTest :core:database:testDebugUnitTest :core:network:testDebugUnitTest :core:genui:testDebugUnitTest :app:testDebugUnitTest --no-daemon --max-workers=1 -Dorg.gradle.parallel=false`
  2. `./gradlew :app:assembleDebug --no-daemon --max-workers=1 -Dorg.gradle.parallel=false`
  3. `./gradlew :app:lintDebug --no-daemon --max-workers=1 -Dorg.gradle.parallel=false`
  4. `./gradlew --stop`

### Cards 5 & 6 (Parallel Gates on `W2-2C`): `W2-REVIEW` (cross-family `reviewer`) + `W2-CRITIQUE` (`designer`, Maddox)
- Blind spec, security, GenUI safety, and test integrity review (`@preset/hermes-fallback-heavy`) alongside Maddox creative fidelity critique against `DIRECTION-wave2-chat.md`.
