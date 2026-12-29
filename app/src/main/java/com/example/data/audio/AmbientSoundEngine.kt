package com.example.data.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.example.data.AmbientSound
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Zero-permission, zero-asset procedural acoustic synthesizer for synced room atmospheres.
 * Generates warm organic PCM 16-bit audio streams (Monsoon Rain, Midnight Train, Vinyl Warmth)
 * with smooth gain ramping to avoid clicks or harsh digital artifacts.
 */
class AmbientSoundEngine {
    @Volatile
    private var targetSound: AmbientSound = AmbientSound.NONE

    @Volatile
    private var isMuted: Boolean = false

    @Volatile
    private var isDucked: Boolean = false

    @Volatile
    private var running: Boolean = false

    private var workerThread: Thread? = null

    @Synchronized
    fun updateState(sound: AmbientSound, muted: Boolean, ducked: Boolean = false) {
        targetSound = sound
        isMuted = muted
        isDucked = ducked
        val shouldPlay = sound != AmbientSound.NONE && !muted
        if (shouldPlay && !running) {
            startEngine()
        }
    }

    @Synchronized
    private fun startEngine() {
        if (running) return
        running = true
        workerThread = Thread({
            runAudioLoop()
        }, "TalkStranges-AmbientAudio").apply {
            isDaemon = true
            start()
        }
    }

    @Synchronized
    fun release() {
        targetSound = AmbientSound.NONE
        running = false
        workerThread?.interrupt()
        workerThread = null
    }

    private fun runAudioLoop() {
        val sampleRate = 22050
        val minBuf = runCatching {
            AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
        }.getOrDefault(4096)

        if (minBuf <= 0) {
            running = false
            return
        }

        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf.coerceAtLeast(4096))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        }.getOrNull()

        if (track == null || track.state != AudioTrack.STATE_INITIALIZED) {
            runCatching { track?.release() }
            running = false
            return
        }

        runCatching { track.play() }

        val chunkFrames = 1024
        val buffer = ShortArray(chunkFrames)
        val rng = Random(System.nanoTime())

        // Paul Kellet pink noise state
        var b0 = 0.0
        var b1 = 0.0
        var b2 = 0.0
        var brown = 0.0
        var lowPass = 0.0
        var dropletEnv = 0.0
        var crackleEnv = 0.0

        var masterGain = 0.0
        var activePreset = targetSound
        var presetGain = 1.0
        var sampleCounter = 0L

        try {
            while (running && !Thread.currentThread().isInterrupted) {
                val desiredSound = targetSound
                val wantSilence = desiredSound == AmbientSound.NONE || isMuted
                val desiredMaster = when {
                    wantSilence -> 0.0
                    isDucked -> 0.28
                    else -> 1.0
                }

                for (i in 0 until chunkFrames) {
                    // Smooth 350ms master gain ramp
                    masterGain += (desiredMaster - masterGain) * 0.00035

                    // Smooth preset cross-fade if preset switched mid-stream
                    if (activePreset != desiredSound && desiredSound != AmbientSound.NONE) {
                        presetGain -= 0.0006
                        if (presetGain <= 0.01) {
                            activePreset = desiredSound
                            presetGain = 0.01
                        }
                    } else if (presetGain < 1.0) {
                        presetGain = (presetGain + 0.0006).coerceAtMost(1.0)
                    }

                    val white = rng.nextDouble(-1.0, 1.0)
                    b0 = 0.99765 * b0 + white * 0.0990460
                    b1 = 0.96300 * b1 + white * 0.2965164
                    b2 = 0.57000 * b2 + white * 1.0526913
                    val pink = (b0 + b1 + b2 + white * 0.1848) * 0.18
                    brown = ((brown + 0.025 * white) / 1.025).coerceIn(-1.0, 1.0)

                    val t = sampleCounter.toDouble() / sampleRate.toDouble()
                    sampleCounter++

                    val rawSample = when (activePreset) {
                        AmbientSound.RAIN -> {
                            // Gentle monsoon swell + soft pattering raindrop resonance
                            val swell = 0.82 + 0.18 * sin(2.0 * PI * 0.11 * t)
                            if (rng.nextDouble() < 0.0022) {
                                dropletEnv = rng.nextDouble(0.18, 0.45)
                            }
                            dropletEnv *= 0.986
                            val droplet = dropletEnv * white * 0.45
                            lowPass += 0.28 * ((pink * swell + droplet) - lowPass)
                            lowPass * 0.34
                        }

                        AmbientSound.TRAIN -> {
                            // Warm sleeping-car rumble + rhythmic rail joint cadence ("da-dum ... da-dum")
                            val cycle = t % 1.42
                            val hit1 = if (cycle in 0.0..0.14) exp(-cycle * 28.0) else 0.0
                            val hit2 = if (cycle in 0.22..0.38) exp(-(cycle - 0.22) * 26.0) else 0.0
                            val clack = (hit1 * 0.55 + hit2 * 0.42) * (pink * 0.8 + brown * 0.6)
                            val sway = 0.88 + 0.12 * sin(2.0 * PI * 0.35 * t)
                            (brown * 0.44 * sway) + clack * 0.38
                        }

                        AmbientSound.VINYL -> {
                            // Intimate warm lo-fi room hum + organic vinyl dust crackles
                            if (rng.nextDouble() < 0.0011) {
                                crackleEnv = rng.nextDouble(0.22, 0.65)
                            }
                            crackleEnv *= 0.94
                            val dust = crackleEnv * (white * 0.6 + pink * 0.4)
                            val warmHum = sin(2.0 * PI * 110.0 * t) * 0.015 +
                                sin(2.0 * PI * 164.81 * t) * 0.011
                            lowPass += 0.14 * (pink - lowPass)
                            (lowPass * 0.22) + (brown * 0.16) + dust * 0.32 + warmHum
                        }

                        AmbientSound.NONE -> 0.0
                    }

                    val out = (rawSample * masterGain * presetGain).coerceIn(-0.85, 0.85)
                    buffer[i] = (out * Short.MAX_VALUE).toInt().toShort()
                }

                track.write(buffer, 0, chunkFrames)

                if (wantSilence && masterGain < 0.002) {
                    break
                }
            }
        } catch (_: InterruptedException) {
            // Normal shutdown
        } catch (_: Exception) {
            // Ignore audio hardware disconnects gracefully
        } finally {
            running = false
            runCatching {
                track.pause()
                track.flush()
                track.release()
            }
        }
    }
}
