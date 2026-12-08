package com.ireddragonicy.konabessnext.ui.compose

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.ireddragonicy.konabessnext.viewmodel.DeviceViewModel
import com.ireddragonicy.konabessnext.viewmodel.DtsFileInfo
import com.ireddragonicy.konabessnext.viewmodel.ImportExportViewModel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ImportExportScreenWrapper(
    deviceViewModel: DeviceViewModel,
    importExportViewModel: ImportExportViewModel,
    snackbarHostState: SnackbarHostState,
    onNavigateToExportHistory: () -> Unit
) {
    val isPrepared by deviceViewModel.isPrepared.collectAsState()
    val context = LocalContext.current
    val importPreview by importExportViewModel.importPreview.collectAsState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        importExportViewModel.messageEvent.collect { message ->
            snackbarHostState.showSnackbar(
                message = message,
                duration = SnackbarDuration.Short
            )
        }
    }

    LaunchedEffect(Unit) {
        importExportViewModel.errorEvent.collect { message ->
            snackbarHostState.showSnackbar(
                message = message,
                duration = SnackbarDuration.Long
            )
        }
    }

    // Import Config
    val importConfigLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { importExportViewModel.importConfigFromUri(context, it) }
    }

    // ── New: Export single DTS file via CreateDocument ──
    var pendingDtsExport by remember { mutableStateOf<DtsFileInfo?>(null) }
    
    val exportSingleDtsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        uri?.let { selectedUri ->
            pendingDtsExport?.let { dtsInfo ->
                importExportViewModel.exportDtsFileToUri(context, selectedUri, dtsInfo)
                pendingDtsExport = null
            }
        }
    }

    // ── New: Export all DTS files to a folder ──
    val exportAllDtsFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        uri?.let { importExportViewModel.exportAllDtsFilesToFolder(context, it) }
    }

    // ── New: Export all DTS files as a single ZIP ──
    val exportAllDtsZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        uri?.let { importExportViewModel.exportAllDtsAsZipToUri(context, it) }
    }

    // Backup Boot Image
    val backupBootLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        uri?.let { importExportViewModel.backupBootToUri(context, it) }
    }

    // Batch DTB to DTS
    val batchDtbLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            importExportViewModel.batchConvertDtbToDts(context, uris)
        }
    }

    // State for Export Description
    var pendingExportDesc by remember { mutableStateOf("Exported Config") }
    
    val exportConfigLauncherWithDesc = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        uri?.let { importExportViewModel.exportConfigToUri(context, it, pendingExportDesc) }
    }
    
    // Helper for fallback logic
    fun launchExportConfig(desc: String) {
        pendingExportDesc = desc
        scope.launch {
            if (!importExportViewModel.tryExportConfigToDefault(context, desc)) {
                exportConfigLauncherWithDesc.launch("konabess_config.txt")
            }
        }
    }

    fun launchExportSingleDts(dtsInfo: DtsFileInfo) {
        scope.launch {
            if (!importExportViewModel.tryExportDtsToDefault(context, dtsInfo)) {
                pendingDtsExport = dtsInfo
                val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val safeName = "konabess_dts_dtb${dtsInfo.index}_$timestamp.dts"
                exportSingleDtsLauncher.launch(safeName)
            }
        }
    }
    
    fun launchExportZip() {
        scope.launch {
            if (!importExportViewModel.tryExportAllDtsZipToDefault(context)) {
                val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                exportAllDtsZipLauncher.launch("konabess_dts_$timestamp.zip")
            }
        }
    }
    
    fun launchBackupBoot() {
        scope.launch {
            if (!importExportViewModel.tryBackupBootToDefault(context)) {
                backupBootLauncher.launch("boot_modified.img")
            }
        }
    }

    // ── Retrieve DTS files list & device info for the export sheet ──
    val dtsFiles by produceState<List<DtsFileInfo>>(initialValue = emptyList(), key1 = isPrepared) {
        value = if (isPrepared) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                importExportViewModel.getAllDtsFiles()
            }
        } else {
            emptyList()
        }
    }
    val deviceModel = remember { deviceViewModel.getDeviceModel() }
    val deviceBrand = remember { deviceViewModel.getDeviceBrand() }

    val lastExportedResult by importExportViewModel.lastExportedContent.collectAsState(initial = null)

    ImportExportScreen(
        isPrepared = isPrepared,
        onExportHistory = onNavigateToExportHistory, 
        onImportFromFile = { importConfigLauncher.launch(arrayOf("*/*")) },
        onExportToFile = { desc: String -> launchExportConfig(desc) },
        onImportFromClipboard = { content: String -> importExportViewModel.importConfig(content) }, 
        onExportToClipboard = { desc: String -> 
             val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
             val content = importExportViewModel.exportConfig(desc)
             if (content != null) {
                 val clip = android.content.ClipData.newPlainText("KonaBess Config", content)
                 clipboard.setPrimaryClip(clip)
                 importExportViewModel.addToHistory("Clipboard", desc, "clipboard://text")
                 importExportViewModel.notifyExportResult(content)
                 scope.launch {
                    snackbarHostState.showSnackbar("Copied to clipboard")
                 }
             }
        },
        onExportSingleDts = { dtsInfo: DtsFileInfo -> launchExportSingleDts(dtsInfo) },
        onExportAllDts = {
            exportAllDtsFolderLauncher.launch(null)
        },
        onExportAllDtsAsZip = { launchExportZip() },
        dtsFiles = dtsFiles,
        deviceModel = deviceModel,
        deviceBrand = deviceBrand,
        onBackupBootImage = { launchBackupBoot() },
        onBatchDtbToDts = { batchDtbLauncher.launch(arrayOf("*/*")) },
        onDismissResult = { importExportViewModel.clearExportResult() },
        onOpenFile = { path: String -> 
            val file = java.io.File(path)
            if (file.exists()) {
                try {
                    val uri = androidx.core.content.FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        file
                    )
                    val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, "text/plain")
                        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(android.content.Intent.createChooser(intent, "Open with"))
                } catch (_: Exception) {
                }
            }
        },
        lastExportedResult = lastExportedResult,
        importPreview = importPreview,
        onConfirmImport = { importExportViewModel.confirmImport() },
        onCancelImport = { importExportViewModel.cancelImport() }
    )
}
