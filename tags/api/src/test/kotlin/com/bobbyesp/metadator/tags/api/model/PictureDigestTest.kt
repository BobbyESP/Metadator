/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.tags.api.model

import com.bobbyesp.metadator.tags.api.backup.PictureDigest
import com.bobbyesp.metadator.tags.api.backup.PictureSummary
import java.io.ByteArrayInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class PictureDigestTest {
    @Test
    fun `a picture read in chunks has the digest of its bytes`() {
        // Exceeds the 64 KiB buffer so streaming across multiple chunks is exercised.
        val data = ByteArray(200_000) { (it % 251).toByte() }

        assertEquals(PictureDigest.of(data), PictureDigest.of(ByteArrayInputStream(data)))
    }

    @Test
    fun `pictures that differ have different summaries`() {
        val picture = EmbeddedPicture(byteArrayOf(1, 2, 3), "image/jpeg")

        assertEquals(PictureSummary.of(picture), PictureSummary.of(picture.copy()))
        assertNotEquals(
            PictureSummary.of(picture),
            PictureSummary.of(picture.copy(data = byteArrayOf(1, 2, 4))),
        )
    }
}
