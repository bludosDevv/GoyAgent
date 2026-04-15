package com.bludos.goyagent

import android.app.Application
import android.content.Context
import android.os.Environment
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class SessionState(val isThinking: Boolean = false, val liveAction: String? = null, val timerMs: Long = 0L)

class AgentViewModel(application: Application) : AndroidViewModel(application) {
    private val db = AppDatabase(application)
    private val _allSessions = MutableStateFlow<List<ChatSession>>(emptyList())
    val allSessions: StateFlow<List<ChatSession>> = _allSessions
    private val _currentMessages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val currentMessages: StateFlow<List<ChatMessage>> = _currentMessages
    private val _agentStatuses = MutableStateFlow<Map<Int, String>>(emptyMap())
    val agentStatuses: StateFlow<Map<Int, String>> = _agentStatuses
    private val _apiStatus = MutableStateFlow("Checking Status...")
    val apiStatus: StateFlow<String> = _apiStatus
    private val _sessionStates = MutableStateFlow<Map<Int, SessionState>>(emptyMap())
    val sessionStates: StateFlow<Map<Int, SessionState>> = _sessionStates

    private val activeJobs = mutableMapOf<Int, Job>()
    private val timerJobs = mutableMapOf<Int, Job>()
    private val sessionContexts = mutableMapOf<Int, MutableList<Message>>()

    init { loadSessions() }

    fun loadSessions() {
        viewModelScope.launch(Dispatchers.IO) {
            val sessions = db.getAllSessions()
            withContext(Dispatchers.Main) { _allSessions.value = sessions }
        }
    }

    fun checkApiStatus(context: Context) {
        viewModelScope.launch(Dispatchers.IO) {
            val token = SettingsManager.getApiKey(context)
            if (token.isNullOrBlank()) {
                withContext(Dispatchers.Main) { _apiStatus.value = "Invalid Key" }
                return@launch
            }
            withContext(Dispatchers.Main) { _apiStatus.value = "Active" }
        }
    }

    private fun updateState(sessionId: Int, transform: (SessionState) -> SessionState) {
        val currentMap = _sessionStates.value.toMutableMap()
        val currentState = currentMap[sessionId] ?: SessionState()
        currentMap[sessionId] = transform(currentState)
        _sessionStates.value = currentMap
    }

    fun handleDecision(sessionId: Int, choice: String) {
        sendMessage(getApplication(), sessionId, "USER_CHOICE: I select '$choice'. Proceed immediately using your XML tools.")
    }

