package com.sixteenscreener.domain.service

import com.sixteenscreener.domain.model.BalanceSheet
import com.sixteenscreener.domain.model.CacheEntries
import com.sixteenscreener.domain.model.CacheEntry
import com.sixteenscreener.domain.model.CacheKey
import com.sixteenscreener.domain.model.Capability
import com.sixteenscreener.domain.model.CompanyProfile
import com.sixteenscreener.domain.model.CompanyProfileData
import com.sixteenscreener.domain.model.DataStatus
import com.sixteenscreener.domain.model.DataType
import com.sixteenscreener.domain.model.Dividends
import com.sixteenscreener.domain.model.DividendsData
import com.sixteenscreener.domain.model.InvalidInputException
import com.sixteenscreener.domain.model.ListedSymbol
import com.sixteenscreener.domain.model.PriceAndRatios
import com.sixteenscreener.domain.model.PriceAndRatiosPart
import com.sixteenscreener.domain.model.Profile
import com.sixteenscreener.domain.model.ProfileId
import com.sixteenscreener.domain.model.Quote
import com.sixteenscreener.domain.model.QuoteRecord
import com.sixteenscreener.domain.model.Ratios
import com.sixteenscreener.domain.model.RequestTrigger
import com.sixteenscreener.domain.model.ResourceNotFoundException
import com.sixteenscreener.domain.model.SourceData
import com.sixteenscreener.domain.model.SourceId
import com.sixteenscreener.domain.model.SourceResult
import com.sixteenscreener.domain.model.SourceRole
import com.sixteenscreener.domain.model.Symbol
import com.sixteenscreener.domain.model.SymbolLookup
import com.sixteenscreener.domain.model.WatchlistSourceData
import com.sixteenscreener.port.inbound.CompanyDataUseCase
import com.sixteenscreener.port.outbound.BalanceSheetSource
import com.sixteenscreener.port.outbound.Clock
import com.sixteenscreener.port.outbound.CompanyCache
import com.sixteenscreener.port.outbound.MarketDataSource
import com.sixteenscreener.port.outbound.ProfileRepository
import com.sixteenscreener.port.outbound.SourceWarmUp
import com.sixteenscreener.port.outbound.SymbolDirectory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.slf4j.LoggerFactory
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.concurrent.atomic.AtomicBoolean

