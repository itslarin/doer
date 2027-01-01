package com.example.doer.staking.internal.domain

import com.example.doer.staking.StakingContext
import com.example.doer.staking.StakingDescriptor
import com.example.doer.staking.StakingPort

import com.example.doer.shared.Assessment
import com.example.doer.shared.Money
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Upper-fixed-flat сайзинг (`REQ-STAKING-004`, `ADR-0027`):
 * ставка — `fraction_of_available` от **большего** из текущего `available` и
 * первоначального размера счёта (`initialBankroll`).
 *
 * Если банк вырос выше стартового — ставка растёт пропорционально текущему
 * банку; если банк упал ниже стартового — ставка фиксирована на доле
 * стартового размера. Лимиты и достаточность `available` проверяет risk-контроль.
 */
class UpperFixedFlatStakingPolicy(
    private val fractionOfAvailable: BigDecimal,
    version: String = "v0",
) : StakingPort {
    init {
        require(fractionOfAvailable > BigDecimal.ZERO) { "доля сайзинга должна быть положительной" }
        require(fractionOfAvailable <= BigDecimal.ONE) { "доля сайзинга не может превышать 1" }
        require(version.isNotBlank()) { "версия политики не может быть пустой" }
    }

    override val descriptor = StakingDescriptor(name = "upper-fixed-flat-fraction", version = version)

    override fun size(assessment: Assessment, context: StakingContext): Money {
        val base = maxOf(context.available.units, context.initialBankroll.units)
        val stake = base.multiply(fractionOfAvailable).setScale(2, RoundingMode.DOWN)
        return if (stake.signum() > 0) Money(stake) else Money.ZERO
    }
}
