/*
 * Copyright (C) 2026  Gabriel Fontán (BobbyESP)
 */
package com.bobbyesp.metadator.player.media3

import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessingPipeline
import androidx.media3.common.audio.AudioProcessor
import com.google.common.collect.ImmutableList
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicTimeStretchProcessorTest {

    @Test
    fun `half speed doubles the length and keeps the pitch smooth`() {
        assertStretchesCleanly(0.5f)
    }

    @Test
    fun `three quarter speed stretches the length and keeps the pitch smooth`() {
        assertStretchesCleanly(0.75f)
    }

    @Test
    fun `normal speed leaves the audio untouched`() {
        val chain = PreviewAudioProcessorChain()
        assertEquals(1f, chain.applyPlaybackParameters(PlaybackParameters(1f)).speed)
        val pipeline = AudioProcessingPipeline(ImmutableList.copyOf(chain.audioProcessors))
        pipeline.configure(FORMAT)
        pipeline.flush(AudioProcessor.StreamMetadata.DEFAULT)

        assertFalse(chain.audioProcessors.single().isActive)
        assertFalse(pipeline.isOperational)
        assertEquals(1_000_000L, chain.getMediaDuration(1_000_000L))
    }

    @Test
    fun `pitch is never changed`() {
        val applied =
            PreviewAudioProcessorChain().applyPlaybackParameters(PlaybackParameters(0.5f, 2f))
        assertEquals(0.5f, applied.speed)
        assertEquals(1f, applied.pitch)
    }

    @Test
    fun `float input comes out as float`() {
        val processor = MusicTimeStretchProcessor().apply { setSpeed(0.5f) }
        val format = AudioProcessor.AudioFormat(SAMPLE_RATE, 1, C.ENCODING_PCM_FLOAT)
        assertEquals(format, processor.configure(format))
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)
        val input =
            ByteBuffer.allocateDirect(SAMPLE_RATE * 4).order(ByteOrder.nativeOrder()).apply {
                repeat(SAMPLE_RATE) { putFloat(0.25f) }
                flip()
            }
        var outputBytes = 0
        while (input.hasRemaining()) {
            processor.queueInput(input)
            outputBytes += processor.output.remaining()
        }
        processor.queueEndOfStream()
        while (!processor.isEnded) {
            processor.queueInput(EMPTY)
            outputBytes += processor.output.remaining()
        }
        assertEquals(SAMPLE_RATE * 2 * 4, outputBytes)
    }

    @Test(expected = AudioProcessor.UnhandledAudioFormatException::class)
    fun `rejects encodings it cannot read`() {
        MusicTimeStretchProcessor()
            .configure(AudioProcessor.AudioFormat(SAMPLE_RATE, 2, C.ENCODING_PCM_24BIT))
    }

    @Test
    fun `stays inactive until a speed other than one is flushed in`() {
        val processor = MusicTimeStretchProcessor()
        processor.configure(FORMAT)
        assertFalse(processor.isActive)
        processor.setSpeed(0.5f)
        assertTrue(processor.isActive)
    }

    private fun assertStretchesCleanly(speed: Float) {
        val chain = PreviewAudioProcessorChain()
        chain.applyPlaybackParameters(PlaybackParameters(speed))
        val pipeline = AudioProcessingPipeline(ImmutableList.copyOf(chain.audioProcessors))
        assertEquals(FORMAT, pipeline.configure(FORMAT))
        pipeline.flush(AudioProcessor.StreamMetadata.DEFAULT)
        assertTrue(pipeline.isOperational)

        val inputFrames = SAMPLE_RATE * 3
        val input = sine(inputFrames)
        val output = ShortArrayBuilder()
        var offset = 0
        while (offset < input.size) {
            val chunk = minOf(CHUNK_FRAMES * CHANNELS, input.size - offset)
            val buffer = shortsToBuffer(input, offset, chunk)
            while (buffer.hasRemaining()) {
                pipeline.queueInput(buffer)
                output.add(pipeline.output)
            }
            offset += chunk
        }
        pipeline.queueEndOfStream()
        while (!pipeline.isEnded) {
            output.add(pipeline.output)
        }
        val samples = output.toArray()
        val outputFrames = samples.size / CHANNELS

        val expectedFrames = inputFrames / speed
        assertEquals(expectedFrames, outputFrames.toFloat(), expectedFrames * 0.02f)
        assertEquals(
            1_000_000.0 * speed,
            chain.getMediaDuration(1_000_000L).toDouble(),
            1_000_000.0 * speed * 0.02,
        )

        for (channel in 0 until CHANNELS) {
            val channelSamples = IntArray(outputFrames) { samples[it * CHANNELS + channel].toInt() }
            // The edges fade in and out, so only the steady middle is measured.
            val from = (outputFrames * 0.1).roundToInt()
            val to = (outputFrames * 0.9).roundToInt()
            assertEquals(FREQUENCY, frequencyOf(channelSamples, from, to), FREQUENCY * 0.02)

            val maxSlope = AMPLITUDE * 2 * PI * FREQUENCY / SAMPLE_RATE
            val threshold = maxSlope * 1.25 + 2
            var largestJump = 0
            for (i in 1 until outputFrames) largestJump =
                maxOf(largestJump, abs(channelSamples[i] - channelSamples[i - 1]))
            assertTrue("Jump of $largestJump over $threshold", largestJump <= threshold)
        }
    }

    private fun frequencyOf(samples: IntArray, from: Int, to: Int): Double {
        var crossings = 0
        for (i in from + 1 until to) {
            if ((samples[i - 1] < 0) != (samples[i] < 0)) crossings++
        }
        return crossings / 2.0 / ((to - from).toDouble() / SAMPLE_RATE)
    }

    private fun sine(frames: Int): ShortArray {
        val fade = SAMPLE_RATE / 100
        return ShortArray(frames * CHANNELS) {
            val frame = it / CHANNELS
            val envelope =
                minOf(1.0, frame.toDouble() / fade, (frames - 1 - frame).toDouble() / fade)
            (AMPLITUDE * envelope * sin(2 * PI * FREQUENCY * frame / SAMPLE_RATE))
                .roundToInt()
                .toShort()
        }
    }

    private fun shortsToBuffer(samples: ShortArray, offset: Int, count: Int): ByteBuffer =
        ByteBuffer.allocateDirect(count * 2).order(ByteOrder.nativeOrder()).apply {
            asShortBuffer().put(samples, offset, count)
            limit(count * 2)
        }

    private class ShortArrayBuilder {
        private var samples = ShortArray(1 shl 16)
        private var size = 0

        fun add(buffer: ByteBuffer) {
            while (buffer.hasRemaining()) {
                if (size == samples.size) samples = samples.copyOf(size * 2)
                samples[size++] = buffer.getShort()
            }
        }

        fun toArray(): ShortArray = samples.copyOf(size)
    }

    private companion object {
        const val SAMPLE_RATE = 44_100
        const val CHANNELS = 2
        const val CHUNK_FRAMES = 1_024
        const val FREQUENCY = 440.0
        const val AMPLITUDE = 16_000.0
        val FORMAT = AudioProcessor.AudioFormat(SAMPLE_RATE, CHANNELS, C.ENCODING_PCM_16BIT)
        val EMPTY: ByteBuffer = ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
    }
}
