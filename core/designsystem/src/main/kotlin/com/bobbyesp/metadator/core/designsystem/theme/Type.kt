/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.designsystem.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.bobbyesp.metadator.core.designsystem.R

/**
 * Instrument Sans, the brand's typeface. Its two variable files hold every weight from 400 to 700,
 * upright and italic; each weight here picks its point on the weight axis, so nothing is
 * synthesized.
 */
val InstrumentSans: FontFamily =
    FontFamily(
        listOf(400, 500, 600, 700).flatMap { weight ->
            listOf(
                Font(
                    R.font.instrument_sans,
                    weight = FontWeight(weight),
                    style = FontStyle.Normal,
                    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
                ),
                Font(
                    R.font.instrument_sans_italic,
                    weight = FontWeight(weight),
                    style = FontStyle.Italic,
                    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
                ),
            )
        }
    )

/**
 * Wordmark text style matching the "Metadator" logo (semibold italic, slightly tightened tracking).
 * Use only for branding, never for running text.
 */
val LogotypeStyle: TextStyle =
    TextStyle(
        fontFamily = InstrumentSans,
        fontWeight = FontWeight.SemiBold,
        fontStyle = FontStyle.Italic,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        letterSpacing = (-0.02).em,
    )

/**
 * M3 typography scale in Instrument Sans. Because regular headlines look flat in this typeface,
 * hierarchy relies on weight: display roles are bold italic, the two largest headlines are semibold
 * italic, titles are semibold, and emphasized roles step one weight heavier than their base roles.
 *
 * Italics are reserved for large display and headline titles to carry the brand voice; all body
 * copy, song metadata, lyrics, fields, and emphasized roles remain upright for legibility.
 */
internal val MetadatorTypography: Typography =
    Typography().run {
        copy(
            displayLarge = displayLarge.brand(FontWeight.Bold, italic = true),
            displayMedium = displayMedium.brand(FontWeight.Bold, italic = true),
            displaySmall = displaySmall.brand(FontWeight.Bold, italic = true),
            headlineLarge = headlineLarge.brand(FontWeight.SemiBold, italic = true),
            headlineMedium = headlineMedium.brand(FontWeight.SemiBold, italic = true),
            headlineSmall = headlineSmall.brand(FontWeight.SemiBold),
            titleLarge = titleLarge.brand(FontWeight.SemiBold),
            titleMedium = titleMedium.brand(FontWeight.SemiBold),
            titleSmall = titleSmall.brand(),
            bodyLarge = bodyLarge.brand().copy(letterSpacing = 0.sp),
            bodyMedium = bodyMedium.brand().copy(letterSpacing = 0.sp),
            bodySmall = bodySmall.brand(),
            labelLarge = labelLarge.brand(),
            labelMedium = labelMedium.brand(),
            labelSmall = labelSmall.brand(),
            displayLargeEmphasized = displayLargeEmphasized.brand(FontWeight.Bold, italic = true),
            displayMediumEmphasized = displayMediumEmphasized.brand(FontWeight.Bold, italic = true),
            displaySmallEmphasized = displaySmallEmphasized.brand(FontWeight.Bold, italic = true),
            headlineLargeEmphasized = headlineLargeEmphasized.brand(FontWeight.Bold),
            headlineMediumEmphasized = headlineMediumEmphasized.brand(FontWeight.Bold),
            headlineSmallEmphasized = headlineSmallEmphasized.brand(FontWeight.Bold),
            titleLargeEmphasized = titleLargeEmphasized.brand(FontWeight.Bold),
            titleMediumEmphasized = titleMediumEmphasized.brand(FontWeight.Bold),
            titleSmallEmphasized = titleSmallEmphasized.brand(FontWeight.Bold),
            bodyLargeEmphasized = bodyLargeEmphasized.brand(FontWeight.SemiBold),
            bodyMediumEmphasized = bodyMediumEmphasized.brand(FontWeight.SemiBold),
            bodySmallEmphasized = bodySmallEmphasized.brand(FontWeight.SemiBold),
            labelLargeEmphasized = labelLargeEmphasized.brand(FontWeight.SemiBold),
            labelMediumEmphasized = labelMediumEmphasized.brand(FontWeight.SemiBold),
            labelSmallEmphasized = labelSmallEmphasized.brand(FontWeight.SemiBold),
        )
    }

private fun TextStyle.brand(weight: FontWeight? = null, italic: Boolean = false): TextStyle =
    copy(
        fontFamily = InstrumentSans,
        fontWeight = weight ?: fontWeight,
        fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
    )

/**
 * Returns a copy scaled proportionally to [fontSize], adjusting sp line height and letter spacing
 * by the same ratio. Useful when animating text size across shared bounds where two distinct type
 * scale roles would mismatch in weight, line height, or tracking.
 */
fun TextStyle.resizedTo(fontSize: TextUnit): TextStyle {
    val scale = fontSize.value / this.fontSize.value
    return copy(
        fontSize = fontSize,
        // Lengths in em scale with fontSize automatically.
        lineHeight = if (lineHeight.isSp) lineHeight * scale else lineHeight,
        letterSpacing = if (letterSpacing.isSp) letterSpacing * scale else letterSpacing,
    )
}
