package com.ireddragonicy.konabessnext.ui.compose.gpu

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ireddragonicy.konabessnext.R
import com.ireddragonicy.konabessnext.model.gpu.FailureReason
import com.ireddragonicy.konabessnext.model.gpu.FreqPointResult
import com.ireddragonicy.konabessnext.model.gpu.GpuStabilityUiState
import com.ireddragonicy.konabessnext.model.gpu.GpuTestMode
import com.ireddragonicy.konabessnext.model.gpu.StabilityStatus
import com.ireddragonicy.konabessnext.viewmodel.gpu.GpuStabilityViewModel
import java.util.Locale

private val DURATION_PRESETS = listOf(10, 20, 30, 60, 120)

/**
 * Top-level screen for the GPU stability test. Hosts the compact hero header,
 * live OpenGL stress renderer (mounted only while running), live telemetry strip,
 * interactive configuration card, MPAndroidChart live graph, and pass/fail results.
 */
@Composable
fun GpuStabilityScreen(
    onRunningChanged: (Boolean) -> Unit = {},
    viewModel: GpuStabilityViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    var showFreqPicker by remember { mutableStateOf(false) }

    LaunchedEffect(state.status) {
        onRunningChanged(state.status == StabilityStatus.Running)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        // 1. Compact Hero Header — pinned at the top.
        HeaderCard(
            state = state,
            onRefresh = viewModel::refreshFrequencies,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
        )

        // 2. Live Renderer (AndroidView). Mounted ONLY while Running and kept
        // outside LazyColumn so it is never detached/reparented during a run,
        // and costs zero SurfaceFlinger/EGL overhead while idle.
        if (state.status == StabilityStatus.Running) {
            LiveRendererCard(
                state = state,
                onRenderError = viewModel::onRenderError,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
            )
        }

        // 3. Scrollable body: telemetry / notice / config / chart / results.
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.status == StabilityStatus.Running || state.currentSamples.isNotEmpty()) {
                item(key = "telemetry") {
                    TelemetryStrip(state = state)
                }
            }

            if (state.mode == GpuTestMode.Freerun && state.status == StabilityStatus.Idle) {
                item(key = "freerun_notice") { FreerunNotice() }
            } else if (state.mode == GpuTestMode.Pinning &&
                state.activeFrequenciesHz.isEmpty() &&
                state.status == StabilityStatus.Idle
            ) {
                item(key = "empty_state") { EmptyState(state = state) }
            }

            if (state.mode == GpuTestMode.Pinning && state.status != StabilityStatus.Running) {
                item(key = "config") {
                    ConfigCard(
                        state = state,
                        onDurationChanged = viewModel::setDurationPerPoint,
                        onToggleFrequency = { freq ->
                            val base = if (state.selectedFrequenciesHz.isNotEmpty()) {
                                state.selectedFrequenciesHz.toMutableSet()
                            } else {
                                state.activeFrequenciesHz.toMutableSet()
                            }
                            if (!base.add(freq)) base.remove(freq)
                            viewModel.setSelectedFrequencies(base)
                        },
                        onSelectFrequenciesClick = { showFreqPicker = true },
                    )
                }
            }

            if (state.isRootPinningCapable &&
                (state.status == StabilityStatus.Running || state.currentSamples.isNotEmpty())
            ) {
                item(key = "chart") { ChartCard(state = state) }
            }

            if (state.mode == GpuTestMode.Pinning && state.results.isNotEmpty()) {
                item(key = "results") { ResultsList(state = state) }
            }
        }

        // 4. Bottom Action Bar.
        ActionRow(
            state = state,
            onStart = viewModel::startTest,
            onStop = viewModel::stopTest,
            onClear = viewModel::clearResults,
        )
    }

    if (state.showResultsDialog) {
        ResultsDialog(
            state = state,
            onDismiss = { viewModel.dismissResultsDialog() },
        )
    }

    if (showFreqPicker) {
        SelectFrequenciesDialog(
            state = state,
            onToggle = { freq ->
                val newSet = state.selectedFrequenciesHz.toMutableSet().apply {
                    if (!add(freq)) remove(freq)
                }
                viewModel.setSelectedFrequencies(newSet)
            },
            onSelectAll = viewModel::selectAllFrequencies,
            onSelectTop5 = {
                val top5 = state.activeFrequenciesHz.sortedDescending().take(5).toSet()
                viewModel.setSelectedFrequencies(top5)
            },
            onDeselectAll = viewModel::deselectAllFrequencies,
            onConfirm = { showFreqPicker = false },
            onDismiss = { showFreqPicker = false },
        )
    }
}

