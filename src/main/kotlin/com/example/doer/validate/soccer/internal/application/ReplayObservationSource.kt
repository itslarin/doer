package com.example.doer.validate.soccer.internal.application

import com.example.doer.feed.soccer.BetOutcome
import com.example.doer.feed.soccer.ReplayBet
import com.example.doer.feed.soccer.ReplayReport
import com.example.doer.validate.internal.application.ReplayRunRequest
import com.example.doer.validate.internal.application.ReplayRunSource
import com.example.doer.validate.internal.hypothesis.application.ObservationSource
import com.example.doer.validate.internal.hypothesis.domain.HypothesisProtocol
import com.example.doer.validate.internal.hypothesis.domain.Observation
import com.example.doer.validate.internal.hypothesis.domain.ObservationBatch
import com.example.doer.validate.internal.hypothesis.domain.SplitDimension
/**
 * Первый адаптер `ObservationSource` (ADR-0040): ставки существующего
 * `ReplayRunSource`/`ReplayReport` по сезонам протокола → стандартизованные
 * `Observation`. `event_id` = `fixtureId` (кластер bootstrap), CLV считается
 * по полному набору закрывающих котировок Pinnacle (`closingMarketOdds`),
 * `strategyProbability` — для калибровки. Компаратор этим адаптером не строится.
 */
class ReplayObservationSource(
    private val replaySource: ReplayRunSource,
    private val lookbackHours: Int = 72,
    private val settlementOffsetHours: Int = 48,
) : ObservationSource {
    init {
        require(lookbackHours >= 0) { "lookbackHours не может быть отрицательным" }
        require(settlementOffsetHours >= 0) { "settlementOffsetHours не может быть отрицательным" }
    }

    override fun observations(protocol: HypothesisProtocol): ObservationBatch {
        val dataset = protocol.dataset
        val seasons = buildList {
            addAll(dataset.seasons)
            if (protocol.split.dimension == SplitDimension.SEASON) {
                addAll(protocol.split.inSample)
                addAll(protocol.split.outOfSample)
            }
        }.distinct().sorted()
        require(seasons.isNotEmpty()) {
            "селектор данных не задаёт сезоны для replay (dataset.seasons пуст)"
        }

        val reports = seasons.map { season ->
            replaySource.run(
                ReplayRunRequest(
                    season = season,
                    lookbackHours = lookbackHours,
                    settlementOffsetHours = settlementOffsetHours,
                    seasons = listOf(season),
                ),
            )
        }
        val tournamentFilter = dataset.tournaments.toSet()
        val observations = reports.flatMap { report ->
            report.bets.map { bet -> bet.toObservation(report, protocol) }
        }.filter { observation ->
            (dataset.league == null || observation.league == dataset.league) &&
                (tournamentFilter.isEmpty() || observation.tournament in tournamentFilter)
        }
        val version = buildString {
            append("replay:")
            append(reports.joinToString("+") { "${it.strategy.name}@${it.strategy.version}" })
            append(":seasons=").append(seasons.joinToString(","))
            append(":lookback=").append(lookbackHours)
            append(":offset=").append(settlementOffsetHours)
        }
        return ObservationBatch(
            observations = observations,
            comparator = null,
            sourceVersion = version,
        )
    }

    private fun ReplayBet.toObservation(
        report: ReplayReport,
        protocol: HypothesisProtocol,
    ): Observation {
        val league = leagueCode ?: report.leagueCode ?: protocol.dataset.league ?: "unknown"
        val settled = outcome != BetOutcome.PENDING
        return Observation(
            eventId = fixtureId.value,
            season = season ?: report.season,
            tournament = leagueCode ?: report.leagueCode,
            market = market,
            league = league,
            selection = selection,
            accepted = true,
            settled = settled,
            odds = odds,
            stake = stake.units,
            pnl = if (settled) profit.units else java.math.BigDecimal.ZERO,
            won = when (outcome) {
                BetOutcome.WON -> true
                BetOutcome.LOST -> false
                BetOutcome.VOID, BetOutcome.PENDING -> null
            },
            marketOutcome = this.marketOutcome,
            closingOdds = closingMarketOdds,
            strategyProbability = strategyProbability,
        )
    }
}
