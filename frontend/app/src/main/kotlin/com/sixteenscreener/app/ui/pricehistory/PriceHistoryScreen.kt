package com.sixteenscreener.app.ui.pricehistory

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sixteenscreener.app.R
import com.sixteenscreener.app.domain.NumberFormats
import com.sixteenscreener.app.domain.model.ApiError
import com.sixteenscreener.app.domain.model.PriceHistory
import com.sixteenscreener.app.domain.model.PriceHistoryEntry
import com.sixteenscreener.app.domain.model.SourceId
import com.sixteenscreener.app.ui.component.BackTopAppBar
import com.sixteenscreener.app.ui.component.CenteredMessage
import com.sixteenscreener.app.ui.component.apiErrorMessage
import com.sixteenscreener.app.ui.navigation.PriceHistoryRoute
import com.sixteenscreener.app.ui.theme.SixteenTheme
import java.time.LocalDate

object PriceHistoryScreenTags {
    const val PROGRESS = "price_history_progress"
    const val RETRY = "price_history_retry"
    const val LIST = "price_history_list"
    const val ROW = "price_history_row"
    const val ROW_DATE = "price_history_row_date"
    const val ROW_PRICE = "price_history_row_price"
}

/** Price history screen of the company of [route]; requests the cached prices once when opened. */
@Composable
fun PriceHistoryScreen(
    route: PriceHistoryRoute,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PriceHistoryViewModel = hiltViewModel<PriceHistoryViewModel, PriceHistoryViewModel.Factory> { factory ->
        factory.create(route)
    },
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    PriceHistoryContent(
        ticker = route.ticker,
        uiState = uiState,
        onBack = onBack,
        onRetry = viewModel::load,
        onEntrySelected = viewModel::onEntrySelected,
        modifier = modifier,
    )
}

/**
 * Graph of the cached prices over the whole period above the list of the prices, newest on top. A tap on the graph or a row selects
 * an entry, highlighted in both; the list scrolls to the selected row. An empty history shows the graph's axes and a message instead
 * of the list.
 */
@Composable
fun PriceHistoryContent(
    ticker: String,
    uiState: PriceHistoryUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onEntrySelected: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = { BackTopAppBar(title = stringResource(R.string.price_history_title, ticker), onBack = onBack) },
    ) { innerPadding ->
        Column(modifier = Modifier.padding(innerPadding)) {
            val history = uiState.history
            when {
                history == null -> uiState.loadError?.let { LoadError(it, onRetry) } ?: Loading()
                else -> {
                    PriceHistoryGraph(history = history, selectedDate = uiState.selectedDate, onEntrySelected = onEntrySelected)
                    HorizontalDivider()
                    if (history.entries.isEmpty()) {
                        CenteredMessage(stringResource(R.string.price_history_empty))
                    } else {
                        PriceList(history.entries, uiState.selectedDate, onEntrySelected)
                    }
                }
            }
        }
    }
}

@Composable
private fun PriceList(entries: List<PriceHistoryEntry>, selectedDate: LocalDate?, onEntrySelected: (LocalDate) -> Unit) {
    val listState = rememberLazyListState()
    LaunchedEffect(selectedDate) {
        val index = entries.indexOfFirst { it.date == selectedDate }
        if (index >= 0) listState.scrollToShow(index)
    }
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize().testTag(PriceHistoryScreenTags.LIST)) {
        items(entries, key = { it.date.toEpochDay() }) { entry ->
            PriceRow(entry, selected = entry.date == selectedDate, onClick = { onEntrySelected(entry.date) })
            HorizontalDivider()
        }
    }
}

/** Scrolls to the item at [index] unless it is already fully visible. */
private suspend fun LazyListState.scrollToShow(index: Int) {
    val info = layoutInfo
    val item = info.visibleItemsInfo.firstOrNull { it.index == index }
    val fullyVisible = item != null && item.offset >= info.viewportStartOffset && item.offset + item.size <= info.viewportEndOffset
    if (!fullyVisible) animateScrollToItem(index)
}

@Composable
private fun PriceRow(entry: PriceHistoryEntry, selected: Boolean, onClick: () -> Unit) {
    val priceDescription = NumberFormats.priceDescription(entry.price, entry.currency)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.Button, onClick = onClick)
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag(PriceHistoryScreenTags.ROW),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        val textColor = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else Color.Unspecified
        Text(
            text = entry.date.toString(),
            style = MaterialTheme.typography.bodyMedium,
            color = textColor,
            modifier = Modifier.testTag(PriceHistoryScreenTags.ROW_DATE),
        )
        Text(
            text = NumberFormats.price(entry.price, entry.currency),
            style = MaterialTheme.typography.bodyMedium,
            color = textColor,
            modifier = Modifier
                .semantics { contentDescription = priceDescription }
                .testTag(PriceHistoryScreenTags.ROW_PRICE),
        )
    }
}

@Composable
private fun LoadError(error: ApiError, onRetry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = apiErrorMessage(error),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        Button(onClick = onRetry, modifier = Modifier.testTag(PriceHistoryScreenTags.RETRY)) {
            Text(stringResource(R.string.price_history_retry))
        }
    }
}

@Composable
private fun Loading() {
    val description = stringResource(R.string.price_history_loading)
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(
            modifier = Modifier
                .semantics { contentDescription = description }
                .testTag(PriceHistoryScreenTags.PROGRESS),
        )
    }
}

private val PreviewHistory = PriceHistory(
    source = SourceId.FINNHUB,
    from = LocalDate.of(2026, 10, 30),
    to = LocalDate.of(2026, 11, 29),
    entries = listOf(
        PriceHistoryEntry(LocalDate.of(2026, 11, 27), 189.84, "USD"),
        PriceHistoryEntry(LocalDate.of(2026, 11, 26), 187.5, "USD"),
        PriceHistoryEntry(LocalDate.of(2026, 11, 20), 181.2, "USD"),
        PriceHistoryEntry(LocalDate.of(2026, 11, 6), 192.05, "USD"),
    ),
)

@Preview(showBackground = true)
@Composable
private fun PriceHistoryContentPreview() {
    SixteenTheme(dynamicColor = false) {
        PriceHistoryContent(
            ticker = "AAPL",
            uiState = PriceHistoryUiState(history = PreviewHistory, selectedDate = LocalDate.of(2026, 11, 20)),
            onBack = {},
            onRetry = {},
            onEntrySelected = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun PriceHistoryContentEmptyPreview() {
    SixteenTheme(dynamicColor = false) {
        PriceHistoryContent(
            ticker = "SAP",
            uiState = PriceHistoryUiState(history = PreviewHistory.copy(entries = emptyList())),
            onBack = {},
            onRetry = {},
            onEntrySelected = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun PriceHistoryContentErrorPreview() {
    SixteenTheme(dynamicColor = false) {
        PriceHistoryContent(
            ticker = "AAPL",
            uiState = PriceHistoryUiState(loadError = ApiError.Network(isTimeout = false)),
            onBack = {},
            onRetry = {},
            onEntrySelected = {},
        )
    }
}
