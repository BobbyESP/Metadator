/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.editor

import com.bobbyesp.metadator.core.common.StringProvider
import com.bobbyesp.metadator.core.domain.editor.LoadedTrack
import com.bobbyesp.metadator.core.domain.editor.TagDraft
import com.bobbyesp.metadator.core.model.ContentRef
import com.bobbyesp.metadator.tags.api.model.AudioProperties
import com.bobbyesp.metadator.tags.api.model.TagMap
import com.bobbyesp.metadator.tags.api.model.TagSnapshot

internal val TestRef = ContentRef("content://song")

/** Says which string was asked for, so a test compares ids without an Android `Context`. */
internal class FakeStrings : StringProvider {
    override fun get(id: Int, vararg args: Any) = "$id${args.joinToString("") { "|$it" }}"

    override fun plural(id: Int, quantity: Int, vararg args: Any) = "$id#$quantity"
}

internal fun snapshotOf(vararg tags: Pair<String, List<String>>) =
    TagSnapshot(TagMap.of(*tags), emptyList())

internal fun loadedTrack(snapshot: TagSnapshot = snapshotOf(), durationMs: Long? = null) =
    LoadedTrack(
        ref = TestRef,
        track = null,
        file = null,
        snapshot = snapshot,
        audio =
            durationMs?.let {
                AudioProperties(it, bitrateKbps = 0, sampleRateHz = 0, channels = 2)
            },
    )

internal fun stateOf(
    vararg tags: Pair<String, List<String>>,
    durationMs: Long? = null,
    edited: Map<String, List<String>> = emptyMap(),
): EditorState {
    val snapshot = snapshotOf(*tags)
    return EditorState(
        ref = TestRef,
        status = EditorStatus.Ready,
        loaded = loadedTrack(snapshot, durationMs),
        draft = TagDraft(snapshot).setAll(edited),
    )
}
