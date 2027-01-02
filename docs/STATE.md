---
id: STATE
updated: 2027-01-02
---

# Где мы

**Вектор (`ADR-0049`, 2027-01-01):** live-робот — (1) сбор линий, (2) сбор
сигналов, (3) транзакции при прохождении критериев. Валидация, бэктесты и
гипотезы идут параллельно и не блокируют live.

## Что уже есть

- **Скелет контура (paper/архив):** модули `shared`, `catalog`, `feed`,
  `strategy`, `risk`, `staking`, `exec`, `ledger`, `control`, `report`,
  `validate` (+ `validate.hypothesis`; спортивные слои — подпакеты
  `*.soccer` и `*.basketball` внутри `shared`/`catalog`/`feed`/`strategy`/
  `validate`, `ADR-0050`, `ADR-0051`; API модулей — в корне, реализация — в
  `internal`, `ADR-0053`). Реализованы: единый risk-контроль и
  конституция счёта, per-account `StakingPolicy`, append-only ledger,
  check-and-reserve, роли/открытие счетов, отчётность, replay-исполнитель и
  исследовательский слой гипотез.
- **Спексы:** 11 действующих capability в `openspec/specs/` (`catalog`,
  `events`, `control`, `exec`, `feed`, `ledger`, `report`, `risk`, `staking`,
  `strategy`, `validate`); баскетбольные требования влиты в общие capability
  (`ADR-0050`), 4 старые `basketball*` спеки помечены `deprecated`.
  Канонические JSON-схемы — в `openspec/schemas/`.
- **Ревизия `CAP-CATALOG` / `CAP-EVENTS` (`ADR-0055`, 2027-01-02):** каталог
  разделён на справочник золотых записей (`CAP-CATALOG`) и события/игры
  (`CAP-EVENTS`); `REQ-CATALOG-001` помечен `deprecated` → `REQ-EVENTS-001`,
  `REQ-CATALOG-002` расширен до алиасов `TEAM|LEAGUE|PLAYER|SPORT`. Код событий
  пока остаётся в `catalog` (перенос в модуль `events` — отдельный change);
  ревизия требований `CAP-CATALOG` остановлена на `REQ-CATALOG-004` (`Q-0062`).
- **Данные и прогоны:** `data/archive/` (футбол), `data/archive-movement/`
  (линии), `data/basketball/` (NBA 2025-26, CC BY 4.0), `data/runs/`,
  `data/basketball/runs/`, `data/hypotheses/`.
- **Граница live:** live-адаптеров и live-режима в коде ещё нет (`Mode` —
  только `PAPER`); `ADR-0049` разрешает их добавить. Конкретные площадки/API и
  критерии допуска не выбраны (`Q-0057`, `Q-0058`).
- **Исследование:** `docs/research/results-ledger.md` — все проверки дали
  отрицательный ROI/CLV; найденного края нет. Результаты не блокируют live.
- **Глоссарий:** `docs/glossary/_index.md` — общая часть, формат и оглавление;
  термины по модулям — `docs/glossary/<module>.md` (термин, русский термин,
  определение на русском).

## Приоритетный контур

1. **Live feed / сбор линий** — адаптер линий выбранной площадки поверх
   `MarketLinePort`/`CAP-FEED`.
2. **CAP-INTAKE / сбор сигналов** — приём внешних сигналов как гипотез
   (`ADR-0003`), источники и формат — `Q-0059`.
3. **Live исполнение** — `VenuePort`-адаптер площадки, критерии допуска и
   режимы live — отдельным ADR (`ADR-0049` п. 4, `Q-0058`).

Risk-контроль, лимиты/конституция счёта, staking, ledger и отчётность
переиспользуются без второго контура.

## Блокеры и открытые вопросы

- `Q-0057` — площадки/API, условия доступа, юр./KYC-допустимость.
- `Q-0058` — критерии операционного live-допуска и режимы live.
- `Q-0059` — источники и формат сигналов.
- `Q-0005`, `Q-0007`, `Q-0008`, `Q-0015`, `Q-0019`, `Q-0024` — экономика/валюта/
  TTL/дедуп/экспозиция/haircut; не выдумываются, ждут решений.
- `Q-0061` — владелец термина `BetIntent` (`strategy` или `intake`).
- `Q-0062` — граница требований сопоставления `CAP-CATALOG`/`CAP-EVENTS`
  (`REQ-CATALOG-004…007`, событийная часть `REQ-CATALOG-009`); ревизия
  `CAP-CATALOG` остановлена до решения.
- Non-goals неизменны: обход KYC, счета на третьих лиц, подмена резидентности,
  повышение ставок ради месячной суммы, пополнение банкролла.

## Следующий шаг

Продолжить ревизию `CAP-CATALOG` с `REQ-CATALOG-004` после ответа по `Q-0062`
(что из `REQ-CATALOG-004…007` и событийной части `REQ-CATALOG-009` остаётся
каталогу, что переносится в `CAP-EVENTS`); после ревизии — отдельный change
переноса событий из `catalog` в модуль `events`. Параллельно — отдельный ADR о
критериях live-допуска и выбор площадки/API (`Q-0057`, `Q-0058`), затем первый
live-адаптер сбора линий и ответы по `Q-0059` для `CAP-INTAKE`.

## Карта артефактов

| Артефакт | Где |
|---|---|
| Инварианты, домен, границы | `AGENTS.md`, `docs/00-vision.md`, `docs/01-scope.md`, `docs/glossary/_index.md` (общая часть и оглавление), `docs/glossary/*.md` (термины по модулям), `docs/03-domain-model.md` |
| Capability и NFR | `docs/04-capability-map.md`, `docs/05-nfr.md` |
| Архитектура кода (пакеты/модули) | `docs/architecture.md` |
| Решения | `docs/adr/` — 38 действующих ADR (диапазон `ADR-0001…ADR-0055`; история — в git) |
| Требования | `openspec/specs/<capability>/spec.md` |
| Контракты JSON | `openspec/schemas/*.schema.json` |
| Вопросы | `docs/questions.md` |
| Исследование | `docs/research/results-ledger.md`, `docs/research/venue-economics.md` |
| Проверка | `mvn test -DskipITs` (unit), `openspec validate --specs --strict` |
