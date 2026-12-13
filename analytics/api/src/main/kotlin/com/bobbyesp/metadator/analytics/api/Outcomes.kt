/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.analytics.api

/*
 * Event outcome enums, all reported under the `outcome` parameter. Shared failure modes use the
 * same wire name across every enum.
 */

enum class PermissionResult(override val wire: String) : WireValue {
    Granted("granted"),
    Denied("denied"),

    /** Permanently denied because the system will no longer prompt the user. */
    Blocked("blocked"),
}

enum class LoadFailure(override val wire: String) : WireValue {
    FileGone("file_gone"),
    AccessDenied("access_denied"),
    Unsupported("unsupported"),
    Failed("failed"),
}

enum class SaveResult(override val wire: String) : WireValue {
    Saved("saved"),

    /** Saved, but for something the format cannot hold. */
    PartlyStored("partly_stored"),
    AccessDenied("access_denied"),
    AccessUnavailable("access_unavailable"),
    ReadOnly("read_only"),
    Refused("refused"),
    FileGone("file_gone"),
    Unsupported("unsupported"),

    /** Failed, and the file is as it was. */
    FailedRestored("failed_restored"),
    Failed("failed");

    val isSaved: Boolean
        get() = this == Saved || this == PartlyStored
}

enum class RestoreResult(override val wire: String) : WireValue {
    Restored("restored"),
    BackupGone("backup_gone"),
    AccessDenied("access_denied"),
    Refused("refused"),
    FileGone("file_gone"),
    Failed("failed"),
}

enum class LookupSearchResult(override val wire: String) : WireValue {
    Found("found"),
    Empty("empty"),
    NoProviders("no_providers"),
    Offline("offline"),
    RateLimited("rate_limited"),
    Failed("failed"),
}

enum class LyricsSearchResult(override val wire: String) : WireValue {
    Synced("synced"),
    Plain("plain"),
    Instrumental("instrumental"),
    NotFound("not_found"),

    /** Skipped because the song has no title or no artist. */
    MissingInfo("missing_info"),
    Offline("offline"),
    Failed("failed"),
}

enum class BatchSearchResult(override val wire: String) : WireValue {
    Completed("completed"),
    Stopped("stopped"),
}

enum class BatchResult(override val wire: String) : WireValue {
    Completed("completed"),

    /** Some songs were saved and some failed. */
    Partial("partial"),
    Failed("failed"),
    Cancelled("cancelled"),
    AccessDenied("access_denied"),
}

enum class LibrarySearchResult(override val wire: String) : WireValue {
    Found("found"),
    Empty("empty"),
}

enum class LyricsPublishResult(override val wire: String) : WireValue {
    Published("published"),
    ValidationError("validation_error"),
    RateLimited("rate_limited"),
    Offline("offline"),
    Failed("failed"),
}
