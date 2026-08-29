package com.swara.ai.presentation.device

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.TabletAndroid
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.swara.ai.domain.model.Device
import com.swara.ai.presentation.util.ModifierExt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceScreen(
    onNavigateBack: () -> Unit,
    viewModel: DeviceViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current

    var showRevokeConfirmation by remember { mutableStateOf<Device?>(null) }
    var showRevokeOthersConfirmation by remember { mutableStateOf(false) }
    var editDeviceDialog by remember { mutableStateOf<Device?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState())
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween
        ) {
            IconButton(onClick = onNavigateBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back")
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text("Device Management", style = MaterialTheme.typography.headlineMedium)
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Info card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Default.Shield, contentDescription = "Security", tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text("Authorized Devices", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Manage devices that can access your Swara account. Revoke devices you no longer use.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        if (uiState.isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (uiState.error != null) {
            ErrorStateCard(message = uiState.error!!, onRetry = { viewModel.loadDevices() })
        } else if (uiState.devices.isEmpty()) {
            EmptyDeviceCard()
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = androidx.compose.foundation.lazy.Arrangement.spacedBy(12.dp)
            ) {
                items(uiState.devices) { device ->
                    DeviceCard(
                        device = device,
                        isCurrent = device.deviceId == uiState.currentDeviceId,
                        onRevoke = { showRevokeConfirmation = device },
                        onEdit = { editDeviceDialog = device },
                        onRevokeOthers = { showRevokeOthersConfirmation = true }
                    )
                }
            }
        }
    }

    // Revoke confirmation dialog
    showRevokeConfirmation?.let { device ->
        AlertDialog(
            onDismissRequest = { showRevokeConfirmation = null },
            title = { Text("Revoke Device") },
            text = { Text("Revoke \"${device.deviceName ?: device.deviceId}\"? This will log out all sessions on this device.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.revokeDevice(device.deviceId)
                    showRevokeConfirmation = null
                }) {
                    Text("Revoke", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRevokeConfirmation = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Revoke others confirmation dialog
    if (showRevokeOthersConfirmation) {
        AlertDialog(
            onDismissRequest = { showRevokeOthersConfirmation = false },
            title = { Text("Revoke All Other Devices") },
            text = { Text("This will revoke access for all devices except the current one. You'll need to log in again on those devices.") },
            confirmButton = {
                TextButton(onClick = {
                    uiState.currentDeviceId?.let { viewModel.revokeOtherDevices(it) }
                    showRevokeOthersConfirmation = false
                }) {
                    Text("Revoke Others", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRevokeOthersConfirmation = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Edit device dialog
    editDeviceDialog?.let { device ->
        var deviceName by remember { mutableStateOf(device.deviceName ?: "") }
        AlertDialog(
            onDismissRequest = { editDeviceDialog = null },
            title = { Text("Edit Device") },
            text = {
                androidx.compose.material3.TextField(
                    value = deviceName,
                    onValueChange = { deviceName = it },
                    label = { Text("Device Name") },
                    modifier = Modifier.fillMaxWidth().padding(16.dp)
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.updateDevice(device.deviceId, deviceName = deviceName.ifBlank { null })
                    editDeviceDialog = null
                }) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { editDeviceDialog = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
fun DeviceCard(
    device: Device,
    isCurrent: Boolean,
    onRevoke: () -> Unit,
    onEdit: () -> Unit,
    onRevokeOthers: () -> Unit
) {
    val platformIcon = when (device.platform?.lowercase()) {
        "android" -> Icons.Default.PhoneAndroid
        "ios" -> Icons.Default.PhoneIphone
        "tablet" -> Icons.Default.TabletAndroid
        "web" -> Icons.Default.Computer
        else -> Icons.Default.DeviceUnknown
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (isCurrent) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surface
            )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Header with device name and current badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)
                ) {
                    Icon(platformIcon, contentDescription = "Device type", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                    Column {
                        Text(device.deviceName ?: device.deviceId, style = MaterialTheme.typography.titleMedium)
                        if (isCurrent) {
                            Text("This Device", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                
                // Status badges
                Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                    if (device.isRevoked) {
                        Chip(
                            label = { Text("Revoked", style = MaterialTheme.typography.labelSmall) },
                            onDismiss = null,
                            colors = ChipDefaults.chipColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                        )
                    } else if (device.isTrusted) {
                        Chip(
                            label = { Text("Trusted", style = MaterialTheme.typography.labelSmall) },
                            onDismiss = null,
                            leadingIcon = { Icon(Icons.Default.Shield, contentDescription = "", tint = MaterialTheme.colorScheme.tertiary) },
                            colors = ChipDefaults.chipColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Divider()

            // Details
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                DetailRow(label = "Platform", value = device.platform?.uppercase() ?: "Unknown")
                device.appVersion?.let { DetailRow(label = "App Version", value = it) }
                device.osVersion?.let { DetailRow(label = "OS Version", value = it) }
                DetailRow(label = "Registered", value = device.registeredAt.take(16).replace('T', ' '))
                device.lastSeenAt?.let { DetailRow(label = "Last Active", value = it.take(16).replace('T', ' ')) }
                device.revokedAt?.let { DetailRow(label = "Revoked", value = it.take(16).replace('T', ' ')) }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)
            ) {
                if (!device.isRevoked && !isCurrent) {
                    OutlinedButton(onClick = onRevoke, modifier = Modifier.weight(1f)) {
                        Text("Revoke")
                    }
                }
                OutlinedButton(onClick = onEdit, modifier = Modifier.weight(1f)) {
                    Text("Rename")
                }
                if (isCurrent) {
                    OutlinedButton(onClick = onRevokeOthers, modifier = Modifier.weight(1f)) {
                        Text("Revoke Others")
                    }
                }
            }
        }
    }
}

@Composable
fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall)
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
            Icon(Icons.Default.Error, contentDescription = "Error", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(48.dp))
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
fun EmptyDeviceCard() {
    Card(
        modifier = Modifier.fillMaxSize(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
        ) {
            Icon(Icons.Default.PhoneAndroid, contentDescription = "Devices", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(64.dp))
            Spacer(modifier = Modifier.height(16.dp))
            Text("No Devices Registered", style = MaterialTheme.typography.titleLarge)
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "No authorized devices found. Log in on a device to register it.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
    }
}