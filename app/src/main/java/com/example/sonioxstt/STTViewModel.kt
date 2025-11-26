package com.example.sonioxstt

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

data class TranscriptItem(
    val text: String,
    val isFinal: Boolean,
    val speaker: String? = null,
    val confidence: Double? = null,
    val timestamp: Long = System.currentTimeMillis()
)

class STTViewModel(application: Application) : AndroidViewModel(application) {
    private val _transcripts = MutableStateFlow<List<TranscriptItem>>(emptyList())
    val transcripts: StateFlow<List<TranscriptItem>> = _transcripts

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    private var sonioxClient: SonioxWebSocketClient? = null
    private var audioRecorder: AudioRecorderManager? = null

    fun startRecording() {
        viewModelScope.launch {
            try {
                _error.value = null
                _transcripts.value = emptyList()

                // Initialize WebSocket client
                sonioxClient = SonioxWebSocketClient(
                    apiKey = "", // Replace with your API key
                    onTranscript = { transcript ->
                        addTranscript(transcript)
                    },
                    onError = { errorMsg ->
                        _error.value = errorMsg
                        stopRecording()
                    }
                )

                sonioxClient?.connect()

                // Initialize audio recorder
                audioRecorder = AudioRecorderManager(
                    onAudioData = { audioData ->
                        sonioxClient?.sendAudio(audioData)
                    },
                    onError = { errorMsg ->
                        _error.value = errorMsg
                        stopRecording()
                    }
                )

                audioRecorder?.startRecording()
                _isRecording.value = true

            } catch (e: Exception) {
                _error.value = "Failed to start: ${e.message}"
                stopRecording()
            }
        }
    }

    fun stopRecording() {
        viewModelScope.launch {
            audioRecorder?.stopRecording()
            sonioxClient?.disconnect()
            _isRecording.value = false
        }
    }

    private fun addTranscript(transcript: TranscriptItem) {
        val current = _transcripts.value.toMutableList()

        // If it's a final transcript, add it
        // If non-final, replace the last non-final or add new
        if (transcript.isFinal) {
            current.add(transcript)
        } else {
            if (current.isNotEmpty() && !current.last().isFinal) {
                current[current.lastIndex] = transcript
            } else {
                current.add(transcript)
            }
        }

        _transcripts.value = current
    }

    override fun onCleared() {
        super.onCleared()
        stopRecording()
    }
}