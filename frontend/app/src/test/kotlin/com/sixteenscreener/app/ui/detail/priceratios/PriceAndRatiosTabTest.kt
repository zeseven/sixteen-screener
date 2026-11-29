package com.sixteenscreener.app.ui.detail.priceratios

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.sixteenscreener.app.domain.model.Indicator
import com.sixteenscreener.app.domain.model.IndicatorLevel
import com.sixteenscreener.app.domain.model.PriceAndRatios
import com.sixteenscreener.app.domain.model.Quote
import com.sixteenscreener.app.domain.model.Ratio
import com.sixteenscreener.app.domain.model.RatioUnit
import com.sixteenscreener.app.domain.model.SourceId
import com.sixteenscreener.app.domain.model.SourceOption
import com.sixteenscreener.app.domain.model.Trend
import com.sixteenscreener.app.testing.Companies
import com.sixteenscreener.app.testing.CompanyData
import com.sixteenscreener.app.testing.MutableClock
import com.sixteenscreener.app.ui.component.LocalClock
import com.sixteenscreener.app.ui.detail.SecondarySourceTags
import com.sixteenscreener.app.ui.theme.IndicatorColors
import com.sixteenscreener.app.ui.theme.LightColorScheme
import com.sixteenscreener.app.ui.theme.PriceColors
import com.sixteenscreener.app.ui.theme.SixteenTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PriceAndRatiosTabTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var indicatorColors: IndicatorColors

    private val ratios = listOf(
        Ratio("PE", "P/E", RatioUnit.RATIO, null),
        Ratio("ROE", "Return on equity", RatioUnit.PERCENT, 18.4),
        Ratio("PB", "P/B", RatioUnit.RATIO, 52.3),
        Ratio("EPS", "EPS", RatioUnit.CURRENCY, 6.42),
        Ratio("DIVIDEND_YIELD", "Dividend yield", RatioUnit.PERCENT, 0.5),
    )

    private var secondaryColor = Color.Unspecified
    private lateinit var priceColors: PriceColors

    private val yahooId = SourceId("yahoo")
    private val options = listOf(
        SourceOption(SourceId.AGGREGATED, "Aggregated", isDefault = false, automaticRequests = true),
        SourceOption(SourceId.FINNHUB, "Finnhub", isDefault = true, automaticRequests = true),
        SourceOption(yahooId, "Yahoo Finance", isDefault = false, automaticRequests = false),
    )

    private fun setContent(indicators: List<Indicator>, darkTheme: Boolean = false) =
        setContent(CompanyData.priceAndRatios(ratios = ratios, indicators = indicators), darkTheme)

    private val priceClicks = mutableListOf<Unit>()

    private fun setContent(data: PriceAndRatios, darkTheme: Boolean = false, onPriceClick: (() -> Unit)? = null) = composeRule.setContent {
        SixteenTheme(darkTheme = darkTheme, dynamicColor = false) {
            indicatorColors = SixteenTheme.indicatorColors
            secondaryColor = SixteenTheme.sourceDataColors.secondarySource
            priceColors = SixteenTheme.priceColors
            CompositionLocalProvider(LocalClock provides MutableClock(CompanyData.FETCHED_AT)) {
                PriceAndRatiosTab(data, options = options, onPriceClick = onPriceClick)
            }
        }
    }

    private fun aggregated(quote: Quote? = Companies.quote(), indicators: List<Indicator> = emptyList()) = CompanyData.priceAndRatios(
        quote = quote,
        ratios = listOf(
            Ratio("PE", "P/E", RatioUnit.RATIO, 31.2),
            Ratio("PB", "P/B", RatioUnit.RATIO, 7.9, source = yahooId),
            Ratio("ROE", "Return on equity", RatioUnit.PERCENT, 18.4, source = SourceId("tiingo")),
        ),
        indicators = indicators,
    )

    private fun nodes(tag: String) = composeRule.onAllNodesWithTag(tag, useUnmergedTree = true)

    private fun SemanticsNodeInteraction.textColor(): Color {
        val results = mutableListOf<TextLayoutResult>()
        fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        return results.single().layoutInput.style.color
    }

    private fun colorsOf(tag: String) = ratios.indices.map { nodes(tag)[it].textColor() }

    @Test
    fun `percent ratios get the percent suffix`() {
        setContent(emptyList())

        listOf("P/E", "Return on equity, %", "P/B", "EPS", "Dividend yield, %").forEachIndexed { index, name ->
            nodes(PriceAndRatiosTags.RATIO_NAME)[index].assertTextEquals(name)
        }
    }

    @Test
    fun `ratios with an indicator are drawn in its level color, the others in the default color`() {
        setContent(
            listOf(
                Indicator("ROE", "ROE", IndicatorLevel.GOOD),
                Indicator("PB", "P/B", IndicatorLevel.WARNING),
                Indicator("DIVIDEND_YIELD", "DivY", IndicatorLevel.BAD),
            ),
        )

        val expected = listOf(Color.Black, indicatorColors.good, indicatorColors.warning, Color.Black, indicatorColors.bad)
        assertEquals(expected, colorsOf(PriceAndRatiosTags.RATIO_NAME))
        assertEquals(expected, colorsOf(PriceAndRatiosTags.RATIO_VALUE))
    }

    @Test
    fun `a ratio without a value is colored by its indicator`() {
        setContent(listOf(Indicator("PE", "P/E", IndicatorLevel.BAD)))

        nodes(PriceAndRatiosTags.RATIO_VALUE)[0].assertTextEquals("-")
        assertEquals(indicatorColors.bad, nodes(PriceAndRatiosTags.RATIO_NAME)[0].textColor())
        assertEquals(indicatorColors.bad, nodes(PriceAndRatiosTags.RATIO_VALUE)[0].textColor())
    }

    @Test
    fun `indicator colors follow the dark theme`() {
        setContent(listOf(Indicator("PB", "P/B", IndicatorLevel.WARNING)), darkTheme = true)

        assertEquals(indicatorColors.warning, nodes(PriceAndRatiosTags.RATIO_NAME)[2].textColor())
        assertEquals(Color.White, nodes(PriceAndRatiosTags.RATIO_NAME)[0].textColor())
    }

    @Test
    fun `colored ratios announce the indicator level`() {
        setContent(listOf(Indicator("ROE", "ROE", IndicatorLevel.GOOD)))

        composeRule.onAllNodesWithTag(PriceAndRatiosTags.RATIO)[1]
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "good"))
        composeRule.onAllNodesWithTag(PriceAndRatiosTags.RATIO)[0]
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
    }

    @Test
    fun `ratios of a secondary source have a pale name and value, ratios of the default source keep the default color`() {
        setContent(aggregated())

        assertEquals(listOf(Color.Black, secondaryColor, secondaryColor), (0..2).map { nodes(PriceAndRatiosTags.RATIO_NAME)[it].textColor() })
        assertEquals(listOf(Color.Black, secondaryColor, secondaryColor), (0..2).map { nodes(PriceAndRatiosTags.RATIO_VALUE)[it].textColor() })
    }

    @Test
    fun `ratio of a secondary source colored by its indicator keeps the indicator color for its value and has a pale name`() {
        setContent(aggregated(indicators = listOf(Indicator("PB", "P/B", IndicatorLevel.BAD), Indicator("ROE", "ROE", IndicatorLevel.NEUTRAL))))

        assertEquals(secondaryColor, nodes(PriceAndRatiosTags.RATIO_NAME)[1].textColor())
        assertEquals(indicatorColors.bad, nodes(PriceAndRatiosTags.RATIO_VALUE)[1].textColor())
        assertEquals(secondaryColor, nodes(PriceAndRatiosTags.RATIO_NAME)[2].textColor())
        assertEquals(secondaryColor, nodes(PriceAndRatiosTags.RATIO_VALUE)[2].textColor())
    }

    @Test
    fun `ratios of a secondary source use the dark theme pale color`() {
        setContent(aggregated(), darkTheme = true)

        assertEquals(secondaryColor, nodes(PriceAndRatiosTags.RATIO_NAME)[1].textColor())
        assertEquals(Color.White, nodes(PriceAndRatiosTags.RATIO_NAME)[0].textColor())
    }

    @Test
    fun `tapping a ratio of a secondary source shows the name of its source from the dropdown options`() {
        setContent(aggregated())

        composeRule.onAllNodesWithTag(SecondarySourceTags.TOOLTIP, useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithTag(PriceAndRatiosTags.RATIO)[1].performClick()

        composeRule.onNodeWithTag(SecondarySourceTags.TOOLTIP, useUnmergedTree = true).assertTextEquals("Taken from Yahoo Finance")
    }

    @Test
    fun `tapping a ratio of a source missing from the dropdown options shows the source id`() {
        setContent(aggregated())

        composeRule.onAllNodesWithTag(PriceAndRatiosTags.RATIO)[2].performClick()

        composeRule.onNodeWithTag(SecondarySourceTags.TOOLTIP, useUnmergedTree = true).assertTextEquals("Taken from tiingo")
    }

    @Test
    fun `ratios of a secondary source announce their source after the indicator level`() {
        setContent(aggregated(indicators = listOf(Indicator("PB", "P/B", IndicatorLevel.GOOD))))

        composeRule.onAllNodesWithTag(PriceAndRatiosTags.RATIO)[1]
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "good, from Yahoo Finance"))
        composeRule.onAllNodesWithTag(PriceAndRatiosTags.RATIO)[2]
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "from tiingo"))
    }

    @Test
    fun `ratio of the default source has no click action`() {
        setContent(aggregated())

        composeRule.onAllNodesWithTag(PriceAndRatiosTags.RATIO)[0].assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))
    }

    @Test
    fun `quote of a secondary source has a pale price and section title and shows its source on tap`() {
        setContent(aggregated(quote = Companies.quote().copy(source = yahooId)))

        assertEquals(secondaryColor, nodes(PriceAndRatiosTags.PRICE)[0].textColor())
        assertEquals(secondaryColor, nodes(PriceAndRatiosTags.SECTION_TITLE)[0].textColor())
        assertEquals(LightColorScheme.primary, nodes(PriceAndRatiosTags.SECTION_TITLE)[1].textColor())
        composeRule.onNodeWithText("$189.84", useUnmergedTree = true).performClick()

        composeRule.onNodeWithTag(SecondarySourceTags.TOOLTIP, useUnmergedTree = true).assertTextEquals("Taken from Yahoo Finance")
    }

    @Test
    fun `quote of the source the meta describes keeps the trend color`() {
        setContent(aggregated(quote = Companies.quote(trend = Trend.UP)))

        assertEquals(priceColors.up, nodes(PriceAndRatiosTags.PRICE)[0].textColor())
        assertEquals(LightColorScheme.primary, nodes(PriceAndRatiosTags.SECTION_TITLE)[0].textColor())
    }

    @Test
    fun `quote without a source keeps the trend color`() {
        setContent(aggregated(quote = Companies.quote(trend = Trend.DOWN).copy(source = null)))

        assertEquals(priceColors.down, nodes(PriceAndRatiosTags.PRICE)[0].textColor())
    }

    @Test
    fun `tapping the price opens the price history`() {
        setContent(CompanyData.priceAndRatios(ratios = ratios), onPriceClick = { priceClicks += Unit })

        composeRule.onNodeWithTag(PriceAndRatiosTags.PRICE, useUnmergedTree = true).performClick()

        assertEquals(1, priceClicks.size)
        composeRule.onNodeWithTag(PriceAndRatiosTags.PRICE_LINE).assert(
            SemanticsMatcher("price history click label") { it.config.getOrNull(SemanticsActions.OnClick)?.label == "Show price history" },
        )
    }

    @Test
    fun `a missing price is not clickable`() {
        setContent(CompanyData.priceAndRatios(quote = null, ratios = ratios), onPriceClick = { priceClicks += Unit })

        composeRule.onNodeWithTag(PriceAndRatiosTags.PRICE_LINE).assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))
        composeRule.onNodeWithTag(PriceAndRatiosTags.PRICE, useUnmergedTree = true).performClick()

        assertEquals(0, priceClicks.size)
    }

    @Test
    fun `tapping the price of a secondary source opens the price history and its title still shows the source`() {
        setContent(aggregated(quote = Companies.quote().copy(source = yahooId)), onPriceClick = { priceClicks += Unit })

        composeRule.onNodeWithText("$189.84", useUnmergedTree = true).performClick()
        assertEquals(1, priceClicks.size)
        composeRule.onNodeWithTag(SecondarySourceTags.TOOLTIP, useUnmergedTree = true).assertDoesNotExist()

        nodes(PriceAndRatiosTags.SECTION_TITLE)[0].performClick()
        composeRule.onNodeWithTag(SecondarySourceTags.TOOLTIP, useUnmergedTree = true).assertTextEquals("Taken from Yahoo Finance")
        assertEquals(1, priceClicks.size)
    }
}
