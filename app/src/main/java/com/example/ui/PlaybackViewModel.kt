package com.example.ui

import android.app.Application
import android.content.ComponentName
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.data.MediaLibraryRepository
import com.example.data.PreferencesRepository
import com.example.data.SonicRadarSettings
import com.example.dsp.AudioSessionHolder
import com.example.dsp.DspEngine
import com.example.dsp.ExportResult
import com.example.dsp.StemSeparatorEngine
import com.example.dsp.StemSyncPlayer
import com.example.dsp.WavAudioExporter
import com.example.model.AppThemePreset
import com.example.model.AudioTrack
import com.example.model.CustomPlaylist
import com.example.model.EqPreset
import com.example.model.LibraryCategory
import com.example.model.PracticeSettings
import com.example.model.RepeatMode
import com.example.model.SleepTimerState
import com.example.model.StemChannelState
import com.example.model.StemProcessingState
import com.example.model.StemType
import com.example.model.VisualizerFrame
import com.example.service.SonicRadarPlaybackService
import com.example.ui.theme.ThemeColorExtractor
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID
import kotlin.math.pow

class PlaybackViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val libraryRepo = MediaLibraryRepository(appContext)
    private val prefsRepo = PreferencesRepository(appContext)
    private val dspEngine = AudioSessionHolder.getDspEngine(appContext)
    private val visualizerController = AudioSessionHolder.getVisualizerController(appContext)
    private val stemEngine = StemSeparatorEngine(appContext)
    private val stemSyncPlayer = StemSyncPlayer(appContext)
    private val wavExporter = WavAudioExporter(appContext)

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null

    val settings: StateFlow<SonicRadarSettings> = prefsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, SonicRadarSettings())

    val visualizerFrame: StateFlow<VisualizerFrame> = visualizerController.frame
    val isDspAttached: StateFlow<Boolean> = dspEngine.isAttached
    val usingDynamicsProcessing: StateFlow<Boolean> = dspEngine.usingDynamicsProcessing

    private val _allTracks = MutableStateFlow<List<AudioTrack>>(emptyList())
    val allTracks: StateFlow<List<AudioTrack>> = _allTracks.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _queue = MutableStateFlow<List<AudioTrack>>(emptyList())
    val queue: StateFlow<List<AudioTrack>> = _queue.asStateFlow()

    private var unshuffledQueue: List<AudioTrack> = emptyList()
    private var activeCategoryContext: List<AudioTrack> = emptyList()

    private val _currentTrack = MutableStateFlow<AudioTrack?>(null)
    val currentTrack: StateFlow<AudioTrack?> = _currentTrack.asStateFlow()

    private val _currentArtwork = MutableStateFlow<Bitmap?>(null)
    val currentArtwork: StateFlow<Bitmap?> = _currentArtwork.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private val _durationMs = MutableStateFlow(0L)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    private val _isShuffleEnabled = MutableStateFlow(false)
    val isShuffleEnabled: StateFlow<Boolean> = _isShuffleEnabled.asStateFlow()

    private val _repeatMode = MutableStateFlow(RepeatMode.ALL)
    val repeatMode: StateFlow<RepeatMode> = _repeatMode.asStateFlow()

    private val _practice = MutableStateFlow(PracticeSettings())
    val practice: StateFlow<PracticeSettings> = _practice.asStateFlow()

    private val _sleepTimer = MutableStateFlow(SleepTimerState())
    val sleepTimer: StateFlow<SleepTimerState> = _sleepTimer.asStateFlow()

    private val _stemState = MutableStateFlow<StemProcessingState>(StemProcessingState.Idle)
    val stemState: StateFlow<StemProcessingState> = _stemState.asStateFlow()

    private val _isStemMixPlaybackActive = MutableStateFlow(false)
    val isStemMixPlaybackActive: StateFlow<Boolean> = _isStemMixPlaybackActive.asStateFlow()

    private val _selectedCategory = MutableStateFlow(LibraryCategory.ALL_SONGS)
    val selectedCategory: StateFlow<LibraryCategory> = _selectedCategory.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _hasAudioPermission = MutableStateFlow(false)
    val hasAudioPermission: StateFlow<Boolean> = _hasAudioPermission.asStateFlow()

    private val _hasRecordPermission = MutableStateFlow(visualizerController.hasRecordAudioPermission())
    val hasRecordPermission: StateFlow<Boolean> = _hasRecordPermission.asStateFlow()

    private val _uiMessages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val uiMessages: SharedFlow<String> = _uiMessages.asSharedFlow()

    private var sleepTimerJob: Job? = null
    private var positionTickerJob: Job? = null
    private var stemSeparateJob: Job? = null

    init {
        connectToMediaService()
        observeSettingsForDsp()
        observeStemPlayer()
        startPositionTicker()
    }

    private fun connectToMediaService() {
        val sessionToken = SessionToken(
            appContext,
            ComponentName(appContext, SonicRadarPlaybackService::class.java)
        )
        val future = MediaController.Builder(appContext, sessionToken).buildAsync()
        controllerFuture = future
        future.addListener({
            runCatching {
                val controller = future.get()
                mediaController = controller
                setupControllerListener(controller)
            }
        }, MoreExecutors.directExecutor())
    }

    private fun setupControllerListener(controller: MediaController) {
        controller.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (!_isStemMixPlaybackActive.value) {
                    _isPlaying.value = isPlaying
                    visualizerController.setAudioPlaying(isPlaying)
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val trackId = mediaItem?.mediaId?.toLongOrNull() ?: return
                val found = _queue.value.firstOrNull { it.id == trackId }
                    ?: _allTracks.value.firstOrNull { it.id == trackId }
                if (found != null) {
                    onActiveTrackChanged(found)
                }
                if (_sleepTimer.value.stopAfterCurrentTrack && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                    controller.pause()
                    _sleepTimer.value = SleepTimerState()
                    _uiMessages.tryEmit("Sleep Timer: Pemutaran dihentikan setelah lagu selesai.")
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED && _sleepTimer.value.stopAfterCurrentTrack) {
                    controller.pause()
                    _sleepTimer.value = SleepTimerState()
                    _uiMessages.tryEmit("Sleep Timer: Lagu selesai, musik dihentikan.")
                }
            }
        })
    }

    private fun observeSettingsForDsp() {
        viewModelScope.launch {
            settings.collectLatest { s ->
                dspEngine.updateSettings(
                    eqEnabled = s.eqEnabled,
                    limiterEnabled = s.limiterEnabled,
                    preampDb = s.preampDb,
                    bandsDb = s.bandsDb
                )
                visualizerController.setUserEnabled(s.visualizerEnabled)
            }
        }
    }

    private fun observeStemPlayer() {
        stemSyncPlayer.onPlaybackCompleted = {
            viewModelScope.launch {
                if (_sleepTimer.value.stopAfterCurrentTrack) {
                    _sleepTimer.value = SleepTimerState()
                    _isPlaying.value = false
                } else if (_repeatMode.value == RepeatMode.ONE) {
                    stemSyncPlayer.seekTo(0L)
                    stemSyncPlayer.play()
                }
            }
        }
        viewModelScope.launch {
            stemSyncPlayer.isPlaying.collect { playing ->
                if (_isStemMixPlaybackActive.value) {
                    _isPlaying.value = playing
                }
            }
        }
        viewModelScope.launch {
            stemSyncPlayer.positionMs.collect { pos ->
                if (_isStemMixPlaybackActive.value) {
                    _positionMs.value = pos
                    checkAbLoop(pos)
                }
            }
        }
        viewModelScope.launch {
            stemSyncPlayer.durationMs.collect { dur ->
                if (_isStemMixPlaybackActive.value && dur > 0L) {
                    _durationMs.value = dur
                }
            }
        }
    }

    private fun startPositionTicker() {
        positionTickerJob?.cancel()
        positionTickerJob = viewModelScope.launch {
            while (isActive) {
                if (!_isStemMixPlaybackActive.value) {
                    val controller = mediaController
                    if (controller != null) {
                        val pos = controller.currentPosition.coerceAtLeast(0L)
                        val dur = controller.duration.takeIf { it > 0L }
                            ?: _currentTrack.value?.durationMs ?: 0L
                        _positionMs.value = pos
                        _durationMs.value = dur
                        checkAbLoop(pos)
                    }
                }
                delay(50L)
            }
        }
    }

    private fun checkAbLoop(currentPosMs: Long) {
        val p = _practice.value
        if (!p.isAbLoopEnabled) return
        val a = p.pointAMs ?: return
        val b = p.pointBMs ?: return
        if (b > a + 300L && currentPosMs >= b) {
            seekTo(a)
        }
    }

    fun onPermissionsUpdated(hasAudio: Boolean, hasRecord: Boolean) {
        val wasAudioGranted = _hasAudioPermission.value
        _hasAudioPermission.value = hasAudio
        _hasRecordPermission.value = hasRecord
        if (hasRecord) {
            visualizerController.onPermissionGranted()
        }
        if (hasAudio && (!wasAudioGranted || _allTracks.value.isEmpty())) {
            scanLibrary()
        }
    }

    fun onAppForegroundChanged(inForeground: Boolean) {
        visualizerController.setAppForeground(inForeground)
    }

    fun scanLibrary() {
        if (_isScanning.value) return
        viewModelScope.launch {
            _isScanning.value = true
            val tracks = libraryRepo.scanAudioLibrary()
            _allTracks.value = tracks
            if (_queue.value.isEmpty() && tracks.isNotEmpty()) {
                _queue.value = tracks
                unshuffledQueue = tracks
                activeCategoryContext = tracks
                loadQueueIntoController(tracks, startIndex = 0, playImmediately = false)
            }
            _isScanning.value = false
        }
    }

    fun setSelectedCategory(category: LibraryCategory) {
        _selectedCategory.value = category
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun playTrackFromList(track: AudioTrack, sourceList: List<AudioTrack>) {
        val list = if (sourceList.isEmpty()) listOf(track) else sourceList
        activeCategoryContext = list
        unshuffledQueue = list

        val effectiveList = if (_isShuffleEnabled.value) {
            val rest = list.filter { it.id != track.id }.shuffled()
            listOf(track) + rest
        } else {
            list
        }

        _queue.value = effectiveList
        val startIndex = effectiveList.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        switchOutOfStemModeIfNeeded()
        loadQueueIntoController(effectiveList, startIndex = startIndex, playImmediately = true)
    }

    private fun loadQueueIntoController(
        tracks: List<AudioTrack>,
        startIndex: Int,
        playImmediately: Boolean
    ) {
        val controller = mediaController ?: return
        val mediaItems = tracks.map { it.toMediaItem() }
        controller.setMediaItems(mediaItems, startIndex, 0L)
        applyControllerRepeatAndShuffle(controller)
        applyPracticePlaybackParameters()
        controller.prepare()
        if (playImmediately) {
            controller.play()
        }
        tracks.getOrNull(startIndex)?.let { onActiveTrackChanged(it) }
    }

    private fun onActiveTrackChanged(track: AudioTrack) {
        _currentTrack.value = track
        _durationMs.value = track.durationMs
        _practice.value = _practice.value.copy(pointAMs = null, pointBMs = null, isAbLoopEnabled = false)

        viewModelScope.launch {
            val enriched = libraryRepo.enrichTrackTechMetadata(track)
            if (_currentTrack.value?.id == enriched.id) {
                _currentTrack.value = enriched
            }
            val art = libraryRepo.loadEmbeddedArtwork(enriched)
            if (_currentTrack.value?.id == enriched.id) {
                _currentArtwork.value = art
            }
        }

        // Check if cached 7-stems already exist for instant readiness
        val cached = stemEngine.loadCachedStems(track)
        _stemState.value = if (cached != null) {
            StemProcessingState.Ready(
                trackId = track.id,
                channels = cached.channels,
                sampleRateHz = cached.sampleRateHz,
                durationMs = cached.durationMs,
                usedDemucsApi = cached.usedDemucsApi
            )
        } else {
            StemProcessingState.Idle
        }
    }

    fun togglePlayPause() {
        if (_isStemMixPlaybackActive.value) {
            if (stemSyncPlayer.isPlaying.value) stemSyncPlayer.pause() else stemSyncPlayer.play()
            return
        }
        val controller = mediaController ?: return
        if (controller.isPlaying) {
            controller.pause()
        } else {
            if (controller.mediaItemCount == 0 && _queue.value.isNotEmpty()) {
                loadQueueIntoController(_queue.value, 0, true)
            } else {
                controller.play()
            }
        }
    }

    fun skipNext() {
        switchOutOfStemModeIfNeeded()
        val controller = mediaController ?: return
        if (controller.hasNextMediaItem()) {
            controller.seekToNextMediaItem()
        } else if (_queue.value.isNotEmpty()) {
            controller.seekTo(0, 0L)
        }
        controller.play()
    }

    fun skipPrevious() {
        switchOutOfStemModeIfNeeded()
        val controller = mediaController ?: return
        if (controller.currentPosition > 3000L) {
            controller.seekTo(0L)
        } else if (controller.hasPreviousMediaItem()) {
            controller.seekToPreviousMediaItem()
        } else if (_queue.value.isNotEmpty()) {
            controller.seekTo(_queue.value.lastIndex, 0L)
        }
        controller.play()
    }

    fun seekTo(positionMs: Long) {
        val target = positionMs.coerceIn(0L, _durationMs.value.coerceAtLeast(1L))
        _positionMs.value = target
        if (_isStemMixPlaybackActive.value) {
            stemSyncPlayer.seekTo(target)
        } else {
            mediaController?.seekTo(target)
        }
    }

    fun toggleShuffle() {
        val newShuffle = !_isShuffleEnabled.value
        _isShuffleEnabled.value = newShuffle
        val current = _currentTrack.value
        val currentList = _queue.value
        if (currentList.isEmpty()) return

        val reordered = if (newShuffle) {
            if (unshuffledQueue.isEmpty()) unshuffledQueue = currentList
            if (current != null) {
                val others = currentList.filter { it.id != current.id }.shuffled()
                listOf(current) + others
            } else {
                currentList.shuffled()
            }
        } else {
            unshuffledQueue.ifEmpty { currentList }
        }
        updateQueueOrderPreservingCurrent(reordered)
    }

    fun cycleRepeatMode() {
        val next = when (_repeatMode.value) {
            RepeatMode.OFF -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.CATEGORY
            RepeatMode.CATEGORY -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.OFF
        }
        _repeatMode.value = next

        if (next == RepeatMode.CATEGORY && activeCategoryContext.isNotEmpty()) {
            val current = _currentTrack.value
            val scoped = if (current != null && activeCategoryContext.none { it.id == current.id }) {
                listOf(current) + activeCategoryContext
            } else {
                activeCategoryContext
            }
            updateQueueOrderPreservingCurrent(scoped)
        }
        mediaController?.let { applyControllerRepeatAndShuffle(it) }
    }

    private fun applyControllerRepeatAndShuffle(controller: MediaController) {
        controller.shuffleModeEnabled = false // we manage uniform Fisher-Yates shuffle explicitly
        controller.repeatMode = when (_repeatMode.value) {
            RepeatMode.OFF -> Player.REPEAT_MODE_OFF
            RepeatMode.ONE -> Player.REPEAT_MODE_ONE
            RepeatMode.CATEGORY, RepeatMode.ALL -> Player.REPEAT_MODE_ALL
        }
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        val list = _queue.value.toMutableList()
        if (fromIndex !in list.indices || toIndex !in list.indices || fromIndex == toIndex) return
        val item = list.removeAt(fromIndex)
        list.add(toIndex, item)
        _queue.value = list
        if (!_isShuffleEnabled.value) unshuffledQueue = list
        mediaController?.moveMediaItem(fromIndex, toIndex)
    }

    fun removeFromQueue(index: Int) {
        val list = _queue.value.toMutableList()
        if (index !in list.indices) return
        val removed = list.removeAt(index)
        _queue.value = list
        if (!_isShuffleEnabled.value) unshuffledQueue = list
        mediaController?.removeMediaItem(index)
        if (_currentTrack.value?.id == removed.id && list.isNotEmpty()) {
            _currentTrack.value = list.first()
        }
    }

    fun enqueueTrack(track: AudioTrack) {
        val list = _queue.value.toMutableList()
        list.add(track)
        _queue.value = list
        if (!_isShuffleEnabled.value) unshuffledQueue = list
        mediaController?.addMediaItem(track.toMediaItem())
        _uiMessages.tryEmit("Ditambahkan ke antrean: ${track.title}")
    }

    fun playFromQueueIndex(index: Int) {
        val list = _queue.value
        if (index !in list.indices) return
        switchOutOfStemModeIfNeeded()
        val controller = mediaController ?: return
        controller.seekTo(index, 0L)
        controller.play()
        onActiveTrackChanged(list[index])
    }

    private fun updateQueueOrderPreservingCurrent(newOrder: List<AudioTrack>) {
        val current = _currentTrack.value
        val controller = mediaController
        val pos = controller?.currentPosition ?: 0L
        val wasPlaying = controller?.isPlaying == true
        _queue.value = newOrder
        if (controller != null) {
            val idx = if (current != null) newOrder.indexOfFirst { it.id == current.id }.coerceAtLeast(0) else 0
            controller.setMediaItems(newOrder.map { it.toMediaItem() }, idx, pos)
            applyControllerRepeatAndShuffle(controller)
            controller.prepare()
            if (wasPlaying) controller.play()
        }
    }

    // --- Practice: A-B Loop, Tempo, Pitch ---
    fun setLoopPointA() {
        val pos = _positionMs.value
        val b = _practice.value.pointBMs
        val validB = if (b != null && b > pos + 300L) b else null
        _practice.value = _practice.value.copy(
            pointAMs = pos,
            pointBMs = validB,
            isAbLoopEnabled = validB != null
        )
    }

    fun setLoopPointB() {
        val pos = _positionMs.value
        val a = _practice.value.pointAMs ?: 0L
        if (pos <= a + 300L) {
            _uiMessages.tryEmit("Titik B harus berada setelah Titik A.")
            return
        }
        _practice.value = _practice.value.copy(
            pointAMs = a,
            pointBMs = pos,
            isAbLoopEnabled = true
        )
    }

    fun toggleAbLoop() {
        val p = _practice.value
        if (p.pointAMs != null && p.pointBMs != null) {
            _practice.value = p.copy(isAbLoopEnabled = !p.isAbLoopEnabled)
        }
    }

    fun clearAbLoop() {
        _practice.value = _practice.value.copy(
            pointAMs = null,
            pointBMs = null,
            isAbLoopEnabled = false
        )
    }

    fun setTempo(tempo: Float) {
        val clamped = tempo.coerceIn(0.5f, 1.5f)
        _practice.value = _practice.value.copy(tempo = clamped)
        applyPracticePlaybackParameters()
    }

    fun setPitchSemitones(semitones: Int) {
        val clamped = semitones.coerceIn(-6, 6)
        _practice.value = _practice.value.copy(pitchSemitones = clamped)
        applyPracticePlaybackParameters()
    }

    fun resetTempoAndPitch() {
        _practice.value = _practice.value.copy(tempo = 1.0f, pitchSemitones = 0)
        applyPracticePlaybackParameters()
    }

    private fun applyPracticePlaybackParameters() {
        val p = _practice.value
        val pitchFactor = 2.0.pow(p.pitchSemitones / 12.0).toFloat()
        mediaController?.setPlaybackParameters(PlaybackParameters(p.tempo, pitchFactor))
        stemSyncPlayer.setPlaybackParameters(p.tempo, pitchFactor)
    }

    // --- 10-Band EQ & Presets ---
    fun toggleEqEnabled(enabled: Boolean) {
        val s = settings.value
        viewModelScope.launch {
            prefsRepo.saveEqState(enabled, s.limiterEnabled, s.activePresetName, s.preampDb, s.bandsDb)
        }
    }

    fun toggleLimiterEnabled(enabled: Boolean) {
        val s = settings.value
        viewModelScope.launch {
            prefsRepo.saveEqState(s.eqEnabled, enabled, s.activePresetName, s.preampDb, s.bandsDb)
        }
    }

    fun updatePreampGain(preampDb: Float) {
        val s = settings.value
        val clamped = preampDb.coerceIn(-12f, 12f)
        viewModelScope.launch {
            prefsRepo.saveEqState(s.eqEnabled, s.limiterEnabled, "Custom", clamped, s.bandsDb)
        }
    }

    fun updateEqBand(index: Int, gainDb: Float) {
        val s = settings.value
        val updated = s.bandsDb.toMutableList()
        if (index !in updated.indices) return
        updated[index] = gainDb.coerceIn(-12f, 12f)
        viewModelScope.launch {
            prefsRepo.saveEqState(s.eqEnabled, s.limiterEnabled, "Custom", s.preampDb, updated)
        }
    }

    fun applyEqPreset(preset: EqPreset) {
        val s = settings.value
        viewModelScope.launch {
            prefsRepo.saveEqState(s.eqEnabled, s.limiterEnabled, preset.name, preset.preampDb, preset.bandsDb)
        }
    }

    fun resetEqFlat() {
        applyEqPreset(DspEngine.BUILT_IN_PRESETS.first())
    }

    fun saveCustomEqPreset(name: String) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        val s = settings.value
        viewModelScope.launch {
            prefsRepo.saveCustomPreset(
                EqPreset(
                    name = trimmed,
                    preampDb = s.preampDb,
                    bandsDb = s.bandsDb,
                    isBuiltIn = false
                )
            )
            _uiMessages.tryEmit("Preset '$trimmed' tersimpan.")
        }
    }

    fun deleteCustomEqPreset(name: String) {
        viewModelScope.launch {
            prefsRepo.deleteCustomPreset(name)
        }
    }

    // --- Visualizer Battery Toggle ---
    fun toggleVisualizer(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setVisualizerEnabled(enabled)
        }
    }

    // --- Demucs API URL Setting ---
    fun saveDemucsApiUrl(url: String) {
        viewModelScope.launch {
            prefsRepo.setDemucsApiUrl(url)
            _uiMessages.tryEmit("Pengaturan URL API Demucs disimpan.")
        }
    }

    // --- Theme & Custom Photo Wallpaper ---
    fun selectThemePreset(preset: AppThemePreset) {
        viewModelScope.launch {
            prefsRepo.setThemePreset(preset)
        }
    }

    fun applyCustomPhotoTheme(photoUri: Uri) {
        viewModelScope.launch {
            _uiMessages.tryEmit("Menyesuaikan palet tema dengan foto...")
            val extracted = ThemeColorExtractor.saveAndExtractFromUri(appContext, photoUri)
            if (extracted != null) {
                prefsRepo.saveCustomPhotoTheme(
                    wallpaperPath = extracted.wallpaperPath,
                    primaryArgb = extracted.primaryArgb,
                    secondaryArgb = extracted.secondaryArgb,
                    scrimAlpha = extracted.recommendedScrimAlpha,
                    surfaceAlpha = extracted.recommendedSurfaceAlpha
                )
                _uiMessages.tryEmit("Tema foto diterapkan dengan kontras adaptif.")
            } else {
                _uiMessages.tryEmit("Gagal membaca file foto yang dipilih.")
            }
        }
    }

    fun updateWallpaperScrimAlpha(alpha: Float) {
        viewModelScope.launch {
            prefsRepo.setWallpaperScrimAlpha(alpha)
        }
    }

    // --- 7-Stem Mixer, Cache & WAV Export ---
    fun separateCurrentTrackStems() {
        val track = _currentTrack.value ?: run {
            _uiMessages.tryEmit("Pilih lagu terlebih dahulu untuk memisahkan stem.")
            return
        }
        stemSeparateJob?.cancel()
        stemSeparateJob = viewModelScope.launch {
            _stemState.value = StemProcessingState.Processing(
                trackId = track.id,
                progress = 0.05f,
                stageLabel = "Menyiapkan DSP 7-Stem Engine..."
            )
            try {
                val result = stemEngine.separateAndCache(
                    track = track,
                    demucsApiUrl = settings.value.demucsApiUrl
                ) { progress, label ->
                    _stemState.value = StemProcessingState.Processing(
                        trackId = track.id,
                        progress = progress,
                        stageLabel = label
                    )
                }
                _stemState.value = StemProcessingState.Ready(
                    trackId = track.id,
                    channels = result.channels,
                    sampleRateHz = result.sampleRateHz,
                    durationMs = result.durationMs,
                    usedDemucsApi = result.usedDemucsApi
                )
                stemSyncPlayer.loadStems(result.channels, result.sampleRateHz, result.durationMs)
            } catch (t: Throwable) {
                _stemState.value = StemProcessingState.Error(
                    t.message ?: "Gagal memisahkan 7 stem."
                )
            }
        }
    }

    fun toggleStemMixPlayback(enable: Boolean) {
        val ready = _stemState.value as? StemProcessingState.Ready ?: return
        if (enable == _isStemMixPlaybackActive.value) return

        if (enable) {
            val pos = mediaController?.currentPosition ?: 0L
            val wasPlaying = mediaController?.isPlaying == true
            mediaController?.pause()

            stemSyncPlayer.loadStems(ready.channels, ready.sampleRateHz, ready.durationMs)
            applyPracticePlaybackParameters()
            stemSyncPlayer.seekTo(pos)
            _isStemMixPlaybackActive.value = true
            if (wasPlaying) {
                stemSyncPlayer.play()
            }
        } else {
            val pos = stemSyncPlayer.positionMs.value
            val wasPlaying = stemSyncPlayer.isPlaying.value
            stemSyncPlayer.pause()
            _isStemMixPlaybackActive.value = false
            mediaController?.let { controller ->
                controller.seekTo(pos)
                if (wasPlaying) controller.play()
            }
        }
    }

    private fun switchOutOfStemModeIfNeeded() {
        if (_isStemMixPlaybackActive.value) {
            stemSyncPlayer.stop()
            _isStemMixPlaybackActive.value = false
        }
    }

    fun toggleStemMute(stemType: StemType) {
        val ready = _stemState.value as? StemProcessingState.Ready ?: return
        val updated = ready.channels.map { ch ->
            if (ch.stemType == stemType) ch.copy(isMuted = !ch.isMuted, isSolo = false) else ch
        }
        _stemState.value = ready.copy(channels = updated)
        stemSyncPlayer.updateChannels(updated)
    }

    fun toggleStemSolo(stemType: StemType) {
        val ready = _stemState.value as? StemProcessingState.Ready ?: return
        val updated = ready.channels.map { ch ->
            if (ch.stemType == stemType) {
                val nextSolo = !ch.isSolo
                ch.copy(isSolo = nextSolo, isMuted = if (nextSolo) false else ch.isMuted)
            } else ch
        }
        _stemState.value = ready.copy(channels = updated)
        stemSyncPlayer.updateChannels(updated)
    }

    fun setStemVolume(stemType: StemType, volume: Float) {
        val ready = _stemState.value as? StemProcessingState.Ready ?: return
        val clamped = volume.coerceIn(0f, 1.5f)
        val updated = ready.channels.map { ch ->
            if (ch.stemType == stemType) ch.copy(volume = clamped) else ch
        }
        _stemState.value = ready.copy(channels = updated)
        stemSyncPlayer.updateChannels(updated)
    }

    fun exportSingleStem(stemType: StemType) {
        val track = _currentTrack.value ?: return
        val ready = _stemState.value as? StemProcessingState.Ready ?: return
        val channel = ready.channels.firstOrNull { it.stemType == stemType } ?: return
        viewModelScope.launch {
            _uiMessages.tryEmit("Menyimpan ${stemType.title} ke WAV...")
            when (val res = wavExporter.exportSingleStem(track, channel)) {
                is ExportResult.Success -> _uiMessages.tryEmit("Tersimpan: ${res.displayPath}")
                is ExportResult.Failure -> _uiMessages.tryEmit("Error: ${res.reason}")
            }
        }
    }

    fun exportActiveMix() {
        val track = _currentTrack.value ?: return
        val ready = _stemState.value as? StemProcessingState.Ready ?: return
        viewModelScope.launch {
            _uiMessages.tryEmit("Menggabungkan mix aktif ke WAV...")
            when (val res = wavExporter.exportActiveMix(track, ready.channels, ready.sampleRateHz)) {
                is ExportResult.Success -> _uiMessages.tryEmit("Mix tersimpan: ${res.displayPath}")
                is ExportResult.Failure -> _uiMessages.tryEmit("Error: ${res.reason}")
            }
        }
    }

    // --- Sleep Timer with 10s Smart Fade-Out ---
    fun startSleepTimer(minutes: Int) {
        val totalSec = (minutes.coerceAtLeast(1)) * 60
        sleepTimerJob?.cancel()
        setEffectivePlayerVolume(1.0f)
        _sleepTimer.value = SleepTimerState(
            isActive = true,
            totalSeconds = totalSec,
            remainingSeconds = totalSec,
            stopAfterCurrentTrack = false,
            isFadingOut = false
        )
        runSleepCountdown()
    }

    fun setStopAfterCurrentTrack() {
        sleepTimerJob?.cancel()
        setEffectivePlayerVolume(1.0f)
        _sleepTimer.value = SleepTimerState(
            isActive = true,
            stopAfterCurrentTrack = true
        )
        _uiMessages.tryEmit("Musik akan berhenti setelah lagu ini selesai.")
    }

    fun addFiveMinutesToSleepTimer() {
        val current = _sleepTimer.value
        if (!current.isActive || current.stopAfterCurrentTrack) {
            startSleepTimer(5)
            return
        }
        setEffectivePlayerVolume(1.0f)
        _sleepTimer.value = current.copy(
            totalSeconds = current.totalSeconds + 300,
            remainingSeconds = current.remainingSeconds + 300,
            isFadingOut = false
        )
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        setEffectivePlayerVolume(1.0f)
        _sleepTimer.value = SleepTimerState()
    }

    private fun runSleepCountdown() {
        sleepTimerJob = viewModelScope.launch {
            while (isActive) {
                delay(1000L)
                val current = _sleepTimer.value
                if (!current.isActive || current.stopAfterCurrentTrack) break

                val nextRemaining = (current.remainingSeconds - 1).coerceAtLeast(0)
                val fading = nextRemaining in 1..10
                if (fading) {
                    val gain = (nextRemaining / 10f).coerceIn(0f, 1f)
                    setEffectivePlayerVolume(gain)
                }

                if (nextRemaining <= 0) {
                    pauseAllPlayback()
                    setEffectivePlayerVolume(1.0f)
                    _sleepTimer.value = SleepTimerState()
                    _uiMessages.tryEmit("Sleep Timer selesai (Smart Fade-Out).")
                    break
                } else {
                    _sleepTimer.value = current.copy(
                        remainingSeconds = nextRemaining,
                        isFadingOut = fading
                    )
                }
            }
        }
    }

    private fun setEffectivePlayerVolume(vol: Float) {
        mediaController?.volume = vol
        stemSyncPlayer.setMasterVolume(vol)
    }

    private fun pauseAllPlayback() {
        mediaController?.pause()
        stemSyncPlayer.pause()
    }

    // --- Custom Playlists ---
    fun createPlaylist(name: String, initialTrackId: Long? = null) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        val newPlaylist = CustomPlaylist(
            id = UUID.randomUUID().toString(),
            name = trimmed,
            trackIds = initialTrackId?.let { listOf(it) } ?: emptyList()
        )
        viewModelScope.launch {
            prefsRepo.saveCustomPlaylists(settings.value.customPlaylists + newPlaylist)
            _uiMessages.tryEmit("Playlist '$trimmed' dibuat.")
        }
    }

    fun addTrackToPlaylist(playlistId: String, trackId: Long) {
        val updated = settings.value.customPlaylists.map { pl ->
            if (pl.id == playlistId && trackId !in pl.trackIds) {
                pl.copy(trackIds = pl.trackIds + trackId)
            } else pl
        }
        viewModelScope.launch {
            prefsRepo.saveCustomPlaylists(updated)
            _uiMessages.tryEmit("Lagu ditambahkan ke playlist.")
        }
    }

    fun removeTrackFromPlaylist(playlistId: String, trackId: Long) {
        val updated = settings.value.customPlaylists.map { pl ->
            if (pl.id == playlistId) pl.copy(trackIds = pl.trackIds - trackId) else pl
        }
        viewModelScope.launch {
            prefsRepo.saveCustomPlaylists(updated)
        }
    }

    fun deletePlaylist(playlistId: String) {
        val updated = settings.value.customPlaylists.filterNot { it.id == playlistId }
        viewModelScope.launch {
            prefsRepo.saveCustomPlaylists(updated)
        }
    }

    private fun AudioTrack.toMediaItem(): MediaItem {
        val extras = Bundle().apply {
            putString("FORMAT", formatLabel)
            putInt("SAMPLE_RATE", sampleRateHz)
            putInt("BITRATE", bitrateKbps)
        }
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            .setArtworkUri(albumArtUri?.let { Uri.parse(it) })
            .setExtras(extras)
            .build()

        return MediaItem.Builder()
            .setMediaId(id.toString())
            .setUri(Uri.parse(contentUri))
            .setMediaMetadata(metadata)
            .build()
    }

    override fun onCleared() {
        positionTickerJob?.cancel()
        sleepTimerJob?.cancel()
        stemSeparateJob?.cancel()
        stemSyncPlayer.stop()
        controllerFuture?.let { MediaController.releaseFuture(it) }
        super.onCleared()
    }
}
