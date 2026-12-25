# Design: add-catalog

## Контекст

См. `proposal.md`, `docs/adr/ADR-0029-catalog-identity-aliases-and-matching.md` и
`specs/catalog/spec.md`. Сейчас `CAP-CATALOG` представлен только
`ExactMatchCatalog`/`CatalogApi` (`src/main/kotlin/com/example/doer/catalog/CatalogApi.kt`):
точное совпадение `league/date/home/away`, без команд `TeamId`, алиасов,
venue-specific рынков и fuzzy/probabilistic сопоставления. `LoadArchive`
(`feed/application/LoadArchive.kt`) вызывает `catalog.resolve(...)` и при `null`
пишет `QuarantineReason.IDENTITY_UNRESOLVED`; `ExactMatchCatalog` используется в
`FeedTestSupport`/`ReplaySmokeIT`/`CatalogApiTest`. `shared/Model.kt` уже содержит
`FixtureId`, `Market` (`X1X2`, `OU_2_5`), `Selection` и `Market.selections`
(полный набор исходов). `Q-0003` закрыт (адаптер → fuzzy → вероятностно →
оператор; TTL — `CAP-INTAKE`), `Q-0042` (пороги fuzzy/probabilistic) — deferred.

## Goals / Non-Goals

**Goals:**
- `L3-implementable` контракт `CAP-CATALOG`: команды/события, алиасы, рыночные
  отображения, типизированный результат сопоставления, карантин при неуверенности.
- Машиночитаемый снимок справочника `catalog-v1` (`design/catalog.schema.json`) и
  детерминированный JSON-кодек.
- Сохранение границы с `CAP-FEED`: только каталог владеет идентичностью
  (`REQ-FEED-006`); каталог не владеет ценами/результатами.

**Non-Goals:**
- `CAP-INTAKE`/TTL/оператор (`Q-0004`, `Q-0007`, `Q-0019`), `CAP-STRATEGY`,
  `CAP-DETECT`, live (`ADR-0013`), Gate M1.
- Азиатский хендикап и расширение `Market`/`Selection` сверх MVP-0 (`X1X2`,
  `OU_2_5`).
- Числовые значения порогов `Q-0042` и конкретная формула скорера в
  production-сборке: скорер — подключаемый порт, без порога/скорера шаг не работает.

## Decisions

### 1. Идентичность и словарь (`shared`, `catalog`)

В `shared/Model.kt` добавляется `TeamId`; `FixtureId` остаётся каноническим
идентификатором события (используется `CAP-FEED`/исполнением/валидацией, не
переименовывается). Типы в `com.example.doer.catalog`:

```kotlin
data class Team(val teamId: TeamId, val canonicalName: String)

data class CatalogEvent(
    val fixtureId: FixtureId,
    val leagueCode: String,
    val date: LocalDate,
    val homeTeamId: TeamId,
    val awayTeamId: TeamId,
)

enum class AliasKind { TEAM, LEAGUE }

/** targetId — TeamId для TEAM, leagueCode для LEAGUE. */
data class CatalogAlias(val kind: AliasKind, val rawLabel: String, val targetId: String)

data class VenueMarketMapping(
    val venueId: VenueId,              // площадка — владелец словаря типов рынков
    val venueMarketType: String,       // код типа рынка площадки
    val market: Market,                // канонический рынок MVP-0
    val selectionMap: Map<String, Selection>, // код исхода площадки -> канонический исход
)

data class EventQuery(
    val leagueCode: String,
    val date: LocalDate,
    val home: String,
    val away: String,
)
```

Инварианты конструкторов: непустые идентификаторы/метки; `market.selections`
полон; `selectionMap` — биекция на `market.selections` (ключи непустые,
`selectionMap.values.toSet() == market.selections`, размеры равны). `CatalogEvent`
уникален по `(leagueCode, date, homeTeamId, awayTeamId)`; один `fixtureId` — одно
событие. Каталог не содержит `Quote`/`MatchResult`/денежных типов.

### 2. Реестр и холодная регистрация

`CatalogRegistry` — in-memory cold-справочник (без денежных проекций и без
транзакционного ledger):

```kotlin
enum class CatalogReject {
    TEAM_CONFLICT, EVENT_CONFLICT, ALIAS_CONFLICT,
    MARKET_TYPE_CONFLICT, INVALID_MARKET_MAPPING, UNKNOWN_TEAM,
}

sealed interface CatalogResult<out T> {
    data class Ok<T>(val value: T) : CatalogResult<T>
    data class Rejected(val code: CatalogReject, val detail: String? = null) : CatalogResult<Nothing>
}
```

