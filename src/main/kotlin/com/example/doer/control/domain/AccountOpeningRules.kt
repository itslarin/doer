package com.example.doer.control.domain

import com.example.doer.control.AccountStop
import com.example.doer.control.ControlReject
import com.example.doer.shared.AccountId

sealed interface OpeningDecision {
    /** Открытие допустимо; ссылка на связанный остановленный/исчерпанный счёт для журнала. */
    data class Allowed(val relatedStoppedAccountId: AccountId?) : OpeningDecision
    data class Rejected(val code: ControlReject, val detail: String? = null) : OpeningDecision
}

/**
 * Чистая проверка правил открытия счёта до genesis (ADR-0023, ADR-0026,
 * REQ-CONTROL-005). Количественных барьеров нет: проверяется только право
 * `ACCOUNT_OPEN`; холодный характер операции — граница вызова (отдельная
 * cold-операция, детектор холодного состояния ждёт Q-0011). Ссылка на последний
 * остановленный/исчерпанный счёт сохраняется в журнале (`R-12` — принятый риск).
 */
object AccountOpeningRules {
    fun check(
        hasOpenRight: Boolean,
        linkedStops: List<AccountStop> = emptyList(),
    ): OpeningDecision {
        if (!hasOpenRight) {
            return OpeningDecision.Rejected(ControlReject.OPEN_RIGHT_MISSING, "нет права ACCOUNT_OPEN")
        }
        return OpeningDecision.Allowed(linkedStops.maxByOrNull { it.stoppedAt }?.accountId)
    }
}
