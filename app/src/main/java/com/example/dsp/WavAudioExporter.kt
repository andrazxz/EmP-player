package com.example.dsp

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.model.AudioTrack
import com.example.model.StemChannelState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import kotlin.math.min

sealed interface ExportResult {
    data class Success(val displayPath: String) : ExportResult
    data class Failure(val reason: String) : ExportResult
}

class WavAudioExporter(private val context: Context) {

    suspend fun exportSingleStem(
        track: AudioTrack,
        channel: StemChannelState
    ): ExportResult = withContext(Dispatchers.IO) {
        val srcPath = channel.cachedWavPath
            ?: return@withContext ExportResult.Failure("File stem belum tersedia di cache.")
        val srcFile = File(srcPath)
        if (!srcFile.exists()) {
            return@withContext ExportResult.Failure("File cache stem tidak ditemukan.")
        }

        val safeTitle = sanitizeFileName(track.title)
        val fileName = "${safeTitle}_${channel.stemType.fileSlug}.wav"

        return@withContext runCatching {
            writeToMusicSonicRadar(fileName) { out ->
                FileInputStream(srcFile).use { input ->
                    val buffer = ByteArray(32_768)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                    }
                }
            }
        }.fold(
            onSuccess = { path -> ExportResult.Success(path) },
            onFailure = { err -> ExportResult.Failure(err.message ?: "Gagal menyimpan WAV.") }
        )
    }

    suspend fun exportActiveMix(
        track: AudioTrack,
        channels: List<StemChannelState>,
        sampleRateHz: Int
    ): ExportResult = withContext(Dispatchers.IO) {
        val anySolo = channels.any { it.isSolo }
        val activeChannels = channels.filter { ch ->
            val audible = if (anySolo) ch.isSolo else !ch.isMuted
            audible && ch.volume > 0.001f && !ch.cachedWavPath.isNullOrBlank()
        }

        if (activeChannels.isEmpty()) {
            return@withContext ExportResult.Failure("Tidak ada jalur stem aktif untuk disimpan.")
        }

        val firstFile = File(activeChannels.first().cachedWavPath!!)
        if (!firstFile.exists() || firstFile.length() <= 44L) {
            return@withContext ExportResult.Failure("Data audio stem tidak valid.")
        }

        val dataBytes = firstFile.length() - 44L
        val totalFrames = dataBytes / 4L
        val safeTitle = sanitizeFileName(track.title)
        val fileName = "${safeTitle}_EMP_Mix_${System.currentTimeMillis() % 10000}.wav"

        return@withContext runCatching {
            writeToMusicSonicRadar(fileName) { rawOut ->
                val out = BufferedOutputStream(rawOut, 65_536)
                writeWavHeader(out, sampleRateHz, 2, 16, dataBytes)

                val rafs = activeChannels.map { RandomAccessFile(it.cachedWavPath!!, "r") }
                try {
                    rafs.forEach { it.seek(44L) }
                    val chunkFrames = 4096
                    val chunkBytes = chunkFrames * 4
                    val readBufs = Array(rafs.size) { ByteArray(chunkBytes) }
                    val mixFloat = FloatArray(chunkFrames * 2)
                    val outBytes = ByteArray(chunkBytes)

                    var framePos = 0L
                    while (framePos < totalFrames) {
                        val framesNow = min(chunkFrames.toLong(), totalFrames - framePos).toInt()
                        val bytesNow = framesNow * 4
                        mixFloat.fill(0f, 0, framesNow * 2)

                        for (i in rafs.indices) {
                            val read = rafs[i].read(readBufs[i], 0, bytesNow)
                            if (read <= 0) continue
                            val gain = activeChannels[i].volume
                            val samples = (read / 2).coerceAtMost(framesNow * 2)
                            val buf = readBufs[i]
                            for (s in 0 until samples) {
                                val lo = buf[s * 2].toInt() and 0xFF
                                val hi = buf[s * 2 + 1].toInt()
                                val v = ((hi shl 8) or lo).toShort()
                                mixFloat[s] += (v / 32768f) * gain
                            }
                        }

                        for (s in 0 until framesNow * 2) {
                            val clamped = (softClipTanh(mixFloat[s]) * 32767f)
                                .toInt()
                                .coerceIn(-32768, 32767)
                            outBytes[s * 2] = (clamped and 0xFF).toByte()
                            outBytes[s * 2 + 1] = ((clamped shr 8) and 0xFF).toByte()
                        }
                        out.write(outBytes, 0, bytesNow)
                        framePos += framesNow
                    }
                    out.flush()
                } finally {
                    rafs.forEach { runCatching { it.close() } }
                }
            }
        }.fold(
            onSuccess = { path -> ExportResult.Success(path) },
            onFailure = { err -> ExportResult.Failure(err.message ?: "Gagal menggabungkan mix WAV.") }
        )
    }

    private fun writeToMusicSonicRadar(
        fileName: String,
        writer: (OutputStream) -> Unit
    ): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Audio.Media.MIME_TYPE, "audio/wav")
                put(
                    MediaStore.Audio.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_MUSIC}/EMP"
                )
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Gagal membuat entri MediaStore.")
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    writer(out)
                } ?: throw IllegalStateException("Gagal membuka stream tulis MediaStore.")
                values.clear()
                values.put(MediaStore.Audio.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                return "Music/EMP/$fileName"
            } catch (t: Throwable) {
                resolver.delete(uri, null, null)
                throw t
            }
        } else {
            @Suppress("DEPRECATION")
            val musicDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
            val targetDir = File(musicDir, "EMP")
            if (!targetDir.exists()) targetDir.mkdirs()
            val outFile = File(targetDir, fileName)
            FileOutputStream(outFile).use { out ->
                writer(out)
            }
            return outFile.absolutePath
        }
    }

    private fun sanitizeFileName(raw: String): String {
        return raw.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            .trim('_')
            .ifBlank { "EMP_Track" }
            .take(48)
    }
}
