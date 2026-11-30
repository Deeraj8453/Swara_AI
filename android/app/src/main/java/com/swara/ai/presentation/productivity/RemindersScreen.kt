package com.swara.ai.presentation.productivity

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import org.koin.androidx.compose.koinViewModel
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemindersScreen(
    onNavigateBack: () -> Unit,
    viewModel: RemindersViewModel = koinViewModel()
) {
    val reminders by viewModel.reminders.collectAsState()
    val isRefreshing by viewModel.isRefreshing.collectAsState()
    var showCreateDialog by remember { mutableStateOf(false) }

    if (showCreateDialog) {
        var title by remember { mutableStateOf("") }
        var selectedOption by remember { mutableStateOf(0) } // 0=15m, 1=1h, 2=Tomorrow 7AM
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("New Reminder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Remind me about") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = selectedOption == 0,
                            onClick = { selectedOption = 0 },
                            label = { Text("In 15m") }
                        )
                        FilterChip(
                            selected = selectedOption == 1,
                            onClick = { selectedOption = 1 },
                            label = { Text("In 1h") }
                        )
                        FilterChip(
                            selected = selectedOption == 2,
                            onClick = { selectedOption = 2 },
                            label = { Text("Tom 7 AM") }
                        )
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    when (selectedOption) {
                        0 -> viewModel.createReminderInMinutes(title, 15)
                        1 -> viewModel.createReminderInMinutes(title, 60)
                        else -> viewModel.createTomorrowMorningReminder(title, 7, 0)
                    }
                    showCreateDialog = false
                }) { Text("Schedule") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Reminders") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.refresh() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showCreateDialog = true }) {
                Icon(Icons.Default.Add, contentDescription = "Schedule Reminder")
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
        ) {
            if (isRefreshing && reminders.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (reminders.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "No reminders scheduled. Say \"Remind me tomorrow at 7 AM\" or tap +.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(reminders, key = { it.id }) { reminder ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = reminder.isCompleted,
                                    onCheckedChange = { viewModel.toggleComplete(reminder) }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        reminder.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        textDecoration = if (reminder.isCompleted) TextDecoration.LineThrough else null
                                    )
                                    val timeStr = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                                        .format(Date(reminder.triggerAtUtcMs))
                                    Text(
                                        "$timeStr • ${reminder.status}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                IconButton(onClick = { viewModel.deleteReminder(reminder) }) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "Delete Reminder",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
