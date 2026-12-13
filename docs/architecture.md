# Architecture

Architectural boundaries, data pipelines, and non-obvious invariants. For the full module table and
day-to-day coding rules, see [`AGENTS.md`](../AGENTS.md).

## Modules & boundaries

Each engine has a plain-Kotlin contract (`*:api`) and one or more implementations; features depend
on contracts only.

```text
app ──────────────────────────► every module (only place implementations are wired)
feature:* ────────────────────► core:*, *:api
core:domain ──────────────────► core:model, core:common, *:api
tags:taglib ──────────────────► tags:api, library:api (via AudioFileOpener)
lookup:*, lyrics:lrclib ──────► their *:api, core:network
```

- **Why this split:** Swapping an engine (TagLib, lookup providers, analytics) is a one-line DI
  change in `app/.../di/AppModules.kt` without touching features, and `:core:domain` stays plain
  Kotlin for fast JVM tests.
- **Enforcement:** `AndroidFeatureConventionPlugin` fails the build if a `:feature:*` module
  depends on an implementation module or another feature.
- **Domain-only ports** (such as `LyricsDrafts`) live in `:core:domain` and are implemented in
  `:core:data`.

## Library

### Data pipeline

`deviceLibrary` (`:core:domain`) composes three layers in a fixed order:

```text
ScopedAudioLibrary(TagCompletedAudioLibrary(MediaStoreAudioLibrary))
```

1. **`MediaStoreAudioLibrary` (`:library:mediastore`):** Observes MediaStore as a flow keyed by
   `AudioQuery` (`:library:api`: music always, plus optional `includeNonMusic` and
   `includeSystemSounds`). The SQL `WHERE` clause is built by a pure, JVM-tested function
   (`audioSelection`).
2. **`TagCompletedAudioLibrary` (`:core:domain`):** Fills gaps MediaStore misses (e.g. FLAC `DATE`,
   or album artist and genre before Android 11) by reading each file once and caching the result in
   Room (`track_tags`) against modification time and file size.
   - MediaStore values always win; file tags only fill missing fields, so "Needs attention" reflects
     the file itself.
   - Initial MediaStore rows emit immediately; tag-completion updates throttle to at most once per
     second plus a final emission, and any MediaStore change cancels and restarts the pass.
   - Completed `Track` instances keep object identity across emissions until the file, its tags, or
     its MediaStore row changes.
   - Formats outside `EditableFormats` are never opened.
3. **`ScopedAudioLibrary` (`:core:domain`):** Filters lists in Kotlin by
   `UserSettings.excludedFolders` (including subfolders) and `EditableFormats` (unless
   `showUnsupportedFormats` is enabled).
   - **Order invariant:** `TagCompletedAudioLibrary` must sit *below* `ScopedAudioLibrary`. If it
     sat above, excluding a folder would evict its rows from `track_tags`, forcing a full re-read
     when re-enabled.
   - `EditableFormats` checks both extension and MIME type (MediaStore sometimes reports
     `application/octet-stream`). Keeping it in Kotlin avoids duplicating the format list in SQL
     and lets toggling the setting avoid a MediaStore re-query.
   - Only list queries are filtered; direct lookups by ID or URI (external editor, batches) still
     resolve. Unsupported tracks never count toward `Track.needsFixing`.

**Folders & empty state:** `AudioLibrary.observeFolders()` runs a dedicated lightweight query
(folder, file name, MIME) *before* exclusions so hidden folders can be restored in Settings, without
triggering tag reads. `AudioFolder` carries both total and editable counts via
`EditableFormats.canEditFile`. `ObserveAllFoldersHiddenUseCase` detects when every folder is hidden
by user exclusions so the empty state links to `LibrarySettings`.

### Presentation & queries

- **Two-tier off-main-thread pipeline (`LibraryPresentation.kt`):**
  1. Each `observeTracks()` emission builds a `LibrarySnapshot` (formats, attention count, and a
     lazy `LibrarySearchIndex` of normalized search strings).
  2. `LibraryPresenter` filters using the index and builds albums, artists, and folders once per
     `(snapshot, filter)`—sort changes only reorder songs.
  - Runs in `mapLatest` with cooperative cancellation to drop stale keystrokes; `conflate()` drops
    queued full-library snapshots so large libraries cannot exhaust the heap; `LibraryView` uses
    identity equality to avoid diffing full lists on the main thread.
