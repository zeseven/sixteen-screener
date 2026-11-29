package com.sixteenscreener.app.domain

import com.sixteenscreener.app.domain.model.SourceId
import com.sixteenscreener.app.domain.model.SourceOption
import com.sixteenscreener.app.testing.Companies
import com.sixteenscreener.app.testing.CompanyData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SecondarySourcesTest {

    private val yahooId = SourceId("yahoo")
    private val options = listOf(
        SourceOption(SourceId.AGGREGATED, "Aggregated", isDefault = false, automaticRequests = true),
        SourceOption(SourceId.EODHD, "EODHD", isDefault = true, automaticRequests = false),
        SourceOption(yahooId, "Yahoo Finance", isDefault = false, automaticRequests = false),
    )

    @Test
    fun `quote of another source than the meta's is taken from a secondary source`() {
        val quote = Companies.quote().copy(source = yahooId)

        assertEquals(yahooId, SecondarySources.ofQuote(quote, CompanyData.meta(source = SourceId.EODHD)))
    }

    @Test
    fun `quote of the meta's source is not taken from a secondary source`() {
        assertNull(SecondarySources.ofQuote(Companies.quote(), CompanyData.meta(source = SourceId.FINNHUB)))
    }

    @Test
    fun `quote without a source is not taken from a secondary source`() {
        assertNull(SecondarySources.ofQuote(Companies.quote().copy(source = null), CompanyData.meta(source = SourceId.FINNHUB)))
    }

    @Test
    fun `source name is the name of the dropdown option`() {
        assertEquals("Yahoo Finance", SecondarySources.nameOf(yahooId, options))
        assertEquals("EODHD", SecondarySources.nameOf(SourceId.EODHD, options))
    }

    @Test
    fun `source missing from the dropdown options is named by its id`() {
        assertEquals("tiingo", SecondarySources.nameOf(SourceId("tiingo"), options))
    }

    @Test
    fun `source is named by its id without dropdown options`() {
        assertEquals("yahoo", SecondarySources.nameOf(yahooId, emptyList()))
    }
}
