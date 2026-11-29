package com.sixteenscreener.port.inbound

import com.sixteenscreener.domain.model.PriceHistory
import com.sixteenscreener.domain.model.ProfileId
import com.sixteenscreener.domain.model.Symbol

/**
 * Price history screen (ADR-093): the cached per-day quote history of a company. No source is ever called.
 */
interface PriceHistoryUseCase {
    /**
     * Quote history of [symbol] from the profile's default source of the company's role (`US` for US exchanges,
     * `INTERNATIONAL` otherwise) for the period of the quote TTL: from that many days before today to today, in the
     * exchange time zone. Entries outside the period are dropped; the rest are returned newest first.
     *
     * Throws [com.sixteenscreener.domain.model.ResourceNotFoundException] for an unknown profile or an unknown symbol
     * (neither in the exchange directory nor on a not covered exchange of the static exchange table).
     */
    suspend fun priceHistory(profileId: ProfileId, symbol: Symbol): PriceHistory
}
