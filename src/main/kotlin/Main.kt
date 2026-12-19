import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Shield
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

fun main() = application {
    val viewModel = remember {
        MainViewModel().also { Enforcer(AppRepository.getInstance(), it.viewModelScope).start() }
    }
    var windowVisible by remember { mutableStateOf(true) }

    Tray(
        icon = rememberVectorPainter(Icons.Filled.Shield),
        tooltip = "Focus Shield",
        onAction = { windowVisible = true }
    )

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