class CompanyDataService(
    private val catalog: SourceCatalog,
    private val marketDataSources: Map<SourceId, MarketDataSource>,
    private val balanceSheetSources: Map<SourceId, BalanceSheetSource>,
    private val profiles: ProfileRepository,
    private val symbolDirectory: SymbolDirectory,
    private val cache: CompanyCache,
    private val rateLimiter: RateLimiter,
    private val guard: SourceCallGuard,
    private val outcomes: SourceCallOutcomes,
    private val pauses: SourcePauses,
    private val freshness: FreshnessPolicy,
    private val marketResolver: MarketResolver,
    private val identities: CompanyIdentityResolver,
    private val watchlistCompanies: WatchlistCompanySync,
    private val indicatorSettings: IndicatorSettingsService,
    private val clock: Clock,
    private val maxConcurrentCalls: Int = DEFAULT_MAX_CONCURRENT_CALLS,
    private val warmUps: Map<SourceId, SourceWarmUp> = emptyMap(),
) : CompanyDataUseCase {

    override suspend fun priceAndRatios(
        profileId: ProfileId,
        symbol: Symbol,
        source: SourceId?,
        trigger: RequestTrigger,
    ): PriceAndRatios {
        if (source == SourceCatalog.AGGREGATED) return aggregatedPriceAndRatios(profileId, symbol, trigger)
        val target = target(profileId, symbol, source)
        val keys = MarketDataKeys(target.source, symbol)
        val loaded = loadPriceAndRatios(keys, target.listing, trigger, cache.getAll(listOf(keys.quote, keys.ratios)))
        val settings = indicatorSettings.settingsOf(target.profile)
        return loaded.copy(
            indicators = IndicatorEvaluator.indicators(settings, loaded.ratios.data, loaded.quote.data?.quote?.price),
        )
    }

    private suspend fun aggregatedPriceAndRatios(profileId: ProfileId, symbol: Symbol, trigger: RequestTrigger): PriceAndRatios {
        val target = target(profileId, symbol, requested = null)
        val sources = aggregationSources(symbol, target.source, PRICE_AND_RATIOS, trigger)
        val primaryKeys = MarketDataKeys(target.source, symbol)
        val secondaryKeys = sources.secondaries.map { MarketDataKeys(it, symbol) }
        val cached = cache.getAll(
            (listOf(primaryKeys.quote, primaryKeys.ratios) + primaryKeys.cacheKeys + secondaryKeys.flatMap { it.cacheKeys }).distinct(),
        )
        val primary = loadPriceAndRatios(primaryKeys, target.listing, trigger, cached)
        val refreshed = sources.refreshed?.let { MarketDataKeys(it, symbol) }
            ?.let { it.source to loadPriceAndRatios(it, target.listing, RequestTrigger.MANUAL, cached) }
        val parts = listOf(primaryKeys.part(cached, primary.quote, primary.ratios.data)) +
            secondaryKeys.map { keys ->
                refreshed?.takeIf { it.first == keys.source }?.second
                    ?.let { keys.part(cached, it.quote, it.ratios.data) }
                    ?: keys.part(cached)
            }
        val aggregated = DataAggregator.priceAndRatios(parts)
        val settings = indicatorSettings.settingsOf(target.profile)
        return primary.copy(indicators = IndicatorEvaluator.indicatorsOf(settings, aggregated.indicatorValues), aggregated = aggregated)
    }

    private suspend fun loadPriceAndRatios(
        keys: MarketDataKeys,
        listing: ListedSymbol,
        trigger: RequestTrigger,
        cached: CacheEntries,
    ): PriceAndRatios {
        val loaded = loadDetailed(
            keys.source,
            trigger,
            listOf(
                detailedPlan(keys.quote, cached[keys.quote], trigger) { quoteFetch(keys.quote, it, listing) },
                detailedPlan(keys.ratios, cached[keys.ratios], trigger) { ratiosFetch(keys.ratios, it) },
            ),
        )
        return PriceAndRatios(loaded[keys.quote], loaded[keys.ratios])
    }

    override suspend fun dividends(
        profileId: ProfileId,
        symbol: Symbol,
        source: SourceId?,
        trigger: RequestTrigger,
    ): DividendsData {
        rejectAggregated(source, "dividends")
        val target = target(profileId, symbol, source)
        val key = CacheKey(target.source, symbol, DataType.DIVIDENDS)
        val quoteKey = CacheKey(target.source, symbol, DataType.QUOTE)
        val cached = if (supports(key)) cache.getAll(listOf(key, quoteKey)) else CacheEntries(emptyMap())
        val plan = detailedPlan(key, cached[key], trigger) { dividendsFetch(key, it) }
        val dividends = loadDetailed(key.source, trigger, listOf(plan))[key]
        val quote = cached[quoteKey]?.data?.quote
        val asOf = LocalDate.ofInstant(clock.now(), ZoneOffset.UTC)
        return DividendsData(dividends, quote?.let { dividends.data?.trailingYield(it, asOf) })
    }

    override suspend fun balanceSheet(
        profileId: ProfileId,
        symbol: Symbol,
        source: SourceId?,
        trigger: RequestTrigger,
    ): SourceData<BalanceSheet> {
        rejectAggregated(source, "balance sheets")
        val target = target(profileId, symbol, source)
        val key = CacheKey(target.source, symbol, DataType.BALANCE_SHEET)
        val cached = if (supports(key)) cache.get(key) else null
        return loadDetailed(key.source, trigger, listOf(detailedPlan(key, cached, trigger) { balanceSheetFetch(key, it) }))[key]
    }

    override suspend fun companyProfile(
        profileId: ProfileId,
        symbol: Symbol,
        source: SourceId?,
        trigger: RequestTrigger,
    ): CompanyProfileData {
        if (source == SourceCatalog.AGGREGATED) return aggregatedCompanyProfile(profileId, symbol, trigger)
        val target = target(profileId, symbol, source)
        val key = profileKey(target.source, symbol)
        val countryKeys = countrySources(symbol).filter { it != target.source }.map { profileKey(it, symbol) }
        val cached = readSupported(listOf(key) + countryKeys)
        val profile = loadCompanyProfile(target, key, cached[key], trigger)
        return companyProfileData(target, profile, countryKeys.map { cached[it]?.data })
    }

    private suspend fun aggregatedCompanyProfile(profileId: ProfileId, symbol: Symbol, trigger: RequestTrigger): CompanyProfileData {
        val target = target(profileId, symbol, requested = null)
        val sources = aggregationSources(symbol, target.source, setOf(Capability.COMPANY_PROFILE), trigger)
        val keyOf = { source: SourceId -> profileKey(source, symbol) }
        val primaryKey = keyOf(target.source)
        val cached = readSupported(listOf(primaryKey) + sources.secondaries.map(keyOf))
        val primary = loadCompanyProfile(target, primaryKey, cached[primaryKey], trigger)
        val refreshed = sources.refreshed?.let(keyOf)?.let { loadCompanyProfile(target, it, cached[it], RequestTrigger.MANUAL) }
        val secondaries = sources.secondaries.mapNotNull { secondary ->
            val profile = if (secondary == refreshed?.source) refreshed.data else cached[keyOf(secondary)]?.data
            profile?.let { secondary to it }
        }
        val aggregated = DataAggregator.companyProfile(primary.data, secondaries)
        return companyProfileData(target, primary, secondaries.map { it.second }).copy(
            profile = primary.copy(data = aggregated.profile),
            fieldSources = aggregated.fieldSources,
        )
    }

    private suspend fun loadCompanyProfile(
        target: Target,
        key: CacheKey<CompanyProfile>,
        cached: CacheEntry<CompanyProfile>?,
        trigger: RequestTrigger,
    ): SourceData<CompanyProfile> {
        val plan = detailedPlan(key, cached, trigger) { profileFetch(key, it) }
        val profile = loadDetailed(key.source, trigger, listOf(plan))[key]
        val fetched = profile.data?.takeIf { plan is Fetch<*, *> && profile.status == DataStatus.FRESH }
        if (fetched != null) watchlistCompanies.profileFetched(target.profile, key.source, key.symbol, fetched)
        return profile
    }

    private fun profileKey(source: SourceId, symbol: Symbol) = CacheKey(source, symbol, DataType.COMPANY_PROFILE)

    /** Sources whose profile tells the company's country after the requested one (ADR-092), in that order. */
    private fun countrySources(symbol: Symbol): List<SourceId> {
        val role = SourceRole.of(symbol)
        return (listOf(catalog.defaultSourceOf(role)) + catalog.secondarySources(role, setOf(Capability.COMPANY_PROFILE))).distinct()
    }

    private suspend fun readSupported(keys: List<CacheKey<*>>): CacheEntries {
        val supported = keys.filter(::supports).distinct()
        return if (supported.isEmpty()) CacheEntries(emptyMap()) else cache.getAll(supported)
    }

    /**
     * Profile response of [profile] (the requested source's); the home exchange is decided from the first country of
     * [profile] and [otherProfiles] (the other sources' profiles in ADR-092 order).
     */
    private fun companyProfileData(
        target: Target,
        profile: SourceData<CompanyProfile>,
        otherProfiles: List<CompanyProfile?>,
    ): CompanyProfileData {
        val symbol = target.listing.symbol
        val identity = identities.identify(
            symbol = symbol,
            listing = target.lookup.listing,
            fallbackName = target.profile.watchlistEntry(symbol)?.name,
            fallbackType = profile.data?.securityType,
        )
        val exchange = identities.exchangeOf(symbol, target.lookup.listing)
        val country = (listOf(profile.data) + otherProfiles).firstNotNullOfOrNull { it?.country?.takeIf(String::isNotBlank) }
        val homeExchange = identity.stock && exchange?.isHomeOf(country) == true
        return CompanyProfileData(
            identity = profile.data?.name?.let { identity.copy(name = it) } ?: identity,
            profile = profile,
            homeExchange = homeExchange,
            tags = target.profile.watchlistEntry(symbol)?.tags.orEmpty(),
        )
    }

    private fun rejectAggregated(source: SourceId?, data: String) {
        if (source == SourceCatalog.AGGREGATED) throw InvalidInputException("Aggregated data is not available for $data")
    }

    /**
     * Sources of aggregated data needing [capabilities] (ADR-091): the secondary sources, and for a manual request the
     * source refreshed instead of the [primary] one when [primary] is not the first option of the tab. An `AUTO` request
     * warms that source up for a later manual refresh (ADR-088).
     */
    private fun aggregationSources(
        symbol: Symbol,
        primary: SourceId,
        capabilities: Set<Capability>,
        trigger: RequestTrigger,
    ): AggregationSources {
        val role = SourceRole.of(symbol)
        val secondaries = catalog.secondarySources(role, capabilities)
        val firstSecondaryOption = catalog.options(role, capabilities).firstOrNull()?.takeIf { it != primary && it in secondaries }
        if (trigger == RequestTrigger.AUTO) firstSecondaryOption?.let { warmUps[it]?.warmUp() }
        return AggregationSources(secondaries, firstSecondaryOption.takeIf { trigger == RequestTrigger.MANUAL })
    }

    private data class AggregationSources(val secondaries: List<SourceId>, val refreshed: SourceId?)

    /** Cache keys of the quote, ratios and, for [SourceCatalog.DIVIDEND_YIELD_SOURCE], dividends of one source. */
    private inner class MarketDataKeys(val source: SourceId, symbol: Symbol) {
        val quote = CacheKey(source, symbol, DataType.QUOTE)
        val ratios = CacheKey(source, symbol, DataType.RATIOS)
        private val dividends = CacheKey(source, symbol, DataType.DIVIDENDS).takeIf { source == SourceCatalog.DIVIDEND_YIELD_SOURCE }

        /** Keys of the data the source provides for the symbol. */
        val cacheKeys: List<CacheKey<*>> get() = listOfNotNull(quote, ratios, dividends).filter(::supports)

        fun part(
            cached: CacheEntries,
            quoteData: SourceData<QuoteRecord>? = cached[quote]?.let { fromCache(quote, it) },
            ratiosData: Ratios? = cached[ratios]?.data,
        ): PriceAndRatiosPart {
            val price = quoteData?.data?.quote
            val dividendYield = dividends?.let { cached[it]?.data }
                ?.let { data -> price?.let { data.trailingYield(it, LocalDate.ofInstant(clock.now(), ZoneOffset.UTC)) } }
            return PriceAndRatiosPart(source, quoteData, DataAggregator.withDividendYield(ratiosData, dividendYield))
        }
    }

    suspend fun unexpiredCompanyProfile(source: SourceId, symbol: Symbol): SourceData<CompanyProfile> {
        val key = CacheKey(source, symbol, DataType.COMPANY_PROFILE)
        val cached = if (supports(key)) cache.get(key) else null
        return load(source, listOf(unexpiredProfilePlan(key, cached)))[key]
    }

    suspend fun watchlistData(
        source: SourceId,
        symbols: List<Symbol>,
        lookups: Map<Symbol, SymbolLookup>,
    ): Map<Symbol, WatchlistSourceData> {
        if (symbols.isEmpty()) return emptyMap()
        val primaryKeys = symbols.associateWith { MarketDataKeys(source, it) }
        val secondaryKeys = symbols.associateWith { symbol ->
            catalog.secondarySources(SourceRole.of(symbol), PRICE_AND_RATIOS).filter { it != source }.map { MarketDataKeys(it, symbol) }
        }
        val cached = cache.getAll(
            primaryKeys.values.flatMap { listOf(it.quote, it.ratios) + it.cacheKeys }.distinct() +
                secondaryKeys.values.flatten().flatMap { it.cacheKeys },
        )
        val listingOf = { symbol: Symbol -> listingOf(symbol, lookups[symbol] ?: SymbolLookup.Unavailable) }
        val quotePlans = symbols.map { symbol ->
            primaryKeys.getValue(symbol).quote.let { watchlistQuotePlan(it, listingOf(symbol), cached[it]) }
        }
        val ratiosPlans = symbols.map { symbol ->
            primaryKeys.getValue(symbol).ratios.let { watchlistRatiosPlan(it, listingOf(symbol), cached[it]) }
        }
        val loaded = load(source, oldestFirst(quotePlans) + oldestFirst(ratiosPlans))
        return symbols.associateWith { symbol ->
            val keys = primaryKeys.getValue(symbol)
            val quote = loaded[keys.quote]
            val ratios = loaded[keys.ratios]
            val parts = listOf(keys.part(cached, quote, ratios.data)) + secondaryKeys.getValue(symbol).map { it.part(cached) }
            WatchlistSourceData(quote, ratios, DataAggregator.priceAndRatios(parts))
        }
    }

    private data class Target(
        val profile: Profile,
        val source: SourceId,
        val lookup: SymbolLookup,
        val listing: ListedSymbol,
    )

    private suspend fun target(profileId: ProfileId, symbol: Symbol, requested: SourceId?): Target {
        val profile = profiles.existing(profileId)
        val source = catalog.selectSource(requested, SourceRole.of(symbol))
        val lookup = symbolDirectory.lookup(symbol)
        val listing = listingOf(symbol, lookup) ?: throw ResourceNotFoundException("Unknown symbol '$symbol'")
        return Target(profile, source, lookup, listing)
    }

    private fun listingOf(symbol: Symbol, lookup: SymbolLookup): ListedSymbol? =
        lookup.listing ?: lookup.takeIf { it is SymbolLookup.NotCovered }?.let { marketResolver.staticListingOf(symbol) }

    private fun <T : Any> detailedPlan(
        key: CacheKey<T>,
        cached: CacheEntry<T>?,
        trigger: RequestTrigger,
        fetch: (CacheEntry<T>?) -> Fetch<T, *>,
    ): Plan<T> = when {
        !supports(key) -> notSupported(key)
        !shouldCall(key, cached, trigger, autoRefreshAfter = null) -> notCalled(key, cached)
        else -> fetch(cached)
    }

    private fun watchlistQuotePlan(
        key: CacheKey<QuoteRecord>,
        listing: ListedSymbol?,
        cached: CacheEntry<QuoteRecord>?,
    ): Plan<QuoteRecord> = when {
        !supports(key) -> notSupported(key)
        !shouldCall(key, cached, RequestTrigger.AUTO, FreshnessPolicy.FRESHNESS_WINDOW) -> notCalled(key, cached)
        listing == null -> Settled(key, fallback(key, cached, DataStatus.SOURCE_ERROR))
        else -> quoteFetch(key, cached, listing)
    }

    private fun watchlistRatiosPlan(
        key: CacheKey<Ratios>,
        listing: ListedSymbol?,
        cached: CacheEntry<Ratios>?,
    ): Plan<Ratios> = when {
        !supports(key) -> notSupported(key)
        !shouldCall(key, cached, RequestTrigger.AUTO, FreshnessPolicy.WATCHLIST_RATIOS_MAX_AGE) -> notCalled(key, cached)
        listing == null -> Settled(key, fallback(key, cached, DataStatus.SOURCE_ERROR))
        else -> ratiosFetch(key, cached)
    }

    private fun unexpiredProfilePlan(
        key: CacheKey<CompanyProfile>,
        cached: CacheEntry<CompanyProfile>?,
    ): Plan<CompanyProfile> = when {
        !supports(key) -> notSupported(key)
        !shouldCall(key, cached, RequestTrigger.AUTO, FreshnessPolicy.PROFILE_MAX_AGE) -> notCalled(key, cached)
        else -> profileFetch(key, cached)
    }

    private fun shouldCall(
        key: CacheKey<*>,
        cached: CacheEntry<*>?,
        trigger: RequestTrigger,
        autoRefreshAfter: Duration?,
    ): Boolean = freshness.shouldCallSource(catalog.automaticRequests(key.source), trigger, cached?.fetchedAt, autoRefreshAfter)

    private fun <T : Any> notCalled(key: CacheKey<T>, cached: CacheEntry<T>?): Plan<T> =
        Settled(key, cached?.let { fromCache(key, it) } ?: SourceData(key.source, DataStatus.NOT_REQUESTED, data = null, fetchedAt = null))

    private fun quoteFetch(key: CacheKey<QuoteRecord>, cached: CacheEntry<QuoteRecord>?, listing: ListedSymbol) =
        Fetch(
            key = key,
            cached = cached,
            call = { marketData(key.source).quote(listing) },
            store = { quote: Quote, at ->
                cache.putQuote(key.source, key.symbol, quote, at, marketResolver.timeZoneOf(listing))
            },
            unstored = { quote, at ->
                QuoteRecord.next(cached?.data, quote, LocalDate.ofInstant(at, marketResolver.timeZoneOf(listing)))
            },
        )

    private fun ratiosFetch(key: CacheKey<Ratios>, cached: CacheEntry<Ratios>?) =
        storedAsIs(key, cached) { marketData(key.source).ratios(key.symbol) }

    private fun dividendsFetch(key: CacheKey<Dividends>, cached: CacheEntry<Dividends>?) =
        storedAsIs(key, cached) { marketData(key.source).dividends(key.symbol) }

    private fun profileFetch(key: CacheKey<CompanyProfile>, cached: CacheEntry<CompanyProfile>?) =
        storedAsIs(key, cached) { marketData(key.source).companyProfile(key.symbol) }

    private fun balanceSheetFetch(key: CacheKey<BalanceSheet>, cached: CacheEntry<BalanceSheet>?) =
        storedAsIs(key, cached) { balanceSheetSources.getValue(key.source).balanceSheet(key.symbol) }

    private fun <T : Any> storedAsIs(key: CacheKey<T>, cached: CacheEntry<T>?, call: suspend () -> SourceResult<T>) =
        Fetch(
            key = key,
            cached = cached,
            call = call,
            store = { data: T, at -> CacheEntry(data, at).also { cache.put(key, it) } },
            unstored = { data, _ -> data },
        )

    private fun marketData(source: SourceId): MarketDataSource = marketDataSources.getValue(source)

    private fun supports(key: CacheKey<*>): Boolean {
        val hasAdapter = when (key.type) {
            DataType.BALANCE_SHEET -> key.source in balanceSheetSources
            DataType.QUOTE, DataType.RATIOS, DataType.DIVIDENDS, DataType.COMPANY_PROFILE -> key.source in marketDataSources
        }
        val capability = key.type.capability
        return hasAdapter &&
            catalog.supports(key.source, capability) &&
            catalog.serves(key.source, SourceRole.of(key.symbol), capability)
    }

    private fun oldestFirst(plans: List<Plan<*>>): List<Plan<*>> =
        plans.sortedWith(compareBy(nullsFirst()) { (it as? Fetch<*, *>)?.cached?.fetchedAt })

    /**
     * Loads the data of a detailed screen request; an `AUTO` request of a source with a warm-up that calls nothing (the data
     * is cached or not requested) warms the source up for a later manual refresh (ADR-088).
     */
    private suspend fun loadDetailed(source: SourceId, trigger: RequestTrigger, plans: List<Plan<*>>): Loaded {
        if (trigger == RequestTrigger.AUTO && plans.none { it is Fetch<*, *> } && plans.any { it.isSupported() }) {
            warmUps[source]?.warmUp()
        }
        return load(source, plans)
    }

    private fun Plan<*>.isSupported(): Boolean = (this as? Settled<*>)?.data?.status != DataStatus.NOT_SUPPORTED

    private suspend fun load(source: SourceId, plans: List<Plan<*>>): Loaded {
        val settled = plans.filterIsInstance<Settled<*>>().associate { it.key to it.data }
        val fetches = plans.filterIsInstance<Fetch<*, *>>()
        if (fetches.isEmpty()) return Loaded(settled)
        if (pauses.isPaused(source)) return Loaded(settled + fetches.associate { it.key to it.limitReached() })
        val granted = rateLimiter.tryAcquire(source, fetches.size)
        val fetched = outcomes.recording { recorder -> runGranted(source, fetches, granted, recorder) }
        return Loaded(settled + fetched)
    }

    private suspend fun runGranted(
        source: SourceId,
        fetches: List<Fetch<*, *>>,
        granted: Int,
        recorder: SourceCallRecorder,
    ): Map<CacheKey<*>, SourceData<*>> = coroutineScope {
        val semaphore = Semaphore(if (pauses.hasPause(source)) 1 else maxConcurrentCalls)
        val callsStopped = AtomicBoolean(false)
        fetches.mapIndexed { index, fetch ->
            async(start = CoroutineStart.UNDISPATCHED) {
                val data = if (index >= granted) {
                    fetch.limitReached()
                } else {
                    semaphore.withPermit {
                        if (callsStopped.get()) {
                            fetch.limitReached()
                        } else {
                            fetch.execute(recorder, onStopCalls = { callsStopped.set(true) })
                        }
                    }
                }
                fetch.key to data
            }
        }.awaitAll().toMap()
    }

    private fun <T : Any> fromCache(key: CacheKey<T>, entry: CacheEntry<T>): SourceData<T> {
        val status = if (freshness.isFresh(entry.fetchedAt)) DataStatus.FRESH else DataStatus.CACHED
        return SourceData(key.source, status, entry.data, entry.fetchedAt)
    }

    private fun <T : Any> notSupported(key: CacheKey<T>): Plan<T> =
        Settled(key, SourceData(key.source, DataStatus.NOT_SUPPORTED, data = null, fetchedAt = null))

    private sealed interface Plan<T : Any> {
        val key: CacheKey<T>
    }

    private class Settled<T : Any>(override val key: CacheKey<T>, val data: SourceData<T>) : Plan<T>

    private inner class Fetch<T : Any, R>(
        override val key: CacheKey<T>,
        val cached: CacheEntry<T>?,
        private val call: suspend () -> SourceResult<R>,
        private val store: suspend (R, Instant) -> CacheEntry<T>,
        private val unstored: (R, Instant) -> T,
    ) : Plan<T> {

        fun limitReached(): SourceData<T> = fallback(key, cached, DataStatus.LIMIT_REACHED)

        suspend fun execute(recorder: SourceCallRecorder, onStopCalls: () -> Unit): SourceData<T> {
            val result = guard.completed(key.source, recorder, call())
            if (result.stopsFurtherCalls()) onStopCalls()
            return when (result) {
                is SourceResult.Success -> {
                    val entry = storeOrKeep(result.data, clock.now())
                    SourceData(key.source, DataStatus.FRESH, entry.data, entry.fetchedAt)
                }
                else -> fallback(key, cached, result.dataStatus)
            }
        }

        private fun SourceResult<*>.stopsFurtherCalls(): Boolean =
            (this is SourceResult.LimitReached && rejectedBySource) ||
                (pauses.hasPause(key.source) && outcome?.isRateLimited == true)

        private suspend fun storeOrKeep(data: R, at: Instant): CacheEntry<T> =
            try {
                store(data, at)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.warn("Failed to cache {} of '{}' from source '{}'", key.type, key.symbol, key.source, e)
                CacheEntry(unstored(data, at), at)
            }
    }

    private class Loaded(private val byKey: Map<CacheKey<*>, SourceData<*>>) {
        @Suppress("UNCHECKED_CAST")
        operator fun <T : Any> get(key: CacheKey<T>): SourceData<T> = byKey.getValue(key) as SourceData<T>
    }

    private companion object {
        const val DEFAULT_MAX_CONCURRENT_CALLS = 5

        val PRICE_AND_RATIOS: Set<Capability> = setOf(Capability.QUOTE, Capability.RATIOS)

        private val logger = LoggerFactory.getLogger(CompanyDataService::class.java)

        fun <T : Any> fallback(key: CacheKey<T>, cached: CacheEntry<T>?, status: DataStatus): SourceData<T> =
            SourceData(key.source, status, cached?.data, cached?.fetchedAt)
    }
}
