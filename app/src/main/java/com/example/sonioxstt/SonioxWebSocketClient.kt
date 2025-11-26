package com.example.sonioxstt

import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import okhttp3.*
import okio.ByteString

data class SonioxConfig(
    @SerializedName("api_key") val apiKey: String,
    val model: String = "stt-rt-preview",
    @SerializedName("audio_format") val audioFormat: String = "pcm_s16le",
    @SerializedName("sample_rate") val sampleRate: Int = 16000,
    @SerializedName("num_channels") val numChannels: Int = 1,
    @SerializedName("enable_speaker_diarization") val enableSpeakerDiarization: Boolean = true
)

data class TokenResponse(
    val text: String,
    @SerializedName("start_ms") val startMs: Int? = null,
    @SerializedName("end_ms") val endMs: Int? = null,
    val confidence: Double,
    @SerializedName("is_final") val isFinal: Boolean,
    val speaker: String? = null
)

data class SonioxResponse(
    val tokens: List<TokenResponse>,
    @SerializedName("error_code") val errorCode: Int? = null,
    @SerializedName("error_message") val errorMessage: String? = null,
    val finished: Boolean? = null
)

class SonioxWebSocketClient(
    private val apiKey: String,
    private val onTranscript: (TranscriptItem) -> Unit,
    private val onError: (String) -> Unit
) {
    private val client = OkHttpClient()
    private var webSocket: WebSocket? = null
    private val gson = Gson()
    private var isConfigured = false

    fun connect() {
        val request = Request.Builder()
            .url("wss://stt-rt.soniox.com/transcribe-websocket")
            .build()

        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                // Send configuration as TEXT message
                val config = SonioxConfig(apiKey = apiKey)
                val configJson = gson.toJson(config)
                webSocket.send(configJson)
                isConfigured = true
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                try {
                    val response = gson.fromJson(text, SonioxResponse::class.java)

                    if (response.errorCode != null) {
                        onError("Error ${response.errorCode}: ${response.errorMessage}")
                        return
                    }

                    if (response.tokens.isNotEmpty()) {
                        val fullText = response.tokens.joinToString(" ") { it.text }
                        val isFinal = response.tokens.all { it.isFinal }
                        val speaker = response.tokens.firstOrNull()?.speaker
                        val avgConfidence = response.tokens.map { it.confidence }.average()

                        onTranscript(
                            TranscriptItem(
                                text = fullText,
                                isFinal = isFinal,
                                speaker = speaker,
                                confidence = avgConfidence
                            )
                        )
                    }
                } catch (e: Exception) {
                    onError("Parse error: ${e.message}")
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                onError("Connection failed: ${t.message}")
            }
        })
    }

    fun sendAudio(audioData: ByteArray) {
        // Only send audio after configuration is complete
        if (isConfigured) {
            webSocket?.send(ByteString.of(*audioData))
        }
    }

    fun disconnect() {
        // Send empty frame to signal end
        webSocket?.send(ByteString.EMPTY)
        webSocket?.close(1000, "Normal closure")
    }
}