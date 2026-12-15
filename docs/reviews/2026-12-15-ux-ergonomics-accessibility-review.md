# Hylo UX/UI Consistency, Ergonomics & Accessibility Review

*Date: 2026-12-15*
*Target: `Hylo` (`HEAD` `245f0ee`)*
*Scope: `:core:designsystem`, `:core:genui`, `:app/ui/*`, `:app/system/*`, home widget layouts*

---

## Strengths Worth Preserving

- **Design-system quarantine & contrast enforcement:** `@ExperimentalMaterial3ExpressiveApi` is strictly confined to `ExpressivePrimitives.kt` (zero leaks in `:app` or `:core:genui`), and `HyloPaletteEngine` mathematically clamps HCT container/foreground pairs to `>= 7.0:1` AAA in light mode and `>= 4.5:1` AA across dark and AMOLED Pure-Black surfaces.
- **Zero-jitter variable typography:** `HyloTypography` keeps identical `fontSize`, `lineHeight`, and `letterSpacing` across all 15 baseline and 15 `*Emphasized` `GoogleSansFlex` styles, preventing vertical reflow when selection states toggle.
- **Motion & tactile restraint:** Spatial vs. effects springs (`damping = 1.0` on colors, spatial bounce on geometry) are separated cleanly, `HyloExpressiveTheme` checks `Settings.Global.ANIMATOR_DURATION_SCALE == 0f`, and `HyloHaptics` suppresses micro-tick haptics under `Calmer Motion`.
- **High-stakes input safety:** `ApprovalCard` guards permanent `"Always"` rules behind a 2-step arming state with a `400ms` double-tap debounce and `4s` auto-disarm (`ServerRequestDeck.kt:374-458`), and `SecretVaultSheet` / `SessionTokenSecureSheet` / `EnvSecretsSubPane` enforce `FLAG_SECURE` with reliable `DisposableEffect` cleanup.

---

## 1. Accessibility Findings

### [HIGH] A1. Swipe and long-press session actions have zero TalkBack / Switch Access alternatives
- **Where:** `app/src/main/kotlin/us/snakepit/hylo/ui/chat/ChatsHubScreen.kt:747-830`, `910-913`
- **Evidence:** `SwipeableUnsegmentedSessionRow` binds Pin/Unpin and Archive to `SwipeToDismissBox` gestures, and Rename/Delete to `combinedClickable(onClick = onClick, onLongClick = onLongClick)` opening a `DropdownMenu`. Zero `CustomAccessibilityAction`s exist anywhere in `:app` or `:core`.
- **Impact:** Screen-reader, Switch Access, and voice-control users cannot swipe-to-dismiss reliably and often do not discover `onLongClick` menus without explicit custom actions.
- **Fix:** Add `semantics { customActions = listOf(CustomAccessibilityAction(if (session.isPinned) "Unpin" else "Pin") { onTogglePin(); true }, CustomAccessibilityAction("Rename") { onRequestRename(); true }, CustomAccessibilityAction("Archive") { onArchive(); true }, CustomAccessibilityAction("Delete") { onRequestDelete(); true }) }` on `UnsegmentedSessionRowContent`.

### [HIGH] A2. Interactive `GenUiChartBlockView` Canvas is opaque to screen readers and exposes broken non-pie legend taps
- **Where:** `core/genui/src/main/kotlin/us/snakepit/hylo/core/genui/ui/GenUiChartCanvas.kt:121-136`, `180-194`, `262-268`
- **Evidence:**
  1. The `Canvas` wrapper sets static `contentDescription = "${chart.title ?: "Chart"} (${chart.kind.name.lowercase()})"` (`line 192`) and relies on raw `pointerInput { detectTapGestures { ... } }` (`line 180`). TalkBack users hear only `"Chart (line)"` with no series summary, axis range, or bucket values, and cannot step through data points via linear navigation.
  2. Tapping a legend item on any non-pie/donut chart (`line 265-267`) runs `selectedIndex = if (selectedIndex == 0) -1 else 0`, which toggles bucket `0` regardless of which series swatch was tapped, and lacks `role = Role.Button`.
- **Fix:** Include series names, min/max extent, and latest value in the chart's `contentDescription` (or expose focusable bucket semantics / `LiveRegionMode.Polite` on `readoutSummary`), and either filter/highlight the tapped series on legend tap or make non-pie legend items non-clickable so they don't present a deceptive interactive affordance.

