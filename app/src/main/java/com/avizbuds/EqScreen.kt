package com.avizbuds

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.exp
import kotlin.math.ln

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun EqTabContent(
    settings: EqSettings,
    isServiceRunning: Boolean,
    dspStatus: DspEngineStatus,
    onToggleService: () -> Unit,
    onToggleMaster: (Boolean) -> Unit,
    onToggleDolby: (Boolean) -> Unit,
    onApplyZ2Preset: () -> Unit,
    onResetFlat: () -> Unit,
    onPreAmpChange: (Float) -> Unit,
    onBassBoostChange: (Boolean) -> Unit,
    onBandChange: (Int, Float) -> Unit
) {
    // Engine & Master DSP card
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Neckband EQ",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val subtitle = when {
                        !isServiceRunning -> "Background engine stopped"
                        !settings.isMasterEnabled -> "Bypassed · Pass-through audio"
                        dspStatus is DspEngineStatus.Active ->
                            "${dspStatus.engineName} · ${dspStatus.sessionCount} session(s)"
                        dspStatus is DspEngineStatus.Fallback -> dspStatus.reason
                        else -> "Listening for audio sessions"
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
                val live = isServiceRunning && settings.isMasterEnabled
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (live) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        if (live) MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
                        else MaterialTheme.colorScheme.outlineVariant
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(
                                    if (live) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = when {
                                !isServiceRunning -> "Off"
                                !settings.isMasterEnabled -> "Bypassed"
                                else -> "Active"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = if (live) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!isServiceRunning) {
                    Button(
                        onClick = onToggleService,
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("Start EQ Engine")
                    }
                } else {
                    FilledTonalButton(
                        onClick = onToggleService,
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        )
                    ) {
                        Text("Stop Engine")
                    }
                }
                Switch(
                    checked = settings.isMasterEnabled,
                    onCheckedChange = onToggleMaster,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = MaterialTheme.colorScheme.primary
                    )
                )
            }
        }
    }

    // Dolby Atmos Mode card
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onToggleDolby(!settings.dolbyModeEnabled) }
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                    text = "Dolby Atmos Mode",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (settings.dolbyModeEnabled)
                        "ON · Pre −2.5 dB · 1.5s watchdog active"
                    else
                        "OFF · Pre −1.0 dB · Fuller bass curve",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            Switch(
                checked = settings.dolbyModeEnabled,
                onCheckedChange = onToggleDolby,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = MaterialTheme.colorScheme.primary
                )
            )
        }
    }

    // Live 10-band Frequency Response Curve card
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Frequency response",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Limiter −1.0 dB",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            FrequencyResponseGraph(
                settings = settings,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(128.dp)
            )

            // Preset selector (Z2 + boAt 122 ANC vs Flat)
            M3ESegmentedGroup(
                options = listOf("Z2 + boAt 122", "Flat"),
                selectedIndex = if (settings.z2BoatPresetEnabled) 0 else 1,
                onSelect = { idx -> if (idx == 0) onApplyZ2Preset() else onResetFlat() }
            )
        }
    }

    // Gain & Output card (Pre-Amp + Bass Boost low-shelf)
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = "Gain & output",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Pre-Amp",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = formatDb(settings.preAmpGainDb),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Slider(
                    value = settings.preAmpGainDb,
                    onValueChange = onPreAmpChange,
                    valueRange = EqConstants.MIN_PREAMP_DB..EqConstants.MAX_PREAMP_DB,
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                        inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                    )
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onBassBoostChange(!settings.bassBoostEnabled) },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = "Bass boost",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "+4.0 dB sub-bass shelf below 125 Hz",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
                Switch(
                    checked = settings.bassBoostEnabled,
                    onCheckedChange = onBassBoostChange,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = MaterialTheme.colorScheme.primary
                    )
                )
            }
        }
    }

    // 10-Band ISO-octave sliders card
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "10-Band EQ",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "31 Hz – 16 kHz",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            EqConstants.EQ_BANDS.forEach { band ->
                val value = settings.bandGains.getOrElse(band.index) { 0f }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = band.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(52.dp)
                    )
                    Slider(
                        value = value,
                        onValueChange = { onBandChange(band.index, it) },
                        valueRange = EqConstants.MIN_GAIN_DB..EqConstants.MAX_GAIN_DB,
                        modifier = Modifier.weight(1f),
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary,
                            inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                        )
                    )
                    Text(
                        text = formatDb(value),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = if (kotlin.math.abs(value) > 0.05f) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.End,
                        modifier = Modifier.width(58.dp)
                    )
                }
            }
        }
    }

    Text(
        text = "Calibrated for OnePlus Z2 amp + boAt 122 ANC · DynamicsProcessing hybrid DSP",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
    )
}

@Composable
private fun FrequencyResponseGraph(
    settings: EqSettings,
    modifier: Modifier = Modifier
) {
    val accent = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val zeroLineColor = MaterialTheme.colorScheme.outline

    Canvas(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
    ) {
        val w = size.width
        val h = size.height
        val padH = 12.dp.toPx()
        val padV = 14.dp.toPx()
        val plotW = w - padH * 2f
        val plotH = h - padV * 2f
        val midY = padV + plotH / 2f
        val maxDb = 12f

        // Hairline grid lines (-6 dB, 0 dB, +6 dB)
        listOf(-6f, 0f, 6f).forEach { db ->
            val y = midY - (db / maxDb) * (plotH / 2f)
            drawLine(
                color = if (db == 0f) zeroLineColor else gridColor,
                start = Offset(padH, y),
                end = Offset(w - padH, y),
                strokeWidth = 1.dp.toPx()
            )
        }

        // Dashed limiter line at -1.0 dB
        val limY = midY - (EqConstants.LIMITER_THRESHOLD_DB / maxDb) * (plotH / 2f)
        drawLine(
            color = accent.copy(alpha = 0.35f),
            start = Offset(padH, limY),
            end = Offset(w - padH, limY),
            strokeWidth = 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))
        )

        val steps = 80
        val minLog = ln(20f)
        val maxLog = ln(20000f)
        val strokePath = Path()
        val fillPath = Path()

        for (i in 0..steps) {
            val t = i.toFloat() / steps
            val freq = exp(minLog + (maxLog - minLog) * t)
            val db = settings.evaluateResponseAtHz(freq).coerceIn(-maxDb, maxDb)
            val x = padH + plotW * t
            val y = midY - (db / maxDb) * (plotH / 2f)
            if (i == 0) {
                strokePath.moveTo(x, y)
                fillPath.moveTo(x, h)
                fillPath.lineTo(x, y)
            } else {
                strokePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(padH + plotW, h)
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                listOf(accent.copy(alpha = 0.24f), accent.copy(alpha = 0.0f)),
                startY = padV,
                endY = h
            )
        )
        drawPath(
            path = strokePath,
            color = if (settings.isMasterEnabled) accent else zeroLineColor,
            style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}
