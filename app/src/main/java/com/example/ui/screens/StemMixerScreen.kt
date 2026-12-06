package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Cached
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.AudioTrack
import com.example.model.StemChannelState
import com.example.model.StemProcessingState
import com.example.model.StemType
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurfaceHigh
import com.example.ui.theme.ObsidianSurfaceVariant
import com.example.ui.theme.SignalCrimson
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.StudioAmber
import kotlin.math.roundToInt

@Composable
fun StemMixerScreen(
    currentTrack: AudioTrack?,
    stemState: StemProcessingState,
    isStemMixPlaybackActive: Boolean,
    isPlaying: Boolean,
    onSeparateTrack: () -> Unit,
    onToggleStemMixPlayback: (Boolean) -> Unit,
    onTogglePlayPause: () -> Unit,
    onToggleMute: (StemType) -> Unit,
    onToggleSolo: (StemType) -> Unit,
    onVolumeChange: (StemType, Float) -> Unit,
    onSaveSingleStem: (StemType) -> Unit,
    onSaveActiveMix: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header Card
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, ObsidianOutline.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "7-Stem Instrument Mixer",
                            style = MaterialTheme.typography.titleLarge,
                            color = ElectricCyan
                        )
                        Text(
                            text = currentTrack?.title ?: "Belum ada lagu dipilih",
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (stemState is StemProcessingState.Ready) {
                        IconButton(
                            onClick = onTogglePlayPause,
                            modifier = Modifier.testTag("stem_play_pause_button")
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = "Putar / Jeda Stem",
                                tint = ElectricCyan,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }
                }

                when (stemState) {
                    is StemProcessingState.Idle -> {
                        Text(
                            text = "Pisahkan lagu menjadi 7 jalur WAV (Mid/Side + Biquad IIR / Demucs) dan simpan ke cache lokal untuk mixing bebas lag.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = onSeparateTrack,
                            enabled = currentTrack != null,
                            modifier = Modifier.fillMaxWidth().testTag("separate_7_stems_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = ObsidianBg)
                        ) {
                            Icon(Icons.Rounded.AutoFixHigh, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Pisahkan 7 Stem & Cache WAV", fontWeight = FontWeight.Bold)
                        }
                    }

                    is StemProcessingState.Processing -> {
                        Text(
                            text = stemState.stageLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            color = StudioAmber
                        )
                        LinearProgressIndicator(
                            progress = { stemState.progress.coerceIn(0f, 1f) },
                            color = ElectricCyan,
                            trackColor = ObsidianSurfaceHigh,
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
                        )
                        Text(
                            text = "${(stemState.progress * 100).roundToInt()}% • Multi-thread DSP Cache",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    is StemProcessingState.Ready -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Cached,
                                    contentDescription = null,
                                    tint = SignalEmerald,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (stemState.usedDemucsApi) "Cached WAV • Demucs API"
                                    else "Cached WAV • Mode 7-Stem Sinkron",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SignalEmerald
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = if (isStemMixPlaybackActive) "Mixer Aktif" else "Audio Asli",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isStemMixPlaybackActive) StudioAmber else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Switch(
                                    checked = isStemMixPlaybackActive,
                                    onCheckedChange = onToggleStemMixPlayback,
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = ObsidianBg,
                                        checkedTrackColor = StudioAmber
                                    ),
                                    modifier = Modifier.testTag("stem_live_mode_switch")
                                )
                            }
                        }
                    }

                    is StemProcessingState.Error -> {
                        Text(
                            text = stemState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = SignalCrimson
                        )
                        Button(
                            onClick = onSeparateTrack,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Coba Lagi")
                        }
                    }
                }
            }
        }

        // 7 Stem Mixer Channels
        val channels = (stemState as? StemProcessingState.Ready)?.channels
            ?: StemType.entries.map { StemChannelState(it) }
        val isReady = stemState is StemProcessingState.Ready
        val anySolo = channels.any { it.isSolo }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(vertical = 2.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(channels, key = { it.stemType.name }) { ch ->
                StemChannelCard(
                    channel = ch,
                    enabled = isReady,
                    anySoloActive = anySolo,
                    onToggleMute = { onToggleMute(ch.stemType) },
                    onToggleSolo = { onToggleSolo(ch.stemType) },
                    onVolumeChange = { vol -> onVolumeChange(ch.stemType, vol) },
                    onSaveStem = { onSaveSingleStem(ch.stemType) }
                )
            }
        }

        // Bottom Export Mix CTA
        if (isReady) {
            Button(
                onClick = onSaveActiveMix,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("save_active_mix_button"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = StudioAmber,
                    contentColor = ObsidianBg
                )
            ) {
                Icon(Icons.Rounded.SaveAlt, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Save Mix Aktif (WAV ke Music/EMP)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun StemChannelCard(
    channel: StemChannelState,
    enabled: Boolean,
    anySoloActive: Boolean,
    onToggleMute: () -> Unit,
    onToggleSolo: () -> Unit,
    onVolumeChange: (Float) -> Unit,
    onSaveStem: () -> Unit
) {
    val isAudible = if (anySoloActive) channel.isSolo else !channel.isMuted
    val accentColor = when (channel.stemType) {
        StemType.VOCAL -> ElectricCyan
        StemType.MELODY -> StudioAmber
        StemType.RHYTHM_GUITAR -> Color(0xFF8FB8D8)
        StemType.BASS -> SignalEmerald
        StemType.PIANO -> Color(0xFFB3A7D6)
        StemType.DRUMS -> SignalCrimson
        StemType.OTHER -> Color(0xFF9BA6B8)
    }

    Surface(
        color = if (isAudible && enabled) MaterialTheme.colorScheme.surface else ObsidianSurfaceVariant.copy(alpha = 0.45f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            1.dp,
            if (channel.isSolo) StudioAmber else ObsidianOutline.copy(alpha = 0.65f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .height(34.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(accentColor)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = channel.stemType.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (isAudible) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = channel.stemType.subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Mute (M) Button
                StemControlBadge(
                    label = "M",
                    active = channel.isMuted,
                    activeColor = SignalCrimson,
                    enabled = enabled,
                    onClick = onToggleMute,
                    modifier = Modifier.testTag("stem_mute_${channel.stemType.fileSlug}")
                )
                Spacer(modifier = Modifier.width(6.dp))

                // Solo (S) Button
                StemControlBadge(
                    label = "S",
                    active = channel.isSolo,
                    activeColor = StudioAmber,
                    enabled = enabled,
                    onClick = onToggleSolo,
                    modifier = Modifier.testTag("stem_solo_${channel.stemType.fileSlug}")
                )
                Spacer(modifier = Modifier.width(6.dp))

                // Save Bagian Ini Button
                OutlinedButton(
                    onClick = onSaveStem,
                    enabled = enabled,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier.height(34.dp).testTag("stem_save_${channel.stemType.fileSlug}")
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = "Save Bagian Ini", modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Save", style = MaterialTheme.typography.labelSmall)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(16.dp)
                )
                Slider(
                    value = channel.volume,
                    onValueChange = onVolumeChange,
                    valueRange = 0f..1.5f,
                    enabled = enabled,
                    colors = SliderDefaults.colors(
                        thumbColor = accentColor,
                        activeTrackColor = accentColor
                    ),
                    modifier = Modifier.weight(1f).padding(horizontal = 6.dp)
                )
                Text(
                    text = "${(channel.volume * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = accentColor,
                    modifier = Modifier.width(44.dp)
                )
            }
        }
    }
}

@Composable
private fun StemControlBadge(
    label: String,
    active: Boolean,
    activeColor: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (active) activeColor else ObsidianSurfaceHigh,
        border = BorderStroke(1.dp, if (active) activeColor else ObsidianOutline),
        modifier = modifier
            .size(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = if (active) ObsidianBg else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
