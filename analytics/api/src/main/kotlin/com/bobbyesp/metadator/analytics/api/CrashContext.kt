/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.analytics.api

/**
 * What a crash report carries besides its stack trace: the size of what the app was holding, never
 * what it was. A full heap crashes wherever the next allocation happens, so without these the
 * report cannot tell a large library from a leak.
 */
interface CrashContext {
    fun set(key: CrashKey)
}

/** For builds that report no crashes. */
object NoCrashContext : CrashContext {
    override fun set(key: CrashKey) = Unit
}

/** A crash report's key. Each one keeps its latest value until the process ends. */
sealed class CrashKey(val param: Param) {
    data class Library(val size: LibrarySize) : CrashKey(Param.Text("library_size", size.wire))

    /**
     * How full the heap was when the library was last presented. It counts what the collector has
     * not freed yet, and the previous presentation is still there, so it reads high on a healthy
     * library: only `76_99` or `100` on a crash with an unrelated stack points at a full heap.
     */
    data class HeapUsed(val share: ShareRange) : CrashKey(Param.Text("heap_used", share.wire)) {
        companion object {
            fun now(): HeapUsed {
                val runtime = Runtime.getRuntime()
                val used = (runtime.totalMemory() - runtime.freeMemory()) / BYTES_PER_MEGABYTE
                val limit = runtime.maxMemory() / BYTES_PER_MEGABYTE
                return HeapUsed(ShareRange.of(used.toInt(), limit.toInt()))
            }
        }
    }

    /** The most the heap can grow to, which the device sets: often 256 MB. */
    data class HeapLimit(val megabytes: Long) : CrashKey(Param.Number("heap_limit_mb", megabytes))

    data class LowRamDevice(val isLowRam: Boolean) :
        CrashKey(Param.Text("low_ram_device", isLowRam.toString()))

    /** The songs of the batch that was last started. */
    data class Batch(val size: SizeRange) : CrashKey(Param.Text("batch_size", size.wire))

    companion object {
        const val BYTES_PER_MEGABYTE = 1024L * 1024L
    }
}
