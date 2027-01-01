package com.example.doer.validate.internal.domain

import com.example.doer.ledger.PortfolioSnapshot
import com.example.doer.risk.RiskContext
import com.example.doer.risk.RiskPort
import com.example.doer.shared.AccountId
import com.example.doer.shared.Assessment
import com.example.doer.shared.BundleDecision
import com.example.doer.shared.BundleId
import com.example.doer.shared.BundleIntent
import com.example.doer.shared.FixtureId
import com.example.doer.shared.LegIntent
import com.example.doer.shared.soccer.Market
import com.example.doer.shared.soccer.toMarketKey
import com.example.doer.shared.Money
import com.example.doer.shared.Selection
import com.example.doer.shared.VenueId
import com.example.doer.staking.StakingContext
import com.example.doer.staking.StakingPolicyRegistry
import com.example.doer.staking.StakingPolicyResolution
import com.example.doer.staking.StakingPort
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Random
import kotlin.math.ceil

/**
 * Одна расчётная ставка истории для сайзинга/стресса (REQ-VALIDATE-007).
 *
 * [stake] — фактически исполненная ставка (нужна только для наблюдаемого ROI истории,
 * который задаёт сдвиг стресс-сценария); [fairProb] — вероятность исхода по стратегии
 * для контекста сайзинга; [odds] — исполненный коэффициент.
 */
data class SizingStressBet(
    val fixtureId: FixtureId,
    val market: Market,
    val selection: Selection,
    val odds: BigDecimal,
    val won: Boolean,
    val stake: BigDecimal,
    val fairProb: BigDecimal,
) {
    init {
        require(odds > BigDecimal.ONE) { "odds должен быть > 1.0" }
        require(stake >= BigDecimal.ZERO) { "stake не может быть отрицательным" }
        require(fairProb > BigDecimal.ZERO && fairProb <= BigDecimal.ONE) {
            "fairProb должен быть в (0,1]"
        }
    }

    /** Историческая прибыль ставки при исполненной ставке (VOID/PENDING сюда не попадают). */
    val historicalProfit: BigDecimal
        get() = stake.multiply(if (won) odds.subtract(BigDecimal.ONE) else BigDecimal.ONE.negate())
}

/** Результат сайзинга и двух стресс-сценариев: базовые метрики и ROI=0 / ROI=−2%. */
data class SizingStressResult(
    val sizing: SizingMetrics,
    val stress: List<StressEntry>,
)

/**
 * Monte Carlo / кластерный bootstrap сайзинга по событиям (REQ-VALIDATE-007, ADR-0024):
 * события (`fixtureId`) пересэмплируются с возвращением целиком, все ставки события
 * попадают в реплику вместе; число событий в реплике равно числу событий истории.
 *
 * В каждой реплике проигрывается путь счёта: `StakingPolicy` предлагает ставку от
 * доступного банкролла, единый `RiskPort` обрезает или отклоняет, исход ставки меняет
 * банкролл. Метрики:
 * - `P(ruin)` — доля путей, где банкролл исчерпан (≤ 0) или политика больше не может
 *   предложить положительную ставку;
 * - `P(просадка > X)` — доля путей с максимальной просадкой от пика больше порога X;
 * - `max_required_stake` — максимальная фактически потребовавшаяся ставка по всем путям;
 * - `CVaR` — средний терминальный возврат худших 5% путей.
 *
 * Стресс-сценарий ROI=r задаёт желаемую эмпирическую доходность выборки: прибыль каждой
 * ставки сдвигается на `(наблюдаемый ROI − r) × ставка`. Сдвиг сохраняет исходы
 * (выигрыш/проигрыш) и разброс, но убирает наблюдаемый край; при r=0 и r=−2% получается
 * «край исчез» и «край отрицательный». Оба сценария считаются на одних и тех же
 * репликах, поэтому различия объясняются только сдвигом ROI, а не другой выборкой.
 *
 * Детерминизм: одинаковые вход, seed и число реплик дают одинаковые метрики.
 * Порог просадки передаётся снаружи (конституция счёта, Q-0014); значение по умолчанию
 * в коде отсутствует.
 */