- **Grouping & sorting (`LibraryQueries.kt`):**
  - `groupingKey` (`:core:common`) trims, normalizes Unicode, and lowercases (case variants merge;
    accented vs. unaccented stay distinct). Display spelling picks the most frequent variant (lowest
    lexicographically on ties).
  - Every sort is deterministic: missing values always sort last, ties end on song ID, album sort
    orders by `album → albumArtist → year → disc → track`, and artist sort adds `year` after
    `album`.
  - File names are searchable (extension included), sortable naturally (`TrackSort.FileName`:
    numeric chunks, case/accent-insensitive), and optionally shown on a middle-ellipsized line.
- **Scrolling & header:** Lists run under the navigation bar (`contentPadding` accounts for the bar
  and floating chrome); each tab hoists its own scroll state. `QuickReturnHeader` translates in the
  placement phase via nested scroll (zero recomposition while scrolling), snaps only once scrolled
  past, and reappears on tab/filter/sort/focus change. The header is an opaque `surface` (not
  `surfaceContainer`, which would blend with the tabs/search field); the list fades into it via a
  top gradient and uses `fadingFrost` only at the bottom edge (see [blur.md](blur.md)).

## Online lookup

- `LookupService` queries all enabled providers concurrently and deduplicates candidates by
  `(provider, id)` (MusicBrainz can return the same release once per disc).
- `rank` (`:lookup:api`) weighs only signals every provider supplies: normalized title/artist/album
  (stripping decorations like `(Remastered)` or `feat.`), credited artists, duration, version
  matching (live, remix, karaoke, cover, MusicBrainz `disambiguation` and release types),
  compilation penalty, and cross-provider agreement (matching ISRC or title + artist + duration).
  Artist-less queries also parse `"Artist - Title"` and strip leading track numbers. Ties break on
  metadata completeness, then earliest release.

## ViewModels & navigation

- **ViewModel vs. screen-local state:** Keep pure ephemeral UI chrome (menu expanded, discard dialog
  open, single expanded row) in screen-local `rememberSaveable`. Keep anything that filters, sorts,
  groups, or transforms song/file collections—or needs background dispatchers or unit tests—in the
  destination's ViewModel (`dispatchers.default`), never inside `remember(...)` during composition
  (see [performance.md](performance.md)).
- **System prompts:** ViewModels never hold a `Context`. Permissions and MediaStore write requests
  go through `ActivityResultHost`: each activity registers its launchers in `onCreate`, the
  foreground activity displays the prompt, and the calling use case suspends for the answer.
- **Navigation 3 shell:** One back stack and one `MetadatorNavDisplay`, with all keys in
  `core:navigation/Keys.kt`. Overlays resolve before list-detail (`LocalPaneContext`).
  `paneDirective` disables automatic focus transfer on pane show so rotating to a wide window does
  not focus the search field and pop open the keyboard.
- **Binder 1 MB limit:** Batch keys can hold thousands of songs, so they store `FileList` (shared
  prefixes stored once + 8 bytes per file) with a digest `toString()` (Navigation 3 names entry
  saved state after `key.toString()`). Any future list-bearing key must follow the same pattern.
- **Key identity:** Editor keys carry `Source` for analytics but omit it from `equals`, `hashCode`,
  and `toString` so the same file always maps to one destination.
- **Entry provider & transitions:** The entry provider is remembered in `MetadatorApp` so
  `NavDisplay` can match scene identity on back gestures. Screen transitions and predictive back
  live in `NavigationMotion` (see [motion.md](motion.md)).
- **`androidx.navigationevent >= 1.2.0`:** Pinned explicitly in `:core:navigation`. Closing a popup
  removes its back input while the system can still report one trailing gesture frame; older
  versions threw (`RemovedBackInputTest`).
- **External entry:** "Open with Metadator" launches `ExternalEditorActivity` in its own task with
  only the editor, so closing it returns to the calling app.

## Snackbars

One window-wide `MetadatorSnackbarHost` (`:core:ui`) ensures messages outlive the screen that raised
them:

- **Self-reporting bottom chrome:** Destinations tag persistent bottom controls (editor, selection,
  and batch toolbars) with `Modifier.bottomControl()` *after* positioning paddings. This registers
  their top edge in `LocalBottomControls` and unregisters on exit.
- **Window-wide clearance:** The host lifts above the highest registered control (across both panes
  in list-detail), the navigation bar, the player bar (`PlayerSheetDefaults.CollapsedClearance`),
  and the keyboard.
- **No per-frame recomposition:** `snapshotFlow` feeds an `Animatable` (default spatial spring) read
  in `Modifier.offset` during placement; the keyboard inset is read in the same lambda to avoid
  double-smoothing.
