/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.batch

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.bobbyesp.metadator.core.designsystem.blur.LocalBackdropSource
import com.bobbyesp.metadator.core.designsystem.component.GroupedItemDefaults
import com.bobbyesp.metadator.core.designsystem.component.readableWidth
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.model.WriteCacheRecommendation
import com.bobbyesp.metadator.core.model.WriteMode
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.core.ui.component.WriteCacheLimitCard
import com.bobbyesp.metadator.core.ui.component.WriteModeChoices

/**
 * First-time batch edit guide explaining why [WriteMode.Safe] and [WriteMode.Fast] exist and
 * letting the user pick their preferred mode and safety cache limit before saving.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BatchWriteModeGuideSheet(
    initialMode: WriteMode,
    initialCacheLimitMb: Int,
    recommendation: WriteCacheRecommendation,
    onConfirm: (WriteMode, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState =
        rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
    var selectedMode by rememberSaveable { mutableStateOf(initialMode) }
    var cacheLimitMb by rememberSaveable {
        mutableIntStateOf(initialCacheLimitMb.coerceIn(recommendation.minMb, recommendation.maxMb))
    }
    val motion = MaterialTheme.motionScheme

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        CompositionLocalProvider(LocalBackdropSource provides null) {
            Column(
                modifier =
                    Modifier.readableWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = Spacing.screen)
                        .padding(bottom = Spacing.large)
                        .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(Spacing.medium),
            ) {
                Text(
                    stringResource(CoreUiR.string.batch_write_mode_guide_title),
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                )
                Text(
                    stringResource(CoreUiR.string.batch_write_mode_guide_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Column {
                    WriteModeChoices(
                        mode = selectedMode,
                        onSelect = { selectedMode = it },
                        colors = GroupedItemDefaults.sheetColors(),
                    )
                    AnimatedVisibility(
                        visible = selectedMode == WriteMode.Safe,
                        enter =
                            expandVertically(motion.defaultSpatialSpec()) +
                                fadeIn(motion.defaultEffectsSpec()),
                        exit =
                            shrinkVertically(motion.fastSpatialSpec()) +
                                fadeOut(motion.fastEffectsSpec()),
                    ) {
                        WriteCacheLimitCard(
                            limitMb = cacheLimitMb,
                            recommendation = recommendation,
                            onLimitChange = { cacheLimitMb = it },
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.padding(top = Spacing.medium),
                        )
                    }
                }
                Button(
                    onClick = { onConfirm(selectedMode, cacheLimitMb) },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth().padding(top = Spacing.small),
                ) {
                    Text(stringResource(CoreUiR.string.batch_write_mode_guide_continue))
                }
            }
        }
    }
}
