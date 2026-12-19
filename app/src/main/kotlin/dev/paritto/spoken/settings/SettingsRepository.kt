package dev.paritto.spoken.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.paritto.spoken.polish.DefaultPrompt
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException

/** モデル・プロンプト・用語リストの、実際に使う値（未保存なら既定値が入る）。 */
data class AppSettings(val model: String, val prompt: String, val glossary: String)

enum class KeyState { NOT_SET, SAVED, UNREADABLE }

sealed interface KeyRead {
    /** 平文のキー。toString に出さない。 */
    class Found(val key: String) : KeyRead {
        override fun toString() = "Found(***)"
    }

    data object Missing : KeyRead
    data object Unreadable : KeyRead
}

/**
 * 暗号と保存は、キーの名前（[openRouterKeyName]）を変えれば他のキーにも使い回せる。
 * 暗号処理はメインスレッドで行わない。
 */
class SettingsRepository(
    private val dataStore: DataStore<Preferences>,
    private val cipher: SecretCipher,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val openRouterKeyName = "secret_openrouter"
    private val modelKey = stringPreferencesKey("model")
    private val promptKey = stringPreferencesKey("prompt")
    private val glossaryKey = stringPreferencesKey("glossary")

    val settings: Flow<AppSettings> = dataStore.data.map { prefs ->
        AppSettings(
            model = prefs[modelKey] ?: DEFAULT_MODEL,
            prompt = prefs[promptKey] ?: DefaultPrompt.TEMPLATE,
            glossary = prefs[glossaryKey] ?: "",
        )
    }.distinctUntilChanged()

    val openRouterKeyState: Flow<KeyState> = dataStore.data.map { prefs ->
        when (val encrypted = prefs[stringPreferencesKey(openRouterKeyName)]) {
            null -> KeyState.NOT_SET
            else -> if (decryptOrNull(encrypted) != null) KeyState.SAVED else KeyState.UNREADABLE
        }
    }.distinctUntilChanged().flowOn(ioDispatcher)

    /** API を呼ぶときだけ使う。 */
    suspend fun readOpenRouterKey(): KeyRead = withContext(ioDispatcher) {
        val encrypted = dataStore.data.first()[stringPreferencesKey(openRouterKeyName)]
            ?: return@withContext KeyRead.Missing
        decryptOrNull(encrypted)?.let { KeyRead.Found(it) } ?: KeyRead.Unreadable
    }

    /** 前後の空白と改行を除いて、暗号文だけを保存する。空なら何もしない。 */
    suspend fun saveOpenRouterKey(key: String) {
        val trimmed = key.trim()
        if (trimmed.isEmpty()) return
        val encrypted = withContext(ioDispatcher) { cipher.encrypt(trimmed) }
        dataStore.edit { it[stringPreferencesKey(openRouterKeyName)] = encrypted }
    }

    suspend fun clearOpenRouterKey() {
        dataStore.edit { it.remove(stringPreferencesKey(openRouterKeyName)) }
    }

    /** 既定と同じ、または空白だけの項目は、保存せずに消す（既定値が後で変わったとき追従するため）。 */
    suspend fun saveSettings(model: String, prompt: String, glossary: String) {
        dataStore.edit { prefs ->
            val trimmedModel = model.trim()
            if (trimmedModel.isEmpty() || trimmedModel == DEFAULT_MODEL) {
                prefs.remove(modelKey)
            } else {
                prefs[modelKey] = trimmedModel
            }
            if (prompt.isBlank() || prompt.trim() == DefaultPrompt.TEMPLATE.trim()) {
                prefs.remove(promptKey)
            } else {
                prefs[promptKey] = prompt
            }
            if (glossary.isBlank()) prefs.remove(glossaryKey) else prefs[glossaryKey] = glossary
        }
    }

    private fun decryptOrNull(encrypted: String): String? = try {
        cipher.decrypt(encrypted)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    companion object {
        const val DEFAULT_MODEL = "google/gemini-3.5-flash-lite"
    }
}
