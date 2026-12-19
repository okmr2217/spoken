package dev.paritto.spoken.polish

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class PolishClientTest {
    private lateinit var server: MockWebServer
    private val key = "my-secret-key-123"

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun client(timeout: kotlin.time.Duration = 5.seconds) =
        PolishClient(baseUrl = server.url("/api/v1").toString().trimEnd('/'), callTimeout = timeout)

    private fun call(client: PolishClient = client(), apiKey: String = key): PolishResult =
        runBlocking { client.polish(apiKey, "some/model", "SYSTEM", "こんにちは") }

    private fun enqueue(code: Int, body: String) {
        server.enqueue(MockResponse.Builder().code(code).body(body).build())
    }

    private fun ok(content: String, finish: String = "stop") =
        """{"choices":[{"finish_reason":"$finish","message":{"role":"assistant","content":${kotlinx.serialization.json.JsonPrimitive(content)}}}]}"""

    private fun failureOf(result: PolishResult): PolishError {
        assertTrue("expected failure but was $result", result is PolishResult.Failure)
        return (result as PolishResult.Failure).error
    }

    @Test
    fun requestShape() {
        enqueue(200, ok("結果"))
        call()
        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/api/v1/chat/completions", req.url.encodedPath)
        assertEquals("Bearer $key", req.headers["Authorization"])
        assertTrue(req.headers["Content-Type"]!!.startsWith("application/json"))
        val body = Json.parseToJsonElement(req.body!!.utf8()).jsonObject
        assertEquals(setOf("model", "messages"), body.keys)
        assertEquals("some/model", body["model"]!!.jsonPrimitive.content)
        val messages = body["messages"] as JsonArray
        assertEquals(2, messages.size)
        assertEquals("system", (messages[0] as JsonObject)["role"]!!.jsonPrimitive.content)
        assertEquals("SYSTEM", (messages[0] as JsonObject)["content"]!!.jsonPrimitive.content)
        assertEquals("user", (messages[1] as JsonObject)["role"]!!.jsonPrimitive.content)
        assertEquals("こんにちは", (messages[1] as JsonObject)["content"]!!.jsonPrimitive.content)
    }

    @Test
    fun successIsTrimmed() {
        enqueue(200, ok("\n  整形済み\n"))
        assertEquals(PolishResult.Success("整形済み"), call())
    }

    @Test
    fun httpErrorsAreClassified() {
        val expected = mapOf(
            401 to PolishError.InvalidKey,
            402 to PolishError.InsufficientCredit,
            403 to PolishError.Forbidden,
            408 to PolishError.Timeout,
            429 to PolishError.RateLimited,
            500 to PolishError.ProviderUnavailable,
            502 to PolishError.ProviderUnavailable,
            503 to PolishError.ProviderUnavailable,
        )
        for ((code, error) in expected) {
            enqueue(code, """{"error":{"code":$code,"message":"server says $code"}}""")
            assertEquals("code $code", error, failureOf(call()))
        }
    }

    @Test
    fun otherErrorsCarryServerMessage() {
        enqueue(400, """{"error":{"code":400,"message":"foo/bar is not a valid model ID"}}""")
        assertEquals(PolishError.Other(400, "foo/bar is not a valid model ID"), failureOf(call()))
        enqueue(404, """{"error":{"code":404,"message":"No endpoints found"}}""")
        assertEquals(PolishError.Other(404, "No endpoints found"), failureOf(call()))
    }

    @Test
    fun messageIsCutAndKeyIsMaskedBeforeCutting() {
        // キーが200文字の境目にまたがっても、キーの一部が残らない
        val long = "x".repeat(190) + key + "y".repeat(50)
        enqueue(400, """{"error":{"code":400,"message":"$long"}}""")
        val error = failureOf(call()) as PolishError.Other
        assertEquals(200, error.message!!.length)
        assertFalse(error.message!!.contains(key))
        assertFalse(error.message!!.contains("secret"))
    }

    @Test
    fun keyInMessageIsMasked() {
        enqueue(400, """{"error":{"code":400,"message":"bad $key and sk-or-v1-abcDEF_123 here"}}""")
        val error = failureOf(call()) as PolishError.Other
        assertEquals("bad *** and *** here", error.message)
    }

    @Test
    fun errorInside200IsClassifiedByItsCode() {
        enqueue(200, """{"error":{"code":402,"message":"no credit"}}""")
        assertEquals(PolishError.InsufficientCredit, failureOf(call()))
        enqueue(200, """{"error":{"code":400,"message":"weird"}}""")
        assertEquals(PolishError.Other(400, "weird"), failureOf(call()))
    }

    @Test
    fun choiceErrorWithPartialContentIsFailure() {
        enqueue(
            200,
            """{"choices":[{"error":{"code":502,"message":"upstream"},"finish_reason":"error","message":{"content":"途中まで"}}]}""",
        )
        assertEquals(PolishError.ProviderUnavailable, failureOf(call()))
    }

    @Test
    fun finishReasons() {
        enqueue(200, ok("途中まで", "length"))
        assertEquals(PolishError.Truncated, failureOf(call()))
        enqueue(200, ok("何か", "content_filter"))
        assertEquals(PolishError.Forbidden, failureOf(call()))
        enqueue(200, ok("何か", "error"))
        assertEquals(PolishError.Other(null, null), failureOf(call()))
    }

    @Test
    fun emptyContent() {
        enqueue(200, ok(" \n\t "))
        assertEquals(PolishError.EmptyResult, failureOf(call()))
        enqueue(200, """{"choices":[{"finish_reason":"stop","message":{"content":null}}]}""")
        assertEquals(PolishError.EmptyResult, failureOf(call()))
    }

    @Test
    fun nonJsonResponses() {
        enqueue(200, "<html><body>Login to Wi-Fi</body></html>")
        assertEquals(PolishError.BadResponse, failureOf(call()))
        enqueue(502, "<html>Bad gateway</html>")
        assertEquals(PolishError.ProviderUnavailable, failureOf(call()))
        enqueue(404, "<html>Not found</html>")
        assertEquals(PolishError.Other(404, null), failureOf(call()))
    }

    @Test
    fun unexpectedJsonShapesDoNotCrash() {
        val bodies = listOf(
            "[]", "null", "\"text\"", "42", "{}",
            """{"choices":"x"}""", """{"choices":[]}""", """{"choices":[1]}""",
            """{"choices":[{}]}""", """{"choices":[{"message":"x"}]}""",
            """{"choices":[{"message":{"content":5}}]}""",
            """{"choices":[{"message":{"content":["a"]}}]}""",
            """{"error":"oops"}""", """{"error":{"code":"x","message":3}}""",
        )
        for (b in bodies) {
            enqueue(200, b)
            val result = call()
            assertTrue("body $b gave $result", result is PolishResult.Failure)
        }
    }

    @Test
    fun errorBodyOfUnexpectedShapeStillClassifiedByHttpCode() {
        enqueue(401, """{"error":"nope"}""")
        assertEquals(PolishError.InvalidKey, failureOf(call()))
    }

    @Test
    fun connectionFailureIsNetwork() {
        val c = client()
        server.close()
        assertEquals(PolishError.Network, failureOf(call(c)))
    }

    @Test
    fun slowHeadersTimeOut() {
        server.enqueue(MockResponse.Builder().code(200).body(ok("x")).headersDelay(3, TimeUnit.SECONDS).build())
        val started = System.nanoTime()
        assertEquals(PolishError.Timeout, failureOf(call(client(300.milliseconds))))
        assertTrue(System.nanoTime() - started < 2_000_000_000L)
    }

    @Test
    fun slowBodyTimesOutToo() {
        // 本文の読み込みも callTimeout の対象
        val body = ok("x".repeat(200))
        server.enqueue(
            MockResponse.Builder().code(200).body(body).throttleBody(10, 100, TimeUnit.MILLISECONDS).build(),
        )
        assertEquals(PolishError.Timeout, failureOf(call(client(500.milliseconds))))
    }

    @Test
    fun cancellingTheCoroutineCancelsTheCall() = runBlocking {
        server.enqueue(MockResponse.Builder().code(200).body(ok("x")).headersDelay(5, TimeUnit.SECONDS).build())
        val c = client(10.seconds)
        val job = async(Dispatchers.Default, start = CoroutineStart.UNDISPATCHED) {
            c.polish(key, "m", "s", "t")
        }
        // サーバーがリクエストを受けてから取り消す
        assertNotNull(server.takeRequest(3, TimeUnit.SECONDS))
        val started = System.nanoTime()
        job.cancelAndJoin()
        assertTrue(job.isCancelled)
        // call.cancel() が呼ばれていれば、実行中の通信がすぐ0になる（呼ばれていなければ5秒以上残る）
        while (c.http.dispatcher.runningCallsCount() > 0 && System.nanoTime() - started < 2_000_000_000L) {
            Thread.sleep(20)
        }
        assertEquals(0, c.http.dispatcher.runningCallsCount())
    }

    @Test
    fun keyWithNewlineOrNonAsciiFailsWithoutLeakingOrSending() {
        for (bad in listOf("sk-or-abc\nxyz", "キー-abc", "sk-or-abc\r\n")) {
            val result = call(apiKey = bad)
            assertEquals(PolishError.InvalidKey, failureOf(result))
            assertFalse(result.toString().contains("abc"))
        }
        assertEquals(0, server.requestCount)
    }
}
