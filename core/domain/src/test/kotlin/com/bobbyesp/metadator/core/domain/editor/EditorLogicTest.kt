/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.editor

import com.bobbyesp.metadator.core.model.MultiValueMode
import com.bobbyesp.metadator.tags.api.model.ArtworkChange
import com.bobbyesp.metadator.tags.api.model.EmbeddedPicture
import com.bobbyesp.metadator.tags.api.model.TagChanges
import com.bobbyesp.metadator.tags.api.model.TagField
import com.bobbyesp.metadator.tags.api.model.TagMap
import com.bobbyesp.metadator.tags.api.model.TagSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorLogicTest {

    @Test
    fun `positions read both styles`() {
        assertEquals(
            Position("3", "12"),
            TrackPositions.read(TagMap.of("TRACKNUMBER" to listOf("3/12")), TagField.TrackNumber),
        )
        assertEquals(
            Position("3", "12"),
            TrackPositions.read(
                TagMap.of("TRACKNUMBER" to listOf("3"), "TRACKTOTAL" to listOf("12")),
                TagField.TrackNumber,
            ),
        )
        assertEquals(
            Position("A1", ""),
            TrackPositions.read(TagMap.of("TRACKNUMBER" to listOf("A1")), TagField.TrackNumber),
        )
    }

    @Test
    fun `combined style writes n over total`() {
        val tags = TagMap.of("TRACKNUMBER" to listOf("1"))
        assertEquals(
            mapOf("TRACKNUMBER" to listOf("3/12")),
            TrackPositions.write(
                tags,
                TagField.TrackNumber,
                Position("3", "12"),
                PositionStyle.Combined,
            ),
        )
    }

    @Test
    fun `separate style reuses the file's total key`() {
        val tags = TagMap.of("TRACKNUMBER" to listOf("1"), "TOTALTRACKS" to listOf("10"))
        assertEquals(
            mapOf("TRACKNUMBER" to listOf("3"), "TOTALTRACKS" to listOf("12")),
            TrackPositions.write(
                tags,
                TagField.TrackNumber,
                Position("3", "12"),
                PositionStyle.Separate,
            ),
        )
    }

    @Test
    fun `style follows the format`() {
        assertEquals(PositionStyle.Separate, TrackPositions.detectStyle(TagMap.Empty, "flac"))
        assertEquals(PositionStyle.Combined, TrackPositions.detectStyle(TagMap.Empty, "mp3"))
        assertEquals(
            PositionStyle.Separate,
            TrackPositions.detectStyle(TagMap.of("TRACKTOTAL" to listOf("9")), "mp3"),
        )
    }

    private val snapshot =
        TagSnapshot(
            TagMap.of("TITLE" to listOf("a"), "GENRE" to listOf("Pop")),
            listOf(EmbeddedPicture(byteArrayOf(1), "image/jpeg")),
        )

    @Test
    fun `a draft knows what changed and can revert it`() {
        val draft = TagDraft(snapshot).set("TITLE", listOf("b")).set("GENRE", listOf("Pop"))

        assertTrue(draft.isDirty)
        assertEquals(setOf("TITLE"), draft.changedKeys)
        assertTrue(draft.isChanged("TITLE"))
        assertFalse(draft.isChanged("GENRE"))
        assertFalse(draft.revert("TITLE").isDirty)
    }

    @Test
    fun `removing a cover that does not exist is no change`() {
        val noCover = TagDraft(snapshot.copy(pictures = emptyList())).removeCover()
        assertEquals(ArtworkChange.Unchanged, noCover.artwork)
        val removed = TagDraft(snapshot).removeCover()
        assertNull(removed.cover)
        assertTrue(removed.isDirty)
    }

    @Test
    fun `joined mode joins only changed multi-value fields`() {
        val changes =
            TagChanges(
                fields =
                    mapOf(
                        "ARTIST" to listOf("A", "B"),
                        "TITLE" to listOf("x"),
                        "COMMENT" to listOf("1", "2"),
                    )
            )
        val joined = changes.withMultiValueMode(MultiValueMode.Joined, "; ")
        assertEquals(listOf("A; B"), joined.fields["ARTIST"])
        assertEquals(listOf("1", "2"), joined.fields["COMMENT"])
        assertEquals(changes, changes.withMultiValueMode(MultiValueMode.Separate, "; "))
    }

    @Test
    fun `typed values split on the separator`() {
        assertEquals(listOf("A", "B"), splitValues("A ; B;", "; "))
        assertEquals(listOf("Tyler, The Creator"), splitValues("Tyler, The Creator", "; "))
    }

    @Test
    fun `rebasing keeps only what changed after the draft was sent`() {
        val sent = TagDraft(snapshot).set("TITLE", listOf("b"))
        val current = sent.set("GENRE", listOf("Rock"))
        val written = TagSnapshot(sent.tags, snapshot.pictures)

        val rebased = current.rebasedOnto(written, sent)

        assertEquals(setOf("GENRE"), rebased.changedKeys)
        assertEquals(listOf("b"), rebased.tags["TITLE"])
    }

    @Test
    fun `a field reverted after being sent stays reverted over the written value`() {
        val sent = TagDraft(snapshot).set("TITLE", listOf("b"))
        val written = TagSnapshot(sent.tags, snapshot.pictures)

        val rebased = sent.revert("TITLE").rebasedOnto(written, sent)

        assertEquals(listOf("a"), rebased.tags["TITLE"])
        assertEquals(setOf("TITLE"), rebased.changedKeys)
    }

    @Test
    fun `a cover reverted after being sent brings the previous one back`() {
        val picked = EmbeddedPicture(byteArrayOf(2), "image/png")
        val sent = TagDraft(snapshot).replaceCover(picked)
        val written = TagSnapshot(snapshot.tags, listOf(picked))

        val rebased = sent.revertCover().rebasedOnto(written, sent)

        assertEquals(snapshot.frontCover, rebased.cover)
        assertTrue(rebased.isCoverChanged)
    }

    @Test
    fun `rebasing a draft nobody touched leaves it clean`() {
        val sent = TagDraft(snapshot).set("TITLE", listOf("b")).removeCover()

        val rebased = sent.rebasedOnto(TagSnapshot(sent.tags, emptyList()), sent)

        assertFalse(rebased.isDirty)
    }
}
