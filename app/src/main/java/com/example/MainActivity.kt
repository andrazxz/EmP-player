package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import coil.compose.AsyncImage
import com.example.model.AppThemePreset
import com.example.ui.PlaybackViewModel
import com.example.ui.components.SettingsDialog
import com.example.ui.components.SleepTimerDialog
import com.example.ui.components.ThemeDialog
import com.example.ui.screens.EqualizerScreen
import com.example.ui.screens.LibraryQueueScreen
import com.example.ui.screens.PlayerScreen
import com.example.ui.screens.StemMixerScreen
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SonicRadarTheme
import kotlinx.serialization.Serializable
import java.io.File

@Serializable
object PlayerRoute

@Serializable
object LibraryQueueRoute

@Serializable
object EqualizerRoute

@Serializable
object StemMixerRoute

data class SonicNavTab<T : Any>(
    val route: T,
    val label: String,
    val icon: ImageVector,
    val testTag: String
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SonicRadarApp()
        }
    }
}

@Composable
fun SonicRadarApp(
    viewModel: PlaybackViewModel = viewModel()
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val allTracks by viewModel.allTracks.collectAsStateWithLifecycle()
    val isScanning by viewModel.isScanning.collectAsStateWithLifecycle()
    val queue by viewModel.queue.collectAsStateWithLifecycle()
    val currentTrack by viewModel.currentTrack.collectAsStateWithLifecycle()
    val artworkBitmap by viewModel.currentArtwork.collectAsStateWithLifecycle()
    val isPlaying by viewModel.isPlaying.collectAsStateWithLifecycle()
    val positionMs by viewModel.positionMs.collectAsStateWithLifecycle()
    val durationMs by viewModel.durationMs.collectAsStateWithLifecycle()
    val isShuffleEnabled by viewModel.isShuffleEnabled.collectAsStateWithLifecycle()
    val repeatMode by viewModel.repeatMode.collectAsStateWithLifecycle()
    val practice by viewModel.practice.collectAsStateWithLifecycle()
    val sleepTimer by viewModel.sleepTimer.collectAsStateWithLifecycle()
    val visualizerFrame by viewModel.visualizerFrame.collectAsStateWithLifecycle()
    val isDspAttached by viewModel.isDspAttached.collectAsStateWithLifecycle()
    val usingDynamicsProcessing by viewModel.usingDynamicsProcessing.collectAsStateWithLifecycle()
    val stemState by viewModel.stemState.collectAsStateWithLifecycle()
    val isStemMixActive by viewModel.isStemMixPlaybackActive.collectAsStateWithLifecycle()
    val selectedCategory by viewModel.selectedCategory.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val hasAudioPermission by viewModel.hasAudioPermission.collectAsStateWithLifecycle()
    val hasRecordPermission by viewModel.hasRecordPermission.collectAsStateWithLifecycle()

    var showSleepTimerDialog by remember { mutableStateOf(false) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }

    val wallpaperFile = remember(settings.customWallpaperPath) {
        if (settings.customWallpaperPath.isNotBlank()) File(settings.customWallpaperPath) else null
    }
    val hasCustomWallpaper = wallpaperFile?.exists() == true
    val isPhotoThemeActive = hasCustomWallpaper && settings.themePreset == AppThemePreset.CUSTOM_PHOTO

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.applyCustomPhotoTheme(uri)
        }
    }

    val requiredPermissions = remember {
        buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.READ_MEDIA_AUDIO)
                add(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                add(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
            add(Manifest.permission.RECORD_AUDIO)
        }.toTypedArray()
    }

    fun checkCurrentPermissions() {
        val audioPerm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        val audioOk = ContextCompat.checkSelfPermission(context, audioPerm) == PackageManager.PERMISSION_GRANTED
        val recordOk = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        viewModel.onPermissionsUpdated(audioOk, recordOk)
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        checkCurrentPermissions()
    }

    LaunchedEffect(Unit) {
        checkCurrentPermissions()
        val missing = requiredPermissions.any {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing) {
            permissionLauncher.launch(requiredPermissions)
        }
    }

    // Battery-saving Visualizer background shutdown
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    viewModel.onAppForegroundChanged(true)
                    checkCurrentPermissions()
                }
                Lifecycle.Event.ON_STOP -> {
                    viewModel.onAppForegroundChanged(false)
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.uiMessages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    val tabs = remember {
        listOf(
            SonicNavTab(PlayerRoute, "Player", Icons.Rounded.PlayCircle, "nav_player"),
            SonicNavTab(LibraryQueueRoute, "Pustaka", Icons.AutoMirrored.Rounded.QueueMusic, "nav_library"),
            SonicNavTab(EqualizerRoute, "Equalizer", Icons.Rounded.Equalizer, "nav_equalizer"),
            SonicNavTab(StemMixerRoute, "Stem Mixer", Icons.Rounded.Tune, "nav_stem_mixer")
        )
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination

    fun navigateToTab(route: Any) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    SonicRadarTheme(
        themePreset = settings.themePreset,
        photoPrimaryArgb = settings.photoPrimaryArgb,
        photoSecondaryArgb = settings.photoSecondaryArgb,
        photoSurfaceAlpha = settings.photoSurfaceAlpha,
        hasWallpaper = isPhotoThemeActive
    ) {
        Box(modifier = Modifier.fillMaxSize().background(ObsidianBg)) {
            if (isPhotoThemeActive && wallpaperFile != null) {
                AsyncImage(
                    model = wallpaperFile,
                    contentDescription = "Foto Latar Tema EMP",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    ObsidianBg.copy(alpha = (settings.wallpaperScrimAlpha * 0.9f).coerceIn(0.30f, 0.85f)),
                                    ObsidianBg.copy(alpha = settings.wallpaperScrimAlpha.coerceIn(0.40f, 0.90f))
                                )
                            )
                        )
                )
            }

            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useRail = maxWidth >= 600.dp

                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = if (isPhotoThemeActive) Color.Transparent else MaterialTheme.colorScheme.background,
                    contentWindowInsets = WindowInsets.safeDrawing,
                    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                    bottomBar = {
                        if (!useRail) {
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surface,
                                windowInsets = WindowInsets.navigationBars
                            ) {
                                tabs.forEach { tab ->
                                    val selected = currentDestination?.hasRoute(tab.route::class) == true
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { navigateToTab(tab.route) },
                                        icon = {
                                            Icon(
                                                imageVector = tab.icon,
                                                contentDescription = tab.label
                                            )
                                        },
                                        label = {
                                            Text(
                                                text = tab.label,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = MaterialTheme.colorScheme.primary,
                                            selectedTextColor = MaterialTheme.colorScheme.primary,
                                            indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                        ),
                                        modifier = Modifier.testTag(tab.testTag)
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        if (useRail) {
                            NavigationRail(
                                containerColor = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                            ) {
                                tabs.forEach { tab ->
                                    val selected = currentDestination?.hasRoute(tab.route::class) == true
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = { navigateToTab(tab.route) },
                                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                                        label = { Text(tab.label, maxLines = 1) },
                                        colors = NavigationRailItemDefaults.colors(
                                            selectedIconColor = MaterialTheme.colorScheme.primary,
                                            selectedTextColor = MaterialTheme.colorScheme.primary,
                                            indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                        ),
                                        modifier = Modifier.testTag(tab.testTag)
                                    )
                                }
                            }
                        }

                        NavHost(
                            navController = navController,
                            startDestination = PlayerRoute,
                            modifier = Modifier.weight(1f).fillMaxSize()
                        ) {
                            composable<PlayerRoute> {
                                PlayerScreen(
                                    currentTrack = currentTrack,
                                    artworkBitmap = artworkBitmap,
                                    isPlaying = isPlaying,
                                    positionMs = positionMs,
                                    durationMs = durationMs,
                                    isShuffleEnabled = isShuffleEnabled,
                                    repeatMode = repeatMode,
                                    practice = practice,
                                    sleepTimer = sleepTimer,
                                    visualizerFrame = visualizerFrame,
                                    isVisualizerEnabled = settings.visualizerEnabled,
                                    isDspAttached = isDspAttached,
                                    isLimiterEnabled = settings.limiterEnabled,
                                    isStemMixMode = isStemMixActive,
                                    hasAudioPermission = hasAudioPermission,
                                    hasRecordPermission = hasRecordPermission,
                                    onRequestPermissions = { permissionLauncher.launch(requiredPermissions) },
                                    onToggleVisualizer = viewModel::toggleVisualizer,
                                    onOpenSleepTimer = { showSleepTimerDialog = true },
                                    onOpenTheme = { showThemeDialog = true },
                                    onOpenSettings = { showSettingsDialog = true },
                                    onTogglePlayPause = viewModel::togglePlayPause,
                                    onSkipNext = viewModel::skipNext,
                                    onSkipPrevious = viewModel::skipPrevious,
                                    onSeekTo = viewModel::seekTo,
                                    onToggleShuffle = viewModel::toggleShuffle,
                                    onCycleRepeat = viewModel::cycleRepeatMode,
                                    onSetPointA = viewModel::setLoopPointA,
                                    onSetPointB = viewModel::setLoopPointB,
                                    onToggleAbLoop = viewModel::toggleAbLoop,
                                    onClearAbLoop = viewModel::clearAbLoop,
                                    onTempoChange = viewModel::setTempo,
                                    onPitchChange = viewModel::setPitchSemitones,
                                    onResetTempoPitch = viewModel::resetTempoAndPitch
                                )
                            }

                            composable<LibraryQueueRoute> {
                                LibraryQueueScreen(
                                    allTracks = allTracks,
                                    queue = queue,
                                    currentTrack = currentTrack,
                                    selectedCategory = selectedCategory,
                                    searchQuery = searchQuery,
                                    customPlaylists = settings.customPlaylists,
                                    isScanning = isScanning,
                                    hasAudioPermission = hasAudioPermission,
                                    onRequestPermissions = { permissionLauncher.launch(requiredPermissions) },
                                    onRescanLibrary = viewModel::scanLibrary,
                                    onSelectCategory = viewModel::setSelectedCategory,
                                    onSearchQueryChange = viewModel::setSearchQuery,
                                    onPlayTrack = { track, list ->
                                        viewModel.playTrackFromList(track, list)
                                    },
                                    onEnqueueTrack = viewModel::enqueueTrack,
                                    onPlayQueueIndex = viewModel::playFromQueueIndex,
                                    onMoveQueueItem = viewModel::moveQueueItem,
                                    onRemoveFromQueue = viewModel::removeFromQueue,
                                    onCreatePlaylist = viewModel::createPlaylist,
                                    onAddTrackToPlaylist = viewModel::addTrackToPlaylist,
                                    onRemoveTrackFromPlaylist = viewModel::removeTrackFromPlaylist,
                                    onDeletePlaylist = viewModel::deletePlaylist
                                )
                            }

                            composable<EqualizerRoute> {
                                EqualizerScreen(
                                    eqEnabled = settings.eqEnabled,
                                    limiterEnabled = settings.limiterEnabled,
                                    activePresetName = settings.activePresetName,
                                    preampDb = settings.preampDb,
                                    bandsDb = settings.bandsDb,
                                    customPresets = settings.customPresets,
                                    isDspAttached = isDspAttached,
                                    onToggleEq = viewModel::toggleEqEnabled,
                                    onToggleLimiter = viewModel::toggleLimiterEnabled,
                                    onPreampChange = viewModel::updatePreampGain,
                                    onBandChange = viewModel::updateEqBand,
                                    onSelectPreset = viewModel::applyEqPreset,
                                    onResetFlat = viewModel::resetEqFlat,
                                    onSaveCustomPreset = viewModel::saveCustomEqPreset,
                                    onDeleteCustomPreset = viewModel::deleteCustomEqPreset
                                )
                            }

                            composable<StemMixerRoute> {
                                StemMixerScreen(
                                    currentTrack = currentTrack,
                                    stemState = stemState,
                                    isStemMixPlaybackActive = isStemMixActive,
                                    isPlaying = isPlaying,
                                    onSeparateTrack = viewModel::separateCurrentTrackStems,
                                    onToggleStemMixPlayback = viewModel::toggleStemMixPlayback,
                                    onTogglePlayPause = viewModel::togglePlayPause,
                                    onToggleMute = viewModel::toggleStemMute,
                                    onToggleSolo = viewModel::toggleStemSolo,
                                    onVolumeChange = viewModel::setStemVolume,
                                    onSaveSingleStem = viewModel::exportSingleStem,
                                    onSaveActiveMix = viewModel::exportActiveMix
                                )
                            }
                        }
                    }
                }
            }
        }

        if (showSleepTimerDialog) {
            SleepTimerDialog(
                state = sleepTimer,
                onSelectMinutes = viewModel::startSleepTimer,
                onStopAfterCurrent = viewModel::setStopAfterCurrentTrack,
                onAddFiveMinutes = viewModel::addFiveMinutesToSleepTimer,
                onCancelTimer = viewModel::cancelSleepTimer,
                onDismiss = { showSleepTimerDialog = false }
            )
        }

        if (showThemeDialog) {
            ThemeDialog(
                currentPreset = settings.themePreset,
                hasCustomWallpaper = hasCustomWallpaper,
                scrimAlpha = settings.wallpaperScrimAlpha,
                onSelectPreset = viewModel::selectThemePreset,
                onPickPhotoClick = {
                    photoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onScrimChange = viewModel::updateWallpaperScrimAlpha,
                onDismiss = { showThemeDialog = false }
            )
        }

        if (showSettingsDialog) {
            SettingsDialog(
                currentDemucsUrl = settings.demucsApiUrl,
                usingDynamicsProcessing = usingDynamicsProcessing,
                isDspAttached = isDspAttached,
                onSaveDemucsUrl = viewModel::saveDemucsApiUrl,
                onRescanLibrary = viewModel::scanLibrary,
                onDismiss = { showSettingsDialog = false }
            )
        }
    }
}
