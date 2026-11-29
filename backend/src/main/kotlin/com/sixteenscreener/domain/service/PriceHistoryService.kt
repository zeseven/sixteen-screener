package com.sixteenscreener.domain.service

import com.sixteenscreener.domain.model.DataType
import com.sixteenscreener.domain.model.PriceHistory
import com.sixteenscreener.domain.model.ProfileId
import com.sixteenscreener.domain.model.ResourceNotFoundException
import com.sixteenscreener.domain.model.SourceRole
import com.sixteenscreener.domain.model.Symbol
import com.sixteenscreener.port.inbound.PriceHistoryUseCase
import com.sixteenscreener.port.outbound.Clock
import com.sixteenscreener.port.outbound.CompanyCache
import com.sixteenscreener.port.outbound.ProfileRepository
import com.sixteenscreener.port.outbound.SymbolDirectory
import java.time.LocalDate

class PriceHistoryService(
    private val catalog: SourceCatalog,
    private val profiles: ProfileRepository,
    private val symbolDirectory: SymbolDirectory,
    private val cache: CompanyCache,
    private val marketResolver: MarketResolver,
    private val clock: Clock,
) : PriceHistoryUseCase {

    override suspend fun priceHistory(profileId: ProfileId, symbol: Symbol): PriceHistory {
        profiles.existing(profileId)
        val listing = marketResolver.listingOf(symbol, symbolDirectory.lookup(symbol))
            ?: throw ResourceNotFoundException("Unknown symbol '$symbol'")
        val source = catalog.defaultSourceOf(SourceRole.of(symbol))
        val to = LocalDate.ofInstant(clock.now(), marketResolver.timeZoneOf(listing))
        val from = to.minusDays(PERIOD_DAYS)
        val entries = cache.quoteHistory(source, symbol)
            .filter { it.marketDate in from..to }
            .sortedByDescending { it.marketDate }
        return PriceHistory(source, from, to, entries)
    }

    private companion object {
        val PERIOD_DAYS: Long = FreshnessPolicy.cacheTtlOf(DataType.QUOTE).toDays()
    }
}
