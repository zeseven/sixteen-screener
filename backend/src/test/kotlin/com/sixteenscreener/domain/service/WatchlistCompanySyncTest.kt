package com.sixteenscreener.domain.service

import com.sixteenscreener.domain.model.Capability
import com.sixteenscreener.domain.model.CompanyProfile
import com.sixteenscreener.domain.model.DataStatus
import com.sixteenscreener.domain.model.DefaultSources
import com.sixteenscreener.domain.model.Profile
import com.sixteenscreener.domain.model.ProfileId
import com.sixteenscreener.domain.model.ProfileName
import com.sixteenscreener.domain.model.RequestTrigger
import com.sixteenscreener.domain.model.SourceCallOutcome
import com.sixteenscreener.domain.model.SourceId
import com.sixteenscreener.domain.model.SourceResult
import com.sixteenscreener.domain.model.SourceRole
import com.sixteenscreener.domain.model.Symbol
import com.sixteenscreener.domain.model.Tag
import com.sixteenscreener.domain.model.WatchlistEntry
import com.sixteenscreener.domain.service.CompanyDataFixture.Companion.profileKey
import com.sixteenscreener.watchlistEntry
import io.kotest.core.spec.style.FunSpec
import io.kotest.datatest.withData
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import java.time.Duration

private val AAPL = Symbol.of("AAPL")

private fun apple(sector: String? = null, tags: List<Tag> = emptyList(), name: String = "Apple Inc") =
    watchlistEntry("AAPL", sector, tags, name)

private class CompanyFixture(vararg entries: WatchlistEntry) {
    val data = CompanyDataFixture().apply {
        listed(listing("AAPL"), listing("MSFT"))
        profiles.save(profile.copy(watchlist = entries.toList()))
    }

    suspend fun companyProfile(source: SourceId? = null, trigger: RequestTrigger = RequestTrigger.AUTO) =
        data.service.companyProfile(data.profile.id, AAPL, source, trigger)

    suspend fun watchlist() = data.profiles.findById(data.profile.id)!!.watchlist

    fun yahooProfile(symbol: Symbol = AAPL, profile: CompanyProfile) {
        data.yahoo.profiles[symbol] = SourceResult.Success(profile, data.success())
    }

    suspend fun yahooRefresh(symbol: Symbol = AAPL) =
        data.service.companyProfile(data.profile.id, symbol, YAHOO, RequestTrigger.MANUAL)
}