@Composable
private fun HeaderCard(
    state: GpuStabilityUiState,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val containerColor = when (state.status) {
        StabilityStatus.Failed -> MaterialTheme.colorScheme.errorContainer
        StabilityStatus.Aborted -> MaterialTheme.colorScheme.surfaceContainerHigh
        StabilityStatus.Completed -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.primaryContainer
    }
    val contentColor = when (state.status) {
        StabilityStatus.Failed -> MaterialTheme.colorScheme.onErrorContainer
        StabilityStatus.Aborted -> MaterialTheme.colorScheme.onSurface
        StabilityStatus.Completed -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onPrimaryContainer
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = containerColor,
            contentColor = contentColor,
        ),
    ) {
        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.stability_title),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    ModeBadge(
                        isPinning = state.mode == GpuTestMode.Pinning,
                        contentColor = contentColor,
                    )
                }
                FilledTonalIconButton(
                    onClick = onRefresh,
                    enabled = state.status != StabilityStatus.Running,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = contentColor.copy(alpha = 0.12f),
                        contentColor = contentColor,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = stringResource(R.string.stability_refresh),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Text(
                text = headerStatusLine(state),
                style = MaterialTheme.typography.bodyMedium,
                color = contentColor.copy(alpha = 0.85f),
            )

            if (state.status == StabilityStatus.Running) {
                Spacer(Modifier.height(10.dp))
                if (state.mode == GpuTestMode.Pinning && state.currentTargetHz != null) {
                    val pointFraction = state.elapsedSec.toFloat() /
                        state.durationPerPointSec.toFloat().coerceAtLeast(1f)
                    val overallProgress = if (state.totalPoints > 0) {
                        ((state.completedPoints + pointFraction.coerceIn(0f, 1f)) / state.totalPoints.toFloat())
                            .coerceIn(0f, 1f)
                    } else {
                        pointFraction.coerceIn(0f, 1f)
                    }
                    LinearProgressIndicator(
                        progress = { overallProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        strokeCap = StrokeCap.Round,
                        color = contentColor,
                        trackColor = contentColor.copy(alpha = 0.2f),
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = stringResource(
                                R.string.stability_running_fmt,
                                state.currentTargetHz / 1_000_000,
                                state.elapsedSec,
                                state.durationPerPointSec,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                        )
                        Text(
                            text = stringResource(
                                R.string.stability_overall_progress_fmt,
                                (state.completedPoints + 1).coerceAtMost(state.totalPoints.coerceAtLeast(1)),
                                state.totalPoints.coerceAtLeast(1),
                            ),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        )
                    }
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        strokeCap = StrokeCap.Round,
                        color = contentColor,
                        trackColor = contentColor.copy(alpha = 0.2f),
                    )
                }
            }
        }
    }
}

@Composable
private fun ModeBadge(isPinning: Boolean, contentColor: Color) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = contentColor.copy(alpha = 0.12f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = if (isPinning) Icons.Rounded.VerifiedUser else Icons.Rounded.GraphicEq,
                contentDescription = null,
                modifier = Modifier.size(13.dp),
                tint = contentColor,
            )
            Text(
                text = stringResource(
                    if (isPinning) R.string.stability_mode_pinning else R.string.stability_mode_freerun,
                ),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = contentColor,
            )
        }
    }
}

@Composable
private fun headerStatusLine(state: GpuStabilityUiState): String {
    return when (state.status) {
        StabilityStatus.Idle -> {
            if (state.mode == GpuTestMode.Freerun) {
                stringResource(R.string.stability_status_freerun_idle)
            } else {
                stringResource(R.string.stability_status_idle)
            }
        }
        StabilityStatus.Running -> {
            if (state.mode == GpuTestMode.Freerun) {
                stringResource(R.string.stability_freerun_running_fmt, state.elapsedSec)
            } else {
                val cur = state.currentTargetHz?.let { "${it / 1_000_000} MHz" } ?: ""
                "$cur — ${state.completedPoints}/${state.totalPoints}"
            }
        }
        StabilityStatus.Completed -> stringResource(R.string.stability_status_completed)
        StabilityStatus.Failed -> state.failureReason?.localized()
            ?: @Suppress("DEPRECATION") state.failureMessage
            ?: stringResource(R.string.stability_status_failed)
        StabilityStatus.Aborted -> stringResource(R.string.stability_status_aborted)
    }
}