### [HIGH] A3. Unlabeled `BasicTextField` inputs in Chat Search and Floating Composer Dock
- **Where:** `app/src/main/kotlin/us/snakepit/hylo/ui/chat/ChatsHubScreen.kt:533-552` and `app/src/main/kotlin/us/snakepit/hylo/ui/chat/ChatThreadScreen.kt:2241-2269`
- **Evidence:** Both `ChatsSearchPill` and `FloatingComposerDock` render a sibling visual placeholder `Text` inside a `Box` only `if (query.isEmpty())` / `if (uiState.draftText.isEmpty())`, with a bare `BasicTextField` underneath carrying no `contentDescription` or `semantics` label.
- **Impact:** Once a user types even one character, the sibling placeholder disappears from the tree and TalkBack announces the focused field as an unlabeled edit box. Even when empty, the sibling `Text` is not semantically bound as the `BasicTextField`'s label.
- **Fix:** Attach `.semantics { contentDescription = "Search sessions, branches, or replies" }` (and `"Message ${uiState.agentDisplayName}"` on the composer `BasicTextField`), and hide the visual placeholder `Text` from separate focus (`clearAndSetSemantics {}`).

### [HIGH] A4. Sub-48dp touch targets on Kanban card move trigger, Home Widgets, and several secondary controls
- **Where:**
  - `app/src/main/kotlin/us/snakepit/hylo/ui/routines/KanbanBoardPane.kt:407-416` — `IconButton(onClick = { moveMenuExpanded = true }, modifier = Modifier.size(32.dp))` explicitly overrides M3's 48dp minimum down to `32.dp` inside a clickable `KanbanTaskCardItem`, creating mis-taps that open the card detail sheet instead of moving it.
  - `app/src/main/res/layout/widget_hylo_quick_launcher.xml:35,53,66,79` & `widget_hylo_recent_chats.xml:47,71,86,101` — All home-screen widget buttons (`40dp`, `34dp`) and recent-chat rows (`36dp`) sit below Android's `48dp` accessibility floor and lack `contentDescription` on status-prefixed rows (`"● "`).
  - `core/genui/src/main/kotlin/us/snakepit/hylo/core/genui/ui/GenUiDataBlocks.kt:824-827` & `GenUiCoreAndBoardHost.kt:1410-1414, 1675-1676` — Clickable table `LINK` cells and `GenUiBlock.Source` inline links use bare `.clickable { onOpenUrl(...) }` on `11sp-12sp` `Text` with no `48.dp` height floor or `Role.Link`.
  - `app/src/main/kotlin/us/snakepit/hylo/ui/host/WorkspaceFilesGitPane.kt:165-170`, `CapabilitiesStudioPane.kt:689,799`, `CronRoutinesPane.kt:408-420` — `IconButton` / `FilledTonalButton(contentPadding = 6.dp)` missing `defaultMinSize(minHeight = 48.dp)`.
- **Fix:** Replace `.size(32.dp)` on `KanbanTaskCardItem`'s move button with `defaultMinSize(48.dp, 48.dp)`, raise widget interactive pill heights (or `minHeight`) to `48dp`, and enforce `HyloMotion.MinimumTouchTarget` on GenUI links and compact action buttons.

