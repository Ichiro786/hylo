# Hylo Wave 2 Creative Direction: Expressive Chat, Native GenUI & Agent Cards

**Scope:** Wave 2 (`:core:designsystem` Wave 2 primitives, `:core:genui` native inline M3E renderer, `:app` Chats Hub, Active Chat Timeline, Floating Composer Dock, and interactive `server_requests` cards).
**Extends:** `docs/creative/DIRECTION-wave1-m3e.md` (**Atelier Switchboard**, Wave 1 baseline `@40991f5`).
**Governing Specs:** `docs/superpowers/specs/2026-12-14-wave2-chat-genui-cards-design.md` (`W2-D1`-`W2-D10`) and `docs/plans/2026-12-14-wave2-chat-genui-cards-plan.md`.

---

**Reading the brief:** Turn Hylo's Chats hub into an operator-grade conversation bench where calm, unboxed editorial prose yields visual priority to one hardware-tactile Floating Composer Dock, inline Agent-tinted GenUI boards, and unmistakable action/security cards.

---

## Directions

### 1. Atelier Switchboard: Editorial Transcript & Console Dock (Recommended Extension)
- **One-line pitch:** Assistant replies read like an open technical notebook on `surface`, while the single expressive hero budget lives in the floating `HorizontalFloatingToolbar` + `SplitButtonLayout` composer dock at the thumb line.
- **How it works:**
  - **Calm timeline, vivid dock:** Assistant prose drops enclosing chat bubbles, grey background fills, and repetitive per-message avatar clutter. User turns stay compact in right-aligned `surfaceContainerHigh` capsules (`20.dp` outer / `4.dp` tail corner) so your own prompts scan instantly against open assistant text. The Floating Composer Dock (`28.dp` `ExtraLarge` capsule with `SplitButtonLayout`) anchors the bottom edge as the screen's sole expressive hero.
  - **Collapsed machine telemetry:** Tool calls coalesce into a single `16.dp` tonal pill per contiguous segment, running `LinearWavyProgressIndicator` (`HyloWavyProgressBar`) only while active and settling into a quiet check + count (`"Used 4 tools · 1.8s"`).
  - **Agent-tinted inline boards:** `::blocks{id="..."}` GenUI boards render inside restrained `20.dp` `surfaceContainerLow` frames with `1.dp` `outlineVariant` seams, inheriting the active Agent's HCT palette while pinning `Good`/`Warn`/`Bad` semantics clear of `#BA1A1A` error crimson.
- **Precedent:** **Teenage Engineering Field / OP-1** (one high-tactility hardware strip anchoring a quiet readout field), **Linear & iA Writer** (unboxed prose hierarchy with monospace telemetry accents), **Edward Tufte / Financial Times** (tight data density inside zero-ornament chart frames), and **Google Messages / Gemini M3E** (`FloatingToolbar` + `SplitButtonLayout` thumb ergonomics).
- **Risk:** If consecutive assistant turns include heavy code blocks, GenUI boards, and open reasoning panels at once, `surfaceContainerLow` nesting can flatten on AMOLED `#000000` or narrow `320dp` viewports. Mitigated by `1.dp` `AmoledOutlineVariant` (`#2A2A34`) hairlines, `720.dp` max prose column width on tablets, and strict `< 460.dp` vertical stacking rules for GenUI `columns` / `kpis`.
- **Buildable first step:** Add the four M3E 1.5.0 wrappers (`HyloSplitSendButton`, `HyloFabMenu`, `HyloWavyProgressBar`, `HyloFloatingComposerBar`) inside `ExpressivePrimitives.kt`, then build `:core:genui` and `ChatsHubScreen` / `ChatThreadScreen` directly against the tokens below.

### 2. Signal Ribbon Stream (Alternative Considered)
- **One-line pitch:** Continuous left-gutter vertical timeline rail threading every user prompt, tool execution, and GenUI board onto a single chronological spine.
- **How it works:** A `2.dp` continuous vertical rail at `28.dp` start offset connects polygon node dots for turns, tool clusters, and compaction markers, echoing CI pipeline logs.
- **Precedent:** **GitHub Actions / Buildkite** live log timelines and **Raycast** step traces.
- **Risk:** Steals `36.dp` of permanent horizontal gutter on `320dp-360dp` phones, cramping GenUI tables, KPI grids, and horizontal-scroll code blocks.

### 3. Split-Card Bento Stream (Alternative Considered)
- **One-line pitch:** Wrap every assistant turn, reasoning trace, and GenUI output inside uniform `24.dp` `surfaceContainer` cards with tinted header bands.
- **How it works:** Every speaker switch starts a new elevated card block on `surfaceContainerLowest`.
- **Precedent:** **Poe / OpenWebUI** card-stacked chat threads.
- **Risk:** Violates Wave 1's "one expressive hero element per screen" invariant, introduces card-inside-card nesting when GenUI `kpis`/`callout`/`table` blocks render, and creates heavy grey visual fatigue across 40+ turn sessions.

---

## The safe one I'm refusing

**"Generic Messaging Bubble Soup":** Rendering every assistant reply inside a `16.dp` `surfaceContainerHigh` bubble next to a `32.dp` avatar, wrapping 40+ sessions in stacked `ElevatedCard` boxes, pinning a full-width edge-to-edge grey input bar at the bottom, dropping 6 separate tool cards mid-stream, and delegating `hermes-genui` blocks to a stock WebView or raw Markdown dump. It ships fast, feels indistinguishable from a template ChatGPT wrapper, wastes `Google Sans Flex` and `MaterialShapes`, and breaks down immediately on complex GenUI dashboards and narrow `320dp` Android phones.

