/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.domain.batch

import com.bobbyesp.metadator.tags.api.model.TagMap
import java.util.Locale

/**
 * A change computed from each file's own values, such as a find and replace. It works on every
 * value of a multi-value field separately, so lists stay lists.
 */
sealed interface FieldTransform {
    /** The keys it writes. */
    val keys: Set<String>

    val isValid: Boolean

    /** [tags] with the transform applied. */
    fun apply(tags: TagMap): TagMap

    data class FindReplace(
        override val keys: Set<String>,
        val find: String,
        val replace: String,
        val regex: Boolean = false,
        val matchCase: Boolean = false,
    ) : FieldTransform {
        private val compiled: Regex? by lazy {
            if (!regex || find.isEmpty()) return@lazy null
            val options = if (matchCase) emptySet() else setOf(RegexOption.IGNORE_CASE)
            runCatching { Regex(find, options) }.getOrNull()
        }

        override val isValid: Boolean
            get() = keys.isNotEmpty() && find.isNotEmpty() && (!regex || compiled != null)

        override fun apply(tags: TagMap): TagMap =
            if (!isValid) tags
            else
                tags.mapValues(keys) { value ->
                    val pattern = compiled
                    if (pattern == null) value.replace(find, replace, ignoreCase = !matchCase)
                    // Leave the value unchanged if the replacement references a missing capture
                    // group rather than failing the batch.
                    else runCatching { pattern.replace(value, replace) }.getOrDefault(value)
                }
    }

    data class ChangeCase(override val keys: Set<String>, val case: TextCase) : FieldTransform {
        override val isValid: Boolean
            get() = keys.isNotEmpty()

        override fun apply(tags: TagMap): TagMap = tags.mapValues(keys) { case.apply(it) }
    }

    /** Copies [from] into [to], or only into files where [to] is empty. */
    data class CopyField(val from: String, val to: String, val onlyIfEmpty: Boolean = true) :
        FieldTransform {
        override val keys: Set<String>
            get() = setOf(to)

        override val isValid: Boolean
            get() = from.isNotBlank() && to.isNotBlank() && !from.equals(to, ignoreCase = true)

        override fun apply(tags: TagMap): TagMap {
            val source = tags[from]
            if (!isValid || source.isEmpty() || (onlyIfEmpty && to in tags)) return tags
            return tags.with(to, source)
        }
    }

    /** Trims each value and collapses runs of spaces inside it. */
    data class CleanUp(override val keys: Set<String>) : FieldTransform {
        override val isValid: Boolean
            get() = keys.isNotEmpty()

        override fun apply(tags: TagMap): TagMap =
            tags.mapValues(keys) { it.trim().replace(SPACES, " ") }

        private companion object {
            val SPACES = Regex("[ \\t]{2,}")
        }
    }
}

enum class TextCase {
    Title,
    Sentence,
    Upper,
    Lower;

    fun apply(text: String): String =
        when (this) {
            Upper -> text.uppercase(Locale.ROOT)
            Lower -> text.lowercase(Locale.ROOT)
            Title -> words(text, capitalizeAll = true)
            Sentence -> words(text, capitalizeAll = false)
        }

    private fun words(text: String, capitalizeAll: Boolean): String {
        val result = StringBuilder(text.length)
        var wordStart = true
        var first = true
        // Skip acronym preservation for all-caps strings because real acronyms cannot be told
        // apart.
        val keepCapitals = text.any { it.isLowerCase() }
        WORD.findAll(text).forEach { match ->
            val word = match.value
            when {
                word.isBlank() || !word.first().isLetterOrDigit() -> {
                    result.append(word)
                    if (word.any { it in SENTENCE_BREAKS }) wordStart = true
                }
                // Preserve uppercase words like "AC/DC", "USA", or "II" as acronyms.
                keepCapitals &&
                    word.length > 1 &&
                    word.none { it.isLowerCase() } &&
                    word.any { it.isLetter() } -> {
                    result.append(word)
                    first = false
                    wordStart = false
                }
                else -> {
                    val upper = capitalizeAll || first || wordStart
                    val lower = word.lowercase(Locale.ROOT)
                    result.append(
                        if (upper) lower.replaceFirstChar { it.titlecase(Locale.ROOT) } else lower
                    )
                    first = false
                    wordStart = false
                }
            }
        }
        return result.toString()
    }

    private companion object {
        /** Runs of letters, digits and apostrophes, or of anything else. */
        val WORD = Regex("[\\p{L}\\p{N}'’]+|[^\\p{L}\\p{N}'’]+")
        val SENTENCE_BREAKS = setOf('.', '!', '?', '(', '[', '"', '“', '-', '/', ':')
    }
}

private fun TagMap.mapValues(keys: Set<String>, transform: (String) -> String): TagMap =
    keys.fold(this) { tags, key ->
        val values = tags[key]
        if (values.isEmpty()) tags
        else {
            val next = values.map(transform)
            if (next == values) tags else tags.with(key, next)
        }
    }
