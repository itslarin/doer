// src/main/kotlin/com/example/doer/staking/StakingPort.kt
package com.example.doer.staking

import com.example.doer.shared.AccountId
import com.example.doer.shared.Assessment
import com.example.doer.shared.Money
import java.math.BigDecimal

/**
 * Контекст портфеля счёта на момент решения. Только уже рассчитанные позиции
 * этого счёта — незакрытые исходы сюда не попадают.
 *
 * Поля существуют намеренно: ADR-0007 не ограничивает класс политик сайзинга,
 * включая мартингейл-семейство. Ограничение накладывается не запретом класса,
 * а допуском по сертификату и конституцией поверх политики.
 *
 * @param accountId счёт — граница изоляции; контекст строится только по его проекциям
 * @param available средства счёта за вычетом резерва под несматченные заявки
 * @param losingStreak длина текущей серии убытков счёта, 0 если последняя позиция выиграла
 * @param drawdown текущая просадка счёта от пика банкролла, доля
 * @param initialBankroll первоначальный размер этого счёта (genesis/opening bankroll);
 *   нужен политикам с фиксированной ставкой от исходного банкролла
 */
data class StakingContext(
    val accountId: AccountId,
    val available: Money,
    val losingStreak: Int,
    val drawdown: BigDecimal,
    val initialBankroll: Money,
) {
    init {
        require(initialBankroll.units > BigDecimal.ZERO) {
            "initialBankroll счёта должен быть положительным"
        }
    }
}

data class StakingDescriptor(
    val name: String,
    val version: String,
)

/** Типизированные отказы сайзинга (REQ-STAKING-001, ADR-0027). */
enum class StakingReject {
    POLICY_NOT_CONFIGURED,
}

/**
 * Сколько поставить. Не знает лимитов: обрезка и отказ — ответственность risk.
 *
 * Работает от [StakingContext.available] и прочих проекций своего счёта
 * ([StakingContext.accountId]), а не от общего банкролла системы, баланса площадки
 * или средств других счетов (ADR-0017).
 */
interface StakingPort {
    val descriptor: StakingDescriptor

    fun size(assessment: Assessment, context: StakingContext): Money
}