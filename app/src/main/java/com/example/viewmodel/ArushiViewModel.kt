package com.example.viewmodel

import android.app.Application
import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.AudioPlayerManager
import com.example.audio.RecordingState
import com.example.audio.VoiceInputManager
import com.example.bridge.ActionResult
import com.example.bridge.AppActionBridge
import com.example.bridge.ContactMatch
import com.example.gemini.GeminiVoiceAssistant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

enum class AssistantStatus {
    IDLE,
    LISTENING,
    PROCESSING,
    SPEAKING,
    EXECUTING_ACTION,
    ERROR
}

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val sender: String, // "user" or "arushi"
    val text: String,
    val language: String? = null,
    val actionResult: ActionResult? = null,
    val timestamp: Long = System.currentTimeMillis()
)

class ArushiViewModel(application: Application) : AndroidViewModel(application) {
    private val TAG = "ArushiViewModel"
    private val context: Context = application.applicationContext

    private val audioPlayerManager = AudioPlayerManager(context)
    private val geminiService = GeminiVoiceAssistant(context)
    private var textToSpeech: TextToSpeech? = null
    private var isTtsReady = false

    private val _status = MutableStateFlow(AssistantStatus.IDLE)
    val status: StateFlow<AssistantStatus> = _status.asStateFlow()

    private val _statusMessage = MutableStateFlow("Tap the microphone or say 'Hello Arushi'")
    val statusMessage: StateFlow<String> = _statusMessage.asStateFlow()

    private val _detectedLanguage = MutableStateFlow("Auto-Detect (Hinglish/Hindi/English)")
    val detectedLanguage: StateFlow<String> = _detectedLanguage.asStateFlow()

    private val _messages = MutableStateFlow<List<ChatMessage>>(
        listOf(
            ChatMessage(
                sender = "arushi",
                text = "Namaste! I am Arushi, your AI voice assistant. Main Hindi, English, Hinglish aur anya bhashaon me baat kar sakti hoon. You can ask me to open WhatsApp, call contacts, open apps, or ask any question.",
                language = "Hinglish"
            )
        )
    )
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    private val _lastAction = MutableStateFlow<ActionResult?>(null)
    val lastAction: StateFlow<ActionResult?> = _lastAction.asStateFlow()

    private val _contactChoices = MutableStateFlow<List<ContactMatch>?>(null)
    val contactChoices: StateFlow<List<ContactMatch>?> = _contactChoices.asStateFlow()

    private val _visualizerAmplitude = MutableStateFlow(0f)
    val visualizerAmplitude: StateFlow<Float> = _visualizerAmplitude.asStateFlow()

    private val _liveUserTranscript = MutableStateFlow("")
    val liveUserTranscript: StateFlow<String> = _liveUserTranscript.asStateFlow()

    private val voiceInputManager: VoiceInputManager

    init {
        initTts()

        voiceInputManager = VoiceInputManager(
            context = context,
            onSpeechStarted = {
                // Interruption: User started speaking, immediately halt AI audio
                interruptAiAudio()
                _status.value = AssistantStatus.LISTENING
                _statusMessage.value = "Listening to you..."
            },
            onSpeechEnded = {
                _status.value = AssistantStatus.PROCESSING
                _statusMessage.value = "Arushi is thinking..."
                _visualizerAmplitude.value = 0f
            },
            onSpeechResult = { recognizedText ->
                _liveUserTranscript.value = ""
                processUserInput(recognizedText)
            },
            onError = { err ->
                _status.value = AssistantStatus.IDLE
                _statusMessage.value = "Listening paused: $err"
                _visualizerAmplitude.value = 0f
            }
        )

        // Combine amplitudes for UI visualizer
        viewModelScope.launch {
            audioPlayerManager.amplitude.collect { amp ->
                if (_status.value == AssistantStatus.SPEAKING) {
                    _visualizerAmplitude.value = amp
                }
            }
        }

        viewModelScope.launch {
            voiceInputManager.micAmplitude.collect { amp ->
                if (_status.value == AssistantStatus.LISTENING) {
                    _visualizerAmplitude.value = amp
                }
            }
        }

        viewModelScope.launch {
            voiceInputManager.partialText.collect { partial ->
                _liveUserTranscript.value = partial
            }
        }

        viewModelScope.launch {
            audioPlayerManager.isPlaying.collect { isPlaying ->
                if (!isPlaying && _status.value == AssistantStatus.SPEAKING) {
                    _status.value = AssistantStatus.IDLE
                    _statusMessage.value = "Arushi is ready. Tap to speak."
                    _visualizerAmplitude.value = 0f
                }
            }
        }
    }

    private fun initTts() {
        textToSpeech = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                isTtsReady = true
                textToSpeech?.language = Locale("hi", "IN")
                textToSpeech?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        _status.value = AssistantStatus.SPEAKING
                    }

                    override fun onDone(utteranceId: String?) {
                        viewModelScope.launch(Dispatchers.Main) {
                            if (_status.value == AssistantStatus.SPEAKING) {
                                _status.value = AssistantStatus.IDLE
                                _statusMessage.value = "Arushi is ready. Tap to speak."
                                _visualizerAmplitude.value = 0f
                            }
                        }
                    }