- Messages support swipe-to-dismiss (`SwipeToDismissBox`) and an accessibility dismiss action. Modal
  sheets and dialogs live in separate windows and cover the host.

## Theme & blur

Tokens, component selection, surface-context colors, and adaptive layout breakpoints live in
[design-system.md](design-system.md); blur modifiers, `BlurLevel`, and draw-phase rules live in
[blur.md](blur.md).

- **Swap, never fade:** `ColorScheme` is immutable behind a static composition local, so animating
  schemes would recompose the entire tree every frame. Theme locals keep stable references so
  changing unrelated settings recomposes nothing. Both activities wait for initial settings before
  first composition.
- **Artwork accents:** `MetadatorAccentTheme` (editor, player, album/artist pages) extracts dominant
  color via `ArtworkAccentSource`. In the editor, `pending` holds the loading screen while the
  scheme builds so fields are not composed twice.
- **1.x compatibility:** DataStore keeps the 1.x file name and theme keys so upgrades preserve user
  theme choices.
- **Brand assets:** Bundled variable `Instrument Sans` (italic for display and top headlines,
  upright for body). `BrandColors` is used only as the default seed and on system surfaces (launcher
  icon, splash screen), never directly in UI components.

## Player

### Playback service (`:player:media3`)

- `PlaybackService` (`MediaSessionService` + ExoPlayer) registers only the audio renderer and
  explicit audio extractors (FLAC, WAV, MP4, AMR, Ogg, Matroska, ADTS, AC-3, AC-4, MP3) so R8 strips
  unused Media3 code. `Media3PlayerController` connects lazily and runs on the main thread.
- **Empty-queue restart guard:** The queue is not persisted across process death, and
  `onPlaybackResumption` is not implemented. If a paused notification or headset restarts the
  service with an empty queue, it refuses a session so Media3 shuts down cleanly instead of crashing
  for missing `startForeground`.
- **Shuffle (`QueueShuffler`):** Reorders the actual `PlayQueue` items around the current track (and
  restores original order when turned off) instead of using ExoPlayer's opaque internal shuffle
  order, so UI and external controllers see the same queue. Notification shuffle/repeat buttons are
  custom session commands.

### `PlayerSheet` & layouts (`:feature:player`)

The player is not a `NavKey`: `PlayerSheet` sits in the app shell over `MetadatorNavDisplay` so
`PlayerSheetState` and `SeekableTransitionState` can drive an interactive drag transition
frame-synchronously (zero coroutines per touch event). All `SharedTransitionLayout` rules,
`SheetPieces` / `LyricsMorph` invariants, and `BarHalo` placement rules live in
[motion.md](motion.md).

**Package layout (`com.bobbyesp.metadator.feature.player`):** `sheet` (`PlayerSheetState`,
`SheetPieces`, `SheetMotion`, `BarHalo`, `SheetEffects`), `bar`, `stacked`, `wide`, `components`,
`lyrics` (`motion` JVM-tested, `render`), `backdrop`, `immersive`, `preview`.

- `PlayerSheetExpansion` drives shell backdrop blur and scale, stopping once the opaque sheet covers
  the screen. `PlayerBackdrop` downsamples cover art (`rememberArtworkWash`) and scales with a cubic
  filter, working at every `BlurLevel`.
- **Layouts (`PlayerLayout`, measured by shell):** `Stacked`, `SideBySide` (≥600 dp wide and
  landscape), and `SideBySideCompact` (landscape, <600 dp tall; floating frosted controls).

### Lyrics playback

- Reads only the file's `LYRICS` tag (`LoadLyricsUseCase`), reloaded on track change and when
  opening the player (tags may have been edited meanwhile). No online lookup occurs from the player.
- `SongLyrics.parse` (`:lyrics:api`) parses TTML (DTDs and external entities disabled), LRC /
  word-timed enhanced LRC, Lyricsfile 1.0 YAML (`YamlReader` bounded safe subset), and plain text.
  Empty timed lines end the previous line (instrumental breaks).
- `AudioPreviewPlayer` (`:player:api`, implemented by `Media3AudioPreviewPlayer` in
  `:player:media3`) gives the lyrics editor an isolated ExoPlayer sharing `PlaybackService`'s audio
  builder, pausing the main queue without clearing it and providing speed control, synchronous
  position reads, and single-line A-B looping.
- `PlaybackClock` interpolates frames between 2 Hz player position updates and is read only in the
  draw phase; active line selection uses `derivedStateOf` (recomposes at most once per line).
