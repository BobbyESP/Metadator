/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.designsystem.component.surface

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.SheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import com.bobbyesp.metadator.core.designsystem.blur.LocalBackdropSource
import com.bobbyesp.metadator.core.designsystem.component.input.clearFocusOnTapOutside

/**
 * Material 3 modal bottom sheet that clears [LocalBackdropSource] for its content. Because a modal
 * sheet runs in a separate window, any [PopupMenu] opened inside it must fall back to Material's
 * standard container instead of sampling `MainActivity`'s backdrop behind the sheet.
 *
 * @param animateSize Grows and shrinks the sheet with the theme's motion when its content changes
 *   height. Leave it off when the content already animates its own size, such as an
 *   `AnimatedContent` with [sheetStepTransition], or the two animations fight.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MetadatorBottomSheet(
    onDismissRequest: () -> Unit,
    sheetState: SheetState,
    modifier: Modifier = Modifier,
    animateSize: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        modifier = modifier,
    ) {
        CompositionLocalProvider(LocalBackdropSource provides null) {
            val size =
                if (animateSize) {
                    Modifier.animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec())
                } else {
                    Modifier
                }
            Column(Modifier.fillMaxWidth().clearFocusOnTapOutside().then(size)) { content() }
        }
    }
}

/**
 * Horizontal quarter-width slide and fade transition for stepping forward or backward between pages
 * inside a bottom sheet.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
fun AnimatedContentTransitionScope<*>.sheetStepTransition(
    motion: MotionScheme,
    forward: Boolean,
    resize: Boolean = false,
): ContentTransform {
    val direction = if (forward) 1 else -1
    val transform =
        (slideInHorizontally(motion.defaultSpatialSpec()) { direction * it / 4 } +
            fadeIn(motion.defaultEffectsSpec())) togetherWith
            (slideOutHorizontally(motion.defaultSpatialSpec()) { -direction * it / 4 } +
                fadeOut(motion.fastEffectsSpec()))
    return if (resize) {
        transform using SizeTransform(clip = false) { _, _ -> motion.defaultSpatialSpec() }
    } else {
        transform
    }
}
