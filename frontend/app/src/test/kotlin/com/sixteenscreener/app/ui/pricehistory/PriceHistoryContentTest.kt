package com.sixteenscreener.app.ui.pricehistory

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.sixteenscreener.app.domain.model.ApiError
import com.sixteenscreener.app.domain.model.PriceHistory
import com.sixteenscreener.app.domain.model.PriceHistoryEntry
import com.sixteenscreener.app.domain.model.SourceId
import com.sixteenscreener.app.testing.AccessibilityMatchers.isPoliteLiveRegion
import com.sixteenscreener.app.ui.theme.SixteenTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class PriceHistoryContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val from = LocalDate.of(2026, 10, 30)
    private val to = LocalDate.of(2026, 11, 29)
    private val newest = PriceHistoryEntry(LocalDate.of(2026, 11, 27), 189.84, "USD")
    private val middle = PriceHistoryEntry(LocalDate.of(2026, 11, 14), 1234.5, "USD")
    private val oldest = PriceHistoryEntry(LocalDate.of(2026, 11, 2), 181.2, "USD")
    private val history = PriceHistory(SourceId.FINNHUB, from, to, listOf(newest, middle, oldest))

    private var uiState by mutableStateOf(PriceHistoryUiState())
    private val events = mutableListOf<String>()

    private fun setContent(state: PriceHistoryUiState) {
        uiState = state
        composeRule.setContent {
            SixteenTheme(dynamicColor = false) {
                PriceHistoryContent(
                    ticker = "AAPL",
                    uiState = uiState,
                    onBack = { events += "back" },
                    onRetry = { events += "retry" },
                    onEntrySelected = {
                        events += "select $it"
                        uiState = uiState.copy(selectedDate = it)
                    },
                )
            }
        }
    }

    private fun rows() = composeRule.onAllNodesWithTag(PriceHistoryScreenTags.ROW)

    private fun dates() = composeRule.onAllNodesWithTag(PriceHistoryScreenTags.ROW_DATE, useUnmergedTree = true)

    private fun prices() = composeRule.onAllNodesWithTag(PriceHistoryScreenTags.ROW_PRICE, useUnmergedTree = true)

    @Test
    fun `title names the company`() {
        setContent(PriceHistoryUiState(isLoading = true))

        composeRule.onNodeWithText("AAPL price history").assertIsDisplayed()
        composeRule.onNodeWithTag(PriceHistoryScreenTags.PROGRESS).assertContentDescriptionEquals("Loading price history")
    }

    @Test
    fun `list shows the date and then the formatted price of each entry, newest on top`() {
        setContent(PriceHistoryUiState(history = history))

        rows().assertCountEquals(3)
        dates()[0].assertTextEquals("2026-11-27")
        prices()[0].assertTextEquals("$189.84")
        prices()[1].assertTextEquals("$1,234.50").assertContentDescriptionEquals("1,234.50 USD")
        dates()[2].assertTextEquals("2026-11-02")
    }

    @Test
    fun `nothing is selected initially`() {
        setContent(PriceHistoryUiState(history = history))

        (0 until 3).forEach { rows()[it].assertIsNotSelected() }
    }

    @Test
    fun `tapping a row selects its entry and highlights only that row`() {
        setContent(PriceHistoryUiState(history = history))

        rows()[1].performClick()

        assertEquals(listOf("select 2026-11-14"), events)
        rows()[1].assertIsSelected()
        rows()[0].assertIsNotSelected()
        rows()[2].assertIsNotSelected()
    }

    @Test
    fun `tapping the graph selects the entry of the nearest date`() {
        setContent(PriceHistoryUiState(history = history))

        composeRule.onNodeWithTag(PriceHistoryGraphTags.GRAPH).performTouchInput { click(Offset(0f, centerY)) }
        composeRule.onNodeWithTag(PriceHistoryGraphTags.GRAPH).performTouchInput { click(Offset(width - 1f, centerY)) }
        composeRule.onNodeWithTag(PriceHistoryGraphTags.GRAPH).performTouchInput { click(center) }

        assertEquals(listOf("select 2026-11-02", "select 2026-11-27", "select 2026-11-14"), events)
        rows()[1].assertIsSelected()
    }

    @Test
    fun `list scrolls to an entry selected on the graph`() {
        val entries = (0L until 30L).map { PriceHistoryEntry(to.minusDays(it), 100.0 + it, "USD") }
        setContent(PriceHistoryUiState(history = history.copy(entries = entries)))
        composeRule.onNodeWithText("2026-10-31", useUnmergedTree = true).assertDoesNotExist()

        composeRule.onNodeWithTag(PriceHistoryGraphTags.GRAPH).performTouchInput { click(Offset(0f, centerY)) }

        assertEquals(listOf("select 2026-10-31"), events)
        composeRule.onNodeWithText("2026-10-31", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `graph shows the period and the highest price`() {
        setContent(PriceHistoryUiState(history = history))

        composeRule.onNodeWithTag(PriceHistoryGraphTags.FROM).assertTextEquals("2026-10-30")
        composeRule.onNodeWithTag(PriceHistoryGraphTags.TO).assertTextEquals("2026-11-29")
        composeRule.onNodeWithTag(PriceHistoryGraphTags.MAX_PRICE).assertTextEquals("$1,234.50")
        composeRule.onNodeWithTag(PriceHistoryGraphTags.GRAPH)
            .assertContentDescriptionEquals("Price graph from 2026-10-30 to 2026-11-29, highest price 1,234.50 USD")
    }

    @Test
    fun `a single entry is listed and selectable from anywhere on the graph`() {
        setContent(PriceHistoryUiState(history = history.copy(entries = listOf(middle))))

        rows().assertCountEquals(1)
        composeRule.onNodeWithTag(PriceHistoryGraphTags.GRAPH).performTouchInput { click(Offset(0f, 0f)) }

        assertEquals(listOf("select 2026-11-14"), events)
    }

    @Test
    fun `empty history shows the axes and a message instead of the list`() {
        setContent(PriceHistoryUiState(history = history.copy(entries = emptyList())))

        composeRule.onNodeWithTag(PriceHistoryGraphTags.GRAPH)
            .assertIsDisplayed()
            .assertContentDescriptionEquals("Price graph from 2026-10-30 to 2026-11-29 without prices")
        composeRule.onNodeWithText("No cached prices").assertIsDisplayed()
        composeRule.onNodeWithTag(PriceHistoryScreenTags.LIST).assertDoesNotExist()
        composeRule.onNodeWithTag(PriceHistoryGraphTags.GRAPH).performTouchInput { click(center) }
        assertEquals(emptyList<String>(), events)
    }

    @Test
    fun `zero prices are listed`() {
        setContent(PriceHistoryUiState(history = history.copy(entries = listOf(newest.copy(price = 0.0)))))

        prices()[0].assertTextEquals("$0.00")
    }

    @Test
    fun `failed request shows the error with a retry button`() {
        setContent(PriceHistoryUiState(loadError = ApiError.Network(isTimeout = false)))

        composeRule.onNodeWithText("Cannot reach server. Check connection")
            .assert(isPoliteLiveRegion)
        composeRule.onNodeWithTag(PriceHistoryScreenTags.RETRY).performClick()

        assertEquals(listOf("retry"), events)
        composeRule.onNodeWithTag(PriceHistoryGraphTags.GRAPH).assertDoesNotExist()
    }

    @Test
    fun `back button navigates back`() {
        setContent(PriceHistoryUiState(history = history))

        composeRule.onNodeWithText("AAPL price history").assertExists()
        composeRule.onNodeWithContentDescription("Back").performClick()

        assertEquals(listOf("back"), events)
    }
}