@Composable
private fun LiveRendererCard(
    state: GpuStabilityUiState,
    onRenderError: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val surfaceView = remember(context) {
        GpuStressSurfaceView(context).apply {
            bindErrorCallback(onRenderError)
            setStressActive(true)
            keepScreenOn = true
        }
    }
    DisposableEffect(lifecycleOwner, surfaceView) {
        surfaceView.onResume()
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> surfaceView.onResume()
                Lifecycle.Event.ON_PAUSE -> surfaceView.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            surfaceView.setStressActive(false)
            surfaceView.keepScreenOn = false
            surfaceView.onPause()
        }
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Black),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(200.dp),
            contentAlignment = Alignment.Center,
        ) {
            AndroidView(
                modifier = Modifier
                    .height(200.dp)
                    .aspectRatio(1f),
                factory = { surfaceView },
            )
            // Top-left LIVE pill + target MHz
            Surface(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp),
                color = Color.Black.copy(alpha = 0.65f),
                shape = RoundedCornerShape(10.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFEF5350)),
                    )
                    Text(
                        text = buildString {
                            append(stringResource(R.string.stability_live_badge))
                            state.currentTargetHz?.let { append(" • ${it / 1_000_000} MHz") }
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                    )
                }
            }
            // Top-right elapsed pill
            Surface(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp),
                color = Color.Black.copy(alpha = 0.65f),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text(
                    text = if (state.mode == GpuTestMode.Pinning) {
                        "${state.elapsedSec}/${state.durationPerPointSec}s"
                    } else {
                        "${state.elapsedSec}s"
                    },
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                )
            }
        }
    }
}

