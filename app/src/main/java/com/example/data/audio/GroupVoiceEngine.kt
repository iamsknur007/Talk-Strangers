package com.example.data.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import com.example.data.VoiceAudioRoute
import com.example.data.VoicePitchPreset
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Low-latency opt-in VoIP capture, DSP (AEC/NS/AGC + 85 Hz HPF + adaptive VAD + optional pitch disguise),
 * multi-speaker jitter-buffer mixer (up to 6 simultaneous speakers), and communication device router.
 *
 * Strictly zero microphone activation until [setCaptureActive] is explicitly enabled after runtime permission.
 */
class GroupVoiceEngine(
    context: Context,
    private val onEncodedVoiceFrame: (adpcmBytes: ByteArray, rmsLevel: Float) -> Unit,
    private val onLocalSpeakingChanged: (speaking: Boolean, level: Float) -> Unit,
    private val onPeerLevelsUpdated: (Map<String, Float>) -> Unit,
) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(AudioManager::class.java)

    @Volatile
    private var sessionJoined: Boolean = false

    @Volatile
    private var captureDesired: Boolean = false

    @Volatile
    private var transmittingAllowed: Boolean = false

    @Volatile
    private var cleanAudioEnabled: Boolean = true

    @Volatile
    private var pushToTalkMode: Boolean = false

    @Volatile
    private var pitchPreset: VoicePitchPreset = VoicePitchPreset.NATURAL

    @Volatile
    private var isDeafened: Boolean = false

    @Volatile
    private var desiredRoute: VoiceAudioRoute = VoicePitchRouteDefault

    private var captureThread: Thread? = null
    private var playbackThread: Thread? = null

    @Volatile
    private var captureRunning: Boolean = false

    @Volatile
    private var playbackRunning: Boolean = false

    private val peerStreams = ConcurrentHashMap<String, PeerJitterStream>()
    private val peerVolumes = ConcurrentHashMap<String, Float>()
    private val mutedPeers = ConcurrentHashMap.newKeySet<String>()

    private var savedAudioMode: Int = AudioManager.MODE_NORMAL

    companion object {
        private val VoicePitchRouteDefault = VoiceAudioRoute.SPEAKER
    }

    /**
     * Bounded circular PCM ring buffer for a single remote speaker (~720 ms max capacity at 12 kHz)
     * with adaptive 2-frame pre-buffer (120 ms) and ADPCM de-hiss post-filtering.
     */
    private class PeerJitterStream {
        private val capacitySamples = ImaAdpcmCodec.FRAME_SAMPLES * 12 // 8640 samples = 720 ms
        private val ring = ShortArray(capacitySamples)
        private val postFilter = VoicePlaybackPostFilter(ImaAdpcmCodec.SAMPLE_RATE_HZ)
        private var readIdx = 0
        private var writeIdx = 0
        private var buffered = 0
        private var priming = true
        var lastSeq: Int = -1
        var lastPacketAtMs: Long = 0L
        var smoothedLevel: Float = 0f

        @Synchronized
        fun pushFrame(seq: Int, samples: ShortArray, nowMs: Long) {
            if (lastSeq >= 0 && seq <= lastSeq && (lastSeq - seq) < 2000) {
                return
            }
            lastSeq = seq
            lastPacketAtMs = nowMs

            // Strip ADPCM high-frequency step quantization hiss (> 4.1 kHz) and sub-bass DC drift (< 105 Hz)
            postFilter.processInPlace(samples, samples.size)

            val n = samples.size
            // Drop oldest frame if jitter buffer overflows to bound latency < 360 ms
            val maxBufferedAllowed = ImaAdpcmCodec.FRAME_SAMPLES * 6
            if (buffered + n > maxBufferedAllowed) {
                val drop = (buffered + n) - (ImaAdpcmCodec.FRAME_SAMPLES * 3)
                if (drop > 0 && drop <= buffered) {
                    readIdx = (readIdx + drop) % capacitySamples
                    buffered -= drop
                }
            }
            for (i in 0 until n) {
                ring[writeIdx] = samples[i]
                writeIdx = (writeIdx + 1) % capacitySamples
            }
            buffered = (buffered + n).coerceAtMost(capacitySamples)
            if (priming && buffered >= ImaAdpcmCodec.FRAME_SAMPLES * 2) {
                priming = false
            }
        }

        @Synchronized
        fun pullFrame(dest: ShortArray): Float {
            val n = dest.size
            if (priming || buffered < n) {
                if (buffered == 0) {
                    priming = true
                }
                dest.fill(0)
                smoothedLevel *= 0.65f
                if (smoothedLevel < 0.005f) smoothedLevel = 0f
                return smoothedLevel
            }
            var sumSq = 0.0
            for (i in 0 until n) {
                val s = ring[readIdx]
                dest[i] = s
                readIdx = (readIdx + 1) % capacitySamples
                val norm = s / 32768.0
                sumSq += norm * norm
            }
            buffered -= n
            if (buffered == 0) {
                priming = true
            }
            val rms = sqrt(sumSq / n.toDouble()).toFloat()
            val scaled = (rms * 4.2f).coerceIn(0f, 1f)
            smoothedLevel = smoothedLevel * 0.45f + scaled * 0.55f
            return smoothedLevel
        }
    }

    @Synchronized
    fun joinSession(initialRoute: VoiceAudioRoute = desiredRoute) {
        if (sessionJoined) return
        sessionJoined = true
        desiredRoute = initialRoute
        runCatching {
            savedAudioMode = audioManager?.mode ?: AudioManager.MODE_NORMAL
            audioManager?.mode = AudioManager.MODE_IN_COMMUNICATION
        }
        applyAudioRoute(initialRoute)
        startPlaybackMixer()
    }

    @Synchronized
    fun leaveSession() {
        sessionJoined = false
        captureDesired = false
        transmittingAllowed = false
        stopCaptureInternal()
        stopPlaybackInternal()
        peerStreams.clear()
        restoreCommunicationAudioMode()
    }

    @Synchronized
    fun setCaptureActive(shouldCapture: Boolean, shouldTransmit: Boolean) {
        captureDesired = shouldCapture
        transmittingAllowed = shouldCapture && shouldTransmit
        if (!sessionJoined) return
        if (shouldCapture) {
            if (!captureRunning) {
                startCaptureWorker()
            }
        } else {
            stopCaptureInternal()
            onLocalSpeakingChanged(false, 0f)
        }
    }

    fun setTransmittingAllowed(allowed: Boolean) {
        transmittingAllowed = captureDesired && allowed
        if (!transmittingAllowed) {
            onLocalSpeakingChanged(false, 0f)
        }
    }

    fun setPushToTalkMode(isPtt: Boolean) {
        pushToTalkMode = isPtt
    }

    fun setCleanAudio(enabled: Boolean) {
        cleanAudioEnabled = enabled
    }

    fun setPitchDisguise(preset: VoicePitchPreset) {
        pitchPreset = preset
    }

    fun setDeafened(deafened: Boolean) {
        isDeafened = deafened
    }

    fun setPeerLocalMute(peerId: String, muted: Boolean) {
        if (muted) mutedPeers.add(peerId) else mutedPeers.remove(peerId)
    }

    fun setPeerLocalVolume(peerId: String, volume: Float) {
        peerVolumes[peerId] = volume.coerceIn(0f, 1.5f)
    }

    fun removePeer(peerId: String) {
        peerStreams.remove(peerId)
    }

    fun onEncryptedVoiceFrameDecoded(senderId: String, seq: Int, adpcmBytes: ByteArray): Float {
        if (!sessionJoined || isDeafened) return 0f
        val decoded = ImaAdpcmCodec.decodeFrame(adpcmBytes) ?: return 0f
        val stream = peerStreams.getOrPut(senderId) { PeerJitterStream() }
        stream.pushFrame(seq = seq, samples = decoded.samples, nowMs = System.currentTimeMillis())
        return (decoded.rms * 4.2f).coerceIn(0f, 1f)
    }

    fun availableRoutes(): List<VoiceAudioRoute> {
        val am = audioManager ?: return listOf(VoiceAudioRoute.SPEAKER, VoiceAudioRoute.EARPIECE)
        val hasHeadset = runCatching {
            am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { info ->
                info.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    info.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    info.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                    info.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    info.type == AudioDeviceInfo.TYPE_BLE_HEADSET
            }
        }.getOrDefault(false)
        return buildList {
            add(VoiceAudioRoute.SPEAKER)
            add(VoiceAudioRoute.EARPIECE)
            if (hasHeadset) add(VoiceAudioRoute.HEADSET)
        }
    }

    @Synchronized
    fun applyAudioRoute(route: VoiceAudioRoute): VoiceAudioRoute {
        desiredRoute = route
        val am = audioManager ?: return route
        if (!sessionJoined) return route

        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val devices = am.availableCommunicationDevices
                val targetDevice = when (route) {
                    VoiceAudioRoute.HEADSET -> devices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                            it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                            it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                            it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
                    }
                    VoiceAudioRoute.EARPIECE -> devices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                    }
                    VoiceAudioRoute.SPEAKER -> devices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                    }
                } ?: devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }

                if (targetDevice != null) {
                    am.setCommunicationDevice(targetDevice)
                }
            } else {
                @Suppress("DEPRECATION")
                am.isSpeakerphoneOn = (route == VoiceAudioRoute.SPEAKER)
            }
        }
        return desiredRoute
    }

    private fun restoreCommunicationAudioMode() {
        val am = audioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                am.clearCommunicationDevice()
            } else {
                @Suppress("DEPRECATION")
                am.isSpeakerphoneOn = false
            }
            am.mode = savedAudioMode
        }
    }

    @Synchronized
    private fun startCaptureWorker() {
        if (captureRunning) return
        captureRunning = true
        captureThread = Thread({
            runCaptureLoop()
        }, "TalkStrangers-VoiceCapture").apply {
            isDaemon = true
            priority = Thread.MAX_PRIORITY
            start()
        }
    }

    @Synchronized
    private fun stopCaptureInternal() {
        captureRunning = false
        captureThread?.interrupt()
        captureThread = null
    }

    @Synchronized
    private fun startPlaybackMixer() {
        if (playbackRunning) return
        playbackRunning = true
        playbackThread = Thread({
            runPlaybackLoop()
        }, "TalkStrangers-VoicePlayback").apply {
            isDaemon = true
            priority = Thread.MAX_PRIORITY
            start()
        }
    }

    @Synchronized
    private fun stopPlaybackInternal() {
        playbackRunning = false
        playbackThread?.interrupt()
        playbackThread = null
    }

    @SuppressLint("MissingPermission")
    private fun runCaptureLoop() {
        val sampleRate = ImaAdpcmCodec.SAMPLE_RATE_HZ
        val frameSamples = ImaAdpcmCodec.FRAME_SAMPLES
        val minBuf = runCatching {
            AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
        }.getOrDefault(frameSamples * 4)

        if (minBuf <= 0) {
            captureRunning = false
            return
        }

        val record = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                (minBuf * 2).coerceAtLeast(frameSamples * 6)
            )
        }.getOrNull()

        if (record == null || record.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { record?.release() }
            captureRunning = false
            return
        }

        val sessionId = record.audioSessionId
        val aec = runCatching {
            if (AcousticEchoCanceler.isAvailable()) {
                AcousticEchoCanceler.create(sessionId)?.apply { enabled = true }
            } else null
        }.getOrNull()
        val ns = runCatching {
            if (NoiseSuppressor.isAvailable()) {
                NoiseSuppressor.create(sessionId)?.apply { enabled = cleanAudioEnabled }
            } else null
        }.getOrNull()
        // Disable hardware AGC when spectral Voice Isolation is active so the phone HAL never pumps up
        // background room/fan noise during pauses — HumanVoiceIsolator applies speech-gated vocal leveling instead.
        val agc = runCatching {
            if (AutomaticGainControl.isAvailable()) {
                AutomaticGainControl.create(sessionId)?.apply { enabled = !cleanAudioEnabled }
            } else null
        }.getOrNull()

        val encState = ImaAdpcmCodec.EncoderState()
        val voiceIsolator = HumanVoiceIsolator(sampleRate)
        val pitchShifter = GranularPitchShifter(sampleRate)
        val rawFrame = ShortArray(frameSamples)

        var lastSpeakingReported = false
        var appliedCleanToggle = cleanAudioEnabled
        var wasTransmitting = false

        try {
            record.startRecording()

            while (captureRunning && sessionJoined && !Thread.currentThread().isInterrupted) {
                var offset = 0
                while (offset < frameSamples && captureRunning) {
                    val read = record.read(rawFrame, offset, frameSamples - offset)
                    if (read <= 0) break
                    offset += read
                }
                if (offset < frameSamples) continue

                val cleanNow = cleanAudioEnabled
                if (cleanNow != appliedCleanToggle) {
                    appliedCleanToggle = cleanNow
                    runCatching { ns?.enabled = cleanNow }
                    runCatching { agc?.enabled = !cleanNow }
                    if (cleanNow) {
                        voiceIsolator.reset()
                    }
                }

                val isPtt = pushToTalkMode
                if (!transmittingAllowed) {
                    // Keep calibrating the room's background noise spectrum passively while PTT button is idle
                    // so the very first word spoken on Hold-to-Talk already has an accurate noise profile!
                    if (cleanNow && isPtt) {
                        voiceIsolator.processFrameInPlace(rawFrame, frameSamples, isPushToTalk = false)
                    } else if (wasTransmitting) {
                        voiceIsolator.reset()
                    }
                    wasTransmitting = false
                    encState.reset()
                    if (lastSpeakingReported) {
                        lastSpeakingReported = false
                        onLocalSpeakingChanged(false, 0f)
                    }
                    continue
                }
                wasTransmitting = true

                // 1) STFT Spectral Wiener Voice Isolation & Multi-Feature Human Voice Detection
                val voiceActive: Boolean
                val cleanRms: Float
                if (cleanNow) {
                    val result = voiceIsolator.processFrameInPlace(
                        pcm = rawFrame,
                        count = frameSamples,
                        isPushToTalk = isPtt
                    )
                    voiceActive = result.isHumanSpeech
                    cleanRms = result.cleanRms
                } else {
                    var sumSq = 0.0
                    for (i in 0 until frameSamples) {
                        val norm = rawFrame[i] / 32768.0
                        sumSq += norm * norm
                    }
                    cleanRms = sqrt(sumSq / frameSamples.toDouble()).toFloat()
                    voiceActive = isPtt || cleanRms >= 0.008f
                }

                val uiLevel = if (voiceActive) (cleanRms * 5.0f).coerceIn(0.06f, 1f) else 0f
                if (voiceActive != lastSpeakingReported || voiceActive) {
                    lastSpeakingReported = voiceActive
                    onLocalSpeakingChanged(voiceActive, uiLevel)
                }

                // 2) Pre-encryption Pitch Disguise (raw voice never transmitted when disguised)
                val activePreset = pitchPreset
                if (activePreset != VoicePitchPreset.NATURAL) {
                    pitchShifter.processInPlace(rawFrame, frameSamples, activePreset.ratio)
                }

                // 3) Transmit encrypted ADPCM frame only when human speech is present (or PTT held with isolated speech)
                if (voiceActive || (isPtt && cleanRms >= 0.0025f)) {
                    val encoded = ImaAdpcmCodec.encodeFrame(rawFrame, encState)
                    onEncodedVoiceFrame(encoded, uiLevel)
                } else {
                    encState.reset()
                }
            }
        } catch (_: InterruptedException) {
            // Normal teardown
        } catch (_: Exception) {
            // Hardware unavailable or revoked mid-stream
        } finally {
            captureRunning = false
            runCatching { aec?.release() }
            runCatching { ns?.release() }
            runCatching { agc?.release() }
            runCatching {
                if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    record.stop()
                }
                record.release()
            }
        }
    }

    private fun runPlaybackLoop() {
        val sampleRate = ImaAdpcmCodec.SAMPLE_RATE_HZ
        val frameSamples = ImaAdpcmCodec.FRAME_SAMPLES
        val minBuf = runCatching {
            AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
        }.getOrDefault(frameSamples * 4)

        if (minBuf <= 0) {
            playbackRunning = false
            return
        }

        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes((minBuf * 2).coerceAtLeast(frameSamples * 4))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        }.getOrNull()

        if (track == null || track.state != AudioTrack.STATE_INITIALIZED) {
            runCatching { track?.release() }
            playbackRunning = false
            return
        }

        val mixAccum = IntArray(frameSamples)
        val peerScratch = ShortArray(frameSamples)
        val outFrame = ShortArray(frameSamples)
        var levelTick = 0

        try {
            track.play()
            while (playbackRunning && sessionJoined && !Thread.currentThread().isInterrupted) {
                mixAccum.fill(0)
                val nowMs = System.currentTimeMillis()
                val levelsSnapshot = HashMap<String, Float>()

                val iterator = peerStreams.entries.iterator()
                while (iterator.hasNext()) {
                    val (peerId, stream) = iterator.next()
                    if (nowMs - stream.lastPacketAtMs > 45_000L) {
                        iterator.remove()
                        continue
                    }
                    val level = stream.pullFrame(peerScratch)
                    val locallyMuted = mutedPeers.contains(peerId)
                    val gain = if (isDeafened || locallyMuted) 0f else (peerVolumes[peerId] ?: 1.0f)

                    if (level > 0.015f && !locallyMuted && !isDeafened) {
                        levelsSnapshot[peerId] = level
                    }

                    if (gain > 0.001f) {
                        for (i in 0 until frameSamples) {
                            val s = peerScratch[i].toInt()
                            if (s != 0) {
                                mixAccum[i] += (s * gain).roundToInt()
                            }
                        }
                    }
                }

                // Soft-clipping limiter across up to 6 concurrent speakers
                for (i in 0 until frameSamples) {
                    val v = mixAccum[i]
                    val limited = when {
                        v > 28000 -> 28000 + ((v - 28000) / 4).coerceAtMost(4767)
                        v < -28000 -> -28000 + ((v + 28000) / 4).coerceAtLeast(-4768)
                        else -> v
                    }
                    outFrame[i] = limited.coerceIn(-32768, 32767).toShort()
                }

                track.write(outFrame, 0, frameSamples)

                levelTick++
                if (levelTick >= 2) { // Update UI speaking meters every ~120 ms
                    levelTick = 0
                    onPeerLevelsUpdated(levelsSnapshot)
                }
            }
        } catch (_: InterruptedException) {
            // Normal teardown
        } catch (_: Exception) {
            // Ignore audio hardware routing transitions
        } finally {
            playbackRunning = false
            runCatching {
                track.pause()
                track.flush()
                track.release()
            }
        }
    }
}
