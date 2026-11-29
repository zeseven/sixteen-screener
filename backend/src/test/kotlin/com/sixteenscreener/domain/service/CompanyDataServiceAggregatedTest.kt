package com.sixteenscreener.domain.service

import com.sixteenscreener.domain.model.CacheKey
import com.sixteenscreener.domain.model.Capability
import com.sixteenscreener.domain.model.CompanyProfileField
import com.sixteenscreener.domain.model.DataStatus
import com.sixteenscreener.domain.model.DataType
import com.sixteenscreener.domain.model.Dividend
import com.sixteenscreener.domain.model.Dividends
import com.sixteenscreener.domain.model.ExchangeCode
import com.sixteenscreener.domain.model.Indicator
import com.sixteenscreener.domain.model.IndicatorLevel
import com.sixteenscreener.domain.model.InvalidInputException
import com.sixteenscreener.domain.model.Quote
import com.sixteenscreener.domain.model.Ratio
import com.sixteenscreener.domain.model.RatioCode
import com.sixteenscreener.domain.model.Ratios
import com.sixteenscreener.domain.model.RequestTrigger
import com.sixteenscreener.domain.model.SourceId
import com.sixteenscreener.domain.model.SourceResult
import com.sixteenscreener.domain.model.Symbol
import com.sixteenscreener.domain.service.CompanyDataFixture.Companion.profileKey
import com.sixteenscreener.domain.service.CompanyDataFixture.Companion.ratiosKey
import com.sixteenscreener.watchlistEntry
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import java.time.Duration
import java.time.LocalDate

private val AAPL = Symbol.of("AAPL")
private val AD = Symbol.of("AD.AS")
private val AGGREGATED = SourceCatalog.AGGREGATED

private fun usFixture(capabilities: Set<Capability> = ALL_MARKET_DATA) =
    CompanyDataFixture(capabilities = capabilities).apply { listed(listing("AAPL", name = "APPLE INC")) }

private fun internationalFixture() = CompanyDataFixture().apply { directory.notCovered(ExchangeCode("AS"), FINNHUB) }

private fun ratios(vararg values: Pair<RatioCode, Double?>) = Ratios(values.map { (code, value) -> Ratio(code, value) })

private fun usdDividends() = Dividends(
    listOf(
        Dividend(LocalDate.parse("2026-08-01"), null, null, null, 0.5, "USD"),
        Dividend(LocalDate.parse("2026-02-01"), null, null, null, 0.5, "USD"),
    ),
)

private suspend fun CompanyDataFixture.priceAndRatios(symbol: Symbol, trigger: RequestTrigger = RequestTrigger.AUTO) =
    service.priceAndRatios(profile.id, symbol, AGGREGATED, trigger)

private suspend fun CompanyDataFixture.companyProfile(symbol: Symbol, trigger: RequestTrigger = RequestTrigger.AUTO) =
    service.companyProfile(profile.id, symbol, AGGREGATED, trigger)

private suspend fun CompanyDataFixture.watchlistData(source: SourceId, symbol: Symbol) =
    service.watchlistData(source, listOf(symbol), directory.lookupAll(listOf(symbol))).getValue(symbol)

