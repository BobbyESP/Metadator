/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.player.media3

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sqrt

/**
 * Changes the tempo of music without changing its pitch, with WSOLA (waveform similarity
 * overlap-add).
 *
 * Media3's Sonic looks for a single pitch period, which suits speech but cuts music into audible
 * fragments. This instead overlap-adds 40 ms Hann windows at half a window apart, taking each one
 * from wherever, within 12 ms of its nominal place in the input, it best continues the audio
 * already written. The search runs on a mono copy decimated by four and is then refined at full
 * rate, so it costs a few million multiplications per second of audio.
 *
 * At a speed of 1 it is inactive and audio passes through untouched. A new speed is applied at the
 * next flush, as with Media3's `SonicAudioProcessor`.
 */
@OptIn(UnstableApi::class)
internal class MusicTimeStretchProcessor : BaseAudioProcessor() {

    private var pendingSpeed = 1f
    private var speed = 1f

    private var channels = 0
    private var isFloat = false
    private var bytesPerFrame = 0
    private var windowFrames = 0
    private var outputHop = 0
    private var inputHop = 0.0
    private var tolerance = 0
    private var capacityFrames = 0
    private var maxStagedFrames = 0

    private var window = FloatArray(0)
    private var input = FloatArray(0)
    private var overlap = FloatArray(0)
    private var staged = FloatArray(0)
    private var target = FloatArray(0)
    private var region = FloatArray(0)
    private var targetDecimated = FloatArray(0)
    private var regionDecimated = FloatArray(0)

    private var bufferStart = 0L
    private var bufferedFrames = 0
    private var queuedInputFrames = 0L
    private var hops = 0L
    private var previousStart = NO_FRAME
    private var emittedFrames = 0L
    private var stagedFrames = 0
    private var endOfInput = false
    private var outputLimit = Long.MAX_VALUE

    /** Input frames, since the last flush, that the output written so far stands for. */
    val processedInputFrames: Long
        get() = min((hops * inputHop).roundToLong(), queuedInputFrames)

    /** Frames written since the last flush. */
    val outputFrames: Long
        get() = emittedFrames

    fun setSpeed(speed: Float) {
        require(speed > 0f) { "Speed must be positive: $speed" }
        pendingSpeed = speed
    }

    /** The stretch of media time that [playoutDurationUs] of this processor's output covers. */
    fun mediaDuration(playoutDurationUs: Long): Long {
        if (!isActive) return playoutDurationUs
        val output = emittedFrames
        val processed = processedInputFrames
        return if (output >= MIN_FRAMES_FOR_SCALING && processed > 0) {
            (playoutDurationUs.toDouble() * processed / output).toLong()
        } else {
            (playoutDurationUs.toDouble() * speed).toLong()
        }
    }

    override fun isActive(): Boolean = super.isActive() && abs(pendingSpeed - 1f) >= SPEED_EPSILON

    override fun isEnded(): Boolean = super.isEnded() && emittedFrames >= outputLimit

    override fun getDurationAfterProcessorApplied(durationUs: Long): Long =
        if (isActive) (durationUs / pendingSpeed.toDouble()).toLong() else durationUs

    override fun onConfigure(
        inputAudioFormat: AudioProcessor.AudioFormat
    ): AudioProcessor.AudioFormat {
        val encoding = inputAudioFormat.encoding
        if (
            (encoding != C.ENCODING_PCM_16BIT && encoding != C.ENCODING_PCM_FLOAT) ||
                inputAudioFormat.channelCount < 1
        ) {
            throw UnhandledAudioFormatException(inputAudioFormat)
        }
        return inputAudioFormat
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        speed = pendingSpeed
        bufferStart = 0L
        bufferedFrames = 0
        queuedInputFrames = 0L
        hops = 0L
        previousStart = NO_FRAME
        emittedFrames = 0L
        stagedFrames = 0
        endOfInput = false
        outputLimit = Long.MAX_VALUE
        if (!isActive) return

        val format = inputAudioFormat
        channels = format.channelCount
        isFloat = format.encoding == C.ENCODING_PCM_FLOAT
        bytesPerFrame = format.bytesPerFrame
        val sampleRate = format.sampleRate
        val newWindow =
            max(MIN_WINDOW_GRANULES, (sampleRate * WINDOW_SECONDS / WINDOW_GRANULE).roundToInt()) *
                WINDOW_GRANULE
        if (newWindow != windowFrames) {
            windowFrames = newWindow
            // Uses a periodic Hann window because its halves sum to exactly one at 50% overlap.
            window =
                FloatArray(newWindow) { (0.5 - 0.5 * cos(2.0 * PI * it / newWindow)).toFloat() }
        }
        outputHop = windowFrames / 2
        inputHop = outputHop * speed.toDouble()
        tolerance =
            max(DECIMATION, (sampleRate * TOLERANCE_SECONDS / DECIMATION).roundToInt() * DECIMATION)
        capacityFrames = 2 * (windowFrames + 2 * tolerance + ceil(inputHop).toInt() + outputHop)
        maxStagedFrames = (ceil(capacityFrames / inputHop).toInt() + 2) * outputHop

        input = input.ensureSize(capacityFrames * channels)
        overlap = overlap.ensureSize(outputHop * channels)
        overlap.fill(0f, 0, outputHop * channels)
        staged = staged.ensureSize(maxStagedFrames * channels)
        target = target.ensureSize(windowFrames)
        region = region.ensureSize(windowFrames + 2 * tolerance)
        targetDecimated = targetDecimated.ensureSize(windowFrames / DECIMATION)
        regionDecimated = regionDecimated.ensureSize((windowFrames + 2 * tolerance) / DECIMATION)
    }

