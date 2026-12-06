package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.model.AppThemePreset
import com.example.model.AudioTrack
import com.example.model.SleepTimerState
import com.example.model.VisualizerFrame
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurfaceHigh
import com.example.ui.theme.ObsidianSurfaceVariant
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.StudioAmber
import java.util.Locale
import kotlin.math.roundToInt

fun formatDuration(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return String.format(Locale.US, "%02d:%02d", min, sec)
}

fun formatCountdown(seconds: Int): String {
    val safe = seconds.coerceAtLeast(0)
    val h = safe / 3600
    val m = (safe % 3600) / 60
    val s = safe % 60
    return if (h > 0) {
        String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    } else {
        String.format(Locale.US, "%02d:%02d", m, s)
    }
}

@Composable
fun TrackArtworkImage(
    track: AudioTrack?,
    embeddedBitmap: Bitmap?,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(ObsidianSurfaceVariant)
            .border(1.dp, ObsidianOutline.copy(alpha = 0.6f), RoundedCornerShape(16.dp)),
        contentAlignment = Alignment.Center
    ) {
        if (embeddedBitmap != null) {
            Image(
                bitmap = embeddedBitmap.asImageBitmap(),
                contentDescription = track?.title ?: "Sampul Album",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        } else if (track?.albumArtUri != null) {
            AsyncImage(
                model = track.albumArtUri,
                contentDescription = track.title,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                error = painterResource(id = R.drawable.img_default_album_art),
                placeholder = painterResource(id = R.drawable.img_default_album_art)
            )
        } else {
            Image(
                painter = painterResource(id = R.drawable.img_default_album_art),
                contentDescription = "Sampul Default EMP",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        }
    }
}

@Composable
fun VisualizerCanvas(
    frame: VisualizerFrame,
    isEnabled: Boolean,
    hasRecordPermission: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, ObsidianOutline.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
    ) {
        if (!isEnabled) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = "Visualizer Nonaktif",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Visualizer OFF • Mode Hemat Baterai",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else if (!hasRecordPermission) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "Izinkan akses Mikrofon (RECORD_AUDIO) untuk spektrum Visualizer",
                    style = MaterialTheme.typography.bodyMedium,
                    color = StudioAmber
                )
            }
        } else {
            val primaryCol = MaterialTheme.colorScheme.primary
            val secondaryCol = MaterialTheme.colorScheme.secondary
            Canvas(modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 8.dp)) {
                val w = size.width
                val h = size.height

                // Subtle reference horizontal lines
                for (i in 1..3) {
                    val y = h * (i / 4f)
                    drawLine(
                        color = ObsidianOutline.copy(alpha = 0.35f),
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = 1f
                    )
                }

                val bins = frame.fftBins
                if (bins.isNotEmpty()) {
                    val slotW = w / bins.size
                    val barW = (slotW * 0.68f).coerceAtLeast(2f)
                    val barBrush = Brush.verticalGradient(
                        colors = listOf(secondaryCol, primaryCol, primaryCol.copy(alpha = 0.22f))
                    )
                    bins.forEachIndexed { idx, value ->
                        val norm = value.coerceIn(0.03f, 1f)
                        val barH = norm * (h * 0.86f)
                        val x = idx * slotW + (slotW - barW) / 2f
                        drawRoundRect(
                            brush = barBrush,
                            topLeft = Offset(x, h - barH),
                            size = Size(barW, barH),
                            cornerRadius = CornerRadius(3f, 3f)
                        )
                    }
                }

                // Real-time oscilloscope waveform overlay
                val wave = frame.waveform
                if (wave.size > 2) {
                    val path = Path()
                    val stepX = w / (wave.size - 1)
                    val midY = h * 0.42f
                    val amp = h * 0.32f
                    wave.forEachIndexed { idx, sample ->
                        val x = idx * stepX
                        val y = midY + sample * amp
                        if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(
                        path = path,
                        color = Color(0xFFE6E9EF).copy(alpha = 0.58f),
                        style = Stroke(width = 2.0f, cap = StrokeCap.Round)
                    )
                }
            }
        }
    }
}

