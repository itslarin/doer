package com.example.doer.validate.soccer.internal.application

import com.example.doer.feed.LineHistoryQuery
import com.example.doer.feed.LineMarket
import com.example.doer.feed.MarketLine
import com.example.doer.feed.MarketLineBatchSource
import com.example.doer.feed.MarketLinePort
import com.example.doer.shared.soccer.Market
import com.example.doer.validate.internal.hypothesis.application.LineMatch
import com.example.doer.validate.internal.hypothesis.application.LineMatchSource
import com.example.doer.validate.internal.hypothesis.application.LineObservationRule
import com.example.doer.validate.internal.hypothesis.application.ObservationSource
import com.example.doer.validate.internal.hypothesis.application.PlannedLineBet
import com.example.doer.validate.internal.hypothesis.domain.HypothesisProtocol
import com.example.doer.validate.internal.hypothesis.domain.Observation
import com.example.doer.validate.internal.hypothesis.domain.ObservationBatch
import java.math.BigDecimal
import java.time.Instant

/**
 * Адаптер `ObservationSource` поверх `MarketLinePort` (ADR-0042): для каждого
 * события из [LineMatchSource] запрашивает историю линии до стартового свистка,
 * применяет [LineObservationRule] и превращает выбранные ставки в `Observation`
 * с расчётом по счёту 90 минут, `marketOutcome` и закрывающими котировками.
 *
 * `eventId` = `fixtureId` (кластер bootstrap); `stake` и `odds` — из
 * `PlannedLineBet`; `PnL` = `stake × (odds − 1)` при победе и `−stake` при
 * поражении; при отсутствии результата `settled=false`, `won=null`, `pnl=0`.
 * Компаратор строится правилом и передаётся как `ObservationBatch.comparator`.
 * `Observation` поддерживает только `X1X2` и `OU_2_5` (`line=2.5`); `AH` и
 * другие линии в `EvaluateHypothesis` не отображаются и явно отвергаются.
 */
class LineObservationSource(
    private val linePort: MarketLinePort,
    private val matchSource: LineMatchSource,
    private val rule: LineObservationRule,
) : ObservationSource {

    override fun observations(protocol: HypothesisProtocol): ObservationBatch {
        require(rule.market != LineMarket.AH) {
            "рынок AH пока не отображается в Observation/EvaluateHypothesis"
        }
        val matches = matchSource.matches(protocol)
        val observations = mutableListOf<Observation>()
        val comparator = mutableListOf<Observation>()
        val batchSource = linePort as? MarketLineBatchSource
        for (chunk in matches.chunked(BATCH_SIZE)) {
            val linesByFixture = if (batchSource != null) {
                batchSource.historyBatch(
                    fixtureIds = chunk.map { it.fixtureId },
                    market = rule.market,
                    from = Instant.EPOCH,
                    to = chunk.maxOf { it.kickoff },
                    line = rule.line,
                )
            } else {
                chunk.associate { match ->
                    match.fixtureId to linePort.history(
                        LineHistoryQuery(
                            fixtureId = match.fixtureId,
                            market = rule.market,
                            from = Instant.EPOCH,
                            to = match.kickoff,
                            line = rule.line,
                        ),
                    )
                }
            }
            for (match in chunk) {
                val lines = linesByFixture[match.fixtureId].orEmpty()
                    .filter { !it.at.isAfter(match.kickoff) }
                    .groupBy { it.bookmakerId }
                val result = rule.evaluate(protocol, match, lines)
                observations += result.observations.map { it.toObservation(match) }
                comparator += result.comparator.map { it.toObservation(match) }
            }
        }
        val sourceVersion = buildString {
            append("line-observation-v1")
            append(":rule=").append(rule.name)
            append(":market=").append(rule.market.name)
            append(":protocol=").append(protocol.id).append('@').append(protocol.version.value)
            append(":matches=").append(matches.size)
        }
        return ObservationBatch(
            observations = observations,
            comparator = comparator.takeIf { it.isNotEmpty() },
            sourceVersion = sourceVersion,
        )
    }

    private fun PlannedLineBet.toObservation(match: LineMatch): Observation {
        require(line.fixtureId == match.fixtureId) {
            "линия ${line.fixtureId.value} не относится к событию ${match.fixtureId.value}"
        }
        val sharedMarket = sharedMarket(line)
        val outcome = outcomeFor(sharedMarket, match)
        val won = outcome?.let { selection == it }
        val pnl = when (won) {
            true -> stake.multiply(line.odds.getValue(selection).subtract(BigDecimal.ONE))
            false -> stake.negate()
            null -> BigDecimal.ZERO
        }
        return Observation(
            eventId = match.fixtureId.value,
            season = match.season,
            tournament = match.tournament,
            market = sharedMarket,
            league = match.league,
            selection = selection,
            accepted = true,
            settled = outcome != null,
            odds = line.odds.getValue(selection),
            stake = stake,
            pnl = pnl,
            won = won,
            marketOutcome = outcome,
            closingOdds = closingOdds,
            strategyProbability = null,
        )
    }

    private fun sharedMarket(line: MarketLine): Market = when (line.market) {
        LineMarket.X1X2 -> Market.X1X2
        LineMarket.OU -> {
            val value = line.line
                ?: throw IllegalArgumentException("для OU-линии отсутствует значение line")
            require(value.compareTo(BigDecimal("2.5")) == 0) {
                "OU-линия $value не отображается в Market.OU_2_5"
            }
            Market.OU_2_5
        }

        LineMarket.AH -> throw IllegalArgumentException("рынок AH не отображается в Observation")
    }

    private companion object {
        const val BATCH_SIZE = 500
    }

    private fun outcomeFor(market: Market, match: LineMatch): com.example.doer.shared.Selection? {
        val home = match.homeGoals ?: return null
        val away = match.awayGoals ?: return null
        return when (market) {
            Market.X1X2 -> when {
                home > away -> com.example.doer.shared.Selection.HOME
                home < away -> com.example.doer.shared.Selection.AWAY
                else -> com.example.doer.shared.Selection.DRAW
            }

            Market.OU_2_5 -> if (home + away > 2) {
                com.example.doer.shared.Selection.OVER
            } else {
                com.example.doer.shared.Selection.UNDER
            }
        }
    }
}