---

## Pick: Atelier Switchboard (Editorial Transcript & Console Dock)

**Reason:** It extends Wave 1's hardware-bench discipline directly into high-frequency daily chat. Keeping assistant prose borderless preserves horizontal breathing room for `320dp` code blocks and native GenUI charts, while spending the expressive budget on the Floating Composer Dock, `HyloFabMenu`, `LinearWavyProgressIndicator` tool clusters, and crisp interactive `server_requests` cards.

---

## Wave 2 Concrete Design & Component Specification

This specification is normative for `W2-2B` (`:core:designsystem` and `:core:genui`) and `W2-2C` (`:app`).

### 0. `:core:designsystem` Quarantine Boundary (`ExpressivePrimitives.kt`)

Per Decision `D6` and `W2-D10`, `@ExperimentalMaterial3ExpressiveApi` remains strictly confined to `core/designsystem/.../ExpressivePrimitives.kt`. Zero opt-ins are permitted in `:core:genui` or `:app`.

Expose four clean, stable Wave 2 wrappers from `ExpressivePrimitives.kt`:

1. **`HyloWavyProgressBar`**
   - Wraps M3E `LinearWavyProgressIndicator`.
   - Active tool calls only: `color = MaterialTheme.colorScheme.primary`, `trackColor = MaterialTheme.colorScheme.primaryContainer`, `strokeWidth = 3.dp`, `wavelength = 24.dp`, `amplitude = if (calmerMotion) 0f else 1f`.
   - Enforce `contentDescription` / semantics for TalkBack (`"Tools running"`).
2. **`HyloFabMenu`**
   - Wraps M3E `FloatingActionButtonMenu`, `ToggleFloatingActionButton`, and `FloatingActionButtonMenuItem`.
   - Toggle button: `56.dp` touch/visual size, `containerColor = primaryContainer`, `contentColor = onPrimaryContainer`, icon crossfades `AddComment` -> `Close` with `HyloMotion.spatialFast()`.
   - Menu items: `primaryContainer` / `secondaryContainer` pills, `heightIn(min = 48.dp)`, `HyloShapeTokens.Full` corners.
3. **`HyloFloatingComposerBar`**
   - Wraps M3E `HorizontalFloatingToolbar` (or detached capsule surface matching `HorizontalFloatingToolbarDefaults` metrics when bespoke IME/multiline sizing is required) with `shape = HyloShapeTokens.ExtraLarge` (`28.dp`), `containerColor = MaterialTheme.colorScheme.surfaceContainerHigh`, subtle `1.dp` `outlineVariant` border in AMOLED/dark mode, and `tonalElevation = 3.dp` / `shadowElevation = 6.dp`.
4. **`HyloSplitSendButton`**
   - Wraps M3E `SplitButtonLayout` (`SplitButtonDefaults.LeadingButton` + `SplitButtonDefaults.TrailingButton`) with `48.dp` minimum touch height envelope around `44.dp` visual pill controls and `2.dp` inner split gap.
   - Exposes `mode` (`Send` / `Steer` / `Stop`), `enabled`, `expanded`, `onLeadClick`, `onExpandToggle`, and dropdown menu slot for `Queue`, `Steer`, `Undo last turn`, and `Stop turn`.

---

### 1. Chats Roster (`ChatsHubScreen` & Two-Pane Split)

#### A. Layout Architecture & Adaptive Breakpoints (`W2-D9`)
- **Compact (`< 600.dp`):** Full-screen Roster inside `StudioDeckShell` (`ShortNavigationBar` visible). Tapping any session navigates to `ActiveChat`, hiding `ShortNavigationBar` and wiring predictive back (`BackHandler`) to return to the Roster.
- **Medium & Expanded (`>= 600.dp`):** Two-pane split inside the `WideNavigationRail` workspace:
  - **Left Roster Pane:** Fixed `320.dp` width on `600..839.dp`; `360.dp` on `>= 840.dp`. Background `surfaceContainerLow` with a `1.dp` trailing `outlineVariant` divider so the Roster reads as an index bench beside the `surface` Active Chat canvas.
  - **Right Active Chat Pane:** `Modifier.weight(1f).fillMaxHeight()`, background `surface`. When no session is open, show a quiet centered editorial empty state (`64.dp` active Agent `AgentPolygonAvatar`, `headlineSmallEmphasized` `"Select a thread"`, `bodyMedium` `"Pick a session from the bench or start a new chat."`).

#### B. Search Bar & Pinned Strip
- **Search Pill:** Sits at the top of the Roster below the top bar/status banner (`padding(horizontal = 16.dp, vertical = 8.dp)`). Height `48.dp`, `shape = HyloShapeTokens.Full`, `color = surfaceContainerHigh`, leading `Icons.Rounded.Search`, placeholder `"Search sessions, branches, or replies"`, trailing `48.dp` clear button when non-empty.
- **Pinned Strip (horizontal `LazyRow`):** Appears only when `pinnedSessions.isNotEmpty()`.
  - Section overline: `"PINNED"` (`labelSmallEmphasized`, `onSurfaceVariant`, `padding(horizontal = 16.dp, bottom = 6.dp)`).
  - Row items (`spacedBy(8.dp)`, `contentPadding = PaddingValues(horizontal = 16.dp)`): Compact tonal `Surface` chips (`shape = HyloShapeTokens.Large` `16.dp`, `color = surfaceContainerHigh`, `widthIn(min = 148.dp, max = 216.dp)`, `heightIn(min = 56.dp)`, `padding(horizontal = 12.dp, vertical = 8.dp)`).
  - Chip anatomy: `24.dp` `AgentPolygonAvatar` (`active = session.isRunning`) + `Column` with 1-line `labelLargeEmphasized` title and 1-line `JetBrains Mono` `labelSmall` (`branch ?: relativeTime`), plus `6.dp` `tertiary` live dot when `isRunning`.

