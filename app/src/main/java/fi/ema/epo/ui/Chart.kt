package fi.ema.epo.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fi.ema.epo.data.EmaDb
import fi.ema.epo.data.Kind
import fi.ema.epo.data.Status
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs

private data class Point(val at: Long, val vas: Int, val note: String?)

private val dayFmt = DateTimeFormatter.ofPattern("d.M.")
private val fullFmt = DateTimeFormatter.ofPattern("d.M. HH:mm")
private fun fmt(ms: Long, f: DateTimeFormatter) =
    Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(f)

@Composable
fun ChartScreen(refreshKey: Int, onBack: () -> Unit) {
    val context = LocalContext.current
    val db = remember { EmaDb.get(context) }
    var range by remember { mutableStateOf(14) }   // days; 0 = all
    val all = remember(refreshKey) { db.allPrompts() }
    val since = if (range == 0) null else LocalDate.now().minusDays(range - 1L)
    val points = all
        .filter { it.kind == Kind.SCHEDULED && it.status == Status.ANSWERED && it.vas != null }
        .filter { since == null || LocalDate.parse(it.day) >= since }
        .map { Point(it.answeredAt ?: it.scheduledAt, it.vas!!, it.note) }
    val comp = compliance(all, since)

    ScreenScaffold("Kuvaaja", onBack) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(7 to "7 pv", 14 to "14 pv", 30 to "30 pv", 0 to "Kaikki").forEach { (d, label) ->
                FilterChip(selected = range == d, onClick = { range = d }, label = { Text(label) })
            }
        }
        if (points.isEmpty()) {
            Text("Ei vielä vastauksia tällä aikavälillä.")
            return@ScreenScaffold
        }
        val mean = points.map { it.vas }.average()
        Text(
            "Keskiarvo ${"%.0f".format(mean)} · vastauksia ${points.size} · " +
                "vastausprosentti ${comp.rate?.let { "$it %" } ?: "–"}",
            style = MaterialTheme.typography.bodyMedium
        )
        WellbeingChart(points)
        Legend()

        Text("Vastaukset", style = MaterialTheme.typography.titleMedium)
        Column {
            points.sortedByDescending { it.at }.forEach { p ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    Text(fmt(p.at, fullFmt), Modifier.weight(1f))
                    Text(p.vas.toString(), style = MaterialTheme.typography.bodyLarge)
                }
                if (!p.note.isNullOrBlank()) {
                    Text(p.note, style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(bottom = 6.dp))
                }
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun Legend() {
    val c = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).background(c.primary.copy(alpha = 0.35f), CircleShape))
            Text("  Yksittäinen vastaus", style = MaterialTheme.typography.bodySmall)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(width = 18.dp, height = 2.dp).background(c.primary))
            Text("  Päivän keskiarvo", style = MaterialTheme.typography.bodySmall)
        }
    }
}

/**
 * One axis (0–100), recessive grid at 0/50/100, faint dots for single answers,
 * a 2 dp line for the daily mean. Tap near a dot to see its value and time.
 */