@Composable
fun PermissionRequestBanner(
    needsAudio: Boolean,
    needsRecord: Boolean,
    onRequestPermissions: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!needsAudio && !needsRecord) return
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(14.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, StudioAmber.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Security,
                contentDescription = "Izin Diperlukan",
                tint = StudioAmber,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (needsAudio) "Izin Pustaka Audio & Visualizer" else "Izin Visualizer Spektrum",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (needsAudio) {
                        "Izinkan akses audio lokal & mikrofon untuk memindai lagu serta menjalankan Visualizer."
                    } else {
                        "Izinkan RECORD_AUDIO agar Android Visualizer API dapat merender spektrum real-time."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = onRequestPermissions,
                modifier = Modifier.testTag("grant_permissions_button"),
                colors = ButtonDefaults.buttonColors(containerColor = StudioAmber)
            ) {
                Text("Izinkan", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SleepTimerDialog(
    state: SleepTimerState,
    onSelectMinutes: (Int) -> Unit,
    onStopAfterCurrent: () -> Unit,
    onAddFiveMinutes: () -> Unit,
    onCancelTimer: () -> Unit,
    onDismiss: () -> Unit
) {
    var customInput by remember { mutableStateOf("20") }
    val presets = listOf(15, 30, 45, 60)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Bedtime,
                contentDescription = null,
                tint = ElectricCyan
            )
        },
        title = {
            Text(
                text = "Sleep Timer Otomatis",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (state.isActive) {
                    Surface(
                        color = ObsidianSurfaceHigh,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = if (state.stopAfterCurrentTrack) {
                                    "Berhenti setelah lagu ini selesai"
                                } else {
                                    formatCountdown(state.remainingSeconds)
                                },
                                style = MaterialTheme.typography.displaySmall,
                                color = if (state.isFadingOut) StudioAmber else ElectricCyan
                            )
                            Text(
                                text = if (state.isFadingOut) {
                                    "Smart Fade-Out aktif (10 detik terakhir)..."
                                } else {
                                    "Smart Fade-Out 10 detik otomatis saat waktu habis"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (!state.stopAfterCurrentTrack) {
                                    OutlinedButton(
                                        onClick = onAddFiveMinutes,
                                        modifier = Modifier.testTag("sleep_add_5_min")
                                    ) {
                                        Text("+5 Menit")
                                    }
                                }
                                Button(
                                    onClick = {
                                        onCancelTimer()
                                        onDismiss()
                                    },
                                    modifier = Modifier.testTag("sleep_cancel_button"),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.error
                                    )
                                ) {
                                    Text("Batalkan")
                                }
                            }
                        }
                    }
                }

                Text(
                    text = "Pilihan Cepat",
                    style = MaterialTheme.typography.titleMedium
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    presets.forEach { min ->
                        FilterChip(
                            selected = false,
                            onClick = {
                                onSelectMinutes(min)
                                onDismiss()
                            },
                            label = { Text("$min mnt") },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = ObsidianSurfaceVariant
                            )
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = customInput,
                        onValueChange = { value ->
                            if (value.all { it.isDigit() } && value.length <= 3) {
                                customInput = value
                            }
                        },
                        label = { Text("Menit Kustom") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            val mins = customInput.toIntOrNull()?.coerceIn(1, 360) ?: 20
                            onSelectMinutes(mins)
                            onDismiss()
                        },
                        modifier = Modifier.testTag("sleep_custom_start")
                    ) {
                        Text("Mulai")
                    }
                }

                OutlinedButton(
                    onClick = {
                        onStopAfterCurrent()
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth().testTag("sleep_after_track")
                ) {
                    Icon(Icons.Rounded.MusicNote, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Berhenti setelah lagu ini selesai")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Tutup")
            }
        }
    )
}

