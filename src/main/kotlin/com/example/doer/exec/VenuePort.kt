// src/main/kotlin/com/example/doer/exec/VenuePort.kt
package com.example.doer.exec

import com.example.doer.shared.AccountId
import com.example.doer.shared.Money
import com.example.doer.shared.OrderHandle
import com.example.doer.shared.OrderId
import com.example.doer.shared.OrderRequest
import com.example.doer.shared.OrderState
import com.example.doer.shared.VenueId
import java.math.BigDecimal
import java.time.Instant

/** Исполнение. На один ордер их может быть несколько. */
data class Fill(
    val order: OrderId,
    val amount: Money,
    val odds: BigDecimal,
    val at: Instant,
)

/** Состояние заявки. Количественное, а не только флаговое. */
data class OrderView(
    val handle: OrderHandle,
    val state: OrderState,
    val requested: Money,
    val filled: Money,
    val fills: List<Fill>,
) {
    val remaining: Money get() = requested - filled
    val isTerminal: Boolean get() = state in TERMINAL

    companion object {
        private val TERMINAL = setOf(
            OrderState.MATCHED, OrderState.CANCELLED,
            OrderState.EXPIRED, OrderState.REJECTED,
        )
    }
}

/**
 * Исходящий порт площадки. Единственная реализация в текущем контуре — PaperVenueAdapter.
 *
 * Live-реализация разрешена (ADR-0049) и добавляется отдельным адаптером/артефактом.
 * Порт публичный в корне модуля именно для того, чтобы внешний адаптер мог его реализовать,
 * не получая доступ к внутренностям exec.
 *
 * Семантика асинхронная: [place] возвращает заявку, а не факт исполнения.
 * Заявка может не сматчиться или сматчиться частично — это нормальные исходы,
 * а не ошибки. Мультиплощадочные швы заложены (ADR-0014), реализация отложена.
 *
 * Один и тот же [VenueId] может обслуживать несколько счетов (ADR-0017): заявка
 * несёт accountId ([OrderRequest.accountId]), а комиссии и баланс площадки
 * запрашиваются в разрезе счёта и не смешиваются между счетами.
 */
interface VenuePort {
    val venueId: VenueId

    fun place(request: OrderRequest): OrderHandle

    fun view(handle: OrderHandle): OrderView

    /** Отмена освобождает резерв. Для уже сматченной части не действует. */
    fun cancel(handle: OrderHandle)

    /** Модель комиссий счёта на этой площадке. */
    fun fees(accountId: AccountId): FeeModel

    /**
     * Баланс, о котором сообщает площадка, в разрезе счёта. Только для сверки
     * с нашим учётом. Сайзинг обязан использовать LedgerPort.available(accountId), не это значение.
     */
    fun reportedBalance(accountId: AccountId): Money
}