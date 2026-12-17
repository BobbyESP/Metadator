/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.lyrics.api.format.yaml

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class YamlReaderTest {
    @Test
    fun `parses block and flow mappings, sequences, and scalars`() {
        val yaml =
            """
            version: '1.0'
            metadata:
              title: "Song: A \"Quote\" & More"
              artist: Example's Artist
              duration_ms: 180000
              instrumental: false
              album: ~
            lines:
              - text: "Hello world"
                start_ms: 1200
                words:
                  - { text: "Hello ", start_ms: 1200, end_ms: 1600 }
                  - { text: 'world', start_ms: 1600 }
            tags: [pop, synth-pop]
            plain: |
              Line one
              Line two
            """
                .trimIndent()

        val res = YamlReader.parse(yaml) as YamlReader.YamlResult.Success
        val root = res.root as YamlReader.YamlNode.Mapping
        assertEquals(
            "1.0",
            (root.entries["version"] as YamlReader.YamlNode.Scalar).asStringOrNull(),
        )
        val md = root.entries["metadata"] as YamlReader.YamlNode.Mapping
        assertEquals(
            "Song: A \"Quote\" & More",
            (md.entries["title"] as YamlReader.YamlNode.Scalar).asStringOrNull(),
        )
        assertEquals(
            "Example's Artist",
            (md.entries["artist"] as YamlReader.YamlNode.Scalar).asStringOrNull(),
        )
        assertEquals(
            180_000L,
            (md.entries["duration_ms"] as YamlReader.YamlNode.Scalar).asLongOrNull(),
        )
        assertEquals(
            false,
            (md.entries["instrumental"] as YamlReader.YamlNode.Scalar).asBooleanOrNull(),
        )
        assertEquals(null, (md.entries["album"] as YamlReader.YamlNode.Scalar).asStringOrNull())
        val lines = root.entries["lines"] as YamlReader.YamlNode.Sequence
        assertEquals(1, lines.items.size)
        val plain = (root.entries["plain"] as YamlReader.YamlNode.Scalar).asStringOrNull()
        assertEquals("Line one\nLine two\n", plain)
    }

    @Test
    fun `rejects duplicate keys with exact line`() {
        val yaml =
            """
            version: "1.0"
            metadata:
              title: First
              title: Second
            """
                .trimIndent()

        val res = YamlReader.parse(yaml) as YamlReader.YamlResult.Error
        assertTrue(res.message.contains("Duplicate key"))
        assertEquals(4, res.line)
    }

    @Test
    fun `rejects custom tags, anchors, and aliases`() {
        val tagged = "version: !custom 1.0"
        val anchored = "version: &v \"1.0\"\ncopy: *v"
        assertTrue(YamlReader.parse(tagged) is YamlReader.YamlResult.Error)
        assertTrue(YamlReader.parse(anchored) is YamlReader.YamlResult.Error)
    }

    @Test
    fun `rejects tab indentation and multiple documents`() {
        val tabbed = "metadata:\n\ttitle: Bad"
        val multi = "version: '1.0'\n---\nversion: '1.0'"
        assertTrue(YamlReader.parse(tabbed) is YamlReader.YamlResult.Error)
        assertTrue(YamlReader.parse(multi) is YamlReader.YamlResult.Error)
    }

    @Test
    fun `handles chomp indicators on literal and folded block scalars`() {
        val yaml =
            """
            stripped: |-
              Alpha
              Beta
            folded: >
              One
              Two

              Three
            """
                .trimIndent()

        val res = YamlReader.parse(yaml) as YamlReader.YamlResult.Success
        val root = res.root as YamlReader.YamlNode.Mapping
        assertEquals(
            "Alpha\nBeta",
            (root.entries["stripped"] as YamlReader.YamlNode.Scalar).asStringOrNull(),
        )
        assertEquals(
            "One Two\nThree\n",
            (root.entries["folded"] as YamlReader.YamlNode.Scalar).asStringOrNull(),
        )
    }
}
