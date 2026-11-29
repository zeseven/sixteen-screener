package com.sixteenscreener.domain.service

import com.sixteenscreener.domain.model.Capability
import com.sixteenscreener.domain.model.ListedSymbol
import com.sixteenscreener.domain.model.RequestTrigger
import com.sixteenscreener.domain.model.SourceId
import com.sixteenscreener.domain.model.Symbol
import com.sixteenscreener.domain.service.CompanyDataFixture.Companion.profileKey
import io.kotest.core.spec.style.FunSpec
import io.kotest.datatest.withData
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import java.time.Duration

private val AAPL = Symbol.of("AAPL")
private val SAP = Symbol.of("SAP.DE")

private fun usFixture() = CompanyDataFixture().apply { listed(listing("AAPL")) }

private fun germanFixture(type: String? = "Common Stock", eodhdProfiles: Boolean = false) =
    CompanyDataFixture(
        internationalCapabilities = if (eodhdProfiles) EODHD_CAPABILITIES + Capability.COMPANY_PROFILE else EODHD_CAPABILITIES,
    ).apply { listed(ListedSymbol(SAP, "SAP SE", "XETR", "EUR", type)) }

private suspend fun CompanyDataFixture.cachedCountry(symbol: String, source: SourceId, country: String?) =
    cached(profileKey(symbol, source), sampleProfile().copy(country = country), age = Duration.ofDays(5))

private suspend fun CompanyDataFixture.homeExchange(symbol: Symbol, source: SourceId? = null) =
    service.companyProfile(profile.id, symbol, source, RequestTrigger.AUTO).homeExchange

class CompanyDataServiceHomeExchangeTest : FunSpec({

    test("the requested source's country wins over the default source's") {
        val f = usFixture()
        f.cachedCountry("AAPL", FINNHUB, "US")
        f.cachedCountry("AAPL", YAHOO, "IE")

        f.homeExchange(AAPL, YAHOO) shouldBe false
        f.homeExchange(AAPL) shouldBe true
    }

    test("without a country of the requested source the default source's country is used") {
        val f = usFixture()
        f.cachedCountry("AAPL", FINNHUB, "US")
        f.cachedCountry("AAPL", YAHOO, null)

        f.homeExchange(AAPL, YAHOO) shouldBe true
    }

    test("the header request of an international company takes the country of a cached secondary profile") {
        val f = germanFixture()
        f.cachedCountry("SAP.DE", YAHOO, "DE")

        val result = f.service.companyProfile(f.profile.id, SAP, source = null, trigger = RequestTrigger.AUTO)

        result.profile.source shouldBe EODHD
        result.profile.data shouldBe null
        result.homeExchange shouldBe true
        result.identity.name shouldBe "SAP SE"
        f.yahoo.calls.shouldBeEmpty()
        f.cache.getAllCalls shouldBe 1
        f.cache.getCalls shouldBe 0
    }

    test("the default source's country comes before the secondary sources'") {
        val f = germanFixture(eodhdProfiles = true)
        f.cachedCountry("SAP.DE", EODHD, "US")
        f.cachedCountry("SAP.DE", YAHOO, "DE")

        f.homeExchange(SAP) shouldBe false
    }

    context("a blank or missing country is skipped") {
        withData(nameFn = { "default country = ${it?.let { c -> "'$c'" }}" }, null, "", "  ") { country ->
            val f = germanFixture(eodhdProfiles = true)
            f.cachedCountry("SAP.DE", EODHD, country)
            f.cachedCountry("SAP.DE", YAHOO, "DE")

            f.homeExchange(SAP) shouldBe true
        }
    }

    test("no source knows the country") {
        val f = germanFixture()

        f.homeExchange(SAP) shouldBe false
    }

    test("a security that is not a stock is never on its home exchange") {
        val f = germanFixture(type = "ETF")
        f.cachedCountry("SAP.DE", YAHOO, "DE")

        f.homeExchange(SAP) shouldBe false
    }

    test("the aggregated profile decides from the same countries") {
        val f = germanFixture()
        f.cachedCountry("SAP.DE", YAHOO, "DE")

        f.homeExchange(SAP, SourceCatalog.AGGREGATED) shouldBe true
        f.yahoo.calls.shouldBeEmpty()
    }
})
