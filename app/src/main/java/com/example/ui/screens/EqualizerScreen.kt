package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.dsp.DspEngine
import com.example.model.EqPreset
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianOutline
import com.example.ui.theme.ObsidianSurfaceHigh
import com.example.ui.theme.ObsidianSurfaceVariant
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.StudioAmber
import java.util.Locale

@Composable
fun EqualizerScreen(
    eqEnabled: Boolean,
    limiterEnabled: Boolean,
    activePresetName: String,
    preampDb: Float,
    bandsDb: List<Float>,
    customPresets: List<EqPreset>,
    isDspAttached: Boolean,
    onToggleEq: (Boolean) -> Unit,
    onToggleLimiter: (Boolean) -> Unit,
    onPreampChange: (Float) -> Unit,
    onBandChange: (Int, Float) -> Unit,
    onSelectPreset: (EqPreset) -> Unit,
    onResetFlat: () -> Unit,
    onSaveCustomPreset: (String) -> Unit,
    onDeleteCustomPreset: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var showSaveDialog by remember { mutableStateOf(false) }
    val dspHelper = remember { DspEngine() }
    val allPresets = remember(customPresets) {
        DspEngine.BUILT_IN_PRESETS + customPresets
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header + Master EQ & Anti-Clipping Limiter Controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "10-Band Pro Equalizer",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = if (isDspAttached) "Terhubung ke audioSessionId • Dolby Ready"
                    else "Menunggu sesi pemutaran aktif",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isDspAttached) SignalEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = eqEnabled,
                onCheckedChange = onToggleEq,
                colors = SwitchDefaults.colors(checkedThumbColor = ObsidianBg, checkedTrackColor = ElectricCyan),
                modifier = Modifier.testTag("eq_master_switch")
            )
        }

        // Anti-Clipping Limiter Card
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, if (limiterEnabled) SignalEmerald.copy(alpha = 0.5f) else ObsidianOutline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = if (limiterEnabled) SignalEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Soft Limiter Anti-Clipping",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "Cegah distorsi bass & treble saat Dolby Atmos aktif",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = limiterEnabled,
                    onCheckedChange = onToggleLimiter,
                    colors = SwitchDefaults.colors(checkedThumbColor = ObsidianBg, checkedTrackColor = SignalEmerald),
                    modifier = Modifier.testTag("limiter_switch")
                )
            }
        }

        // Real-Time Frequency Response Curve Canvas
        FrequencyResponseGraph(
            dspHelper = dspHelper,
            bandsDb = bandsDb,
            preampDb = preampDb,
            eqEnabled = eqEnabled,
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
        )

        // Preamp Gain + Reset Flat + Save Preset
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, ObsidianOutline.copy(alpha = 0.65f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Preamp Gain", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = String.format(Locale.US, "%+.1f dB", preampDb),
                        style = MaterialTheme.typography.labelMedium,
                        color = StudioAmber
                    )
                }
                Slider(
                    value = preampDb,
                    onValueChange = onPreampChange,
                    valueRange = -12f..12f,
                    enabled = eqEnabled,
                    colors = SliderDefaults.colors(thumbColor = StudioAmber, activeTrackColor = StudioAmber),
                    modifier = Modifier.testTag("preamp_slider")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onResetFlat,
                        modifier = Modifier.weight(1f).testTag("eq_reset_flat")
                    ) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Reset (Flat)")
                    }
                    Button(
                        onClick = { showSaveDialog = true },
                        modifier = Modifier.weight(1f).testTag("eq_save_preset")
                    ) {
                        Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Simpan Preset")
                    }
                }
            }
        }

        // Preset Carousel (Built-in + Custom DataStore Presets)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Preset Equalizer", style = MaterialTheme.typography.titleMedium)
            LazyRow(
                contentPadding = PaddingValues(end = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(allPresets, key = { "${it.isBuiltIn}_${it.name}" }) { preset ->
                    val isSelected = preset.name.equals(activePresetName, ignoreCase = true)
                    FilterChip(
                        selected = isSelected,
                        onClick = { onSelectPreset(preset) },
                        label = { Text(preset.name) },
                        trailingIcon = if (!preset.isBuiltIn) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Hapus Preset ${preset.name}",
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clickable { onDeleteCustomPreset(preset.name) }
                                )
                            }
                        } else null,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = ElectricCyan
                        )
                    )
                }
            }
        }

        // 10-Band Vertical Faders Rack (32Hz .. 16kHz, -12dB .. +12dB)
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, ObsidianOutline.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                DspEngine.BAND_LABELS.forEachIndexed { index, label ->
                    val db = bandsDb.getOrElse(index) { 0f }
                    VerticalEqBandFader(
                        freqLabel = label,
                        gainDb = db,
                        enabled = eqEnabled,
                        onGainChange = { newDb -> onBandChange(index, newDb) },
                        modifier = Modifier.weight(1f).testTag("eq_band_$index")
                    )
                }
            }
        }
    }

    if (showSaveDialog) {
        var presetName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            title = { Text("Simpan Preset Kustom") },
            text = {
                OutlinedTextField(
                    value = presetName,
                    onValueChange = { presetName = it },
                    label = { Text("Nama Preset") },
                    placeholder = { Text("Misal: Studio IEM") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSaveCustomPreset(presetName)
                        showSaveDialog = false
                    }
                ) { Text("Simpan") }
            },
            dismissButton = {
                TextButton(onClick = { showSaveDialog = false }) { Text("Batal") }
            }
        )
    }
}

