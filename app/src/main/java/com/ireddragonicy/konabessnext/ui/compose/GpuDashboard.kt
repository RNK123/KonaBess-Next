package com.ireddragonicy.konabessnext.ui.compose

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Monitor
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ireddragonicy.konabessnext.R
import com.ireddragonicy.konabessnext.viewmodel.SharedDtsViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GpuDashboard(
    sharedViewModel: SharedDtsViewModel,
    onNavigateToFrequencyTable: () -> Unit,
    onNavigateToMemoryTable: () -> Unit = {},
    onNavigateToUfsTable: () -> Unit = {},
    onNavigateToGmuTable: () -> Unit = {},
    onNavigateToIspTable: () -> Unit = {},
    onNavigateToGpuBandwidthTable: () -> Unit = {},
    onNavigateToSdeLimits: () -> Unit = {},
    onNavigateToRpmhRegulators: () -> Unit = {}
) {
    val gpuModelName by sharedViewModel.gpuModelName.collectAsState()
    val currentChip by sharedViewModel.currentChip.collectAsState()
    val workbenchState by sharedViewModel.workbenchState.collectAsState()
    val isGpuModelLoading = workbenchState is SharedDtsViewModel.WorkbenchState.Loading && gpuModelName.isBlank()
    val memoryTables by sharedViewModel.memoryTables.collectAsState()
    
    var showRenameDialog by remember { mutableStateOf(false) }

    val gmuTables by sharedViewModel.gmuTables.collectAsState()
    val ispTables by sharedViewModel.ispTables.collectAsState()
    val sdeLimits by sharedViewModel.sdeLimits.collectAsState()
    val rpmhRegulators by sharedViewModel.rpmhRegulators.collectAsState()
    val ufsTables by sharedViewModel.ufsTables.collectAsState()
    val gpuBandwidthTables by sharedViewModel.gpuBandwidthTables.collectAsState()

    if (showRenameDialog) {
        var newName by remember { mutableStateOf(gpuModelName) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text(stringResource(R.string.rename_gpu)) },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text(stringResource(R.string.gpu_model_name)) },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = { 
                    sharedViewModel.updateGpuModelName(newName)
                    showRenameDialog = false 
                }) {
                    Text(stringResource(R.string.save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "hero_hardware", contentType = "hero") {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            modifier = Modifier.size(46.dp),
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Memory,
                                    contentDescription = null,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.current_chipset),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = currentChip?.name ?: stringResource(R.string.unknown_chipset),
                                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.14f)
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.gpu_model),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            if (isGpuModelLoading) {
                                GpuModelLoadingSkeleton()
                            } else {
                                Text(
                                    text = gpuModelName.ifEmpty { stringResource(R.string.unknown_model) },
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        FilledTonalIconButton(
                            onClick = { showRenameDialog = true },
                            modifier = Modifier.size(38.dp),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = stringResource(R.string.rename_gpu),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }

        item(key = "freq_table", contentType = "featured_card") {
            Card(
                onClick = onNavigateToFrequencyTable,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                ),
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .padding(18.dp)
                        .fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        modifier = Modifier.size(44.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Speed,
                                contentDescription = null,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.frequency_table),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = stringResource(R.string.view_and_edit_frequency_bins),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null
                    )
                }
            }
        }

        val hasModules = gpuBandwidthTables.isNotEmpty() ||
            memoryTables.isNotEmpty() ||
            ufsTables.isNotEmpty() ||
            gmuTables.isNotEmpty() ||
            ispTables.isNotEmpty() ||
            sdeLimits != null ||
            rpmhRegulators.isNotEmpty()

        if (hasModules) {
            item(key = "modules_header", contentType = "section_header") {
                Text(
                    text = stringResource(R.string.dashboard_hardware_modules),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                )
            }

            item(key = "modules_group", contentType = "modules_group") {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        var first = true
                        @Composable
                        fun moduleDivider() {
                            if (!first) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 70.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                                )
                            }
                            first = false
                        }

                        if (gpuBandwidthTables.isNotEmpty()) {
                            moduleDivider()
                            DashboardModuleRow(
                                title = stringResource(R.string.gpu_bus_bandwidth),
                                description = stringResource(R.string.gpu_bus_bandwidth_desc),
                                icon = Icons.Rounded.Storage,
                                onClick = onNavigateToGpuBandwidthTable
                            )
                        }
                        if (memoryTables.isNotEmpty()) {
                            moduleDivider()
                            DashboardModuleRow(
                                title = stringResource(R.string.memory_cache_frequencies),
                                description = stringResource(R.string.memory_cache_frequencies_desc),
                                icon = Icons.Rounded.Memory,
                                onClick = onNavigateToMemoryTable
                            )
                        }
                        if (ufsTables.isNotEmpty()) {
                            moduleDivider()
                            DashboardModuleRow(
                                title = stringResource(R.string.ufs_storage_overclock),
                                description = stringResource(R.string.ufs_storage_overclock_desc),
                                icon = Icons.Rounded.Storage,
                                onClick = onNavigateToUfsTable
                            )
                        }
                        if (gmuTables.isNotEmpty()) {
                            moduleDivider()
                            DashboardModuleRow(
                                title = stringResource(R.string.gmu_overclock),
                                description = stringResource(R.string.gmu_overclock_desc),
                                icon = Icons.Rounded.Bolt,
                                onClick = onNavigateToGmuTable
                            )
                        }
                        if (ispTables.isNotEmpty()) {
                            moduleDivider()
                            DashboardModuleRow(
                                title = stringResource(R.string.camera_isp_overclock),
                                description = stringResource(R.string.camera_isp_desc),
                                icon = Icons.Rounded.CameraAlt,
                                onClick = onNavigateToIspTable
                            )
                        }
                        if (sdeLimits != null) {
                            moduleDivider()
                            DashboardModuleRow(
                                title = stringResource(R.string.sde_limits_btn),
                                description = stringResource(R.string.sde_limits_btn_desc),
                                icon = Icons.Rounded.Monitor,
                                onClick = onNavigateToSdeLimits
                            )
                        }
                        if (rpmhRegulators.isNotEmpty()) {
                            moduleDivider()
                            DashboardModuleRow(
                                title = stringResource(R.string.rpmh_btn),
                                description = stringResource(R.string.rpmh_btn_desc),
                                icon = Icons.Rounded.Bolt,
                                onClick = onNavigateToRpmhRegulators
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DashboardModuleRow(
    title: String,
    description: String,
    icon: ImageVector,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            modifier = Modifier.size(40.dp),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun GpuModelLoadingSkeleton(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "GpuModelNameShimmer")
    val animatedAlpha = transition.animateFloat(
        initialValue = 0.28f,
        targetValue = 0.62f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 820),
            repeatMode = RepeatMode.Reverse
        ),
        label = "GpuModelNameShimmerAlpha"
    )

    Surface(
        modifier = modifier
            .height(30.dp)
            .fillMaxWidth(0.56f)
            .graphicsLayer { alpha = animatedAlpha.value },
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.onSurface
    ) {}
}
