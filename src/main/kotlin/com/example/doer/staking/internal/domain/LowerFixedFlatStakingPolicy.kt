package com.example.doer.staking.internal.domain

import com.example.doer.staking.StakingContext
import com.example.doer.staking.StakingDescriptor
import com.example.doer.staking.StakingPort

import com.example.doer.shared.Assessment
import com.example.doer.shared.Money
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Lower-fixed-flat сайзинг (`REQ-STAKING-004`, `ADR-0027`):
 * ставка — `fraction_of_available` от **меньшего** из текущего `available` и
 * первоначального размера счёта (`initialBankroll`).
 *
 * Если банк вырос выше стартового — ставка фиксирована на доле стартового
 * размера; если банк упал ниже стартового — ставка пропорциональна текущему
 * банку. Лимиты и достаточность `available` по-прежнему проверяет risk-контроль.
 */
class LowerFixedFlatStakingPolicy(
    private val fractionOfAvailable: BigDecimal,
    version: String = "v0",
) : StakingPort {
    init {
        require(fractionOfAvailable > BigDecimal.ZERO) { "доля сайзинга должна быть положительной" }
        require(fractionOfAvailable <= BigDecimal.ONE) { "доля сайзинга не может превышать 1" }
        require(version.isNotBlank()) { "версия политики не может быть пустой" }
    }

    override val descriptor = StakingDescriptor(name = "lower-fixed-flat-fraction", version = version)

    override fun size(assessment: Assessment, context: StakingContext): Money {
        if (!context.available.isPositive) return Money.ZERO
        val base = minOf(context.available.units, context.initialBankroll.units)
        val stake = base.multiply(fractionOfAvailable).setScale(2, RoundingMode.DOWN)
        return if (stake.signum() > 0) Money(stake) else Money.ZERO
    }
}
