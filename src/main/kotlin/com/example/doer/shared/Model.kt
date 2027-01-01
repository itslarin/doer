package com.example.doer.shared

import java.math.BigDecimal
import java.time.Instant

// ---------- идентичность ----------
/** Счёт — изолированный закрытый банкролл (ADR-0017). */
@JvmInline value class AccountId(val value: String)
/** Пользователь — субъект доступа (ADR-0022). */
@JvmInline value class UserId(val value: String)
/** Автор рекомендаций (Source); сущность и данные появятся с CAP-INTAKE (ADR-0028). */
@JvmInline value class SourceId(val value: String)
/** Запись append-only журнала открытий счёта (ADR-0026). */
@JvmInline value class OpeningId(val value: String)
@JvmInline value class VenueId(val value: String)
/** Источник котировки (букмекер, биржа или агрегат архива), не площадка исполнения (ADR-0021). */
@JvmInline value class BookmakerId(val value: String)
@JvmInline value class FixtureId(val value: String)
/** Канонический идентификатор команды в каталоге (ADR-0029). */
@JvmInline value class TeamId(val value: String)
@JvmInline value class BundleId(val value: String)
@JvmInline value class OrderId(val value: String)

/** Валюта не решена (Q-0008). В текущем контуре — paper-единицы. */
@JvmInline value class Money(val units: BigDecimal) : Comparable<Money> {
    operator fun plus(other: Money) = Money(units + other.units)
    operator fun minus(other: Money) = Money(units - other.units)
    operator fun times(factor: BigDecimal) = Money(units * factor)
    override fun compareTo(other: Money) = units.compareTo(other.units)
    val isPositive get() = units > BigDecimal.ZERO

    companion object {
        val ZERO = Money(BigDecimal.ZERO)
        fun of(value: String) = Money(BigDecimal(value))
    }
}

// ---------- словесные типы ----------
enum class Selection { HOME, DRAW, AWAY, OVER, UNDER }
enum class Snapshot { PREMATCH, CLOSING }

/** Live-режим добавляется отдельным изменением по ADR-0049; сейчас только paper. */
enum class Mode { PAPER }

enum class OrderState {
    PLACED, UNMATCHED, PARTIALLY_MATCHED, MATCHED, CANCELLED, EXPIRED, REJECTED
}

enum class ResultStatus { PENDING, FINISHED, VOID }

/** Причины отказа. Типизированы, чтобы отчётность считала их, а не парсила строки. */
enum class RiskReject {
    STAKE_CAP,
    EVENT_EXPOSURE,
    DRAWDOWN_CAP,
    CONCURRENT_ORDERS,
    VENUE_NOT_ALLOWED,
    MARKET_NOT_ALLOWED,
    INSUFFICIENT_AVAILABLE,
    MIN_ODDS_UNMET,
    CONSTITUTION_INCOMPLETE,
    ACCOUNT_STOPPED,
}

// ---------- решение ----------
data class Assessment(
    val fixtureId: FixtureId,
    val selection: Selection,
    val fairProb: BigDecimal,
    val edge: BigDecimal,
)

data class LegIntent(
    val venueId: VenueId,
    val fixtureId: FixtureId,
    val market: MarketKey,
    val selection: Selection,
    val stake: Money,
    val minOdds: BigDecimal,
) {
    init {
        require(!market.isWildcard) { "LegIntent.market не может содержать wildcard '*': ${market.value}" }
    }
}

/** Одиночная ставка = bundle из одной ноги. Арбитраж = bundle из N (ADR-0014). */
data class BundleIntent(
    val bundleId: BundleId,
    val accountId: AccountId,
    val legs: List<LegIntent>,
) {
    init { require(legs.isNotEmpty()) { "bundle без ног" } }
}

sealed interface BundleDecision {
    data class Accepted(val bundle: BundleIntent) : BundleDecision
    // data class Rejected(val reason: String) : BundleDecision
    data class Rejected(val code: RiskReject, val detail: String?): BundleDecision
}

data class OrderRequest(
    val accountId: AccountId,
    val venueId: VenueId,
    val leg: LegIntent,
    val bundleId: BundleId,
    /** OrderId генерируется приложением (ADR-0016) и связывает резерв с заявкой (ADR-0025). */
    val orderId: OrderId,
)
@JvmInline value class OrderHandle(val orderId: OrderId)

