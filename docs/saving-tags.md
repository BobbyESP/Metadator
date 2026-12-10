# Saving tags

Saving is where 1.x lost users' data, so this path has the strictest rules and the most tests
(`core/domain/src/test/.../save/SaveTagChangesUseCaseTest.kt`).

## What 1.x got wrong

- It wrote a property map built from 15 known fields. TagLib's `setProperties` removes every key
  missing from the map, so every save deleted ReplayGain, MusicBrainz ids, BPM, ISRC and any custom
  tag.
- Every save re-embedded a cover, from MediaStore's (often downscaled) album-art cache, replacing
  every picture in the file.
- Multi-value fields were joined with ", " and split on ",", so "Tyler, The Creator" became two
  artists.

## How 2.0 saves

The editor keeps a `TagDraft`: the snapshot it read and the user's edits. What gets saved is the
difference, `TagChanges`: changed keys (an empty list removes a key) and an `ArtworkChange`
(`Unchanged`, `Replace`, `Remove`).

`SaveTagChangesUseCase`:
1. Reads the file as it is now, so changes made elsewhere since the editor opened survive.
2. Applies the changed keys to that map. Untouched keys keep their exact values.
3. Pictures: not written at all when the cover didn't change. Replacing or removing the cover
   touches only the front cover; back covers, artist pictures and the rest stay.
4. Backs up the file's tags and pictures (`TagBackupStore`, Room plus picture files, the newest
   100 kept).
5. Writes. If the write fails, it writes the backup back; if that fails too, the backup is kept.
6. Reads again and reports changed keys the format did not store (`SaveOutcome.Saved.notStored`).
7. Asks MediaStore to rescan the file, so the library and other players see the new tags.

## Undo and the edit history

`RestoreBackupUseCase` writes a backup back and rescans. Restoring is a write like any other: the
file as it is now is backed up first, so a restore can be undone too, and the backup restored is
then dropped. Write access is asked for first, as for a save. Three places restore:
- *Undo* in the snackbar after a save, or after a batch (every file of it).
- *Edit history* in the editor's menu. `LoadEditHistoryUseCase` lists the song's backups, newest
  first; since a backup is the file before a save, what that save changed is its difference to the
  next version (the next backup, or the file now). The sheet shows the cover the song had, the
  fields before and after, and whether the cover was added, replaced or removed. Going back to
  before a save restores that backup, which undoes every later save as well; the dialog says so.
  The history never reads a backup's pictures (`TagBackupStore.history` gives `BackupSummary`s):
  they are told apart by their SHA-256, kept with each backup since 2.2.2 and read from the file in
  chunks for older ones, and the sheet shows a small copy of the front cover (JPEG, or PNG when it
  has transparency), made the first time it is shown and kept next to the picture. A preview that
  cannot be made or read only leaves its row without a cover. A song saved many times would
  otherwise hold every copy of its cover at once. Restoring reads the backup whole.
- Settings only clears the history (*Clear edit history*).

## Batches

`BatchRunner` saves the files of a batch one after another through `SaveTagChangesUseCase`, each
with its own changes: the same edit for every file (the batch editor), or each file's own (the
lyrics found for a selection, which change only the `LYRICS` key). It runs in the application's
scope, so leaving the screen does not stop it. Stopping waits for the file being written, which is
backed up and recorded like the ones before it, and leaves every later file untouched: no file is
ever half-written, and *Undo all* restores exactly the ones that were saved.

A batch edit's changes for a file are worked out from that file as it is when it is written, not
from what was read when the screen opened, and hold only the keys whose values end up different.
The text tools (find and replace, capitalization, copying a field, tidying spaces) change each
value of a multi-value field on its own; a value they empty is dropped.

Multi-value fields are lists from the file to the chips in the editor, and in the batch editor, and
back. The only place values are joined is the user's choice in Settings ("Join them into one
value"), applied to the fields they changed, just before writing.

Track and disc totals follow the format: `3/12` in one field for ID3 and MP4, a separate
`TRACKTOTAL` for Vorbis comments (FLAC, Ogg, Opus), or whatever key the file already uses
(`TrackPositions`).

## Lyrics

Lyrics are the `LYRICS` key: `©lyr` in MP4, a `LYRICS` field in Vorbis comments and APE. In
ID3v2 (MP3, WAV, AIFF, DSF, DSDIFF) they are a USLT frame, which has a language and a description.
TagLib names the frame it creates for `LYRICS` "LYRICS", and some players (Symfonium) show the
description above the lyrics. So when the lyrics of an ID3v2 file change, `TagLibTagFiles` writes
them under `LYRICS:` instead, which makes the same frame with no description, as other taggers
write it; it reads back as `LYRICS`. It decides by the file's extension, as TagLib does first, and
if the format turns out to keep `LYRICS:` as a key of its own, it writes the plain map again.

Lyrics a frame already holds are written as `LYRICS`, so TagLib keeps that frame as it is,
language and description included. A frame saved with the "LYRICS" description before this
change keeps it until its lyrics change: the property map reads both as `LYRICS`, so the two
cannot be told apart.

## Write access

Android asks differently on each version (`MediaStoreWriteAccess`, its rules in
`WriteAccessPolicy`):
- up to 9: the storage permission, once;
- 10: a prompt per file, which MediaStore only offers after refusing a write
  (`RecoverableAccessCache` keeps it until shown). Until a write is refused, the file counts as
  writable;
- 11 and later: `MediaStore.createWriteRequest`, one prompt for every file of a batch, before
  anything is written. MediaStore takes at most 2,000 files per request, so a larger batch gets one
  prompt for every 2,000, all before the first write; refusing any of them writes nothing.

The editor and the batch editor ask before writing. The save and restore use cases then ask once
more when the system refuses the write anyway, and try again (`retryingRefused`): that is how
Android 10's prompt is shown, in the editor and for each file of a batch. A write refused a second
time, with access granted, is `SaveOutcome.Refused` ("Android refused to change this file"), not a
missing permission: no answer the user gives can change it (on Android 9 and earlier, a file on an
SD card, which MediaStore does not let apps write). A provider that says a readable file is
missing when asked to write it is treated as refusing too, not as the file being gone.

A file opened from another app with write access is written as itself. One shared read-only, or
one from the media documents provider (the picker's *Audio* section, which refuses every write),
is written through MediaStore's entry for the same file, when MediaStore knows it (Android 10+), so
it can be asked for like a song of the library (`writeTargetOf`). Anything else cannot be asked for
(`AccessResult.ReadOnly`), and the editor says it was opened read-only.

Prompts are shown by the activity on screen: an editor opened from another app and left in the
background does not take them.

## Process death

The editor's text changes are kept in the `SavedStateHandle` as JSON and reapplied on a freshly
read file. A new cover is not: its bytes are too large for saved state.

A batch keeps more, since setting one up takes longer: the fields, tools, songs left out and a
picked cover (in a cache file), and for lyrics the answers found so far (see
[architecture.md](architecture.md), "Finding lyrics for a selection"). Nothing is written on
restore: a write the process cut short is not resumed, the user starts it again from the review.
