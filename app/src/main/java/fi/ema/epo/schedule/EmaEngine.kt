package fi.ema.epo.schedule

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import fi.ema.epo.BuildConfig
import fi.ema.epo.Protocol
import fi.ema.epo.data.EmaDb
import fi.ema.epo.data.Kind
import fi.ema.epo.data.Prompt
import fi.ema.epo.data.Settings
import fi.ema.epo.data.Status
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.random.Random

/**
 * Keeps the schedule, the alarms and the prompt states consistent.
 *
 * [sync] is safe to call any number of times (app start, alarm, phone restart,
 * app update, time zone change): it marks expired prompts as missed, shows prompts
 * whose time has come, fills today's and tomorrow's free blocks, and (re)sets alarms.
 */
object EmaEngine {

    const val ACTION_PROMPT = "fi.ema.epo.PROMPT"
    const val ACTION_REMIND = "fi.ema.epo.REMIND"
    const val ACTION_EXPIRE = "fi.ema.epo.EXPIRE"
    const val ACTION_DAILY = "fi.ema.epo.DAILY"
    const val EXTRA_ID = "prompt_id"

    private const val MIN = 60_000L
    private val WINDOW_MS = Protocol.ANSWER_WINDOW_MINUTES * MIN
    private val REMIND_MS = Protocol.REMINDER_AFTER_MINUTES * MIN

    private val zone: ZoneId get() = ZoneId.systemDefault()

    @Synchronized
    fun sync(context: Context, now: Long = System.currentTimeMillis()) {
        val db = EmaDb.get(context)
        val settings = Settings(context)
        Notifier.ensureChannel(context)

        for (p in db.promptsWithStatus(Status.SCHEDULED, Status.OPEN)) {
            val windowEnd = p.scheduledAt + WINDOW_MS
            when {
                now >= windowEnd -> expire(context, db, p)
                p.status == Status.SCHEDULED && p.scheduledAt <= now -> fire(context, db, p, now)
                p.status == Status.OPEN -> setFollowUps(context, p, now)
                settings.paused && p.kind == Kind.SCHEDULED -> {
                    cancelAlarms(context, p.id); db.deletePrompt(p.id)
                }
                else -> setAlarm(context, p.id, ACTION_PROMPT, p.scheduledAt)
            }
        }

        if (!settings.paused && settings.onboardingDone) {
            val today = LocalDate.now(zone)
            fillDay(context, db, settings, today, now)
            fillDay(context, db, settings, today.plusDays(1), now)
        }
        setDailyAlarm(context)
    }

    /** Waking hours changed: drop future, not-yet-shown prompts and draw them again. */
    @Synchronized
    fun reschedule(context: Context, reason: String) {
        val db = EmaDb.get(context)
        val now = System.currentTimeMillis()
        for (p in db.promptsWithStatus(Status.SCHEDULED)) {
            if (p.kind == Kind.SCHEDULED && p.scheduledAt > now) {
                cancelAlarms(context, p.id); db.deletePrompt(p.id)
            }
        }
        db.logEvent("rescheduled", reason)
        sync(context, now)
    }

    /** Settings → "Lähetä testi-ilmoitus": a prompt right now, marked as test data. */
    fun startTestPrompt(context: Context) {
        val db = EmaDb.get(context)
        val now = System.currentTimeMillis()
        val day = LocalDate.now(zone).toString()
        val id = db.insertPrompt(
            Kind.TEST, day, 0, now, Status.SCHEDULED, Protocol.VERSION, BuildConfig.VERSION_NAME
        )
        db.prompt(id)?.let { fire(context, db, it, now) }
    }

    // ---- alarm callbacks (from AlarmReceiver) ----

    fun onAlarm(context: Context, action: String?, id: Long) {
        val db = EmaDb.get(context)
        val p = if (id > 0) db.prompt(id) else null
        val now = System.currentTimeMillis()
        when (action) {
            ACTION_REMIND -> if (p != null && p.status == Status.OPEN &&
                now < p.scheduledAt + WINDOW_MS && p.remindedAt == null
            ) {
                db.markReminded(p.id, now)
                Notifier.show(context, p, reminder = true, windowEndsAt = p.scheduledAt + WINDOW_MS)
            }
            // PROMPT, EXPIRE and DAILY are all handled by sync.
        }
        sync(context, now)
    }

    // ---- internals ----

