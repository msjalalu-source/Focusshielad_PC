import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.example.ui.MainScreen
import com.example.ui.MainViewModel
import com.example.ui.theme.FocusShieldTheme

fun main() = application {
    val viewModel = remember { MainViewModel() }
    Window(
        onCloseRequest = ::exitApplication,
        title = "Focus Shield",
        state = rememberWindowState(width = 520.dp, height = 860.dp)
    ) {
        FocusShieldTheme {
            MainScreen(viewModel)
        }
    }
}
