package com.example.data

import com.example.BuildConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Backend
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class Repository(
    private val messageDao: MessageDao,
    private val incidentSummaryDao: IncidentSummaryDao
) {
    val messages: Flow<List<Message>> = messageDao.getAllMessages()
    val summaries: Flow<List<IncidentSummary>> = incidentSummaryDao.getAllSummaries()

    suspend fun insertMessage(message: Message) {
        messageDao.insertMessage(message)
    }

    suspend fun clearMessages() {
        messageDao.clearAllMessages()
    }

    suspend fun insertSummary(summary: IncidentSummary) {
        incidentSummaryDao.insertSummary(summary)
    }

    suspend fun deleteSummary(id: Int) {
        incidentSummaryDao.deleteSummaryById(id)
    }

    suspend fun clearSummaries() {
        incidentSummaryDao.clearAllSummaries()
    }

    private var stateEngine: StateEngine? = null
    private val metronomeManager = MetronomeManager()

    private fun getOrInitStateEngine(context: android.content.Context): StateEngine {
        var engine = stateEngine
        if (engine == null) {
            engine = StateEngine(context)
            engine.setMetronomeListener { shouldTick ->
                if (shouldTick) {
                    metronomeManager.start()
                } else {
                    metronomeManager.stop()
                }
            }
            stateEngine = engine
        }
        return engine
    }

    /**
     * Send message to AI. Uses real Gemma 4 (LiteRT-LM) on-device FSM state machine if ready.
     */
    suspend fun sendMessageToAI(userPrompt: String, history: List<Message>, context: android.content.Context): Message = withContext(Dispatchers.IO) {
        // Initialize local model on background thread
        LiteRTLMHelper.initialize(context)

        // Advance FSM core deterministically
        val engine = getOrInitStateEngine(context)
        val baseInstruction = engine.handleInput(userPrompt)

        if (LiteRTLMHelper.isReady()) {
            try {
                // Pass base instruction through the AudioPersonaLayer to the local Gemma 4 runtime
                val personaPrompt = AudioPersonaLayer.buildPersonaPrompt(baseInstruction, userPrompt, history)
                val responseText = LiteRTLMHelper.generateResponse(personaPrompt)
                if (responseText.isNotEmpty()) {
                    return@withContext Message(
                        sender = "assistant",
                        text = responseText.trim(),
                        isEmergency = true
                    )
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        val apiKey = BuildConfig.GEMINI_API_KEY
        val isValidKey = apiKey.isNotEmpty() && !apiKey.startsWith("MY_GEMINI") && !apiKey.startsWith("placeholder")

        if (isValidKey) {
            try {
                // Build contents history
                val contentsList = mutableListOf<Content>()
                history.forEach { msg ->
                    contentsList.add(Content(parts = listOf(Part(text = msg.text))))
                }
                // Append newest user message
                contentsList.add(Content(parts = listOf(Part(text = userPrompt))))

                val systemInstructionText = """
                    You are HayatAI, an official AI Emergency Dispatch Assistant in Dubai, UAE.
                    Your tone must be calm, reassuring, highly professional, and extremely concise. 
                    Ask only one critical safety question at a time.
                    Keep responses short (under 2-3 sentences), tailored to an emergency mobile chat screen.
                    Focus on coordinating dispatch services (Ambulance, Police, or Civil Defence).
                    Reference landmarks like Sheikh Zayed Road, Dubai Mall, Downtown Dubai, or Dubai Marina when appropriate.
                """.trimIndent()

                val request = GeminiRequest(
                    contents = contentsList,
                    systemInstruction = Content(parts = listOf(Part(text = systemInstructionText))),
                    generationConfig = GenerationConfig(temperature = 0.4)
                )

                val response = RetrofitClient.service.generateContent(apiKey, request)
                val responseText = response.candidates?.firstOrNull()?.content?.parts?.firstOrNull()?.text
                if (!responseText.isNullOrBlank()) {
                    return@withContext Message(
                        sender = "assistant",
                        text = responseText,
                        isEmergency = responseText.contains("ambulance", ignoreCase = true) || 
                                      responseText.contains("police", ignoreCase = true) ||
                                      responseText.contains("999", ignoreCase = true)
                    )
                }
            } catch (e: Exception) {
                // Fallback to simulation below if API fails
            }
        }

        // --- SIMULATED EMERGENCY DISPATCHER STATE MACHINE ---
        val cleanPrompt = userPrompt.lowercase()
        val responseText = when {
            cleanPrompt.contains("accident") || cleanPrompt.contains("collision") || cleanPrompt.contains("crash") -> {
                "Understood. I am connecting to the nearest traffic dispatch. Are there any injuries reported at the scene?"
            }
            cleanPrompt.contains("yes") || cleanPrompt.contains("injury") || cleanPrompt.contains("hurt") || cleanPrompt.contains("bleed") -> {
                "Copy that. Dispatching EMS Unit 4 and Dubai Police Traffic Patrol to Sheikh Zayed Road immediately (ETA 4 minutes). Please stay at a safe distance from the vehicles."
            }
            cleanPrompt.contains("no") || cleanPrompt.contains("minor") || cleanPrompt.contains("okay") -> {
                "Understood. I have logged a minor incident report for Dubai Police. A patrol vehicle has been dispatched for traffic clearance."
            }
            cleanPrompt.contains("medical") || cleanPrompt.contains("heart") || cleanPrompt.contains("breath") -> {
                "Emergency medical services are being alerted. Please confirm if the individual is conscious and breathing."
            }
            else -> {
                "Understood. HayatAI dispatch system activated. I am monitoring your location at Dubai Mall, Downtown. Please use the slider below to trigger a direct call if you need immediate rescue patrol."
            }
        }

        return@withContext Message(
            sender = "assistant",
            text = responseText,
            isEmergency = responseText.contains("EMS", ignoreCase = true) || responseText.contains("Police", ignoreCase = true)
        )
    }

    suspend fun generateIncidentSummary(history: List<Message>, context: android.content.Context): IncidentSummary = withContext(Dispatchers.IO) {
        LiteRTLMHelper.initialize(context)

        if (LiteRTLMHelper.isReady()) {
            try {
                val jsonArray = JSONArray()
                history.forEach { msg ->
                    val jsonObj = JSONObject()
                    jsonObj.put("timestamp", msg.timestamp)
                    jsonObj.put("sender", msg.sender)
                    jsonObj.put("text", msg.text)
                    jsonArray.put(jsonObj)
                }
                val conversationJson = jsonArray.toString(2)

                val prompt = """
                    System: You are an official UAE Paramedic Handover Summary Generator. Keep the timestamps exactly as is.
                    Generate a detailed handover summary to the paramedics / things to note about the patient from the conversation logs below:

                    Conversation JSON logs:
                    $conversationJson

                    Summary:
                """.trimIndent()

                val responseText = LiteRTLMHelper.generateResponse(prompt)
                if (responseText.isNotEmpty()) {
                    return@withContext IncidentSummary(
                        title = "Paramedic Handover-" + System.currentTimeMillis().toString().takeLast(4),
                        summaryText = responseText.trim()
                    )
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        val apiKey = BuildConfig.GEMINI_API_KEY
        val isValidKey = apiKey.isNotEmpty() && !apiKey.startsWith("MY_GEMINI") && !apiKey.startsWith("placeholder")

        // JSONize the conversation logs
        val jsonArray = JSONArray()
        history.forEach { msg ->
            val jsonObj = JSONObject()
            jsonObj.put("timestamp", msg.timestamp)
            jsonObj.put("sender", msg.sender)
            jsonObj.put("text", msg.text)
            jsonArray.put(jsonObj)
        }
        val conversationJson = jsonArray.toString(2)

        val prompt = """
            Generate a detailed handover summary to the paramedics / things to note about the patient. Keep the timestamps as is.

            Conversation JSON logs:
            $conversationJson
        """.trimIndent()

        if (isValidKey) {
            try {
                val request = GeminiRequest(
                    contents = listOf(Content(parts = listOf(Part(text = prompt)))),
                    systemInstruction = Content(parts = listOf(Part(text = "You are an official UAE Paramedic Handover Summary Generator. Keep the timestamps exactly as is.")))
                )

                val response = RetrofitClient.service.generateGemmaContent(apiKey, request)
                val responseText = response.candidates?.firstOrNull()?.content?.parts?.firstOrNull()?.text
                if (!responseText.isNullOrBlank()) {
                    return@withContext IncidentSummary(
                        title = "Paramedic Handover-" + System.currentTimeMillis().toString().takeLast(4),
                        summaryText = responseText
                    )
                }
            } catch (e: Exception) {
                // Fallback to simulated summary
            }
        }

        // Simulated highly structured paramedic handover summary
        val offlineSummaryBuilder = java.lang.StringBuilder()
        offlineSummaryBuilder.append("==================================================\n")
        offlineSummaryBuilder.append("OFFLINE PARAMEDIC HANDOVER SUMMARY (SIMULATED)\n")
        offlineSummaryBuilder.append("==================================================\n")
        offlineSummaryBuilder.append("TIMESTAMPS AND LOGS:\n")
        history.forEach { msg ->
            val timeString = java.text.SimpleDateFormat("hh:mm:ss a", java.util.Locale.getDefault()).format(java.util.Date(msg.timestamp))
            offlineSummaryBuilder.append("[$timeString] ${msg.sender.uppercase()}: ${msg.text}\n")
        }
        offlineSummaryBuilder.append("\nTHINGS TO NOTE ABOUT THE PATIENT:\n")
        val conversationLogsLower = history.joinToString(" ").lowercase()
        if (conversationLogsLower.contains("accident") || conversationLogsLower.contains("crash") || conversationLogsLower.contains("collision")) {
            offlineSummaryBuilder.append("- Patient was involved in a motor vehicle collision / traffic accident.\n")
        } else {
            offlineSummaryBuilder.append("- Patient contacted emergency dispatch services.\n")
        }
        if (conversationLogsLower.contains("yes") || conversationLogsLower.contains("injury") || conversationLogsLower.contains("hurt") || conversationLogsLower.contains("bleed")) {
            offlineSummaryBuilder.append("- WARNING: Injuries are reported at the scene.\n")
            offlineSummaryBuilder.append("- Severity: CRITICAL. EMS/Paramedic unit routed.\n")
        } else {
            offlineSummaryBuilder.append("- Severity: MINOR. No immediate severe injuries reported in conversation logs.\n")
        }
        offlineSummaryBuilder.append("- GPS Tracking: Active (Sheikh Zayed Road, Dubai Mall area).\n")
        offlineSummaryBuilder.append("==================================================")
        val summaryDetails = offlineSummaryBuilder.toString()

        return@withContext IncidentSummary(
            title = "Paramedic Handover-" + System.currentTimeMillis().toString().takeLast(4),
            summaryText = summaryDetails
        )
    }
}

object LiteRTLMHelper {
    private var engine: Engine? = null
    private var isInitializing = false
    private var isInitialized = false
    private var initError: String? = null

    @Synchronized
    fun resetState() {
        try {
            engine?.close()
        } catch (e: Exception) {
            e.printStackTrace()
        }
        engine = null
        isInitialized = false
        isInitializing = false
        initError = null
    }

    fun getStatus(): String {
        return when {
            isInitialized -> "Local Gemma 4 Active"
            isInitializing -> "Initializing Gemma 4..."
            initError != null -> "Gemma 4 Load Error: $initError"
            else -> "Gemma 4 Offline (Ready to load)"
        }
    }

    fun isReady(): Boolean = isInitialized

    fun getModelFile(context: android.content.Context): File? {
        val paths = listOf(
            File(context.getExternalFilesDir(null), "gemma-4-E2B-it.litertlm").absolutePath,
            "/sdcard/Android/data/com.aistudio.hayatai.eubxzk/files/gemma-4-E2B-it.litertlm",
            "/sdcard/Download/gemma-4-E2B-it.litertlm",
            "/storage/emulated/0/Download/gemma-4-E2B-it.litertlm"
        )
        for (path in paths) {
            val file = File(path)
            if (file.exists() && file.isFile) {
                return file
            }
        }
        return null
    }

    @Synchronized
    fun initialize(context: android.content.Context) {
        if (isInitialized || isInitializing) return
        val modelFile = getModelFile(context)
        if (modelFile == null) {
            initError = "Model file not found inside app external files or Downloads folder."
            return
        }

        isInitializing = true
        initError = null
        try {
            val config = EngineConfig(
                modelPath = modelFile.absolutePath,
                backend = Backend.GPU(),
                cacheDir = context.cacheDir.absolutePath
            )
            val newEngine = Engine(config)
            newEngine.initialize()
            engine = newEngine
            isInitialized = true
        } catch (e: Exception) {
            e.printStackTrace()
            // Fallback to CPU
            try {
                val cpuConfig = EngineConfig(
                    modelPath = modelFile.absolutePath,
                    backend = Backend.CPU(),
                    cacheDir = context.cacheDir.absolutePath
                )
                val newEngine = Engine(cpuConfig)
                newEngine.initialize()
                engine = newEngine
                isInitialized = true
            } catch (ex: Exception) {
                ex.printStackTrace()
                initError = ex.message ?: "Failed to initialize engine"
            }
        } finally {
            isInitializing = false
        }
    }

    suspend fun generateResponse(prompt: String): String {
        val currentEngine = engine ?: throw IllegalStateException("LiteRT-LM Engine not initialized")
        val responseBuilder = java.lang.StringBuilder()
        val userMsg = com.google.ai.edge.litertlm.Message.user(prompt)
        currentEngine.createConversation().use { conversation ->
            conversation.sendMessageAsync(userMsg).collect { token ->
                for (content in token.contents.contents) {
                    if (content is com.google.ai.edge.litertlm.Content.Text) {
                        responseBuilder.append(content.text)
                    }
                }
            }
        }
        return responseBuilder.toString()
    }
}
