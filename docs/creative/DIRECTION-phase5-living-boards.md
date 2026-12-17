# Hylo Phase 5 Creative Direction: Living Boards, Android 16 Presence & Home Widgets

**Authority:** `DIRECTION-phase5-living-boards > plan` (`docs/plans/2026-12-16-grok-bot-teammate-mode-plan.md`, Sections 4.3, 5 Phase 5, and 7)
**Inherits:** `docs/creative/DIRECTION-wave1-m3e.md` (**Atelier Switchboard**) and `docs/creative/DIRECTION-wave2-chat.md` (**Editorial Transcript & Console Dock**)
**Scope:** Pinned `GenUiBoardHost` controls (`:core:genui`), `ActiveAgentHeroCard` expandable Living Board, `ChatsHubScreen` "Today" entry & sheet, `ConfigAndEnvPane` Android 16 System reliability & widget-pinning rows, and two `>= 48dp` XML `RemoteViews` Home Widgets.

---

**Reading the brief:** Move high-value teammate outputs and background state out of buried chat logs onto magnetic bench plaques inside `Agents`, `Chats`, and the Android home screen without adding a single stacked chrome bar on `320dp` phones.

---

## Directions

### 1. Atelier Switchboard: Magnetic Desk Blotters & Hardware Plaques (Recommended Extension)
- **Concept:** Treat pinned Living Boards as magnetic desk blotters clipped onto existing bench surfaces: tucked inside `ActiveAgentHeroCard`'s lower disclosure fold, surfaced as a single inline `"Today"` pill in the existing `ChatsHubScreen` filter rail, and distilled onto two calm `RemoteViews` indicator plaques on the launcher.
- **How it works:**
  - **Zero stacked headers in `Chats`:** Rather than adding another horizontal bar above the session list, `"Today"` sits as the leading tonal pill inside `ChatsFilterChipRow` (Classic Mode) or as a single `48dp` icon button beside the filter trigger in `BotModeChatsContent` (Bot Mode), collapsing completely whenever search or multi-select is active.
  - **Bottom-anchored disclosure in `Agents`:** `ActiveAgentHeroCard` keeps its identity stamp and 5 core action buttons (`Bot Chat`, `SOUL.md`, `Guardrails`, `Identity`, `Export`) at the top. Pinned Living Boards attach underneath a hairline divider as a collapsed-by-default `"Living Board"` drawer that expands in place without shoving controls off-screen.
  - **Quiet overflow pinning:** `GenUiBoardHost` places `"Pin to Teammate"`, `"Pin to Today"`, and `"Unpin"` inside a `48dp` `MoreVert` `HyloSegmentedDropdownMenu` in its footer (and full-screen header), showing a compact tonal status indicator only when pinned.
- **Precedent:** **Teenage Engineering Field / TP-7** (one hardware status plaque per channel), **Linear** (pinned views sharing the filter rail rather than spawning a second toolbar), and **Pixel At a Glance / Nothing OS** (3-metric / 3-line launcher summary blocks).
- **Risk:** Tucking `"Today"` into the filter chip rail makes an already-pinned board quieter than a persistent banner. Mitigated by tinting the `"Today"` pill in `primaryContainer` with a `6dp` `tertiary` live dot and firing a `"Pinned to Today"` snackbar with an `"Open"` action at pin time.
- **Buildable first step:** Add the `"More"` `HyloSegmentedDropdownMenu` and pinned status tag to `GenUiQuietBoardFooter` / `GenUiFullScreenExpandDialog`, then wire `ActiveAgentHeroCard` and `ChatsFilterChipRow` against `pinned::profile::<name>` and `pinned::today`.

### 2. Horizon Pinboard (Persistent Split-Stage Peek)
- **Concept:** Reserve a permanent `64dp` atmospheric horizon band directly below `ChatsSearchPill` and at the top of `ActiveAgentHeroCard` that previews 2 live KPIs and pulls open into the full board.
- **How it works:** A continuous `surfaceContainerLow` drawer stays docked above the `PullToRefreshBox` roster, giving constant peripheral visibility to the pinned board.
- **Precedent:** **Google Fitbit (2026)** Today horizon and **iOS Dynamic Island** persistent activity bars.
- **Risk:** On `320dp-412dp` phones, `ChatsHubScreen` already layers Top Bar + Search Pill + Filter Chips + `Needs Attention` + `TEAMMATES` + `PINNED`. Adding a `64dp` peek stage consumes the remaining above-the-fold session list and introduces nested scroll conflicts above `PullToRefreshBox`.

### 3. Cartridge Flip-Card (Two-Sided Agent Hero)
- **Concept:** Flip `ActiveAgentHeroCard` between its front face (Identity + 5 Actions) and back face (Pinned Living Board) via a segmented `"Profile | Board"` switcher in the hero header.
- **How it works:** Keeps `ActiveAgentHeroCard` fixed in vertical height by swapping its body between profile controls and `GenUiBoardHost`.
- **Precedent:** **Apple Weather / Stocks** flip-over detail modules.
- **Risk:** Hides `Bot Chat`, `SOUL.md`, and `Guardrails` behind a mode switch whenever you glance at a teammate's board, and 3D flip transitions fight `Calmer Motion` discipline.

