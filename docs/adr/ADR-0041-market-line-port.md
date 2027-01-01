---
id: ADR-0041
status: accepted
maturity: L3-implementable
updated: 2026-12-26
sources: [ADR-0013, ADR-0021, ADR-0024, ADR-0038, ADR-0039, ADR-0040, sessions/2026-12-26-56-market-line-port]
open_questions: [Q-0046]
---
# ADR-0041: Порт рыночных линий и исторический Parquet-адаптер

## Контекст
В `CAP-FEED` уже есть `PricePort.latest(bookmakerId, fixtureId, market, asOf, maxAge)`
и `HistoryPort.quotes(fixtureId, asOf)`, но они работают со снимками `Quote`
(`PREMATCH`/`CLOSING`, `Market = X1X2 | OU_2_5`) и не отдают тиковую историю
движения линии или рынки `AH`/произвольные тоталы. Архив
`data/archive-movement/` (срез 8 лиг + `rest/` 28 турниров, `ADR-0038`/`ADR-0039`)
содержит timestamped-тики 1X2, азиатского гандикапа и тотала, но `Q-0045`
оставался открытым: контрактной интеграции в PIT-слой не было.

Пользователь выбрал вариант «только порт и адаптеры» и зафиксировал семантику:
- порт умеет и `latest`, и `history`;
- `asOf` для архива — всегда время, на которое линия была исполнима; архиву
  верим как источнику исполнимой линии в указанный момент;
- отдельный `observedAt`/`availableAt` не вводится;
- будущий live-API-адаптер будет реализовывать тот же порт; сейчас live-адаптер
  в сборке отсутствует (`ADR-0013`).

## Решение
1. **Порт `MarketLinePort` в `CAP-FEED`.** Два запроса: `latest(LineQuery)` —
   последняя линия на `asOf` (не позже момента запроса), `history(LineHistoryQuery)`
   — тики в замкнутом диапазоне `[from, to]`. Контракт не зависит от источника;
   сырьё/хранилище за портом не добавляются, каждый адаптер читает свой источник
   по запросу.
2. **Модель линии.** `LineMarket = X1X2 | AH | OU`; `MarketLine` содержит
   `fixtureId`, `bookmakerId`, `market`, `line` (для `X1X2` — `null`, для
   `AH`/`OU` — значение линии), `at` и полный набор исходов `odds`. `at` —
   время, на которое линия исполнина; для архива это `ts_utc`. Отдельного
   `observedAt`/`availableAt` нет. Для `AH` исходы `HOME`/`AWAY`, для `OU` —
   `OVER`/`UNDER`, для `X1X2` — `HOME`/`DRAW`/`AWAY`. Все коэффициенты `> 1`.
3. **PIT-семантика.** `latest` не возвращает тик позже `asOf`; `history` — вне
   `[from, to]`; пропущенные тики не интерполируются. `maxAge` в `latest`
   ограничивает устаревание для будущего live-адаптера (для истории обычно
   `null`). Фильтры `bookmakerId` и `line` опциональны; без `bookmakerId`
   `latest` возвращает последнюю линию по каждому букмекеру (по `(at, seq)`).
4. **Исторический адаптер `ParquetMarketLineAdapter`.** Читает
   `data/archive-movement/` (корень и `rest/`, если есть) через DuckDB JDBC:
   `odds_1x2.parquet`, `odds_ah.parquet`, `odds_ou.parquet`; новых файлов
   данных/таблиц БД нет. `bookmaker` нормализуется в верхний регистр
   (`BookmakerId`), `suspended != 0` и неполные/невалидные коэффициенты
   отбрасываются. `FixtureId.value` — числовой `match_id` архива (временная
   архивная идентичность без `CAP-CATALOG`; будущий API-адаптер резолвит событие
   каталогом до вызова порта).
