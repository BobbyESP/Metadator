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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * Serializes [BatchTools] to JSON for [androidx.lifecycle.SavedStateHandle] across process death.
 * Hand-written so domain types stay free of serialization annotations and any unreadable tool entry
 * is dropped individually without failing the rest.
 */
internal object BatchToolsCodec {
    fun encode(tools: BatchTools): String = buildJsonObject {
        put("usePattern", tools.usePattern)
        put("pattern", tools.pattern)
        tools.numbering?.let {
            put(
                "numbering",
                buildJsonObject {
                    put("startAt", it.startAt)
                    put("writeTotal", it.writeTotal)
                    put("order", it.order.name)
                },
            )
        }
        tools.disc?.let {
            put(
                "disc",
                buildJsonObject {
                    put("number", it.number)
                    put("total", it.total)
                },
            )
        }
        tools.cleanUp?.let { put("cleanUp", buildJsonObject { keys(it.keys) }) }
        tools.findReplace?.let {
            put(
                "findReplace",
                buildJsonObject {
                    keys(it.keys)
                    put("find", it.find)
                    put("replace", it.replace)
                    put("regex", it.regex)
                    put("matchCase", it.matchCase)
                },
            )
        }
        tools.copyField?.let {
            put(
                "copyField",
                buildJsonObject {
                    put("from", it.from)
                    put("to", it.to)
                    put("onlyIfEmpty", it.onlyIfEmpty)
                },
            )
        }
        tools.changeCase?.let {
            put(
                "changeCase",
                buildJsonObject {
                    keys(it.keys)
                    put("case", it.case.name)
                },
            )
        }
    }
        .toString()

    fun decode(text: String): BatchTools? {
        val root =
            runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return null
        val defaults = BatchTools()
        return BatchTools(
            usePattern = root.read { it["usePattern"]!!.jsonPrimitive.boolean } ?: false,
            pattern = root.read { it["pattern"]!!.jsonPrimitive.content } ?: defaults.pattern,
            numbering =
                root.child("numbering")?.read {
                    TrackNumbering(
                        startAt = it["startAt"]!!.jsonPrimitive.int,
                        writeTotal = it["writeTotal"]!!.jsonPrimitive.boolean,
                        order = NumberingOrder.valueOf(it["order"]!!.jsonPrimitive.content),
                    )
                },
            disc =
                root.child("disc")?.read {
                    Position(
                        it["number"]!!.jsonPrimitive.content,
                        it["total"]!!.jsonPrimitive.content,
                    )
                },
            cleanUp = root.child("cleanUp")?.read { FieldTransform.CleanUp(it.keys()) },
            findReplace =
                root.child("findReplace")?.read {
                    FieldTransform.FindReplace(
                        keys = it.keys(),
                        find = it["find"]!!.jsonPrimitive.content,
                        replace = it["replace"]!!.jsonPrimitive.content,
                        regex = it["regex"]!!.jsonPrimitive.boolean,
                        matchCase = it["matchCase"]!!.jsonPrimitive.boolean,
                    )
                },
            copyField =
                root.child("copyField")?.read {
                    FieldTransform.CopyField(
                        from = it["from"]!!.jsonPrimitive.content,
                        to = it["to"]!!.jsonPrimitive.content,
                        onlyIfEmpty = it["onlyIfEmpty"]!!.jsonPrimitive.boolean,
                    )
                },
            changeCase =
                root.child("changeCase")?.read {
                    FieldTransform.ChangeCase(
                        it.keys(),
                        TextCase.valueOf(it["case"]!!.jsonPrimitive.content),
                    )
                },
        )
    }

    private fun kotlinx.serialization.json.JsonObjectBuilder.keys(keys: Set<String>) {
        put("keys", buildJsonArray { keys.sorted().forEach { add(JsonPrimitive(it)) } })
    }

    private fun JsonObject.keys(): Set<String> =
        (this["keys"] as JsonArray).jsonArray.mapTo(mutableSetOf()) { it.jsonPrimitive.content }

    private fun JsonObject.child(name: String): JsonObject? = this[name] as? JsonObject

    /** Runs [block] and returns null if a field is missing or has an incompatible JSON shape. */
    private fun <T> JsonObject.read(block: (JsonObject) -> T): T? = runCatching {
        block(this)
    }
        .getOrNull()
}