#### C. Unsegmented Session Rows (40+ Session Scalability)
- **Zero card clutter:** Main roster rows sit flat on `surface` (or `surfaceContainerLow` in two-pane mode) with NO individual card borders or `SegmentedListItem` rounding.
- **Row geometry:** `defaultMinSize(minHeight = 68.dp)`, `padding(horizontal = 16.dp, vertical = 12.dp)`, separated by `0.5.dp` hairlines (`outlineVariant.copy(alpha = 0.45f)`) inset `68.dp` at start (`16.dp` outer + `40.dp` avatar slot + `12.dp` gap).
- **Row anatomy (`Row`, `spacedBy(12.dp)`, `verticalAlignment = Alignment.Top`):**
  1. **Leading Avatar (`40.dp` slot):** `36.dp` `AgentPolygonAvatar` (`active = session.isRunning`, `morphOnActive = true`, `onClick = null` so row tap opens the thread). When `session.isRunning`, anchor a `10.dp` `tertiary` live-pulse dot at `Alignment.BottomEnd` with a `2.dp` `surface` knockout ring (pulse alpha `0.55f..1f` via `effectsDefault`; static when `calmerMotion = true`).
  2. **Center Content (`weight(1f)`):**
     - **Top line (`Row`, `spacedBy(8.dp)`):** Session `title` (`titleMediumEmphasized` if `isRunning` or currently selected in split pane, `titleMedium` otherwise; `maxLines = 1, overflow = TextOverflow.Ellipsis`, `weight(1f)`) + trailing timestamp or `"LIVE"` chip (`JetBrains Mono` `labelSmall`, `tertiaryContainer` / `onTertiaryContainer`, `ExtraSmall` `4.dp` corners, `padding(horizontal = 6.dp, vertical = 2.dp)` when `isRunning`, otherwise bare `onSurfaceVariant` relative time).
     - **Middle line:** `preview` / `lastReply` (`bodyMedium`, `onSurfaceVariant`, `maxLines = 1, overflow = TextOverflow.Ellipsis`).
     - **Bottom meta micro-line (`Row`, `spacedBy(8.dp)`):** Bare `JetBrains Mono` `labelSmall` (`onSurfaceVariant`) showing `@profileName`, `"${messageCount} msgs"`, and `gitBranch` (inside a subtle `4.dp` `surfaceContainerHigh` inline tag when non-blank).
- **Swipe-to-Pin / Swipe-to-Archive Pill Reveal:**
  - `SwipeToDismissBox` triggers haptic feedback at the `0.35f` threshold (`HapticFeedbackType.LongPress`).
  - **Start-to-End (Swipe Right):** Reveals `primaryContainer` track (`HyloShapeTokens.Large` `16.dp` inset `4.dp` vertically) with a `Full`-pill `"Pin"` / `"Unpin"` icon+label pill (`onPrimaryContainer`).
  - **End-to-Start (Swipe Left):** Reveals `secondaryContainer` track with a `Full`-pill `"Archive"` pill (`onSecondaryContainer`).
  - **Destructive Delete:** Never bound to swipe. Accessible via long-press context menu or Active Chat overflow menu, guarded by an `AlertDialog` (`"Delete session?"` / `"Permanently removes this transcript from the gateway host."`).

#### D. `HyloFabMenu` Action Choreography
- Anchored bottom-end of the Roster (`padding(16.dp)`, clear of `ShortNavigationBar`).
- Collapsed: `"New chat"` semantics on `ToggleFloatingActionButton` (`56.dp`, `Icons.Rounded.Edit` / `AddComment`).
- Expanded items (2 items, ordered bottom-to-top closest to thumb):
  1. `"New chat"` (`primaryContainer` / `onPrimaryContainer`, immediately calls `session.create(source = "gui")` with active agent).
  2. `"New chat with agent..."` (`secondaryContainer` / `onSecondaryContainer`, opens compact agent picker sheet to pick profile before `session.create(source = "gui")`).

---

### 2. Active Chat Timeline (`ChatThreadScreen`)

#### A. Active Chat Top Bar
- **Compact (`< 600.dp`, `ShortNavigationBar` hidden):** `Row(minHeight = 56.dp, padding(horizontal = 8.dp, vertical = 4.dp), spacedBy(4.dp))`:
  1. **Back Button (`48.dp` `IconButton`):** `Icons.AutoMirrored.Rounded.ArrowBack`, `contentDescription = "Back to chats"`.
  2. **Session Identity (`weight(1f)`):** Tappable (`48.dp` min height) to rename session (`session.title`):
     - Line 1: Session title (`titleMediumEmphasized`, `maxLines = 1, ellipsis`).
     - Line 2: `@${profileName} · ${modelShort}` in `JetBrains Mono` `labelSmall` (`onSurfaceVariant`, `maxLines = 1, ellipsis`).
  3. **Live Context-Usage Meter Chip:** Compact `32.dp` visual pill inside a `48.dp` min-height touch box (`surfaceContainerHigh`, `HyloShapeTokens.Full`, `padding(horizontal = 10.dp)`), rendering `"42%"` (or `"84k"`) in `JetBrains Mono` `labelSmall` with a subtle `2.dp` bottom fill track:
     - `< 80%`: `primary` bar on `surfaceContainerHigh`.
     - `80%..91%`: `tertiary` bar on `tertiaryContainer`.
     - `>= 92%`: `error` bar on `errorContainer` (`onErrorContainer` ink).
     - Tapping opens a compact popover/sheet showing prompt vs completion tokens, context window cap, and model slug.
  4. **Agent Stamp / Overflow (`48.dp`):** `AgentPolygonAvatar` (`visualSize = 36.dp`, `active = isRunning`, opens session actions sheet: `Switch agent`, `Rename thread`, `Undo last turn`, `Archive`, `Delete`).
