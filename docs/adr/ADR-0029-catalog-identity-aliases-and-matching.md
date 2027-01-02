---
id: ADR-0029
status: accepted
maturity: L3-implementable
updated: 2027-01-01
sources: [Q-0003, Q-0042, R-08, REQ-FEED-006, J-01, J-02, J-03, J-07, ADR-0017, ADR-0021, ADR-0024]
open_questions: [Q-0042]
---
# ADR-0029: Идентичность, алиасы и сопоставление CAP-CATALOG

> **Изменено `ADR-0054`:** у события появился явный вид спорта (`sport`), а
> `leagueCode` стал необязательным; уникальность — по
> `(sport, leagueCode?, date, homeTeamId, awayTeamId)`.
>
> **Изменено `ADR-0055`:** владение идентичностью `Event` и сопоставлением
> событий перенесено в `CAP-EVENTS` (`events`); `CAP-CATALOG` владеет золотыми
> записями справочника. Алиасы расширены до `TEAM|LEAGUE|PLAYER|SPORT`
> (`REQ-CATALOG-002`).

## Контекст
`CAP-CATALOG` выбран первым срезом: он владеет идентичностью
`Event`/`Market`/`Selection`, алиасами и venue-specific типами рынков, но в коде
есть только `ExactMatchCatalog` тонкого скелета (`catalog/CatalogApi.kt`). `CAP-FEED`
уже не подставляет собственное сопоставление (`REQ-FEED-006`): `LoadArchive`
вызывает каталог и помещает неразрешённую строку в карантин. `shared/Model.kt`
содержит `FixtureId`, `Selection`; футбольные `Market` (`X1X2`, `OU_2_5`) и
`Market.selections` — в `shared/soccer/SoccerModels.kt` (`ADR-0051`). `Q-0003` закрыт (цепочка разрешения: адаптер → fuzzy →
вероятностно → оператор; TTL — `CAP-INTAKE`); `Q-0042` (пороги fuzzy/probabilistic)
— deferred-параметр. Нужен контракт, который не выдумывает числа/модель
сопоставления и fail closed при неоднозначности (`R-08`).

## Решение

1. **Каноническая идентичность события.** В `shared/Model.kt` добавляется `TeamId`;
   `FixtureId` остаётся каноническим id события (используется `CAP-FEED`/
   исполнением/валидацией; не переименовывается). В `catalog`:
   `Team(teamId, canonicalName)`,
   `CatalogEvent(fixtureId, leagueCode, date: LocalDate, homeTeamId, awayTeamId)`.
   Событие уникально по `(leagueCode, date, homeTeamId, awayTeamId)`; один
   `fixtureId` — одно событие; ссылка на неизвестную команду отклоняется. Каталог
   не содержит `Quote`/`MatchResult`/денежных типов и не является денежной
   проекцией; цены и результаты принадлежат `CAP-FEED`.

2. **Алиасы и нормализация.** `CatalogAlias(kind: TEAM|LEAGUE, rawLabel,
   targetId)`; для `TEAM` target — `TeamId`, для `LEAGUE` — канонический
   `leagueCode`. Нормализация меток (`CatalogNormalizer`): Unicode NFC, `trim`,
   схлопывание пробелов, `lowercase(Locale.ROOT)`. Канонические имена резолвятся
   без явного алиаса; у сущности может быть несколько алиасов. Конфликт алиаса
   (метка уже указывает на другую сущность) отклоняется `ALIAS_CONFLICT` и не
   перезаписывается; повтор с тем же target идемпотентен.

3. **Venue-specific типы рынков.** `VenueMarketMapping(venueId, venueMarketType,
   market, selectionMap)`: ключ `(VenueId, venueMarketType)` (после `trim`,
   регистр кодов площадки значим) отображается на канонический `Market` и полную
   биекцию кодов исходов площадки на `market.selections`. Неполное/лишнее/
   конфликтующее отображение отклоняется (`INVALID_MARKET_MAPPING`/
   `MARKET_TYPE_CONFLICT`); неизвестный тип рынка при резолве — `NotFound`.
   `VenueId` здесь — площадка-владелец словаря рынков, не источник котировки
   (`BookmakerId`, `ADR-0021`). Футбольный срез — только `X1X2` и `OU_2_5`; азиатский
   хендикап вне среза. Альтернатива «хранить venue-код как строку и сопоставлять
   эвристически» отвергнута: неполный рынок ломает полноту исходов (`R-08`).

