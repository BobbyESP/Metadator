/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import com.bobbyesp.metadator.core.designsystem.component.readableWidth
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.ui.snackbar.bottomControl

/**
 * The player and the controls under it, docked at the bottom above the navigation bar. It reports
 * its full height, margins included, so the content behind can keep its last item clear of it.
 */
@Composable
internal fun BottomDock(
    onHeightChange: (Dp) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val density = LocalDensity.current
    Column(
        modifier =
            modifier
                .readableWidth()
                .onSizeChanged { onHeightChange(with(density) { it.height.toDp() }) }
                .navigationBarsPadding()
                .padding(
                    start = Spacing.screen,
                    end = Spacing.screen,
                    top = Spacing.small,
                    bottom = Spacing.large,
                )
                .bottomControl(),
        verticalArrangement = Arrangement.spacedBy(Spacing.small),
        horizontalAlignment = Alignment.CenterHorizontally,
        content = content,
    )
}
