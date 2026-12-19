package dev.paritto.spoken.polish

import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.io.InterruptedIOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toJavaDuration

/**
 * OpenRouter の Chat Completions を呼ぶ。例外は呼び出し側に漏らさない（キャンセルを除く）。
 * API キー・文・応答はログに出さない。
 */
class PolishClient(
    private val baseUrl: String = DEFAULT_BASE_URL,
    callTimeout: Duration = 15.seconds,
) {
    // 全体の上限は callTimeout に任せる（応答本文の読み込みも含む）。個別の時間切れは付けない。
    internal val http = OkHttpClient.Builder()
        .callTimeout(callTimeout.toJavaDuration())
        .connectTimeout(java.time.Duration.ZERO)
        .readTimeout(java.time.Duration.ZERO)
        .writeTimeout(java.time.Duration.ZERO)
        .retryOnConnectionFailure(false)
        .build()

    suspend fun polish(apiKey: String, model: String, systemPrompt: String, text: String): PolishResult {
        val request = try {
            Request.Builder()
                .url("$baseUrl/chat/completions")
                .header("Authorization", "Bearer $apiKey")
                .post(buildBody(model, systemPrompt, text).toRequestBody(JSON_TYPE))
                .build()
        } catch (_: IllegalArgumentException) {
            // 改行や非 ASCII 文字を含むキーはヘッダにできない。例外のメッセージにキーが入りうるので捨てる。
            return PolishResult.Failure(PolishError.InvalidKey)
        }
        val raw = try {
            execute(request)
        } catch (_: InterruptedIOException) {
            return PolishResult.Failure(PolishError.Timeout)
        } catch (_: IOException) {
            return PolishResult.Failure(PolishError.Network)
        } catch (_: RuntimeException) {
            return PolishResult.Failure(PolishError.Other(null, null))
        }
        return parse(raw.code, raw.body, apiKey)
    }

    private class Raw(val code: Int, val body: String)

    private suspend fun execute(request: Request): Raw = suspendCancellableCoroutine { cont ->
        val call = http.newCall(request)
        cont.invokeOnCancellation { call.cancel() }
        // コールバックは OkHttp のスレッドで動くので、本文もメインスレッドでは読まない
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                try {
                    val body = response.use { it.body.string() }
                    cont.resume(Raw(response.code, body))
                } catch (e: Exception) {
                    // ここで投げると OkHttp のスレッドで落ち、呼び出し側は待ち続ける
                    cont.resumeWithException(e)
                }
            }
        })
    }

    private fun buildBody(model: String, systemPrompt: String, text: String): String =
        buildJsonObject {
            put("model", model)
            putJsonArray("messages") {
                addJsonObject {
                    put("role", "system")
                    put("content", systemPrompt)
                }
                addJsonObject {
                    put("role", "user")
                    put("content", text)
                }
            }
        }.toString()

    internal fun parse(httpCode: Int, body: String, apiKey: String): PolishResult {
        val parsed = try {
            Json.parseToJsonElement(body)
        } catch (_: Exception) {
            null
        }
        val root = parsed as? JsonObject
        if (httpCode != 200) {
            return fail(classify(httpCode, messageOf(root?.get("error")), apiKey))
        }
        if (root == null) return fail(PolishError.BadResponse)

        // 生成中の失敗は HTTP 200 のまま、error に入る
        errorObject(root["error"])?.let { return fail(classifyBody(it, apiKey)) }
        val choice = (root["choices"] as? JsonArray)?.firstOrNull() as? JsonObject
            ?: return fail(PolishError.BadResponse)
        errorObject(choice["error"])?.let { return fail(classifyBody(it, apiKey)) }

        when (stringOf(choice["finish_reason"])) {
            "length" -> return fail(PolishError.Truncated)
            "content_filter" -> return fail(PolishError.Forbidden)
            "error" -> return fail(PolishError.Other(null, null))
        }
        val message = choice["message"] as? JsonObject ?: return fail(PolishError.BadResponse)
        val content = message["content"]
        if (content == null || content is JsonNull) return fail(PolishError.EmptyResult)
        val text = stringOf(content) ?: return fail(PolishError.BadResponse)
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return fail(PolishError.EmptyResult)
        return PolishResult.Success(trimmed)
    }

    private fun fail(error: PolishError) = PolishResult.Failure(error)

    private fun errorObject(element: JsonElement?): JsonObject? = element as? JsonObject

    private fun classifyBody(error: JsonObject, apiKey: String): PolishError {
        val code = (error["code"] as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull
        return classify(code, messageOf(error), apiKey)
    }

    private fun messageOf(error: JsonElement?): String? = stringOf((error as? JsonObject)?.get("message"))

    private fun stringOf(element: JsonElement?): String? =
        (element as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun classify(code: Int?, message: String?, apiKey: String): PolishError = when {
        code == 401 -> PolishError.InvalidKey
        code == 402 -> PolishError.InsufficientCredit
        code == 403 -> PolishError.Forbidden
        code == 408 -> PolishError.Timeout
        code == 429 -> PolishError.RateLimited
        code != null && code in 500..599 -> PolishError.ProviderUnavailable
        else -> PolishError.Other(code, sanitize(message, apiKey))
    }

    // キーが途中で切れて残らないよう、伏せてから切る
    private fun sanitize(message: String?, apiKey: String): String? {
        if (message.isNullOrBlank()) return null
        var s = message
        if (apiKey.isNotEmpty()) s = s.replace(apiKey, "***")
        s = KEY_LIKE.replace(s, "***")
        return s.take(MAX_MESSAGE)
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://openrouter.ai/api/v1"
        private const val MAX_MESSAGE = 200
        private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()
        private val KEY_LIKE = Regex("sk-or-[A-Za-z0-9_-]+")
    }
}
