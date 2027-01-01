---
id: ADR-0050
status: accepted
maturity: L2-specified
updated: 2027-01-01
sources: [ADR-0047, ADR-0049, ADR-0029, ADR-0030, ADR-0041, Q-0053, Q-0054, Q-0055]
open_questions: [Q-0054, Q-0055]
---
# ADR-0050: Вид спорта — измерение внутри capability-модулей

## Контекст
`ADR-0047` выбрал баскетбол `MVP-0b` как параллельный срез: отдельные доменные
типы, каталог, feed-адаптер, стратегии и валидация в отдельном пакете
`com.example.doer.basketball`, четыре отдельные capability (`CAP-BASKETBALL`,
`CAP-BASKETBALL-FEED`, `CAP-BASKETBALL-STRATEGY`, `CAP-BASKETBALL-VALIDATE`) и
четыре спеки. Решение было обосновано желанием не генерализовать футбольный
домен раньше времени (п. 1 `ADR-0047`, `Q-0054`).

Практика показала, что вид спорта — это измерение системы, а не модуль
capability: пакеты верхнего уровня должны соответствовать capability-модулям
(`catalog`, `feed`, `strategy`, `validate`, ...), а баскетбол должен
присутствовать внутри них как спортивный слой. Отдельный верхнеуровневый
`basketball` нарушает это соответствие, а четыре capability `CAP-BASKETBALL*`
дублируют общие capability (`CAP-FEED`, `CAP-STRATEGY`, `CAP-VALIDATE`,
`CAP-CATALOG`) вместо того, чтобы описывать спорт как параметр.

## Рассмотренные варианты
1. **Оставить параллельный срез (`ADR-0047`)**: отдельный модуль `basketball` и
   четыре capability. Минус: вид спорта остаётся отдельным модулем, спеки и
   capability дублируются с общими; архитектурная карта закрепляет
   нежелательную границу.
2. **Вид спорта — измерение внутри capability-модулей (выбран)**: код
   распределяется по общим модулям в подпакетах `basketball`; требования
   вливаются в общие capability с признаком вида спорта; `CAP-BASKETBALL*` и
   `REQ-BASKETBALL-*` помечаются `deprecated`. Минус: миграция 14 требований и
   перенос ~25 файлов; зато одна модель capability для всех видов спорта.
3. **Общий модуль `sport` с подпакетом `basketball`**: спортивные типы и правила
   вынести в отдельный верхнеуровневый модуль `sport`, capability-модули зависят
   от него. Минус: появляется ещё один модуль вне capability-карты; для одного
   вида спорта это преждевременная абстракция.

## Решение
1. **Вид спорта — измерение, не модуль.** Пакеты верхнего уровня —
   capability-модули и общий `shared`; отдельного пакета `basketball` верхнего
   уровня нет. Спортивный слой живёт подпакетом `basketball` внутри
   capability-модуля, который он обслуживает.
2. **Размещение кода баскетбола.**
   - `shared.basketball` — спортивный словарь и чистые правила: `Period`,
     `BasketballMarketType`, `BasketballMarketKey`, `BasketballResult`,
     `BasketballBetOutcome`, `BasketballMarketOutcome`,
     `BasketballSettlementResult`, `BasketballSettlement`, `BasketballQuote`.
     Бинов, адаптеров, use case и зависимостей на другие модули нет.
   - `catalog.basketball` — каталог NBA и разрешение идентичности.
   - `feed.basketball` — адаптер архива Odds-API.io, модели/хранилище,
     coverage-отчёт и `BasketballFeedFeatureSource`.
   - `strategy.basketball` — порт стратегии, модели, конфиги, консенсусная
     входная цена, PIT-фичи и реализации стратегий.
   - `validate.basketball` — консенсусный CLV, paper-replay, отчёт и CLI.
   `BasketballFeedFeatureSource` переносится в `feed.basketball`, потому что
   `feed` уже зависит от `strategy` (архивные feature sources); обратная
   зависимость `strategy` от `feed` создала бы цикл модулей Spring Modulith.
   `BasketballQuote` как value-тип рыночной котировки находится в
   `shared.basketball` (как `Quote` футбола в `shared`), чтобы `strategy` не
   зависел от `feed`.
   Подпакеты `catalog.basketball`, `feed.basketball`, `strategy.basketball`,
   `validate.basketball` объявляются `@NamedInterface("basketball")`
   (`package-info.java`) — это явный межмодульный API спортивного слоя
   (Spring Modulith по умолчанию экспортирует только корневой пакет модуля).
   Раскладка API/реализации внутри модулей уточнена `ADR-0053`: в
   `<module>.<sport>` только публичный API, реализация — в
   `<module>.<sport>.internal`.
