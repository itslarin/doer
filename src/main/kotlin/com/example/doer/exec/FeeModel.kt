// src/main/kotlin/com/example/doer/exec/FeeModel.kt
package com.example.doer.exec

import com.example.doer.shared.Money

/**
 * Комиссии площадки.
 *
 * Важно: маржа букмекера — НЕ комиссия. Она уже сидит в коэффициенте и снимается
 * на этапе оценки честной вероятности (ADR-0012). Учитывать её здесь второй раз
 * значит вычесть её дважды и занизить край.
 *
 * Биржа и on-chain протокол берут комиссию с выигрыша, не с оборота — отсюда
 * два разных метода, а не один процент.
 *
 * Арбитраж целиком определяется комиссиями, поэтому порт существует уже в текущем контуре,
 * хотя реализация в нём нулевая.
 */
interface FeeModel {
    /** Комиссия, удерживаемая при размещении. */
    fun onStake(stake: Money): Money

    /** Комиссия с прибыли при расчёте. Для убыточной позиции — ноль. */
    fun onWinnings(profit: Money): Money
}

/** Нулевая модель комиссий тонкого скелета (ADR-0014). */
object ZeroFeeModel : FeeModel {
    override fun onStake(stake: Money): Money = Money.ZERO
    override fun onWinnings(profit: Money): Money = Money.ZERO
}