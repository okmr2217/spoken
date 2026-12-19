package dev.paritto.spoken

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.paritto.spoken.polish.DefaultPrompt
import dev.paritto.spoken.settings.AppSettings
import dev.paritto.spoken.settings.KeyState
import dev.paritto.spoken.settings.SettingsRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

enum class SettingsNotice { KEY_SAVED, KEY_DELETED, SETTINGS_SAVED, KEY_SAVE_FAILED, KEY_DELETE_FAILED, SETTINGS_SAVE_FAILED }

/**
 * 入力中のキーは、ここ（メモリ）にだけ置く。SavedStateHandle や savedInstanceState には入れない。
 * 平文のキーを含むので、data class にはしない。
 */
class SettingsViewModel(private val repository: SettingsRepository) : ViewModel() {
    var keyInput by mutableStateOf("")
        private set
    var keyState by mutableStateOf<KeyState?>(null)
        private set
    var model by mutableStateOf("")
        private set
    var prompt by mutableStateOf("")
        private set
    var glossary by mutableStateOf("")
        private set
    var notice by mutableStateOf<SettingsNotice?>(null)
        private set
    private var saved by mutableStateOf<AppSettings?>(null)

    val loaded: Boolean get() = saved != null
    val isDirty: Boolean
        get() = saved?.let { it.model != model || it.prompt != prompt || it.glossary != glossary } ?: false

    init {
        viewModelScope.launch {
            apply(repository.settings.first())
        }
        viewModelScope.launch {
            repository.openRouterKeyState.collect { keyState = it }
        }
    }

    private fun apply(s: AppSettings) {
        model = s.model
        prompt = s.prompt
        glossary = s.glossary
        saved = s
    }

    fun onKeyInput(value: String) { keyInput = value; notice = null }
    fun onModel(value: String) { model = value; notice = null }
    fun onPrompt(value: String) { prompt = value; notice = null }
    fun onGlossary(value: String) { glossary = value; notice = null }
    fun resetPrompt() { onPrompt(DefaultPrompt.TEMPLATE) }

    fun saveKey() {
        val input = keyInput
        viewModelScope.launch {
            notice = try {
                repository.saveOpenRouterKey(input)
                keyInput = ""
                SettingsNotice.KEY_SAVED
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                SettingsNotice.KEY_SAVE_FAILED
            }
        }
    }

    fun deleteKey() {
        viewModelScope.launch {
            notice = try {
                repository.clearOpenRouterKey()
                SettingsNotice.KEY_DELETED
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                SettingsNotice.KEY_DELETE_FAILED
            }
        }
    }

    fun saveSettings() {
        val m = model
        val p = prompt
        val g = glossary
        viewModelScope.launch {
            notice = try {
                repository.saveSettings(m, p, g)
                // 空にした項目は、既定値に戻った状態を表示する
                apply(repository.settings.first())
                SettingsNotice.SETTINGS_SAVED
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                SettingsNotice.SETTINGS_SAVE_FAILED
            }
        }
    }
}
