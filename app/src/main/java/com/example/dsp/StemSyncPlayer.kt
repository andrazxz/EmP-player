package com.example.dsp

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.PlaybackParams
import com.example.model.StemChannelState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.min

/**
 * Sample-accurate 7-track synchronized WAV streamer.
 * Reads identical PCM frame slices from the 7 cached stem WAVs simultaneously, applies per-stem
 * Mute / Solo / Volume (0..150%) + soft limiter, and feeds a single AudioTrack attached to
 * AudioSessionHolder so the 10-band EQ, Limiter, and Visualizer remain active.
 */
class StemSyncPlayer(private val context: Context) {

    companion object {
        private const val WAV_HEADER_SIZE = 44L
        private const val FRAMES_PER_CHUNK = 2048
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var channels: List<StemChannelState> = emptyList()

    @Volatile
    private var sampleRateHz: Int = 44100

    @Volatile
    private var totalFrames: Long = 0L

    @Volatile
    private var currentFrame: Long = 0L

    @Volatile
    private var playing: Boolean = false

    @Volatile
    private var masterGain: Float = 1.0f

    @Volatile
    private var tempo: Float = 1.0f

    @Volatile
    private var pitchFactor: Float = 1.0f

    @Volatile
    private var pendingSeekFrame: Long = -1L

    private var playbackJob: Job? = null
    private var audioTrack: AudioTrack? = null

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private val _durationMs = MutableStateFlow(0L)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    var onPlaybackCompleted: (() -> Unit)? = null

    fun loadStems(
        stemChannels: List<StemChannelState>,
        sampleRate: Int,
        durationMs: Long
    ) {
        stop()
        channels = stemChannels
        sampleRateHz = sampleRate.coerceAtLeast(8000)
        val firstFile = stemChannels.firstOrNull()?.cachedWavPath?.let(::File)
        val dataBytes = if (firstFile != null && firstFile.exists()) {
            (firstFile.length() - WAV_HEADER_SIZE).coerceAtLeast(0L)
        } else 0L
        totalFrames = dataBytes / 4L
        currentFrame = 0L
        _positionMs.value = 0L
        _durationMs.value = if (totalFrames > 0) (totalFrames * 1000L) / sampleRateHz else durationMs
    }

    fun updateChannels(updated: List<StemChannelState>) {
        channels = updated
    }

    fun setMasterVolume(volume: Float) {
        masterGain = volume.coerceIn(0f, 1f)
    }

    fun setPlaybackParameters(tempo: Float, pitchFactor: Float) {
        this.tempo = tempo.coerceIn(0.5f, 1.5f)
        this.pitchFactor = pitchFactor.coerceIn(0.5f, 2.0f)
        runCatching {
            audioTrack?.playbackParams = PlaybackParams()
                .setSpeed(this.tempo)
                .setPitch(this.pitchFactor)
        }
    }

    fun play() {
        if (channels.isEmpty() || totalFrames <= 0L) return
        if (playing) return
        if (currentFrame >= totalFrames) {
            currentFrame = 0L
            _positionMs.value = 0L
        }
        playing = true
        _isPlaying.value = true
        AudioSessionHolder.getVisualizerController(context).setAudioPlaying(true)
        startLoop()
    }

    fun pause() {
        playing = false
        _isPlaying.value = false
        AudioSessionHolder.getVisualizerController(context).setAudioPlaying(false)
        playbackJob?.cancel()
        playbackJob = null
        runCatching {
            audioTrack?.pause()
            audioTrack?.flush()
        }
    }

    fun seekTo(positionMs: Long) {
        if (totalFrames <= 0L) return
        val targetFrame = ((positionMs.coerceAtLeast(0L) * sampleRateHz) / 1000L)
            .coerceIn(0L, (totalFrames - 1L).coerceAtLeast(0L))
        pendingSeekFrame = targetFrame
        currentFrame = targetFrame
        _positionMs.value = (targetFrame * 1000L) / sampleRateHz
    }

    fun stop() {
        playing = false
        _isPlaying.value = false
        playbackJob?.cancel()
        playbackJob = null
        runCatching {
            audioTrack?.pause()
            audioTrack?.flush()
            audioTrack?.release()
        }
        audioTrack = null
        currentFrame = 0L
        _positionMs.value = 0L
    }

    private fun ensureAudioTrack(): AudioTrack {
        val existing = audioTrack
        if (existing != null && existing.sampleRate == sampleRateHz &&
            existing.state == AudioTrack.STATE_INITIALIZED
        ) {
            return existing
        }
        runCatching { existing?.release() }

        val minBuf = AudioTrack.getMinBufferSize(
            sampleRateHz,
            AudioFormat.CHANNEL_OUT_STEREO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(FRAMES_PER_CHUNK * 4 * 2)

        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(sampleRateHz)
            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
            .build()

        val track = AudioTrack.Builder()
            .setAudioAttributes(attrs)
            .setAudioFormat(format)
            .setBufferSizeInBytes(minBuf * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        runCatching {
            track.playbackParams = PlaybackParams()
                .setSpeed(tempo)
                .setPitch(pitchFactor)
        }
        AudioSessionHolder.onSessionIdUpdated(context, track.audioSessionId)
        audioTrack = track
        return track
    }

    private fun startLoop() {
        playbackJob?.cancel()
        playbackJob = scope.launch {
            val track = ensureAudioTrack()
            val files = channels.map { ch ->
                ch.cachedWavPath?.let { path ->
                    runCatching { RandomAccessFile(path, "r") }.getOrNull()
                }
            }

            try {
                var frameCursor = currentFrame
                seekAllFiles(files, frameCursor)
                track.play()

                val chunkBytes = FRAMES_PER_CHUNK * 4
                val readBuffers = Array(files.size) { ByteArray(chunkBytes) }
                val mixedFloat = FloatArray(FRAMES_PER_CHUNK * 2)
                val outBytes = ByteArray(chunkBytes)

                while (isActive && playing) {
                    val seekTarget = pendingSeekFrame
                    if (seekTarget >= 0L) {
                        pendingSeekFrame = -1L
                        frameCursor = seekTarget
                        seekAllFiles(files, frameCursor)
                        track.flush()
                    }

                    val remainingFrames = totalFrames - frameCursor
                    if (remainingFrames <= 0L) {
                        playing = false
                        _isPlaying.value = false
                        AudioSessionHolder.getVisualizerController(context).setAudioPlaying(false)
                        onPlaybackCompleted?.invoke()
                        break
                    }

                    val framesToRead = min(FRAMES_PER_CHUNK.toLong(), remainingFrames).toInt()
                    val bytesToRead = framesToRead * 4
                    val currentChannels = channels
                    val anySolo = currentChannels.any { it.isSolo }

                    mixedFloat.fill(0f, 0, framesToRead * 2)

                    for (idx in files.indices) {
                        val raf = files[idx] ?: continue
                        val ch = currentChannels.getOrNull(idx) ?: continue
                        val buf = readBuffers[idx]
                        val actuallyRead = raf.read(buf, 0, bytesToRead)
                        if (actuallyRead <= 0) continue

                        val isAudible = if (anySolo) ch.isSolo else !ch.isMuted
                        if (!isAudible || ch.volume <= 0.001f) continue

                        val gain = ch.volume * masterGain
                        val sampleCount = (actuallyRead / 2).coerceAtMost(framesToRead * 2)
                        for (s in 0 until sampleCount) {
                            val lo = buf[s * 2].toInt() and 0xFF
                            val hi = buf[s * 2 + 1].toInt()
                            val sample16 = ((hi shl 8) or lo).toShort()
                            mixedFloat[s] += (sample16 / 32768f) * gain
                        }
                    }

                    val dsp = AudioSessionHolder.getDspEngine(context)
                    val vis = AudioSessionHolder.getVisualizerController(context)
                    dsp.pcmEqualizerProcessor.configureSampleRate(sampleRateHz)
                    val shouldTap = vis.shouldCapturePcmTap()
                    val tapBuf = if (shouldTap) FloatArray(framesToRead) else null

                    for (f in 0 until framesToRead) {
                        val lRaw = mixedFloat[f * 2]
                        val rRaw = mixedFloat[f * 2 + 1]
                        val (lEq, rEq) = dsp.pcmEqualizerProcessor.processStereoSample(lRaw, rRaw)
                        if (tapBuf != null) {
                            tapBuf[f] = (lEq + rEq) * 0.5f
                        }
                        val sL = (lEq * 32767f).toInt().coerceIn(-32768, 32767)
                        val sR = (rEq * 32767f).toInt().coerceIn(-32768, 32767)
                        outBytes[f * 4] = (sL and 0xFF).toByte()
                        outBytes[f * 4 + 1] = ((sL shr 8) and 0xFF).toByte()
                        outBytes[f * 4 + 2] = (sR and 0xFF).toByte()
                        outBytes[f * 4 + 3] = ((sR shr 8) and 0xFF).toByte()
                    }
                    if (tapBuf != null) {
                        vis.submitPcmFrame(tapBuf)
                    }

                    val written = track.write(outBytes, 0, bytesToRead)
                    if (written > 0) {
                        frameCursor += framesToRead
                        currentFrame = frameCursor
                        _positionMs.value = (frameCursor * 1000L) / sampleRateHz
                    }
                }
            } finally {
                files.forEach { raf -> runCatching { raf?.close() } }
                runCatching { track.pause() }
            }
        }
    }

    private fun seekAllFiles(files: List<RandomAccessFile?>, frame: Long) {
        val byteOffset = WAV_HEADER_SIZE + frame * 4L
        files.forEach { raf ->
            runCatching { raf?.seek(byteOffset) }
        }
    }
}