- **Two-Pane (`>= 600.dp`):** Same top bar without the Back button, `padding(horizontal = 16.dp, vertical = 8.dp)`.

#### B. Timeline Reading Geometry & Speaker Rhythm
- **Width cap:** `Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter)` wrapping items with `widthIn(max = 720.dp)` and `padding(horizontal = 16.dp)` (`24.dp` on `>= 600.dp`).
- **Speaker spacing:** `20.dp` between distinct turns (`user` <-> `assistant`), `8.dp` between segments inside one assistant turn (`Markdown` <-> `ToolGroup` <-> `GenUiBoard`).
- **Assistant Prose (`role = assistant`):**
  - Borderless `bodyLarge` (`16.sp / 24.sp`, `onSurface`) directly on `surface`. Zero enclosing card or bubble.
  - While `isStreaming == true`, draw a quiet `2.dp` vertical `primary.copy(alpha = 0.45f)` accent rail along the start edge of the actively streaming text segment; fade it out (`effectsFast`) when `message.complete` arrives.
  - Inline links (`http://` / `https://` only) render in `primary` with underline; inline code spans use `JetBrains Mono` `14.sp` on `surfaceContainerHigh` (`4.dp` `ExtraSmall` pill padding).
  - GFM Markdown tables (outside GenUI blocks) render inside a horizontal-scrolling `surfaceContainerLow` `Medium` (`12.dp`) container with `1.dp` `outlineVariant` borders so wide Markdown tables never wrap into single-letter columns on `320dp` phones.
- **User Prompt Capsule (`role = user`):**
  - Right-aligned (`Alignment.CenterEnd`), `widthIn(max = 304.dp)` on compact (`440.dp` on `>= 600.dp`).
  - Shape: `RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 4.dp)`.
  - Fill: `surfaceContainerHigh`, ink `onSurface` (`bodyLarge`), `padding(horizontal = 16.dp, vertical = 12.dp)`.
  - Attached images render directly above the capsule in a tight `FlowRow` / `Row` (`12.dp` `Medium` corners, `maxHeight = 148.dp`, `spacedBy(6.dp)`).

#### C. Code Blocks (`JetBrains Mono`)
- Container: `Surface` with `HyloShapeTokens.Medium` (`12.dp`) corners, `color = surfaceContainerLow` (AMOLED: `#0A0A0C`), `1.dp` `outlineVariant` hairline.
- Header strip (`36.dp` height, `surfaceContainer` fill, `padding(start = 12.dp, end = 4.dp)`):
  - Left: Language token (`"kotlin"`, `"bash"`, `"json"`) in `JetBrains Mono` `labelSmall` (`onSurfaceVariant`).
  - Right: `48.dp` min-touch `"Copy"` control (`Icons.Rounded.ContentCopy` + `"Copy"` -> swaps to `Icons.Rounded.Check` + `"Copied"` for `1.5s`).
- Body: `horizontalScroll(rememberScrollState())`, `padding(12.dp)`, `JetBrains Mono` `13.sp / 19.sp` (`onSurface`). Token tinting uses `primary` (keywords), `tertiary` (strings), `secondary` (numbers/types), and `onSurfaceVariant` (comments).

#### D. Collapsible Reasoning Disclosure
- Container: `Surface` (`HyloShapeTokens.Medium` `12.dp`, `color = surfaceContainerLow`, `1.dp` `outlineVariant.copy(alpha = 0.5f)`).
- Header (`defaultMinSize(minHeight = 48.dp)`, `padding(horizontal = 12.dp)`):
  - While streaming reasoning: small `16.dp` `HyloLoadingIndicator` + `"Thinking..."` (`labelLargeEmphasized`, `primary`).
  - Once settled: `Icons.Rounded.Psychology` (`18.dp`, `onSurfaceVariant`) + `"Thought process"` (`labelLarge`, `onSurfaceVariant`) + trailing expand chevron (`spatialDefault` rotation).
- Expanded body: `padding(start = 12.dp, end = 12.dp, bottom = 12.dp)` with a `2.dp` `outlineVariant` vertical rule and `bodyMedium` (`onSurfaceVariant`), auto-scrolling or capped cleanly at `maxHeight = 240.dp` with internal vertical scroll if huge.

#### E. Grouped Tool-Call Pills (`HyloWavyProgressBar`)
- Consecutive tool calls in one segment collapse into a single `Surface` pill (`HyloShapeTokens.Large` `16.dp`, `color = surfaceContainer`, `1.dp` `outlineVariant.copy(alpha = 0.6f)`).
- **Header (`defaultMinSize(minHeight = 48.dp)`, `padding(horizontal = 12.dp, vertical = 10.dp)`):**
  - **Active (`runningCount > 0`):** `Label`: `"Running ${activeToolName}"` (or `"Running ${activeCount} tools"`) in `labelLargeEmphasized` + count chip (`"2/4"` in `JetBrains Mono` `labelSmall`) + chevron. Immediately beneath the header row sits **`HyloWavyProgressBar`** (`fillMaxWidth()`).
  - **Settled (`runningCount == 0`):** Leading `18.dp` `Icons.Rounded.CheckCircle` (`tertiary`, or `Icons.Rounded.Error` in `error` if any failed) + `"Used ${totalCount} ${if (totalCount == 1) "tool" else "tools"}"` (`labelLarge`, `onSurface`) + duration (`JetBrains Mono` `labelSmall`, `onSurfaceVariant`) + expand chevron.