class CompanyDataServiceAggregatedTest : FunSpec({

    context("price and ratios") {
        test("ratios the default source lacks come from the cache of a secondary source of any age, without calling it") {
            val f = usFixture()
            f.cachedQuote("AAPL", 190.0, age = Duration.ofMinutes(5))
            f.cached(ratiosKey("AAPL"), ratios(RatioCode.PE to 45.0, RatioCode.ROE to null), age = Duration.ofMinutes(5))
            f.cached(ratiosKey("AAPL", YAHOO), ratios(RatioCode.PE to 10.0, RatioCode.ROE to 25.0), age = Duration.ofDays(29))

            val result = f.priceAndRatios(AAPL)

            result.source shouldBe FINNHUB
            result.status shouldBe DataStatus.FRESH
            result.ratios.data shouldBe ratios(RatioCode.PE to 45.0, RatioCode.ROE to null)
            val aggregated = result.aggregated.shouldNotBeNull()
            aggregated.ratios shouldBe ratios(RatioCode.PE to 45.0, RatioCode.ROE to 25.0)
            aggregated.ratioSources shouldBe mapOf(RatioCode.ROE to YAHOO)
            aggregated.quote?.source shouldBe FINNHUB
            result.indicators shouldContainExactly listOf(
                Indicator(RatioCode.ROE, IndicatorLevel.GOOD),
                Indicator(RatioCode.PE, IndicatorLevel.BAD),
            )
            f.source.calls.shouldBeEmpty()
            f.yahoo.calls.shouldBeEmpty()
            f.cache.getAllCalls shouldBe 1
            f.cache.getCalls shouldBe 0
        }

        test("the default source is loaded as when requested alone; secondary sources are not refreshed") {
            val f = usFixture()
            f.quoteFromSource("AAPL", 190.0)
            f.ratiosFromSource("AAPL", ratios(RatioCode.PE to 45.0))
            f.yahoo.ratios[AAPL] = SourceResult.Success(ratios(RatioCode.ROA to 12.0), f.success())

            val result = f.priceAndRatios(AAPL)

            result.status shouldBe DataStatus.FRESH
            result.aggregated?.ratios shouldBe ratios(RatioCode.PE to 45.0)
            f.source.calls shouldContainExactlyInAnyOrder listOf("quote:AAPL", "ratios:AAPL")
            f.yahoo.calls.shouldBeEmpty()
            f.yahooWarmUps.get() shouldBe 0
        }

        test("a quote of a secondary source is taken with its source when the default source has none") {
            val f = usFixture(capabilities = ALL_MARKET_DATA - Capability.QUOTE)
            f.cached(ratiosKey("AAPL"), ratios(RatioCode.PE to 20.0), age = Duration.ofMinutes(5))
            f.cachedQuote("AAPL", 180.0, age = Duration.ofDays(3), source = YAHOO)

            val result = f.priceAndRatios(AAPL)

            result.quote.status shouldBe DataStatus.NOT_SUPPORTED
            result.source shouldBe FINNHUB
            result.aggregated?.quote?.source shouldBe YAHOO
            result.aggregated?.quote?.status shouldBe DataStatus.CACHED
            result.aggregated?.quote?.data?.quote?.price shouldBe 180.0
        }

        test("sources not configured for the company's role are not used") {
            val f = usFixture(capabilities = ALL_MARKET_DATA - Capability.QUOTE)
            f.cachedQuote("AAPL", 170.0, age = Duration.ofMinutes(5), source = EODHD)

            f.priceAndRatios(AAPL).aggregated?.quote.shouldBeNull()
        }

        test("the P/E calculated from the default source's own price and negative EPS wins over a secondary P/E") {
            val f = usFixture()
            f.cachedQuote("AAPL", 13.9, age = Duration.ofMinutes(5))
            f.cached(ratiosKey("AAPL"), ratios(RatioCode.PE to null, RatioCode.EPS to -2.252), age = Duration.ofMinutes(5))
            f.cached(ratiosKey("AAPL", YAHOO), ratios(RatioCode.PE to 10.0), age = Duration.ofDays(2))

            val result = f.priceAndRatios(AAPL)

            result.indicators shouldContainExactly listOf(Indicator(RatioCode.PE, IndicatorLevel.BAD))
            result.aggregated?.ratios?.valueOf(RatioCode.PE).shouldBeNull()
            result.aggregated?.ratioSources.shouldNotBeNull().shouldBeEmpty()
        }

        test("international company: indicators from the cache of Yahoo Finance while the default source has no ratios") {
            val f = internationalFixture()
            f.cachedQuote("AD.AS", 30.0, age = Duration.ofDays(2), source = EODHD)
            f.cached(ratiosKey("AD.AS", YAHOO), ratios(RatioCode.PE to 45.0), age = Duration.ofDays(20))

            val result = f.priceAndRatios(AD)

            result.source shouldBe EODHD
            result.ratios.status shouldBe DataStatus.NOT_SUPPORTED
            result.aggregated?.ratioSources shouldBe mapOf(RatioCode.PE to YAHOO)
            result.indicators shouldContainExactly listOf(Indicator(RatioCode.PE, IndicatorLevel.BAD))
            f.international.calls.shouldBeEmpty()
            f.yahoo.calls.shouldBeEmpty()
        }

        test("EODHD's trailing dividend yield is its dividend yield ratio") {
            val f = internationalFixture()
            f.cachedQuote("AD.AS", 40.0, age = Duration.ofDays(2), source = EODHD)
            f.cached(CacheKey(EODHD, AD, DataType.DIVIDENDS), usdDividends(), age = Duration.ofDays(10))

            val aggregated = f.priceAndRatios(AD).aggregated.shouldNotBeNull()

            aggregated.ratios.valueOf(RatioCode.DIVIDEND_YIELD) shouldBe (2.5 plusOrMinus 1e-9)
            aggregated.ratioSources.shouldBeEmpty()
        }

        test("a dividend yield of the default source wins over EODHD's; without an EODHD quote there is no yield") {
            val f = internationalFixture()
            f.cached(CacheKey(EODHD, AD, DataType.DIVIDENDS), usdDividends(), age = Duration.ofDays(10))
            f.cached(ratiosKey("AD.AS", YAHOO), ratios(RatioCode.DIVIDEND_YIELD to 3.0), age = Duration.ofDays(10))

            val aggregated = f.priceAndRatios(AD).aggregated.shouldNotBeNull()

            aggregated.ratios.valueOf(RatioCode.DIVIDEND_YIELD) shouldBe 3.0
            aggregated.ratioSources shouldBe mapOf(RatioCode.DIVIDEND_YIELD to YAHOO)
        }

        test("MANUAL refreshes the default source when it is the tab's first option, not Yahoo Finance") {
            val f = internationalFixture()
            f.international.quotes[AD] = SourceResult.Success(Quote(31.0, "EUR"), f.success())
            f.yahoo.ratios[AD] = SourceResult.Success(ratios(RatioCode.PE to 12.0), f.success())

            val result = f.priceAndRatios(AD, RequestTrigger.MANUAL)

            result.quote.status shouldBe DataStatus.FRESH
            f.international.calls shouldContainExactly listOf("quote:AD.AS")
            f.yahoo.calls.shouldBeEmpty()
        }

        test("the default source not requested on AUTO still has secondary values and its own status") {
            val f = internationalFixture()
            f.cachedQuote("AD.AS", 29.0, age = Duration.ofDays(4), source = YAHOO)

            val result = f.priceAndRatios(AD)

            result.status shouldBe DataStatus.NOT_REQUESTED
            result.aggregated?.quote?.source shouldBe YAHOO
        }
    }

    context("company profile") {
        test("fields the default source lacks come from a cached secondary profile; identity stays the default source's") {
            val f = usFixture()
            f.cached(profileKey("AAPL"), sampleProfile().copy(description = null, employees = null), age = Duration.ofDays(1))
            f.cached(
                profileKey("AAPL", YAHOO),
                sampleProfile(name = "Yahoo Apple").copy(country = "IE", description = "Phones", employees = 160_000),
                age = Duration.ofDays(60),
            )

            val result = f.companyProfile(AAPL)

            result.profile.source shouldBe FINNHUB
            result.profile.status shouldBe DataStatus.CACHED
            result.identity.name shouldBe "Apple Inc"
            result.homeExchange shouldBe true
            result.profile.data?.country shouldBe "US"
            result.profile.data?.description shouldBe "Phones"
            result.profile.data?.employees shouldBe 160_000
            result.fieldSources shouldBe mapOf(CompanyProfileField.EMPLOYEES to YAHOO, CompanyProfileField.DESCRIPTION to YAHOO)
            f.yahoo.calls.shouldBeEmpty()
            f.cache.getAllCalls shouldBe 1
        }

        test("the default source without a profile: secondary fields with the default source's status, home exchange from them") {
            val f = internationalFixture()
            f.cached(profileKey("AD.AS", YAHOO), sampleProfile(name = "Ahold").copy(country = "NL"), age = Duration.ofDays(5))

            val result = f.companyProfile(AD)

            result.profile.source shouldBe EODHD
            result.profile.status shouldBe DataStatus.NOT_SUPPORTED
            result.profile.fetchedAt.shouldBeNull()
            result.profile.data?.name.shouldBeNull()
            result.profile.data?.country shouldBe "NL"
            result.identity.name shouldBe "AD"
            result.homeExchange shouldBe true
            result.fieldSources.keys shouldBe CompanyProfileField.entries.filter { it.hasValue(sampleProfile()) }.toSet()
        }

        test("no profile in any source") {
            val f = internationalFixture()

            val result = f.companyProfile(AD)

            result.profile.data.shouldBeNull()
            result.fieldSources.shouldBeEmpty()
        }

        test("AUTO warms up the tab's first option instead of calling it") {
            val f = internationalFixture()

            f.companyProfile(AD)

            f.yahooWarmUps.get() shouldBe 1
            f.yahoo.calls.shouldBeEmpty()
        }

        test("MANUAL refreshes the tab's first option when the default source has no profiles, and aggregates the result") {
            val f = internationalFixture()
            f.profiles.save(f.profile.copy(watchlist = listOf(watchlistEntry("AD.AS", name = "Ahold", sector = null))))
            f.yahoo.profiles[AD] = SourceResult.Success(sampleProfile(name = "Ahold").copy(sector = "Retail"), f.success())

            val result = f.companyProfile(AD, RequestTrigger.MANUAL)

            f.yahoo.calls shouldContainExactly listOf("profile:AD.AS")
            result.profile.source shouldBe EODHD
            result.profile.status shouldBe DataStatus.NOT_SUPPORTED
            result.profile.data?.sector shouldBe "Retail"
            result.fieldSources[CompanyProfileField.SECTOR] shouldBe YAHOO
            f.profiles.findById(f.profile.id)?.watchlistEntry(AD)?.sector shouldBe "Retail"
            f.yahooWarmUps.get() shouldBe 0
        }

        test("cached secondary data doesn't update the watchlist sector") {
            val f = internationalFixture()
            f.profiles.save(f.profile.copy(watchlist = listOf(watchlistEntry("AD.AS", name = "Ahold", sector = null))))
            f.cached(profileKey("AD.AS", YAHOO), sampleProfile(name = "Ahold").copy(sector = "Retail"), age = Duration.ofDays(5))

            f.companyProfile(AD).profile.data?.sector shouldBe "Retail"

            f.profiles.findById(f.profile.id)?.watchlistEntry(AD)?.sector.shouldBeNull()
        }

        test("MANUAL refreshes only the default source when it provides profiles") {
            val f = usFixture()
            f.profileFromSource("AAPL")

            f.companyProfile(AAPL, RequestTrigger.MANUAL).fieldSources.shouldBeEmpty()

            f.profileCalls() shouldContainExactly listOf("profile:AAPL")
            f.yahoo.calls.shouldBeEmpty()
        }
    }

    context("other tabs") {
        test("aggregated dividends are rejected") {
            val f = usFixture()

            shouldThrow<InvalidInputException> {
                f.service.dividends(f.profile.id, AAPL, AGGREGATED, RequestTrigger.AUTO)
            }
        }

        test("an aggregated balance sheet is rejected") {
            val f = usFixture()

            shouldThrow<InvalidInputException> {
                f.service.balanceSheet(f.profile.id, AAPL, AGGREGATED, RequestTrigger.AUTO)
            }
        }
    }

    context("watchlist") {
        test("indicators are calculated from aggregated data; quote and ratios stay the default source's") {
            val f = usFixture()
            f.cachedQuote("AAPL", 190.0, age = Duration.ofMinutes(5))
            f.cached(ratiosKey("AAPL"), ratios(RatioCode.PE to 45.0), age = Duration.ofHours(2))
            f.cached(ratiosKey("AAPL", YAHOO), ratios(RatioCode.ROE to 25.0), age = Duration.ofDays(29))

            val data = f.watchlistData(FINNHUB, AAPL)

            data.quote.source shouldBe FINNHUB
            data.ratios.data shouldBe ratios(RatioCode.PE to 45.0)
            data.aggregated.indicatorValues shouldBe mapOf(RatioCode.PE to 45.0, RatioCode.ROE to 25.0)
            f.yahoo.calls.shouldBeEmpty()
            f.source.calls.shouldBeEmpty()
            f.cache.getAllCalls shouldBe 1
        }

        test("only the default source is refreshed") {
            val f = usFixture()
            f.quoteFromSource("AAPL", 190.0)
            f.ratiosFromSource("AAPL")
            f.cachedQuote("AAPL", 180.0, age = Duration.ofDays(2), source = YAHOO)

            val data = f.watchlistData(FINNHUB, AAPL)

            data.quote.status shouldBe DataStatus.FRESH
            data.aggregated.quote?.source shouldBe FINNHUB
            f.source.calls shouldContainExactlyInAnyOrder listOf("quote:AAPL", "ratios:AAPL")
            f.yahoo.calls.shouldBeEmpty()
        }

        test("international company: Yahoo ratios and EODHD's dividend yield make the indicator values") {
            val f = internationalFixture()
            f.cachedQuote("AD.AS", 40.0, age = Duration.ofMinutes(5), source = EODHD)
            f.cached(CacheKey(EODHD, AD, DataType.DIVIDENDS), usdDividends(), age = Duration.ofDays(10))
            f.cached(ratiosKey("AD.AS", YAHOO), ratios(RatioCode.ROA to 6.0), age = Duration.ofDays(20))

            val data = f.watchlistData(EODHD, AD)

            data.ratios.status shouldBe DataStatus.NOT_SUPPORTED
            data.aggregated.indicatorValues[RatioCode.ROA] shouldBe 6.0
            data.aggregated.indicatorValues[RatioCode.DIVIDEND_YIELD].shouldNotBeNull() shouldBe (2.5 plusOrMinus 1e-9)
            data.aggregated.ratioSources shouldBe mapOf(RatioCode.ROA to YAHOO)
            f.cache.getAllCalls shouldBe 1
        }

        test("without data of any source there are no indicator values") {
            val f = usFixture()
            f.cachedQuote("AAPL", 190.0, age = Duration.ofMinutes(5))
            f.cached(ratiosKey("AAPL"), Ratios(emptyList()), age = Duration.ofHours(2))
            f.cached(ratiosKey("AAPL", YAHOO), Ratios(emptyList()), age = Duration.ofDays(1))

            f.watchlistData(FINNHUB, AAPL).aggregated.indicatorValues shouldBe emptyMap()
        }
    }
})
