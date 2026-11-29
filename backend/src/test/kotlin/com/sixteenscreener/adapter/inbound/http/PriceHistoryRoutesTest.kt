package com.sixteenscreener.adapter.inbound.http

import com.sixteenscreener.TestPorts
import com.sixteenscreener.domain.model.ListedSymbol
import com.sixteenscreener.domain.model.Quote
import com.sixteenscreener.domain.model.QuoteHistoryEntry
import com.sixteenscreener.domain.model.SourceId
import com.sixteenscreener.domain.model.Symbol
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

private val finnhub = SourceId.of("finnhub")
private val aapl = Symbol.of("AAPL")

private fun TestPorts.listedApple() =
    symbolDirectory.add(ListedSymbol(aapl, "APPLE INC", "XNAS", "USD", "Common Stock"))

private fun TestPorts.cachedApplePrice(date: String, price: Double) =
    companyCache.seedHistory(
        QuoteHistoryEntry(finnhub, aapl, LocalDate.parse(date), Quote(price, "USD"), Instant.parse("${date}T15:00:00Z")),
    )

private fun TestPorts.sourceCallCount() = marketData.calls.size + internationalMarketData.calls.size

private fun entry(date: String, price: Double) = JsonObject(
    mapOf("date" to JsonPrimitive(date), "price" to JsonPrimitive(price), "currency" to JsonPrimitive("USD")),
)

class PriceHistoryRoutesTest : FunSpec({

    test("answers the cached history of the period newest first in the exact shape without source calls") {
        routeTest { ports ->
            val saved = ports.savedProfile()
            ports.listedApple()
            ports.cachedApplePrice("2026-10-14", 150.0)
            ports.cachedApplePrice("2026-11-02", 201.5)
            ports.cachedApplePrice("2026-11-13", 228.5)

            val response = client.get("/profiles/${saved.id}/companies/AAPL/price-history")

            response.status shouldBe HttpStatusCode.OK
            response.json() shouldBe JsonObject(
                mapOf(
                    "source" to JsonPrimitive("finnhub"),
                    "from" to JsonPrimitive("2026-10-15"),
                    "to" to JsonPrimitive("2026-11-14"),
                    "entries" to JsonArray(listOf(entry("2026-11-13", 228.5), entry("2026-11-02", 201.5))),
                ),
            )
            ports.sourceCallCount() shouldBe 0
        }
    }

    test("an empty history answers an empty list of entries") {
        routeTest { ports ->
            val saved = ports.savedProfile()
            ports.listedApple()

            val body = client.get("/profiles/${saved.id}/companies/AAPL/price-history").json()

            body["entries"] shouldBe JsonArray(emptyList())
            body["source"] shouldBe JsonPrimitive("finnhub")
        }
    }

    test("source and trigger parameters are ignored") {
        routeTest { ports ->
            val saved = ports.savedProfile()
            ports.listedApple()
            ports.cachedApplePrice("2026-11-13", 228.5)

            val body = client.get("/profiles/${saved.id}/companies/AAPL/price-history?source=eodhd&trigger=MANUAL").json()

            body["source"] shouldBe JsonPrimitive("finnhub")
            body["entries"] shouldBe JsonArray(listOf(entry("2026-11-13", 228.5)))
            ports.sourceCallCount() shouldBe 0
        }
    }

    test("malformed symbol is a bad request") {
        routeTest { ports ->
            val saved = ports.savedProfile()

            client.get("/profiles/${saved.id}/companies/aapl/price-history").shouldBeProblem(400)
        }
    }

    test("malformed profile ID is a bad request") {
        routeTest {
            client.get("/profiles/not-a-uuid/companies/AAPL/price-history").shouldBeProblem(400)
        }
    }

    test("unknown profile is not found") {
        routeTest { ports ->
            ports.listedApple()

            client.get("/profiles/${UUID.randomUUID()}/companies/AAPL/price-history").shouldBeProblem(404)
        }
    }

    test("unknown symbol is not found") {
        routeTest { ports ->
            val saved = ports.savedProfile()

            client.get("/profiles/${saved.id}/companies/NOPE/price-history").shouldBeProblem(404)
        }
    }
})