### [MEDIUM] A5. Dual clickable targets, missing `Role` / `stateDescription`, and duplicate announcements
- **Where:**
  - `app/src/main/kotlin/us/snakepit/hylo/ui/host/ConfigAndEnvPane.kt:858-926` — Boolean `SettingFieldRow` makes the outer `Row` `.clickable(onClick = onOpenEditor)` (opening a bottom sheet just to show a duplicate boolean toggle!) while mounting an interactive `Switch(onCheckedChange = { ... })` inside it (`line 911`), unlike `AppChatPreferencesGroup` (`line 748`) which properly uses `clickable(role = Role.Switch)` with `Switch(onCheckedChange = null)`.
  - `app/src/main/kotlin/us/snakepit/hylo/ui/agents/GroupRoomsStage.kt:887-897` — Room member selection row isn't toggleable as a row (`Checkbox` alone handles taps), breaking full-row motor accessibility and differing from `GenUiChecklistRow`.
  - `app/src/main/kotlin/us/snakepit/hylo/ui/routines/RoutinesHubScreen.kt:60-110` & `HostControlScreen.kt:71-115` — Custom `Surface(onClick = ...)` top-level sub-tabs lack `Role.Tab` and `selected = selected` semantics, so TalkBack reads them as generic buttons with no active-tab state.
  - `core/designsystem/src/main/kotlin/us/snakepit/hylo/core/designsystem/component/ExpressivePrimitives.kt:922-941` — `HyloFloatingBottomBar` sets `Icon(contentDescription = item.label)` *and* renders `Text(text = item.label)` inside the same `clickable(role = Role.Tab)` `Column`, causing TalkBack to announce `"Chats, Chats"`. Pass `contentDescription = null` on the `Icon`.
  - `app/src/main/kotlin/us/snakepit/hylo/ui/agents/AgentsStudioScreen.kt:943-1013` — `AgentIdentityPickerSheet` colour and shape pickers use `Role.Button` without `selected` semantics (shape options encode selection visually via `"✓"` monogram, which TalkBack reads as `"COOKIE_9"` without announcing selected state).
  - `core/designsystem/src/main/kotlin/us/snakepit/hylo/core/designsystem/component/HyloExpressiveContainers.kt:216-287` & `ChatThreadScreen.kt:1708-1749, 1807-1879` — Expandable disclosures (`HyloExpandableSection`, `CollapsibleReasoningDisclosure`, `GroupedToolCallsPill`, `GenUiBlock.Section`) lack `stateDescription = if (expanded) "Expanded" else "Collapsed"` on the clickable row; putting `"Expand/Collapse"` on a decorative child `Icon` mixes state into the merged label awkwardly.
  - `core/designsystem/src/main/kotlin/us/snakepit/hylo/core/designsystem/component/HyloLatexMath.kt:1993` — `HyloMathBlockCard` sets `contentDescription = "Math formula: $latex"` on the outer `BoxWithConstraints` without `mergeDescendants = true` or `clearAndSetSemantics` on the visual AST child `Text`s, so screen readers can traverse raw fragmented numerator/denominator glyph nodes after announcing the formula.

### [MEDIUM] A6. Inline banners and streaming errors lack `liveRegion` announcements
- **Where:** `StudioDeckShell.kt:1162` (`InlineConnectionStatusBanner`), `ChatThreadScreen.kt:740` (`statusNotice`), `ChatThreadScreen.kt:1581` (`turnError`), `ServerRequestDeck.kt:110` (`ApprovalCard`/`ClarifyCard` arrival).
- **Impact:** When a turn blocks on a tool approval or gateway socket drops mid-turn, sighted users see a prominent card/banner pop above the composer, while TalkBack users waiting on a reply receive no polite/assertive announcement.
- **Fix:** Add `Modifier.semantics { liveRegion = LiveRegionMode.Polite }` (or `Assertive` for `ApprovalCard` / `ReauthRequired`) to transient status banners and incoming `ServerRequestDeck` prompts.

---

## 2. UX & UI Consistency Findings

### [HIGH] C1. Four competing sub-navigation patterns across the four Studio Deck hubs
- **Where:**
  - **Chats (`ChatsHubScreen.kt:590-634`) & Host sub-modes (`HostControlScreen.kt:228-305`):** Capsule `FilterChip` (`HyloShapeTokens.Full`, `surfaceContainerHigh` -> `secondaryContainer`, leading check swap + tick haptics).
  - **Agents (`AgentsStudioScreen.kt:123-143`) & Capabilities (`CapabilitiesStudioPane.kt:106-123`):** Default M3 `FilterChip` (8dp `Small` corners, default M3 colors, no check icon, no haptics on Capabilities sub-tabs).
  - **Routines (`RoutinesHubScreen.kt:60-110`) & Host top tabs (`HostControlScreen.kt:71-115`):** Custom `Surface` with hardcoded `RoundedCornerShape(12.dp)` (`surfaceContainerLow` -> `secondaryContainer`, no haptics in Routines).
  - **Analytics / Config / Model-add (`OpsAndAnalyticsPane.kt:140,327`, `CapabilitiesStudioPane.kt:1194`):** `HyloConnectedButtonGroup` (M3E morphing `ToggleButton` group).
- **Impact:** Moving across the 4 hubs feels like switching between 3 different apps. Worse, `FilterChip` semantically communicates multi-select filtering (like `Cron` / `Other profiles` in Chats), whereas `Agents | Rooms | Models | Capabilities` and `Cron | Blueprints | Inbox | Kanban` are mutually exclusive view switchers.
- **Fix:** Standardize mutually exclusive 2–4 pillar hub switchers on `HyloConnectedButtonGroup` (or a single shared `HyloSubNavPillRow` with `Role.Tab`), and reserve `FilterChip` strictly for boolean/multi-select list filters.

