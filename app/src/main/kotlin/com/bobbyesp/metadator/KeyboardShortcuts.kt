/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator

import android.content.Context
import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.KeyboardShortcutInfo
import com.bobbyesp.metadator.core.ui.R as CoreUiR
import com.bobbyesp.metadator.feature.editor.R as EditorR
import com.bobbyesp.metadator.feature.library.R as LibraryR
import com.bobbyesp.metadator.feature.lyrics.R as LyricsR

internal fun Context.libraryShortcutGroup(): KeyboardShortcutGroup =
    KeyboardShortcutGroup(
        getString(R.string.shortcuts_library),
        listOf(
            KeyboardShortcutInfo(
                getString(LibraryR.string.search_library),
                KeyEvent.KEYCODE_F,
                KeyEvent.META_CTRL_ON,
            ),
            KeyboardShortcutInfo(
                getString(LibraryR.string.rescan_library),
                KeyEvent.KEYCODE_R,
                KeyEvent.META_CTRL_ON,
            ),
            KeyboardShortcutInfo(
                getString(LibraryR.string.open_file),
                KeyEvent.KEYCODE_O,
                KeyEvent.META_CTRL_ON,
            ),
            KeyboardShortcutInfo(
                getString(LibraryR.string.tab_songs),
                KeyEvent.KEYCODE_1,
                KeyEvent.META_CTRL_ON,
            ),
            KeyboardShortcutInfo(
                getString(LibraryR.string.tab_albums),
                KeyEvent.KEYCODE_2,
                KeyEvent.META_CTRL_ON,
            ),
            KeyboardShortcutInfo(
                getString(LibraryR.string.tab_artists),
                KeyEvent.KEYCODE_3,
                KeyEvent.META_CTRL_ON,
            ),
            KeyboardShortcutInfo(
                getString(LibraryR.string.tab_folders),
                KeyEvent.KEYCODE_4,
                KeyEvent.META_CTRL_ON,
            ),
        ),
    )

internal fun Context.editorShortcutGroup(): KeyboardShortcutGroup =
    KeyboardShortcutGroup(
        getString(R.string.shortcuts_editor),
        listOf(
            KeyboardShortcutInfo(
                getString(EditorR.string.save),
                KeyEvent.KEYCODE_S,
                KeyEvent.META_CTRL_ON,
            ),
            KeyboardShortcutInfo(
                getString(LyricsR.string.action_undo),
                KeyEvent.KEYCODE_Z,
                KeyEvent.META_CTRL_ON,
            ),
            KeyboardShortcutInfo(
                getString(LyricsR.string.action_redo),
                KeyEvent.KEYCODE_Z,
                KeyEvent.META_CTRL_ON or KeyEvent.META_SHIFT_ON,
            ),
            KeyboardShortcutInfo(
                getString(CoreUiR.string.play),
                KeyEvent.KEYCODE_SPACE,
                0,
            ),
        ),
    )
