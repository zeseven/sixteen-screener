package com.sixteenscreener.domain.service

import com.sixteenscreener.domain.model.CompanyProfileField
import com.sixteenscreener.domain.model.DataStatus
import com.sixteenscreener.domain.model.PriceAndRatiosPart
import com.sixteenscreener.domain.model.Quote
import com.sixteenscreener.domain.model.QuoteRecord
import com.sixteenscreener.domain.model.Ratio
import com.sixteenscreener.domain.model.RatioCode
import com.sixteenscreener.domain.model.Ratios
import com.sixteenscreener.domain.model.SourceData
import com.sixteenscreener.domain.model.SourceId
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import java.time.Instant
import java.time.LocalDate

private val TIINGO = SourceId.of("tiingo")
private val FETCHED_AT: Instant = Instant.parse("2026-11-29T10:00:00Z")

private fun quote(source: SourceId, price: Double?) =
    SourceData(
        source = source,
        status = if (price == null) DataStatus.NOT_SUPPORTED else DataStatus.CACHED,
        data = price?.let { QuoteRecord(Quote(it, "USD"), LocalDate.parse("2026-11-28"), previousPrice = null) },
        fetchedAt = price?.let { FETCHED_AT },
    )

private fun ratios(vararg values: Pair<RatioCode, Double?>) = Ratios(values.map { (code, value) -> Ratio(code, value) })

private fun part(source: SourceId, price: Double? = null, ratios: Ratios? = null) =
    PriceAndRatiosPart(source, quote(source, price), ratios)

