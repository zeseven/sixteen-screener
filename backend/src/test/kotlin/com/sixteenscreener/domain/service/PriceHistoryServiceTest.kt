package com.sixteenscreener.domain.service

import com.sixteenscreener.domain.model.DataType
import com.sixteenscreener.domain.model.DefaultSources
import com.sixteenscreener.domain.model.ExchangeCode
import com.sixteenscreener.domain.model.ListedSymbol
import com.sixteenscreener.domain.model.Profile
import com.sixteenscreener.domain.model.ProfileId
import com.sixteenscreener.domain.model.ProfileName
import com.sixteenscreener.domain.model.Quote
import com.sixteenscreener.domain.model.QuoteHistoryEntry
import com.sixteenscreener.domain.model.ResourceNotFoundException
import com.sixteenscreener.domain.model.SourceId
import com.sixteenscreener.domain.model.SourceRole
import com.sixteenscreener.domain.model.Symbol
import com.sixteenscreener.fakes.InMemoryCompanyCache
import com.sixteenscreener.fakes.InMemoryProfileRepository
import com.sixteenscreener.fakes.InMemorySymbolDirectory
import com.sixteenscreener.fakes.MutableClock
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit

private val AAPL = Symbol.of("AAPL")
private val SAP = Symbol.of("SAP.DE")
private val TOYOTA = Symbol.of("7203.T")

private class PriceHistoryFixture {
    val clock = MutableClock()
    val profiles = InMemoryProfileRepository()
    val directory = InMemorySymbolDirectory(
        listOf(
            listing("AAPL"),
            ListedSymbol(SAP, "SAP SE", "XETR", "EUR", "Common Stock"),
            ListedSymbol(TOYOTA, "TOYOTA MOTOR CORP", "XTKS", "JPY", "Common Stock"),
        ),
    )
    val cache = InMemoryCompanyCache()
    val catalog = SourceCatalog(
        defaultSources = DefaultSources(search = FINNHUB, us = FINNHUB, international = EODHD),
        capabilitiesBySource = mapOf(FINNHUB to ALL_MARKET_DATA, EODHD to EODHD_CAPABILITIES, YAHOO to ALL_MARKET_DATA),
        rolesBySource = mapOf(
            FINNHUB to setOf(SourceRole.SEARCH, SourceRole.US),
            EODHD to setOf(SourceRole.INTERNATIONAL),
            YAHOO to setOf(SourceRole.US, SourceRole.INTERNATIONAL),
        ),
    )
    val profile = Profile(
        id = ProfileId.random(),
        name = ProfileName.of("Alice"),
        watchlist = emptyList(),
        createdAt = clock.now(),
        updatedAt = clock.now(),
    ).also(profiles::save)
    val service = PriceHistoryService(catalog, profiles, directory, cache, MarketResolver(), clock)

    fun cached(source: SourceId, symbol: Symbol, date: String, price: Double, currency: String = "USD") =
        cache.seedHistory(
            QuoteHistoryEntry(source, symbol, LocalDate.parse(date), Quote(price, currency), Instant.parse("${date}T15:00:00Z")),
        )

    suspend fun history(symbol: Symbol) = service.priceHistory(profile.id, symbol)
}

private fun dates(vararg values: String) = values.map(LocalDate::parse)

