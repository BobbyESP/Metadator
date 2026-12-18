/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.editor.session

import com.bobbyesp.metadator.analytics.api.ValueOrigin
import com.bobbyesp.metadator.core.domain.analytics.EditReporter
import com.bobbyesp.metadator.core.domain.editor.TagDraft
import com.bobbyesp.metadator.core.ui.viewmodel.UiMessage
import com.bobbyesp.metadator.feature.editor.EditorState
import com.bobbyesp.metadator.feature.editor.ImageSource
import com.bobbyesp.metadator.tags.api.model.EmbeddedPicture
import com.bobbyesp.metadator.tags.api.model.PictureType
import kotlinx.coroutines.Job

/** Brings new covers into the draft and keeps [EditorState.coverInfo] describing the one shown. */
internal class EditorCoverSession(
    private val images: ImageSource,
    private val visit: EditReporter.Visit,
    private val messages: EditorMessages,
    private val editDraft: (TagDraft.() -> TagDraft) -> Unit,
    private val launch: ViewModelLaunch,
    private val current: () -> EditorState,
    private val update: (EditorState.() -> EditorState) -> Unit,
    private val show: (UiMessage) -> Unit,
) {
    private var loadJob: Job? = null
    private var requestId = 0L
    private var inspectJob: Job? = null

    /** Loads a cover from [source], replacing any load still running. */
    fun choose(
        origin: ValueOrigin,
        onApplied: (() -> Unit)? = null,
        source: suspend () -> Pair<ByteArray, String>?,
    ) {
        loadJob?.cancel()
        val request = ++requestId
        update { copy(loadingCover = true) }
        loadJob =
            launch({
                if (requestId == request) {
                    update { copy(loadingCover = false) }
                    show(messages.coverUnreadable())
                }
            }) {
                val picked = source()
                if (requestId != request) return@launch
                update { copy(loadingCover = false) }
                if (picked == null) {
                    show(messages.coverUnreadable())
                    return@launch
                }
                val (bytes, mime) = picked
                visit.coverChosen(origin)
                editDraft {
                    replaceCover(EmbeddedPicture(bytes, mime, type = PictureType.FrontCover))
                }
                onApplied?.invoke()
            }
    }

    /** Drops the cover being loaded, if any. */
    fun cancel() {
        requestId++
        loadJob?.cancel()
        loadJob = null
        if (current().loadingCover) update { copy(loadingCover = false) }
    }

    /** Drops both the cover being loaded and the inspection in progress. */
    fun reset() {
        cancel()
        inspectJob?.cancel()
    }

    fun inspect() {
        inspectJob?.cancel()
        val cover = current().draft?.cover
        if (cover == null) {
            update { copy(coverInfo = null) }
            return
        }
        inspectJob =
            launch({}) {
                val info = images.inspect(cover.data)
                if (current().draft?.cover === cover) update { copy(coverInfo = info) }
            }
    }

    /**
     * Inspects again only when the cover differs from [previous] or was never described, because a
     * save that only changed text must not decode the same picture twice.
     */
    fun inspectIfStale(previous: ByteArray?) {
        val cover = current().draft?.cover
        if (
            !previous.contentEquals(cover?.data) ||
                inspectJob?.isActive == true ||
                (cover != null && current().coverInfo == null)
        ) {
            inspect()
        }
    }
}
