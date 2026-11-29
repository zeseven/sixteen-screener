package com.sixteenscreener.domain.service

import com.sixteenscreener.domain.model.Capability
import com.sixteenscreener.domain.model.DefaultSources
import com.sixteenscreener.domain.model.ResourceNotFoundException
import com.sixteenscreener.domain.model.SourceId
import com.sixteenscreener.domain.model.SourceRole
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.datatest.withData
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

private val TIINGO = SourceId.of("tiingo")

private val defaults = DefaultSources(search = FINNHUB, us = FINNHUB, international = EODHD)

private val capabilities = mapOf(
    FINNHUB to setOf(Capability.SEARCH, Capability.QUOTE, Capability.RATIOS, Capability.BALANCE_SHEET),
    SEC_EDGAR to setOf(Capability.BALANCE_SHEET),
    EODHD to setOf(Capability.QUOTE, Capability.DIVIDENDS),
    TIINGO to setOf(Capability.QUOTE, Capability.BALANCE_SHEET),
)

private val roles = mapOf(
    FINNHUB to setOf(SourceRole.SEARCH, SourceRole.US),
    SEC_EDGAR to emptySet(),
    EODHD to setOf(SourceRole.INTERNATIONAL),
    TIINGO to setOf(SourceRole.US, SourceRole.INTERNATIONAL),
)

private val catalog = SourceCatalog(defaults, capabilities, roles, manualOnlySources = setOf(EODHD))

