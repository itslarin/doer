package com.example.doer.exec.internal.adapter.outbound.paper

import com.example.doer.exec.FeeModel
import com.example.doer.exec.Fill
import com.example.doer.exec.OrderView
import com.example.doer.exec.VenuePort
import com.example.doer.exec.ZeroFeeModel
import com.example.doer.shared.AccountId
import com.example.doer.shared.ClockPort
import com.example.doer.shared.Money
import com.example.doer.shared.OrderHandle
import com.example.doer.shared.OrderId
import com.example.doer.shared.OrderRequest
import com.example.doer.shared.OrderState
import com.example.doer.shared.VenueId
/**
 * Бумажная площадка тонкого скелета (единственная реализация `VenuePort` в сборке;
 * live-адаптер пока отсутствует; его добавление разрешено ADR-0049).
 *
 * Модель скелета: заявка исполняется целиком и сразу по лимитной цене
 * [com.example.doer.shared.LegIntent.minOdds] в момент [ClockPort.now] (полный fill).
 * Частичное исполнение и отсутствие ликвидности — нормальные
 * исходы асинхронного порта, но в бумажной заглушке не моделируются; шов сохранён
 * (place → view → cancel). `reportedBalance` в скелете — ноль: сверка с ledger
 * отложена до CAP-EXEC (сайзинг и резерв идут через LedgerPort).
 */
class PaperVenueAdapter(
    override val venueId: VenueId = VenueId("PAPER"),
    private val clock: ClockPort,
) : VenuePort {

    private val orders = LinkedHashMap<OrderId, OrderView>()

    @Synchronized
    override fun place(request: OrderRequest): OrderHandle {
        val orderId = request.orderId
        require(orderId !in orders) { "заявка с OrderId уже существует: ${orderId.value}" }
        val fill = Fill(
            order = orderId,
            amount = request.leg.stake,
            odds = request.leg.minOdds,
            at = clock.now(),
        )
        val handle = OrderHandle(orderId)
        orders[orderId] = OrderView(
            handle = handle,
            state = OrderState.MATCHED,
            requested = request.leg.stake,
            filled = request.leg.stake,
            fills = listOf(fill),
        )
        return handle
    }

    @Synchronized
    override fun view(handle: OrderHandle): OrderView =
        orders[handle.orderId]
            ?: throw NoSuchElementException("бумажный ордер не найден: ${handle.orderId.value}")

    @Synchronized
    override fun cancel(handle: OrderHandle) {
        val current = view(handle)
        // Бумажный ордер сразу MATCHED (терминальное состояние): отмена на сматченную
        // часть не действует. Для нетерминального состояния (появится при частичном
        // исполнении) контракт разрешает отмену — оставляем явную ветку.
        if (!current.isTerminal) {
            orders[handle.orderId] = current.copy(state = OrderState.CANCELLED)
        }
    }

    override fun fees(accountId: AccountId): FeeModel = ZeroFeeModel

    override fun reportedBalance(accountId: AccountId): Money = Money.ZERO
}