- `ImmersiveLyricsInfo` (`Side`, `Top`, `Hidden`; persisted in `UserSettings.immersiveLyricsInfo`)
  controls wide-layout immersive mode; transitions use pure geometry in `WideGeometry.kt`
  (JVM-tested) rather than shared elements so the cover keeps its single sheet tie.
- Word-timed lines render per-word clips from `TextLayoutResult` with per-word glow layouts (assumes
  LTR).

## Lyrics editor (`:feature:lyrics`)

Standalone and tag-editor-linked editor for plain, line-synced, and word/syllable-synced lyrics:

- **Canonical model (`LyricsDocument` in `:lyrics:api`):** Converts losslessly between Plain text,
  Standard LRC, Enhanced LRC (`<mm:ss.xx>`), TTML (`<p>`/`<span>`), and Lyricsfile 1.0 YAML
  (`YamlReader`, rejecting anchors/tags/duplicate keys). `UserSettings.preferredLyricsFormat` and
  LRC formatting toggles decide how fetched or edited lyrics serialize to files via
  `formatLyricsForSettings` (`:core:domain`).
- **Workspace modes:** **Edit** (line list, timing dialog, syllable splitter, bulk text import,
  undo/redo stack, instrumental mode), **Sync** (tap-and-hold line/word capture with tap reaction
  compensation, step-back, A-B line loop, playback speed), and **Review** (interactive synced live
  preview, timing diagnostics/validator, raw syntax-highlighted output, sidecar `.lrc`/`.ttml`/
  `.lyricsfile.yaml`/`.txt` import & export via `LyricsTextFiles`, and publishing Lyricsfile YAML to
  LRCLIB with SHA-256 proof-of-work via `LrcLibPublisher`).
- **Feature handoff:** `LyricsEditorBridge` (`:core:domain`) stages unsaved Tag Editor drafts when
  opening from `:feature:editor` (`returnToEditor = true`), returns formatted results back without
  forced disk writes, and notifies `:feature:player` (`savedFiles`) after standalone saves.

## Batch operations

Batch screens (`:feature:batch`) fill their window, adopt the album's cover accent when all songs
share an album, and share `BatchLayout` (two independent columns from 760 dp width).

### Batch editing (`BatchEditor`)

- **Memory bounds:** Reads 4 files concurrently; `BatchFile` strips `LYRICS` and long values so
  thousands of songs stay light in RAM (actual writes re-read the full file). Review summaries
  compute off the main thread; per-row diffs compute lazily as rows scroll into view.
- **Order of operations (`BatchEdit.changesFor`):** filename tags → explicitly set fields →
  `FieldTransform` text tools (applied value-by-value to preserve multi-value lists) → track/disc
  numbers. Only keys whose final values differ are written.
- **Process death:** Typed fields, custom keys, excluded indices, and stage live in
  `SavedStateHandle`. Tools serialize via manual `BatchToolsCodec` JSON (keeps `:core:domain` free
  of serialization libraries and drops unreadable legacy tools individually). A picked cover is
  stored in a cache file via `CoverReader.keep` (deleted on reset/write/dismiss; 3-day TTL).

### Batch lyrics (`BatchLyrics`)

Five stages—Setup, Search, Review, Save, Done—where only Save modifies files:

1. **Setup:** `LoadLyricsTargetsUseCase` reads query metadata and existing lyrics state (`None`,
   `Plain`, `Synced`), keeping only `lyricsDigest` (never full lyrics text in memory).
2. **Search:** `FindBatchLyricsUseCase` emits `LyricsSearchEvent`s folded by `LyricsSearchProgress`.
   Queries LRCLIB at concurrency 2, stops remaining requests once unreachable, skips unchanged
   lyrics (matching digest), and preserves synced lyrics over plain unless opted in. Runs in screen
   scope; cancelling keeps already-found results.
3. **Review & Save:** Preview loads lyrics lazily from disk drafts; leaving with unsaved results
   triggers a back confirmation dialog. Saving requests write access once and runs through
   `BatchRunner` (reading each song's lyrics from drafts via `prepare`; see
   [saving-tags.md](saving-tags.md)). Both editor and batch convert found lyrics through
   `formatLyricsForSettings` and `lyricsTagFields`.
4. **Drafts & process death:** `LyricsDrafts` (`:core:domain`, implemented by `FileLyricsDrafts` in
   `:core:data`) persists an append-only journal plus payload file off the main thread.
   `LyricsSearchProgress.replay` restores review ticks and resumes unfinished searches; an
   interrupted save returns to Review. Sessions are deleted on finish/dismiss (3-day TTL).
