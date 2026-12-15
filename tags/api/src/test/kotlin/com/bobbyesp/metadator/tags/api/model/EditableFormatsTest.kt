/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.tags.api.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditableFormatsTest {
    @Test
    fun `a supported extension is enough whatever the mime type says`() {
        assertTrue(EditableFormats.canEdit("flac", "application/octet-stream"))
        assertTrue(EditableFormats.canEdit("MP3", null))
        assertTrue(EditableFormats.canEdit(".m4a", ""))
    }

    @Test
    fun `a supported mime type is enough whatever the name says`() {
        assertTrue(EditableFormats.canEdit("", "audio/mpeg"))
        assertTrue(EditableFormats.canEdit("bin", "Audio/FLAC; codecs=flac"))
        assertTrue(EditableFormats.canEdit(null, "audio/ogg"))
    }

    @Test
    fun `a file both lists reject cannot be edited`() {
        assertFalse(EditableFormats.canEdit("mid", "audio/midi"))
        assertFalse(EditableFormats.canEdit("amr", "audio/amr"))
        assertFalse(EditableFormats.canEdit("mod", "audio/x-mod"))
        assertFalse(EditableFormats.canEdit(null, null))
        assertFalse(EditableFormats.canEdit("", ""))
    }

    @Test
    fun `entries are spelled the way they are compared`() {
        assertTrue(EditableFormats.extensions.all { it == it.lowercase() && '.' !in it })
        assertTrue(EditableFormats.mimeTypes.all { it == it.lowercase() })
    }
}
