package com.swara.ai.presentation.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.spacedBy
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.clickable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun HomeScreen(
    onNavigateToChat: () -> Unit,
    onNavigateToHistory: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToProfile: () -> Unit,
    onNavigateToMemory: () -> Unit,
    onNavigateToDevices: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp).center()
    ) {
        Text("Home Screen", style = MaterialTheme.typography.headlineMedium)
        
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            HomeActionCard(
                icon = Icons.Default.Chat,
                title = "Voice / Chat",
                description = "Talk to Swara",
                onClick = onNavigateToChat
            )
            HomeActionCard(
                icon = Icons.Default.Memory,
                title = "Memories",
                description = "View & manage personal memories",
                onClick = onNavigateToMemory
            )
            HomeActionCard(
                icon = Icons.Default.PhoneAndroid,
                title = "Devices",
                description = "Manage authorized devices",
                onClick = onNavigateToDevices
            )
            HomeActionCard(
                icon = Icons.Default.History,
                title = "Conversation History",
                description = "View past conversations",
                onClick = onNavigateToHistory
            )
            HomeActionCard(
                icon = Icons.Default.Person,
                title = "Profile",
                description = "Account settings",
                onClick = onNavigateToProfile
            )
            HomeActionCard(
                icon = Icons.Default.Settings,
                title = "Settings",
                description = "App preferences",
                onClick = onNavigateToSettings
            )
        }
    }
}

@Composable
fun HomeActionCard(
    icon: androidx.compose.material.icons.filled.ImageVector,
    title: String,
    description: String,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .size(height = 72.dp)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = androidx.compose.foundation.layout.width(16.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
