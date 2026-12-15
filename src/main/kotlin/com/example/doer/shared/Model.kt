package com.example.doer.shared

import java.math.BigDecimal
import java.time.Instant

// ---------- идентичность ----------
@JvmInline value class VenueId(val value: String)
@JvmInline value class FixtureId(val value: String)
@JvmInline value class BundleId(val value: String)
@JvmInline value class OrderId(val value: String)

/** Валюта не решена (Q-0008). В MVP — paper-единицы. */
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
enum class Market { X1X2, OU_2_5 }
enum class Selection { HOME, DRAW, AWAY, OVER, UNDER }
enum class Snapshot { PREMATCH, CLOSING }

/** LIVE отсутствует в сборке (ADR-0013). Не добавлять, пока нет сертификата. */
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
}

// ---------- данные рынка ----------
data class Quote(
    val venue: VenueId,
    val fixture: FixtureId,
    val market: Market,
    val selection: Selection,
    val snapshot: Snapshot,
    val odds: BigDecimal,
    val kickoff: Instant?,
    /** Для PREMATCH = kickoff − lookback; для CLOSING ≈ kickoff. */
    val asOf: Instant,
    /** false для PREMATCH: точное время сбора источником не документировано. */
    val asOfKnown: Boolean,
    val lookbackHoursApplied: Int? = null,
    val clvEligible: Boolean = false,
)

data class MatchResult(
    val fixture: FixtureId,
    val status: ResultStatus,
    val goalsHome: Int? = null,
    val goalsAway: Int? = null,
) {
    val outcome1x2: Selection?
        get() = if (status != ResultStatus.FINISHED) null else when {
            goalsHome!! > goalsAway!! -> Selection.HOME
            goalsHome < goalsAway -> Selection.AWAY
            else -> Selection.DRAW
        }

    val outcomeOu25: Selection?
        get() = if (status != ResultStatus.FINISHED) null
        else if (goalsHome!! + goalsAway!! > 2) Selection.OVER else Selection.UNDER
}

// ---------- решение ----------
data class Assessment(
    val fixture: FixtureId,
    val selection: Selection,
    val fairProb: BigDecimal,
    val edge: BigDecimal,
)

data class LegIntent(
    val venue: VenueId,
    val fixture: FixtureId,
    val market: Market,
    val selection: Selection,
    val stake: Money,
    val minOdds: BigDecimal,
)

/** Одиночная ставка = bundle из одной ноги. Арбитраж = bundle из N (ADR-0014). */
data class BundleIntent(val id: BundleId, val legs: List<LegIntent>) {
    init { require(legs.isNotEmpty()) { "bundle без ног" } }
}

sealed interface BundleDecision {
    data class Accepted(val bundle: BundleIntent) : BundleDecision
    // data class Rejected(val reason: String) : BundleDecision
    data class Rejected(val code: RiskReject, val detail: String?): BundleDecision
}

data class OrderRequest(val venue: VenueId, val leg: LegIntent, val bundle: BundleId)
@JvmInline value class OrderHandle(val id: OrderId)

data class Exposure(val net: Money, val gross: Money)

// ---------- учёт ----------
/**
 * Append-only. Типа DEPOSIT не существует — закрытый конверт (ADR-0006)
 * обеспечивается отсутствием события, а не проверкой в коде.
 * Порядок фиксации — глобальный commit_seq (ADR-0016), не поле события.
 */
sealed interface LedgerEvent {
    val occurredAt: Instant

    /** Глобальное событие genesis: конверт один на систему, площадки не имеет (ADR-0006). */
    data class EnvelopeOpened(override val occurredAt: Instant,
                              val amount: Money) : LedgerEvent
}

/** Событие, привязанное к площадке (ADR-0014: балансы — per venue). */
sealed interface VenueLedgerEvent : LedgerEvent {
    val venue: VenueId

    data class FundsReserved(override val occurredAt: Instant, override val venue: VenueId,
                             val order: OrderId, val amount: Money) : VenueLedgerEvent
    data class FundsReleased(override val occurredAt: Instant, override val venue: VenueId,
                             val order: OrderId, val amount: Money) : VenueLedgerEvent
    data class OrderPlaced(override val occurredAt: Instant, override val venue: VenueId,
                           val order: OrderId, val bundle: BundleId, val leg: LegIntent) : VenueLedgerEvent
    data class OrderPartiallyFilled(override val occurredAt: Instant, override val venue: VenueId,
                                    val order: OrderId, val filled: Money, val odds: BigDecimal) : VenueLedgerEvent
    data class OrderFilled(override val occurredAt: Instant, override val venue: VenueId,
                           val order: OrderId, val filled: Money, val odds: BigDecimal) : VenueLedgerEvent
    data class OrderCancelled(override val occurredAt: Instant, override val venue: VenueId,
                              val order: OrderId) : VenueLedgerEvent
    data class OrderExpired(override val occurredAt: Instant, override val venue: VenueId,
                            val order: OrderId) : VenueLedgerEvent
    data class PositionSettled(override val occurredAt: Instant, override val venue: VenueId,
                               val order: OrderId, val payout: Money, val profit: Money) : VenueLedgerEvent
    data class PositionVoided(override val occurredAt: Instant, override val venue: VenueId,
                              val order: OrderId, val returned: Money) : VenueLedgerEvent
    data class Fee(override val occurredAt: Instant, override val venue: VenueId,
                   val order: OrderId?, val amount: Money) : VenueLedgerEvent
    /** Переток средств конверта на площадку (ADR-0006: сумму конверта не меняет). */
    data class FundsAllocated(override val occurredAt: Instant, override val venue: VenueId,
                              val amount: Money) : VenueLedgerEvent
    /** Обратный переток с площадки в неиспользуемый остаток конверта. */
    data class FundsReturned(override val occurredAt: Instant, override val venue: VenueId,
                             val amount: Money) : VenueLedgerEvent
    data class Withdrawal(override val occurredAt: Instant, override val venue: VenueId,
                          val amount: Money) : VenueLedgerEvent
}

// ---------- время ----------
/** Replay-часы в MVP, wall-clock позже. Делает replay идентичным live по коду решений. */
interface ClockPort { fun now(): Instant }