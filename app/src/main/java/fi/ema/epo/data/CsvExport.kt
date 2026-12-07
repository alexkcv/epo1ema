package fi.ema.epo.data

import java.io.OutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * CSV files for analysis. Semicolon-separated (opens directly in Finnish Excel;
 * in R use read.csv2 or readr::read_delim(delim = ";")), UTF-8 with BOM so that
 * ä and ö show correctly. Times are local phone time.
 */
object CsvExport {
    private val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
    private fun t(ms: Long?): String =
        ms?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).format(fmt) } ?: ""

    private fun q(s: String): String =
        if (s.any { it == ';' || it == '"' || it == '\n' || it == '\r' })
            "\"" + s.replace("\"", "\"\"") + "\"" else s

    fun writePrompts(db: EmaDb, out: OutputStream) {
        val header = listOf(
            "prompt_id", "kind", "day", "block", "scheduled", "notified", "opened", "answered",
            "latency_s", "status", "vas", "note", "protocol_version", "app_version"
        )
        val rows = db.allPrompts()
            .filter { it.status != Status.SCHEDULED }   // not-yet-due prompts are left out
            .map { p ->
                listOf(
                    p.id.toString(), p.kind, p.day, p.block.toString(),
                    t(p.scheduledAt), t(p.notifiedAt), t(p.openedAt), t(p.answeredAt),
                    if (p.answeredAt != null && p.notifiedAt != null)
                        ((p.answeredAt - p.notifiedAt) / 1000).toString() else "",
                    p.status, p.vas?.toString() ?: "", p.note ?: "",
                    p.protocolVersion.toString(), p.appVersion
                )
            }
        write(out, header, rows)
    }

    fun writeEvents(db: EmaDb, out: OutputStream) {
        val rows = db.allEvents().map { listOf(it.id.toString(), t(it.at), it.type, it.detail) }
        write(out, listOf("event_id", "time", "type", "detail"), rows)
    }

    private fun write(out: OutputStream, header: List<String>, rows: List<List<String>>) {
        out.bufferedWriter(Charsets.UTF_8).use { w ->
            w.write("﻿")
            w.write(header.joinToString(";")); w.write("\r\n")
            for (r in rows) { w.write(r.joinToString(";") { q(it) }); w.write("\r\n") }
        }
    }
}
