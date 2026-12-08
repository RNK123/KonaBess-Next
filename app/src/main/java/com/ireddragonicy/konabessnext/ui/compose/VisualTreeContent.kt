package com.ireddragonicy.konabessnext.ui.compose

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.ireddragonicy.konabessnext.viewmodel.editor.VisualTreeViewModel
import kotlinx.coroutines.launch

@Composable
fun VisualTreeContent(
    treeViewModel: VisualTreeViewModel = hiltViewModel()
) {
    LaunchedEffect(Unit) {
        treeViewModel.activate()
    }

    // Use Cached Tree from VM to persist object state (isExpanded flags)
    val rootNode by treeViewModel.parsedTree.collectAsState()
    val flattenedList by treeViewModel.flattenedTreeState.collectAsState()
    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    
    // Tree mode search state
    val treeSearchQuery by treeViewModel.treeSearchQuery.collectAsState()
    val searchMatches by treeViewModel.searchMatches.collectAsState()
    var treeCurrentIndex by remember { mutableIntStateOf(-1) }
    
    // Reset tree search index when query changes
    LaunchedEffect(treeSearchQuery) {
        treeCurrentIndex = if (treeSearchQuery.isNotEmpty()) 0 else -1
    }

    if (rootNode == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
    } else {
        Column {
             SearchAndToolsBar(
                query = treeSearchQuery,
                matchCount = searchMatches.size,
                currentMatchIndex = treeCurrentIndex,
                onQueryChange = { treeViewModel.treeSearchQuery.value = it },
                onNext = {
                    if (searchMatches.isNotEmpty()) {
                        treeCurrentIndex = (treeCurrentIndex + 1) % searchMatches.size
                    }
                },
                onPrev = {
                    if (searchMatches.isNotEmpty()) {
                        treeCurrentIndex = if (treeCurrentIndex - 1 < 0) searchMatches.size - 1 else treeCurrentIndex - 1
                    }
                },
                onCopyAll = {
                    scope.launch {
                        clipboardManager.setText(AnnotatedString(treeViewModel.getDtsContentForCopy()))
                    }
                }
            )

            DtsTreeScreen(
                modifier = Modifier.fillMaxSize(),
                rootNode = rootNode, // Can be null, tree screen handles it
                flattenedList = flattenedList,
                searchQuery = treeSearchQuery,
                searchMatches = searchMatches,
                searchMatchIndex = treeCurrentIndex,
                onNodeToggle = { path, expanded ->
                    treeViewModel.toggleNodeExpansion(path, expanded)
                },
                onExpandAncestors = { node ->
                    treeViewModel.expandAncestors(node)
                },
                onSearchMatchesChanged = { /* Now handled by ViewModel */ },
                onTreeModified = { treeViewModel.syncTreeToText() }
            )
        }
    }
}
