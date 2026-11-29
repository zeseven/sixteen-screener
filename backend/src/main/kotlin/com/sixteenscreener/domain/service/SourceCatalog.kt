package com.sixteenscreener.domain.service

import com.sixteenscreener.domain.model.Capability
import com.sixteenscreener.domain.model.DefaultSources
import com.sixteenscreener.domain.model.ResourceNotFoundException
import com.sixteenscreener.domain.model.SourceId
import com.sixteenscreener.domain.model.SourceRole

class SourceCatalog(
    val defaultSources: DefaultSources,
    private val capabilitiesBySource: Map<SourceId, Set<Capability>>,
    private val rolesBySource: Map<SourceId, Set<SourceRole>>,
    private val manualOnlySources: Set<SourceId> = emptySet(),
) {
    init {
        SourceRole.entries.forEach { role ->
            val source = defaultSources.of(role)
            require(isKnown(source)) { "Default $role source '$source' is not configured" }
            require(role in rolesOf(source)) { "Default $role source '$source' is not configured for the role" }
        }
    }

    fun isKnown(source: SourceId): Boolean = source in capabilitiesBySource

    fun supports(source: SourceId, capability: Capability): Boolean =
        capabilitiesBySource[source].orEmpty().contains(capability)

    fun automaticRequests(source: SourceId): Boolean = source !in manualOnlySources

    fun rolesOf(source: SourceId): Set<SourceRole> = rolesBySource[source].orEmpty()

    fun serves(source: SourceId, role: SourceRole, capability: Capability): Boolean =
        role in rolesOf(source) ||
            (source == US_BALANCE_SHEET_SOURCE && role == SourceRole.US && capability == Capability.BALANCE_SHEET)

    fun defaultSourceOf(role: SourceRole): SourceId = defaultSources.of(role)

    fun provides(source: SourceId, role: SourceRole, capability: Capability): Boolean =
        supports(source, capability) && serves(source, role, capability)

    /**
     * Sources of the source dropdown of a detailed screen tab whose data needs any of [capabilities] (ADR-089): the
     * default source of [role] first, then the others in configuration order, [LAST_OPTION_SOURCE] last.
     */
    fun options(role: SourceRole, capabilities: Set<Capability>): List<SourceId> {
        val default = defaultSourceOf(role)
        return capabilitiesBySource.keys
            .filter { source -> capabilities.any { provides(source, role, it) } }
            .sortedWith(compareBy({ it != default }, { it == LAST_OPTION_SOURCE }))
    }

    /**
     * Secondary sources of aggregated data needing any of [capabilities] for [role] (ADR-091): the sources of
     * [AGGREGATION_ORDER] that are configured, serve [role] and provide one of [capabilities], without the role's default
     * source.
     */
    fun secondarySources(role: SourceRole, capabilities: Set<Capability>): List<SourceId> {
        val default = defaultSourceOf(role)
        return AGGREGATION_ORDER.filter { source -> source != default && capabilities.any { provides(source, role, it) } }
    }

    fun selectSource(requested: SourceId?, role: SourceRole): SourceId =
        requested?.also { if (!isKnown(it)) throw ResourceNotFoundException("Unknown source '$it'") }
            ?: defaultSourceOf(role)

    companion object {
        /** Additional balance sheet source of US companies, accepted without the `US` role (ADR-083). */
        val US_BALANCE_SHEET_SOURCE: SourceId = SourceId.of("sec-edgar")

        /** Source listed after all others in the source dropdown: the last option for data others don't provide (ADR-089). */
        val LAST_OPTION_SOURCE: SourceId = SourceId.of("yahoo")

        /** Option of the detailed screen asking for aggregated data; not a configured source (ADR-091). */
        val AGGREGATED: SourceId = SourceId.of("aggregated")

        /** Order in which the cached data of secondary sources fills the fields of aggregated data (ADR-091). */
        val AGGREGATION_ORDER: List<SourceId> =
            listOf("finnhub", "eodhd", "fmp", "tiingo", "alpha-vantage", "yahoo").map(SourceId::of)

        /** Source whose trailing dividend yield counts as its dividend yield ratio in aggregated data (ADR-091). */
        val DIVIDEND_YIELD_SOURCE: SourceId = SourceId.of("eodhd")

        /** Source whose company profile sets the watchlist sector of a company that has none (ADR-090). */
        val SECTOR_FALLBACK_SOURCE: SourceId = SourceId.of("yahoo")
    }
}
