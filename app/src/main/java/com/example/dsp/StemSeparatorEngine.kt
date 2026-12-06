package com.example.dsp

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.util.Log
import com.example.model.AudioTrack
import com.example.model.StemChannelState
import com.example.model.StemType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class StemSeparationResult(
    val channels: List<StemChannelState>,
    val sampleRateHz: Int,
    val durationMs: Long,
    val usedDemucsApi: Boolean
)

class StemSeparatorEngine(private val context: Context) {

    companion object {
        private const val TAG = "SonicRadarStemDSP"
        private const val MAX_STEM_FRAMES = 48_000 * 600 // cap 10 min stereo PCM in cache safely
    }

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    fun getCacheDirForTrack(track: AudioTrack): File {
        val root = File(context.cacheDir, "stems")
        if (!root.exists()) root.mkdirs()
        return File(root, "track_${track.id}_${track.durationMs}")
    }

    fun hasCachedStems(track: AudioTrack): Boolean {
        val dir = getCacheDirForTrack(track)
        if (!dir.exists()) return false
        return StemType.entries.all { stem ->
            val f = File(dir, "stem_${stem.fileSlug}.wav")
            f.exists() && f.length() > 44L
        }
    }

    fun loadCachedStems(track: AudioTrack): StemSeparationResult? {
        if (!hasCachedStems(track)) return null
        val dir = getCacheDirForTrack(track)
        val firstWav = File(dir, "stem_${StemType.VOCAL.fileSlug}.wav")
        val header = readWavHeader(firstWav) ?: return null
        val channels = StemType.entries.map { stem ->
            StemChannelState(
                stemType = stem,
                volume = 1.0f,
                isMuted = false,
                isSolo = false,
                cachedWavPath = File(dir, "stem_${stem.fileSlug}.wav").absolutePath
            )
        }
        val durationMs = if (header.sampleRate > 0) {
            (header.dataBytes / 4L) * 1000L / header.sampleRate
        } else {
            track.durationMs
        }
        return StemSeparationResult(
            channels = channels,
            sampleRateHz = header.sampleRate,
            durationMs = durationMs,
            usedDemucsApi = false
        )
    }

    suspend fun separateAndCache(
        track: AudioTrack,
        demucsApiUrl: String,
        onProgress: (Float, String) -> Unit
    ): StemSeparationResult = withContext(Dispatchers.Default) {
        // 1. Instant cache hit check
        loadCachedStems(track)?.let { cached ->
            onProgress(1f, "Memuat 7 stem dari cache lokal...")
            return@withContext cached
        }

        val cacheDir = getCacheDirForTrack(track)
        if (!cacheDir.exists()) cacheDir.mkdirs()

        // 2. Optional remote Demucs API if configured by user
        val cleanUrl = demucsApiUrl.trim().trimEnd('/')
        if (cleanUrl.startsWith("http://") || cleanUrl.startsWith("https://")) {
            onProgress(0.12f, "Menghubungkan ke server Demucs API...")
            val remoteSuccess = tryRemoteDemucsSeparation(track, cleanUrl, cacheDir, onProgress)
            if (remoteSuccess != null) {
                return@withContext remoteSuccess
            }
        }

        // 3. Local Pro-DSP multi-threaded Mid/Side + Cascaded Biquad IIR separation
        onProgress(0.15f, "Mendekode audio PCM (${track.formatLabel})...")
        val decoded = decodeTrackToStereoPcm(track)
        val totalFrames = decoded.samples.size / 2
        val sampleRate = decoded.sampleRateHz

        onProgress(0.35f, "Memproses matriks Mid/Side & 7 filter Biquad IIR...")

        val stemFiles = coroutineScope {
            val jobs = StemType.entries.mapIndexed { index, stem ->
                async(Dispatchers.Default) {
                    val outFile = File(cacheDir, "stem_${stem.fileSlug}.wav")
                    renderStemWav(
                        stem = stem,
                        stereoInterleaved = decoded.samples,
                        totalFrames = totalFrames,
                        sampleRate = sampleRate,
                        outputFile = outFile
                    )
                    val progress = 0.40f + ((index + 1).toFloat() / StemType.entries.size) * 0.55f
                    onProgress(progress, "Merender WAV: ${stem.title}")
                    StemChannelState(
                        stemType = stem,
                        volume = 1.0f,
                        isMuted = false,
                        isSolo = false,
                        cachedWavPath = outFile.absolutePath
                    )
                }
            }
            jobs.awaitAll()
        }

        onProgress(1.0f, "7 Stem WAV siap di cache lokal!")
        val durationMs = if (sampleRate > 0) (totalFrames * 1000L) / sampleRate else track.durationMs
        StemSeparationResult(
            channels = stemFiles,
            sampleRateHz = sampleRate,
            durationMs = durationMs,
            usedDemucsApi = false
        )
    }

