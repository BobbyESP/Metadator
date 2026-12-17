/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.editor.session

import com.bobbyesp.metadator.analytics.api.Analytics
import com.bobbyesp.metadator.analytics.api.AnalyticsEvent
import com.bobbyesp.metadator.analytics.api.LyricsSearchResult
import com.bobbyesp.metadator.analytics.api.ValueOrigin
import com.bobbyesp.metadator.core.domain.analytics.EditReporter
import com.bobbyesp.metadator.core.domain.editor.TagDraft
import com.bobbyesp.metadator.core.domain.lyrics.FindLyricsUseCase
import com.bobbyesp.metadator.core.domain.lyrics.tagFields
import com.bobbyesp.metadator.core.ui.viewmodel.UiMessage
import com.bobbyesp.metadator.feature.editor.EditorState
import com.bobbyesp.metadator.lyrics.api.LyricsResult
import com.bobbyesp.metadator.tags.api.model.TagField
import kotlin.time.TimeSource
import kotlinx.coroutines.Job

/** Looks the song's lyrics up online and puts what it finds in the draft. */
internal class EditorLyricsSearch(
    private val findLyrics: FindLyricsUseCase,
    private val analytics: Analytics,
    private val visit: EditReporter.Visit,
    private val messages: EditorMessages,
    private val editDraft: (TagDraft.() -> TagDraft) -> Unit,
    private val launch: ViewModelLaunch,
    private val current: () -> EditorState,
    private val update: (EditorState.() -> EditorState) -> Unit,
    private val show: (UiMessage) -> Unit,
) {
    private var job: Job? = null

    fun start() {
        val state = current()
        if (state.draft == null || state.findingLyrics || job?.isActive == true) return
        val startedAt = TimeSource.Monotonic.markNow()
        fun report(result: LyricsSearchResult) =
            analytics.log(AnalyticsEvent.LyricsSearch(result, startedAt.elapsedNow()))
        val query = state.lyricsQuery()
        if (query == null) {
            report(LyricsSearchResult.MissingInfo)
            show(messages.lyricsNeedTitleArtist())
            return
        }
        update { copy(findingLyrics = true) }
        job =
            launch({ error ->
                update { copy(findingLyrics = false) }
                report(LyricsSearchResult.Failed)
                messages.lyricsMissing(LyricsResult.Failed(error.message.orEmpty()))?.let(show)
            }) {
                val result = findLyrics(query)
                update { copy(findingLyrics = false) }
                report(result.reported())
                if (result !is LyricsResult.Found) {
                    messages.lyricsMissing(result)?.let(show)
                    return@launch
                }
                val fields =
                    result.lyrics.tagFields(
                        settings = current().settings,
                        metadata = state.lyricsMetadata(),
                    )
                if (fields.isEmpty()) {
                    show(messages.lyricsInstrumental())
                    return@launch
                }
                visit.suggested(fields, ValueOrigin.LyricsSearch)
                editDraft { setAll(fields) }
                show(messages.lyricsFound(result) { editDraft { revert(TagField.Lyrics.key) } })
            }
    }

    fun cancel() {
        job?.cancel()
    }
}