- **Expanded tool list:** Clean `Column(spacedBy(6.dp))` with `1.dp` `outlineVariant.copy(alpha = 0.35f)` dividers between tools; each row displays `JetBrains Mono` `labelMedium` tool name, concise 1-line argument summary, status badge, and truncated output well (`maxLines = 4`, `surfaceContainerLowest`).

#### F. Compaction Dividers (`row_kind = "compaction"`)
- Centered `Row(verticalAlignment = Alignment.CenterVertically, padding(vertical = 8.dp))`:
  - `HorizontalDivider(Modifier.weight(1f), color = outlineVariant.copy(alpha = 0.6f))`
  - Center pill (`surfaceContainerLow`, `HyloShapeTokens.Full`, `1.dp` `outlineVariant`, `padding(horizontal = 12.dp, vertical = 4.dp)`): `"Context compacted"` (`JetBrains Mono` `labelSmall`, `onSurfaceVariant`).
  - `HorizontalDivider(Modifier.weight(1f), color = outlineVariant.copy(alpha = 0.6f))`

---

### 3. Floating M3E Composer Dock (`HyloFloatingComposerBar` + `HyloSplitSendButton`)

- **Dock Position & Insets:** Pinned at bottom of Active Chat (`padding(horizontal = 12.dp)`, `padding(bottom = 12.dp)`, `navigationBarsPadding()`, `imePadding()`). Add `96.dp`+ dynamic bottom content padding to the timeline `LazyColumn` so the last assistant block or GenUI board never hides behind the floating dock.
- **Layered Vertical Stack (`spacedBy(8.dp)`):**
  1. **Interactive `server_requests` Deck** (`ApprovalCard` / `ClarifyCard`, see Section 5).
  2. **Queued-Admissions Strip** (visible whenever `pendingAdmissions.isNotEmpty()` or `queueHeld`):
     - `Surface` (`HyloShapeTokens.Large` `16.dp`, `color = surfaceContainer`, `1.dp` `outlineVariant`, `padding(horizontal = 12.dp, vertical = 8.dp)`).
     - Header/row: `"Queued (${count})"` (`labelMediumEmphasized`, `primary`) + 1-line preview of the next queued prompt (`bodySmall`, `onSurfaceVariant`, `weight(1f)`).
     - Inline actions (`48.dp` min touch height): `"Steer now"` pill (`primaryContainer` / `onPrimaryContainer`), `"Edit"` icon button (`Icons.Rounded.Edit`), and when `queueHeld == true`, a prominent `"Resume queue"` pill (`tertiaryContainer` / `onTertiaryContainer`).
  3. **Main Floating Composer Dock (`HyloFloatingComposerBar`):**
     - **Attachment Thumbnail Strip** (above input row inside the `28.dp` capsule when `attachments.isNotEmpty()`): `LazyRow(spacedBy(8.dp), padding(top = 6.dp, start = 6.dp, end = 6.dp))` with `56.dp` `Medium` (`12.dp`) thumbnails, upload spinner overlay while `image.attach_bytes` runs, and `48.dp` hit-target remove badge (`22.dp` visual dark pill `"×"`).
     - **Primary Input Row (`Row`, `verticalAlignment = Alignment.Bottom`, `spacedBy(4.dp)`, `padding(horizontal = 6.dp, vertical = 4.dp)`):**
       - **Attach (`48.dp` `IconButton`):** `Icons.Rounded.AddPhotoAlternate` (`onSurfaceVariant`, `contentDescription = "Attach image"`).
       - **Prompt Field (`weight(1f)`, `defaultMinSize(minHeight = 44.dp)`):** Transparent text field (`bodyLarge`, `maxLines = 5`, `ImeAction.Default` so Enter inserts newline cleanly on mobile), placeholder `"Ask ${activeAgent.displayName}..."` (when idle) or `"Steer or queue..."` (when running).
       - **Dedicated Stop Pill (ONLY when `isRunning && draftText.isNotBlank()`):** `44.dp` visual pill inside `48.dp` touch target (`errorContainer` / `onErrorContainer`, `Icons.Rounded.Stop`, `contentDescription = "Stop turn"`) so Stop remains a single tap even while typing a steer/queue message!
       - **Trailing `HyloSplitSendButton` (`SplitButtonLayout`):**
         - `isIdle`: Lead = **Send** (`primary` / `onPrimary` when text or attachments non-empty; `surfaceContainerHighest` / `onSurfaceVariant` disabled otherwise); Trail chevron opens menu: `"Queue"` (disabled if idle? or hidden), `"Undo last turn"` (`session.undo`).
         - `isRunning && draftText.isBlank()`: Lead = **Stop** (`errorContainer` / `onErrorContainer`, `Icons.Rounded.Stop`, calls `session.interrupt(hold_queue = true)`); Trail chevron opens menu: `"Resume queue"` (when held), `"Undo last turn"` (disabled while running).
         - `isRunning && draftText.isNotBlank()`: Lead = **Steer** (`primaryContainer` / `onPrimaryContainer`, `Icons.Rounded.Bolt` or `ArrowUpward`, calls `session.steer`); Trail chevron opens menu: `"Queue prompt"` (`prompt.submit(queued = true)`), `"Steer turn"` (`session.steer`), `"Stop turn"` (`session.interrupt(hold_queue = true)`).