@Composable
private fun TelemetryStrip(state: GpuStabilityUiState) {
    val latest = state.currentSamples.lastOrNull()
    val clockText = latest?.curFreqHz?.takeIf { it > 0L }?.let { "${it / 1_000_000} MHz" } ?: "--"
    val loadText = latest?.gpuBusyPct?.let { "$it%" } ?: "--"
    val tempText = latest?.temperatureC?.let { String.format(Locale.US, "%.1f°C", it) } ?: "--"
    val peakSub = state.maxGpuTempC?.let { stringResource(R.string.stability_metric_peak_fmt, it) }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TelemetryTile(
            icon = Icons.Rounded.Speed,
            tint = Color(0xFF2196F3),
            label = stringResource(R.string.stability_metric_clock),
            value = clockText,
            subtitle = state.currentTargetHz?.let { "Target ${it / 1_000_000}" },
            modifier = Modifier.weight(1f),
        )
        TelemetryTile(
            icon = Icons.Rounded.Memory,
            tint = Color(0xFF4CAF50),
            label = stringResource(R.string.stability_metric_load),
            value = loadText,
            subtitle = null,
            modifier = Modifier.weight(1f),
        )
        TelemetryTile(
            icon = Icons.Rounded.Thermostat,
            tint = Color(0xFFE53935),
            label = stringResource(R.string.stability_metric_temp),
            value = tempText,
            subtitle = peakSub,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun TelemetryTile(
    icon: ImageVector,
    tint: Color,
    label: String,
    value: String,
    subtitle: String?,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ConfigCard(
    state: GpuStabilityUiState,
    onDurationChanged: (Int) -> Unit,
    onToggleFrequency: (Long) -> Unit,
    onSelectFrequenciesClick: () -> Unit,
) {
    val activeCount = state.activeFrequenciesHz.size
    val selectedSet = if (state.selectedFrequenciesHz.isNotEmpty()) {
        state.selectedFrequenciesHz
    } else {
        state.activeFrequenciesHz.toSet()
    }
    val pendingCount = if (state.selectedFrequenciesHz.isNotEmpty()) {
        state.selectedFrequenciesHz.size
    } else {
        activeCount
    }
    val estTotalSec = pendingCount * state.durationPerPointSec

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = stringResource(R.string.stability_config),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                )
            }

            // Duration per point + quick presets
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.stability_duration_label),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Stepper(
                    value = state.durationPerPointSec,
                    onChange = onDurationChanged,
                    step = 5,
                    min = 5,
                    max = 600,
                    suffix = "s",
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DURATION_PRESETS.forEach { preset ->
                    FilterChip(
                        selected = state.durationPerPointSec == preset,
                        onClick = { onDurationChanged(preset) },
                        label = { Text("${preset}s") },
                    )
                }
            }

            if (state.activeFrequenciesHz.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                val minMhz = state.activeFrequenciesHz.minOrNull()?.div(1_000_000) ?: 0L
                val maxMhz = state.activeFrequenciesHz.maxOrNull()?.div(1_000_000) ?: 0L
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = onSelectFrequenciesClick)
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.stability_select_freq_title),
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        )
                        Text(
                            text = stringResource(
                                R.string.stability_selected_count_fmt,
                                selectedSet.size,
                                activeCount,
                            ) + " • $minMhz–$maxMhz MHz",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    FilledTonalButton(
                        onClick = onSelectFrequenciesClick,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(stringResource(R.string.stability_select_freq_action))
                        Spacer(Modifier.width(2.dp))
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }

                // Inline quick-toggle frequency chips
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(items = state.activeFrequenciesHz, key = { it }) { freq ->
                        val isSelected = freq in selectedSet
                        FilterChip(
                            selected = isSelected,
                            onClick = { onToggleFrequency(freq) },
                            label = { Text("${freq / 1_000_000}") },
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Timer,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(R.string.stability_total_points_fmt, pendingCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Text(
                        text = "~${formatDuration(estTotalSec)}",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

private fun formatDuration(totalSec: Int): String {
    if (totalSec < 60) return "${totalSec}s"
    val mins = totalSec / 60
    val secs = totalSec % 60
    return if (secs == 0) "${mins}m" else String.format(Locale.US, "%dm %02ds", mins, secs)
}

@Composable
private fun ChartCard(state: GpuStabilityUiState) {
    val freqColor = Color(0xFF2196F3)
    val tempColor = Color(0xFFE53935)
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.stability_chart_title),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LegendDot(color = freqColor, label = stringResource(R.string.stability_chart_legend_freq))
                    LegendDot(color = tempColor, label = stringResource(R.string.stability_chart_legend_temp))
                }
            }
            Spacer(Modifier.height(8.dp))
            val freqAxisFmtTemplate = stringResource(R.string.stability_chart_axis_freq_fmt)
            val secondsAxisFmtTemplate = stringResource(R.string.stability_chart_axis_seconds_fmt)
            GpuStabilityChart(
                samples = state.currentSamples,
                primaryColor = freqColor,
                secondaryColor = MaterialTheme.colorScheme.tertiary,
                accentColor = tempColor,
                surfaceColor = MaterialTheme.colorScheme.surfaceContainer,
                onSurfaceColor = MaterialTheme.colorScheme.onSurface,
                gridColor = MaterialTheme.colorScheme.outline,
                minFreqHz = if (state.mode == GpuTestMode.Pinning)
                    state.activeFrequenciesHz.minOrNull() ?: 0L else null,
                maxFreqHz = if (state.mode == GpuTestMode.Pinning)
                    state.activeFrequenciesHz.maxOrNull() ?: 1500_000_000L else null,
                freqLegend = stringResource(R.string.stability_chart_legend_freq),
                tempLegend = stringResource(R.string.stability_chart_legend_temp),
                freqAxisFmt = { value -> freqAxisFmtTemplate.format(value) },
                secondsAxisFmt = { value -> secondsAxisFmtTemplate.format(value) },
            )
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ActionRow(
    state: GpuStabilityUiState,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onClear: () -> Unit,
) {
    val isRunning = state.status == StabilityStatus.Running
    val canStart = state.mode == GpuTestMode.Freerun ||
        state.selectedFrequenciesHz.isNotEmpty() ||
        state.activeFrequenciesHz.isNotEmpty()

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 2.dp,
    ) {
        Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = { if (isRunning) onStop() else onStart() },
                    enabled = isRunning || canStart,
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isRunning)
                            MaterialTheme.colorScheme.errorContainer
                        else MaterialTheme.colorScheme.primary,
                        contentColor = if (isRunning)
                            MaterialTheme.colorScheme.onErrorContainer
                        else MaterialTheme.colorScheme.onPrimary,
                    ),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Icon(
                        if (isRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(
                        text = stringResource(if (isRunning) R.string.stability_stop else R.string.stability_start),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    )
                }
                if (!isRunning && state.mode == GpuTestMode.Pinning && state.results.isNotEmpty()) {
                    FilledTonalButton(
                        onClick = onClear,
                        modifier = Modifier.height(52.dp),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.stability_clear))
                    }
                }
            }
        }
    }
}

