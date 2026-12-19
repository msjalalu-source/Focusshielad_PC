import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Shield
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.example.data.AppRepository
import com.example.enforce.Enforcer
import com.example.ui.MainScreen
import com.example.ui.MainViewModel
import com.example.ui.theme.FocusShieldTheme
import kotlinx.coroutines.delay
import java.io.File
import java.io.RandomAccessFile

private var lockKeeper: Any? = null

private fun appDataDir(): File {
    val dir = File(System.getenv("APPDATA") ?: System.getProperty("user.home"), "FocusShield")
    dir.mkdirs()
    return dir
}

private fun acquireSingleInstance(startHidden: Boolean): Boolean {
    return try {
        val dir = appDataDir()
        val raf = RandomAccessFile(File(dir, "app.lock"), "rw")
        val lock = raf.channel.tryLock()
        if (lock == null) {
            raf.close()
            if (!startHidden) File(dir, "show.flag").writeText("1")
            false
        } else {
            lockKeeper = Pair(raf, lock)
            true
        }
    } catch (_: Exception) {
        true
    }
}

fun main(args: Array<String>) {
    val startHidden = args.contains("--tray")
    if (!acquireSingleInstance(startHidden)) return

    application {
        val viewModel = remember {
            MainViewModel().also { Enforcer(AppRepository.getInstance(), it.viewModelScope).start() }
        }
        var windowVisible by remember { mutableStateOf(!startHidden) }

        LaunchedEffect(Unit) {
            val flag = File(appDataDir(), "show.flag")
            while (true) {
                if (flag.exists()) {
                    try { flag.delete() } catch (_: Exception) {}
                    windowVisible = true
                }
                delay(1000)
            }
        }

        Tray(
            icon = rememberVectorPainter(Icons.Filled.Shield),
            tooltip = "Focus Shield",
            onAction = { windowVisible = true }
        ) {
            Item("Open Focus Shield", onClick = { windowVisible = true })
        }

        Window(
            visible = windowVisible,
            onCloseRequest = { windowVisible = false },
            title = "Focus Shield",
            state = rememberWindowState(width = 520.dp, height = 860.dp)
        ) {
            FocusShieldTheme {
                MainScreen(viewModel)
            }
        }
    }
}
