package dev.paritto.spoken.polish

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PromptBuilderTest {
    @Test
    fun speechUsesSpeechIntro() {
        val p = PromptBuilder.buildSystemPrompt(DefaultPrompt.TEMPLATE, "", InputKind.SPEECH)
        assertTrue(p.startsWith(DefaultPrompt.INTRO_SPEECH + "\n\n# 絶対ルール"))
        assertFalse(p.contains(DefaultPrompt.INTRO_SELECTED_TEXT))
        assertFalse(p.contains("{{"))
    }

    @Test
    fun selectedTextUsesSelectedTextIntro() {
        val p = PromptBuilder.buildSystemPrompt(DefaultPrompt.TEMPLATE, "", InputKind.SELECTED_TEXT)
        assertTrue(p.startsWith(DefaultPrompt.INTRO_SELECTED_TEXT + "\n\n# 絶対ルール"))
        assertFalse(p.contains(DefaultPrompt.INTRO_SPEECH))
    }

    @Test
    fun glossaryDropsBlankAndCommentLinesAndTrims() {
        val glossary = "  TMAX → tmux  \n\n# コメント\n   # 字下げしたコメント\n\t github → GitHub\n   \n"
        val p = PromptBuilder.buildSystemPrompt("{{用語リスト}}", glossary, InputKind.SPEECH)
        assertEquals("TMAX → tmux\ngithub → GitHub", p)
    }

    @Test
    fun emptyGlossaryBecomesNone() {
        assertEquals("(なし)", PromptBuilder.buildSystemPrompt("{{用語リスト}}", "", InputKind.SPEECH))
        assertEquals("(なし)", PromptBuilder.buildSystemPrompt("{{用語リスト}}", "\n# だけ\n  \n", InputKind.SPEECH))
    }

    @Test
    fun insertedTextIsNotSubstitutedAgain() {
        // 用語リストの中にプレースホルダと同じ文字があっても、冒頭は再び置き換わらない
        val p = PromptBuilder.buildSystemPrompt("A {{用語リスト}} B {{冒頭}}", "{{冒頭}} → x", InputKind.SPEECH)
        assertEquals("A {{冒頭}} → x B " + DefaultPrompt.INTRO_SPEECH, p)
    }

    @Test
    fun dollarAndBackslashSurvive() {
        val p = PromptBuilder.buildSystemPrompt("{{用語リスト}}", "\$1 → \\1 \${x} \\\$", InputKind.SPEECH)
        assertEquals("\$1 → \\1 \${x} \\\$", p)
    }

    @Test
    fun placeholdersCanAppearTwice() {
        val p = PromptBuilder.buildSystemPrompt("{{用語リスト}}|{{用語リスト}}", "a → b", InputKind.SPEECH)
        assertEquals("a → b|a → b", p)
    }
}
