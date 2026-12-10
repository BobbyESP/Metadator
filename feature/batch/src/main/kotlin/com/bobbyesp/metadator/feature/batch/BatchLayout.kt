/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.batch

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.designsystem.theme.Spacing

/**
 * Column layout for batch screens, switching between a single column and a side-by-side split based
 * on the available container width rather than window metrics.
 */
@Immutable
internal data class BatchLayout(val sideWidth: Dp?, val bottom: Dp) {
    val isTwoColumn: Boolean
        get() = sideWidth != null

    companion object {
        /**
         * Minimum width for a two-column layout, matching the editor so form fields stay readable.
         */
        private val TwoColumnWidth = 760.dp

        fun of(width: Dp, bottom: Dp): BatchLayout =
            BatchLayout(
                sideWidth =
                    if (width >= TwoColumnWidth) (width * 0.4f).coerceIn(340.dp, 440.dp) else null,
                bottom = bottom,
            )
    }
}

/**
 * Arranges [lead], [main], and [trail] into one or two scrollable columns. In two-column mode
 * [lead] and [trail] share the side column beside [main]; in one column [main] sits between them so
 * primary edits appear before secondary controls.
 */
@Composable
internal fun BatchColumns(
    layout: BatchLayout,
    lead: LazyListScope.() -> Unit,
    main: LazyListScope.() -> Unit,
    trail: LazyListScope.() -> Unit = {},
) {
    val sideWidth = layout.sideWidth
    if (sideWidth == null) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding =
                PaddingValues(start = Spacing.screen, end = Spacing.screen, bottom = layout.bottom),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            lead()
            main()
            trail()
        }
        return
    }
    // Center the pair of columns on very wide screens so they do not drift apart.
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Row(
            Modifier.fillMaxHeight()
                .widthIn(
                    max =
                        sideWidth +
                            Spacing.extraLarge +
                            Spacing.contentMaxWidth +
                            Spacing.screen * 2
                )
        ) {
            LazyColumn(
                modifier = Modifier.width(sideWidth).fillMaxHeight(),
                contentPadding = PaddingValues(start = Spacing.screen, bottom = layout.bottom),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                lead()
                trail()
            }
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                contentPadding =
                    PaddingValues(
                        start = Spacing.extraLarge,
                        end = Spacing.screen,
                        bottom = layout.bottom,
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
                content = main,
            )
        }
    }
}

/**
 * Height threshold below which batch screens use a single-row app bar, such as landscape phones.
 */
internal val ShortHeight = 480.dp

/** Top app bar for batch screens, switching to a compact single row on short viewports. */
@Composable
internal fun BatchAppBar(
    title: String,
    subtitle: String?,
    compact: Boolean,
    scrollBehavior: TopAppBarScrollBehavior,
    navigationIcon: @Composable () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
) {
    if (compact) {
        TopAppBar(
            title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            subtitle = { subtitle?.let { Text(it, maxLines = 1) } },
            navigationIcon = navigationIcon,
            actions = actions,
            scrollBehavior = scrollBehavior,
        )
    } else {
        LargeFlexibleTopAppBar(
            title = { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            subtitle = subtitle?.let { { Text(it) } },
            navigationIcon = navigationIcon,
            actions = actions,
            scrollBehavior = scrollBehavior,
        )
    }
}