---

## The safe one I'm refusing

**"Pinned Banner Wall & Cloned List Widgets":** Dropping a standalone `"Today's Living Board"` banner bar above the Chats list, rendering pinned boards permanently open inside `ActiveAgentHeroCard`, slapping raw `"Pin"` icon buttons across the GenUI footer until `264dp` widths wrap or clip, leaving `"Keep teammate alerts live"` as an uncontextualized switch, and cloning `widget_hylo_recent_chats.xml` with cramped `32dp` rows for teammates and KPIs. It stacks competing headers on `320dp` phones, pushes `Other profiles` below the fold, and fails `48dp` launcher touch-target audits.

---

## Pick: Atelier Switchboard (Magnetic Desk Blotters & Hardware Plaques)

**Reason:** It preserves the `ChatsHubScreen` expressiveness budget (`0dp` of extra vertical chrome added above the roster), keeps `ActiveAgentHeroCard`'s core agent controls intact at `320dp-412dp`, scales `GenUiBoardHost` footer controls cleanly down to `264dp` content width, and extends the existing `widget_m3e_*.xml` token system into two crisp `>= 48dp` home-screen plaques.

---

## Phase 5 Binding Design Decisions (`P5-D1` to `P5-D7`)

All decisions below are normative for `:core:genui`, `:core:database`, `:core:network`, and `:app` across Phase 5 (`P5-5A`, `P5-5B`, `P5-5C`).

---

### `P5-D1`: `GenUiBoardHost` Pinning Controls & Status Indicator (`:core:genui`)

**Problem solved:** At `320dp` phone width (`16dp` outer screen padding + `12dp` inner board padding), `GenUiBoardHost` has `264dp` of horizontal inner width. Placing `vN`, `Live`, `Copy`, `Expand`, `Pin to Teammate`, `Pin to Today`, and `Unpin` directly inline overflows `264dp`.

1. **Inline Chrome Layout (`GenUiQuietBoardFooter`):**
   - Keep `GenUiQuietBoardFooter` anchored at the bottom of the `GenUiBoardHost` frame so it never competes with a board's own top `Heading` block (`DIRECTION-wave2-chat.md` §4.A).
   - **Start cluster (`Modifier.weight(1f)`):** Existing `vN` version pill (`48dp` min touch box around `26dp` `ExtraSmall` `4.dp` pill) + `"Live"` dot/label (`6dp` `tertiary` circle + `JetBrains Mono` `labelSmall`).
   - **End cluster (strict `<= 2` visible controls on `< 420dp`, `<= 3` on `>= 420dp`):**
     - When `availableWidth >= 420.dp`: keep `Copy Markdown` `IconButton` (`48dp` x `48dp`), `Expand` `TextButton` (`48dp` minHeight, `OpenInFull`), and `MoreVert` `IconButton` (`48dp` x `48dp`).
     - When `availableWidth < 420.dp` (all compact phones `320dp-412dp`): render **`Expand`** (`48dp` minHeight `TextButton`, `genui_expand_$blockId`) + **`MoreVert`** (`48dp` x `48dp` `IconButton`, `Icons.Rounded.MoreVert`, `genui_more_$blockId`), folding `"Copy Markdown"` into the overflow menu so the footer stays under `136dp` on the right and never crushes `vN` + `Live`.
2. **Full-Screen Header Layout (`GenUiFullScreenExpandDialog`):**
   - Keep `"Board #$blockId"` (`titleMediumEmphasized`, `HyloMonoFontFamily`) on the start side and place **`MoreVert`** (`48dp` x `48dp`) immediately before **`Collapse`** (`48dp` minHeight `TextButton`, `genui_collapse_$blockId`) on the end side.
3. **Overflow Menu (`HyloSegmentedDropdownMenu` + `HyloSegmentedMenuItem`):**
   - Every item inherits `minHeight = 48.dp` (`HyloMotion.MinimumTouchTarget`) and segmented `6dp` item corners inside a `20dp` container.
   - Menu items (in order):
     1. **`"Pin to Teammate"`** (icon `Icons.Rounded.PushPin`): shown when `onPinToTeammate != null` and `!isPinnedToTeammate`. Pins `blockId` to the owning/active profile (`AgentProfileEntity.pinnedBoardId`).
     2. **`"Pin to Today"`** (icon `Icons.Rounded.Dashboard` or `Today`): shown when `onPinToToday != null` and `!isPinnedToToday`. Pins `blockId` to `"pinned::today"`.
     3. **`"Unpin"`** (icon `Icons.Rounded.Close` or `PushPin`):
        - Inside an embedded pinned surface (`ActiveAgentHeroCard` or `"Today"` sheet): render single `"Unpin"` item (`onUnpin`).
        - Inside chat when pinned to one target: render `"Unpin"` (with supporting context or direct action removing that pin; when pinned to *both* Teammate and Today, expose `"Unpin from @$profileName"` and `"Unpin from Today"` as two distinct `48dp` items so neither pin is cleared accidentally).
     4. **`"Refresh"`** (icon `Icons.Rounded.Refresh`): triggers `forceRefresh = true` in place when callback is provided.
     5. **`"Copy Markdown"`** (icon `Icons.Rounded.ContentCopy`): always included in overflow on `< 420dp` (and permitted in overflow everywhere for consistency, keeping `genui_copy_markdown_$blockId` attached).