data class Exposure(val net: Money, val gross: Money)

// ---------- учёт ----------
/**
 * Append-only. Типа DEPOSIT не существует — закрытый конверт каждого счёта
 * обеспечивается отсутствием события пополнения (ADR-0017).
 * Каждое событие принадлежит ровно одному счёту (ADR-0017).
 * Порядок фиксации — глобальный commit_seq (ADR-0016), порядок коммитов
 * гарантируется в пределах потока счёта; кросс-счётных проекций нет.
 */
sealed interface LedgerEvent {
    val occurredAt: Instant
    val accountId: AccountId

    /** Глобальное событие genesis в пределах счёта: ровно один на счёт (ADR-0017). */
    data class EnvelopeOpened(
        override val occurredAt: Instant,
        override val accountId: AccountId,
        val amount: Money,
    ) : LedgerEvent
}

/** Событие, привязанное к площадке (ADR-0014: балансы — per venue) и счёту. */
sealed interface VenueLedgerEvent : LedgerEvent {
    val venueId: VenueId

    data class FundsReserved(
        override val occurredAt: Instant,
        override val accountId: AccountId,
        override val venueId: VenueId,
        val orderId: OrderId, val amount: Money,
    ) : VenueLedgerEvent
    data class FundsReleased(
        override val occurredAt: Instant,
        override val accountId: AccountId,
        override val venueId: VenueId,
        val orderId: OrderId, val amount: Money,
    ) : VenueLedgerEvent
    data class OrderPlaced(
        override val occurredAt: Instant,
        override val accountId: AccountId,
        override val venueId: VenueId,
        val orderId: OrderId, val bundleId: BundleId, val leg: LegIntent,
    ) : VenueLedgerEvent
    data class OrderPartiallyFilled(
        override val occurredAt: Instant,
        override val accountId: AccountId,
        override val venueId: VenueId,
        val orderId: OrderId, val filled: Money, val odds: BigDecimal,
    ) : VenueLedgerEvent
    data class OrderFilled(
        override val occurredAt: Instant,
        override val accountId: AccountId,
        override val venueId: VenueId,
        val orderId: OrderId, val filled: Money, val odds: BigDecimal,
    ) : VenueLedgerEvent
    data class OrderCancelled(
        override val occurredAt: Instant,
        override val accountId: AccountId,
        override val venueId: VenueId,
        val orderId: OrderId,
    ) : VenueLedgerEvent
    data class OrderExpired(
        override val occurredAt: Instant,
        override val accountId: AccountId,
        override val venueId: VenueId,
        val orderId: OrderId,
    ) : VenueLedgerEvent
    data class PositionSettled(
        override val occurredAt: Instant,
        override val accountId: AccountId,
        override val venueId: VenueId,
        val orderId: OrderId, val payout: Money, val profit: Money,
    ) : VenueLedgerEvent
    data class PositionVoided(
        override val occurredAt: Instant,
        override val accountId: AccountId,
        override val venueId: VenueId,
        val orderId: OrderId, val returned: Money,
    ) : VenueLedgerEvent
    data class Fee(
        override val occurredAt: Instant,
        override val accountId: AccountId,
        override val venueId: VenueId,
        val orderId: OrderId?, val amount: Money,
    ) : VenueLedgerEvent
    /** Переток средств счёта на площадку (ADR-0017: сумму счёта не меняет). */
    data class FundsAllocated(
        override val occurredAt: Instant,
        override val accountId: AccountId,
        override val venueId: VenueId,
        val amount: Money,
    ) : VenueLedgerEvent
    /** Обратный переток с площадки в неиспользуемый остаток счёта. */
    data class FundsReturned(
        override val occurredAt: Instant,
        override val accountId: AccountId,
        override val venueId: VenueId,
        val amount: Money,
    ) : VenueLedgerEvent
    data class Withdrawal(
        override val occurredAt: Instant,
        override val accountId: AccountId,
        override val venueId: VenueId,
        val amount: Money,
    ) : VenueLedgerEvent
}

// ---------- время ----------
/** Replay-часы в текущем контуре, wall-clock позже. Делает replay идентичным live по коду решений. */
interface ClockPort { fun now(): Instant }