# Performance, memory, battery & process death

Metadator must feel lightweight even on 10,000+ song libraries and low-RAM devices. Read this
before touching lists, artwork, caching, background work, blur/animations, or `SavedStateHandle`.

## Memory management

### Bound every image & stream read

- **Hard 20 MB cap (`MAX_BYTES = 20 * 1024 * 1024`):** Always read external images with
  `readAtMost(MAX_BYTES)` (`ImageSource`, `CoverReader`) or bounded streaming
  (`KtorArtworkDownloader` checks `Content-Length` and reads at most `MAX_BYTES + 1L`). Never call
  unbounded `readBytes()` on user-picked files or network responses.
- **Downsample before processing or caching:**
  - `App` caps Coil's in-memory bitmap cache at 12% of the heap so large libraries and high-res
    cover edits coexist cleanly within the standard 256 MB ART heap.
  - `ArtworkAccentSource` decodes bounds and streams directly into a downsampled bitmap without
    buffering the full file in memory, and `TrackArtworkFetcher` downsamples on Android 8–9 too.
  - `rememberArtworkWash` caches at most 4 washes (`<= 128 px`, ~64 KB each).
  - `RoomTagBackupStore` / `LoadEditHistoryUseCase` read `BackupSummary` only (SHA-256 digests +
    cached JPEG/PNG thumbnails via `PicturePreviews`); full backup images are never loaded into RAM
    until restore. Backup retention is capped at 100 (`maxBackups`) plus the batch that can still be
    undone, within a disk budget (see [saving-tags.md](saving-tags.md#backup-retention)).
  - `CoverStack` renders at most 3 covers.

### Never hold full-library copies or bulky tags in memory

- **One copy of each song:** MediaStore is read again after every save, while the previous list is
  still on screen. `TrackListBuilder` keeps the `Track` instance of every row that did not change
  (which is why the query is ordered by id) and returns the previous list itself when nothing did,
  so the library is not presented again. `StringPool` keeps one instance of each repeated text
  (artist, album, genre, folder, cover URI), and `RoomTrackTagCache` reads `track_tags` in pages.
  With 200,000 songs and a 256 MB heap, the library takes about 145 MB after a garbage collection, and
  a search while songs change peaks close to 240 MB. Do not add a per-song object or map without
  measuring it at that size.
- **Single live library presentation:** `SharedAudioLibrary` shares one active `observeTracks()`
  stream across concurrent destinations, and collection detail pages use a lightweight
  `CollectionViewModel` (`List<Track>.collection`) instead of duplicating `LibraryViewModel` and
  all grouped collections. `LibraryViewModel` runs `LibraryPresenter` inside `mapLatest` +
  `conflate()` so slow main-thread frames drop queued snapshots instead of stacking full-library
  copies on the heap, and `LibraryPresenter` releases any superseded cached view before rebuilding.
  `LibraryView` uses identity equality, `TagCompletedAudioLibrary` keeps object identity on
  unchanged tracks while updating references so superseded MediaStore lists can be GC'd, and
  `LibraryProfiler` summarizes immediately instead of retaining the track list across its settle
  delay.
- **Release snapshots before post-write work:** `SaveTagChangesUseCase` drops the read and target
  `TagSnapshot`s (and their embedded picture bytes) as soon as writing finishes, before verification
  reads or MediaStore rescanning run.
- **Strip heavy fields in bulk flows:**
  - `BatchFile` drops `LYRICS` and long tag values (actual writes re-read the full file from disk).
  - `BatchLyrics` stores only `lyricsDigest` in RAM and writes fetched lyrics directly to disk
    (`FileLyricsDrafts`).
- **Bound the playback queue:** Media3 keeps several copies of every queued item, so
  `Media3PlayerController` hands over at most 5,000 songs (`QueueWindow`): the ones around the
  tapped song, or a random draw from the whole list when shuffling.
- **Compute lazily for large lists:** `LibrarySearchIndex` builds only on first search and keeps its
  texts in sorted arrays; batch
  review computes per-row diffs lazily as items scroll into view; hoist
  `GroupShapes.listItemShapeSet()` once per `LazyColumn`.

### `OutOfMemoryError` & crash diagnostics

- **Never swallow a full-heap `OutOfMemoryError`.** Broad `catch (Throwable)` blocks (such as
  `LibraryViewModel`) must rethrow `OutOfMemoryError` so a full heap fails fast instead of leaving
  the UI stuck. Catch it only around single-file oversized allocations (`TagLibTagFiles`) where
  failing that one file safely protects the rest of the app.
- `CrashContext` (`:analytics:api`) records `library_size`, `device_library_size`, `heap_used`,
  `heap_limit_mb`, `low_ram_device`, and `batch_size` to separate large-library pressure from real
  leaks (see [analytics.md](analytics.md)). Read `device_library_size` first: songs in hidden folders are in
  memory too, and `library_size` leaves them out.
- **No `android:largeHeap`.** It would hide a per-song cost instead of removing it, makes garbage
  collections longer, and devices are free to grant no more memory for it.

## Battery, CPU, GPU & thermals

- **Zero per-frame recomposition:** Read animated values (`amount`, `strength`, `radius`,
  `fraction`, `PlaybackClock`, `PlayingBars`, `MetadatorSnackbarHost` offset, `QuickReturnHeader`
  offset) in the **draw or placement phase**, never during composition.
- **Detach idle GPU layers:** Remove `RenderEffect` blurs and Haze halos from the modifier chain
  with `computedStateOf` whenever `radius == 0.dp` or `strength == 0f` (Haze sources only record
  while something blurs them). Stop shell backdrop blur once the opaque `PlayerSheet` covers the
  screen (see [blur.md](blur.md)).
- **Honor thermal & battery signals automatically:** `rememberDeviceBlurLevel()` downgrades to
  `Reduced` on thermal *moderate*, `< 3 GB` RAM, or disabled window blur, and to `Off` on battery
  saver, thermal *severe*, Android Go, or API < 31.
- **No idle background services:** `PlaybackService` connects lazily on first play and registers
  only audio extractors (R8 strips unused Media3 components). No foreground service runs while the
  user is only editing tags.
- **Debounce, throttle & cap network/disk I/O:**
  - `MediaStoreAudioLibrary` debounces `ContentObserver` bursts and uses `conflate()`.
  - `TagCompletedAudioLibrary` caches file tag reads in Room (`track_tags`) and throttles scan
    emissions to at most once per second.
  - `LibraryProfiler` waits 15 s of stability and runs at most once per week.
  - `FindBatchLyricsUseCase` caps LRCLIB concurrency at 2 and aborts remaining songs immediately
    once the service is unreachable (avoiding timeout storms).
  - Color schemes build off the main thread and are cached; theme changes swap schemes rather than
    animating per frame.

### Compose composition & `remember` discipline

- **Keep collection work out of composition:** Never filter, sort, group, or join large lists
  (`tracks`, `files`, `targets`) inside `remember(...)` on the main thread. Compute derived lists in
  the ViewModel on `dispatchers.default` (as `LibraryViewModel` and the batch review rows
  do) and pass ready-to-render state into the composable.
- **Remember allocations, not O(1) primitives:** Wrapping cheap scalar arithmetic (`coerceIn`,
  `a - b`, `a != b`, `dp * count`) in `remember(...)` adds slot-table, key-comparison, and boxing
  overhead instead of saving work. Reserve `remember` for allocations (`listOf(...) + ...`,
  `ImageRequest`), locale/file-size formatting (`Formatter.formatShortFileSize`), regex compilation,
  and text measurements (`rememberTextMeasurer`).
- **Defer persistence during continuous gestures:** Sliders and drag controls should update local UI
  state on `onValueChange` and persist to DataStore/repositories only on `onValueChangeFinished`
  rather than writing to disk on every drag frame.

## Process death & Binder 1 MB budget

Android caps saved instance state at **1 MB per Binder transaction**. Debug builds automatically
log per-key bundle sizes in `MainActivity.onSaveInstanceState` via `SavedStateSizes.log(outState)`
(`adb logcat -s SavedState`)—check it whenever you add new saved state.

### Rules for saved state

1. **Keep `NavKey`s and `SavedStateHandle` small:**
   - Never store bitmaps, cover bytes, full lyrics text, or raw lists of thousands of URIs in
     `SavedStateHandle` or navigation keys.
   - List-bearing nav keys must use `FileList` (shared prefixes stored once + 8 bytes/file, digest
     `toString()`).
   - Store batch exclusions as integer indices into `refs` rather than copying URIs.
2. **Spill large drafts to disk cache with automatic cleanup (3-day TTL):**
   - Picked batch covers save via `CoverReader.keep` (deleted on reset/write/dismiss or after 3
     days).
   - Batch lyrics save via `FileLyricsDrafts` (append-only journal + payload file written off the
     main thread; deleted on finish/dismiss or after 3 days).
3. **Make persisted formats version-resilient:**
   - Batch tools serialize via hand-written `BatchToolsCodec` JSON so `:core:domain` stays
     serialization-free and an unreadable legacy tool is dropped individually without losing the
     rest of the session.

### Recovery contract

| Feature | Survives process death | Behavior on restore |
|---|---|---|
| Library | Active tab, search query, sort (`SavedStateHandle`) | Restores query and scroll position |
| Editor | Unsaved text diffs (JSON in `SavedStateHandle`); picked cover bytes excluded | Reapplies text diffs onto a freshly read file |
| Batch editor | Fields, custom keys, tools (`BatchToolsCodec`), excluded indices, stage, picked cover (cache file) | Restores setup/review; interrupted writes return to Review |
| Batch lyrics | Session ID, scope, options, stage + `FileLyricsDrafts` journal | `LyricsSearchProgress.replay` restores ticks and resumes unfinished searches; interrupted saves return to Review |
| Playback | Queue is intentionally not persisted | Service refuses empty-queue restarts to avoid foreground-service crashes |

**Never auto-resume interrupted file writes** after process death—always return to Review so the
user explicitly confirms before writing again.
