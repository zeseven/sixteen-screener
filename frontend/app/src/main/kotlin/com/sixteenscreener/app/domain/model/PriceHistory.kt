package com.sixteenscreener.app.domain.model

import java.time.LocalDate

/**
 * Latest cached price of one market day.
 */
data class PriceHistoryEntry(
    /** Market day in the exchange's time zone. */
    val date: LocalDate,
    /** Latest cached price of that market day. */
    val price: Double,
    /** ISO 4217 currency code. */
    val currency: String,
)

/**
 * Cached per-day quote history of the profile's default source of the company's role (ADR-093).
 */
data class PriceHistory(
    /** Source of the cached prices. */
    val source: SourceId,
    /** First day of the period; the start of the graph's horizontal axis. */
    val from: LocalDate,
    /** Today in the exchange's time zone; the end of the graph's horizontal axis. */
    val to: LocalDate,
    /** One entry per cached market day within the period, newest first; empty when nothing is cached. */
    val entries: List<PriceHistoryEntry>,
)
