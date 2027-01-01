package com.example.doer.staking.internal.domain

import com.example.doer.staking.StakingContext
import com.example.doer.staking.StakingDescriptor
import com.example.doer.staking.StakingPort

import com.example.doer.shared.Assessment
import com.example.doer.shared.Money
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Fixed-flat сайзинг: фиксированная доля `fraction_of_available` от
 * **первоначального размера счёта** (`StakingContext.initialBankroll`), а не от
 * текущего `available` (`REQ-STAKING-003`, `ADR-0027`).
 *
 * Размер не зависит от серии убытков/просадки; лимиты и достаточность
 * `available` по-прежнему проверяет единый risk-контроль. Доля — явный параметр
 * политики, значения по умолчанию в коде нет.
 */
class FixedFlatStakingPolicy(
    private val fractionOfAvailable: BigDecimal,
    version: String = "v0",
) : StakingPort {
    init {
        require(fractionOfAvailable > BigDecimal.ZERO) { "доля сайзинга должна быть положительной" }
        require(fractionOfAvailable <= BigDecimal.ONE) { "доля сайзинга не может превышать 1" }
        require(version.isNotBlank()) { "версия политики не может быть пустой" }
    }

    override val descriptor = StakingDescriptor(name = "fixed-flat-fraction", version = version)

    override fun size(assessment: Assessment, context: StakingContext): Money {
        if (!context.initialBankroll.isPositive) return Money.ZERO
        val stake = context.initialBankroll.units
            .multiply(fractionOfAvailable)
            .setScale(2, RoundingMode.DOWN)
        return if (stake.signum() > 0) Money(stake) else Money.ZERO
    }
}