4. **Реестр `CatalogRegistry` и снимок.** Холодный in-memory реестр с операциями
   `registerTeam`, `registerEvent`, `registerAlias`, `registerVenueMarketType` и
   типизированным `CatalogResult` (`CatalogReject`: `TEAM_CONFLICT`,
   `EVENT_CONFLICT`, `ALIAS_CONFLICT`, `MARKET_TYPE_CONFLICT`,
   `INVALID_MARKET_MAPPING`, `UNKNOWN_TEAM`). Повтор идентичных данных
   идемпотентен, конфликт отклоняется без перезаписи. Машиночитаемый снимок
   `CatalogSnapshot` (`catalog-v1`, `openspec/schemas/catalog.schema.json`) и
   детерминированный `CatalogSnapshotJson` (`encode`/`decode`, канонический
   порядок массивов, `additionalProperties: false`). Персистентная БД-таблица в
   срезе не вводится: справочник холодный, не денежный, объём справочника задаётся
   снимком/реестром; будущий адаптер `CatalogStore` не изменит контракт. Альтернатива
   «сразу таблица в Postgres» отвергнута как лишняя сложность без требования
   персистентности.

5. **Порядок сопоставления и типы результата.** `CatalogApi.resolveEvent(query:
   EventQuery): EventResolution` (`Resolved(fixtureId, method)`,
   `Ambiguous(candidates)`, `NotFound`); `MatchMethod = EXACT|ALIAS|FUZZY|
   PROBABILISTIC`. Кандидат `EventCandidate(fixtureId, method, score?)`;
   `score` отсутствует для exact/alias и лежит в `[0,1]` для fuzzy/probabilistic;
   порядок кандидатов — по убыванию `score`, затем по `fixtureId.value`.
   Шаги: EXACT (нормализованные лига/дата/канонические имена команд) → ALIAS
   (нормализованные алиасы/канонические имена → ids → событие) → FUZZY →
   PROBABILISTIC. Exact/alias при неожиданной множественности дают `Ambiguous`;
   fuzzy/probabilistic работают только с явно переданным скорером
   (`EventSimilarityScorer`) и порогом; кандидаты — события той же `date`;
   если кандидатов выше порога нет — шаг не дал результата; ровно один или
   разрыв `top - second >= ambiguityMargin` — `Resolved`; иначе `Ambiguous`.
   `ambiguityMargin = null` разрешает только единственного кандидата выше порога.
   Оценка вне `[0,1]` от скорера — ошибка конфигурации. `MarketTypeResolution` —
   `Resolved(market, selectionMap, EXACT)` или `NotFound` (конфликты отклонены
   при регистрации).

6. **Пороги — параметры без дефолта (`Q-0042`).** `MatchingConfig(fuzzyThreshold?,
   probabilisticThreshold?, ambiguityMargin?)`; чисел в коде/спеке нет. Без
   значения порога или скорера соответствующий шаг не выполняется — работают
   exact/alias, а неоднозначное/неизвестное остаётся `Ambiguous`/`NotFound`
   (fail closed). В paper/тестах пороги и скорер задаются явно. Значения —
   deferred-параметр, допуск к коду capability не блокируют; live без них не получает
   fuzzy/probabilistic (консервативно).

7. **Карантин и граница с `CAP-FEED`.** `Ambiguous`/`NotFound` не разрешаются
   произвольно и не создают событие из запроса (`R-08`). `LoadArchive` вызывает
   `resolveEvent`; при `Resolved` берёт `fixtureId`, при `Ambiguous`/`NotFound`
   пишет строку в карантин `IDENTITY_UNRESOLVED` (в detail — причина/число
   кандидатов) и не пытается сопоставить самостоятельно (`REQ-FEED-006`).
   Каталог при резолве не мутирует справочник. `ExactMatchCatalog` заменяется на
   `CatalogRegistry` + `CatalogService`; тесты feed/replay переводятся на них.
   TTL/очередь оператора (`Q-0004`/`Q-0007`/Q-0019) — `CAP-INTAKE`, не каталог.

