package com.example.daf.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.example.daf.ui.theme.KnobTrack
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Ein Drehrad im Stil eines analogen Audio-Reglers.
 * Der nutzbare Winkelbereich geht von -135 Grad (Minimum) bis +135 Grad (Maximum),
 * also 270 Grad Drehweg - wie bei einem klassischen Poti.
 */
@Composable
fun RotaryKnob(
    value: Int,
    range: IntRange,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    size: androidx.compose.ui.unit.Dp = 160.dp
) {
    val sweep = 270f
    val startAngle = -225f // Grad, 0 Uhr = -90; Start unten links

    val activeColor = MaterialTheme.colorScheme.primary
    val fraction = ((value - range.first).toFloat() / (range.last - range.first).toFloat()).coerceIn(0f, 1f)

    Canvas(
        modifier = modifier
            .size(size)
            .pointerInput(range) {
                detectDragGestures { change, _ ->
                    change.consume()
                    val center = Offset(this.size.width / 2f, this.size.height / 2f)
                    val pos = change.position
                    val dx = pos.x - center.x
                    val dy = pos.y - center.y
                    // Winkel relativ zur 12-Uhr-Position (oben = 0 Grad), im Uhrzeigersinn positiv
                    var angleDeg = Math.toDegrees(atan2(dx, -dy).toDouble()).toFloat()
                    // in den nutzbaren Bereich -135..135 falten
                    if (angleDeg < -180f) angleDeg += 360f
                    val clamped = angleDeg.coerceIn(-135f, 135f)
                    val f = (clamped + 135f) / 270f
                    val newValue = (range.first + f * (range.last - range.first)).roundToInt()
                        .coerceIn(range.first, range.last)
                    if (newValue != value) onValueChange(newValue)
                }
            }
    ) {
        val strokeWidth = 14.dp.toPx()
        val radius = (this.size.minDimension - strokeWidth) / 2f
        val center = Offset(this.size.width / 2f, this.size.height / 2f)

        // Hintergrund-Bogen (voller Drehweg)
        drawArc(
            color = KnobTrack,
            startAngle = startAngle,
            sweepAngle = sweep,
            useCenter = false,
            topLeft = Offset(center.x - radius, center.y - radius),
            size = androidx.compose.ui.geometry.Size(radius * 2, radius * 2),
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
        )

        // Aktiver Bogen bis zum aktuellen Wert
        drawArc(
            brush = Brush.sweepGradient(
                0f to activeColor.copy(alpha = 0.4f),
                1f to activeColor
            ),
            startAngle = startAngle,
            sweepAngle = sweep * fraction,
            useCenter = false,
            topLeft = Offset(center.x - radius, center.y - radius),
            size = androidx.compose.ui.geometry.Size(radius * 2, radius * 2),
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
        )

        // Zeiger
        val pointerAngleRad = Math.toRadians((startAngle + sweep * fraction).toDouble())
        val innerR = radius - strokeWidth
        val pointerLen = innerR * 0.75f
        val px = center.x + pointerLen * cos(pointerAngleRad).toFloat()
        val py = center.y + pointerLen * sin(pointerAngleRad).toFloat()
        drawLine(
            color = activeColor,
            start = center,
            end = Offset(px, py),
            strokeWidth = 6.dp.toPx(),
            cap = StrokeCap.Round
        )

        // Nabe in der Mitte
        drawCircle(
            color = KnobTrack,
            radius = innerR * 0.45f,
            center = center
        )
    }
}