@Composable
private fun FrequencyResponseGraph(
    dspHelper: DspEngine,
    bandsDb: List<Float>,
    preampDb: Float,
    eqEnabled: Boolean,
    modifier: Modifier = Modifier
) {
    val curvePoints = remember(bandsDb, preampDb, eqEnabled) {
        if (eqEnabled) dspHelper.computeResponseCurve(bandsDb, preampDb, points = 96)
        else List(96) { i -> (i / 95f) to 0f }
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, ObsidianOutline.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(12.dp)) {
            val w = size.width
            val h = size.height
            val midY = h / 2f

            // Horizontal dB grid (+12, +6, 0, -6, -12)
            for (step in -2..2) {
                val y = midY - (step * (h / 4f) * 0.85f)
                drawLine(
                    color = if (step == 0) ObsidianOutline else ObsidianOutline.copy(alpha = 0.35f),
                    start = Offset(0f, y),
                    end = Offset(w, y),
                    strokeWidth = if (step == 0) 2f else 1f
                )
            }

            // Vertical frequency grid (10 bands)
            for (i in 0 until 10) {
                val x = (i / 9f) * w
                drawLine(
                    color = ObsidianOutline.copy(alpha = 0.35f),
                    start = Offset(x, 0f),
                    end = Offset(x, h),
                    strokeWidth = 1f
                )
            }

            if (curvePoints.isNotEmpty()) {
                val linePath = Path()
                val fillPath = Path()

                curvePoints.forEachIndexed { idx, (t, db) ->
                    val x = t * w
                    val normY = (db / 16f).coerceIn(-1f, 1f)
                    val y = midY - normY * (h * 0.45f)
                    if (idx == 0) {
                        linePath.moveTo(x, y)
                        fillPath.moveTo(x, midY)
                        fillPath.lineTo(x, y)
                    } else {
                        linePath.lineTo(x, y)
                        fillPath.lineTo(x, y)
                    }
                }
                fillPath.lineTo(w, midY)
                fillPath.close()

                val activeColor = if (eqEnabled) ElectricCyan else Color(0xFF747F91)
                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(activeColor.copy(alpha = 0.24f), Color.Transparent)
                    )
                )
                drawPath(
                    path = linePath,
                    color = activeColor,
                    style = Stroke(width = 3.5f, cap = StrokeCap.Round)
                )
            }
        }
        Text(
            text = "+12 dB",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.TopStart).padding(start = 8.dp, top = 4.dp)
        )
        Text(
            text = "-12 dB",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 8.dp, bottom = 4.dp)
        )
    }
}

@Composable
private fun VerticalEqBandFader(
    freqLabel: String,
    gainDb: Float,
    enabled: Boolean,
    onGainChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = String.format(Locale.US, "%+.0f", gainDb),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = if (!enabled) MaterialTheme.colorScheme.onSurfaceVariant
            else if (gainDb > 0.4f) ElectricCyan
            else if (gainDb < -0.4f) StudioAmber
            else MaterialTheme.colorScheme.onSurface
        )

        Box(
            modifier = Modifier
                .width(30.dp)
                .height(175.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(ObsidianSurfaceHigh)
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    detectTapGestures { offset ->
                        val frac = 1f - (offset.y / size.height).coerceIn(0f, 1f)
                        val newDb = -12f + frac * 24f
                        onGainChange((newDb * 2f).toInt() / 2f)
                    }
                }
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    detectVerticalDragGestures { change, _ ->
                        change.consume()
                        val frac = 1f - (change.position.y / size.height).coerceIn(0f, 1f)
                        val newDb = -12f + frac * 24f
                        onGainChange((newDb * 2f).toInt() / 2f)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                val midY = size.height / 2f
                val pad = 12.dp.toPx()
                val usableH = size.height - pad * 2f
                val norm = ((gainDb + 12f) / 24f).coerceIn(0f, 1f)
                val knobY = pad + (1f - norm) * usableH

                // Center track
                drawLine(
                    color = ObsidianOutline,
                    start = Offset(cx, pad),
                    end = Offset(cx, size.height - pad),
                    strokeWidth = 4.dp.toPx(),
                    cap = StrokeCap.Round
                )

                // Active fill from 0dB center
                val barColor = if (!enabled) Color.Gray else if (gainDb >= 0f) ElectricCyan else StudioAmber
                drawLine(
                    color = barColor,
                    start = Offset(cx, midY),
                    end = Offset(cx, knobY),
                    strokeWidth = 5.dp.toPx(),
                    cap = StrokeCap.Round
                )

                // Fader Thumb
                drawCircle(
                    color = if (enabled) Color(0xFFE6E9EF) else Color(0xFF747F91),
                    radius = 7.5.dp.toPx(),
                    center = Offset(cx, knobY)
                )
            }
        }

        Text(
            text = freqLabel,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