class DataAggregatorTest : FunSpec({

    context("price and ratios") {
        test("each ratio comes from the first source with a value; secondary values are marked") {
            val aggregated = DataAggregator.priceAndRatios(
                listOf(
                    part(FINNHUB, 100.0, ratios(RatioCode.PE to 20.0, RatioCode.ROE to null)),
                    part(TIINGO, 101.0, ratios(RatioCode.ROE to 15.0, RatioCode.BETA to 1.1)),
                    part(YAHOO, 102.0, ratios(RatioCode.ROE to 99.0, RatioCode.BETA to 9.9, RatioCode.ROA to 4.0)),
                ),
            )

            aggregated.ratios.items shouldContainExactly listOf(
                Ratio(RatioCode.PE, 20.0),
                Ratio(RatioCode.ROE, 15.0),
                Ratio(RatioCode.ROA, 4.0),
                Ratio(RatioCode.BETA, 1.1),
            )
            aggregated.ratioSources shouldBe mapOf(RatioCode.ROE to TIINGO, RatioCode.BETA to TIINGO, RatioCode.ROA to YAHOO)
        }

        test("a ratio without a value in any source stays without a value and unmarked") {
            val aggregated = DataAggregator.priceAndRatios(
                listOf(part(FINNHUB, 100.0, ratios(RatioCode.ROE to null)), part(YAHOO, null, ratios(RatioCode.ROE to null))),
            )

            aggregated.ratios.items shouldContainExactly listOf(Ratio(RatioCode.ROE, null))
            aggregated.ratioSources.shouldBeEmpty()
        }

        test("the primary source's quote wins") {
            val aggregated = DataAggregator.priceAndRatios(listOf(part(FINNHUB, 100.0), part(YAHOO, 102.0)))

            aggregated.quote shouldBe quote(FINNHUB, 100.0)
        }

        test("without a primary quote the first secondary quote is taken with its source") {
            val aggregated = DataAggregator.priceAndRatios(listOf(part(FINNHUB), part(TIINGO), part(YAHOO, 102.0)))

            aggregated.quote shouldBe quote(YAHOO, 102.0)
        }

        test("no source has a quote") {
            DataAggregator.priceAndRatios(listOf(part(FINNHUB), part(YAHOO))).quote.shouldBeNull()
        }

        test("a null primary takes everything from secondary sources") {
            val aggregated = DataAggregator.priceAndRatios(
                listOf(PriceAndRatiosPart(EODHD, null, null), part(YAHOO, 50.0, ratios(RatioCode.PB to 2.0))),
            )

            aggregated.quote shouldBe quote(YAHOO, 50.0)
            aggregated.ratios.items shouldContainExactly listOf(Ratio(RatioCode.PB, 2.0))
            aggregated.ratioSources shouldBe mapOf(RatioCode.PB to YAHOO)
            aggregated.indicatorValues shouldBe mapOf(RatioCode.PB to 2.0)
        }

        test("no parts") {
            val aggregated = DataAggregator.priceAndRatios(emptyList())

            aggregated.quote.shouldBeNull()
            aggregated.ratios.items.shouldBeEmpty()
            aggregated.indicatorValues.shouldBeEmpty()
        }

        context("P/E resolved per source") {
            test("a returned P/E of the primary source wins") {
                val aggregated = DataAggregator.priceAndRatios(
                    listOf(part(FINNHUB, 100.0, ratios(RatioCode.PE to 20.0)), part(YAHOO, 100.0, ratios(RatioCode.PE to 30.0))),
                )

                aggregated.indicatorValues[RatioCode.PE] shouldBe 20.0
                aggregated.ratioSources.shouldBeEmpty()
            }

            test("a P/E calculated from the primary source's price and negative EPS wins over a returned secondary P/E") {
                val aggregated = DataAggregator.priceAndRatios(
                    listOf(
                        part(FINNHUB, 100.0, ratios(RatioCode.PE to null, RatioCode.EPS to -4.0)),
                        part(YAHOO, 100.0, ratios(RatioCode.PE to 30.0)),
                    ),
                )

                aggregated.indicatorValues[RatioCode.PE] shouldBe -25.0
                aggregated.ratios.valueOf(RatioCode.PE).shouldBeNull()
                aggregated.ratioSources.shouldBeEmpty()
            }

            test("without a primary P/E the next source's returned P/E is taken") {
                val aggregated = DataAggregator.priceAndRatios(
                    listOf(
                        part(FINNHUB, 100.0, ratios(RatioCode.PE to null, RatioCode.EPS to 5.0)),
                        part(YAHOO, 100.0, ratios(RatioCode.PE to 30.0)),
                    ),
                )

                aggregated.indicatorValues[RatioCode.PE] shouldBe 30.0
                aggregated.ratios.valueOf(RatioCode.PE) shouldBe 30.0
                aggregated.ratioSources shouldBe mapOf(RatioCode.PE to YAHOO)
            }

            test("price and EPS of different sources are never combined") {
                val aggregated = DataAggregator.priceAndRatios(
                    listOf(
                        part(FINNHUB, 100.0, ratios(RatioCode.PE to null)),
                        part(YAHOO, null, ratios(RatioCode.PE to null, RatioCode.EPS to -4.0)),
                    ),
                )

                aggregated.indicatorValues[RatioCode.PE].shouldBeNull()
                aggregated.ratioSources shouldBe mapOf(RatioCode.EPS to YAHOO)
            }

            test("a secondary source's own price and negative EPS make its calculated P/E") {
                val aggregated = DataAggregator.priceAndRatios(
                    listOf(
                        part(FINNHUB, 100.0, ratios(RatioCode.PE to null)),
                        part(YAHOO, 50.0, ratios(RatioCode.PE to null, RatioCode.EPS to -5.0)),
                    ),
                )

                aggregated.indicatorValues[RatioCode.PE] shouldBe -10.0
                aggregated.ratios.valueOf(RatioCode.PE).shouldBeNull()
                aggregated.ratioSources shouldBe mapOf(RatioCode.PE to YAHOO, RatioCode.EPS to YAHOO)
            }
        }
    }

    context("dividend yield") {
        test("the yield fills a missing dividend yield ratio") {
            DataAggregator.withDividendYield(null, 2.5) shouldBe ratios(RatioCode.DIVIDEND_YIELD to 2.5)
            DataAggregator.withDividendYield(ratios(RatioCode.PE to 10.0, RatioCode.DIVIDEND_YIELD to null), 2.5) shouldBe
                ratios(RatioCode.PE to 10.0, RatioCode.DIVIDEND_YIELD to 2.5)
        }

        test("a returned dividend yield is kept") {
            val returned = ratios(RatioCode.DIVIDEND_YIELD to 1.0)

            DataAggregator.withDividendYield(returned, 2.5) shouldBe returned
        }

        test("without a yield the ratios are unchanged") {
            DataAggregator.withDividendYield(null, null).shouldBeNull()
            DataAggregator.withDividendYield(ratios(RatioCode.PE to 10.0), null) shouldBe ratios(RatioCode.PE to 10.0)
        }
    }

    context("company profile") {
        test("fields the primary profile lacks come from the first secondary profile with a value") {
            val primary = sampleProfile().copy(employees = null, description = null, sector = null)
            val tiingo = sampleProfile(name = "Tiingo name").copy(employees = 100, description = null, sector = "Tech")
            val yahoo = sampleProfile(name = "Yahoo name").copy(employees = 200, description = "Makes phones")

            val aggregated = DataAggregator.companyProfile(primary, listOf(TIINGO to tiingo, YAHOO to yahoo))

            aggregated.profile shouldBe primary.copy(employees = 100, description = "Makes phones", sector = "Tech")
            aggregated.fieldSources shouldBe mapOf(
                CompanyProfileField.SECTOR to TIINGO,
                CompanyProfileField.EMPLOYEES to TIINGO,
                CompanyProfileField.DESCRIPTION to YAHOO,
            )
        }

        test("identity fields are never taken from a secondary profile") {
            val primary = sampleProfile().copy(name = null, securityType = null)
            val yahoo = sampleProfile(name = "Yahoo name").copy(securityType = "Equity")

            val aggregated = DataAggregator.companyProfile(primary, listOf(YAHOO to yahoo))

            aggregated.profile?.name.shouldBeNull()
            aggregated.profile?.securityType.shouldBeNull()
        }

        test("without a primary profile the fields of secondary profiles make the profile") {
            val yahoo = sampleProfile(name = "Yahoo name").copy(securityType = "Equity", logoUrl = "https://logo")

            val aggregated = DataAggregator.companyProfile(null, listOf(YAHOO to yahoo))

            aggregated.profile shouldBe yahoo.copy(name = null, securityType = null, logoUrl = null)
            aggregated.fieldSources.keys shouldBe CompanyProfileField.entries.filter { it.hasValue(yahoo) }.toSet()
            aggregated.fieldSources.values.toSet() shouldBe setOf(YAHOO)
        }

        test("no profile in any source") {
            val aggregated = DataAggregator.companyProfile(null, emptyList())

            aggregated.profile.shouldBeNull()
            aggregated.fieldSources.shouldBeEmpty()
        }

        test("a primary profile without secondary profiles is unchanged") {
            val aggregated = DataAggregator.companyProfile(sampleProfile(), emptyList())

            aggregated.profile shouldBe sampleProfile()
            aggregated.fieldSources.shouldBeEmpty()
        }
    }

    context("profile field names are those of the API") {
        test("field names") {
            CompanyProfileField.entries.map { it.fieldName } shouldContainExactly listOf(
                "country",
                "currency",
                "sector",
                "industry",
                "ipoDate",
                "marketCapitalization",
                "sharesOutstanding",
                "employees",
                "website",
                "description",
            )
        }
    }
})
