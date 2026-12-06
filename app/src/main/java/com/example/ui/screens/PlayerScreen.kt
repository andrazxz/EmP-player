package com.example.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Loop
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.AudioTrack
import com.example.model.PracticeSettings
import com.example.model.RepeatMode
import com.example.model.SleepTimerState
import com.example.model.VisualizerFrame
import com.example.ui.components.PermissionRequestBanner
import com.example.ui.components.TrackArtworkImage
import com.example.ui.components.VisualizerCanvas
import com.example.ui.components.formatCountdown
import com.example.ui.components.formatDuration
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurfaceHigh
import com.example.ui.theme.ObsidianSurfaceVariant
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.StudioAmber
import java.util.Locale

@Composable
fun PlayerScreen(
    currentTrack: AudioTrack?,
    artworkBitmap: Bitmap?,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    isShuffleEnabled: Boolean,
    repeatMode: RepeatMode,
    practice: PracticeSettings,
    sleepTimer: SleepTimerState,
    visualizerFrame: VisualizerFrame,
    isVisualizerEnabled: Boolean,
    isDspAttached: Boolean,
    isLimiterEnabled: Boolean,
    isStemMixMode: Boolean,
    hasAudioPermission: Boolean,
    hasRecordPermission: Boolean,
    onRequestPermissions: () -> Unit,
    onToggleVisualizer: (Boolean) -> Unit,
    onOpenSleepTimer: () -> Unit,
    onOpenTheme: () -> Unit,
    onOpenSettings: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSetPointA: () -> Unit,
    onSetPointB: () -> Unit,
    onToggleAbLoop: () -> Unit,
    onClearAbLoop: () -> Unit,
    onTempoChange: (Float) -> Unit,
    onPitchChange: (Int) -> Unit,
    onResetTempoPitch: () -> Unit,
    modifier: Modifier = Modifier
) {
    var sliderDragging by remember { mutableStateOf(false) }
    var dragPosMs by remember { mutableStateOf(0L) }
    val displayPosMs = if (sliderDragging) dragPosMs else positionMs
    val safeDuration = durationMs.coerceAtLeast(1L)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Top Console Bar: DSP Badge, Visualizer Battery Toggle, Sleep Timer, Theme, Settings
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                Text(
                    text = "EMP",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (isDspAttached) SignalEmerald else StudioAmber)
                    )
                    Text(
                        text = if (isLimiterEnabled) "DOLBY • LIMITER ON" else "DOLBY READY",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Battery-Saver Visualizer Quick Toggle
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = if (isVisualizerEnabled) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        ObsidianSurfaceVariant
                    },
                    border = BorderStroke(
                        1.dp,
                        if (isVisualizerEnabled) ElectricCyan.copy(alpha = 0.5f) else ObsidianOutline
                    ),
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .clickable { onToggleVisualizer(!isVisualizerEnabled) }
                        .testTag("visualizer_toggle_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = "Toggle Visualizer",
                            tint = if (isVisualizerEnabled) ElectricCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (isVisualizerEnabled) "VIS ON" else "VIS OFF",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isVisualizerEnabled) ElectricCyan else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Sleep Timer Button with active countdown pill
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = if (sleepTimer.isActive) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        ObsidianSurfaceVariant
                    },
                    border = BorderStroke(
                        1.dp,
                        if (sleepTimer.isActive) StudioAmber else ObsidianOutline
                    ),
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .clickable(onClick = onOpenSleepTimer)
                        .testTag("sleep_timer_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Bedtime,
                            contentDescription = "Sleep Timer",
                            tint = if (sleepTimer.isActive) StudioAmber else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(16.dp)
                        )
                        if (sleepTimer.isActive) {
                            Text(
                                text = if (sleepTimer.stopAfterCurrentTrack) "END"
                                else formatCountdown(sleepTimer.remainingSeconds),
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioAmber
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onOpenTheme,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("theme_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Palette,
                        contentDescription = "Ubah Tema & Foto",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }

                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("settings_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = "Pengaturan",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        PermissionRequestBanner(
            needsAudio = !hasAudioPermission,
            needsRecord = !hasRecordPermission,
            onRequestPermissions = onRequestPermissions
        )

        // Hero Artwork + Track Metadata Card
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            TrackArtworkImage(
                track = currentTrack,
                embeddedBitmap = artworkBitmap,
                modifier = Modifier.size(118.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (isStemMixMode) {
                    Surface(
                        color = StudioAmber.copy(alpha = 0.2f),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, StudioAmber.copy(alpha = 0.6f))
                    ) {
                        Text(
                            text = "7-STEM LIVE MIX AKTIF",
                            style = MaterialTheme.typography.labelSmall,
                            color = StudioAmber,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = currentTrack?.title ?: "Belum Ada Lagu Dipilih",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = currentTrack?.artist ?: "Pilih lagu di tab Pustaka & Queue",
                    style = MaterialTheme.typography.bodyLarge,
                    color = ElectricCyan,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = currentTrack?.album ?: "Editor Musik Player Studio",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                // Technical Audio Format Badges: Format • Sample Rate (kHz) • Bitrate (kbps)
                if (currentTrack != null) {
                    val srKhz = String.format(Locale.US, "%.1f kHz", currentTrack.sampleRateHz / 1000f)
                    val brText = if (currentTrack.bitrateKbps > 0) "${currentTrack.bitrateKbps} kbps" else "Lossless"
                    Surface(
                        color = ObsidianSurfaceVariant,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, ObsidianOutline.copy(alpha = 0.7f))
                    ) {
                        Text(
                            text = "${currentTrack.formatLabel} • $srKhz • $brText",
                            style = MaterialTheme.typography.labelSmall,
                            color = SignalEmerald,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        // Real-Time Visualizer Canvas (Spectrum + Waveform)
        VisualizerCanvas(
            frame = visualizerFrame,
            isEnabled = isVisualizerEnabled,
            hasRecordPermission = hasRecordPermission,
            modifier = Modifier
                .fillMaxWidth()
                .height(104.dp)
        )

        // Seekbar + A-B Loop Marker Strip
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(modifier = Modifier.fillMaxWidth()) {
                Slider(
                    value = (displayPosMs.toFloat() / safeDuration).coerceIn(0f, 1f),
                    onValueChange = { frac ->
                        sliderDragging = true
                        dragPosMs = (frac * safeDuration).toLong()
                    },
                    onValueChangeFinished = {
                        onSeekTo(dragPosMs)
                        sliderDragging = false
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = ElectricCyan,
                        activeTrackColor = ElectricCyan,
                        inactiveTrackColor = ObsidianSurfaceHigh
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("player_seekbar")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = formatDuration(displayPosMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (practice.pointAMs != null || practice.pointBMs != null) {
                    val aLabel = practice.pointAMs?.let(::formatDuration) ?: "--:--"
                    val bLabel = practice.pointBMs?.let(::formatDuration) ?: "--:--"
                    Text(
                        text = "A: $aLabel  •  B: $bLabel",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (practice.isAbLoopEnabled) StudioAmber else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = formatDuration(durationMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Primary Transport Controls (Ergonomic one-handed thumb zone)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            IconButton(
                onClick = onToggleShuffle,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("shuffle_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shuffle,
                    contentDescription = "Acak",
                    tint = if (isShuffleEnabled) ElectricCyan else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            IconButton(
                onClick = onSkipPrevious,
                modifier = Modifier.size(54.dp).testTag("prev_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipPrevious,
                    contentDescription = "Lagu Sebelumnya",
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.size(34.dp)
                )
            }

            FilledIconButton(
                onClick = onTogglePlayPause,
                modifier = Modifier.size(70.dp).testTag("play_pause_button"),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = ElectricCyan,
                    contentColor = ObsidianBg
                )
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (isPlaying) "Jeda" else "Putar",
                    modifier = Modifier.size(38.dp)
                )
            }

            IconButton(
                onClick = onSkipNext,
                modifier = Modifier.size(54.dp).testTag("next_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = "Lagu Berikutnya",
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.size(34.dp)
                )
            }

            // 4-Mode Repeat Button: OFF, ONE, CATEGORY, ALL
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (repeatMode != RepeatMode.OFF) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    ObsidianSurfaceVariant
                },
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = onCycleRepeat)
                    .minimumInteractiveComponentSize()
                    .testTag("repeat_mode_button")
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = if (repeatMode == RepeatMode.ONE) {
                            Icons.Rounded.RepeatOne
                        } else {
                            Icons.Rounded.Repeat
                        },
                        contentDescription = "Mode Repeat",
                        tint = if (repeatMode != RepeatMode.OFF) ElectricCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = when (repeatMode) {
                            RepeatMode.OFF -> "OFF"
                            RepeatMode.ONE -> "1 LAGU"
                            RepeatMode.CATEGORY -> "FOLDER"
                            RepeatMode.ALL -> "SEMUA"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (repeatMode != RepeatMode.OFF) ElectricCyan else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Practice Studio Card: A-B Loop, Tempo (0.5x - 1.5x), Pitch (-6 to +6 st)
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, ObsidianOutline.copy(alpha = 0.65f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Loop,
                            contentDescription = null,
                            tint = StudioAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Latihan Musik • A-B Loop, Tempo & Pitch",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    if (practice.tempo != 1.0f || practice.pitchSemitones != 0) {
                        Text(
                            text = "Reset",
                            style = MaterialTheme.typography.labelMedium,
                            color = ElectricCyan,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(onClick = onResetTempoPitch)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                // A-B Loop Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PracticePillButton(
                        label = if (practice.pointAMs != null) "A: ${formatDuration(practice.pointAMs)}" else "Set A",
                        active = practice.pointAMs != null,
                        onClick = onSetPointA,
                        modifier = Modifier.weight(1f).testTag("ab_set_a")
                    )
                    PracticePillButton(
                        label = if (practice.pointBMs != null) "B: ${formatDuration(practice.pointBMs)}" else "Set B",
                        active = practice.pointBMs != null,
                        onClick = onSetPointB,
                        modifier = Modifier.weight(1f).testTag("ab_set_b")
                    )
                    PracticePillButton(
                        label = if (practice.isAbLoopEnabled) "Loop ON" else "Loop",
                        active = practice.isAbLoopEnabled,
                        onClick = onToggleAbLoop,
                        modifier = Modifier.weight(0.9f).testTag("ab_toggle")
                    )
                    if (practice.pointAMs != null || practice.pointBMs != null) {
                        IconButton(
                            onClick = onClearAbLoop,
                            modifier = Modifier.size(40.dp).testTag("ab_clear")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Hapus A-B Loop",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Tempo Slider (0.5x - 1.5x)
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.size(15.dp), tint = ElectricCyan)
                            Text("Tempo (Tanpa Ubah Nada)", style = MaterialTheme.typography.bodyMedium)
                        }
                        Text(
                            text = String.format(Locale.US, "%.2fx", practice.tempo),
                            style = MaterialTheme.typography.labelMedium,
                            color = ElectricCyan
                        )
                    }
                    Slider(
                        value = practice.tempo,
                        onValueChange = onTempoChange,
                        valueRange = 0.5f..1.5f,
                        steps = 19,
                        colors = SliderDefaults.colors(
                            thumbColor = ElectricCyan,
                            activeTrackColor = ElectricCyan
                        ),
                        modifier = Modifier.testTag("tempo_slider")
                    )
                }

                // Pitch / Transpose (-6 to +6 semitones)
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(15.dp), tint = StudioAmber)
                            Text("Pitch / Transpose", style = MaterialTheme.typography.bodyMedium)
                        }
                        val sign = if (practice.pitchSemitones > 0) "+" else ""
                        Text(
                            text = "$sign${practice.pitchSemitones} st",
                            style = MaterialTheme.typography.labelMedium,
                            color = StudioAmber
                        )
                    }
                    Slider(
                        value = practice.pitchSemitones.toFloat(),
                        onValueChange = { onPitchChange(it.toInt()) },
                        valueRange = -6f..6f,
                        steps = 11,
                        colors = SliderDefaults.colors(
                            thumbColor = StudioAmber,
                            activeTrackColor = StudioAmber
                        ),
                        modifier = Modifier.testTag("pitch_slider")
                    )
                }
            }
        }
    }
}

@Composable
private fun PracticePillButton(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (active) StudioAmber.copy(alpha = 0.2f) else ObsidianSurfaceVariant,
        border = BorderStroke(1.dp, if (active) StudioAmber else ObsidianOutline),
        modifier = modifier
            .height(40.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (active) StudioAmber else MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}