    private fun tryRemoteDemucsSeparation(
        track: AudioTrack,
        baseUrl: String,
        cacheDir: File,
        onProgress: (Float, String) -> Unit
    ): StemSeparationResult? {
        return try {
            val sourceFile = File(track.filePath)
            if (!sourceFile.exists() || !sourceFile.canRead()) return null

            val body = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart(
                    "audio",
                    sourceFile.name,
                    sourceFile.asRequestBody((track.mimeType.ifBlank { "audio/*" }).toMediaTypeOrNull())
                )
                .build()

            val request = Request.Builder()
                .url("$baseUrl/separate")
                .post(body)
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val jsonText = response.body?.string() ?: return null
                val json = JSONObject(jsonText)
                val stemsObj = json.optJSONObject("stems") ?: return null
                onProgress(0.65f, "Mengunduh hasil pemisahan Demucs...")

                val downloadedChannels = mutableListOf<StemChannelState>()
                for (stem in StemType.entries) {
                    val stemUrl = stemsObj.optString(stem.fileSlug)
                        .ifBlank { stemsObj.optString(stem.name.lowercase()) }
                    if (stemUrl.isBlank()) return null

                    val targetFile = File(cacheDir, "stem_${stem.fileSlug}.wav")
                    val dlReq = Request.Builder().url(stemUrl).get().build()
                    httpClient.newCall(dlReq).execute().use { dlResp ->
                        if (!dlResp.isSuccessful) return null
                        dlResp.body?.byteStream()?.use { input ->
                            targetFile.outputStream().use { output -> input.copyTo(output) }
                        }
                    }
                    downloadedChannels.add(
                        StemChannelState(
                            stemType = stem,
                            volume = 1.0f,
                            cachedWavPath = targetFile.absolutePath
                        )
                    )
                }

                val firstHeader = readWavHeader(File(downloadedChannels.first().cachedWavPath!!))
                val sr = firstHeader?.sampleRate ?: track.sampleRateHz.coerceAtLeast(44100)
                StemSeparationResult(
                    channels = downloadedChannels,
                    sampleRateHz = sr,
                    durationMs = track.durationMs,
                    usedDemucsApi = true
                )
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Demucs API unreachable, falling back to local DSP engine", t)
            null
        }
    }

    private data class DecodedPcm(
        val samples: ShortArray,
        val sampleRateHz: Int
    )

    private fun decodeTrackToStereoPcm(track: AudioTrack): DecodedPcm {
        val extractor = MediaExtractor()
        try {
            val uri = Uri.parse(track.contentUri)
            extractor.setDataSource(context, uri, null)
        } catch (t: Throwable) {
            extractor.setDataSource(track.filePath)
        }

        var audioTrackIndex = -1
        var inputFormat: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val format = extractor.getTrackFormat(i)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
            if (mime.startsWith("audio/")) {
                audioTrackIndex = i
                inputFormat = format
                break
            }
        }
        require(audioTrackIndex >= 0 && inputFormat != null) { "Format audio tidak didukung untuk dekode." }

