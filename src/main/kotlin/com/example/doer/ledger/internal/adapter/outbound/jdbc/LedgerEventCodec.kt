package com.example.doer.ledger.internal.adapter.outbound.jdbc

import com.example.doer.shared.AccountId
import com.example.doer.shared.BundleId
import com.example.doer.shared.FixtureId
import com.example.doer.shared.LedgerEvent
import com.example.doer.shared.LegIntent
import com.example.doer.shared.MarketKey
import com.example.doer.shared.Money
import com.example.doer.shared.OrderId
import com.example.doer.shared.Selection
import com.example.doer.shared.VenueId
import com.example.doer.shared.VenueLedgerEvent
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper

/** Колонки ledger_event, не входящие в доменные типы (id и commit_seq — внутренние). */
internal data class LedgerRow(
    val eventType: String,
    val venueId: String?,
    val orderId: String?,
    val bundleId: String?,
    val payload: String,
)

/**
 * Маппинг доменного события в строку ledger_event и обратно.
 * Типовые поля вынесены в колонки, остальное — в JSONB payload (строковые
 * представления BigDecimal, чтобы не терять точность).
 */
internal object LedgerEventCodec {
    private val mapper = JsonMapper()

    fun encode(event: LedgerEvent): LedgerRow = when (event) {
        is LedgerEvent.EnvelopeOpened -> LedgerRow(
            eventType = "ENVELOPE_OPENED",
            venueId = null,
            orderId = null,
            bundleId = null,
            payload = json(mapOf("amount" to event.amount.units.toPlainString())),
        )
        is VenueLedgerEvent.FundsReserved -> venueEvent(
            "FUNDS_RESERVED", event, event.orderId,
            mapOf("amount" to event.amount.units.toPlainString()),
        )
        is VenueLedgerEvent.FundsReleased -> venueEvent(
            "FUNDS_RELEASED", event, event.orderId,
            mapOf("amount" to event.amount.units.toPlainString()),
        )
        is VenueLedgerEvent.OrderPlaced -> LedgerRow(
            eventType = "ORDER_PLACED",
            venueId = event.venueId.value,
            orderId = event.orderId.value,
            bundleId = event.bundleId.value,
            payload = json(
                mapOf(
                    "leg" to mapOf(
                        "venueId" to event.leg.venueId.value,
                        "fixtureId" to event.leg.fixtureId.value,
                        "market" to event.leg.market.value,
                        "selection" to event.leg.selection.name,
                        "stake" to event.leg.stake.units.toPlainString(),
                        "minOdds" to event.leg.minOdds.toPlainString(),
                    ),
                ),
            ),
        )
        is VenueLedgerEvent.OrderPartiallyFilled -> venueEvent(
            "ORDER_PARTIALLY_FILLED", event, event.orderId,
            mapOf(
                "filled" to event.filled.units.toPlainString(),
                "odds" to event.odds.toPlainString(),
            ),
        )
        is VenueLedgerEvent.OrderFilled -> venueEvent(
            "ORDER_FILLED", event, event.orderId,
            mapOf(
                "filled" to event.filled.units.toPlainString(),
                "odds" to event.odds.toPlainString(),
            ),
        )
        is VenueLedgerEvent.OrderCancelled -> venueEvent(
            "ORDER_CANCELLED", event, event.orderId, emptyMap(),
        )
        is VenueLedgerEvent.OrderExpired -> venueEvent(
            "ORDER_EXPIRED", event, event.orderId, emptyMap(),
        )
        is VenueLedgerEvent.PositionSettled -> venueEvent(
            "POSITION_SETTLED", event, event.orderId,
            mapOf(
                "payout" to event.payout.units.toPlainString(),
                "profit" to event.profit.units.toPlainString(),
            ),
        )
        is VenueLedgerEvent.PositionVoided -> venueEvent(
            "POSITION_VOIDED", event, event.orderId,
            mapOf("returned" to event.returned.units.toPlainString()),
        )
        is VenueLedgerEvent.Fee -> venueEvent(
            "FEE", event, event.orderId,
            mapOf("amount" to event.amount.units.toPlainString()),
        )
        is VenueLedgerEvent.FundsAllocated -> venueEvent(
            "FUNDS_ALLOCATED", event, null,
            mapOf("amount" to event.amount.units.toPlainString()),
        )
        is VenueLedgerEvent.FundsReturned -> venueEvent(
            "FUNDS_RETURNED", event, null,
            mapOf("amount" to event.amount.units.toPlainString()),
        )
        is VenueLedgerEvent.Withdrawal -> venueEvent(
            "WITHDRAWAL", event, null,
            mapOf("amount" to event.amount.units.toPlainString()),
        )
    }

