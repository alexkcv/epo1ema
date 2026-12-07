package fi.ema.epo.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

object Status {
    const val SCHEDULED = "scheduled"   // waiting for its time
    const val OPEN = "open"             // notification shown, can be answered
    const val ANSWERED = "answered"
    const val MISSED = "missed"         // answer window passed without an answer
}

object Kind {
    const val SCHEDULED = "scheduled"   // part of the EMA schedule
    const val TEST = "test"             // test notification from Settings (not analysed)
}

data class Prompt(
    val id: Long,
    val kind: String,
    val day: String,            // yyyy-MM-dd (local date)
    val block: Int,             // 1..PROMPTS_PER_DAY (0 for test prompts)
    val scheduledAt: Long,      // epoch milliseconds
    val status: String,
    val notifiedAt: Long?,
    val remindedAt: Long?,
    val openedAt: Long?,
    val answeredAt: Long?,
    val vas: Int?,
    val note: String?,
    val protocolVersion: Int,
    val appVersion: String,
)

data class Event(val id: Long, val at: Long, val type: String, val detail: String)

/**
 * On-phone database.
 *
 * MAINTENANCE RULE: never delete user data on upgrade. To change the tables:
 *  1. raise DB_VERSION by 1,
 *  2. add an `if (oldVersion < N) { ALTER TABLE ... }` step to onUpgrade,
 *  3. update CREATE statements in onCreate to the new shape,
 *  4. note the change in CHANGELOG.md.
 */
class EmaDb private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, "ema.db", null, DB_VERSION) {

    companion object {
        const val DB_VERSION = 1

        @Volatile private var instance: EmaDb? = null
        fun get(context: Context): EmaDb =
            instance ?: synchronized(this) {
                instance ?: EmaDb(context).also { instance = it }
            }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE prompts (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                kind TEXT NOT NULL,
                day TEXT NOT NULL,
                block INTEGER NOT NULL,
                scheduled_at INTEGER NOT NULL,
                status TEXT NOT NULL,
                notified_at INTEGER,
                reminded_at INTEGER,
                opened_at INTEGER,
                answered_at INTEGER,
                vas INTEGER,
                note TEXT,
                protocol_version INTEGER NOT NULL,
                app_version TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_prompts_day ON prompts(day)")
        db.execSQL("CREATE INDEX idx_prompts_status ON prompts(status)")
        db.execSQL(
            """
            CREATE TABLE events (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                at INTEGER NOT NULL,
                type TEXT NOT NULL,
                detail TEXT NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Example for the future:
        // if (oldVersion < 2) db.execSQL("ALTER TABLE prompts ADD COLUMN mood_extra INTEGER")
    }

    override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Refuse silently destroying data: installing an older app version is not supported.
        throw IllegalStateException("Database version $oldVersion is newer than app ($newVersion)")
    }

    // ---------- prompts ----------

    fun insertPrompt(
        kind: String, day: String, block: Int, scheduledAt: Long,
        status: String, protocolVersion: Int, appVersion: String,
    ): Long = writableDatabase.insertOrThrow("prompts", null, ContentValues().apply {
        put("kind", kind); put("day", day); put("block", block)
        put("scheduled_at", scheduledAt); put("status", status)
        put("protocol_version", protocolVersion); put("app_version", appVersion)
    })

    fun prompt(id: Long): Prompt? = queryPrompts("id = ?", arrayOf(id.toString())).firstOrNull()

    fun promptsForDay(day: String, kind: String = Kind.SCHEDULED): List<Prompt> =
        queryPrompts("day = ? AND kind = ?", arrayOf(day, kind), "scheduled_at")

    fun promptsWithStatus(vararg statuses: String): List<Prompt> =
        queryPrompts(
            "status IN (${statuses.joinToString { "?" }})",
            arrayOf(*statuses), "scheduled_at"
        )

    fun allPrompts(): List<Prompt> = queryPrompts(null, null, "scheduled_at")

    fun deletePrompt(id: Long) {
        writableDatabase.delete("prompts", "id = ?", arrayOf(id.toString()))
    }

    fun markOpen(id: Long, notifiedAt: Long) = update(id, ContentValues().apply {
        put("status", Status.OPEN); put("notified_at", notifiedAt)
    })

    fun markReminded(id: Long, at: Long) = update(id, ContentValues().apply { put("reminded_at", at) })

    fun markMissed(id: Long) = update(id, ContentValues().apply { put("status", Status.MISSED) })

    /** Records the first time the answer screen was opened for this prompt. */
    fun markOpenedIfFirst(id: Long, at: Long) {
        writableDatabase.execSQL(
            "UPDATE prompts SET opened_at = ? WHERE id = ? AND opened_at IS NULL",
            arrayOf(at, id)
        )
    }

    fun saveAnswer(id: Long, vas: Int, note: String?, at: Long) = update(id, ContentValues().apply {
        put("status", Status.ANSWERED); put("answered_at", at); put("vas", vas)
        if (note.isNullOrBlank()) putNull("note") else put("note", note.trim())
    })

    private fun update(id: Long, cv: ContentValues) {
        writableDatabase.update("prompts", cv, "id = ?", arrayOf(id.toString()))
    }

    private fun queryPrompts(where: String?, args: Array<String>?, order: String? = null): List<Prompt> =
        readableDatabase.query("prompts", null, where, args, null, null, order).use { c ->
            buildList { while (c.moveToNext()) add(c.toPrompt()) }
        }

    private fun Cursor.toPrompt() = Prompt(
        id = getLong(getColumnIndexOrThrow("id")),
        kind = getString(getColumnIndexOrThrow("kind")),
        day = getString(getColumnIndexOrThrow("day")),
        block = getInt(getColumnIndexOrThrow("block")),
        scheduledAt = getLong(getColumnIndexOrThrow("scheduled_at")),
        status = getString(getColumnIndexOrThrow("status")),
        notifiedAt = longOrNull("notified_at"),
        remindedAt = longOrNull("reminded_at"),
        openedAt = longOrNull("opened_at"),
        answeredAt = longOrNull("answered_at"),
        vas = getColumnIndexOrThrow("vas").let { if (isNull(it)) null else getInt(it) },
        note = getColumnIndexOrThrow("note").let { if (isNull(it)) null else getString(it) },
        protocolVersion = getInt(getColumnIndexOrThrow("protocol_version")),
        appVersion = getString(getColumnIndexOrThrow("app_version")),
    )

    private fun Cursor.longOrNull(col: String): Long? =
        getColumnIndexOrThrow(col).let { if (isNull(it)) null else getLong(it) }

    // ---------- events (settings changes, pauses etc.) ----------

    fun logEvent(type: String, detail: String = "", at: Long = System.currentTimeMillis()) {
        writableDatabase.insert("events", null, ContentValues().apply {
            put("at", at); put("type", type); put("detail", detail)
        })
    }

    fun allEvents(): List<Event> =
        readableDatabase.query("events", null, null, null, null, null, "at").use { c ->
            buildList {
                while (c.moveToNext()) add(
                    Event(c.getLong(0), c.getLong(1), c.getString(2), c.getString(3))
                )
            }
        }
}
