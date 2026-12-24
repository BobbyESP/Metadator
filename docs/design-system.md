# Design system & adaptive layouts

Authoritative UI and adaptivity contract for Metadator. Read this before creating or modifying any
screen, sheet, dialog, or shared composable.

Related docs: [blur.md](blur.md) (frosted surfaces, halos, `BlurLevel`) and
[motion.md](motion.md) (`SharedTransitionLayout`, `NavigationMotion`, shape morphs).

## Foundations

- **Material 3 Expressive via `:core:designsystem` only.** Never restyle raw Material components per
  screen and never use deprecated APIs (the build enforces zero deprecation warnings).
- **Theme:** `MetadatorTheme` runs `MaterialExpressiveTheme` with one lifetime
  `MotionScheme.expressive()` instance and cached off-main-thread MaterialKolor schemes. Schemes are
  swapped, never animated.
- **Per-artwork color:** Destinations with artwork (editor, player, album/artist pages, single-album
  batches) nest `MetadatorAccentTheme` seeded from `ArtworkAccentSource`.
  Collection pages apply a subtle `drawWithCache` tint (`primaryContainer`) directly to the hero
  container so it scrolls cleanly with the header without per-frame allocations.
- **Typography & brand colors:** Bundled variable `Instrument Sans` (italic for display and top
  headlines, upright for body). Never use `BrandColors` directly in screens—it only seeds the
  default theme and system surfaces (launcher icon, splash screen).
- **Elevation:** Use tonal surface containers (`surfaceContainer*`) for hierarchy and
  [blur.md](blur.md) modifiers instead of Material shadows for floating surfaces.

## Tokens (`:core:designsystem/theme/Tokens.kt`)

### Spacing

| Token | Value | Use |
|---|---|---|
| `Spacing.extraSmall` | `4.dp` | Tight internal gaps (e.g. between grouped items) |
| `Spacing.small` | `8.dp` | Compact spacing, chip/icon gaps |
| `Spacing.medium` | `12.dp` | Medium gaps inside cards/sections |
| `Spacing.large` | `16.dp` | Standard element separation |
| `Spacing.extraLarge` | `24.dp` | Section and column separation |
| `Spacing.huge` | `32.dp` | Major visual breaks |
| `Spacing.screen` | `16.dp` | Horizontal screen edge margin |
| `Spacing.floatingClearance` | `112.dp` | Extra bottom list padding clear of floating toolbars / player bar |
| `Spacing.contentMaxWidth` | `720.dp` | Max readable width for forms, settings, and single-column content |

### Grouped shapes (`GroupShapes`)

Grouped lists and stacked fields round outer corners (`largeIncreased`) and keep inner joints tight
(`extraSmall`):

- `GroupShapes.itemShape(index, count)` — vertical stack of fields or custom rows.
- `GroupShapes.cellShape(first, last, start, end)` — multi-column grid of fields/cells.
- `GroupShapes.focusedShape(shape, focused)` — rounds a focused non-list item (e.g. `TonalTextField`)
  on `fastSpatialSpec`.
- `GroupShapes.listItemShapes(index, count)` — for short static groups of `SegmentedListItem`.
- **`GroupShapes.listItemShapeSet()`** — always hoist once per `LazyColumn` and call `.of(index, count)`
  so scrolling rows share shapes instead of allocating per item.

## Component selection matrix

Use the exact Metadator component for each UI pattern. Do not substitute stock Material equivalents.

