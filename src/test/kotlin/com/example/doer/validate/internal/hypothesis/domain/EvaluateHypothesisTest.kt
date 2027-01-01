package com.example.doer.validate.internal.hypothesis.domain

import com.example.doer.shared.Selection
import com.example.doer.validate.hypothesis.HypothesisTestSupport
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigDecimal

class EvaluateHypothesisTest {

    private val replicates = 200

    @Test
    fun `разбиение по сезону раскладывает in и out раздельно, прочие метки вне выборки`() {
        val protocol = HypothesisTestSupport.protocol()
        val inObs = HypothesisTestSupport.positiveObservations(count = 2, season = "2425", prefix = "in")
        val outObs = HypothesisTestSupport.positiveObservations(count = 3, season = "2526", prefix = "out")
        val other = HypothesisTestSupport.positiveObservations(count = 1, season = "2324", prefix = "other")
        val batch = HypothesisTestSupport.batch(inObs + outObs + other)

        val analysis = EvaluateHypothesis.analyze(protocol, batch, replicates)

        assertEquals(listOf("2425"), analysis.inSample.labels)
        assertEquals(listOf("2526"), analysis.outOfSample.labels)
        assertEquals(2, analysis.inSample.metrics.nBets)
        assertEquals(3, analysis.outOfSample.metrics.nBets)
        assertEquals(2, analysis.inSample.metrics.nEvents)
        assertEquals(3, analysis.outOfSample.metrics.nEvents)
    }

    @Test
    fun `разбиение по турниру и пересечение события между split - отказ`() {
        val protocol = HypothesisTestSupport.protocol(
            dimension = SplitDimension.TOURNAMENT,
            inSample = listOf("E0"),
            outOfSample = listOf("E1"),
            datasetSeasons = listOf("2425"),
        )
        val inObs = HypothesisTestSupport.observation("e0-1", season = "2425", league = "E0")
        val outObs = HypothesisTestSupport.observation("e1-1", season = "2425", league = "E1")
        val (inSample, outOfSample) = EvaluateHypothesis.partition(protocol.split, listOf(inObs, outObs))
        assertEquals(listOf("e0-1"), inSample.map { it.eventId })
        assertEquals(listOf("e1-1"), outOfSample.map { it.eventId })

        val sharedIn = HypothesisTestSupport.observation("shared", season = "2425", league = "E0")
        val sharedOut = HypothesisTestSupport.observation("shared", season = "2425", league = "E1")
        val error = assertThrows(IllegalArgumentException::class.java) {
            EvaluateHypothesis.partition(protocol.split, listOf(sharedIn, sharedOut))
        }
        assertTrue(error.message!!.contains("пересечение in_sample и out_of_sample по событию shared"), error.message)
    }

    @Test
    fun `пустой OOS даёт нулевые метрики, p=1 и решение INSUFFICIENT_DATA`() {
        val protocol = HypothesisTestSupport.protocol()
        val inObs = HypothesisTestSupport.positiveObservations(count = 5, season = "2425", prefix = "in")
        val batch = HypothesisTestSupport.batch(inObs, comparator = emptyList())

        val analysis = EvaluateHypothesis.analyze(protocol, batch, replicates)

        val oos = analysis.outOfSample.metrics
        assertEquals(0, oos.nBets)
        assertEquals(0, oos.nEvents)
        assertEquals(0, oos.nSettledBets)
        assertEquals(0, oos.nClvBets)
        assertEquals(0, BigDecimal.ZERO.compareTo(oos.clvCoverage))
        assertEquals(0, BigDecimal.ZERO.compareTo(oos.turnover))
        assertEquals(0, BigDecimal.ZERO.compareTo(oos.pnl))
        assertEquals(0, BigDecimal.ZERO.compareTo(oos.roiNet))
        assertNull(oos.clvShin)
        assertNull(oos.clvProportional)
        assertNull(oos.roiBootstrap)
        assertNull(analysis.calibration)
        assertNull(analysis.comparator)
        assertEquals(0, BigDecimal.ONE.compareTo(analysis.rawP))

        val family = FamilyCorrectionCalculator.correct(
            familyId = protocol.familyId,
            familySize = protocol.familySize,
            alpha = protocol.decisionRule.alpha,
            target = FamilyHypothesisRef(protocol.id, protocol.version),
            targetRawP = analysis.rawP,
            registered = listOf(FamilyHypothesisRef(protocol.id, protocol.version)),
        )
        val outcome = HypothesisDecision.decide(
            protocol = protocol,
            oos = oos,
            family = family,
            comparatorAvailable = analysis.comparator != null,
        )
        assertEquals(Decision.INSUFFICIENT_DATA, outcome.decision)
        assertTrue(outcome.reasons.any { it.contains("OOS пуст") }, outcome.reasons.toString())
    }

