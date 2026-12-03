/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.di

import com.bobbyesp.metadator.BuildConfig
import com.bobbyesp.metadator.analytics.api.Analytics
import com.bobbyesp.metadator.analytics.firebase.FirebaseAnalytics
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

internal val analyticsModule = module {
    single<Analytics> {
        FirebaseAnalytics.create(androidContext(), collects = BuildConfig.COLLECTS_USAGE_DATA)
    }
}