Операции: `registerTeam(team)`, `registerEvent(event)`, `registerAlias(alias)`,
`registerVenueMarketType(mapping)`. Повтор с теми же данными идемпотентен; тот же
id/ключ с другим содержимым — `*_CONFLICT`/`INVALID_*`; ссылка события на
неизвестную команду — `UNKNOWN_TEAM`; алиас с меткой, уже указывающей на другую
сущность, — `ALIAS_CONFLICT` (прежний не перезаписывается); отображение рынка
проверяется на полноту/биекцию/конфликт ключа `(venueId, venueMarketType)`.
Каноническое имя сущности доступно для резолва без явного алиаса.

Нормализация меток (`CatalogNormalizer.normalize`): Unicode NFC, `trim`,
схлопывание внутренних пробелов в один, `lowercase(Locale.ROOT)`. Нормализуются
канонические имена, алиасы, лига/команды в запросе; `venueMarketType` и коды
исходов площадки сравниваются после `trim` (регистр значим — это коды площадки).

### 3. Сопоставление и результат

Типы результата:

```kotlin
enum class MatchMethod { EXACT, ALIAS, FUZZY, PROBABILISTIC }

data class EventCandidate(
    val fixtureId: FixtureId,
    val method: MatchMethod,
    val score: BigDecimal?,             // null для EXACT/ALIAS, [0,1] для FUZZY/PROBABILISTIC
)

sealed interface EventResolution {
    data class Resolved(val fixtureId: FixtureId, val method: MatchMethod) : EventResolution
    data class Ambiguous(val candidates: List<EventCandidate>) : EventResolution
    data object NotFound : EventResolution
}

sealed interface MarketTypeResolution {
    data class Resolved(
        val market: Market,
        val selectionMap: Map<String, Selection>,
        val method: MatchMethod = MatchMethod.EXACT,
    ) : MarketTypeResolution
    data object NotFound : MarketTypeResolution
}

data class MatchingConfig(
    val fuzzyThreshold: BigDecimal? = null,
    val probabilisticThreshold: BigDecimal? = null,
    val ambiguityMargin: BigDecimal? = null,
)

fun interface EventSimilarityScorer {
    /** Оценка кандидата в [0,1]; вызывается только при заданном пороге. */
    fun score(query: EventQuery, candidate: CatalogEvent): BigDecimal
}
```

`CatalogService` (реализует `CatalogApi`):

```kotlin
interface CatalogApi {
    fun resolveEvent(query: EventQuery): EventResolution
    fun resolveMarketType(venueId: VenueId, venueMarketType: String): MarketTypeResolution
}
```

Порядок `resolveEvent`:
1. **EXACT** — нормализованные `leagueCode`, `date`, канонические имена команд
   совпали с единственным событием → `Resolved(EXACT)`. При `date` вне событий —
   не ошибка, а шаг не дал результата.
2. **ALIAS** — нормализованные метки лиги и команд разрешаются через алиасы (или
   канонические имена) в канонические id; событие ищется по
   `(league, date, homeTeamId, awayTeamId)` → `Resolved(ALIAS)`. Если метка даёт
   более одного кандидата (защита от конфликтных данных) → `Ambiguous`.
3. **FUZZY** — выполняется только если `fuzzyThreshold != null` и задан
   `fuzzyScorer`; кандидаты — все события каталога с той же `date`; оценка
   `scorer.score(query, event)`; порог и `ambiguityMargin` валидируются в `[0,1]`
   (`margin >= 0`). Кандидаты с `score >= threshold` сортируются по убыванию
   `score`, затем по `fixtureId.value`. Если кандидатов нет — шаг не дал
   результата; если ровно один, либо `top` строго выше `second` и разрыв
   `top - second >= margin` (при заданном margin) — `Resolved(FUZZY)`; иначе `Ambiguous` с
   отсортированными кандидатами (метод `FUZZY`, оценка). Оценка вне `[0,1]` от
   скорера — ошибка конфигурации (`IllegalArgumentException`).
4. **PROBABILISTIC** — та же процедура с `probabilisticScorer`/
   `probabilisticThreshold`/`ambiguityMargin` и методом `PROBABILISTIC`.
5. Итог: нет кандидатов — `NotFound`; несколько равных/близких — `Ambiguous`;
   произвольный первый кандидат не выбирается (`R-08`). `ambiguityMargin = null`
   означает «разрешать только единственного кандидата выше порога»; при двух и
   более — `Ambiguous`. Без порога или скорера шаг не выполняется (fail closed,
   `Q-0042`).

