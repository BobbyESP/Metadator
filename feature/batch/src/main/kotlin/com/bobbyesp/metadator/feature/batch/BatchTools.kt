/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.batch

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ListAlt
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FindReplace
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.Numbers
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.TextFormat
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.bobbyesp.metadator.core.designsystem.blur.LocalBackdropSource
import com.bobbyesp.metadator.core.designsystem.component.CheckItem
import com.bobbyesp.metadator.core.designsystem.component.GroupedItemDefaults
import com.bobbyesp.metadator.core.designsystem.component.PopupMenu
import com.bobbyesp.metadator.core.designsystem.component.PopupMenuGroup
import com.bobbyesp.metadator.core.designsystem.component.RadioItem
import com.bobbyesp.metadator.core.designsystem.component.SectionHeader
import com.bobbyesp.metadator.core.designsystem.component.SelectorItem
import com.bobbyesp.metadator.core.designsystem.component.SwitchItem
import com.bobbyesp.metadator.core.designsystem.component.TonalFieldDefaults
import com.bobbyesp.metadator.core.designsystem.component.TonalTextField
import com.bobbyesp.metadator.core.designsystem.theme.GroupShapes
import com.bobbyesp.metadator.core.designsystem.theme.Spacing
import com.bobbyesp.metadator.core.domain.batch.FieldTransform
import com.bobbyesp.metadator.core.domain.batch.FileNamePattern
import com.bobbyesp.metadator.core.domain.batch.NumberingOrder
import com.bobbyesp.metadator.core.domain.batch.TextCase
import com.bobbyesp.metadator.core.domain.batch.TrackNumbering
import com.bobbyesp.metadator.core.domain.batch.preview
import com.bobbyesp.metadator.core.domain.editor.Position
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.core.ui.component.fieldLabel
import com.bobbyesp.metadator.tags.api.TagField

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

private val NumberingOrder.label: Int
    get() =
        when (this) {
            NumberingOrder.Current -> R.string.batch_order_current
            NumberingOrder.FileName -> R.string.batch_order_file_name
            NumberingOrder.TrackNumber -> R.string.batch_order_track
            NumberingOrder.Title -> R.string.batch_order_title
        }

private val ToolKeys: List<String> = BatchViewModel.ToolFields.map { it.key }

/**
 * Pages displayed inside the tool bottom sheet, switching between main settings and sub-pickers.
 */
