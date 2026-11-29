package com.sixteenscreener.app.ui.pricehistory

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.sixteenscreener.app.R
import com.sixteenscreener.app.domain.NumberFormats
import com.sixteenscreener.app.domain.model.PriceHistory
import com.sixteenscreener.app.domain.model.PriceHistoryEntry
import com.sixteenscreener.app.ui.component.SecondaryText
import java.time.LocalDate

object PriceHistoryGraphTags {
    const val GRAPH = "price_history_graph"
    const val MAX_PRICE = "price_history_graph_max_price"
    const val FROM = "price_history_graph_from"
    const val TO = "price_history_graph_to"
}

private val GraphHeight = 200.dp
private val PlotInset = 8.dp
private val LineWidth = 2.dp
private val AxisWidth = 1.dp
private val PointRadius = 3.dp
private val SelectedPointRadius = 6.dp

/**
 * Line graph of [history] drawn on a canvas: the horizontal axis spans the whole period with each entry at its market date, the
 * vertical axis goes from 0 to the highest price. One entry is drawn as a single point; without entries only the axes are drawn.
 * A tap selects the entry of the nearest date; the entry of [selectedDate] is drawn as a marked point.
 */
@Composable
fun PriceHistoryGraph(
    history: PriceHistory,
    selectedDate: LocalDate?,
    onEntrySelected: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val axisMax = remember(history) { PriceHistoryGeometry.axisMaxOf(history.entries) }
    val chronological = remember(history) { history.entries.sortedBy { it.date } }
    val currency = history.entries.firstOrNull()?.currency
    val insetPx = with(LocalDensity.current) { PlotInset.toPx() }
    val currentOnEntrySelected by rememberUpdatedState(onEntrySelected)
    val colors = GraphColors(
        axis = MaterialTheme.colorScheme.outline,
        line = MaterialTheme.colorScheme.primary,
        selected = MaterialTheme.colorScheme.tertiary,
    )
    val description = if (history.entries.isEmpty()) {
        stringResource(R.string.price_history_graph_empty_description, history.from.toString(), history.to.toString())
    } else {
        stringResource(
            R.string.price_history_graph_description,
            history.from.toString(),
            history.to.toString(),
            NumberFormats.priceDescription(axisMax, currency),
        )
    }
    Column(modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        SecondaryText(
            text = if (history.entries.isEmpty()) "" else NumberFormats.price(axisMax, currency),
            modifier = Modifier.testTag(PriceHistoryGraphTags.MAX_PRICE),
        )
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(GraphHeight)
                .pointerInput(history, axisMax, insetPx) {
                    detectTapGestures { offset ->
                        val geometry = geometryOf(Size(size.width.toFloat(), size.height.toFloat()), insetPx, history, axisMax)
                        geometry.nearestEntry(history.entries, offset.x)?.let { currentOnEntrySelected(it.date) }
                    }
                }
                .semantics { contentDescription = description }
                .testTag(PriceHistoryGraphTags.GRAPH),
        ) {
            val geometry = geometryOf(size, insetPx, history, axisMax)
            drawAxes(geometry, colors.axis)
            drawPrices(geometry, chronological, colors.line)
            chronological.firstOrNull { it.date == selectedDate }?.let { drawSelection(geometry, it, colors.selected) }
        }
        Row(modifier = Modifier.fillMaxWidth()) {
            SecondaryText(text = history.from.toString(), modifier = Modifier.testTag(PriceHistoryGraphTags.FROM))
            Spacer(modifier = Modifier.weight(1f))
            SecondaryText(text = history.to.toString(), modifier = Modifier.testTag(PriceHistoryGraphTags.TO))
        }
    }
}

private data class GraphColors(val axis: Color, val line: Color, val selected: Color)

private fun geometryOf(size: Size, insetPx: Float, history: PriceHistory, axisMax: Double) = PriceHistoryGeometry(
    left = insetPx,
    top = insetPx,
    width = (size.width - 2 * insetPx).coerceAtLeast(0f),
    height = (size.height - 2 * insetPx).coerceAtLeast(0f),
    from = history.from,
    to = history.to,
    maxPrice = axisMax,
)

private fun PriceHistoryGeometry.pointOf(entry: PriceHistoryEntry) = Offset(xOf(entry.date), yOf(entry.price))

private fun DrawScope.drawAxes(geometry: PriceHistoryGeometry, color: Color) {
    val strokeWidth = AxisWidth.toPx()
    drawLine(color, Offset(geometry.left, geometry.top), Offset(geometry.left, geometry.bottom), strokeWidth)
    drawLine(color, Offset(geometry.left, geometry.bottom), Offset(geometry.right, geometry.bottom), strokeWidth)
}

private fun DrawScope.drawPrices(geometry: PriceHistoryGeometry, chronological: List<PriceHistoryEntry>, color: Color) {
    val points = chronological.map(geometry::pointOf)
    if (points.size > 1) {
        val path = Path().apply {
            moveTo(points.first().x, points.first().y)
            points.drop(1).forEach { lineTo(it.x, it.y) }
        }
        drawPath(path, color, style = Stroke(width = LineWidth.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    points.forEach { drawCircle(color, radius = PointRadius.toPx(), center = it) }
}

private fun DrawScope.drawSelection(geometry: PriceHistoryGeometry, entry: PriceHistoryEntry, color: Color) {
    val point = geometry.pointOf(entry)
    drawLine(color.copy(alpha = 0.4f), Offset(point.x, geometry.top), Offset(point.x, geometry.bottom), AxisWidth.toPx())
    drawCircle(color, radius = SelectedPointRadius.toPx(), center = point)
}