                    override fun onError(utteranceId: String?) {
                        viewModelScope.launch(Dispatchers.Main) {
                            _status.value = AssistantStatus.IDLE
                            _statusMessage.value = "Tap mic to speak."
                            _visualizerAmplitude.value = 0f
                        }
                    }
                })
            }
        }
    }

    fun startListening() {
        interruptAiAudio()
        _status.value = AssistantStatus.LISTENING
        _statusMessage.value = "Listening to you in any language..."
        voiceInputManager.startListening()
    }

    fun stopListening() {
        voiceInputManager.stopListening()
    }

    fun toggleListening() {
        if (_status.value == AssistantStatus.LISTENING) {
            stopListening()
        } else {
            startListening()
        }
    }

    /**
     * Interruption mandate: Immediately silence current playback and clear buffers.
     */
    fun interruptAiAudio() {
        try {
            audioPlayerManager.stopAndClear()
            textToSpeech?.stop()
            _visualizerAmplitude.value = 0f
        } catch (e: Exception) {
            Log.e(TAG, "Error interrupting audio: ${e.message}")
        }
    }

    fun processUserInput(userInput: String) {
        if (userInput.isBlank()) return

        interruptAiAudio()
        _status.value = AssistantStatus.PROCESSING
        _statusMessage.value = "Arushi is processing..."

        // Add user message to UI
        val userMsg = ChatMessage(
            sender = "user",
            text = userInput
        )
        _messages.value = _messages.value + userMsg

        viewModelScope.launch {
            val response = geminiService.processUserVoiceInput(
                userInput = userInput,
                onActionExecuted = { actionResult ->
                    _lastAction.value = actionResult
                    if (actionResult.contacts != null && actionResult.contacts.size > 1) {
                        _contactChoices.value = actionResult.contacts
                    }
                }
            )

            _detectedLanguage.value = response.detectedLanguage

            // Add Arushi message to UI
            val arushiMsg = ChatMessage(
                sender = "arushi",
                text = response.spokenText,
                language = response.detectedLanguage,
                actionResult = response.toolCallExecuted
            )
            _messages.value = _messages.value + arushiMsg

            // Play voice response
            if (response.audioPcmChunks.isNotEmpty()) {
                _status.value = AssistantStatus.SPEAKING
                _statusMessage.value = "Arushi speaking (${response.detectedLanguage})..."
                audioPlayerManager.queuePcmChunks(response.audioPcmChunks)
            } else if (response.spokenText.isNotBlank()) {
                // Fallback to Native Android Speech Synthesizer for audible response
                _status.value = AssistantStatus.SPEAKING
                _statusMessage.value = "Arushi speaking (${response.detectedLanguage})..."
                speakWithAndroidTts(response.spokenText, response.detectedLanguage)
            } else {
                _status.value = AssistantStatus.IDLE
                _statusMessage.value = "Ready"
            }
        }
    }

    private fun speakWithAndroidTts(text: String, language: String) {
        if (!isTtsReady || textToSpeech == null) {
            _status.value = AssistantStatus.IDLE
            return
        }

        try {
            val locale = when (language.lowercase()) {
                "hindi" -> Locale("hi", "IN")
                "marathi" -> Locale("mr", "IN")
                "tamil" -> Locale("ta", "IN")
                "telugu" -> Locale("te", "IN")
                "bengali" -> Locale("bn", "IN")
                "gujarati" -> Locale("gu", "IN")
                "punjabi" -> Locale("pa", "IN")
                "hinglish" -> Locale("hi", "IN")
                else -> Locale("en", "IN")
            }

            textToSpeech?.language = locale
            textToSpeech?.speak(text, TextToSpeech.QUEUE_FLUSH, null, UUID.randomUUID().toString())
        } catch (e: Exception) {
            Log.e(TAG, "TTS speak failed: ${e.message}")
            _status.value = AssistantStatus.IDLE
        }
    }

    fun selectContactToCall(contact: ContactMatch) {
        _contactChoices.value = null
        val actionResult = AppActionBridge.makeCall(context, contact.phoneNumber)
        _lastAction.value = actionResult
        val confirmText = "Calling ${contact.name} at ${contact.phoneNumber}."
        _messages.value = _messages.value + ChatMessage(
            sender = "arushi",
            text = confirmText,
            actionResult = actionResult
        )
        speakWithAndroidTts(confirmText, "English")
    }

    fun dismissContactChoices() {
        _contactChoices.value = null
    }

    fun clearActionBanner() {
        _lastAction.value = null
    }

    fun clearChat() {
        interruptAiAudio()
        geminiService.clearHistory()
        _messages.value = listOf(
            ChatMessage(
                sender = "arushi",
                text = "Chat cleared. Main aapki kya madad kar sakti hoon?",
                language = "Hinglish"
            )
        )
        _lastAction.value = null
        _contactChoices.value = null
        _status.value = AssistantStatus.IDLE
        _statusMessage.value = "Arushi is ready. Tap to speak."
    }

    override fun onCleared() {
        super.onCleared()
        voiceInputManager.destroy()
        audioPlayerManager.release()
        try {
            textToSpeech?.stop()
            textToSpeech?.shutdown()
        } catch (_: Exception) {}
    }
}
