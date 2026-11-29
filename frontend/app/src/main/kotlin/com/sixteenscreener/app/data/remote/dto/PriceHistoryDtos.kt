package com.sixteenscreener.app.data.remote.dto

import com.sixteenscreener.app.domain.model.PriceHistory
import com.sixteenscreener.app.domain.model.PriceHistoryEntry
import com.sixteenscreener.app.domain.model.SourceId
import kotlinx.serialization.Serializable
import java.time.LocalDate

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

fun PriceHistoryResponseDto.toDomain() = PriceHistory(
    source = SourceId(source),
    from = LocalDate.parse(from),
    to = LocalDate.parse(to),
    entries = entries
        .map { PriceHistoryEntry(date = LocalDate.parse(it.date), price = it.price, currency = it.currency) }
        .sortedByDescending { it.date },
)