- **Offline / Pending Outbox Indicator:** Pending/retrying submissions in `PendingSubmissionEntity` render optimistically at the bottom of the timeline in the User capsule at `0.78f` alpha with a tiny `JetBrains Mono` `"Sending..."` / `"Waiting to reconnect"` micro-caption underneath (`onSurfaceVariant`), never vanishing on socket drops.

---

### 4. Native GenUI Inline Boards (`::blocks{id="..."}` in `:core:genui`)

#### A. Board Framing & Streaming States
- **Streaming Partial Placeholder (`::blocks{...`):** `Surface` (`HyloShapeTokens.Large` `16.dp`, `color = surfaceContainerLow`, `1.dp` `outlineVariant`, `defaultMinSize(minHeight = 52.dp)`), `padding(horizontal = 14.dp, vertical = 10.dp)` with `20.dp` `HyloLoadingIndicator` + `"Drawing board..."` (`labelLarge`, `onSurfaceVariant`).
- **Mounted Inline Board Container:**
  - `Surface` (`HyloShapeTokens.LargeIncreased` `20.dp`, `color = MaterialTheme.colorScheme.surfaceContainerLow`, AMOLED `#0A0A0C`, `1.dp` `outlineVariant.copy(alpha = 0.7f)` border).
  - Inner content padding: `12.dp` (`16.dp` on `>= 600.dp`). Internal sub-cards (`kpis`, `callout`, `table`, `chart`, `tiles`, `form`, `calculator`) use `HyloShapeTokens.Medium` (`12.dp`) corners; micro-chips/bars use `HyloShapeTokens.Small` (`8.dp`) or `ExtraSmall` (`4.dp`).
  - Vertical spacing between sibling blocks inside a board: `10.dp`.
- **Quiet Board Footer / Chrome Bar:**
  - Placed cleanly at the bottom of the board (`Row`, `fillMaxWidth()`, `verticalAlignment = Alignment.CenterVertically`, `padding(top = 6.dp)`), avoiding noisy top headers that compete with a board's own `heading` block:
  - **Left cluster (`weight(1f)`):**
    - Version badge (when `version > 1` or `availableVersions.size > 1`): `48.dp` min-height touch wrapper around a `26.dp` `ExtraSmall` (`4.dp`) pill (`surfaceContainerHigh`, `JetBrains Mono` `labelSmall`, `"v${version}"`) opening a version switcher dropdown (`?version=N`).
    - Living status indicator (when updated in-place): `6.dp` `tertiary` dot + `"Live"` (`JetBrains Mono` `labelSmall`, `onSurfaceVariant`).
    - Optional quiet source count or provenance note (`labelSmall`, `onSurfaceVariant`).
  - **Right cluster:**
    - `"Copy Markdown"` icon button (`48.dp` min touch box, `Icons.Rounded.Description` / `ContentCopy` calling `/markdown`, subtle `onSurfaceVariant`).
    - **Quiet Expand control (`48.dp` min touch box):** `TextButton` / tonal icon+label (`Icons.Rounded.OpenInFull` + `"Expand"`, `labelMedium`, `onSurfaceVariant`). Opens full-screen dialog sharing the exact live `GenUiBoardState` (active tabs, checklist ticks, calculator sliders, form inputs, table sort/filter survive expand/collapse seamlessly!).
- **Living Board Jump Pill (`"Updated above · vN"`):**
  - When a subsequent `::blocks{id="<id>"}` matches an earlier owner board in the same session, update the owner board in place and mount a compact interactive pill at the new message position:
  - `Surface` (`HyloShapeTokens.Full`, `color = primaryContainer`, `contentColor = onPrimaryContainer`, `defaultMinSize(minHeight = 48.dp)` touch box around a `36.dp` visual pill, `padding(horizontal = 14.dp)`):
    - `Icons.Rounded.ArrowUpward` (`16.dp`) + `"Updated above · v${version}"` (`labelMediumEmphasized`). Tapping scrolls smoothly to the owner board index.
- **Fallback & Error Discipline:** Never render raw JSON or a crash box. If a board fetch returns 404/unsupported, attempt `/markdown` cleanly inside the board frame; if offline/unavailable, show a calm tonal `"Board unavailable"` state with a `48.dp` `"Retry"` button.

#### B. Agent-Derived Chart & Semantic Palette (Zero `#BA1A1A` Clash)
Derive `GenUiColorPalette` inside `:core:genui` from `MaterialTheme.colorScheme` (with dark-mode detection via `colorScheme.surface.luminance() < 0.5f`):
- **6 Categorical Chart Series Colors (`chartSeries`):**
  1. `colorScheme.primary` (Agent signature pigment)
  2. `colorScheme.tertiary` (TonalSpot `+60°` companion)
  3. `colorScheme.secondary` (Muted structural companion)
  4. `chartSeries4`: `primary` rotated `+140°` in HCT (`chroma = 48.0`, `tone = if (dark) 76.0 else 44.0`, clamped out of `350°..18°` red error wedge)
  5. `chartSeries5`: `primary` rotated `+215°` in HCT (`chroma = 44.0`, `tone = if (dark) 78.0 else 42.0`, clamped out of `350°..18°`)
  6. `chartSeries6`: `primary` rotated `+290°` in HCT (`chroma = 42.0`, `tone = if (dark) 74.0 else 46.0`, clamped out of `350°..18°`)
