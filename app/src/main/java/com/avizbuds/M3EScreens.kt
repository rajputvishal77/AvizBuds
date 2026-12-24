package com.avizbuds

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class AppTab(val label: String) {
    DEVICES("Devices"),
    EQ("EQ"),
    POPUP("Popup"),
    AUDIO("Audio")
}

data class AppUiState(
    val btAllowed: Boolean,
    val overlayAllowed: Boolean,
    val devices: List<DeviceSnapshot>,
    val events: List<ActivityEntry>,
    val popupStyle: PopupStyle,
    val popupDurationMs: Long,
    val autoPopup: Boolean,
    val showAllDevices: Boolean,
    val dynamicColor: Boolean,
    val volume: Int,
    val maxVolume: Int,
    val eqInstalled: Boolean,
    val eqSettings: EqSettings,
    val eqServiceRunning: Boolean,
    val dspStatus: DspEngineStatus,
    val phaseMode: PhaseMode?,
    val currentTab: AppTab,
    val previewKind: DeviceKind,
    val refreshSpin: Float
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AvizBudsScreen(
    state: AppUiState,
    onTabChange: (AppTab) -> Unit,
    onRefresh: () -> Unit,
    onRequestBt: () -> Unit,
    onRequestOverlay: () -> Unit,
    onVolumeChange: (Int) -> Unit,
    onOpenEq: () -> Unit,
    onToggleEqService: () -> Unit,
    onToggleEqMaster: (Boolean) -> Unit,
    onToggleDolby: (Boolean) -> Unit,
    onApplyZ2Preset: () -> Unit,
    onResetEqFlat: () -> Unit,
    onPreAmpChange: (Float) -> Unit,
    onBassBoostChange: (Boolean) -> Unit,
    onEqBandChange: (Int, Float) -> Unit,
    onPopupStyleChange: (PopupStyle) -> Unit,
    onPopupDurationChange: (Long) -> Unit,
    onAutoPopupChange: (Boolean) -> Unit,
    onTestPopup: (DeviceSnapshot) -> Unit,
    onTogglePreviewKind: () -> Unit,
    onToggleShowAll: (Boolean) -> Unit,
    onToggleDynamicColor: (Boolean) -> Unit,
    onTogglePhase: (PhaseMode) -> Unit
) {
    val connected = state.devices.filter { it.connected }
    val offline = state.devices.filter { !it.connected }
    val scroll = rememberScrollState()
    val spin by animateFloatAsState(
        targetValue = state.refreshSpin,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "refreshSpin"
    )

    val statusText = when {
        !state.btAllowed && connected.isEmpty() -> "Nearby devices permission needed"
        connected.isEmpty() -> "No earphones connected"
        connected.size == 1 -> "${connected[0].displayName} · Connected"
        else -> "${connected.size} devices connected"
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(scroll)
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Top expressive header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Aviz Buds",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
                FilledTonalIconButton(
                    onClick = onRefresh,
                    modifier = Modifier.size(40.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                ) {
                    RefreshGlyph(
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(18.dp)
                            .rotate(spin)
                    )
                }
            }

            // M3E connected ToggleButton group for tab navigation
            M3ESegmentedGroup(
                options = AppTab.entries.map { it.label },
                selectedIndex = state.currentTab.ordinal,
                onSelect = { onTabChange(AppTab.entries[it]) }
            )

            AnimatedContent(
                targetState = state.currentTab,
                transitionSpec = {
                    fadeIn(animationSpec = tween(180)) togetherWith fadeOut(animationSpec = tween(120))
                },
                label = "tabContent"
            ) { tab ->
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    when (tab) {
                        AppTab.DEVICES -> DevicesTabContent(
                            state = state,
                            connected = connected,
                            offline = offline,
                            onRequestBt = onRequestBt,
                            onRequestOverlay = onRequestOverlay,
                            onVolumeChange = onVolumeChange,
                            onOpenEq = { onTabChange(AppTab.EQ) }
                        )
                        AppTab.EQ -> EqTabContent(
                            settings = state.eqSettings,
                            isServiceRunning = state.eqServiceRunning,
                            dspStatus = state.dspStatus,
                            onToggleService = onToggleEqService,
                            onToggleMaster = onToggleEqMaster,
                            onToggleDolby = onToggleDolby,
                            onApplyZ2Preset = onApplyZ2Preset,
                            onResetFlat = onResetEqFlat,
                            onPreAmpChange = onPreAmpChange,
                            onBassBoostChange = onBassBoostChange,
                            onBandChange = onEqBandChange
                        )
                        AppTab.POPUP -> PopupTabContent(
                            state = state,
                            liveDevice = connected.firstOrNull(),
                            onPopupStyleChange = onPopupStyleChange,
                            onPopupDurationChange = onPopupDurationChange,
                            onAutoPopupChange = onAutoPopupChange,
                            onTestPopup = onTestPopup,
                            onRequestOverlay = onRequestOverlay,
                            onTogglePreviewKind = onTogglePreviewKind
                        )
                        AppTab.AUDIO -> AudioTabContent(
                            state = state,
                            liveDevice = connected.firstOrNull(),
                            onVolumeChange = onVolumeChange,
                            onTogglePhase = onTogglePhase,
                            onToggleShowAll = onToggleShowAll,
                            onToggleDynamicColor = onToggleDynamicColor,
                            onOpenEq = onOpenEq
                        )
                    }
                }
            }
        }
    }
}

