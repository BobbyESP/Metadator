/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.batch

import com.bobbyesp.metadator.core.common.StringProvider
import com.bobbyesp.metadator.core.ui.viewmodel.UiMessage

/**
 * What undoing a batch of [total] saved songs did, naming the songs left as the batch wrote them.
 */
internal fun undoneMessage(strings: StringProvider, total: Int, restored: Int): UiMessage {
    val undone = strings.plural(R.plurals.batch_undone, restored, restored)
    val left = total - restored
    if (left <= 0) return UiMessage(undone)
    val notUndone = strings.plural(R.plurals.batch_not_undone, left, left)
    return UiMessage("$undone · $notUndone", long = true)
}
