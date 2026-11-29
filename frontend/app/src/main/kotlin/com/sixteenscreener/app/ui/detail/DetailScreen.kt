package com.sixteenscreener.app.ui.detail

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sixteenscreener.app.R
import com.sixteenscreener.app.domain.model.Company
import com.sixteenscreener.app.domain.model.Dividends
import com.sixteenscreener.app.domain.model.PriceAndRatios
import com.sixteenscreener.app.domain.model.SourceDataMeta
import com.sixteenscreener.app.domain.model.SourceId
import com.sixteenscreener.app.domain.model.Tag
import com.sixteenscreener.app.domain.model.Symbol
import com.sixteenscreener.app.ui.component.AddToWatchlistButton
import com.sixteenscreener.app.ui.component.BackTopAppBar
import com.sixteenscreener.app.ui.component.CompanyRow
import com.sixteenscreener.app.ui.component.QuotePriceAndCacheIndicator
import com.sixteenscreener.app.ui.component.RemoveFromWatchlistButton
import com.sixteenscreener.app.ui.component.apiErrorMessage
import com.sixteenscreener.app.ui.detail.balancesheet.BalanceSheetGrid
import com.sixteenscreener.app.ui.detail.dividends.DividendsTab
import com.sixteenscreener.app.ui.detail.priceratios.PriceAndRatiosTab
import com.sixteenscreener.app.ui.detail.profile.AddTagDialog
import com.sixteenscreener.app.ui.detail.profile.CompanyProfileTab
import com.sixteenscreener.app.ui.detail.profile.CompanyTagsSection
import com.sixteenscreener.app.ui.navigation.DetailRoute
import com.sixteenscreener.app.ui.tag.TagIconRow
import com.sixteenscreener.app.ui.theme.SixteenTheme

object DetailScreenTags {
    const val REFRESH = "detail_refresh"
    const val HEADER_SYMBOL = "detail_header_symbol"
    const val HEADER_TYPE = "detail_header_type"
    const val COMPANY_PROFILE_CONTENT = "detail_company_profile_content"
}

/** Events of the user tags on the company profile tab. */
data class TagActions(
    val onAddRequested: () -> Unit = {},
    val onAddDismissed: () -> Unit = {},
    val onAdd: (icon: String, text: String) -> Unit = { _, _ -> },
    val onRemove: (Tag) -> Unit = {},
)

/** Detailed screen of a company with the price and ratio, dividends, balance sheet and company profile tabs. */
@Composable
fun DetailScreen(
    route: DetailRoute,
    onBack: () -> Unit,
    onOpenPriceHistory: (symbol: Symbol, ticker: String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DetailViewModel = hiltViewModel<DetailViewModel, DetailViewModel.Factory> { factory -> factory.create(route) },
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    DetailContent(
        uiState = uiState,
        onBack = onBack,
        onRefresh = viewModel::refresh,
        onTabSelected = viewModel::onTabSelected,
        onSourceSelected = viewModel::onSourceSelected,
        onToggleWatchlist = viewModel::onToggleWatchlist,
        onMessageShown = viewModel::onMessageShown,
        onOpenPriceHistory = { onOpenPriceHistory(uiState.symbol, uiState.header?.ticker ?: uiState.symbol.value) },
        tagActions = TagActions(
            onAddRequested = viewModel::onAddTagRequested,
            onAddDismissed = viewModel::onAddTagDismissed,
            onAdd = viewModel::onAddTag,
            onRemove = viewModel::onRemoveTag,
        ),
        modifier = modifier,
    )
}

@Composable
fun DetailContent(
    uiState: DetailUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onTabSelected: (DetailTab) -> Unit,
    onSourceSelected: (DetailTab, SourceId) -> Unit,
    onToggleWatchlist: () -> Unit,
    onMessageShown: (DetailMessage) -> Unit,
    modifier: Modifier = Modifier,
    onOpenPriceHistory: () -> Unit = {},
    tagActions: TagActions = TagActions(),
) {
    val snackbarHostState = remember { SnackbarHostState() }
    DetailMessageSnackbar(uiState.message, snackbarHostState, onMessageShown)
    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            BackTopAppBar(title = uiState.header?.name ?: uiState.symbol.value, onBack = onBack) {
                IconButton(onClick = onRefresh, modifier = Modifier.testTag(DetailScreenTags.REFRESH)) {
                    Icon(painterResource(R.drawable.ic_refresh), contentDescription = stringResource(R.string.detail_refresh))
                }
            }
        },
    ) { innerPadding ->
        Column(modifier = Modifier.padding(innerPadding)) {
            Header(uiState, onToggleWatchlist, onOpenPriceHistory)
            HorizontalDivider()
            DetailTabs(uiState.selectedTab, onTabSelected)
            when (uiState.selectedTab) {
                DetailTab.PRICE_AND_RATIOS -> PriceAndRatiosContent(uiState, onSourceSelected, onOpenPriceHistory)
                DetailTab.DIVIDENDS -> DividendsContent(uiState, onSourceSelected)
                DetailTab.BALANCE_SHEET -> BalanceSheetContent(uiState, onSourceSelected)
                DetailTab.COMPANY_PROFILE -> CompanyProfileContent(uiState, onSourceSelected, tagActions)
            }
        }
    }
}

