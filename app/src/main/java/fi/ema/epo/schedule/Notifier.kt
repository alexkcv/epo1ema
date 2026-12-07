package fi.ema.epo.schedule

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import fi.ema.epo.MainActivity
import fi.ema.epo.R
import fi.ema.epo.data.Prompt

object Notifier {
    private const val CHANNEL_ID = "ema_prompts"

    fun ensureChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "EMA-kyselyt", NotificationManager.IMPORTANCE_HIGH)
                    .apply {
                        description = "Muistutukset vastata hyvinvointikyselyyn"
                        enableVibration(true)
                    }
            )
        }
    }

    fun canNotify(context: Context): Boolean =
        (Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()

    fun show(context: Context, prompt: Prompt, reminder: Boolean, windowEndsAt: Long) {
        if (!canNotify(context)) return
        ensureChannel(context)
        val open = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_PROMPT_ID, prompt.id)
        }
        val pi = PendingIntent.getActivity(
            context, prompt.id.toInt(), open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val remainingMs = (windowEndsAt - System.currentTimeMillis()).coerceAtLeast(1_000)
        val title = if (reminder) "Muistutus: miten voit nyt?" else "Miten voit nyt?"
        val text = "Vastaa kyselyyn (aikaa n. ${(remainingMs / 60_000).coerceAtLeast(1)} min)."
        val n = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setOnlyAlertOnce(false)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setTimeoutAfter(remainingMs)
            .setWhen(prompt.scheduledAt)
            .setShowWhen(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(prompt.id.toInt(), n)
        } catch (_: SecurityException) {
            // Permission revoked in the meantime; nothing to do.
        }
    }

    fun cancel(context: Context, promptId: Long) {
        NotificationManagerCompat.from(context).cancel(promptId.toInt())
    }
}
