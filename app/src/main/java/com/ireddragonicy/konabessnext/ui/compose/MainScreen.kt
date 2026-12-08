package com.ireddragonicy.konabessnext.ui.compose

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.ireddragonicy.konabessnext.viewmodel.*
import com.ireddragonicy.konabessnext.viewmodel.gpu.GpuFrequencyViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MainScreen(
    deviceViewModel: DeviceViewModel,
    gpuFrequencyViewModel: GpuFrequencyViewModel,
    sharedViewModel: SharedDtsViewModel,
    settingsViewModel: SettingsViewModel,
    importExportViewModel: ImportExportViewModel,
    snackbarHostState: SnackbarHostState,
    onStartRepack: () -> Unit,
    onLanguageChange: (String) -> Unit,
    onNavigateToExportHistory: () -> Unit
) {
    val pagerState = rememberPagerState(pageCount = { 4 })
    val scope = rememberCoroutineScope()
    var isTextSelectionActive by remember { mutableStateOf(false) }
    var isStabilityRunning by remember { mutableStateOf(false) }
    var warmUpPages by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(450)
        warmUpPages = true
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            MainNavigationBar(
                selectedItem = pagerState.currentPage,
                onItemSelected = { index ->
                    scope.launch {
                        pagerState.animateScrollToPage(
                            index,
                            animationSpec = androidx.compose.animation.core.spring(
                                dampingRatio = androidx.compose.animation.core.Spring.DampingRatioNoBouncy,
                                stiffness = androidx.compose.animation.core.Spring.StiffnessMedium
                            )
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = if (warmUpPages || isStabilityRunning) 3 else 0,
            userScrollEnabled = !isTextSelectionActive,
            modifier = Modifier.padding(bottom = innerPadding.calculateBottomPadding())
        ) { page ->
            when (page) {
                0 -> HomeScreen(
                    deviceViewModel = deviceViewModel,
                    gpuFrequencyViewModel = gpuFrequencyViewModel,
                    sharedViewModel = sharedViewModel,
                    onStartRepack = onStartRepack,
                    onSelectionDragStateChanged = { isTextSelectionActive = it }
                )
                1 -> com.ireddragonicy.konabessnext.ui.compose.gpu.GpuStabilityScreen(
                    onRunningChanged = { isStabilityRunning = it }
                )
                2 -> ImportExportScreenWrapper(
                    deviceViewModel = deviceViewModel,
                    importExportViewModel = importExportViewModel,
                    snackbarHostState = snackbarHostState,
                    onNavigateToExportHistory = onNavigateToExportHistory
                )
                3 -> SettingsScreenWrapper(
                    settingsViewModel = settingsViewModel,
                    onLanguageChange = onLanguageChange
                )
            }
        }
    }
}
