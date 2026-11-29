package com.sixteenscreener.app.ui.pricehistory

import com.sixteenscreener.app.domain.model.PriceHistoryEntry
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/**
 * Layout of the price history graph in pixels: the plot of [width] by [height] starts at ([left], [top]); the horizontal axis spans
 * the days from [from] to [to], the vertical axis the prices from 0 at the bottom to [maxPrice] at the top. Dates and prices outside
 * the axes are drawn at their ends.
 */
data class PriceHistoryGeometry(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
    val from: LocalDate,
    val to: LocalDate,
    val maxPrice: Double,
) {
    private val periodDays: Long = ChronoUnit.DAYS.between(from, to)

    val right: Float get() = left + width

    val bottom: Float get() = top + height

    /** X of [date], clamped to the period; the middle of the plot for a period without days. */
    fun xOf(date: LocalDate): Float {
        if (periodDays <= 0) return left + width / 2
        val fraction = (ChronoUnit.DAYS.between(from, date).toDouble() / periodDays).coerceIn(0.0, 1.0)
        return left + (fraction * width).toFloat()
    }

    /** Y of [price], clamped to the axis; the bottom when [maxPrice] is not positive. */
    fun yOf(price: Double): Float {
        val fraction = if (maxPrice > 0.0) (price / maxPrice).coerceIn(0.0, 1.0) else 0.0
        return bottom - (fraction * height).toFloat()
    }

    /**
     * Entry whose date is drawn nearest to [x], also for a tap outside the plot; `null` without entries. Of entries equally near,
     * the first in [entries] wins.
     */
    fun nearestEntry(entries: List<PriceHistoryEntry>, x: Float): PriceHistoryEntry? = entries.minByOrNull { abs(xOf(it.date) - x) }

    companion object {
        /** Top of the vertical axis: the highest price of [entries], 0 without entries or positive prices. */
        fun axisMaxOf(entries: List<PriceHistoryEntry>): Double = entries.maxOfOrNull { it.price }?.coerceAtLeast(0.0) ?: 0.0
    }
}
