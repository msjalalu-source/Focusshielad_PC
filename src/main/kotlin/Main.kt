import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.example.ui.theme.BgDark
import com.example.ui.theme.FocusShieldTheme

fun main() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "Focus Shield",
        state = rememberWindowState(width = 1000.dp, height = 720.dp)
    ) {
        FocusShieldTheme {
            Column(
                modifier = Modifier.fillMaxSize().background(BgDark).padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("Focus Shield", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
                Text("PC version - theme step OK", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = {}, modifier = Modifier.padding(top = 16.dp)) { Text("Test button") }
            }
        }
    }
}
