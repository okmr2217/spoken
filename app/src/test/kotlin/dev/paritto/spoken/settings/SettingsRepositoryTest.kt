package dev.paritto.spoken.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import dev.paritto.spoken.polish.DefaultPrompt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.Base64

class FakeCipher : SecretCipher {
    var broken = false
    override fun encrypt(plain: String) = "enc:" + Base64.getEncoder().encodeToString(plain.reversed().toByteArray())
    override fun decrypt(encoded: String): String {
        check(!broken) { "cannot decrypt" }
        require(encoded.startsWith("enc:"))
        return String(Base64.getDecoder().decode(encoded.removePrefix("enc:"))).reversed()
    }
}

class SettingsRepositoryTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var scope: CoroutineScope
    private lateinit var store: DataStore<Preferences>
    private val cipher = FakeCipher()
    private lateinit var repo: SettingsRepository

    @Before
    fun setUp() {
        scope = CoroutineScope(Dispatchers.IO + Job())
        store = PreferenceDataStoreFactory.create(scope = scope) { tmp.newFile("settings.preferences_pb").also { it.delete() } }
        repo = SettingsRepository(store, cipher, Dispatchers.Unconfined)
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    private fun stored(): Map<String, Any> =
        runBlocking { store.data.first().asMap().mapKeys { it.key.name } }

    @Test
    fun defaults() = runBlocking {
        val s = repo.settings.first()
        assertEquals("google/gemini-3.5-flash-lite", s.model)
        assertEquals(DefaultPrompt.TEMPLATE, s.prompt)
        assertEquals("", s.glossary)
        assertEquals(KeyState.NOT_SET, repo.openRouterKeyState.first())
        assertEquals(KeyRead.Missing, repo.readOpenRouterKey())
    }

    @Test
    fun valuesEqualToDefaultAreNotStored() = runBlocking {
        repo.saveSettings(
            model = "  google/gemini-3.5-flash-lite \n",
            prompt = DefaultPrompt.TEMPLATE + "\n  ",
            glossary = "  \n",
        )
        assertTrue(stored().isEmpty())
    }

    @Test
    fun blankModelAndPromptRemoveStoredValues() = runBlocking {
        repo.saveSettings("other/model", "my prompt {{冒頭}}", "a → b")
        assertEquals(3, stored().size)
        repo.saveSettings("  ", "\n", "")
        assertTrue(stored().isEmpty())
        assertEquals("google/gemini-3.5-flash-lite", repo.settings.first().model)
    }

    @Test
    fun customValuesAreStoredAndRead() = runBlocking {
        repo.saveSettings(" other/model ", "my prompt {{冒頭}}\n{{用語リスト}}", "TMAX → tmux")
        val s = repo.settings.first()
        assertEquals(AppSettings("other/model", "my prompt {{冒頭}}\n{{用語リスト}}", "TMAX → tmux"), s)
    }

    @Test
    fun keyIsStoredOnlyAsCipherText() = runBlocking {
        repo.saveOpenRouterKey("  sk-or-v1-PLAINSECRET \n")
        val values = stored().values.map { it.toString() }
        assertEquals(1, values.size)
        assertFalse(values.single().contains("PLAINSECRET"))
        assertEquals(KeyState.SAVED, repo.openRouterKeyState.first())
        val read = repo.readOpenRouterKey() as KeyRead.Found
        assertEquals("sk-or-v1-PLAINSECRET", read.key)
        assertFalse(read.toString().contains("PLAINSECRET"))
    }

    @Test
    fun blankKeyIsIgnored() = runBlocking {
        repo.saveOpenRouterKey("  \n ")
        assertTrue(stored().isEmpty())
    }

    @Test
    fun clearRemovesKey() = runBlocking {
        repo.saveOpenRouterKey("abc")
        repo.clearOpenRouterKey()
        assertEquals(KeyState.NOT_SET, repo.openRouterKeyState.first())
        assertEquals(KeyRead.Missing, repo.readOpenRouterKey())
    }

    @Test
    fun undecryptableKeyIsUnreadableNotACrash() = runBlocking {
        repo.saveOpenRouterKey("abc")
        cipher.broken = true
        assertEquals(KeyState.UNREADABLE, repo.openRouterKeyState.first())
        assertEquals(KeyRead.Unreadable, repo.readOpenRouterKey())
        // 入れ直せば読める
        cipher.broken = false
        repo.saveOpenRouterKey("def")
        assertEquals("def", (repo.readOpenRouterKey() as KeyRead.Found).key)
    }
}
