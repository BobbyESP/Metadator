# Testing

## What is tested where

| Level | What | Where |
|---|---|---|
| JVM unit | Tag merge and diff, pictures, multi-values (`TagChangesTest`) | `tags/api` |
| JVM unit | Lyrics written to ID3v2 without TagLib's "LYRICS" description (`Id3v2LyricsTest`) | `tags/taglib` |
| JVM unit | Save, verify, restore, failure paths, with in-memory fakes of TagLib's behaviour (`SaveTagChangesUseCaseTest`) | `core/domain` |
| JVM unit | Track positions, drafts, multi-value mode, library search/sort/grouping, completing the library from the files and how often it re-emits while reading, the order of the library wrappers (`DeviceLibraryTest`), excluded folders and the folders list (`LibraryFoldersTest`), files left out for their format (`UnsupportedFormatsTest`), search by file name and the natural file-name sort, file-name patterns, batch numbering, stopping a batch, batch lyrics (search outcomes, concurrency, writing and undoing), lookup merging and proposals | `core/domain` |
| JVM unit | MusicBrainz, Deezer and LRCLIB parsing and error mapping, with Ktor's `MockEngine` | `lookup/*`, `lyrics/lrclib` |
| JVM unit | Ranking, LRC parsing, text normalization | `lookup/api`, `lyrics/api`, `core/common` |
| JVM unit | Which formats can be edited, by extension and MIME type (`EditableFormatsTest`) | `tags/api` |
| JVM unit | The order of the queue, shuffled and back (`PlayQueueTest`) | `player/media3` |
| JVM unit | Usage data: names, values and parameters within Google Analytics' limits, and no event that could hold text (`AnalyticsContractTest`) | `analytics/api` |
| JVM unit | What is reported of saves, batches, the library, settings and playback (`SaveReportsTest`, `UsageReportsTest`) | `core/domain` |
| JVM unit | One file is one editor destination, wherever it was opened from (`EditorKeyTest`) | `core/navigation` |
| JVM unit | A back gesture reported after its input is removed does not crash (`RemovedBackInputTest`) | `core/navigation` |

Run them all with `./gradlew test`. CI runs them on every pull request (see [ci.md](ci.md)).

## Conventions

- Ports are tested with fakes, not mocks of the framework. `FakeTagFiles` behaves like TagLib:
  a write replaces the whole property map, and keys a format cannot hold are dropped.
- A bug gets a failing test before its fix.

## Not yet verified

The Android layers and the UI were written without a device. Before release, check on a phone
and a tablet, on Android 8, 10 and the latest version:

- Round trip per format (MP3, FLAC, M4A, Ogg, Opus, WAV): edit one field, save, and check with
  another tag editor that every other tag and picture is unchanged. This is the most important
  check and the next automated test to write (instrumented, `tags/taglib/src/androidTest`).
- Lyrics in an MP3: find lyrics, save, and check with another tag editor that the USLT frame has
  no description, and that a file whose extension does not match its format gets no `LYRICS:` key.
- Write access: a song from the library on Android 10 and 11+, a batch of 20 songs (one prompt on
  11+, one per song on 10), a file opened from a file manager, a file picked from the picker's
  *Audio* section, a file shared read-only, a song on an SD card on Android 9.
- Undo after a save and after a batch; going back to an older save from the edit history, and
  undoing that.
- Finding lyrics for a whole album (selection toolbar and the collection's header), on a phone, in
  landscape and on a tablet: the search against the real LRCLIB, stopping it, unticking a song,
  saving, and undoing the lot; a song that already has lyrics, with the option on and off.
- Process death in the editor with unsaved changes ("Don't keep activities").
- The list-detail layout on a tablet or a foldable, TalkBack on the library and the editor.
- Settings, Library: turning on recordings lists a phone's voice recordings (the `WHERE` in
  `MediaStoreAudioLibrary` is only exercised on a device), excluding a folder removes it from every
  tab at once, and the list reads well on a tablet with deep folders (WhatsApp voice notes).
- Settings, Library: with "Files Metadator can't edit" off, a MIDI or AMR file is not listed; on, its
  row says "Can't be edited" with its format. "Show file names" keeps rows readable on a phone, in
  landscape and beside the editor on a tablet, with a long name and with an untagged song that also
  lists missing tags. `EditableFormats` was written from TagLib's format list, not checked against a
  device: open a few files of each format in the editor.
- Playback in the background, the media notification, and stopping when the app is swiped away
  while paused.
