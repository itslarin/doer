package com.example.doer.basketball.domain

import com.example.doer.shared.FixtureId
import com.example.doer.shared.MarketKey
import com.example.doer.shared.Money
import com.example.doer.shared.ResultStatus
import com.example.doer.shared.Selection
import java.math.BigDecimal
import java.math.RoundingMode

/** Период баскетбольного рынка; первый срез (`MVP-0b`) — только полное время (FT). */
enum class Period {
    FT,
}

/** Типы рынков первого среза MVP-0b: moneyline, point spread/handicap, total. */
enum class BasketballMarketType(val code: String) {
    ML("ml"),
    SPREAD("spread"),
    TOTALS("totals"),
}

/**
 * Канонический баскетбольный ключ рынка (`REQ-BASKETBALL-001`, `ADR-0047`):
 * тип, период (только `FT`) и линия. `ML` — без линии (2-way HOME/AWAY);
 * `SPREAD` — handicap домашней команды; `TOTALS` — линия тотала. Линия —
 * целая или полуцелая (`.5`); четвертные линии не входят в срез (`Q-0055`).
 */
class BasketballMarketKey(
    val type: BasketballMarketType,
    val period: Period = Period.FT,
    line: BigDecimal? = null,
) {
    val line: BigDecimal? = line?.let { value ->
        if (value.signum() == 0) BigDecimal.ZERO else value.stripTrailingZeros()
    }

    init {
        require(period == Period.FT) { "в первом срезе MVP-0b допустим только период FT: $period" }
        when (type) {
            BasketballMarketType.ML -> require(this.line == null) { "ML не имеет линии: ${this.line}" }
            BasketballMarketType.SPREAD, BasketballMarketType.TOTALS -> {
                require(this.line != null) { "$type требует линию" }
                require(isIntegerOrHalf(this.line)) {
                    "линия $type должна быть целой или .5 (не четвертной): ${this.line}"
                }
            }
        }
    }

    override fun equals(other: Any?): Boolean =
        other is BasketballMarketKey && type == other.type && period == other.period && line == other.line

    override fun hashCode(): Int = 31 * (31 * type.hashCode() + period.hashCode()) + (line?.hashCode() ?: 0)

    override fun toString(): String = "BasketballMarketKey(type=$type, period=$period, line=$line)"

    val selections: Set<Selection>
        get() = when (type) {
            BasketballMarketType.ML, BasketballMarketType.SPREAD -> setOf(Selection.HOME, Selection.AWAY)
            BasketballMarketType.TOTALS -> setOf(Selection.OVER, Selection.UNDER)
        }

    val canonicalLine: String?
        get() = line?.let { MarketKey.canonicalDecimal(it) }

    fun allows(selection: Selection): Boolean = selection in selections

    /** Маппинг в общий спортивно-нейтральный `MarketKey` на границе контура. */
    fun toMarketKey(): MarketKey {
        val base = "basketball:${type.code}:ft"
        return MarketKey(canonicalLine?.let { "$base:$it" } ?: base)
    }

    companion object {
        fun isIntegerOrHalf(line: BigDecimal): Boolean =
            line.multiply(BigDecimal(2)).stripTrailingZeros().scale() <= 0

        /** Обратный разбор `MarketKey` только баскетбольным кодеком; невалидный — ошибка. */
        fun fromMarketKey(key: MarketKey): BasketballMarketKey {
            require(key.sport == "basketball") { "не баскетбольный ключ: ${key.value}" }
            require(key.period == "ft") { "период не FT: ${key.value}" }
            val type = when (key.family) {
                "ml" -> BasketballMarketType.ML
                "spread" -> BasketballMarketType.SPREAD
                "totals" -> BasketballMarketType.TOTALS
                else -> throw IllegalArgumentException("неизвестный баскетбольный рынок: ${key.value}")
            }
            val params = key.params
            return when (type) {
                BasketballMarketType.ML -> {
                    require(params == null) { "ML не имеет линии: ${key.value}" }
                    BasketballMarketKey(type, Period.FT, null)
                }
                BasketballMarketType.SPREAD, BasketballMarketType.TOTALS -> {
                    require(params != null) { "$type требует линию: ${key.value}" }
                    val line = runCatching { BigDecimal(params) }.getOrElse {
                        throw IllegalArgumentException("невалидная линия в ключе: ${key.value}")
                    }
                    require(MarketKey.canonicalDecimal(line) == params) {
                        "неканоническая линия в ключе: ${key.value}"
                    }
                    BasketballMarketKey(type, Period.FT, line)
                }
            }
        }
    }
}