    private fun fire(context: Context, db: EmaDb, p: Prompt, now: Long) {
        db.markOpen(p.id, now)
        val opened = db.prompt(p.id) ?: return
        Notifier.show(context, opened, reminder = false, windowEndsAt = p.scheduledAt + WINDOW_MS)
        setFollowUps(context, opened, now)
    }

    private fun setFollowUps(context: Context, p: Prompt, now: Long) {
        val remindAt = p.scheduledAt + REMIND_MS
        if (p.remindedAt == null && remindAt > now) setAlarm(context, p.id, ACTION_REMIND, remindAt)
        setAlarm(context, p.id, ACTION_EXPIRE, p.scheduledAt + WINDOW_MS)
    }

    private fun expire(context: Context, db: EmaDb, p: Prompt) {
        db.markMissed(p.id)
        Notifier.cancel(context, p.id)
        cancelAlarms(context, p.id)
    }

    /**
     * Gives every block of [day] that has no prompt yet a random time inside it,
     * as long as that time is still in the future. For the block that is going on
     * right now, the time is drawn from the rest of the block.
     */
    private fun fillDay(context: Context, db: EmaDb, s: Settings, day: LocalDate, now: Long) {
        val start = s.wakeStartMin
        val end = s.wakeEndMin
        val n = Protocol.PROMPTS_PER_DAY
        val existing = db.promptsForDay(day.toString())
        val usedBlocks = existing.map {
            Scheduler.blockOf(minuteOfDay(it.scheduledAt), start, end, n)
        }.toSet()
        if (usedBlocks.size >= n) return

        val times = Scheduler.generate(start, end, n, Protocol.MIN_GAP_MINUTES)
        val blockLen = (end - start).toDouble() / n
        val taken = existing.map { it.scheduledAt }.toMutableList()

        for (i in 0 until n) {
            if (i in usedBlocks) continue
            var at = toEpoch(day, times[i])
            if (at <= now + MIN) {
                // Block already started (e.g. first day, or after a pause): redraw in the rest.
                val blockEnd = toEpoch(day, start + ((i + 1) * blockLen).toInt())
                val from = now + 2 * MIN
                if (blockEnd - from < 5 * MIN) continue
                at = from + Random.nextLong(blockEnd - from)
            }
            if (taken.any { kotlin.math.abs(it - at) < Protocol.MIN_GAP_MINUTES * MIN }) continue
            val id = db.insertPrompt(
                Kind.SCHEDULED, day.toString(), i + 1, at, Status.SCHEDULED,
                Protocol.VERSION, BuildConfig.VERSION_NAME
            )
            taken += at
            setAlarm(context, id, ACTION_PROMPT, at)
        }
    }

    private fun minuteOfDay(epoch: Long): Int =
        Instant.ofEpochMilli(epoch).atZone(zone).toLocalTime().let { it.hour * 60 + it.minute }

    private fun toEpoch(day: LocalDate, minute: Int): Long =
        day.atTime(LocalTime.of(minute / 60, minute % 60)).atZone(zone).toInstant().toEpochMilli()

    private fun pending(context: Context, id: Long, action: String, create: Boolean): PendingIntent? {
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            this.action = action
            data = Uri.parse("ema://alarm/$action/$id")
            putExtra(EXTRA_ID, id)
        }
        val flags = PendingIntent.FLAG_IMMUTABLE or
            if (create) PendingIntent.FLAG_UPDATE_CURRENT else PendingIntent.FLAG_NO_CREATE
        return PendingIntent.getBroadcast(context, 0, intent, flags)
    }

    private fun setAlarm(context: Context, id: Long, action: String, at: Long) {
        val am = context.getSystemService(AlarmManager::class.java)
        val pi = pending(context, id, action, create = true) ?: return
        if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } else {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    private fun cancelAlarms(context: Context, id: Long) {
        val am = context.getSystemService(AlarmManager::class.java)
        for (a in listOf(ACTION_PROMPT, ACTION_REMIND, ACTION_EXPIRE)) {
            pending(context, id, a, create = false)?.let { am.cancel(it); it.cancel() }
        }
    }

    /** Wakes the app shortly after midnight so the day after tomorrow gets drawn. */
    private fun setDailyAlarm(context: Context) {
        val next = LocalDate.now(zone).plusDays(1).atTime(0, 5).atZone(zone).toInstant().toEpochMilli()
        setAlarm(context, 0, ACTION_DAILY, next)
    }
}
