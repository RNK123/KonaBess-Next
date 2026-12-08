package com.ireddragonicy.konabessnext.repository

import com.ireddragonicy.konabessnext.model.Bin
import com.ireddragonicy.konabessnext.model.Opp
import com.ireddragonicy.konabessnext.core.model.AppError
import com.ireddragonicy.konabessnext.core.model.DomainResult
import com.ireddragonicy.konabessnext.domain.DdrDomainManager
import com.ireddragonicy.konabessnext.domain.UfsDomainManager
import com.ireddragonicy.konabessnext.model.dts.DtsNode
import com.ireddragonicy.konabessnext.model.dts.DtsProperty
import com.ireddragonicy.konabessnext.model.memory.MemoryFreqTable
import com.ireddragonicy.konabessnext.model.power.RpmhRegulator
import com.ireddragonicy.konabessnext.model.ufs.UfsFreqTable
import com.ireddragonicy.konabessnext.utils.DtsTreeHelper
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import javax.inject.Inject
import javax.inject.Singleton
import com.ireddragonicy.konabessnext.utils.DtsEditorDebug

@Singleton
open class GpuRepository @Inject constructor(
    private val dtsFileRepository: DtsFileRepository,
    private val gpuDomainManager: GpuDomainManager,
    private val ddrDomainManager: DdrDomainManager,
    private val ufsDomainManager: UfsDomainManager,
    private val gmuDomainManager: com.ireddragonicy.konabessnext.domain.GmuDomainManager,
    private val camIspDomainManager: com.ireddragonicy.konabessnext.domain.CamIspDomainManager,
    private val sdeDomainManager: com.ireddragonicy.konabessnext.domain.SdeDomainManager,
    private val rpmhDomainManager: com.ireddragonicy.konabessnext.domain.RpmhDomainManager,
    private val historyManager: HistoryManager,
    private val chipRepository: ChipRepositoryInterface,
    private val userMessageManager: com.ireddragonicy.konabessnext.utils.UserMessageManager
) : DtsDataProvider {
    private val _dtsLines = MutableStateFlow<List<String>>(emptyList())
    override val dtsLines: StateFlow<List<String>> = _dtsLines.asStateFlow()

    override val dtsContent: Flow<String> = _dtsLines.map { it.joinToString("\n") }.flowOn(Dispatchers.Default)

    override fun currentDtsPath(): String? = dtsFileRepository.currentDtsPath()

    private val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    
    @OptIn(ExperimentalCoroutinesApi::class)
    private val historyDispatcher = Dispatchers.Default.limitedParallelism(1)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val editDispatcher = Dispatchers.Default.limitedParallelism(1)

    @Volatile
    private var lastEditJob: Job? = null

    private fun launchEdit(block: suspend () -> Unit) {
        lastEditJob = repoScope.launch(editDispatcher) {
            block()
        }
    }

    internal suspend fun awaitPendingEdits() {
        lastEditJob?.join()
    }

    private val _bins = MutableStateFlow<List<Bin>>(emptyList())
    val bins: StateFlow<List<Bin>> = _bins.asStateFlow()

    private val _parsedTree = MutableStateFlow<DtsNode?>(null)
    override val parsedTree: StateFlow<DtsNode?> = _parsedTree.asStateFlow()

    private val _opps = MutableStateFlow<List<Opp>>(emptyList())
    val opps: StateFlow<List<Opp>> = _opps.asStateFlow()

    val memoryTables: StateFlow<List<MemoryFreqTable>> = _parsedTree
        .map { root -> if (root != null) ddrDomainManager.findMemoryTables(root) else emptyList() }
        .flowOn(Dispatchers.Default)
        .stateIn(repoScope, SharingStarted.Lazily, emptyList())

    val ufsTables: StateFlow<List<UfsFreqTable>> = _parsedTree
        .map { root -> if (root != null) ufsDomainManager.findUfsTables(root) else emptyList() }
        .flowOn(Dispatchers.Default)
        .stateIn(repoScope, SharingStarted.Lazily, emptyList())

    val gmuTables: StateFlow<List<com.ireddragonicy.konabessnext.model.gmu.GmuFreqTable>> = _parsedTree
        .map { root -> if (root != null) gmuDomainManager.findGmuTables(root) else emptyList() }
        .flowOn(Dispatchers.Default)
        .stateIn(repoScope, SharingStarted.Lazily, emptyList())

    val ispTables: StateFlow<List<com.ireddragonicy.konabessnext.model.isp.CamIspFreqTable>> = _parsedTree
        .map { root -> if (root != null) camIspDomainManager.findIspTables(root) else emptyList() }
        .flowOn(Dispatchers.Default)
        .stateIn(repoScope, SharingStarted.Lazily, emptyList())

    val gpuBandwidthTables: StateFlow<List<com.ireddragonicy.konabessnext.model.gpu.GpuBandwidthTable>> = _parsedTree
        .map { root -> if (root != null) gpuDomainManager.findGpuBandwidthTables(root) else emptyList() }
        .flowOn(Dispatchers.Default)
        .stateIn(repoScope, SharingStarted.Lazily, emptyList())

    val sdeLimits: StateFlow<com.ireddragonicy.konabessnext.model.display.SdeLimitModel?> = _parsedTree
        .map { root ->
            if (root != null) {
                sdeDomainManager.findSdeNode(root)?.let { sdeDomainManager.extractSdeLimits(it) }
            } else null
        }
        .flowOn(Dispatchers.Default)
        .stateIn(repoScope, SharingStarted.Lazily, null)

    val rpmhRegulators: StateFlow<List<RpmhRegulator>> = _parsedTree
        .map { root -> if (root != null) rpmhDomainManager.findRegulators(root) else emptyList() }
        .flowOn(Dispatchers.Default)
        .stateIn(repoScope, SharingStarted.Lazily, emptyList())

    override val canUndo: StateFlow<Boolean> = historyManager.canUndo
    override val canRedo: StateFlow<Boolean> = historyManager.canRedo
    override val history: StateFlow<List<String>> = historyManager.history

    private val _isDirty = MutableStateFlow(false)
    override val isDirty: StateFlow<Boolean> = _isDirty.asStateFlow()
    
    private var initialContentHash: Int = 0
    private var treeParseJob: Job? = null
    private var fastParseJob: Job? = null

    private val gpuModelLineRegex = Regex("""^\s*qcom,gpu-model\s*=\s*"(.*?)"\s*;.*$""")
    private val chipIdLineRegex = Regex("""^\s*qcom,chipid\s*=\s*(.+?)\s*;.*$""")

    override suspend fun loadTable(): DomainResult<Unit> = withContext(Dispatchers.IO) {
        try {
            val lines = dtsFileRepository.loadDtsLines()
            historyManager.clear()
            fastParseJob?.cancel()
            treeParseJob?.cancel()
            _parsedTree.value = null
            _dtsLines.value = lines

            val (parsedBins, parsedOpps) = withContext(Dispatchers.Default) {
                coroutineScope {
                    val b = async { gpuDomainManager.parseBins(lines) }
                    val o = async { gpuDomainManager.parseOpps(lines) }
                    b.await() to o.await()
                }
            }
            _bins.value = parsedBins
            _opps.value = parsedOpps

            initialContentHash = lines.hashCode()
            _isDirty.value = false

            // Parse full 664 KB AST asynchronously so secondary cards populate without blocking Dashboard
            treeParseJob = repoScope.launch(Dispatchers.Default) {
                try {
                    val fullText = lines.joinToString("\n")
                    val checkCancelled = { ensureActive() }
                    val tokens = com.ireddragonicy.konabessnext.utils.DtsLexer(fullText).tokenize(
                        com.ireddragonicy.konabessnext.utils.DtsLexer.LexOptions(checkCancelled = checkCancelled)
                    )
                    val tree = com.ireddragonicy.konabessnext.utils.DtsParser(tokens).parse(
                        com.ireddragonicy.konabessnext.utils.DtsParser.ParseOptions(checkCancelled = checkCancelled)
                    )
                    _parsedTree.value = tree
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }

            DomainResult.Success(Unit)
        } catch (e: Exception) {
            DomainResult.Failure(AppError.UnknownError(e.localizedMessage ?: "Unknown error", e))
        }
    }

    override suspend fun saveTable(): DomainResult<Unit> = withContext(Dispatchers.IO) {
        try {
            val currentLines = _dtsLines.value
            dtsFileRepository.saveDtsLines(currentLines)
            initialContentHash = currentLines.hashCode()
            _isDirty.value = false
            DomainResult.Success(Unit)
        } catch (e: Exception) {
            DomainResult.Failure(AppError.IoError(e.localizedMessage ?: "Unknown error saving DTS", e))
        }
    }

    override fun updateContent(
        newLines: List<String>,
        description: String,
        addToHistory: Boolean,
        reparseTree: Boolean
    ) {
        updateContentInternal(newLines, description, addToHistory, reparseTree, reparseBins = true)
    }

    private fun updateContentInternal(
        newLines: List<String>,
        description: String,
        addToHistory: Boolean,
        reparseTree: Boolean,
        reparseBins: Boolean
    ) {
        val oldLines = _dtsLines.value
        if (oldLines === newLines) return
        
        DtsEditorDebug.logUpdateContent(newLines.size, description, addToHistory)

        if (addToHistory) {
            repoScope.launch(historyDispatcher) {
                historyManager.snapshot(oldLines, newLines, description)
            }
        }
        
        _dtsLines.value = newLines
        _isDirty.value = (newLines.hashCode() != initialContentHash)

        if (reparseBins) {
            fastParseJob?.cancel()
            fastParseJob = repoScope.launch(Dispatchers.Default) {
                if (addToHistory) delay(1000L)
                _bins.value = gpuDomainManager.parseBins(newLines)
                _opps.value = gpuDomainManager.parseOpps(newLines)
            }
        }

        if (!reparseTree) {
            treeParseJob?.cancel()
            treeParseJob = null
            return
        }
        
        treeParseJob?.cancel()
        treeParseJob = repoScope.launch {
            try {
                delay(1500)
                val fullText = newLines.joinToString("\n")
                val checkCancelled = { ensureActive() }
                val tokens = com.ireddragonicy.konabessnext.utils.DtsLexer(fullText).tokenize(
                    com.ireddragonicy.konabessnext.utils.DtsLexer.LexOptions(checkCancelled = checkCancelled)
                )
                val tree = com.ireddragonicy.konabessnext.utils.DtsParser(tokens).parse(
                    com.ireddragonicy.konabessnext.utils.DtsParser.ParseOptions(checkCancelled = checkCancelled)
                )
                _parsedTree.value = tree
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (ignored: Exception) {}
        }
    }

    private suspend fun getTreeCopy(): DtsNode? {
        return ensureParsedTree()?.deepCopy()
    }

    fun updateParameterInBin(binIndex: Int, levelIndex: Int, paramKey: String, newValue: String, historyDesc: String? = null) {
        launchEdit {
            val root = getTreeCopy() ?: return@launchEdit
            val binNode = gpuDomainManager.findBinNode(root, binIndex) ?: return@launchEdit
            val levelNode = gpuDomainManager.findLevelNode(binNode, levelIndex) ?: return@launchEdit

            setPropertyPreservingFormat(levelNode, paramKey, newValue)
            commitTreeChanges(historyDesc ?: "Update $paramKey to $newValue (Bin $binIndex, Lvl $levelIndex)", root)
        }
    }
    
    fun deleteLevel(binIndex: Int, levelIndex: Int) {
        launchEdit {
            val root = getTreeCopy() ?: return@launchEdit
            val binNode = gpuDomainManager.findBinNode(root, binIndex) ?: return@launchEdit
            val levelNode = gpuDomainManager.findLevelNode(binNode, levelIndex) ?: return@launchEdit

            if (!binNode.children.remove(levelNode)) return@launchEdit
            levelNode.parent = null

            renumberLevelNodes(binNode)
            shiftHeaderPointersForDelete(binNode, levelIndex)
            commitTreeChanges("Deleted Level $levelIndex from Bin $binIndex", root)
        }
    }
    
    fun addLevel(binIndex: Int, toTop: Boolean) {
        launchEdit {
            val root = getTreeCopy() ?: return@launchEdit
            val binNode = gpuDomainManager.findBinNode(root, binIndex) ?: return@launchEdit
            val levelNodes = getLevelNodes(binNode)
            if (levelNodes.isEmpty()) return@launchEdit

            val validLevelNodes = levelNodes.filter { (it.getLongValue("qcom,gpu-freq") ?: 0L) > 0L }
            val activeNodes = if (validLevelNodes.isNotEmpty()) validLevelNodes else levelNodes

            val templateNode = if (toTop) activeNodes.first() else activeNodes.last()
            val copiedNode = templateNode.deepCopy()

            val insertionChildIndex = if (toTop) {
                val firstLevelChildIndex = binNode.children.indexOf(levelNodes.first())
                if (firstLevelChildIndex == -1) 0 else firstLevelChildIndex
            } else {
                val lastValidChildIndex = binNode.children.indexOf(activeNodes.last())
                if (lastValidChildIndex == -1) binNode.children.size else lastValidChildIndex + 1
            }

            binNode.children.add(insertionChildIndex, copiedNode)
            copiedNode.parent = binNode

            val insertedLevelIndex = if (toTop) {
                0 
            } else {
                levelNodes.indexOf(activeNodes.last()) + 1
            }

            renumberLevelNodes(binNode)
            shiftHeaderPointersForInsert(binNode, insertedLevelIndex)

            commitTreeChanges("Added Level ${if (toTop) "at Top" else "at Bottom"} of Bin $binIndex", root)
        }
    }

    fun duplicateLevelAt(binIndex: Int, levelIndex: Int) {
        launchEdit {
            val root = getTreeCopy() ?: return@launchEdit
            val binNode = gpuDomainManager.findBinNode(root, binIndex) ?: return@launchEdit
            val levelNode = gpuDomainManager.findLevelNode(binNode, levelIndex) ?: return@launchEdit
            val insertionIndex = binNode.children.indexOf(levelNode)
            if (insertionIndex == -1) return@launchEdit

            val copiedNode = levelNode.deepCopy()
            binNode.children.add(insertionIndex + 1, copiedNode)
            copiedNode.parent = binNode

            renumberLevelNodes(binNode)
            shiftHeaderPointersForInsert(binNode, levelIndex + 1)
            commitTreeChanges("Duplicated Level $levelIndex in Bin $binIndex", root)
        }
    }

    fun copyBinContents(sourceBinIndex: Int, targetBinIndex: Int, historyDesc: String) {
        repoScope.launch {
            val root = getTreeCopy() ?: return@launch
            val sourceBinNode = gpuDomainManager.findBinNode(root, sourceBinIndex) ?: return@launch
            val targetBinNode = gpuDomainManager.findBinNode(root, targetBinIndex) ?: return@launch

            val sourceLevelNodes = getLevelNodes(sourceBinNode)
            if (sourceLevelNodes.isEmpty()) return@launch

            val clonedLevels = sourceLevelNodes.map { it.deepCopy() }

            val targetLevelNodes = getLevelNodes(targetBinNode)
            val insertIndex = if (targetLevelNodes.isNotEmpty()) {
                targetBinNode.children.indexOf(targetLevelNodes.first())
            } else {
                targetBinNode.children.size
            }

            targetLevelNodes.forEach {
                targetBinNode.children.remove(it)
                it.parent = null
            }

            clonedLevels.forEachIndexed { idx, node ->
                targetBinNode.children.add(insertIndex + idx, node)
                node.parent = targetBinNode
            }

            renumberLevelNodes(targetBinNode)

            val maxLevelIndex = (clonedLevels.size - 1).coerceAtLeast(0)
            targetBinNode.properties.forEach { property ->
                if (isPowerLevelPointerProperty(property.name)) {
                    val currentIndex = parseSingleCellIndex(property.originalValue)
                    if (currentIndex != null && currentIndex > maxLevelIndex) {
                        setPropertyPreservingFormat(targetBinNode, property.name, maxLevelIndex.toString())
                    }
                }
            }

            commitTreeChanges(historyDesc, root)
        }
    }

    private suspend fun ensureParsedTree(): DtsNode? {
        _parsedTree.value?.let { return it }
        treeParseJob?.cancel()
        treeParseJob = null
        val currentLines = _dtsLines.value
        if (currentLines.isEmpty()) return null

        val parsedRoot = withContext(Dispatchers.Default) {
            DtsTreeHelper.parse(currentLines.joinToString("\n"))
        }
        _parsedTree.value = parsedRoot
        return parsedRoot
    }

    private suspend fun commitTreeChanges(description: String, mutatedRoot: DtsNode) {
        val newText = DtsTreeHelper.generate(mutatedRoot)
        val newLines = newText.split("\n")
        val newBins = gpuDomainManager.parseBins(newLines)
        val newOpps = gpuDomainManager.parseOpps(newLines)

        val oldLines = _dtsLines.value
        if (newLines != oldLines) {
            withContext(historyDispatcher) {
                historyManager.snapshot(oldLines, newLines, description)
            }
            updateContentInternal(newLines, description, addToHistory = false, reparseTree = false, reparseBins = false)
        }
        _parsedTree.value = mutatedRoot
        _bins.value = newBins
        _opps.value = newOpps
    }

    private fun getLevelNodes(binNode: DtsNode): List<DtsNode> {
        return binNode.children.filter { child -> child.name.startsWith(LEVEL_NODE_PREFIX) }
    }

    private fun renumberLevelNodes(binNode: DtsNode) {
        val levelNodes = getLevelNodes(binNode)
        levelNodes.forEachIndexed { index, levelNode ->
            levelNode.name = "$LEVEL_NODE_PREFIX$index"

            val regProp = levelNode.getProperty("reg")
            if (regProp == null) {
                levelNode.setProperty("reg", "<0x${index.toString(16)}>")
            } else if (regProp.isHexArray) {
                levelNode.setProperty("reg", index.toString())
            } else {
                levelNode.setProperty("reg", "<0x${index.toString(16)}>")
            }
        }
    }

    private fun shiftHeaderPointersForDelete(binNode: DtsNode, deletedIndex: Int) {
        val maxLevelIndex = (getLevelNodes(binNode).size - 1).coerceAtLeast(0)
        for (property in binNode.properties) {
            if (!isPowerLevelPointerProperty(property.name)) continue
            val currentIndex = parseSingleCellIndex(property.originalValue) ?: continue
            if (currentIndex < deletedIndex) continue

            val shiftedIndex = (currentIndex - 1).coerceAtLeast(0).coerceAtMost(maxLevelIndex)
            if (shiftedIndex != currentIndex) {
                setPropertyPreservingFormat(binNode, property.name, shiftedIndex.toString())
            }
        }
    }

    private fun shiftHeaderPointersForInsert(binNode: DtsNode, insertedIndex: Int) {
        val maxLevelIndex = (getLevelNodes(binNode).size - 1).coerceAtLeast(0)
        for (property in binNode.properties) {
            if (!isPowerLevelPointerProperty(property.name)) continue
            val currentIndex = parseSingleCellIndex(property.originalValue) ?: continue
            if (currentIndex < insertedIndex) continue

            val shiftedIndex = (currentIndex + 1).coerceAtMost(maxLevelIndex)
            if (shiftedIndex != currentIndex) {
                setPropertyPreservingFormat(binNode, property.name, shiftedIndex.toString())
            }
        }
    }

    private fun isPowerLevelPointerProperty(propertyName: String): Boolean {
        return propertyName.contains("pwrlevel") && !propertyName.contains("pwrlevels")
    }

    private fun parseSingleCellIndex(rawValue: String): Int? {
        val trimmed = rawValue.trim()
        if (trimmed.isEmpty()) return null

        if (!trimmed.startsWith("<") || !trimmed.endsWith(">")) {
            return trimmed.toIntOrNull()
        }

        val inner = trimmed.substring(1, trimmed.length - 1).trim()
        if (inner.isEmpty() || inner.contains(" ")) return null

        return if (inner.startsWith("0x", ignoreCase = true)) {
            inner.substring(2).toIntOrNull(16)
        } else {
            inner.toIntOrNull()
        }
    }

    private companion object {
        const val LEVEL_NODE_PREFIX = "qcom,gpu-pwrlevel@"
    }

    fun updateMemoryTable(nodeName: String, newFrequencies: List<Long>, historyDesc: String) {
        repoScope.launch {
            val root = getTreeCopy() ?: return@launch
            val tableNode = ddrDomainManager.findMemoryTableNode(root, nodeName) ?: return@launch
            if (!ddrDomainManager.updateMemoryTable(tableNode, newFrequencies)) return@launch
            commitTreeChanges(historyDesc, root)
        }
    }

    fun addMemoryFrequency(nodeName: String, newFrequencyKHz: Long, historyDesc: String) {
        repoScope.launch {
            val root = getTreeCopy() ?: return@launch
            val tableNode = ddrDomainManager.findMemoryTableNode(root, nodeName) ?: return@launch
            val currentTable = ddrDomainManager.findMemoryTables(root)
                .firstOrNull { it.nodeName == nodeName } ?: return@launch

            val newFrequencies = currentTable.frequenciesKHz.toMutableList()
            newFrequencies.add(newFrequencyKHz)
            newFrequencies.sort()
            if (!ddrDomainManager.updateMemoryTable(tableNode, newFrequencies)) return@launch
            commitTreeChanges(historyDesc, root)
        }
    }

    fun deleteMemoryFrequency(nodeName: String, index: Int, historyDesc: String) {
        repoScope.launch {
            val root = getTreeCopy() ?: return@launch
            val tableNode = ddrDomainManager.findMemoryTableNode(root, nodeName) ?: return@launch
            val currentTable = ddrDomainManager.findMemoryTables(root)
                .firstOrNull { it.nodeName == nodeName } ?: return@launch
            if (index < 0 || index >= currentTable.frequenciesKHz.size) return@launch

            val newFrequencies = currentTable.frequenciesKHz.toMutableList()
            newFrequencies.removeAt(index)
            if (newFrequencies.isEmpty()) return@launch
            if (!ddrDomainManager.updateMemoryTable(tableNode, newFrequencies)) return@launch
            commitTreeChanges(historyDesc, root)
        }
    }
    
    fun updateUfsClockFrequencies(nodeName: String, minIndex: Int, newMinHz: Long, maxIndex: Int, newMaxHz: Long, historyDesc: String) {
        repoScope.launch {
            val root = getTreeCopy() ?: return@launch
            val tableNode = ufsDomainManager.findUfsTableNode(root, nodeName) ?: return@launch
            val currentTable = ufsDomainManager.findUfsTables(root)
                .firstOrNull { it.nodeName == nodeName } ?: return@launch

            val newFrequencies = currentTable.frequenciesHz.toMutableList()
            if (minIndex in newFrequencies.indices) newFrequencies[minIndex] = newMinHz
            if (maxIndex in newFrequencies.indices) newFrequencies[maxIndex] = newMaxHz

            if (!ufsDomainManager.updateUfsTable(tableNode, newFrequencies)) return@launch
            commitTreeChanges(historyDesc, root)
        }
    }

    fun updateGmuTable(nodeName: String, newPairs: List<com.ireddragonicy.konabessnext.model.gmu.GmuFreqPair>, historyDesc: String) {
        repoScope.launch {
            val root = getTreeCopy() ?: return@launch
            val tableNode = gmuDomainManager.findGmuTableNode(root, nodeName) ?: return@launch
            if (!gmuDomainManager.updateGmuTable(tableNode, newPairs)) return@launch
            commitTreeChanges(historyDesc, root)
        }
    }

    fun updateIspTable(nodeName: String, newFrequencies: List<Long>, historyDesc: String) {
        repoScope.launch {
            val root = getTreeCopy() ?: return@launch
            val tableNode = camIspDomainManager.findIspTableNode(root, nodeName) ?: return@launch
            if (!camIspDomainManager.updateIspClockRates(tableNode, newFrequencies)) return@launch
            commitTreeChanges(historyDesc, root)
        }
    }

    fun updateGpuBandwidthTable(propertyName: String, newBandwidths: List<Long>, historyDesc: String) {
        repoScope.launch {
            val root = getTreeCopy() ?: return@launch
            if (!gpuDomainManager.updateGpuBandwidthTable(root, propertyName, newBandwidths)) return@launch
            commitTreeChanges(historyDesc, root)
        }
    }

    fun updateSdeLimits(maxBw: Long?, perPipeBw: List<Long>, clockMaxRates: List<Long>, historyDesc: String) {
        repoScope.launch {
            val root = getTreeCopy() ?: return@launch
            val sdeNode = sdeDomainManager.findSdeNode(root) ?: return@launch
            if (!sdeDomainManager.updateSdeLimits(sdeNode, maxBw, perPipeBw, clockMaxRates)) return@launch
            commitTreeChanges(historyDesc, root)
        }
    }

    fun updateRpmhRegulator(parentNodeName: String, subNodeName: String, newMin: Long, newMax: Long, historyDesc: String) {
        repoScope.launch {
            val root = getTreeCopy() ?: return@launch
            if (!rpmhDomainManager.updateRegulatorBounds(root, parentNodeName, subNodeName, newMin, newMax)) return@launch
            commitTreeChanges(historyDesc, root)
        }
    }

    fun updateOppVoltage(frequency: Long, newVolt: Long, historyDesc: String? = null) {
        repoScope.launch {
            val root = getTreeCopy() ?: return@launch
            val success = gpuDomainManager.updateOppVoltage(root, frequency, newVolt)
            if (!success) return@launch
            commitTreeChanges(historyDesc ?: "Updated OPP voltage", root)
        }
    }

    data class ParameterUpdate(
        val binIndex: Int,
        val levelIndex: Int,
        val paramKey: String,
        val newValue: String,
        val onlyIfExists: Boolean = false
    )

    fun batchUpdateParameters(updates: List<ParameterUpdate>, description: String = "Batch Update") {
        launchEdit {
            val root = getTreeCopy() ?: return@launchEdit
            var anyChanged = false
            
            updates.forEach { update ->
                val binNode = gpuDomainManager.findBinNode(root, update.binIndex)
                if (binNode != null) {
                    val levelNode = gpuDomainManager.findLevelNode(binNode, update.levelIndex)
                    if (levelNode != null) {
                        if (update.onlyIfExists && levelNode.getProperty(update.paramKey) == null) {
                            return@forEach
                        }
                        setPropertyPreservingFormat(levelNode, update.paramKey, update.newValue)
                        anyChanged = true
                    }
                }
            }
            
            if (anyChanged) commitTreeChanges(description, root)
        }
    }
    
    override fun syncTreeToText(description: String) {
        repoScope.launch(Dispatchers.Default) {
            if (ensureParsedTree() == null) return@launch
            commitTreeChanges(description, _parsedTree.value!!)
        }
    }

    fun applySnapshot(content: String) {
        updateContent(content.split("\n"), "Applied external snapshot")
    }

    fun updateOpps(newOpps: List<Opp>) {
        repoScope.launch {
            val root = getTreeCopy() ?: return@launch
            val pattern = chipRepository.currentChip.value?.voltTablePattern ?: return@launch
            val tableNode = gpuDomainManager.findNodeByNameOrCompatible(root, pattern) ?: return@launch
            val oppNodes = newOpps.map(::buildOppNode)
            replaceOppChildren(tableNode, oppNodes)
            commitTreeChanges("Updated OPP Table", root)
        }
    }
    
    fun importTable(lines: List<String>) {
        repoScope.launch {
            val root = getTreeCopy() ?: return@launch
            val importedTree = parseExternalLinesToTree(lines) ?: return@launch
            val importedBins = gpuDomainManager.findAllBinNodes(importedTree).map { it.deepCopy() }
            if (importedBins.isEmpty()) return@launch

            val existingBins = collectGpuBinNodesWithParents(root)
            if (existingBins.isEmpty()) return@launch

            val insertParent = existingBins.first().first
            val insertIndex = existingBins
                .filter { (parent, _) -> parent === insertParent }
                .mapNotNull { (parent, node) -> parent.children.indexOf(node).takeIf { it >= 0 } }
                .minOrNull() ?: insertParent.children.size

            existingBins.forEach { (parent, node) ->
                parent.children.remove(node)
                node.parent = null
            }

            importedBins.forEachIndexed { index, binNode ->
                insertParent.children.add(insertIndex + index, binNode)
                binNode.parent = insertParent
            }

            commitTreeChanges("Imported Frequency Table", root)
        }
    }

    fun importVoltTable(lines: List<String>) {
        repoScope.launch {
            val root = getTreeCopy() ?: return@launch
            val pattern = chipRepository.currentChip.value?.voltTablePattern ?: return@launch
            val tableNode = gpuDomainManager.findNodeByNameOrCompatible(root, pattern) ?: return@launch
            val importedOppNodes = extractImportedOppNodes(lines, pattern)
            if (importedOppNodes.isEmpty()) return@launch

            replaceOppChildren(tableNode, importedOppNodes)
            commitTreeChanges("Imported Voltage Table", root)
        }
    }

    override fun undo() {
        lastEditJob = repoScope.launch(historyDispatcher) {
            val current = _dtsLines.value
            val reverted = historyManager.undo(current)
            if (reverted != null) {
                updateContent(reverted, description = "Undo", addToHistory = false, reparseTree = true)
            }
        }
    }

    override fun redo() {
        lastEditJob = repoScope.launch(historyDispatcher) {
            val current = _dtsLines.value
            val reverted = historyManager.redo(current)
            if (reverted != null) {
                updateContent(reverted, description = "Redo", addToHistory = false, reparseTree = true)
            }
        }
    }

    fun getGpuModelName(): String {
        val fastName = extractGpuModelNameFast(_dtsLines.value)
        if (fastName.isNotEmpty()) return fastName

        val root = _parsedTree.value ?: run {
            val lines = _dtsLines.value
            if (lines.isEmpty()) return ""
            DtsTreeHelper.parse(lines.joinToString("\n")).also { _parsedTree.value = it }
        }
        val modelNode = gpuDomainManager.findNodeContainingProperty(root, "qcom,gpu-model")
        val model = modelNode?.getProperty("qcom,gpu-model")?.originalValue?.trim()
        if (!model.isNullOrEmpty()) return model.removeSurrounding("\"")

        val chipIdNode = gpuDomainManager.findNodeContainingProperty(root, "qcom,chipid")
        val chipIdRaw = chipIdNode?.getProperty("qcom,chipid")?.originalValue ?: ""
        val chipId = parseSingleCellLong(chipIdRaw)
        if (chipId != null) return mapChipIdToGpuName(chipId)

        val kgslNode = gpuDomainManager.findNodeByNameOrCompatible(root, "qcom,kgsl-3d0")
        val compat = kgslNode?.getProperty("compatible")?.originalValue ?: ""
        return inferGpuNameFromCompatible(compat) ?: ""
    }

    fun extractGpuModelNameFast(lines: List<String>): String {
        for (line in lines) {
            if (!line.contains("qcom,gpu-model")) continue
            val matched = gpuModelLineRegex.matchEntire(line)
            if (matched != null) return matched.groupValues[1].trim().replace("\\\"", "\"")

            val firstQuote = line.indexOf('"')
            if (firstQuote >= 0) {
                val secondQuote = line.indexOf('"', firstQuote + 1)
                if (secondQuote > firstQuote) {
                    return line.substring(firstQuote + 1, secondQuote).trim().replace("\\\"", "\"")
                }
            }
        }

        for (line in lines) {
            if (!line.contains("qcom,chipid")) continue
            val matched = chipIdLineRegex.matchEntire(line) ?: continue
            val chipId = parseSingleCellLong(matched.groupValues[1]) ?: continue
            return mapChipIdToGpuName(chipId)
        }

        for (line in lines) {
            if (!line.contains("qcom,adreno-gpu-gen8-")) continue
            inferGpuNameFromCompatible(line)?.let { return it }
        }
        return ""
    }

    private fun inferGpuNameFromCompatible(compatible: String): String? {
        return when {
            compatible.contains("qcom,adreno-gpu-gen8-9-0") -> "Adreno 829"
            compatible.contains("qcom,adreno-gpu-gen8-2-0") -> "Adreno 840"
            else -> null
        }
    }
    
    private fun mapChipIdToGpuName(chipid: Long): String {
        val core = ((chipid ushr 24) and 0xFF).toInt()
        val major = ((chipid ushr 16) and 0xFF).toInt()
        val minor = ((chipid ushr 8) and 0xFF).toInt()
        return "Adreno $core$major$minor"
    }

    fun updateGpuModelName(newName: String) {
        val normalized = normalizeGpuModelName(newName)
        if (normalized.isEmpty()) return

        val currentLines = _dtsLines.value
        val patched = replaceGpuModelInRawLines(currentLines, normalized)
        if (patched != null) {
            updateContent(patched, "Renamed GPU to ${normalized.replace("\\\"", "\"")}", true, true)
            return
        }

        repoScope.launch {
            val root = getTreeCopy() ?: return@launch
            val modelNode = gpuDomainManager.findNodeContainingProperty(root, "qcom,gpu-model")
                ?: gpuDomainManager.findNodeByNameOrCompatible(root, "qcom,kgsl-3d0")
                ?: return@launch
            modelNode.setProperty("qcom,gpu-model", "\"$normalized\"")
            commitTreeChanges("Renamed GPU to ${normalized.replace("\\\"", "\"")}", root)
        }
    }

    private fun normalizeGpuModelName(input: String): String {
        val collapsed = input.replace("\u0000", "").replace("\r", " ").replace("\n", " ").trim().replace(Regex("\\s+"), " ")
        return collapsed.replace("\\", "\\\\").replace("\"", "\\\"")
    }

    private fun replaceGpuModelInRawLines(lines: List<String>, modelName: String): List<String>? {
        val regex = Regex("""^(\s*qcom,gpu-model\s*=\s*)(.*?)(\s*;.*)$""")
        val result = lines.toMutableList()
        var changed = false

        for (i in result.indices) {
            val match = regex.find(result[i]) ?: continue
            val updatedLine = "${match.groupValues[1]}\"$modelName\"${match.groupValues[3]}"
            if (updatedLine != result[i]) {
                result[i] = updatedLine
                changed = true
            }
            break
        }

        return if (changed) result else null
    }

    private fun buildOppNode(opp: Opp): DtsNode {
        val oppNode = DtsNode("opp-${opp.frequency}")
        oppNode.addProperty(DtsProperty("opp-hz", "/bits/ 64 <${opp.frequency}>"))
        oppNode.addProperty(DtsProperty("opp-microvolt", "<${opp.volt}>"))
        return oppNode
    }

    private fun replaceOppChildren(tableNode: DtsNode, newOppNodes: List<DtsNode>) {
        val preservedChildren = tableNode.children.filterNot(::isOppNode)
        tableNode.children.clear()
        preservedChildren.forEach(tableNode::addChild)
        newOppNodes.forEach(tableNode::addChild)
    }

    private fun isOppNode(node: DtsNode): Boolean {
        return node.name.startsWith("opp-") || node.getProperty("opp-hz") != null
    }

    private fun extractImportedOppNodes(lines: List<String>, tablePattern: String): List<DtsNode> {
        val importedTree = parseExternalLinesToTree(lines) ?: return emptyList()
        val sourceOppNodes = gpuDomainManager.findNodeByNameOrCompatible(importedTree, tablePattern)
            ?.children?.filter(::isOppNode).orEmpty().ifEmpty { collectOppNodes(importedTree) }
        return sourceOppNodes.map { it.deepCopy() }
    }

    private fun collectOppNodes(root: DtsNode): List<DtsNode> {
        val results = ArrayList<DtsNode>()
        fun recurse(node: DtsNode) {
            if (isOppNode(node)) results.add(node)
            node.children.forEach(::recurse)
        }
        recurse(root)
        return results
    }

    private fun collectGpuBinNodesWithParents(root: DtsNode): List<Pair<DtsNode, DtsNode>> {
        val results = ArrayList<Pair<DtsNode, DtsNode>>()
        fun recurse(parent: DtsNode, node: DtsNode) {
            if (isGpuBinNode(node)) { results.add(parent to node); return }
            node.children.forEach { child -> recurse(node, child) }
        }
        root.children.forEach { child -> recurse(root, child) }
        return results
    }

    private fun isGpuBinNode(node: DtsNode): Boolean {
        val compatible = node.getProperty("compatible")?.originalValue
        val isCompatibleBin = compatible?.contains("qcom,gpu-pwrlevels") == true && !compatible.contains("bins")
        return isCompatibleBin || node.name.startsWith("qcom,gpu-pwrlevels")
    }

    private fun parseExternalLinesToTree(lines: List<String>): DtsNode? {
        val nonEmptyLines = lines.filter { it.isNotBlank() }
        if (nonEmptyLines.isEmpty()) return null

        val rawText = nonEmptyLines.joinToString("\n")
        val wrappedText = if (nonEmptyLines.any { it.contains("/dts-v1/") }) {
            rawText
        } else {
            buildString {
                append("/dts-v1/;\n\n/ {\n")
                nonEmptyLines.forEach { line -> append('\t').append(line).append('\n') }
                append("};")
            }
        }
        return DtsTreeHelper.parse(wrappedText)
    }

    private fun parseSingleCellLong(rawValue: String): Long? {
        val trimmed = rawValue.trim()
        if (trimmed.isEmpty()) return null

        val token = if (trimmed.startsWith("<") && trimmed.endsWith(">")) {
            val inner = trimmed.substring(1, trimmed.length - 1).trim()
            if (inner.isEmpty()) return null
            inner.split(Regex("\\s+")).firstOrNull() ?: return null
        } else trimmed

        return if (token.startsWith("0x", ignoreCase = true)) token.substring(2).toLongOrNull(16) else token.toLongOrNull()
    }

    private fun setPropertyPreservingFormat(node: DtsNode, propertyName: String, newValue: String) {
        val existingProp = node.getProperty(propertyName)
        if (existingProp == null) {
            val trimmed = newValue.trim()
            val formatted = if (!trimmed.startsWith("<") && !trimmed.startsWith("\"") && !trimmed.startsWith("[")) {
                val numeric = if (trimmed.startsWith("0x", ignoreCase = true)) {
                    trimmed.substring(2).toLongOrNull(16)
                } else {
                    trimmed.toLongOrNull()
                }
                if (numeric != null) "<0x${numeric.toString(16)}>" else newValue
            } else {
                newValue
            }
            node.setProperty(propertyName, formatted)
            return
        }

        if (existingProp.isHexArray) { existingProp.updateFromDisplayValue(newValue); return }

        val original = existingProp.originalValue.trim()
        if (original.startsWith("\"") && original.endsWith("\"")) {
            existingProp.originalValue = "\"${newValue.removeSurrounding("\"")}\""
            return
        }

        val open = original.indexOf('<')
        val close = original.indexOf('>', open + 1)
        if (open != -1 && close != -1) {
            val currentCellToken = original.substring(open + 1, close).trim().split(Regex("\\s+")).firstOrNull()
            val formattedCell = formatCellValueByCurrentStyle(newValue, currentCellToken)
            existingProp.originalValue = original.substring(0, open + 1) + formattedCell + original.substring(close)
            return
        }

        existingProp.originalValue = newValue
    }

    private fun formatCellValueByCurrentStyle(newValue: String, currentCellToken: String?): String {
        val normalized = newValue.trim()
        if (normalized.startsWith("0x", ignoreCase = true)) return normalized
        val numeric = normalized.toLongOrNull() ?: return normalized

        return if (currentCellToken?.startsWith("0x", ignoreCase = true) == true) "0x${numeric.toString(16)}" else numeric.toString()
    }
}
