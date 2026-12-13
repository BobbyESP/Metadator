/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.feature.lyrics

import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

val lyricsModule = module { viewModelOf(::LyricsEditorViewModel) }
