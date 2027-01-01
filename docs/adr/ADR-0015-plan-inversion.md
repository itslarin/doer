---
id: ADR-0015
status: accepted
maturity: L2-specified
updated: 2026-12-25
sources: [S3, STATE, AGENTS]
supersedes: []
---
# ADR-0015: инверсия порядка — сначала тонкий исполнитель

## Контекст
План S2a строил MVP-0 как «проверку гипотезы» (CATALOG+FEED+STRATEGY+VALIDATE) до
исполнительного контура. Ревизия выявила: (1) статистика почти не меняет архитектуру
исполнителя; (2) проект — система для личного пользования, исполнитель и есть продукт;
(3) 10+ сессий спеки без работающего кода против правила «waterfall-in-markdown».

## Решение
Строится тонкий сквозной скелет: все модули контура присутствуют, каждый минимален
(feed CSV, catalog-резолв, strategy-заглушка, flat staking, минимальная конституция,
paper venue, append-only ledger, report, control). Стратегии и статистика валидируются
на нём: backtest = replay того же кода решений с ClockPort и бумажной площадкой —
это структурно исключает расхождение «бэктест vs live».

## Принимаем (осознанные следствия)
- Результаты прогонов заглушки — не доказательство края (producesEvidence=false);
- живой исполнитель без доказанного края сокращает путь до live — решение
  пересмотрено `ADR-0049`: live разрешён по операционным критериям, валидация
  идёт параллельно;
- скелет пакетный/прематчевый/одноплощадочный: арбитраж H3(a) требует real-time
  и не покрывается, швы заложены (ADR-0014).

## Что не выбрасываем
Point-in-time семантика данных (REQ-FEED-005, as_of), append-only ledger
(Order/Fill/Position, ADR-0008). Правило «live только после сертификата» позднее
изменено `ADR-0049`.

## Отменяет/меняет
Меняет редакцию MVP-среза в `04-capability-map.md` (срез «MVP-0 — проверка гипотезы»
→ «тонкий исполнитель + контур валидации») и гейт кодогенерации в `AGENTS.md`
(Gate 0/1/M1).

## Где реализовано (тонкий скелет, 2026-12-25)
`catalog/CatalogApi.kt` (`ExactMatchCatalog`); `feed/` (CSV-адаптер, PIT-`InMemoryFeedStore`,
`BuildCoverageReport`, `ReplayRunner`); `strategy/StubStrategy.kt`
(`producesEvidence=false`); `staking/FlatStakingPolicy.kt`; `risk/MinimalRiskGate.kt`;
`exec/adapter/outbound/paper/PaperVenueAdapter.kt`; `ledger/adapter/outbound/jdbc/JdbcLedgerAdapter.kt`;
`shared/ReplayClock.kt`. Полноценные модули `report` и `control` — следующие срезы
(Gate 1).
