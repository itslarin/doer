---
id: ADR-0054
status: accepted
maturity: L2-specified
updated: 2027-01-01
sources: [ADR-0029, ADR-0050]
open_questions: []
---
# ADR-0054: Вид спорта — явное поле идентичности события

## Контекст
`ADR-0029` определил каноническое событие `CatalogEvent` как
`(fixtureId, leagueCode, date, homeTeamId, awayTeamId)` с уникальностью по
`(leagueCode, date, homeTeamId, awayTeamId)`. Вид спорта при этом не входил в
событие: он подразумевался спортивным слоем (`*.soccer`/`*.basketball`) и
каталогом, а в `MarketKey` уже был явным сегментом `<sport>` (`ADR-0050`).

При этом вид спорта — характеристика события, а лига не может его заменять:
события могут не относиться ни к одной лиге. Кроме того, без явного вида
спорта идентичность события и `FixtureId` не самодостаточны, а совпадение
кодов лиг разных видов спорта не различимо в общей совокупности полей.

## Рассмотренные варианты
1. **Явное поле `sport` у `Event` (выбран).** Добавить `sport` в
   `CatalogEvent`, `EventQuery` и JSON-снимок; уникальность —
   `(sport, leagueCode, date, homeTeamId, awayTeamId)`. `leagueCode` может
   отсутствовать (`null`), так как не каждое событие принадлежит лиге.
   Плюс: минимальное изменение, событие самодостаточно, совпадает с явным
   `<sport>` в `MarketKey`. Минус: нужно обновить модель/схему/спеку/фикстуры.
2. **Выводить спорт из лиги через сущность `League(sport)`.** Плюс: один
   источник истины о лиге. Минус: усложняет модель, а событие без лиги
   остаётся без вида спорта; требуется новая сущность и миграция.
3. **Оставить спорт неявным, закрепив инвариант `leagueCode -> sport`.**
   Плюс: схема не меняется. Минус: скрытая связь, `Event`/`FixtureId` не
   самодостаточны, и правило невыразимо для событий без лиги.

## Решение
1. `CatalogEvent` содержит явное поле `sport` (код вида спорта в нижнем
   регистре, например `soccer`, `basketball`). Поле `leagueCode` — необязательное
   (`String?`); пустая строка запрещена, отсутствие лиги — `null`.
2. Уникальность события и `EventKey` — по
   `(sport, leagueCode, date, homeTeamId, awayTeamId)`; `FixtureId` остаётся
   общим каноническим идентификатором события для `CAP-FEED`/исполнения/валидации.
3. `EventQuery` содержит `sport` и `leagueCode?`; точное, алиасное и
   fuzzy/probabilistic сопоставление не смешивает события разных видов спорта.
4. JSON-снимок `catalog-v1` (`catalog.schema.json`) включает обязательное
   поле `sport`; `league_code` может быть строкой или `null`.
5. `catalog.basketball` сохраняет собственный каталог NBA; спортивный слой
   передаёт свой код вида спорта при работе с общим каталогом.

## Последствия
- `CatalogEvent`, `EventQuery`, `CatalogRegistry` и `CatalogService`
  учитывают вид спорта в идентичности и поиске; `CatalogSnapshotJson`
  сериализует `sport` и nullable `league_code`.
- `CAP-FEED` (футбольный архив) передаёт `sport = soccer` при разрешении
  события; `ArchiveCatalogSeeder` включает вид спорта в детерминированный ключ.
- `REQ-CATALOG-001` и `docs/glossary/catalog.md` обновлены: событие имеет
  `FixtureId`, `sport`, лигу (может отсутствовать), дату и команды `TeamId`.
- Совместимость: `catalog-v1` расширен обязательным полем `sport`; старые
  снимки без него требуют обновления.

## Где реализовано/обеспечено
- `src/main/kotlin/com/example/doer/catalog/CatalogModels.kt` — `CatalogEvent.sport`,
  nullable `leagueCode`, `EventQuery.sport`/`leagueCode?`.
- `src/main/kotlin/com/example/doer/catalog/CatalogRegistry.kt` — `EventKey` с
  `sport`, `findEvent(sport, leagueCode?, ...)`.
- `src/main/kotlin/com/example/doer/catalog/internal/application/CatalogService.kt` —
  сопоставление с фильтром по виду спорта и nullable лиге.
- `src/main/kotlin/com/example/doer/catalog/CatalogApi.kt` — `resolve(sport, leagueCode?, ...)`.
- `src/main/kotlin/com/example/doer/catalog/CatalogNormalizer.kt` —
  `normalizeOptional`.
- `src/main/kotlin/com/example/doer/catalog/internal/adapter/outbound/json/CatalogSnapshotJson.kt` —
  `sport` и nullable `league_code` в JSON.
- `src/main/kotlin/com/example/doer/feed/soccer/internal/application/LoadArchive.kt`,
  `ArchiveCatalogSeeder.kt` — `sport = soccer` и ключ с видом спорта.
- `openspec/schemas/catalog.schema.json` — `Event.sport`, nullable `league_code`.
- `openspec/specs/catalog/spec.md` — `REQ-CATALOG-001`.
- `src/test/kotlin/com/example/doer/catalog/CatalogModelsTest.kt`,
  `CatalogRegistryTest.kt`, `CatalogServiceTest.kt`, `CatalogApiTest.kt`,
  `internal/adapter/outbound/json/CatalogSnapshotJsonTest.kt`.
- `docs/03-domain-model.md`, `docs/glossary/catalog.md`.