    override fun onQueueEndOfStream() {
        // Later queueInput calls write the tail, because the reader may still hold the buffer of
        // the previous call here.
        endOfInput = true
        outputLimit = (queuedInputFrames / speed.toDouble()).roundToLong()
    }

    override fun onReset() {
        pendingSpeed = 1f
        speed = 1f
        channels = 0
        windowFrames = 0
        window = FloatArray(0)
        input = FloatArray(0)
        overlap = FloatArray(0)
        staged = FloatArray(0)
        target = FloatArray(0)
        region = FloatArray(0)
        targetDecimated = FloatArray(0)
        regionDecimated = FloatArray(0)
        bufferStart = 0L
        bufferedFrames = 0
        queuedInputFrames = 0L
        hops = 0L
        previousStart = NO_FRAME
        emittedFrames = 0L
        stagedFrames = 0
        endOfInput = false
        outputLimit = Long.MAX_VALUE
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (channels == 0) {
            inputBuffer.position(inputBuffer.limit())
            return
        }
        discardConsumedInput()
        if (!endOfInput) append(inputBuffer)
        stagedFrames = 0
        while (stagedFrames + outputHop <= maxStagedFrames) {
            if (!writeHop()) break
        }
        if (stagedFrames > 0) writeStaged()
    }

    private fun append(buffer: ByteBuffer) {
        val frames = min(buffer.remaining() / bytesPerFrame, capacityFrames - bufferedFrames)
        if (frames <= 0) return
        var index = bufferedFrames * channels
        val end = index + frames * channels
        if (isFloat) {
            while (index < end) input[index++] = buffer.getFloat()
        } else {
            while (index < end) input[index++] = buffer.getShort() * PCM_16_SCALE_IN
        }
        bufferedFrames += frames
        queuedInputFrames += frames
    }

    private fun earliestNeededFrame(): Long {
        val nominal = (hops * inputHop).roundToLong()
        if (previousStart == NO_FRAME) return nominal
        return min(max(0L, nominal - tolerance), previousStart + outputHop)
    }

    private fun discardConsumedInput() {
        val drop =
            (earliestNeededFrame() - bufferStart).coerceIn(0L, bufferedFrames.toLong()).toInt()
        if (drop == 0) return
        System.arraycopy(input, drop * channels, input, 0, (bufferedFrames - drop) * channels)
        bufferStart += drop
        bufferedFrames -= drop
    }

    private fun isAvailable(endFrame: Long): Boolean =
        endOfInput || bufferStart + bufferedFrames >= endFrame

    /** Writes the next output hop to [staged], or returns false if it needs more input. */
    private fun writeHop(): Boolean {
        if (emittedFrames >= outputLimit) return false
        val nominal = (hops * inputHop).roundToLong()
        val start: Long
        if (previousStart == NO_FRAME) {
            if (!isAvailable(nominal + windowFrames)) return false
            start = nominal
        } else {
            val natural = previousStart + outputHop
            val low = max(0L, nominal - tolerance)
            val high = nominal + tolerance
            if (!isAvailable(max(high, natural) + windowFrames)) return false
            start = low + bestOffset(natural, low, (high - low).toInt(), (nominal - low).toInt())
        }
        overlapAdd(start)
        previousStart = start
        hops++
        return true
    }

