package com.example.data

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import com.example.model.AudioTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class MediaLibraryRepository(private val context: Context) {

    companion object {
        private val SUPPORTED_EXTENSIONS = setOf(
            "mp3", "wav", "flac", "ogg", "aac", "m4a", "opus", "aiff", "aif"
        )
        private val ALBUM_ART_URI = Uri.parse("content://media/external/audio/albumart")
    }

    private val artworkCache = LruCache<Long, Bitmap>(24)

    suspend fun scanAudioLibrary(): List<AudioTrack> = withContext(Dispatchers.IO) {
        val collectionUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }

        val projectionList = mutableListOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DATA
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            projectionList.add(MediaStore.Audio.Media.BITRATE)
        }

        val tracks = mutableListOf<AudioTrack>()
        val sortOrder = "${MediaStore.Audio.Media.TITLE} ASC"

        val minSizeBytes = 2L * 1024L * 1024L // 2 MB minimum to exclude ringtones, SFX, voice notes
        val selection = "${MediaStore.Audio.Media.SIZE} >= ? AND ${MediaStore.Audio.Media.DURATION} >= ?"
        val selectionArgs = arrayOf(minSizeBytes.toString(), "15000")

        runCatching {
            context.contentResolver.query(
                collectionUri,
                projectionList.toTypedArray(),
                selection,
                selectionArgs,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                val dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                val bitrateCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.BITRATE)
                } else -1

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val path = if (dataCol >= 0) cursor.getString(dataCol) ?: "" else ""
                    val mime = cursor.getString(mimeCol) ?: ""
                    val ext = path.substringAfterLast('.', "").lowercase()
                    val sizeBytes = cursor.getLong(sizeCol).coerceAtLeast(0L)
                    val durationMs = cursor.getLong(durationCol).coerceAtLeast(0L)

                    if (sizeBytes < minSizeBytes) continue
                    val lowerPath = path.lowercase()
                    if (lowerPath.contains("/whatsapp/media/whatsapp audio") ||
                        lowerPath.contains("/whatsapp/media/whatsapp voice notes") ||
                        lowerPath.contains("/ringtones/") ||
                        lowerPath.contains("/notifications/") ||
                        lowerPath.contains("/alarms/")
                    ) {
                        continue
                    }

                    val isSupportedFormat = ext in SUPPORTED_EXTENSIONS ||
                        mime.contains("flac", true) ||
                        mime.contains("mpeg", true) ||
                        mime.contains("wav", true) ||
                        mime.contains("ogg", true) ||
                        mime.contains("opus", true) ||
                        mime.contains("aac", true) ||
                        mime.contains("mp4", true) ||
                        mime.contains("aiff", true)

                    if (!isSupportedFormat) continue

                    val contentUri = ContentUris.withAppendedId(collectionUri, id).toString()
                    val albumId = cursor.getLong(albumIdCol)
                    val albumArtUri = ContentUris.withAppendedId(ALBUM_ART_URI, albumId).toString()

                    val rawBitrate = if (bitrateCol >= 0) cursor.getInt(bitrateCol) else 0
                    val estimatedBitrateKbps = when {
                        rawBitrate > 1000 -> rawBitrate / 1000
                        rawBitrate > 0 -> rawBitrate
                        durationMs > 0 -> ((sizeBytes * 8L) / durationMs).toInt().coerceAtLeast(0)
                        else -> 0
                    }

                    val parentFile = if (path.isNotBlank()) File(path).parentFile else null
                    val folderPath = parentFile?.absolutePath ?: "Internal Storage"
                    val folderName = parentFile?.name ?: "Musik"

                    val formatLabel = resolveFormatLabel(ext, mime)

                    tracks.add(
                        AudioTrack(
                            id = id,
                            contentUri = contentUri,
                            filePath = path,
                            title = cursor.getString(titleCol)?.takeIf { it.isNotBlank() }
                                ?: File(path).nameWithoutExtension.ifBlank { "Track $id" },
                            artist = cursor.getString(artistCol)?.takeIf {
                                it.isNotBlank() && it != "<unknown>"
                            } ?: "Artis Tidak Diketahui",
                            album = cursor.getString(albumCol)?.takeIf {
                                it.isNotBlank() && it != "<unknown>"
                            } ?: "Single / Album",
                            albumId = albumId,
                            albumArtUri = albumArtUri,
                            folderName = folderName,
                            folderPath = folderPath,
                            durationMs = durationMs,
                            formatLabel = formatLabel,
                            sampleRateHz = 44100,
                            bitrateKbps = estimatedBitrateKbps,
                            mimeType = mime,
                            sizeBytes = sizeBytes
                        )
                    )
                }
            }
        }
        tracks
    }

    /**
     * Reads exact sample rate (Hz), bitrate (kbps), and embedded artwork for the active track.
     */
    suspend fun enrichTrackTechMetadata(track: AudioTrack): AudioTrack = withContext(Dispatchers.IO) {
        var sampleRate = track.sampleRateHz
        var bitrateKbps = track.bitrateKbps

        val extractor = MediaExtractor()
        runCatching {
            extractor.setDataSource(context, Uri.parse(track.contentUri), null)
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        sampleRate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    }
                    if (fmt.containsKey(MediaFormat.KEY_BIT_RATE)) {
                        val br = fmt.getInteger(MediaFormat.KEY_BIT_RATE)
                        if (br > 0) bitrateKbps = br / 1000
                    }
                    break
                }
            }
        }
        runCatching { extractor.release() }

        if (bitrateKbps <= 0) {
            val retriever = MediaMetadataRetriever()
            runCatching {
                retriever.setDataSource(context, Uri.parse(track.contentUri))
                val brStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                val br = brStr?.toIntOrNull() ?: 0
                if (br > 0) bitrateKbps = br / 1000
            }
            runCatching { retriever.release() }
        }

        track.copy(
            sampleRateHz = sampleRate,
            bitrateKbps = bitrateKbps
        )
    }

    suspend fun loadEmbeddedArtwork(track: AudioTrack): Bitmap? = withContext(Dispatchers.IO) {
        artworkCache.get(track.id)?.let { return@withContext it }

        val retriever = MediaMetadataRetriever()
        val bitmap = try {
            retriever.setDataSource(context, Uri.parse(track.contentUri))
            val pic = retriever.embeddedPicture
            if (pic != null) {
                BitmapFactory.decodeByteArray(pic, 0, pic.size)
            } else {
                null
            }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }

        if (bitmap != null) {
            artworkCache.put(track.id, bitmap)
        }
        bitmap
    }

    private fun resolveFormatLabel(ext: String, mime: String): String {
        return when {
            ext.isNotBlank() -> ext.uppercase()
            mime.contains("flac", true) -> "FLAC"
            mime.contains("opus", true) -> "OPUS"
            mime.contains("ogg", true) -> "OGG"
            mime.contains("wav", true) -> "WAV"
            mime.contains("aiff", true) -> "AIFF"
            mime.contains("aac", true) -> "AAC"
            mime.contains("mp4", true) -> "M4A"
            mime.contains("mpeg", true) -> "MP3"
            else -> "AUDIO"
        }
    }
}