- **Pinned Semantic Metric / Callout Colors (Invariant Across All 8 Agent Seeds):**
  - `good` (positive KPI delta, `Live`, completed streak): HCT `(H = 148°, C = 46, T = if (dark) 76 else 36)` with container `(T = if (dark) 20 else 92)`. Never collides even when active agent is `CopperSpark` (`19°`) or `IrisRelay` (`250°`).
  - `warn` (`callout(warn)`, threshold caution): HCT `(H = 44°, C = 54, T = if (dark) 80 else 40)` with container `(T = if (dark) 22 else 92)`.
  - `bad` (negative load/limit breach, `callout(danger)`): Always pinned to `colorScheme.error` / `colorScheme.errorContainer` (`#BA1A1A` seed).
  - `info` / `tip`: `colorScheme.primaryContainer` / `colorScheme.secondaryContainer`.

#### C. Narrow-Phone (`320dp`-`360dp`) Responsive Block Rules
Use `BoxWithConstraints` at the board root (`availableWidth = maxWidth`):
- **`kpis` & `stat`:** `2` columns when `availableWidth < 460.dp` (each card `>= 132.dp` wide, `8.dp` gap), `3..4` columns when `>= 460.dp`. Metric values use `titleLargeEmphasized` with `maxLines = 1` and `TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = 22.sp)` so currency/percent figures never split across two lines.
- **`columns` & `row`:** Stack vertically (`Column(spacedBy(10.dp))`) whenever `availableWidth < 460.dp`; render proportional `Row` side-by-side only when `>= 460.dp` (e.g., inside Expand dialog or tablet split view).
- **`grid` & `tiles`:** On `< 360.dp`, cap at `2` columns (`1` column if card contains multi-line metadata); `3..4` columns on `>= 600.dp`.
- **`table`:**
  - Never squeeze multi-column tables into `< 320.dp`. Wrap the table body in `horizontalScroll(rememberScrollState())` with column widths clamped (`widthIn(min = 76.dp, max = 180.dp)`, first label column `min = 104.dp, max = 160.dp`).
  - Header row uses `surfaceContainer` (`44.dp` height, sortable tap targets `48.dp` height). Rows use `44.dp` min height (`48.dp` when multi-row pick checkboxes are enabled).
  - Search filter field (`48.dp`) sits cleanly above the table; pagination footer (`Prev` / `"1 / N"` / `Next`) enforces `48.dp` buttons. When rows are picked, show a bottom `"Send N selected"` `FilledTonalButton` (`48.dp`).
- **`chart`:** Canvas height `180.dp` inline (`260.dp` inside Full-Screen Expand). Axis labels in `JetBrains Mono` `10.sp` (`onSurfaceVariant`). Legend items flow via `FlowRow(spacedBy(10.dp))` below the chart (never overlaid on plot bars). Touch/drag inspection shows a high-contrast `surfaceContainerHighest` tooltip card (`Medium` `12.dp`) pinned cleanly inside bounds.
- **`checklist`:** Each row enforces `defaultMinSize(minHeight = 48.dp)` with a full-row tap target toggling `PUT /blocks/{id}/state` (250ms debounce).
- **`actions`, `follow_ups`, `button`:** `FlowRow(horizontalArrangement = spacedBy(8.dp), verticalArrangement = spacedBy(8.dp))`. Every chip/button sets `defaultMinSize(minHeight = 48.dp)` and allows multi-line label wrapping (`softWrap = true`, never `ellipsis`) so long follow-up prompts stay 100% readable at `320dp`.
- **`calculator` & `simulate`:** Parameter sliders stack `1` per row (`48.dp` touch envelope around M3 `Slider`, `JetBrains Mono` live value badge on the right). Computed outputs sit in a 2-column KPI strip above the live `Canvas` chart (`180.dp`).
- **`images`:** Horizontal `LazyRow(spacedBy(8.dp))` with `196.dp x 132.dp` (`Medium` `12.dp`) Coil 3 thumbnails (`http://`/`https://` only); tapping opens the full-screen pinch-zoom lightbox.
- **`flow` & `steps`:** `steps` Back/Next controls (`48.dp` `ButtonGroup`) highlight active `flow` nodes cleanly in `primaryContainer` / `primary` border with `spatialDefault` transitions; `flow` scrolls horizontally if wider than `availableWidth`.

---

### 5. Interactive `server_requests` Deck (`ApprovalCard`, `ClarifyCard`, `SecretVaultSheet`)

When multiple `open_requests` are queued, display a compact `"${index + 1} of ${total}"` badge (`JetBrains Mono` `labelSmall`, `surfaceContainerHighest`) in the card header so only the active front card occupies screen height above the composer.