4. **Pinned Status Chip / Indicator:**
   - Rendered at the **top** of `GenUiBoardHost`'s inner `Column` (above the first `GenUiBlock`) ONLY when `showPinnedIndicator && (isPinnedToTeammate || isPinnedToToday)`. Suppress `showPinnedIndicator` when the board is already mounted inside `ActiveAgentHeroCard` or the `"Today"` sheet to avoid redundant `"Pinned"` badges inside a pinned container.
   - Visual treatment: Non-interactive status row (`Row`, `spacedBy(6.dp)`, `padding(bottom = 2.dp)`) with a `Surface(shape = HyloShapeTokens.Small, color = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer)` pill (`padding(horizontal = 8.dp, vertical = 4.dp)`) holding `Icons.Rounded.PushPin` (`12.dp`) + `JetBrains Mono` `labelSmall`:
     - Teammate only: `"Pinned · @$teammateProfile"`
     - Today only: `"Pinned · Today"`
     - Both: `"Pinned · @$teammateProfile · Today"`
   - Because the chip is purely informational (`semantics { contentDescription = ... }`, no `clickable`), it stays crisp at `~24dp` visual height without inflating board top spacing; unpinning happens via the `48dp` `MoreVert` menu.
5. **TalkBack Semantics:**
   - `MoreVert` button: `contentDescription = "Board options"`, plus `stateDescription` summarizing pin state when pinned (e.g., `"Pinned to Today"`).
   - Overflow menu items: `Role.Button` with explicit action labels (`"Pin board to teammate @$profileName"`, `"Pin board to Today"`, `"Unpin board"`).
   - Live status indicator: `liveRegion = LiveRegionMode.Polite` when a board refreshes in place (`isUpdatedInPlace`).

---

### `P5-D2`: `ActiveAgentHeroCard` Expandable Living Board (`AgentsStudioScreen.kt`)

**Problem solved:** `ActiveAgentHeroCard` is already `ExtraLargeIncreased` (`32.dp`) in `primaryContainer` with `20.dp` padding, avatar/title/edit/overflow header, and a `FlowRow` of 5 action pills. Adding an always-expanded board pushes `Other profiles` off-screen and creates card-in-card saturation clashes on `320dp-412dp` phones.

1. **Hierarchy & Vertical Order (Unchanged Top Half):**
   - Keep the top identity `Row` (`64.dp` `AgentPolygonAvatar` + name/slug/description + `Edit` & `MoreVert`) and the `FlowRow` (`Bot Chat`, `SOUL.md`, `Guardrails`, `Identity`, `Export`) in positions 1 and 2. Never move, shrink, or hide these 5 actions on `320dp-412dp` phones.
   - Use `16.dp` outer card padding on `< 360.dp` (or keep `20.dp` on `>= 360.dp` via `BoxWithConstraints` or `16.dp` horizontal inner padding) so an embedded `GenUiBoardHost` at `320dp` still receives `>= 256dp` usable width.
2. **Collapsible `"Living Board"` Disclosure Section (Position 3):**
   - Separated from the action `FlowRow` by `HorizontalDivider(color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.16f))`.
   - **Header Row (`defaultMinSize(minHeight = 48.dp)`, `clip(HyloShapeTokens.Medium)`):**
     - **Disclosure trigger (`Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).clickable(role = Role.Button)`):**
       - `Icons.Rounded.PushPin` (`18.dp`, `onPrimaryContainer`)
       - Title `"Living Board"` (`titleSmallEmphasized`) + 1-line subtitle (`boardTitle` when pinned, `"None pinned"` when `pinnedBoardId == null`, `bodySmall`, `onPrimaryContainer.copy(alpha = 0.8f)`, `maxLines = 1, overflow = TextOverflow.Ellipsis`).
       - Optional `6.dp` `tertiary` live dot beside `"Living Board"` when updated in place.
     - **Trailing Controls (`48.dp` touch targets):**
       - **Refresh button** (visible ONLY when `pinnedBoardId != null`): `IconButton` (`48.dp` x `48.dp`, `Icons.Rounded.Refresh`, `contentDescription = "Refresh pinned board"`). While refreshing in place, swaps to a `18.dp` `HyloLoadingIndicator(color = MaterialTheme.colorScheme.onPrimaryContainer)`.
       - **Expand/collapse chevron**: `Icons.Rounded.ExpandMore` (`20.dp`) rotated `0f -> 180f` via `HyloMotion.spatialFast()` (static snap under `Calmer Motion` / `ANIMATOR_DURATION_SCALE == 0f`), paired with `semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }`.
3. **Default Collapsed State & Expansion Behavior:**
   - Initialize `var livingBoardExpanded by rememberSaveable(profile.profileName) { mutableStateOf(false) }` so switching or opening `Agents` never collapses the viewport below `ActiveAgentHeroCard` on `320dp` phones.
   - Wrap the expanded body in `AnimatedVisibility` (`expandVertically(HyloMotion.spatialDefault()) + fadeIn(HyloMotion.effectsFast())` / `shrinkVertically(HyloMotion.spatialDefault()) + fadeOut(HyloMotion.effectsFast())`).
