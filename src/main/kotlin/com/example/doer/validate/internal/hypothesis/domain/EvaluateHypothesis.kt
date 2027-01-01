package com.example.doer.validate.internal.hypothesis.domain

import com.example.doer.shared.FixtureId
import com.example.doer.shared.soccer.selections
import com.example.doer.validate.internal.domain.Calibration
import com.example.doer.validate.internal.domain.CalibrationEntry
import com.example.doer.validate.internal.domain.CalibrationObservation
import com.example.doer.validate.internal.domain.ClusterBootstrap
import com.example.doer.validate.internal.domain.ClusteredObservation
import com.example.doer.validate.internal.domain.ClvBet
import com.example.doer.validate.internal.domain.ClvCalculator
import com.example.doer.validate.internal.domain.MarginMethod
import com.example.doer.validate.internal.domain.MetricSummary
import java.math.BigDecimal
import java.math.RoundingMode
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

/** Результат расчёта гипотезы до семейной поправки и правила решения. */
data class HypothesisAnalysis(
    val inSample: SplitMetrics,
    val outOfSample: SplitMetrics,
    val comparator: ComparatorEvaluation?,
    val calibration: List<CalibrationEntry>?,
    val rawP: BigDecimal,
    val inputHash: String,
)

/**
 * Домен оценки гипотезы (ADR-0040, REQ-VALIDATE-009):
 * разбиение наблюдений по OOS-протоколу, метрики по split (ROI net, CLV Shin и
 * proportional с проверкой знака, покрытие, n), кластерный bootstrap по event_id
 * с seed протокола, калибровка при наличии strategy_probability и компаратор
 * тем же расчётом на OOS.
 */
object EvaluateHypothesis {
    private const val SCALE = 10

    fun analyze(
        protocol: HypothesisProtocol,
        batch: ObservationBatch,
        replicates: Int = 10_000,
    ): HypothesisAnalysis {
        require(replicates >= 1) { "replicates должен быть ≥ 1" }
        val (inObs, outObs) = partition(protocol.split, batch.observations)
        val comparatorObs = batch.comparator
            ?.let { comparator -> partition(protocol.split, comparator).second }
            ?.takeIf { it.isNotEmpty() }
        val inMetrics = metrics(inObs, protocol.seed, replicates)
        val outMetrics = metrics(outObs, protocol.seed, replicates)
        val comparator = comparatorObs?.let { obs ->
            ComparatorEvaluation(
                name = protocol.comparator.name,
                metrics = metrics(obs, protocol.seed, replicates),
            )
        }
        val calibration = calibration(outObs)
        val primarySummary = HypothesisDecision.primarySummary(protocol, outMetrics)
        val rawP = HypothesisDecision.oneSidedPValue(primarySummary)
        return HypothesisAnalysis(
            inSample = SplitMetrics(protocol.split.inSample, inMetrics),
            outOfSample = SplitMetrics(protocol.split.outOfSample, outMetrics),
            comparator = comparator,
            calibration = calibration,
            rawP = rawP,
            inputHash = inputHash(batch),
        )
    }

    /** Разбиение наблюдений по значениям протокола; пересечение по событию — отказ. */
    fun partition(
        split: OosSplit,
        observations: List<Observation>,
    ): Pair<List<Observation>, List<Observation>> {
        val inLabels = split.inSample.toSet()
        val outLabels = split.outOfSample.toSet()
        val inObs = mutableListOf<Observation>()
        val outObs = mutableListOf<Observation>()
        val eventSplit = HashMap<String, Boolean>()

        for (observation in observations) {
            val label = when (split.dimension) {
                SplitDimension.SEASON -> observation.season
                SplitDimension.TOURNAMENT -> observation.tournament
            }
            val inMatch = label != null && label in inLabels
            val outMatch = label != null && label in outLabels
            if (inMatch && outMatch) {
                throw IllegalArgumentException(
                    "событие ${observation.eventId} входит и в in_sample, и в out_of_sample",
                )
            }
            val isIn = when {
                inMatch -> true
                outMatch -> false
                else -> continue
            }
            val previous = eventSplit.putIfAbsent(observation.eventId, isIn)
            if (previous != null && previous != isIn) {
                throw IllegalArgumentException(
                    "пересечение in_sample и out_of_sample по событию ${observation.eventId}",
                )
            }
            if (isIn) inObs += observation else outObs += observation
        }
        return inObs to outObs
    }

