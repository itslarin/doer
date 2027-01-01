package com.example.doer.strategy.soccer.internal.application

import com.example.doer.strategy.StrategyDescriptor

import com.example.doer.strategy.StrategyPort

import com.example.doer.shared.Assessment
import com.example.doer.shared.FixtureId
import com.example.doer.shared.soccer.Market
import com.example.doer.shared.soccer.Quote
import com.example.doer.shared.Selection
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant

/**
 * Стратегия-заглушка тонкого скелета (ADR-0030): всегда HOME на 1X2, без модели края.
 * `producesEvidence = false` — отчёт обязан помечать результаты как не-доказательство.
 *
 * Использует только котировки, переданные с PIT-фильтром; к результатам матчей
 * доступа не имеет (их нет в контракте `StrategyPort`).
 */
class StubStrategy : StrategyPort {
    override val descriptor = StrategyDescriptor(
        name = "stub-always-home",
        version = "v0",
        producesEvidence = false,
    )

    override fun assess(fixtureId: FixtureId, quotes: List<Quote>, asOf: Instant): Assessment? {
        val quote = quotes
            .filter { it.market == Market.X1X2 && it.selection == Selection.HOME }
            .maxWithOrNull(compareBy<Quote>({ it.asOf }, { it.snapshot.ordinal }))
            ?: return null
        val implied = BigDecimal.ONE.divide(quote.odds, 10, RoundingMode.HALF_UP)
        return Assessment(
            fixtureId = fixtureId,
            selection = Selection.HOME,
            fairProb = implied,
            edge = BigDecimal.ZERO,
        )
    }
}