| UI need | Use | Never use |
|---|---|---|
| Text input | `TonalTextField` (`:core:designsystem`), `TagTextField` / `TagChipsField` (`:core:ui`) | `OutlinedTextField`, underlined filled `TextField` |
| Opening the system file or photo picker | `rememberPickerLaunch(launcher)` (`:core:ui`), which shows a message when the device has no picker | `launcher.launch(...)`, which crashes there |
| On / off setting | `SwitchItem` (dependent options unfold beneath it with theme motion) | Chips, bare `Switch` rows |
| Few short exclusive choices (1 word each) | `ConnectedChoices` (e.g. library tabs, theme mode) | `TabRow`, filter chips |
| Few exclusive choices in a header row with little room | `ConnectedIconChoices`: the selected option shows icon and label, the others only their icon, labelled for TalkBack (e.g. the lyrics editor's type) | Icon-only choices without labels, a second row of tabs |
| Few exclusive choices needing description | `RadioItem`s with supporting text | Filter chips |
| One or several of many options | `SelectorItem` opening a sub-page of `RadioItem`s / `CheckItem`s in the same sheet/screen | Wall of chips, huge dropdowns |
| Presets for a text field | `ActionMenu` on the field's trailing icon | Inline chip rows |
| List filter / action pill / read-only fact | `ToggleChip` / `ActionChip` / `LabelChip` | Chips for persistent settings |
| A chip of its own (two lines, custom content) | A `Surface` with `shape = rememberChipShape(interactionSource, selected)` and the same `interactionSource` | A fixed chip shape that does not react to presses |
| Popup menus | `ActionMenu` (`MenuAction` list, auto-closes), `PopupMenu`, `PopupMenuGroup` | Raw Material `DropdownMenu` |
| Header actions for a whole view (Play, Edit all, Shuffle) | `ActionButtonGroup` (`prominent = false` when main action is elsewhere, e.g. editor cover) | Hand-laid-out `Row` of buttons that clip labels |
| Floating bottom actions (Save, selection actions) | `FloatingActionToolbar` + `Modifier.bottomControl()` | Top-bar icon overflow for primary actions |
| Dialogs | Material dialog with **`properties = blurBehindDialogProperties()`** | Default `DialogProperties()` without blur |
| Bottom sheet whose content changes height | `MetadatorBottomSheet(animateSize = true)`, with conditional sections in `AnimatedVisibility` on theme motion | Sections popping in and out, or `animateSize` around an `AnimatedContent` that already resizes |
| Third dialog action (e.g. Clear beside Cancel / Apply) | `BasicAlertDialog` with the neutral action alone on the leading side | Action chips in the dialog body |
| Navigation row / section header / empty state / loading | `NavigationItem`, `SectionHeader` (a heading for TalkBack), `PlaceholderCard` (max `480.dp`), `ShapedIcon`, `LoadingScreen` | Ad-hoc headers or raw spinners |
| Music / artwork primitives (`:core:ui`) | `TrackListItem`, `ArtworkImage`, `CoverStack`, `CoverCollage` (up to four covers in one shape: the library rows of artists and folders), `CollectionCard` (album grid; extra-large corners, scales down while pressed), `PlayingBars` | Custom image loaders or duplicated track rows |

### Chips

Every chip morphs its shape on press with the Material Expressive chip shapes
(`FilterChipDefaults.shapes()`: medium at rest, full when selected, small while pressed), on the
theme's fast spatial motion. `ToggleChip` gets it from `FilterChip`'s `shapes`; `ActionChip` wraps
`AssistChip`, which has no `shapes` parameter in Material3 1.5, so it passes
`rememberChipShape(interactionSource)` with its own interaction source. The morph is read while
drawing. Outside `:core:designsystem`, use these components rather than a raw `AssistChip`,
`SuggestionChip`, `FilterChip` or `ElevatedAssistChip`; `TagChipsField` (`:core:ui`) keeps its
`InputChip` with `InputChipDefaults.shapes()`.

### Surface-context colors (Screen vs. Sheet vs. Dialog)

Bottom sheets (`surfaceContainerLow`) and dialogs (`surfaceContainerHigh`) have elevated container
tones. Grouped rows and text fields placed on them **must** pass the matching surface colors or
they lose contrast and shape:

| Container surface | Grouped rows (`GroupedItems.kt`) | Text fields (`TextFields.kt`) |
|---|---|---|
| Screen (`surface`) | `GroupedItemDefaults.colors()` (`surfaceContainerLow`) | `TonalFieldDefaults.colors()` (`surfaceContainer` → `surfaceContainerHighest`) |
| Bottom sheet (`surfaceContainerLow`) | `GroupedItemDefaults.sheetColors()` (`surfaceContainerHigh`) | `TonalFieldDefaults.sheetColors()` (`surfaceContainerHigh` → `surfaceContainerHighest`) |
| Dialog (`surfaceContainerHigh`) | — | `TonalFieldDefaults.dialogColors()` (`surfaceContainerLow` → `surfaceContainerLowest`, sunken well) |

### Expressive polygon shapes (`ExpressiveShapes`)

- Use `ExpressiveShapes.cookie(lobes)` **only** on standalone solid fills (empty states, color
  swatches) or one prominent image (artist page header, gated on
  `ExpressiveShapes.isPictureClipSmooth` / API 33+).
- Never use on scrolling list rows or album covers.
- Clip morphing polygons with `Modifier.clipMorphing(shape)` (never `Modifier.clip` or `Surface`;
  see [motion.md](motion.md)).

## Adaptive layouts (any screen size & form factor)

Metadator must work seamlessly across phones (portrait & landscape), foldables, tablets, split
screen, and desktop/resizable windows. Follow these four rules:

### 1. Receive shell context — never measure the window to guess navigation layout

- **Pane awareness (`LocalPaneContext`, `:core:navigation`):** Destinations read
  `LocalPaneContext.current.isSolePane`, `providesOwnBackAffordance`, and `activeDetail`. Never
  read `Configuration` or `WindowSizeClass` inside a screen to guess whether it shares the
  window—a single destination filling a wide window is still `isSolePane = true`. Lists use
  `activeDetail` to highlight the song or settings page currently open in the trailing pane.
- **Overlay awareness (`LocalOverlayContext`, `:core:navigation`):** Overlays declare
  `OverlayPreference.AlwaysSheet` or `OverlayPreference.SheetOrDialog` on their nav metadata.
  `OverlaySceneStrategy` switches between sheet and dialog at `WIDTH_DP_MEDIUM_LOWER_BOUND` and
  reports `hasRoomToStack` at `HEIGHT_DP_MEDIUM_LOWER_BOUND`. Always check `hasRoomToStack`, never
  device orientation (a landscape tablet is tall; a landscape phone is short).
- **Internal pane layout:** To adapt *inside* a destination's own body (e.g. 1 vs. 2 columns,
  compact vs. large top bar), measure the destination's **own available bounds** with
  `BoxWithConstraints`, never the window.

