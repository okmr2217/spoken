package dev.paritto.spoken.polish

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import dev.paritto.spoken.settings.FakeCipher
import dev.paritto.spoken.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PolisherTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var scope: CoroutineScope
    private lateinit var server: MockWebServer
    private lateinit var repo: SettingsRepository
    private lateinit var polisher: Polisher
    private val cipher = FakeCipher()

    @Before
    fun setUp() {
        scope = CoroutineScope(Dispatchers.IO + Job())
        val store = PreferenceDataStoreFactory.create(scope = scope) { tmp.newFile("s.preferences_pb").also { it.delete() } }
        repo = SettingsRepository(store, cipher, Dispatchers.Unconfined)
        server = MockWebServer().also { it.start() }
        polisher = Polisher(repo, PolishClient(server.url("/api/v1").toString().trimEnd('/')))
    }

    @After
    fun tearDown() {
        server.close()
        scope.cancel()
    }

    @Test
    fun missingKeyDoesNotCallTheNetwork() = runBlocking {
        assertEquals(PolishResult.Failure(PolishError.MissingKey), polisher.polish("文", InputKind.SELECTED_TEXT))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun unreadableKeyDoesNotCallTheNetwork() = runBlocking {
        repo.saveOpenRouterKey("k")
        cipher.broken = true
        assertEquals(PolishResult.Failure(PolishError.KeyUnreadable), polisher.polish("文", InputKind.SELECTED_TEXT))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun blankTextDoesNotCallTheNetwork() = runBlocking {
        repo.saveOpenRouterKey("k")
        assertEquals(PolishResult.Failure(PolishError.EmptyResult), polisher.polish(" \n ", InputKind.SPEECH))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun sendsSettingsToTheClient() = runBlocking {
        repo.saveOpenRouterKey("the-key")
        repo.saveSettings("my/model", "P {{冒頭}} / {{用語リスト}}", "TMAX → tmux")
        server.enqueue(
            MockResponse.Builder().code(200)
                .body("""{"choices":[{"finish_reason":"stop","message":{"content":" 結果 "}}]}""").build(),
        )
        assertEquals(PolishResult.Success("結果"), polisher.polish("元の文", InputKind.SELECTED_TEXT))
        val req = server.takeRequest()
        assertEquals("Bearer the-key", req.headers["Authorization"])
        val body = Json.parseToJsonElement(req.body!!.utf8()).jsonObject
        assertEquals("my/model", body["model"]!!.jsonPrimitive.content)
        val system = body["messages"]!!.jsonArray[0].jsonObject["content"]!!.jsonPrimitive.content
        assertEquals("P " + DefaultPrompt.INTRO_SELECTED_TEXT + " / TMAX → tmux", system)
        assertTrue(body["messages"]!!.jsonArray[1].jsonObject["content"]!!.jsonPrimitive.content == "元の文")
    }
}
