package com.bludos.goyagent

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URL

data class Toolchain(
    val id: String,
    val name: String,
    val type: String,
    val downloadUrl: String,
    val extractDir: String
)

object EnvironmentManager {
    val toolchains = listOf(
        Toolchain("jdk21", "OpenJDK 21 (aarch64)", "Required", "https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.2%2B13/OpenJDK21U-jdk_aarch64_linux_hotspot_21.0.2_13.tar.gz", "jdk"),
        Toolchain("node20", "Node.js 20.x", "Required", "https://nodejs.org/dist/v20.11.1/node-v20.11.1-linux-arm64.tar.xz", "node"),
        Toolchain("proot", "PRoot Linux Subsystem", "Required", "https://github.com/termux/proot/releases/latest/download/proot-aarch64.tar.gz", "proot"),
        Toolchain("cmdline", "Android SDK Tools", "Required", "https://dl.google.com/android/repository/commandlinetools-linux-10406996_latest.zip", "android_sdk"),
        Toolchain("git", "Git Core", "Required", "https://github.com/termux/termux-packages/releases/latest/download/git.tar.gz", "git"),
        Toolchain("python3", "Python 3.11", "Optional", "https://github.com/termux/termux-packages/releases/latest/download/python.tar.gz", "python"),
        Toolchain("jdk8", "Java 8", "Deprecated", "", "jdk8")
    )

    private val _installLog = MutableStateFlow("")
    val installLog: StateFlow<String> = _installLog

    private val _downloadProgress = MutableStateFlow<Map<String, Float>>(emptyMap())
    val downloadProgress: StateFlow<Map<String, Float>> = _downloadProgress

    fun isOnline(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val net = cm.activeNetwork ?: return false
        val act = cm.getNetworkCapabilities(net) ?: return false
        return act.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun isRequiredSetupComplete(context: Context): Boolean {
        val toolsDir = File(context.filesDir, "tools")
        return File(toolsDir, "jdk").exists() && File(toolsDir, "proot").exists()
    }

    suspend fun installTool(context: Context, tool: Toolchain) {
        withContext(Dispatchers.IO) {
            try {
                val toolsDir = File(context.filesDir, "tools")
                if (!toolsDir.exists()) toolsDir.mkdirs()
                
                val archiveFile = File(toolsDir, "${tool.id}.archive")
                val targetDir = File(toolsDir, tool.extractDir)
                
                if (targetDir.exists()) {
                    val map = _downloadProgress.value.toMutableMap()
                    map[tool.id] = 1f
                    _downloadProgress.value = map
                    return@withContext
                }
                
                _installLog.value += "\nDownloading ${tool.name}..."
                
                val connection = URL(tool.downloadUrl).openConnection()
                connection.connect()
                val fileLength = connection.contentLength
                
                connection.inputStream.use { input ->
                    archiveFile.outputStream().use { output ->
                        val buffer = ByteArray(8192)
                        var downloaded = 0L
                        var bytes = input.read(buffer)
                        while (bytes >= 0) {
                            output.write(buffer, 0, bytes)
                            downloaded += bytes
                            if (fileLength > 0) {
                                val progress = downloaded.toFloat() / fileLength.toFloat()
                                val map = _downloadProgress.value.toMutableMap()
                                map[tool.id] = progress
                                _downloadProgress.value = map
                            }
                            bytes = input.read(buffer)
                        }
                    }
                }
                
                _installLog.value += "\nExtracting ${tool.name}..."
                
                val extCmd = when {
                    tool.downloadUrl.endsWith("zip") -> "unzip ${archiveFile.absolutePath} -d ${targetDir.absolutePath}"
                    tool.downloadUrl.endsWith("gz") -> "mkdir -p ${targetDir.absolutePath} && tar -xzf ${archiveFile.absolutePath} -C ${targetDir.absolutePath} --strip-components=1"
                    else -> "mkdir -p ${targetDir.absolutePath} && tar -xf ${archiveFile.absolutePath} -C ${targetDir.absolutePath} --strip-components=1"
                }
                
                val process = ProcessBuilder("sh", "-c", extCmd).redirectErrorStream(true).start()
                process.waitFor()
                archiveFile.delete()
                
                _installLog.value += "\n${tool.name} Installed."
            } catch (e: Exception) {
                _installLog.value += "\nError: ${e.message}"
            }
        }
    }
}
