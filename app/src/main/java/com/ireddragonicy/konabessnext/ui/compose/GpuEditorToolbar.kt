package com.ireddragonicy.konabessnext.ui.compose

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatAlignLeft
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.automirrored.rounded.WrapText
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ireddragonicy.konabessnext.R
import com.ireddragonicy.konabessnext.model.dts.DtsError
import com.ireddragonicy.konabessnext.model.dts.Severity
import com.ireddragonicy.konabessnext.viewmodel.SharedDtsViewModel

/**
 * Jetpack Compose Toolbar for GPU Frequency Editor.
 * Polished "Top Agency" Material 3 design with animations and haptics.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GpuEditorToolbar(
    isDirty: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    historyCount: Int,
    currentViewMode: SharedDtsViewModel.ViewMode,
    showChipsetSelector: Boolean = false,
    onSave: () -> Unit,
    onRequireDiffConfirmation: ((DiffCommitAction) -> Unit)? = null,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onShowHistory: () -> Unit,
    onViewModeChanged: (SharedDtsViewModel.ViewMode) -> Unit,
    onChipsetClick: () -> Unit = {},

    onFlashClick: () -> Unit,
    onInstallToInactiveSlot: () -> Unit,
    onExportDts: () -> Unit,
    onExportImg: () -> Unit,
    onDryRunClick: () -> Unit = {},
    canFlashOrRepack: Boolean,
    isRootMode: Boolean = true,
    applyStatusBarPadding: Boolean = true,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Column(
            modifier = Modifier.fillMaxWidth()
        ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (applyStatusBarPadding) Modifier.statusBarsPadding() else Modifier)
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            // Row 1: Save, Undo, Redo, History
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Animated Save Button
                val saveContainerColor by animateColorAsState(
                    targetValue = if (isDirty) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primaryContainer,
                    animationSpec = tween(durationMillis = 300),
                    label = "SaveButtonColor"
                )
                val saveContentColor by animateColorAsState(
                    targetValue = if (isDirty) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimaryContainer,
                    animationSpec = tween(durationMillis = 300),
                    label = "SaveButtonContentColor"
                )

                Button(
                    onClick = { 
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onSave()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = saveContainerColor,
                        contentColor = saveContentColor
                    ),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Save,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (isDirty) androidx.compose.ui.res.stringResource(R.string.save_changes) else androidx.compose.ui.res.stringResource(R.string.saved), 
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Undo
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onUndo()
                    },
                    enabled = canUndo,
                    colors = IconButtonDefaults.iconButtonColors(
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Undo,
                        contentDescription = androidx.compose.ui.res.stringResource(R.string.undo),
                        modifier = Modifier.alpha(if (canUndo) 1f else 0.38f)
                    )
                }

                // Redo
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onRedo()
                    },
                    enabled = canRedo,
                    colors = IconButtonDefaults.iconButtonColors(
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Redo,
                        contentDescription = androidx.compose.ui.res.stringResource(R.string.redo),
                        modifier = Modifier.alpha(if (canRedo) 1f else 0.38f)
                    )
                }

                // History
                BadgedBox(
                    badge = {
                        if (historyCount > 0) {
                            Badge(
                                containerColor = MaterialTheme.colorScheme.tertiary,
                                contentColor = MaterialTheme.colorScheme.onTertiary
                            ) { Text(historyCount.toString()) }
                        }
                    }
                ) {
                    IconButton(onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onShowHistory()
                    }) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = androidx.compose.ui.res.stringResource(R.string.history),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Row 2: View Mode + Tools
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Segmented Button
                val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
                SingleChoiceSegmentedButtonRow(modifier = Modifier.weight(1f)) {
                    SharedDtsViewModel.ViewMode.entries.forEachIndexed { index, mode ->
                        val isSelected = currentViewMode == mode
                        SegmentedButton(
                            selected = isSelected,
                            onClick = { 
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                focusManager.clearFocus()
                                onViewModeChanged(mode) 
                            },
                            shape = SegmentedButtonDefaults.itemShape(index, SharedDtsViewModel.ViewMode.entries.size),
                            icon = {},
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                            colors = SegmentedButtonDefaults.colors(
                                activeContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                activeContentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        ) {
                            Text(
                                text = when (mode) {
                                    SharedDtsViewModel.ViewMode.MAIN_EDITOR -> androidx.compose.ui.res.stringResource(R.string.view_mode_gui)
                                    SharedDtsViewModel.ViewMode.TEXT_ADVANCED -> androidx.compose.ui.res.stringResource(R.string.view_mode_text)
                                    SharedDtsViewModel.ViewMode.VISUAL_TREE -> androidx.compose.ui.res.stringResource(R.string.view_mode_tree)
                                },
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (isSelected) androidx.compose.ui.text.font.FontWeight.SemiBold else androidx.compose.ui.text.font.FontWeight.Medium
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (showChipsetSelector) {
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onChipsetClick()
                        },
                        colors = IconButtonDefaults.filledTonalIconButtonColors()
                    ) {
                        Icon(imageVector = Icons.Rounded.DeveloperBoard, contentDescription = androidx.compose.ui.res.stringResource(R.string.chipset))
                    }
                }

                // Build Menu
                var showBuildMenu by remember { mutableStateOf(false) }

                Box {
                    FilledTonalButton(
                        onClick = { 
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            showBuildMenu = true 
                        },
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    ) {
                        Icon(Icons.Rounded.Build, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.build), style = MaterialTheme.typography.labelLarge)
                    }

                    DropdownMenu(
                        expanded = showBuildMenu,
                        onDismissRequest = { showBuildMenu = false }
                    ) {
                        val showImageActions = canFlashOrRepack || !isRootMode

                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.export_dts_source)) },
                            onClick = { 
                                onExportDts() 
                                showBuildMenu = false 
                            },
                            leadingIcon = { Icon(Icons.Rounded.Code, null) }
                        )

                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.dry_run)) },
                            onClick = {
                                onDryRunClick()
                                showBuildMenu = false
                            },
                            leadingIcon = { Icon(Icons.Rounded.CheckCircle, null) }
                        )

                        if (isRootMode || showImageActions) {
                            HorizontalDivider()
                        }

                        if (isRootMode) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.install_to_inactive_slot_ota)) },
                                onClick = {
                                    if (onRequireDiffConfirmation != null) {
                                        onRequireDiffConfirmation(DiffCommitAction.INSTALL_INACTIVE_SLOT)
                                    } else {
                                        onInstallToInactiveSlot()
                                    }
                                    showBuildMenu = false
                                },
                                leadingIcon = { Icon(Icons.Rounded.SystemUpdate, null) }
                            )
                        }

                        // Only show Image/Flash options if we have a valid base boot image
                        if (showImageActions) {
                            if (isRootMode) {
                                HorizontalDivider()
                            }
                            
                            DropdownMenuItem(
                                text = { Text(if (isRootMode) stringResource(R.string.export_img_file) else stringResource(R.string.repack_and_export_img)) },
                                onClick = { 
                                    if (onRequireDiffConfirmation != null) {
                                        onRequireDiffConfirmation(DiffCommitAction.EXPORT_IMAGE)
                                    } else {
                                        onExportImg()
                                    }
                                    showBuildMenu = false 
                                },
                                leadingIcon = { Icon(Icons.Rounded.Save, null) }
                            )
                            
                            // Flash to device is only available in root mode
                            if (isRootMode && canFlashOrRepack) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.flash_to_device)) },
                                    onClick = { 
                                        if (onRequireDiffConfirmation != null) {
                                            onRequireDiffConfirmation(DiffCommitAction.FLASH_DEVICE)
                                        } else {
                                            onFlashClick()
                                        }
                                        showBuildMenu = false 
                                    },
                                    leadingIcon = { Icon(Icons.Rounded.FlashOn, null) },
                                    colors = MenuDefaults.itemColors(textColor = MaterialTheme.colorScheme.primary)
                                )
                            }
                        }
                    }
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchAndToolsBar(
    query: String,
    matchCount: Int,
    currentMatchIndex: Int,
    onQueryChange: (String) -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onCopyAll: () -> Unit,
    onReformat: (() -> Unit)? = null,
    isWordWrapEnabled: Boolean = false,
    onToggleWordWrap: (() -> Unit)? = null,
    lintErrorCount: Int = 0,
    lintErrors: List<DtsError> = emptyList(),
    onLintErrorClick: (DtsError) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var showLintSheet by remember { mutableStateOf(false) }
    val lintSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val sortedLintErrors = remember(lintErrors) {
        lintErrors.sortedWith(
            compareBy<DtsError> { it.line }
                .thenBy { it.column }
                .thenBy { if (it.severity == Severity.ERROR) 0 else 1 }
        )
    }
    val errorCount = remember(sortedLintErrors) { sortedLintErrors.count { it.severity == Severity.ERROR } }
    val warningCount = remember(sortedLintErrors) { sortedLintErrors.count { it.severity == Severity.WARNING } }

    if (showLintSheet) {
        ModalBottomSheet(
            onDismissRequest = { showLintSheet = false },
            sheetState = lintSheetState,
            shape = androidx.compose.foundation.shape.RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp
        ) {
            LintIssuesBottomSheet(
                issues = sortedLintErrors,
                errorCount = errorCount,
                warningCount = warningCount,
                onIssueClick = { issue ->
                    showLintSheet = false
                    onLintErrorClick(issue)
                },
                onClose = { showLintSheet = false }
            )
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceVariant,
        tonalElevation = 1.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            // Pill Search Field (never clips text unlike fixed-height OutlinedTextField)
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (query.isEmpty()) {
                            Text(
                                text = stringResource(android.R.string.search_go),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = onQueryChange,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (query.isNotEmpty()) {
                        if (matchCount > 0) {
                            Text(
                                text = stringResource(R.string.search_result_slash_format, currentMatchIndex + 1, matchCount),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1
                            )
                        }
                        IconButton(onClick = { onQueryChange("") }, modifier = Modifier.size(24.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // Navigation
            IconButton(onClick = onPrev, enabled = matchCount > 0, modifier = Modifier.size(36.dp)) {
                Icon(imageVector = Icons.Rounded.KeyboardArrowUp, contentDescription = stringResource(R.string.search_previous), modifier = Modifier.size(20.dp))
            }
            IconButton(onClick = onNext, enabled = matchCount > 0, modifier = Modifier.size(36.dp)) {
                Icon(imageVector = Icons.Rounded.KeyboardArrowDown, contentDescription = stringResource(R.string.search_next), modifier = Modifier.size(20.dp))
            }

            // Copy All
            IconButton(onClick = onCopyAll, modifier = Modifier.size(36.dp)) {
                Icon(imageVector = Icons.Rounded.ContentCopy, contentDescription = stringResource(R.string.copy_all), modifier = Modifier.size(20.dp))
            }

            // Word Wrap Toggle
            if (onToggleWordWrap != null) {
                IconButton(onClick = onToggleWordWrap, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = if (isWordWrapEnabled) Icons.AutoMirrored.Rounded.WrapText else Icons.AutoMirrored.Rounded.FormatAlignLeft,
                        contentDescription = if (isWordWrapEnabled) "Disable word wrap" else "Enable word wrap",
                        tint = if (isWordWrapEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Reformat Code
            if (onReformat != null) {
                IconButton(onClick = onReformat, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Build,
                        contentDescription = stringResource(R.string.reformat_code),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Lint diagnostics quick navigator (right of wrench/reformat icon)
            if (lintErrorCount > 0) {
                BadgedBox(
                    badge = {
                        Badge(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        ) {
                            Text(
                                text = lintErrorCount.toString(),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                ) {
                    IconButton(onClick = { showLintSheet = true }, modifier = Modifier.size(36.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = stringResource(R.string.lint_issues),
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LintIssuesBottomSheet(
    issues: List<DtsError>,
    errorCount: Int,
    warningCount: Int,
    onIssueClick: (DtsError) -> Unit,
    onClose: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
            .padding(bottom = 16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                modifier = Modifier.size(40.dp),
                shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.errorContainer
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.lint_issues),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.error_warning_count_format, errorCount, warningCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = stringResource(R.string.tap_issue_to_jump_to_source),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Surface(
                shape = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.secondaryContainer
            ) {
                Text(
                    text = issues.size.toString(),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 460.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(issues, key = { idx, issue -> "${issue.line}:${issue.column}:$idx" }) { _, issue ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onIssueClick(issue) },
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 0.dp,
                    shadowElevation = 0.dp
                ) {
                    ListItem(
                        headlineContent = {
                            Text(
                                text = issue.message,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        },
                        supportingContent = {
                            Text(
                                text = stringResource(R.string.line_column_format, issue.line + 1, issue.column + 1),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        leadingContent = {
                            Icon(
                                imageVector = if (issue.severity == Severity.ERROR) {
                                    Icons.Rounded.ErrorOutline
                                } else {
                                    Icons.Rounded.Warning
                                },
                                contentDescription = null,
                                tint = if (issue.severity == Severity.ERROR) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.tertiary
                                }
                            )
                        },
                        trailingContent = {
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.outline
                            )
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                }
            }
        }

        Spacer(Modifier.height(4.dp))
        OutlinedButton(
            onClick = onClose,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)
        ) {
            Text(stringResource(R.string.close))
        }
    }
}
