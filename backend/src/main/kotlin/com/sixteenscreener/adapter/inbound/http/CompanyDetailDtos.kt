package com.sixteenscreener.adapter.inbound.http

import com.sixteenscreener.domain.model.BalanceSheet
import com.sixteenscreener.domain.model.BalanceSheetItem
import com.sixteenscreener.domain.model.BalanceSheetPeriod
import com.sixteenscreener.domain.model.CompanyProfileData
import com.sixteenscreener.domain.model.DataStatus
import com.sixteenscreener.domain.model.Dividend
import com.sixteenscreener.domain.model.DividendsData
import com.sixteenscreener.domain.model.PriceAndRatios
import com.sixteenscreener.domain.model.PriceHistory
import com.sixteenscreener.domain.model.QuoteHistoryEntry
import com.sixteenscreener.domain.model.Ratio
import com.sixteenscreener.domain.model.SourceData
import com.sixteenscreener.domain.model.SourceId
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import java.time.Instant

@Serializable
data class SourceDataMetaDto(
    val source: String,
    val status: String,
    val fetchedAt: String?,
)

@Serializable
data class RatioDto(
    val code: String,
    val name: String,
    val unit: String,
    val value: Double?,
    val source: String?,
)

@Serializable
data class PriceAndRatiosResponseDto(
    val meta: SourceDataMetaDto,
    val quote: QuoteDto?,
    val ratios: List<RatioDto>,
    val indicators: List<IndicatorDto>,
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class BalanceSheetItemDto(
    val concept: String,
    val label: String,
    val value: Double,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val unit: String? = null,
)

@Serializable
data class BalanceSheetPeriodDto(
    val periodEnd: String,
    val fiscalYear: Int,
    val fiscalPeriod: String,
    val filedAt: String?,
    val form: String?,
    val items: List<BalanceSheetItemDto>,
)

@Serializable
data class BalanceSheetResponseDto(
    val meta: SourceDataMetaDto,
    val periods: List<BalanceSheetPeriodDto>,
)

@Serializable
data class CompanyProfileDto(
    val symbol: String,
    val ticker: String,
    val exchange: String,
    val name: String,
    val market: String?,
    val type: String?,
    val stock: Boolean,
    val homeExchange: Boolean,
    val country: String?,
    val currency: String?,
    val sector: String?,
    val industry: String?,
    val ipoDate: String?,
    val marketCapitalization: Double?,
    val sharesOutstanding: Double?,
    val employees: Int?,
    val website: String?,
    val description: String?,
)

@Serializable
data class CompanyProfileResponseDto(
    val meta: SourceDataMetaDto,
    val profile: CompanyProfileDto?,
    val tags: List<TagDto>,
    val fieldSources: Map<String, String>,
)

private fun metaOf(source: SourceId, status: DataStatus, fetchedAt: Instant?) =
    SourceDataMetaDto(source = source.value, status = status.name, fetchedAt = fetchedAt?.toString())

private fun SourceData<*>.toMetaDto() = metaOf(source, status, fetchedAt)

private fun Ratio.toDto(source: SourceId?) = RatioDto(code = code.name, name = name, unit = unit.name, value = value, source = source?.value)

private fun BalanceSheetItem.toDto() = BalanceSheetItemDto(concept = concept, label = label, value = value, unit = unit)

private fun BalanceSheetPeriod.toDto() = BalanceSheetPeriodDto(
    periodEnd = periodEnd.toString(),
    fiscalYear = fiscalYear,
    fiscalPeriod = fiscalPeriod.name,
    filedAt = filedAt?.toString(),
    form = form,
    items = items.map { it.toDto() },
)

fun PriceAndRatios.toDto() = PriceAndRatiosResponseDto(
    meta = metaOf(source, status, fetchedAt),
    quote = if (aggregated != null) aggregated.quote?.toQuoteDto() else quote.toQuoteDto(),
    ratios = aggregated?.let { shown -> shown.ratios.items.map { it.toDto(shown.ratioSources[it.code]) } }
        ?: ratios.data?.items.orEmpty().map { it.toDto(source = null) },
    indicators = indicators.map { it.toDto() },
)

fun SourceData<BalanceSheet>.toDto() = BalanceSheetResponseDto(
    meta = toMetaDto(),
    periods = data?.periods.orEmpty().map { it.toDto() },
)

fun CompanyProfileData.toDto() = CompanyProfileResponseDto(
    meta = profile.toMetaDto(),
    profile = profile.data?.let { data ->
        CompanyProfileDto(
            symbol = identity.symbol.value,
            ticker = identity.ticker,
            exchange = identity.exchange,
            name = identity.name,
            market = identity.market?.name,
            type = identity.type,
            stock = identity.stock,
            homeExchange = homeExchange,
            country = data.country,
            currency = data.currency,
            sector = data.sector,
            industry = data.industry,
            ipoDate = data.ipoDate?.toString(),
            marketCapitalization = data.marketCapitalization,
            sharesOutstanding = data.sharesOutstanding,
            employees = data.employees,
            website = data.website,
            description = data.description,
        )
    },
    tags = tags.map { it.toDto() },
    fieldSources = fieldSources.entries.associate { (field, source) -> field.fieldName to source.value },
)

@Serializable
data class DividendDto(
    val exDate: String,
    val paymentDate: String?,
    val recordDate: String?,
    val declarationDate: String?,
    val amount: Double,
    val currency: String,
)

@Serializable
data class DividendsResponseDto(
    val meta: SourceDataMetaDto,
    val dividendYield: Double?,
    val dividends: List<DividendDto>,
)

private fun Dividend.toDto() = DividendDto(
    exDate = exDate.toString(),
    paymentDate = paymentDate?.toString(),
    recordDate = recordDate?.toString(),
    declarationDate = declarationDate?.toString(),
    amount = amount,
    currency = currency,
)

fun DividendsData.toDto() = DividendsResponseDto(
    meta = dividends.toMetaDto(),
    dividendYield = dividendYield,
    dividends = dividends.data?.items.orEmpty().map { it.toDto() },
)

@Serializable
data class PriceHistoryEntryDto(
    val date: String,
    val price: Double,
    val currency: String,
)

@Serializable
data class PriceHistoryResponseDto(
    val source: String,
    val from: String,
    val to: String,
    val entries: List<PriceHistoryEntryDto>,
)

private fun QuoteHistoryEntry.toDto() = PriceHistoryEntryDto(
    date = marketDate.toString(),
    price = quote.price,
    currency = quote.currency,
)

fun PriceHistory.toDto() = PriceHistoryResponseDto(
    source = source.value,
    from = from.toString(),
    to = to.toString(),
    entries = entries.map { it.toDto() },
)