@Composable
private fun ResultsList(state: GpuStabilityUiState) {
    if (state.results.isEmpty()) return
    val passedCount = state.results.count { it.passed }
    val allPassed = passedCount == state.results.size

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.stability_results_title),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (allPassed) {
                        Color(0xFF4CAF50).copy(alpha = 0.16f)
                    } else {
                        MaterialTheme.colorScheme.errorContainer
                    },
                ) {
                    Text(
                        text = stringResource(R.string.stability_passed_badge_fmt, passedCount, state.results.size),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (allPassed) Color(0xFF4CAF50) else MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                state.results.forEach { result ->
                    ResultRow(result)
                }
            }
        }
    }
}

@Composable
private fun ResultRow(result: FreqPointResult) {
    val mhz = result.targetFreqHz / 1_000_000
    val peakTemp = result.samples.mapNotNull { it.temperatureC }.maxOrNull()
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (result.passed) Icons.Rounded.CheckCircle else Icons.Rounded.Cancel,
                contentDescription = null,
                tint = if (result.passed) Color(0xFF4CAF50) else MaterialTheme.colorScheme.error,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "$mhz MHz",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                )
                val subtitle = if (result.passed) {
                    buildString {
                        append("${result.durationSec}s")
                        if (peakTemp != null) {
                            append(" • ")
                            append(stringResource(R.string.stability_metric_peak_fmt, peakTemp))
                        }
                    }
                } else {
                    result.failureReason?.localized() ?: stringResource(R.string.stability_failure_generic)
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (result.passed) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                )
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (result.passed) {
                    Color(0xFF4CAF50).copy(alpha = 0.14f)
                } else {
                    MaterialTheme.colorScheme.errorContainer
                },
            ) {
                Text(
                    text = if (result.passed) "PASS" else "FAIL",
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = if (result.passed) Color(0xFF4CAF50) else MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }
    }
}

@Composable
private fun ResultsDialog(state: GpuStabilityUiState, onDismiss: () -> Unit) {
    val passedCount = state.results.count { it.passed }
    val totalCount = state.results.size
    val icon = when (state.status) {
        StabilityStatus.Completed -> Icons.Rounded.CheckCircle
        StabilityStatus.Failed -> Icons.Rounded.Warning
        else -> Icons.Rounded.Stop
    }
    val iconTint = when (state.status) {
        StabilityStatus.Completed -> Color(0xFF4CAF50)
        StabilityStatus.Failed -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.secondary
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(32.dp),
            )
        },
        title = { Text(stringResource(R.string.stability_summary_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (state.status == StabilityStatus.Completed) {
                    Text(stringResource(R.string.stability_summary_pass))
                } else {
                    val localized = state.failureReason?.localized()
                    Text(
                        text = localized
                            ?: state.failureMessage
                            ?: stringResource(R.string.stability_summary_fail_fmt, totalCount - passedCount, totalCount),
                    )
                }
                Text(
                    text = stringResource(R.string.stability_summary_passes_fmt, passedCount, totalCount),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                )
                state.maxGpuTempC?.let { peak ->
                    Text(
                        text = stringResource(R.string.stability_metric_peak_fmt, peak),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.ok))
            }
        },
    )
}

