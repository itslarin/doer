package com.example.doer.validate.hypothesis

import com.example.doer.shared.soccer.Market
import com.example.doer.shared.Selection
import com.example.doer.validate.internal.domain.CalibrationEntry
import com.example.doer.validate.internal.domain.MetricSummary
import com.example.doer.validate.internal.hypothesis.adapter.outbound.json.HypothesisJson
import com.example.doer.validate.internal.hypothesis.domain.ComparatorEvaluation
import com.example.doer.validate.internal.hypothesis.domain.ComparatorSpec
import com.example.doer.validate.internal.hypothesis.domain.DatasetSelector
import com.example.doer.validate.internal.hypothesis.domain.Decision
import com.example.doer.validate.internal.hypothesis.domain.DecisionRule
import com.example.doer.validate.internal.hypothesis.domain.EvaluationMetrics
import com.example.doer.validate.internal.hypothesis.domain.EvaluationSource
import com.example.doer.validate.internal.hypothesis.domain.FamilyCorrectionCalculator
import com.example.doer.validate.internal.hypothesis.domain.FamilyHypothesisRef
import com.example.doer.validate.internal.hypothesis.domain.HypothesisEvaluation
import com.example.doer.validate.internal.hypothesis.domain.HypothesisProtocol
import com.example.doer.validate.internal.hypothesis.domain.HypothesisRule
import com.example.doer.validate.internal.hypothesis.domain.HypothesisVersion
import com.example.doer.validate.internal.hypothesis.domain.MetricDefinition
import com.example.doer.validate.internal.hypothesis.domain.Observation
import com.example.doer.validate.internal.hypothesis.domain.ObservationBatch
import com.example.doer.validate.internal.hypothesis.domain.OosSplit
import com.example.doer.validate.internal.hypothesis.domain.PrimaryMetric
import com.example.doer.validate.internal.hypothesis.domain.SplitDimension
import com.example.doer.validate.internal.hypothesis.domain.SplitEvaluation
import com.example.doer.validate.internal.hypothesis.domain.SplitMetrics
import java.math.BigDecimal
import java.time.Instant

/** Общие детерминированные фикстуры исследовательского слоя гипотез. */
object HypothesisTestSupport {
    val generatedAt: Instant = Instant.parse("2026-12-26T12:00:00Z")

    val closingX1x2: Map<Selection, BigDecimal> = mapOf(
        Selection.HOME to BigDecimal("2.00"),
        Selection.DRAW to BigDecimal("3.50"),
        Selection.AWAY to BigDecimal("4.00"),
    )

    fun protocol(
        id: String = "line-drop-away",
        version: Int = 1,
        familyId: String = "line-movement",
        familySize: Int = 1,
        inSample: List<String> = listOf("2425"),
        outOfSample: List<String> = listOf("2526"),
        dimension: SplitDimension = SplitDimension.SEASON,
        primaryMetric: PrimaryMetric = PrimaryMetric.CLV_SHIN,
        alpha: String = "0.05",
        minOosEvents: Int = 2,
        minOosBets: Int = 2,
        minClvCoverage: String = "0.5",
        seed: Long = 0,
        datasetSeasons: List<String> = listOf("2425", "2526"),
    ): HypothesisProtocol = HypothesisProtocol(
        id = id,
        version = HypothesisVersion(version),
        familyId = familyId,
        familySize = familySize,
        rule = HypothesisRule(
            description = "падение линии перед стартом",
            parameters = mapOf("drop" to "0.03"),
        ),
        dataset = DatasetSelector(
            source = "replay-csv",
            seasons = datasetSeasons,
            tournaments = emptyList(),
        ),
        split = OosSplit(
            dimension = dimension,
            inSample = inSample,
            outOfSample = outOfSample,
        ),
        comparator = ComparatorSpec("baseline-no-drop", "база без падения линии"),
        primaryMetric = primaryMetric,
        decisionRule = DecisionRule(
            alpha = BigDecimal(alpha),
            minOosEvents = minOosEvents,
            minOosBets = minOosBets,
            minClvCoverage = BigDecimal(minClvCoverage),
        ),
        metricDefinition = MetricDefinition(
            description = "CLV против Pinnacle closing (Shin)",
            reference = "pinnacle-closing-shin",
            direction = "greater",
        ),
        seed = seed,
        sources = listOf("RES-02"),
    )

