package com.sixteenscreener.app.domain

import com.sixteenscreener.app.domain.model.Quote
import com.sixteenscreener.app.domain.model.SourceDataMeta
import com.sixteenscreener.app.domain.model.SourceId
import com.sixteenscreener.app.domain.model.SourceOption

/** Secondary sources of aggregated data on the detailed screen tabs (ADR-091). */
object SecondarySources {
    /** Source of [quote] when it is taken from another source than the one [meta] describes; `null` for the primary source's quote. */
    fun ofQuote(quote: Quote, meta: SourceDataMeta): SourceId? = quote.source?.takeIf { it != meta.source }

    /** Name of [source] among the dropdown [options] of the tab; the source id when it is not one of them. */
    fun nameOf(source: SourceId, options: List<SourceOption>): String = options.firstOrNull { it.id == source }?.name ?: source.value
}
