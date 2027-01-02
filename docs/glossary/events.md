---
id: GLOSSARY-EVENTS
status: draft
maturity: L1-outlined
updated: 2027-01-02
sources: [ADR-0029, ADR-0054, ADR-0055]
open_questions: []
---

# Глоссарий: `CAP-EVENTS` (игры)

Термины канонической идентичности событий (игр). Выделено из `CAP-CATALOG`
(`ADR-0055`).

| Термин (идентификатор) | Русский термин | Определение | Примеры значений |
|---|---|---|---|
| `Event` | Событие (игра) | Каноническое событие каталога событий: имеет канонический идентификатор `FixtureId`, явный вид спорта (`sport`), лигу или её отсутствие, дату и команды `TeamId`; уникально по (`sport`, лига, дата, команды) (`ADR-0029`, `ADR-0054`, `ADR-0055`) | `fixture_id = 18254931`, `sport = soccer`, `league_code = EPL`, `date = 2026-04-12`, `home_team_id = team-arsenal`, `away_team_id = team-chelsea`; пример без лиги: `league_code = null` |
| `FixtureId` | Идентификатор события | Общий канонический идентификатор события для `CAP-FEED`/исполнения/валидации; принадлежит `CAP-EVENTS` (`ADR-0029`, `ADR-0055`) | `fixture_id = 18254931` |

## Где реализовано/обеспечено

- `FixtureId` — `shared/Model.kt`.
- `Event` (`CatalogEvent`) и резолв событий — `catalog/CatalogModels.kt`,
  `catalog/CatalogRegistry.kt`, `catalog/internal/application/CatalogService.kt`
  до переноса в модуль `events` (`ADR-0055`).
- Требования — `openspec/specs/events/spec.md` (`REQ-EVENTS-001`).

## Открытые вопросы

Нет.
