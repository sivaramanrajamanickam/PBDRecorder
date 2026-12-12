package app.pbdrecorder

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.pbdrecorder.ui.ClassScreen
import app.pbdrecorder.ui.CrashDialog
import app.pbdrecorder.ui.CrashesScreen
import app.pbdrecorder.ui.HomeScreen
import app.pbdrecorder.ui.PbdTheme
import app.pbdrecorder.ui.SettingsScreen
import app.pbdrecorder.ui.YearScreen

sealed interface Screen {
    data object Home : Screen
    data class Year(val id: Long) : Screen
    data class Class(val id: Long) : Screen
    data object Settings : Screen
    data object Crashes : Screen
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val pendingCrash = CrashReporter.takePending(this)
        setContent {
            PbdTheme {
                val stack = remember { mutableStateListOf<Screen>(Screen.Home) }
                var crash by remember { mutableStateOf(pendingCrash) }
                var forward by remember { mutableStateOf(true) }
                val nav = remember {
                    Nav(
                        push = { forward = true; stack.add(it) },
                        back = { if (stack.size > 1) { forward = false; stack.removeAt(stack.lastIndex) } },
                    )
                }
                BackHandler(enabled = stack.size > 1) { nav.back() }

                AnimatedContent(
                    targetState = stack.last(),
                    transitionSpec = {
                        if (forward) (slideInHorizontally { it / 3 } + fadeIn()) togetherWith (slideOutHorizontally { -it / 6 } + fadeOut())
                        else (slideInHorizontally { -it / 6 } + fadeIn()) togetherWith (slideOutHorizontally { it / 3 } + fadeOut())
                    },
                    label = "nav",
                ) { screen ->
                    when (screen) {
                        Screen.Home -> HomeScreen(nav)
                        is Screen.Year -> YearScreen(screen.id, nav)
                        is Screen.Class -> ClassScreen(screen.id, nav)
                        Screen.Settings -> SettingsScreen(nav)
                        Screen.Crashes -> CrashesScreen(nav)
                    }
                }

                crash?.let { report ->
                    CrashDialog(report, onOpenAll = { crash = null; nav.push(Screen.Crashes) }, onDismiss = { crash = null })
                }
            }
        }
    }
}

class Nav(val push: (Screen) -> Unit, val back: () -> Unit)
