/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.editor.session

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job

/** `BaseViewModel.launch`, handed to the classes the editor's ViewModel delegates to. */
internal typealias ViewModelLaunch =
    (onError: (Throwable) -> Unit, block: suspend CoroutineScope.() -> Unit) -> Job