4. **Expanded States:**
   - **Pinned & Ready (`pinnedBoardId != null`):**
     - Mount `GenUiBoardHost` directly inside a crisp nested container (`shape = HyloShapeTokens.Large` `16.dp`, matching `HyloShapeTokens.nestedCornerRadius(32.dp, 16.dp)`, `surface` / `surfaceContainerLow` fill with `1.dp` `outlineVariant` border so it separates cleanly from `primaryContainer` in Light, Dark, and AMOLED Black).
     - Bind `sessionId = GenUiLivingBoardRegistry.pinnedProfileSessionKey(profile.profileName)` (`"pinned::profile::<name>"`) and `occurrenceKey = "hero_${profile.profileName}_$pinnedBoardId"`, with `showPinnedIndicator = false` and `onUnpin` wired into the board overflow menu.
   - **Refresh-in-Place:**
     - When `CronChanged`, `SessionsChanged`, or manual Refresh runs, invoke `loadOrRefreshBoard(..., forceRefresh = true)` **without clearing `Ready` state**. The existing board blocks remain visible and interactive while the header Refresh slot spins `HyloLoadingIndicator`.
   - **Empty / Unpinned (`pinnedBoardId == null`):**
     - When collapsed: displays only the quiet `48dp` disclosure row (`"Living Board"` / `"None pinned"`) with zero bloated placeholder box.
     - When tapped/expanded: reveals a compact `HyloShapeTokens.Large` (`16.dp`) tonal well (`MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)`, `padding = 12.dp`) containing concise copy: `"No board pinned to @${profile.profileName}. Open a GenUI board in chat and choose Pin to Teammate."` Never render a dead `"Pin board"` button with no picker target.

---

### `P5-D3`: `ChatsHubScreen` "Today" Living Board Entry & Sheet (`ChatsHubScreen.kt`, `BotModeChatsContent.kt`)

**Problem solved:** `ChatsHubScreen` already renders Top Bar, Search Pill, Filter Chip Row, conditional Status Banner, conditional Needs Attention Strip, `TEAMMATES` strip, and `PINNED` strip. Any new full-width header bar breaks compact phone ergonomics.

1. **Compact Entry Point (Zero Extra Vertical Bars):**
   - **Classic Mode (`ChatsHubScreen` -> `ChatsFilterChipRow`):**
     - Mount the `"Today"` entry pill as the **first item inside `ChatsFilterChipRow`** ONLY when `uiState.pinnedTodayBoardId != null && !uiState.isSelectionMode && uiState.searchQuery.isBlank()`.
     - Wrap with `AnimatedVisibility` (`expandHorizontally(HyloMotion.spatialFast()) + fadeIn(HyloMotion.effectsFast())` / `shrinkHorizontally(...) + fadeOut(...)`) so entering search or multi-select collapses it cleanly without jumping the session list.
     - Styling: `Surface` / `FilterChip` pill with `shape = HyloShapeTokens.Full`, `Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)` (`48.dp` touch envelope), `containerColor = MaterialTheme.colorScheme.primaryContainer`, `contentColor = MaterialTheme.colorScheme.onPrimaryContainer`, `1.dp` `MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)` border, `padding(horizontal = 12.dp, vertical = 8.dp)`:
       - Leading `Icons.Rounded.Dashboard` (`16.dp`)
       - Label `"Today"` (`MaterialTheme.typography.labelMediumEmphasized`, `maxLines = 1`)
       - Trailing `6.dp` `tertiary` live dot when the Today board refreshed during the current session.
   - **Bot Mode (`BotModeChatsContent`):**
     - `BotModeChatsContent` has no `ChatsFilterChipRow`; it renders `ChatsSearchPill(weight(1f))` + `BOT_MODE_FILTER_BUTTON` (`48.dp`) on one top `Row`.
     - When `uiState.pinnedTodayBoardId != null && !uiState.isSelectionMode && uiState.searchQuery.isBlank()`, render a `48.dp` `FilledTonalIconButton` (`containerColor = primaryContainer`, `contentColor = onPrimaryContainer`, `Icons.Rounded.Dashboard`, `contentDescription = "Open Today living board"`) with an optional `8.dp` `tertiary` top-end live dot immediately left of `BOT_MODE_FILTER_BUTTON` in that exact `Row`, gated by `AnimatedVisibility`.
   - **Discovery Feedback:** Whenever the user selects `"Pin to Today"` from any `GenUiBoardHost` in chat, show a snackbar `"Pinned to Today"` with an `"Open"` action (`48dp`-compliant snackbar action) so the entry pill in `Chats` is immediately discoverable.
