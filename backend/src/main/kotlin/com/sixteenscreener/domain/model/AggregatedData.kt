package com.sixteenscreener.domain.model

/**
 * Quote and ratios of one source contributing to aggregated data (ADR-091).
 *
 * @property source source of the data
 * @property quote latest quote with its status; null when the source has no quote
 * @property ratios ratios of the source, including the dividend yield EODHD contributes; null when it has none
 */
data class PriceAndRatiosPart(
    val source: SourceId,
    val quote: SourceData<QuoteRecord>?,
    val ratios: Ratios?,
)

/**
 * Quote and ratios combined field by field from the primary source and the cached data of secondary sources (ADR-091).
 *
 * @property quote quote of the first source that has one, with the status and fetch time of that source; null when
 * no source has a quote
 * @property ratios ratios of all sources by ratio code in display order, each from the first source with a value
 * (the P/E from the first source with a returned or calculated P/E)
 * @property ratioSources secondary source of each ratio taken from a secondary source; ratios of the primary source
 * and ratios without a value are absent
 * @property indicatorValues ratio values the indicators are calculated from, with the P/E resolved per source
 */
data class AggregatedPriceAndRatios(
    val quote: SourceData<QuoteRecord>?,
    val ratios: Ratios,
    val ratioSources: Map<RatioCode, SourceId>,
    val indicatorValues: Map<RatioCode, Double?>,
)

/**
 * Field of a company profile that aggregated data fills from secondary sources (ADR-091). The identity fields (name,
 * security type) are not aggregated.
 *
 * @property fieldName name of the field in the API
 */
enum class CompanyProfileField(
    val fieldName: String,
    private val valueOf: (CompanyProfile) -> Any?,
    private val copyFrom: (CompanyProfile, CompanyProfile) -> CompanyProfile,
) {
    COUNTRY("country", { it.country }, { to, from -> to.copy(country = from.country) }),
    CURRENCY("currency", { it.currency }, { to, from -> to.copy(currency = from.currency) }),
    SECTOR("sector", { it.sector }, { to, from -> to.copy(sector = from.sector) }),
    INDUSTRY("industry", { it.industry }, { to, from -> to.copy(industry = from.industry) }),
    IPO_DATE("ipoDate", { it.ipoDate }, { to, from -> to.copy(ipoDate = from.ipoDate) }),
    MARKET_CAPITALIZATION(
        "marketCapitalization",
        { it.marketCapitalization },
        { to, from -> to.copy(marketCapitalization = from.marketCapitalization) },
    ),
    SHARES_OUTSTANDING(
        "sharesOutstanding",
        { it.sharesOutstanding },
        { to, from -> to.copy(sharesOutstanding = from.sharesOutstanding) },
    ),
    EMPLOYEES("employees", { it.employees }, { to, from -> to.copy(employees = from.employees) }),
    WEBSITE("website", { it.website }, { to, from -> to.copy(website = from.website) }),
    DESCRIPTION("description", { it.description }, { to, from -> to.copy(description = from.description) }),
    ;

    /** Whether [profile] has a value of this field. */
    fun hasValue(profile: CompanyProfile): Boolean = valueOf(profile) != null

    /** [target] with the value of this field taken from [source]. */
    fun copy(target: CompanyProfile, source: CompanyProfile): CompanyProfile = copyFrom(target, source)
}

/**
 * Company profile combined field by field from the primary source and the cached profiles of secondary sources (ADR-091).
 *
 * @property profile the primary source's profile with the fields it lacks taken from secondary sources; null when no
 * source has a profile value
 * @property fieldSources secondary source of each field taken from a secondary source
 */
data class AggregatedCompanyProfile(
    val profile: CompanyProfile?,
    val fieldSources: Map<CompanyProfileField, SourceId>,
)
