package com.sixteenscreener.app.ui.navigation

import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import com.sixteenscreener.app.domain.model.Symbol
import com.sixteenscreener.app.domain.model.Tag
import com.sixteenscreener.app.testing.Companies.identity
import com.sixteenscreener.app.testing.Companies.item
import com.sixteenscreener.app.testing.Companies.searchItem
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class AppNavigatorTest {

    private fun navigator(vararg routes: NavKey) = AppNavigator(NavBackStack(*routes))

    @Test
    fun `start route is the main screen with a stored profile and the profile prompt without`() {
        assertEquals(MainRoute, AppNavigator.startRoute(hasProfile = true))
        assertEquals(ProfileRoute, AppNavigator.startRoute(hasProfile = false))
    }

    @Test
    fun `detail opened from a watchlist row carries the company identity`() {
        val navigator = navigator(MainRoute)

        navigator.openDetail(item("AAPL", sector = "Technology", tags = listOf(Tag("chess-king", "Core"))), inWatchlist = true)

        assertEquals(listOf(MainRoute, DetailRoute(Symbol("AAPL"), identity("AAPL"), initiallyInWatchlist = true)), navigator.backStack.toList())
    }

    @Test
    fun `detail opened from a search row carries the company identity and the watchlist marker`() {
        val navigator = navigator(MainRoute)

        navigator.openDetail(searchItem("AAPL"), inWatchlist = false)

        assertEquals(DetailRoute(Symbol("AAPL"), identity("AAPL"), initiallyInWatchlist = false), navigator.currentRoute)
    }

    @Test
    fun `detail opened by symbol has no company`() {
        val navigator = navigator(MainRoute)

        navigator.openDetail(Symbol("MSFT"))

        assertEquals(DetailRoute(Symbol("MSFT"), initialCompany = null), navigator.currentRoute)
    }

    @Test
    fun `price history opens on top of the detailed screen`() {
        val detail = DetailRoute(Symbol("SAP.DE"))
        val navigator = navigator(MainRoute, detail)

        navigator.openPriceHistory(Symbol("SAP.DE"), "SAP")

        assertEquals(listOf(MainRoute, detail, PriceHistoryRoute(Symbol("SAP.DE"), "SAP")), navigator.backStack.toList())
    }

    @Test
    fun `price history already shown is not opened twice`() {
        val navigator = navigator(MainRoute, DetailRoute(Symbol("AAPL")))

        navigator.openPriceHistory(Symbol("AAPL"), "AAPL")
        navigator.openPriceHistory(Symbol("AAPL"), "AAPL")

        assertEquals(3, navigator.backStack.size)
    }

    @Test
    fun `back pops the top route but never the last one`() {
        val navigator = navigator(MainRoute, SettingsRoute)

        navigator.goBack()
        navigator.goBack()

        assertEquals(listOf<NavKey>(MainRoute), navigator.backStack.toList())
    }

    @Test
    fun `settings are not stacked twice`() {
        val navigator = navigator(MainRoute)

        navigator.openSettings()
        navigator.openSettings()

        assertEquals(listOf(MainRoute, SettingsRoute), navigator.backStack.toList())
    }

    @Test
    fun `indicator settings open once on top of settings`() {
        val navigator = navigator(MainRoute)
        navigator.openSettings()

        navigator.openIndicatorSettings()
        navigator.openIndicatorSettings()

        assertEquals(listOf(MainRoute, SettingsRoute, IndicatorSettingsRoute), navigator.backStack.toList())
        navigator.goBack()
        assertEquals(listOf(MainRoute, SettingsRoute), navigator.backStack.toList())
    }

    @Test
    fun `stored profile replaces the profile prompt with the watchlist tab`() {
        val navigator = navigator(ProfileRoute)
        navigator.selectTab(MainTab.SOURCES)

        navigator.syncWithProfile(hasProfile = true)

        assertEquals(listOf<NavKey>(MainRoute), navigator.backStack.toList())
        assertEquals(MainTab.WATCHLIST, navigator.selectedTab)
    }

    @Test
    fun `removed profile replaces every screen with the profile prompt`() {
        val navigator = navigator(MainRoute, DetailRoute(Symbol("AAPL")))

        navigator.syncWithProfile(hasProfile = false)

        assertEquals(listOf<NavKey>(ProfileRoute), navigator.backStack.toList())
    }

    @Test
    fun `profile state that matches the screens keeps the back stack`() {
        val withProfile = navigator(MainRoute, SettingsRoute)
        val withoutProfile = navigator(ProfileRoute)

        withProfile.syncWithProfile(hasProfile = true)
        withoutProfile.syncWithProfile(hasProfile = false)

        assertEquals(listOf(MainRoute, SettingsRoute), withProfile.backStack.toList())
        assertEquals(listOf<NavKey>(ProfileRoute), withoutProfile.backStack.toList())
    }

    @Test
    fun `show main resets the back stack and selects the tab`() {
        val navigator = navigator(MainRoute, SettingsRoute)
        navigator.selectTab(MainTab.SEARCH)

        navigator.showMain()

        assertEquals(listOf<NavKey>(MainRoute), navigator.backStack.toList())
        assertEquals(MainTab.WATCHLIST, navigator.selectedTab)
    }

    @Test
    fun `detail route with company survives serialization`() {
        val route = DetailRoute(Symbol("SAP.DE"), identity("SAP.DE", market = null), initiallyInWatchlist = true)

        assertEquals(route, Json.decodeFromString<DetailRoute>(Json.encodeToString(route)))
    }

    @Test
    fun `detail route keeps the security type and stock flag of the company`() {
        val route = DetailRoute(Symbol("NSRGY"), identity("NSRGY", type = "ADR", stock = false))

        assertEquals(route, Json.decodeFromString<DetailRoute>(Json.encodeToString(route)))
    }

    @Test
    fun `detail opened from a row carries the security type and stock flag`() {
        val navigator = navigator(MainRoute)

        navigator.openDetail(searchItem("NSRGY", type = "ADR", stock = false), inWatchlist = false)

        assertEquals(identity("NSRGY", type = "ADR", stock = false), (navigator.currentRoute as DetailRoute).initialCompany)
    }

    @Test
    fun `detail route without company survives serialization`() {
        val route = DetailRoute(Symbol("AAPL"))

        assertEquals(route, Json.decodeFromString<DetailRoute>(Json.encodeToString(route)))
    }

    @Test
    fun `price history route survives serialization`() {
        val route = PriceHistoryRoute(Symbol("SAP.DE"), "SAP")

        assertEquals(route, Json.decodeFromString<PriceHistoryRoute>(Json.encodeToString(route)))
    }
}
