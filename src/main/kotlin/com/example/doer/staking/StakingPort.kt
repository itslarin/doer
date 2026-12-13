// src/main/kotlin/com/example/doer/staking/StakingPort.kt
package com.example.doer.staking

import com.example.doer.shared.Assessment
import com.example.doer.shared.Money
import java.math.BigDecimal

/**
 * Контекст портфеля на момент решения. Только уже рассчитанные позиции —
 * незакрытые исходы сюда не попадают.
 *
 * Поля существуют намеренно: ADR-0007 не ограничивает класс политик сайзинга,
 * включая мартингейл-семейство. Ограничение накладывается не запретом класса,
 * а допуском по сертификату и конституцией поверх политики.
 *
 * @param available средства площадки за вычетом резерва под несматченные заявки
 * @param losingStreak длина текущей серии убытков, 0 если последняя позиция выиграла
 * @param drawdown текущая просадка от пика банкролла, доля
 */
data class StakingContext(
    val available: Money,
    val losingStreak: Int,
    val drawdown: BigDecimal,
)

data class StakingDescriptor(
    val name: String,
    val version: String,
)

/**
 * Сколько поставить. Не знает лимитов: обрезка и отказ — ответственность risk.
 *
 * Работает от [StakingContext.available], а не от общего банкролла и не от баланса,
 * о котором сообщает площадка.
 */
interface StakingPort {
    val descriptor: StakingDescriptor

    fun size(assessment: Assessment, context: StakingContext): Money
}