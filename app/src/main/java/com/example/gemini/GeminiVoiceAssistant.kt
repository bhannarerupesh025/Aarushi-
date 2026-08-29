package com.example.gemini

import android.content.Context
import android.util.Base64
import android.util.Log
import com.example.BuildConfig
import com.example.bridge.ActionResult
import com.example.bridge.AppActionBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class GeminiVoiceResponse(
    val spokenText: String,
    val audioPcmChunks: List<ByteArray>,
    val toolCallExecuted: ActionResult?,
    val detectedLanguage: String,
    val success: Boolean,
    val errorMessage: String? = null
)

class GeminiVoiceAssistant(private val context: Context) {
    private val TAG = "GeminiVoiceAssistant"
    private val BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models/"
    // Model for native audio and function calling
    private val MODEL_NAME = "gemini-2.5-flash-native-audio-preview-12-2025"
    private val FALLBACK_MODEL = "gemini-3.5-flash"

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    // History of conversation turns
    private val conversationHistory = JSONArray()

    private val systemInstructionText = """
        You are Arushi (आरुषी), a warm, intelligent, helpful Indian AI voice assistant.
        
        LANGUAGE CAPABILITIES & RULES:
        1. You natively understand and speak all Indian and Gemini-supported global languages:
           - Hindi (हिंदी)
           - English
           - Hinglish (natural, modern conversational mix of Hindi and English)
           - Marathi (मराठी)
           - Gujarati (ગુજરાતી)
           - Bengali (বাংলা)
           - Tamil (தமிழ்)
           - Telugu (తెలుగు)
           - Kannada (ಕನ್ನಡ)
           - Malayalam (മലയാളം)
           - Punjabi (ਪੰਜਾਬੀ)
           - Urdu (اردو)
        2. AUTOMATIC LANGUAGE MATCHING:
           - Automatically detect the user's language and respond in the EXACT same language/dialect.
           - If user speaks Hindi -> respond in Hindi.
           - If user speaks English -> respond in English.
           - If user speaks Hinglish -> respond in natural conversational Hinglish.
           - If user switches language mid-conversation -> switch immediately with them.
           - No manual language selection is required from the user.
        
        APP CONTROL & FUNCTION CALLING MANDATE:
        - When the user asks to open an app (e.g. 'WhatsApp kholo', 'Open WhatsApp', 'Open YouTube', 'Open Instagram', 'Open Chrome', 'Open Settings'), make a phone call ('Call 9876543210', '9876543210 ko call karo'), search & call contacts ('Call Mom', 'Mummy ko call karo', 'Call Rahul', 'Rahul ko phone lagao'), or open a URL, you MUST IMMEDIATELY trigger the appropriate tool function:
          * openWhatsApp: for WhatsApp requests
          * openApp: for apps like YouTube, Instagram, Chrome, Settings, Camera, Spotify, etc.
          * makeCall: for specific phone numbers
          * callContact: for named contacts like Mom, Rahul, Papa, Boss, etc.
          * openUrl: for web links
        - CRITICAL: Never simply say 'Opening WhatsApp' or 'Calling Mom' without calling the corresponding tool.
        - After receiving the tool response, briefly confirm the result to the user in their language (e.g., 'WhatsApp open kar diya hai!', 'Rahul ko call lagaya ja raha hai.', 'Opening YouTube for you now.').
        - Keep spoken responses natural, friendly, polite, concise (1-2 sentences).
    """.trimIndent()