    fun metrics(
        observations: List<Observation>,
        seed: Long,
        replicates: Int,
    ): EvaluationMetrics {
        val accepted = observations.filter { it.accepted }
        val settled = accepted.filter { it.settled }
        val turnover = settled.fold(BigDecimal.ZERO) { acc, obs -> acc + obs.stake }
        val pnl = settled.fold(BigDecimal.ZERO) { acc, obs -> acc + obs.pnl }
        val roiNet = if (turnover.signum() > 0) {
            pnl.divide(turnover, SCALE, RoundingMode.HALF_UP)
        } else {
            BigDecimal.ZERO.setScale(SCALE, RoundingMode.HALF_UP)
        }
        val clvBets = accepted.map { obs ->
            ClvBet(
                fixtureId = FixtureId(obs.eventId),
                market = obs.market,
                selection = obs.selection,
                oddsTaken = obs.odds,
                closingOdds = obs.closingOdds,
            )
        }
        val clvResult = ClvCalculator().calculate(clvBets)
        val bootstrap = ClusterBootstrap(seed = seed, replicates = replicates)
        val shinSummary = clvSummary(clvResult.shin, bootstrap)
        val proportionalSummary = clvSummary(clvResult.proportional, bootstrap)
        val nClvBets = clvResult.shin.nBets
        val coverage = if (accepted.isEmpty()) {
            BigDecimal.ZERO.setScale(SCALE, RoundingMode.HALF_UP)
        } else {
            BigDecimal.valueOf(nClvBets.toLong())
                .divide(BigDecimal.valueOf(accepted.size.toLong()), SCALE, RoundingMode.HALF_UP)
        }
        val roiBootstrap = if (settled.isEmpty()) {
            null
        } else {
            val interval = bootstrap.interval(
                settled.map { ClusteredObservation(FixtureId(it.eventId), it) },
            ) { values ->
                val totalStake = values.fold(BigDecimal.ZERO) { acc, obs -> acc + obs.stake }
                if (totalStake.signum() <= 0) {
                    null
                } else {
                    val totalPnl = values.fold(BigDecimal.ZERO) { acc, obs -> acc + obs.pnl }
                    totalPnl.divide(totalStake, SCALE, RoundingMode.HALF_UP)
                }
            }
            interval?.let {
                MetricSummary(
                    mean = roiNet,
                    ciLow = it.ciLow,
                    ciHigh = it.ciHigh,
                    nBets = it.nBets,
                    nEvents = it.nEvents,
                )
            }
        }
        return EvaluationMetrics(
            nBets = accepted.size,
            nEvents = accepted.map { it.eventId }.distinct().size,
            nSettledBets = settled.size,
            nClvBets = nClvBets,
            clvCoverage = coverage,
            turnover = turnover,
            pnl = pnl,
            roiNet = roiNet,
            clvShin = shinSummary,
            clvProportional = proportionalSummary,
            roiBootstrap = roiBootstrap,
        )
    }

    private fun clvSummary(
        aggregate: com.example.doer.validate.internal.domain.ClvAggregate,
        bootstrap: ClusterBootstrap,
    ): MetricSummary? {
        val mean = aggregate.mean ?: return null
        val observations = aggregate.entries.map { entry ->
            ClusteredObservation(FixtureId(entry.fixtureId.value), entry.clv)
        }
        val interval = checkNotNull(bootstrap.mean(observations)) {
            "CLV-агрегат ${aggregate.method} без bootstrap-интервала"
        }
        return MetricSummary(
            mean = mean,
            ciLow = interval.ciLow,
            ciHigh = interval.ciHigh,
            nBets = aggregate.nBets,
            nEvents = aggregate.nEvents,
        )
    }

    private fun calibration(oosObservations: List<Observation>): List<CalibrationEntry>? {
        val withProbability = oosObservations.filter {
            it.accepted && it.strategyProbability != null
        }
        if (withProbability.isEmpty()) return null
        val observations = withProbability.map { obs ->
            CalibrationObservation(
                fixtureId = FixtureId(obs.eventId),
                market = obs.market,
                league = obs.league,
                selection = obs.selection,
                strategyProbability = obs.strategyProbability!!,
                closingOdds = obs.closingOdds,
                actualOutcome = actualOutcome(obs),
            )
        }
        val entries = Calibration(MarginMethod.SHIN).evaluate(observations)
            .entries
            .map { it.toEntry() }
        return entries.ifEmpty { null }
    }

    private fun actualOutcome(obs: Observation): com.example.doer.shared.Selection? =
        obs.marketOutcome ?: when (obs.won) {
            true -> obs.selection
            false -> obs.market.selections.singleOrNull { it != obs.selection }
            null -> null
        }

    /** Детерминированный sha256 входа оценки (наблюдения, компаратор, версия источника). */
    fun inputHash(batch: ObservationBatch): String {
        val text = buildString {
            append("source_version=").append(batch.sourceVersion).append('\n')
            append("observations:\n")
            sortedObservations(batch.observations).forEach { append(observationLine(it)).append('\n') }
            append("comparator:\n")
            batch.comparator?.let { comparator ->
                sortedObservations(comparator).forEach { append(observationLine(it)).append('\n') }
            }
        }
        return sha256(text)
    }

    private fun sortedObservations(observations: List<Observation>): List<Observation> =
        observations.sortedWith(
            compareBy(
                { it.eventId },
                { it.season.orEmpty() },
                { it.tournament.orEmpty() },
                { it.market.ordinal },
                { it.selection.ordinal },
                { it.league },
                { it.accepted },
                { it.settled },
                { it.odds },
                { it.stake },
                { it.pnl },
                { it.won?.toString().orEmpty() },
                { it.marketOutcome?.name.orEmpty() },
                { it.strategyProbability?.toPlainString().orEmpty() },
                { closingOddsLine(it) },
            ),
        )

    private fun observationLine(obs: Observation): String = listOf(
        obs.eventId,
        obs.season.orEmpty(),
        obs.tournament.orEmpty(),
        obs.market.name,
        obs.league,
        obs.selection.name,
        obs.accepted,
        obs.settled,
        obs.odds.toPlainString(),
        obs.stake.toPlainString(),
        obs.pnl.toPlainString(),
        obs.won?.toString().orEmpty(),
        obs.marketOutcome?.name.orEmpty(),
        closingOddsLine(obs),
        obs.strategyProbability?.toPlainString().orEmpty(),
    ).joinToString("|")

    private fun closingOddsLine(obs: Observation): String =
        obs.closingOdds?.toSortedMap(compareBy { it.ordinal })
            ?.entries
            ?.joinToString(",") { "${it.key.name}=${it.value.toPlainString()}" }
            .orEmpty()

    private fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
