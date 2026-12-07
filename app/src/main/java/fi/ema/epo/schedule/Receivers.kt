package fi.ema.epo.schedule

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import fi.ema.epo.data.EmaDb

/** Receives the app's own alarms (prompt, reminder, expiry, daily). */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        EmaEngine.onAlarm(context, intent.action, intent.getLongExtra(EmaEngine.EXTRA_ID, 0))
    }
}

/** Phone restart, app update, clock/time-zone change: alarms must be set again. */
class SystemEventReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            EmaDb.get(context).logEvent("app_updated", fi.ema.epo.BuildConfig.VERSION_NAME)
        }
        EmaEngine.sync(context)
    }
}