### [MEDIUM] C2. Violation of Roadmap Law #1 & #6 ("Container Restraint on Lists" & "9-Step Shape Tokens") in Waves 3–4
- **Where:**
  - **Law #6 violation (20+ row lists segmented):** `WorkspaceFilesGitPane.kt:245` (`directoryEntries`), `CapabilitiesStudioPane.kt:369` (`installedSkills`), `RuntimeAndMemoryPane.kt:722` (`learningGraph` nodes). All wrap potentially 50–200+ items in `HyloGroupedRowContainer` (`20.dp` outer / `6.dp` inner cards with `10-12dp` spacing) instead of flat unsegmented rows like `ChatsHubScreen` (`DIRECTION-wave1-m3e.md` Law #6: *"Use SegmentedListItem for short 3-7 item groups. Keep 20+ row session lists, file trees, and log streams unsegmented"*). Note also `HyloGroupedRowContainer` is used inside `LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp))` rather than `2.dp` segmented seams, producing `6.dp`-cornered floating cards separated by `10.dp` gaps.
  - **Hardcoded radii & clipped AMOLED borders:** Wave 4 files (`RoutinesHubScreen.kt:138`, `KanbanBoardPane.kt:101,297,382`, `RuntimeAndMemoryPane.kt:131,176,209`, `OpsAndAnalyticsPane.kt:153,289,343,409`) hardcode `RoundedCornerShape(10.dp / 14.dp / 16.dp / 18.dp / 20.dp)` instead of `HyloShapeTokens`, and `HyloSegmentedCardItem` (`HyloExpressiveContainers.kt:129,138`) hardcodes `HyloShapeTokens.ExtraSmall` (`4.dp`) on every item relying purely on parent `Column.clip(24.dp)`—which clips outer AMOLED `1.dp` borders unevenly on the first and last rows.
  - **Chats FAB divergence from Wave 2 spec:** `ExpressivePrimitives.kt:480` builds `HyloFabMenu` (M3E `FloatingActionButtonMenu`), yet `ChatsHubScreen.kt:347-392` bypasses it and stacks two separate permanently visible FABs (`SmallFloatingActionButton` + `FloatingActionButton`), adding permanent visual clutter over the session list while `HyloFabMenu` sits unused in `:core:designsystem`.

### [MEDIUM] C3. Active Chat Top Bar conflates "Rename thread" and "Model picker", and Group Rooms break Atelier Switchboard chat conventions
- **Where:**
  - `app/src/main/kotlin/us/snakepit/hylo/ui/chat/ChatThreadScreen.kt:1041-1105` — Tapping the **Session Title** (`CHAT_TITLE_BUTTON` inside `CHAT_MODEL_PICKER_BUTTON`) opens `SessionModelPickerSheet` instead of renaming the session (`DIRECTION-wave2-chat.md` §2.A specified tapping session identity renames the session; rename is buried 7 items down in the trailing Agent Avatar overflow menu at `line 1186`).
  - `app/src/main/kotlin/us/snakepit/hylo/ui/chat/ChatThreadScreen.kt:1121-1129` vs `StudioDeckShell.kt:1062-1074` — In every hub's top bar, tapping `AgentPolygonAvatar` opens `AgentSwitcherSheet`. In `ActiveChatTopBar`, the exact same `AgentPolygonAvatar` in the exact same top-right slot opens a 9-item session overflow menu (`Model & thinking`, `Context breakdown`, `Checkpoints`, `Branch`, `Export`, `Switch agent`, `Rename`, `Undo`, `Archive`, `Delete`).
  - `app/src/main/kotlin/us/snakepit/hylo/ui/agents/GroupRoomsStage.kt:510-533, 608-678` — Group Room chat puts a heavy bordered `OutlinedTextField` *inside* `HyloFloatingComposerBar` (double-boxing the capsule), renders user messages in `primaryContainer` `20.dp` boxes instead of `surfaceContainerHigh` tail capsules, and wraps every bot reply in a `surfaceContainerLow` card (the exact "Bubble Soup" refused in Wave 2).