    @Test
    fun `метрики OOS считают ROI, покрытие, CLV, калибровку, компаратор и воспроизводимы`() {
        val protocol = HypothesisTestSupport.protocol()
        val outObs = HypothesisTestSupport.positiveObservations(count = 10, season = "2526", prefix = "out")
        val rejected = HypothesisTestSupport.observation(
            eventId = "rejected",
            season = "2526",
            odds = "2.2",
            pnl = "999.00",
            accepted = false,
        )
        val batch = HypothesisTestSupport.batch(
            observations = outObs + rejected,
            comparator = HypothesisTestSupport.positiveObservations(count = 10, prefix = "cmp"),
        )

        val analysis = EvaluateHypothesis.analyze(protocol, batch, replicates)
        val metrics = analysis.outOfSample.metrics

        assertEquals(10, metrics.nBets)
        assertEquals(10, metrics.nEvents)
        assertEquals(10, metrics.nSettledBets)
        assertEquals(10, metrics.nClvBets)
        assertEquals(0, BigDecimal.ONE.compareTo(metrics.clvCoverage))
        assertEquals(0, BigDecimal("1000.00").compareTo(metrics.turnover))
        assertEquals(0, BigDecimal("100.00").compareTo(metrics.pnl))
        assertEquals(0, BigDecimal("0.10").compareTo(metrics.roiNet))
        val shin = requireNotNull(metrics.clvShin)
        assertTrue(shin.mean.signum() > 0, "CLV Shin должен быть положительным: ${shin.mean}")
        assertEquals(10, shin.nBets)
        assertEquals(10, shin.nEvents)
        val proportional = requireNotNull(metrics.clvProportional)
        assertTrue(proportional.mean.signum() > 0, "CLV proportional должен быть положительным")
        val roi = requireNotNull(metrics.roiBootstrap)
        assertEquals(0, BigDecimal("0.10").compareTo(roi.mean))
        assertEquals(10, roi.nBets)
        assertEquals(10, roi.nEvents)

        val calibration = requireNotNull(analysis.calibration)
        assertEquals(1, calibration.size)
        val entry = calibration.single()
        assertEquals("E0", entry.league)
        assertEquals(10, entry.nBets)
        assertTrue(entry.strategyLogLoss.signum() > 0)
        assertTrue(entry.marketLogLoss.signum() > 0)

        val comparator = requireNotNull(analysis.comparator)
        assertEquals(protocol.comparator.name, comparator.name)
        assertEquals(10, comparator.metrics.nBets)
        assertEquals(0, BigDecimal("0.10").compareTo(comparator.metrics.roiNet))

        val repeated = EvaluateHypothesis.analyze(
            protocol,
            batch.copy(observations = batch.observations.reversed()),
            replicates,
        )
        assertEquals(analysis, repeated)
        assertEquals(EvaluateHypothesis.inputHash(batch), EvaluateHypothesis.inputHash(batch.copy(observations = batch.observations.reversed())))
    }

    @Test
    fun `калибровка отсутствует без strategy_probability, компаратор без OOS-ставок отсутствует`() {
        val protocol = HypothesisTestSupport.protocol()
        val outObs = HypothesisTestSupport.positiveObservations(count = 10, season = "2526", prefix = "out")
            .map { it.copy(strategyProbability = null) }
        val batch = HypothesisTestSupport.batch(
            observations = outObs,
            comparator = HypothesisTestSupport.positiveObservations(count = 5, season = "2425", prefix = "cmp-in"),
        )

        val analysis = EvaluateHypothesis.analyze(protocol, batch, replicates)
        assertNull(analysis.calibration)
        assertNull(analysis.comparator)
    }

    @Test
    fun `расхождение знака CLV Shin и proportional при положительной основной метрике даёт REJECT_CANDIDATE`() {
        val protocol = HypothesisTestSupport.protocol()
        val closing = mapOf(
            Selection.HOME to BigDecimal("1.20"),
            Selection.DRAW to BigDecimal("6.00"),
            Selection.AWAY to BigDecimal("12.00"),
        )
        val observations = (1..10).map { index ->
            HypothesisTestSupport.observation(
                eventId = "out-$index",
                season = "2526",
                odds = "1.28",
                pnl = "-1.00",
                won = false,
                marketOutcome = Selection.AWAY,
                closingOdds = closing,
            )
        }
        val batch = HypothesisTestSupport.batch(
            observations = observations,
            comparator = HypothesisTestSupport.positiveObservations(prefix = "cmp"),
        )

        val analysis = EvaluateHypothesis.analyze(protocol, batch, replicates)
        val shin = requireNotNull(analysis.outOfSample.metrics.clvShin)
        val proportional = requireNotNull(analysis.outOfSample.metrics.clvProportional)
        assertTrue(shin.mean.signum() > 0, "Shin mean=${shin.mean}")
        assertTrue(proportional.mean.signum() < 0, "proportional mean=${proportional.mean}")
        assertTrue(HypothesisDecision.clvSignMismatch(analysis.outOfSample.metrics))

        val family = FamilyCorrectionCalculator.correct(
            familyId = protocol.familyId,
            familySize = protocol.familySize,
            alpha = protocol.decisionRule.alpha,
            target = FamilyHypothesisRef(protocol.id, protocol.version),
            targetRawP = analysis.rawP,
            registered = listOf(FamilyHypothesisRef(protocol.id, protocol.version)),
        )
        val outcome = HypothesisDecision.decide(
            protocol = protocol,
            oos = analysis.outOfSample.metrics,
            family = family,
            comparatorAvailable = analysis.comparator != null,
        )
        assertEquals(Decision.REJECT_CANDIDATE, outcome.decision)
        assertTrue(outcome.reasons.any { it.contains("знак CLV") }, outcome.reasons.toString())
    }

    @Test
    fun `inputHash чувствителен к данным и версии источника`() {
        val batch = HypothesisTestSupport.batch(HypothesisTestSupport.positiveObservations(count = 2))
        val base = EvaluateHypothesis.inputHash(batch)
        val changedPnl = batch.copy(
            observations = batch.observations.mapIndexed { index, obs ->
                if (index == 0) obs.copy(pnl = BigDecimal("11.00")) else obs
            },
        )
        val changedVersion = batch.copy(sourceVersion = "test-source-v2")
        assertTrue(base != EvaluateHypothesis.inputHash(changedPnl))
        assertTrue(base != EvaluateHypothesis.inputHash(changedVersion))
        assertFalse(base.isEmpty())
        assertTrue(Regex("^[0-9a-f]{64}$").matches(base))
    }
}
