---
id: SESSION-2026-12-25-11
status: reviewed
maturity: L2-specified
updated: 2026-12-25
sources: [STATE, add-feed, REQ-FEED-007, ADR-0013, ADR-0014, ADR-0015, Q-0026, Q-0029]
---

# 2026-12-25 · 11 — отчёт покрытия и первый replay завершённого сезона

**Цель сессии (вариант A):** закрыть `CAP-FEED` отчётом покрытия
(`BuildCoverageReport`, `CoverageReportTest`) и довести тонкий скелет до первого прогона:
`PaperVenueAdapter`, `ReplayRunner`, `FeedModuleTest`, `ReplaySmokeIT`.
**Exit:** `mvn test` зелёный; отчёт покрытия даёт долю исключённых из CLV по каждому
сезону; replay одного сезона даёт отчёт (ставки, P&L, ROI/CLV-скелет) с явной пометкой
«стратегия-заглушка, не доказательство»; `openspec validate add-feed --strict` зелёный.

## Решили

- **Отчёт покрытия (`feed/application/BuildCoverageReport.kt`, `REQ-FEED-007`):**
  `CoverageRow` по лиге × сезону × рынку × букмекеру × снимку (`matchesTotal`,
  `matchesWithQuote`, `share`, `clvEligibleShare`); `SeasonClvCoverage` по каждому сезону
  (`matchesClvEligible`, `clvEligibleShare`, `excludedFromClvShare`). Матч без Pinnacle
  closing исключается из CLV, но остаётся в покрытии (пригоден для ROI). Матчи без
  сезона попадают в строку с пустым `season` — сигнал о неполных метаданных, а не
  выдуманный сезон. В `FeedStore` добавлен `activeFixtures()`.
- **Бумажная площадка (`exec/adapter/outbound/paper/PaperVenueAdapter.kt`):** единственная
  реализация `VenuePort` в сборке (`ADR-0013`). Заявка исполняется целиком и сразу по
  лимитной `minOdds` в момент `ClockPort.now()` (полный fill); шов асинхронности сохранён
  (`place → view → cancel`), отмена на терминальное состояние — no-op. `fees` —
  `ZeroFeeModel` (`exec/FeeModel.kt`), `reportedBalance` — ноль: сверка с ledger отложена
  до `CAP-EXEC`. Частичный fill и отсутствие ликвидности в заглушке не моделируются
  (`Q-0020`, `Q-0024`).
- **Часы replay (`shared/ReplayClock.kt`):** `ClockPort` управляемый, движется только
  вперёд (`advanceTo`); ход назад — ошибка replay-контура (`ADR-0014`).
- **Компоненты заглушки (`Gate 0`, `ADR-0015`):** `StubStrategy` (`stub-always-home`,
  всегда HOME на 1X2, `producesEvidence=false`; видит только PIT-котировки),
  `FlatStakingPolicy` (1.5% `available`, параметр скелета по SCOPE), `MinimalRiskGate`
  (единый гейт: положительность ставки, площадка в `available`, `minOdds > 1.0`,
  достаточность `available`, потолок 5% от `available`; версия `minimal-v1`).
  Числа — параметры скелета, не конституция счёта (`Q-0014`).
- **Replay (`feed/adapter/inbound/replay/ReplayRunner.kt`, `ReplayReport.kt`):** прогон
  сезона тем же кодом решений, что и будущий live: feed PIT → strategy → staking →
  risk-гейт → paper venue → ledger. Момент решения — `kickoff − prematchLookbackHours`
  (PREMATCH-снимок, CLOSING ещё не виден по `REQ-FEED-005`), момент расчёта —
  `kickoff + settlementOffsetHours` (`Q-0026`, `Q-0029`); шаги слиты в хронологический
  порядок по `(at, fixtureId)`, часы двигаются вперёд. Отчёт: ставки с исходом
  (`WON`/`LOST`/`VOID`/`PENDING`), payout/profit, turnover, P&L, ROI, opening/closing
  bankroll, `ClvSkeleton` (`betsTotal`, `betsWithReference`, `referenceShare`,
  `value=null` — метрика Shin не подменяется суррогатом до `CAP-VALIDATE`).
  `notice` явно помечает прогон с `producesEvidence=false` как не-доказательство.
- **Проверенный сценарий (`E0-2425-sample.csv`, банкролл 300 000, flat 1.5%, потолок 5%):**
  ставки 4500 (WON +4500), 4432.50 (LOST −4432.50), 4501.01 (PENDING, открыта);
  turnover 8932.50, P&L 67.50, closing bankroll 295566.49, exposure 4501.01,
  reserved 0, CLV-эталон 2/3 = `0.666667`, `clv.value = null`.
- **Тесты и контур модуля:** `CoverageReportTest` (покрытие по сезонам, `clv_eligible`,
  доля исключённых), `PaperVenueAdapterTest`, `ReplayRunnerTest` (включая отказ
  risk-гейта), `FeedModuleTest` (`@ApplicationModuleTest`; standalone-контекст без БД —
  DataSource/JPA/Liquibase/Modulith-события исключены через `@TestPropertySource`),
  `ReplaySmokeIT` (Testcontainers Postgres 14.5 + Liquibase: CSV → replay → отчёт и
  сверка ledger), тест-дублёр `InMemoryLedgerPort`.
- **Документы:** `ADR-0013`, `ADR-0014` — «где обеспечено/реализовано» дополнены
  `PaperVenueAdapter`, `ReplayClock`, `ZeroFeeModel`; `STATE.md` и `tasks.md`
  (`add-feed`: 37/37) выровнены.

## Отложили

- CLV-метрика (снятие маржи Shin) и допуск по CLV — `CAP-VALIDATE` (`Q-0025`, `Q-0028`,
  `Q-0029`).
- Частичный fill, отсутствие ликвидности и проскальзывание бумажной площадки —
  `Q-0020`, `Q-0024`; сверка `reportedBalance` с ledger — `CAP-EXEC`.
- Числовые лимиты конституции счёта (`Q-0014`) и семантика свёртки исполнения до Gate 1
  (`Q-0039`).
- Хранилище производных FEED в БД (сейчас in-memory; сырьё — на диске).

## Следующий шаг

Архивировать `add-feed` (синхронизировать `openspec/specs/feed/spec.md`) и выбрать
следующий срез тонкого исполнителя по карте capability (`CAP-EXEC`, `CAP-RISK`,
`CAP-VALIDATE` или `CAP-REPORT`) — по `STATE.md`.

## Проверки

`mvn test` зелёный: 65 тестов surefire (10 новых); `mvn verify` — `ReplaySmokeIT` зелёный
(1 тест, Testcontainers Postgres 14.5), всего 66. `openspec validate add-feed --strict`
зелёный. Ветка `spec/s11-coverage-replay`.
