---
id: GLOSSARY-CATALOG
status: draft
maturity: L1-outlined
updated: 2027-01-01
sources: [ADR-0029, ADR-0050, ADR-0054]
open_questions: [Q-0042]
---

# Глоссарий: `CAP-CATALOG` (каталог)

Термины идентичности событий, рынков, исходов и команд.

| Термин (идентификатор) | Русский термин | Определение | Примеры значений |
|---|---|---|---|
| `Event` | Событие | Каноническое событие каталога: имеет канонический идентификатор `FixtureId`, явный вид спорта (`sport`), лигу или её отсутствие, дату и команды `TeamId`; уникально по (`sport`, лига, дата, команды) (`ADR-0029`, `ADR-0054`) | `fixture_id = 18254931`, `sport = soccer`, `league_code = EPL`, `date = 2026-04-12`, `home_team_id = team-arsenal`, `away_team_id = team-chelsea`; пример без лиги: `league_code = null` |
| `Market` | Рынок | Канонический рынок события. Типы рынков **зависят от площадки** (`VenueMarketMapping`: `(VenueId, venueMarketType)` → канонический рынок и полная биекция исходов; `Market` футбола — `1X2` и `OU 2.5`) (`ADR-0029`) | `X1X2`, `OU_2_5`; ключи: `soccer:1x2:ft`, `basketball:spread:ft:-3.5` |
| `Selection` | Исход | Канонический исход рынка события; типы и полная биекция исходов определяются через `VenueMarketMapping` (`ADR-0029`) | `HOME`, `DRAW`, `AWAY`, `OVER`, `UNDER` |
| `TeamId` | Идентификатор команды | Канонический идентификатор команды в каталоге; алиасы и каноническое имя нормализуются к нему (`CatalogAlias`/`CatalogNormalizer`, `ADR-0029`) | `team-arsenal`, `team-chelsea` |
| `CatalogAlias` | Псевдоним каталога | Нормализованная метка (`TEAM`/`LEAGUE`) → каноническая сущность; конфликт меток отклоняется, не перезаписывается (`ADR-0029`) | `kind = TEAM`, `raw_label = Arsenal` → `team-arsenal`; `kind = LEAGUE`, `raw_label = E0` → `league-epl` |

## Где реализовано/обеспечено

- `TeamId` — `shared/Model.kt`.
- `CatalogRegistry`/`CatalogService`/`CatalogSnapshotJson` — модуль `catalog`;
  `ExactMatchCatalog` заменён ими (`ADR-0029`).
- `Event` с явным `sport` и необязательной лигой — `CatalogEvent`,
  `CatalogSnapshotJson`, `catalog.schema.json` (`ADR-0054`).
- Баскетбольный каталог — `catalog.basketball` (`CAP-CATALOG`, `ADR-0050`).

## Открытые вопросы

`Q-0042` — числовые пороги нечёткого и вероятностного сопоставления
(параметры холодной конфигурации без значений по умолчанию).
