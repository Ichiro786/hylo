# Wave 2 Design Specification: Expressive Chat, Turn Authority, Native GenUI & Agent Cards

- **Date:** 2026-12-14
- **Project:** Hylo (`us.snakepit.hylo`)
- **Scope:** Wave 2 of 5 (builds on verified Wave 1 @ `40991f5`; see `docs/ROADMAP.md`)
- **Status:** Approved

---

## 1. Purpose & Success Criteria

Wave 2 transforms Hylo's **Chats** hub into a full daily-driver Material 3 Expressive chat client for Hermes Agent with canonical turn authority, crash-durable prompt submission, live streaming Markdown & grouped tool calls, native inline **Hermes GenUI (`::blocks{id="..."}`)** visual blocks, and interactive agent->user cards (`approval`, `clarify`, `sudo`, `secret`, `vault.*`).

Wave 2 succeeds when:
1. A user on an Android phone (e.g. Galaxy S26 Ultra) can open the **Chats** hub, browse live and stored sessions (`session.list`), search/pin/archive/delete sessions, start a **New chat** (`session.create(source = "gui")`) with the active or chosen Agent, and exchange real multi-turn streaming conversations.
2. When Hermes invokes `hermes-genui` (`show_blocks`, `market_history`, `find_photos`) and replies with `::blocks{id="<8hex>"}`, Hylo automatically fetches `/api/plugins/hermes-genui/blocks/<id>` and renders the blocks natively inline in Compose Material 3 Expressive (inheriting the active Agent's HCT theme), including live checklist tick persistence (`PUT /blocks/<id>/state`), interactive follow-ups/actions/forms/calculators/sortable tables/charts/photos, Living Board in-place updates + version history, and full-screen expand.
3. Mid-turn controls (`Stop` with `hold_queue = true`, `Steer`, `Queue`, `Steer queued`, `Edit queued`, `Resume queue`, `Undo last turn`) and interactive `server_requests` (`approval` with arming guard on `Always`, `clarify`, and `FLAG_SECURE` `sudo`/`secret`/`vault.*` sheets) operate cleanly against the canonical `hermes-gateway-v1` wire contract.
4. All seven Gradle modules (`:core:protocol`, `:core:designsystem`, `:core:security`, `:core:database`, `:core:network`, `:core:genui`, `:app`) pass unit + Robolectric Compose tests, `:app:assembleDebug`, `:app:lintDebug` (`0` errors), cross-family `W2-REVIEW`, and Maddox `W2-CRITIQUE`.

---

## 2. Numbered Architectural Decisions

- **W2-D1 (New `:core:genui` Module & Verified Dependencies):**
  - Add `:core:genui` (Android library depending on `:core:designsystem`, `:core:protocol`, `:core:network`) to house the `::blocks{id="..."}` parser, typed GenUI block AST, formula evaluator, native Compose M3E block renderers, Living Board state coordinator, and Robolectric Compose tests.
  - Pin Kotlin-2.3.20-compatible coordinates in `gradle/libs.versions.toml`:
    - `io.coil-kt.coil3:coil-compose:3.4.0` + `io.coil-kt.coil3:coil-network-okhttp:3.4.0` (built on Kotlin `2.3.10`; wired to Hylo's shared cleartext-enforcing OkHttp client!)
    - `org.commonmark:commonmark:0.33.0`, `commonmark-ext-gfm-tables:0.33.0`, `commonmark-ext-gfm-strikethrough:0.33.0` (pure Java AST parser for Markdown prose + inline GenUI text).
- **W2-D2 (Desktop-Equivalent Drawing Surface Negotiation):**
  - `session.create` MUST pass `source = "gui"`, `profile = activeProfileName`, and `client = CanonicalClientIdentity(kind = "webapp", name = "Hylo", version = BuildConfig.VERSION_NAME)`.
  - Per `gateway/session_policy.py` (`SURFACES = {'gui': 'desktop'}`), `source = "gui"` registers the session as a drawing surface (`desktop`), enabling `hermes-genui`'s `can_draw()` to emit `::blocks{id="<8hex>"}` inline tags instead of degrading to text fallback.
  - `client.hello` / `client.capabilities` also announces `client = CanonicalClientIdentity(kind = "webapp", name = "Hylo", ...)` alongside `server_requests = true`.
- **W2-D3 (Canonical Session Lifecycle & Paginated Transcripts):**
  - **Roster:** `session.list(profile, scope = "stored", picker = true, limit = 50, query?, cursor?)` merged with `session.list(profile, scope = "live", picker = true)` so actively running sessions surface immediately with a live pulse badge, preview, `git_branch`, `last_active_at`, and `pinned` state.
  - **Attach:** `session.resume(session_id, profile, omit_messages = true)` subscribes the socket and returns `CanonicalSnapshot` (`authority_epoch`, `replay_epoch`, `last_sequence`, `execution_generation`, `pending`, `queue_held`, `prompts`, `open_requests`, `info`).
  - **History Paging:** `session.transcript(session_id, profile, order = "latest", limit = 100, cursor?)` loads newest messages first and pages older history on scroll-up; honors `reset = true` by replacing local transcript rows and handles `row_kind = "compaction"` dividers cleanly.
  - **Mutations:** `session.title`, `session.archive`, `session.delete`, `session.close`, `session.undo`.
- **W2-D4 (Multiplexed `GatewaySessionEngine` & Event Catch-Up):**
  - Upgrade `GatewaySessionEngine` to expose:
    - `suspend fun <Req, Res> sendRpc(machineId, method, params, ...)` with per-request JSON-RPC correlation IDs and timeout handling (`W1` `TimeoutCancellationException -> IOException` preserved).
    - `val events: SharedFlow<GatewayEventEnvelope>` carrying `session_id`, `seq`, `replay_epoch`, `authority_epoch`, `execution_generation`, and typed `GatewayEvent` payloads (`message.start`, `message.delta`, `message.interim`, `reasoning.delta`, `reasoning.available`, `thinking.delta`, `tool.generating`, `tool.start`, `tool.progress`, `tool.complete`, `message.complete`, `session.title`, `session.usage`, `status.update`, `plugin.card`, `request.cancel`, `sessions.changed`, `error`, `notice`).
    - Per-session watermark map `(sessionId -> ReplayWatermark(replayEpoch, lastSequence, authorityEpoch))` fed into `client.hello` on reconnect AND `session.events.since` on resume, triggering full `session.transcript` reload whenever `snapshot_required == true` or `replay_epoch` changes.
    - Deduplication of `message.delta` chunks by `(turn_id, segment, offset)` and segment sealing on `text == null` or `message.interim`.
- **W2-D5 (Room v2 Migration & Crash-Durable Outbox):**
  - Bump `HyloDatabase` from v1 to v2 with an explicit `Migration(1, 2)` (exporting `2.json` schema and testing 1 -> 2 migration!):
    - `session_summaries` (`machineId`, `profileName`, `sessionId`, `title`, `preview`, `lastReply`, `model`, `gitBranch`, `cwd`, `messageCount`, `isRunning`, `isPinned`, `isArchived`, `lastActiveAtEpochMs`, `updatedAtEpochMs`).
    - `pending_submissions` (`submissionId` UUID PK, `machineId`, `profileName`, `sessionId`, `text`, `attachmentPathsJson`, `queued`, `status` [`PENDING` | `ADMITTED` | `FAILED_NON_ADMITTED`], `admissionId`, `createdAtEpochMs`).
  - **Idempotent Retry Invariant:** Generate `submission_id` once client-side before sending `prompt.submit`. Reuse the exact `submission_id` on network failure/reconnect retry so the gateway deduplicates. Clear the pending row and restore the draft ONLY when an error proves non-admission; never double-submit with a fresh UUID.
- **W2-D6 (Turn Control, Queue Management & Image Attachments):**
  - `prompt.submit` supports `submission_id`, `queued`, `attachments`, and `clarify_batch = true`.
  - Mid-turn controls pass exact `execution_generation` from the active `CanonicalSnapshot` / latest event:
    - **Stop (`session.interrupt`):** Sends `hold_queue = true` when the gateway advertises `queue_held != null` so queued user messages pause safely instead of firing unexpectedly.
    - **Steer (`session.steer`):** Injects live course correction into a running turn.
    - **Queued Admissions Strip:** Renders `pending` admissions with inline **Steer now** (`prompt.steer_queued`), **Edit** (`prompt.replace_queued` with new `submission_id`), and **Resume queue** (`prompt.resume_queue`) actions when `queue_held == true`.
    - **Undo (`session.undo`):** Drops the last user turn when idle.
  - **Image Attachments:** Android Photo Picker (`PickVisualMedia`, zero broad storage permissions) encodes selected images (downscaled <= 2048px JPEG/PNG, redacted base64 `toString()`) via `image.attach_bytes`, rendering removable thumbnail pills above the composer.
- **W2-D7 (Native Material 3 Expressive `hermes-genui` Inline Renderer):**
  - **Directive Detection:** Scan assistant prose lines for standalone `::blocks{id="([0-9a-f]{8})"}` (also honor `plugin.card` events with `directive.name == "blocks"`). Strip the raw tag from prose and mount a native `GenUiBoardHost` composable inline at that position. While a turn is still streaming an incomplete tag, show a subtle M3E placeholder pill (`HyloLoadingIndicator` + `"Drawing board..."`).
  - **REST Endpoints (`HermesGatewayRestClient`):**
    - `GET /api/plugins/hermes-genui/blocks/{id}` (optional `?version=N`, `?profile=<activeProfile>`) -> `GenUiBoardResponse(blocks, version, updatedAt, links, align, textAlign, followUps)`
    - `GET /api/plugins/hermes-genui/blocks/{id}/state` & `PUT /api/plugins/hermes-genui/blocks/{id}/state` (debounced 250ms tick sync for `checklist` blocks, <= 20 KB guard)
    - `GET /api/plugins/hermes-genui/blocks/{id}/versions` (version history pill)
    - `GET /api/plugins/hermes-genui/blocks/{id}/markdown` (clean fallback for 404/unknown blocks or "Copy as Markdown" export)
  - **Block Coverage (Native Compose M3E):**
    - **Core & Layout:** `heading`, `text` (inline bold/italic/code/links), `callout` (`info`/`tip`/`warn`), `divider`, `badge`, `stat`, `bar`, `link`, `button`, `section` (fold-out with spatial spring), `tabs`, `row`, `columns`, `grid`, `include` (recursive fetch with cycle/depth-6 guard), `source`.
    - **Data & Visualization:** `kpis` (2-4 metric cards with delta chips & mini sparkline), `list` (ranked/plain with progress bar & tappable `run`/`url`), `table` (legacy & structured typed columns: `text`, `number`, `currency`, `percent`, `date`, `badge`, `link`, `bar`, `sources`, plus search filter, column sort, pagination, aggregates, and interactive multi-row pick -> Send to chat), `chart` (native Compose Canvas M3E `line`, `bar`, `hbar`, `area`, `stacked`, `combo`, `pie`, `donut`, `scatter`, `waterfall`, `histogram`, `range` with touch tooltip), `heatmap`, `progress`, `streak`.
    - **Plans, Explain & Media:** `timeline`, `calendar`, `upnext`, `weather`, `flow` + `steps` (interactive Back/Next walkthrough lighting flow nodes), `layers`, `flip` (tappable flash cards), `images` (Coil 3 horizontal strip + full-screen pinch/lightbox viewer; only `http://`/`https://` URLs).
    - **Interactive:** `checklist` (tickable items persisted via `PUT /blocks/{id}/state`), `actions` & `follow_ups` (tappable buttons/chips sending `run` prompt directly to active chat, rejecting slash/control prefixes matching GenUI safety rules), `tiles`, `form` (prefilled inputs/selects/toggles submitting answers to chat), `calculator` (M3E sliders + safe arithmetic expression evaluator + live chart), `simulate` (step/play formula progression).
    - **Safety & Living Boards:** Only `http://`/`https://` URLs rendered; never execute arbitrary JS or WebViews; never show raw JSON on error (fall back to `/markdown` or clean unavailable state). First occurrence of an `id` owns the mounted live board; subsequent tags of the same `id` refresh the owner in place and render a compact `"Updated above · vN"` jump pill. Every live board provides a quiet **Expand** button opening a full-screen dialog that shares the exact live `GenUiBoardState` (sliders, active tabs, checklist ticks survive expand/collapse).
- **W2-D8 (Interactive Agent->User `server_requests` Deck):**
  - Replace Wave 1's blanket `-32601` reply on all `server_requests` with selective routing:
    - **Supported in Wave 2 (routed to live `PendingServerRequest` queue, surfaced above composer & replayable via `open_requests`):**
      - `approval` (`command` / `access` / `network`): inline M3E card showing tool/command/path/host/risk + `ButtonGroup` choices (`Once`, `Session`, `Always`, `Deny` + optional deny reason on `access`/`network`). Destructive/permanent `Always` requires a 2-step arming tap (`"Tap again to save rule"`).
      - `clarify`: 1-5 questions with single-select/multi-select `ToggleButton` chips or free-text input, submitting `{answers, outcome = "submitted"}` (or cancel `{outcome = "cancelled"}`).
      - `sudo`, `secret`, `vault.code`, `vault.unlock_prompt`, `vault.save_login`: opens a `FLAG_SECURE` modal sheet (same window-flag cleanup discipline verified in Wave 1), returning `ValueResult(value)` (or JSON `{identifier, password}` for `vault.save_login`), never logged or cached.
    - **Unsupported Desktop-Only Bridges (still answered `-32601` immediately):** `terminal.read`, `preview.read`, `preview.act`, `window.read`, `tour`, `device.*`, `setup_beat`, `theme.*`, and any unknown future method.
  - `request.cancel` removes only the matching `requestId` from the queue.
- **W2-D9 (Expressive Chat UI, Adaptive Layout & Onboarding Nit Fix):**
  - **Chats Hub:** Replaces Wave 1's empty Chats placeholder with the live + stored session roster, search bar, pinned strip, swipe-to-pin/archive pills, and `FloatingActionButtonMenu` (`New chat`, `New chat with agent...`).
  - **Active Chat Viewport:** On `COMPACT` (`< 600dp`), opening a chat hides `ShortNavigationBar` for full-bleed reading and floating M3E composer ergonomics (predictive back returns to Chats roster). On `MEDIUM`/`EXPANDED` (`>= 600dp`), renders a responsive two-pane **Roster + Active Chat** split inside the `WideNavigationRail` shell!
  - **Floating M3E Composer Dock:** Single hero expressive element of Active Chat (`HorizontalFloatingToolbar` + `SplitButtonLayout` for Send/Stop + Queue/Steer/Undo menu, photo attach button, queued-prompts strip, live context-usage pill).
  - **Onboarding Alignment Polish:** Remove extra start-padding indent on `Advanced network options` (`OnboardingScreen.kt`) spotted during the S26U smoke test so it aligns flush with `Gateway URL` and `Check host`.
- **W2-D10 (Strict Quarantines, Redaction & Verification Gate):**
  - `@ExperimentalMaterial3ExpressiveApi` stays strictly quarantined inside `:core:designsystem`'s `ExpressivePrimitives.kt` (extend `ExpressivePrimitives.kt` if Wave 2 needs `FloatingActionButtonMenu`, `SplitButtonLayout`, or `LinearWavyProgressIndicator` wrappers).
  - All attachment base64 payloads, `sudo`/`secret`/`vault.*` inputs, and tokens redact `toString()` to `[REDACTED]`.
  - Full 7-module unit + Robolectric Compose tests, `:app:assembleDebug`, `:app:lintDebug` (`0` errors), cross-family `W2-REVIEW`, and Maddox `W2-CRITIQUE`.
