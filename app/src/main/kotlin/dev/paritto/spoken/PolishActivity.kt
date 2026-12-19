package dev.paritto.spoken

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.paritto.spoken.polish.restoreOuterWhitespace
import dev.paritto.spoken.ui.PolishScreen
import dev.paritto.spoken.ui.SpokenTheme

/** ほかのアプリで選んだ文字を整形する小窓（ACTION_PROCESS_TEXT）。閉じ方は、置き換える以外はすべて RESULT_CANCELED。 */
class PolishActivity : ComponentActivity() {
    private var original: String = ""
    private val viewModel: PolishViewModel by viewModels {
        viewModelFactory {
            initializer { PolishViewModel((application as SpokenApp).polisher, original) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        val text = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
        if (text.isNullOrBlank()) {
            finish()
            return
        }
        original = text
        val canReplace = !intent.getBooleanExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false) &&
            callingActivity != null
        enableEdgeToEdge()
        setContent {
            SpokenTheme {
                PolishScreen(
                    state = viewModel.state,
                    canReplace = canReplace,
                    onReplace = ::replaceWith,
                    onCopy = ::copyAndFinish,
                    onRetry = viewModel::retry,
                    onOpenSettings = ::openSettings,
                    onClose = ::finish,
                )
            }
        }
    }

    private fun replaceWith(result: String) {
        val replaced = restoreOuterWhitespace(original, result)
        setResult(RESULT_OK, Intent().putExtra(Intent.EXTRA_PROCESS_TEXT, replaced))
        finish()
    }

    private fun copyAndFinish(result: String) {
        // EXTRA_IS_SENSITIVE は付けない。確認のトーストは Android 13 以降ではシステムが出す。
        getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText(null, result))
        finish()
    }

    private fun openSettings() {
        // この小窓は元のアプリのタスクにいるので、設定は自分のタスクで開き、小窓は残す
        startActivity(Intent(this, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
