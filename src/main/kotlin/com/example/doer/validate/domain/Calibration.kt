package com.example.doer.validate.domain

import com.example.doer.risk.Stratum
import com.example.doer.shared.FixtureId
import com.example.doer.shared.football.Market
import com.example.doer.shared.football.toFootballMarket
import com.example.doer.shared.football.toMarketKey
import com.example.doer.shared.Selection
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.ln

/**
 * Наблюдение калибровки по одной ставке: вероятность стратегии для выбранного исхода,
 * фактический исход рынка и полный набор закрывающих котировок Pinnacle (Shin baseline).
 * Если эталона Pinnacle нет, наблюдение не подменяется `MARKET_AVG`.
 */
data class CalibrationObservation(
    val fixtureId: FixtureId,
    val market: Market,
    val league: String,
    val selection: Selection,
    val strategyProbability: BigDecimal,
    val closingOdds: Map<Selection, BigDecimal>?,
    val actualOutcome: Selection?,
) {
    init {
        require(league.isNotBlank()) { "league не может быть пустым" }
        require(strategyProbability > BigDecimal.ZERO && strategyProbability < BigDecimal.ONE) {
            "strategyProbability должна быть в (0,1)"
        }
    }
}

data class CalibrationOutcome(
    val stratum: Stratum,
    /** null — калибровка недоступна (нет полного эталона Pinnacle); не 0 и не подмена. */
    val strategyLogLoss: BigDecimal?,
    val marketLogLoss: BigDecimal?,
    val nBets: Int,
    val note: String? = null,
) {
    init {
        require(nBets >= 0) { "nBets не может быть отрицательным" }
        require((strategyLogLoss == null) == (marketLogLoss == null)) {
            "strategyLogLoss и marketLogLoss должны быть доступны вместе"
        }
    }

    val available: Boolean get() = strategyLogLoss != null && marketLogLoss != null

    /** Провал калибровки — ранний стоп: стратегия хуже рыночного baseline. */
    val calibrationFailed: Boolean
        get() = available && strategyLogLoss!! > marketLogLoss!!

    fun toEntry(): CalibrationEntry = CalibrationEntry(
        market = stratum.market.toFootballMarket()
            ?: error("калибровка поддерживает только футбольные MarketKey: ${stratum.market.value}"),
        league = stratum.league,
        strategyLogLoss = strategyLogLoss ?: BigDecimal.ZERO,
        marketLogLoss = marketLogLoss ?: BigDecimal.ZERO,
        nBets = nBets,
        calibrationFailed = calibrationFailed,
        note = note,
    )
}

data class CalibrationReport(
    val entries: List<CalibrationOutcome>,
) {
    /** Ранний стоп: провал хотя бы одной доступной страты. */
    val failed: Boolean get() = entries.any { it.calibrationFailed }
}

/**
 * Калибровка (REQ-VALIDATE-002, ADR-0024): бинарный log-loss вероятности выбранного
 * исхода стратегии против фактического исхода на покрытом Pinnacle подмножестве;
 * baseline — честная вероятность закрытия Pinnacle (Shin по умолчанию).
 * При отсутствии полного эталона страта помечается «недоступна», без подмены.
 * Провал (log-loss стратегии хуже baseline) — ранний стоп до CLV/ROI и допуска.
 */
class Calibration(
    private val method: MarginMethod = MarginMethod.SHIN,
) {
    fun evaluate(observations: List<CalibrationObservation>): CalibrationReport {
        val grouped = observations.groupBy { Stratum(it.market.toMarketKey(), it.league) }
        val entries = grouped.entries
            .sortedWith(compareBy({ it.key.market.value }, { it.key.league }))
            .map { (stratum, group) -> evaluateStratum(stratum, group) }
        return CalibrationReport(entries)
    }

    private fun evaluateStratum(
        stratum: Stratum,
        observations: List<CalibrationObservation>,
    ): CalibrationOutcome {
        val covered = observations.mapNotNull { observation ->
            val outcome = observation.actualOutcome ?: return@mapNotNull null
            val closingOdds = observation.closingOdds ?: return@mapNotNull null
            val fair = MarginRemoval.fair(method, observation.market, closingOdds)
                ?: return@mapNotNull null
            val marketProbability = fair[observation.selection] ?: return@mapNotNull null
            if (marketProbability <= BigDecimal.ZERO || marketProbability >= BigDecimal.ONE) {
                return@mapNotNull null
            }
            val won = observation.selection == outcome
            CoveredCalibration(
                strategyLoss = binaryLogLoss(observation.strategyProbability.toDouble(), won),
                marketLoss = binaryLogLoss(marketProbability.toDouble(), won),
            )
        }
        if (covered.isEmpty()) {
            return CalibrationOutcome(
                stratum = stratum,
                strategyLogLoss = null,
                marketLogLoss = null,
                nBets = 0,
                note = UNAVAILABLE_NOTE,
            )
        }
        val signalLoss = covered.fold(0.0) { acc, item -> acc + item.strategyLoss }
        val marketLoss = covered.fold(0.0) { acc, item -> acc + item.marketLoss }
        val count = covered.size
        return CalibrationOutcome(
            stratum = stratum,
            strategyLogLoss = BigDecimal.valueOf(signalLoss / count).setScale(SCALE, RoundingMode.HALF_UP),
            marketLogLoss = BigDecimal.valueOf(marketLoss / count).setScale(SCALE, RoundingMode.HALF_UP),
            nBets = count,
        )
    }

    private fun binaryLogLoss(probability: Double, won: Boolean): Double =
        if (won) -ln(probability) else -ln(1.0 - probability)

    private data class CoveredCalibration(
        val strategyLoss: Double,
        val marketLoss: Double,
    )

    companion object {
        const val UNAVAILABLE_NOTE = "калибровка недоступна: нет полного набора Pinnacle closing"
        private const val SCALE = 10
    }
}