package com.example.doer.feed

import com.example.doer.shared.BookmakerId
import com.example.doer.shared.FixtureId
import com.example.doer.shared.Selection
import java.math.BigDecimal
import java.time.Duration
import java.time.Instant

/**
 * Рынок сырой линии/котировок в порту рыночных данных (ADR-0041).
 *
 * Отдельный от футбольного `Market` словарь: порт отдаёт как футбольные рынки (`X1X2`, `OU`),
 * так и азиатский гандикап (`AH`) как исследовательские линии; правила расчёта
 * и допуска этих рынков в `CAP-STRATEGY`/`CAP-VALIDATE` остаются вне порта.
 */
enum class LineMarket { X1X2, AH, OU }

/**
 * Снимок линии одного букмекера на момент [at].
 *
 * [at] — время, на которое линия действительна и ставка по этим коэффициентам
 * исполнима. Для исторического архива это `ts_utc`; отдельного `observedAt`
 * или `availableAt` контракт не вводит: архиву верим как источнику исполнимой
 * линии на указанное время (ADR-0041).
 *
 * [line] — линия рынка (`AH`/`OU`, например `-0.25` или `2.5`); для `X1X2`
 * отсутствует. [odds] — полный набор исходов рынка на этот момент.
 */
data class MarketLine(
    val fixtureId: FixtureId,
    val bookmakerId: BookmakerId,
    val market: LineMarket,
    val line: BigDecimal? = null,
    val at: Instant,
    val odds: Map<Selection, BigDecimal>,
) {
    init {
        require(fixtureId.value.isNotBlank()) { "fixtureId не может быть пустым" }
        require(bookmakerId.value.isNotBlank()) { "bookmakerId не может быть пустым" }
        require(odds.isNotEmpty()) { "odds не могут быть пустыми" }
        require(odds.values.all { it > BigDecimal.ONE }) { "все коэффициенты должны быть > 1" }
        when (market) {
            LineMarket.X1X2 -> {
                require(line == null) { "для X1X2 линия должна отсутствовать" }
                require(odds.keys == setOf(Selection.HOME, Selection.DRAW, Selection.AWAY)) {
                    "для X1X2 нужны исходы HOME, DRAW, AWAY"
                }
            }

            LineMarket.AH -> {
                require(line != null) { "для AH линия обязательна" }
                require(odds.keys == setOf(Selection.HOME, Selection.AWAY)) {
                    "для AH нужны исходы HOME, AWAY"
                }
            }

            LineMarket.OU -> {
                require(line != null) { "для OU линия обязательна" }
                require(odds.keys == setOf(Selection.OVER, Selection.UNDER)) {
                    "для OU нужны исходы OVER, UNDER"
                }
            }
        }
    }
}

/**
 * Запрос последней линии на момент [asOf].
 *
 * [bookmakerId] = `null` — вернуть последнюю линию по каждому букмекеру;
 * заданный букмекер ограничивает ответ одним букмекером. [line] — опциональный
 * фильтр линии для `AH`/`OU` (`X1X2` линию не принимает). [maxAge] — граница
 * устаревания для live-адаптера; для истории обычно `null`.
 */
data class LineQuery(
    val fixtureId: FixtureId,
    val market: LineMarket,
    val asOf: Instant,
    val bookmakerId: BookmakerId? = null,
    val line: BigDecimal? = null,
    val maxAge: Duration? = null,
) {
    init {
        require(fixtureId.value.isNotBlank()) { "fixtureId не может быть пустым" }
        require(bookmakerId == null || bookmakerId.value.isNotBlank()) {
            "bookmakerId не может быть пустой строкой"
        }
        require(market != LineMarket.X1X2 || line == null) { "для X1X2 фильтр line не задаётся" }
        require(maxAge == null || !maxAge.isNegative) { "maxAge не может быть отрицательным" }
    }
}

/**
 * Запрос истории линий в замкнутом диапазоне `[from, to]`.
 * [bookmakerId] и [line] — опциональные фильтры; порядок результата —
 * хронологический (`at`, затем исходный порядок тика).
 */
data class LineHistoryQuery(
    val fixtureId: FixtureId,
    val market: LineMarket,
    val from: Instant,
    val to: Instant,
    val bookmakerId: BookmakerId? = null,
    val line: BigDecimal? = null,
) {
    init {
        require(fixtureId.value.isNotBlank()) { "fixtureId не может быть пустым" }
        require(!to.isBefore(from)) { "to не может быть раньше from" }
        require(bookmakerId == null || bookmakerId.value.isNotBlank()) {
            "bookmakerId не может быть пустой строкой"
        }
        require(market != LineMarket.X1X2 || line == null) { "для X1X2 фильтр line не задаётся" }
    }
}

/**
 * Порт рыночных линий `CAP-FEED` (ADR-0041).
 *
 * `latest` — последняя линия на [LineQuery.asOf] (не позже момента запроса,
 * с учётом `maxAge`); `history` — все тики в диапазоне. Контракт не зависит от
 * источника: исторический Parquet-адаптер и будущий live-API-адаптер реализуют
 * один интерфейс. Live-адаптер в сборке пока отсутствует; разрешён `ADR-0049`.
 *
 * PIT-инвариант: ответ не содержит тиков позже `asOf`/`to`, значения не
 * интерполируются; [MarketLine.at] — время исполнимой линии.
 */
interface MarketLinePort {
    fun latest(query: LineQuery): List<MarketLine>

    fun history(query: LineHistoryQuery): List<MarketLine>
}

/**
 * Опциональный батч-контракт для адаптеров `MarketLinePort`: вернуть историю
 * по набору событий за один проход. Нужен тяжёлым потребителям
 * (`LineObservationSource`), чтобы не делать отдельный запрос на каждый матч.
 *
 * Семантика та же, что у [MarketLinePort.history]: замкнутый `[from, to]`,
 * без будущих тиков и интерполяции; результат — словарь по `FixtureId`,
 * тики каждого события в хронологическом порядке. Без батч-реализации
 * потребитель обязан откатиться на `history` по одному событию.
 */
interface MarketLineBatchSource {
    fun historyBatch(
        fixtureIds: Collection<FixtureId>,
        market: LineMarket,
        from: Instant,
        to: Instant,
        line: BigDecimal? = null,
    ): Map<FixtureId, List<MarketLine>>
}
