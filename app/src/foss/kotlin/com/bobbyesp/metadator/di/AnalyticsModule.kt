/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.di

import com.bobbyesp.metadator.analytics.api.Analytics
import com.bobbyesp.metadator.analytics.api.CrashContext
import com.bobbyesp.metadator.analytics.api.NoAnalytics
import com.bobbyesp.metadator.analytics.api.NoCrashContext
import org.koin.dsl.module

internal val analyticsModule = module {
    single<Analytics> { NoAnalytics }
    single<CrashContext> { NoCrashContext }
}
