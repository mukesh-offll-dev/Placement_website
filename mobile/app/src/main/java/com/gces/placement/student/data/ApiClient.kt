package com.gces.placement.student.data

import com.gces.placement.student.core.AppEvent
import com.gces.placement.student.core.AppEvents
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** A failed API call, with the message to show the student (same wording as the web app). */
class ApiException(
    val status: Int,
    override val message: String,
    val code: String? = null,
    val fieldErrors: Map<String, String> = emptyMap(),
) : Exception(message)

/**
 * HTTP access to the placement backend. Every response is the {success, message, data} envelope;
 * success:false is a failure even on HTTP 200. Error handling mirrors the web's axios client:
 * 401 (outside login) ends the session, 403 PASSWORD_CHANGE_REQUIRED sends the student to setup,
 * GETs that never reached the server are retried once.
 */
class ApiClient(baseUrl: String, private val tokenProvider: () -> String?) {

    val baseUrl: String = baseUrl.trimEnd('/')
    private val baseHost = this.baseUrl.toHttpUrl().host
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    /** Adds the bearer token to requests for our own backend only (never to Cloudinary or other hosts). */
    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val req = chain.request()
            val token = tokenProvider()
            val noAuth = req.header(NO_AUTH) != null
            val builder = req.newBuilder().removeHeader(NO_AUTH)
            if (!noAuth && token != null && req.url.host == baseHost) {
                builder.header("Authorization", "Bearer $token")
            }
            chain.proceed(builder.build())
        }
        .build()

    /** Longer timeouts for uploads and SSE. */
    val slowHttp: OkHttpClient = http.newBuilder()
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    /** Turns an API path ("/jobs", "/api/files/...") or absolute URL into a full URL. */
    fun url(pathOrUrl: String): String {
        if (pathOrUrl.startsWith("http://") || pathOrUrl.startsWith("https://")) return pathOrUrl
        val path = if (pathOrUrl.startsWith("/api/")) pathOrUrl.removePrefix("/api") else pathOrUrl
        return baseUrl + (if (path.startsWith("/")) path else "/$path")
    }

    fun isOwnHost(url: String): Boolean = runCatching { url.toHttpUrl().host == baseHost }.getOrDefault(false)

    // ------------------------------------------------------------------ JSON calls

    suspend fun get(path: String): JsonElement? = send("GET", path, null)
    suspend fun post(path: String, body: Any? = null, auth: Boolean = true): JsonElement? = send("POST", path, body, auth)
    suspend fun put(path: String, body: Any? = null): JsonElement? = send("PUT", path, body)
    suspend fun patch(path: String, body: Any? = null): JsonElement? = send("PATCH", path, body)
    suspend fun delete(path: String): JsonElement? = send("DELETE", path, null)

    /** The envelope's message (e.g. forgot-password's generic notice). */
    suspend fun postForMessage(path: String, body: Any?, auth: Boolean = true): String? {
        val envelope = sendRaw("POST", path, body, auth)
        return (envelope?.get("message") as? JsonPrimitive)?.contentOrNull
    }

    inline fun <reified T> decode(element: JsonElement?): T {
        if (element == null || element is JsonNull) throw ApiException(0, "The server returned no data.")
        return AppJson.decodeFromJsonElement(element)
    }

    private suspend fun send(method: String, path: String, body: Any?, auth: Boolean = true): JsonElement? =
        sendRaw(method, path, body, auth)?.get("data")

    private suspend fun sendRaw(method: String, path: String, body: Any?, auth: Boolean): JsonObject? {
        val requestBody: RequestBody? = when (body) {
            null -> if (method == "GET" || method == "DELETE") null else ByteArray(0).toRequestBody(jsonType)
            is JsonElement -> AppJson.encodeToString(JsonElement.serializer(), body).toRequestBody(jsonType)
            is String -> body.toRequestBody(jsonType)
            else -> throw IllegalArgumentException("Pass a JsonElement body")
        }
        val builder = Request.Builder().url(url(path)).header("Accept", "application/json")
            .method(method, requestBody)
        if (!auth) builder.header(NO_AUTH, "1")
        return execute(builder.build(), path, retryOnNetworkError = method == "GET", client = http)
    }

    /** multipart/form-data upload (verification files). */
    suspend fun upload(path: String, parts: MultipartBody): JsonElement? {
        val request = Request.Builder().url(url(path)).header("Accept", "application/json").post(parts).build()
        return execute(request, path, retryOnNetworkError = false, client = slowHttp)?.get("data")
    }

    /** Runs on the IO dispatcher: the response body is read here, never on the main thread. */
    private suspend fun execute(request: Request, path: String, retryOnNetworkError: Boolean, client: OkHttpClient): JsonObject? =
        withContext(Dispatchers.IO) { executeBlocking(request, path, retryOnNetworkError, client) }

    private suspend fun executeBlocking(request: Request, path: String, retryOnNetworkError: Boolean, client: OkHttpClient): JsonObject? {
        var attempt = 0
        while (true) {
            try {
                client.newCall(request).await().use { response -> return handle(response, path) }
            } catch (e: ApiException) {
                throw e
            } catch (e: InterruptedIOException) {
                throw ApiException(408, "Request timed out. The server took too long to respond. Please try again.")
            } catch (e: IOException) {
                if (retryOnNetworkError && attempt == 0) {
                    attempt++
                    delay(800)
                    continue
                }
                throw ApiException(0, NETWORK_MESSAGE)
            }
        }
    }

    private fun handle(response: Response, path: String): JsonObject? {
        val text = response.body?.string().orEmpty()
        val envelope = runCatching { AppJson.parseToJsonElement(text).jsonObject }.getOrNull()
        if (response.isSuccessful) {
            val ok = (envelope?.get("success") as? JsonPrimitive)?.booleanOrNull
            if (ok == false) {
                throw ApiException(response.code, safe(message(envelope), "The request could not be completed."))
            }
            return envelope
        }
        throw toException(response.code, envelope, path)
    }

    fun toException(status: Int, envelope: JsonObject?, path: String): ApiException {
        val serverMessage = message(envelope)
        val code = (envelope?.get("code") as? JsonPrimitive)?.contentOrNull
        return when (status) {
            400 -> {
                val fields = fieldErrors(envelope)
                val msg = if (fields.isNotEmpty()) fields.values.joinToString(". ")
                else safe(serverMessage, "Invalid request. Please check the entered information.")
                ApiException(400, msg, code, fields)
            }
            401 -> {
                if (isLoginPath(path)) {
                    ApiException(401, safe(serverMessage, "Invalid email or password."))
                } else {
                    AppEvents.emit(AppEvent.Unauthorized)
                    ApiException(401, safe(serverMessage, "Your session has expired or you are not authorized. Please log in again."))
                }
            }
            403 -> {
                if (code == "PASSWORD_CHANGE_REQUIRED") AppEvents.emit(AppEvent.SetupRequired)
                ApiException(403, safe(serverMessage, "You do not have permission to perform this action."), code)
            }
            404 -> ApiException(404, safe(serverMessage, "The requested resource was not found."))
            409 -> ApiException(409, safe(serverMessage, "A conflict occurred with the current state of the resource."))
            413 -> ApiException(413, safe(serverMessage, "Uploaded file is too large"))
            422 -> ApiException(422, safe(serverMessage, "Unable to process the request data. Please verify your input."))
            429 -> ApiException(429, "Too many requests. Please wait a moment and try again.")
            in 500..599 -> ApiException(status, "A server error occurred. Please try again later.")
            else -> ApiException(status, safe(serverMessage, "Something went wrong. Please try again."))
        }
    }

    private fun message(envelope: JsonObject?): String? = (envelope?.get("message") as? JsonPrimitive)?.contentOrNull

    private fun fieldErrors(envelope: JsonObject?): Map<String, String> {
        val node = (envelope?.get("data") as? JsonObject) ?: (envelope?.get("errors") as? JsonObject) ?: return emptyMap()
        return node.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.contentOrNull?.let { k to it } }.toMap()
    }

    companion object {
        const val NO_AUTH = "X-No-Auth"
        const val NETWORK_MESSAGE =
            "Unable to connect to the server. Please check your internet connection and verify the service is running."
        private val UNSAFE = listOf("Exception", "org.springframework", "org.hibernate", "SQL", "NullPointer", "stacktrace")

        fun safe(message: String?, fallback: String): String =
            if (message.isNullOrBlank() || UNSAFE.any { message.contains(it, ignoreCase = it == "stacktrace") }) fallback else message

        fun isLoginPath(path: String): Boolean {
            val p = path.substringBefore('?')
            return p.startsWith("/auth/login") || p.startsWith("/auth/register") || p.endsWith("/login")
        }
    }
}

/** Suspends until the call completes; cancelling the coroutine cancels the HTTP call. */
suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
    enqueue(object : Callback {
        override fun onResponse(call: Call, response: Response) = cont.resume(response)
        override fun onFailure(call: Call, e: IOException) {
            if (!cont.isCancelled) cont.resumeWithException(e)
        }
    })
    cont.invokeOnCancellation { runCatching { cancel() } }
}
