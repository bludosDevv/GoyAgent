package com.bludos.goyagent

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class Screen { Dashboard, Session }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge() 

        try {
            val serviceIntent = Intent(this, AgentService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }

        val googleSansFamily = FontFamily(
            Font(R.font.google_sans_regular, FontWeight.Normal),
            Font(R.font.google_sans_medium, FontWeight.Medium),
            Font(R.font.google_sans_bold, FontWeight.Bold)
        )

        val appTypography = Typography(
            displayLarge = Typography().displayLarge.copy(fontFamily = googleSansFamily),
            displayMedium = Typography().displayMedium.copy(fontFamily = googleSansFamily),
            displaySmall = Typography().displaySmall.copy(fontFamily = googleSansFamily),
            headlineLarge = Typography().headlineLarge.copy(fontFamily = googleSansFamily),
            headlineMedium = Typography().headlineMedium.copy(fontFamily = googleSansFamily),
            headlineSmall = Typography().headlineSmall.copy(fontFamily = googleSansFamily),
            titleLarge = Typography().titleLarge.copy(fontFamily = googleSansFamily),
            titleMedium = Typography().titleMedium.copy(fontFamily = googleSansFamily),
            titleSmall = Typography().titleSmall.copy(fontFamily = googleSansFamily),
            bodyLarge = Typography().bodyLarge.copy(fontFamily = googleSansFamily),
            bodyMedium = Typography().bodyMedium.copy(fontFamily = googleSansFamily),
            bodySmall = Typography().bodySmall.copy(fontFamily = googleSansFamily),
            labelLarge = Typography().labelLarge.copy(fontFamily = googleSansFamily),
            labelMedium = Typography().labelMedium.copy(fontFamily = googleSansFamily),
            labelSmall = Typography().labelSmall.copy(fontFamily = googleSansFamily)
        )

        setContent {
            val developerPurpleScheme = darkColorScheme(
                primary = Color(0xFFBB86FC), onPrimary = Color(0xFF381E72),
                primaryContainer = Color(0xFF4F378B), onPrimaryContainer = Color(0xFFEADDFF),
                surface = Color(0xFF1E1B2E), background = Color(0xFF121212),
                surfaceVariant = Color(0xFF332D41), onSurfaceVariant = Color(0xFFCAC4D0)
            )

            MaterialTheme(colorScheme = developerPurpleScheme, typography = appTypography) {
                val context = LocalContext.current
                var isOnline by remember { mutableStateOf(EnvironmentManager.isOnline(context)) }
                var isSetupComplete by remember { mutableStateOf(EnvironmentManager.isRequiredSetupComplete(context)) }
                
                LaunchedEffect(Unit) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
                        }
                    }
                    
                    while(true) {
                        isOnline = EnvironmentManager.isOnline(context)
                        delay(2000)
                    }
                }

                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    if (!isOnline) {
                        NetworkBlockerScreen()
                    } else if (!isSetupComplete) {
                        BootstrapperScreen { isSetupComplete = true }
                    } else {
                        MainAppContent()
                    }
                }
            }
        }
    }
}

@Composable
fun NetworkBlockerScreen() {
    Column(modifier = Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(Icons.Rounded.Warning, contentDescription = null, modifier = Modifier.size(80.dp), tint = MaterialTheme.colorScheme.error)
        Spacer(Modifier.height(24.dp))
        Text("No Internet Connection", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
        Spacer(Modifier.height(12.dp))
        Text("GoyAgent requires an active internet connection to communicate with the LLM API and download toolchains. The app is locked until connectivity is restored.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
fun BootstrapperScreen(onComplete: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val log by EnvironmentManager.installLog.collectAsState()
    var isInstalling by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
        Text("Environment Setup", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(16.dp))
        Text("Core development tools (JDK, Node.js) are missing from your isolated Android environment. Installing them is required to prevent the AI from hallucinating build outputs.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground)
        
        Spacer(Modifier.height(24.dp))
        
        Surface(modifier = Modifier.fillMaxWidth().height(250.dp), shape = RoundedCornerShape(12.dp), color = Color.Black) {
            Text(log.ifBlank { "Ready to execute bootstrap sequence..." }, color = Color(0xFF00FF00), fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.padding(16.dp).verticalScroll(rememberScrollState()))
        }

        Spacer(Modifier.height(24.dp))

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = onComplete, enabled = !isInstalling) {
                Text("Skip (Will Break IDE)", color = MaterialTheme.colorScheme.error)
            }
            Button(onClick = {
                isInstalling = true
                scope.launch {
                    EnvironmentManager.toolchains.filter { it.type == "Required" }.forEach { tool ->
                        EnvironmentManager.installTool(context, tool)
                    }
                    onComplete()
                }
            }, enabled = !isInstalling) {
                Text("Install Required Tools")
            }
        }
    }
}

@Composable
fun MainAppContent() {
    var currentScreen by remember { mutableStateOf(Screen.Dashboard) }
    var currentSessionId by remember { mutableStateOf<Int?>(null) }
    val viewModel: AgentViewModel = viewModel()

    AnimatedContent(
        targetState = currentScreen,
        transitionSpec = {
            if (targetState == Screen.Session) {
                (slideInHorizontally { it } + fadeIn()).togetherWith(slideOutHorizontally { -it } + fadeOut())
            } else {
                (slideInHorizontally { -it } + fadeIn()).togetherWith(slideOutHorizontally { it } + fadeOut())
            }
        }, label = ""
    ) { screen ->
        when (screen) {
            Screen.Dashboard -> DashboardScreen(viewModel) { 
                currentSessionId = it
                currentScreen = Screen.Session 
            }
            Screen.Session -> {
                BackHandler { currentScreen = Screen.Dashboard }
                if (currentSessionId != null) { 
                    SessionScreen(currentSessionId!!, viewModel) { currentScreen = Screen.Dashboard } 
                }
            }
        }
    }
}
