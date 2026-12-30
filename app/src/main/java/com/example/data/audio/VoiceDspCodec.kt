package com.example.data.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Cross-platform self-synchronizing 12 kHz IMA-ADPCM voice frame codec (364 bytes per 60 ms / 720 samples),
 * real-time STFT Spectral Human Voice Isolator & Noise Suppressor, receiver ADPCM de-hiss filter,
 * and dual-head raised-cosine granular pitch disguise processor.
 *
 * Byte-for-byte wire-compatible with Web `encodeImaAdpcmFrame` / `decodeImaAdpcmFrame`.
 */
object ImaAdpcmCodec {
    const val SAMPLE_RATE_HZ = 12000
    const val FRAME_SAMPLES = 720 // 60 ms @ 12 kHz
    const val FRAME_BYTES = 4 + (FRAME_SAMPLES / 2) // 364 bytes

    private val INDEX_TABLE = intArrayOf(
        -1, -1, -1, -1, 2, 4, 6, 8,
        -1, -1, -1, -1, 2, 4, 6, 8
    )

    private val STEP_TABLE = intArrayOf(
        7, 8, 9, 10, 11, 12, 13, 14, 16, 17,
        19, 21, 23, 25, 28, 31, 34, 37, 41, 45,
        50, 55, 60, 66, 73, 80, 88, 97, 107, 118,
        130, 143, 157, 173, 190, 209, 230, 253, 279, 307,
        337, 371, 408, 449, 494, 544, 598, 658, 724, 796,
        876, 963, 1060, 1166, 1282, 1411, 1552, 1707, 1878, 2066,
        2272, 2499, 2749, 3024, 3327, 3660, 4026, 4428, 4871, 5358,
        5894, 6484, 7132, 7845, 8630, 9493, 10442, 11487, 12635, 13899,
        15289, 16818, 18500, 20350, 22385, 24623, 27086, 29794, 32767
    )

    class EncoderState(
        var predictor: Int = 0,
        var stepIndex: Int = 0,
    ) {
        fun reset() {
            predictor = 0
            stepIndex = 0
        }
    }

    data class DecodedFrame(
        val samples: ShortArray,
        val rms: Float,
    )

    fun encodeFrame(pcmSamples: ShortArray, state: EncoderState): ByteArray {
        require(pcmSamples.size >= FRAME_SAMPLES) { "Expected at least $FRAME_SAMPLES PCM samples" }
        var predictor = state.predictor.coerceIn(-32768, 32767)
        var stepIndex = state.stepIndex.coerceIn(0, 88)

        val out = ByteArray(FRAME_BYTES)
        out[0] = (predictor and 0xFF).toByte()
        out[1] = ((predictor shr 8) and 0xFF).toByte()
        out[2] = (stepIndex and 0xFF).toByte()
        out[3] = 0

        var packedLowNibble = 0
        for (i in 0 until FRAME_SAMPLES) {
            val sample = pcmSamples[i].toInt()
            val step = STEP_TABLE[stepIndex]
            var diff = sample - predictor
            var code = 0
            if (diff < 0) {
                code = 8
                diff = -diff
            }
            var vpdiff = step shr 3
            if (diff >= step) {
                code = code or 4
                diff -= step
                vpdiff += step
            }
            val halfStep = step shr 1
            if (diff >= halfStep) {
                code = code or 2
                diff -= halfStep
                vpdiff += halfStep
            }
            val quarterStep = step shr 2
            if (diff >= quarterStep) {
                code = code or 1
                vpdiff += quarterStep
            }

            if ((code and 8) != 0) {
                predictor -= vpdiff
            } else {
                predictor += vpdiff
            }
            predictor = predictor.coerceIn(-32768, 32767)

            stepIndex = (stepIndex + INDEX_TABLE[code]).coerceIn(0, 88)

            if ((i and 1) == 0) {
                packedLowNibble = code and 0x0F
            } else {
                out[4 + (i shr 1)] = (packedLowNibble or ((code and 0x0F) shl 4)).toByte()
            }
        }

        state.predictor = predictor
        state.stepIndex = stepIndex
        return out
    }