## Компромиссы
- Нет БД-хранилища и миграции: проще, но справочник загружается из снимка при
  старте; цена приемлема для холодного справочника, контракт `catalog-v1` стабилен.
- Fuzzy/probabilistic — подключаемые скореры без конкретной формулы/чисел: не
  выдумываем модель, fail closed; зато без явной конфигурации они не работают.
- Кандидаты fuzzy/probabilistic ограничены точной датой: меньше ложных
  срабатываний, но перенос матча по дате уйдёт в карантин.
- Замена `ExactMatchCatalog` требует правки тестов feed/replay; объём ограничен
  тремя файлами.
- Конфликт алиасов отклоняется при регистрации, а не «разрешается» слиянием:
  безопаснее для `R-08`, но требует явного исправления данных.

## Миграция и откат
- Изменения затрагивают `shared` (`TeamId`), `catalog`, `feed/LoadArchive` и их
  тесты; ledger/risk/staking/control/report/validate не меняются, миграций БД нет.
- `ExactMatchCatalog`/его `register` заменены; `CatalogApiTest`,
  `FeedTestSupport`, `ReplaySmokeIT` обновлены.
- Откат: вернуть прежний `CatalogApi`/`ExactMatchCatalog` и вызовы `LoadArchive`;
  данные других модулей не затрагиваются.

## Открытые вопросы
- `Q-0042` — числовые пороги fuzzy/probabilistic и `ambiguityMargin`: параметры
  без дефолта; без значения шаг не применяется (fail closed); не блокирует допуск к коду capability.
- `Q-0004`/`Q-0007`/`Q-0019` — `CAP-INTAKE` (TTL/оператор/условия дедупа);
  каталог возвращает `Ambiguous`/`NotFound` как вход карантина.

## Где реализовано/обеспечено
- Требования: `openspec/specs/catalog/spec.md` (`REQ-CATALOG-001…007`).
- Контракты:
  `openspec/schemas/catalog.schema.json`
  (`catalog-v1`).
- Реализация:
  - `src/main/kotlin/com/example/doer/shared/Model.kt` (`TeamId`);
  - `src/main/kotlin/com/example/doer/catalog/CatalogModels.kt` (`Team`,
    `CatalogEvent`, `CatalogAlias`, `VenueMarketMapping`, `EventQuery`,
    `MatchMethod`, `EventCandidate`, `EventResolution`, `MarketTypeResolution`,
    `MatchingConfig`, `EventSimilarityScorer`, `CatalogReject`/`CatalogResult`),
    `CatalogNormalizer.kt`, `CatalogRegistry.kt`, `CatalogSnapshot.kt`,
    `CatalogApi.kt` (`CatalogApi`), `CatalogService.kt` (`CatalogService`),
    `catalog/internal/adapter/outbound/json/CatalogSnapshotJson.kt`;
  - `src/main/kotlin/com/example/doer/feed/soccer/internal/application/LoadArchive.kt` —
    `resolveEvent` → `Resolved`/`Ambiguous`/`NotFound`, карантин
    `IDENTITY_UNRESOLVED` без собственного резолва FEED;
  - `ExactMatchCatalog` удалён; `CatalogApiTest`, `FeedTestSupport`,
    `ReplaySmokeIT` и тесты feed переведены на `CatalogRegistry` + `CatalogService`.
- Тесты: `catalog/CatalogModelsTest.kt`, `catalog/CatalogRegistryTest.kt`,
  `catalog/CatalogServiceTest.kt`, `catalog/CatalogApiTest.kt`,
  `catalog/internal/adapter/outbound/json/CatalogSnapshotJsonTest.kt`,
  `feed/soccer/CatalogBoundaryTest.kt`; `mvn verify` — 242 unit + 15 IT, 0 failures/errors.
