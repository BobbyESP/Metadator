# Testing

Run all JVM unit tests across every module with:

```bash
./gradlew test
```

CI runs `./gradlew test --continue` on every pull request and push to `master` and `v2` (see
[ci.md](ci.md)).

## Test coverage by layer

| Modules | What is unit-tested on the JVM |
|---|---|
| `:tags:api`, `:tags:taglib` | Tag diff/merge, picture hashing, multi-value handling, `EditableFormats`, ID3v2 descriptionless `LYRICS:` workaround |
| `:core:domain` | Save/verify/restore/rollback use cases, edit history diffs, track positions, drafts, library wrapper order (`deviceLibrary`, `SharedAudioLibrary`), search/sort/grouping/presentation, folder exclusions, unsupported formats, batch transforms & numbering, batch lyrics orchestration, lyrics editor sync, output format, open/save use cases (`LyricsSync`, `LyricsOutputFormat`, `OpenLyricsEditorUseCase`, `SaveEditedLyricsUseCase`), lookup merging, analytics reporting (including `LyricsEditorReporter`) |
| `:lookup:*`, `:lyrics:*` | Provider response parsing & error mapping via Ktor `MockEngine`, candidate ranking, LRC/enhanced-LRC/TTML/Lyricsfile 1.0 YAML parsing & serialization, safe `YamlReader`, tokenizer/editor ops (`LyricsDocumentEditor`, `LyricsTimingEditor`, `LyricsSegmentEditor`, `LyricsEditHistory`), validator diagnostics, LRCLIB SHA-256 PoW solver & publisher |
| `:analytics:api` | Contract enforcement: GA4 name/parameter limits and zero free-form `String` fields (`AnalyticsContractTest`) |
| `:core:database` | Backup retention, shared pictures and disk budget (`RoomTagBackupStore` over a fake DAO), undoing batches larger than the history, `RoomTrackTagCache` paging |
| `:core:common`, `:core:model`, `:core:data` | Text normalization, `StringPool`, stream helpers, `ItemKey`, `FileLyricsDrafts` journal/replay |
| `:core:navigation`, `:core:ui`, `:core:designsystem` | Editor, `Collection` & `LyricsEditor` key identity, `FileList` compaction, removed back-input guard, `BottomControls` registry, `BlurLevel` fallbacks, a missing system picker |
| `:library:mediastore`, `:player:media3`, `:feature:*` | Pure SQL `audioSelection`, `WriteAccessPolicy`, `PlayQueue` shuffling, `QueueWindow` bounds, `TrackListBuilder` reuse, `BatchToolsCodec`, `BatchPendingState`, batch state reducers, lyrics motion/following math, `WideGeometry`, `LyricsEditorViewModel`, `LibraryViewModel`, `CollectionViewModel`, `CollectionPage`, `CollectionHeader`, `EditorDraftStore`, `EditorViewModel`, `PendingFields`, `EditorHistorySession`, `EditorMessages`, `RawCodeHighlight` |

## Conventions

- **Test ports with fakes, not framework mocks.** Shared fakes live in
  `core/domain/src/test/.../Fakes.kt` (`FakeTagFiles` mirrors TagLib: writes replace the full map
  and drop keys unsupported by the format).
- **Write a failing test before fixing a bug.**

## Store screenshots

`StoreCaptureTest`, in `app/src/androidTest`, takes the screens of the Play listing on managed
devices. It checks nothing about the app and is skipped unless a `store…` Gradle task runs it (see
[scripts/store](../scripts/store/README.md)).

## Device tests

`TextSelectionTest` and `MissingPickerTest`, in `app/src/androidTest`, cover crashes that need a real
Android. CI does not run them. Run them on a connected device with
`./gradlew :app:connectedFossDebugAndroidTest`, which uninstalls the debug app when it finishes.

## Device verification checklist

Areas JVM unit tests cannot exercise—verify on a phone and a tablet (covering API 26–28, API 29,
and latest Android) before cutting a release:

- **TagLib format round trips** (MP3, FLAC, M4A, Ogg, Opus, WAV): edit one field, save, and verify
  in another tag editor that all untouched tags and embedded pictures remain intact. *(Next
  automated test gap to add as instrumented tests in `tags/taglib/src/androidTest`.)*
- **ID3v2 lyrics:** save lyrics to an MP3 and verify the `USLT` frame has no description, and that
  a file whose extension disagrees with its container gets no literal `LYRICS:` key.
- **Scoped storage & write access:** library save on API 29 and 30+; 20-track batch (single prompt
  on 30+, per-file on 29); files opened from a file manager, *Audio* picker, read-only share, and
  SD card on API ≤ 28.
- **Undo & edit history:** snackbar *Undo* for single saves; *Undo all* for a batch of more than
  100 songs; restoring an older entry from *Edit history* and undoing that restore.
- **Batch lyrics:** run against live LRCLIB (stop mid-search, untick songs, save, *Undo all*, test
  existing-lyrics options) across phone portrait, landscape, and tablet.
- **Process death:** verify editor unsaved text, batch edits/tools/cover, and batch lyrics replay
  under *"Don't keep activities"*.
- **MediaStore & library settings:** toggle recordings/non-music (`WHERE` clause), exclude/restore
  deep folders, toggle *"Files Metadator can't edit"* (MIDI/AMR) and *"Show file names"*, and open
  representative formats from `EditableFormats`.
- **Adaptive UI & accessibility:** list-detail on tablet/foldable, TalkBack on library and editor.
- **Background playback:** media notification controls/icons and clean stop when swiped away paused.
