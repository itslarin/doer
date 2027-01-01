package com.example.doer.feed.football

import com.example.doer.shared.FixtureId
import com.example.doer.shared.football.Market
import com.example.doer.shared.Money
import com.example.doer.shared.Selection
import com.example.doer.strategy.StrategyDescriptor
import java.math.BigDecimal
import java.time.Instant

enum class BetOutcome {
    WON,
    LOST,
    VOID,
    PENDING,
}

/**
 * Одна ставка replay. [odds] — исполненная цена; [closingReferenceOdds] — сырая
 * закрывающая котировка Pinnacle по тому же рынку/исходу (если есть) для будущего CLV;
 * сама метрика CLV в тонком скелете не считается ([ClvSkeleton.value] = null).
 *
 * [season]/[leagueCode] — атрибуция ставки для страт валидации (рынок × лига);
 * [strategyProbability] — вероятность выбранного исхода по стратегии для калибровки;
 * [marketOutcome] — фактический исход рынка (null для PENDING/VOID).
 */
data class ReplayBet(
    val fixtureId: FixtureId,
    val market: Market,
    val selection: Selection,
    val stake: Money,
    val odds: BigDecimal,
    val placedAt: Instant,
    val outcome: BetOutcome,
    val payout: Money,
    val profit: Money,
    val closingReferenceOdds: BigDecimal?,
    /** Полный набор закрывающих котировок Pinnacle по рынку ставки (для Shin/proportional). */
    val closingMarketOdds: Map<Selection, BigDecimal>? = null,
    val season: String? = null,
    val leagueCode: String? = null,
    val strategyProbability: BigDecimal? = null,
    val marketOutcome: Selection? = null,
) {
    val clvReferenceAvailable: Boolean get() = closingReferenceOdds != null
}

/**
 * CLV-скелет отчёта: покрытие эталоном и явное отсутствие метрики до CAP-VALIDATE
 * (снятие маржи Shin — ADR-0010/0012). Метрика не подменяется суррогатом.
 */
data class ClvSkeleton(
    val betsTotal: Int,
    val betsWithReference: Int,
    val referenceShare: BigDecimal,
    val value: BigDecimal? = null,
    val note: String =
        "CLV не рассчитан: тонкий скелет; эталон Pinnacle closing со снятой маржой — CAP-VALIDATE",
)

/**
 * Отчёт одного replay-прогона сезона.
 *
 * Денежные поля: [turnover] — сумма ставок расчётных (WON/LOST/VOID) позиций;
 * [pnl] — реализованный P&L по расчётным позициям; [roi] = pnl / turnover (null без
 * расчётных ставок); [closingBankroll] — фактический Bankroll счёта в Ledger
 * (включает списанные ставки открытых позиций, поэтому может отличаться от
 * opening + pnl на [openPositions]). [notice] обязан явно помечать прогон стратегии
 * с `producesEvidence=false` как не-доказательство.
 */
data class ReplayReport(
    val season: String,
    val leagueCode: String?,
    val strategy: StrategyDescriptor,
    val producesEvidence: Boolean,
    val notice: String,
    val fixturesTotal: Int,
    val betsPlaced: Int,
    val betsSettled: Int,
    val openPositions: Int,
    val turnover: Money,
    val pnl: Money,
    val roi: BigDecimal?,
    val openingBankroll: Money,
    val closingBankroll: Money,
    val bets: List<ReplayBet>,
    val clv: ClvSkeleton,
)
