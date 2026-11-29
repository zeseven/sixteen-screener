package com.sixteenscreener.domain.model

import java.time.LocalDate

/**
 * Cached per-day quote history of one company shown on the price history screen (ADR-093).
 *
 * @property source source of the quotes: the profile's default source of the company's role
 * @property from first day of the period
 * @property to today in the exchange time zone, the last day of the period
 * @property entries history entries within the period, newest first
 */
data class PriceHistory(
    val source: SourceId,
    val from: LocalDate,
    val to: LocalDate,
    val entries: List<QuoteHistoryEntry>,
)
