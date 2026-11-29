package com.sixteenscreener.domain.service

import com.sixteenscreener.domain.model.AggregatedCompanyProfile
import com.sixteenscreener.domain.model.AggregatedPriceAndRatios
import com.sixteenscreener.domain.model.CompanyProfile
import com.sixteenscreener.domain.model.CompanyProfileField
import com.sixteenscreener.domain.model.PriceAndRatiosPart
import com.sixteenscreener.domain.model.Ratio
import com.sixteenscreener.domain.model.RatioCode
import com.sixteenscreener.domain.model.Ratios
import com.sixteenscreener.domain.model.SourceId

/**
 * Combines data of several sources field by field (ADR-091): a field takes the value of the first source that has one;
 * the first source is the primary one, the others are secondary sources in aggregation order.
 */
object DataAggregator {

    /**
     * Aggregated quote and ratios of [parts], the primary source first. The P/E is resolved per source: the source's
     * returned P/E, otherwise the P/E calculated from its own price and negative EPS (ADR-074), and only then the next
     * source; the shown P/E value is the one the resolving source returned.
     */
    fun priceAndRatios(parts: List<PriceAndRatiosPart>): AggregatedPriceAndRatios {
        val primary = parts.firstOrNull()?.source
        val resolved = parts.map { part ->
            ResolvedPart(part, part.ratios?.let { IndicatorEvaluator.valuesForIndicators(it, part.quote?.data?.quote?.price) }.orEmpty())
        }
        val codes = parts.flatMap { part -> part.ratios?.items.orEmpty().map { it.code } }.toSet().sortedBy { it.ordinal }
        val indicatorCodes = (codes + resolved.flatMap { it.values.keys }).toSet()
        val firstWithValue = indicatorCodes.associateWith { code -> resolved.firstOrNull { it.values[code] != null } }
        return AggregatedPriceAndRatios(
            quote = parts.firstNotNullOfOrNull { part -> part.quote?.takeIf { it.data != null } },
            ratios = Ratios(codes.map { code -> Ratio(code, firstWithValue[code]?.part?.ratios?.valueOf(code)) }),
            ratioSources = codes
                .mapNotNull { code -> firstWithValue[code]?.part?.source?.takeIf { it != primary }?.let { code to it } }
                .toMap(),
            indicatorValues = firstWithValue.mapValues { (code, part) -> part?.values?.get(code) },
        )
    }

    /**
     * [ratios] with [dividendYield] as the `DIVIDEND_YIELD` ratio when they have no value of it; [ratios] unchanged when
     * [dividendYield] is null.
     */
    fun withDividendYield(ratios: Ratios?, dividendYield: Double?): Ratios? {
        if (dividendYield == null || ratios?.valueOf(RatioCode.DIVIDEND_YIELD) != null) return ratios
        val others = ratios?.items.orEmpty().filter { it.code != RatioCode.DIVIDEND_YIELD }
        return Ratios(others + Ratio(RatioCode.DIVIDEND_YIELD, dividendYield))
    }

    /**
     * Aggregated company profile: [primary] (the default source's profile, null when it has none) with each field of
     * [CompanyProfileField] it lacks taken from the first of [secondaries] (in aggregation order) that has a value.
     */
    fun companyProfile(primary: CompanyProfile?, secondaries: List<Pair<SourceId, CompanyProfile>>): AggregatedCompanyProfile {
        val base = primary ?: EMPTY_PROFILE
        val fieldSources = CompanyProfileField.entries
            .filterNot { it.hasValue(base) }
            .mapNotNull { field -> secondaries.firstOrNull { (_, profile) -> field.hasValue(profile) }?.let { field to it } }
        val profile = fieldSources.fold(base) { aggregated, (field, secondary) -> field.copy(aggregated, secondary.second) }
        return AggregatedCompanyProfile(
            profile = profile.takeIf { primary != null || fieldSources.isNotEmpty() },
            fieldSources = fieldSources.associate { (field, secondary) -> field to secondary.first },
        )
    }

    private data class ResolvedPart(val part: PriceAndRatiosPart, val values: Map<RatioCode, Double?>)

    private val EMPTY_PROFILE = CompanyProfile(
        name = null,
        country = null,
        currency = null,
        sector = null,
        industry = null,
        ipoDate = null,
        marketCapitalization = null,
        sharesOutstanding = null,
        employees = null,
        website = null,
        description = null,
    )
}