    fun decodeFrame(bytes: ByteArray): DecodedFrame? {
        if (bytes.size < FRAME_BYTES) return null
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        var predictor = b0 or (b1 shl 8)
        if ((predictor and 0x8000) != 0) {
            predictor -= 0x10000
        }
        var stepIndex = (bytes[2].toInt() and 0xFF).coerceIn(0, 88)

        val out = ShortArray(FRAME_SAMPLES)
        var sumSq = 0.0
        for (i in 0 until FRAME_SAMPLES) {
            val rawByte = bytes[4 + (i shr 1)].toInt() and 0xFF
            val code = if ((i and 1) == 0) (rawByte and 0x0F) else ((rawByte ushr 4) and 0x0F)
            val step = STEP_TABLE[stepIndex]
            var vpdiff = step shr 3
            if ((code and 4) != 0) vpdiff += step
            if ((code and 2) != 0) vpdiff += step shr 1
            if ((code and 1) != 0) vpdiff += step shr 2

            if ((code and 8) != 0) {
                predictor -= vpdiff
            } else {
                predictor += vpdiff
            }
            predictor = predictor.coerceIn(-32768, 32767)
            stepIndex = (stepIndex + INDEX_TABLE[code]).coerceIn(0, 88)

            out[i] = predictor.toShort()
            val norm = predictor / 32768.0
            sumSq += norm * norm
        }
        val rms = sqrt(sumSq / FRAME_SAMPLES.toDouble()).toFloat()
        return DecodedFrame(samples = out, rms = rms)
    }
}

/**
 * 2nd-order Butterworth Biquad filter (Direct Form II Transposed) for vocal band isolation
 * and receiver ADPCM de-quantization smoothing.
 */
