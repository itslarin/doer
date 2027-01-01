package com.example.doer.staking.internal.domain

import com.example.doer.staking.StakingContext
import com.example.doer.staking.StakingDescriptor
import com.example.doer.staking.StakingPort

import com.example.doer.shared.Assessment
import com.example.doer.shared.Money
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Плоский сайзинг: фиксированная доля `available` счёта (REQ-STAKING-001/002,
 * ADR-0027). Доля — явный параметр политики, значение по умолчанию в коде не
 * подставляется; изменение доли/версии создаёт новую версию политики счёта.
 */
class FlatStakingPolicy(
    private val fractionOfAvailable: BigDecimal,
    version: String = "v0",
) : StakingPort {
    init {
        require(fractionOfAvailable > BigDecimal.ZERO) { "доля сайзинга должна быть положительной" }
        require(fractionOfAvailable <= BigDecimal.ONE) { "доля сайзинга не может превышать available" }
        require(version.isNotBlank()) { "версия политики не может быть пустой" }
    }

    override val descriptor = StakingDescriptor(name = "flat-fraction", version = version)

    override fun size(assessment: Assessment, context: StakingContext): Money {
        if (!context.available.isPositive) return Money.ZERO
        val stake = context.available.units
            .multiply(fractionOfAvailable)
            .setScale(2, RoundingMode.DOWN)
        return if (stake.signum() > 0) Money(stake) else Money.ZERO
    }
}
