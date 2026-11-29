package com.sixteenscreener.app.ui.pricehistory

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sixteenscreener.app.data.repository.CompanyRepository
import com.sixteenscreener.app.domain.model.ApiError
import com.sixteenscreener.app.domain.model.ApiResult
import com.sixteenscreener.app.domain.model.PriceHistory
import com.sixteenscreener.app.ui.navigation.PriceHistoryRoute
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

data class PriceHistoryUiState(
    /** Loaded history, `null` until loaded. */
    val history: PriceHistory? = null,
    val isLoading: Boolean = false,
    /** Failure of the last load, `null` after a successful one. */
    val loadError: ApiError? = null,
    /** Market date of the selected entry, `null` while nothing is selected. */
    val selectedDate: LocalDate? = null,
)

/**
 * Price history screen: requests the cached price history once when opened and again only on retry after a failure; the history and
 * the selection are kept only while the screen is open (ADR-093).
 */
@HiltViewModel(assistedFactory = PriceHistoryViewModel.Factory::class)
class PriceHistoryViewModel @AssistedInject constructor(
    @Assisted private val route: PriceHistoryRoute,
    private val companyRepository: CompanyRepository,
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(route: PriceHistoryRoute): PriceHistoryViewModel
    }

    private val state = MutableStateFlow(PriceHistoryUiState())
    private var loadJob: Job? = null

    val uiState: StateFlow<PriceHistoryUiState> = state.asStateFlow()

    init {
        load()
    }

    /** Loads the history unless it is loaded or a load is already running. */
    fun load() {
        if (state.value.history != null || loadJob?.isActive == true) return
        state.update { it.copy(isLoading = true, loadError = null) }
        loadJob = viewModelScope.launch {
            when (val result = companyRepository.getPriceHistory(route.symbol)) {
                is ApiResult.Success -> state.update { it.copy(history = result.value, isLoading = false, loadError = null) }
                is ApiResult.Failure -> state.update { it.copy(isLoading = false, loadError = result.error) }
            }
        }
    }

    /** Selects the entry of [date]; a date without an entry is ignored. */
    fun onEntrySelected(date: LocalDate) {
        val entries = state.value.history?.entries ?: return
        if (entries.any { it.date == date }) state.update { it.copy(selectedDate = date) }
    }
}