class BiquadFilter private constructor(
    private val b0: Float,
    private val b1: Float,
    private val b2: Float,
    private val a1: Float,
    private val a2: Float,
) {
    private var z1: Float = 0f
    private var z2: Float = 0f

    fun reset() {
        z1 = 0f
        z2 = 0f
    }

    fun process(x: Float): Float {
        val y = b0 * x + z1
        z1 = b1 * x - a1 * y + z2
        z2 = b2 * x - a2 * y
        return y
    }

    fun processShortBufferInPlace(pcm: ShortArray, count: Int) {
        for (i in 0 until count) {
            val x = pcm[i] / 32768f
            val y = process(x).coerceIn(-0.999f, 0.999f)
            pcm[i] = (y * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
        }
    }

    companion object {
        fun highPassButterworth(cutoffHz: Double, sampleRateHz: Int, q: Double = 0.70710678): BiquadFilter {
            val safeCutoff = cutoffHz.coerceIn(20.0, sampleRateHz * 0.45)
            val w0 = 2.0 * PI * safeCutoff / sampleRateHz.toDouble()
            val cosW0 = cos(w0)
            val sinW0 = sin(w0)
            val alpha = sinW0 / (2.0 * q)
            val a0 = 1.0 + alpha
            val b0 = ((1.0 + cosW0) * 0.5) / a0
            val b1 = -(1.0 + cosW0) / a0
            val b2 = ((1.0 + cosW0) * 0.5) / a0
            val a1 = (-2.0 * cosW0) / a0
            val a2 = (1.0 - alpha) / a0
            return BiquadFilter(b0.toFloat(), b1.toFloat(), b2.toFloat(), a1.toFloat(), a2.toFloat())
        }

        fun lowPassButterworth(cutoffHz: Double, sampleRateHz: Int, q: Double = 0.70710678): BiquadFilter {
            val safeCutoff = cutoffHz.coerceIn(200.0, sampleRateHz * 0.47)
            val w0 = 2.0 * PI * safeCutoff / sampleRateHz.toDouble()
            val cosW0 = cos(w0)
            val sinW0 = sin(w0)
            val alpha = sinW0 / (2.0 * q)
            val a0 = 1.0 + alpha
            val b0 = ((1.0 - cosW0) * 0.5) / a0
            val b1 = (1.0 - cosW0) / a0
            val b2 = ((1.0 - cosW0) * 0.5) / a0
            val a1 = (-2.0 * cosW0) / a0
            val a2 = (1.0 - alpha) / a0
            return BiquadFilter(b0.toFloat(), b1.toFloat(), b2.toFloat(), a1.toFloat(), a2.toFloat())
        }
    }
}

/**
 * Real-time STFT Spectral Wiener Noise Suppressor + Multi-Feature Human Voice Activity Detector.
 *
 * Pipeline:
 * 1. Cascaded 2nd-order Butterworth vocal band-pass filter (115 Hz HPF + 4200 Hz LPF) removes AC/fan
 *    rumble (< 115 Hz), desk thumps, and ultrasonic/high-frequency hiss (> 4200 Hz).
 * 2. 256-point (21.3 ms @ 12 kHz) 50%-overlapping sine-windowed STFT (COLA: sin^2 + cos^2 === 1).
 * 3. Per-bin adaptive minimum-statistics / MCRA background noise PSD tracker locks onto stationary
 *    room/fan/street noise without learning human speech harmonics.
 * 4. Multi-feature Human Voice Classifier evaluates vocal-formant energy ratio (140–3450 Hz),
 *    spectral flatness (Wiener entropy), pitch/formant harmonic crest factor, and posteriori SNR,
 *    requiring 2 consecutive vocal hops (~21 ms) to reject keyboard clicks & mic taps.
 * 5. Decision-directed Ephraim-Malah / parametric Wiener spectral gain with 3-bin frequency smoothing
 *    isolates human vocal harmonics while suppressing background noise by ~26–30 dB even mid-sentence.
 */
class HumanVoiceIsolator(
    private val sampleRateHz: Int = ImaAdpcmCodec.SAMPLE_RATE_HZ,
) {
    data class IsolationResult(
        val isHumanSpeech: Boolean,
        val cleanRms: Float,
        val voiceConfidence: Float,
    )

    private val fftSize = 256
    private val hopSize = 128 // 50% overlap (10.67 ms @ 12 kHz)
    private val numBins = (fftSize / 2) + 1 // 129 unique real-FFT bins

    // Precomputed COLA sine window: w[n]^2 + w[n + N/2]^2 == 1.0 identically
    private val window = FloatArray(fftSize) { i ->
        sin(PI * (i + 0.5) / fftSize.toDouble()).toFloat()
    }

    // Precomputed Radix-2 twiddle tables & bit-reversal permutation (zero heap allocation per frame)
    private val bitRev = IntArray(fftSize).also { rev ->
        val bits = 8 // 2^8 = 256
        for (i in 0 until fftSize) {
            var x = i
            var r = 0
            for (b in 0 until bits) {
                r = (r shl 1) or (x and 1)
                x = x ushr 1
            }
            rev[i] = r
        }
    }

    private val preHpf = BiquadFilter.highPassButterworth(115.0, sampleRateHz)
    private val preLpf = BiquadFilter.lowPassButterworth(4200.0, sampleRateHz)

    // Streaming FIFO & Overlap-Add buffers
    private val fifoCap = 2048
    private val inRing = FloatArray(fifoCap)
    private var inRead = 0
    private var inWrite = 0
    private var inCount = 0

    private val outRing = FloatArray(fifoCap)
    private var outRead = 0
    private var outWrite = 0
    private var outCount = 0

    private val analysisFrame = FloatArray(fftSize)
    private val olaAccum = FloatArray(fftSize)
    private val fftRe = FloatArray(fftSize)
    private val fftIm = FloatArray(fftSize)

    // Spectral noise tracking & decision-directed Wiener state
    private val binPower = FloatArray(numBins)
    private val noisePsd = FloatArray(numBins) { 1.5e-5f }
    private val minWindowPsd = FloatArray(numBins) { 1.5e-5f }
    private val prevGain = FloatArray(numBins) { 1.0f }
    private val prevPostSnr = FloatArray(numBins) { 0f }
    private val rawGain = FloatArray(numBins)
    private val smoothGain = FloatArray(numBins)

    // Frequency bin boundaries
    private val binHz = sampleRateHz.toFloat() / fftSize.toFloat() // 46.875 Hz @ 12 kHz
    private val subCutoffBin = max(2, (110f / binHz).roundToInt()) // ~bin 2
    private val speechLowBin = max(3, (135f / binHz).roundToInt()) // ~bin 3 (140 Hz)
    private val voicedHighBin = min(numBins - 2, (1350f / binHz).roundToInt()) // ~bin 29 (F0 + F1)
    private val speechHighBin = min(numBins - 2, (3450f / binHz).roundToInt()) // ~bin 74 (F1..F3)
    private val highCutoffBin = min(numBins - 1, (4300f / binHz).roundToInt()) // ~bin 92

    private var hopCounter: Long = 0L
    private var minTrackCounter: Int = 0
    private var consecutiveVoiceHops: Int = 0
    private var speechHangoverHops: Int = 0
    private var gateEnvelope: Float = 0f
    private var smoothedVoiceConfidence: Float = 0f
    private var agcGain: Float = 1.0f

    fun reset() {
        preHpf.reset()
        preLpf.reset()
        inRing.fill(0f)
        outRing.fill(0f)
        analysisFrame.fill(0f)
        olaAccum.fill(0f)
        inRead = 0
        inWrite = 0
        inCount = 0
        outRead = 0
        outWrite = 0
        outCount = 0
        noisePsd.fill(1.5e-5f)
        minWindowPsd.fill(1.5e-5f)
        prevGain.fill(1.0f)
        prevPostSnr.fill(0f)
        hopCounter = 0L
        minTrackCounter = 0
        consecutiveVoiceHops = 0
        speechHangoverHops = 0
        gateEnvelope = 0f
        smoothedVoiceConfidence = 0f
        agcGain = 1.0f
    }

    /**
     * Isolates human speech in-place on [pcm] (0 until [count]), suppressing stationary and
     * transient non-vocal noise and returning human speech detection & clean RMS telemetry.
     */
    fun processFrameInPlace(
        pcm: ShortArray,
        count: Int = pcm.size,
        isPushToTalk: Boolean = false,
    ): IsolationResult {
        // 1) Pre-filter vocal band (115 Hz .. 4200 Hz) and enqueue normalized samples
        for (i in 0 until count) {
            val raw = pcm[i] / 32768f
            val filtered = preLpf.process(preHpf.process(raw))
            if (inCount < fifoCap) {
                inRing[inWrite] = filtered
                inWrite = (inWrite + 1) % fifoCap
                inCount++
            }
        }

        // 2) Process all ready 50%-overlapping 128-sample hops through STFT spectral voice isolator
        while (inCount >= hopSize) {
            // Shift previous second-half of analysisFrame to first-half, pull hopSize new samples
            System.arraycopy(analysisFrame, hopSize, analysisFrame, 0, hopSize)
            for (i in 0 until hopSize) {
                analysisFrame[hopSize + i] = inRing[inRead]
                inRead = (inRead + 1) % fifoCap
            }
            inCount -= hopSize

            processSingleStftHop(isPushToTalk)
        }

        // 3) Pop [count] denoised samples back into [pcm] with gentle vocal presence leveling
        var sumSq = 0.0
        val speechDetected = speechHangoverHops > 0 || (isPushToTalk && smoothedVoiceConfidence >= 0.32f)

        for (i in 0 until count) {
            val cleanSample = if (outCount > 0) {
                val s = outRing[outRead]
                outRead = (outRead + 1) % fifoCap
                outCount--
                s
            } else {
                0f
            }
            val clamped = softLimit(cleanSample)
            pcm[i] = (clamped * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
            sumSq += (clamped * clamped).toDouble()
        }

        val cleanRms = sqrt(sumSq / count.coerceAtLeast(1).toDouble()).toFloat()
        return IsolationResult(
            isHumanSpeech = speechDetected && cleanRms >= 0.003f,
            cleanRms = cleanRms,
            voiceConfidence = smoothedVoiceConfidence
        )
    }

    private fun processSingleStftHop(isPushToTalk: Boolean) {
        hopCounter++

        // Apply COLA analysis window
        for (i in 0 until fftSize) {
            fftRe[i] = analysisFrame[i] * window[i]
            fftIm[i] = 0f
        }

        fftInPlace(fftRe, fftIm, inverse = false)

        // Compute single-sided bin power spectrum & band energies
        var subEnergy = 0f
        var speechEnergy = 0f
        var highEnergy = 0f
        var logSum = 0.0
        var arithSum = 0.0
        var maxSpeechBinPower = 0f
        val speechBinCount = (speechHighBin - speechLowBin + 1).coerceAtLeast(1)

        for (k in 0 until numBins) {
            val re = fftRe[k]
            val im = fftIm[k]
            val p = re * re + im * im + 1e-11f
            binPower[k] = p
            when {
                k <= subCutoffBin -> subEnergy += p
                k in speechLowBin..speechHighBin -> {
                    speechEnergy += p
                    if (p > maxSpeechBinPower) maxSpeechBinPower = p
                    logSum += ln(p.toDouble())
                    arithSum += p.toDouble()
                }
                k > speechHighBin -> highEnergy += p
            }
        }

        val totalEnergy = subEnergy + speechEnergy + highEnergy + 1e-10f
        val vocalBandRatio = speechEnergy / totalEnergy
        val meanSpeechPower = (arithSum / speechBinCount.toDouble()).toFloat() + 1e-11f
        val geomSpeechPower = exp(logSum / speechBinCount.toDouble()).toFloat()
        val spectralFlatness = (geomSpeechPower / meanSpeechPower).coerceIn(0f, 1f)
        val harmonicCrest = maxSpeechBinPower / meanSpeechPower
        val frameSpeechRms = sqrt((speechEnergy / (fftSize * 0.5f)).toDouble()).toFloat()

        // Bootstrap noise floor quickly during initial room calibration if frame is noise-like
        if (hopCounter <= 8L && spectralFlatness > 0.36f && harmonicCrest < 5.2f) {
            for (k in 0 until numBins) {
                val initAlpha = if (hopCounter == 1L) 1.0f else 0.35f
                noisePsd[k] = (1f - initAlpha) * noisePsd[k] + initAlpha * binPower[k]
                minWindowPsd[k] = noisePsd[k]
            }
        }

        // Compute excess SNR over tracked background noise in the human speech band
        var excessSpeechPower = 0f
        var speechNoisePower = 0f
        var maxVoicedBinSnr = 0f
        for (k in speechLowBin..speechHighBin) {
            val nPsd = noisePsd[k] + 1e-10f
            speechNoisePower += nPsd
            val diff = binPower[k] - nPsd
            if (diff > 0f) excessSpeechPower += diff
            if (k <= voicedHighBin) {
                val binSnr = binPower[k] / nPsd
                if (binSnr > maxVoicedBinSnr) maxVoicedBinSnr = binSnr
            }
        }
        val avgSpeechSnr = excessSpeechPower / (speechNoisePower + 1e-9f)

        // Multi-feature Human Voice Classifier:
        // Rejects stationary fans/hiss (high flatness, low crest, low excess SNR),
        // low-frequency thumps/wind (low vocalBandRatio), and 1-hop transient clicks.
        val hasVocalHarmonicStructure =
            (spectralFlatness < 0.48f && harmonicCrest >= 2.85f) ||
                harmonicCrest >= 5.0f ||
                (maxVoicedBinSnr >= 7.5f && spectralFlatness < 0.58f)

        val hasSpeechSnr = avgSpeechSnr >= 1.25f || maxVoicedBinSnr >= 5.2f
        val rawHumanVoiceHop =
            frameSpeechRms >= 0.0036f &&
                vocalBandRatio >= 0.56f &&
                hasSpeechSnr &&
                hasVocalHarmonicStructure

        // Update confidence meter smoothly
        val targetConf = if (rawHumanVoiceHop) {
            ((avgSpeechSnr / 4.5f).coerceIn(0.35f, 1.0f))
        } else {
            0f
        }
        smoothedVoiceConfidence = smoothedVoiceConfidence * 0.65f + targetConf * 0.35f

        if (rawHumanVoiceHop) {
            consecutiveVoiceHops = (consecutiveVoiceHops + 1).coerceAtMost(50)
            // Require 2 consecutive hops (~21 ms) to open from silence so single-hop clicks/taps never trigger!
            if (consecutiveVoiceHops >= 2 || speechHangoverHops > 0) {
                speechHangoverHops = if (isPushToTalk) 14 else 24 // ~256 ms natural syllable hangover
            }
        } else {
            consecutiveVoiceHops = 0
            if (speechHangoverHops > 0) {
                speechHangoverHops--
            }
        }

        // Update per-bin background noise PSD estimate
        minTrackCounter++
        for (k in 0 until numBins) {
            val p = binPower[k]
            if (p < minWindowPsd[k]) {
                minWindowPsd[k] = p
            }
            if (!rawHumanVoiceHop) {
                // Fast noise floor adaptation during non-speech / stationary fan segments
                val alpha = if (spectralFlatness > 0.45f) 0.12f else 0.06f
                noisePsd[k] = ((1f - alpha) * noisePsd[k] + alpha * p).coerceIn(1e-8f, 0.25f)
            } else if (p < noisePsd[k]) {
                // Always track downward immediately if a bin dips below estimated noise floor
                noisePsd[k] = (0.85f * noisePsd[k] + 0.15f * p).coerceAtLeast(1e-8f)
            }
        }
        // Every ~640 ms (60 hops), refresh minimum-statistics floor so changing fan speed adapts even during long monologues
        if (minTrackCounter >= 60) {
            minTrackCounter = 0
            for (k in 0 until numBins) {
                val floorEst = (minWindowPsd[k] * 1.45f).coerceIn(1e-8f, 0.25f)
                if (floorEst < noisePsd[k] || !rawHumanVoiceHop) {
                    noisePsd[k] = 0.70f * noisePsd[k] + 0.30f * floorEst
                }
                minWindowPsd[k] = binPower[k]
            }
        }

        val voiceGateActive = speechHangoverHops > 0
        val targetEnvelope = when {
            voiceGateActive -> 1.0f
            // In Push-to-Talk, keep non-vocal noise suppressed by -28 dB (0.04) until human voice appears!
            isPushToTalk -> 0.04f
            else -> 0.0f
        }
        gateEnvelope = if (targetEnvelope > gateEnvelope) {
            gateEnvelope * 0.35f + targetEnvelope * 0.65f // Fast 10ms attack
        } else {
            gateEnvelope * 0.80f + targetEnvelope * 0.20f // Smooth decay without abrupt cutoff
        }

        // Compute Decision-Directed Ephraim-Malah / Parametric Wiener Spectral Gain per bin
        val spectralFloor = if (voiceGateActive) 0.035f else 0.015f
        for (k in 0 until numBins) {
            if (k < subCutoffBin || k > highCutoffBin) {
                rawGain[k] = 0.0f
                prevPostSnr[k] = 0f
                prevGain[k] = 0.02f
                continue
            }
            val overSub = if (k in speechLowBin..speechHighBin) 1.65f else 2.50f
            val effectiveNoise = noisePsd[k] * overSub + 1e-10f
            val postSnr = max((binPower[k] / effectiveNoise) - 1.0f, 0f)
            val ddPrior = 0.84f * (prevGain[k] * prevGain[k] * prevPostSnr[k]) + 0.16f * postSnr
            var g = ddPrior / (1.0f + ddPrior)
            // Steep additional rejection on very low-SNR noise bins between vocal harmonics
            if (ddPrior < 0.9f) {
                g *= (ddPrior / 0.9f)
            }
            g = g.coerceIn(spectralFloor, 1.0f)
            prevPostSnr[k] = postSnr
            prevGain[k] = g
            rawGain[k] = g * gateEnvelope
        }

        // 3-bin frequency smoothing eliminates "musical noise" tonal artifacts
        smoothGain[0] = rawGain[0]
        smoothGain[numBins - 1] = rawGain[numBins - 1]
        for (k in 1 until numBins - 1) {
            smoothGain[k] = 0.25f * rawGain[k - 1] + 0.50f * rawGain[k] + 0.25f * rawGain[k + 1]
        }

        // Gentle speech presence makeup AGC (only boosts confirmed human speech, never background noise)
        if (rawHumanVoiceHop && frameSpeechRms in 0.008f..0.14f) {
            val desiredAgc = (0.13f / frameSpeechRms).coerceIn(1.0f, 2.1f)
            agcGain = agcGain * 0.90f + desiredAgc * 0.10f
        } else if (!voiceGateActive) {
            agcGain = agcGain * 0.92f + 1.0f * 0.08f
        }

        // Apply symmetric real-FFT spectral gain mask
        fftRe[0] *= smoothGain[0]
        fftIm[0] = 0f
        val nyq = fftSize / 2
        fftRe[nyq] *= smoothGain[nyq]
        fftIm[nyq] = 0f

        for (k in 1 until nyq) {
            val g = (smoothGain[k] * agcGain).coerceAtMost(2.2f)
            fftRe[k] *= g
            fftIm[k] *= g
            val mirror = fftSize - k
            fftRe[mirror] *= g
            fftIm[mirror] *= g
        }

        // Inverse FFT + synthesis COLA sine window + Overlap-Add
        fftInPlace(fftRe, fftIm, inverse = true)

        for (i in 0 until fftSize) {
            olaAccum[i] += fftRe[i] * window[i]
        }

        // Emit first hopSize completed COLA samples to outRing and shift olaAccum
        for (i in 0 until hopSize) {
            if (outCount < fifoCap) {
                outRing[outWrite] = olaAccum[i]
                outWrite = (outWrite + 1) % fifoCap
                outCount++
            }
        }
        System.arraycopy(olaAccum, hopSize, olaAccum, 0, hopSize)
        olaAccum.fill(0f, hopSize, fftSize)
    }

    private fun softLimit(x: Float): Float {
        val ax = abs(x)
        if (ax <= 0.82f) return x
        val sign = if (x >= 0f) 1f else -1f
        val excess = ax - 0.82f
        return sign * (0.82f + 0.17f * (excess / (0.17f + excess)))
    }

    private fun fftInPlace(re: FloatArray, im: FloatArray, inverse: Boolean) {
        val n = re.size
        for (i in 0 until n) {
            val j = bitRev[i]
            if (j > i) {
                val tr = re[i]
                re[i] = re[j]
                re[j] = tr
                val ti = im[i]
                im[i] = im[j]
                im[j] = ti
            }
        }

        var len = 2
        val sign = if (inverse) 1.0 else -1.0
        while (len <= n) {
            val half = len shr 1
            val angle = sign * 2.0 * PI / len.toDouble()
            val wLenRe = cos(angle).toFloat()
            val wLenIm = sin(angle).toFloat()
            var i = 0
            while (i < n) {
                var wRe = 1.0f
                var wIm = 0.0f
                for (j in 0 until half) {
                    val uIdx = i + j
                    val vIdx = uIdx + half
                    val vr = re[vIdx] * wRe - im[vIdx] * wIm
                    val vi = re[vIdx] * wIm + im[vIdx] * wRe
                    re[vIdx] = re[uIdx] - vr
                    im[vIdx] = im[uIdx] - vi
                    re[uIdx] += vr
                    im[uIdx] += vi

                    val nextWRe = wRe * wLenRe - wIm * wLenIm
                    wIm = wRe * wLenIm + wIm * wLenRe
                    wRe = nextWRe
                }
                i += len
            }
            len = len shl 1
        }

        if (inverse) {
            val invN = 1.0f / n.toFloat()
            for (i in 0 until n) {
                re[i] *= invN
                im[i] *= invN
            }
        }
    }
}

/**
 * Per-speaker receiver post-filter that strips ADPCM step-quantization hiss (> 4.1 kHz)
 * and sub-bass DC drift (< 105 Hz) on incoming voice streams.
 */
class VoicePlaybackPostFilter(
    sampleRateHz: Int = ImaAdpcmCodec.SAMPLE_RATE_HZ,
) {
    private val hpf = BiquadFilter.highPassButterworth(105.0, sampleRateHz)
    private val deHissLpf = BiquadFilter.lowPassButterworth(4100.0, sampleRateHz)

    fun processInPlace(pcm: ShortArray, count: Int = pcm.size) {
        for (i in 0 until count) {
            val x = pcm[i] / 32768f
            val y = deHissLpf.process(hpf.process(x)).coerceIn(-0.995f, 0.995f)
            pcm[i] = (y * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
        }
    }
}

/**
 * Dual-head raised-cosine circular delay-line pitch shifter for pre-encryption voice disguise.
 * Runs cleanly on live speech frames with zero phase-jump clicks.
 */
class GranularPitchShifter(
    sampleRateHz: Int = ImaAdpcmCodec.SAMPLE_RATE_HZ,
) {
    private val grainSize: Int = (sampleRateHz * 0.036f).roundToInt().coerceAtLeast(256)
    private val bufLen: Int = grainSize * 4
    private val ring = FloatArray(bufLen)
    private var writePos: Int = 0
    private var phasor: Double = 0.0

    fun reset() {
        ring.fill(0f)
        writePos = 0
        phasor = 0.0
    }

    private fun readInterpolated(delaySamples: Double): Float {
        var pos = (writePos - 1).toDouble() - delaySamples
        while (pos < 0.0) pos += bufLen.toDouble()
        val baseFloor = floor(pos)
        val idx0 = (baseFloor.toInt()) % bufLen
        val idx1 = (idx0 + 1) % bufLen
        val frac = (pos - baseFloor).toFloat()
        return ring[idx0] * (1f - frac) + ring[idx1] * frac
    }

    fun processInPlace(pcm: ShortArray, count: Int, ratio: Float) {
        if (abs(ratio - 1.0f) < 0.005f) {
            for (i in 0 until count) {
                ring[writePos] = pcm[i] / 32768f
                writePos = (writePos + 1) % bufLen
            }
            return
        }
        val delta = (1.0 - ratio.toDouble()) / grainSize.toDouble()
        for (i in 0 until count) {
            val x = pcm[i] / 32768f
            ring[writePos] = x
            writePos = (writePos + 1) % bufLen

            val pA = phasor
            var pB = phasor + 0.5
            if (pB >= 1.0) pB -= 1.0

            val dA = pA * grainSize.toDouble()
            val dB = pB * grainSize.toDouble()
            val wA = (0.5 - 0.5 * cos(2.0 * PI * pA)).toFloat()
            val wB = 1f - wA

            val y = (readInterpolated(dA) * wA + readInterpolated(dB) * wB)
                .coerceIn(-0.98f, 0.98f)
            pcm[i] = (y * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()

            phasor += delta
            while (phasor >= 1.0) phasor -= 1.0
            while (phasor < 0.0) phasor += 1.0
        }
    }
}
