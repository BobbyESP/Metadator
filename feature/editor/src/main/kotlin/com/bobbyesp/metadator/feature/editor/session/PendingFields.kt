/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.editor.session

import androidx.lifecycle.SavedStateHandle
import com.bobbyesp.metadator.core.domain.editor.TagDraft
import com.bobbyesp.metadator.feature.editor.fields.fields
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * Keeps the editor's unsaved text edits across process death. A picked cover is left out because
 * its bytes exceed the Bundle limits.
 */
internal class PendingFields(private val savedState: SavedStateHandle) {
    fun save(draft: TagDraft) {
        savedState[KEY_PENDING] =
            if (draft.changes.fields.isEmpty()) null
            else Json.encodeToString(serializer, draft.changes.fields)
    }

    fun restore(): Map<String, List<String>>? =
        savedState.get<String>(KEY_PENDING)?.let {
            runCatching { Json.decodeFromString(serializer, it) }.getOrNull()
        }

    fun clear() {
        savedState[KEY_PENDING] = null
    }

    private companion object {
        const val KEY_PENDING = "pending_fields"
        val serializer = MapSerializer(String.serializer(), ListSerializer(String.serializer()))
    }
}