### [LOW] C4. Full-screen `GenUiFullScreenExpandDialog` and `GenUiImageLightboxDialog` ignore edge-to-edge system bar insets
- **Where:** `core/genui/src/main/kotlin/us/snakepit/hylo/core/genui/ui/GenUiCoreAndBoardHost.kt:819-860` and `GenUiInteractiveAndPlanBlocks.kt:1732-1773`
- **Evidence:** Both use `Dialog(properties = DialogProperties(usePlatformDefaultWidth = false))` with `Surface(Modifier.fillMaxSize())` and no `statusBarsPadding()` or `navigationBarsPadding()`. On edge-to-edge Android 15/16 devices, `"Board #id"` / `"Collapse"` and the lightbox `"Close photo"` button collide directly with the status bar / camera cutout.

---

## 3. Ergonomics Findings

### [HIGH] E1. Configuration-change / rotation data loss across almost all Wave 3 & Wave 4 editors and forms
- **Where:**
  - `app/src/main/kotlin/us/snakepit/hylo/ui/host/WorkspaceFilesGitPane.kt:379, 454` (`FileEditorSheet` `content`, Git `commitMessage`)
  - `app/src/main/kotlin/us/snakepit/hylo/ui/host/ConfigAndEnvPane.kt:1025, 1455, 1551, 1793` (`EditSchemaSettingSheet` `draft`, `RawYamlConfigSubPane` `yamlDraft`, `EnvSecretEditorSheet` `valueDraft`)
  - `app/src/main/kotlin/us/snakepit/hylo/ui/routines/CronRoutinesPane.kt:497-502, 936` (`CronJobEditorSheet` fields, `BlueprintInstantiateSheet` `fieldValues`)
  - `app/src/main/kotlin/us/snakepit/hylo/ui/routines/KanbanBoardPane.kt:500-502, 564-567, 666-669` (Create Board/Task & Task Detail edits/comment drafts)
  - `app/src/main/kotlin/us/snakepit/hylo/ui/agents/AgentsStudioScreen.kt:269-274, 1048-1051, 1189-1191` & `CapabilitiesStudioPane.kt:1157-1162` & `ServerRequestDeck.kt:177, 582-584` (`ApprovalCard` `denyReason`, `ClarifyCard` multi-step answers)
- **Impact:** Rotating a phone or unfolding a foldable (or resizing a split-screen window) destroys unsaved file edits, raw `config.yaml` edits, multi-step `ClarifyCard` answers, and cron prompt drafts because they use bare `remember { mutableStateOf(...) }` instead of `rememberSaveable` or ViewModel state.
- **Fix:** Move non-secret form drafts to `rememberSaveable` (or ViewModel `SavedStateHandle`), while keeping `SecretVaultSheet` / `.env` secret inputs intentionally ephemeral in `remember`.

### [HIGH] E2. Unconfirmed destructive actions (`Reset Memory`, `Archive` swipe, `Remove fallback`)
- **Where:**
  - `app/src/main/kotlin/us/snakepit/hylo/ui/host/RuntimeAndMemoryPane.kt:696-702` — `"Reset Memory"` (`viewModel.resetMemoryStore("memory")`) sits right next to `"Run Curator"` in a `FlowRow` and wipes the host's memory store on a **single tap with zero confirmation dialog**.
  - `app/src/main/kotlin/us/snakepit/hylo/ui/agents/ModelRoutingStudioPane.kt:447-458` — Tapping the trash icon on a Fallback Provider immediately mutates and saves `config.yaml` with no confirmation or Undo snackbar.
  - `app/src/main/kotlin/us/snakepit/hylo/ui/chat/ChatsHubScreen.kt:722-725` — Swiping left (`35%` threshold) immediately archives a chat session and closes it without an `"Archived · Undo"` snackbar, making accidental horizontal scroll/back-gesture swipes hard to recover from (especially since there is no `"Archived"` filter chip in `ChatsFilterChipRow`).
- **Fix:** Add an `AlertDialog` guard on `"Reset Memory"`, add an `"Archived · Undo"` snackbar + `"Archived"` filter chip in `ChatsHubScreen`, and confirm or undo fallback-provider removal.