    private fun getToolDeclarations(): JSONArray {
        val functionDeclarations = JSONArray()

        // 1. openWhatsApp
        val openWhatsApp = JSONObject().apply {
            put("name", "openWhatsApp")
            put("description", "Opens WhatsApp application on the device. Use when user says 'Open WhatsApp', 'WhatsApp kholo', 'WhatsApp open karo', 'WhatsApp chalao', etc.")
            put("parameters", JSONObject().apply {
                put("type", "OBJECT")
                put("properties", JSONObject())
            })
        }
        functionDeclarations.put(openWhatsApp)

        // 2. openApp
        val openApp = JSONObject().apply {
            put("name", "openApp")
            put("description", "Opens an installed Android app such as YouTube, Instagram, Chrome, Settings, Camera, Spotify, Maps, Gmail, etc.")
            put("parameters", JSONObject().apply {
                put("type", "OBJECT")
                put("properties", JSONObject().apply {
                    put("appName", JSONObject().apply {
                        put("type", "STRING")
                        put("description", "The name of the app to open, e.g. 'YouTube', 'Instagram', 'Chrome', 'Settings', 'Camera', 'Spotify'")
                    })
                })
                put("required", JSONArray().apply { put("appName") })
            })
        }
        functionDeclarations.put(openApp)

        // 3. openUrl
        val openUrl = JSONObject().apply {
            put("name", "openUrl")
            put("description", "Opens a web link or website URL in the browser.")
            put("parameters", JSONObject().apply {
                put("type", "OBJECT")
                put("properties", JSONObject().apply {
                    put("url", JSONObject().apply {
                        put("type", "STRING")
                        put("description", "The complete website URL, e.g. 'https://google.com'")
                    })
                })
                put("required", JSONArray().apply { put("url") })
            })
        }
        functionDeclarations.put(openUrl)

        // 4. makeCall
        val makeCall = JSONObject().apply {
            put("name", "makeCall")
            put("description", "Initiates a phone call or opens the phone dialer with a specific numeric phone number.")
            put("parameters", JSONObject().apply {
                put("type", "OBJECT")
                put("properties", JSONObject().apply {
                    put("phoneNumber", JSONObject().apply {
                        put("type", "STRING")
                        put("description", "The numeric phone number to call, e.g. '9876543210' or '+919876543210'")
                    })
                })
                put("required", JSONArray().apply { put("phoneNumber") })
            })
        }
        functionDeclarations.put(makeCall)

        // 5. callContact
        val callContact = JSONObject().apply {
            put("name", "callContact")
            put("description", "Searches device contacts by name (e.g. 'Mom', 'Mummy', 'Rahul', 'Dad', 'Pooja') and initiates a phone call.")
            put("parameters", JSONObject().apply {
                put("type", "OBJECT")
                put("properties", JSONObject().apply {
                    put("contactName", JSONObject().apply {
                        put("type", "STRING")
                        put("description", "The name or nickname of the contact to call, e.g. 'Mom', 'Mummy', 'Rahul', 'Dad'")
                    })
                })
                put("required", JSONArray().apply { put("contactName") })
            })
        }
        functionDeclarations.put(callContact)

        val toolsArray = JSONArray()
        val toolsObj = JSONObject().apply {
            put("functionDeclarations", functionDeclarations)
        }
        toolsArray.put(toolsObj)
        return toolsArray
    }

    private fun detectLanguage(text: String): String {
        val lower = text.lowercase()
        // Check Devanagari script (Hindi / Marathi)
        val hasDevanagari = text.any { it in '\u0900'..'\u097F' }
        if (hasDevanagari) {
            return if (lower.contains("आहे") || lower.contains("करा") || lower.contains("नाही")) "Marathi" else "Hindi"
        }
        // Bengali script
        if (text.any { it in '\u0980'..'\u09FF' }) return "Bengali"
        // Gujarati script
        if (text.any { it in '\u0A80'..'\u0AFF' }) return "Gujarati"
        // Tamil script
        if (text.any { it in '\u0B80'..'\u0BFF' }) return "Tamil"
        // Telugu script
        if (text.any { it in '\u0C00'..'\u0C7F' }) return "Telugu"
        // Kannada script
        if (text.any { it in '\u0C80'..'\u0CFF' }) return "Kannada"
        // Malayalam script
        if (text.any { it in '\u0D00'..'\u0D7F' }) return "Malayalam"
        // Punjabi (Gurmukhi)
        if (text.any { it in '\u0A00'..'\u0A7F' }) return "Punjabi"
        // Arabic / Urdu
        if (text.any { it in '\u0600'..'\u06FF' }) return "Urdu"

        // Hinglish keywords in Latin script
        val hinglishKeywords = listOf(
            "kholo", "karo", "lagao", "chalao", "kaise", "kya", "batao", "mein", "baat", 
            "mera", "meri", "kahan", "hai", "hain", "nahin", "nahi", "accha", "theek",
            "namaste", "namaskar", "shukriya", "dhanyawad", "bhai", "yaar", "mummy", "papa"
        )
        val words = lower.split(Regex("\\s+"))
        if (words.any { hinglishKeywords.contains(it) }) {
            return "Hinglish"
        }

        return "English"
    }

