/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.bobbyesp.metadator.core.common.AppInfo
import com.bobbyesp.metadator.core.designsystem.component.SectionHeader
import com.bobbyesp.metadator.core.designsystem.component.ShapedIcon
import com.bobbyesp.metadator.core.designsystem.component.input.NavigationItem
import com.bobbyesp.metadator.core.designsystem.component.input.SwitchItem
import com.bobbyesp.metadator.core.designsystem.component.readableWidth
import com.bobbyesp.metadator.core.designsystem.theme.GroupShapes
import com.bobbyesp.metadator.core.designsystem.theme.LogotypeStyle
import com.bobbyesp.metadator.core.designsystem.theme.MetadatorGlyph
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.model.UserSettings

private const val APP_NAME = "Metadator"
private const val SOURCE_URL = "https://github.com/BobbyESP/Metadator"
private const val ISSUES_URL = "https://github.com/BobbyESP/Metadator/issues"
private const val PLAY_URL = "https://play.google.com/store/apps/details?id=com.bobbyesp.metadator"

private class AboutLink(
    val title: Int,
    val description: Int,
    val icon: ImageVector,
    val url: String,
)

private fun aboutLinks(isPlayStoreBuild: Boolean): List<AboutLink> = buildList {
    add(
        AboutLink(
            R.string.source_code,
            R.string.source_code_description,
            Icons.Rounded.Code,
            SOURCE_URL,
        )
    )
    add(
        AboutLink(
            R.string.report_issue,
            R.string.report_issue_description,
            Icons.Rounded.BugReport,
            ISSUES_URL,
        )
    )
    if (isPlayStoreBuild) {
        add(AboutLink(R.string.rate, R.string.rate_description, Icons.Rounded.Star, PLAY_URL))
    }
}

internal fun LazyListScope.lookupSources(
    providers: List<ProviderInfo>,
    settings: UserSettings,
    onToggleProvider: (String) -> Unit,
) {
    item(key = "sources-header", contentType = "header") {
        SectionHeader(stringResource(R.string.lookup_sources), Modifier.readableWidth())
    }
    item(key = "sources-description", contentType = "description") {
        Text(
            stringResource(R.string.lookup_sources_description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier =
                Modifier.readableWidth()
                    .padding(
                        start = Spacing.small,
                        end = Spacing.small,
                        bottom = Spacing.medium,
                    ),
        )
    }
    item(key = "sources", contentType = "sources") {
        Column(
            Modifier.readableWidth(),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            providers.forEachIndexed { index, provider ->
                SwitchItem(
                    title = provider.name,
                    supportingText =
                        stringResource(
                            when (provider.id) {
                                UserSettings.PROVIDER_MUSICBRAINZ ->
                                    R.string.provider_musicbrainz_description

                                UserSettings.PROVIDER_DEEZER -> R.string.provider_deezer_description

                                else -> R.string.provider_other_description
                            }
                        ),
                    icon = Icons.Rounded.Public,
                    checked = provider.id in settings.enabledProviders,
                    onCheckedChange = { onToggleProvider(provider.id) },
                    shapes = GroupShapes.listItemShapes(index, providers.size),
                )
            }
        }
    }
}

internal fun LazyListScope.about(info: AppInfo, onOpenUrl: (String) -> Unit) {
    val links = aboutLinks(info.isPlayStoreBuild)
    item(key = "app", contentType = "app") {
        Column(
            modifier = Modifier.readableWidth().padding(vertical = Spacing.large),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.small),
        ) {
            ShapedIcon(
                icon = MetadatorGlyph,
                size = 120.dp,
                lobes = 12,
                modifier = Modifier.padding(bottom = Spacing.small),
            )
            Text(APP_NAME, style = LogotypeStyle)
            Text(
                stringResource(R.string.version, info.versionName),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    item(key = "links", contentType = "links") {
        Column(
            Modifier.readableWidth(),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            links.forEachIndexed { index, link ->
                NavigationItem(
                    title = stringResource(link.title),
                    supportingText = stringResource(link.description),
                    icon = link.icon,
                    onClick = { onOpenUrl(link.url) },
                    shapes = GroupShapes.listItemShapes(index, links.size),
                    showChevron = false,
                )
            }
        }
    }
    item(key = "credits-header", contentType = "header") {
        SectionHeader(stringResource(R.string.credits), Modifier.readableWidth())
    }
    item(key = "credits", contentType = "description") {
        Text(
            stringResource(R.string.credits_description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.readableWidth().padding(horizontal = Spacing.small),
        )
    }
    item(key = "made-by", contentType = "made-by") {
        Box(
            Modifier.readableWidth().fillMaxWidth().padding(Spacing.huge),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                stringResource(R.string.made_by),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}
