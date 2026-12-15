/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.batch.tools

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FindReplace
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.TextFormat
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.bobbyesp.metadator.core.designsystem.component.input.GroupedItemDefaults
import com.bobbyesp.metadator.core.designsystem.component.input.RadioItem
import com.bobbyesp.metadator.core.designsystem.component.input.SwitchItem
import com.bobbyesp.metadator.core.designsystem.component.surface.MetadatorBottomSheet
import com.bobbyesp.metadator.core.designsystem.component.surface.sheetStepTransition
import com.bobbyesp.metadator.core.designsystem.theme.GroupShapes
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.domain.batch.FieldTransform
import com.bobbyesp.metadator.core.domain.batch.NumberingOrder
import com.bobbyesp.metadator.core.domain.batch.TextCase
import com.bobbyesp.metadator.core.ui.component.fieldLabel
import com.bobbyesp.metadator.feature.batch.R
import com.bobbyesp.metadator.feature.batch.edit.ToolFields
import com.bobbyesp.metadator.feature.batch.state.BatchIntent
import com.bobbyesp.metadator.feature.batch.state.BatchState
import com.bobbyesp.metadator.feature.batch.state.BatchTools
import com.bobbyesp.metadator.tags.api.model.TagField

internal enum class BatchTool(
    @StringRes val title: Int,
    @StringRes val description: Int,
    val icon: ImageVector,
) {
    Numbering(
        R.string.batch_numbering,
        R.string.batch_numbering_tool_description,
        Icons.Rounded.FormatListNumbered,
    ),
    Pattern(
        R.string.batch_pattern,
        R.string.batch_pattern_tool_description,
        Icons.Rounded.TextFields,
    ),
    FindReplace(
        R.string.batch_find_replace,
        R.string.batch_find_replace_description,
        Icons.Rounded.FindReplace,
    ),
    ChangeCase(
        R.string.batch_change_case,
        R.string.batch_change_case_description,
        Icons.Rounded.TextFormat,
    ),
    CopyField(
        R.string.batch_copy_field,
        R.string.batch_copy_field_description,
        Icons.Rounded.ContentCopy,
    ),
    CleanUp(
        R.string.batch_clean_up,
        R.string.batch_clean_up_description,
        Icons.Rounded.CleaningServices,
    );

    fun isOn(tools: BatchTools): Boolean =
        when (this) {
            Numbering -> tools.numbering != null || tools.disc != null
            Pattern -> tools.fileNamePattern != null
            FindReplace -> tools.findReplace?.isValid == true
            ChangeCase -> tools.changeCase?.isValid == true
            CopyField -> tools.copyField?.isValid == true
            CleanUp -> tools.cleanUp?.isValid == true
        }

    @Composable
    fun summary(tools: BatchTools, count: Int): String =
        when (this) {
            Numbering ->
                listOfNotNull(
                        tools.numbering?.let {
                            stringResource(
                                R.string.batch_numbering_summary,
                                it.startAt,
                                it.startAt + count - 1,
                            )
                        },
                        tools.disc?.let {
                            stringResource(R.string.batch_disc_summary, it.number)
                        },
                    )
                    .joinToString(" · ")

            Pattern -> tools.pattern
            FindReplace -> tools.findReplace?.let { "“${it.find}” → “${it.replace}”" }.orEmpty()
            ChangeCase -> tools.changeCase?.let { stringResource(it.case.label) }.orEmpty()
            CopyField ->
                tools.copyField?.let { "${fieldLabel(it.from)} → ${fieldLabel(it.to)}" }.orEmpty()
            CleanUp -> tools.cleanUp?.keys?.map { fieldLabel(it) }?.joinToString().orEmpty()
        }
}

private val TextCase.label: Int
    get() =
        when (this) {
            TextCase.Title -> R.string.batch_case_title
            TextCase.Sentence -> R.string.batch_case_sentence
            TextCase.Upper -> R.string.batch_case_upper
            TextCase.Lower -> R.string.batch_case_lower
        }

internal val NumberingOrder.label: Int
    get() =
        when (this) {
            NumberingOrder.Current -> R.string.batch_order_current
            NumberingOrder.FileName -> R.string.batch_order_file_name
            NumberingOrder.TrackNumber -> R.string.batch_order_track
            NumberingOrder.Title -> R.string.batch_order_title
        }

internal val ToolKeys: List<String> = ToolFields.map { it.key }

/**
 * Pages displayed inside the tool bottom sheet, switching between main settings and sub-pickers.
 */
internal enum class ToolPage {
    Settings,
    Order,
    Fields,
    CopyFrom,
    CopyTo,
}

