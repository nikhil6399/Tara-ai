package com.example

import android.app.Activity
import android.app.Application
import android.os.Bundle
import com.example.automation.PhoneAutomationManager
import com.example.automation.ReminderScheduler
import com.example.brain.GeminiBrainService
import com.example.data.local.TaraDatabase
import com.example.data.preferences.TaraPreferencesManager
import com.example.generation.AiImageGenerator
import com.example.generation.AiVideoGenerator
import com.example.voice.TaraVoiceOrchestrator

class TaraApplication : Application() {

    lateinit var preferencesManager: TaraPreferencesManager
        private set

    lateinit var phoneAutomationManager: PhoneAutomationManager
        private set

    lateinit var brainService: GeminiBrainService
        private set

    lateinit var imageGenerator: AiImageGenerator
        private set

    lateinit var videoGenerator: AiVideoGenerator
        private set

    lateinit var database: TaraDatabase
        private set

    lateinit var reminderScheduler: ReminderScheduler
        private set

    lateinit var voiceOrchestrator: TaraVoiceOrchestrator
        private set

    private var startedActivityCount = 0

    override fun onCreate() {
        super.onCreate()
        instance = this
        preferencesManager = TaraPreferencesManager(this)
        phoneAutomationManager = PhoneAutomationManager(this)
        brainService = GeminiBrainService(this)
        imageGenerator = AiImageGenerator(this)
        videoGenerator = AiVideoGenerator(this)
        database = TaraDatabase.getInstance(this)
        reminderScheduler = ReminderScheduler(this)
        voiceOrchestrator = TaraVoiceOrchestrator(
            context = this,
            prefs = preferencesManager,
            phoneManager = phoneAutomationManager,
            brain = brainService,
            taraDao = database.taraDao(),
            reminderScheduler = reminderScheduler
        )

        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityStarted(activity: Activity) {
                startedActivityCount++
                voiceOrchestrator.setAppForeground(startedActivityCount > 0)
            }
            override fun onActivityResumed(activity: Activity) {
                voiceOrchestrator.setAppForeground(true)
            }
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {
                startedActivityCount = (startedActivityCount - 1).coerceAtLeast(0)
                voiceOrchestrator.setAppForeground(startedActivityCount > 0)
            }
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }

    companion object {
        lateinit var instance: TaraApplication
            private set
    }
}
