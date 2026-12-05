package io.github.circuitvortex.nestwarden.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/**
 * A compact line chart for real measurement series. Values outside [minY]..[maxY] are clamped so one bad
 * sensor reading cannot flatten the rest of the graph.
 */
@Composable
fun Sparkline(
    values: List<Float>,
    modifier: Modifier = Modifier,
    lineColor: Color,
    fillColor: Color = lineColor,
    minY: Float = 0f,
    maxY: Float = 100f,
) {
    Canvas(modifier) {
        if (values.size < 2) return@Canvas
        val range = (maxY - minY).takeIf { it > 0.0001f } ?: 1f
        val stepX = size.width / (values.size - 1)
        val points = values.mapIndexed { i, raw ->
            val y = ((raw - minY) / range).coerceIn(0f, 1f)
            Offset(i * stepX, size.height - y * size.height)
        }
        val line = Path().apply {
            moveTo(points.first().x, points.first().y)
            points.drop(1).forEach { lineTo(it.x, it.y) }
        }
        val fill = Path().apply {
            addPath(line)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        drawPath(fill, Brush.verticalGradient(listOf(fillColor.copy(alpha = 0.30f), Color.Transparent)))
        drawPath(line, lineColor, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
