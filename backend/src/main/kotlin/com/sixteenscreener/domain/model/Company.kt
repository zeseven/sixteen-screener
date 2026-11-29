package com.sixteenscreener.domain.model

import java.time.Instant

/**
 * How a company is identified and displayed: resolved by the backend from the symbol and the exchange directory.
 *
 * @property symbol canonical symbol
 * @property exchange short exchange name shown under the ticker
 * @property name company name
 * @property market market of the exchange; null outside the US and EU markets (ADR-035)
 * @property type security type as provided by the source, e.g. `Common Stock`; null when unknown
 */
data class CompanyIdentity(
    val symbol: Symbol,
    val exchange: String,
    val name: String,
    val market: Market?,
    val type: String?,
) {
    /** Ticker without the exchange suffix. */
    val ticker: String get() = symbol.ticker

    /** True when the security is a stock, see [SecurityType.isStock]. */
    val stock: Boolean get() = SecurityType.isStock(type)
}

/**
 * Watchlist row without market data (ADR-057, ADR-062).
 *
 * @property identity symbol, exchange and market resolved from the exchange directory or the static exchange table, and
 * the name stored with the watchlist entry
 * @property sector sector stored with the watchlist entry; null when unknown
 * @property tags profile tags stored with the watchlist entry
 */
data class WatchlistItem(
    val identity: CompanyIdentity,
    val sector: String?,
    val tags: List<Tag>,
)

/**
 * Quote and ratios of one watchlist company from one source (ADR-058, ADR-075).
 *
 * @property quote latest quote with its status
 * @property ratios ratios with their status
 * @property aggregated quote and ratios aggregated with the cached data of secondary sources (ADR-091), the source of
 * the indicators
 */
data class WatchlistSourceData(
    val quote: SourceData<QuoteRecord>,
    val ratios: SourceData<Ratios>,
    val aggregated: AggregatedPriceAndRatios,
)

/**
 * Market data of one watchlist row (ADR-058, ADR-075).
 *
 * @property symbol canonical symbol
 * @property quote latest quote with its status; its status is the status of the row
 * @property ratios ratios of the default source with their status
 * @property indicators indicators in display order (ADR-073), calculated from aggregated data (ADR-091)
 */
data class WatchlistMarketData(
    val symbol: Symbol,
    val quote: SourceData<QuoteRecord>,
    val ratios: SourceData<Ratios>,
    val indicators: List<Indicator>,
)

/**
 * Price and ratios of a company from one source (detailed screen, "Price and ratio" tab).
 *
 * The combined [status] and [fetchedAt] are derived from both parts:
 * - parts with `NOT_SUPPORTED` or `NO_DATA` are ignored, unless no other part is left: then `NO_DATA` when any part has
 *   no data, otherwise `NOT_SUPPORTED`;
 * - otherwise the worst status of the remaining parts wins, in the order `SOURCE_ERROR`, `LIMIT_REACHED`,
 *   `NOT_REQUESTED`, `CACHED`, `FRESH`;
 * - [fetchedAt] is the oldest fetch time of the returned data, null when no data is returned.
 *
 * @property quote latest quote
 * @property ratios price and financial ratios
 * @property indicators indicators of the profile's settings in display order (ADR-073)
 * @property aggregated quote and ratios aggregated with the cached data of secondary sources for aggregated data
 * (ADR-091), shown instead of [quote] and [ratios]; null for data of one source. [quote] and [ratios] are then those of
 * the primary source and make the status.
 */
data class PriceAndRatios(
    val quote: SourceData<QuoteRecord>,
    val ratios: SourceData<Ratios>,
    val indicators: List<Indicator> = emptyList(),
    val aggregated: AggregatedPriceAndRatios? = null,
) {
    /** Source of both parts. */
    val source: SourceId get() = quote.source

    /** Combined status of both parts. */
    val status: DataStatus get() = combinedStatus(listOf(quote.status, ratios.status))

    /** Oldest fetch time of the returned data. */
    val fetchedAt: Instant? get() = listOfNotNull(quote.fetchedAt, ratios.fetchedAt).minOrNull()

    private companion object {
        private val IGNORED = setOf(DataStatus.NOT_SUPPORTED, DataStatus.NO_DATA)
        private val SEVERITY = listOf(
            DataStatus.SOURCE_ERROR,
            DataStatus.LIMIT_REACHED,
            DataStatus.NOT_REQUESTED,
            DataStatus.CACHED,
            DataStatus.FRESH,
        )

        fun combinedStatus(statuses: List<DataStatus>): DataStatus {
            val relevant = statuses.filterNot { it in IGNORED }
            return when {
                relevant.isNotEmpty() -> relevant.minBy(SEVERITY::indexOf)
                DataStatus.NO_DATA in statuses -> DataStatus.NO_DATA
                else -> DataStatus.NOT_SUPPORTED
            }
        }
    }
}

/**
 * Company profile of a company from one source (detailed screen, "Company profile" tab).
 *
 * @property identity symbol, exchange, name, market and security type resolved by the backend
 * @property profile profile data from the source with its status
 * @property homeExchange true when the company is a stock and its exchange is a main venue in the company's country: the
 * first country of the requested source's profile, the default source's profile and the cached profiles of the
 * secondary sources (ADR-092); false without a known country or on an exchange missing from the static exchange table
 * @property tags profile tags of the company stored with the watchlist entry; empty outside the watchlist (ADR-061)
 * @property fieldSources for aggregated data, the secondary source of each profile field taken from a secondary source
 * (ADR-091); [profile] then carries the status of the primary source with the aggregated profile. Empty for data of one
 * source.
 */
data class CompanyProfileData(
    val identity: CompanyIdentity,
    val profile: SourceData<CompanyProfile>,
    val homeExchange: Boolean,
    val tags: List<Tag>,
    val fieldSources: Map<CompanyProfileField, SourceId> = emptyMap(),
)