@Composable
private fun WellbeingChart(points: List<Point>) {
    val colors = MaterialTheme.colorScheme
    val grid = colors.onSurface.copy(alpha = 0.12f)
    val axisText = colors.onSurface.copy(alpha = 0.6f)
    val textMeasurer = rememberTextMeasurer()
    var selected by remember(points) { mutableStateOf<Point?>(null) }

    val zone = ZoneId.systemDefault()
    val firstDay = Instant.ofEpochMilli(points.minOf { it.at }).atZone(zone).toLocalDate()
    val lastDay = Instant.ofEpochMilli(points.maxOf { it.at }).atZone(zone).toLocalDate()
    val tMin = firstDay.atStartOfDay(zone).toInstant().toEpochMilli()
    val tMax = lastDay.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val dailyMeans = points
        .groupBy { Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate() }
        .toSortedMap()
        .map { (day, ps) ->
            day.atTime(12, 0).atZone(zone).toInstant().toEpochMilli() to ps.map { it.vas }.average()
        }

    Box(Modifier.fillMaxWidth().height(240.dp)) {
        Canvas(
            Modifier.fillMaxWidth().height(240.dp).pointerInput(points) {
                detectTapGestures { tap ->
                    val left = 32.dp.toPx(); val right = size.width - 8.dp.toPx()
                    val top = 8.dp.toPx(); val bottom = size.height - 24.dp.toPx()
                    val hit = 24.dp.toPx()
                    selected = points.minByOrNull { p ->
                        val x = left + (right - left) * (p.at - tMin) / (tMax - tMin).toFloat()
                        val y = bottom - (bottom - top) * p.vas / 100f
                        abs(x - tap.x) + abs(y - tap.y)
                    }?.takeIf { p ->
                        val x = left + (right - left) * (p.at - tMin) / (tMax - tMin).toFloat()
                        val y = bottom - (bottom - top) * p.vas / 100f
                        abs(x - tap.x) < hit && abs(y - tap.y) < hit
                    }
                }
            }
        ) {
            val left = 32.dp.toPx(); val right = size.width - 8.dp.toPx()
            val top = 8.dp.toPx(); val bottom = size.height - 24.dp.toPx()
            fun x(t: Long) = left + (right - left) * (t - tMin) / (tMax - tMin).toFloat()
            fun y(v: Double) = bottom - (bottom - top) * (v / 100.0).toFloat()

            // grid + y labels
            for (v in listOf(0, 50, 100)) {
                drawLine(grid, Offset(left, y(v.toDouble())), Offset(right, y(v.toDouble())), 1.dp.toPx())
                label(textMeasurer, v.toString(), Offset(0f, y(v.toDouble()) - 7.dp.toPx()), axisText)
            }
            // x labels: first and last day (and middle if range is long enough)
            val days = java.time.temporal.ChronoUnit.DAYS.between(firstDay, lastDay)
            val labelDays = buildList {
                add(firstDay); if (days >= 4) add(firstDay.plusDays(days / 2)); if (days >= 1) add(lastDay)
            }
            for (d in labelDays) {
                val t = d.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
                label(textMeasurer, d.format(dayFmt), Offset(x(t) - 12.dp.toPx(), bottom + 6.dp.toPx()), axisText)
            }

            // single answers
            for (p in points) {
                drawCircle(colors.primary.copy(alpha = 0.35f), 4.dp.toPx(), Offset(x(p.at), y(p.vas.toDouble())))
            }
            // daily mean line
            if (dailyMeans.size >= 2) {
                val path = Path()
                dailyMeans.forEachIndexed { i, (t, v) ->
                    if (i == 0) path.moveTo(x(t), y(v)) else path.lineTo(x(t), y(v))
                }
                drawPath(path, colors.primary, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            for ((t, v) in dailyMeans) {
                drawCircle(colors.surface, 5.dp.toPx(), Offset(x(t), y(v)))
                drawCircle(colors.primary, 4.dp.toPx(), Offset(x(t), y(v)))
            }
            // selection
            selected?.let { p ->
                val c = Offset(x(p.at), y(p.vas.toDouble()))
                drawCircle(colors.surface, 7.dp.toPx(), c)
                drawCircle(colors.primary, 6.dp.toPx(), c)
            }
        }
        selected?.let { p ->
            Column(
                Modifier.align(Alignment.TopEnd).padding(8.dp)
                    .background(colors.surfaceVariant, MaterialTheme.shapes.small)
                    .padding(8.dp)
            ) {
                Text("${p.vas}", style = MaterialTheme.typography.titleMedium)
                Text(fmt(p.at, fullFmt), style = MaterialTheme.typography.bodySmall)
                if (!p.note.isNullOrBlank()) Text(p.note, style = MaterialTheme.typography.bodySmall, maxLines = 2)
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.label(
    tm: TextMeasurer, text: String, at: Offset, color: androidx.compose.ui.graphics.Color,
) {
    drawText(tm, text, topLeft = at, style = TextStyle(fontSize = 11.sp, color = color))
}