2. **"Today" Living Board Sheet (`HyloBottomSheet`):**
   - Container: `HyloBottomSheet` (`HyloShapeTokens.ExtraLarge` `28.dp` top corners, `surfaceContainerLow`, `statusBarsPadding()`, `navigationBarsPadding()`, predictive back supported).
   - **Sheet Header (`Row`, `fillMaxWidth()`, `defaultMinSize(minHeight = 56.dp)`, `padding(start = 20.dp, end = 8.dp, top = 4.dp, bottom = 8.dp)`):**
     - **Start (`weight(1f)`):**
       - Title `"Today"` (`MaterialTheme.typography.headlineSmallEmphasized`, `onSurface`, `semantics { heading() }`)
       - Provenance subtitle (`JetBrains Mono` `labelSmall`, `onSurfaceVariant`, `maxLines = 1, ellipsis`): `"@${pinnedTodayProfile} · ${boardTitleOrId}"` (plus `" · refreshing"` while reloading).
     - **End Action Cluster (`Row`, `verticalAlignment = Alignment.CenterVertically`):**
       1. **Refresh (`48.dp` `IconButton`):** `Icons.Rounded.Refresh`, `contentDescription = "Refresh Today board"`; swaps to `20.dp` `HyloLoadingIndicator` while refreshing in place.
       2. **Unpin (`48.dp` `TextButton` or `IconButton` with label):** `TextButton` (`defaultMinSize(minHeight = 48.dp)`, `"Unpin"`, `contentColor = MaterialTheme.colorScheme.onSurfaceVariant`, `contentDescription = "Unpin Today board"`). Clears `pinnedTodayBoardId`, dismisses sheet, and offers a snackbar `"Unpinned from Today"` with `"Undo"`.
       3. **Close (`48.dp` `IconButton`):** `Icons.Rounded.Close`, `contentDescription = "Close Today board"`.
   - **Sheet Body (`Column`, `verticalScroll(rememberScrollState())`, `padding(horizontal = 16.dp, bottom = 24.dp)`):**
     - Mounts `GenUiBoardHost` bound to `sessionId = GenUiLivingBoardRegistry.PINNED_TODAY_SCOPE` (`"pinned::today"`) and `occurrenceKey = "today_sheet_$pinnedTodayBoardId"`, with `showPinnedIndicator = false`.
     - If `pinnedTodayBoardId` becomes null or unavailable offline without cache, render a calm centered empty/offline state with a `48.dp` `"Retry"` button or `"Close"` button.

---

### `P5-D4`: Android 16 System Settings Controls (`ConfigAndEnvPane.kt` -> `Android16SystemSubScreen`)

**Problem solved:** Power users need clear opt-in control over persistent background socket delivery (without hidden battery drain) and direct discovery/pinning for all four Hylo home widgets.

1. **`BACKGROUND RELIABILITY` Section (`HyloSegmentedCardGroup`):**
   - Keep `"Battery optimization"` (`BatteryOptimizationSettingsRow`) as Row 1 (`index = 0`).
   - **Row 2 (Opt-in Live Presence Toggle via `AppSettingsSwitchRow`, `minHeight = 60.dp`, `Role.Switch`, `HyloSplitSwitchDivider()`):**
     - **Icon:** `categoryKey = "updates"`, `icon = Icons.Rounded.NotificationsActive` (`36.dp` `HyloCategoryIconBadge`).
     - **Title:** `"Keep teammate alerts live"`
     - **Subtitle (honest foreground-service & battery copy):**
       - When `false`: `"Runs a quiet low-priority notification to keep the gateway socket open for instant approvals, browser handoffs, and routine alerts."`
       - When `true`: `"Active · Low-priority notification keeps teammate alerts and browser handoffs instant in the background."` (If `!batteryOptimizationIgnored`, append `" (Unrestricted battery above recommended.)"`.)
     - **Visual restraint:** Never use `error` red or alarmist badges on this switch; it is an intentional power-user toggle with transparent battery disclosure.
   - **Row 3 (Periodic Widget & Inbox Sync Toggle via `AppSettingsSwitchRow`, `minHeight = 60.dp`, `Role.Switch`, default `true`):**
     - **Icon:** `categoryKey = "sessions"`, `icon = Icons.Rounded.Sync`
     - **Title:** `"Background widget & inbox sync"`
     - **Subtitle:** `"Refreshes pinned Living Brief widgets and routine inbox roughly every 15 minutes when idle."`
2. **`HOME SCREEN` Section (`HyloSegmentedCardGroup`):**
   - Present all 4 pin-capable widgets in one `HyloSegmentedCardGroup` using `AppSettingsNavigationRow` (`minHeight = 60.dp`, `Role.Button`, `Icons.AutoMirrored.Filled.KeyboardArrowRight` trailing arrow), putting the two Phase 5 signature widgets first:
     1. **`"Pin Teammates widget"`** (`categoryKey = "agent"`, `Icons.Rounded.Group`): `"Up to 4 teammates with live status dots and unread counts."` -> `requestPinTeammatesWidget(context)`
     2. **`"Pin Living Brief widget"`** (`categoryKey = "updates"`, `Icons.Rounded.Dashboard`): `"Cached KPIs and checklist lines from your pinned board."` -> `requestPinLivingBriefWidget(context)`
     3. **`"Pin Quick Studio widget"`** (`categoryKey = "general"`, `Icons.Rounded.Widgets`): `"One-tap launcher for new chats, Agents, Routines, and Host."` -> `requestPinQuickWidget(context)` *(keep `HostControlTestTags.APP_PIN_WIDGET_ROW` on this or preserve `"Pin Home Widget"` in `matchesAppAndroid16` search keywords so existing search queries stay intact)*
     4. **`"Pin Recent Chats widget"`** (`categoryKey = "general"`, `Icons.Rounded.Forum`): `"Resume your 3 latest conversations from the home screen."` -> `requestPinRecentChatsWidget(context)`
   - **Launcher unsupported fallback:** When `AppWidgetManager.isRequestPinAppWidgetSupported` is `false` (or returns `false`), show a quiet inline status notice / snackbar: `"Your launcher does not support in-app widget pinning. Long-press your home screen and choose Widgets -> Hylo."`

