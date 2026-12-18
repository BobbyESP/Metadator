/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.editor

import com.bobbyesp.metadator.analytics.api.LoadFailure
import com.bobbyesp.metadator.core.domain.editor.LoadTrackResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class EditorStateTest {
    @Test
    fun `each way a file fails to load has a status and a reported failure`() {
        assertEquals(
            EditorStatus.NotFound to LoadFailure.FileGone,
            LoadTrackResult.NotFound.unloaded(),
        )
        assertEquals(
            EditorStatus.AccessDenied to LoadFailure.AccessDenied,
            LoadTrackResult.AccessDenied.unloaded(),
        )
        assertEquals(
            EditorStatus.Unsupported to LoadFailure.Unsupported,
            LoadTrackResult.Unsupported.unloaded(),
        )
        assertEquals(
            EditorStatus.Failed("io") to LoadFailure.Failed,
            LoadTrackResult.Failed("io").unloaded(),
        )
    }

    @Test
    fun `a loaded track has no failure to report`() {
        assertThrows(IllegalStateException::class.java) {
            LoadTrackResult.Loaded(loadedTrack()).unloaded()
        }
    }
}
