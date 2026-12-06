package com.example.automation

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.view.KeyEvent
import com.example.data.model.InstalledAppItem
import com.example.data.model.PhoneActionType
import com.example.service.TaraAccessibilityService

class PhoneAutomationManager(private val context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
    private var isTorchOn = false

    fun isAccessibilityEnabled(): Boolean {
        return TaraAccessibilityService.isAccessibilityEnabled(context)
    }

    fun openAccessibilitySettings() {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        context.startActivity(intent)
    }

    fun executePhoneAction(
        type: PhoneActionType,
        argument: String? = null,
        targetAppName: String? = null
    ): Pair<Boolean, String> {
        return when (type) {
            PhoneActionType.OPEN_APP -> {
                val appName = argument ?: "app"
                val success = openApp(appName)
                val msg = if (success) "$appName khol rahi hoon" else "$appName app nahi mila"
                Pair(success, msg)
            }
            PhoneActionType.GO_HOME -> {
                val success = TaraAccessibilityService.performHome() || launchHomeScreenFallback()
                Pair(success, if (success) "Home screen par aa gaye" else "Home screen nahi khul paayi")
            }
            PhoneActionType.GO_BACK -> {
                Pair(false, "Back action Android security ke kaaran bina Accessibility ke app se nahi chal sakta. Phone ka Back button use karein.")
            }
            PhoneActionType.GO_RECENTS -> {
                Pair(false, "Recent apps kholne ke liye phone ka Recents button/gesture use karein.")
            }
            PhoneActionType.OPEN_NOTIFICATIONS -> {
                Pair(false, "Notifications panel phone se neeche swipe karke kholiye.")
            }
            PhoneActionType.OPEN_QUICK_SETTINGS -> {
                Pair(false, "Quick Settings phone se neeche swipe karke kholiye.")
            }
            PhoneActionType.TOGGLE_FLASHLIGHT -> {
                val (success, state) = toggleFlashlight()
                Pair(success, if (success) "Flashlight ${if (state) "ON" else "OFF"} kar di hai" else "Flashlight unavailable hai")
            }
            PhoneActionType.VOLUME_UP -> {
                adjustVolume(increase = true)
                Pair(true, "Awaaz badha di hai")
            }
            PhoneActionType.VOLUME_DOWN -> {
                adjustVolume(increase = false)
                Pair(true, "Awaaz kam kar di hai")
            }
            PhoneActionType.SET_ALARM -> {
                val (hour, min) = parseTime(argument)
                val success = setAlarm(hour, min, "Alarm by TARA AI")
                Pair(success, if (success) "%02d:%02d ka alarm laga diya hai".format(hour, min) else "Clock app khol rahi hoon")
            }
            PhoneActionType.OPEN_CAMERA -> {
                val success = openCamera()
                Pair(success, "Camera khol rahi hoon")
            }
            PhoneActionType.OPEN_GALLERY -> {
                val success = openGallery()
                Pair(success, "Gallery khol rahi hoon")
            }
            PhoneActionType.OPEN_SETTINGS -> {
                val success = openSettings()
                Pair(success, "Device Settings khol rahi hoon")
            }
            PhoneActionType.OPEN_DIALER -> {
                val number = argument?.filter { it.isDigit() || it == '+' }.orEmpty()
                val intent = Intent(Intent.ACTION_DIAL).apply {
                    if (number.isNotBlank()) data = Uri.parse("tel:${Uri.encode(number)}")
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                val success = try {
                    context.startActivity(intent)
                    true
                } catch (_: Exception) {
                    false
                }
                Pair(
                    success,
                    if (success && number.isNotBlank()) "Dialer mein number khol diya hai. Call karne se pehle number check kar lein."
                    else if (success) "Phone dialer khol diya hai. Contact chuniye aur call button aap khud dabaiye."
                    else "Phone dialer nahi khul paaya."
                )
            }
            PhoneActionType.MEDIA_PLAY_PAUSE -> {
                sendMediaKeyEvent(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                Pair(true, "Media play/pause kar diya")
            }
            PhoneActionType.MEDIA_PLAY -> {
                sendMediaKeyEvent(KeyEvent.KEYCODE_MEDIA_PLAY)
                sendMediaKeyEvent(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                Pair(true, "Play kar diya")
            }
            PhoneActionType.MEDIA_PAUSE -> {
                sendMediaKeyEvent(KeyEvent.KEYCODE_MEDIA_PAUSE)
                Pair(true, "Pause kar diya")
            }
            PhoneActionType.MEDIA_NEXT -> {
                sendMediaKeyEvent(KeyEvent.KEYCODE_MEDIA_NEXT)
                Pair(true, "Next track chala diya")
            }
            PhoneActionType.MEDIA_PREVIOUS -> {
                sendMediaKeyEvent(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                Pair(true, "Pichhla track chala diya")
            }
            PhoneActionType.SEARCH_AND_PLAY -> {
                val query = argument?.trim().orEmpty()
                val ok = searchAndPlay(query, targetAppName)
                val label = if (!targetAppName.isNullOrBlank()) "$targetAppName par $query" else query
                Pair(ok, if (ok) "$label search aur play kar rahi hoon" else "$query search nahi ho paya")
            }
            PhoneActionType.CLICK_ON_SCREEN -> {
                Pair(false, "Screen par automatic click karne ke liye Accessibility chahiye, jo TARA mein hata di gayi hai.")
            }
            PhoneActionType.READ_SCREEN -> {
                Pair(false, "Bina Accessibility ke doosre app ki screen padhna sambhav nahi hai.")
            }
            PhoneActionType.SCROLL_DOWN -> {
                Pair(false, "Doosre app mein automatic scroll Accessibility ke bina available nahi hai.")
            }
            PhoneActionType.SCROLL_UP -> {
                Pair(false, "Doosre app mein automatic scroll Accessibility ke bina available nahi hai.")
            }
            PhoneActionType.SET_REMINDER,
            PhoneActionType.SWITCH_VOICE_STYLE -> {
                Pair(true, argument ?: "Done")
            }
        }
    }

    fun searchAndPlay(query: String, targetAppName: String? = null): Boolean {
        if (query.isBlank()) return false
        val cleanApp = targetAppName?.lowercase()?.trim()
        if (!cleanApp.isNullOrBlank() && cleanApp !in listOf("google", "chrome", "youtube")) {
            val pkg = resolveTargetPackage(cleanApp)
            if (pkg != null) openAppByPackage(pkg)
        }
        val url = if (cleanApp == "youtube") {
            "https://www.youtube.com/results?search_query=${Uri.encode(query)}"
        } else {
            "https://www.google.com/search?q=${Uri.encode(query)}"
        }
        return try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            })
            true
        } catch (_: Exception) { false }
    }
    private fun resolveTargetPackage(cleanQuery: String): String? {
        val knownPackages = mapOf(
            "youtube" to "com.google.android.youtube",
            "whatsapp" to "com.whatsapp",
            "spotify" to "com.spotify.music",
            "instagram" to "com.instagram.android",
            "chrome" to "com.android.chrome",
            "maps" to "com.google.android.apps.maps",
            "google maps" to "com.google.android.apps.maps",
            "gmail" to "com.google.android.gm",
            "yt music" to "com.google.android.apps.youtube.music",
            "youtube music" to "com.google.android.apps.youtube.music",
            "play store" to "com.android.vending",
            "telegram" to "org.telegram.messenger",
            "jiosaavn" to "com.jio.media.jiobeats",
            "netflix" to "com.netflix.mediaclient",
            "amazon" to "in.amazon.mShop.android.shopping",
            "flipkart" to "com.flipkart.android"
        )
        val apps = getInstalledApps()
        return apps.firstOrNull { it.name.lowercase().contains(cleanQuery) }?.packageName
            ?: knownPackages[cleanQuery]
    }

    private fun openAppByPackage(packageName: String): Boolean {
        return try {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun openApp(query: String): Boolean {
        val cleanQuery = query.lowercase().replace("app", "").trim()
        val targetPkg = resolveTargetPackage(cleanQuery)
        if (targetPkg != null && openAppByPackage(targetPkg)) {
            return true
        }

        return when (cleanQuery) {
            "camera" -> openCamera()
            "gallery", "photos" -> openGallery()
            "settings" -> openSettings()
            else -> false
        }
    }

    private fun launchHomeScreenFallback(): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun getInstalledApps(): List<InstalledAppItem> {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = pm.queryIntentActivities(mainIntent, 0)
        return resolveInfos.mapNotNull { resolveInfo ->
            val pkg = resolveInfo.activityInfo.packageName
            val label = resolveInfo.loadLabel(pm).toString()
            if (pkg != context.packageName) {
                val isSys = (resolveInfo.activityInfo.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                InstalledAppItem(name = label, packageName = pkg, isSystemApp = isSys)
            } else null
        }.sortedBy { it.name }
    }

    fun toggleFlashlight(): Pair<Boolean, Boolean> {
        return try {
            val camId = cameraManager?.cameraIdList?.firstOrNull() ?: return Pair(false, false)
            isTorchOn = !isTorchOn
            cameraManager?.setTorchMode(camId, isTorchOn)
            Pair(true, isTorchOn)
        } catch (_: Exception) {
            Pair(false, false)
        }
    }

    fun adjustVolume(increase: Boolean) {
        val direction = if (increase) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
        audioManager?.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
    }

    fun setAlarm(hour: Int, minute: Int, message: String): Boolean {
        return try {
            val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, hour)
                putExtra(AlarmClock.EXTRA_MINUTES, minute)
                putExtra(AlarmClock.EXTRA_MESSAGE, message)
                putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun openCamera(): Boolean {
        return try {
            val intent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun openGallery(): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                type = "image/*"
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun openSettings(): Boolean {
        return try {
            val intent = Intent(Settings.ACTION_SETTINGS).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun sendMediaKeyEvent(keyCode: Int) {
        val eventDown = KeyEvent(KeyEvent.ACTION_DOWN, keyCode)
        val eventUp = KeyEvent(KeyEvent.ACTION_UP, keyCode)
        audioManager?.dispatchMediaKeyEvent(eventDown)
        audioManager?.dispatchMediaKeyEvent(eventUp)
    }

    private fun parseTime(arg: String?): Pair<Int, Int> {
        if (arg == null) return Pair(7, 0)
        val digits = Regex("(\\d{1,2}):?(\\d{2})?\\s*(am|pm)?", RegexOption.IGNORE_CASE).find(arg)
        if (digits != null) {
            var hour = digits.groupValues[1].toIntOrNull() ?: 7
            val min = digits.groupValues[2].takeIf { it.isNotEmpty() }?.toIntOrNull() ?: 0
            val amPm = digits.groupValues[3].lowercase()
            if (amPm == "pm" && hour < 12) hour += 12
            if (amPm == "am" && hour == 12) hour = 0
            return Pair(hour, min)
        }
        return Pair(7, 0)
    }
}
