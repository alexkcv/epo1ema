package fi.ema.epo.data

import android.content.Context
import fi.ema.epo.Protocol

/** User settings, stored on the phone (SharedPreferences). */
class Settings(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("settings", Context.MODE_PRIVATE)

    var wakeStartMin: Int
        get() = prefs.getInt("wake_start", Protocol.DEFAULT_WAKE_START)
        set(v) = prefs.edit().putInt("wake_start", v).apply()

    var wakeEndMin: Int
        get() = prefs.getInt("wake_end", Protocol.DEFAULT_WAKE_END)
        set(v) = prefs.edit().putInt("wake_end", v).apply()

    var paused: Boolean
        get() = prefs.getBoolean("paused", false)
        set(v) = prefs.edit().putBoolean("paused", v).apply()

    var noteEnabled: Boolean
        get() = prefs.getBoolean("note_enabled", true)
        set(v) = prefs.edit().putBoolean("note_enabled", v).apply()

    var onboardingDone: Boolean
        get() = prefs.getBoolean("onboarding_done", false)
        set(v) = prefs.edit().putBoolean("onboarding_done", v).apply()
}