class SizingStress(
    private val stakingPolicies: StakingPolicyRegistry,
    private val risk: RiskPort,
    private val accountId: AccountId,
    private val drawdownThreshold: BigDecimal,
    private val simulations: Int = 1_000,
    private val seed: Long = 0,
    private val venueId: VenueId = VenueId("SIM"),
) {
    init {
        require(drawdownThreshold >= BigDecimal.ZERO && drawdownThreshold <= BigDecimal.ONE) {
            "drawdownThreshold должен быть в [0,1]"
        }
        require(simulations >= 1) { "simulations должен быть ≥ 1" }
    }

    fun run(bets: List<SizingStressBet>, bankroll: BigDecimal): SizingStressResult {
        require(bankroll > BigDecimal.ZERO) { "bankroll должен быть положительным" }
        val policy = when (val resolution = stakingPolicies.resolve(accountId)) {
            is StakingPolicyResolution.Configured -> resolution.binding.policy
            StakingPolicyResolution.NotConfigured -> {
                val empty = emptyMetrics()
                return SizingStressResult(
                    sizing = empty,
                    stress = listOf(
                        StressEntry(StressScenario.ROI_0, empty),
                        StressEntry(StressScenario.ROI_MINUS_2, empty),
                    ),
                )
            }
        }
        if (bets.isEmpty()) {
            val empty = emptyMetrics()
            return SizingStressResult(
                sizing = empty,
                stress = listOf(
                    StressEntry(StressScenario.ROI_0, empty),
                    StressEntry(StressScenario.ROI_MINUS_2, empty),
                ),
            )
        }

        val totalStake = bets.fold(BigDecimal.ZERO) { acc, bet -> acc + bet.stake }
        require(totalStake > BigDecimal.ZERO) { "суммарная ставка истории должна быть положительной" }
        val totalProfit = bets.fold(BigDecimal.ZERO) { acc, bet -> acc + bet.historicalProfit }
        val observedRoi = totalProfit.divide(totalStake, SCALE, RoundingMode.HALF_UP)

        val grouped = bets.groupBy { it.fixtureId }
        val events = grouped.keys.sortedBy { it.value }.map { grouped.getValue(it) }
        val samples = sample(eventCount = events.size)

        val sizing = evaluate(policy, events, bankroll, observedRoi, observedRoi, samples)
        val stress = listOf(
            StressEntry(
                StressScenario.ROI_0,
                evaluate(policy, events, bankroll, observedRoi, BigDecimal.ZERO, samples),
            ),
            StressEntry(
                StressScenario.ROI_MINUS_2,
                evaluate(policy, events, bankroll, observedRoi, MINUS_2_PERCENT, samples),
            ),
        )
        return SizingStressResult(sizing = sizing, stress = stress)
    }

    private fun emptyMetrics() = SizingMetrics(
        probRuin = BigDecimal.ZERO,
        probDrawdownGtThreshold = BigDecimal.ZERO,
        drawdownThreshold = drawdownThreshold,
        maxRequiredStake = BigDecimal.ZERO,
        cvar = BigDecimal.ZERO,
        nSimulations = simulations,
        seed = seed,
    )

    private fun sample(eventCount: Int): List<IntArray> {
        val random = Random(seed)
        return List(simulations) {
            IntArray(eventCount) { random.nextInt(eventCount) }
        }
    }

    private fun evaluate(
        staking: StakingPort,
        events: List<List<SizingStressBet>>,
        bankroll: BigDecimal,
        observedRoi: BigDecimal,
        targetRoi: BigDecimal,
        samples: List<IntArray>,
    ): SizingMetrics {
        val roiShift = observedRoi.subtract(targetRoi)
        val terminalReturns = ArrayList<BigDecimal>(samples.size)
        var ruinCount = 0
        var drawdownCount = 0
        var maxRequiredStake = BigDecimal.ZERO
        var sequence = 0L

        for (sample in samples) {
            var cash = bankroll
            var peak = bankroll
            var maxDrawdown = BigDecimal.ZERO
            var losingStreak = 0
            var ruined = false

            path@ for (eventIndex in sample) {
                for (bet in events[eventIndex]) {
                    if (cash.signum() <= 0) {
                        ruined = true
                        break@path
                    }
                    val drawdown = if (peak.signum() > 0) {
                        peak.subtract(cash).divide(peak, SCALE, RoundingMode.HALF_UP)
                    } else {
                        BigDecimal.ONE
                    }
                    val assessment = Assessment(
                        fixtureId = bet.fixtureId,
                        selection = bet.selection,
                        fairProb = bet.fairProb,
                        edge = bet.fairProb.multiply(bet.odds).subtract(BigDecimal.ONE),
                    )
                    val proposed = staking.size(
                        assessment,
                        StakingContext(
                            accountId = accountId,
                            available = Money(cash),
                            losingStreak = losingStreak,
                            drawdown = drawdown,
                            initialBankroll = Money(bankroll),
                        ),
                    )
                    if (!proposed.isPositive) {
                        ruined = true
                        break@path
                    }
                    val bundle = BundleIntent(
                        bundleId = BundleId("sizing-${sequence++}"),
                        accountId = accountId,
                        legs = listOf(
                            LegIntent(
                                venueId = venueId,
                                fixtureId = bet.fixtureId,
                                market = bet.market.toMarketKey(),
                                selection = bet.selection,
                                stake = proposed,
                                minOdds = bet.odds,
                            ),
                        ),
                    )
                    val riskContext = RiskContext(
                        accountId = accountId,
                        available = Money(cash),
                        portfolio = PortfolioSnapshot(
                            bankroll = Money(cash),
                            peak = Money(peak),
                            drawdown = drawdown,
                            losingStreak = losingStreak,
                        ),
                        exposureByFixture = emptyMap(),
                        openOrders = 0,
                    )
                    val decision = risk.decide(bundle, riskContext)
                    if (decision !is BundleDecision.Accepted) {
                        continue
                    }
                    val stake = decision.bundle.legs.first().stake.units
                    maxRequiredStake = maxOf(maxRequiredStake, stake)

                    val unitReturn = if (bet.won) {
                        bet.odds.subtract(BigDecimal.ONE)
                    } else {
                        BigDecimal.ONE.negate()
                    }.subtract(roiShift)
                    cash = cash.add(stake.multiply(unitReturn))
                    if (cash.signum() < 0) cash = BigDecimal.ZERO
                    peak = maxOf(peak, cash)
                    val pathDrawdown = if (peak.signum() > 0) {
                        peak.subtract(cash).divide(peak, SCALE, RoundingMode.HALF_UP)
                    } else {
                        BigDecimal.ONE
                    }
                    maxDrawdown = maxOf(maxDrawdown, minOf(pathDrawdown, BigDecimal.ONE))
                    losingStreak = if (bet.won) 0 else losingStreak + 1
                    if (cash.signum() <= 0) {
                        ruined = true
                        break@path
                    }
                }
            }

            if (ruined) ruinCount++
            if (maxDrawdown > drawdownThreshold) drawdownCount++
            terminalReturns += cash.subtract(bankroll).divide(bankroll, SCALE, RoundingMode.HALF_UP)
        }

        terminalReturns.sort()
        val tailSize = maxOf(1, ceil(terminalReturns.size * CVAR_TAIL.toDouble()).toInt())
        val cvar = terminalReturns
            .take(tailSize)
            .fold(BigDecimal.ZERO) { acc, value -> acc + value }
            .divide(BigDecimal.valueOf(tailSize.toLong()), SCALE, RoundingMode.HALF_UP)

        return SizingMetrics(
            probRuin = probability(ruinCount),
            probDrawdownGtThreshold = probability(drawdownCount),
            drawdownThreshold = drawdownThreshold,
            maxRequiredStake = maxRequiredStake.setScale(SCALE, RoundingMode.HALF_UP),
            cvar = cvar,
            nSimulations = simulations,
            seed = seed,
        )
    }

    private fun probability(count: Int): BigDecimal =
        BigDecimal.valueOf(count.toLong())
            .divide(BigDecimal.valueOf(simulations.toLong()), PROBABILITY_SCALE, RoundingMode.HALF_UP)

    private companion object {
        const val SCALE = 10
        const val PROBABILITY_SCALE = 6
        val MINUS_2_PERCENT: BigDecimal = BigDecimal("-0.02")
        val CVAR_TAIL: BigDecimal = BigDecimal("0.05")
    }
}