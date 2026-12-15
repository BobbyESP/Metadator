/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.session

import com.bobbyesp.metadator.lyrics.api.LyricLineEntry
import com.bobbyesp.metadator.lyrics.api.LyricSegment
import com.bobbyesp.metadator.lyrics.api.LyricsDocument
import com.bobbyesp.metadator.lyrics.api.LyricsMetadata
import com.bobbyesp.metadator.lyrics.api.LyricsType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * Stores an unsaved [LyricsDocument] exactly as edited. Export formats drop untimed lines, hidden
 * timings and the text of instrumental songs, so they cannot carry a draft across process death.
 */
internal object DraftCodec {

    fun encode(doc: LyricsDocument): String = buildJsonObject {
        put("version", doc.version)
        put("type", doc.type.name)
        put("plain", doc.plainText)
        put(
            "meta",
            buildJsonObject {
                put("title", doc.metadata.title)
                put("artist", doc.metadata.artist)
                put("album", doc.metadata.album)
                put("duration", doc.metadata.durationMs)
                put("language", doc.metadata.language)
                put("instrumental", doc.metadata.instrumental)
            },
        )
        put(
            "lines",
            buildJsonArray {
                doc.lines.forEach { line ->
                    add(
                        buildJsonObject {
                            put("id", line.id)
                            put("text", line.text)
                            put("start", line.startMs)
                            put("end", line.endMs)
                            put(
                                "segments",
                                buildJsonArray {
                                    line.segments.forEach { seg ->
                                        add(
                                            buildJsonObject {
                                                put("id", seg.id)
                                                put("text", seg.text)
                                                put("start", seg.startMs)
                                                put("end", seg.endMs)
                                            }
                                        )
                                    }
                                },
                            )
                        }
                    )
                }
            },
        )
    }
        .toString()

    fun decode(raw: String): LyricsDocument? = runCatching {
        val root = Json.parseToJsonElement(raw).jsonObject
        val meta = root.getValue("meta").jsonObject
        LyricsDocument(
            version = root.string("version") ?: "1.0",
            type = LyricsType.valueOf(root.string("type") ?: LyricsType.Plain.name),
            plainText = root.string("plain"),
            metadata =
                LyricsMetadata(
                    title = meta.string("title").orEmpty(),
                    artist = meta.string("artist").orEmpty(),
                    album = meta.string("album"),
                    durationMs = meta.long("duration"),
                    language = meta.string("language"),
                    instrumental = meta["instrumental"]?.jsonPrimitive?.booleanOrNull ?: false,
                ),
            lines =
                root.getValue("lines").jsonArray.map { element ->
                    val line = element.jsonObject
                    LyricLineEntry(
                        id = line.long("id") ?: 0L,
                        text = line.string("text").orEmpty(),
                        startMs = line.long("start"),
                        endMs = line.long("end"),
                        segments =
                            (line["segments"] as? JsonArray).orEmpty().map { segElement ->
                                val seg = segElement.jsonObject
                                LyricSegment(
                                    id = seg.long("id") ?: 0L,
                                    text = seg.string("text").orEmpty(),
                                    startMs = seg.long("start"),
                                    endMs = seg.long("end"),
                                )
                            },
                    )
                },
        )
    }
        .getOrNull()

    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonObject.long(key: String): Long? =
        (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.longOrNull
}
