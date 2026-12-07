package fi.ema.epo.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * Visual analogue scale following common VAS practice:
 * a plain line with end anchors, NO marker until the user touches the line
 * (avoids anchoring), and no number shown. [value] is 0..100 or null (not set).
 */
@Composable
fun VisualAnalogueScale(
    value: Int?,
    onValueChange: (Int) -> Unit,
    lowLabel: String,
    highLabel: String,
    modifier: Modifier = Modifier,
) {
    val lineColor = MaterialTheme.colorScheme.onSurface
    val markerColor = MaterialTheme.colorScheme.primary
    val sidePad = 20.dp

    Column(modifier) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(72.dp)
                .semantics {
                    contentDescription = "Janalla 0 = $lowLabel, 100 = $highLabel"
                    progressBarRangeInfo = ProgressBarRangeInfo((value ?: 0).toFloat(), 0f..100f)
                    setProgress { v -> onValueChange(v.roundToInt().coerceIn(0, 100)); true }
                }
                .pointerInput(Unit) {
                    val pad = sidePad.toPx()
                    fun toValue(x: Float) =
                        (((x - pad) / (size.width - 2 * pad)) * 100f).roundToInt().coerceIn(0, 100)
                    detectTapGestures { onValueChange(toValue(it.x)) }
                }
                .pointerInput(Unit) {
                    val pad = sidePad.toPx()
                    fun toValue(x: Float) =
                        (((x - pad) / (size.width - 2 * pad)) * 100f).roundToInt().coerceIn(0, 100)
                    detectDragGestures(
                        onDragStart = { onValueChange(toValue(it.x)) },
                        onDrag = { change, _ -> onValueChange(toValue(change.position.x)) }
                    )
                }
        ) {
            val pad = sidePad.toPx()
            val y = size.height / 2
            val stroke = 3.dp.toPx()
            val tick = 14.dp.toPx()
            drawLine(lineColor, Offset(pad, y), Offset(size.width - pad, y), stroke)
            drawLine(lineColor, Offset(pad, y - tick), Offset(pad, y + tick), stroke)
            drawLine(lineColor, Offset(size.width - pad, y - tick), Offset(size.width - pad, y + tick), stroke)
            if (value != null) {
                val x = pad + (size.width - 2 * pad) * value / 100f
                drawLine(markerColor, Offset(x, y - 22.dp.toPx()), Offset(x, y + 22.dp.toPx()), 4.dp.toPx())
                drawCircle(markerColor, 9.dp.toPx(), Offset(x, y))
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
            Text(
                lowLabel, Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Start
            )
            Spacer(Modifier.width(24.dp))
            Text(
                highLabel, Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.End
            )
        }
    }
}
