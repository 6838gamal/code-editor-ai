package com.example.data.remote

import com.example.utils.AppResult
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.preparePost
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import io.ktor.utils.io.readUTF8Line
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class OllamaClient {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        explicitNulls = false
    }

    private val client = HttpClient(OkHttp) {
        install(ContentNegotiation) {
            json(json)
        }
        install(HttpTimeout) {
            connectTimeoutMillis = 30_000L
            requestTimeoutMillis = 120_000L
            socketTimeoutMillis = 120_000L
        }
    }

    fun normalizeBaseUrl(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        return when {
            trimmed.isEmpty() -> "http://10.0.2.2:11434"
            trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            else -> "http://$trimmed"
        }
    }

    fun streamChat(
        baseUrl: String,
        request: OllamaChatRequestDto
    ): Flow<ChatChunk> = flow {
        val url = "${normalizeBaseUrl(baseUrl)}/api/chat"
        client.preparePost(url) {
            contentType(ContentType.Application.Json)
            header(HttpHeaders.Accept, "application/x-ndjson, text/event-stream, application/json")
            setBody(request.copy(stream = true))
        }.execute { response ->
            if (!response.status.isSuccess()) {
                val errBody = runCatching { response.bodyAsText() }.getOrDefault("")
                val message = "HTTP ${response.status.value}: ${errBody.take(240).ifBlank { response.status.description }}"
                emit(ChatChunk(content = "", done = true, error = message))
                return@execute
            }

            val channel = response.bodyAsChannel()
            var emittedDone = false

            while (!channel.isClosedForRead) {
                val rawLine = channel.readUTF8Line() ?: break
                val trimmed = rawLine.trim()
                if (trimmed.isEmpty()) continue

                // Supports both raw NDJSON (Ollama native) and SSE ("data: {...}")
                val payload = when {
                    trimmed.startsWith("data:", ignoreCase = true) ->
                        trimmed.removePrefix("data:").removePrefix("DATA:").trim()
                    trimmed.startsWith(":") || trimmed.startsWith("event:", ignoreCase = true) ->
                        continue
                    else -> trimmed
                }

                if (payload.isEmpty() || payload == "[DONE]") {
                    emit(ChatChunk(content = "", done = true))
                    emittedDone = true
                    break
                }

                val parsed = runCatching {
                    json.decodeFromString<OllamaChatStreamDto>(payload)
                }.getOrNull() ?: continue

                if (!parsed.error.isNullOrBlank()) {
                    emit(ChatChunk(content = "", done = true, error = parsed.error))
                    emittedDone = true
                    break
                }

                val delta = parsed.message?.content.orEmpty()
                emit(ChatChunk(content = delta, done = parsed.done))
                if (parsed.done) {
                    emittedDone = true
                    break
                }
            }

            if (!emittedDone) {
                emit(ChatChunk(content = "", done = true))
            }
        }
    }.catch { throwable ->
        if (throwable is CancellationException) throw throwable
        emit(ChatChunk(content = "", done = true, error = friendlyError(throwable)))
    }.flowOn(Dispatchers.IO)

    suspend fun listModels(baseUrl: String): AppResult<List<OllamaModelInfo>> =
        withContext(Dispatchers.IO) {
            try {
                val url = "${normalizeBaseUrl(baseUrl)}/api/tags"
                val response = client.get(url)
                if (!response.status.isSuccess()) {
                    val body = runCatching { response.bodyAsText() }.getOrDefault("")
                    return@withContext AppResult.Error(
                        "HTTP ${response.status.value}: ${body.take(200).ifBlank { response.status.description }}"
                    )
                }
                val tags = response.body<OllamaTagsResponseDto>()
                val models = tags.models.map {
                    OllamaModelInfo(
                        name = it.name,
                        sizeBytes = it.size,
                        modifiedAt = it.modifiedAt
                    )
                }.sortedBy { it.name.lowercase() }
                AppResult.Success(models)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppResult.Error(friendlyError(e), e)
            }
        }

    fun close() {
        client.close()
    }

    private fun friendlyError(error: Throwable): String = when (error) {
        is UnknownHostException -> "Cannot resolve Ollama host. Check server URL and network."
        is ConnectException -> "Cannot connect to Ollama server. Is Ollama running and reachable?"
        is SocketTimeoutException -> "Connection to Ollama timed out. Try again or check server load."
        is IOException -> error.message ?: "Network I/O error while talking to Ollama."
        else -> error.message ?: "Unexpected error communicating with Ollama."
    }
}
