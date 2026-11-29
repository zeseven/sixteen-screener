package com.sixteenscreener.domain.service

import com.sixteenscreener.domain.model.Capability
import com.sixteenscreener.domain.model.CompanySources
import com.sixteenscreener.domain.model.ProfileId
import com.sixteenscreener.domain.model.RequestUsage
import com.sixteenscreener.domain.model.SourceCallOutcome
import com.sixteenscreener.domain.model.SourceDescription
import com.sixteenscreener.domain.model.SourceId
import com.sixteenscreener.domain.model.SourceOption
import com.sixteenscreener.domain.model.SourceOverview
import com.sixteenscreener.domain.model.SourceRole
import com.sixteenscreener.domain.model.Symbol
import com.sixteenscreener.port.inbound.SourcesUseCase
import com.sixteenscreener.port.outbound.Clock
import com.sixteenscreener.port.outbound.ProfileRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.slf4j.LoggerFactory

class SourceService(
    private val sources: List<SourceDescription>,
    private val profiles: ProfileRepository,
    private val catalog: SourceCatalog,
    private val rateLimiter: RateLimiter,
    private val outcomes: SourceCallOutcomes,
    private val pauses: SourcePauses,
    private val clock: Clock,
) : SourcesUseCase {

    private val descriptionsById: Map<SourceId, SourceDescription> = sources.associateBy { it.id }

    override suspend fun sources(profileId: ProfileId): List<SourceOverview> = coroutineScope {
        profiles.existing(profileId)
        val lastCalls = async { lastCalls() }
        val totalCalls = async { totalCalls() }
        val usages = sources.map { source -> async { usage(source.id) } }
        sources.zip(usages.awaitAll()) { source, usage ->
            val lastCall = lastCalls.await()[source.id]
            SourceOverview(
                source = source,
                defaultFor = catalog.defaultSources.rolesOf(source.id),
                limits = usage,
                lastCall = lastCall,
                totalCalls = totalCalls.await()[source.id],
                pausedUntil = pauses.pausedUntil(source.id, lastCall),
            )
        }
    }

    override suspend fun companySources(profileId: ProfileId, symbol: Symbol): CompanySources {
        profiles.existing(profileId)
        val role = SourceRole.of(symbol)
        val options = { capabilities: Set<Capability> -> optionsOf(role, capabilities) }
        return CompanySources(
            priceRatios = withAggregated(options(setOf(Capability.QUOTE, Capability.RATIOS))),
            dividends = options(setOf(Capability.DIVIDENDS)),
            balanceSheet = options(setOf(Capability.BALANCE_SHEET)),
            profile = withAggregated(options(setOf(Capability.COMPANY_PROFILE))),
        )
    }

    private fun withAggregated(options: List<SourceOption>): List<SourceOption> =
        if (options.isEmpty()) options else listOf(AGGREGATED_OPTION) + options

    private fun optionsOf(role: SourceRole, capabilities: Set<Capability>): List<SourceOption> {
        val default = catalog.defaultSourceOf(role)
        return catalog.options(role, capabilities)
            .mapNotNull(descriptionsById::get)
            .map { SourceOption(it, isDefault = it.id == default) }
    }

    private suspend fun lastCalls(): Map<SourceId, SourceCallOutcome> =
        try {
            outcomes.lastCalls(sources.map { it.id })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.error("Failed to read the last source calls", e)
            emptyMap()
        }

    private suspend fun totalCalls(): Map<SourceId, Long> =
        try {
            rateLimiter.totalCalls(sources.map { it.id })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.error("Failed to read the total source calls", e)
            emptyMap()
        }

    private suspend fun usage(source: SourceId): List<RequestUsage> =
        try {
            rateLimiter.usage(source)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.error("Failed to read the request counters of source '{}'", source, e)
            val now = clock.now()
            rateLimiter.limitsOf(source).map { RequestUsage(it, used = 0, resetsAt = it.interval.windowEnd(now)) }
        }

    private companion object {
        private val logger = LoggerFactory.getLogger(SourceService::class.java)

        private val AGGREGATED_OPTION = SourceOption(
            SourceDescription(SourceCatalog.AGGREGATED, "Aggregated", emptySet(), emptySet(), automaticRequests = true),
            isDefault = false,
        )
    }
}