/**
 * Bottom sheet for configuring a batch tool with live updates and a preview of the first songs.
 * Multi-option pickers slide in as secondary pages within the same sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ToolSheet(
    tool: BatchTool,
    state: BatchState,
    onIntent: (BatchIntent) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState =
        rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
    val set: (BatchTools) -> Unit = { onIntent(BatchIntent.SetTools(it)) }
    var page by rememberSaveable(tool) { mutableStateOf(ToolPage.Settings) }
    val motion = MaterialTheme.motionScheme
    MetadatorBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        NavigationBackHandler(
            state = rememberNavigationEventState(currentInfo = NavigationEventInfo.None),
            isBackEnabled = page != ToolPage.Settings,
            onBackCompleted = { page = ToolPage.Settings },
        )
        AnimatedContent(
            targetState = page,
            transitionSpec = {
                sheetStepTransition(
                    motion,
                    forward = targetState != ToolPage.Settings,
                    resize = true,
                )
            },
            label = "ToolPage",
        ) { shown ->
            Column(
                Modifier.fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Spacing.screen)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(Spacing.medium),
            ) {
                if (shown == ToolPage.Settings) {
                    ToolSettings(tool, state, set, onOpen = { page = it }, onDone = onDismiss)
                } else {
                    ToolPicker(
                        shown,
                        tool,
                        state.tools,
                        set,
                        onBack = { page = ToolPage.Settings },
                    )
                }
            }
        }
    }
}

@Composable
private fun ToolSettings(
    tool: BatchTool,
    state: BatchState,
    set: (BatchTools) -> Unit,
    onOpen: (ToolPage) -> Unit,
    onDone: () -> Unit,
) {
    val tools = state.tools
    Text(stringResource(tool.title), style = MaterialTheme.typography.headlineSmall)
    // Group conditional Revealed blocks in an unspaced Column so their top padding animates with
    // shrinkVertically instead of snapping away when Arrangement.spacedBy drops the finished child.
    Column {
        when (tool) {
            BatchTool.Numbering -> NumberingTool(tools, state.targets.size, set, onOpen)
            BatchTool.Pattern -> PatternTool(tools, set)
            BatchTool.FindReplace ->
                TransformTool(
                    current = tools.findReplace,
                    default = { FieldTransform.FindReplace(setOf(TagField.Title.key), "", "") },
                    onChange = { set(tools.copy(findReplace = it)) },
                ) { draft, update ->
                    FindReplaceSettings(draft, update, onOpen)
                }

            BatchTool.ChangeCase ->
                TransformTool(
                    current = tools.changeCase,
                    default = {
                        FieldTransform.ChangeCase(setOf(TagField.Title.key), TextCase.Title)
                    },
                    onChange = { set(tools.copy(changeCase = it)) },
                ) { draft, update ->
                    FieldsSelector(draft.keys, onOpen, GroupShapes.listItemShapes(0, 1))
                    Group {
                        TextCase.entries.forEachIndexed { index, case ->
                            RadioItem(
                                title = stringResource(case.label),
                                supportingText = case.apply(CaseSample),
                                selected = draft.case == case,
                                onClick = { update(draft.copy(case = case)) },
                                shapes = GroupShapes.listItemShapes(index, TextCase.entries.size),
                                colors = GroupedItemDefaults.sheetColors(),
                            )
                        }
                    }
                }

            BatchTool.CopyField ->
                TransformTool(
                    current = tools.copyField,
                    default = {
                        FieldTransform.CopyField(TagField.Artist.key, TagField.AlbumArtist.key)
                    },
                    onChange = { set(tools.copy(copyField = it)) },
                ) { draft, update ->
                    FromTo(
                        from = draft.from,
                        to = draft.to,
                        onFrom = { onOpen(ToolPage.CopyFrom) },
                        onTo = { onOpen(ToolPage.CopyTo) },
                        onSwap = { update(draft.copy(from = draft.to, to = draft.from)) },
                    )
                    SwitchItem(
                        title = stringResource(R.string.batch_copy_only_empty),
                        supportingText = null,
                        icon = Icons.Rounded.ContentCopy,
                        checked = draft.onlyIfEmpty,
                        onCheckedChange = { update(draft.copy(onlyIfEmpty = it)) },
                        colors = GroupedItemDefaults.sheetColors(),
                    )
                }

            BatchTool.CleanUp ->
                TransformTool(
                    current = tools.cleanUp,
                    default = { FieldTransform.CleanUp(ToolKeys.toSet()) },
                    onChange = { set(tools.copy(cleanUp = it)) },
                ) { draft, _ ->
                    FieldsSelector(draft.keys, onOpen, GroupShapes.listItemShapes(0, 1))
                }
        }
        Revealed(tool.isOn(tools)) { ToolPreview(state) }
    }
    Button(
        onClick = onDone,
        shapes = ButtonDefaults.shapes(),
        modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.large),
    ) {
        Text(stringResource(R.string.batch_tool_done))
    }
}

/** Sample phrase formatted with each [TextCase] option in the picker. */
private const val CaseSample = "back in black"

/** Expands and collapses conditional settings beneath a toggle switch without spacing jumps. */
@Composable
internal fun Revealed(visible: Boolean, content: @Composable ColumnScope.() -> Unit) {
    val motion = MaterialTheme.motionScheme
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.defaultEffectsSpec()),
        exit = shrinkVertically(motion.fastSpatialSpec()) + fadeOut(motion.fastEffectsSpec()),
    ) {
        Column(
            modifier = Modifier.padding(top = Spacing.medium),
            verticalArrangement = Arrangement.spacedBy(Spacing.medium),
            content = content,
        )
    }
}

/** Stacks related rows with the design system's segmented gap. */
@Composable
internal fun Group(content: @Composable ColumnScope.() -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        content = content,
    )
}

/**
 * Remembers the last non-null value so collapsing settings stay populated during exit animations.
 */
@Composable
internal fun <T : Any> rememberKept(value: T?, default: () -> T): T {
    val kept = remember { mutableStateOf(value ?: default()) }
    SideEffect { if (value != null) kept.value = value }
    return value ?: kept.value
}