### [MEDIUM] E3. Multi-pane / large-screen ergonomics collapse to single-column stretched cards outside `Chats`
- **Where:** `StudioDeckShell.kt:756-790`, `AgentsStudioScreen.kt`, `RoutinesHubScreen.kt`, `HostControlScreen.kt`
- **Evidence:** `Chats` implements a clean two-pane list-detail bench (`320dp/360dp` roster + `720dp`-capped prose canvas) on `>= 600dp`. By contrast, `Agents`, `Routines` (except horizontal `Kanban`), and `Host` stretch single-column `LazyColumn` cards edge-to-edge across the entire tablet/desktop width (`fillMaxWidth()` with no `widthIn(max = ...)` or 2-pane split), forcing long horizontal eye-scans between a setting label on the far left and its `Switch` or action button on the far right.
- **Fix:** Cap single-column operational lists (`Config`, `Cron`, `Agents`, `ModelRouting`) to `widthIn(max = 760.dp)` centered (or adopt 2-pane list-detail for `Workspace Files + Editor` and `Agents Roster + Active Agent / SOUL.md` on `EXPANDED` `>= 840dp` windows).

### [MEDIUM] E4. Nested vertical scroll traps and cramped mobile Kanban / Profile action rows
- **Where:**
  - `app/src/main/kotlin/us/snakepit/hylo/ui/chat/ChatThreadScreen.kt:3006, 3347-3350` & `CronRoutinesPane.kt:678-682` & `ConfigAndEnvPane.kt:952-955, 1154-1158` — Bottom sheets mount fixed/max-height inner `LazyColumn`s (`heightIn(max = 420.dp)` / `height(360.dp)`) or nested `verticalScroll` columns inside draggable `ModalBottomSheet`s. When the IME keyboard opens (e.g., searching models in `SessionModelPickerSheet`), `imePadding()` + header + search field + `LazyColumn` compete for vertical space without collapsing the header.
  - `app/src/main/kotlin/us/snakepit/hylo/ui/routines/KanbanBoardPane.kt:200-216, 301` — `KanbanBoardPane` renders `304.dp`-wide horizontal `LazyRow` lanes. On a `360dp` phone, horizontal paging has no snap behavior (`rememberSnapFlingBehavior`), so columns stop mid-scroll; adding a column chip strip or snap fling makes one-handed column jumping much faster.
  - `app/src/main/kotlin/us/snakepit/hylo/ui/agents/AgentsStudioScreen.kt:420-496` & `CronRoutinesPane.kt:404-484` — Every `AgentProfileEntity` row renders **5 outlined pill buttons** (`SOUL`, `Style`, `Rename`, `Bot Chat`, `Delete`) and every `CronJobCard` renders **6 outlined buttons** (`Run now`, `Pause`, `Runs`, `Edit`, `Stop`, `Delete`) inline on every card, creating button soup and accidental tap hazards while scrolling. Keep 1–2 primary actions inline (`Bot Chat` / `Run now` + `Pause`) and move secondary/destructive actions into an overflow menu or detail sheet.
  - `OnboardingScreen.kt:469-481`, `WorkspaceFilesGitPane.kt:171`, `CapabilitiesStudioPane.kt:235`, `ChatsHubScreen.kt:1151` — Single-line `OutlinedTextField`s (`Machine label`, `Host Path`, `Search Skills Hub`, `RenameSessionDialog`) omit `KeyboardOptions(imeAction = ImeAction.Go / Search / Done)` + `KeyboardActions`, forcing an extra keyboard-dismiss tap before hitting `"Go"`, `"Search"`, or `"Save"`.

---

## Recommended Priority Order

1. **P0 (Quick, high-impact fixes):** Guard `"Reset Memory"` (`E2`), add `"Archived"` filter/undo in Chats (`E2`), add `CustomAccessibilityAction`s to `ChatsHubScreen` rows (`A1`), label the two `BasicTextField`s (`A3`), and fix the `32.dp` Kanban move button + double bottom-bar icon announcement (`A4`, `A5`).
2. **P1 (Consistency & rotation durability):** Convert non-secret sheet/editor `remember` state to `rememberSaveable` (`E1`), unify hub sub-navigation on `HyloConnectedButtonGroup` / `Role.Tab` pills (`C1`), and clean up `ActiveChatTopBar` title-rename vs. model-picker affordances (`C3`).
3. **P2 (Polish & large-screen ergonomics):** Flatten 20+ item `HyloGroupedRowContainer` lists in Files/Skills/Memory (`C2`), collapse 5–6 button card toolbars in Agents/Cron (`E4`), add system-bar insets to full-screen GenUI dialogs (`C4`), improve GenUI Chart accessibility (`A2`), and add `maxWidth` constraints on tablet/desktop panes (`E3`).
