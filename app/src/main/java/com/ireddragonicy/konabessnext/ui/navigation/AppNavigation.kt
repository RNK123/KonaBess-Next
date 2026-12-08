package com.ireddragonicy.konabessnext.ui.navigation

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.ireddragonicy.konabessnext.viewmodel.*
import com.ireddragonicy.konabessnext.viewmodel.gpu.GpuFrequencyViewModel

object AppDestinations {
    const val MAIN = "main"
    const val EXPORT_HISTORY = "export_history"
}

@Composable
fun AppNavGraph(
    navController: NavHostController,
    deviceViewModel: DeviceViewModel,
    gpuFrequencyViewModel: GpuFrequencyViewModel,
    sharedViewModel: SharedDtsViewModel,
    settingsViewModel: SettingsViewModel,
    importExportViewModel: ImportExportViewModel,
    snackbarHostState: SnackbarHostState,
    onStartRepack: () -> Unit,
    onLanguageChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    NavHost(
        navController = navController,
        startDestination = AppDestinations.MAIN,
        modifier = modifier
    ) {
        composable(AppDestinations.MAIN) {
            com.ireddragonicy.konabessnext.ui.compose.MainScreen(
                deviceViewModel = deviceViewModel,
                gpuFrequencyViewModel = gpuFrequencyViewModel,
                sharedViewModel = sharedViewModel,
                settingsViewModel = settingsViewModel,
                importExportViewModel = importExportViewModel,
                snackbarHostState = snackbarHostState,
                onStartRepack = onStartRepack,
                onLanguageChange = onLanguageChange,
                onNavigateToExportHistory = {
                    navController.navigate(AppDestinations.EXPORT_HISTORY)
                }
            )
        }
        
        composable(AppDestinations.EXPORT_HISTORY) {
            com.ireddragonicy.konabessnext.ui.compose.ExportHistoryScreen(
                viewModel = importExportViewModel,
                onBack = { navController.popBackStack() }
            )
        }
    }
}
