/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey

/**
 * The only thing a feature is given of the back stack. A feature says where it wants to go; it
 * never reads, reorders or replaces the stack.
 */
@Stable
interface Navigator {
    /** Goes to [key]. Asking for the destination already on top does nothing. */
    fun goTo(key: NavKey)

    /** Leaves the current destination; at the root, leaves the host ([onExit]). */
    fun goBack()

    /** Takes [key] off the stack wherever it sits, for a destination whose subject is gone. */
    fun removeDestination(key: NavKey)

    /**
     * Pops [key] along with any detail destination opened above it in a multi-pane flow, consulting
     * any active leave guard first.
     */
    fun popFrom(key: NavKey)

    /**
     * Registers or clears a leave guard for [key]. When [key] is the active top destination and a
     * navigation would leave or replace it, the guard runs with a `proceed` callback; returning
     * `true` defers navigation until the guard calls `proceed`.
     */
    fun setLeaveGuard(key: NavKey, guard: ((proceed: () -> Unit) -> Boolean)?)
}

/** Registers [onAttemptLeave] as the active leave guard while [key] is composed. */
@Composable
fun NavLeaveGuard(
    navigator: Navigator,
    key: NavKey,
    onAttemptLeave: (proceed: () -> Unit) -> Boolean,
) {
    val current by rememberUpdatedState(onAttemptLeave)
    DisposableEffect(navigator, key) {
        navigator.setLeaveGuard(key) { proceed -> current(proceed) }
        onDispose { navigator.setLeaveGuard(key, null) }
    }
}

@Composable
fun rememberNavigator(backStack: NavBackStack<NavKey>, onExit: () -> Unit = {}): Navigator =
    remember(backStack, onExit) { BackStackNavigator(backStack, onExit) }

internal class BackStackNavigator(
    private val backStack: NavBackStack<NavKey>,
    private val onExit: () -> Unit,
) : Navigator {

    private var leaveGuardKey: NavKey? = null
    private var leaveGuard: ((proceed: () -> Unit) -> Boolean)? = null

    override fun goTo(key: NavKey) {
        if (backStack.lastOrNull() == key) return
        val top = backStack.lastOrNull()
        when {
            top is Editor && key !is LyricsEditor ->
                runGuardedIfTop(top) {
                    if (backStack.lastOrNull() is Editor) backStack.removeLastOrNull()
                    if (backStack.lastOrNull() != key) backStack.add(key)
                    syncLeaveGuard()
                }

            key.isSettingsDetail &&
                top?.isSettingsDetail == true &&
                backStack.getOrNull(backStack.lastIndex - 1) == Settings -> {
                backStack[backStack.lastIndex] = key
                syncLeaveGuard()
            }

            else -> {
                backStack.add(key)
                syncLeaveGuard()
            }
        }
    }

    /** `NavDisplay` needs a non-empty stack, so the root is never popped; the host is left. */
    override fun goBack() {
        val top = backStack.lastOrNull() ?: return
        runGuardedIfTop(top) {
            if (backStack.size <= 1) onExit() else backStack.removeLastOrNull()
            syncLeaveGuard()
        }
    }

    override fun removeDestination(key: NavKey) {
        if (backStack.size == 1 && backStack.single() == key) {
            onExit()
            return
        }
        while (backStack.size > 1 && backStack.contains(key)) backStack.remove(key)
        syncLeaveGuard()
    }

    override fun popFrom(key: NavKey) {
        val top = backStack.lastOrNull()
        when {
            top == key -> goBack()
            top is Editor && backStack.getOrNull(backStack.lastIndex - 1) == key ->
                runGuardedIfTop(top) {
                    if (backStack.lastOrNull() is Editor) backStack.removeLastOrNull()
                    removeDestination(key)
                }

            top?.isSettingsDetail == true &&
                backStack.getOrNull(backStack.lastIndex - 1) == key -> {
                backStack.removeLastOrNull()
                removeDestination(key)
            }

            else -> removeDestination(key)
        }
    }

    override fun setLeaveGuard(key: NavKey, guard: ((proceed: () -> Unit) -> Boolean)?) {
        if (guard == null) {
            if (leaveGuardKey == key) {
                leaveGuardKey = null
                leaveGuard = null
            }
        } else {
            leaveGuardKey = key
            leaveGuard = guard
        }
    }

    private fun runGuardedIfTop(top: NavKey, action: () -> Unit) {
        val guard = leaveGuard
        if (guard != null && leaveGuardKey == top && guard(action)) return
        action()
    }

    private fun syncLeaveGuard() {
        val guarded = leaveGuardKey ?: return
        if (guarded !in backStack) {
            leaveGuardKey = null
            leaveGuard = null
        }
    }
}

private val NavKey.isSettingsDetail: Boolean
    get() =
        this == AppearanceSettings ||
            this == LibrarySettings ||
            this == EditorSettings ||
            this == LookupSettings ||
            this == About
