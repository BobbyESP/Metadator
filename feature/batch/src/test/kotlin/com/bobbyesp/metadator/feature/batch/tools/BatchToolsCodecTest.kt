/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.batch.tools

import com.bobbyesp.metadator.core.domain.batch.FieldTransform
import com.bobbyesp.metadator.core.domain.batch.NumberingOrder
import com.bobbyesp.metadator.core.domain.batch.TextCase
import com.bobbyesp.metadator.core.domain.batch.TrackNumbering
import com.bobbyesp.metadator.core.domain.editor.Position
import com.bobbyesp.metadator.feature.batch.state.BatchTools
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BatchToolsCodecTest {
    @Test
    fun `every tool comes back as it was set`() {
        val tools =
            BatchTools(
                numbering =
                    TrackNumbering(startAt = 3, writeTotal = false, NumberingOrder.FileName),
                disc = Position("1", "2"),
                usePattern = true,
                pattern = "%track% - \"%title%\"",
                cleanUp = FieldTransform.CleanUp(setOf("TITLE", "ALBUM")),
                findReplace =
                    FieldTransform.FindReplace(setOf("ARTIST"), "feat\\.", "ft.", regex = true),
                copyField = FieldTransform.CopyField("ARTIST", "ALBUMARTIST", onlyIfEmpty = false),
                changeCase = FieldTransform.ChangeCase(setOf("TITLE"), TextCase.Sentence),
            )

        assertEquals(tools, BatchToolsCodec.decode(BatchToolsCodec.encode(tools)))
        assertEquals(BatchTools(), BatchToolsCodec.decode(BatchToolsCodec.encode(BatchTools())))
    }

    @Test
    fun `a tool this version cannot read is dropped, and the rest kept`() {
        val text =
            """{"usePattern":false,"changeCase":{"keys":["TITLE"],"case":"Spongebob"},""" +
                """"cleanUp":{"keys":["TITLE"]}}"""

        val tools = BatchToolsCodec.decode(text)

        assertNull(tools?.changeCase)
        assertEquals(FieldTransform.CleanUp(setOf("TITLE")), tools?.cleanUp)
        assertNull(BatchToolsCodec.decode("not json"))
    }
}
