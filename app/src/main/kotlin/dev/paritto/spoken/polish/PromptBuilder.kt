package dev.paritto.spoken.polish

enum class InputKind { SPEECH, SELECTED_TEXT }

object PromptBuilder {
    private val placeholders = Regex(
        Regex.escape(DefaultPrompt.INTRO_PLACEHOLDER) + "|" + Regex.escape(DefaultPrompt.GLOSSARY_PLACEHOLDER),
    )

    /**
     * 2つのプレースホルダを1回の走査で置き換える。
     * 差し込んだ文は再び走査されないので、中にプレースホルダと同じ文字があっても、`$` や `\` があっても壊れない。
     */
    fun buildSystemPrompt(template: String, glossary: String, kind: InputKind): String {
        val intro = when (kind) {
            InputKind.SPEECH -> DefaultPrompt.INTRO_SPEECH
            InputKind.SELECTED_TEXT -> DefaultPrompt.INTRO_SELECTED_TEXT
        }
        val glossaryText = normalizeGlossary(glossary)
        // ラムダ版の replace は、戻り値を文字どおりに差し込む（`$1` などを解釈しない）
        return placeholders.replace(template) { match ->
            if (match.value == DefaultPrompt.INTRO_PLACEHOLDER) intro else glossaryText
        }
    }

    /** 空行と `#` で始まる行を除き、各行の前後の空白を取る。残りが無ければ「(なし)」。 */
    fun normalizeGlossary(glossary: String): String =
        glossary.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .joinToString("\n")
            .ifEmpty { "(なし)" }
}
