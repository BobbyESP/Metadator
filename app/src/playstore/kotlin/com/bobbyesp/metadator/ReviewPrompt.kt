/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.google.android.play.core.review.ReviewManagerFactory

/**
 * Requests a Play Store review after the third and twenty-fifth successful saves, never after an
 * error. Play decides whether to actually show the dialog.
 */
@Composable
fun ReviewPrompt(successfulSaves: Int) {
    val activity = LocalActivity.current ?: return
    // Only count saves completed during this session so reopening the app at a milestone does not
    // trigger a prompt.
    val atLaunch = remember { successfulSaves }
    LaunchedEffect(successfulSaves) {
        if (successfulSaves == atLaunch) return@LaunchedEffect
        if (successfulSaves != 3 && successfulSaves != 25) return@LaunchedEffect
        val manager = ReviewManagerFactory.create(activity)
        manager.requestReviewFlow().addOnCompleteListener { request ->
            if (request.isSuccessful) manager.launchReviewFlow(activity, request.result)
        }
    }
}
