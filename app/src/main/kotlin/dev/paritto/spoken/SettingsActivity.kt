package dev.paritto.spoken

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.paritto.spoken.ui.SettingsScreen
import dev.paritto.spoken.ui.SpokenTheme

/** 設定画面。ランチャーには出さず、録音画面と整形の小窓から開く。 */
class SettingsActivity : ComponentActivity() {
    private val viewModel: SettingsViewModel by viewModels {
        viewModelFactory {
            initializer { SettingsViewModel((application as SpokenApp).settingsRepository) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SpokenTheme { SettingsScreen(viewModel) }
        }
    }
}