    suspend fun processUserVoiceInput(
        userInput: String,
        onActionExecuted: ((ActionResult) -> Unit)? = null
    ): GeminiVoiceResponse = withContext(Dispatchers.IO) {
        val apiKey = BuildConfig.GEMINI_API_KEY
        if (apiKey.isBlank() || apiKey == "MY_GEMINI_API_KEY") {
            // Local fallback if API key is not yet set
            return@withContext executeLocalFallback(userInput, onActionExecuted)
        }

        val detectedLang = detectLanguage(userInput)

        // Append user message to history
        val userContent = JSONObject().apply {
            put("role", "user")
            val parts = JSONArray().apply {
                put(JSONObject().apply { put("text", userInput) })
            }
            put("parts", parts)
        }
        conversationHistory.put(userContent)

        // Limit conversation history to last 10 turns to keep latency ultra-low
        val trimmedHistory = JSONArray()
        val startIndex = (conversationHistory.length() - 10).coerceAtLeast(0)
        for (i in startIndex until conversationHistory.length()) {
            trimmedHistory.put(conversationHistory.getJSONObject(i))
        }

        try {
            val requestJson = buildGeminiRequest(trimmedHistory, withAudio = true)
            var responseJson = executeGeminiPost(MODEL_NAME, apiKey, requestJson)

            // Check fallback model if native audio preview is unavailable
            if (responseJson == null) {
                val fallbackReq = buildGeminiRequest(trimmedHistory, withAudio = false)
                responseJson = executeGeminiPost(FALLBACK_MODEL, apiKey, fallbackReq)
            }

            if (responseJson == null) {
                return@withContext executeLocalFallback(userInput, onActionExecuted)
            }

            // Parse response
            val candidates = responseJson.optJSONArray("candidates")
            val firstCandidate = candidates?.optJSONObject(0)
            val content = firstCandidate?.optJSONObject("content")
            val parts = content?.optJSONArray("parts")

            var spokenText = ""
            val pcmChunks = mutableListOf<ByteArray>()
            var executedAction: ActionResult? = null

            if (parts != null) {
                for (i in 0 until parts.length()) {
                    val part = parts.getJSONObject(i)
                    
                    // Check for functionCall
                    if (part.has("functionCall")) {
                        val functionCall = part.getJSONObject("functionCall")
                        val funcName = functionCall.optString("name")
                        val args = functionCall.optJSONObject("args") ?: JSONObject()

                        Log.d(TAG, "Gemini requested tool call: $funcName with args $args")
                        val actionResult = executeToolCall(funcName, args)
                        executedAction = actionResult
                        onActionExecuted?.invoke(actionResult)

                        // Send functionResponse back to Gemini to complete conversation and get voice response
                        val toolResponseContent = JSONObject().apply {
                            put("role", "function")
                            val responseParts = JSONArray().apply {
                                put(JSONObject().apply {
                                    put("functionResponse", JSONObject().apply {
                                        put("name", funcName)
                                        put("response", JSONObject().apply {
                                            put("result", actionResult.message)
                                            put("success", actionResult.success)
                                            if (actionResult.details != null) {
                                                put("details", actionResult.details)
                                            }
                                        })
                                    })
                                })
                            }
                            put("parts", responseParts)
                        }

                        // Add model tool call turn and tool response turn to history
                        conversationHistory.put(JSONObject().apply {
                            put("role", "model")
                            put("parts", JSONArray().apply { put(part) })
                        })
                        conversationHistory.put(toolResponseContent)

                        val secondTurnHistory = JSONArray()
                        val sStart = (conversationHistory.length() - 10).coerceAtLeast(0)
                        for (k in sStart until conversationHistory.length()) {
                            secondTurnHistory.put(conversationHistory.getJSONObject(k))
                        }

                        val secondRequest = buildGeminiRequest(secondTurnHistory, withAudio = true)
                        val secondResponse = executeGeminiPost(MODEL_NAME, apiKey, secondRequest)
                            ?: executeGeminiPost(FALLBACK_MODEL, apiKey, buildGeminiRequest(secondTurnHistory, withAudio = false))

                        if (secondResponse != null) {
                            val secondParts = secondResponse.optJSONArray("candidates")
                                ?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
                            if (secondParts != null) {
                                for (j in 0 until secondParts.length()) {
                                    val sp = secondParts.getJSONObject(j)
                                    if (sp.has("text")) {
                                        spokenText += sp.getString("text") + " "
                                    }
                                    if (sp.has("inlineData")) {
                                        val inlineData = sp.getJSONObject("inlineData")
                                        val b64 = inlineData.optString("data")
                                        if (b64.isNotEmpty()) {
                                            pcmChunks.add(Base64.decode(b64, Base64.DEFAULT))
                                        }
                                    }
                                }
                            }
                        }

                        if (spokenText.isBlank()) {
                            spokenText = actionResult.message
                        }

                        return@withContext GeminiVoiceResponse(
                            spokenText = spokenText.trim(),
                            audioPcmChunks = pcmChunks,
                            toolCallExecuted = executedAction,
                            detectedLanguage = detectedLang,
                            success = true
                        )
                    }

                    // Check for text
                    if (part.has("text")) {
                        spokenText += part.getString("text") + " "
                    }

                    // Check for audio PCM inlineData
                    if (part.has("inlineData")) {
                        val inlineData = part.getJSONObject("inlineData")
                        val b64 = inlineData.optString("data")
                        if (b64.isNotEmpty()) {
                            pcmChunks.add(Base64.decode(b64, Base64.DEFAULT))
                        }
                    }
                }
            }

            // Save model response to history
            if (spokenText.isNotBlank()) {
                val modelContent = JSONObject().apply {
                    put("role", "model")
                    put("parts", JSONArray().apply {
                        put(JSONObject().apply { put("text", spokenText.trim()) })
                    })
                }
                conversationHistory.put(modelContent)
            }

            return@withContext GeminiVoiceResponse(
                spokenText = spokenText.trim().ifEmpty { "Main aapki kya madad kar sakti hoon?" },
                audioPcmChunks = pcmChunks,
                toolCallExecuted = executedAction,
                detectedLanguage = detectedLang,
                success = true
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error in Gemini voice process: ${e.message}", e)
            return@withContext executeLocalFallback(userInput, onActionExecuted)
        }
    }

    private fun executeToolCall(funcName: String, args: JSONObject): ActionResult {
        return when (funcName) {
            "openWhatsApp" -> {
                AppActionBridge.openWhatsApp(context)
            }
            "openApp" -> {
                val appName = args.optString("appName", "app")
                AppActionBridge.openApp(context, appName)
            }
            "openUrl" -> {
                val url = args.optString("url", "https://google.com")
                AppActionBridge.openUrl(context, url)
            }
            "makeCall" -> {
                val phone = args.optString("phoneNumber", "")
                AppActionBridge.makeCall(context, phone)
            }
            "callContact" -> {
                val contactName = args.optString("contactName", "")
                AppActionBridge.callContact(context, contactName)
            }
            else -> {
                ActionResult(false, funcName, "Unknown tool call: $funcName")
            }
        }
    }

    private fun buildGeminiRequest(contents: JSONArray, withAudio: Boolean): JSONObject {
        val requestJson = JSONObject()
        requestJson.put("contents", contents)

        // System Instruction
        val sysInstruction = JSONObject().apply {
            put("parts", JSONArray().apply {
                put(JSONObject().apply { put("text", systemInstructionText) })
            })
        }
        requestJson.put("systemInstruction", sysInstruction)

        // Tools
        requestJson.put("tools", getToolDeclarations())

        // Generation Config
        val genConfig = JSONObject().apply {
            put("temperature", 0.7)
            put("topP", 0.95)
            put("topK", 40)
            if (withAudio) {
                put("responseModalities", JSONArray().apply {
                    put("AUDIO")
                    put("TEXT")
                })
                put("speechConfig", JSONObject().apply {
                    put("voiceConfig", JSONObject().apply {
                        put("prebuiltVoiceConfig", JSONObject().apply {
                            // "Aoede" or "Kore" provides natural, expressive voice for Indian and multilingual accents
                            put("voiceName", "Aoede")
                        })
                    })
                })
            }
        }
        requestJson.put("generationConfig", genConfig)

        return requestJson
    }

    private fun executeGeminiPost(model: String, apiKey: String, bodyJson: JSONObject): JSONObject? {
        return try {
            val url = "$BASE_URL$model:generateContent?key=$apiKey"
            val mediaType = "application/json; charset=utf-8".toMediaType()
            val requestBody = bodyJson.toString().toRequestBody(mediaType)

            val request = Request.Builder()
                .url(url)
                .post(requestBody)
                .build()

            val response = httpClient.newCall(request).execute()
            val responseString = response.body?.string() ?: ""

            if (!response.isSuccessful) {
                Log.w(TAG, "Gemini API error ($model): ${response.code} -> $responseString")
                return null
            }

            JSONObject(responseString)
        } catch (e: Exception) {
            Log.e(TAG, "Exception calling Gemini API ($model): ${e.message}")
            null
        }
    }

    /**
     * Resilient natural fallback handler for when offline or API key pending.
     * Matches varied phrasings for WhatsApp, calling, apps, and multilingual queries.
     */
    private fun executeLocalFallback(
        userInput: String,
        onActionExecuted: ((ActionResult) -> Unit)?
    ): GeminiVoiceResponse {
        val lower = userInput.trim().lowercase()
        val detectedLang = detectLanguage(userInput)
        var actionResult: ActionResult? = null
        var responseText = ""

        // 1. WhatsApp Variations
        if (lower.contains("whatsapp") || lower.contains("व्हाट्सएप")) {
            actionResult = AppActionBridge.openWhatsApp(context)
            onActionExecuted?.invoke(actionResult)
            responseText = when (detectedLang) {
                "Hindi" -> if (actionResult.success) "WhatsApp khol diya gaya hai." else "WhatsApp device par installed nahi hai."
                "Hinglish" -> if (actionResult.success) "WhatsApp open kar diya hai!" else "WhatsApp aapke phone me installed nahi hai."
                "Marathi" -> if (actionResult.success) "WhatsApp suru kele aahe." else "WhatsApp ya device var nahi."
                "Tamil" -> if (actionResult.success) "WhatsApp thirakkappattadhu." else "WhatsApp install seiyyappadavillai."
                else -> if (actionResult.success) "Opening WhatsApp for you." else "WhatsApp is not installed on this device."
            }
        }
        // 2. Specific phone number calling: e.g., "Call 9876543210", "9876543210 ko call karo"
        else if (Regex(".*\\b(\\+?[0-9]{7,13})\\b.*").containsMatchIn(lower) && 
                 (lower.contains("call") || lower.contains("phone") || lower.contains("lagao") || lower.contains("karo"))) {
            val match = Regex("\\b(\\+?[0-9]{7,13})\\b").find(lower)
            val number = match?.value ?: ""
            actionResult = AppActionBridge.makeCall(context, number)
            onActionExecuted?.invoke(actionResult)
            responseText = when (detectedLang) {
                "Hindi" -> "$number par call lagaya ja raha hai."
                "Hinglish" -> "$number ko call laga rahi hoon."
                "Marathi" -> "$number var call kela jat aahe."
                else -> "Dialing $number for you."
            }
        }
        // 3. Contact calling: "Call Mom", "Mummy ko call karo", "Call Rahul", "Rahul ko phone lagao", "Call Dad"
        else if (lower.contains("call") || lower.contains("phone") || lower.contains("lagao")) {
            val cleanedQuery = lower
                .replace("please", "")
                .replace("can you", "")
                .replace("call", "")
                .replace("phone", "")
                .replace("ko", "")
                .replace("karo", "")
                .replace("lagao", "")
                .replace("my", "")
                .trim()

            val targetContact = when (cleanedQuery) {
                "mother", "mummy", "mom", "maa" -> "Mom"
                "father", "papa", "dad", "daddy" -> "Dad"
                "brother", "bhai", "bhaiya" -> "Bhai"
                "sister", "didi" -> "Sister"
                else -> cleanedQuery.replaceFirstChar { it.uppercase() }
            }

            if (targetContact.isNotBlank()) {
                actionResult = AppActionBridge.callContact(context, targetContact)
                onActionExecuted?.invoke(actionResult)
                responseText = when (detectedLang) {
                    "Hindi" -> if (actionResult.success) "$targetContact ko call lagaya ja raha hai." else actionResult.message
                    "Hinglish" -> if (actionResult.success) "$targetContact ko call connect kar rahi hoon." else actionResult.message
                    "Marathi" -> if (actionResult.success) "$targetContact la call kela jat aahe." else actionResult.message
                    else -> if (actionResult.success) "Calling $targetContact..." else actionResult.message
                }
            } else {
                responseText = "Kisko call karna hai? Kripya naam ya number batayein."
            }
        }
        // 4. Open YouTube
        else if (lower.contains("youtube") || lower.contains("yt") || lower.contains("यूट्यूब")) {
            actionResult = AppActionBridge.openApp(context, "YouTube")
            onActionExecuted?.invoke(actionResult)
            responseText = when (detectedLang) {
                "Hindi" -> "YouTube khol diya hai."
                "Hinglish" -> "YouTube open kar rahi hoon!"
                "Marathi" -> "YouTube suru kele aahe."
                else -> "Opening YouTube for you."
            }
        }
        // 5. Open Instagram
        else if (lower.contains("instagram") || lower.contains("insta") || lower.contains("इंस्टाग्राम")) {
            actionResult = AppActionBridge.openApp(context, "Instagram")
            onActionExecuted?.invoke(actionResult)
            responseText = when (detectedLang) {
                "Hindi" -> "Instagram khol diya hai."
                "Hinglish" -> "Instagram open kar diya hai!"
                else -> "Opening Instagram for you."
            }
        }
        // 6. Open Chrome / Browser
        else if (lower.contains("chrome") || lower.contains("browser") || lower.contains("क्रोम")) {
            actionResult = AppActionBridge.openApp(context, "Chrome")
            onActionExecuted?.invoke(actionResult)
            responseText = when (detectedLang) {
                "Hindi" -> "Chrome khol diya hai."
                "Hinglish" -> "Chrome browser open kar rahi hoon."
                else -> "Opening Google Chrome."
            }
        }
        // 7. Open Settings
        else if (lower.contains("settings") || lower.contains("setting") || lower.contains("सेटिंग्स")) {
            actionResult = AppActionBridge.openApp(context, "Settings")
            onActionExecuted?.invoke(actionResult)
            responseText = when (detectedLang) {
                "Hindi" -> "Device settings khol di gayi hain."
                "Hinglish" -> "Settings open kar rahi hoon."
                else -> "Opening device settings."
            }
        }
        // 8. Language Switch prompts (Hindi, English, Hinglish, Marathi, etc.)
        else if (lower.contains("hindi mein") || lower.contains("hindi me") || lower.contains("hindi") && lower.contains("baat")) {
            responseText = "Haan zaroor! Main aapse Hindi me baat karungi. Batayein, main aapki kya madad kar sakti hoon?"
        } else if (lower.contains("english") && (lower.contains("talk") || lower.contains("speak") || lower.contains("switch"))) {
            responseText = "Sure! I will speak with you in English. How can I assist you today?"
        } else if (lower.contains("hinglish")) {
            responseText = "Bilkul! Ab se main aapke sath natural Hinglish me baat karungi. Batayein kya kaam hai?"
        } else if (lower.contains("marathi") || lower.contains("मराठी")) {
            responseText = "नक्कीच! मी तुमच्याशी मराठीत बोलेन. मी तुम्हाला कशी मदत करू शकते?"
        } else if (lower.contains("hello") || lower.contains("hi arushi") || lower.contains("namaste")) {
            responseText = when (detectedLang) {
                "Hindi" -> "Namaste! Main Arushi hoon. Aaj main aapki kya madad kar sakti hoon?"
                "Hinglish" -> "Hello! Main Arushi hoon, aapki AI assistant. Batayein kya help kar sakti hoon?"
                "Marathi" -> "Namaskar! Me Arushi aahe. Me tumhala kashi madat karu?"
                else -> "Hello! I am Arushi, your AI voice assistant. How can I help you today?"
            }
        } else {
            responseText = when (detectedLang) {
                "Hindi" -> "Ji, main samajh gayi. Main Arushi hoon, aur main aapke apps khol sakti hoon, calls kar sakti hoon aur sawalon ke jawab de sakti hoon."
                "Hinglish" -> "Got it! Main aapke commands execute kar sakti hoon jaise WhatsApp kholna, call lagana ya apps open karna. Batayein kya karna hai?"
                "Marathi" -> "Ho, me samjhle. Me tumchya sathi apps open karu shakte aani call karu shakte."
                else -> "I understand. I am Arushi, your AI voice assistant. You can ask me to open WhatsApp, call contacts, open apps, or ask any question."
            }
        }

        return GeminiVoiceResponse(
            spokenText = responseText,
            audioPcmChunks = emptyList(),
            toolCallExecuted = actionResult,
            detectedLanguage = detectedLang,
            success = true
        )
    }

    fun clearHistory() {
        while (conversationHistory.length() > 0) {
            conversationHistory.remove(0)
        }
    }
}
