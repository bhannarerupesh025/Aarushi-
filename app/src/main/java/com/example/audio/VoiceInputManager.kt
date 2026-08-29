package com.example.audio

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

enum class RecordingState {
    IDLE,
    LISTENING,
    PROCESSING,
    ERROR
}

class VoiceInputManager(
    private val context: Context,
    private val onSpeechStarted: () -> Unit,
    private val onSpeechEnded: () -> Unit,
    private val onSpeechResult: (String) -> Unit,
    private val onError: (String) -> Unit
) {
    private val TAG = "VoiceInputManager"
    private var speechRecognizer: SpeechRecognizer? = null

    private val _recordingState = MutableStateFlow(RecordingState.IDLE)
    val recordingState: StateFlow<RecordingState> = _recordingState.asStateFlow()

    private val _micAmplitude = MutableStateFlow(0f)
    val micAmplitude: StateFlow<Float> = _micAmplitude.asStateFlow()

    private val _partialText = MutableStateFlow("")
    val partialText: StateFlow<String> = _partialText.asStateFlow()

    init {
        initRecognizer()
    }

    private fun initRecognizer() {
        if (SpeechRecognizer.isRecognitionAvailable(context)) {
            speechRecognizer?.destroy()
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        _recordingState.value = RecordingState.LISTENING
                    }

                    override fun onBeginningOfSpeech() {
                        _recordingState.value = RecordingState.LISTENING
                        onSpeechStarted()
                    }

                    override fun onRmsChanged(rmsdB: Float) {
                        // RMS typically between -2 and 10 dB
                        val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                        _micAmplitude.value = normalized
                    }

                    override fun onBufferReceived(buffer: ByteArray?) {}

                    override fun onEndOfSpeech() {
                        _recordingState.value = RecordingState.PROCESSING
                        _micAmplitude.value = 0f
                        onSpeechEnded()
                    }

                    override fun onError(error: Int) {
                        _micAmplitude.value = 0f
                        val errorMessage = when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH -> "No speech recognized"
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Speech timed out"
                            SpeechRecognizer.ERROR_AUDIO -> "Audio recording error"
                            SpeechRecognizer.ERROR_CLIENT -> "Client side error"
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required"
                            SpeechRecognizer.ERROR_NETWORK -> "Network error"
                            SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network timed out"
                            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Recognizer busy"
                            SpeechRecognizer.ERROR_SERVER -> "Server error"
                            else -> "Recognition error ($error)"
                        }
                        Log.w(TAG, "SpeechRecognizer error: $errorMessage ($error)")
                        _recordingState.value = RecordingState.IDLE
                        if (error != SpeechRecognizer.ERROR_NO_MATCH && error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                            onError(errorMessage)
                        }
                    }

                    override fun onResults(results: Bundle?) {
                        _recordingState.value = RecordingState.IDLE
                        _micAmplitude.value = 0f
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        if (!matches.isNullOrEmpty()) {
                            val recognized = matches[0]
                            _partialText.value = ""
                            onSpeechResult(recognized)
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        if (!matches.isNullOrEmpty()) {
                            _partialText.value = matches[0]
                        }
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
            }
        } else {
            Log.e(TAG, "Speech recognition not available on device")
        }
    }

    fun startListening(languageCode: String? = null) {
        if (speechRecognizer == null) {
            initRecognizer()
        }

        try {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                // Set multi-language support (English, Hindi, Hinglish, Marathi, etc.)
                if (languageCode != null) {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageCode)
                } else {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
                    putExtra("android.speech.extra.EXTRA_ADDITIONAL_LANGUAGES", arrayOf("hi-IN", "en-US", "mr-IN", "bn-IN", "ta-IN", "te-IN", "gu-IN", "pa-IN"))
                }
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            }
            _recordingState.value = RecordingState.LISTENING
            speechRecognizer?.startListening(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start speech recognition: ${e.message}", e)
            _recordingState.value = RecordingState.ERROR
            onError("Failed to start microphone: ${e.localizedMessage}")
        }
    }

    fun stopListening() {
        try {
            speechRecognizer?.stopListening()
            _recordingState.value = RecordingState.PROCESSING
            _micAmplitude.value = 0f
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping listener: ${e.message}")
            _recordingState.value = RecordingState.IDLE
        }
    }

    fun cancel() {
        try {
            speechRecognizer?.cancel()
            _recordingState.value = RecordingState.IDLE
            _micAmplitude.value = 0f
            _partialText.value = ""
        } catch (e: Exception) {
            Log.e(TAG, "Error canceling listener: ${e.message}")
        }
    }

    fun destroy() {
        try {
            speechRecognizer?.destroy()
            speechRecognizer = null
        } catch (_: Exception) {}
    }
}
