package ua.kpi.transformer

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.viewmodel.compose.viewModel
import ua.kpi.transformer.ui.TransformerApp
import ua.kpi.transformer.viewmodel.TransformerViewModel
import ua.kpi.transformer.viewmodel.NetworkViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Color(0xFF166B50), secondary = Color(0xFF52634E))) {
                val vm: TransformerViewModel = viewModel()
                val network: NetworkViewModel = viewModel()
                TransformerApp(vm, network)
            }
        }
    }
}