private enum class ToolPage {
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
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        // Clear the shell backdrop because this sheet runs in its own window; menus opened inside
        // it must fall back to Material's container instead of sampling MainActivity behind it.
        CompositionLocalProvider(LocalBackdropSource provides null) {
            NavigationBackHandler(
                state = rememberNavigationEventState(currentInfo = NavigationEventInfo.None),
                isBackEnabled = page != ToolPage.Settings,
                onBackCompleted = { page = ToolPage.Settings },
            )
            AnimatedContent(
                targetState = page,
                transitionSpec = {
                    val direction = if (targetState == ToolPage.Settings) -1 else 1
                    (slideInHorizontally(motion.defaultSpatialSpec()) { direction * it / 4 } +
                        fadeIn(motion.defaultEffectsSpec())) togetherWith
                        (slideOutHorizontally(motion.defaultSpatialSpec()) { -direction * it / 4 } +
                            fadeOut(motion.fastEffectsSpec())) using
                        SizeTransform(clip = false) { _, _ -> motion.defaultSpatialSpec() }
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
private fun Revealed(visible: Boolean, content: @Composable ColumnScope.() -> Unit) {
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
private fun Group(content: @Composable ColumnScope.() -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        content = content,
    )
}

/**
 * Remembers the last non-null value so collapsing settings stay populated during exit animations.
 */
@Composable
private fun <T : Any> rememberKept(value: T?, default: () -> T): T {
    val kept = remember { mutableStateOf(value ?: default()) }
    SideEffect { if (value != null) kept.value = value }
    return value ?: kept.value
}

/**
 * Toggle and collapsible settings for a field transform, preserving the last configuration while
 * turned off so re-enabling restores it.
 */
@Composable
private fun <T : FieldTransform> TransformTool(
    current: T?,
    default: () -> T,
    onChange: (T?) -> Unit,
    settings: @Composable ColumnScope.(draft: T, update: (T) -> Unit) -> Unit,
) {
    val draft = rememberKept(current, default)
    SwitchItem(
        title = stringResource(R.string.batch_tool_use),
        supportingText = null,
        icon = Icons.Rounded.Tune,
        checked = current != null,
        onCheckedChange = { onChange(if (it) draft else null) },
        colors = GroupedItemDefaults.sheetColors(),
    )
    Revealed(current != null) { settings(draft) { onChange(it) } }
}

@Composable
private fun NumberingTool(
    tools: BatchTools,
    count: Int,
    set: (BatchTools) -> Unit,
    onOpen: (ToolPage) -> Unit,
) {
    val numbering = rememberKept(tools.numbering) { TrackNumbering() }
    SwitchItem(
        title = stringResource(R.string.batch_numbering),
        supportingText = stringResource(R.string.batch_numbering_order_note),
        icon = Icons.Rounded.FormatListNumbered,
        checked = tools.numbering != null,
        onCheckedChange = { set(tools.copy(numbering = if (it) numbering else null)) },
        colors = GroupedItemDefaults.sheetColors(),
    )
    Revealed(tools.numbering != null) {
        Group {
            NumberField(
                value = numbering.startAt,
                label = stringResource(R.string.batch_numbering_start),
                shape = GroupShapes.itemShape(0, 3),
                onChange = { set(tools.copy(numbering = numbering.copy(startAt = it))) },
            )
            SwitchItem(
                title = stringResource(R.string.batch_numbering_total, count),
                supportingText = null,
                icon = Icons.Rounded.Numbers,
                checked = numbering.writeTotal,
                onCheckedChange = {
                    set(tools.copy(numbering = numbering.copy(writeTotal = it)))
                },
                shapes = GroupShapes.listItemShapes(1, 3),
                colors = GroupedItemDefaults.sheetColors(),
            )
            SelectorItem(
                label = stringResource(R.string.batch_numbering_order),
                value = stringResource(numbering.order.label),
                icon = Icons.AutoMirrored.Rounded.Sort,
                onClick = { onOpen(ToolPage.Order) },
                shapes = GroupShapes.listItemShapes(2, 3),
                colors = GroupedItemDefaults.sheetColors(),
            )
        }
    }
    val disc = rememberKept(tools.disc) { Position("1") }
    SwitchItem(
        title = stringResource(R.string.batch_disc),
        supportingText = stringResource(R.string.batch_disc_description),
        icon = Icons.Rounded.Album,
        checked = tools.disc != null,
        onCheckedChange = { set(tools.copy(disc = if (it) disc else null)) },
        colors = GroupedItemDefaults.sheetColors(),
        modifier = Modifier.padding(top = Spacing.medium),
    )
    Revealed(tools.disc != null) {
        Row(horizontalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            TonalTextField(
                value = disc.number,
                onValueChange = {
                    set(tools.copy(disc = disc.copy(number = it.filter(Char::isDigit))))
                },
                label = stringResource(R.string.batch_disc_number),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                colors = TonalFieldDefaults.sheetColors(),
                shape = GroupShapes.cellShape(first = true, last = true, end = false),
                modifier = Modifier.weight(1f),
            )
            TonalTextField(
                value = disc.total,
                onValueChange = {
                    set(tools.copy(disc = disc.copy(total = it.filter(Char::isDigit))))
                },
                label = stringResource(CoreUiR.string.field_of),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                colors = TonalFieldDefaults.sheetColors(),
                shape = GroupShapes.cellShape(first = true, last = true, start = false),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun NumberField(
    value: Int,
    label: String,
    shape: androidx.compose.ui.graphics.Shape,
    onChange: (Int) -> Unit,
) {
    var text by rememberSaveable { mutableStateOf(value.toString()) }
    TonalTextField(
        value = text,
        onValueChange = { typed ->
            text = typed.filter(Char::isDigit).take(3)
            text.toIntOrNull()?.let(onChange)
        },
        label = label,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        colors = TonalFieldDefaults.sheetColors(),
        shape = shape,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun PatternTool(tools: BatchTools, set: (BatchTools) -> Unit) {
    SwitchItem(
        title = stringResource(R.string.batch_tool_use),
        supportingText = null,
        icon = Icons.Rounded.Tune,
        checked = tools.usePattern,
        onCheckedChange = { set(tools.copy(usePattern = it)) },
        colors = GroupedItemDefaults.sheetColors(),
    )
    Revealed(tools.usePattern) {
        val valid = remember(tools.pattern) { FileNamePattern(tools.pattern).isValid }
        TonalTextField(
            value = tools.pattern,
            onValueChange = { set(tools.copy(pattern = it)) },
            label = stringResource(R.string.batch_pattern_field),
            isError = !valid,
            supportingText =
                stringResource(
                    if (valid) R.string.batch_pattern_description
                    else R.string.batch_pattern_invalid
                ),
            trailingIcon = {
                PatternExamples(onPick = { set(tools.copy(pattern = it)) })
            },
            colors = TonalFieldDefaults.sheetColors(),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Trailing menu offering preset filename patterns. */
@Composable
private fun PatternExamples(onPick: (String) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }, shapes = IconButtonDefaults.shapes()) {
            Icon(
                Icons.AutoMirrored.Rounded.ListAlt,
                stringResource(R.string.batch_pattern_examples),
            )
        }
        PopupMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            PopupMenuGroup {
                val examples = FileNamePattern.Suggestions
                examples.forEachIndexed { index, example ->
                    DropdownMenuItem(
                        onClick = {
                            expanded = false
                            onPick(example)
                        },
                        text = { Text(example) },
                        shape = MenuDefaults.itemShape(index, examples.size).shape,
                    )
                }
            }
        }
    }
}

@Composable
private fun FindReplaceSettings(
    draft: FieldTransform.FindReplace,
    update: (FieldTransform.FindReplace) -> Unit,
    onOpen: (ToolPage) -> Unit,
) {
    val broken = draft.regex && draft.find.isNotEmpty() && !draft.isValid && draft.keys.isNotEmpty()
    Group {
        FieldsSelector(draft.keys, onOpen, GroupShapes.listItemShapes(0, 3))
        TonalTextField(
            value = draft.find,
            onValueChange = { update(draft.copy(find = it)) },
            label = stringResource(R.string.batch_find),
            isError = broken,
            supportingText = if (broken) stringResource(R.string.batch_regex_invalid) else null,
            colors = TonalFieldDefaults.sheetColors(),
            shape = GroupShapes.itemShape(1, 3),
            modifier = Modifier.fillMaxWidth(),
        )
        TonalTextField(
            value = draft.replace,
            onValueChange = { update(draft.copy(replace = it)) },
            label = stringResource(R.string.batch_replace),
            supportingText =
                if (draft.regex) stringResource(R.string.batch_replace_groups) else null,
            colors = TonalFieldDefaults.sheetColors(),
            shape = GroupShapes.itemShape(2, 3),
            modifier = Modifier.fillMaxWidth(),
        )
    }
    Group {
        SwitchItem(
            title = stringResource(R.string.batch_match_case),
            supportingText = null,
            icon = Icons.Rounded.TextFields,
            checked = draft.matchCase,
            onCheckedChange = { update(draft.copy(matchCase = it)) },
            shapes = GroupShapes.listItemShapes(0, 2),
            colors = GroupedItemDefaults.sheetColors(),
        )
        SwitchItem(
            title = stringResource(R.string.batch_regex),
            supportingText = null,
            icon = Icons.Rounded.Code,
            checked = draft.regex,
            onCheckedChange = { update(draft.copy(regex = it)) },
            shapes = GroupShapes.listItemShapes(1, 2),
            colors = GroupedItemDefaults.sheetColors(),
        )
    }
}

/** Selector row summarizing the target fields for a transform and opening the field picker. */
@Composable
private fun FieldsSelector(
    keys: Set<String>,
    onOpen: (ToolPage) -> Unit,
    shapes: androidx.compose.material3.ListItemShapes,
) {
    val chosen = ToolKeys.filter { it in keys }
    val value =
        when {
            chosen.isEmpty() -> stringResource(R.string.batch_fields_none)
            chosen.size == ToolKeys.size -> stringResource(R.string.batch_fields_all)
            else -> {
                val named = chosen.take(2).map { fieldLabel(it) }.joinToString()
                if (chosen.size > 2) "$named +${chosen.size - 2}" else named
            }
        }
    SelectorItem(
        label = stringResource(R.string.batch_tool_fields),
        value = value,
        icon = Icons.Rounded.Sell,
        onClick = { onOpen(ToolPage.Fields) },
        shapes = shapes,
        colors = GroupedItemDefaults.sheetColors(),
    )
}

/** Side-by-side source and destination field pickers with a swap button between them. */
@Composable
private fun FromTo(
    from: String,
    to: String,
    onFrom: () -> Unit,
    onTo: () -> Unit,
    onSwap: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.small),
    ) {
        FieldCell(
            label = stringResource(R.string.batch_copy_from),
            value = fieldLabel(from),
            onClick = onFrom,
            shape = GroupShapes.cellShape(first = true, last = true, end = false),
            modifier = Modifier.weight(1f),
        )
        FilledTonalIconButton(onClick = onSwap, shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.Rounded.SwapHoriz, stringResource(R.string.batch_copy_swap))
        }
        FieldCell(
            label = stringResource(R.string.batch_copy_to),
            value = fieldLabel(to),
            onClick = onTo,
            shape = GroupShapes.cellShape(first = true, last = true, start = false),
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun FieldCell(
    label: String,
    value: String,
    onClick: () -> Unit,
    shape: androidx.compose.ui.graphics.Shape,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier =
            modifier.semantics {
                role = Role.DropdownList
                stateDescription = value
            },
    ) {
        Column(Modifier.padding(horizontal = Spacing.large, vertical = Spacing.medium)) {
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    value,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(Icons.Rounded.UnfoldMore, contentDescription = null)
            }
        }
    }
}

/**
 * Secondary picker page inside the tool sheet for selecting ordering, copy endpoints, or target
 * fields.
 */
@Composable
private fun ToolPicker(
    page: ToolPage,
    tool: BatchTool,
    tools: BatchTools,
    set: (BatchTools) -> Unit,
    onBack: () -> Unit,
) {
    val title =
        when (page) {
            ToolPage.Order -> R.string.batch_numbering_order
            ToolPage.CopyFrom -> R.string.batch_copy_from
            ToolPage.CopyTo -> R.string.batch_copy_to
            else -> R.string.batch_tool_fields
        }
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(CoreUiR.string.back))
        }
        Text(
            stringResource(title),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(start = Spacing.small),
        )
    }
    when (page) {
        ToolPage.Order -> {
            val numbering = tools.numbering ?: return
            Group {
                NumberingOrder.entries.forEachIndexed { index, order ->
                    RadioItem(
                        title = stringResource(order.label),
                        supportingText = stringResource(order.description),
                        selected = numbering.order == order,
                        onClick = {
                            set(tools.copy(numbering = numbering.copy(order = order)))
                            onBack()
                        },
                        shapes = GroupShapes.listItemShapes(index, NumberingOrder.entries.size),
                        colors = GroupedItemDefaults.sheetColors(),
                    )
                }
            }
        }

        ToolPage.CopyFrom,
        ToolPage.CopyTo -> {
            val copy = tools.copyField ?: return
            val choosingFrom = page == ToolPage.CopyFrom
            val options = if (choosingFrom) ToolKeys else ToolKeys.filter { it != copy.from }
            Group {
                options.forEachIndexed { index, key ->
                    RadioItem(
                        title = fieldLabel(key),
                        supportingText = null,
                        selected = key == if (choosingFrom) copy.from else copy.to,
                        onClick = {
                            val next =
                                if (!choosingFrom) copy.copy(to = key)
                                // Swap source and destination when the user picks the current
                                // destination as the source.
                                else if (key == copy.to) copy.copy(from = key, to = copy.from)
                                else copy.copy(from = key)
                            set(tools.copy(copyField = next))
                            onBack()
                        },
                        shapes = GroupShapes.listItemShapes(index, options.size),
                        colors = GroupedItemDefaults.sheetColors(),
                    )
                }
            }
        }

        else -> {
            val keys = tools.keysOf(tool) ?: return
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.small)) {
                TextButton(onClick = { set(tools.withKeys(tool, ToolKeys.toSet())) }) {
                    Text(stringResource(R.string.batch_select_all))
                }
                TextButton(onClick = { set(tools.withKeys(tool, emptySet())) }) {
                    Text(stringResource(R.string.batch_select_none))
                }
            }
            Group {
                ToolKeys.forEachIndexed { index, key ->
                    CheckItem(
                        title = fieldLabel(key),
                        supportingText = null,
                        checked = key in keys,
                        onCheckedChange = { on ->
                            set(tools.withKeys(tool, if (on) keys + key else keys - key))
                        },
                        shapes = GroupShapes.listItemShapes(index, ToolKeys.size),
                        colors = GroupedItemDefaults.sheetColors(),
                    )
                }
            }
            Button(
                onClick = onBack,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.large),
            ) {
                Text(stringResource(R.string.batch_tool_done))
            }
        }
    }
}

private val NumberingOrder.description: Int
    get() =
        when (this) {
            NumberingOrder.Current -> R.string.batch_order_current_description
            NumberingOrder.FileName -> R.string.batch_order_file_name_description
            NumberingOrder.TrackNumber -> R.string.batch_order_track_description
            NumberingOrder.Title -> R.string.batch_order_title_description
        }

private fun BatchTools.keysOf(tool: BatchTool): Set<String>? =
    when (tool) {
        BatchTool.FindReplace -> findReplace?.keys
        BatchTool.ChangeCase -> changeCase?.keys
        BatchTool.CleanUp -> cleanUp?.keys
        else -> null
    }

private fun BatchTools.withKeys(tool: BatchTool, keys: Set<String>): BatchTools =
    when (tool) {
        BatchTool.FindReplace -> copy(findReplace = findReplace?.copy(keys = keys))
        BatchTool.ChangeCase -> copy(changeCase = changeCase?.copy(keys = keys))
        BatchTool.CleanUp -> copy(cleanUp = cleanUp?.copy(keys = keys))
        else -> this
    }

/** Previews how all active edits and tools affect the first few songs. */
@Composable
private fun ToolPreview(state: BatchState) {
    SectionHeader(stringResource(R.string.batch_preview))
    val edit = state.edit
    val shown = state.targets.take(PreviewSongs)
    val motion = MaterialTheme.motionScheme
    Group {
        shown.forEachIndexed { index, file ->
            val changes =
                remember(edit, file, index, state.targets.size) {
                    edit.preview(file.item, index, state.targets.size, file.tags)
                }
            Surface(
                shape = GroupShapes.itemShape(index, shown.size),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Column(
                    Modifier.fillMaxWidth()
                        .animateContentSize(motion.defaultSpatialSpec())
                        .padding(horizontal = Spacing.large, vertical = Spacing.medium)
                ) {
                    Text(
                        file.item.displayName,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.MiddleEllipsis,
                    )
                    ChangeLines(changes, state.separator)
                }
            }
        }
    }
}

private const val PreviewSongs = 3
