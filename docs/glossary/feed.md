---
id: GLOSSARY-FEED
status: draft
maturity: L1-outlined
updated: 2027-01-01
sources: [ADR-0021, ADR-0024, ADR-0030, ADR-0041, ADR-0047, ADR-0050, ADR-0051]
open_questions: [Q-0046, Q-0057]
---

# Глоссарий: `CAP-FEED` (рыночные данные и архив)

Термины потоков котировок, рыночных линий и результатов.

| Термин (идентификатор) | Русский термин | Определение | Примеры значений |
|---|---|---|---|
| `PriceQuote` | Котировка | Снимок коэффициента: заявленная, наблюдаемая или исполненная; содержит источник `BookmakerId` | `market = 1X2`, `selection = HOME`, `bookmaker = PINNACLE`, `snapshot = CLOSING`, `decimal_odds = 2.15`, `as_of = 2026-04-12T14:00:00Z` |
| `MarketLine` | Рыночная линия | Снимок рыночной линии одного букмекера (`LineMarket`: `X1X2`/`AH`/`OU`): полный набор исходов, линия `AH`/`OU`, время исполнения `at` и источник `BookmakerId`; отдаётся портом `MarketLinePort` (`latest`/`history`), `asOf` — время исполнимой линии, без `observedAt` (`ADR-0041`) | `BookmakerId = PINNACLE`, `LineMarket = OU`, `at = 2026-04-12T14:00:00Z`, линия `2.5`, исходы `OVER`/`UNDER` |
| `Result` | Результат | Исход события. Определяется и для событий, на которые не ставили | `status = FINISHED`, `goals_home = 2`, `goals_away = 1`, `outcome_1x2 = HOME`, `outcome_ou_2_5 = UNDER` |
| `Bookmaker` | Букмекер | Источник котировки: букмекер, биржа или агрегат архива (`PINNACLE`, `MARKET_AVG`, `MARKET_MAX`). Идентифицируется `BookmakerId`; не равен `Venue` исполнения (`ADR-0021`) | `PINNACLE`, `MARKET_AVG`, `MARKET_MAX`, `B365` |

## Где реализовано/обеспечено

- Общие контракты: `PricePort`, `MarketLinePort`, `QuarantineSink`,
  HTTP-контроллер линий — модуль `feed`.
- Футбольный архив и признаки на момент времени (`PIT`, point-in-time):
  `feed.soccer` — `feed/soccer/internal/application/ArchiveFeatureSource.kt`,
  `feed/soccer/internal/application/ArchiveTotalsFeatureSource.kt`
  (`ADR-0030`).
- Баскетбольный архив NBA: `feed.basketball` — `BasketballArchiveLoader`,
  `BasketballFeedFeatureSource` (`ADR-0047`, `ADR-0050`).

## Открытые вопросы

`Q-0046` — объём прав и условия первоисточников архива; `Q-0057` — конкретные
live-площадки и API сбора линий.
