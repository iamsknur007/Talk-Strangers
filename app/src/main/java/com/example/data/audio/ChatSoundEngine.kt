package com.example.data.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Lightweight, zero-asset acoustic notification chime synthesizer matching TalkStrangers Web Audio chimes:
 * - Incoming message: warm two-note marimba chime (D5 -> A5)
 * - Outgoing message: subtle crisp sent pop
 * - Match connected: ascending three-note arpeggio (C5 -> E5 -> G5)
 */
class ChatSoundEngine {
    private val sampleRate = 22050
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "TalkStranges-ChatChime").apply { isDaemon = true }
    }

    @Volatile
    private var lastIncomingMs = 0L

    private val incomingPcm: ShortArray by lazy {
        synthesizeSequence(
            durationSec = 0.34,
            notes = listOf(
                ToneNote(freqHz = 587.33, startSec = 0.0, decay = 13.0, amp = 0.28),
                ToneNote(freqHz = 880.00, startSec = 0.085, decay = 11.0, amp = 0.24)
            )
        )
    }

    private val outgoingPcm: ShortArray by lazy {
        synthesizeSequence(
            durationSec = 0.11,
            notes = listOf(
                ToneNote(freqHz = 520.0, startSec = 0.0, decay = 34.0, amp = 0.14)
            )
        )
    }

    private val matchPcm: ShortArray by lazy {
        synthesizeSequence(
            durationSec = 0.48,
            notes = listOf(
                ToneNote(freqHz = 523.25, startSec = 0.0, decay = 10.5, amp = 0.24),
                ToneNote(freqHz = 659.25, startSec = 0.09, decay = 10.5, amp = 0.24),
                ToneNote(freqHz = 783.99, startSec = 0.18, decay = 8.5, amp = 0.26)
            )
        )
    }

    private val mentionPcm: ShortArray by lazy {
        synthesizeSequence(
            durationSec = 0.42,
            notes = listOf(
                ToneNote(freqHz = 659.25, startSec = 0.0, decay = 12.0, amp = 0.28),
                ToneNote(freqHz = 880.00, startSec = 0.075, decay = 11.0, amp = 0.28),
                ToneNote(freqHz = 1046.50, startSec = 0.15, decay = 9.5, amp = 0.30)
            )
        )
    }

    private val pttDownPcm: ShortArray by lazy {
        synthesizeSequence(
            durationSec = 0.085,
            notes = listOf(
                ToneNote(freqHz = 620.0, startSec = 0.0, decay = 36.0, amp = 0.12),
                ToneNote(freqHz = 830.0, startSec = 0.028, decay = 34.0, amp = 0.13)
            )
        )
    }

    private val pttUpPcm: ShortArray by lazy {
        synthesizeSequence(
            durationSec = 0.075,
            notes = listOf(
                ToneNote(freqHz = 640.0, startSec = 0.0, decay = 40.0, amp = 0.10),
                ToneNote(freqHz = 480.0, startSec = 0.025, decay = 38.0, amp = 0.10)
            )
        )
    }

    fun playIncomingChime() {
        val now = System.currentTimeMillis()
        if (now - lastIncomingMs < 260L) return
        lastIncomingMs = now
        playPcmAsync(incomingPcm, sleepMs = 360L)
    }

    fun playMentionChime() {
        lastIncomingMs = System.currentTimeMillis()
        playPcmAsync(mentionPcm, sleepMs = 440L)
    }

    fun playOutgoingTick() {
        playPcmAsync(outgoingPcm, sleepMs = 130L)
    }

    fun playMatchChime() {
        playPcmAsync(matchPcm, sleepMs = 500L)
    }

    fun playPttChirp(pressed: Boolean) {
        playPcmAsync(if (pressed) pttDownPcm else pttUpPcm, sleepMs = 95L)
    }

    fun release() {
        runCatching { executor.shutdownNow() }
    }

    private fun playPcmAsync(samples: ShortArray, sleepMs: Long) {
        if (executor.isShutdown) return
        runCatching {
            executor.execute {
                var track: AudioTrack? = null
                try {
                    val byteLen = samples.size * 2
                    track = AudioTrack.Builder()
                        .setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_INSTANT)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build()
                        )
                        .setAudioFormat(
                            AudioFormat.Builder()
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setSampleRate(sampleRate)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                .build()
                        )
                        .setBufferSizeInBytes(byteLen.coerceAtLeast(1024))
                        .setTransferMode(AudioTrack.MODE_STATIC)
                        .build()

                    if (track.state == AudioTrack.STATE_INITIALIZED) {
                        track.write(samples, 0, samples.size)
                        track.play()
                        Thread.sleep(sleepMs)
                    }
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                } catch (_: Throwable) {
                    // Ignore audio hardware unavailability (e.g. headless JVM tests)
                } finally {
                    runCatching {
                        track?.stop()
                        track?.release()
                    }
                }
            }
        }
    }

    private data class ToneNote(
        val freqHz: Double,
        val startSec: Double,
        val decay: Double,
        val amp: Double,
    )

    private fun synthesizeSequence(durationSec: Double, notes: List<ToneNote>): ShortArray {
        val totalFrames = (sampleRate * durationSec).toInt().coerceAtLeast(64)
        val out = ShortArray(totalFrames)
        for (i in 0 until totalFrames) {
            val t = i.toDouble() / sampleRate.toDouble()
            var sample = 0.0
            for (n in notes) {
                val dt = t - n.startSec
                if (dt >= 0.0) {
                    val attack = (dt / 0.008).coerceAtMost(1.0)
                    val env = attack * exp(-dt * n.decay)
                    // Fundamental + gentle octave harmonic for warm marimba timbre
                    val wave = sin(2.0 * PI * n.freqHz * dt) + 0.22 * sin(2.0 * PI * (n.freqHz * 2.0) * dt)
                    sample += wave * env * n.amp
                }
            }
            val clamped = sample.coerceIn(-0.88, 0.88)
            out[i] = (clamped * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }
}
