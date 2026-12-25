# add-catalog

## Why
`CAP-CATALOG` — MVP-0 владелец идентичности `Event`/`Market`/`Selection`, алиасов и
venue-specific типов рынков, но в репозитории есть только `ExactMatchCatalog` тонкого
скелета: нет контракта алиасов, типов рынков площадок, fuzzy/probabilistic
сопоставления и явного карантина при неуверенности (`R-08`). `CAP-FEED` уже не
подставляет своё сопоставление (`REQ-FEED-006`), но без полного контракта каталога
будущие `CAP-INTAKE`/дедуп и `CAP-STRATEGY` не имеют канонической идентичности.

## What Changes
- Каноническая идентичность события: `Event` (`FixtureId`, лига, дата, домашняя и
  гостевая команды `TeamId`), уникальность канонического события; `CAP-CATALOG`
  владеет идентичностью и не владеет ценами/результатами.
- Алиасы команд и лиг: нормализованные метки, несколько алиасов на сущность,
  конфликт алиасов отклоняется/не разрешается молча; канонические имена резолвятся
  напрямую.
- Venue-specific типы рынков: отображение `(VenueId, venue_market_type)` на
  канонический `Market` и полную биекцию исходов `Selection`; неполное/конфликтующее
  отображение не принимается; MVP-0 — только 1X2 и OU_2.5.
- Примитивы сопоставления: нормализация и порядок «точно → алиас → fuzzy →
  вероятностно» с типизированным результатом `Resolved`/`Ambiguous`/`NotFound`;
  неоднозначность и отсутствие уверенности уходят в карантин, а не разрешаются
  произвольным выбором (`R-08`).
- Пороги fuzzy/probabilistic — параметры cold-конфигурации (`Q-0042`, без дефолта);
  без значения шаг не применяется (fail closed), в тестах задаются явно.
- Машиночитаемый снимок справочника `catalog-v1` (JSON Schema), детерминированный
  JSON-кодек; граница с `CAP-FEED` (`REQ-FEED-006`): неразрешённая идентичность —
  карантин FEED, без собственного сопоставления.

## Capabilities
### New Capabilities
- `catalog`: идентичность `Event`/`Market`/`Selection`, алиасы, venue-specific типы
  рынков, примитивы сопоставления и карантин при неуверенности.

### Modified Capabilities
- нет (поведение существующих capability не меняется; `REQ-FEED-006` сохраняется).

## Impact
- Спецификации: новая `openspec/specs/catalog/spec.md` (дельта в этом change).
- Документы: `ADR-0029`, `docs/02-glossary.md` (`TeamId`, `Event`, алиасы,
  `MarketDefinition`), `docs/03-domain-model.md`, `docs/04-capability-map.md`,
  `docs/questions.md` (`Q-0042`), `docs/STATE.md`, сессия 33.
- Код: `catalog` (типы идентичности/алиасов/рынков, `CatalogService`/`CatalogRegistry`,
  примитивы сопоставления, `CatalogSnapshotJson`), `shared` (`TeamId`), обновление
  `CatalogApi`/`ExactMatchCatalog` и вызова `LoadArchive` в `feed`; тесты unit +
  совместимость с `ReplaySmokeIT`.
- Вне среза: `CAP-INTAKE`/`CAP-CATALOG` оператор/TTL (`Q-0004`, `Q-0007`, `Q-0019`),
  `CAP-STRATEGY`, `CAP-DETECT`; числовые значения `Q-0042`; азиатский хендикап;
  live (`ADR-0013`), Gate M1 не меняется.
