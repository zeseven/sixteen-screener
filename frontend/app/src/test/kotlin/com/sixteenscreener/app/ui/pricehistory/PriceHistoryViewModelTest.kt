package com.sixteenscreener.app.ui.pricehistory

import com.sixteenscreener.app.data.repository.DefaultCompanyRepository
import com.sixteenscreener.app.domain.model.ActiveProfile
import com.sixteenscreener.app.domain.model.ApiError
import com.sixteenscreener.app.domain.model.ApiResult
import com.sixteenscreener.app.domain.model.PriceHistory
import com.sixteenscreener.app.domain.model.PriceHistoryEntry
import com.sixteenscreener.app.domain.model.ProfileId
import com.sixteenscreener.app.domain.model.SourceId
import com.sixteenscreener.app.domain.model.Symbol
import com.sixteenscreener.app.testing.FakeApiClient
import com.sixteenscreener.app.testing.FakeProfileRepository
import com.sixteenscreener.app.testing.MainDispatcherRule
import com.sixteenscreener.app.ui.navigation.PriceHistoryRoute
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

class PriceHistoryViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val apiClient = FakeApiClient()
    private val profileRepository = FakeProfileRepository(ActiveProfile(ProfileId("p1"), "Viktor"))
    private val repository = DefaultCompanyRepository(apiClient, profileRepository)

    private val newest = PriceHistoryEntry(LocalDate.of(2026, 11, 27), 189.84, "USD")
    private val oldest = PriceHistoryEntry(LocalDate.of(2026, 11, 20), 181.2, "USD")
    private val history = PriceHistory(SourceId.FINNHUB, LocalDate.of(2026, 10, 30), LocalDate.of(2026, 11, 29), listOf(newest, oldest))

    private fun viewModel() = PriceHistoryViewModel(PriceHistoryRoute(Symbol("AAPL"), "AAPL"), repository)

    @Test
    fun `opening the screen requests the history of the route's company once`() = runTest {
        val response = CompletableDeferred<ApiResult<PriceHistory>>()
        apiClient.getPriceHistory = { _, _ -> response.await() }

        val viewModel = viewModel()
        assertTrue(viewModel.uiState.value.isLoading)
        viewModel.load()
        assertEquals(listOf("getPriceHistory(p1, AAPL)"), apiClient.calls)

        response.complete(ApiResult.Success(history))
        assertEquals(PriceHistoryUiState(history = history), viewModel.uiState.value)
    }

    @Test
    fun `loaded history is not requested again`() = runTest {
        apiClient.getPriceHistory = { _, _ -> ApiResult.Success(history) }
        val viewModel = viewModel()

        viewModel.load()

        assertEquals(1, apiClient.calls.size)
    }

    @Test
    fun `nothing is selected when the screen opens`() = runTest {
        apiClient.getPriceHistory = { _, _ -> ApiResult.Success(history) }

        assertNull(viewModel().uiState.value.selectedDate)
    }

    @Test
    fun `empty history is loaded without an error`() = runTest {
        val empty = history.copy(entries = emptyList())
        apiClient.getPriceHistory = { _, _ -> ApiResult.Success(empty) }

        assertEquals(PriceHistoryUiState(history = empty), viewModel().uiState.value)
    }

    @Test
    fun `failed request shows the error and retry requests again`() = runTest {
        apiClient.getPriceHistory = { _, _ -> ApiResult.Failure(ApiError.Network(isTimeout = true)) }
        val viewModel = viewModel()

        assertEquals(PriceHistoryUiState(loadError = ApiError.Network(isTimeout = true)), viewModel.uiState.value)

        apiClient.getPriceHistory = { _, _ -> ApiResult.Success(history) }
        viewModel.load()

        assertEquals(PriceHistoryUiState(history = history), viewModel.uiState.value)
        assertEquals(2, apiClient.calls.size)
    }

    @Test
    fun `retry while loading sends no second request`() = runTest {
        val response = CompletableDeferred<ApiResult<PriceHistory>>()
        apiClient.getPriceHistory = { _, _ -> response.await() }
        val viewModel = viewModel()

        viewModel.load()
        viewModel.load()

        assertEquals(1, apiClient.calls.size)
        response.complete(ApiResult.Success(history))
    }

    @Test
    fun `no request without an active profile`() = runTest {
        profileRepository.currentProfile.value = null

        assertEquals(PriceHistoryUiState(loadError = ApiError.NoProfile), viewModel().uiState.value)
        assertTrue(apiClient.calls.isEmpty())
    }

    @Test
    fun `selecting an entry selects its date and another selection replaces it`() = runTest {
        apiClient.getPriceHistory = { _, _ -> ApiResult.Success(history) }
        val viewModel = viewModel()

        viewModel.onEntrySelected(oldest.date)
        assertEquals(oldest.date, viewModel.uiState.value.selectedDate)

        viewModel.onEntrySelected(newest.date)
        assertEquals(newest.date, viewModel.uiState.value.selectedDate)
        assertEquals(1, apiClient.calls.size)
    }

    @Test
    fun `selecting a date without an entry keeps the selection`() = runTest {
        apiClient.getPriceHistory = { _, _ -> ApiResult.Success(history) }
        val viewModel = viewModel()
        viewModel.onEntrySelected(newest.date)

        viewModel.onEntrySelected(LocalDate.of(2026, 11, 21))

        assertEquals(newest.date, viewModel.uiState.value.selectedDate)
    }

    @Test
    fun `nothing can be selected before the history is loaded`() = runTest {
        apiClient.getPriceHistory = { _, _ -> ApiResult.Failure(ApiError.Http(503, null)) }
        val viewModel = viewModel()

        viewModel.onEntrySelected(newest.date)

        assertNull(viewModel.uiState.value.selectedDate)
    }
}
