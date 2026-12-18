package dev.paritto.spoken

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.paritto.spoken.polish.InputKind
import dev.paritto.spoken.polish.PolishError
import dev.paritto.spoken.polish.PolishResult
import dev.paritto.spoken.polish.Polisher
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

sealed interface PolishUiState {
    data object Loading : PolishUiState
    data class Done(val text: String) : PolishUiState
    data class Failed(val error: PolishError) : PolishUiState
}

/** 整形は1回だけ走らせる。画面回転ではやり直さない。閉じて ViewModel が破棄されるとキャンセルされる。 */
class PolishViewModel(private val polisher: Polisher, private val original: String) : ViewModel() {
    var state by mutableStateOf<PolishUiState>(PolishUiState.Loading)
        private set
    private var job: Job? = null

    init {
        start()
    }

    fun retry() = start()

    private fun start() {
        job?.cancel()
        state = PolishUiState.Loading
        job = viewModelScope.launch {
            state = when (val result = polisher.polish(original, InputKind.SELECTED_TEXT)) {
                is PolishResult.Success -> PolishUiState.Done(result.text)
                is PolishResult.Failure -> PolishUiState.Failed(result.error)
            }
        }
    }
}
