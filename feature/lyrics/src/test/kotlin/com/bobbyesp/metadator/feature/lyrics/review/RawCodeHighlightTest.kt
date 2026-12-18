/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.review

import androidx.compose.ui.graphics.Color
import com.bobbyesp.metadator.lyrics.api.LyricsFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RawCodeHighlightTest {
    private val palette =
        CodeHighlightPalette(
            keyword = Color.Blue,
            timestamp = Color.Green,
            wordTimestamp = Color.Cyan,
            stringValue = Color.Gray,
            numberValue = Color.Magenta,
            comment = Color.DarkGray,
            tag = Color.Red,
        )

    @Test
    fun `highlights LRC metadata headers, line timestamps, and word timestamps`() {
        val text =
            """
            [ti:Title]
            [00:01.00]<00:01.00>Hello <00:01.50>world
            """
                .trimIndent()

        val result = RawCodeHighlight.highlight(text, LyricsFormat.EnhancedLrc, palette)
        assertEquals(text, result.text)
        assertTrue(result.spanStyles.any { it.item.color == palette.keyword && it.start == 0 })
        assertTrue(result.spanStyles.any { it.item.color == palette.timestamp })
        assertTrue(result.spanStyles.any { it.item.color == palette.wordTimestamp })
        assertTrue(result.spanStyles.all { it.start in 0..text.length && it.end in 0..text.length })
    }

    @Test
    fun `highlights Lyricsfile YAML and TTML without out-of-bounds spans`() {
        val yaml =
            """
            version: "1.0"
            # comment
            metadata:
              duration_ms: 12000
              instrumental: false
            """
                .trimIndent()
        val yamlHighlighted = RawCodeHighlight.highlight(yaml, LyricsFormat.Lyricsfile, palette)
        assertTrue(yamlHighlighted.spanStyles.any { it.item.color == palette.keyword })
        assertTrue(yamlHighlighted.spanStyles.any { it.item.color == palette.numberValue })
        assertTrue(yamlHighlighted.spanStyles.any { it.item.color == palette.comment })

        val ttml = """<tt><p begin="00:01.000">Hello</p></tt>"""
        val ttmlHighlighted = RawCodeHighlight.highlight(ttml, LyricsFormat.Ttml, palette)
        assertTrue(ttmlHighlighted.spanStyles.any { it.item.color == palette.tag })
        assertTrue(ttmlHighlighted.spanStyles.any { it.item.color == palette.timestamp })
    }
}