---

### `P5-D5`: Teammates Quick-DM Home Widget (`widget_hylo_teammates.xml`, XML `RemoteViews`)

**Strict Implementation Rule:** Pure Android XML `RemoteViews` (`LinearLayout`, `TextView`) using `@drawable/widget_m3e_*.xml` and `@color/widget_*`. Zero Compose Canvas or custom views.

1. **Provider Footprint (`res/xml/widget_hylo_teammates_info.xml`):**
   - `targetCellWidth="4"`, `targetCellHeight="3"`, `minWidth="250dp"`, `minHeight="170dp"`, `minResizeWidth="180dp"`, `minResizeHeight="110dp"`, `resizeMode="horizontal|vertical"`, `updatePeriodMillis="1800000"`.
2. **Container & Header (`widget_hylo_teammates.xml`):**
   - Root: `LinearLayout` (`orientation="vertical"`, `padding="14dp"`, `background="@drawable/widget_m3e_surface"`: `24dp` radius, `1dp` `@color/widget_outline` stroke).
   - Header `Row` (`orientation="horizontal"`, `gravity="center_vertical"`):
     - Left (`layout_weight="1"`): `"Teammates"` (`15sp` bold, `@color/widget_on_surface`, `maxLines="1"`) + subtitle (`hostDisplayName` or `"$hostDisplayName · offline"` when cached/disconnected, `11sp`, `@color/widget_on_surface_variant`, `maxLines="1"`).
     - Right action pill (`TextView`, `id="@+id/widget_teammates_btn_chats"`, `layout_height="48dp"`, `minWidth="48dp"`, `background="@drawable/widget_m3e_primary_pill"`, `paddingHorizontal="14dp"`, `gravity="center"`, `text="Chats"` or `"+ New"`, `12sp` bold, `@color/widget_on_primary`): fires signed `ACTION_OPEN_DESTINATION(CHATS)` (or `ACTION_NEW_CHAT`).