`resolveMarketType` ищет точное `(venueId, trim(venueMarketType))` в реестре;
найдено — `Resolved`, нет — `NotFound` (конфликты отклоняются при регистрации).

### 4. JSON-снимок справочника (`catalog-v1`)

`CatalogSnapshot(schemaVersion = "catalog-v1", teams, events, aliases,
venueMarketMappings)` + `CatalogSnapshotJson.encode/decode` — детерминированный
JSON: массивы упорядочены (`teams` по `teamId`, `events` по `fixtureId`,
`aliases` по `kind, rawLabel, targetId`, `venueMarketMappings` по `venueId,
venueMarketType`), `additionalProperties: false`, все поля обязательны. Схема —
`design/catalog.schema.json`. Снимок — справочные данные идентичности (холодная
загрузка); БД-миграция не вводится: каталог не денежная проекция, а объём MVP-0
задаётся снимком/реестром. Альтернатива «таблица каталога в Postgres» отвергнута
для MVP-0: нет требования персистентности/транзакций; при необходимости
появится адаптер `CatalogStore` без изменения контракта.

### 5. Граница с `CAP-FEED`

`LoadArchive` вызывает `catalog.resolveEvent(EventQuery(...))`:
`EventResolution.Resolved` → `fixtureId`; `Ambiguous`/`NotFound` → запись в
карантин `QuarantineReason.IDENTITY_UNRESOLVED` (в detail — причина/число
кандидатов), строка в основной набор не попадает. `CAP-FEED` не подставляет
собственное сопоставление (`REQ-FEED-006`). Каталог при резолве не мутирует
справочник. `ExactMatchCatalog` заменяется на `CatalogRegistry` + `CatalogService`
(совместимый тонкий вход `register` больше не нужен; `CatalogApiTest`,
`FeedTestSupport`, `ReplaySmokeIT` переводятся на новый реестр/сервис).

## Risks / Trade-offs

- In-memory справочник без БД: проще и без миграций, но перезапуск требует
  повторной загрузки снимка; цена приемлема для холодного MVP-0, контракт
  снимка (`catalog-v1`) стабилен для будущего адаптера.
- Пороги fuzzy/probabilistic не заданы (`Q-0042`): без явной конфигурации
  работают только exact/alias, неоднозначность уходит в карантин; зато нет
  скрытых чисел и ложных разрешений.
- Fuzzy/probabilistic кандидаты ограничены той же датой: меньше ложных
  срабатываний, но перенос матча по дате не сопоставится автоматически (уйдёт в
  карантин).
- Замена `ExactMatchCatalog` затрагивает тесты feed/replay: объём правок
  локализован (`CatalogApiTest`, `FeedTestSupport`, `ReplaySmokeIT`).
- `Q-0004`/`Q-0007`/`Q-0019` (TTL/оператор/дедуп) остаются `CAP-INTAKE`;
  каталог только возвращает `Ambiguous`/`NotFound` для их обработки.

## Migration Plan

1. `ADR-0029`, proposal, новая спека `catalog`, `design.md`,
   `design/catalog.schema.json`, `tasks.md` (сессия 33 — Gate 1);
   `openspec validate add-catalog --strict`.
2. `shared/Model.kt`: `TeamId`; типы каталога, нормализатор, `CatalogRegistry`,
   `CatalogSnapshotJson`; тесты инвариантов/реестра/JSON.
3. `CatalogService` (`CatalogApi`): exact/alias/fuzzy/probabilistic с
   `EventSimilarityScorer`, `MatchingConfig`, typed results; тесты сценариев
   `REQ-CATALOG-001…006`.
4. Интеграция `LoadArchive`: `resolveEvent`, карантин `IDENTITY_UNRESOLVED`,
   обновление `FeedTestSupport`/`ReplaySmokeIT`/`CatalogApiTest`; тесты
   `REQ-CATALOG-007` + `ReplaySmokeIT`.
5. `mvn verify` (unit + Testcontainers IT), `openspec validate --specs --strict`,
   синхронизация основной спеки `catalog`, обновление документов и `STATE.md`,
   архивация change.

Откат: изменения локализованы в `catalog`/`shared`/`feed`; ledger/risk/staking/
control/report не затрагиваются; миграций БД нет.

## Open Questions

- `Q-0042` — числовые пороги fuzzy/probabilistic и запас неоднозначности:
  параметры без дефолта, без значения шаг не применяется (fail closed); не
  блокирует Gate 1.
- `Q-0004`/`Q-0007`/`Q-0019` — `CAP-INTAKE` (TTL/оператор/условия дедупа);
  каталог лишь возвращает `Ambiguous`/`NotFound` как вход для карантина.
