package com.example.data

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream

// ==================================================================
// FSM Core: StateEngine
// ==================================================================
class StateEngine(private val context: Context) {
    var currentStateId = "INTAKE"
        private set

    val trackingState = mutableMapOf<String, Any>(
        "age_band" to "",
        "responsive" to false,
        "breathing_normal" to false,
        "alone" to true,
        "ems_called" to false,
        "aed_available" to false,
        "cycle_count" to 0,
        "compressions_done_this_cycle" to 0,
        "breaths_done_this_cycle" to 0,
        "rescuer_count" to 1,
        "rescue_breaths_enabled" to true,
        "back_blows_done" to 0,
        "thrusts_done" to 0,
        "choking_severity" to "",
        "obstruction_cleared" to false,
        "two_min_timer_elapsed" to false,
        "shock_advised" to false
    )

    private val states = mutableMapOf<String, JSONObject>()
    private var metronomeTargetStates = listOf<String>()
    private var metronomeListener: ((Boolean) -> Unit)? = null

    init {
        loadStateMachine()
    }

    private fun loadStateMachine() {
        try {
            val jsonString = context.assets.open("protocol_state_machine.json").bufferedReader().use { it.readText() }
            val root = JSONObject(jsonString)
            
            // Load target states for metronome
            val meta = root.optJSONObject("meta")
            val metronomeSpec = meta?.optJSONObject("metronome_spec")
            val targetStatesJson = metronomeSpec?.optJSONArray("target_states")
            val targets = mutableListOf<String>()
            if (targetStatesJson != null) {
                for (i in 0 until targetStatesJson.length()) {
                    targets.add(targetStatesJson.getString(i))
                }
            }
            metronomeTargetStates = targets

            // Load states
            val statesArray = root.getJSONArray("states")
            for (i in 0 until statesArray.length()) {
                val stateObj = statesArray.getJSONObject(i)
                val id = stateObj.getString("id")
                states[id] = stateObj
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun setMetronomeListener(listener: (Boolean) -> Unit) {
        this.metronomeListener = listener
    }

    fun getCurrentInstruction(): String {
        val stateObj = states[currentStateId]
        return stateObj?.optString("base_instruction", "") ?: ""
    }

    fun handleInput(userText: String): String {
        val stateObj = states[currentStateId] ?: return ""
        val transitions = stateObj.optJSONArray("transitions") ?: return ""
        
        // Match user response category
        val lowerText = userText.lowercase()
        val reply = when {
            lowerText.contains("yes") || lowerText.contains("yeah") || lowerText.contains("yep") -> "YES"
            lowerText.contains("no") || lowerText.contains("nope") || lowerText.contains("not") -> "NO"
            lowerText.contains("unsure") || lowerText.contains("don't know") -> "UNSURE"
            lowerText.contains("conscious") || lowerText.contains("awake") -> "CONSCIOUS"
            lowerText.contains("unconscious") || lowerText.contains("passed out") -> "UNCONSCIOUS"
            lowerText.contains("normal") -> "BREATHING_NORMAL"
            lowerText.contains("gasp") || lowerText.contains("occasional") -> "GASPING_OCCASIONAL"
            lowerText.contains("cleared") -> "CLEARED"
            lowerText.contains("not cleared") -> "NOT_CLEARED"
            lowerText.contains("shock advised") -> "SHOCK_ADVISED"
            lowerText.contains("no shock") -> "SHOCK_NOT_ADVISED"
            lowerText.contains("recovered") -> "RECOVERED"
            lowerText.contains("deteriorat") || lowerText.contains("worse") -> "DETERIORATING"
            lowerText.contains("stop") -> "STOP"
            else -> "YES" // Default fallback
        }

        val intent = when {
            lowerText.contains("chok") -> "CHOKING"
            lowerText.contains("faint") || lowerText.contains("dizzy") -> "FAINT"
            lowerText.contains("heat") || lowerText.contains("hot") || lowerText.contains("exhaust") -> "HEAT"
            else -> ""
        }

        // Set age band if intake
        if (currentStateId == "INTAKE") {
            when {
                lowerText.contains("baby") || lowerText.contains("infant") -> trackingState["age_band"] = "BABY"
                lowerText.contains("child") || lowerText.contains("kid") -> trackingState["age_band"] = "CHILD"
                else -> trackingState["age_band"] = "ADULT"
            }
        }

        // Update tracking state variables
        trackingState["reply"] = reply
        trackingState["intent"] = intent

        // Find matching transition
        for (i in 0 until transitions.length()) {
            val transObj = transitions.getJSONObject(i)
            val guard = transObj.getString("guard")
            if (evaluateGuard(guard, trackingState)) {
                val targetState = transObj.getString("to")
                val action = transObj.optString("action", "")
                if (action.isNotEmpty()) {
                    applyAction(action)
                }
                
                // Transition to new state
                currentStateId = targetState
                
                // Notify metronome listener
                metronomeListener?.invoke(metronomeTargetStates.contains(currentStateId))
                break
            }
        }

        return getCurrentInstruction()
    }

    private fun evaluateGuard(guard: String, variables: Map<String, Any>): Boolean {
        val clean = guard.trim()
        if (clean == "always" || clean == "default") return true
        
        if (clean.contains("&&")) {
            val parts = clean.split("&&")
            return parts.all { evaluateGuard(it, variables) }
        }
        
        val operators = listOf("==", "!=", ">=", "<=", ">", "<", " in ")
        for (op in operators) {
            if (clean.contains(op)) {
                val leftName = clean.substringBefore(op).trim()
                val rightValStr = clean.substringAfter(op).trim()
                val leftVal = variables[leftName]
                
                when (op) {
                    "==" -> {
                        val rightVal = parseValue(rightValStr)
                        return leftVal == rightVal
                    }
                    "!=" -> {
                        val rightVal = parseValue(rightValStr)
                        return leftVal != rightVal
                    }
                    " in " -> {
                        val values = parseList(rightValStr)
                        return values.contains(leftVal?.toString())
                    }
                    ">=" -> {
                        val leftNum = (leftVal as? Number)?.toDouble() ?: 0.0
                        val rightNum = rightValStr.toDoubleOrNull() ?: 0.0
                        return leftNum >= rightNum
                    }
                    "<=" -> {
                        val leftNum = (leftVal as? Number)?.toDouble() ?: 0.0
                        val rightNum = rightValStr.toDoubleOrNull() ?: 0.0
                        return leftNum <= rightNum
                    }
                    ">" -> {
                        val leftNum = (leftVal as? Number)?.toDouble() ?: 0.0
                        val rightNum = rightValStr.toDoubleOrNull() ?: 0.0
                        return leftNum > rightNum
                    }
                    "<" -> {
                        val leftNum = (leftVal as? Number)?.toDouble() ?: 0.0
                        val rightNum = rightValStr.toDoubleOrNull() ?: 0.0
                        return leftNum < rightNum
                    }
                }
            }
        }
        
        val booleanVal = variables[clean]
        if (booleanVal is Boolean) return booleanVal
        
        return false
    }

    private fun parseValue(str: String): Any? {
        val clean = str.trim()
        if (clean == "true") return true
        if (clean == "false") return false
        if (clean == "null") return null
        if (clean.startsWith("'") && clean.endsWith("'")) {
            return clean.removeSurrounding("'")
        }
        return clean.toIntOrNull() ?: clean.toDoubleOrNull() ?: clean
    }

    private fun parseList(str: String): List<String> {
        val clean = str.trim().removeSurrounding("[", "]")
        return clean.split(",").map { it.trim().removeSurrounding("'") }
    }

    private fun applyAction(action: String) {
        val clean = action.trim()
        if (clean.startsWith("set ")) {
            val assignment = clean.substringAfter("set ").trim()
            val name = assignment.substringBefore("=").trim()
            val valStr = assignment.substringAfter("=").trim()
            trackingState[name] = parseValue(valStr) ?: ""
        }
    }
}

// ==================================================================
// Metronome Sidecar: MetronomeManager
// ==================================================================
class MetronomeManager {
    private var job: Job? = null
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private var toneGenerator: ToneGenerator? = null

    init {
        try {
            toneGenerator = ToneGenerator(AudioManager.STREAM_MUSIC, 80)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun start() {
        if (job != null) return
        job = scope.launch {
            while (isActive) {
                try {
                    toneGenerator?.startTone(ToneGenerator.TONE_CDMA_PIP, 60)
                } catch (e: Exception) {
                    e.printStackTrace()
                }
                delay(600) // 100 BPM = 600ms per tick
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }
}

// ==================================================================
// Inference Bridge: AudioPersonaLayer
// ==================================================================
object AudioPersonaLayer {
    fun buildPersonaPrompt(baseInstruction: String, userPrompt: String, history: List<Message>): String {
        val historyStr = StringBuilder()
        history.takeLast(4).forEach { msg ->
            historyStr.append("${if (msg.sender == "user") "Caller" else "Assistant"}: ${msg.text}\n")
        }

        return """
            You are a helpful first-aid assistant. 
            Give short, direct instructions to the caller based on the CPR protocol/checklist below.

            Current Protocol Step checklist instruction: 
            $baseInstruction

            Recent Chat Context:
            $historyStr
            Caller's latest message: $userPrompt

            Response guidelines:
            - Respond to the caller directly, calmly, and naturally.
            - Answer their questions or address their message, then provide the short instruction based on the protocol step.
            - Keep your response very short and concise (under 2 sentences).
            - Output ONLY your direct reply to the caller.
        """.trimIndent()
    }
}