class WatchlistCompanySyncTest : FunSpec({

    test("profile fetched from the default source updates the sector of the watchlist entry") {
        val f = CompanyFixture(apple(sector = "Old", tags = listOf(Tag("star", "core"))), watchlistEntry("MSFT", "Software"))
        f.data.profileFromSource("AAPL", sampleProfile(sector = "Technology"))

        f.companyProfile()

        f.watchlist() shouldContainExactly listOf(
            apple(sector = "Technology", tags = listOf(Tag("star", "core"))),
            watchlistEntry("MSFT", "Software"),
        )
        f.data.profiles.findById(f.data.profile.id)!!.updatedAt shouldBe f.data.now
    }

    test("profile fetched from the default source updates the name of the watchlist entry") {
        val f = CompanyFixture(apple(sector = "Technology", name = "AAPL"))
        f.data.profileFromSource("AAPL", sampleProfile(name = "Apple Inc", sector = "Technology"))

        f.companyProfile()

        f.watchlist() shouldContainExactly listOf(apple(sector = "Technology", name = "Apple Inc"))
        f.data.profiles.companyUpdates shouldBe 1
    }

    test("changed name and sector are updated together in one write") {
        val f = CompanyFixture(apple(sector = "Old", name = "APPLE INC"))
        f.data.profileFromSource("AAPL", sampleProfile(name = "Apple Inc", sector = "Technology"))

        f.companyProfile()

        f.watchlist() shouldContainExactly listOf(apple(sector = "Technology", name = "Apple Inc"))
        f.data.profiles.companyUpdates shouldBe 1
    }

    context("profile without a name keeps the stored name and still updates the sector") {
        withData(nameFn = { "name = '$it'" }, "", "   ") { blank ->
            val f = CompanyFixture(apple(sector = "Old", name = "Ahold Delhaize"))
            f.data.profileFromSource("AAPL", sampleProfile(name = blank, sector = "Technology"))

            f.companyProfile()

            f.watchlist() shouldContainExactly listOf(apple(sector = "Technology", name = "Ahold Delhaize"))
        }
    }

    test("profile with a null name and an equal sector is not written") {
        val f = CompanyFixture(apple(sector = "Technology", name = "Stored"))
        f.data.profileFromSource("AAPL", sampleProfile(sector = "Technology").copy(name = null))

        f.companyProfile()

        f.watchlist() shouldContainExactly listOf(apple(sector = "Technology", name = "Stored"))
        f.data.profiles.companyUpdates shouldBe 0
    }

    test("refreshed profile of the default source updates the sector") {
        val f = CompanyFixture(apple(sector = "Old"))
        f.data.cached(profileKey("AAPL"), sampleProfile(sector = "Old"), age = Duration.ofDays(1))
        f.data.profileFromSource("AAPL", sampleProfile(sector = "Technology"))

        f.companyProfile(trigger = RequestTrigger.MANUAL)

        f.watchlist() shouldContainExactly listOf(apple(sector = "Technology"))
    }

    test("explicitly requested default source counts as the default source") {
        val f = CompanyFixture(apple())
        f.data.profileFromSource("AAPL", sampleProfile(sector = "Technology"))

        f.companyProfile(source = FINNHUB)

        f.watchlist() shouldContainExactly listOf(apple(sector = "Technology"))
    }

    test("profile fetched from a source other than the default source of the company's role doesn't update name or sector") {
        val entry = watchlistEntry("SAP.DE", sector = "Old", name = "SAP")
        val f = CompanyFixture(entry)
        val profile = f.data.profiles.findById(f.data.profile.id)!!

        f.data.watchlistCompanies.profileFetched(profile, FINNHUB, Symbol.of("SAP.DE"), sampleProfile(sector = "Software"))

        f.watchlist() shouldContainExactly listOf(entry)
        f.data.profiles.companyUpdates shouldBe 0
    }

    test("profile fetched from the default source of the international role updates an international company") {
        val f = CompanyFixture(watchlistEntry("SAP.DE", sector = "Old", name = "SAP"))
        val profile = f.data.profiles.findById(f.data.profile.id)!!

        f.data.watchlistCompanies.profileFetched(profile, EODHD, Symbol.of("SAP.DE"), sampleProfile(name = "SAP SE", sector = "Software"))

        f.watchlist() shouldContainExactly listOf(watchlistEntry("SAP.DE", sector = "Software", name = "SAP SE"))
    }

    test("profile of a company outside the watchlist doesn't change the watchlist") {
        val f = CompanyFixture(watchlistEntry("MSFT", "Software"))
        f.data.profileFromSource("AAPL", sampleProfile(sector = "Technology"))

        f.companyProfile()

        f.watchlist() shouldContainExactly listOf(watchlistEntry("MSFT", "Software"))
        f.data.profiles.companyUpdates shouldBe 0
    }

    test("unchanged name and sector are not written") {
        val f = CompanyFixture(apple(sector = "Technology"))
        f.data.profileFromSource("AAPL", sampleProfile(sector = "Technology"))

        f.companyProfile()

        f.data.profiles.companyUpdates shouldBe 0
        f.data.profiles.findById(f.data.profile.id)!!.updatedAt shouldBe f.data.profile.updatedAt
    }

    test("cached profile doesn't update name or sector") {
        val f = CompanyFixture(apple(sector = "Old", name = "AAPL"))
        f.data.cached(profileKey("AAPL"), sampleProfile(sector = "Technology"), age = Duration.ofMinutes(5))

        f.companyProfile()

        f.watchlist() shouldContainExactly listOf(apple(sector = "Old", name = "AAPL"))
    }

    test("failed fetch doesn't update name or sector, even with a cached profile") {
        val f = CompanyFixture(apple(sector = "Old", name = "AAPL"))
        f.data.cached(profileKey("AAPL"), sampleProfile(sector = "Technology"), age = Duration.ofDays(1))
        f.data.source.profiles[AAPL] = SourceResult.SourceError(SourceCallOutcome.httpError(500, f.data.now))

        f.companyProfile(trigger = RequestTrigger.MANUAL)

        f.watchlist() shouldContainExactly listOf(apple(sector = "Old", name = "AAPL"))
        f.data.profiles.companyUpdates shouldBe 0
    }

    test("fetch skipped because of the limit doesn't update name or sector") {
        val f = CompanyFixture(apple(sector = "Old", name = "AAPL"))
        f.data.profileFromSource("AAPL", sampleProfile(sector = "Technology"))
        f.data.exhaustBudget()

        f.companyProfile()

        f.data.profiles.companyUpdates shouldBe 0
    }

    context("default source profile without a sector keeps the stored sector") {
        withData(nameFn = { "sector = ${it?.let { s -> "'$s'" }}" }, null, "", "   ") { sector ->
            val f = CompanyFixture(apple(sector = "Old", name = "AAPL"))
            f.data.profileFromSource("AAPL", sampleProfile(name = "Apple Inc", sector = sector))

            f.companyProfile()

            f.watchlist() shouldContainExactly listOf(apple(sector = "Old", name = "Apple Inc"))
        }
    }

    test("default source profile without a sector leaves an entry without one unchanged") {
        val f = CompanyFixture(apple())
        f.data.profileFromSource("AAPL", sampleProfile(sector = null))

        f.companyProfile()

        f.watchlist() shouldContainExactly listOf(apple())
        f.data.profiles.companyUpdates shouldBe 0
    }

    test("failed update still returns the fetched profile") {
        val f = CompanyFixture(apple(sector = "Old"))
        f.data.profileFromSource("AAPL", sampleProfile(sector = "Technology"))
        f.data.profiles.failCompanyUpdates = true

        f.companyProfile().profile.data?.sector shouldBe "Technology"
        f.watchlist() shouldContainExactly listOf(apple(sector = "Old"))
    }

    context("secondary source profile") {
        val tiingo = SourceId.of("tiingo")
        fun syncWithTiingo(f: CompanyFixture) = WatchlistCompanySync(
            f.data.profiles,
            SourceCatalog(
                defaultSources = DefaultSources(search = FINNHUB, us = FINNHUB, international = EODHD),
                capabilitiesBySource = mapOf(
                    FINNHUB to ALL_MARKET_DATA,
                    EODHD to EODHD_CAPABILITIES,
                    tiingo to setOf(Capability.QUOTE, Capability.COMPANY_PROFILE),
                ),
                rolesBySource = mapOf(
                    FINNHUB to setOf(SourceRole.SEARCH, SourceRole.US),
                    EODHD to setOf(SourceRole.INTERNATIONAL),
                    tiingo to setOf(SourceRole.US),
                ),
            ),
            f.data.clock,
        )

        test("any secondary source of the role sets a missing sector and keeps the name") {
            val f = CompanyFixture(apple(name = "Stored name"))
            val profile = f.data.profiles.findById(f.data.profile.id)!!

            syncWithTiingo(f).profileFetched(profile, tiingo, AAPL, sampleProfile(name = "Apple", sector = "Technology"))

            f.watchlist() shouldContainExactly listOf(apple(sector = "Technology", name = "Stored name"))
        }

        test("a secondary source never replaces an existing sector") {
            val f = CompanyFixture(apple(sector = "Old"))
            val profile = f.data.profiles.findById(f.data.profile.id)!!

            syncWithTiingo(f).profileFetched(profile, tiingo, AAPL, sampleProfile(sector = "Technology"))

            f.watchlist() shouldContainExactly listOf(apple(sector = "Old"))
            f.data.profiles.companyUpdates shouldBe 0
        }

        test("a source configured for another role is ignored") {
            val f = CompanyFixture(watchlistEntry("SAP.DE", name = "SAP"))
            val profile = f.data.profiles.findById(f.data.profile.id)!!

            syncWithTiingo(f).profileFetched(profile, tiingo, Symbol.of("SAP.DE"), sampleProfile(sector = "Technology"))

            f.watchlist() shouldContainExactly listOf(watchlistEntry("SAP.DE", name = "SAP"))
        }

        test("a source that is not configured is ignored") {
            val f = CompanyFixture(apple())
            val profile = f.data.profiles.findById(f.data.profile.id)!!

            f.data.watchlistCompanies.profileFetched(profile, SourceId.of("fmp"), AAPL, sampleProfile(sector = "Technology"))

            f.watchlist() shouldContainExactly listOf(apple())
            f.data.profiles.companyUpdates shouldBe 0
        }

        test("a manual refresh of the aggregated profile sets the sector from the refreshed first option") {
            val sap = Symbol.of("SAP.DE")
            val f = CompanyFixture(watchlistEntry("SAP.DE", name = "SAP"))
            f.data.listed(listing("SAP.DE", mic = "XETR", currency = "EUR"))
            f.yahooProfile(sap, sampleProfile(name = "SAP SE", sector = "Technology"))

            f.data.service.companyProfile(f.data.profile.id, sap, SourceCatalog.AGGREGATED, RequestTrigger.MANUAL)

            f.data.yahoo.calls shouldContainExactly listOf("profile:SAP.DE")
            f.watchlist() shouldContainExactly listOf(watchlistEntry("SAP.DE", sector = "Technology", name = "SAP"))
        }

        test("a sector set from a secondary source survives a default source profile without a sector") {
            val f = CompanyFixture(apple(name = "AAPL"))
            f.yahooProfile(profile = sampleProfile(sector = "Technology"))
            f.yahooRefresh()
            f.data.profileFromSource("AAPL", sampleProfile(name = "Apple Inc", sector = null))

            f.companyProfile()

            f.watchlist() shouldContainExactly listOf(apple(sector = "Technology", name = "Apple Inc"))
        }
    }

    context("Yahoo Finance profile") {
        test("sets the sector of a watchlist entry without one and keeps the name") {
            val f = CompanyFixture(apple(name = "Stored name", tags = listOf(Tag("star", "core"))), watchlistEntry("MSFT"))
            f.yahooProfile(profile = sampleProfile(name = "Apple Inc.", sector = "Technology"))

            f.yahooRefresh().profile.status shouldBe DataStatus.FRESH

            f.watchlist() shouldContainExactly listOf(
                apple(sector = "Technology", name = "Stored name", tags = listOf(Tag("star", "core"))),
                watchlistEntry("MSFT"),
            )
            f.data.profiles.companyUpdates shouldBe 1
            f.data.profiles.findById(f.data.profile.id)!!.updatedAt shouldBe f.data.now
        }

        test("never replaces an existing sector") {
            val f = CompanyFixture(apple(sector = "Information Technology"))
            f.yahooProfile(profile = sampleProfile(sector = "Technology"))

            f.yahooRefresh()

            f.watchlist() shouldContainExactly listOf(apple(sector = "Information Technology"))
            f.data.profiles.companyUpdates shouldBe 0
        }

        context("without a sector doesn't change the entry") {
            withData(nameFn = { "sector = ${it?.let { s -> "'$s'" }}" }, null, "", "   ") { sector ->
                val f = CompanyFixture(apple())
                f.yahooProfile(profile = sampleProfile(sector = sector))

                f.yahooRefresh()

                f.watchlist() shouldContainExactly listOf(apple())
                f.data.profiles.companyUpdates shouldBe 0
            }
        }

        test("sets the sector of an international company, whose default source has no profiles") {
            val sap = Symbol.of("SAP.DE")
            val f = CompanyFixture(watchlistEntry("SAP.DE", name = "SAP"))
            f.data.listed(listing("SAP.DE", mic = "XETR", currency = "EUR"))
            f.yahooProfile(sap, sampleProfile(name = "SAP SE", sector = "Technology"))

            f.yahooRefresh(sap)

            f.watchlist() shouldContainExactly listOf(watchlistEntry("SAP.DE", sector = "Technology", name = "SAP"))
        }

        test("cached profile returned without a call doesn't change the entry") {
            val f = CompanyFixture(apple())
            f.data.cached(profileKey("AAPL", YAHOO), sampleProfile(sector = "Technology"), age = Duration.ofMinutes(5))
            f.yahooProfile(profile = sampleProfile(sector = "Technology"))

            f.yahooRefresh().profile.data?.sector shouldBe "Technology"
            f.data.service.companyProfile(f.data.profile.id, AAPL, YAHOO, RequestTrigger.AUTO)

            f.data.yahoo.calls.shouldBeEmpty()
            f.watchlist() shouldContainExactly listOf(apple())
            f.data.profiles.companyUpdates shouldBe 0
        }

        test("stale cached profile returned by an automatic request without a call doesn't change the entry") {
            val f = CompanyFixture(apple())
            f.data.cached(profileKey("AAPL", YAHOO), sampleProfile(sector = "Technology"), age = Duration.ofDays(3))

            f.data.service.companyProfile(f.data.profile.id, AAPL, YAHOO, RequestTrigger.AUTO)

            f.data.yahoo.calls.shouldBeEmpty()
            f.watchlist() shouldContainExactly listOf(apple())
        }

        test("failed call returning a cached profile doesn't change the entry") {
            val f = CompanyFixture(apple())
            f.data.cached(profileKey("AAPL", YAHOO), sampleProfile(sector = "Technology"), age = Duration.ofDays(1))
            f.data.yahoo.profiles[AAPL] = SourceResult.SourceError(SourceCallOutcome.httpError(429, f.data.now))

            f.yahooRefresh().profile.data?.sector shouldBe "Technology"

            f.watchlist() shouldContainExactly listOf(apple())
            f.data.profiles.companyUpdates shouldBe 0
        }

        test("doesn't touch the watchlists of other profiles") {
            val f = CompanyFixture(apple())
            val other = Profile(
                id = ProfileId.random(),
                name = ProfileName.of("Bob"),
                watchlist = listOf(apple()),
                createdAt = f.data.now,
                updatedAt = f.data.now,
            ).also(f.data.profiles::save)
            f.yahooProfile(profile = sampleProfile(sector = "Technology"))

            f.yahooRefresh()

            f.watchlist() shouldContainExactly listOf(apple(sector = "Technology"))
            f.data.profiles.findById(other.id)!!.watchlist shouldContainExactly listOf(apple())
        }

        test("of a company outside the watchlist doesn't change the watchlist") {
            val f = CompanyFixture(watchlistEntry("MSFT"))
            f.yahooProfile(profile = sampleProfile(sector = "Technology"))

            f.yahooRefresh()

            f.watchlist() shouldContainExactly listOf(watchlistEntry("MSFT"))
            f.data.profiles.companyUpdates shouldBe 0
        }

        test("sector set from Yahoo is overwritten by the next profile of the default source") {
            val f = CompanyFixture(apple(name = "AAPL"))
            f.yahooProfile(profile = sampleProfile(sector = "Technology"))
            f.yahooRefresh()
            f.data.profileFromSource("AAPL", sampleProfile(name = "Apple Inc", sector = "Information Technology"))

            f.companyProfile()

            f.watchlist() shouldContainExactly listOf(apple(sector = "Information Technology", name = "Apple Inc"))
        }

        test("a missing sector is not filled from a source not configured for the company's role") {
            val f = CompanyFixture(apple())
            val profile = f.data.profiles.findById(f.data.profile.id)!!

            f.data.watchlistCompanies.profileFetched(profile, EODHD, AAPL, sampleProfile(sector = "Technology"))

            f.watchlist() shouldContainExactly listOf(apple())
            f.data.profiles.companyUpdates shouldBe 0
        }
    }
})
