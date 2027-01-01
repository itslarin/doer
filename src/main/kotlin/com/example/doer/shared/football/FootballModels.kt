package com.example.doer.shared.football

import com.example.doer.shared.BookmakerId
import com.example.doer.shared.FixtureId
import com.example.doer.shared.MarketKey
import com.example.doer.shared.ResultStatus
import com.example.doer.shared.Selection
import com.example.doer.shared.Snapshot
import java.math.BigDecimal
import java.time.Instant

/** Канонические футбольные рынки `MVP-0` (1X2 и тотал 2.5). */
enum class Market { X1X2, OU_2_5 }

/** Полный набор исходов рынка; частичный набор не является рынком для эталона. */
val Market.selections: Set<Selection>
    get() = when (this) {
        Market.X1X2 -> setOf(Selection.HOME, Selection.DRAW, Selection.AWAY)
        Market.OU_2_5 -> setOf(Selection.OVER, Selection.UNDER)
    }

/** Футбольная котировка рынка `Market` (`MVP-0`); общий словарь котировки ожидает генерализации (`Q-0060`). */
data class Quote(
    val bookmakerId: BookmakerId,
    val fixtureId: FixtureId,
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

/** Футбольный результат матча: голы и производные исходы 1X2 / ОУ 2.5. */
data class MatchResult(
    val fixtureId: FixtureId,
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

/** Футбольный слой: маппинг канонического `Market` в общий `MarketKey` на границе. */
fun Market.toMarketKey(): MarketKey = when (this) {
    Market.X1X2 -> MarketKey("football:1x2:ft")
    Market.OU_2_5 -> MarketKey("football:ou:ft:2.5")
}

/** Обратный футбольный маппинг на границе футбольных отчётов/калибровки. */
fun MarketKey.toFootballMarket(): Market? = when (value) {
    "football:1x2:ft" -> Market.X1X2
    "football:ou:ft:2.5" -> Market.OU_2_5
    else -> null
}
