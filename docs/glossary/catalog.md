---
id: GLOSSARY-CATALOG
status: draft
maturity: L1-outlined
updated: 2027-01-02
sources: [ADR-0029, ADR-0050, ADR-0054, ADR-0055]
open_questions: [Q-0042, Q-0062]
---

# Глоссарий: `CAP-CATALOG` (каталог)

Термины золотых записей справочника, алиасов, рынков и исходов каталога.
События (игры) и их идентичность — в `docs/glossary/events.md` (`ADR-0055`).

| Термин (идентификатор) | Русский термин | Определение | Примеры значений |
|---|---|---|---|
| `—` | Золотая запись | Эталонная запись справочника каталога (вид спорта, лига, команда, игрок) с каноническим идентификатором; внешние данные разрешаются в идентификаторы золотых записей, а при исполнении золотые идентификаторы конвертируются в идентификаторы площадки (`ADR-0055`) | вид спорта `SportId = sport-soccer`; лига `LeagueId = league-epl`; команда `TeamId = team-arsenal`; игрок `PlayerId = player-...` |
| `SportId` | Идентификатор вида спорта | Канонический идентификатор золотой записи вида спорта; цель алиаса вида `SPORT` (`ADR-0055`) | `sport-soccer`, `sport-basketball` |
| `LeagueId` | Идентификатор лиги | Канонический идентификатор золотой записи лиги; цель алиаса вида `LEAGUE` (`ADR-0055`) | `league-epl`, `league-nba` |
| `TeamId` | Идентификатор команды | Канонический идентификатор золотой записи команды; цель алиаса вида `TEAM`, алиасы и каноническое имя нормализуются к нему (`CatalogAlias`/`CatalogNormalizer`, `ADR-0029`, `ADR-0055`) | `team-arsenal`, `team-chelsea` |
| `PlayerId` | Идентификатор игрока | Канонический идентификатор золотой записи игрока; цель алиаса вида `PLAYER` (`ADR-0055`) | `player-...` |
| `Market` | Рынок | Канонический рынок. Типы рынков **зависят от площадки** (`VenueMarketMapping`: `(VenueId, venueMarketType)` → канонический рынок и полная биекция исходов; `Market` футбола — `1X2` и `OU 2.5`) (`ADR-0029`) | `X1X2`, `OU_2_5`; ключи: `soccer:1x2:ft`, `basketball:spread:ft:-3.5` |
| `Selection` | Исход | Канонический исход рынка; типы и полная биекция исходов определяются через `VenueMarketMapping` (`ADR-0029`) | `HOME`, `DRAW`, `AWAY`, `OVER`, `UNDER` |
| `CatalogAlias` | Псевдоним каталога | Нормализованная метка (`TEAM`/`LEAGUE`/`PLAYER`/`SPORT`) → идентификатор золотой записи (`TeamId`/`LeagueId`/`PlayerId`/`SportId`); конфликт меток отклоняется, не перезаписывается (`ADR-0029`, `ADR-0055`) | `kind = TEAM`, `raw_label = Arsenal` → `team-arsenal`; `kind = LEAGUE`, `raw_label = E0` → `league-epl` |

## Где реализовано/обеспечено

- `TeamId` — `shared/Model.kt`.
- `CatalogRegistry`/`CatalogService`/`CatalogSnapshotJson` — модуль `catalog`;
  `ExactMatchCatalog` заменён ими (`ADR-0029`).
- `CatalogEvent` с явным `sport` и необязательной лигой — `catalog/CatalogModels.kt`,
  `CatalogSnapshotJson`, `catalog.schema.json` (`ADR-0054`); по `ADR-0055` событие
  относится к `CAP-EVENTS` и переносится в модуль `events` отдельным change
  (см. `docs/glossary/events.md`).
- Баскетбольный каталог — `catalog.basketball` (`CAP-CATALOG`, `ADR-0050`).
- Золотые записи видов спорта/лиг/игроков и их идентификаторы
  (`SportId`/`LeagueId`/`PlayerId`) зафиксированы требованиями (`ADR-0055`);
  реализация в коде — по мере ревизии требований `CAP-CATALOG`.

## Открытые вопросы

`Q-0042` — числовые пороги нечёткого и вероятностного сопоставления
(параметры холодной конфигурации без значений по умолчанию).
`Q-0062` — граница требований сопоставления `CAP-CATALOG`/`CAP-EVENTS`.
