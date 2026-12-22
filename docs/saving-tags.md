# Saving tags

Read this before touching any tag-writing, backup, or storage-permission path. Core tests live in
`core/domain/src/test/.../save/SaveTagChangesUseCaseTest.kt`.

## Core invariants

- **Write only diffs:** Never build a property map from a fixed list of known fields. TagLib's
  `setProperties` deletes every key missing from the map (ReplayGain, MusicBrainz IDs, BPM, ISRC,
  custom tags).
- **Touch pictures only when the cover changed:** Replacing or removing the cover modifies only the
  front cover; back covers, artist pictures, and other embedded images stay intact. Never re-embed
  from MediaStore's (often downscaled) album-art cache.
- **Keep multi-value fields as lists end to end:** Never join/split on a delimiter between UI and
  storage (splitting on `,` breaks values like `"Tyler, The Creator"`). Values are joined only
  immediately before writing when the user enables *"Join them into one value"* in Settings, and
  only for fields they changed.
- **Identify files by `ContentRef` (`content://` URI), never by path.** Paths are read solely to ask
  MediaStore to rescan.

## Save pipeline

The editor holds a `TagDraft` (original snapshot + user edits) and computes `TagChanges`: changed
keys (an empty list removes a key) plus `ArtworkChange` (`Unchanged`, `Replace`, `Remove`).

`SaveTagChangesUseCase` runs seven steps:

