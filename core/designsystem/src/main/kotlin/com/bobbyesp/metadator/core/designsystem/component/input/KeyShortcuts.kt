/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.designsystem.component.input

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type

/**
 * Returns whether this [KeyEvent] is a single initial key press matching [key] and the requested
 * modifier flags, ignoring key-up and held auto-repeat events.
 */
fun KeyEvent.isShortcut(key: Key, ctrl: Boolean = false, shift: Boolean = false): Boolean =
    type == KeyEventType.KeyDown &&
        nativeKeyEvent.repeatCount == 0 &&
        this.key == key &&
        isCtrlPressed == ctrl &&
        isShiftPressed == shift &&
        !isAltPressed
