package com.swara.ai.presentation.memory

import com.swara.ai.domain.model.MemoryStats
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.material.icons.filled.Close
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.swara.ai.domain.model.Memory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemoryScreen(
    onNavigateBack: () -> Unit,
    viewModel: MemoryViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val filteredMemories by viewModel.filteredMemories.collectAsState()
    val context = LocalContext.current

    var searchText by remember { mutableStateOf("") }
    var showFilters by remember { mutableStateOf(false) }
    var showDeleteConfirmation by remember { mutableStateOf<Memory?>(null) }
    var showRestoreConfirmation by remember { mutableStateOf<Memory?>(null) }

    // Search field focus
    val focusManager = LocalFocusManager.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState())
    ) {
        // Header with search
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween
        ) {
            IconButton(onClick = onNavigateBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back")
            }
            Spacer(modifier = Modifier.width(8.dp))
            
            // Search field
            var showSearch by remember { mutableStateOf(false) }
            if (showSearch) {
                androidx.compose.material3.TextField(
                    value = searchText,
                    onValueChange = { searchText = it; viewModel.searchMemories(it) },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    placeholder = { Text("Search memories...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search") },
                    trailingIcon = {
                        if (searchText.isNotEmpty()) {
                            IconButton(onClick = { searchText = ""; viewModel.searchMemories("") }) {
                                Icon(androidx.compose.material.icons.Icons.Filled.Close, contentDescription = "Clear")
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                    singleLine = true
                )
            } else {
                Text("My Memories", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = { showSearch = true }) {
                    Icon(Icons.Default.Search, contentDescription = "Search")
                }
            }
            
            IconButton(onClick = { showFilters = !showFilters }) {
                Icon(Icons.Default.Tune, contentDescription = "Filters")
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Stats summary
        uiState.stats?.let { stats ->
            StatsSummaryCard(stats = stats)
            Spacer(modifier = Modifier.height(16.dp))
        }

        // Active filters chips
        if (uiState.selectedTypeFilter != null || uiState.selectedStatusFilter != null || uiState.selectedSensitivityFilter != null || uiState.showDeleted) {
            ActiveFiltersChips(
                selectedType = uiState.selectedTypeFilter,
                selectedStatus = uiState.selectedStatusFilter,
                selectedSensitivity = uiState.selectedSensitivityFilter,
                showDeleted = uiState.showDeleted,
                onClearType = { viewModel.filterByType(null) },
                onClearStatus = { viewModel.filterByStatus(null) },
                onClearSensitivity = { viewModel.filterBySensitivity(null) },
                onToggleShowDeleted = { viewModel.toggleShowDeleted(false) }
            )
            Spacer(modifier = Modifier.height(16.dp))
        }

        // Memory list
        if (uiState.isLoading && filteredMemories.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (uiState.error != null) {
            ErrorStateCard(message = uiState.error!!, onRetry = { viewModel.refresh() })
        } else if (filteredMemories.isEmpty()) {
            EmptyStateCard(
                onCreateFirst = { 
                    // Could navigate to chat or show hint
                }
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = androidx.compose.foundation.lazy.Arrangement.spacedBy(8.dp)
            ) {
                items(filteredMemories) { memory ->
                    MemoryCard(
                        memory = memory,
                        onDelete = { showDeleteConfirmation = memory },
                        onRestore = { showRestoreConfirmation = memory },
                        onClick = { /* Navigate to detail */ }
                    )
                }
                item {
                    if (uiState.hasMorePages && !uiState.isLoading) {
                        LoadMoreButton(onClick = { viewModel.loadMore() })
                    }
                }
            }
        }

        // Floating action button for manual memory creation
        // (Could be added here if needed)
    }

    // Delete confirmation dialog
    showDeleteConfirmation?.let { memory ->
        AlertDialog(
            onDismissRequest = { showDeleteConfirmation = null },
            title = { Text("Delete Memory") },
            text = { Text("Delete \"${memory.content.take(50)}...\"? This can be undone from the deleted items.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteMemory(memory.id)
                    showDeleteConfirmation = null
                }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirmation = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Restore confirmation dialog
    showRestoreConfirmation?.let { memory ->
        AlertDialog(
            onDismissRequest = { showRestoreConfirmation = null },
            title = { Text("Restore Memory") },
            text = { Text("Restore \"${memory.content.take(50)}...\"?") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.restoreMemory(memory.id)
                    showRestoreConfirmation = null
                }) {
                    Text("Restore")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRestoreConfirmation = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
fun StatsSummaryCard(stats: MemoryStats) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("Memory Statistics", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceEvenly
            ) {
                StatItem(label = "Total", value = stats.totalMemories.toString())
                Divider(modifier = Modifier.height(24.dp))
                StatItem(label = "Types", value = stats.byType.size.toString())
                Divider(modifier = Modifier.height(24.dp))
                StatItem(label = "Sensitivity", value = stats.bySensitivity.size.toString())
            }
        }
    }
}

@Composable
fun StatItem(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
        Spacer(modifier = Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun ActiveFiltersChips(
    selectedType: String?,
    selectedStatus: String?,
    selectedSensitivity: String?,
    showDeleted: Boolean,
    onClearType: () -> Unit,
    onClearStatus: () -> Unit,
    onClearSensitivity: () -> Unit,
    onToggleShowDeleted: () -> Unit
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)
    ) {
        selectedType?.let {
            AssistChip(
                label = { Text("Type: $it") },
                onClick = onClearType,
                leadingIcon = { Icon(Icons.Default.FilterList, contentDescription = "") }
            )
        }
        selectedStatus?.let {
            AssistChip(
                label = { Text("Status: $it") },
                onClick = onClearStatus
            )
        }
        selectedSensitivity?.let {
            AssistChip(
                label = { Text("Sensitivity: $it") },
                onClick = onClearSensitivity
            )
        }
        if (showDeleted) {
            AssistChip(
                label = { Text("Showing Deleted") },
                onClick = onToggleShowDeleted,
                leadingIcon = { Icon(Icons.Default.Restore, contentDescription = "") }
            )
        }
    }
}

@Composable
fun MemoryCard(
    memory: Memory,
    onDelete: () -> Unit,
    onRestore: () -> Unit,
    onClick: () -> Unit
) {
    val isDeleted = memory.status == "DELETED"
    val isExpired = memory.status == "EXPIRED"
    val isSuperseded = memory.status == "SUPERSEDED"
    val isArchived = memory.status == "ARCHIVED"

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (isDeleted) MaterialTheme.colorScheme.errorContainer
            else if (isExpired) MaterialTheme.colorScheme.secondaryContainer
            else if (isSuperseded) MaterialTheme.colorScheme.surfaceContainerHighest
            else MaterialTheme.colorScheme.surface
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Header with type and status
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)
                ) {
                    AssistChip(
                        label = { Text(memory.type) },
                        onClick = {},
                        leadingIcon = { Icon(androidx.compose.material.icons.Icons.Filled.Info, contentDescription = "") },
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer
                        )
                    )
                    when {
                        isDeleted -> {
                            AssistChip(
                                label = { Text("Deleted", style = MaterialTheme.typography.labelSmall) },
                                onClick = {},
                                colors = AssistChipDefaults.assistChipColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                            )
                        }
                        isExpired -> {
                            AssistChip(
                                label = { Text("Expired", style = MaterialTheme.typography.labelSmall) },
                                onClick = {},
                                colors = AssistChipDefaults.assistChipColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                            )
                        }
                        isSuperseded -> {
                            AssistChip(
                                label = { Text("Superseded", style = MaterialTheme.typography.labelSmall) },
                                onClick = {},
                                colors = AssistChipDefaults.assistChipColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest)
                            )
                        }
                        isArchived -> {
                            AssistChip(
                                label = { Text("Archived", style = MaterialTheme.typography.labelSmall) },
                                onClick = {},
                                colors = AssistChipDefaults.assistChipColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                            )
                        }
                    }
                }
                // Confidence badge
                if (memory.confidence < 1.0f) {
                    Text("${String.format("%.0f%%", memory.confidence * 100)} confidence", 
                         style = MaterialTheme.typography.labelSmall, 
                         color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Content
            Text(
                text = memory.content,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 4,
                overflow = androidx.compose.ui.text.TextOverflow.Ellipsis
            )

            memory.summary?.let { summary ->
                Spacer(modifier = Modifier.height(4.dp))
                Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

        // Keywords
        if (memory.keywords.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
            FlowRow(
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp)
            ) {
                memory.keywords.forEach { keyword ->
                    AssistChip(
                        onClick = {},
                        label = { Text(keyword, style = MaterialTheme.typography.labelSmall) },
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
                        )
                    )
                }
            }
        }

            // Footer with timestamps and actions
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(memory.createdAt.take(10), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    memory.updatedAt?.let { updated ->
                        Text("Updated: ${updated.take(10)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (memory.accessCount > 0) {
                        Text("Accessed: ${memory.accessCount}x", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                
                Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                    if (isDeleted) {
                        IconButton(onClick = onRestore) {
                            Icon(Icons.Default.Restore, contentDescription = "Restore", tint = MaterialTheme.colorScheme.tertiary)
                        }
                    } else {
                        IconButton(onClick = onDelete) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ErrorStateCard(message: String, onRetry: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(androidx.compose.material.icons.Icons.Filled.Warning, contentDescription = "Error", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(48.dp))
            Spacer(modifier = Modifier.height(16.dp))
            Text("Error", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.error)
            Spacer(modifier = Modifier.height(8.dp))
            Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onErrorContainer, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Spacer(modifier = Modifier.height(16.dp))
            Button(onClick = onRetry) { Text("Retry") }
        }
    }
}

@Composable
fun EmptyStateCard(onCreateFirst: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxSize(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
        ) {
            Icon(androidx.compose.material.icons.Icons.Filled.List, contentDescription = "Memories", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(64.dp))
            Spacer(modifier = Modifier.height(16.dp))
            Text("No Memories Yet", style = MaterialTheme.typography.titleLarge)
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Swara will remember things automatically as you chat.\nYou can also manually add memories.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            Spacer(modifier = Modifier.height(24.dp))
            Button(onClick = onCreateFirst) { Text("Start Chatting") }
        }
    }
}

@Composable
fun LoadMoreButton(onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center
        ) {
            Icon(Icons.Default.Refresh, contentDescription = "Load more")
            Spacer(modifier = Modifier.width(8.dp))
            Text("Load More Memories")
        }
    }
}