1. Re-reads the file as it is now, preserving external edits made since the editor opened.
2. Merges only changed keys into that map; untouched keys stay byte-for-byte intact.
3. Writes pictures only when `ArtworkChange != Unchanged`, touching only the front cover.
4. Backs up current tags and pictures to `TagBackupStore` (Room + picture files; see
   [Backup retention](#backup-retention)).
5. Writes to the file. In **Safe mode** (default, `WriteMode.Safe`), `TagLibTagFiles` first copies
   the audio file to `cacheDir/write-backup/` (respecting the user's configured cache size limit
   `UserSettings.writeCacheLimitMb`), verifies `AudioProperties` after writing, and restores the
   original audio bytes automatically if writing fails or audio properties become unreadable. In
   **Fast mode** (`WriteMode.Fast`), TagLib writes directly in place with no temporary file copy.
   On failure, `SaveTagChangesUseCase` also restores tag backups; if rollback fails, the backup is
   kept.
6. Re-reads and reports changed keys or cover changes the format dropped
   (`SaveOutcome.Saved.notStored`, `SaveOutcome.Saved.coverNotStored`).
7. Requests a MediaStore rescan so the library and other players see the updated tags.

### While the editor writes

- A save, an *Undo* and a history restore share one `WriteGate`, so only one of them runs at a time.
  Closing the history sheet does not free it.
- What a write has to say is shown after the gate is free, so the *Undo* it offers works at once.
- The screen stays editable during a write. When the file is read back, `TagDraft.rebasedOnto`
  moves the edits made since the write started onto it, and they remain unsaved changes.

## Write modes & safety cache

- **Safe mode (`WriteMode.Safe`)** vs. **Fast mode (`WriteMode.Fast`)** can be configured in
  *Settings → Editor → Saving files*, and is introduced on the user's first batch edit
  (`UserSettings.hasSeenBatchWriteModeGuide`).
- `TagBackupStore` (Edit history) stores **tags and embedded pictures only**, not audio streams.
  Audio-stream protection during a write comes from `FileWriteSafetyCache` in `WriteMode.Safe`.
- `WriteCacheRecommendation` (`:core:model`) computes a library-aware recommended cache size and
  red/yellow/green thresholds from track count, average file size, and largest track size. Stale
  safety copies older than 3 days are pruned on startup.

## Undo & edit history

`RestoreBackupUseCase` restores a backup and rescans. Restoring is a normal write: write access is
requested first, the current file is backed up so the restore itself can be undone, and the restored
backup is dropped.

- **Snackbar *Undo*:** Restores after a single save.
- **Batch *Undo all*:** Offered on the batch's result screen for both kinds of batch. If some songs
  could not be restored, the closing message says how many.
- **Editor *Edit history*:** `LoadEditHistoryUseCase` lists a song's backups newest-first and diffs
  each backup against the next version (or current file). Restoring an older backup undoes all later
  saves as well (confirmed via dialog).
  - History reads `BackupSummary` only (`TagBackupStore.history`), never loading full backup
    pictures into RAM. Pictures are compared by SHA-256 (stored with the backup, or hashed in chunks
    on demand for older backups). Row thumbnails are cached next to the picture (JPEG, or PNG when
    transparent); thumbnail failures simply omit the preview. Full pictures are read only on restore.
- **Settings:** Only clears history (*Clear edit history*).

### Backup retention

`RoomTagBackupStore` keeps the newest 100 backups (`maxBackups`), plus every backup of a batch that
can still be undone:

- `BatchRunner` gives each run a `BatchId` and saves its backups under it. They do not count toward
  the 100, so neither the batch, later saves nor the backups *Undo all* itself makes push them out.
- `BatchRunner.clear()` releases them when the undo is no longer offered (the result was dismissed,
  the undo finished, or the screen is gone; a batch still running releases them when it ends). The
  store then goes back to its newest 100. Batches are tracked in memory only, because no undo
  survives process death; what a dead process left is pruned at the store's next save.
- Identical pictures are stored once, in `files/backups/pictures/<digest>`, and deleted with the
  last backup that uses them. Older backups have their own copies in `files/backups/<id>/`.
- While a batch runs, its tags and all the shared pictures may take at most 512 MB, and never more
  than the space left free. Past that the batch drops its oldest backups, though never below its
  newest 100.
- Dropped backups end up in `BatchProgress.droppedBackups`. The result screen then offers to undo
  only the songs that still have one and says how many cannot be undone.

## Batches & format rules

- `BatchRunner` runs in the application scope (survives leaving the screen) and saves files
  sequentially through `SaveTagChangesUseCase`—either one shared edit (batch editor) or per-file
  changes (batch lyrics).
- Cancelling waits for the in-flight file to finish (backed up and recorded normally) and leaves all
  remaining files untouched, so *Undo all* restores the exact saved set (as long as its backups
  fit, see [Backup retention](#backup-retention)).
- Batch diffs are computed against each file as it is at write time, not when the screen opened.
  Text transforms apply per value in multi-value fields and drop values that become empty.
- Track/disc totals follow format conventions (`TrackPositions`): `3/12` in one field for ID3 and
  MP4, a separate `TRACKTOTAL` for Vorbis comments (FLAC, Ogg, Opus), or whatever key the file
  already uses.

## Lyrics (ID3v2 quirk)

Lyrics use the `LYRICS` key (`©lyr` in MP4; `LYRICS` in Vorbis/APE; `USLT` frame in ID3v2 for MP3,
WAV, AIFF, DSF, DSDIFF).

- TagLib creates new ID3v2 `USLT` frames with description `"LYRICS"`, which some players (such as
  Symfonium) render above the lyrics.
- When an ID3v2 file's lyrics **change**, `TagLibTagFiles` writes them under `LYRICS:` (detected by
  extension) to create a descriptionless `USLT` frame that still reads back as `LYRICS`. If the
  actual format stores `LYRICS:` literally as a separate key, it falls back to writing `LYRICS`.
- Unchanged lyrics stay under `LYRICS`, preserving the existing frame's language and description.
  Because TagLib's property map reads both forms as `LYRICS`, an existing `"LYRICS"`-described frame
  keeps its description until edited.

## Write access

Handled by `MediaStoreWriteAccess` and `WriteAccessPolicy`:

| Android version | Mechanism |
|---|---|
| ≤ 9 (API ≤ 28) | Legacy storage permission, requested once |
| 10 (API 29) | Per-file prompt offered only after a write refusal (`RecoverableAccessCache`) |
| 11+ (API 30+) | `MediaStore.createWriteRequest` up front for the entire batch, chunked at MediaStore's 2,000-file limit (refusing any chunk writes nothing) |

- Editor and batch screens request access before writing. Save/restore use cases retry once on
  refusal (`retryingRefused`), which is how Android 10 prompts are triggered.
- A second refusal after access was granted returns `SaveOutcome.Refused` (e.g. SD card on API ≤ 9),
  not a missing permission. A provider reporting a readable file as missing on write is also treated
  as refused.
- External files shared read-only or via the media documents provider (*Audio* picker) are mapped to
  their MediaStore entry on Android 10+ (`writeTargetOf`) so write access can be requested; anything
  else returns `AccessResult.ReadOnly`.
- Prompts are always shown by the foreground activity.

## Process death

- **Editor:** Unsaved text diffs are persisted as JSON in `SavedStateHandle` and reapplied onto a
  fresh file read. Picked cover bytes are too large and are not persisted.
- **Batch:** Preserves fields, tools, excluded indices, picked cover (cache file), and lyrics drafts
  (see [architecture.md](architecture.md#batch-operations)). Interrupted writes are never resumed
  automatically; the user restarts from Review.