3. **2x2 Teammate Tile Grid (Up to 4 Teammates, All `>= 48dp`):**
   - Why 2x2 instead of 4 stacked `48dp` rows: 4 stacked rows (`192dp` + `48dp` header + `28dp` padding = `268dp`) clip on `4x2` / compact `4x3` launcher cells; a 2x2 grid (`2` horizontal rows x `2` `layout_weight="1"` tiles, `6dp` horizontal & `6dp` vertical gap) occupies only `102dp` of body height while keeping every cell `>= 110dp` wide and **`48dp` tall**.
   - **Tile anatomy (`LinearLayout`, `orientation="horizontal"`, `layout_width="0dp"`, `layout_weight="1"`, `layout_height="48dp"`, `minHeight="48dp"`, `gravity="center_vertical"`, `paddingStart="10dp"`, `paddingEnd="10dp"`, `background="@drawable/widget_m3e_tonal_pill"`):**
     1. **Running status dot (`TextView`):** `"●"` (`11sp`, `@color/widget_status_running`, `marginEnd="6dp"`). `View.VISIBLE` when `isRunning`, `View.GONE` when idle (avoid visual noise when idle).
     2. **Teammate name (`TextView`, `layout_weight="1"`):** `displayName` (`13sp` bold, `@color/widget_on_surface`, `maxLines="1"`, `ellipsize="end"`).
     3. **Unread / Attention pill (`TextView`, `marginStart="6dp"`):**
        - Shown (`View.VISIBLE`) only when `totalBadgeCount > 0`; `View.GONE` when `0`.
        - Background: `@drawable/widget_m3e_error_pill` (`@color/widget_error`, `999dp` pill) + `@color/widget_on_error` when `pendingAttentionCount > 0`; `@drawable/widget_m3e_primary_pill` + `@color/widget_on_primary` for routine unread count.
        - Text: `"${count}"` (capped at `"9+"`), `11sp` bold, `minWidth="22dp"`, `paddingHorizontal="6dp"`, `paddingVertical="2dp"`, `gravity="center"`.
   - **Click target:** Each visible tile sets `PendingIntent` on the entire `48dp`-tall tile container firing signed `HyloSystemIntents.ACTION_OPEN_TEAMMATE` (with `EXTRA_INTERNAL_TOKEN`, `machineId`, `profileName`, `canonicalSessionId`).
   - **Partial counts (`1..3` teammates):** Hide unused slots (`View.GONE` when empty or `View.INVISIBLE` on the 2nd column of row 1 if needed so 1 teammate doesn't look broken; hide row 2 completely when `teammates.size <= 2`).
4. **Graceful Empty & Offline States:**
   - **Offline with cached teammates:** Keep the 2x2 grid rendered from Room's cached `AgentProfileEntity` rows; update subtitle to `"${hostDisplayName} · cached"` so the widget stays immediately actionable.
   - **Zero teammates synced (empty state):** Hide the 2x2 grid, show `widget_teammates_empty` (`"No teammates synced yet. Open Hylo to connect a host."`, `12sp`, `@color/widget_on_surface_variant`, `marginTop="12dp"`), and set the `48dp` header pill to `"Open Hylo"` (`ACTION_OPEN_DESTINATION(AGENTS)`).

---

### `P5-D6`: Living Brief Home Widget (`widget_hylo_living_brief.xml`, XML `RemoteViews`)

**Strict Implementation Rule:** Pure Android XML `RemoteViews` backed by Room/DataStore cached `LivingBriefWidgetSnapshot` JSON. Zero Compose Canvas inside `RemoteViews`.

1. **Provider Footprint (`res/xml/widget_hylo_living_brief_info.xml`):**
   - `targetCellWidth="4"`, `targetCellHeight="3"`, `minWidth="250dp"`, `minHeight="170dp"`, `minResizeWidth="250dp"`, `minResizeHeight="110dp"`, `resizeMode="horizontal|vertical"`, `updatePeriodMillis="1800000"`.
2. **Container & `>= 48dp` Header Tap-Through (`widget_hylo_living_brief.xml`):**
   - Root: `LinearLayout` (`orientation="vertical"`, `padding="14dp"`, `background="@drawable/widget_m3e_surface"`).
   - Header `LinearLayout` (`id="@+id/widget_brief_header"`, `orientation="horizontal"`, `minHeight="48dp"`, `gravity="center_vertical"`):
     - Whole header (`>= 48dp` height, full width) and root body tap through via signed `HyloSystemIntents.ACTION_OPEN_BOARD` (`EXTRA_INTERNAL_TOKEN`, `machineId`, `profileName`, `blockId`, `isTodayBoard`).
     - Start (`layout_weight="1"`): Board title (`snapshot.title`, `15sp` bold, `@color/widget_on_surface`, `maxLines="1"`, `ellipsize="end"`) + provenance subtitle (`"@${snapshot.profileName} · ${relativeAge}"`, `11sp`, `@color/widget_on_surface_variant`, `maxLines="1"`).
     - End: Compact `"Open"` pill (`TextView`, `layout_height="48dp"`, `minWidth="48dp"`, `background="@drawable/widget_m3e_primary_pill"`, `paddingHorizontal="14dp"`, `gravity="center"`, `12sp` bold, `@color/widget_on_primary`).
3. **Top Cached KPIs Row (`LinearLayout`, horizontal, `marginTop="8dp"`, up to 3 metric pills):**
   - Contains 3 pre-declared `LinearLayout` KPI sub-cards (`id="@+id/widget_brief_kpi_1..3"`, `layout_width="0dp"`, `layout_weight="1"`, `orientation="vertical"`, `padding="8dp"`, `background="@drawable/widget_m3e_metric_card"`: `12dp` radius, `@color/widget_surface_container`, `1dp` `@color/widget_outline`, `4dp` end margin on cards 1-2).
   - Unused KPI slots (`idx >= snapshot.kpis.size`) are set to `View.GONE` so 1 or 2 KPIs expand gracefully; if `snapshot.kpis.isEmpty()`, hide the entire KPI row (`View.GONE`).
   - Inside each KPI pill (non-clickable display cells inside the root tap-through container):
     - `value + unit`: `15sp` bold, `@color/widget_on_surface`, `maxLines="1"`, `ellipsize="end"`.
     - `label`: `10sp`, `@color/widget_on_surface_variant`, `maxLines="1"`, `ellipsize="end"`.
     - Optional `change`: `10sp` bold, `@color/widget_primary`, `maxLines="1"` (`View.GONE` when null/blank).
4. **Checklist / Summary Lines (up to 3 lines, `marginTop="8dp"`):**
   - Contains 3 pre-declared `TextView` rows (`id="@+id/widget_brief_line_1..3"`, `paddingTop="3dp"`, `paddingBottom="3dp"`, `12sp`, `@color/widget_on_surface`, `maxLines="1"`, `ellipsize="end"`).
   - Prefix convention (deterministic in pure Kotlin snapshot mapping, zero custom drawables required):
     - `checked == true`: `"☑ ${text}"` (muted slightly or `@color/widget_on_surface_variant`)
     - `checked == false`: `"☐ ${text}"` (`@color/widget_on_surface`)
     - `checked == null` (summary / callout line): `"• ${text}"` (`@color/widget_on_surface`)
   - Note: Individual checklist lines inside the widget are **read-only tap-throughs** into the full interactive board inside Hylo (no sub-48dp per-line click targets).
5. **Graceful Empty / No-Pinned-Board & Offline States:**
   - **Offline with cached snapshot:** Render full cached KPIs + checklist lines; suffix header subtitle with `" · cached"` when stale.
   - **No pinned board / empty cache:** Hide KPI row and lines; show `widget_brief_empty_title` (`"No Living Brief pinned"`, `13sp` bold, `@color/widget_on_surface`, `marginTop="10dp"`) + `widget_brief_empty_body` (`"Open a GenUI board in chat and tap Pin to Today."`, `12sp`, `@color/widget_on_surface_variant`, `marginTop="4dp"`). Header `"Open"` pill becomes `"Chats"` (`48dp` height, signed `ACTION_OPEN_DESTINATION(CHATS)`).

---

### `P5-D7`: Hard Invariants & Verification Gates

1. **`@ExperimentalMaterial3ExpressiveApi` Quarantine:**
   - Strictly restricted to `core/designsystem/src/main/kotlin/us/snakepit/hylo/core/designsystem/component/ExpressivePrimitives.kt`. Zero `@OptIn(ExperimentalMaterial3ExpressiveApi::class)` or direct experimental M3E imports in `:core:genui`, `:core:database`, `:core:network`, or `:app`.
2. **Shape Tokens Only (`HyloShapeTokens`):**
   - All new Phase 5 Compose UI uses `HyloShapeTokens` (`ExtraSmall` `4.dp`, `Small` `8.dp`, `Medium` `12.dp`, `Large` `16.dp`, `LargeIncreased` `20.dp`, `ExtraLarge` `28.dp`, `ExtraLargeIncreased` `32.dp`, `Full`).
   - Nested container rule inside `ActiveAgentHeroCard` (`32.dp` outer, `16.dp` padding): inner `GenUiBoardHost` / empty card uses `HyloShapeTokens.Large` (`16.dp`).
   - XML `RemoteViews` drawables mirror `HyloShapeTokens`: `24dp` (`widget_m3e_surface`), `16dp` (`widget_m3e_tonal_pill`), `12dp` (`widget_m3e_metric_card`), `999dp` (`widget_m3e_primary_pill`, `widget_m3e_error_pill`).
3. **WCAG 2.2 AA Contrast (Light, Dark, AMOLED Pure-Black & Widget XML):**
   - Compose surfaces derive exclusively from `MaterialTheme.colorScheme` (plus `GenUiColorPalette`), keeping `#BA1A1A` pinned to `error` and `AmoledOutlineVariant` (`#2A2A34`) on `#000000` AMOLED surfaces.
   - New XML widget tokens (verified via `contrast_check.py`):
     - `widget_status_running`: `#FF146648` light (`5.76:1` on `widget_surface_container` `#ECE8F4`, `6.42:1` on `widget_surface` `#F7F5FC`) / `#FF6DD5A7` dark (`8.52:1` on `#262336`, `9.66:1` on `#1B1926`). On API 31+ (`values-v31` / `values-night-v31`), use `@android:color/system_accent3_700` (light) / `@android:color/system_accent3_200` (dark) or explicit verified hex if accent3 varies by wallpaper.
     - `widget_error` / `widget_on_error`: `#FFBA1A1A` / `#FFFFFFFF` light (`6.46:1`); `#FFFFB4AB` / `#FF690005` dark (`7.72:1`).
4. **Touch Targets (`>= 48dp`) & State Retention:**
   - Every interactive control (GenUI `Expand` & `MoreVert`, `ActiveAgentHeroCard` Living Board header & Refresh button, `"Today"` entry pill & sheet Refresh/Unpin/Close buttons, `ConfigAndEnvPane` switches & widget-pin rows, and every clickable `RemoteViews` widget pill/header) MUST enforce `>= 48dp` width and height.
   - Persist expansion and modal sheet states with `rememberSaveable` or ViewModel state so rotation/theme switches never drop UI state.
5. **Calmer Motion & `ANIMATOR_DURATION_SCALE == 0f`:**
   - All Phase 5 spatial/effect transitions read `HyloMotion.spatial*()` / `HyloMotion.effects*()` (`LocalHyloCalmerMotion.current`). Under `Calmer Motion` or `ANIMATOR_DURATION_SCALE == 0f`, suppress decorative dot pulses, wavy amplitudes, and spring overshoot; chevron rotations and `AnimatedVisibility` panels settle cleanly without blocking clicks or `Espresso`/`ComposeTestRule` idling.
6. **Signed Intents & Multi-Profile Notification Hygiene:**
   - Every widget `PendingIntent` and Phase 5 notification intent (`ACTION_OPEN_BROWSER_HANDOFF`, `ACTION_OPEN_TEAMMATE`, `ACTION_OPEN_BOARD`) MUST carry `EXTRA_INTERNAL_TOKEN` verified with constant-time `MessageDigest.isEqual`.
   - High-risk and `browser.handoff` notifications remain tap-to-open with zero one-tap approval actions.

---

## Anti-Patterns Refused for Phase 5

1. **No stacked header clutter in `Chats`:** Never add a dedicated `"Today's Board"` toolbar row above the session list.
2. **No auto-expanded Hero Board:** Never render `ActiveAgentHeroCard`'s pinned board expanded by default on initial open.
3. **No crowded `264dp` GenUI chrome:** Never put 4+ full-width buttons inline inside `GenUiQuietBoardFooter` on compact phones.
4. **No Compose Canvas inside `RemoteViews`:** Keep both Phase 5 widgets 100% pure XML `RemoteViews`.
5. **No sub-48dp widget pills:** Never ship clickable `wrap_content` chips or checklist rows under `48dp` in `widget_hylo_teammates.xml` or `widget_hylo_living_brief.xml`.
6. **No silent background toggle surprises:** Never enable `"Keep teammate alerts live"` by default without explicit user opt-in and battery/foreground-notification explanation.
