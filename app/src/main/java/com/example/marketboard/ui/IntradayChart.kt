package com.example.marketboard.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.example.marketboard.data.MarketHours
import com.example.marketboard.data.PricePoint
import java.time.Instant
import java.time.format.DateTimeFormatter
import kotlin.math.max
import kotlin.math.min

private val timeLabel = DateTimeFormatter.ofPattern("h:mm")

/**
 * Line chart of the trading day. The x-axis spans the full regular session (9:30-4:00 ET),
 * so the line grows left to right as the day progresses. Dashed line = previous close.
 */
@Composable
fun IntradayChart(
    points: List<PricePoint>,
    previousClose: Double,
    sessionStart: Long,
    sessionEnd: Long,
    lineColor: Color,
    modifier: Modifier = Modifier,
) {
    val measurer = rememberTextMeasurer()
    val dimens = LocalDimens.current
    val labelStyle = TextStyle(color = Palette.TextSecondary, fontSize = dimens.chartLabel)

    Canvas(modifier) {
        val rightGutter = dimens.chartRightGutter.toPx()
        val bottomGutter = dimens.chartBottomGutter.toPx()
        val topPad = 8.dp.toPx()
        val w = size.width - rightGutter
        val h = size.height - bottomGutter - topPad
        if (w <= 0f || h <= 0f) return@Canvas

        val prices = points.map { it.price }
        var lo = min(prices.minOrNull() ?: previousClose, previousClose)
        var hi = max(prices.maxOrNull() ?: previousClose, previousClose)
        val pad = ((hi - lo) * 0.08).takeIf { it > 0 } ?: (hi * 0.002)
        lo -= pad
        hi += pad

        val end = max(sessionEnd, points.lastOrNull()?.epochSeconds ?: sessionEnd)
        val span = (end - sessionStart).coerceAtLeast(1).toFloat()
        fun x(t: Long) = ((t - sessionStart) / span * w).coerceIn(0f, w)
        fun y(p: Double) = topPad + ((hi - p) / (hi - lo)).toFloat() * h

        // Baseline grid
        drawLine(Palette.Grid, Offset(0f, topPad + h), Offset(w, topPad + h), 1.dp.toPx())

        // Previous close reference
        val pcY = y(previousClose)
        drawLine(
            color = Palette.TextSecondary.copy(alpha = 0.6f),
            start = Offset(0f, pcY),
            end = Offset(w, pcY),
            strokeWidth = 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f)),
        )

        if (points.size >= 2) {
            val line = Path()
            points.forEachIndexed { i, p ->
                if (i == 0) line.moveTo(x(p.epochSeconds), y(p.price))
                else line.lineTo(x(p.epochSeconds), y(p.price))
            }
            val fill = Path().apply {
                addPath(line)
                lineTo(x(points.last().epochSeconds), topPad + h)
                lineTo(x(points.first().epochSeconds), topPad + h)
                close()
            }
            drawPath(
                fill,
                Brush.verticalGradient(
                    listOf(lineColor.copy(alpha = 0.30f), Color.Transparent),
                    startY = topPad,
                    endY = topPad + h,
                ),
            )
            drawPath(
                line,
                lineColor,
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            val last = points.last()
            drawCircle(lineColor, 5.dp.toPx(), Offset(x(last.epochSeconds), y(last.price)))
        }

        // Y labels: high, previous close, low
        val labelX = w + 8.dp.toPx()
        listOf(hi - pad, previousClose, lo + pad).forEach { v ->
            val layout = measurer.measure(formatAxis(v), labelStyle)
            val ty = (y(v) - layout.size.height / 2f).coerceIn(0f, topPad + h - layout.size.height)
            drawText(layout, topLeft = Offset(labelX, ty))
        }

        // X labels: open, midday, close
        val labelTimes = listOf(sessionStart, sessionStart + (sessionEnd - sessionStart) / 2, sessionEnd)
        labelTimes.forEachIndexed { i, t ->
            val text = Instant.ofEpochSecond(t).atZone(MarketHours.NY).format(timeLabel)
            val layout = measurer.measure(text, labelStyle)
            val lx = when (i) {
                0 -> 0f
                labelTimes.lastIndex -> w - layout.size.width
                else -> x(t) - layout.size.width / 2f
            }
            drawText(layout, topLeft = Offset(lx, topPad + h + 4.dp.toPx()))
        }
    }
}
