package com.example.model

import kotlinx.serialization.Serializable

data class AudioTrack(
    val id: Long,
    val contentUri: String,
    val filePath: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val albumArtUri: String?,
    val folderName: String,
    val folderPath: String,
    val durationMs: Long,
    val formatLabel: String,
    val sampleRateHz: Int,
    val bitrateKbps: Int,
    val mimeType: String,
    val sizeBytes: Long
)

@Serializable
data class EqPreset(
    val name: String,
    val preampDb: Float = 0f,
    val bandsDb: List<Float> = List(10) { 0f },
    val isBuiltIn: Boolean = false
)

enum class RepeatMode {
    OFF,
    ONE,
    CATEGORY,
    ALL
}

enum class LibraryCategory(val label: String) {
    ALL_SONGS("Semua Lagu"),
    FOLDERS("Folder"),
    ARTISTS("Artis"),
    ALBUMS("Album"),
    PLAYLISTS("Playlist")
}

@Serializable
data class CustomPlaylist(
    val id: String,
    val name: String,
    val trackIds: List<Long> = emptyList()
)

enum class StemType(
    val title: String,
    val subtitle: String,
    val fileSlug: String
) {
    VOCAL("Vocal", "Center-Channel & Mid Vocal", "vocal"),
    MELODY("Melody / Lead Guitar", "Upper-Mid Lead Harmonic", "melody_lead"),
    RHYTHM_GUITAR("Rhythm Guitar", "Mid Stereo Strums", "rhythm_guitar"),
    BASS("Bass", "Sub & Low Fundamental", "bass"),
    PIANO("Piano / Keys", "Harmonic Mid-High Resonance", "piano_keys"),
    DRUMS("Drums / Percussion", "Transient Punch & Hats", "drums_perc"),
    OTHER("Other / Ambience", "Wide Side-Channel & Air", "other_ambience")
}

data class StemChannelState(
    val stemType: StemType,
    val volume: Float = 1.0f, // 0.0f .. 1.5f
    val isMuted: Boolean = false,
    val isSolo: Boolean = false,
    val cachedWavPath: String? = null
)

sealed interface StemProcessingState {
    data object Idle : StemProcessingState
    data class Processing(
        val trackId: Long,
        val progress: Float,
        val stageLabel: String
    ) : StemProcessingState
    data class Ready(
        val trackId: Long,
        val channels: List<StemChannelState>,
        val sampleRateHz: Int,
        val durationMs: Long,
        val usedDemucsApi: Boolean
    ) : StemProcessingState
    data class Error(val message: String) : StemProcessingState
}

data class SleepTimerState(
    val isActive: Boolean = false,
    val totalSeconds: Int = 0,
    val remainingSeconds: Int = 0,
    val stopAfterCurrentTrack: Boolean = false,
    val isFadingOut: Boolean = false
)

data class VisualizerFrame(
    val fftBins: List<Float> = List(48) { 0f },
    val waveform: List<Float> = List(64) { 0f },
    val peakLevel: Float = 0f,
    val isCapturing: Boolean = false
)

data class PracticeSettings(
    val pointAMs: Long? = null,
    val pointBMs: Long? = null,
    val isAbLoopEnabled: Boolean = false,
    val tempo: Float = 1.0f,       // 0.5x .. 1.5x
    val pitchSemitones: Int = 0    // -6 .. +6
)

enum class AppThemePreset(val label: String) {
    SLATE_SAGE("Slate Tenang"),
    WARM_SAND("Pasir Hangat"),
    LAVENDER_MIST("Kabut Lavender"),
    FOREST_DUSK("Senja Hutan"),
    CUSTOM_PHOTO("Foto Saya")
}
