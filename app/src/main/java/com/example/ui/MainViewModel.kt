package com.example.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppDatabase
import com.example.data.IncidentSummary
import com.example.data.Message
import com.example.data.Repository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val database = AppDatabase.getDatabase(application)
    private val repository = Repository(database.messageDao(), database.incidentSummaryDao())

    private val prefs = application.getSharedPreferences("hayat_prefs", Context.MODE_PRIVATE)

    val messages: StateFlow<List<Message>> = repository.messages
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val summaries: StateFlow<List<IncidentSummary>> = repository.summaries
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private val _isSplashFinished = MutableStateFlow(false)
    val isSplashFinished = _isSplashFinished.asStateFlow()

    private val _isGeneratingSummary = MutableStateFlow(false)
    val isGeneratingSummary = _isGeneratingSummary.asStateFlow()

    private val _isEmergencyCalling = MutableStateFlow(false)
    val isEmergencyCalling = _isEmergencyCalling.asStateFlow()

    private val _emergencyCallCountdown = MutableStateFlow(5)
    val emergencyCallCountdown = _emergencyCallCountdown.asStateFlow()

    // Persisted theme: "System", "Light", "Dark", "Gloomy Solar"
    private val _themeSetting = MutableStateFlow(prefs.getString("theme", "System") ?: "System")
    val themeSetting = _themeSetting.asStateFlow()

    private val _voiceInteractionEnabled = MutableStateFlow(true)
    val voiceInteractionEnabled = _voiceInteractionEnabled.asStateFlow()

    private val _wakeWord = MutableStateFlow("Hey Hayat")
    val wakeWord = _wakeWord.asStateFlow()

    private val _speechOutputEnabled = MutableStateFlow(true)
    val speechOutputEnabled = _speechOutputEnabled.asStateFlow()

    // Persisted address
    private val _currentAddress = MutableStateFlow(
        prefs.getString("address", "Dubai Mall, Downtown") ?: "Dubai Mall, Downtown"
    )
    val currentAddress = _currentAddress.asStateFlow()

    private val _activeTab = MutableStateFlow("Chat")
    val activeTab = _activeTab.asStateFlow()

    private val _bottomSheetOpen = MutableStateFlow(false)
    val bottomSheetOpen = _bottomSheetOpen.asStateFlow()

    // Persisted emergency phone number
    private val _emergencyPhoneNumber = MutableStateFlow(
        prefs.getString("emergency_number", "999") ?: "999"
    )
    val emergencyPhoneNumber = _emergencyPhoneNumber.asStateFlow()

    private val _isListening = MutableStateFlow(false)
    val isListening = _isListening.asStateFlow()

    private val _inputText = MutableStateFlow("")
    val inputText = _inputText.asStateFlow()

    private val _ttsSpeakFlow = MutableSharedFlow<String>()
    val ttsSpeakFlow = _ttsSpeakFlow.asSharedFlow()

    /**
     * Emitted when the countdown reaches 0 — the Activity observes this to fire ACTION_CALL.
     */
    private val _triggerPhoneCall = MutableSharedFlow<String>()
    val triggerPhoneCall: SharedFlow<String> = _triggerPhoneCall.asSharedFlow()

    /**
     * Fired when wake-word is detected — Activity navigates to foreground and calls this.
     */
    private val _wakeWordDetected = MutableSharedFlow<Unit>()
    val wakeWordDetected: SharedFlow<Unit> = _wakeWordDetected.asSharedFlow()

    private val _localAiStatus = MutableStateFlow("Gemma 4 Offline (Ready to load)")
    val localAiStatus = _localAiStatus.asStateFlow()

    init {
        viewModelScope.launch {
            _localAiStatus.value = com.example.data.LiteRTLMHelper.getStatus()
            // Warm up the local Gemma 4 model asynchronously on app launch
            com.example.data.LiteRTLMHelper.initialize(application)
            _localAiStatus.value = com.example.data.LiteRTLMHelper.getStatus()
        }
        viewModelScope.launch {
            delay(1500)
            _isSplashFinished.value = true
            delay(200)
            if (messages.value.isEmpty()) {
                repository.insertMessage(
                    Message(
                        sender = "assistant",
                        text = "Hello. I am Hayat, your AI emergency dispatch assistant. How can I help you today?"
                    )
                )
            }
        }
    }

    fun reloadLocalAi() {
        viewModelScope.launch {
            _localAiStatus.value = "Initializing Gemma 4..."
            com.example.data.LiteRTLMHelper.resetState()
            com.example.data.LiteRTLMHelper.initialize(getApplication())
            _localAiStatus.value = com.example.data.LiteRTLMHelper.getStatus()
        }
    }

    fun selectTab(tab: String) {
        if (tab == "Settings") {
            _bottomSheetOpen.value = true
        } else {
            _activeTab.value = tab
        }
    }

    fun setBottomSheetOpen(open: Boolean) {
        _bottomSheetOpen.value = open
    }

    fun updateTheme(theme: String) {
        _themeSetting.value = theme
        prefs.edit().putString("theme", theme).apply()
    }

    fun toggleVoiceInteraction() {
        _voiceInteractionEnabled.value = !_voiceInteractionEnabled.value
    }

    fun setWakeWord(word: String) {
        _wakeWord.value = word
    }

    fun toggleSpeechOutput() {
        _speechOutputEnabled.value = !_speechOutputEnabled.value
    }

    fun updateAddress(address: String) {
        _currentAddress.value = address
        prefs.edit().putString("address", address).apply()
    }

    fun updateEmergencyPhoneNumber(number: String) {
        _emergencyPhoneNumber.value = number
        prefs.edit().putString("emergency_number", number).apply()
    }

    fun setListening(listening: Boolean) {
        _isListening.value = listening
    }

    fun updateInputText(text: String) {
        _inputText.value = text
    }

    fun sendMessage(text: String) {
        if (text.isBlank()) return
        viewModelScope.launch {
            val userMsg = Message(sender = "user", text = text)
            repository.insertMessage(userMsg)

            val history = messages.value
            val aiMsg = repository.sendMessageToAI(text, history, getApplication<Application>())
            _localAiStatus.value = com.example.data.LiteRTLMHelper.getStatus()
            repository.insertMessage(aiMsg)

            if (_speechOutputEnabled.value) {
                _ttsSpeakFlow.emit(aiMsg.text)
            }
        }
    }

    /**
     * Inserts a message from the assistant directly (used by wake-word trigger).
     */
    fun sendAssistantMessage(text: String) {
        viewModelScope.launch {
            // Ensure we're on the Chat tab so the user sees it
            _activeTab.value = "Chat"
            val msg = Message(sender = "assistant", text = text, isEmergency = false)
            repository.insertMessage(msg)
            if (_speechOutputEnabled.value) {
                _ttsSpeakFlow.emit(text)
            }
        }
    }

    /**
     * Called when wake-word fires from the Activity.
     */
    fun onWakeWordDetected() {
        viewModelScope.launch {
            _wakeWordDetected.emit(Unit)
            sendAssistantMessage("I'm here. What happened?")
        }
    }

    fun sendQuickReport(incidentType: String) {
        viewModelScope.launch {
            val prompt = "Report incident: $incidentType"
            val userMsg = Message(sender = "user", text = prompt)
            repository.insertMessage(userMsg)

            val history = messages.value
            val aiMsg = repository.sendMessageToAI(prompt, history, getApplication<Application>())
            _localAiStatus.value = com.example.data.LiteRTLMHelper.getStatus()
            repository.insertMessage(aiMsg)

            if (_speechOutputEnabled.value) {
                _ttsSpeakFlow.emit(aiMsg.text)
            }
        }
    }

    /**
     * Starts the countdown overlay and fires ACTION_CALL when it hits 0.
     */
    fun startEmergencyCall() {
        viewModelScope.launch {
            _isEmergencyCalling.value = true
            _emergencyCallCountdown.value = 5
            while (_emergencyCallCountdown.value > 0 && _isEmergencyCalling.value) {
                delay(1000)
                if (_isEmergencyCalling.value) {
                    _emergencyCallCountdown.value -= 1
                }
            }
            // Countdown complete — signal the Activity to fire the real phone call
            if (_isEmergencyCalling.value) {
                _triggerPhoneCall.emit(_emergencyPhoneNumber.value)
                _isEmergencyCalling.value = false
            }
        }
    }

    fun cancelEmergencyCall() {
        _isEmergencyCalling.value = false
        _emergencyCallCountdown.value = 5
    }

    fun generateSummary() {
        if (messages.value.isEmpty()) return
        viewModelScope.launch {
            _isGeneratingSummary.value = true
            delay(1500)
            val summary = repository.generateIncidentSummary(messages.value, getApplication<Application>())
            repository.insertSummary(summary)
            _isGeneratingSummary.value = false
            _activeTab.value = "Logs"
        }
    }

    fun deleteSummary(id: Int) {
        viewModelScope.launch {
            repository.deleteSummary(id)
        }
    }

    fun clearAllData() {
        viewModelScope.launch {
            repository.clearMessages()
            repository.clearSummaries()
            repository.insertMessage(
                Message(
                    sender = "assistant",
                    text = "Hello. I am Hayat, your AI emergency dispatch assistant. How can I help you today?"
                )
            )
        }
    }
}