    fun observation(
        eventId: String,
        season: String = "2526",
        league: String = "E0",
        selection: Selection = Selection.HOME,
        odds: String = "2.20",
        stake: String = "100.00",
        pnl: String = "10.00",
        won: Boolean? = true,
        marketOutcome: Selection? = null,
        closingOdds: Map<Selection, BigDecimal>? = closingX1x2,
        strategyProbability: String? = "0.5500000000",
        accepted: Boolean = true,
        settled: Boolean = true,
    ): Observation = Observation(
        eventId = eventId,
        season = season,
        tournament = league,
        market = Market.X1X2,
        league = league,
        selection = selection,
        accepted = accepted,
        settled = settled,
        odds = BigDecimal(odds),
        stake = BigDecimal(stake),
        pnl = BigDecimal(pnl),
        won = won,
        marketOutcome = marketOutcome,
        closingOdds = closingOdds,
        strategyProbability = strategyProbability?.let { BigDecimal(it) },
    )

    fun positiveObservations(
        count: Int = 10,
        season: String = "2526",
        prefix: String = "out",
        pnl: String = "10.00",
        odds: String = "2.20",
    ): List<Observation> = (1..count).map { index ->
        observation(
            eventId = "$prefix-$index",
            season = season,
            odds = odds,
            pnl = pnl,
        )
    }

    fun batch(
        observations: List<Observation>,
        comparator: List<Observation>? = positiveObservations(prefix = "cmp"),
        sourceVersion: String = "test-source-v1",
    ): ObservationBatch = ObservationBatch(
        observations = observations,
        comparator = comparator,
        sourceVersion = sourceVersion,
    )

    fun summary(
        mean: String = "0.0500000000",
        ciLow: String = "0.0200000000",
        ciHigh: String = "0.0800000000",
        nBets: Int = 10,
        nEvents: Int = 5,
    ): MetricSummary = MetricSummary(
        mean = BigDecimal(mean),
        ciLow = BigDecimal(ciLow),
        ciHigh = BigDecimal(ciHigh),
        nBets = nBets,
        nEvents = nEvents,
    )

    fun metrics(
        nBets: Int = 10,
        nEvents: Int = 5,
        settled: Int = 10,
        clvCoverage: String = "1.00",
        clvShin: MetricSummary? = summary(),
        clvProportional: MetricSummary? = summary(mean = "0.0400000000", ciLow = "0.0100000000", ciHigh = "0.0700000000"),
        roiNet: String = "0.10",
        roiBootstrap: MetricSummary? = summary(mean = "0.10", ciLow = "0.05", ciHigh = "0.15"),
    ): EvaluationMetrics = EvaluationMetrics(
        nBets = nBets,
        nEvents = nEvents,
        nSettledBets = settled,
        nClvBets = if (clvShin != null) nBets else 0,
        clvCoverage = BigDecimal(clvCoverage),
        turnover = BigDecimal("1000.0000000000"),
        pnl = BigDecimal("100.0000000000"),
        roiNet = BigDecimal(roiNet),
        clvShin = clvShin,
        clvProportional = clvProportional,
        roiBootstrap = roiBootstrap,
    )

    fun evaluation(
        protocol: HypothesisProtocol = protocol(),
        decision: Decision = Decision.CONTINUE_RESEARCH,
        generatedAt: Instant = this.generatedAt,
        rawP: String = "0.010000000000",
        metrics: EvaluationMetrics = metrics(),
        comparator: ComparatorEvaluation? = ComparatorEvaluation("baseline-no-drop", metrics()),
        calibration: List<CalibrationEntry>? = listOf(
            CalibrationEntry(
                market = Market.X1X2,
                league = "E0",
                strategyLogLoss = BigDecimal("0.6300000000"),
                marketLogLoss = BigDecimal("0.6200000000"),
                nBets = 10,
                calibrationFailed = false,
                note = "oos",
            ),
        ),
    ): HypothesisEvaluation {
        val raw = BigDecimal(rawP)
        val family = FamilyCorrectionCalculator.correct(
            familyId = protocol.familyId,
            familySize = protocol.familySize,
            alpha = protocol.decisionRule.alpha,
            target = FamilyHypothesisRef(protocol.id, protocol.version),
            targetRawP = raw,
            registered = listOf(FamilyHypothesisRef(protocol.id, protocol.version)),
        )
        return HypothesisEvaluation(
            protocolId = protocol.id,
            protocolVersion = protocol.version,
            protocolHash = HypothesisJson.protocolHash(protocol),
            familyId = protocol.familyId,
            familySize = protocol.familySize,
            generatedAt = generatedAt,
            source = EvaluationSource(
                dataset = protocol.dataset,
                inputHash = "a".repeat(64),
                sourceVersion = "test-source-v1",
            ),
            splits = SplitEvaluation(
                dimension = protocol.split.dimension,
                inSample = SplitMetrics(protocol.split.inSample, metrics()),
                outOfSample = SplitMetrics(protocol.split.outOfSample, metrics),
            ),
            comparator = comparator,
            calibration = calibration,
            family = family,
            decision = decision,
            reasons = listOf("тестовая причина с числами"),
        )
    }
}