@Composable
fun SettingsDialog(
    currentDemucsUrl: String,
    usingDynamicsProcessing: Boolean,
    isDspAttached: Boolean,
    onSaveDemucsUrl: (String) -> Unit,
    onRescanLibrary: () -> Unit,
    onDismiss: () -> Unit
) {
    var urlInput by remember(currentDemucsUrl) { mutableStateOf(currentDemucsUrl) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text("Pengaturan Audio & DSP", style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(
                    color = ObsidianSurfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Status Engine Audio",
                            style = MaterialTheme.typography.titleMedium,
                            color = ElectricCyan
                        )
                        Text(
                            text = if (usingDynamicsProcessing) {
                                "• DynamicsProcessing 10-Band + Soft Limiter Aktif"
                            } else {
                                "• Legacy Equalizer 5-Band Fallback (API < 28)"
                            },
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = "• Session DSP: ${if (isDspAttached) "Terhubung ke audioSessionId" else "Menunggu pemutaran"}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (isDspAttached) SignalEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "• Kompatibel Dolby Atmos Sistem (USAGE_MEDIA)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                OutlinedTextField(
                    value = urlInput,
                    onValueChange = { urlInput = it },
                    label = { Text("URL API Demucs (Opsional)") },
                    placeholder = { Text("http://192.168.1.10:8000") },
                    supportingText = {
                        Text("Kosongkan untuk pemisahan 7-stem lokal offline via Mid/Side & Biquad IIR.")
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("demucs_url_input")
                )

                OutlinedButton(
                    onClick = {
                        onRescanLibrary()
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Pindai Ulang Pustaka (Filter >= 2 MB)")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSaveDemucsUrl(urlInput)
                    onDismiss()
                },
                modifier = Modifier.testTag("save_settings_button")
            ) {
                Text("Simpan")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ThemeDialog(
    currentPreset: AppThemePreset,
    hasCustomWallpaper: Boolean,
    scrimAlpha: Float,
    onSelectPreset: (AppThemePreset) -> Unit,
    onPickPhotoClick: () -> Unit,
    onScrimChange: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
        icon = {
            Icon(
                imageVector = Icons.Rounded.Palette,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text("Tema & Foto Latar", style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Pilih palet warna kalem atau gunakan foto Anda sendiri. Kontras layout otomatis disesuaikan agar teks tetap mudah terbaca.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Button(
                    onClick = onPickPhotoClick,
                    modifier = Modifier.fillMaxWidth().testTag("pick_theme_photo_button")
                ) {
                    Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Pilih Foto dari Galeri")
                }

                if (hasCustomWallpaper && currentPreset == AppThemePreset.CUSTOM_PHOTO) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Kegelapan Lapisan Baca", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "${(scrimAlpha * 100).roundToInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Slider(
                            value = scrimAlpha,
                            onValueChange = onScrimChange,
                            valueRange = 0.35f..0.88f,
                            colors = SliderDefaults.colors(
                                thumbColor = MaterialTheme.colorScheme.primary,
                                activeTrackColor = MaterialTheme.colorScheme.primary
                            )
                        )
                    }
                }

                Text("Palet Tema Kalem", style = MaterialTheme.typography.titleMedium)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AppThemePreset.entries.forEach { preset ->
                        if (preset == AppThemePreset.CUSTOM_PHOTO && !hasCustomWallpaper) return@forEach
                        FilterChip(
                            selected = preset == currentPreset,
                            onClick = { onSelectPreset(preset) },
                            label = { Text(preset.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.primary
                            )
                        )
                    }
                }

                if (hasCustomWallpaper) {
                    OutlinedButton(
                        onClick = { onSelectPreset(AppThemePreset.SLATE_SAGE) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Kembali ke Tema Slate Polos")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Selesai") }
        }
    )
}
