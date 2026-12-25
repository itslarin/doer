package com.example.doer.report

import com.example.doer.shared.AccountId
import com.example.doer.shared.BundleId
import com.example.doer.shared.Money
import com.example.doer.shared.OrderId
import com.example.doer.shared.SourceId
import java.math.BigDecimal
import java.time.Instant

/** Категории track record источника (03-domain-model, ADR-0028). */
enum class TrackRecordOutcome { WON, LOST, NOT_ACTIONABLE, UNRESOLVED }

/** Решение стратегии счёта по рекомендации (ADR-0028). */
enum class StrategyDecision { COMPOSED, REFUSED, NOT_APPLICABLE }

data class TrackRecordCounts(
    val won: Int = 0,
    val lost: Int = 0,
    val notActionable: Int = 0,
    val unresolved: Int = 0,
) {
    init {
        require(listOf(won, lost, notActionable, unresolved).all { it >= 0 }) {
            "счётчики track record не могут быть отрицательными"
        }
    }

    val total: Int get() = won + lost + notActionable + unresolved
}

/**
 * Append-only запись атрибуции рекомендации в разрезе счёта (REQ-REPORT-002,
 * ADR-0028): `Source` отвечает за рекомендацию, `Strategy` — за композицию/сайзинг.
 * `turnover`/`realizedPnl` относятся к стратегии и непусты только для `COMPOSED`.
 */
data class TrackRecordRecord(
    val recordId: String,
    val accountId: AccountId,
    val sourceId: SourceId,
    val strategyVersion: String,
    val recommendationId: String,
    val bundleId: BundleId? = null,
    val orderId: OrderId? = null,
    val recordedAt: Instant,
    val outcome: TrackRecordOutcome,
    val strategyDecision: StrategyDecision,
    val turnover: Money = Money.ZERO,
    val realizedPnl: Money = Money.ZERO,
) {
    init {
        require(recordId.isNotBlank()) { "recordId не может быть пустым" }
        require(accountId.value.isNotBlank()) { "accountId не может быть пустым" }
        require(sourceId.value.isNotBlank()) { "sourceId не может быть пустым" }
        require(strategyVersion.isNotBlank()) { "strategyVersion не может быть пустой" }
        require(recommendationId.isNotBlank()) { "recommendationId не может быть пустым" }
        require(turnover.units.signum() >= 0) { "turnover не может быть отрицательным" }
        if (strategyDecision != StrategyDecision.COMPOSED) {
            require(turnover.units.signum() == 0 && realizedPnl.units.signum() == 0) {
                "turnover/realizedPnl допустимы только для COMPOSED"
            }
        }
    }
}

data class SourceTrackRecordRow(
    val sourceId: SourceId,
    val counts: TrackRecordCounts,
    val total: Int,
) {
    init {
        require(sourceId.value.isNotBlank()) { "sourceId не может быть пустым" }
        require(total == counts.total) { "total должен совпадать с суммой counts" }
    }
}

data class StrategyTrackRecordRow(
    val strategyVersion: String,
    val recommendations: Int,
    val composed: Int,
    val refused: Int,
    val counts: TrackRecordCounts,
    val turnover: Money,
    val realizedPnl: Money,
    val roi: BigDecimal?,
) {
    init {
        require(strategyVersion.isNotBlank()) { "strategyVersion не может быть пустой" }
        require(recommendations >= 0 && composed >= 0 && refused >= 0) {
            "счётчики стратегии не могут быть отрицательными"
        }
        require(composed + refused <= recommendations) {
            "composed + refused не может превышать recommendations"
        }
        require(counts.total == composed) { "counts должны покрывать только composed-записи" }
        require(turnover.units.signum() >= 0) { "turnover не может быть отрицательным" }
        val positiveTurnover = turnover.units.signum() > 0
        require(positiveTurnover == (roi != null)) {
            "roi задаётся тогда и только тогда, когда turnover положителен"
        }
    }
}

data class TrackRecordReport(
    val sources: List<SourceTrackRecordRow>,
    val strategies: List<StrategyTrackRecordRow>,
)