@Composable
private fun Header(uiState: DetailUiState, onToggleWatchlist: () -> Unit, onOpenPriceHistory: () -> Unit) {
    val header = uiState.header
    if (header == null) {
        Text(
            text = uiState.symbol.value,
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 16.dp)
                .testTag(DetailScreenTags.HEADER_SYMBOL),
        )
        return
    }
    Column {
        CompanyRow(
            company = header,
            onClick = null,
            marketData = { QuotePriceAndCacheIndicator(uiState.headerQuote, onClick = onOpenPriceHistory) },
        ) {
            if (uiState.inWatchlist) {
                RemoveFromWatchlistButton(companyName = header.name, onClick = onToggleWatchlist)
            } else {
                AddToWatchlistButton(companyName = header.name, inWatchlist = false, onClick = onToggleWatchlist)
            }
        }
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SecurityType(company = header, homeExchange = uiState.homeExchange)
            TagIconRow(tags = uiState.tags.tags, modifier = Modifier.weight(1f).padding(start = 8.dp))
        }
    }
}

/** Security type of [company] under the header, in the error color when it is not a stock, with the home exchange mark. */
@Composable
private fun SecurityType(company: Company, homeExchange: Boolean) {
    val type = stringResource(R.string.detail_type, company.type ?: stringResource(R.string.detail_type_unknown))
    Text(
        text = if (homeExchange) stringResource(R.string.detail_type_home_exchange, type) else type,
        style = MaterialTheme.typography.labelSmall,
        color = if (company.stock) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
        modifier = Modifier.testTag(DetailScreenTags.HEADER_TYPE),
    )
}

@Composable
private fun DetailTabs(selectedTab: DetailTab, onTabSelected: (DetailTab) -> Unit) {
    PrimaryTabRow(selectedTabIndex = selectedTab.ordinal) {
        DetailTab.entries.forEach { tab ->
            Tab(
                selected = tab == selectedTab,
                onClick = { onTabSelected(tab) },
                text = { Text(stringResource(tab.title), maxLines = 2, overflow = TextOverflow.Ellipsis) },
            )
        }
    }
}

private val DetailTab.title: Int
    get() = when (this) {
        DetailTab.PRICE_AND_RATIOS -> R.string.detail_tab_price_and_ratios
        DetailTab.DIVIDENDS -> R.string.detail_tab_dividends
        DetailTab.BALANCE_SHEET -> R.string.detail_tab_balance_sheet
        DetailTab.COMPANY_PROFILE -> R.string.detail_tab_company_profile
    }

@Composable
private fun PriceAndRatiosContent(
    uiState: DetailUiState,
    onSourceSelected: (DetailTab, SourceId) -> Unit,
    onOpenPriceHistory: () -> Unit,
) {
    val state = uiState.priceAndRatios
    SourceTabContent(DetailTab.PRICE_AND_RATIOS, state, uiState, onSourceSelected, PriceAndRatios::meta) {
        PriceAndRatiosTab(it, options = state.options, onPriceClick = onOpenPriceHistory)
    }
}

