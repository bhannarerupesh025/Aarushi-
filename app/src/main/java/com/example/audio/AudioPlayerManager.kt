package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.abs

class AudioPlayerManager(private val context: Context) {
    private val TAG = "ArushiAudioPlayer"
    private val sampleRate = 24000
    private var audioTrack: AudioTrack? = null
    private val audioQueue = ConcurrentLinkedQueue<ByteArray>()
    private var playbackJob: Job? = null
    private val scope = CoroutineScope(Dispatchers.Default)

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _amplitude = MutableStateFlow(0f)
    val amplitude: StateFlow<Float> = _amplitude.asStateFlow()

    init {
        initAudioTrack()
    }

    private fun initAudioTrack() {
        try {
            val minBufferSize = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            val bufferSize = (minBufferSize * 2).coerceAtLeast(8192)

            val audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()

            val audioFormat = AudioFormat.Builder()
                .setSampleRate(sampleRate)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .build()

            audioTrack = AudioTrack.Builder()
                .setAudioAttributes(audioAttributes)
                .setAudioFormat(audioFormat)
                .setBufferSizeInBytes(bufferSize)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            audioTrack?.play()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize AudioTrack: ${e.message}", e)
        }
    }

    fun playPcmChunk(pcmData: ByteArray) {
        if (pcmData.isEmpty()) return
        audioQueue.offer(pcmData)
        ensurePlaybackLoop()
    }

    fun queuePcmChunks(chunks: List<ByteArray>) {
        chunks.forEach { audioQueue.offer(it) }
        ensurePlaybackLoop()
    }

    private fun ensurePlaybackLoop() {
        if (playbackJob?.isActive == true) return

        playbackJob = scope.launch {
            _isPlaying.value = true
            try {
                if (audioTrack == null || audioTrack?.state != AudioTrack.STATE_INITIALIZED) {
                    initAudioTrack()
                }
                if (audioTrack?.playState != AudioTrack.PLAYSTATE_PLAYING) {
                    audioTrack?.play()
                }

                while (audioQueue.isNotEmpty() || playbackJob?.isActive == true) {
                    val chunk = audioQueue.poll()
                    if (chunk != null) {
                        calculateAndEmitAmplitude(chunk)
                        val written = audioTrack?.write(chunk, 0, chunk.size) ?: 0
                        if (written < 0) {
                            Log.e(TAG, "AudioTrack write error: $written")
                        }
                    } else {
                        // Brief wait for next chunk
                        delay(25)
                        if (audioQueue.isEmpty()) {
                            break
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error in playback loop: ${e.message}", e)
            } finally {
                _isPlaying.value = false
                _amplitude.value = 0f
            }
        }
    }

    private fun calculateAndEmitAmplitude(pcmChunk: ByteArray) {
        var sum = 0L
        val count = pcmChunk.size / 2
        if (count == 0) return

        for (i in 0 until pcmChunk.size - 1 step 2) {
            val sample = (pcmChunk[i].toInt() and 0xFF) or (pcmChunk[i + 1].toInt() shl 8)
            sum += abs(sample.toShort().toInt())
        }
        val avg = sum.toFloat() / count
        val normalized = (avg / 16000f).coerceIn(0f, 1f)
        _amplitude.value = normalized
    }

    /**
     * Instantly stops playback and clears buffers when user interrupts.
     */
    fun stopAndClear() {
        try {
            playbackJob?.cancel()
            playbackJob = null
            audioQueue.clear()
            _isPlaying.value = false
            _amplitude.value = 0f

            audioTrack?.let {
                if (it.state == AudioTrack.STATE_INITIALIZED) {
                    it.pause()
                    it.flush()
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping audio: ${e.message}")
        }
    }

    fun release() {
        stopAndClear()
        try {
            audioTrack?.release()
            audioTrack = null
        } catch (_: Exception) {}
    }
}
