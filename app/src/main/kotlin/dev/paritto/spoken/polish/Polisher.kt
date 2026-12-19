package dev.paritto.spoken.polish

import dev.paritto.spoken.settings.KeyRead
import dev.paritto.spoken.settings.SettingsRepository
import kotlinx.coroutines.flow.first

/** 設定（キー・モデル・プロンプト・用語リスト）と PolishClient をつなぐ。 */
class Polisher(
    private val settings: SettingsRepository,
    private val client: PolishClient,
) {
    suspend fun polish(text: String, kind: InputKind): PolishResult {
        if (text.isBlank()) return PolishResult.Failure(PolishError.EmptyResult)
        val key = when (val read = settings.readOpenRouterKey()) {
            is KeyRead.Found -> read.key
            KeyRead.Missing -> return PolishResult.Failure(PolishError.MissingKey)
            KeyRead.Unreadable -> return PolishResult.Failure(PolishError.KeyUnreadable)
        }
        val current = settings.settings.first()
        val prompt = PromptBuilder.buildSystemPrompt(current.prompt, current.glossary, kind)
        return client.polish(key, current.model, prompt, text)
    }
}