@Composable
private fun SelectFrequenciesDialog(
    state: GpuStabilityUiState,
    onToggle: (Long) -> Unit,
    onSelectAll: () -> Unit,
    onSelectTop5: () -> Unit,
    onDeselectAll: () -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val canConfirm = state.selectedFrequenciesHz.isNotEmpty()
    val estSec = state.selectedFrequenciesHz.size * state.durationPerPointSec

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(stringResource(R.string.stability_select_freq_title))
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(
                        R.string.stability_selected_count_fmt,
                        state.selectedFrequenciesHz.size,
                        state.activeFrequenciesHz.size,
                    ) + " • " + formatDuration(estSec),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = state.selectedFrequenciesHz.size == state.activeFrequenciesHz.size &&
                            state.activeFrequenciesHz.isNotEmpty(),
                        onClick = onSelectAll,
                        label = { Text(stringResource(R.string.stability_select_all)) },
                    )
                    FilterChip(
                        selected = false,
                        onClick = onSelectTop5,
                        label = { Text(stringResource(R.string.stability_select_top5)) },
                    )
                    FilterChip(
                        selected = state.selectedFrequenciesHz.isEmpty(),
                        onClick = onDeselectAll,
                        label = { Text(stringResource(R.string.stability_deselect_all)) },
                    )
                }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    state = rememberLazyListState(),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(items = state.activeFrequenciesHz, key = { it }) { freq ->
                        val checked = state.selectedFrequenciesHz.contains(freq)
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (checked) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                            } else {
                                Color.Transparent
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onToggle(freq) },
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { onToggle(freq) },
                                )
                                Text(
                                    text = "${freq / 1_000_000} MHz",
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Normal,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onConfirm, enabled = canConfirm) {
                Text(stringResource(R.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

@Composable
private fun FreerunNotice() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        ),
    ) {
        Row(
            modifier = Modifier
                .padding(18.dp)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = Icons.Rounded.GraphicEq,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    stringResource(R.string.stability_freerun_notice_title),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                )
                Text(
                    stringResource(R.string.stability_freerun_notice_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.9f),
                )
            }
        }
    }
}

@Composable
private fun EmptyState(state: GpuStabilityUiState) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        Column(
            modifier = Modifier
                .padding(24.dp)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (state.isRootAvailable.not()) {
                Text(
                    stringResource(R.string.stability_root_required),
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else {
                CircularProgressIndicator()
                Spacer(Modifier.size(8.dp))
                Text(
                    state.failureReason?.localized()
                        ?: state.failureMessage
                        ?: stringResource(R.string.stability_no_freq),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
private fun Stepper(
    value: Int,
    onChange: (Int) -> Unit,
    step: Int,
    min: Int,
    max: Int,
    suffix: String = "",
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilledTonalIconButton(
            onClick = { onChange((value - step).coerceAtLeast(min)) },
            enabled = value > min,
            modifier = Modifier.size(34.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Remove,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
        }
        Text(
            text = "$value$suffix",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.primary,
        )
        FilledTonalIconButton(
            onClick = { onChange((value + step).coerceAtMost(max)) },
            enabled = value < max,
            modifier = Modifier.size(34.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/**
 * Localize a [FailureReason] using the current resource configuration.
 */
@Composable
private fun FailureReason.localized(): String = when (this) {
    FailureReason.AbortedByUser -> stringResource(R.string.stability_failure_aborted_by_user)
    FailureReason.WriteFreqRejected -> stringResource(R.string.stability_failure_write_freq_rejected)
    is FailureReason.RendererGlError ->
        stringResource(R.string.stability_failure_renderer_gl_fmt, glErrorHex)
    is FailureReason.GpuHardwareFault ->
        stringResource(R.string.stability_failure_gpu_hw_fault_fmt, faultCount)
    is FailureReason.ThrottledBelow ->
        stringResource(R.string.stability_failure_throttled_below_fmt, throttleRatioPct)
    FailureReason.NoLoad -> stringResource(R.string.stability_failure_no_load)
    FailureReason.RootRequired -> stringResource(R.string.stability_failure_root_required)
    FailureReason.NoFrequencies -> stringResource(R.string.stability_failure_no_frequencies)
    FailureReason.DevfreqNodeMissing -> stringResource(R.string.stability_failure_devfreq_node_missing)
    FailureReason.Unknown -> stringResource(R.string.stability_failure_unknown)
}
