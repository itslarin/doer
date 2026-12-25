package com.example.doer.staking

import com.example.doer.shared.Assessment
import com.example.doer.shared.Money
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Плоский сайзинг тонкого скелета (ADR-0015): фиксированная доля `available` счёта.
 * Значение по умолчанию 1.5% — допущение SCOPE («средняя ставка ~1.5% банкролла»),
 * параметр конфигурации скелета, а не решение о политике.
 */
class FlatStakingPolicy(
    private val fractionOfAvailable: BigDecimal = BigDecimal("0.015"),
) : StakingPort {
    init {
        require(fractionOfAvailable > BigDecimal.ZERO) { "доля сайзинга должна быть положительной" }
        require(fractionOfAvailable <= BigDecimal.ONE) { "доля сайзинга не может превышать available" }
    }

    override val descriptor = StakingDescriptor(name = "flat-fraction", version = "v0")

    override fun size(assessment: Assessment, context: StakingContext): Money {
        if (!context.available.isPositive) return Money.ZERO
        val stake = context.available.units
            .multiply(fractionOfAvailable)
            .setScale(2, RoundingMode.DOWN)
        return if (stake.signum() > 0) Money(stake) else Money.ZERO
    }
}