3. **Capability и требования.** `CAP-BASKETBALL`, `CAP-BASKETBALL-FEED`,
   `CAP-BASKETBALL-STRATEGY`, `CAP-BASKETBALL-VALIDATE` помечаются `deprecated`
   и поглощаются общими capability с признаком вида спорта:
   - `REQ-BASKETBALL-001` → `REQ-CATALOG-008` (спортивные типы и ключ),
   - `REQ-BASKETBALL-002` → `REQ-LEDGER-009` (расчёт FT и `PUSH`),
   - `REQ-BASKETBALL-003` → `REQ-CATALOG-009` (каталог NBA),
   - `REQ-BASKETBALL-FEED-001..003` → `REQ-FEED-013..015`,
   - `REQ-BASKETBALL-STRATEGY-001..005` → `REQ-STRATEGY-013..017`,
   - `REQ-BASKETBALL-VALIDATE-001..003` → `REQ-VALIDATE-015..017`.
   Старые требования и спеки `basketball*` не удаляются: помечаются
   `deprecated` со ссылкой на новые ID; номера не переиспользуются. Общие
   требования сохраняют спортивный признак в тексте («вид спорта: basketball»).
4. **Границы, которые не меняются.** Денежно-рисковый контур, `MarketKey` как
   спортивно-нейтральный seam (`Q-0053`), `LedgerPort`, `RiskPort`,
   `StakingPolicy`, `PolicyCertificate`/`GateM1` не меняются по существу.
   Баскетбольная валидация остаётся исследовательской (`research_only=true`,
   `gate_m1_evidence=false`, `certificate=null`), live-адаптеры не добавляются
   (`ADR-0049`). `Q-0054` (генерализация) и `Q-0055` (периоды/четвертные линии)
   остаются открытыми.
5. **Схемы и форматы.** Имена форматов (`basketball-coverage-report-v1`,
   `basketball-strategy-config-v1`, `basketball-totals-strategy-config-v1`,
   `basketball-validation-report-v1`) и файлы `openspec/schemas/basketball-*.schema.json`
   не переименовываются: это контракты данных вида спорта, а не пакеты кода.
6. **Порядок изменения.** Сначала ADR и дельты спек, затем перенос кода
   (тесты и `ModularityTest` подтверждают, что границы модулей и поведение не
   изменились).

## Следствия
- Пакеты верхнего уровня: `shared`, `catalog`, `feed`, `strategy`, `staking`,
  `risk`, `exec`, `ledger`, `control`, `report`, `validate` (11 модулей).
- `docs/architecture.md` и `04-capability-map.md` отражают спорт как
  измерение; `docs/glossary/_index.md` вводит термин `Sport` (вид спорта).
- `shared` расширяет правило: допускаются чистые спортивные типы и правила
  (`shared.<sport>`) без бинов, use case и адаптеров; правило `shared`
  проверяется ArchUnit-тестом.
- Пакетная структура открыта для следующего вида спорта без нового
  capability-модуля и без изменения денежного контура.

## Компромиссы
- `shared.basketball` содержит чистые правила расчёта (`BasketballSettlement`),
  а не только типы; это осознанное расширение словаря `shared`, ограниченное
  запретом бинов/адаптеров/зависимостей на другие модули.
- Требования баскетбола теперь находятся внутри общих спек `catalog`, `feed`,
  `strategy`, `validate`, `ledger`; поиск только баскетбольных требований идёт
  по признаку вида спорта и по `REQ-*` ID.
- Перенос кода не меняет поведение и форматы отчётов; старые пути пакетов в
  комментариях/документации обновляются.

## Открытые вопросы
- `Q-0054` — что генерализовать после первого сквозного прогона `MVP-0b`
  (deferred; структура спорт-измерения уже введена этим ADR).
- `Q-0055` — расширение на H1/Q1–Q4 и четвертные линии/`HALF_WIN`/`HALF_LOSS`
  (deferred).

## Где реализовано/обеспечено
- Код баскетбола распределён по подпакетам: `shared.basketball`
  (`BasketballModels.kt`, `BasketballQuote.kt`), `catalog.basketball`,
  `feed.basketball`, `strategy.basketball`, `validate.basketball`.
- Спеки: `openspec/specs/catalog/spec.md` (`REQ-CATALOG-008`, `REQ-CATALOG-009`),
  `feed/spec.md` (`REQ-FEED-013..015`), `strategy/spec.md`
  (`REQ-STRATEGY-013..017`), `validate/spec.md` (`REQ-VALIDATE-015..017`),
  `ledger/spec.md` (`REQ-LEDGER-009`); старые `basketball*/spec.md` помечены
  `deprecated`.
- `src/test/kotlin/com/example/doer/ModularityTest.kt` — границы модулей и
  правило `shared` (ArchUnit).
- `docs/architecture.md`, `docs/04-capability-map.md`, `docs/glossary/_index.md`,
  `docs/01-scope.md`, `docs/STATE.md`.
