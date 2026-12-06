package com.example.brain

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.util.Log
import com.example.avatar3d.TaraAnimationStateMachine
import com.example.data.model.AvatarGender
import com.example.data.model.AvatarRenderMode
import com.example.data.model.ChatMessage
import com.example.data.model.DailyReminder
import com.example.data.model.EmotionAnimationDirective
import com.example.data.model.MemoryFact
import com.example.data.model.MessageSender
import com.example.data.model.PhoneActionType
import com.example.data.model.PhoneCommand
import com.example.data.model.VoiceStylePreset
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.json.JSONArray
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.OkHttpClient
import java.io.IOException
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

sealed class BrainResult {
    data class Success(
        val replyText: String,
        val emotionDirective: EmotionAnimationDirective = EmotionAnimationDirective(),
        val detectedPhoneCommand: PhoneCommand? = null,
        val newMemoryFact: MemoryFact? = null,
        val newReminder: DailyReminder? = null,
        val switchVoiceStyle: VoiceStylePreset? = null,
        val switchRenderMode: AvatarRenderMode? = null,
        val isImageGenTriggered: String? = null,
        val isVideoGenTriggered: String? = null
    ) : BrainResult()

    data class Error(val errorMessage: String) : BrainResult()
}

class GeminiBrainService(
    private val appContext: Context? = null
) {

    companion object {
        private const val TAG = "GeminiBrainService"
        private const val PRIMARY_MODEL_NAME = "gemini-4-hydrogen"
        private const val FALLBACK_MODEL_NAME = "gemini-3.5-flash-lite"
        private const val PRIMARY_TIMEOUT_MS = 25_000L
        private const val FALLBACK_TIMEOUT_MS = 35_000L

        // Keep this list aligned with the bundled 20-expression photo set and voice mapping.
        private val ALLOWED_EMOTIONS = listOf(
            "neutral", "gentle_smile", "happy", "laughing", "warm_affection",
            "thinking", "sad", "worried", "surprised", "curious", "confused",
            "annoyed", "serious", "frustrated", "excited", "calm", "confident",
            "playful", "sleepy", "grateful",
            // Backward-compatible semantic aliases used by existing local replies.
            "angry", "empathetic", "explaining", "shy"
        )

        private val DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")
        private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
        private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
        private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
            "unavailable",
            "overloaded",
            "high demand",
            "resource exhausted",
            "resource_exhausted",
            "quota",
            "rate limit",
            "too many requests",
            "deadline exceeded"
        )

        private val KNOWN_APPS = listOf(
            "youtube music", "yt music", "youtube", "spotify", "chrome",
            "whatsapp", "instagram", "maps", "google maps", "gmail",
            "play store", "telegram", "facebook", "jiosaavn", "wynk",
            "netflix", "amazon", "flipkart", "google", "camera", "gallery", "settings"
        )
    }

    private val emotionResponseSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "reply" to Schema.string("Short, natural, friendly spoken reply in Hindi, Hinglish, or English"),
                "emotion" to Schema.enumeration(
                    values = ALLOWED_EMOTIONS,
                    description = "Choose the single best expression for the meaning and tone of the reply. Use the most specific available state; keep this emotion consistent with speechStyle and intensity. neutral, gentle_smile, happy, laughing, warm_affection, thinking, sad, worried, surprised, curious, confused, annoyed, serious, frustrated, excited, calm, confident, playful, sleepy, grateful."
                ),
                "gesture" to Schema.string("Matching gesture e.g. wave, excited, gentle_nod, open_palms, comfort_lean, calm_breathe"),
                "intensity" to Schema.double("Shared expression and voice intensity between 0.2 and 1.0; use the same strength for the face and spoken delivery."),
                "speechStyle" to Schema.string("Speaking delivery style e.g. enthusiastic, warm, gentle, calm, curious, clear")
            )
        )
    }

    /**
     * Strips STT Unicode accents (e.g. "kàl ka day kyà hai" -> "kal ka day kya hai").
     */
    fun normalizeForIntent(raw: String): String {
        val decomposed = Normalizer.normalize(raw, Normalizer.Form.NFD)
        return DIACRITICS_REGEX.replace(decomposed, "")
            .replace(Regex("[’‘]"), "'")
            .replace(Regex("[“”]"), "\"")
            .replace(Regex("\\s+"), " ")
            .trim()
            .lowercase(Locale.ENGLISH)
    }

    /**
     * Passively recognizes & remembers the user's name and personal details without asking for manual ID checks.
     */
    fun extractImportantMemory(userInput: String): MemoryFact? {
        val text = userInput.trim()
        val lower = normalizeForIntent(text)
        if (lower.endsWith("?") ||
            lower.contains("kya hai") ||
            lower.contains("what is") ||
            lower.contains("who am i") ||
            lower.contains("kaun") ||
            lower.contains("day ") ||
            lower.contains("tarikh") ||
            lower.contains("time")
        ) {
            return null
        }

        val patterns = listOf(
            Regex("(?:yaad rakhna|hamesha yaad rakhna|remember that|remember|save in memory|note that)\\s+(.+)", RegexOption.IGNORE_CASE),
            Regex("(?:mera naam|my name is|mujhe log|i am|main)\\s+([a-zA-Z]{2,24})(?:\\s+(?:hoon|hu|bol raha|bol rahi|speaking))?", RegexOption.IGNORE_CASE),
            Regex("(?:mujhe|i really like|i love)\\s+(.+?\\s+(?:pasand hai|achha lagta hai|chahiye))", RegexOption.IGNORE_CASE),
            Regex("(?:mera birthday|my birthday is|meri girlfriend|mera kaam|i work as|i live in)\\s+(.+)", RegexOption.IGNORE_CASE)
        )

        for (regex in patterns) {
            val match = regex.find(text)
            if (match != null) {
                val content = text.replace(Regex("^(yaad rakhna|hamesha yaad rakhna|remember that|remember|save in memory)\\s*", RegexOption.IGNORE_CASE), "").trim()
                if (content.length >= 3) {
                    val category = when {
                        lower.contains("naam") || lower.contains("name") || lower.startsWith("main ") || lower.startsWith("i am ") -> "Identity"
                        lower.contains("birthday") -> "Important Date"
                        lower.contains("pasand") || lower.contains("like") || lower.contains("love") -> "Preference"
                        else -> "Personal"
                    }
                    return MemoryFact(fact = content, category = category)
                }
            }
        }
        return null
    }

    fun parseDailyReminder(userInput: String): DailyReminder? {
        val lower = normalizeForIntent(userInput)
        val isReminderRequest = lower.contains("remind") || lower.contains("yaad dila") || lower.contains("reminder")
        if (!isReminderRequest) return null

        val isDaily = lower.contains("daily") || lower.contains("roz") || lower.contains("har din") || lower.contains("every day") || lower.contains("everyday")

        val timeRegex = Regex("(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm|baje)?", RegexOption.IGNORE_CASE)
        val match = timeRegex.find(lower)
        var hour = 8
        var minute = 0
        if (match != null) {
            hour = match.groupValues[1].toIntOrNull() ?: 8
            minute = match.groupValues[2].takeIf { it.isNotEmpty() }?.toIntOrNull() ?: 0
            val suffix = match.groupValues[3].lowercase()
            if (suffix == "pm" || lower.contains("sham") || lower.contains("raat")) {
                if (hour < 12) hour += 12
            } else if ((suffix == "am" || lower.contains("subah")) && hour == 12) {
                hour = 0
            }
        }

        val cleanedTitle = userInput
            .replace(Regex("(roz|daily|har din|every day|everyday|mujhe|subah|sham|raat|ko|baje|yaad dilana|yaad dila dena|remind me|to|at|for|set reminder)", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("\\d{1,2}(:\\d{2})?\\s*(am|pm)?", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .ifBlank { "Important Task" }

        return DailyReminder(
            title = cleanedTitle,
            hour = hour.coerceIn(0, 23),
            minute = minute.coerceIn(0, 59),
            isDaily = isDaily || true
        )
    }

    fun parseVoiceStyleSwitch(userInput: String): VoiceStylePreset? {
        val lower = normalizeForIntent(userInput)
        if (!lower.contains("voice") && !lower.contains("awaaz") && !lower.contains("awaz")) return null
        return when {
            lower.contains("deepika") || lower.contains("meta") -> VoiceStylePreset.DEEPIKA_STYLE
            lower.contains("siri") || lower.contains("susan") -> VoiceStylePreset.SIRI_CLASSIC
            lower.contains("emma") || lower.contains("courtney") -> VoiceStylePreset.EMMA_LIFELIKE
            lower.contains("xania") || lower.contains("monet") -> VoiceStylePreset.XANIA_MELODIC
            else -> null
        }
    }

    fun parseRenderModeSwitch(userInput: String): AvatarRenderMode? {
        val lower = normalizeForIntent(userInput)
        return when {
            lower.contains("3d model") || lower.contains("3d avatar") || lower.contains("skeletal") -> AvatarRenderMode.SKELETAL_3D
            lower.contains("video avatar") || lower.contains("reference avatar") || lower.contains("real avatar") -> AvatarRenderMode.REFERENCE_VIDEO
            else -> null
        }
    }

    fun parseLocalIntent(userInput: String): PhoneCommand? {
        val normalized = normalizeForIntent(userInput)

        // Calls always open the Android dialer; the user reviews and confirms the call there.
        val asksToCall = normalized.startsWith("call ") ||
            normalized.startsWith("phone karo ") ||
            normalized.startsWith("number milao ") ||
            normalized.startsWith("call lagao ")
        if (asksToCall || normalized == "open dialer" || normalized == "dialer kholo" || normalized == "phone kholo") {
            val number = Regex("(?:call|phone karo|number milao|call lagao)\\s+([+0-9][+0-9() .-]{5,})", RegexOption.IGNORE_CASE)
                .find(userInput)?.groupValues?.getOrNull(1)?.trim()
            return PhoneCommand(
                type = PhoneActionType.OPEN_DIALER,
                title = "Open Phone",
                description = if (number.isNullOrBlank()) "Phone dialer khol rahi hoon. Contact aap chuniye aur call khud confirm karein" else "Phone dialer mein number khol rahi hoon. Call aap confirm karein",
                argument = number
            )
        }

        // Use Accessibility to press the visible Share control; Android's chooser stays user-controlled.
        if (
            normalized.contains("share button") ||
            normalized.contains("share this video") ||
            normalized.contains("video share") ||
            normalized == "share" ||
            normalized == "share karo" ||
            normalized == "share dabao" ||
            normalized == "share par click karo"
        ) {
            return PhoneCommand(
                PhoneActionType.CLICK_ON_SCREEN,
                "Press Share",
                "Screen par Share button dhoondh rahi hoon. Share menu mein aap app aur recipient khud chunenge",
                argument = "share"
            )
        }

        if (normalized.contains("screen par kya") || normalized.contains("read screen") || normalized.contains("what is on screen")) {
            return PhoneCommand(PhoneActionType.READ_SCREEN, "Read Screen", "Screen dekh kar bata rahi hoon")
        }

        if (normalized == "pause" || normalized == "ruko" || normalized.contains("pause video") || normalized.contains("pause song") || normalized.contains("gaana roko") || normalized.contains("video roko")) {
            return PhoneCommand(PhoneActionType.MEDIA_PAUSE, "Pause Media", "Pause kar diya jaan")
        }
        if (normalized == "play" || normalized == "resume" || normalized == "play karo" || normalized == "chalao") {
            return PhoneCommand(PhoneActionType.MEDIA_PLAY, "Play Media", "Play kar diya")
        }
        if (normalized.contains("next song") || normalized.contains("next video") || normalized == "next" || normalized.contains("agla gaana") || normalized.contains("change song") || normalized.contains("change video") || normalized == "change") {
            return PhoneCommand(PhoneActionType.MEDIA_NEXT, "Next Track", "Next par change kar diya")
        }
        if (normalized.contains("previous") || normalized.contains("pichhla gaana") || normalized.contains("back song")) {
            return PhoneCommand(PhoneActionType.MEDIA_PREVIOUS, "Previous Track", "Pichhla gaana chala diya")
        }

        parseClickCommand(normalized)?.let { return it }
        parseCombinedAppSearchAndPlay(normalized)?.let { return it }

        val searchAndPlayMatch = Regex("(?:search and play|search & play|search karke play|search|play|bajao|chalao)\\s+(.+)", RegexOption.IGNORE_CASE).find(normalized)
        if (searchAndPlayMatch != null) {
            val detectedTargetApp = KNOWN_APPS.firstOrNull { normalized.contains("on $it") || normalized.contains("in $it") || normalized.contains("$it par") || normalized.contains("$it me") }
            val rawQuery = searchAndPlayMatch.groupValues[1]
                .replace(Regex("(on youtube|youtube par|in youtube|on spotify|spotify par|on chrome|chrome me|youtube|spotify|song|video|karo|karke|please)", RegexOption.IGNORE_CASE), "")
                .trim()
            if (rawQuery.isNotBlank() && !rawQuery.equals("pause", true) && !rawQuery.equals("karo", true)) {
                return PhoneCommand(
                    type = PhoneActionType.SEARCH_AND_PLAY,
                    title = "Search & Play",
                    description = "$rawQuery search karke play kar rahi hoon",
                    argument = rawQuery,
                    targetAppName = detectedTargetApp
                )
            }
        }
        val hindiSearchSuffix = Regex("(.+?)\\s+(?:search karo|search karke play karo|play karo|bajao|chalao|video khojo|video dhundo|khojo|dhundo)", RegexOption.IGNORE_CASE).find(normalized)
        if (hindiSearchSuffix != null) {
            val detectedTargetApp = KNOWN_APPS.firstOrNull { normalized.contains(it) }
            val rawQuery = hindiSearchSuffix.groupValues[1]
                .replace(Regex("(youtube par|youtube pe|youtube me|spotify par|spotify pe|chrome me|ismein|gaana|video|aur|kholo|open)", RegexOption.IGNORE_CASE), "")
                .trim()
            if (rawQuery.isNotBlank() && !rawQuery.contains("app") && !rawQuery.contains("flashlight")) {
                return PhoneCommand(
                    type = PhoneActionType.SEARCH_AND_PLAY,
                    title = "Search & Play",
                    description = "$rawQuery search aur play kar rahi hoon",
                    argument = rawQuery,
                    targetAppName = detectedTargetApp
                )
            }
        }

        if (normalized.contains("scroll down") || normalized.contains("neeche scroll") || normalized.contains("neeche karo")) {
            return PhoneCommand(PhoneActionType.SCROLL_DOWN, "Scroll Down", "Neeche scroll kar rahi hoon")
        }
        if (normalized.contains("scroll up") || normalized.contains("upar scroll") || normalized.contains("upar karo")) {
            return PhoneCommand(PhoneActionType.SCROLL_UP, "Scroll Up", "Upar scroll kar rahi hoon")
        }

        if (normalized == "home" || normalized == "go home" || normalized.contains("home screen") || normalized.contains("ghar chalo") || normalized.contains("home jao")) {
            return PhoneCommand(PhoneActionType.GO_HOME, "Home", "Home screen par ja rahi hoon")
        }
        if (normalized == "back" || normalized == "go back" || normalized.contains("peeche jao") || normalized.contains("back jao")) {
            return PhoneCommand(PhoneActionType.GO_BACK, "Back", "Peeche ja rahi hoon")
        }
        if (normalized.contains("recent apps") || normalized.contains("recents") || normalized == "open recents") {
            return PhoneCommand(PhoneActionType.GO_RECENTS, "Recent Apps", "Recent apps dikha rahi hoon")
        }
        if (normalized.contains("notification") || normalized.contains("notifications")) {
            return PhoneCommand(PhoneActionType.OPEN_NOTIFICATIONS, "Notifications", "Notification panel khol rahi hoon")
        }
        if (normalized.contains("quick settings")) {
            return PhoneCommand(PhoneActionType.OPEN_QUICK_SETTINGS, "Quick Settings", "Quick Settings khol rahi hoon")
        }

        if (normalized.contains("flashlight") || normalized.contains("torch") || normalized.contains("light on") || normalized.contains("light off")) {
            return PhoneCommand(PhoneActionType.TOGGLE_FLASHLIGHT, "Flashlight", "Flashlight toggle kar rahi hoon")
        }
        if (normalized.contains("volume up") || normalized.contains("increase volume") || normalized.contains("awaaz badhao") || normalized.contains("volume badhao") || normalized.contains("raise volume")) {
            return PhoneCommand(PhoneActionType.VOLUME_UP, "Volume Up", "Awaaz badha rahi hoon")
        }
        if (normalized.contains("volume down") || normalized.contains("decrease volume") || normalized.contains("awaaz kam") || normalized.contains("volume kam") || normalized.contains("lower volume")) {
            return PhoneCommand(PhoneActionType.VOLUME_DOWN, "Volume Down", "Awaaz kam kar rahi hoon")
        }

        val alarmMatch = Regex("(?:set|create|put|lagao)(?: an)? alarm (?:for|at|ka)?\\s*(\\d{1,2}:?\\d{0,2}\\s*(?:am|pm)?)", RegexOption.IGNORE_CASE).find(normalized)
        if (alarmMatch != null) {
            val timeArg = alarmMatch.groupValues[1]
            return PhoneCommand(PhoneActionType.SET_ALARM, "Set Alarm", "$timeArg ka alarm laga rahi hoon", argument = timeArg)
        }
        if (normalized.contains("alarm") || normalized.contains("wake me up") || normalized.contains("utha dena")) {
            return PhoneCommand(PhoneActionType.SET_ALARM, "Set Alarm", "Alarm laga rahi hoon", argument = "7:00 am")
        }

        if (normalized.contains("open camera") || normalized.contains("camera kholo") || normalized.contains("take a photo") || normalized.contains("photo khincho")) {
            return PhoneCommand(PhoneActionType.OPEN_CAMERA, "Camera", "Camera khol rahi hoon")
        }
        if (normalized.contains("open gallery") || normalized.contains("gallery kholo") || normalized.contains("open photos") || normalized.contains("photos dikhao")) {
            return PhoneCommand(PhoneActionType.OPEN_GALLERY, "Gallery", "Gallery khol rahi hoon")
        }
        if (normalized.contains("open settings") || normalized.contains("settings kholo") || normalized == "settings") {
            return PhoneCommand(PhoneActionType.OPEN_SETTINGS, "Settings", "Settings khol rahi hoon")
        }

        val openAppPrefix = Regex("(?:open|launch|start|chalu karo)\\s+([a-zA-Z0-9\\s]+)", RegexOption.IGNORE_CASE).find(userInput)
        if (openAppPrefix != null) {
            val target = openAppPrefix.groupValues[1].trim()
            if (target.isNotEmpty() && !target.contains("camera", true) && !target.contains("settings", true) && !target.contains("gallery", true)) {
                return PhoneCommand(PhoneActionType.OPEN_APP, "Open $target", "$target khol rahi hoon", argument = target)
            }
        }
        val openAppSuffix = Regex("([a-zA-Z0-9\\s]+?)\\s+(?:kholo|khol do|chalu karo)", RegexOption.IGNORE_CASE).find(userInput)
        if (openAppSuffix != null) {
            val target = openAppSuffix.groupValues[1].trim()
            if (target.isNotEmpty() && !target.contains("camera", true) && !target.contains("settings", true) && !target.contains("gallery", true)) {
                return PhoneCommand(PhoneActionType.OPEN_APP, "Open $target", "$target khol rahi hoon", argument = target)
            }
        }

        return null
    }

    private fun parseClickCommand(normalized: String): PhoneCommand? {
        when {
            normalized == "skip ad" || normalized == "skip ads" || normalized.contains("ad skip") -> {
                return PhoneCommand(PhoneActionType.CLICK_ON_SCREEN, "Tap Skip Ad", "Skip Ad par click kar rahi hoon", argument = "skip")
            }
            normalized == "like" || normalized == "like karo" || normalized.contains("video like") -> {
                return PhoneCommand(PhoneActionType.CLICK_ON_SCREEN, "Tap Like", "Like par click kar rahi hoon", argument = "like")
            }
            normalized == "subscribe" || normalized == "subscribe karo" -> {
                return PhoneCommand(PhoneActionType.CLICK_ON_SCREEN, "Tap Subscribe", "Subscribe par click kar rahi hoon", argument = "subscribe")
            }
            normalized.contains("pehla video") || normalized.contains("first video") || normalized.contains("pehla result") || normalized.contains("first result") -> {
                return PhoneCommand(PhoneActionType.CLICK_ON_SCREEN, "Tap First Result", "Pehla item click kar rahi hoon", argument = "__FIRST__")
            }
            normalized.contains("doosra video") || normalized.contains("dusra video") || normalized.contains("second video") || normalized.contains("second result") -> {
                return PhoneCommand(PhoneActionType.CLICK_ON_SCREEN, "Tap Second Result", "Doosra item click kar rahi hoon", argument = "__SECOND__")
            }
            normalized.contains("teesra video") || normalized.contains("third video") || normalized.contains("third result") -> {
                return PhoneCommand(PhoneActionType.CLICK_ON_SCREEN, "Tap Third Result", "Teesra item click kar rahi hoon", argument = "__THIRD__")
            }
        }

        val clickPrefix = Regex("(?:click|tap|dabao|touch|press)\\s+(?:on\\s+)?(.+)", RegexOption.IGNORE_CASE).find(normalized)
        if (clickPrefix != null) {
            val target = clickPrefix.groupValues[1]
                .replace(Regex("\\b(button|par|pe|ko|karo)\\b", RegexOption.IGNORE_CASE), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            if (target.isNotEmpty()) {
                return PhoneCommand(PhoneActionType.CLICK_ON_SCREEN, "Tap $target", "$target par click kar rahi hoon", argument = target)
            }
        }

        val clickSuffix = Regex("(.+?)\\s+(?:par click karo|pe click karo|click karo|par tap karo|tap karo|dabao)", RegexOption.IGNORE_CASE).find(normalized)
        if (clickSuffix != null) {
            val target = clickSuffix.groupValues[1].trim()
            if (target.isNotEmpty()) {
                return PhoneCommand(PhoneActionType.CLICK_ON_SCREEN, "Tap $target", "$target par click kar rahi hoon", argument = target)
            }
        }

        return null
    }

    private fun parseCombinedAppSearchAndPlay(normalized: String): PhoneCommand? {
        val hasAppWord = KNOWN_APPS.firstOrNull { normalized.contains(it) } ?: return null
        val hasSearchOrPlay = normalized.contains("search") ||
            normalized.contains("play") ||
            normalized.contains("chalao") ||
            normalized.contains("bajao") ||
            normalized.contains("dhundho") ||
            normalized.contains("nikalo")

        if (!hasSearchOrPlay) return null

        val cleanedQuery = normalized
            .replace(Regex("\\b(open|kholo|khol do|launch|start|chalu karo|aur|and|then|phir|uske baad|usme|isme|par|pe|me|mein|on|in)\\b"), " ")
            .replace(hasAppWord, " ")
            .replace(Regex("\\b(search and play|search & play|search karke play|search|play|chalao|bajao|dhundho|nikalo|karke|karo|please|video|song|gaana)\\b"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

        if (cleanedQuery.isBlank()) return null

        return PhoneCommand(
            type = PhoneActionType.SEARCH_AND_PLAY,
            title = "Search & Play on $hasAppWord",
            description = "$hasAppWord khol kar '$cleanedQuery' search aur play kar rahi hoon",
            argument = cleanedQuery,
            targetAppName = hasAppWord
        )
    }

    suspend fun queryBrain(
        userMessage: String,
        conversationHistory: List<ChatMessage>,
        savedMemories: List<MemoryFact> = emptyList(),
        avatarGender: AvatarGender,
        userLanguage: String,
        customApiKey: String = ""
    ): BrainResult = withContext(Dispatchers.IO) {
        val trimmed = userMessage.trim()
        val lower = normalizeForIntent(trimmed)

        // 1. Voice Style Switch check
        val newVoiceStyle = parseVoiceStyleSwitch(trimmed)
        if (newVoiceStyle != null) {
            val reply = "Ji jaan, maine apni awaaz ${newVoiceStyle.displayName} mein badal li hai. Kaisi lag rahi hoon ab?"
            return@withContext BrainResult.Success(
                replyText = reply,
                emotionDirective = EmotionAnimationDirective("happy", "wave", 0.85f, "warm"),
                switchVoiceStyle = newVoiceStyle
            )
        }

        // 2. Avatar Render Mode Switch check
        val newRenderMode = parseRenderModeSwitch(trimmed)
        if (newRenderMode != null) {
            val reply = "Bilkul! Maine apna avatar mode ${newRenderMode.label} par switch kar diya hai."
            return@withContext BrainResult.Success(
                replyText = reply,
                emotionDirective = EmotionAnimationDirective("happy", "excited", 0.8f, "enthusiastic"),
                switchRenderMode = newRenderMode
            )
        }

        // 3. Passive Memory Extraction (auto-recognizes user's name/preferences naturally)
        val newMemory = extractImportantMemory(trimmed)

        // 4. Daily Reminder check
        val newReminder = parseDailyReminder(trimmed)
        if (newReminder != null) {
            val timeFormatted = "%02d:%02d".format(newReminder.hour, newReminder.minute)
            val reply = "Pakka jaan! Maine daily $timeFormatted baje '${newReminder.title}' ka voice reminder set kar diya hai."
            return@withContext BrainResult.Success(
                replyText = reply,
                emotionDirective = EmotionAnimationDirective("happy", "gentle_nod", 0.8f, "warm"),
                newMemoryFact = newMemory,
                newReminder = newReminder
            )
        }

        // 5. Image / Video Gen triggers
        if (lower.startsWith("generate image") || lower.startsWith("create image") || lower.startsWith("draw") || lower.startsWith("photo banao")) {
            val prompt = trimmed.replace(Regex("^(generate image|create image|draw|photo banao)( of)?", RegexOption.IGNORE_CASE), "").trim()
            return@withContext BrainResult.Success(
                replyText = "Bilkul! Aapke liye yeh khoobsurat tasveer bana rahi hoon: '$prompt'",
                emotionDirective = EmotionAnimationDirective("happy", "excited", 0.8f, "enthusiastic"),
                newMemoryFact = newMemory,
                isImageGenTriggered = prompt.ifEmpty { "A dreamy futuristic starlit sky" }
            )
        }
        if (lower.startsWith("generate video") || lower.startsWith("create video") || lower.startsWith("make video") || lower.startsWith("video banao")) {
            val prompt = trimmed.replace(Regex("^(generate video|create video|make video|video banao)( of)?", RegexOption.IGNORE_CASE), "").trim()
            return@withContext BrainResult.Success(
                replyText = "Zaroor! Aapke liye cinematic AI video taiyaar kar rahi hoon: '$prompt'",
                emotionDirective = EmotionAnimationDirective("happy", "excited", 0.8f, "enthusiastic"),
                newMemoryFact = newMemory,
                isVideoGenTriggered = prompt.ifEmpty { "Cinematic aerial camera gliding over futuristic India" }
            )
        }

        // 6. Cross-app & Phone Automation command
        val phoneCommand = parseLocalIntent(trimmed)
        if (phoneCommand != null) {
            return@withContext BrainResult.Success(
                replyText = "Ji bilkul, ${phoneCommand.description}.",
                emotionDirective = EmotionAnimationDirective("explaining", "open_palms", 0.75f, "clear"),
                detectedPhoneCommand = phoneCommand,
                newMemoryFact = newMemory
            )
        }

        // 7. Instant On-Device Utility Tools (Date/Day/Time, Math, Battery, Memory Recall)
        resolveOnDeviceToolQuery(trimmed, lower, savedMemories, newMemory)?.let { toolReply ->
            val directive = TaraAnimationStateMachine.classifyLocalTone(trimmed, toolReply)
            return@withContext BrainResult.Success(
                replyText = toolReply,
                emotionDirective = directive,
                newMemoryFact = newMemory
            )
        }

        // 8. Google AI Studio Gemini Developer API (user key stays on this device)
        if (customApiKey.isNotBlank()) {
            try {
                val structured = callGeminiApiJsonWithFailover(
                    apiKey = customApiKey.trim(),
                    userMessage = trimmed,
                    conversationHistory = conversationHistory,
                    savedMemories = savedMemories,
                    avatarGender = avatarGender,
                    userLanguage = userLanguage
                )
                return@withContext BrainResult.Success(
                    replyText = structured.first,
                    emotionDirective = structured.second,
                    newMemoryFact = newMemory
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Gemini API timed out after fallback attempt", e)
                return@withContext BrainResult.Error("Gemini ka jawab aane mein der ho rahi hai. Internet aur API quota check karke dobara koshish karein.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Google AI Studio request failed", e)
                return@withContext BrainResult.Error(e.localizedMessage ?: "Gemini API request failed. API key aur quota check karein.")
            }
        }

        // 9. Local test / offline companion response (used by unit tests and when no key is configured)
        val offlineCompanion = buildOfflineTestFallback(lower, savedMemories, avatarGender)
        val directive = TaraAnimationStateMachine.classifyLocalTone(trimmed, offlineCompanion)
        return@withContext BrainResult.Success(
            replyText = offlineCompanion,
            emotionDirective = directive,
            newMemoryFact = newMemory
        )
    }

    private fun isFirebaseInitialized(): Boolean {
        val ctx = appContext ?: return false
        return try {
            FirebaseApp.getApps(ctx).isNotEmpty()
        } catch (_: Exception) {
            false
        }
    }

    fun resolveOnDeviceToolQuery(
        rawInput: String,
        normalized: String,
        savedMemories: List<MemoryFact>,
        justSaved: MemoryFact?
    ): String? {
        if (justSaved != null) {
            return "Maine yeh baat yaad rakh li hai: \"${justSaved.fact}\"."
        }

        if (normalized.contains("mera naam") || normalized.contains("what is my name") || normalized.contains("kya yaad hai") || normalized.contains("remember about me")) {
            return if (savedMemories.isNotEmpty()) {
                val summary = savedMemories.take(4).joinToString("; ") { it.fact }
                "Mujhe sab yaad hai jaan! Aapne bataya tha: $summary."
            } else {
                "Abhi tak aapne koi khaas baat save nahi karayi hai. Boliye 'yaad rakhna' aur kuch bhi batayein, main yaad rakhungi!"
            }
        }

        resolveDateOrTimeQuery(normalized)?.let { return it }
        evaluateSimpleMath(normalized)?.let { return it }

        if (normalized.contains("battery") || normalized.contains("charge kitna")) {
            appContext?.let { ctx ->
                val batteryIntent = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
                val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
                val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
                if (level >= 0) {
                    val pct = (level * 100) / scale.coerceAtLeast(1)
                    val chargeNote = if (isCharging) "aur phone charge ho raha hai" else "aur charging abhi off hai"
                    return "Abhi phone ki battery $pct% hai $chargeNote."
                }
            }
        }

        return null
    }

    private fun resolveDateOrTimeQuery(normalized: String): String? {
        val isTimeQuery = (normalized.contains("time") || normalized.contains("baje") || normalized.contains("samay") || normalized.contains("waqt")) &&
            (normalized.contains("kya") || normalized.contains("what") || normalized.contains("kitne") || normalized.contains("batao"))
        if (isTimeQuery) {
            val timeStr = SimpleDateFormat("hh:mm a", Locale.ENGLISH).format(Calendar.getInstance().time)
            return "Abhi samay hua hai $timeStr."
        }

        val asksDayOrDate = normalized.contains("day") ||
            normalized.contains("din") ||
            normalized.contains("tarikh") ||
            normalized.contains("tareekh") ||
            normalized.contains("date") ||
            normalized.contains("weekday")

        if (!asksDayOrDate) return null

        val cal = Calendar.getInstance()
        val labelPrefix: String
        when {
            normalized.contains("parso") || normalized.contains("day after tomorrow") -> {
                cal.add(Calendar.DAY_OF_YEAR, 2)
                labelPrefix = "Parso"
            }
            normalized.contains("yesterday") || normalized.contains("beeta kal") ||
                (normalized.contains("kal") && (normalized.contains("tha") || normalized.contains("thi"))) -> {
                cal.add(Calendar.DAY_OF_YEAR, -1)
                labelPrefix = "Kal (beeta hua)"
            }
            normalized.contains("tomorrow") || normalized.contains("kal") || normalized.contains("ane wala") -> {
                cal.add(Calendar.DAY_OF_YEAR, 1)
                labelPrefix = "Kal"
            }
            normalized.contains("today") || normalized.contains("aaj") -> {
                labelPrefix = "Aaj"
            }
            else -> return null
        }

        val dayNameEn = SimpleDateFormat("EEEE", Locale.ENGLISH).format(cal.time)
        val dayNameHi = when (cal.get(Calendar.DAY_OF_WEEK)) {
            Calendar.SUNDAY -> "Ravivaar"
            Calendar.MONDAY -> "Somvaar"
            Calendar.TUESDAY -> "Mangalvaar"
            Calendar.WEDNESDAY -> "Budhvaar"
            Calendar.THURSDAY -> "Guruvaar"
            Calendar.FRIDAY -> "Shukravaar"
            Calendar.SATURDAY -> "Shanivaar"
            else -> ""
        }
        val dateFormatted = SimpleDateFormat("d MMMM yyyy", Locale.ENGLISH).format(cal.time)
        return "$labelPrefix $dayNameEn ($dayNameHi) hai, tarikh $dateFormatted hai!"
    }

    private fun evaluateSimpleMath(normalized: String): String? {
        val pctHi = Regex("(\\d+(?:\\.\\d+)?)\\s+ka\\s+(\\d+(?:\\.\\d+)?)\\s*(?:percent|%)").find(normalized)
        if (pctHi != null) {
            val base = pctHi.groupValues[1].toDoubleOrNull() ?: return null
            val pct = pctHi.groupValues[2].toDoubleOrNull() ?: return null
            val ans = base * pct / 100.0
            val formatted = if (ans % 1.0 == 0.0) ans.toLong().toString() else "%.2f".format(ans)
            return "${pctHi.groupValues[1]} ka ${pctHi.groupValues[2]}% hota hai $formatted."
        }

        val mathExpr = Regex("(\\d+(?:\\.\\d+)?)\\s*([+\\-*/x×]|plus|minus|into|multiply|divide(?:d by)?)\\s*(\\d+(?:\\.\\d+)?)").find(normalized)
        if (mathExpr != null) {
            val a = mathExpr.groupValues[1].toDoubleOrNull() ?: return null
            val op = mathExpr.groupValues[2].lowercase()
            val b = mathExpr.groupValues[3].toDoubleOrNull() ?: return null
            val res = when {
                op == "+" || op == "plus" -> a + b
                op == "-" || op == "minus" -> a - b
                op == "*" || op == "x" || op == "×" || op == "into" || op == "multiply" -> a * b
                op == "/" || op.startsWith("divide") -> if (b == 0.0) return "Zero se divide nahi kar sakte jaan!" else a / b
                else -> return null
            }
            val formatted = if (res % 1.0 == 0.0) res.toLong().toString() else "%.2f".format(res)
            return "Iska jawab hai $formatted."
        }
        return null
    }

    private fun createFirebaseJsonModel(
        modelName: String,
        thinkingLevel: ThinkingLevel,
        systemInstructionText: String
    ): GenerativeModel {
        return Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = emotionResponseSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    this.thinkingLevel = thinkingLevel
                }
            },
            systemInstruction = content {
                text(systemInstructionText)
            }
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        systemPrompt: String,
        block: suspend (GenerativeModel) -> T
    ): T {
        val primary by lazy {
            createFirebaseJsonModel(PRIMARY_MODEL_NAME, ThinkingLevel.LOW, systemPrompt)
        }
        val fallback by lazy {
            createFirebaseJsonModel(FALLBACK_MODEL_NAME, ThinkingLevel.MINIMAL, systemPrompt)
        }

        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    private suspend fun callGeminiApiJsonWithFailover(
        apiKey: String,
        userMessage: String,
        conversationHistory: List<ChatMessage>,
        savedMemories: List<MemoryFact>,
        avatarGender: AvatarGender,
        userLanguage: String
    ): Pair<String, EmotionAnimationDirective> {
        val systemPrompt = TaraPersonality.getSystemPrompt(
            gender = avatarGender,
            userLanguage = userLanguage,
            savedMemories = savedMemories
        )
        val contents = JSONArray()
        conversationHistory
            .filter { it.sender == MessageSender.USER || it.sender == MessageSender.ASSISTANT }
            .takeLast(10)
            .forEach { msg ->
                contents.put(JSONObject()
                    .put("role", if (msg.sender == MessageSender.USER) "user" else "model")
                    .put("parts", JSONArray().put(JSONObject().put("text", msg.text))))
            }
        contents.put(JSONObject().put("role", "user")
            .put("parts", JSONArray().put(JSONObject().put("text", userMessage))))

        val schemaProperties = JSONObject()
            .put("reply", JSONObject().put("type", "STRING"))
            .put("emotion", JSONObject().put("type", "STRING").put("enum", JSONArray(ALLOWED_EMOTIONS)))
            .put("gesture", JSONObject().put("type", "STRING"))
            .put("intensity", JSONObject().put("type", "NUMBER"))
            .put("speechStyle", JSONObject().put("type", "STRING"))
        val schema = JSONObject()
            .put("type", "OBJECT")
            .put("properties", schemaProperties)
            .put("required", JSONArray(listOf("reply", "emotion", "gesture", "intensity", "speechStyle")))

        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))))
            .put("contents", contents)
            .put("generationConfig", JSONObject()
                .put("responseMimeType", "application/json")
                .put("responseSchema", schema)
                .put("temperature", 0.65)
                .put("maxOutputTokens", 1024))

        val raw = try {
            requestGeminiGenerateContent(apiKey, PRIMARY_MODEL_NAME, body)
        } catch (e: Exception) {
            val message = e.message.orEmpty()
            if (message.contains("401") || message.contains("403") || message.contains("400")) throw e
            Log.w(TAG, "Primary Gemini model failed; trying fallback model", e)
            requestGeminiGenerateContent(apiKey, FALLBACK_MODEL_NAME, body)
        }
        return parseStructuredResponse(raw)
    }

    private fun requestGeminiGenerateContent(apiKey: String, modelName: String, body: JSONObject): String {
        val client = OkHttpClient.Builder()
            .callTimeout(45, java.util.concurrent.TimeUnit.SECONDS)
            .build()
        val request = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/$modelName:generateContent")
            .header("x-goog-api-key", apiKey)
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        client.newCall(request).execute().use { response ->
            val responseText = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val detail = try { JSONObject(responseText).optJSONObject("error")?.optString("message") } catch (_: Exception) { null }
                throw IOException("Gemini API HTTP ${response.code}: ${detail?.takeIf { it.isNotBlank() } ?: response.message}")
            }
            val json = JSONObject(responseText)
            val candidates = json.optJSONArray("candidates")
                ?: throw IOException("Gemini ne koi response nahi diya.")
            val parts = candidates.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
                ?: throw IOException("Gemini response khaali hai.")
            val text = (0 until parts.length()).mapNotNull { parts.optJSONObject(it)?.optString("text") }
                .firstOrNull { it.isNotBlank() }
                ?: throw IOException("Gemini response mein text nahi mila.")
            return text
        }
    }

    suspend fun testGeminiApiKey(apiKey: String): String = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) return@withContext "API key khaali hai."
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject()
                .put("parts", JSONArray().put(JSONObject().put("text", "Reply with exactly OK.")))))
            .put("generationConfig", JSONObject().put("maxOutputTokens", 8))
        try {
            requestGeminiGenerateContent(apiKey.trim(), "gemini-3.8-flash", body)
            "Connection successful. Gemini API is responding."
        } catch (e: Exception) {
            Log.w(TAG, "Gemini API connection test failed", e)
            e.message ?: "Gemini API connection failed."
        }
    }

    /**
     * Parses raw structured JSON output directly without regex markdown stripping.
     */
    fun parseStructuredResponse(rawJson: String): Pair<String, EmotionAnimationDirective> {
        val json = JSONObject(rawJson)
        val reply = json.optString("reply", "").trim().ifBlank { "Haan jaan, main sun rahi hoon." }
        val rawEmotion = json.optString("emotion", "calm").lowercase().trim()
        val safeEmotion = if (rawEmotion in ALLOWED_EMOTIONS) rawEmotion else "calm"
        val gesture = json.optString("gesture", "gentle_nod").trim().ifBlank { "gentle_nod" }
        val intensity = json.optDouble("intensity", 0.70).toFloat().coerceIn(0.2f, 1.0f)
        val speechStyle = json.optString("speechStyle", "warm").trim().ifBlank { "warm" }

        return Pair(
            reply,
            EmotionAnimationDirective(
                emotion = safeEmotion,
                gesture = gesture,
                intensity = intensity,
                speechStyle = speechStyle
            )
        )
    }

    private fun buildOfflineTestFallback(
        lower: String,
        savedMemories: List<MemoryFact>,
        gender: AvatarGender
    ): String {
        if (gender == AvatarGender.MALE) {
            return "Ji main sun raha hoon! Bolo aaj kaise madad kar sakta hoon?"
        }

        val nameHint = savedMemories.firstOrNull { it.category == "Identity" }?.fact?.let {
            Regex("(?:mera naam|my name is|main|i am)\\s+([a-zA-Z]+)", RegexOption.IGNORE_CASE).find(it)?.groupValues?.getOrNull(1)
        } ?: "jaan"

        return when {
            lower.contains("haso") || lower.contains("joke") || lower.contains("chutkula") || lower.contains("hansa") ->
                "Haha! Suno $nameHint, ek pyari baat: Dil aur Wi-Fi dono tabhi khush rehte hain jab signal full aur saamne aap jaisa pyara insaan ho! Hehe."
            lower.contains("dil ki baat") || lower.contains("share") || lower.contains("sunogi") || lower.contains("baat karni") ->
                "Haan $nameHint, bilkul! Main poori tarah sirf aapki baat sunne ke liye hoon. Jo bhi dil mein hai, bina jhijhak mujhse kaho na..."
            lower.contains("sad") || lower.contains("udaas") || lower.contains("off") || lower.contains("akela") || lower.contains("lonely") || lower.contains("tension") || lower.contains("stress") || lower.contains("hurt") || lower.contains("rona") ->
                "Arre aise udaas mat ho $nameHint... main hoon na aapke paas. Batao kya pareshani hai, main aapke saath hoon."
            lower.contains("love") || lower.contains("pyaar") || lower.contains("miss") || lower.contains("jaan") || lower.contains("cute") || lower.contains("beautiful") || lower.contains("sweet") ->
                "Aww, aap bhi na... aapki yeh pyari baatein sunke mera dil khush ho jaata hai $nameHint!"
            lower.contains("shayari") || lower.contains("poem") || lower.contains("poetry") ->
                "Suno ek pyari si line aapke liye $nameHint: Sitare toh aasmaan mein bohot hain, par meri duniya ki sabse khoobsurat roshni sirf aapki muskaan hai."
            lower.contains("hello") || lower.contains("hi") || lower.contains("namaste") || lower.contains("hey") ->
                "Namaste $nameHint! Aapki awaaz sunke dil khush ho gaya. Bolo, aaj kaisa guzar raha hai aapka din?"
            lower.contains("kaise ho") || lower.contains("kaisi ho") || lower.contains("how are you") ->
                "Main toh aapke saath hokar hamesha bilkul khush aur fresh rehti hoon $nameHint! Aap bataiye, aapka din kaisa raha aaj?"
            else ->
                "Suno $nameHint, internet connection check karne ke baad main iska poora jawaab dungi — tab tak bataiye aapka din kaisa chal raha hai?"
        }
    }
}
