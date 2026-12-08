package com.ireddragonicy.konabessnext.repository

import com.ireddragonicy.konabessnext.core.interfaces.AssetDataSource
import com.ireddragonicy.konabessnext.core.interfaces.FileDataSource
import com.ireddragonicy.konabessnext.core.interfaces.SystemPropertySource
import com.ireddragonicy.konabessnext.core.model.AppError
import com.ireddragonicy.konabessnext.core.model.DomainResult
import com.ireddragonicy.konabessnext.core.processor.BootImageProcessor
import com.ireddragonicy.konabessnext.model.ChipDefinition
import com.ireddragonicy.konabessnext.model.Dtb
import com.ireddragonicy.konabessnext.model.DtbType
import com.ireddragonicy.konabessnext.model.TargetPartition
import com.ireddragonicy.konabessnext.model.LevelPresets
import com.ireddragonicy.konabessnext.core.scanner.DtsScanner
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.BufferedReader
import java.io.FileReader
import java.io.OutputStream
import java.util.regex.Pattern
import javax.inject.Inject
import javax.inject.Singleton
import android.content.SharedPreferences
import android.util.Log
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Singleton
open class DeviceRepository @Inject constructor(
    private val fileDataSource: FileDataSource,
    private val systemPropertySource: SystemPropertySource,
    private val assetDataSource: AssetDataSource,
    private val shellRepository: ShellRepository,
    private val bootImageProcessor: BootImageProcessor,
    private val prefs: SharedPreferences,
    private val chipRepository: ChipRepository,
    private val userMessageManager: com.ireddragonicy.konabessnext.utils.UserMessageManager
) : DeviceRepositoryInterface {

    companion object {
        private const val TAG = "KonaBessDet"
        private val REQUIRED_BINARIES = arrayOf("dtc", "magiskboot")
        
        private val MODEL_PROPERTY = Pattern.compile("model\\s*=\\s*\"([^\"]+)\"")
        private val COMPATIBLE_PROPERTY = Pattern.compile("compatible\\s*=\\s*([^;]+);")
        private val COMPAT_QUOTED_PATTERN = Pattern.compile("\"([^\"]+)\"")
        private val MSM_ID_REGEX = Regex("""qcom,msm-id\s*=\s*<([^>]+)>;""")
        private val GPU_FREQ_REGEX = Regex("""qcom,gpu-freq\s*=\s*<([^>]+)>;""")
        private val WHITESPACE_REGEX = Regex("\\s+")

        private const val KEY_LAST_DTB_ID = "last_dtb_id"
        private const val KEY_LAST_CHIP_TYPE = "last_chip_type"
        private const val KEY_LAST_PARTITION = "last_partition"
        private const val DTB_SCAN_CACHE_FILE = ".dtb_scan_cache.json"
        private val CACHE_JSON = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    }

    @Serializable
    private data class CachedDtbEntry(
        val id: Int,
        val def: ChipDefinition
    )

    @Serializable
    private data class CachedDtbScan(
        val partitionSha: String,
        val bootDtbIdx: Int? = null,
        val activeDtbId: Int = -1,
        val runtimeGpuModel: String? = null,
        val dtbs: List<CachedDtbEntry> = emptyList()
    )

    private val filesDir: String = fileDataSource.getFilesDir().absolutePath
    private val nativeLibDir: String = fileDataSource.getNativeLibDir().absolutePath
    private val savedDtsDir: File = File(filesDir, "saved_dts").also { it.mkdirs() }
    private val partitionRootDir: File = File(filesDir, "partitions").also { it.mkdirs() }
    
    private var _dtsPath: String? = null
    override val dtsPath: String?
        get() = _dtsPath

    private var _availablePartitions: MutableList<TargetPartition> = mutableListOf(TargetPartition.VENDOR_BOOT)
    override val availablePartitions: List<TargetPartition>
        get() = _availablePartitions.toList()

    private val _selectedPartitionFlow = kotlinx.coroutines.flow.MutableStateFlow(TargetPartition.VENDOR_BOOT)
    override val selectedPartitionFlow: kotlinx.coroutines.flow.StateFlow<TargetPartition> = _selectedPartitionFlow.asStateFlow()

    override val selectedPartition: TargetPartition
        get() = _selectedPartitionFlow.value

    private val dtbsByPartition: MutableMap<TargetPartition, MutableList<Dtb>> = HashMap()
    private val activeDtbIdByPartition: MutableMap<TargetPartition, Int> = HashMap()
    private val importCounterByPartition: MutableMap<TargetPartition, Int> = HashMap()
    private val dtbNumByPartition: MutableMap<TargetPartition, Int> = HashMap()
    private val dtbTypeByPartition: MutableMap<TargetPartition, DtbType?> = HashMap()
    private val importedDtsPathsByPartition: MutableMap<TargetPartition, HashMap<Int, String>> = HashMap()
    private val cachedUnpackValidPartitions: MutableSet<TargetPartition> = HashSet()
    private val pendingPartitionSha: MutableMap<TargetPartition, String> = HashMap()
    @Volatile
    private var cachedRuntimeGpuModel: String? = null

    var bootName: String? = null
        private set
    var dtbs: MutableList<Dtb>
        get() = dtbsByPartition.getOrPut(selectedPartition) { ArrayList() }
        private set(value) {
            dtbsByPartition[selectedPartition] = value
        }
    var prepared: Boolean = false
        private set
    var currentDtb: Dtb? = null
        private set
    
    var activeDtbId: Int
        get() = activeDtbIdByPartition[selectedPartition] ?: -1
        private set(value) {
            activeDtbIdByPartition[selectedPartition] = value
        }

    override fun getActiveDtbId(partition: TargetPartition): Int = activeDtbIdByPartition[partition] ?: -1

    val isRootMode: Boolean
        get() = shellRepository.isRootMode

    private fun partitionDir(partition: TargetPartition): File {
        return File(partitionRootDir, partition.storageKey).also { it.mkdirs() }
    }

    private fun importedPathMap(partition: TargetPartition = selectedPartition): HashMap<Int, String> {
        return importedDtsPathsByPartition.getOrPut(partition) { HashMap() }
    }

    private fun nextImportedVirtualId(partition: TargetPartition = selectedPartition): Int {
        val next = (importCounterByPartition[partition] ?: 0) + 1
        importCounterByPartition[partition] = next
        return -next
    }

    private fun setSelectedPartitionInternal(partition: TargetPartition) {
        _selectedPartitionFlow.value = partition
        bootName = partition.partitionName
        if (!_availablePartitions.contains(partition)) {
            _availablePartitions.add(partition)
        }
        _availablePartitions = _availablePartitions
            .distinct()
            .sortedBy { target -> TargetPartition.entries.indexOf(target) }
            .toMutableList()
    }

    override fun setSelectedPartition(partition: TargetPartition) {
        setSelectedPartitionInternal(partition)
    }

    override fun getDtbs(partition: TargetPartition): List<Dtb> = dtbsByPartition[partition]?.toList() ?: emptyList()

    fun getDtbCount(partition: TargetPartition = selectedPartition): Int {
        val dtsFiles = partitionDir(partition).listFiles { _, name -> name.endsWith(".dts") }
        val count = dtsFiles?.size ?: 0
        dtbNumByPartition[partition] = count
        return count
    }

    fun setCustomChip(def: ChipDefinition, dtbIndex: Int) {
        val dtsFile = importedPathMap()[dtbIndex]?.let { File(it) } ?: File(partitionDir(selectedPartition), "$dtbIndex.dts")
        if (dtsFile.exists()) {
            _dtsPath = dtsFile.absolutePath
            chipRepository.setCurrentChip(def)
            currentDtb = Dtb(dtbIndex, def, selectedPartition)
            prepared = true
            saveLastChipset(dtbIndex, def.id)
            saveCustomDefinition(def)
        }
    }

    private fun saveCustomDefinition(def: ChipDefinition) {
        prefs.edit()
             .putString("custom_def_id", def.id)
             .putString("custom_def_name", def.name)
             .putString("custom_def_strategy", def.strategyType)
             .putString("custom_def_pattern", def.voltTablePattern)
             .putInt("custom_def_max_levels", def.maxTableLevels)
             .putInt("custom_def_level_count", def.levelCount)
             .putBoolean("custom_def_ignore_volt", def.ignoreVoltTable)
             .putString("custom_def_level_preset", def.levelPreset)
             .putString("custom_def_models", def.models.joinToString("|"))
             .apply()
    }

    fun tryLoadCustomDefinition(id: String): ChipDefinition? {
        if (!id.startsWith("custom")) return null
        val name = prefs.getString("custom_def_name", "Custom Detected Device") ?: "Custom Detected Device"
        val strategy = prefs.getString("custom_def_strategy", "MULTI_BIN") ?: "MULTI_BIN"
        val pattern = prefs.getString("custom_def_pattern", null)
        val maxLevels = prefs.getInt("custom_def_max_levels", 15)
        val levelCount = prefs.getInt("custom_def_level_count", 480)
        val ignoreVolt = prefs.getBoolean("custom_def_ignore_volt", false)
        val savedPreset = prefs.getString("custom_def_level_preset", null)
        val savedModels = prefs.getString("custom_def_models", null)
            ?.split("|")?.map { it.trim() }?.filter { it.isNotEmpty() }
            ?: listOf("Custom")
        
        return ChipDefinition(
            id = id,
            name = name,
            maxTableLevels = maxLevels,
            ignoreVoltTable = ignoreVolt,
            minLevelOffset = 1,
            voltTablePattern = pattern,
            strategyType = strategy,
            levelCount = levelCount,
            levelPreset = savedPreset ?: LevelPresets.inferPreset(name, levelCount),
            binDescriptions = null,
            needsCaTargetOffset = false,
            models = savedModels
        )
    }

    suspend fun importExternalDts(inputStream: InputStream, filename: String): DomainResult<Dtb> = withContext(Dispatchers.IO) {
        try {
            setSelectedPartitionInternal(selectedPartition)
            val timestamp = System.currentTimeMillis()
            val sanitizedName = filename.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                .removeSuffix(".dts").removeSuffix(".dtb").removeSuffix(".txt")
            savedDtsDir.mkdirs()
            val rawFile = File(savedDtsDir, "raw_temp_$timestamp")
            FileOutputStream(rawFile).use { output -> inputStream.copyTo(output) }

            if (!rawFile.exists() || rawFile.length() == 0L) {
                rawFile.delete()
                return@withContext DomainResult.Failure(
                    AppError.IoError("Failed to read file - 0 bytes received. Check file permissions.")
                )
            }

            val dtsFile = File(savedDtsDir, "${sanitizedName}_$timestamp.dts")
            val importedFile = if (isDtbBinary(rawFile)) {
                val dtcPath = getBinaryPath("dtc")
                val command = "\"$dtcPath\" -I dtb -O dts \"${rawFile.absolutePath}\" -o \"${dtsFile.absolutePath}\""
                val convertResult = shellRepository.execAndCheck(command)
                rawFile.delete()
                if (!convertResult) {
                    return@withContext DomainResult.Failure(
                        AppError.ShellError("Failed to convert imported DTB to DTS. Check shell tooling.", command)
                    )
                }
                if (!dtsFile.exists() || dtsFile.length() == 0L) {
                    return@withContext DomainResult.Failure(
                        AppError.ParsingError("DTB conversion produced an empty DTS output.")
                    )
                }
                dtsFile
            } else {
                if (!rawFile.renameTo(dtsFile)) {
                    return@withContext DomainResult.Failure(
                        AppError.IoError("Failed to stage imported DTS file for parsing.")
                    )
                }
                dtsFile
            }

            val virtualId = nextImportedVirtualId(selectedPartition)
            val content = importedFile.readText()
            val scanResult = DtsScanner.scanContent(content, virtualId)
            val def = if (scanResult.isValid) {
                DtsScanner.toChipDefinition(scanResult)
            } else {
                createGenericPlaceholder(virtualId, content, scanResult.detectedModel ?: "Imported (Unknown)")
            }

            val dtb = Dtb(virtualId, def, selectedPartition)
            dtbs.add(dtb)
            _dtsPath = importedFile.absolutePath
            importedPathMap()[virtualId] = importedFile.absolutePath
            chipRepository.setCurrentChip(def)
            currentDtb = dtb
            prepared = (def.strategyType.isNotEmpty())
            saveLastChipset(virtualId, def.id)

            DomainResult.Success(dtb)
        } catch (e: IOException) {
            DomainResult.Failure(AppError.IoError(e.message ?: "Failed to import external DTS file.", e))
        } catch (e: Exception) {
            DomainResult.Failure(AppError.UnknownError(e.message ?: "Import failed", e))
        }
    }

    suspend fun loadSavedDts(): List<Dtb> = withContext(Dispatchers.IO) {
        savedDtsDir.mkdirs()
        val savedFiles = savedDtsDir.listFiles { _, name -> name.endsWith(".dts") }
            ?.sortedBy { it.lastModified() } ?: return@withContext emptyList()

        val loaded = mutableListOf<Dtb>()
        for (file in savedFiles) {
            val virtualId = nextImportedVirtualId(selectedPartition)
            val content = file.readText()
            val scanResult = DtsScanner.scanContent(content, virtualId)
            val def = if (scanResult.isValid) {
                DtsScanner.toChipDefinition(scanResult)
            } else {
                createGenericPlaceholder(virtualId, content, scanResult.detectedModel ?: file.nameWithoutExtension)
            }
            val dtb = Dtb(virtualId, def, selectedPartition)
            dtbs.add(dtb)
            importedPathMap()[virtualId] = file.absolutePath
            loaded.add(dtb)
        }
        loaded
    }

    fun deleteSavedDts(virtualId: Int): Boolean {
        val path = importedPathMap()[virtualId] ?: return false
        val file = File(path)
        val deleted = if (file.exists()) file.delete() else true
        if (deleted) {
            importedPathMap().remove(virtualId)
            dtbs.removeAll { it.id == virtualId }
            if (currentDtb?.id == virtualId) {
                currentDtb = null
                _dtsPath = null
                prepared = false
            }
        }
        return deleted
    }

    private fun isDtbBinary(file: File): Boolean {
        if (!file.exists() || file.length() < 4) return false
        return try {
            file.inputStream().use { stream ->
                val magic = ByteArray(4)
                stream.read(magic)
                magic[0] == 0xD0.toByte() && magic[1] == 0x0D.toByte() &&
                    magic[2] == 0xFE.toByte() && magic[3] == 0xED.toByte()
            }
        } catch (e: Exception) {
            false
        }
    }

    fun getDtsFile(index: Int): File {
        importedPathMap()[index]?.let { return File(it) }
        return File(partitionDir(selectedPartition), "$index.dts")
    }

    suspend fun cleanEnv() = withContext(Dispatchers.IO) {
        resetState()
        if (isRootMode) {
            shellRepository.execAndCheck(
                "rm -f $filesDir/*.dtb",
                "rm -f $filesDir/*.dts",
                "rm -f $filesDir/boot.img",
                "rm -f $filesDir/boot_new.img",
                "rm -f $filesDir/dtbo.img",
                "rm -f $filesDir/dtbo_new.img",
                "rm -f $filesDir/kernel_dtb",
                "rm -f $filesDir/dtb",
                "rm -rf ${partitionRootDir.absolutePath}/*"
            )
        } else {
            cleanWorkingFiles()
        }
    }

    private fun cleanWorkingFiles() {
        val dir = File(filesDir)
        listOf("boot.img", "boot_new.img", "dtbo.img", "dtbo_new.img", "kernel_dtb", "dtb").forEach { name ->
            val f = File(dir, name)
            if (f.exists()) f.delete()
        }
        dir.listFiles()?.forEach { file ->
            val name = file.name
            if (name.endsWith(".dtb") || name.endsWith(".dts") ||
                name.startsWith("imported_raw_") || name.startsWith("imported_")) {
                file.delete()
            }
        }
        partitionRootDir.listFiles()?.forEach { partitionDir ->
            partitionDir.listFiles()?.forEach { it.delete() }
        }
    }

    private fun resetState() {
        prepared = false
        _dtsPath = null
        dtbsByPartition.clear()
        _availablePartitions.clear()
        _availablePartitions.add(TargetPartition.VENDOR_BOOT)
        _selectedPartitionFlow.value = TargetPartition.VENDOR_BOOT
        bootName = null
        currentDtb = null
        activeDtbIdByPartition.clear()
        importCounterByPartition.clear()
        importedDtsPathsByPartition.clear()
        dtbNumByPartition.clear()
        dtbTypeByPartition.clear()
        cachedUnpackValidPartitions.clear()
        pendingPartitionSha.clear()
        cachedRuntimeGpuModel = null
    }

    fun getBinaryPath(name: String): String {
        val nativeLibFile = File(nativeLibDir, "lib${name}.so")
        if (nativeLibFile.exists() && nativeLibFile.canExecute()) {
            return nativeLibFile.absolutePath
        }
        return File(filesDir, name).absolutePath
    }

    suspend fun setupEnv(): DomainResult<Unit> = withContext(Dispatchers.IO) {
        try {
            val nativeLibAvailable = REQUIRED_BINARIES.all { binary ->
                File(nativeLibDir, "lib${binary}.so").exists()
            }

            if (!nativeLibAvailable) {
                Log.d(TAG, "setupEnv: extracting binaries from assets")
                for (binary in REQUIRED_BINARIES) {
                    val file = File(filesDir, binary)
                    if (file.exists()) file.delete()
                    exportResource(binary, file.absolutePath)
                    file.setExecutable(true, false)
                    file.setReadable(true, false)
                }
                if (isRootMode) {
                    val command = "chmod -R 755 $filesDir"
                    if (!shellRepository.execAndCheck(command)) {
                        return@withContext DomainResult.Failure(
                            AppError.ShellError("Failed to set executable permissions for environment setup.", command)
                        )
                    }
                }
            }
            DomainResult.Success(Unit)
        } catch (e: Exception) {
            DomainResult.Failure(AppError.UnknownError(e.message ?: "Environment setup failed.", e))
        }
    }

    private fun exportResource(src: String, outPath: String) {
        try {
            assetDataSource.open(src).use { input ->
                FileOutputStream(File(outPath)).use { output ->
                    input.copyTo(output)
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    suspend fun reboot() {
        shellRepository.execAndCheck("svc power reboot")
    }

    fun getCurrent(name: String): String {
        return when (name.lowercase()) {
            "brand" -> systemPropertySource.get("ro.product.brand", "")
            "model" -> systemPropertySource.get("ro.product.model", "")
            "device" -> systemPropertySource.get("ro.product.device", "")
            "slot" -> systemPropertySource.get("ro.boot.slot_suffix", "")
            else -> ""
        }
    }

    private fun getInactiveSlotSuffixOrNull(): String? {
        return when (getCurrent("slot").trim()) {
            "_a", "a" -> "_b"
            "_b", "b" -> "_a"
            else -> null
        }
    }
    
    private fun sanitizeString(input: String): String {
        return input.replace("\u0000", "").replace("\"", "").replace("\n", "").trim()
    }

    private suspend fun getRunningDeviceTreeModel(): String {
        val output = shellRepository.execForOutput("cat /proc/device-tree/model")
        return sanitizeString(output.joinToString(" "))
    }

    private suspend fun getRunningCompatibleStrings(): List<String> {
        val output = shellRepository.execForOutput("cat /proc/device-tree/compatible | tr '\\0' '\\n'")
        return output.map { sanitizeString(it) }.filter { it.isNotEmpty() }
    }

    override suspend fun getRuntimeGpuModel(): String? = withContext(Dispatchers.IO) {
        if (!isRootMode) return@withContext null
        cachedRuntimeGpuModel?.let { return@withContext it }
        val resolved = runCatching {
            shellRepository.execForOutput("cat /sys/class/kgsl/kgsl-3d0/gpu_model 2>/dev/null")
                .firstOrNull()?.let { sanitizeString(it) }?.takeIf { it.isNotEmpty() }
        }.getOrNull()
        if (!resolved.isNullOrBlank()) {
            cachedRuntimeGpuModel = resolved
        }
        resolved
    }

    private suspend fun getBootDtbIndex(partition: TargetPartition): Int? {
        val propKey = if (partition == TargetPartition.DTBO) "ro.boot.dtbo_idx" else "ro.boot.dtb_idx"
        systemPropertySource.get(propKey, "").trim().toIntOrNull()?.let { return it }

        val bootKey = if (partition == TargetPartition.DTBO) "androidboot.dtbo_idx" else "androidboot.dtb_idx"
        val pattern = Regex("""\b${Regex.escape(bootKey)}\s*=\s*"?(\d+)"?""")
        for (cmd in listOf("cat /proc/bootconfig 2>/dev/null", "cat /proc/cmdline 2>/dev/null")) {
            val out = runCatching { shellRepository.execForOutput(cmd) }.getOrNull().orEmpty().joinToString(" ")
            val match = pattern.find(out)
            match?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }
        }
        return null
    }

    private suspend fun getRunningSocId(): Long? {
        val raw = runCatching {
            shellRepository.execForOutput("cat /sys/devices/soc0/soc_id 2>/dev/null").firstOrNull()
        }.getOrNull()?.trim() ?: return null
        return raw.toLongOrNull()
    }

    private suspend fun getRunningGpuCompatibles(): List<String> {
        val out = runCatching {
            shellRepository.execForOutput("cat /sys/firmware/devicetree/base/soc/qcom,kgsl-3d0*/compatible 2>/dev/null | tr '\\0' '\\n'")
        }.getOrNull().orEmpty()
        return out.map { sanitizeString(it) }.filter { it.isNotEmpty() && it != "qcom,kgsl-3d0" }
    }

    private fun extractMsmIds(dtsContent: String): Set<Long> {
        val match = MSM_ID_REGEX.find(dtsContent) ?: return emptySet()
        val tokens = match.groupValues[1].trim().split(WHITESPACE_REGEX).filter { it.isNotEmpty() }
        val ids = mutableSetOf<Long>()
        for (i in tokens.indices step 2) {
            val raw = tokens[i]
            val parsed = if (raw.startsWith("0x", ignoreCase = true)) {
                raw.substring(2).toLongOrNull(16)
            } else {
                raw.toLongOrNull()
            } ?: continue
            ids.add(parsed)
            ids.add(parsed and 0xFFFFL)
        }
        return ids
    }

    private fun extractDtsGpuFrequenciesHz(dtsContent: String): Set<Long> {
        val matches = GPU_FREQ_REGEX.findAll(dtsContent)
        val freqs = mutableSetOf<Long>()
        for (m in matches) {
            val token = m.groupValues[1].trim().split(WHITESPACE_REGEX).firstOrNull() ?: continue
            val parsed = if (token.startsWith("0x", ignoreCase = true)) {
                token.substring(2).toLongOrNull(16)
            } else {
                token.toLongOrNull()
            } ?: continue
            if (parsed > 0L) freqs.add(parsed)
        }
        return freqs
    }

    override suspend fun getRunTimeGpuFrequencies(): DomainResult<List<Long>> = withContext(Dispatchers.IO) {
        for (candidate in RuntimeGpuFrequencyProbe.candidates) {
            val output = try {
                shellRepository.execForOutput(candidate.command)
            } catch (securityException: SecurityException) {
                continue
            } catch (_: Exception) {
                continue
            }

            val parsed = RuntimeGpuFrequencyProbe.parse(output, candidate)
            if (parsed.isNotEmpty()) {
                return@withContext DomainResult.Success(parsed)
            }
        }

        DomainResult.Failure(AppError.IoError("Could not determine runtime GPU frequencies."))
    }

    fun chooseTarget(dtb: Dtb) {
        setSelectedPartitionInternal(dtb.partition)
        val importedPath = importedPathMap(dtb.partition)[dtb.id]
        _dtsPath = importedPath ?: File(partitionDir(dtb.partition), "${dtb.id}.dts").absolutePath
        chipRepository.setCurrentChip(dtb.type)
        currentDtb = dtb
        prepared = (dtb.type.strategyType.isNotEmpty())
        saveLastChipset(dtb.id, dtb.type.id)
    }

    fun chooseFallbackTarget(index: Int) {
        val file = File(partitionDir(selectedPartition), "$index.dts")
        if (file.exists()) {
            _dtsPath = file.absolutePath
        }
    }

    suspend fun getBootImage(): DomainResult<Unit> = withContext(Dispatchers.IO) {
        if (!isRootMode || !shellRepository.isRootAvailable()) {
            return@withContext DomainResult.Failure(AppError.RootAccessError())
        }

        val candidates = listOf(TargetPartition.VENDOR_BOOT, TargetPartition.BOOT, TargetPartition.DTBO)
        val resolvedPaths = resolveExistingPartitionPaths(candidates)
        val detected = candidates.filter { it in resolvedPaths }

        if (detected.isEmpty()) {
            return@withContext DomainResult.Failure(
                AppError.ShellError("Failed to find any supported partition image on device.")
            )
        }

        val preferred = when {
            detected.contains(TargetPartition.VENDOR_BOOT) -> TargetPartition.VENDOR_BOOT
            detected.contains(TargetPartition.BOOT) -> TargetPartition.BOOT
            else -> TargetPartition.DTBO
        }

        when (val pullResult = getBootImageByType(preferred, resolvedPaths[preferred])) {
            is DomainResult.Failure -> return@withContext pullResult
            is DomainResult.Success -> Unit
        }

        _availablePartitions.clear()
        _availablePartitions.addAll(detected)
        setSelectedPartitionInternal(preferred)
        DomainResult.Success(Unit)
    }

    private suspend fun resolveExistingPartitionPaths(partitions: List<TargetPartition>): Map<TargetPartition, String> {
        val script = buildString {
            for (partition in partitions) {
                val slotSuffix = if (partition.slotAware) getCurrent("slot") else ""
                val candidates = linkedSetOf(
                    "/dev/block/bootdevice/by-name/${partition.partitionName}$slotSuffix",
                    "/dev/block/by-name/${partition.partitionName}$slotSuffix",
                    "/dev/block/bootdevice/by-name/${partition.partitionName}",
                    "/dev/block/by-name/${partition.partitionName}"
                )
                append("for p in ")
                candidates.forEach { append("'").append(it).append("' ") }
                append("; do if [ -e \"\$p\" ]; then echo \"")
                append(partition.name)
                append("=\$p\"; break; fi; done; ")
            }
        }
        val output = shellRepository.execForOutput(script)
        val result = HashMap<TargetPartition, String>(partitions.size)
        for (line in output) {
            val eqIdx = line.indexOf('=')
            if (eqIdx <= 0) continue
            val key = line.substring(0, eqIdx).trim()
            val path = line.substring(eqIdx + 1).trim()
            val part = TargetPartition.entries.firstOrNull { it.name == key } ?: continue
            if (path.isNotEmpty()) {
                result[part] = path
            }
        }
        return result
    }

    suspend fun importBootImage(inputStream: InputStream, filename: String): DomainResult<Unit> = withContext(Dispatchers.IO) {
        val partition = when {
            filename.contains("dtbo", ignoreCase = true) -> TargetPartition.DTBO
            filename.contains("vendor", ignoreCase = true) -> TargetPartition.VENDOR_BOOT
            else -> TargetPartition.BOOT
        }
        importImageForPartition(partition, inputStream, filename)
    }

    suspend fun importDtboImage(inputStream: InputStream, filename: String): DomainResult<Unit> = withContext(Dispatchers.IO) {
        importImageForPartition(TargetPartition.DTBO, inputStream, filename)
    }

    private suspend fun importImageForPartition(
        partition: TargetPartition,
        inputStream: InputStream,
        filename: String
    ): DomainResult<Unit> = withContext(Dispatchers.IO) {
        try {
            val partitionWorkspace = partitionDir(partition)
            partitionWorkspace.listFiles()?.forEach { it.delete() }

            val bootImgFile = File(partitionWorkspace, partition.imageFileName)
            FileOutputStream(bootImgFile).use { output ->
                inputStream.copyTo(output)
            }
            if (!bootImgFile.exists() || bootImgFile.length() == 0L) {
                return@withContext DomainResult.Failure(
                    AppError.IoError("Failed to import ${partition.partitionName} image - 0 bytes received.")
                )
            }

            setSelectedPartitionInternal(partition)
            dtbsByPartition.remove(partition)
            activeDtbIdByPartition.remove(partition)
            dtbNumByPartition.remove(partition)
            dtbTypeByPartition.remove(partition)
            cachedUnpackValidPartitions.remove(partition)
            pendingPartitionSha.remove(partition)

            DomainResult.Success(Unit)
        } catch (e: Exception) {
            DomainResult.Failure(AppError.UnknownError(e.message ?: "Failed to import ${partition.partitionName} image.", e))
        }
    }

    suspend fun exportRepackedImage(outputStream: OutputStream) = withContext(Dispatchers.IO) {
        val repackedFile = File(partitionDir(selectedPartition), selectedPartition.outputFileName)
        if (!repackedFile.exists() || repackedFile.length() == 0L) {
            throw IOException("Repacked image not found. Run repack first.")
        }
        FileInputStream(repackedFile).use { input ->
            input.copyTo(outputStream)
        }
    }

    private suspend fun getBootImageByType(
        partitionType: TargetPartition,
        resolvedPathOverride: String? = null
    ): DomainResult<Unit> {
        val partitionWorkspace = partitionDir(partitionType)
        val imagePath = File(partitionWorkspace, partitionType.imageFileName).absolutePath
        val partitionPath = resolvedPathOverride ?: run {
            val slotSuffix = if (partitionType.slotAware) getCurrent("slot") else ""
            val candidates = linkedSetOf(
                "/dev/block/bootdevice/by-name/${partitionType.partitionName}$slotSuffix",
                "/dev/block/by-name/${partitionType.partitionName}$slotSuffix",
                "/dev/block/bootdevice/by-name/${partitionType.partitionName}",
                "/dev/block/by-name/${partitionType.partitionName}"
            )
            candidates.firstOrNull { candidate ->
                shellRepository.execAndCheck("[ -e '$candidate' ]")
            } ?: return DomainResult.Failure(
                AppError.ShellError(
                    "Failed to find ${partitionType.partitionName} block device.",
                    candidates.firstOrNull()
                )
            )
        }

        val liveSha = shellRepository.execForOutput("sha256sum '$partitionPath' 2>/dev/null")
            .firstOrNull()?.trim()?.split(WHITESPACE_REGEX)?.firstOrNull()?.takeIf { it.length == 64 }

        val shaFile = File(partitionWorkspace, ".partition_sha256")
        val dtbTypeFile = File(partitionWorkspace, ".dtb_type")
        val hasCachedUnpack = liveSha != null &&
            shaFile.exists() &&
            runCatching { shaFile.readText().trim() == liveSha }.getOrDefault(false) &&
            File(partitionWorkspace, partitionType.imageFileName).exists() &&
            File(partitionWorkspace, "0.dts").exists() &&
            File(partitionWorkspace, "orig_dtbs/dts_hashes.properties").exists() &&
            dtbTypeFile.exists()

        if (hasCachedUnpack) {
            cachedUnpackValidPartitions.add(partitionType)
            return DomainResult.Success(Unit)
        }

        cachedUnpackValidPartitions.remove(partitionType)
        pendingPartitionSha.remove(partitionType)
        if (shaFile.exists()) shaFile.delete()
        File(partitionWorkspace, DTB_SCAN_CACHE_FILE).delete()

        val command = "dd if=$partitionPath of=$imagePath bs=4M && chmod 644 $imagePath"
        if (shellRepository.execAndCheck(command)) {
            if (liveSha != null) {
                pendingPartitionSha[partitionType] = liveSha
            }
            return DomainResult.Success(Unit)
        }

        return DomainResult.Failure(
            AppError.ShellError(
                "Failed to get ${partitionType.partitionName} image from $partitionPath.",
                command
            )
        )
    }

    suspend fun writeBootImage(): DomainResult<Unit> = withContext(Dispatchers.IO) {
        try {
            if (!isRootMode || !shellRepository.isRootAvailable()) {
                return@withContext DomainResult.Failure(AppError.RootAccessError())
            }

            val resolvedBootName = bootName
                ?: return@withContext DomainResult.Failure(
                    AppError.BootImageError("Boot partition type unknown. Please import or detect first.")
                )

            val newBootPath = File(partitionDir(selectedPartition), selectedPartition.outputFileName).absolutePath
            val slotSuffix = if (selectedPartition.slotAware) getCurrent("slot") else ""
            val partitionCandidates = linkedSetOf(
                "/dev/block/by-name/$resolvedBootName$slotSuffix",
                "/dev/block/bootdevice/by-name/$resolvedBootName$slotSuffix",
                "/dev/block/by-name/$resolvedBootName",
                "/dev/block/bootdevice/by-name/$resolvedBootName"
            )

            val partition = partitionCandidates.firstOrNull { candidate ->
                shellRepository.execAndCheck("[ -e '$candidate' ]")
            } ?: return@withContext DomainResult.Failure(
                AppError.BootImageError("Cannot find writable block device for $resolvedBootName")
            )

            when (val verifyResult = verifyPartitionSize(partition, newBootPath)) {
                is DomainResult.Failure -> return@withContext verifyResult
                is DomainResult.Success -> Unit
            }

            val command = "dd if=$newBootPath of=$partition bs=4M conv=fsync && sync"
            val writeSuccess = shellRepository.execAndCheck(command)
            if (!writeSuccess) {
                return@withContext DomainResult.Failure(
                    AppError.ShellError("Failed to write repacked image to active slot.", command)
                )
            }
            cachedUnpackValidPartitions.remove(selectedPartition)
            pendingPartitionSha.remove(selectedPartition)
            File(partitionDir(selectedPartition), ".partition_sha256").delete()
            File(partitionDir(selectedPartition), DTB_SCAN_CACHE_FILE).delete()

            DomainResult.Success(Unit)
        } catch (e: Exception) {
            DomainResult.Failure(AppError.UnknownError(e.message ?: "Failed to write boot image.", e))
        }
    }

    suspend fun installToInactiveSlot(shouldBackup: Boolean): DomainResult<String> = withContext(Dispatchers.IO) {
        try {
            if (!isRootMode || !shellRepository.isRootAvailable()) {
                return@withContext DomainResult.Failure(AppError.RootAccessError())
            }

            if (selectedPartition == TargetPartition.DTBO) {
                return@withContext DomainResult.Failure(
                    AppError.BootImageError("Install to inactive slot is only supported for boot/vendor_boot partitions.")
                )
            }

            val newImg = File(partitionDir(selectedPartition), selectedPartition.outputFileName)
            if (!newImg.exists() || newImg.length() == 0L) {
                return@withContext DomainResult.Failure(
                    AppError.IoError("Repacked image not found. Please 'Build > Repack' first.")
                )
            }

            val resolvedBootName = bootName
                ?: return@withContext DomainResult.Failure(
                    AppError.BootImageError("Boot partition type unknown. Please import or detect first.")
                )
            val targetSlot = getInactiveSlotSuffixOrNull()
                ?: return@withContext DomainResult.Failure(
                    AppError.BootImageError("Could not determine inactive slot on this device.")
                )
            val targetPartition = "/dev/block/by-name/${resolvedBootName}${targetSlot}"

            val existsCommand = "[ -e '$targetPartition' ]"
            if (!shellRepository.execAndCheck(existsCommand)) {
                return@withContext DomainResult.Failure(
                    AppError.ShellError("Target partition $targetPartition does not exist.", existsCommand)
                )
            }

            val sb = StringBuilder()

            if (shouldBackup) {
                val timestamp = System.currentTimeMillis()
                val backupDir = "/sdcard/Download"
                val backupPath = "$backupDir/boot_backup_${resolvedBootName}${targetSlot}_$timestamp.img"

                val mkdirCommand = "mkdir -p '$backupDir'"
                if (!shellRepository.execAndCheck(mkdirCommand)) {
                    return@withContext DomainResult.Failure(
                        AppError.ShellError("Failed to prepare backup directory at $backupDir", mkdirCommand)
                    )
                }

                val backupCommand = "dd if='$targetPartition' of='$backupPath' bs=4M"
                val backupResult = shellRepository.execAndCheck(backupCommand)
                if (!backupResult) {
                    return@withContext DomainResult.Failure(
                        AppError.ShellError("Failed to back up inactive slot partition.", backupCommand)
                    )
                }
                sb.append("Backup saved to: $backupPath\n")
            }

            when (val verifyResult = verifyPartitionSize(targetPartition, newImg.absolutePath)) {
                is DomainResult.Failure -> return@withContext verifyResult
                is DomainResult.Success -> Unit
            }

            val flashCommand = "dd if='${newImg.absolutePath}' of='$targetPartition' bs=4M conv=fsync && sync"
            val flashResult = shellRepository.execAndCheck(flashCommand)
            if (!flashResult) {
                return@withContext DomainResult.Failure(
                    AppError.ShellError("Failed to write to $targetPartition", flashCommand)
                )
            }

            sb.append("Successfully installed to inactive slot ($targetSlot).")
            DomainResult.Success(sb.toString())
        } catch (e: Exception) {
            DomainResult.Failure(AppError.UnknownError(e.message ?: "Inactive slot install failed.", e))
        }
    }

    private suspend fun verifyPartitionSize(partitionPath: String, imagePath: String): DomainResult<Unit> {
        val imageSize = File(imagePath).length()
        if (imageSize == 0L) {
            return DomainResult.Failure(
                AppError.IoError("New boot image is empty or not found at $imagePath")
            )
        }

        val command = "blockdev --getsize64 $partitionPath"
        val output = shellRepository.execForOutput(command)
        val partitionSizeStr = output.firstOrNull()?.trim()
        val partitionSize = partitionSizeStr?.toLongOrNull()
            ?: return DomainResult.Failure(
                AppError.ShellError("Failed to get partition size for $partitionPath. Output: $output", command)
            )

        if (imageSize > partitionSize) {
            return DomainResult.Failure(
                AppError.IoError(
                    "Build failed: Image size ($imageSize bytes) exceeds partition size ($partitionSize bytes)."
                )
            )
        }
        return DomainResult.Success(Unit)
    }
    
    fun getBootImageFile(): File = File(partitionDir(selectedPartition), selectedPartition.imageFileName)

    suspend fun flashDtboImage(): DomainResult<Unit> = withContext(Dispatchers.IO) {
        setSelectedPartitionInternal(TargetPartition.DTBO)
        writeBootImage()
    }

    override suspend fun loadPartitionDtbs(partition: TargetPartition): DomainResult<List<Dtb>> = withContext(Dispatchers.IO) {
        if (dtbsByPartition[partition]?.isNotEmpty() == true) {
            return@withContext DomainResult.Success(ArrayList(dtbsByPartition[partition] ?: emptyList()))
        }

        val imageFile = File(partitionDir(partition), partition.imageFileName)
        if (!imageFile.exists()) {
            if (!isRootMode) {
                return@withContext DomainResult.Failure(
                    AppError.BootImageError("${partition.partitionName} image is not loaded. Import ${partition.partitionName}.img first.")
                )
            }

            when (val pull = getBootImageByType(partition)) {
                is DomainResult.Failure -> return@withContext pull
                is DomainResult.Success -> Unit
            }
        }

        when (val split = bootImage2dts(partition)) {
            is DomainResult.Failure -> return@withContext split
            is DomainResult.Success -> Unit
        }

        checkDevice(partition)
    }

    suspend fun switchPartitionAndLoad(partition: TargetPartition): DomainResult<List<Dtb>> = withContext(Dispatchers.IO) {
        setSelectedPartitionInternal(partition)
        return@withContext loadPartitionDtbs(partition)
    }

    private fun getFastBootDtbIndex(partition: TargetPartition): Int? {
        val propKey = if (partition == TargetPartition.DTBO) "ro.boot.dtbo_idx" else "ro.boot.dtb_idx"
        return systemPropertySource.get(propKey, "").trim().toIntOrNull()
    }

    private fun readDtbScanCache(workDir: File, expectedSha: String, expectedBootIdx: Int?): CachedDtbScan? {
        val cacheFile = File(workDir, DTB_SCAN_CACHE_FILE)
        if (!cacheFile.exists()) return null
        val cache = runCatching {
            CACHE_JSON.decodeFromString<CachedDtbScan>(cacheFile.readText())
        }.getOrNull() ?: return null
        if (cache.partitionSha != expectedSha || cache.bootDtbIdx != expectedBootIdx || cache.dtbs.isEmpty()) {
            return null
        }
        val targetId = if (cache.activeDtbId >= 0) cache.activeDtbId else cache.dtbs.first().id
        if (!File(workDir, "$targetId.dts").exists()) return null
        return cache
    }

    private fun writeDtbScanCache(workDir: File, scan: CachedDtbScan) {
        runCatching {
            File(workDir, DTB_SCAN_CACHE_FILE).writeText(CACHE_JSON.encodeToString(scan))
        }
    }

    fun isUnpackCacheValid(partition: TargetPartition = selectedPartition): Boolean =
        partition in cachedUnpackValidPartitions

    suspend fun tryRestoreCachedScan(): List<Dtb>? = withContext(Dispatchers.IO) {
        val partitionName = prefs.getString(KEY_LAST_PARTITION, null)
        val partition = TargetPartition.fromName(partitionName) ?: TargetPartition.VENDOR_BOOT
        val workDir = partitionDir(partition)
        val shaFile = File(workDir, ".partition_sha256")
        val dtbTypeFile = File(workDir, ".dtb_type")
        if (!shaFile.exists() ||
            !dtbTypeFile.exists() ||
            !File(workDir, partition.imageFileName).exists() ||
            !File(workDir, "orig_dtbs/dts_hashes.properties").exists()
        ) {
            return@withContext null
        }
        val savedSha = runCatching { shaFile.readText().trim() }.getOrNull()?.takeIf { it.length == 64 }
            ?: return@withContext null
        val fastBootIdx = getFastBootDtbIndex(partition)
        val cache = readDtbScanCache(workDir, savedSha, fastBootIdx) ?: return@withContext null

        setSelectedPartitionInternal(partition)
        val savedType = runCatching {
            DtbType.valueOf(dtbTypeFile.readText().trim())
        }.getOrDefault(if (partition == TargetPartition.DTBO) DtbType.DTBO else DtbType.DTB)
        dtbTypeByPartition[partition] = savedType
        dtbNumByPartition[partition] = getDtbCount(partition)

        val partitionDtbs = dtbsByPartition.getOrPut(partition) { ArrayList() }
        partitionDtbs.clear()
        cache.dtbs.forEach { partitionDtbs.add(Dtb(it.id, it.def, partition)) }
        activeDtbIdByPartition[partition] = cache.activeDtbId
        if (!cache.runtimeGpuModel.isNullOrBlank()) {
            cachedRuntimeGpuModel = cache.runtimeGpuModel
        }
        Log.d(TAG, "Instant restore: ${partitionDtbs.size} DTBs from scan cache (active=${cache.activeDtbId})")
        ArrayList(partitionDtbs)
    }

    suspend fun checkDevice(partition: TargetPartition = selectedPartition): DomainResult<List<Dtb>> = withContext(Dispatchers.IO) {
        try {
            val workDir = partitionDir(partition)

            if (partition in cachedUnpackValidPartitions) {
                val savedSha = runCatching { File(workDir, ".partition_sha256").readText().trim() }.getOrNull()
                if (!savedSha.isNullOrEmpty()) {
                    val fastBootIdx = getFastBootDtbIndex(partition)
                    val cache = readDtbScanCache(workDir, savedSha, fastBootIdx)
                    if (cache != null) {
                        val partitionDtbs = dtbsByPartition.getOrPut(partition) { ArrayList() }
                        partitionDtbs.clear()
                        cache.dtbs.forEach { partitionDtbs.add(Dtb(it.id, it.def, partition)) }
                        activeDtbIdByPartition[partition] = cache.activeDtbId
                        if (!cache.runtimeGpuModel.isNullOrBlank()) {
                            cachedRuntimeGpuModel = cache.runtimeGpuModel
                        }
                        Log.d(TAG, "Restored ${partitionDtbs.size} DTBs from scan cache (active=${cache.activeDtbId})")
                        return@withContext DomainResult.Success(ArrayList(partitionDtbs))
                    }
                }
            }

            if (isRootMode && !shellRepository.isRootAvailable()) {
                userMessageManager.emitError(
                    "Root Access Required",
                    "This application requires root access to function. Please grant root permissions."
                )
                return@withContext DomainResult.Failure(AppError.RootAccessError())
            }
            val partitionDtbs = dtbsByPartition.getOrPut(partition) { ArrayList() }
            partitionDtbs.clear()
            if (isRootMode) {
                val command = "chmod -R 777 ${workDir.absolutePath}"
                if (!shellRepository.execAndCheck(command)) {
                    return@withContext DomainResult.Failure(
                        AppError.ShellError("Failed to prepare DTB working directory permissions.", command)
                    )
                }
            }

            val (runningModel, runningCompatibles, runningSocId, runningGpuCompatibles, runtimeGpuModel, runtimeGpuFreqs, bootDtbIdx) = if (isRootMode) {
                coroutineScope {
                    val m = async { getRunningDeviceTreeModel() }
                    val c = async { getRunningCompatibleStrings() }
                    val s = async { getRunningSocId() }
                    val gc = async { getRunningGpuCompatibles() }
                    val gm = async { getRuntimeGpuModel() }
                    val gf = async { (getRunTimeGpuFrequencies() as? DomainResult.Success)?.data?.toSet().orEmpty() }
                    val bi = async { getBootDtbIndex(partition) }
                    @Suppress("UNCHECKED_CAST")
                    listOf(m.await(), c.await(), s.await(), gc.await(), gm.await(), gf.await(), bi.await())
                }.let { res ->
                    @Suppress("UNCHECKED_CAST")
                    Septuple(
                        res[0] as String,
                        res[1] as List<String>,
                        res[2] as Long?,
                        res[3] as List<String>,
                        res[4] as String?,
                        res[5] as Set<Long>,
                        res[6] as Int?
                    )
                }
            } else {
                Septuple("", emptyList(), null, emptyList(), null, emptySet(), null)
            }
            activeDtbIdByPartition[partition] = -1

            val dtsEntries = workDir.listFiles { _, name -> name.endsWith(".dts") }
                ?.mapNotNull { file ->
                    file.name.removeSuffix(".dts").toIntOrNull()?.let { idx -> idx to file }
                }
                ?.sortedBy { it.first }
                .orEmpty()
            val count = dtsEntries.size
            dtbNumByPartition[partition] = count
            var parseFailures = 0

            data class ScannedEntry(
                val index: Int,
                val dtsModel: String,
                val dtsCompatibles: List<String>,
                val msmIds: Set<Long>,
                val dtsGpuFreqs: Set<Long>,
                val scanResult: com.ireddragonicy.konabessnext.core.scanner.DtsScanResult,
                var def: ChipDefinition
            )

            val scannedEntries = coroutineScope {
                dtsEntries.map { (i, dtsFile) ->
                    async(Dispatchers.Default) {
                        if (!dtsFile.exists()) return@async null
                        try {
                            val content = readFileToString(dtsFile)
                            val dtsModel = MODEL_PROPERTY.matcher(content).let { if (it.find()) sanitizeString(it.group(1) ?: "") else "" }
                            val dtsCompatibles = mutableListOf<String>()
                            val compMatcher = COMPAT_QUOTED_PATTERN
                                .matcher(COMPATIBLE_PROPERTY.matcher(content).let { if (it.find()) it.group(1) ?: "" else "" })
                            while (compMatcher.find()) {
                                dtsCompatibles.add(compMatcher.group(1) ?: "")
                            }

                            Log.d(TAG, "Running smart detection for DTB $i...")
                            val scanResult = DtsScanner.scanContent(content, i, runtimeGpuModel = runtimeGpuModel)
                            val def = if (scanResult.isValid) {
                                DtsScanner.toChipDefinition(scanResult)
                            } else {
                                createGenericPlaceholder(i, content, dtsModel)
                            }

                            ScannedEntry(
                                index = i,
                                dtsModel = dtsModel,
                                dtsCompatibles = dtsCompatibles,
                                msmIds = extractMsmIds(content),
                                dtsGpuFreqs = extractDtsGpuFrequenciesHz(content),
                                scanResult = scanResult,
                                def = def
                            )
                        } catch (e: Exception) {
                            parseFailures++
                            Log.e(TAG, "Error checking DTB $i: ${e.message}")
                            null
                        }
                    }
                }.awaitAll().filterNotNull().sortedBy { it.index }
            }

            if (scannedEntries.isNotEmpty()) {
                val bootMatchedEntry = if (bootDtbIdx != null) {
                    scannedEntries.find { it.index == bootDtbIdx }
                } else null

                val bootMatchValid = bootMatchedEntry != null && (
                    count == 1 ||
                        partition == TargetPartition.DTBO ||
                        bootMatchedEntry.scanResult.isValid ||
                        (runningSocId != null && runningSocId in bootMatchedEntry.msmIds) ||
                        runningCompatibles.intersect(bootMatchedEntry.dtsCompatibles.toSet()).isNotEmpty()
                    )

                if (bootMatchValid) {
                    activeDtbIdByPartition[partition] = bootMatchedEntry.index
                } else {
                    val genericCompatibles = setOf("qcom,mtp", "qcom,qrd", "qcom,idp", "qcom,cdp")
                    var bestIndex = -1
                    var bestScore = 0
                    for (entry in scannedEntries) {
                        var score = 0
                        if (runningSocId != null && runningSocId in entry.msmIds) {
                            score += 100
                        }
                        val gpuCompat = entry.scanResult.gpuCompatible.orEmpty()
                        if (gpuCompat.isNotEmpty() && runningGpuCompatibles.any { gpuCompat.contains(it) }) {
                            score += 60
                        }
                        if (runtimeGpuFreqs.isNotEmpty() && entry.dtsGpuFreqs.isNotEmpty()) {
                            val overlap = runtimeGpuFreqs.intersect(entry.dtsGpuFreqs).size
                            if (overlap * 100 >= runtimeGpuFreqs.size * 80) {
                                score += 50
                            }
                        }
                        if (runningModel.isNotEmpty() && entry.dtsModel.isNotEmpty()) {
                            if (entry.dtsModel.equals(runningModel, ignoreCase = true)) {
                                score += 40
                            } else if (entry.dtsModel.contains(runningModel, true) || runningModel.contains(entry.dtsModel, true)) {
                                score += 15
                            }
                        }
                        val specificCompatMatches = runningCompatibles
                            .filterNot { it in genericCompatibles }
                            .intersect(entry.dtsCompatibles.toSet())
                            .size
                        score += specificCompatMatches * 10
                        if (partition != TargetPartition.DTBO && entry.scanResult.isValid) {
                            score += 20
                        }
                        if (score > bestScore) {
                            bestScore = score
                            bestIndex = entry.index
                        }
                    }
                    if (bestIndex != -1 && bestScore > 0) {
                        activeDtbIdByPartition[partition] = bestIndex
                    } else if (count == 1) {
                        activeDtbIdByPartition[partition] = scannedEntries.first().index
                    }
                }

                val activeId = activeDtbIdByPartition[partition] ?: -1
                if (activeId >= 0) {
                    val activeEntry = scannedEntries.find { it.index == activeId }
                    if (activeEntry != null && activeEntry.scanResult.isValid) {
                        if (!runtimeGpuModel.isNullOrBlank()) {
                            val updatedScan = activeEntry.scanResult.copy(gpuModel = runtimeGpuModel)
                            activeEntry.def = DtsScanner.toChipDefinition(updatedScan)
                        }
                        saveCustomDefinition(activeEntry.def)
                    }
                }
            }

            scannedEntries.forEach { entry ->
                partitionDtbs.add(Dtb(entry.index, entry.def, partition))
            }

            if (partitionDtbs.isEmpty()) {
                if (partition == TargetPartition.DTBO) {
                    return@withContext DomainResult.Success(emptyList())
                }
                val errorMessage = if (parseFailures > 0) {
                    "Unable to parse DTB entries. Verify boot image/device tree format."
                } else {
                    "No DTBs found in the current working image."
                }
                return@withContext DomainResult.Failure(AppError.ParsingError(errorMessage))
            }

            val shaFile = File(workDir, ".partition_sha256")
            if (shaFile.exists()) {
                val sha = runCatching { shaFile.readText().trim() }.getOrNull()
                if (!sha.isNullOrEmpty()) {
                    writeDtbScanCache(
                        workDir,
                        CachedDtbScan(
                            partitionSha = sha,
                            bootDtbIdx = bootDtbIdx,
                            activeDtbId = activeDtbIdByPartition[partition] ?: -1,
                            runtimeGpuModel = runtimeGpuModel,
                            dtbs = partitionDtbs.map { CachedDtbEntry(it.id, it.type) }
                        )
                    )
                }
            }

            DomainResult.Success(ArrayList(partitionDtbs))
        } catch (e: Exception) {
            DomainResult.Failure(AppError.UnknownError(e.message ?: "Device check failed.", e))
        }
    }

    private fun createGenericPlaceholder(index: Int, content: String, modelName: String): ChipDefinition {
        val displayModel = if (modelName.isNotEmpty()) modelName else "Unknown Device"
        return ChipDefinition(
            id = "unsupported_$index",
            name = "$displayModel (DTB $index)",
            maxTableLevels = 15,
            ignoreVoltTable = true,
            minLevelOffset = 1,
            voltTablePattern = null,
            strategyType = "",
            levelCount = 480,
            levelPreset = LevelPresets.inferPreset(modelName, 480),
            binDescriptions = null,
            needsCaTargetOffset = false,
            models = listOf(displayModel)
        )
    }

    private fun readFileToString(file: File): String = BufferedReader(FileReader(file)).use { it.readText() }

    private data class Septuple<A, B, C, D, E, F, G>(
        val first: A,
        val second: B,
        val third: C,
        val fourth: D,
        val fifth: E,
        val sixth: F,
        val seventh: G
    )

    suspend fun bootImage2dts(partition: TargetPartition = selectedPartition): DomainResult<Unit> = withContext(Dispatchers.IO) {
        try {
            val workDir = partitionDir(partition)
            val workDirPath = workDir.absolutePath

            if (partition in cachedUnpackValidPartitions) {
                val savedType = runCatching {
                    DtbType.valueOf(File(workDir, ".dtb_type").readText().trim())
                }.getOrDefault(if (partition == TargetPartition.DTBO) DtbType.DTBO else DtbType.DTB)
                dtbTypeByPartition[partition] = savedType
                dtbNumByPartition[partition] = getDtbCount(partition)
                Log.d(TAG, "Using cached DTS for ${partition.partitionName}")
                return@withContext DomainResult.Success(Unit)
            }

            val unpackedType = bootImageProcessor.unpackBootImage(
                workDirPath,
                getBinaryPath("magiskboot"),
                partition
            )
            dtbTypeByPartition[partition] = unpackedType
            val count = bootImageProcessor.splitAndConvertDtbs(workDirPath, getBinaryPath("dtc"), unpackedType)
            dtbNumByPartition[partition] = count

            runCatching { File(workDir, ".dtb_type").writeText(unpackedType.name) }
            pendingPartitionSha.remove(partition)?.let { sha ->
                runCatching { File(workDir, ".partition_sha256").writeText(sha) }
            }
            DomainResult.Success(Unit)
        } catch (e: Exception) {
            DomainResult.Failure(AppError.BootImageError(e.message ?: "Boot image processing failed.", e))
        }
    }
    
    suspend fun dts2bootImage(): DomainResult<File> = withContext(Dispatchers.IO) {
        try {
            val workDirPath = partitionDir(selectedPartition).absolutePath
            val dtbNum = dtbNumByPartition[selectedPartition] ?: getDtbCount()
            val dtbType = dtbTypeByPartition[selectedPartition]
                ?: if (selectedPartition == TargetPartition.DTBO) DtbType.DTBO else DtbType.DTB

            bootImageProcessor.repackBootImage(
                workDirPath,
                getBinaryPath("magiskboot"),
                getBinaryPath("dtc"),
                dtbNum,
                dtbType,
                selectedPartition
            )

            val output = File(partitionDir(selectedPartition), selectedPartition.outputFileName)
            if (!output.exists() || output.length() == 0L) {
                return@withContext DomainResult.Failure(
                    AppError.IoError("Repacked image was not created. Check disk space and input DTS files.")
                )
            }
            DomainResult.Success(output)
        } catch (e: Exception) {
            DomainResult.Failure(AppError.BootImageError(e.message ?: "Boot image repack failed.", e))
        }
    }

    private fun saveLastChipset(dtbId: Int, chipType: String) {
        prefs.edit()
            .putInt(KEY_LAST_DTB_ID, dtbId)
            .putString(KEY_LAST_CHIP_TYPE, chipType)
            .putString(KEY_LAST_PARTITION, selectedPartition.partitionName)
            .apply()
    }
    
    override fun tryRestoreLastChipset(): Boolean {
        val dtbId = prefs.getInt(KEY_LAST_DTB_ID, -1)
        val chipId = prefs.getString(KEY_LAST_CHIP_TYPE, null) ?: return false
        val partitionName = prefs.getString(KEY_LAST_PARTITION, null)
        val restoredPartition = TargetPartition.fromName(partitionName) ?: selectedPartition
        val def = tryLoadCustomDefinition(chipId) ?: return false
        val file = File(partitionDir(restoredPartition), "$dtbId.dts")
        if (file.exists()) {
            chooseTarget(Dtb(dtbId, def, restoredPartition))
            return true
        }
        val legacyFile = File(filesDir, "$dtbId.dts")
        if (legacyFile.exists()) {
            setSelectedPartitionInternal(TargetPartition.VENDOR_BOOT)
            chooseTarget(Dtb(dtbId, def, TargetPartition.VENDOR_BOOT))
            return true
        }
        return false
    }

    override fun getDtsFile(): File = File(dtsPath ?: File(partitionDir(selectedPartition), "0.dts").absolutePath)
}