@Composable
private fun DividendsContent(uiState: DetailUiState, onSourceSelected: (DetailTab, SourceId) -> Unit) {
    SourceTabContent(DetailTab.DIVIDENDS, uiState.dividends, uiState, onSourceSelected, Dividends::meta) { DividendsTab(it) }
}

@Composable
private fun BalanceSheetContent(uiState: DetailUiState, onSourceSelected: (DetailTab, SourceId) -> Unit) {
    SourceTabContent(DetailTab.BALANCE_SHEET, uiState.balanceSheet, uiState, onSourceSelected, BalanceSheetView::meta) { BalanceSheetGrid(it.table) }
}

/** Source dropdown of [tab] above the data of the selected source, or a message when no source provides the data. */
@Composable
private fun <T> SourceTabContent(
    tab: DetailTab,
    state: SourceTabState<T>,
    uiState: DetailUiState,
    onSourceSelected: (DetailTab, SourceId) -> Unit,
    metaOf: (T) -> SourceDataMeta,
    content: @Composable (T) -> Unit,
) {
    Column {
        SourceDropdown(state.options, state.selectedSource, onSourceSelected = { onSourceSelected(tab, it) })
        if (state.hasNoSource) {
            NoSourceMessage()
        } else {
            val data = state.data
            val meta = data.value?.let(metaOf)
            SourceDataFrame(meta = meta, sourceName = meta?.let { uiState.sourceName(it.source) }, isLoading = data.isLoading, error = data.error) {
                data.value?.let { content(it) }
            }
        }
    }
}

/** Company profile tab: the user tags first, available whatever the state of the profile data, then the profile data. */
@Composable
private fun CompanyProfileContent(uiState: DetailUiState, onSourceSelected: (DetailTab, SourceId) -> Unit, tagActions: TagActions) {
    val profile = uiState.companyProfile
    val data = profile.data
    val meta = data.value?.meta
    val tags = uiState.tags
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .testTag(DetailScreenTags.COMPANY_PROFILE_CONTENT),
    ) {
        CompanyTagsSection(state = tags, onAddTag = tagActions.onAddRequested, onRemoveTag = tagActions.onRemove)
        SourceDropdown(profile.options, profile.selectedSource, onSourceSelected = { onSourceSelected(DetailTab.COMPANY_PROFILE, it) })
        if (profile.hasNoSource) {
            NoSourceMessage()
        } else {
            SourceDataFrame(
                meta = meta,
                sourceName = meta?.let { uiState.sourceName(it.source) },
                isLoading = data.isLoading,
                error = data.error,
                inScrollableParent = true,
            ) {
                CompanyProfileTab(data.value?.profile, fieldSources = data.value?.fieldSources.orEmpty(), options = profile.options)
            }
        }
    }
    if (tags.isAddDialogOpen) {
        AddTagDialog(
            tags = tags.tags,
            suggestions = tags.suggestions,
            isSaving = tags.isSaving,
            error = tags.dialogError,
            onAdd = tagActions.onAdd,
            onDismiss = tagActions.onAddDismissed,
        )
    }
}

@Composable
private fun DetailMessageSnackbar(
    message: DetailMessage?,
    snackbarHostState: SnackbarHostState,
    onMessageShown: (DetailMessage) -> Unit,
) {
    message ?: return
    val text = when (message) {
        is DetailMessage.AddFailed -> stringResource(R.string.detail_add_failed, apiErrorMessage(message.error))
        is DetailMessage.RemoveFailed -> stringResource(R.string.detail_remove_failed, apiErrorMessage(message.error))
        is DetailMessage.TagsSaveFailed -> stringResource(R.string.tags_save_failed, apiErrorMessage(message.error))
    }
    LaunchedEffect(message) {
        snackbarHostState.showSnackbar(text)
        onMessageShown(message)
    }
}

@Preview(showBackground = true)
@Composable
private fun DetailContentPreview() {
    SixteenTheme(dynamicColor = false) {
        DetailContent(
            uiState = DetailUiState(symbol = Symbol("AAPL")),
            onBack = {},
            onRefresh = {},
            onTabSelected = {},
            onSourceSelected = { _, _ -> },
            onToggleWatchlist = {},
            onMessageShown = {},
        )
    }
}
