package com.bludos.goyagent

import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.io.File
import kotlin.random.Random

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(viewModel: AgentViewModel, onNavigateToSession: (Int) -> Unit) {
    val context = LocalContext.current
    val sessions by viewModel.allSessions.collectAsState()
    val agentStatuses by viewModel.agentStatuses.collectAsState()
    val apiStatus by viewModel.apiStatus.collectAsState()
    
    var showNewProjectDialog by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showToolchainDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.checkApiStatus(context)
        if (!Environment.isExternalStorageManager()) {
            val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
            intent.data = Uri.parse("package:${context.packageName}")
            context.startActivity(intent)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("GoyAgent", fontWeight = FontWeight.Black, fontSize = 28.sp, color = MaterialTheme.colorScheme.primary, letterSpacing = 1.sp) },
                actions = { 
                    IconButton(onClick = { showToolchainDialog = true }) { 
                        Icon(Icons.Default.Build, contentDescription = "Toolchains", tint = MaterialTheme.colorScheme.primary) 
                    }
                    IconButton(onClick = { showSettingsDialog = true }) { 
                        Icon(Icons.Default.Settings, contentDescription = "Settings", tint = MaterialTheme.colorScheme.primary) 
                    } 
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showNewProjectDialog = true },
                icon = { Icon(Icons.Default.Add, contentDescription = "New Agent") },
                text = { Text("New Agent", fontWeight = FontWeight.SemiBold) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(24.dp)
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(paddingValues).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Surface(modifier = Modifier.weight(1.5f).height(120.dp), shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text("Project Overview", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                                Text("${sessions.size}", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Black, color = Color.White)
                                ActivityGraph()
                            }
                        }
                    }
                    Surface(modifier = Modifier.weight(1f).height(120.dp), shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)) {
                        Column(modifier = Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Text("API Status", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(8.dp))
                            StatusRing(apiStatus)
                        }
                    }
                }
            }
            
            item {
                Text("Your Agents", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
            }
            
            if (sessions.isEmpty()) {
                item { Text("No agents deployed yet. Initialize a new session.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 16.dp)) }
            }
            
            items(sessions) { session ->
                val currentStatus = agentStatuses[session.id] ?: "Idle"
                Surface(
                    modifier = Modifier.fillMaxWidth().clickable { onNavigateToSession(session.id) },
                    shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(modifier = Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) { 
                            Icon(Icons.Default.Build, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(28.dp)) 
                        }
                        Spacer(modifier = Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(session.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White)
                            Text(if (session.repoUrl.isNotBlank()) "Linked Workspace" else "Local Storage", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val statusColor = when(currentStatus) {
                                    "Working..." -> Color(0xFF00FF00)
                                    "Waiting for Input" -> Color(0xFFFFB300)
                                    "Error" -> MaterialTheme.colorScheme.error
                                    else -> Color.Gray
                                }
                                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(statusColor))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(currentStatus, style = MaterialTheme.typography.labelSmall, color = statusColor, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(80.dp)) }
        }
    }

    if (showToolchainDialog) {
        val scope = rememberCoroutineScope()
        val downloadProgress by EnvironmentManager.downloadProgress.collectAsState()
        
        AlertDialog(
            onDismissRequest = { showToolchainDialog = false },
            title = { Text("Toolchain Manager", fontWeight = FontWeight.Bold) },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(EnvironmentManager.toolchains) { tool ->
                        val isInstalled = File(context.filesDir, "tools/${tool.extractDir}").exists()
                        val currentProgress = downloadProgress[tool.id] ?: 0f
                        
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                            Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(tool.name, fontWeight = FontWeight.Bold, color = Color.White)
                                        Text("(${tool.type})", color = when(tool.type){ "Required" -> MaterialTheme.colorScheme.primary "Deprecated" -> MaterialTheme.colorScheme.error else -> Color.Gray }, style = MaterialTheme.typography.labelSmall)
                                    }
                                    if (isInstalled) {
                                        Text("Installed", color = Color.Green, style = MaterialTheme.typography.labelMedium)
                                    } else if (tool.downloadUrl.isNotBlank()) {
                                        Button(onClick = { scope.launch { EnvironmentManager.installTool(context, tool) } }, enabled = currentProgress == 0f) { 
                                            Text(if (currentProgress > 0f) "..." else "GET") 
                                        }
                                    }
                                }
                                if (currentProgress > 0f && currentProgress < 1f) {
                                    Spacer(Modifier.height(8.dp))
                                    LinearProgressIndicator(progress = currentProgress, modifier = Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.primary, trackColor = Color.DarkGray)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showToolchainDialog = false }) { Text("Close") } }
        )
    }

    if (showNewProjectDialog) {
        var projectName by remember { mutableStateOf("") }
        var repoUrl by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewProjectDialog = false }, 
            title = { Text("Initialize Agent", fontWeight = FontWeight.Bold) },
            text = { 
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(value = projectName, onValueChange = { projectName = it }, label = { Text("Project Name") }, singleLine = true, shape = RoundedCornerShape(12.dp))
                    OutlinedTextField(value = repoUrl, onValueChange = { repoUrl = it }, label = { Text("GitHub Repo URL (Optional)") }, singleLine = true, shape = RoundedCornerShape(12.dp))
                }
            },
            confirmButton = { Button(onClick = { if (projectName.isNotBlank()) viewModel.createNewSession(projectName, repoUrl) { showNewProjectDialog = false; onNavigateToSession(it) } }) { Text("Deploy") } },
            dismissButton = { TextButton(onClick = { showNewProjectDialog = false }) { Text("Cancel") } }
        )
    }

    if (showSettingsDialog) {
        var apiToken by remember { mutableStateOf(SettingsManager.getApiKey(context) ?: "") }
        var endpoint by remember { mutableStateOf(SettingsManager.getEndpoint(context)) }
        var githubToken by remember { mutableStateOf(SettingsManager.getGithubToken(context) ?: "") }
        AlertDialog(
            onDismissRequest = { showSettingsDialog = false }, 
            title = { Text("Global Config", fontWeight = FontWeight.Bold) },
            text = { 
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(value = apiToken, onValueChange = { apiToken = it }, label = { Text("Auth Token") }, singleLine = true, shape = RoundedCornerShape(12.dp)) 
                    OutlinedTextField(value = endpoint, onValueChange = { endpoint = it }, label = { Text("API Path") }, singleLine = true, shape = RoundedCornerShape(12.dp)) 
                    OutlinedTextField(value = githubToken, onValueChange = { githubToken = it }, label = { Text("GitHub Token (Optional)") }, singleLine = true, shape = RoundedCornerShape(12.dp))
                }
            },
            confirmButton = { 
                Button(onClick = { 
                    SettingsManager.saveApiKey(context, apiToken)
                    SettingsManager.saveEndpoint(context, endpoint)
                    SettingsManager.saveGithubToken(context, githubToken)
                    viewModel.checkApiStatus(context)
                    showSettingsDialog = false 
                }) { Text("Save") } 
            },
            dismissButton = { TextButton(onClick = { showSettingsDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
fun ActivityGraph() {
    val barHeights = remember { List(7) { Random.nextFloat() * 40f + 10f } }
    Canvas(modifier = Modifier.width(100.dp).height(50.dp)) {
        val barWidth = size.width / 10
        val spacing = barWidth * 0.5f
        barHeights.forEachIndexed { index, height ->
            val xOffset = index * (barWidth + spacing)
            drawRoundRect(color = Color(0xFFBB86FC).copy(alpha = if (index == 5) 1f else 0.5f), topLeft = Offset(xOffset, size.height - height), size = Size(barWidth, height), cornerRadius = CornerRadius(4.dp.toPx()))
        }
    }
}

@Composable
fun StatusRing(status: String) {
    val color = when(status) { "Active" -> Color(0xFF00FF00) "Checking..." -> Color.Gray else -> Color.Red }
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(60.dp)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawArc(color = color.copy(alpha = 0.2f), startAngle = 135f, sweepAngle = 270f, useCenter = false, style = Stroke(width = 8.dp.toPx(), cap = StrokeCap.Round))
            drawArc(color = color, startAngle = 135f, sweepAngle = 200f, useCenter = false, style = Stroke(width = 8.dp.toPx(), cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) { Text(status, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = color) }
    }
}
