/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.session

import com.bobbyesp.metadator.core.domain.analytics.LyricsEditorReporter
import com.bobbyesp.metadator.core.domain.lyrics.PublishLyricsUseCase
import com.bobbyesp.metadator.core.ui.viewmodel.UiMessage
import com.bobbyesp.metadator.feature.lyrics.state.LyricsEditorIntent.Publish
import com.bobbyesp.metadator.feature.lyrics.state.PublishUiState
import com.bobbyesp.metadator.lyrics.api.LyricsDocument
import com.bobbyesp.metadator.lyrics.api.PublishLyricsResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Checks the lyrics for the publish sheet, sends them to LRCLIB and reports how it ended. */
internal class PublishSession(
    private val publishLyrics: PublishLyricsUseCase,
    private val report: LyricsEditorReporter.Session,
    private val feedback: LyricsEditorMessages,
    private val scope: CoroutineScope,
    private val current: () -> PublishUiState,
    private val update: ((PublishUiState) -> PublishUiState) -> Unit,
    private val show: (UiMessage) -> Unit,
) {
    private var job: Job? = null

    fun handle(intent: Publish, document: LyricsDocument) {
        when (intent) {
            Publish.OpenSheet ->
                update { PublishUiState(open = true, errors = publishLyrics.validate(document)) }
            Publish.CloseSheet -> {
                job?.cancel()
                update { PublishUiState() }
            }
            Publish.Start -> start(document)
            Publish.Cancel -> {
                job?.cancel()
                update { it.copy(progress = null) }
            }
        }
    }

    private fun start(document: LyricsDocument) {
        if (current().progress != null) return
        val errors = publishLyrics.validate(document)
        if (errors.isNotEmpty()) return update { it.copy(errors = errors) }
        val attempt = report.publishing(document)
        job = scope.launch {
            val result =
                try {
                    publishLyrics(document) { progress -> update { it.copy(progress = progress) } }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Throwable) {
                    update { it.copy(progress = null) }
                    attempt.ended(PublishLyricsResult.Failed(error.message.orEmpty()))
                    return@launch show(feedback.publishFailed())
                }
            val published = result == PublishLyricsResult.Published
            update { if (published) PublishUiState() else it.copy(progress = null) }
            attempt.ended(result)
            show(feedback.published(result))
        }
    }
}
