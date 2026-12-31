package com.example.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class OllamaMessageDto(
    val role: String,
    val content: String
)

@Serializable
data class OllamaOptionsDto(
    val temperature: Float? = null,
    @SerialName("num_ctx")
    val numCtx: Int? = null
)

@Serializable
data class OllamaChatRequestDto(
    val model: String,
    val messages: List<OllamaMessageDto>,
    val stream: Boolean = true,
    val options: OllamaOptionsDto? = null
)

@Serializable
data class OllamaChatStreamDto(
    val model: String? = null,
    val message: OllamaMessageDto? = null,
    val done: Boolean = false,
    val error: String? = null
)

@Serializable
data class OllamaTagsResponseDto(
    val models: List<OllamaModelDto> = emptyList()
)

@Serializable
data class OllamaModelDto(
    val name: String,
    val size: Long = 0L,
    @SerialName("modified_at")
    val modifiedAt: String = ""
)

data class OllamaModelInfo(
    val name: String,
    val sizeBytes: Long,
    val modifiedAt: String
) {
    val formattedSize: String
        get() {
            if (sizeBytes <= 0L) return ""
            val gb = sizeBytes / (1024.0 * 1024.0 * 1024.0)
            return if (gb >= 1.0) String.format("%.1f GB", gb)
            else String.format("%.0f MB", sizeBytes / (1024.0 * 1024.0))
        }
}

data class ChatChunk(
    val content: String,
    val done: Boolean,
    val error: String? = null
)
