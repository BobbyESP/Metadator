/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.core.navigation

import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.ui.NavDisplay
import com.bobbyesp.metadator.core.designsystem.component.input.clearFocusOnTapOutside
import com.bobbyesp.metadator.core.navigation.motion.LocalNavSharedTransitionScope
import com.bobbyesp.metadator.core.navigation.motion.NavigationMotion
import com.bobbyesp.metadator.core.navigation.motion.rememberBehindTheGestureNavEntryDecorator

/**
 * Shared Navigation 3 host used by both the main activity and the external editor so all hosts
 * preserve state and animate identically.
 *
 * `SaveableStateHolderNavEntryDecorator` must precede `ViewModelStoreNavEntryDecorator` so
 * `SavedStateHandle` survives process death.
 */
@Composable
fun MetadatorNavDisplay(
    backStack: NavBackStack<NavKey>,
    navigator: Navigator,
    sceneStrategies: List<SceneStrategy<NavKey>>,
    entryProvider: (NavKey) -> NavEntry<NavKey>,
    modifier: Modifier = Modifier,
) {
    val motion = MaterialTheme.motionScheme
    SharedTransitionLayout(modifier = modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalNavSharedTransitionScope provides this) {
            NavDisplay(
                backStack = backStack,
                modifier = Modifier.fillMaxSize().clearFocusOnTapOutside(),
                onBack = navigator::goBack,
                entryDecorators =
                    listOf(
                        rememberSaveableStateHolderNavEntryDecorator(),
                        rememberViewModelStoreNavEntryDecorator(),
                        rememberBehindTheGestureNavEntryDecorator(),
                    ),
                sceneStrategies = sceneStrategies,
                entryProvider = entryProvider,
                transitionSpec = { with(NavigationMotion) { forward(motion) } },
                popTransitionSpec = { with(NavigationMotion) { backward(motion) } },
                predictivePopTransitionSpec = { NavigationMotion.predictiveBack(it) },
            )
        }
    }
}
