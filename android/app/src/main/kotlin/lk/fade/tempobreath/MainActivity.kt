package lk.fade.tempobreath

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import lk.fade.tempobreath.ui.SessionViewModel
import lk.fade.tempobreath.ui.navigation.TempoBreathNavHost
import lk.fade.tempobreath.ui.theme.TempoBreathTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val appContainer = (application as TempoBreathApplication).container
        setContent {
            TempoBreathTheme {
                val sessionViewModel: SessionViewModel = viewModel(
                    factory = SessionViewModel.Factory(appContainer),
                )
                TempoBreathNavHost(viewModel = sessionViewModel)
            }
        }
    }
}
