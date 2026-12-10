/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator

import androidx.compose.runtime.Composable

/** No-op in FOSS builds because there is no store to review on. */
@Composable @Suppress("UNUSED_PARAMETER") fun ReviewPrompt(successfulSaves: Int) = Unit