5. **Границы.** `MarketLine` — сырые рыночные линии; правила расчёта/допуска
   `AH` и произвольных тоталов в `CAP-STRATEGY`/`CAP-VALIDATE` не меняются,
   MVP-словарь `Market` и существующие `PricePort`/`HistoryPort`/CSV-адаптер/
   `ArchiveRunCli` не трогаются. `Q-0045` в части контракта и исторического
   адаптера закрыт; `Q-0046` (права первоисточника) остаётся deferred.
6. **Будущий live-адаптер.** Реализует тот же `MarketLinePort`; в сборке его нет
   до прохождения Gate M1 (`ADR-0013`). Он будет запрашивать `latest` с `asOf`
   текущего времени и `maxAge`, а внешние ID события резолвить через
   `CAP-CATALOG`. Условия будущего API-провайдера — отдельный вопрос, не
   покрываемый `Q-0046` автоматически.

## Рассмотренные альтернативы
- **Расширить существующие `PricePort`/`HistoryPort` и `Quote`.** Отклонено:
  `Quote` привязан к `PREMATCH`/`CLOSING` и `Market` MVP-0, не выражает тики
  `AH`/`OU` с линией и историю изменений; изменение ломает существующие
  контракты и тесты.
- **Сразу добавить нормализованное хранилище/БД или кэш.** Отклонено
  пользователем: в первом срезе только порт и адаптеры; кэш/хранилище можно
  добавить за портом позже без изменения потребителей.
- **Читать Parquet через Python/pyarrow subprocess.** Отклонено: сервис не
  должен зависеть от внешнего Python-процесса; DuckDB JDBC даёт чтение Parquet
  внутри JVM-адаптера.
- **Поддержать только MVP-рынки `X1X2`/`OU_2_5`.** Отклонено для порта:
  архив содержит `AH` и разные линии тотала, а будущий API также отдаёт линии;
  порт отдаёт сырые линии всех трёх рынков, не расширяя правила стратегии/
  валидации.
- **Свой минимальный Parquet-reader.** Отклонено: zstd/dictionary/RLE-декодирование
  и Thrift-метаданные — большой объём кода и риск ошибок; DuckDB — один
  изолированный адаптерный dependency.

## Риски и компромиссы
- DuckDB JDBC — новая runtime-зависимость (нативный компонент); она изолирована
  в Parquet-адаптере и не протекает в домен.
- Временная архивная идентичность `FixtureId = match_id` не является канонической
  идентичностью каталога; при подключении `archive-movement` в `CAP-CATALOG`
  потребуется маппинг (отдельный change).
- `at` доверяет `ts_utc` архива без независимого `observedAt` — это осознанное
  решение пользователя; качество временных меток источника фиксируется
  провенансом `data/archive-movement/`.
- Live-адаптер и свежесть (`maxAge`) появятся позже; сейчас порт проверен на
  историческом архиве.

## Где реализовано/обеспечено
- Порт и модель: `src/main/kotlin/com/example/doer/feed/MarketLinePort.kt`.
- Исторический адаптер: `src/main/kotlin/com/example/doer/feed/adapter/outbound/parquet/ParquetMarketLineAdapter.kt`;
  зависимость `org.duckdb:duckdb_jdbc` в `pom.xml`.
- Тесты: `src/test/kotlin/com/example/doer/feed/MarketLinePortTest.kt`,
  `src/test/kotlin/com/example/doer/feed/adapter/outbound/parquet/ParquetMarketLineAdapterTest.kt`.
- Спека/дельта: `openspec/specs/feed/spec.md` (`REQ-FEED-008`, `REQ-FEED-009`)
  и архивный change `openspec/changes/archive/2026-12-26-add-market-line-port/`.
- Документы: `docs/STATE.md`, `docs/04-capability-map.md`, `docs/02-glossary.md`,
  `docs/questions.md` (`Q-0045` closed, `Q-0046` deferred),
  `docs/sessions/2026-12-26-56-market-line-port.md`.
- Не менялись: `GateM1`, `PolicyCertificate`, `RunValidation`, `ArchiveRunCli`,
  `ReplayRunner`, денежные capability, live-адаптеры, `data/archive-movement/`.