    /**
     * The offset from [low], at most [span], of the frame that best continues the one before it,
     * whose natural continuation starts at [natural]. Silence keeps the frame at [fallback].
     */
    private fun bestOffset(natural: Long, low: Long, span: Int, fallback: Int): Int {
        val length = windowFrames
        val regionLength = span + length
        mixDown(natural, length, target)
        mixDown(low, regionLength, region)

        val decimatedLength = length / DECIMATION
        decimate(target, decimatedLength, targetDecimated)
        decimate(region, regionLength / DECIMATION, regionDecimated)

        var targetEnergy = 0.0
        for (i in 0 until decimatedLength) targetEnergy += targetDecimated[i] * targetDecimated[i]
        if (targetEnergy < SILENCE_ENERGY * decimatedLength) return fallback

        val lags = span / DECIMATION
        var energy = 0.0
        for (i in 0 until decimatedLength) energy += regionDecimated[i] * regionDecimated[i]
        var coarse = fallback / DECIMATION
        var bestScore = Double.NEGATIVE_INFINITY
        for (lag in 0..lags) {
            if (lag > 0) {
                val leaving = regionDecimated[lag - 1]
                val entering = regionDecimated[lag + decimatedLength - 1]
                energy = max(0.0, energy - leaving * leaving + entering * entering)
            }
            var correlation = 0.0
            for (i in 0 until decimatedLength) {
                correlation += targetDecimated[i] * regionDecimated[lag + i]
            }
            val score = correlation / sqrt(energy + ENERGY_FLOOR)
            if (score > bestScore) {
                bestScore = score
                coarse = lag
            }
        }

        val from = max(0, coarse * DECIMATION - (DECIMATION - 1))
        val to = min(span, coarse * DECIMATION + (DECIMATION - 1))
        var best = coarse * DECIMATION
        bestScore = Double.NEGATIVE_INFINITY
        for (offset in from..to) {
            var correlation = 0.0
            var candidateEnergy = 0.0
            for (i in 0 until length) {
                val sample = region[offset + i]
                correlation += target[i] * sample
                candidateEnergy += sample * sample
            }
            val score = correlation / sqrt(candidateEnergy + ENERGY_FLOOR)
            if (score > bestScore) {
                bestScore = score
                best = offset
            }
        }
        return best
    }

    private fun mixDown(from: Long, count: Int, destination: FloatArray) {
        val first = (from - bufferStart).toInt()
        val available = (bufferedFrames - first).coerceIn(0, count)
        val scale = 1f / channels
        var index = first * channels
        for (i in 0 until available) {
            var sum = 0f
            for (c in 0 until channels) sum += input[index++]
            destination[i] = sum * scale
        }
        destination.fill(0f, available, count)
    }

    private fun decimate(source: FloatArray, count: Int, destination: FloatArray) {
        var index = 0
        for (i in 0 until count) {
            var sum = 0f
            repeat(DECIMATION) { sum += source[index++] }
            destination[i] = sum * (1f / DECIMATION)
        }
    }

    private fun overlapAdd(start: Long) {
        val first = (start - bufferStart).toInt()
        val firstHalf = (bufferedFrames - first).coerceIn(0, outputHop)
        val secondHalf = (bufferedFrames - first - outputHop).coerceIn(0, outputHop)
        val count = min(outputHop.toLong(), outputLimit - emittedFrames).toInt()
        val stagedBase = stagedFrames * channels
        val inputBase = first * channels
        for (i in 0 until outputHop) {
            val weight = window[i]
            val at = i * channels
            for (c in 0 until channels) {
                val sample = if (i < firstHalf) input[inputBase + at + c] else 0f
                if (i < count) staged[stagedBase + at + c] = overlap[at + c] + weight * sample
            }
        }
        val secondBase = inputBase + outputHop * channels
        for (i in 0 until outputHop) {
            val weight = window[outputHop + i]
            val at = i * channels
            for (c in 0 until channels) {
                overlap[at + c] = if (i < secondHalf) weight * input[secondBase + at + c] else 0f
            }
        }
        stagedFrames += count
        emittedFrames += count
    }

    private fun writeStaged() {
        val samples = stagedFrames * channels
        val output = replaceOutputBuffer(stagedFrames * bytesPerFrame)
        if (isFloat) {
            for (i in 0 until samples) output.putFloat(staged[i])
        } else {
            for (i in 0 until samples) {
                val value = (staged[i] * PCM_16_SCALE_OUT).roundToInt()
                output.putShort(
                    value.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                )
            }
        }
        output.flip()
    }

    private fun FloatArray.ensureSize(size: Int): FloatArray =
        if (this.size >= size) this else FloatArray(size)

    private companion object {
        const val WINDOW_SECONDS = 0.040
        const val TOLERANCE_SECONDS = 0.012
        const val DECIMATION = 4
        const val WINDOW_GRANULE = 2 * DECIMATION
        const val MIN_WINDOW_GRANULES = 8
        const val SPEED_EPSILON = 0.0001f
        const val SILENCE_ENERGY = 1e-9
        const val ENERGY_FLOOR = 1e-12
        const val MIN_FRAMES_FOR_SCALING = 1024L
        const val NO_FRAME = -1L
        const val PCM_16_SCALE_IN = 1f / 32768f
        const val PCM_16_SCALE_OUT = 32768f
    }
}