    fun decode(
        eventType: String,
        occurredAt: java.time.Instant,
        accountId: AccountId,
        venueId: String?,
        orderId: String?,
        bundleId: String?,
        payload: String,
    ): LedgerEvent {
        val node = mapper.readTree(payload)
        return when (eventType) {
            "ENVELOPE_OPENED" -> LedgerEvent.EnvelopeOpened(
                occurredAt = occurredAt,
                accountId = accountId,
                amount = Money.of(node.reqString("amount")),
            )
            "FUNDS_RESERVED" -> VenueLedgerEvent.FundsReserved(
                occurredAt, accountId, venue(venueId), order(orderId),
                Money.of(node.reqString("amount")),
            )
            "FUNDS_RELEASED" -> VenueLedgerEvent.FundsReleased(
                occurredAt, accountId, venue(venueId), order(orderId),
                Money.of(node.reqString("amount")),
            )
            "ORDER_PLACED" -> {
                val leg = node.reqNode("leg")
                VenueLedgerEvent.OrderPlaced(
                    occurredAt = occurredAt,
                    accountId = accountId,
                    venueId = venue(venueId),
                    orderId = order(orderId),
                    bundleId = BundleId(bundleId ?: error("ORDER_PLACED без bundle_id")),
                    leg = LegIntent(
                        venueId = VenueId(leg.reqString("venueId")),
                        fixtureId = FixtureId(leg.reqString("fixtureId")),
                        market = MarketKey.concrete(leg.reqString("market")),
                        selection = Selection.valueOf(leg.reqString("selection")),
                        stake = Money.of(leg.reqString("stake")),
                        minOdds = leg.reqString("minOdds").toBigDecimal(),
                    ),
                )
            }
            "ORDER_PARTIALLY_FILLED" -> VenueLedgerEvent.OrderPartiallyFilled(
                occurredAt, accountId, venue(venueId), order(orderId),
                Money.of(node.reqString("filled")), node.reqString("odds").toBigDecimal(),
            )
            "ORDER_FILLED" -> VenueLedgerEvent.OrderFilled(
                occurredAt, accountId, venue(venueId), order(orderId),
                Money.of(node.reqString("filled")), node.reqString("odds").toBigDecimal(),
            )
            "ORDER_CANCELLED" -> VenueLedgerEvent.OrderCancelled(
                occurredAt, accountId, venue(venueId), order(orderId),
            )
            "ORDER_EXPIRED" -> VenueLedgerEvent.OrderExpired(
                occurredAt, accountId, venue(venueId), order(orderId),
            )
            "POSITION_SETTLED" -> VenueLedgerEvent.PositionSettled(
                occurredAt, accountId, venue(venueId), order(orderId),
                Money.of(node.reqString("payout")), Money.of(node.reqString("profit")),
            )
            "POSITION_VOIDED" -> VenueLedgerEvent.PositionVoided(
                occurredAt, accountId, venue(venueId), order(orderId),
                Money.of(node.reqString("returned")),
            )
            "FEE" -> VenueLedgerEvent.Fee(
                occurredAt, accountId, venue(venueId),
                orderId?.let(::OrderId),
                Money.of(node.reqString("amount")),
            )
            "FUNDS_ALLOCATED" -> VenueLedgerEvent.FundsAllocated(
                occurredAt, accountId, venue(venueId), Money.of(node.reqString("amount")),
            )
            "FUNDS_RETURNED" -> VenueLedgerEvent.FundsReturned(
                occurredAt, accountId, venue(venueId), Money.of(node.reqString("amount")),
            )
            "WITHDRAWAL" -> VenueLedgerEvent.Withdrawal(
                occurredAt, accountId, venue(venueId), Money.of(node.reqString("amount")),
            )
            else -> error("неизвестный event_type ledger: $eventType")
        }
    }

    private fun venueEvent(
        type: String,
        event: VenueLedgerEvent,
        orderId: OrderId?,
        fields: Map<String, Any?>,
    ) = LedgerRow(
        eventType = type,
        venueId = event.venueId.value,
        orderId = orderId?.value,
        bundleId = null,
        payload = json(fields),
    )

    private fun json(value: Any?): String = mapper.writeValueAsString(value)

    private fun venue(value: String?): VenueId =
        VenueId(value ?: error("событие площадки без venue_id"))

    private fun order(value: String?): OrderId =
        OrderId(value ?: error("событие ордера без order_id"))

    private fun JsonNode.reqNode(field: String): JsonNode =
        get(field)?.takeUnless { it.isNull } ?: error("payload без поля $field")

    private fun JsonNode.reqString(field: String): String =
        reqNode(field).asString()
}