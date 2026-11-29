package com.sixteenscreener.app.ui.pricehistory

import com.sixteenscreener.app.domain.model.PriceHistoryEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class PriceHistoryGeometryTest {

    private val from = LocalDate.of(2026, 10, 30)
    private val to = LocalDate.of(2026, 11, 29)

    private fun geometry(maxPrice: Double = 100.0, from: LocalDate = this.from, to: LocalDate = this.to) =
        PriceHistoryGeometry(left = 10f, top = 5f, width = 300f, height = 200f, from = from, to = to, maxPrice = maxPrice)

    private fun entry(day: LocalDate, price: Double = 50.0) = PriceHistoryEntry(day, price, "USD")

    @Test
    fun `period ends are drawn at the plot edges`() {
        val geometry = geometry()

        assertEquals(10f, geometry.xOf(from), DELTA)
        assertEquals(310f, geometry.xOf(to), DELTA)
        assertEquals(310f, geometry.right, DELTA)
        assertEquals(205f, geometry.bottom, DELTA)
    }

    @Test
    fun `a date is placed by its day within the period`() {
        assertEquals(10f + 300f * 10 / 30, geometry().xOf(from.plusDays(10)), DELTA)
    }

    @Test
    fun `dates outside the period are drawn at its ends`() {
        val geometry = geometry()

        assertEquals(10f, geometry.xOf(from.minusDays(3)), DELTA)
        assertEquals(310f, geometry.xOf(to.plusDays(1)), DELTA)
    }

    @Test
    fun `a period without days places every date in the middle`() {
        assertEquals(160f, geometry(from = to).xOf(to), DELTA)
        assertEquals(160f, geometry(from = to.plusDays(1)).xOf(to), DELTA)
    }

    @Test
    fun `prices go from 0 at the bottom to the maximum at the top`() {
        val geometry = geometry(maxPrice = 200.0)

        assertEquals(205f, geometry.yOf(0.0), DELTA)
        assertEquals(105f, geometry.yOf(100.0), DELTA)
        assertEquals(5f, geometry.yOf(200.0), DELTA)
    }

    @Test
    fun `prices outside the axis are drawn at its ends`() {
        val geometry = geometry(maxPrice = 200.0)

        assertEquals(5f, geometry.yOf(250.0), DELTA)
        assertEquals(205f, geometry.yOf(-1.0), DELTA)
    }

    @Test
    fun `without a positive maximum every price is drawn at the bottom`() {
        assertEquals(205f, geometry(maxPrice = 0.0).yOf(0.0), DELTA)
        assertEquals(205f, geometry(maxPrice = 0.0).yOf(12.0), DELTA)
    }

    @Test
    fun `no entry is nearest without entries`() {
        assertNull(geometry().nearestEntry(emptyList(), 100f))
    }

    @Test
    fun `a single entry is nearest wherever the tap is`() {
        val only = entry(from.plusDays(15))

        assertEquals(only, geometry().nearestEntry(listOf(only), 0f))
        assertEquals(only, geometry().nearestEntry(listOf(only), 1000f))
    }

    @Test
    fun `the entry with the nearest date is picked`() {
        val newest = entry(from.plusDays(20))
        val middle = entry(from.plusDays(10))
        val oldest = entry(from.plusDays(2))
        val entries = listOf(newest, middle, oldest)
        val geometry = geometry()

        assertEquals(middle, geometry.nearestEntry(entries, geometry.xOf(from.plusDays(13))))
        assertEquals(newest, geometry.nearestEntry(entries, geometry.xOf(from.plusDays(16))))
        assertEquals(oldest, geometry.nearestEntry(entries, geometry.xOf(from.plusDays(5))))
    }

    @Test
    fun `a tap outside the plot picks the entry at that end`() {
        val newest = entry(from.plusDays(20))
        val oldest = entry(from.plusDays(2))
        val entries = listOf(newest, oldest)

        assertEquals(oldest, geometry().nearestEntry(entries, -50f))
        assertEquals(newest, geometry().nearestEntry(entries, 500f))
    }

    @Test
    fun `of two equally near entries the first one wins`() {
        val newer = entry(from.plusDays(12))
        val older = entry(from.plusDays(8))
        val geometry = geometry()

        assertEquals(newer, geometry.nearestEntry(listOf(newer, older), geometry.xOf(from.plusDays(10))))
    }

    @Test
    fun `axis maximum is the highest price`() {
        val entries = listOf(entry(from, 12.5), entry(from.plusDays(1), 30.25), entry(from.plusDays(2), 7.0))

        assertEquals(30.25, PriceHistoryGeometry.axisMaxOf(entries), 0.0)
    }

    @Test
    fun `axis maximum of equal prices is that price, drawn at the top`() {
        val entries = listOf(entry(from, 42.0), entry(from.plusDays(1), 42.0))
        val max = PriceHistoryGeometry.axisMaxOf(entries)

        assertEquals(42.0, max, 0.0)
        assertEquals(5f, geometry(maxPrice = max).yOf(42.0), DELTA)
    }

    @Test
    fun `axis maximum is 0 without entries and with zero prices`() {
        assertEquals(0.0, PriceHistoryGeometry.axisMaxOf(emptyList()), 0.0)
        assertEquals(0.0, PriceHistoryGeometry.axisMaxOf(listOf(entry(from, 0.0), entry(to, 0.0))), 0.0)
    }

    @Test
    fun `axis maximum is never negative`() {
        assertEquals(0.0, PriceHistoryGeometry.axisMaxOf(listOf(entry(from, -3.0))), 0.0)
    }

    private companion object {
        const val DELTA = 0.001f
    }
}
