package com.example.data.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Cross-platform self-synchronizing 12 kHz IMA-ADPCM voice frame codec (364 bytes per 60 ms / 720 samples)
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
        if (kotlin.math.abs(ratio - 1.0f) < 0.005f) {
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
