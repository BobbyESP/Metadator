/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.analytics.api

/**
 * Attaches coarse resource metrics (never user content) to crash reports. Because an OOM crashes at
 * whichever allocation happens next, these keys help distinguish a large library from a leak.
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
    /** The songs the library shows, without those in folders the user hid. */
    data class Library(val size: LibrarySize) : CrashKey(Param.Text("library_size", size.wire))

    /**
     * Every song read from the device. Songs in hidden folders are held in memory too, so this and
     * not [Library] says how much of the heap a library takes.
     */
    data class DeviceLibrary(val songs: Long) : CrashKey(Param.Number("device_library_size", songs))

    /**
     * How full the heap was when the library was last presented. Because uncollected garbage and
     * the previous presentation are still counted, healthy libraries read high; only `76_99` or
     * `100` on a crash with an unrelated stack points to heap exhaustion.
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

    /** The device-imposed maximum heap size in megabytes (often 256 MB). */
    data class HeapLimit(val megabytes: Long) : CrashKey(Param.Number("heap_limit_mb", megabytes))

    data class LowRamDevice(val isLowRam: Boolean) :
        CrashKey(Param.Text("low_ram_device", isLowRam.toString()))

    /** The songs of the batch that was last started. */
    data class Batch(val size: SizeRange) : CrashKey(Param.Text("batch_size", size.wire))

    companion object {
        const val BYTES_PER_MEGABYTE = 1024L * 1024L
    }
}
