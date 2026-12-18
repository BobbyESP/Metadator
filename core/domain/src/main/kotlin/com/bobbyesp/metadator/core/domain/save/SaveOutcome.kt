/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.save

import com.bobbyesp.metadator.tags.api.backup.BackupId

/** How a save ended. What the user can cause or fix is a result here, not an exception. */
sealed interface SaveOutcome {
    /**
     * Write succeeded. [notStored] lists changed keys the format could not retain as given (such as
     * a custom key in WAV or a full date in ID3v2.3), and [coverNotStored] is true when a cover
     * change was not retained by the format, while the rest of the save succeeded.
     */
    data class Saved(
        val backupId: BackupId,
        val notStored: Set<String> = emptySet(),
        val coverNotStored: Boolean = false,
    ) : SaveOutcome

    data object NothingToSave : SaveOutcome

    /** The user has to grant write access first. Nothing was written. */
    data object NeedsAccess : SaveOutcome

    /**
     * Write access was granted, or there was nothing left to ask for, and the system still refused
     * to write. The user can do nothing to change it. Nothing was written.
     */
    data object Refused : SaveOutcome

    /** The file is gone or moved. Nothing was written. */
    data object FileGone : SaveOutcome

    /** TagLib cannot write this format. Nothing was written. */
    data object Unsupported : SaveOutcome

    /**
     * The write failed. [restored] says whether the original tags were put back; if not, the backup
     * is kept so the user can restore it from the editor's history.
     */
    data class Failed(val message: String, val restored: Boolean) : SaveOutcome
}