### 2. Standard breakpoints & layout patterns

| Pattern | Threshold / API | Behavior |
|---|---|---|
| Library navigation rail | Pane `maxWidth >= 600.dp` (`LibraryScreen`) | Replaces the inline tabs and overflow menu with a `LibraryRail` holding tabs, `Open a file`, and `Settings`; hides in narrow split panes so the list keeps full width. |
| Adaptive artist & folder grids | Pane `maxWidth >= 600.dp` (`CollectionList`) | Switches Artists and Folders from segmented single-column rows to an adaptive `300.dp` grid (`GridCells.Adaptive`). |
| Readable single column | `Modifier.readableWidth()` (`Common.kt`) | Full width on phones; centered and capped at `Spacing.contentMaxWidth` (`720.dp`) on wide panes (settings, forms, song lists). `PlaceholderCard` caps at `480.dp`. |
| Two-column detail / batch / collection | Pane `maxWidth >= 760.dp` (`EditorScreen`, `BatchLayout`, `CollectionScreen`) | Side column (`EditorScreen` / `BatchLayout` `0.4f`, `CollectionScreen` `0.38f`) beside main content; each column scrolls independently; on ultra-wide windows both stay centered together. |
| Compact height (landscape phone) | Pane `maxHeight < 480.dp` (`ShortHeight`) | Collapse `LargeFlexibleTopAppBar` to single-row `TopAppBar` (`BatchAppBar`) and switch `CollectionHero` to its compact horizontal layout. |
| Full player (`PlayerLayout.forWindow`, measured by shell) | `Stacked`, `SideBySide` (`width >= 600.dp` & landscape), `SideBySideCompact` (landscape & `height < 600.dp`) | Stacked caps column at `480.dp`; `SideBySideCompact` floats frosted controls over lyrics because height is too short to stack controls under artwork. |
| Adaptive button rows | `ActionButtonGroup` | Measures actual localized label widths with `rememberTextMeasurer()` inside `BoxWithConstraints`; drops secondary labels to icon-only whenever labels would clip (handles long translations and 200% font scale automatically). |