/**
 * M3E expressive connected button group: selected option smoothly morphs into a full pill
 * while inactive neighbors keep subtle 12dp inner corners.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun M3ESegmentedGroup(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            options.forEachIndexed { idx, label ->
                val selected = idx == selectedIndex
                val radius by animateDpAsState(
                    targetValue = if (selected) 16.dp else 10.dp,
                    animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                    label = "segRadius"
                )
                ToggleButton(
                    checked = selected,
                    onCheckedChange = { if (!selected) onSelect(idx) },
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp),
                    shapes = androidx.compose.material3.ToggleButtonShapes(
                        shape = RoundedCornerShape(radius),
                        pressedShape = RoundedCornerShape(16.dp),
                        checkedShape = RoundedCornerShape(16.dp)
                    ),
                    colors = ToggleButtonDefaults.colors(
                        containerColor = Color.Transparent,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        checkedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        checkedContentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    contentPadding = PaddingValues(horizontal = 6.dp)
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun DevicesTabContent(
    state: AppUiState,
    connected: List<DeviceSnapshot>,
    offline: List<DeviceSnapshot>,
    onRequestBt: () -> Unit,
    onRequestOverlay: () -> Unit,
    onVolumeChange: (Int) -> Unit,
    onOpenEq: () -> Unit
) {
    if (connected.isEmpty()) {
        EmptyHeroCard(
            heading = if (!state.btAllowed) "Nearby devices access required" else "No earphones connected",
            detail = if (!state.btAllowed)
                "Allow Nearby devices permission to read battery levels and paired status"
            else
                "Turn on Aviz 180 or OnePlus Z2, or enable all Bluetooth audio in the Audio tab"
        )
    } else {
        connected.forEach { device ->
            DeviceHeroCard(
                device = device,
                volume = state.volume,
                maxVolume = state.maxVolume,
                showEqShortcut = device.kind == DeviceKind.NECKBAND,
                onVolumeChange = onVolumeChange,
                onOpenEq = onOpenEq
            )
        }
    }

    if (!state.btAllowed || !state.overlayAllowed) {
        SetupCard(
            btAllowed = state.btAllowed,
            overlayAllowed = state.overlayAllowed,
            onRequestBt = onRequestBt,
            onRequestOverlay = onRequestOverlay
        )
    }

    if (offline.isNotEmpty()) {
        SectionLabel("Paired")
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            offline.forEachIndexed { idx, d ->
                val shape = groupedItemShape(idx, offline.size)
                Surface(
                    shape = shape,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = d.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Offline · ${formatRelativeTime(d.lastSeenMs)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                        }
                        Text(
                            text = if (d.lastKnownBattery in 0..100) "Last ${d.lastKnownBattery}%" else "—",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    if (state.events.isNotEmpty()) {
        SectionLabel("Recent activity")
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                state.events.take(5).forEachIndexed { idx, ev ->
                    if (idx > 0) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(
                                    if (ev.event == "Connected") MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${ev.name} · ${ev.event}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (ev.battery in 0..100) "${ev.battery}% battery" else "Battery not reported",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = formatRelativeTime(ev.timestampMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    Text(
        text = "Aviz Buds 2.1 · M3 Expressive 1.6.0-alpha03",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, top = 4.dp, bottom = 8.dp)
    )
}

@Composable
private fun DeviceHeroCard(
    device: DeviceSnapshot,
    volume: Int,
    maxVolume: Int,
    showEqShortcut: Boolean,
    onVolumeChange: (Int) -> Unit,
    onOpenEq: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = device.displayName,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (device.isActiveOutput) "Connected · Active output" else "Connected",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
                    )
                ) {
                    Text(
                        text = device.connectionType,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            // Large hero vector drawing
            DeviceHeroArt(
                kind = device.kind,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(156.dp)
                    .padding(top = 10.dp)
            )

            // Big M3E wavy battery ring with centered percentage
            val caption = if (device.battery in 0..100) {
                if (device.kind == DeviceKind.NECKBAND) "Neckband" else "Earbuds"
            } else "Not reported"

            ExpressiveBatteryRing(
                level = device.battery,
                caption = caption,
                ringSize = 152.dp,
                strokeWidth = 10.dp,
                percentSize = 34.sp,
                captionSize = 12.sp,
                modifier = Modifier.padding(top = 8.dp, bottom = 18.dp)
            )

            // Honest detail strip (Left / Right / Case always "Not reported" for Aviz 180)
            if (device.supportsCaseRow) {
                HonestDetailStrip(rows = device.rows())
            } else {
                TwoCellStrip(
                    leftLabel = "Battery",
                    leftValue = formatPercent(device.battery),
                    rightLabel = "Output",
                    rightValue = if (device.isActiveOutput) "Active (${device.connectionType})" else "Standby"
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
            VolumeSliderBlock(volume = volume, maxVolume = maxVolume, onVolumeChange = onVolumeChange)

            if (showEqShortcut) {
                Spacer(modifier = Modifier.height(14.dp))
                FilledTonalButton(
                    onClick = onOpenEq,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.primary
                    )
                ) {
                    Text(
                        text = "Open Neckband EQ",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

@Composable
fun HonestDetailStrip(
    rows: List<BatteryRow>,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = if (compact) 10.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            rows.forEachIndexed { idx, row ->
                if (idx > 0) {
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(28.dp)
                            .background(MaterialTheme.colorScheme.outlineVariant)
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = row.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = formatPercent(row.level),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        fontSize = if (compact) 11.sp else 12.sp,
                        color = if (row.level in 0..100) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 3.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TwoCellStrip(
    leftLabel: String,
    leftValue: String,
    rightLabel: String,
    rightValue: String
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(leftLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(leftValue, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(top = 3.dp))
            }
            Box(modifier = Modifier.width(1.dp).height(28.dp).background(MaterialTheme.colorScheme.outlineVariant))
            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(rightLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(rightValue, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(top = 3.dp))
            }
        }
    }
}

@Composable
private fun VolumeSliderBlock(volume: Int, maxVolume: Int, onVolumeChange: (Int) -> Unit) {
    val safeMax = maxVolume.coerceAtLeast(1)
    var sliderVal by remember(volume, safeMax) { mutableFloatStateOf(volume.toFloat()) }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Media volume", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                text = "${((sliderVal / safeMax) * 100).toInt()}%",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Slider(
            value = sliderVal,
            onValueChange = {
                sliderVal = it
                onVolumeChange(it.toInt())
            },
            valueRange = 0f..safeMax.toFloat(),
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary,
                inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PopupTabContent(
    state: AppUiState,
    liveDevice: DeviceSnapshot?,
    onPopupStyleChange: (PopupStyle) -> Unit,
    onPopupDurationChange: (Long) -> Unit,
    onAutoPopupChange: (Boolean) -> Unit,
    onTestPopup: (DeviceSnapshot) -> Unit,
    onRequestOverlay: () -> Unit,
    onTogglePreviewKind: () -> Unit
) {
    val previewDevice = liveDevice ?: samplePreviewDevice(state.previewKind)
    val isTop = state.popupStyle == PopupStyle.TOP_BANNER

    // Preview stage
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(if (state.popupStyle == PopupStyle.BOTTOM_CARD) 416.dp else 188.dp),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp)
        ) {
            Text(
                text = "Preview · ${state.popupStyle.label}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(if (isTop) Alignment.BottomCenter else Alignment.TopCenter)
            )
            PopupCardComposable(
                device = previewDevice,
                style = state.popupStyle,
                dwellProgress = 0.72f,
                animateRing = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .align(if (isTop) Alignment.TopCenter else Alignment.BottomCenter)
            )
        }
    }

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(
            onClick = { if (state.overlayAllowed) onTestPopup(previewDevice) else onRequestOverlay() },
            modifier = Modifier
                .weight(1f)
                .height(46.dp),
            shape = RoundedCornerShape(14.dp)
        ) {
            Text(if (state.overlayAllowed) "Test live popup" else "Allow popup overlay")
        }
        if (liveDevice == null) {
            FilledTonalButton(
                onClick = onTogglePreviewKind,
                modifier = Modifier.height(46.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(if (state.previewKind == DeviceKind.BUDS) "Try Z2" else "Try Aviz")
            }
        }
    }

    SectionLabel("Popup style")
    M3ESegmentedGroup(
        options = PopupStyle.entries.map { it.label },
        selectedIndex = state.popupStyle.ordinal,
        onSelect = { onPopupStyleChange(PopupStyle.entries[it]) }
    )

    val durations = listOf(3000L to "3s", 4500L to "4.5s", 6000L to "6s")
    val durIdx = durations.indexOfFirst { it.first == state.popupDurationMs }.takeIf { it >= 0 } ?: 1
    SectionLabel("Auto-dismiss delay")
    M3ESegmentedGroup(
        options = durations.map { it.second },
        selectedIndex = durIdx,
        onSelect = { onPopupDurationChange(durations[it].first) }
    )

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SwitchSettingRow(
                title = "Auto popup on connect",
                subtitle = "Slide up the battery sheet when earphones connect",
                checked = state.autoPopup,
                onCheckedChange = onAutoPopupChange
            )
            Text(
                text = "Swipe down (or tap) any live popup to dismiss early. Built with M3 Expressive spring motion.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AudioTabContent(
    state: AppUiState,
    liveDevice: DeviceSnapshot?,
    onVolumeChange: (Int) -> Unit,
    onTogglePhase: (PhaseMode) -> Unit,
    onToggleShowAll: (Boolean) -> Unit,
    onToggleDynamicColor: (Boolean) -> Unit,
    onOpenEq: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Output & volume", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(
                text = if (liveDevice != null) "Routing to ${liveDevice.displayName} (${liveDevice.connectionType})"
                else "No active Bluetooth audio output detected",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            VolumeSliderBlock(state.volume, state.maxVolume, onVolumeChange)
        }
    }

    // Stereo L/R & 80 Hz Phase Check adapted from Earphones_1.0
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Stereo L/R & phase check", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(
                text = "Verify driver polarity on modded neckbands or earbuds (3s gentle tone)",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PhaseToggleButton(PhaseMode.LEFT, "Left · 440 Hz", state.phaseMode == PhaseMode.LEFT, Modifier.weight(1f)) {
                    onTogglePhase(PhaseMode.LEFT)
                }
                PhaseToggleButton(PhaseMode.RIGHT, "Right · 440 Hz", state.phaseMode == PhaseMode.RIGHT, Modifier.weight(1f)) {
                    onTogglePhase(PhaseMode.RIGHT)
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PhaseToggleButton(PhaseMode.IN_PHASE, "In-Phase · 80 Hz", state.phaseMode == PhaseMode.IN_PHASE, Modifier.weight(1f)) {
                    onTogglePhase(PhaseMode.IN_PHASE)
                }
                PhaseToggleButton(PhaseMode.OUT_OF_PHASE, "Out-of-Phase", state.phaseMode == PhaseMode.OUT_OF_PHASE, Modifier.weight(1f)) {
                    onTogglePhase(PhaseMode.OUT_OF_PHASE)
                }
            }
            Text(
                text = "If Out-of-Phase sounds louder or bassier than In-Phase, swap the + and − leads on the right driver.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Preferences & companion", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            SwitchSettingRow(
                title = "Show all Bluetooth audio",
                subtitle = "Include other paired headphones and speakers alongside Aviz 180 and Z2",
                checked = state.showAllDevices,
                onCheckedChange = onToggleShowAll
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SwitchSettingRow(
                title = "Wallpaper dynamic colour",
                subtitle = "Use Android 12+ Material You palette instead of the single cobalt accent",
                checked = state.dynamicColor,
                onCheckedChange = onToggleDynamicColor
            )
            if (state.eqInstalled) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                FilledTonalButton(
                    onClick = onOpenEq,
                    modifier = Modifier.fillMaxWidth().height(44.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.primary
                    )
                ) {
                    Text("Open Neckband EQ (Earphones 1.0)")
                }
            } else {
                Text(
                    text = "Separate package (com.avizbuds) from Earphones_1.0 (Neckband EQ) so both stay installed side by side.",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PhaseToggleButton(
    mode: PhaseMode,
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    ToggleButton(
        checked = active,
        onCheckedChange = { onClick() },
        modifier = modifier.height(44.dp),
        shapes = androidx.compose.material3.ToggleButtonShapes(
            shape = RoundedCornerShape(12.dp),
            pressedShape = RoundedCornerShape(18.dp),
            checkedShape = RoundedCornerShape(20.dp)
        ),
        colors = ToggleButtonDefaults.colors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
            checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            checkedContentColor = MaterialTheme.colorScheme.primary
        ),
        contentPadding = PaddingValues(horizontal = 8.dp)
    ) {
        Text(
            text = if (active) "Stop" else label,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SwitchSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = MaterialTheme.colorScheme.primary
            )
        )
    }
}

@Composable
private fun SetupCard(
    btAllowed: Boolean,
    overlayAllowed: Boolean,
    onRequestBt: () -> Unit,
    onRequestOverlay: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Setup", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            if (!btAllowed) {
                Text("Allow Nearby devices to detect connected earbuds and read battery", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = onRequestBt, modifier = Modifier.fillMaxWidth().height(44.dp), shape = RoundedCornerShape(14.dp)) {
                    Text("Allow Nearby devices")
                }
            }
            if (!overlayAllowed) {
                Text("Allow Display over other apps so connection popups slide up automatically", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (btAllowed) {
                    Button(onClick = onRequestOverlay, modifier = Modifier.fillMaxWidth().height(44.dp), shape = RoundedCornerShape(14.dp)) {
                        Text("Allow connection popup")
                    }
                } else {
                    FilledTonalButton(onClick = onRequestOverlay, modifier = Modifier.fillMaxWidth().height(44.dp), shape = RoundedCornerShape(14.dp)) {
                        Text("Allow connection popup")
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyHeroCard(heading: String, detail: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            DeviceHeroArt(
                kind = DeviceKind.BUDS,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(128.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(heading, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
            Spacer(modifier = Modifier.height(6.dp))
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, top = 2.dp)
    )
}

/** Shared M3E popup card composable used in BOTH the live WindowManager overlay and inline preview. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PopupCardComposable(
    device: DeviceSnapshot,
    style: PopupStyle,
    dwellProgress: Float,
    animateRing: Boolean,
    modifier: Modifier = Modifier
) {
    val border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    when (style) {
        PopupStyle.BOTTOM_CARD -> {
            Surface(
                modifier = modifier,
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shadowElevation = 10.dp,
                border = border
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .width(36.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.outline)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = device.displayName,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Connected · ${device.connectionType}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    DeviceHeroArt(
                        kind = device.kind,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(114.dp)
                            .padding(top = 6.dp)
                    )
                    val cap = if (device.battery in 0..100) {
                        if (device.kind == DeviceKind.NECKBAND) "Neckband" else "Earbuds"
                    } else "Not reported"
                    ExpressiveBatteryRing(
                        level = device.battery,
                        caption = cap,
                        ringSize = 100.dp,
                        strokeWidth = 7.5.dp,
                        percentSize = 23.sp,
                        captionSize = 10.sp,
                        animateOnEnter = animateRing,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                    if (device.supportsCaseRow) {
                        Spacer(modifier = Modifier.height(14.dp))
                        HonestDetailStrip(rows = device.rows(), compact = true)
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    LinearWavyProgressIndicator(
                        progress = { dwellProgress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        amplitude = { 0f }
                    )
                }
            }
        }
        PopupStyle.TOP_BANNER -> {
            Surface(
                modifier = modifier,
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shadowElevation = 10.dp,
                border = border
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        DeviceHeroArt(kind = device.kind, modifier = Modifier.size(width = 48.dp, height = 34.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(device.displayName, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = if (device.supportsCaseRow) "Connected · Case not reported" else "Connected · ${device.connectionType}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        ExpressiveBatteryRing(
                            level = device.battery,
                            caption = "",
                            ringSize = 38.dp,
                            strokeWidth = 3.2.dp,
                            percentSize = 10.sp,
                            animateOnEnter = animateRing
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    LinearWavyProgressIndicator(
                        progress = { dwellProgress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(3.dp),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        amplitude = { 0f }
                    )
                }
            }
        }
        PopupStyle.MINIMAL_TOAST -> {
            Surface(
                modifier = modifier,
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shadowElevation = 8.dp,
                border = border
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(
                                    if (device.battery in 0..100) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(device.displayName, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            text = if (device.battery in 0..100) "${device.battery}%" else "Not reported",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearWavyProgressIndicator(
                        progress = { dwellProgress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(3.dp),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        amplitude = { 0f }
                    )
                }
            }
        }
    }
}

private fun groupedItemShape(index: Int, count: Int): RoundedCornerShape = when {
    count <= 1 -> RoundedCornerShape(20.dp)
    index == 0 -> RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 8.dp, bottomEnd = 8.dp)
    index == count - 1 -> RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp, bottomStart = 20.dp, bottomEnd = 20.dp)
    else -> RoundedCornerShape(8.dp)
}

@Composable
private fun RefreshGlyph(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val u = minOf(size.width, size.height) / 24f
        val cx = size.width / 2f
        val cy = size.height / 2f
        drawArc(
            color = color,
            startAngle = -60f,
            sweepAngle = 290f,
            useCenter = false,
            topLeft = Offset(cx - 6.5f * u, cy - 6.5f * u),
            size = Size(13f * u, 13f * u),
            style = Stroke(width = 1.8f * u, cap = StrokeCap.Round)
        )
        val head = Path().apply {
            moveTo(cx + 2.5f * u, cy - 8f * u)
            lineTo(cx + 4.4f * u, cy - 4.7f * u)
            lineTo(cx + 0.9f * u, cy - 4.7f * u)
        }
        drawPath(head, color = color, style = Stroke(width = 1.8f * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
