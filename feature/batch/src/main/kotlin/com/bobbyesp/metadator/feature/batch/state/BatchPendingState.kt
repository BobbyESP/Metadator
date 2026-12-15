/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.batch.state

import androidx.lifecycle.SavedStateHandle
import com.bobbyesp.metadator.feature.batch.edit.CoverReader
import com.bobbyesp.metadator.feature.batch.tools.BatchToolsCodec
import com.bobbyesp.metadator.tags.api.model.EmbeddedPicture
import com.bobbyesp.metadator.tags.api.model.PictureType
import java.util.UUID
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/** What a batch had pending when the process died, ready to be put back in the state. */
internal class RestoredBatch(
    val edits: Map<String, List<String>>,
    val customKeys: List<String>,
    val tools: BatchTools?,
    val excluded: Set<String>,
    val stage: BatchStage?,
    val coverRemoved: Boolean,
    val coverMime: String?,
)

/**
 * Keeps a batch's pending edits, tools, stage, exclusions and cover across process death. A picked
 * cover is stored on disk because it exceeds the Bundle limits, and exclusions are saved as indices
 * into [refs] so large selections stay small.
 */
internal class BatchPendingState(
    private val refs: List<String>,
    private val savedState: SavedStateHandle,
    private val images: CoverReader,
) {
    /** Stable ID for the cache files that must survive process death, such as a picked cover. */
    private val session: String =
        savedState.get<String>(KEY_SESSION)
            ?: UUID.randomUUID().toString().also { savedState[KEY_SESSION] = it }

    /** Maps each song URI to its index in [refs] so excluded songs are saved as compact indices. */
    private val positions: Map<String, Int> by lazy {
        HashMap<String, Int>(refs.size * 2).also { map ->
            refs.forEachIndexed { index, uri -> map.putIfAbsent(uri, index) }
        }
    }

    fun saveFields(state: BatchState) {
        savedState[KEY_EDITS] =
            if (state.edits.isEmpty()) null else Json.encodeToString(editsSerializer, state.edits)
        savedState[KEY_CUSTOM] = state.customKeys.ifEmpty { null }?.let { ArrayList(it) }
        saveTools(state.tools)
    }

    fun saveTools(tools: BatchTools) {
        savedState[KEY_TOOLS] = BatchToolsCodec.encode(tools)
    }

    fun saveExcluded(excluded: Set<String>) {
        savedState[KEY_EXCLUDED] =
            if (excluded.isEmpty()) null
            else excluded.mapNotNull { positions[it] }.sorted().toIntArray()
    }

    fun saveStage(stage: BatchStage) {
        savedState[KEY_STAGE] = stage.name
    }

    suspend fun keepCover(bytes: ByteArray, mime: String) {
        images.keep(session, bytes)
        savedState[KEY_COVER] = "$COVER_REPLACE$mime"
    }

    /** Forgets a picked cover and remembers that the covers are to be [removed] when asked to. */
    fun forgetCover(removed: Boolean) {
        savedState[KEY_COVER] = if (removed) COVER_REMOVE else null
        images.forget(session)
    }

    fun restore(): RestoredBatch {
        val edits =
            savedState.get<String>(KEY_EDITS)?.let {
                runCatching { Json.decodeFromString(editsSerializer, it) }.getOrNull()
            }
        val excluded =
            savedState.get<IntArray>(KEY_EXCLUDED)?.asList()?.mapNotNullTo(mutableSetOf()) {
                refs.getOrNull(it)
            }
        val stage =
            savedState.get<String>(KEY_STAGE)?.let { name ->
                BatchStage.entries.firstOrNull { it.name == name }
            }
        val cover = savedState.get<String>(KEY_COVER)
        return RestoredBatch(
            edits = edits.orEmpty(),
            customKeys = savedState.get<ArrayList<String>>(KEY_CUSTOM).orEmpty(),
            tools = savedState.get<String>(KEY_TOOLS)?.let(BatchToolsCodec::decode),
            excluded = excluded.orEmpty(),
            stage = stage,
            coverRemoved = cover == COVER_REMOVE,
            coverMime = cover?.takeIf { it.startsWith(COVER_REPLACE) }?.removePrefix(COVER_REPLACE),
        )
    }

    /** Loads the picked cover saved on disk, or null if Android evicted the cached image file. */
    suspend fun restoreCover(mime: String): EmbeddedPicture? {
        val bytes = images.kept(session)
        if (bytes == null) {
            savedState[KEY_COVER] = null
            return null
        }
        return EmbeddedPicture(bytes, mime, type = PictureType.FrontCover)
    }

    fun clear() {
        listOf(KEY_EDITS, KEY_CUSTOM, KEY_TOOLS, KEY_EXCLUDED, KEY_STAGE).forEach {
            savedState[it] = null
        }
        forgetCover(removed = false)
    }

    fun release() = images.forget(session)

    private companion object {
        const val KEY_EDITS = "batch_edits"
        const val KEY_CUSTOM = "batch_custom_keys"
        const val KEY_TOOLS = "batch_tools"
        const val KEY_EXCLUDED = "batch_excluded"
        const val KEY_STAGE = "batch_stage"
        const val KEY_COVER = "batch_cover"
        const val KEY_SESSION = "batch_session"
        const val COVER_REMOVE = "remove"
        const val COVER_REPLACE = "replace:"

        val editsSerializer =
            MapSerializer(String.serializer(), ListSerializer(String.serializer()))
    }
}