### 3. Edge-to-edge, cutouts, IME, and bottom chrome

- **Scroll under the navigation bar:** Never wrap a scrolling list in `Modifier.padding(scaffoldPadding)`
  (that stops content abruptly above the nav bar). Instead:
  1. Apply only top padding + **`Modifier.sidesOf(scaffoldPadding)`** (`Common.kt`) so content stays
     clear of landscape camera cutouts and side navigation bars.
  2. Pass the bottom nav-bar inset plus any floating chrome height (`Spacing.floatingClearance`,
     toolbar, or player bar clearance) into the list's `contentPadding.bottom`.
- **Self-reporting bottom controls:** Apply **`Modifier.bottomControl()`** (`:core:ui`) *after*
  positioning paddings on every persistent bottom toolbar or action bar so `MetadatorSnackbarHost`
  lifts above it automatically (including across both panes in list-detail).
- **Keyboard handling:** Form screens (editor, batch, lookup) apply `Modifier.imePadding()` so
  focused inputs scroll clear of the IME.
  A screen with docked bottom controls gives the keyboard room on its scrolling content only, so
  the controls stay behind the keyboard: the lyrics editor pads the tab by
  `WindowInsets.ime.exclude(WindowInsets(bottom = dockClearance))`, since its lists already keep
  their end clear of the dock.
- **Text focus:** Focus is never left on a text input when the user moves on, everywhere.
  `Modifier.clearFocusOnTapOutside()` (`:core:designsystem`, `FocusDismiss.kt`) clears focus and
  hides the keyboard on a tap that lands outside a text input. It only observes pointer events, so
  buttons, rows and menus keep working, and a scroll or drag is not a tap. It also clears focus
  when a predictive back gesture starts, so no field is focused while the screen animates away,
  and when the keyboard is closed with back. Text inputs carry `Modifier.keepFocusOnTap()` so a
  tap on them moves the cursor instead; `TonalTextField` and `TagChipsField` already do, and a new
  kind of input must add it. The modifier is applied once to `MetadatorNavDisplay`, which covers
  every destination, and around the content of `MetadatorBottomSheet`, never on the sheet's own
  surface. Dialogs and sheets are separate windows, so a dialog that holds a text input passes it as
  its own `modifier`. The pointer nodes never share input with their siblings: a modal sheet draws
  its scrim beside the sheet, and sharing would hand every tap on the sheet to the scrim, closing it.
- **Text selection:** `App` turns off Compose's smart selection
  (`ComposeFoundationFlags.isSmartSelectionEnabled`), which crashes when the text becomes shorter
  during a long press. Long press still selects a word and shows cut, copy and paste, but the menu
  has no actions from other apps, such as Translate. `TextSelectionTest` fails if the flag is on
  while Compose still has the bug, so run it before turning the flag back on.
- **State continuity:** Survive rotation, fold/unfold, resize, and process death by hoisting scroll
  states above tab transitions and storing unsaved user inputs (editor diffs, search/tab, batch
  setup) in `SavedStateHandle`.

### 4. Lists, accessibility & input parity

- **Stable keys:** Build lazy-list keys with `ItemKey.of` (`:core:model`) from the item's true
  identity (never string concatenation, which crashes on duplicates).
- **Accessibility, tooltips & keyboard:** Keep touch targets `>= 48.dp`, wrap icon-only controls
  with `MetadatorTooltip` / `TooltipIconButton`, provide content descriptions for all icon actions
  (`GroupAction.label` serves as TalkBack label when collapsed to icon), publish screen shortcuts via
  `onProvideKeyboardShortcuts` (`Ctrl+F`, `Ctrl+R`/`F5`, `Ctrl+O`, `Ctrl+1..4`, `Ctrl+S`,
  `Ctrl+Z`/`Ctrl+Shift+Z`, `Space`, `Escape` via `KeyEvent.isShortcut`), ensure hiding headers
  (`QuickReturnHeader`) reappear on `onFocusChanged`, and avoid hardcoding heights that clip at 200%
  font scale.
