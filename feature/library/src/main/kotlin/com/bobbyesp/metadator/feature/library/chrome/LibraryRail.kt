/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.library.chrome

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.bobbyesp.metadator.core.designsystem.component.MetadatorTooltip
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.feature.library.LibraryTab
import com.bobbyesp.metadator.feature.library.R
import com.bobbyesp.metadator.feature.library.list.icon
import com.bobbyesp.metadator.feature.library.list.label

/**
 * Side navigation rail shown in [com.bobbyesp.metadator.feature.library.LibraryScreen] when the
 * pane is wide enough (`>= 600.dp`), promoting tabs, single-file opening, and Settings to a
 * persistent rail while keeping phones on inline top tabs.
 */
@Composable
internal fun LibraryRail(
    selectedTab: LibraryTab,
    tabsEnabled: Boolean,
    onSelectTab: (LibraryTab) -> Unit,
    onOpenFile: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    NavigationRail(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        windowInsets =
            WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start),
        header = {
            val openLabel = stringResource(R.string.open_file)
            MetadatorTooltip(label = openLabel) {
                SmallFloatingActionButton(
                    onClick = onOpenFile,
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    elevation = FloatingActionButtonDefaults.bottomAppBarFabElevation(),
                    modifier = Modifier.padding(top = Spacing.small),
                ) {
                    Icon(Icons.Rounded.AudioFile, contentDescription = openLabel)
                }
            }
        },
    ) {
        Spacer(Modifier.weight(0.5f))
        LibraryTab.entries.forEach { tab ->
            val label = stringResource(tab.label)
            NavigationRailItem(
                selected = tab == selectedTab,
                onClick = { onSelectTab(tab) },
                enabled = tabsEnabled,
                icon = { Icon(tab.icon, contentDescription = null) },
                label = { Text(label) },
                alwaysShowLabel = true,
            )
        }
        Spacer(Modifier.weight(1f))
        val settingsLabel = stringResource(CoreUiR.string.settings)
        NavigationRailItem(
            selected = false,
            onClick = onOpenSettings,
            icon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
            label = { Text(settingsLabel) },
            alwaysShowLabel = true,
        )
    }
}
