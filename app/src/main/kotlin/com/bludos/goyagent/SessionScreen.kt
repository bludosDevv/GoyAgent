package com.bludos.goyagent

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Environment
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.halilibo.richtext.markdown.Markdown
import com.halilibo.richtext.ui.material3.Material3RichText
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionScreen(sessionId: Int, viewModel: AgentViewModel, onNavigateBack: () -> Unit) {
    val context = LocalContext.current
    val sessions by viewModel.allSessions.collectAsState()
    val projectTitle = sessions.find { it.id == sessionId }?.title ?: "Unknown"
    val messages by viewModel.currentMessages.collectAsState()
    
    // FETCH PER-SESSION STATE
    val sessionStates by viewModel.sessionStates.collectAsState()
    val currentState = sessionStates[sessionId] ?: SessionState()
    val isThinking = currentState.isThinking
    val liveAction = currentState.liveAction
    val liveTimerMs = currentState.timerMs
    
    var inputText by remember { mutableStateOf("") }
    var selectedTabIndex by remember { mutableIntStateOf(0) }
    var showPreviewDialog by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var previewProcess by remember { mutableStateOf<Process?>(null) }
    var webViewInstance by remember { mutableStateOf<WebView?>(null) }
    var initialFileToEdit by remember { mutableStateOf<File?>(null) }
    
    val tabs = listOf("Chat", "Diff", "Code")

    LaunchedEffect(sessionId) { viewModel.loadMessages(sessionId) }

    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            Column(modifier = Modifier.background(MaterialTheme.colorScheme.background)) {
                TopAppBar(
                    title = { Text(projectTitle, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) },
                    navigationIcon = { IconButton(onClick = onNavigateBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = MaterialTheme.colorScheme.primary) } },
                    actions = {
                        IconButton(onClick = { 
                            val dir = File(Environment.getExternalStorageDirectory(), "GoyAGENT/Projects/$projectTitle")
                            val cmd = when {
                                File(dir, "package.json").exists() -> "npm run dev || npm start"
                                File(dir, "index.php").exists() -> "php -S 127.0.0.1:8080"
                                else -> "python3 -m http.server 8080 || busybox httpd -f -p 8080 -h ."
                            }
                            try {
                                previewProcess?.destroy()
                                previewProcess = ProcessBuilder("sh", "-c", cmd).directory(dir).start()
                            } catch (e: Exception) { e.printStackTrace() }
                            showPreviewDialog = true 
                        }) { 
                            Icon(Icons.Rounded.PlayArrow, "Preview Server", tint = MaterialTheme.colorScheme.primary) 
                        }
                        IconButton(onClick = { showSettingsDialog = true }) { 
                            Icon(Icons.Rounded.Build, "Settings", tint = MaterialTheme.colorScheme.primary) 
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
                )
                
                TabRow(
                    selectedTabIndex = selectedTabIndex, 
                    containerColor = Color.Transparent,
                    divider = {},
                    indicator = { tabPositions -> 
                        if (selectedTabIndex < tabPositions.size) {
                            Box(
                                modifier = Modifier
                                    .tabIndicatorOffset(tabPositions[selectedTabIndex])
                                    .padding(horizontal = 16.dp)
                                    .height(4.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                            )
                        }
                    }
                ) {
                    tabs.forEachIndexed { index, title -> 
                        Tab(
                            selected = selectedTabIndex == index, 
                            onClick = { selectedTabIndex = index }, 
                            text = { Text(title, fontWeight = if (selectedTabIndex == index) FontWeight.Bold else FontWeight.Medium) }, 
                            selectedContentColor = MaterialTheme.colorScheme.primary, 
                            unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                        ) 
                    }
                }
            }
        },
        bottomBar = {
            if (selectedTabIndex == 0) {
                Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 8.dp) {
                    Row(modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = inputText, onValueChange = { inputText = it }, modifier = Modifier.weight(1f),
                            placeholder = { Text("Command GoyAgent...") }, shape = RoundedCornerShape(24.dp), maxLines = 4,
                            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = MaterialTheme.colorScheme.primary, unfocusedBorderColor = MaterialTheme.colorScheme.surfaceVariant)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        if (isThinking) {
                            FloatingActionButton(onClick = { viewModel.stopGeneration(sessionId) }, shape = RoundedCornerShape(16.dp), containerColor = MaterialTheme.colorScheme.errorContainer) { Icon(Icons.Rounded.Close, "Stop", tint = MaterialTheme.colorScheme.onErrorContainer) }
                        } else {
                            FloatingActionButton(onClick = { if (inputText.isNotBlank()) { viewModel.sendMessage(context, sessionId, inputText); inputText = "" } }, shape = RoundedCornerShape(16.dp), containerColor = MaterialTheme.colorScheme.primary) { Icon(Icons.AutoMirrored.Rounded.Send, "Send", tint = MaterialTheme.colorScheme.onPrimary) }
                        }
                    }
                }
            }
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding).fillMaxSize()) {
            when (selectedTabIndex) {
                0 -> ChatInterface(messages, isThinking, liveAction, liveTimerMs, viewModel, sessionId)
                1 -> DiffInterface(projectTitle) { file ->
                    initialFileToEdit = file
                    selectedTabIndex = 2
                }
                2 -> InteractiveFileTree(projectTitle, initialFileToEdit).also { initialFileToEdit = null }
            }
        }

        if (showPreviewDialog) {
            Dialog(
                onDismissRequest = { 
                    showPreviewDialog = false
                    previewProcess?.destroy() 
                }, 
                properties = DialogProperties(usePlatformDefaultWidth = false)
            ) {
                Surface(modifier = Modifier.fillMaxSize().padding(16.dp), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.background) {
                    Column {
                        Row(modifier = Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Live Preview", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            Row {
                                IconButton(onClick = { webViewInstance?.reload() }) { Icon(Icons.Rounded.Refresh, "Reload", tint = Color.Green) }
                                IconButton(onClick = { 
                                    showPreviewDialog = false
                                    previewProcess?.destroy()
                                }) { Icon(Icons.Rounded.Close, "Close") }
                            }
                        }
                        AndroidView(
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    webViewInstance = this 
                                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = true
                                    webViewClient = WebViewClient()
                                    webChromeClient = WebChromeClient()
                                    loadUrl("http://localhost:8080")
                                }
                            }, modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }

        if (showSettingsDialog) {
            val prefs = context.getSharedPreferences("chat_settings_$sessionId", Context.MODE_PRIVATE)
            var selectedModel by remember { mutableStateOf(prefs.getString("model", "claude-opus-4.6") ?: "claude-opus-4.6") }
            var selectedTemp by remember { mutableFloatStateOf(prefs.getFloat("temp", 0.7f)) }
            
            AlertDialog(
                onDismissRequest = { showSettingsDialog = false },
                title = { Text("Agent Settings", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text("AI Model", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(modifier = Modifier.fillMaxWidth().clickable { selectedModel = "claude-3-5-sonnet-20241022" }, verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = selectedModel == "claude-3-5-sonnet-20241022", onClick = { selectedModel = "claude-3-5-sonnet-20241022" })
                            Text("Claude 3.5 Sonnet", style = MaterialTheme.typography.bodyLarge)
                        }
                        Row(modifier = Modifier.fillMaxWidth().clickable { selectedModel = "claude-opus-4.6" }, verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = selectedModel == "claude-opus-4.6", onClick = { selectedModel = "claude-opus-4.6" })
                            Text("Claude 4.6 Opus", style = MaterialTheme.typography.bodyLarge)
                        }
                        
                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                        
                        Text("Creativity (Temperature: ${String.format("%.1f", selectedTemp)})", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Slider(
                            value = selectedTemp, onValueChange = { selectedTemp = it },
                            valueRange = 0f..1f, steps = 9,
                            colors = SliderDefaults.colors(thumbColor = MaterialTheme.colorScheme.primary, activeTrackColor = MaterialTheme.colorScheme.primary)
                        )
                    }
                },
                confirmButton = { 
                    Button(onClick = { 
                        prefs.edit().putString("model", selectedModel).putFloat("temp", selectedTemp).apply()
                        showSettingsDialog = false 
                    }) { Text("Save to Chat") } 
                },
                dismissButton = { TextButton(onClick = { showSettingsDialog = false }) { Text("Cancel") } },
                containerColor = MaterialTheme.colorScheme.surface
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatInterface(messages: List<ChatMessage>, isThinking: Boolean, liveAction: String?, liveTimerMs: Long, viewModel: AgentViewModel, sessionId: Int) {
    val clipboardManager = LocalContext.current.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val context = LocalContext.current

    LazyColumn(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp), reverseLayout = true) {
        item { Spacer(modifier = Modifier.height(16.dp)) }

        if (isThinking) { item { ThinkingBubble(liveAction, liveTimerMs) } }

        items(messages.reversed(), key = { it.id }) { msg ->
            val isUser = msg.role == "user"
            AnimatedVisibility(visible = true, enter = slideInVertically(initialOffsetY = { it / 2 }) + fadeIn(), modifier = Modifier.animateItemPlacement()) {
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start) {
                    Surface(
                        color = if (isUser) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = if (isUser) 20.dp else 4.dp, bottomEnd = if (isUser) 4.dp else 20.dp),
                        modifier = Modifier.widthIn(max = 320.dp)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            SelectionContainer {
                                if (isUser) {
                                    val cleanUserText = msg.content.substringBefore("\n\n[SYSTEM REMINDER:")
                                    Text(text = cleanUserText, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                } else {
                                    SmartIDEParser(msg.content, clipboardManager, viewModel, sessionId)
                                }
                            }
                            
                            if (!isUser) {
                                Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text(if (msg.executionTimeMs > 0) String.format("%.2fs execution", msg.executionTimeMs / 1000f) else "", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
                                    Row {
                                        // REGENERATE BUTTON
                                        IconButton(onClick = { viewModel.regenerateMessage(context, sessionId, msg.id) }, modifier = Modifier.size(24.dp)) {
                                            Icon(Icons.Rounded.Refresh, "Regenerate", tint = MaterialTheme.colorScheme.primary)
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        TextButton(onClick = { clipboardManager.setPrimaryClip(ClipData.newPlainText("Copied", msg.content)) }, contentPadding = PaddingValues(0.dp), modifier = Modifier.height(24.dp)) {
                                            Text("COPY", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SmartIDEParser(content: String, clipboardManager: ClipboardManager, viewModel: AgentViewModel, sessionId: Int) {
    val tokenRegex = "(?s)(<execute_shell.*?/>|<write_file.*?>.*?</write_file>|<web_search.*?/>|<ask_user.*?>.*?</ask_user>)".toRegex()
    val matches = tokenRegex.findAll(content).toList()
    var lastIndex = 0

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (match in matches) {
            val textBefore = content.substring(lastIndex, match.range.first).trim()
            if (textBefore.isNotBlank()) {
                Material3RichText { Markdown(content = textBefore) }
            }
            
            val tagStr = match.value
            
            if (tagStr.startsWith("<write_file")) {
                val path = "path=\"([^\"]+)\"".toRegex().find(tagStr)?.groupValues?.get(1) ?: "unknown"
                val code = ">([\\s\\S]*?)</write_file>".toRegex().find(tagStr)?.groupValues?.get(1)?.trim() ?: ""
                
                Surface(shape = RoundedCornerShape(12.dp), color = Color(0xFF1E1E1E), border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha=0.5f)), modifier = Modifier.fillMaxWidth()) {
                    Column {
                        Row(modifier = Modifier.fillMaxWidth().background(Color(0xFF2D2D2D)).padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Create, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Written: $path", style = MaterialTheme.typography.labelMedium, color = Color.White, fontWeight = FontWeight.Bold)
                            }
                            TextButton(onClick = { clipboardManager.setPrimaryClip(ClipData.newPlainText("Code", code)) }, contentPadding = PaddingValues(0.dp), modifier = Modifier.height(24.dp)) { 
                                Text("COPY", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary) 
                            }
                        }
                        Text(code.take(120) + if(code.length > 120) "\n..." else "", color = Color(0xFFAAAAAA), fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.padding(12.dp))
                    }
                }
            } else if (tagStr.startsWith("<execute_shell")) {
                val cmd = "command=\"([^\"]+)\"".toRegex().find(tagStr)?.groupValues?.get(1) ?: "unknown"
                Surface(shape = RoundedCornerShape(8.dp), color = Color.Black, modifier = Modifier.fillMaxWidth()) {
                    Text("$ $cmd", color = Color(0xFF00FF00), fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.padding(12.dp))
                }
            } else if (tagStr.startsWith("<web_search")) {
                val query = "query=\"([^\"]+)\"".toRegex().find(tagStr)?.groupValues?.get(1) ?: "unknown"
                Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Search, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Searched Web: $query", color = MaterialTheme.colorScheme.onPrimaryContainer, fontSize = 12.sp)
                    }
                }
            } else if (tagStr.startsWith("<ask_user")) {
                val optionsStr = "options=\"([^\"]+)\"".toRegex().find(tagStr)?.groupValues?.get(1) ?: ""
                val options = optionsStr.split(",").map { it.trim() }
                val question = ">([\\s\\S]*?)</ask_user>".toRegex().find(tagStr)?.groupValues?.get(1)?.trim() ?: ""
                
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.3f)), border = BorderStroke(1.dp, MaterialTheme.colorScheme.error), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(question, color = MaterialTheme.colorScheme.onErrorContainer, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(12.dp))
                        // VERTICAL OPTIONS STACK FIX
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            options.forEach { option ->
                                Button(onClick = { viewModel.handleDecision(sessionId, option) }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)) {
                                    Text(option, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
            lastIndex = match.range.last + 1
        }
        val textAfter = content.substring(lastIndex).trim()
        if (textAfter.isNotBlank()) {
            Material3RichText { Markdown(content = textAfter) }
        }
    }
}

@Composable
fun ThinkingBubble(liveAction: String?, timerMs: Long) {
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val alpha by infiniteTransition.animateFloat(initialValue = 0.4f, targetValue = 1f, animationSpec = infiniteRepeatable(animation = tween(800, easing = FastOutSlowInEasing), repeatMode = RepeatMode.Reverse), label = "pulseAlpha")

    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Surface(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = alpha), shape = RoundedCornerShape(20.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))) {
            Row(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), color = MaterialTheme.colorScheme.primary, strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(12.dp))
                Text(liveAction ?: "Analyzing workspace...", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
            }
        }
        Text(String.format("%.1fs", timerMs / 1000f), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun InteractiveFileTree(projectTitle: String, initialFileToEdit: File? = null) {
    val rootFolder = File(Environment.getExternalStorageDirectory(), "GoyAGENT/Projects/$projectTitle")
    var expandedFolders by remember { mutableStateOf(setOf(rootFolder.absolutePath)) }
    var editingFile by remember { mutableStateOf<File?>(initialFileToEdit) }
    var editingContent by remember { mutableStateOf(initialFileToEdit?.readText() ?: "") }
    var selectedFiles by remember { mutableStateOf(setOf<String>()) }

    LaunchedEffect(initialFileToEdit) {
        if (initialFileToEdit != null) {
            editingFile = initialFileToEdit
            editingContent = try { initialFileToEdit.readText() } catch (e: Exception) { "" }
        }
    }

    @Composable
    fun FileNode(file: File, depth: Int) {
        val isExpanded = expandedFolders.contains(file.absolutePath)
        val isDirectory = file.isDirectory
        val isSelected = selectedFiles.contains(file.absolutePath)
        var showMenu by remember { mutableStateOf(false) }
        
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f) else Color.Transparent)
                .combinedClickable(
                    onClick = {
                        if (isDirectory) {
                            expandedFolders = if (isExpanded) expandedFolders - file.absolutePath else expandedFolders + file.absolutePath
                        } else {
                            editingFile = file
                            editingContent = file.readText()
                        }
                    },
                    onLongClick = {
                        if (selectedFiles.contains(file.absolutePath)) {
                            selectedFiles = selectedFiles - file.absolutePath
                        } else {
                            selectedFiles = selectedFiles + file.absolutePath
                        }
                        showMenu = true
                    }
                )
                .padding(start = (depth * 24).dp, top = 8.dp, bottom = 8.dp, end = 16.dp), 
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isDirectory) {
                Icon(if (isExpanded) Icons.Rounded.KeyboardArrowDown else Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            } else {
                Spacer(Modifier.width(20.dp))
                Icon(Icons.Rounded.Create, null, tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f), modifier = Modifier.size(16.dp))
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(file.name, color = if (isDirectory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground, fontWeight = if (isDirectory) FontWeight.Bold else FontWeight.Normal, style = MaterialTheme.typography.bodyMedium)

            DropdownMenu(
                expanded = showMenu,
                onDismissRequest = { showMenu = false }
            ) {
                DropdownMenuItem(text = { Text("Rename") }, onClick = { showMenu = false })
                DropdownMenuItem(text = { Text("Delete") }, onClick = { file.deleteRecursively(); showMenu = false })
                DropdownMenuItem(text = { Text("Copy") }, onClick = { showMenu = false })
                DropdownMenuItem(text = { Text("Move") }, onClick = { showMenu = false })
                if (isDirectory) {
                    DropdownMenuItem(text = { Text("Create File") }, onClick = { File(file, "new_file.txt").createNewFile(); showMenu = false })
                    DropdownMenuItem(text = { Text("Create Folder") }, onClick = { File(file, "new_folder").mkdirs(); showMenu = false })
                    DropdownMenuItem(text = { Text("Import") }, onClick = { showMenu = false })
                } else {
                    DropdownMenuItem(text = { Text("Change Format") }, onClick = { showMenu = false })
                }
                DropdownMenuItem(text = { Text("Export") }, onClick = { showMenu = false })
                DropdownMenuItem(text = { Text("Hide") }, onClick = { showMenu = false })
            }
        }

        if (isDirectory && isExpanded) {
            file.listFiles()?.sortedWith(compareBy({ !it.isDirectory }, { it.name }))?.forEach { child -> FileNode(child, depth + 1) }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize().horizontalScroll(rememberScrollState())) {
            LazyColumn(modifier = Modifier.width(2000.dp).padding(16.dp)) {
                item { Text("WORKSPACE", fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 16.dp), letterSpacing = 2.sp) }
                item { if (rootFolder.exists()) FileNode(rootFolder, 0) else Text("Directory not found.", modifier = Modifier.padding(16.dp)) }
            }
        }

        if (editingFile != null) {
            Dialog(onDismissRequest = { editingFile = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Column {
                        TopAppBar(
                            title = { Text("Editing: ${editingFile?.name}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary) },
                            navigationIcon = { IconButton(onClick = { editingFile = null }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Close", tint = MaterialTheme.colorScheme.primary) } },
                            actions = {
                                IconButton(onClick = { 
                                    editingFile?.writeText(editingContent)
                                    editingFile = null 
                                }) { Icon(Icons.Rounded.Check, "Save", tint = Color.Green) }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                        )
                        OutlinedTextField(
                            value = editingContent,
                            onValueChange = { editingContent = it },
                            modifier = Modifier.fillMaxSize().padding(16.dp),
                            textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = MaterialTheme.colorScheme.onBackground),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Color.Transparent, unfocusedBorderColor = Color.Transparent
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun DiffInterface(projectTitle: String, onNavigateToCode: (File) -> Unit) {
    val rootFolder = File(Environment.getExternalStorageDirectory(), "GoyAGENT/Projects/$projectTitle")
    val recentFiles = remember { 
        if (rootFolder.exists()) rootFolder.walkTopDown().filter { it.isFile }.sortedByDescending { it.lastModified() }.take(10).toList() else emptyList()
    }
    var expandedFile by remember { mutableStateOf<File?>(null) }
    var fileDiff by remember { mutableStateOf("") }

    LazyColumn(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        item { Text("RECENT MODIFICATIONS", fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(bottom = 16.dp), letterSpacing = 2.sp) }
        if (recentFiles.isEmpty()) {
            item { Text("No file changes detected yet.", color = Color.Gray) }
        }
        items(recentFiles) { file ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .clickable {
                        if (expandedFile == file) {
                            expandedFile = null
                        } else {
                            expandedFile = file
                            fileDiff = try {
                                val process = ProcessBuilder("sh", "-c", "git diff ${file.absolutePath}")
                                    .directory(rootFolder)
                                    .start()
                                process.inputStream.bufferedReader().readText()
                            } catch (e: Exception) {
                                "Failed to fetch diff: ${e.message}"
                            }
                        }
                    },
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Refresh, null, tint = Color.Green)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(file.name, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.clickable { onNavigateToCode(file) })
                            Text("Path: /${file.parentFile?.name ?: "root"}", style = MaterialTheme.typography.labelSmall, color = Color.Gray)
                        }
                    }
                    androidx.compose.animation.AnimatedVisibility(visible = expandedFile == file) {
                        Column(modifier = Modifier.padding(top = 8.dp).fillMaxWidth()) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.2f))
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = fileDiff.ifBlank { "No tracked changes in git for this file." },
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                color = if (fileDiff.isBlank()) Color.Gray else MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}
