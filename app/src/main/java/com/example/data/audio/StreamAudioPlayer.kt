package com.example.data.audio

import android.media.AudioAttributes
import android.media.MediaPlayer
import com.example.data.MusicSourceType
import com.example.data.SharedTrack
import kotlin.math.abs

/**
 * Native streaming audio controller for HTTPS Live Radio (MP3/AAC) and 30s Song Previews.
 * Streams directly in memory without downloading or caching files to disk.
 */
class StreamAudioPlayer(
    private val onTrackEnded: () -> Unit = {},
    private val onStreamError: (String) -> Unit = {},
) {
    private var mediaPlayer: MediaPlayer? = null
    private var loadedMediaRef: String? = null
    private var loadedSourceType: MusicSourceType? = null
    private var isPrepared: Boolean = false
    private var isPreparing: Boolean = false
    private var wantPlayWhenPrepared: Boolean = false
    private var pendingSeekMs: Int = 0
    private var isMuted: Boolean = false
    private var isDucked: Boolean = false

    private fun targetVolume(): Float = when {
        isMuted -> 0f
        isDucked -> 0.22f
        else -> 1f
    }

    @Synchronized
    fun syncState(
        track: SharedTrack?,
        shouldPlay: Boolean,
        targetPositionSec: Double,
        muted: Boolean,
        ducked: Boolean = false,
    ) {
        isMuted = muted
        isDucked = ducked
        if (track == null || track.sourceType == MusicSourceType.YOUTUBE) {
            stop()
            return
        }

        val url = track.mediaRef
        if (!url.startsWith("https://", ignoreCase = true)) {
            stop()
            return
        }

        if (loadedMediaRef != url) {
            releaseInternal()
            loadedMediaRef = url
            loadedSourceType = track.sourceType
            wantPlayWhenPrepared = shouldPlay
            pendingSeekMs = if (track.sourceType == MusicSourceType.PREVIEW) {
                (targetPositionSec * 1000.0).toInt().coerceAtLeast(0)
            } else 0
            isPreparing = true
            isPrepared = false

            val mp = MediaPlayer()
            mediaPlayer = mp
            runCatching {
                mp.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                val vol = targetVolume()
                mp.setVolume(vol, vol)
                mp.setDataSource(url)
                mp.setOnPreparedListener { player ->
                    synchronized(this@StreamAudioPlayer) {
                        if (mediaPlayer !== player) return@setOnPreparedListener
                        isPreparing = false
                        isPrepared = true
                        val v = targetVolume()
                        player.setVolume(v, v)
                        if (loadedSourceType == MusicSourceType.PREVIEW && pendingSeekMs > 500) {
                            val dur = runCatching { player.duration }.getOrDefault(0)
                            if (dur <= 0 || pendingSeekMs < dur - 500) {
                                runCatching { player.seekTo(pendingSeekMs) }
                            }
                        }
                        if (wantPlayWhenPrepared) {
                            runCatching { player.start() }
                        }
                    }
                }
                mp.setOnCompletionListener {
                    onTrackEnded()
                }
                mp.setOnErrorListener { _, _, _ ->
                    synchronized(this@StreamAudioPlayer) {
                        isPreparing = false
                        isPrepared = false
                    }
                    onStreamError("Audio stream unavailable right now — try another station or track")
                    true
                }
                mp.prepareAsync()
            }.onFailure {
                releaseInternal()
                onStreamError("Unable to open audio stream")
            }
            return
        }

        val mp = mediaPlayer ?: return
        wantPlayWhenPrepared = shouldPlay
        if (isPreparing || !isPrepared) {
            if (track.sourceType == MusicSourceType.PREVIEW) {
                pendingSeekMs = (targetPositionSec * 1000.0).toInt().coerceAtLeast(0)
            }
            return
        }

        val vol = targetVolume()
        runCatching { mp.setVolume(vol, vol) }

        if (track.sourceType == MusicSourceType.PREVIEW) {
            val currentSec = runCatching { mp.currentPosition / 1000.0 }.getOrDefault(0.0)
            if (abs(currentSec - targetPositionSec) > 2.5) {
                val durMs = runCatching { mp.duration }.getOrDefault(0)
                val targetMs = (targetPositionSec * 1000.0).toInt().coerceAtLeast(0)
                val clampedMs = if (durMs > 1000) {
                    targetMs.coerceIn(0, (durMs - 400).coerceAtLeast(0))
                } else {
                    targetMs
                }
                runCatching { mp.seekTo(clampedMs) }
            }
        }

        runCatching {
            if (shouldPlay && !mp.isPlaying) {
                mp.start()
            } else if (!shouldPlay && mp.isPlaying) {
                mp.pause()
            }
        }
    }

    @Synchronized
    fun currentPositionSec(): Double {
        val mp = mediaPlayer ?: return 0.0
        if (!isPrepared || loadedSourceType != MusicSourceType.PREVIEW) return 0.0
        return runCatching { (mp.currentPosition.coerceAtLeast(0)) / 1000.0 }.getOrDefault(0.0)
    }

    @Synchronized
    fun stop() {
        releaseInternal()
    }

    @Synchronized
    fun release() {
        releaseInternal()
    }

    private fun releaseInternal() {
        val mp = mediaPlayer
        mediaPlayer = null
        loadedMediaRef = null
        loadedSourceType = null
        isPrepared = false
        isPreparing = false
        wantPlayWhenPrepared = false
        pendingSeekMs = 0
        if (mp != null) {
            runCatching {
                if (mp.isPlaying) mp.stop()
            }
            runCatching { mp.reset() }
            runCatching { mp.release() }
        }
    }
}
