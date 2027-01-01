---
id: ADR-0014
status: accepted
maturity: L1-outlined
updated: 2027-01-01
sources: [RES-01, ADR-0021, ADR-0025]
supersedes: []
---
# ADR-0014: мультиплощадочные швы без реализации

## Контекст
Скелет одноплощадочный и пакетный, но будущий арбитраж (H3a) и line shopping (H3b)
требуют мульти venue-архитектуры. Переделка схем и контрактов постфактум дорога;
сами подсистемы (real-time, saga, глубина стакана) преждевременны.

## Решение
В контракты скелета заложены швы, реализация отложена:
- `VenueId` в заявках, событиях ledger и балансах; котировки несут источник
  `BookmakerId` (`ADR-0021`);
- `BundleId` у решения: одиночная ставка = bundle из одной ноги, арбитраж = N;
- `available(venue)` — баланс по площадкам, не единый пул;
- `Exposure(net, gross)` — арбитраж хеджирован: net ≈ 0 при ненулевом риске ноги;
- асинхронная семантика `VenuePort.place` (handle + cancel, не «исполнено»);
- `ClockPort` — replay-часы vs wall-clock один интерфейс;
- `FeeModel` портом (нулевая реализация в текущем контуре) — арбитраж определяется комиссиями;
- `PricePort.latest` отдельно от `HistoryPort`.

## Принимаем
Швы снижают стоимость переделки, но не делают арбитраж поддерживаемым: тяжёлая часть
— операционка (время жизни окна, лимиты, фрагментация средств, правила площадок),
и арбитражные площадки часто конфликтуют с фильтром «без KYC, в долгую».
Line shopping (H3b) становится доступен раньше арбитража — через те же швы
(`BookmakerId`/`VenueId` + `PricePort.latest`).

## Уточнение ADR-0021 (2026-12-25): источник котировки
`Q-0037` развёл источник котировки и площадку исполнения: источник котировки —
`BookmakerId` (`Quote.bookmakerId`, `PricePort.latest(bookmakerId, ...)`),
`VenueId` остаётся у исполнения, заявок, ledger и балансов. Агрегаты архива
(`MARKET_AVG`, `MARKET_MAX`) — источники котировок, не площадки исполнения.

## Где реализовано
`shared/Model.kt`, `feed/PricePort.kt`, `feed/soccer/internal/application/HistoryPort.kt`, `exec/VenuePort.kt`,
`ledger/LedgerPort.kt` — порты записаны 2026-12-14; разделение `BookmakerId`/`VenueId`
— 2026-12-25 (`ADR-0021`). Швы реализованы: `shared/ReplayClock.kt` (replay-часы),
`exec/FeeModel.kt` (`ZeroFeeModel`), `exec/internal/adapter/outbound/paper/PaperVenueAdapter.kt`
(асинхронный seam `place → view → cancel`, paper), `exec/OrderReservationService.kt`
(check-and-reserve под локом якоря счёта, `ADR-0025`). Уточнение `ADR-0025`
(2026-12-25): до появления второй площадки `available(venue) = Bankroll − суммарный
Reserved счёта` (единый пул); `reserved(venue)` и `VenueId` сохраняют шов,
per-venue субсчета `allocated(venue) − reserved(venue)` — отдельное решение позже.