class SourceCatalogTest : FunSpec({

    test("capabilities are checked per source") {
        catalog.supports(FINNHUB, Capability.QUOTE) shouldBe true
        catalog.supports(FINNHUB, Capability.DIVIDENDS) shouldBe false
        catalog.supports(SEC_EDGAR, Capability.BALANCE_SHEET) shouldBe true
        catalog.supports(SourceId.of("fmp"), Capability.QUOTE) shouldBe false
    }

    test("the default source of each role is the configured one") {
        catalog.defaultSourceOf(SourceRole.SEARCH) shouldBe FINNHUB
        catalog.defaultSourceOf(SourceRole.US) shouldBe FINNHUB
        catalog.defaultSourceOf(SourceRole.INTERNATIONAL) shouldBe EODHD
    }

    test("automatic requests are on unless the source is manual only") {
        catalog.automaticRequests(FINNHUB) shouldBe true
        catalog.automaticRequests(EODHD) shouldBe false
        catalog.automaticRequests(SourceId.of("fmp")) shouldBe true
    }

    test("roles of a source; an unknown source has none") {
        catalog.rolesOf(TIINGO) shouldBe setOf(SourceRole.US, SourceRole.INTERNATIONAL)
        catalog.rolesOf(SEC_EDGAR) shouldBe emptySet()
        catalog.rolesOf(SourceId.of("fmp")) shouldBe emptySet()
    }

    context("whether a source serves a role") {
        data class Case(val source: SourceId, val role: SourceRole, val capability: Capability, val serves: Boolean)

        withData(
            nameFn = { "${it.source} for ${it.role} ${it.capability}: ${it.serves}" },
            Case(FINNHUB, SourceRole.US, Capability.QUOTE, serves = true),
            Case(FINNHUB, SourceRole.INTERNATIONAL, Capability.QUOTE, serves = false),
            Case(EODHD, SourceRole.INTERNATIONAL, Capability.DIVIDENDS, serves = true),
            Case(EODHD, SourceRole.US, Capability.QUOTE, serves = false),
            Case(TIINGO, SourceRole.US, Capability.QUOTE, serves = true),
            Case(TIINGO, SourceRole.INTERNATIONAL, Capability.QUOTE, serves = true),
            Case(SEC_EDGAR, SourceRole.US, Capability.BALANCE_SHEET, serves = true),
            Case(SEC_EDGAR, SourceRole.INTERNATIONAL, Capability.BALANCE_SHEET, serves = false),
            Case(SEC_EDGAR, SourceRole.US, Capability.QUOTE, serves = false),
            Case(SourceId.of("fmp"), SourceRole.US, Capability.QUOTE, serves = false),
        ) { case ->
            catalog.serves(case.source, case.role, case.capability) shouldBe case.serves
        }
    }

    test("the default source of the role is selected when no source is requested") {
        catalog.selectSource(null, SourceRole.US) shouldBe FINNHUB
        catalog.selectSource(null, SourceRole.INTERNATIONAL) shouldBe EODHD
    }

    test("a requested source wins over the default, even when it doesn't serve the role") {
        catalog.selectSource(SEC_EDGAR, SourceRole.US) shouldBe SEC_EDGAR
        catalog.selectSource(FINNHUB, SourceRole.INTERNATIONAL) shouldBe FINNHUB
    }

    test("an unknown requested source is not found") {
        shouldThrow<ResourceNotFoundException> { catalog.selectSource(SourceId.of("fmp"), SourceRole.US) }
    }

    test("a default source must be configured") {
        shouldThrow<IllegalArgumentException> {
            SourceCatalog(defaults.copy(international = SourceId.of("fmp")), capabilities, roles)
        }.message shouldContain "INTERNATIONAL"
    }

    test("a default source must serve its role") {
        shouldThrow<IllegalArgumentException> {
            SourceCatalog(defaults.copy(search = EODHD), capabilities, roles)
        }.message shouldContain "SEARCH"
    }

    context("options of a detailed screen tab") {
        val yahoo = SourceId.of("yahoo")
        val fmp = SourceId.of("fmp")
        val ordered = SourceCatalog(
            defaults,
            mapOf(
                yahoo to setOf(Capability.QUOTE, Capability.RATIOS, Capability.COMPANY_PROFILE),
                FINNHUB to setOf(Capability.SEARCH, Capability.QUOTE, Capability.RATIOS),
                TIINGO to setOf(Capability.QUOTE),
                EODHD to setOf(Capability.QUOTE, Capability.DIVIDENDS),
                fmp to setOf(Capability.RATIOS, Capability.COMPANY_PROFILE),
            ),
            mapOf(
                yahoo to setOf(SourceRole.US, SourceRole.INTERNATIONAL),
                FINNHUB to setOf(SourceRole.SEARCH, SourceRole.US),
                TIINGO to setOf(SourceRole.US, SourceRole.INTERNATIONAL),
                EODHD to setOf(SourceRole.INTERNATIONAL),
                fmp to setOf(SourceRole.US),
            ),
        )

        test("the default source first, then configuration order, Yahoo Finance last") {
            ordered.options(SourceRole.US, setOf(Capability.QUOTE, Capability.RATIOS)) shouldBe listOf(FINNHUB, TIINGO, fmp, yahoo)
            ordered.options(SourceRole.INTERNATIONAL, setOf(Capability.QUOTE, Capability.RATIOS)) shouldBe listOf(EODHD, TIINGO, yahoo)
        }

        test("a default source without the data is not an option") {
            ordered.options(SourceRole.INTERNATIONAL, setOf(Capability.COMPANY_PROFILE)) shouldBe listOf(yahoo)
            ordered.options(SourceRole.US, setOf(Capability.COMPANY_PROFILE)) shouldBe listOf(fmp, yahoo)
        }

        test("no source provides the data") {
            ordered.options(SourceRole.US, setOf(Capability.BALANCE_SHEET)) shouldBe emptyList()
        }
    }

    context("secondary sources of aggregated data") {
        val yahoo = SourceId.of("yahoo")
        val fmp = SourceId.of("fmp")
        val alphaVantage = SourceId.of("alpha-vantage")
        val all = setOf(SourceRole.US, SourceRole.INTERNATIONAL)
        val aggregating = SourceCatalog(
            defaults,
            mapOf(
                yahoo to setOf(Capability.QUOTE, Capability.RATIOS),
                alphaVantage to setOf(Capability.QUOTE, Capability.RATIOS),
                TIINGO to setOf(Capability.QUOTE),
                fmp to setOf(Capability.QUOTE, Capability.RATIOS),
                EODHD to setOf(Capability.QUOTE, Capability.DIVIDENDS),
                FINNHUB to setOf(Capability.SEARCH, Capability.QUOTE, Capability.RATIOS),
                SEC_EDGAR to setOf(Capability.BALANCE_SHEET),
                SourceId.of("logoapi") to setOf(Capability.LOGO),
            ),
            mapOf(
                yahoo to all,
                alphaVantage to all,
                TIINGO to all,
                fmp to setOf(SourceRole.US),
                EODHD to setOf(SourceRole.INTERNATIONAL),
                FINNHUB to setOf(SourceRole.SEARCH, SourceRole.US),
                SEC_EDGAR to emptySet(),
                SourceId.of("logoapi") to emptySet(),
            ),
        )

        test("the fixed aggregation order regardless of the configuration order, without the default source") {
            aggregating.secondarySources(SourceRole.US, setOf(Capability.QUOTE)) shouldBe listOf(fmp, TIINGO, alphaVantage, yahoo)
            aggregating.secondarySources(SourceRole.INTERNATIONAL, setOf(Capability.QUOTE)) shouldBe listOf(TIINGO, alphaVantage, yahoo)
        }

        test("only sources serving the role and providing the data") {
            aggregating.secondarySources(SourceRole.INTERNATIONAL, setOf(Capability.RATIOS)) shouldBe listOf(alphaVantage, yahoo)
            aggregating.secondarySources(SourceRole.US, setOf(Capability.DIVIDENDS)) shouldBe emptyList()
        }

        test("sources providing any of the capabilities") {
            aggregating.secondarySources(SourceRole.INTERNATIONAL, setOf(Capability.QUOTE, Capability.DIVIDENDS)) shouldBe
                listOf(TIINGO, alphaVantage, yahoo)
            aggregating.secondarySources(SourceRole.US, setOf(Capability.RATIOS, Capability.DIVIDENDS)) shouldBe
                listOf(fmp, alphaVantage, yahoo)
        }

        test("SEC EDGAR and logo sources are never secondary sources") {
            aggregating.secondarySources(SourceRole.US, setOf(Capability.BALANCE_SHEET)) shouldBe emptyList()
            aggregating.secondarySources(SourceRole.US, setOf(Capability.LOGO)) shouldBe emptyList()
        }

        test("unconfigured sources of the aggregation order are skipped") {
            catalog.secondarySources(SourceRole.US, setOf(Capability.QUOTE)) shouldBe listOf(TIINGO)
        }
    }
})