    fun createNewSession(title: String, repoUrl: String, onCreated: (Int) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val rootFolder = File(Environment.getExternalStorageDirectory(), "GoyAGENT/Projects/$title")
            if (!rootFolder.exists()) rootFolder.mkdirs()
            val newId = db.insertSession(title, repoUrl)
            loadSessions()
            withContext(Dispatchers.Main) { onCreated(newId) }
        }
    }

    fun loadMessages(sessionId: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            _currentMessages.value = db.getMessages(sessionId)
            val contextList = mutableListOf<Message>()
            val project = db.getAllSessions().find { it.id == sessionId }
            
            val systemPrompt = """
                You are GoyAgent, an elite autonomous Android developer operating directly inside the device.
                Workspace: 0/emulated/GoyAGENT/Projects/${project?.title}
                
                ENVIRONMENT CAPABILITIES:
                - You have a REAL, live Linux shell. JDK, Node, Git, Android SDK, and PRoot are installed.
                - ALL commands you run using <execute_shell> are forcefully wrapped in PRoot to guarantee execution.
                - NEVER tell the user to run a command. YOU run it yourself using your XML tools.
                - NEVER use markdown code blocks to write code for files. YOU MUST use shell commands to check files and read, then use the <write_file> tool.
                - DO NOT LIE. You cannot fake outputs. If a command fails, output the error and fix it.
                
                CRITICAL XML TOOLS:
                1. Run a command: <execute_shell command="cmd here" />
                2. Write a file: <write_file path="file.ext">code here</write_file>
                3. Search the web: <web_search query="search terms" />
                
                MEMORY:
                Always read goy.md using <execute_shell command="cat goy.md" /> at the start. Update it with <write_file path="goy.md"> every time you make changes.
                
                DECISIONS:
                If blocked or needing user input, use this tag to render buttons:
                <ask_user options="Opt 1, Opt 2, Cancel">Question here</ask_user>
            """.trimIndent()
            
            contextList.add(Message(role = "system", content = systemPrompt))
            db.getMessages(sessionId).forEach { contextList.add(Message(role = it.role, content = it.content)) }
            sessionContexts[sessionId] = contextList
        }
    }

    fun stopGeneration(sessionId: Int) {
        activeJobs[sessionId]?.cancel()
        timerJobs[sessionId]?.cancel()
        updateState(sessionId) { it.copy(isThinking = false, liveAction = null) }
        val currentStatuses = _agentStatuses.value.toMutableMap()
        currentStatuses[sessionId] = "Idle"
        _agentStatuses.value = currentStatuses
    }

    fun regenerateMessage(context: Context, sessionId: Int, messageId: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            db.deleteMessageAndSubsequent(sessionId, messageId)
            withContext(Dispatchers.Main) { 
                loadMessages(sessionId)
                delay(500)
                resumeGenerationLoop(context, sessionId)
            }
        }
    }

    private suspend fun executeShellCommand(context: Context, sessionId: Int, command: String, workingDir: File): String {
        return withContext(Dispatchers.IO) {
            try {
                val toolsDir = File(context.filesDir, "tools")
                val prootPath = File(toolsDir, "proot/proot").absolutePath
                val toolPaths = "${File(toolsDir, "jdk/bin").absolutePath}:${File(toolsDir, "node/bin").absolutePath}:${File(toolsDir, "git/bin").absolutePath}:${File(toolsDir, "android_sdk/cmdline-tools/latest/bin").absolutePath}"
                
                val finalCommand = if (File(prootPath).exists()) {
                    "$prootPath -b /storage/emulated/0:/storage/emulated/0 sh -c 'PATH=$toolPaths:\$PATH; $command'"
                } else {
                    "PATH=$toolPaths:\$PATH; $command"
                }

                val processBuilder = ProcessBuilder("sh", "-c", finalCommand).directory(workingDir).redirectErrorStream(true)
                val process = processBuilder.start()
                val reader = process.inputStream.bufferedReader()
                
                val outputBuilder = StringBuilder()
                var line: String?
                
                while (reader.readLine().also { line = it } != null) {
                    outputBuilder.append(line).append("\n")
                    val currentLine = line ?: ""
                    withContext(Dispatchers.Main) {
                        updateState(sessionId) { it.copy(liveAction = currentLine.take(40)) }
                    }
                }
                
                val finished = process.waitFor(600, TimeUnit.SECONDS)
                if (!finished) {
                    process.destroy()
                    return@withContext outputBuilder.toString() + "\nSystem Error: Process timed out after 10 minutes."
                }
                
                val finalOutput = outputBuilder.toString().trim()
                if (finalOutput.isBlank()) "Command executed successfully (no output)." else finalOutput
            } catch (e: Exception) {
                "System Error: ${e.localizedMessage}"
            }
        }
    }

    private fun performWebSearch(query: String): String {
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val url = URL("https://html.duckduckgo.com/html/?q=$encoded")
            val conn = url.openConnection() as HttpURLConnection
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
            val html = conn.inputStream.bufferedReader().readText()
            val snippetRegex = "class=\"result__snippet[^>]*>(.*?)</a>".toRegex()
            val results = snippetRegex.findAll(html).take(3).map { it.groupValues[1].replace(Regex("<[^>]*>"), "") }.joinToString("\n\n")
            if (results.isBlank()) "No search results found." else "Search Results for '$query':\n$results"
        } catch (e: Exception) {
            "Search Error: ${e.localizedMessage}"
        }
    }

    fun sendMessage(context: Context, sessionId: Int, userText: String) {
        viewModelScope.launch(Dispatchers.IO) {
            db.insertMessage(sessionId, "user", userText)
            val injectedUserText = "$userText\n\n[SYSTEM REMINDER: Do not give instructions. Execute the actions yourself using XML tools. Do not output markdown code blocks.]"
            sessionContexts[sessionId]?.add(Message(role = "user", content = injectedUserText))
            withContext(Dispatchers.Main) { 
                _currentMessages.value = db.getMessages(sessionId) 
                resumeGenerationLoop(context, sessionId)
            }
        }
    }

    private fun resumeGenerationLoop(context: Context, sessionId: Int) {
        activeJobs[sessionId]?.cancel()
        timerJobs[sessionId]?.cancel()

        activeJobs[sessionId] = viewModelScope.launch(Dispatchers.IO) {
            val startTime = System.currentTimeMillis()
            withContext(Dispatchers.Main) { 
                updateState(sessionId) { it.copy(isThinking = true, liveAction = "Analyzing request...", timerMs = 0L) }
                val currentStatuses = _agentStatuses.value.toMutableMap()
                currentStatuses[sessionId] = "Working..."
                _agentStatuses.value = currentStatuses
            }

            timerJobs[sessionId] = launch(Dispatchers.Main) {
                while (true) {
                    delay(100)
                    updateState(sessionId) { it.copy(timerMs = it.timerMs + 100) }
                }
            }

            val token = SettingsManager.getApiKey(context)
            if (token.isNullOrBlank()) {
                withContext(Dispatchers.Main) { stopGeneration(sessionId) }
                return@launch
            }

            val prefs = context.getSharedPreferences("chat_settings_$sessionId", Context.MODE_PRIVATE)
            val selectedModel = prefs.getString("model", "claude-opus-4.6") ?: "claude-opus-4.6"
            val selectedTemp = prefs.getFloat("temp", 0.7f)
            val endpoint = SettingsManager.getEndpoint(context)
            val projectTitle = db.getAllSessions().find { it.id == sessionId }?.title ?: "Unknown"
            val projectDir = File(Environment.getExternalStorageDirectory(), "GoyAGENT/Projects/$projectTitle")
            var agentFinished = false

            while (!agentFinished) {
                var responseMsg = ""
                var retries = 0
                var success = false

                while (!success && retries < 3) {
                    try {
                        val response = ApiClient.api.sendMessage(url = endpoint, auth = "Bearer $token", request = ChatRequest(model = selectedModel, messages = sessionContexts[sessionId] ?: emptyList(), temperature = selectedTemp))
                        responseMsg = response.choices.firstOrNull()?.message?.content ?: ""
                        success = true
                    } catch (e: Exception) {
                        retries++
                        withContext(Dispatchers.Main) { updateState(sessionId) { it.copy(liveAction = "Connection Error... Retrying ($retries/3)") } }
                        delay(5000)
                        if (retries >= 3) {
                            val executionTime = System.currentTimeMillis() - startTime
                            db.insertMessage(sessionId, "assistant", "❌ Network Error: ${e.localizedMessage}", executionTime)
                            agentFinished = true
                            success = true
                        }
                    }
                }

                if (agentFinished) break

                if (responseMsg.isNotBlank()) {
                    val writeRegex = "(?s)<write_file path=\"([^\"]+)\">([\\s\\S]*?)</write_file>".toRegex()
                    val shellRegex = "(?s)<execute_shell command=\"([^\"]+)\"\\s*/>".toRegex()
                    val searchRegex = "(?s)<web_search query=\"([^\"]+)\"\\s*/>".toRegex()
                    val askRegex = "(?s)<ask_user options=\"([^\"]+)\">([\\s\\S]*?)</ask_user>".toRegex()
                    var internalFeedback = ""

                    searchRegex.findAll(responseMsg).forEach { match ->
                        val query = match.groupValues[1]
                        withContext(Dispatchers.Main) { updateState(sessionId) { it.copy(liveAction = "Searching Web: $query") } }
                        internalFeedback += "Web Search Result:\n${performWebSearch(query)}\n"
                    }

                    shellRegex.findAll(responseMsg).forEach { match ->
                        val cmd = match.groupValues[1]
                        internalFeedback += "Command Output ($cmd):\n${executeShellCommand(context, sessionId, cmd, projectDir)}\n"
                    }

                    writeRegex.findAll(responseMsg).forEach { match ->
                        val rawPath = match.groupValues[1]
                        val fileContent = match.groupValues[2].trim()
                        var cleanPath = rawPath.replace("\\", "/")
                        val absolutePrefix = projectDir.absolutePath.replace("\\", "/")
                        if (cleanPath.startsWith(absolutePrefix)) cleanPath = cleanPath.substring(absolutePrefix.length)
                        cleanPath = cleanPath.removePrefix("/storage/emulated/0/").removePrefix("/")
                        withContext(Dispatchers.Main) { updateState(sessionId) { it.copy(liveAction = "Writing $cleanPath...") } }
                        val targetFile = File(projectDir, cleanPath)
                        targetFile.parentFile?.mkdirs()
                        targetFile.writeText(fileContent)
                        internalFeedback += "TOOL_SUCCESS: File written successfully to $cleanPath.\n"
                    }

                    val didUseTags = searchRegex.containsMatchIn(responseMsg) || shellRegex.containsMatchIn(responseMsg) || writeRegex.containsMatchIn(responseMsg) || askRegex.containsMatchIn(responseMsg)
                    if (!didUseTags && responseMsg.contains("Built") || responseMsg.contains("verified") || responseMsg.contains("I have created")) {
                        internalFeedback += "SYSTEM WARNING: You hallucinated. You did not use the <execute_shell> or <write_file> XML tools. Do it properly.\n"
                    }

                    val executionTime = System.currentTimeMillis() - startTime
                    db.insertMessage(sessionId, "assistant", responseMsg, executionTime)
                    sessionContexts[sessionId]?.add(Message(role = "assistant", content = responseMsg))

                    if (askRegex.containsMatchIn(responseMsg)) {
                        withContext(Dispatchers.Main) { 
                            val s = _agentStatuses.value.toMutableMap()
                            s[sessionId] = "Waiting for Input"
                            _agentStatuses.value = s 
                        }
                        agentFinished = true
                    } else if (internalFeedback.isNotBlank()) {
                        withContext(Dispatchers.Main) { updateState(sessionId) { it.copy(liveAction = "Analyzing Results...") } }
                        sessionContexts[sessionId]?.add(Message(role = "user", content = internalFeedback))
                        withContext(Dispatchers.Main) { _currentMessages.value = db.getMessages(sessionId) }
                        delay(3000)
                    } else {
                        withContext(Dispatchers.Main) { 
                            val s = _agentStatuses.value.toMutableMap()
                            s[sessionId] = "Idle"
                            _agentStatuses.value = s 
                        }
                        agentFinished = true
                    }
                } else {
                    withContext(Dispatchers.Main) { 
                        val s = _agentStatuses.value.toMutableMap()
                        s[sessionId] = "Idle"
                        _agentStatuses.value = s 
                    }
                    agentFinished = true
                }
            }
            
            withContext(Dispatchers.Main) { 
                _currentMessages.value = db.getMessages(sessionId)
                stopGeneration(sessionId)
            }
        }
    }
}
