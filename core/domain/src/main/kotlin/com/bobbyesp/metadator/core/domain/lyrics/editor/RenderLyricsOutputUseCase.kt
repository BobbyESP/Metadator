/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.lyrics.editor

import com.bobbyesp.metadator.core.common.AppDispatchers
import com.bobbyesp.metadator.core.domain.lyrics.serialize
import com.bobbyesp.metadator.lyrics.api.LyricsDocument
import com.bobbyesp.metadator.lyrics.api.LyricsFormat
import com.bobbyesp.metadator.lyrics.api.edit.LyricsDiagnostic
import com.bobbyesp.metadator.lyrics.api.edit.LyricsValidator
import com.bobbyesp.metadator.lyrics.api.format.LrcExportOptions
import kotlinx.coroutines.withContext

data class RenderedLyrics(val diagnostics: List<LyricsDiagnostic>, val text: String)

/** Validates and writes out the lyrics editor's document off the main thread. */
class RenderLyricsOutputUseCase(private val dispatchers: AppDispatchers) {

    suspend operator fun invoke(
        document: LyricsDocument,
        format: LyricsFormat,
        lrcOptions: LrcExportOptions,
    ): RenderedLyrics =
        withContext(dispatchers.default) {
            RenderedLyrics(
                diagnostics = LyricsValidator.validate(document, format),
                text = document.serialize(format, lrcOptions),
            )
        }

    suspend fun text(
        document: LyricsDocument,
        format: LyricsFormat,
        lrcOptions: LrcExportOptions,
    ): String = withContext(dispatchers.default) { document.serialize(format, lrcOptions) }
}