#### A. `ApprovalCard` (`command` / `access` / `network`)
- **Container:** `Surface` (`HyloShapeTokens.LargeIncreased` `20.dp`, `color = surfaceContainerHigh`, `padding = 14.dp`, `1.dp` border: `error.copy(alpha = 0.65f)` when high-risk/destructive, `outlineVariant` otherwise).
- **Header:** Shield/Terminal icon + `"Approval needed"` (`titleSmallEmphasized`) + risk/kind chip (`"HIGH RISK"` in `errorContainer` / `onErrorContainer`, or `"COMMAND"` / `"ACCESS"` / `"NETWORK"` in `secondaryContainer`).
- **Payload Well:** `Surface` (`Small` `8.dp`, `color = surfaceContainerLowest`, `padding = 10.dp`, `fillMaxWidth()`) displaying the exact command, path, or host in `JetBrains Mono` `bodySmall` (`maxLines = 4`, expandable via `"Show full"` if truncated).
- **Action Controls (`ButtonGroup` / `FlowRow`):**
  - On `< 380.dp`, lay out in a clean 2x2 grid (`spacedBy(8.dp)`); on `>= 380.dp`, single horizontal `ButtonGroup` row (`48.dp` height):
    1. **`Once`** (`FilledTonalButton`, `primaryContainer` / `onPrimaryContainer`)
    2. **`Session`** (`OutlinedButton`)
    3. **`Always`** (2-step arming guard: idle label `"Always"` in `OutlinedButton`; first tap switches to `errorContainer` / `onErrorContainer` with **`"Tap again to save rule"`** and auto-disarms after `4.0s` if untouched)
    4. **`Deny`** (`TextButton` in `error` ink; toggles an optional 1-line `"Deny reason (optional)"` input for `access`/`network` requests)

#### B. `ClarifyCard` (`clarify` 1-5 Questions)
- **Container:** `Surface` (`HyloShapeTokens.LargeIncreased` `20.dp`, `color = surfaceContainerHigh`, `1.dp` `outlineVariant`, `padding = 14.dp`).
- **Header:** `"Agent question"` (`titleSmallEmphasized`) + step counter `"1 / ${questions.size}"` (`JetBrains Mono` `labelSmall`) + quiet `"Cancel"` `TextButton` (`48.dp` height, submits `{outcome = "cancelled"}`).
- **Body:** Active question prompt (`bodyLargeEmphasized`) + `FlowRow(spacedBy(8.dp))` of M3E `ToggleButton` chips (`defaultMinSize(minHeight = 48.dp)`, `Large` `16.dp` -> `Full` pill corner morph on selection via `spatialFast`, `primaryContainer` when checked). Include an `"Other..."` `OutlinedTextField` (`Small` `8.dp` corners) when custom input is allowed.
- **Footer:** `"Next"` / `"Submit answers"` primary `Button` (`48.dp` height, `HyloShapeTokens.Full`, `primary` / `onPrimary`) + `"Back"` `TextButton` when on question `> 1`.

#### C. `SecretVaultSheet` (`sudo`, `secret`, `vault.code`, `vault.unlock_prompt`, `vault.save_login`)
- **Security Invariant:** Opens as a `ModalBottomSheet` (`ExtraLarge` `28.dp` top corners) with `WindowManager.LayoutParams.FLAG_SECURE` applied to the sheet dialog window on mount and cleared reliably on dispose (`DisposableEffect`). Input state is cleared immediately after submit and redacted in `toString()` (`[REDACTED]`).
- **Header Hierarchy:**
  - `40.dp` `AgentPolygonAvatar(shapeId = AgentShapeId.PENTAGON, containerColor = tertiaryContainer, contentColor = onTertiaryContainer)` with lock icon inside.
  - Title (`headlineSmallEmphasized`) + `JetBrains Mono` `labelSmall` security badge (`"FLAG_SECURE · NEVER LOGGED"` in `surfaceContainerHigh`).
- **Exact Method Copy:**
  - `sudo`: Title `"Sudo password"`, body `"Sent once to the active gateway session. Never cached or written to disk."`, masked password input, primary CTA `"Authenticate"`.
  - `secret`: Title `"Secret required"`, body `"Requested by the active tool run. Masked and redacted from all logs."`, masked input, primary CTA `"Submit secret"`.
  - `vault.code`: Title `"Verification code"`, body `"Enter the one-time 2FA code for ${targetLabel}."`, `JetBrains Mono` OTP input, primary CTA `"Verify code"`.
  - `vault.unlock_prompt`: Title `"Unlock vault"`, body `"Enter your ${backendName} passphrase to unlock host credentials."`, masked passphrase input, primary CTA `"Unlock"`.
  - `vault.save_login`: Title `"Save host login"`, body `"Saves credentials in the host vault for ${host}. Hylo keeps no local copy."`, `"Username or email"` + masked `"Password"` inputs, primary CTA `"Save & continue"`.
- **Footer:** Primary CTA (`Button`, `48.dp` height, `HyloShapeTokens.Full`) + `"Cancel"` (`TextButton`, `48.dp` height).

---

### 6. Wave 1 Carryover Polish (`OnboardingScreen.kt`)

- Remove the extra horizontal start-padding indent on the `"Advanced network options"` toggle row in `OnboardingScreen.kt` so its left edge aligns flush (`16.dp` outer margin) with `"Gateway URL"` and `"Check host"`.

---

## Anti-Patterns Refused for Wave 2

1. **No assistant chat bubbles:** Never wrap multi-paragraph assistant prose in grey cards; keep reading open on `surface`.
2. **No 40-card roster walls:** Never render the main chronological session list inside `Card` or `SegmentedListItem` boxes.
3. **No permanent wavy bars:** Never show `HyloWavyProgressBar` on settled or idle tool-call pills; convert to a quiet check + count once finished.
4. **No single-tap permanent approvals:** Never execute `Always` approval without the two-step `"Tap again to save rule"` arming state.
5. **No clipped `320dp` GenUI blocks:** Never squeeze multi-column tables or `follow_ups` chips into single-line ellipsis traps on narrow phones; wrap chips and horizontally scroll tables.
6. **No WebViews or raw JSON fallbacks:** Render `hermes-genui` blocks natively in Compose M3E and degrade errors cleanly to `/markdown`.
