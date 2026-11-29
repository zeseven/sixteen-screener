package com.sixteenscreener.adapter.inbound.http

import com.sixteenscreener.TestPorts
import com.sixteenscreener.config.AppConfig
import com.sixteenscreener.domain.model.CacheEntry
import com.sixteenscreener.domain.model.CacheKey
import com.sixteenscreener.domain.model.Capability
import com.sixteenscreener.domain.model.CompanyProfile
import com.sixteenscreener.domain.model.DataType
import com.sixteenscreener.domain.model.ExchangeCode
import com.sixteenscreener.domain.model.Quote
import com.sixteenscreener.domain.model.QuoteRecord
import com.sixteenscreener.domain.model.Ratio
import com.sixteenscreener.domain.model.RatioCode
import com.sixteenscreener.domain.model.Ratios
import com.sixteenscreener.domain.model.SourceId
import com.sixteenscreener.domain.model.SourceRole
import com.sixteenscreener.domain.model.Symbol
import com.sixteenscreener.testConfig
import io.kotest.core.spec.style.FunSpec
import io.kotest.datatest.withData
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.ktor.client.request.get
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.time.Duration
import java.time.LocalDate

private val finnhub = SourceId.of("finnhub")
private val eodhd = SourceId.of("eodhd")
private val ad = Symbol.of("AD.AS")

private fun aggregatingConfig(): AppConfig = testConfig().let { config ->
    config.copy(
        sources = config.sources.map {
            if (it.id == finnhub) {
                it.copy(
                    capabilities = it.capabilities + Capability.COMPANY_PROFILE,
                    roles = setOf(SourceRole.SEARCH, SourceRole.US, SourceRole.INTERNATIONAL),
                )
            } else {
                it
            }
        },
    )
}

private val finnhubProfile = CompanyProfile(
    name = "Ahold Delhaize",
    country = "NL",
    currency = "EUR",
    sector = "Retail",
    industry = null,
    ipoDate = null,
    marketCapitalization = 3.0e10,
    sharesOutstanding = null,
    employees = null,
    website = null,
    description = null,
)

private fun TestPorts.listedAhold() = symbolDirectory.notCovered(ExchangeCode("AS"))

private fun TestPorts.cachedEodhdQuote(price: Double) = companyCache.seedQuote(
    CacheKey(eodhd, ad, DataType.QUOTE),
    CacheEntry(QuoteRecord(Quote(price, "EUR"), LocalDate.parse("2026-11-13"), null), clock.now() - Duration.ofDays(1)),
)

private suspend fun TestPorts.cachedFinnhubRatios(vararg values: Pair<RatioCode, Double?>) =
    companyCache.put(
        CacheKey(finnhub, ad, DataType.RATIOS),
        CacheEntry(Ratios(values.map { (code, value) -> Ratio(code, value) }), clock.now() - Duration.ofDays(20)),
    )

private suspend fun TestPorts.cachedFinnhubProfile() =
    companyCache.put(CacheKey(finnhub, ad, DataType.COMPANY_PROFILE), CacheEntry(finnhubProfile, clock.now() - Duration.ofDays(20)))

private fun ratio(code: RatioCode, value: Double?, source: String?) = JsonObject(
    mapOf(
        "code" to JsonPrimitive(code.name),
        "name" to JsonPrimitive(code.displayName),
        "unit" to JsonPrimitive(code.unit.name),
        "value" to (value?.let(::JsonPrimitive) ?: JsonNull),
        "source" to (source?.let(::JsonPrimitive) ?: JsonNull),
    ),
)

class AggregatedRoutesTest : FunSpec({

    test("aggregated price and ratios mark the ratios of secondary sources; meta and quote are the default source's") {
        routeTest(config = aggregatingConfig()) { ports ->
            val saved = ports.savedProfile()
            ports.listedAhold()
            ports.cachedEodhdQuote(30.0)
            ports.cachedFinnhubRatios(RatioCode.PE to 45.0, RatioCode.ROE to null)

            val body = client.get("/profiles/${saved.id}/companies/AD.AS/price-ratios?source=aggregated").json()

            body.getValue("meta").jsonObject["source"] shouldBe JsonPrimitive("eodhd")
            body.getValue("meta").jsonObject["status"] shouldBe JsonPrimitive("CACHED")
            body.getValue("quote").jsonObject["source"] shouldBe JsonPrimitive("eodhd")
            body.getValue("ratios") shouldBe JsonArray(
                listOf(ratio(RatioCode.PE, 45.0, "finnhub"), ratio(RatioCode.ROE, null, null)),
            )
            body.getValue("indicators").jsonArray.map { it.jsonObject["ratioCode"] } shouldBe listOf(JsonPrimitive("PE"))
            ports.marketData.calls.shouldBeEmpty()
            ports.internationalMarketData.calls.shouldBeEmpty()
        }
    }

    test("aggregated profile lists the fields of secondary sources; meta is the default source's") {
        routeTest(config = aggregatingConfig()) { ports ->
            val saved = ports.savedProfile()
            ports.listedAhold()
            ports.cachedFinnhubProfile()

            val body = client.get("/profiles/${saved.id}/companies/AD.AS/profile?source=aggregated").json()

            body.getValue("meta").jsonObject["source"] shouldBe JsonPrimitive("eodhd")
            body.getValue("meta").jsonObject["status"] shouldBe JsonPrimitive("NOT_SUPPORTED")
            body.getValue("profile").jsonObject["sector"] shouldBe JsonPrimitive("Retail")
            body.getValue("profile").jsonObject["name"] shouldBe JsonPrimitive("AD")
            body["fieldSources"] shouldBe JsonObject(
                listOf("country", "currency", "sector", "marketCapitalization").associateWith { JsonPrimitive("finnhub") },
            )
            ports.marketData.calls.shouldBeEmpty()
        }
    }

    context("aggregated data of other tabs is a bad request") {
        withData("dividends", "balance-sheet") { tab ->
            routeTest(config = aggregatingConfig()) { ports ->
                val saved = ports.savedProfile()
                ports.listedAhold()

                client.get("/profiles/${saved.id}/companies/AD.AS/$tab?source=aggregated").shouldBeProblem(400)
            }
        }
    }

    test("watchlist indicators come from the cache of a secondary source; the statuses stay the default source's") {
        routeTest(config = aggregatingConfig()) { ports ->
            val saved = ports.savedProfile(watchlist = listOf("AD.AS"))
            ports.listedAhold()
            ports.cachedEodhdQuote(30.0)
            ports.cachedFinnhubRatios(RatioCode.ROE to 25.0)

            val item = client.get("/profiles/${saved.id}/watchlist/market-data?symbols=AD.AS").json()
                .getValue("items").jsonArray.single().jsonObject

            item["status"] shouldBe JsonPrimitive("CACHED")
            item["indicatorsStatus"] shouldBe JsonPrimitive("NOT_SUPPORTED")
            item.getValue("quote").jsonObject["source"] shouldBe JsonPrimitive("eodhd")
            item.getValue("indicators").jsonArray.map { it.jsonObject["ratioCode"] } shouldBe listOf(JsonPrimitive("ROE"))
            ports.marketData.calls.shouldBeEmpty()
        }
    }
})