        extractor.selectTrack(audioTrackIndex)
        val mime = inputFormat.getString(MediaFormat.KEY_MIME)!!
        var sampleRate = inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channelCount = inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)

        val codec = MediaCodec.createDecoderByType(mime)
        codec.configure(inputFormat, null, null, 0)
        codec.start()

        val pcmChunks = ArrayList<ShortArray>(256)
        var totalStereoShorts = 0
        val maxShorts = MAX_STEM_FRAMES * 2
        val bufferInfo = MediaCodec.BufferInfo()
        var sawInputEOS = false
        var sawOutputEOS = false

        try {
            while (!sawOutputEOS && totalStereoShorts < maxShorts) {
                if (!sawInputEOS) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val inBuffer = codec.getInputBuffer(inIdx)!!
                        val sampleSize = extractor.readSampleData(inBuffer, 0)
                        if (sampleSize < 0) {
                            codec.queueInputBuffer(
                                inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            sawInputEOS = true
                        } else {
                            codec.queueInputBuffer(
                                inIdx, 0, sampleSize, extractor.sampleTime, 0
                            )
                            extractor.advance()
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000)
                if (outIdx >= 0) {
                    val outBuffer = codec.getOutputBuffer(outIdx)
                    if (outBuffer != null && bufferInfo.size > 0) {
                        outBuffer.position(bufferInfo.offset)
                        outBuffer.limit(bufferInfo.offset + bufferInfo.size)
                        val shortBuf = outBuffer.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                        val rawCount = shortBuf.remaining()
                        val rawShorts = ShortArray(rawCount)
                        shortBuf.get(rawShorts)

                        val stereoShorts = convertToStereo(rawShorts, channelCount)
                        val take = min(stereoShorts.size, maxShorts - totalStereoShorts)
                        if (take > 0) {
                            pcmChunks.add(if (take == stereoShorts.size) stereoShorts else stereoShorts.copyOf(take))
                            totalStereoShorts += take
                        }
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        sawOutputEOS = true
                    }
                } else if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val newFmt = codec.outputFormat
                    if (newFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        sampleRate = newFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    }
                    if (newFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        channelCount = newFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    }
                }
            }
        } finally {
            runCatching { codec.stop() }
            runCatching { codec.release() }
            runCatching { extractor.release() }
        }

        val merged = ShortArray(totalStereoShorts)
        var offset = 0
        for (chunk in pcmChunks) {
            System.arraycopy(chunk, 0, merged, offset, chunk.size)
            offset += chunk.size
        }
        return DecodedPcm(merged, sampleRate.coerceAtLeast(8000))
    }

    private fun convertToStereo(raw: ShortArray, channels: Int): ShortArray {
        if (channels == 2) return raw
        if (channels == 1) {
            val out = ShortArray(raw.size * 2)
            for (i in raw.indices) {
                out[i * 2] = raw[i]
                out[i * 2 + 1] = raw[i]
            }
            return out
        }
        val frames = raw.size / channels.coerceAtLeast(1)
        val out = ShortArray(frames * 2)
        for (f in 0 until frames) {
            out[f * 2] = raw[f * channels]
            out[f * 2 + 1] = raw[f * channels + 1]
        }
        return out
    }

    private fun renderStemWav(
        stem: StemType,
        stereoInterleaved: ShortArray,
        totalFrames: Int,
        sampleRate: Int,
        outputFile: File
    ) {
        val dataBytes = totalFrames.toLong() * 4L
        val outStream = BufferedOutputStream(FileOutputStream(outputFile), 65_536)
        writeWavHeader(outStream, sampleRate, 2, 16, dataBytes)

        val chainA = StereoBiquadChain(3)
        val chainB = StereoBiquadChain(2)

        when (stem) {
            StemType.VOCAL -> {
                chainA.configureStage(0) { configureHighPass(sampleRate, 210f, 0.707f) }
                chainA.configureStage(1) { configureLowPass(sampleRate, 4800f, 0.707f) }
                chainA.configureStage(2) { configurePeaking(sampleRate, 2600f, 1.4f, 4.0f) }
            }
            StemType.MELODY -> {
                chainA.configureStage(0) { configureHighPass(sampleRate, 780f, 0.85f) }
                chainA.configureStage(1) { configureLowPass(sampleRate, 5600f, 0.85f) }
                chainA.configureStage(2) { configurePeaking(sampleRate, 1850f, 1.3f, 3.0f) }
            }
            StemType.RHYTHM_GUITAR -> {
                chainA.configureStage(0) { configureHighPass(sampleRate, 240f, 0.75f) }
                chainA.configureStage(1) { configureLowPass(sampleRate, 2300f, 0.75f) }
                chainA.configureStage(2) { configurePeaking(sampleRate, 920f, 1.1f, 2.5f) }
            }
            StemType.BASS -> {
                chainA.configureStage(0) { configureLowPass(sampleRate, 185f, 0.707f) }
                chainA.configureStage(1) { configureLowPass(sampleRate, 185f, 0.707f) }
                chainA.configureStage(2) { configurePeaking(sampleRate, 75f, 1.2f, 3.5f) }
            }
            StemType.PIANO -> {
                chainA.configureStage(0) { configureHighPass(sampleRate, 300f, 0.707f) }
                chainA.configureStage(1) { configureLowPass(sampleRate, 6200f, 0.707f) }
                chainA.configureStage(2) { configurePeaking(sampleRate, 1200f, 1.5f, 2.5f) }
            }
            StemType.DRUMS -> {
                // Kick (<140Hz) + Snare/Hats (>2000Hz) transient extraction
                chainA.configureStage(0) { configureLowPass(sampleRate, 140f, 0.8f) }
                chainA.configureStage(1) { configurePeaking(sampleRate, 62f, 1.4f, 3.0f) }
                chainA.configureStage(2) { configurePeaking(sampleRate, 100f, 1.0f, 0f) }

                chainB.configureStage(0) { configureHighPass(sampleRate, 2400f, 0.8f) }
                chainB.configureStage(1) { configurePeaking(sampleRate, 7500f, 1.1f, 3.5f) }
            }
            StemType.OTHER -> {
                chainA.configureStage(0) { configureHighPass(sampleRate, 320f, 0.65f) }
                chainA.configureStage(1) { configurePeaking(sampleRate, 6500f, 0.9f, 3.0f) }
                chainA.configureStage(2) { configureLowPass(sampleRate, 16000f, 0.707f) }
            }
        }

        val byteChunk = ByteArray(16_384)
        var bytePos = 0

        // Envelope followers for transient detection (used in Drums & Melody separation)
        var fastEnv = 0f
        var slowEnv = 0f
        val fastAlpha = 1f - kotlin.math.exp(-1f / (sampleRate * 0.004f))
        val slowAlpha = 1f - kotlin.math.exp(-1f / (sampleRate * 0.045f))

        for (f in 0 until totalFrames) {
            val l = stereoInterleaved[f * 2] / 32768f
            val r = stereoInterleaved[f * 2 + 1] / 32768f
            val mid = (l + r) * 0.5f
            val side = (l - r) * 0.5f
            val energy = (abs(l) + abs(r)) * 0.5f

            fastEnv += fastAlpha * (energy - fastEnv)
            slowEnv += slowAlpha * (energy - slowEnv)
            val transientRatio = ((fastEnv - slowEnv) / (slowEnv + 0.015f)).coerceIn(0f, 1.5f)

            // Center correlation factor (1.0 when L == R, 0.0 when hard-panned or out of phase)
            val centerCorr = (1f - abs(l - r) / (abs(l) + abs(r) + 1e-5f)).coerceIn(0f, 1f)

            var outL: Float
            var outR: Float

            when (stem) {
                StemType.VOCAL -> {
                    val centerVocal = mid * (0.35f + 0.65f * centerCorr)
                    val filtered = chainA.processLeft(centerVocal)
                    val dampenedTransient = filtered * (1f - 0.25f * min(transientRatio, 1f))
                    outL = dampenedTransient * 1.25f
                    outR = dampenedTransient * 1.25f
                }
                StemType.MELODY -> {
                    val srcL = 0.60f * mid + 0.40f * side
                    val srcR = 0.60f * mid - 0.40f * side
                    val antiVocalWeight = (1f - 0.45f * centerCorr).coerceIn(0.45f, 1f)
                    outL = chainA.processLeft(srcL) * antiVocalWeight * 1.25f
                    outR = chainA.processRight(srcR) * antiVocalWeight * 1.25f
                }
                StemType.RHYTHM_GUITAR -> {
                    val wideL = side * 0.88f + mid * 0.22f
                    val wideR = -side * 0.88f + mid * 0.22f
                    outL = chainA.processLeft(wideL) * 1.35f
                    outR = chainA.processRight(wideR) * 1.35f
                }
                StemType.BASS -> {
                    val lowL = 0.85f * mid + 0.15f * l
                    val lowR = 0.85f * mid + 0.15f * r
                    outL = chainA.processLeft(lowL) * 1.45f
                    outR = chainA.processRight(lowR) * 1.45f
                }
                StemType.PIANO -> {
                    val sustainMask = (1f - 0.35f * min(transientRatio, 1f))
                    val pL = (0.55f * l + 0.45f * side) * sustainMask
                    val pR = (0.55f * r - 0.45f * side) * sustainMask
                    outL = chainA.processLeft(pL) * 1.15f
                    outR = chainA.processRight(pR) * 1.15f
                }
                StemType.DRUMS -> {
                    val drumGate = (0.30f + 0.95f * transientRatio).coerceIn(0.25f, 1.5f)
                    val kickL = chainA.processLeft(mid)
                    val kickR = chainA.processRight(mid)
                    val hatsL = chainB.processLeft(l)
                    val hatsR = chainB.processRight(r)
                    outL = (kickL + hatsL) * drumGate
                    outR = (kickR + hatsR) * drumGate
                }
                StemType.OTHER -> {
                    val ambientL = side * 0.95f
                    val ambientR = -side * 0.95f
                    outL = chainA.processLeft(ambientL) * 1.3f
                    outR = chainA.processRight(ambientR) * 1.3f
                }
            }

            val sL = (softClipTanh(outL) * 32767f).toInt().coerceIn(-32768, 32767)
            val sR = (softClipTanh(outR) * 32767f).toInt().coerceIn(-32768, 32767)

            byteChunk[bytePos++] = (sL and 0xFF).toByte()
            byteChunk[bytePos++] = ((sL shr 8) and 0xFF).toByte()
            byteChunk[bytePos++] = (sR and 0xFF).toByte()
            byteChunk[bytePos++] = ((sR shr 8) and 0xFF).toByte()

            if (bytePos == byteChunk.size) {
                outStream.write(byteChunk, 0, bytePos)
                bytePos = 0
            }
        }

        if (bytePos > 0) {
            outStream.write(byteChunk, 0, bytePos)
        }
        outStream.flush()
        outStream.close()
    }

    data class WavHeaderInfo(val sampleRate: Int, val channels: Int, val dataBytes: Long)

    fun readWavHeader(file: File): WavHeaderInfo? {
        if (!file.exists() || file.length() < 44L) return null
        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                val header = ByteArray(44)
                raf.readFully(header)
                val bb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
                val channels = bb.getShort(22).toInt()
                val sampleRate = bb.getInt(24)
                val dataBytes = (file.length() - 44L).coerceAtLeast(0L)
                WavHeaderInfo(sampleRate, channels, dataBytes)
            }
        }.getOrNull()
    }
}

fun writeWavHeader(
    out: java.io.OutputStream,
    sampleRate: Int,
    channels: Int,
    bitsPerSample: Int,
    dataBytes: Long
) {
    val byteRate = sampleRate * channels * (bitsPerSample / 8)
    val blockAlign = channels * (bitsPerSample / 8)
    val totalDataLen = dataBytes + 36L
    val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
        put("RIFF".toByteArray())
        putInt(totalDataLen.toInt())
        put("WAVE".toByteArray())
        put("fmt ".toByteArray())
        putInt(16) // PCM chunk size
        putShort(1.toShort()) // AudioFormat PCM = 1
        putShort(channels.toShort())
        putInt(sampleRate)
        putInt(byteRate)
        putShort(blockAlign.toShort())
        putShort(bitsPerSample.toShort())
        put("data".toByteArray())
        putInt(dataBytes.toInt())
    }
    out.write(header.array())
}