/**
 * Результат баскетбольного события (`REQ-BASKETBALL-001/002`): финальный счёт
 * включая овертайм и флаг OT. `shootout` в первом срезе не поддерживается
 * (архив NBA — `false`); счёт по периодам и regulation-счёт не входят.
 */
data class BasketballResult(
    val fixtureId: FixtureId,
    val status: ResultStatus,
    val homeScore: Int? = null,
    val awayScore: Int? = null,
    val overtime: Boolean = false,
    val shootout: Boolean = false,
) {
    init {
        require(homeScore == null || homeScore >= 0) { "homeScore не может быть отрицательным" }
        require(awayScore == null || awayScore >= 0) { "awayScore не может быть отрицательным" }
    }
}

/** Исход баскетбольной ставки в домене/отчёте (`REQ-BASKETBALL-002`). */
enum class BasketballBetOutcome {
    WON,
    LOST,
    PUSH,
    PENDING,
}

/** Фактический исход рынка: победивший исход или `PUSH`. */
sealed interface BasketballMarketOutcome {
    data class Winner(val selection: Selection) : BasketballMarketOutcome

    data object Push : BasketballMarketOutcome
}

data class BasketballSettlementResult(
    val outcome: BasketballBetOutcome,
    val payout: Money,
    val profit: Money,
    val marketOutcome: BasketballMarketOutcome? = null,
) {
    val isSettled: Boolean get() = outcome != BasketballBetOutcome.PENDING
}

/**
 * Расчёт FT-рынков (`REQ-BASKETBALL-002`, `Q-0051`, `ADR-0047` п. 8):
 * `ML` — 2-way победитель; `SPREAD` — `homeScore + line`; `TOTALS` — сумма
 * против линии. Все рынки по финальному счёту включая OT. Точное равенство на
 * целой линии — `PUSH` (возврат ставки, `profit=0`), не `VOID`/убыток.
 */
object BasketballSettlement {
    fun outcomeFor(key: BasketballMarketKey, result: BasketballResult): BasketballMarketOutcome? {
        if (result.status != ResultStatus.FINISHED || result.shootout) return null
        val home = result.homeScore ?: return null
        val away = result.awayScore ?: return null
        return when (key.type) {
            BasketballMarketType.ML -> {
                val winner = when {
                    home > away -> Selection.HOME
                    home < away -> Selection.AWAY
                    else -> return null
                }
                BasketballMarketOutcome.Winner(winner)
            }

            BasketballMarketType.SPREAD -> {
                val margin = BigDecimal.valueOf(home.toLong())
                    .add(key.line!!)
                    .subtract(BigDecimal.valueOf(away.toLong()))
                when (margin.signum()) {
                    1 -> BasketballMarketOutcome.Winner(Selection.HOME)
                    -1 -> BasketballMarketOutcome.Winner(Selection.AWAY)
                    else -> BasketballMarketOutcome.Push
                }
            }

            BasketballMarketType.TOTALS -> {
                val total = BigDecimal.valueOf(home.toLong()).add(BigDecimal.valueOf(away.toLong()))
                when (total.compareTo(key.line!!)) {
                    1 -> BasketballMarketOutcome.Winner(Selection.OVER)
                    -1 -> BasketballMarketOutcome.Winner(Selection.UNDER)
                    else -> BasketballMarketOutcome.Push
                }
            }
        }
    }

    fun settle(
        key: BasketballMarketKey,
        selection: Selection,
        result: BasketballResult,
        stake: Money,
        odds: BigDecimal,
    ): BasketballSettlementResult {
        require(key.allows(selection)) { "исход $selection не относится к рынку $key" }
        require(stake.isPositive) { "ставка должна быть положительной" }
        require(odds > BigDecimal.ONE) { "коэффициент должен быть > 1.0" }
        val marketOutcome = outcomeFor(key, result)
            ?: return BasketballSettlementResult(
                outcome = BasketballBetOutcome.PENDING,
                payout = Money.ZERO,
                profit = Money.ZERO,
                marketOutcome = null,
            )
        return when (marketOutcome) {
            is BasketballMarketOutcome.Push -> BasketballSettlementResult(
                outcome = BasketballBetOutcome.PUSH,
                payout = stake,
                profit = Money.ZERO,
                marketOutcome = marketOutcome,
            )

            is BasketballMarketOutcome.Winner -> {
                val won = marketOutcome.selection == selection
                val payout = if (won) Money(stake.units.multiply(odds).setScale(2, RoundingMode.HALF_UP)) else Money.ZERO
                val profit = payout - stake
                BasketballSettlementResult(
                    outcome = if (won) BasketballBetOutcome.WON else BasketballBetOutcome.LOST,
                    payout = payout,
                    profit = profit,
                    marketOutcome = marketOutcome,
                )
            }
        }
    }
}