class PriceHistoryServiceTest : FunSpec({

    test("the period spans the quote TTL up to today in the exchange time zone") {
        val f = PriceHistoryFixture()

        val history = f.history(AAPL)

        history.to shouldBe LocalDate.parse("2026-11-14")
        history.from shouldBe LocalDate.parse("2026-10-15")
        ChronoUnit.DAYS.between(history.from, history.to) shouldBe FreshnessPolicy.cacheTtlOf(DataType.QUOTE).toDays()
    }

    test("an empty history answers the period and the default source without entries") {
        val history = PriceHistoryFixture().history(AAPL)

        history.source shouldBe FINNHUB
        history.entries.shouldBeEmpty()
    }

    test("entries are returned newest first with their price and currency") {
        val f = PriceHistoryFixture()
        f.cached(FINNHUB, AAPL, "2026-11-02", 101.0)
        f.cached(FINNHUB, AAPL, "2026-11-13", 113.0)
        f.cached(FINNHUB, AAPL, "2026-10-20", 90.0)

        val entries = f.history(AAPL).entries

        entries.map { it.marketDate } shouldContainExactly dates("2026-11-13", "2026-11-02", "2026-10-20")
        entries.map { it.quote } shouldContainExactly listOf(Quote(113.0, "USD"), Quote(101.0, "USD"), Quote(90.0, "USD"))
    }

    test("entries outside the period are dropped and both ends of the period are kept") {
        val f = PriceHistoryFixture()
        f.cached(FINNHUB, AAPL, "2026-10-14", 1.0)
        f.cached(FINNHUB, AAPL, "2026-10-15", 2.0)
        f.cached(FINNHUB, AAPL, "2026-11-14", 3.0)
        f.cached(FINNHUB, AAPL, "2026-11-15", 4.0)

        f.history(AAPL).entries.map { it.marketDate } shouldContainExactly dates("2026-11-14", "2026-10-15")
    }

    test("only the history of the default source and the requested symbol is returned") {
        val f = PriceHistoryFixture()
        f.cached(FINNHUB, AAPL, "2026-11-10", 100.0)
        f.cached(YAHOO, AAPL, "2026-11-11", 200.0)
        f.cached(FINNHUB, Symbol.of("MSFT"), "2026-11-12", 300.0)

        f.history(AAPL).entries.map { it.quote.price } shouldContainExactly listOf(100.0)
    }

    test("an international company uses the international default source") {
        val f = PriceHistoryFixture()
        f.cached(EODHD, SAP, "2026-11-10", 150.0, "EUR")
        f.cached(YAHOO, SAP, "2026-11-11", 151.0, "EUR")
        f.cached(FINNHUB, SAP, "2026-11-12", 152.0, "EUR")

        val history = f.history(SAP)

        history.source shouldBe EODHD
        history.entries.map { it.quote } shouldContainExactly listOf(Quote(150.0, "EUR"))
    }

    test("today is taken in the exchange time zone, not UTC") {
        val f = PriceHistoryFixture()
        f.clock.instant = Instant.parse("2026-11-14T16:00:00Z")
        f.cached(EODHD, TOYOTA, "2026-11-15", 3000.0, "JPY")
        f.cached(EODHD, TOYOTA, "2026-10-15", 2900.0, "JPY")
        f.cached(FINNHUB, AAPL, "2026-11-15", 120.0)

        val toyota = f.history(TOYOTA)
        val apple = f.history(AAPL)

        toyota.to shouldBe LocalDate.parse("2026-11-15")
        toyota.from shouldBe LocalDate.parse("2026-10-16")
        toyota.entries.map { it.marketDate } shouldContainExactly dates("2026-11-15")
        apple.to shouldBe LocalDate.parse("2026-11-14")
        apple.entries.shouldBeEmpty()
    }

    test("a company of an exchange not covered by the directory takes the time zone of the static exchange table") {
        val f = PriceHistoryFixture()
        val nzx = Symbol.of("AIR.NZ")
        f.directory.notCovered(ExchangeCode("NZ"))
        f.clock.instant = Instant.parse("2026-11-14T12:00:00Z")
        f.cached(EODHD, nzx, "2026-11-15", 1.2, "NZD")

        val history = f.history(nzx)

        history.to shouldBe LocalDate.parse("2026-11-15")
        history.entries.map { it.quote } shouldContainExactly listOf(Quote(1.2, "NZD"))
    }

    test("an unknown profile is not found") {
        val f = PriceHistoryFixture()

        shouldThrow<ResourceNotFoundException> { f.service.priceHistory(ProfileId.random(), AAPL) }
    }

    test("an unknown symbol is not found") {
        val f = PriceHistoryFixture()

        shouldThrow<ResourceNotFoundException> { f.history(Symbol.of("NOPE")) }
    }
})
