---
id: STATE
updated: 2026-12-27
---

# Где мы

**Фаза:** сессия 66 — `Q-0056` закрыт, change `add-basketball-totals-strategy`
реализован и архивирован
(`openspec/changes/archive/2026-12-27-add-basketball-totals-strategy/`):
`basketball-totals-pace-ou` — PIT-средние очки команд + нормальное
распределение тотала (только полуцелые `Totals`), консенсусная входная цена
`MARKET_AVG` (полуцелая линия с максимумом книг, среднее сырых кэфов,
`min_consensus_bookmakers`), `BasketballStrategyPort.priceSource`/`entryPrice`,
явный `basketball-totals-strategy-config-v1`; paper-прогон
`data/basketball/runs/2026-12-27T04-09-27Z/`: 626 ставок, ROI −9.23%, CLV
Shin −0.0553 / proportional −0.0554 (n=623, 3 ставки вне CLV),
`research_only=true`, `gate_m1_evidence=false`, `certificate=null` —
отрицательный результат зафиксирован, не Gate M1. `mvn clean verify` — 425
unit + 15 IT, 0 failures/errors; `openspec validate --specs --strict` — 14
passed; `Q-0056` closed (`ADR-0048`); `Q-0054`/`Q-0055` deferred; Gate M1/
Pinnacle/футбольные прогоны не ослаблены, live нет (`ADR-0013`).
Ранее: сессия 65 — change `add-mvp0b-basketball` применён и архивирован
(`openspec/changes/archive/2026-12-27-add-mvp0b-basketball/`, 30/30 задач):
общий `MarketKey`, баскетбольный домен/каталог/FT-`PUSH`, feed Odds-API.io
2025-26 (CC BY 4.0), заглушка, исследовательский CLV и paper-прогон
`data/basketball/runs/2026-12-27T03-44-37Z/` (919 ставок, ROI −6.05%,
CLV отрицательный); `Q-0051…Q-0053` closed.
Ранее: сессия 63 — discovery `MVP-0b` (`ADR-0047`): закрыты `Q-0051` (FT/push/OT),
`Q-0052` (исследовательский консенсусный CLV), `Q-0053` (`MarketKey` в
денежно-рисковом контуре и стратах); `Q-0050` closed в сессии 62 (источник
Odds-API.io 2025-26, CC BY 4.0); `ADR-0047`,
`docs/sessions/2026-12-27-63-mvp0b-rules-clv-seam.md`.
Ранее: сессия 61 — `add-pinnacle-ou-closing`
реализован и архивирован
(`openspec/changes/archive/2026-12-27-add-pinnacle-ou-closing/`, `ADR-0046`):
`PC>2.5`/`PC<2.5` из `data/archive/` маппятся в `PINNACLE/OU_2_5/CLOSING`,
`parserVersion=feed-csv-v2`, `clvEligible` для `OU_2_5`; `REQ-FEED-012`
синхронизировано в `openspec/specs/feed/spec.md` (12 требований); `Q-0049`
закрыт; `mvn clean verify` — 388 unit + 15 IT, 0 failures/errors;
`openspec validate --specs --strict` — 10 passed; активных change нет;
перепрогон totals `data/runs/2026-12-27T00-06-49Z/`: 27 966 загружено, 31 в
карантине, 17 532 ставки, turnover 23 046 670.90, P&L −1 771 795.1095
(ROI −7.69%), `REFUSED` (`CALIBRATION_FAILED` по всем 10 лигам; CLV 20 записей
отрицательные; Gate M1 не ослаблен). Ранее: сессия 60 —
`add-totals-poisson-strategy` (`ADR-0045`; totals-стратегия `totals-poisson-ou25`,
PIT-фичи голов, явный `strategy-config-v1`, `REQ-STRATEGY-011…012` (12
требований), первый прогон `2026-12-26T17-55-45Z`; `Q-0048` deferred;
`Q-0049` закрыт в сессии 61; 384 unit + 15 IT).
Ранее: сессия 59 — `add-line-http-api` (`ADR-0044`; read-only HTTP API
`/api/lines/latest`/`history`, Spring-бины `MarketLinePort` и
`ObservationSource`, `MarketLineBatchSource` чанками по 500; 364 unit + 15 IT;
`REQ-FEED-010…011`, `Q-0046` deferred); сессия 58 — `ADR-0043` отменил
требование «только новые данные» для exploratory-гипотез; сессия 57 —
`add-line-observation-source` (`ADR-0042`); сессия 56 — `add-market-line-port`
(`ADR-0041`, `Q-0045` закрыт); сессия 55 — backfill `RES-02` (`Q-0047`
закрыт). Ранее: полный исследовательский архив движения линий сохранён в
`data/archive-movement/` (`ADR-0038`, `ADR-0039`, сессии 49/50): срез 8 лиг
(23 596 матчей, 16 348 302 тика, 89 739 307 Б) + `rest/` 28 остальных турниров
(40 001 матч, 20 681 901 тик, 115 372 192 Б, все файлы < 50 MiB);
срез + `rest/` = полный набор 36 турниров / 63 597 матчей; `Q-0045`/`Q-0046`;
в `ArchiveRunCli` не интегрирован. Сессия 51: out-of-sample проверка кандидата
«away, open→1h drop ≥ 0.03» на `rest/` (`RES-02`, `spikes/line_movement_oos.py`,
протокол пре-регистрирован до прогона) — **отклонён** (`REJECT_CANDIDATE`:
ROI −7.86%, 95% CI [−13.98, −1.74], CLV −0.64%, n=1 200 / 512 матчей; база без
падения −5.97%). Ранее change `refine-archive-run` архивирован
(`2026-12-25-refine-archive-run`, `ADR-0031`): `ArchiveRunCli` поддерживает
`--seasons` (подкаталоги сезонов) и прежний `--season`, пишет
`replay-summary.json`, `validation-report.json` (`validate-report-v1`),
`coverage-report.json` (`coverage-report-v1`) и `source/`; `ArchiveRunner`
агрегирует базовый replay всех сезонов; `CoverageReportJson`
(`coverage-report-v1`); индексация `ArchiveFeatureSource`/`InMemoryFeedStore`/
`CatalogService`/`InMemoryLedger` без изменения PIT-семантики. Полный архив
(70 CSV, 10 лиг × 7 сезонов) прогнан в paper: 27 972 загружено, 25 в карантине,
21 876 ставок, turnover 17 778 715.86, P&L −1 960 647.51, Gate M1 — `REFUSED`
(`CALIBRATION_FAILED`, CLV/ROI отрицательные, sizing/stress), ~142 с при 1000
репликах; полные CSV перенесены в `data/archive/` (`ADR-0032`, сессия 41:
70 файлов, `sha256sums.txt`, README). Результаты прогонов версионируются в
`data/runs/<UTC timestamp>/` (`--runs-dir`, `ADR-0033`, сессия 42; версии
`2026-12-25T20-00-00Z`, `2026-12-25T21-00-00Z`, `2026-12-25T19-29-53Z` —
fixed-flat 1%, сессия 46, и `2026-12-25T22-54-35Z` — lower-fixed-flat 1%,
сессия 48, `run-manifest.json`,
без дублирования raw); время генерации/имя версии — системное UTC, ручной
`--generated-at` удалён (`ADR-0034`, сессия 43); `StakingPolicy` задаётся в CLI
по имени и параметрам (`--staking-policy`/`--staking-version`/`--staking-param`,
`ADR-0035`, сессия 44; манифест v2, `REQ-STRATEGY-010`); добавлена
`FixedFlatStakingPolicy` (`fixed-flat-fraction`, доля первоначального размера
счёта `initialBankroll`, `ADR-0036`, сессия 45); добавлены
`LowerFixedFlatStakingPolicy`/`UpperFixedFlatStakingPolicy`
(`lower/upper-fixed-flat-fraction`, min/max `available` и `initialBankroll`,
`ADR-0037`, сессия 47). `mvn verify` — 274 unit + 15 IT, 0 failures/errors;
`openspec validate --specs --strict` — 10 passed; активных change нет. Ранее
`add-strategy` архивирован
(`2026-12-25-add-strategy`, 11/11 задач; `ADR-0030`): основная спека `strategy`
синхронизирована (`L3-implementable`, `--specs --strict` зелёный); реализованы
`TeamFeatures`/`FixtureFeatures`/`FeatureSource`, `BaselineStrategyParams`/
`BaselineStrategyConfig`/`BaselineStrategyConfigJson` (`strategy-config-v1`),
`BaselineStrategy` (`baseline-elo-form`, 1X2, `producesEvidence=true`),
`ArchiveFeatureSource` (PIT-фичи в `feed`), `ArchiveCatalogSeeder`/
`ArchiveFeedSession`, `ArchiveRunner`/`ArchiveRunCli`, `PaperVenues`,
`InMemoryLedger`; операционный слой и тесты. Ранее `add-catalog` архивирован
(`2026-12-25-add-catalog`, 11/11 задач;
`ADR-0029`): основная спека `catalog` синхронизирована (`L3-implementable`,
`--specs --strict` зелёный), `mvn verify` — 242 unit + 15 IT, 0 failures/errors.
Реализованы `TeamId`, типы каталога, `CatalogNormalizer`,
`CatalogRegistry`, `CatalogService` (exact → alias → fuzzy → probabilistic,
`MatchingConfig`/`EventSimilarityScorer`, `Resolved`/`Ambiguous`/`NotFound`),
`CatalogSnapshotJson` (`catalog-v1`), интеграция `LoadArchive` с карантином
`IDENTITY_UNRESOLVED`; `ExactMatchCatalog` удалён. Ранее `add-report` архивирован
(`2026-12-25-add-report`, 13/13 задач;
`ADR-0028`): основная спека `report` синхронизирована (`L3-implementable`,
`--specs --strict` зелёный), `mvn verify` — 218 unit + 15 IT, 0 failures/errors.
Реализованы `AccountReport`/`AccountReportJson` (`account-report-v1`,
`account-report-summary-v1`), метрики из Ledger своего счёта
(`AccountMetricsCalculator`: реализованный P&L, оборот/ROI, просадка, объёмный
fill rate, `auto_resolution_share=null` без intake, касания=0), M4 по полным
UTC-месяцам, M1 из своего `AccountM1Evidence`, справочная сводка
(`referenceOnly=true`, `admissionBasis=false`), append-only track record
(`TrackRecordRecord`/`TrackRecordStore`/`JdbcTrackRecordStore`, миграция
`report/2026-12-26-track-record.sql`), публичный `ledger/LedgerProjections`.
Ранее `add-risk-staking`
архивирован (`2026-12-25-add-risk-staking`), 14/14 задач:
спеки `risk`, `staking` и `control` (`REQ-CONTROL-001…002`) синхронизированы в
`openspec/specs/` (`L3-implementable`). Срез
`CAP-RISK`/`CAP-STAKING` + `CAP-CONTROL` реализован полностью: `ADR-0027` — канонические
`PolicyTriple`/`PolicyCertificate`/`Stratum`/`CertificateAdmission`,
`RiskConstitution`/`RiskContext`/`AccountRiskGate` + JSON/JDBC-хранилище,
per-account `StakingPolicy` + резолвер/фабрика, append-only версии конфигурации с
классификацией и задержкой (`Q-0041` deferred), синхронизация `configureAccount` с
типовыми хранилищами, статус счёта/стоп-старт с `ACCOUNT_STOPPED`, активная проверка
`AccountAdmissionService`; миграции `risk`/`staking`/`control` на чистом Postgres.
Ранее: `add-feed` архивирован (`2026-12-25-add-feed`), `add-validate` архивирован
(`2026-12-25-add-validate`); основные спеки — `openspec/specs/feed/spec.md` и
`openspec/specs/validate/spec.md` (по 7 требований, `--strict` зелёная). Срез
`CAP-VALIDATE` реализован полностью: change `add-validate` — все 4 артефакта
(`proposal`, `specs/validate/spec.md` — 7 требований, `design.md` +
`design/validate-report.schema.json`, `tasks.md` — 21/21) перенесены в
`openspec/changes/archive/2026-12-25-add-validate/`. Gate 1 `CAP-VALIDATE` пройден: спека
`L3-implementable`, блокирующих `Q` нет, у каждого требования сценарии и источник,
контракт отчёта машиночитаем. Решения по `Q-0025`, `Q-0028`, `Q-0029`, `Q-0040`
зафиксированы в `ADR-0024`; реализованы все срезы `add-validate` (задачи 1.1–8.2):
контракт `ValidationModels` и детерминированный `ValidationReportJson`,
`kickoff_time_missing` и per-market `clvEligible`, `MarginRemoval`/`ClvCalculator`,
`ClusterBootstrap`, `Strata`/Holm, `Calibration`, `RunSensitivity` (сетки
lookback/offset, `LEAK_SUSPECTED`, чувствительность без `kickoff_time_missing`),
PIT результата по offset и `LoadArchive.reparse` с lookback; `ValidationReportBuilder`
(калибровка, CLV/ROI по стратам, покрытие по сезону×рынку, исключённые из CLV остаются
в ROI, ограниченный сезон не единственное основание), `RunValidation` (оркестрация
replay → чувствительность → отчёт, `producesEvidence=false` → `NOT_EVIDENCE`),
`GateM1` (OOS, Holm/CI по обоим методам, ROI ≥ 2% net, отказы с кодами и числами,
`LEAK_SUSPECTED`, покрытие, пороги конституции), `SizingStress` (Monte Carlo /
кластерный bootstrap по событиям, `P(ruin)`, `P(drawdown > X)`, `max_required_stake`,
`CVaR`, сценарии ROI=0 и ROI=−2% на общих репликах, порог просадки из конституции;
в paper — отчётный порог), включение сайзинга/стресса в отчёт и `GateM1`
(`SIZING_THRESHOLD_EXCEEDED`/`STRESS_FAILED`); `PolicyTriple`/`isValidFor` и
`ConstitutionThresholds` (Q-0014 — параметр, в paper не обязателен);
`BuildCoverageReport.seasonMarketClv`.

Модель множества счетов зафиксирована (`ADR-0017`, `add-accounts`): счёт — изолированный
закрытый банкролл, словарь/порты/схема переведены в разрез счёта. `Q-0037` закрыт
(`ADR-0021`): источник котировки — `BookmakerId`, `VenueId` — площадка исполнения.
Роли/доступ (`ADR-0022`) и журнал открытий (`ADR-0023`, `ADR-0026`) зафиксированы:
количественных барьеров открытия нет (`Q-0038` закрыт `ADR-0026`, `R-12` — принятый
риск).

Строится тонкий сквозной скелет: порты и доменный словарь в коде, схема БД (Liquibase) —
первый срез. Ledger-адаптер поверх схемы реализован (append под `FOR UPDATE` якоря счёта
с `commit_seq`, fold проекций по `accountId`); миграции проверены на чистом Postgres
(Testcontainers). Семантика свёртки исполнения зафиксирована `ADR-0025` (`Q-0039`),
check-and-reserve — одна транзакция под локом якоря счёта (`Q-0022`).

Срез данных: `ExactMatchCatalog`; `CsvFeedAdapter` (схемы `BB_2015_2019`/`AVG_2019_PLUS`,
1X2 и OU_2_5, PREMATCH/CLOSING, Pinnacle closing), `SourceFileStore` (sha256 и версии),
`LoadArchive` (резолв через CATALOG, карантин, идемпотентность, повторный разбор),
`InMemoryFeedStore` (`PricePort`/`HistoryPort`, PIT). Время архива — `Europe/London`,
пустой `Time` — консервативно 23:59 (`ADR-0024`, `Q-0040` закрыт). Отчёт покрытия
`BuildCoverageReport` (`CoverageRow`, `clv_eligible`, доля исключённых из CLV по сезону)
и первый replay завершённого сезона: `PaperVenueAdapter` (paper, полный fill по
`minOdds`, нулевые комиссии), `StubStrategy` (`producesEvidence=false`),
`FlatStakingPolicy`, `MinimalRiskGate`, `ReplayClock`, `ReplayRunner`/`ReplayReport`
(ставки, P&L, ROI/CLV-скелет, пометка «не доказательство»), `ReplaySmokeIT` на Postgres.
CLV-метрика (Shin + proportional), отчёт валидации, gate M1 и `PolicyCertificate`,
сайзинг/стресс и закрытие среза — реализованы в `add-validate` (все задачи 1.1–8.2).

**`add-accounts` архивирован (`2026-12-25-add-accounts`):** 35/35 задач, все 6 дельт
(`control`, `exec`, `ledger`, `report`, `risk`, `staking`) синхронизированы в
`openspec/specs/` (8 основных спек, `--strict` зелёный); добавлен `design.md`.
Реализованы: модель множества счетов и ledger в разрезе счёта; `User`/
`AccountMembership` (`OWNER`/`WORK`/`VIEW`, ровно один `OWNER`), `ACCOUNT_OPEN` вне
доменной модели; роли/барьеры/журнал открытий/отчёт (`CAP-CONTROL`/`CAP-REPORT`);
семантика свёртки исполнения `ADR-0025` (`filled` — инкремент, переходы резерва,
единый пул `Available`, `Exposure.net = gross`) и атомарный check-and-reserve
(`LedgerPort.inAccountTransaction` + `exec.OrderReservationService`, `Q-0022`);
`OrderRequest.orderId`; replay идёт через тот же reservation-путь. Миграции
`ledger/2026-12-18-accounts.sql`, `control/2026-12-25-control.sql`.
Детектор холодного состояния ждёт `Q-0011`; отложенное
ослабление параметров — `REQ-CONTROL-001`/`REQ-CONTROL-002`.

**`remove-account-opening-barriers` архивирован (`2026-12-25-remove-account-opening-barriers`):**
`Q-0038` закрыт `ADR-0026` (вариант A): количественные барьеры открытия (`max_openings`,
`opening_window`, `min_interval`, `post_stop_delay`, `min_genesis_amount`) и холодная
конфигурация барьеров отменены; `R-12` принят как осознанный риск; сохраняются право
`ACCOUNT_OPEN`, холодная операция и журнал открытий (`AccountOpeningRules` вместо
`OpeningBarriers`; в схеме нет `opening_barrier_config` и колонок параметров в
`account_opening`; `related_stopped_account_id` остаётся для аудита). Дельта `control`
(`REQ-CONTROL-005`, `REQ-CONTROL-006`) и `report` (`REQ-REPORT-004`) синхронизированы
в основные спеки.

**Продукт:** автономная система ставок на события. Защита = полнота делегирования.
**Режим:** AL-1 paper. Реальные деньги под gate M1; live-адаптеры физически вне сборки (`ADR-0013`).
**Стек:** Kotlin + Spring Boot 4 + Modulith, Postgres, Liquibase. Тест границ зелёный.

## Зрелость артефактов
| Артефакт | Статус | Maturity |
|---|---|---|
| `00-vision.md` | draft | L1 |
| `01-scope.md` | draft | L1 |
| `02-glossary.md` | draft | L1 |
| `03-domain-model.md` | draft | L1 |
| `journeys/J-01…J-08` | draft | L1 |
| `04-capability-map.md` | draft | L1 |
| `05-nfr.md` | draft | L1 (числа ждут Q-0005, Q-0014 и др.) |
| `research/venue-economics.md` | accepted | L2 |
| `research/line-movement-oos.md` (`RES-02`) | reviewed (отрицательный OOS-результат; кандидат отклонён) | L2 |
| `openspec/specs/feed/spec.md` | accepted (12 требований: `REQ-FEED-001…007` — `add-feed` архивирован 2026-12-25; `REQ-FEED-008…009` — `add-market-line-port`, `REQ-FEED-010…011` — `add-line-http-api`, `REQ-FEED-012` — `add-pinnacle-ou-closing`, синхронизированы 2026-12-26/27) | **L3-implementable** |
| `openspec/changes/archive/2026-12-25-add-feed/` | archived (37/37 задач; delta и design сохранены) | L2 |
| `openspec/changes/archive/2026-12-26-add-market-line-port/` | archived (порт `MarketLinePort`, `ParquetMarketLineAdapter`, `REQ-FEED-008…009`, `ADR-0041`; 352 unit + 15 IT) | **L3-implementable** |
| `openspec/changes/archive/2026-12-26-add-line-http-api/` | archived (HTTP API линий, Spring wiring, `MarketLineBatchSource`, `REQ-FEED-010…011`, `ADR-0044`; 364 unit + 15 IT) | **L3-implementable** |
| `openspec/changes/archive/2026-12-26-add-totals-poisson-strategy/` | archived (totals-стратегия `totals-poisson-ou25`, PIT-фичи голов, totals-конфиг/схема, `REQ-STRATEGY-011…012`, `ADR-0045`, первый прогон `2026-12-26T17-55-45Z`; 384 unit + 15 IT) | **L3-implementable** |
| `openspec/changes/archive/2026-12-27-add-pinnacle-ou-closing/` | archived (маппинг `PC>2.5`/`PC<2.5` → Pinnacle closing `OU_2_5`, `feed-csv-v2`, `REQ-FEED-012`, `ADR-0046`, `Q-0049` closed, перепрогон `2026-12-27T00-06-49Z`; 388 unit + 15 IT) | **L3-implementable** |
| `openspec/changes/archive/2026-12-27-add-mvp0b-basketball/` | archived (30/30 задач; proposal, design, tasks, 6 JSON schema, дельты `risk`/`ledger`/`validate`, 4 новые capability; Gate 1 сессии 64, реализация/архивация сессии 65) | **L3-implementable** |
| `openspec/changes/archive/2026-12-27-add-basketball-totals-strategy/` | archived (8/8 задач; стратегия `basketball-totals-pace-ou`, консенсус `MARKET_AVG`, `REQ-BASKETBALL-STRATEGY-001` MODIFIED + `003…005` ADDED, `ADR-0048`, `Q-0056` closed, прогон `2026-12-27T04-09-27Z`; 425 unit + 15 IT) | **L3-implementable** |
| `openspec/specs/basketball|basketball-feed|basketball-strategy|basketball-validate/spec.md` | accepted (`REQ-BASKETBALL-001…003`, `REQ-BASKETBALL-FEED-001…003`, `REQ-BASKETBALL-STRATEGY-001…005`, `REQ-BASKETBALL-VALIDATE-001…003`); `risk`/`ledger`/`validate` — `REQ-RISK-004`/`REQ-LEDGER-008`/`REQ-VALIDATE-014`; `openspec validate --specs --strict` — 14 passed | **L3-implementable** |
| `data/basketball/` | Odds-API.io 2025-26 v1.1.0 (CC BY 4.0, `README.md`, `ATTRIBUTION.md`, `sha256sums.txt`, неизменённые CSV; `ADR-0047`); `runs/2026-12-27T03-44-37Z/` — заглушка (919 ставок, ROI −6.05%); `runs/2026-12-27T04-09-27Z/` — `basketball-totals-pace-ou` (626 ставок, ROI −9.23%, CLV −0.0553/−0.0554); оба исследовательские, `gate_m1_evidence=false` | L3 (сырьё/результаты) |
| код: `basketball` (`domain`, `catalog`, `feed`, `strategy`, `validate`), общий `MarketKey` | реализовано; `MarketKey` в `shared`/`risk`/`ledger`/`validate`; `basketball/domain` (ключ, FT/`PUSH`, `BasketballResult`), `basketball/catalog` (`BasketballCatalog`), `basketball/feed` (`BasketballArchiveLoader`, `BasketballFeedStore`, покрытие/`Json`), `basketball/strategy` (порт/конфиги/заглушка, `BasketballTotalsPaceStrategy`, `BasketballFeedFeatureSource`, `BasketballConsensusTotalsSelector`, `BasketballStrategyConfigs`), `basketball/validate` (margin removal, консенсусный CLV, `BasketballReplayRunner` с `priceSource`/`entryPrice`, `BasketballArchiveRunner`/`Cli`, отчёты/`Json`) | **L3-implementable** |
| `openspec/specs/validate/spec.md` | accepted (14 требований: `REQ-VALIDATE-001…007` — `add-validate` архивирован 2026-12-25; `REQ-VALIDATE-008…011` — `add-hypothesis-evaluation`, `REQ-VALIDATE-012…013` — `add-line-observation-source`, синхронизированы 2026-12-26; `REQ-VALIDATE-014` — `add-mvp0b-basketball`, сессия 65) | **L3-implementable** |
| `openspec/changes/archive/2026-12-26-add-hypothesis-evaluation/` | archived (15/15 задач; спека `validate` `REQ-VALIDATE-008…011`, `design.md` + 2 JSON schema, `tasks.md`; `ADR-0040`) | **L3-implementable** |
| `openspec/changes/archive/2026-12-26-add-line-observation-source/` | archived (`LineObservationSource`, `ParquetLineMatchSource`, `LineDropObservationRule`, `REQ-VALIDATE-012…013`, `ADR-0042`; 359 unit + 15 IT) | **L3-implementable** |
| `openspec/changes/archive/2026-12-25-add-validate/` | archived (21/21 задач; delta и design сохранены) | **L3-implementable** |
| `openspec/specs/ledger|exec|risk|staking|control|report/spec.md` | accepted (по 6 спекам; `add-accounts`, `add-risk-staking` архивированы 2026-12-25; `report` синхронизирован сессией 30; `risk` + `REQ-RISK-004`, `ledger` + `REQ-LEDGER-008` — `add-mvp0b-basketball`, сессия 65) | **L3-implementable** (все 6) |
| `openspec/changes/archive/2026-12-25-add-accounts/` | archived (35/35 задач; delta, design и tasks сохранены) | **L3-implementable** |
| `openspec/changes/archive/2026-12-25-remove-account-opening-barriers/` | archived (delta `control`/`report`, design, tasks) | **L3-implementable** |
| `openspec/changes/archive/2026-12-25-add-risk-staking/` | archived (14/14 задач; delta `risk`/`staking`/`control`, design + 2 JSON schema, tasks) | **L3-implementable** |
| `openspec/changes/archive/2026-12-25-add-report/` | archived (13/13 задач; Gate 1 сессии 29, реализация/синхронизация сессии 30, архивация сессии 31; delta `report`, design + 2 JSON schema, tasks) | **L3-implementable** |
| `openspec/specs/catalog/spec.md` | accepted (7 требований; синхронизирована сессией 34 с change `add-catalog`) | **L3-implementable** |
| `openspec/changes/archive/2026-12-25-add-catalog/` | archived (11/11 задач; Gate 1 сессии 33, реализация/синхронизация сессии 34, архивация сессии 35; спека `catalog`, design + JSON schema, tasks) | **L3-implementable** |
| `openspec/specs/strategy/spec.md` | accepted (12 требований: `REQ-STRATEGY-001…007` — `add-strategy`, `008` — сессия 40, `009` — сессия 42, `010` — сессия 44, `011…012` — `add-totals-poisson-strategy`, сессия 60) | **L3-implementable** |
| `openspec/changes/archive/2026-12-25-add-strategy/` | archived (11/11 задач; Gate 1 сессии 37, реализация/синхронизация сессии 38, архивация сессии 39; спека `strategy`, design + JSON schema, tasks) | **L3-implementable** |
| `openspec/changes/archive/2026-12-25-refine-archive-run/` | archived (13/13 задач; proposal, дельта `strategy` `REQ-STRATEGY-008`, design + `coverage-report.schema.json`, tasks) | **L3-implementable** |
| `openspec/changes/archive/2026-12-25-add-run-history/` | archived (5/5 задач; proposal, дельта `strategy` `REQ-STRATEGY-009`, design + `run-manifest.schema.json`, tasks) | **L3-implementable** |
| `openspec/changes/archive/2026-12-25-use-system-run-time/` | archived (5/5 задач; proposal, дельта `strategy` `MODIFIED` `REQ-STRATEGY-008`/`009`, design, tasks) | **L3-implementable** |
| `openspec/changes/archive/2026-12-25-add-staking-policy-cli/` | archived (5/5 задач; proposal, дельта `strategy` `REQ-STRATEGY-010`, design + `run-manifest-v2.schema.json`, tasks) | **L3-implementable** |
| `openspec/changes/archive/2026-12-25-add-fixed-flat-staking/` | archived (5/5 задач; proposal, дельта `staking` `MODIFIED REQ-STAKING-001` + `ADDED REQ-STAKING-003`, design + `staking-policy-config.schema.json`, tasks) | **L3-implementable** |
| `openspec/changes/archive/2026-12-25-add-lower-upper-fixed-flat-staking/` | archived (5/5 задач; proposal, дельта `staking` `ADDED REQ-STAKING-004`, design + `staking-policy-config.schema.json`, tasks) | **L3-implementable** |
| `data/archive/` | архив (70 CSV football-data.co.uk, `sha256sums.txt`, `README.md`; `ADR-0032`) | L3 (сырьё) |
| `data/archive-movement/` | исследовательский архив движения линий (Kaggle v2, полный набор 36 турниров / 63 597 матчей: срез 8 лиг 2018–2026 — 5 zstd-Parquet, 23 596 матчей, 16 348 302 тика, 89 739 307 Б (`ADR-0038`); `rest/` — 28 остальных турниров, 40 001 матч, 20 681 901 тик, 115 372 192 Б (`ADR-0039`); `README.md`, `provenance.json`, `sha256sums.txt`, `rest/sha256sums.txt`, `build_slice.py` с `--complement`); читается `ParquetMarketLineAdapter` (`ADR-0041`, `REQ-FEED-008…009`) и `ParquetLineMatchSource` (`ADR-0042`) без изменения файлов | L2 (исследовательское сырьё) |
| `data/runs/` | версии результатов прогонов (6 каталогов с датой/временем, `README.md`; `ADR-0033`, системное время — `ADR-0034`, `staking_policy` — v2/`ADR-0035`, `fixed-flat-fraction` — `ADR-0036`, lower/upper — `ADR-0037`, прогоны 1% — сессии 46/48; totals `2026-12-26T17-55-45Z` — сессия 60 и `2026-12-27T00-06-49Z` — сессия 61 с Pinnacle closing, оба `REFUSED`, exploratory) | L3 (результаты) |
| `data/hypotheses/` | append-only реестр гипотез (протоколы `protocol-v<N>.json`, отчёты `eval-*.json`; `README.md`; `ADR-0040`; сырых данных нет; сессия 55 — исторический backfill `RES-02`: `res-02-line-movement/away-open-to-h1-drop-0.03/` с `protocol-v1.json` и `eval-20261226T145814Z-13f2d2cf1725.json`, `REJECT_CANDIDATE`, `gate_m1_evidence=false`, явная пометка «не машинный пересчёт»; `Q-0047` closed) | L2 (реестр гипотез) |
| `docs/adr/` | 47 файлов, ADR-0001…0047 (`ADR-0006` superseded; `ADR-0023`/`ADR-0018` частично изменены `ADR-0026`; `ADR-0030`/`ADR-0031` — `ADR-0032`; `ADR-0038` дополнен `ADR-0039`; `ADR-0045` дополнен `ADR-0046`; `ADR-0047` — баскетбольный срез `MVP-0b`: FT-only, источник Odds-API.io CC BY 4.0, расчёт FT/push, исследовательский CLV, `MarketKey`; `Q-0051…Q-0053` closed; без кода) | L1–L3 |
| код: `shared` (`SourceId`, `TeamId`, `AccountStatus`/`AccountStatusReader`), порты, `db/changelog`, `ledger`-адаптер/`LedgerFold`/`LedgerProjections`/`inAccountTransaction`/`OpenOrder`/`openOrders`, `catalog` (`Team`/`CatalogEvent`/`CatalogAlias`/`VenueMarketMapping`, `CatalogNormalizer`, `CatalogRegistry`, `CatalogService`, `CatalogSnapshotJson`, `CatalogApi`), `feed` (CSV + PIT, `LoadArchive` через `resolveEvent` и карантин `IDENTITY_UNRESOLVED`, coverage, `seasonMarketClv`, `kickoff_time_missing`, per-market `clvEligible`, `reparse` с lookback, `result` с offset, атрибуция ставки сезон/лига/вероятность/исход), `exec` (`OrderRequest.orderId`, `OrderReservationService` check-and-reserve с `RiskContext`, `PaperVenues`, paper), `risk` (`PolicyTriple`/`PolicyCertificate`/`Stratum`/`CertificateAdmission`, `AccountAdmissionService`, `RiskConstitution`/`RiskContext`, `AccountRiskGate`, `RiskConstitutionJson`, `RiskConstitutionStore`/JDBC, миграция `risk_constitution`), `staking` (`AccountStakingPolicyConfig`, `StakingPolicyConfigJson`, `StakingPolicyRegistry`/`Factory`/`StoreBackedStakingPolicyRegistry`, `StakingPolicyConfigStore`/JDBC, миграция `staking_policy_config`, `FlatStakingPolicy` с явным параметром), `control` (`User`/`AccountMembership`/роли/`AccountOpenAuthority`, `AccountOpeningRules` без количественных барьеров, `ControlService` с атомарным открытием счёта, `configureAccount`, `stopAccount`/`startAccount`, `ConfigChangeClassifier`, `AccountStatusRecord`/`AccountConfigStore`/JDBC, миграции `account_config_version`/`account_status`, `JdbcControlStore`, журнал открытий и ссылка на остановленный счёт), `report` (`AccountReport`/`AccountMetrics`/`TrackRecordModels`/`AccountReportSummary`/`TrackRecordStore`/`AutoResolutionSource`, `AccountMetricsCalculator`/`TrackRecordAggregator`/`M1Criteria`, `BuildAccountReport`/`BuildAccountReportSummary`, `AccountReportJson`, `JdbcTrackRecordStore`, миграция `track_record_entry`, строка открытия отдельно от касаний), `strategy` (`StrategyModels`/`StrategyConfig`, `BaselineStrategyParams`/`BaselineStrategyConfig`/`BaselineStrategyConfigJson`, `BaselineStrategy` `baseline-elo-form`, `TotalsStrategyModels`/`TotalsPoissonStrategy`/`TotalsPoissonStrategyConfigJson`/`StrategyConfigJson`/`StrategyJson`, `StubStrategy`), `feed` (`ArchiveFeatureSource`, `ArchiveTotalsFeatureSource`, `ArchiveCatalogSeeder`/`ArchiveCsvFile`, `ArchiveFeedSession`; CSV `ColumnMapping` с `PINNACLE/OU_2_5/CLOSING` из `PC>2.5`/`PC<2.5`, `SchemaVariants` с проверкой частичных `PC`-колонок, `FeedProperties.parserVersion=feed-csv-v2`), replay (через `OrderReservationService`), `validate` (контракт/JSON, `MarginRemoval`, `ClvCalculator`, `ClusterBootstrap`, `Strata`/Holm, `Calibration`, `RunSensitivity`, `ValidationReportBuilder`, `RunValidation`, `GateM1`, `ConstitutionThresholds`, `SizingStress`, `ArchiveRunner`/`ArchiveRunCli` с выбором стратегии по `StrategyConfig`), `validate.hypothesis` (протокол/реестр/OOS-оценка/семейная поправка/CLI гипотез, `ADR-0040`; `LineObservationSource`/`ParquetLineMatchSource`/`LineDropObservationRule`, `ADR-0042`), `feed` (`MarketLinePort`/`ParquetMarketLineAdapter`, `ADR-0041`; `MarketLineController`/`MarketLineConfiguration`/`MarketLineBatchSource`, `ADR-0044`), `ledger.InMemoryLedger` | есть, собирается, тесты проходят (включая Testcontainers Postgres) | — |

## Ключевые числа (RES-01)
27 997 матчей · маржа рынка 5.51%, Pinnacle 3.13% · sd движения линии 0.0765 ·
CLV: 225 ставок при крае 1% (vs 38 416 по ROI). Валидация только по ROI невозможна.
Покрытие Pinnacle closing: 92% в целом, 46% в сезоне 25/26 (исключается ≈54%).

## Ключевые числа архива движения линий (`ADR-0038`, `ADR-0039`)
Срез: 23 596 матчей · 8 лиг · 8 сезонов (2018/19–2025/26) · 16 348 302 тика
(1X2 4 942 616, AH 6 997 974, OU 4 407 712) · 89 739 307 Б.
`rest/`: 40 001 матч · 28 турниров · 20 681 901 тик (1X2 6 664 962, AH 8 616 778,
OU 5 400 161) · 115 372 192 Б. Итого полный набор: 36 турниров · 63 597 матчей ·
37 030 203 тика · 205 111 499 Б Parquet в репо (оригинал 303 508 007 Б) ·
4 букмекера · 3 рынка · 0 тиков после kickoff.

## Ключевые числа OOS-проверки (`RES-02`, сессия 51)
Кандидат «away, open→1h drop ≥ 0.03, h1 ∈ 1.30–1.40» на `rest/`: n = 1 200,
512 матчей, ROI −7.86% (SE 3.12%, 95% CI [−13.98, −1.74]), CLV средн. −0.64%,
entry > close 35.7%; база `1.30–1.40` без падения: n = 2 148, ROI −5.97%
(95% CI [−10.75, −1.19]). Вердикт `REJECT_CANDIDATE` (протокол зафиксирован до
прогона); результат — exploratory, не Gate M1. Backfill в реестр — сессия 55:
`data/hypotheses/res-02-line-movement/away-open-to-h1-drop-0.03/`
(`protocol-v1.json`, `eval-20261226T145814Z-13f2d2cf1725.json`; исторический
перенос, не машинный пересчёт: `roi_bootstrap` — исходный cluster-robust CI,
`raw_p` реконструировано из mean/CI, CLV Shin/proportional `null`, `in_sample`
— заглушка; `Q-0047` closed).

## Решения
| ID | Суть | Статус |
|---|---|---|
| ADR-0001…0005 | единый risk-гейт; ввод=данные; сигнал=гипотеза; асимметрия изменений; прибыль на горизонте | accepted |
| ADR-0006…0009 | глобальный закрытый конверт (superseded `ADR-0017`); StakingPolicy-плагин+сертификат; Order/Fill/Position+append-only; механизм вместо запрета | superseded / accepted |
| ADR-0010 | gate M1: CLV первична, ROI подтверждающая | accepted |
| ADR-0011 | эталонные цены backtest + execution haircut | accepted |
| ADR-0012 | снятие маржи: Shin + proportional-контроль + устойчивость знака | accepted |
| ADR-0013 | live-адаптеры физически отсутствуют в сборке | accepted (профиль `-Plive` закомментирован, артефакта нет) |
| ADR-0014 | мультиплощадочные швы (VenueId, BookmakerId для котировок, BundleId, net/gross, ClockPort, FeeModel) | accepted (реализованы в портах; `BookmakerId` — `ADR-0021`) |
| ADR-0015 | инверсия: сначала тонкий исполнитель, стратегии проверяются на нём | accepted |
| ADR-0016 | PK — uuidv7 из приложения; `commit_seq` — глобальный штамп фиксации (порядок гарантирован в потоке счёта); append под `FOR UPDATE` на якоре счёта (уточнён `ADR-0017`) | accepted |
| ADR-0017 | счёт — изолированный закрытый банкролл: свой genesis `EnvelopeOpened`, правила/сайзинг/сертификат/отчётность на счёт; запрет пополнения и переводов между счетами | accepted |
| ADR-0018 | открытие счёта после исчерпания — только холодная операция с отдельной ролью открытия (количественные барьеры отменены `ADR-0026`); произвольное число одновременно открытых счетов; исчерпание одного не останавливает другие | accepted (п. 4 изменён `ADR-0026`) |
| ADR-0019 | открытие счёта — холодная provisioning-операция вне `NFR-05`/M2; требует отдельной роли открытия, роли открытия и работы могут различаться по счетам; ролевая модель — `ADR-0022` | accepted |
| ADR-0020 | gate M1, `PolicyCertificate` и цель M4 — на счёт: у каждого счёта своя история, ожидания и критерии; доказательство и сертификат не переносятся между счетами | accepted |
| ADR-0021 | источник котировки — `BookmakerId` (`Quote.bookmakerId`, `PricePort.latest(bookmakerId)`), `VenueId` — площадка исполнения; закрывает `Q-0037` | accepted |
| ADR-0022 | роли и доступ: `User` + `Role` + `AccountMembership` (`OWNER`/`WORK`/`VIEW`), право `ACCOUNT_OPEN` — глобальное вне членства; закрывает `Q-0036` | accepted (реализовано: `CAP-CONTROL`, задачи 26–27, 31) |
| ADR-0023 | барьеры открытия счёта — проверяемый механизм + холодная конфигурация, журнал открытий отдельно от касаний; закрывает `Q-0035` | accepted (п. 2–4 заменены `ADR-0026`: количественные барьеры отменены; п. 1, 5, 6 действуют) |
| ADR-0024 | протокол `CAP-VALIDATE`: CLV/Shin+proportional, страты и кластерный bootstrap, gate M1 и `PolicyCertificate`, lookback 72 ч и offset 48 ч с сеткой 24/48/72/120, `LEAK_SUSPECTED`, покрытие Pinnacle, `Europe/London`/23:59; закрывает `Q-0025`/`Q-0028`/`Q-0029`/`Q-0040` | accepted (реализованы все задачи 1.1–8.2, 21/21) |
| ADR-0025 | семантика свёртки исполнения (`filled` — инкремент, переходы резерва/позиции, единый пул `Available(venue) = Bankroll − Reserved`, `Exposure.net = gross`) и атомарный check-and-reserve (`inAccountTransaction` + `OrderReservationService`); закрывает `Q-0039`/`Q-0022` | accepted (реализовано, `REQ-LEDGER-007`, `REQ-EXEC-003`) |
| ADR-0026 | отмена количественных барьеров открытия счёта; сохраняются право `ACCOUNT_OPEN`, холодная операция и журнал открытий; `R-12` — принятый риск; закрывает `Q-0038`, заменяет п. 2–4 `ADR-0023` и п. 4 `ADR-0018` | accepted (реализовано; `REQ-CONTROL-005`/`006`, `REQ-REPORT-004`) |
| ADR-0027 | контракты `CAP-RISK`/`CAP-STAKING`/`CAP-CONTROL`: `RiskConstitution` и `RiskContext`, per-account `StakingPolicy`, канонические `PolicyCertificate`/`CertificateAdmission`, append-only версии конфигурации с асимметрией `ADR-0004`, стоп/старт и `openOrders`; `Q-0041` (deferred) | accepted (реализовано; `REQ-RISK-001…003`, `REQ-STAKING-001…002`, `REQ-CONTROL-001…002`; change архивирован) |
| ADR-0028 | контракт `CAP-REPORT`: метрики счёта (реализованный P&L, оборот/ROI, просадка, объёмный fill rate, доля авто-разрешения `null` без intake), track record `Source`/`Strategy` append-only в разрезе счёта и версии, цель M4 и критерии M1 на счёт + справочная сводка; `Q-0007`/`Q-0008` вне контракта | accepted (реализовано, 13/13; `REQ-REPORT-001…004`; change архивирован) |
| ADR-0029 | контракт `CAP-CATALOG`: каноническая идентичность `Event`/`TeamId`, алиасы команд/лиг, venue-specific `VenueMarketMapping`, порядок exact → alias → fuzzy → probabilistic с `Resolved`/`Ambiguous`/`NotFound`, карантин (`R-08`), пороги — параметры без дефолта (`Q-0042`), снимок `catalog-v1` | accepted (реализовано, 11/11; `REQ-CATALOG-001…007`; change архивирован) |
| ADR-0030 | контракт `CAP-STRATEGY`: версионируемый `StrategyPort`/дескриптор, PIT-фичи архива (`FixtureFeatures`: Elo/форма/отдых, домашний фактор), baseline `baseline-elo-form` (1X2, `edge=fairProb*odds−1`), `strategy-config-v1` без дефолтов (`Q-0043`), честный `producesEvidence`, единый код replay/validation, операционный слой архивного прогона | accepted (реализовано, 11/11; `REQ-STRATEGY-001…007`; change архивирован) |
| ADR-0031 | пакетный архивный прогон: `--seasons` (подкаталоги сезонов) + прежний `--season`, артефакты `replay-summary.json`/`validation-report.json`/`coverage-report.json` (`coverage-report-v1`), индексация фич/store/catalog/ledger без изменения PIT-семантики | accepted (реализовано; `REQ-STRATEGY-008`; change архивирован `2026-12-25-refine-archive-run`) |
| ADR-0032 | полный архив 70 CSV хранится в репозитории `data/archive/` (+ `sha256sums.txt`, README); заменяет пункты `ADR-0030`/`ADR-0031` об отсутствии CSV в репо; Gate M1/AL-1 не меняются | accepted (реализовано, сессия 41) |
| ADR-0033 | версионируемые результаты прогонов: `--runs-dir <dir>` → новый каталог `<UTC timestamp>` (суффикс `-2`, …), три отчёта + `strategy-config.json` + `run-manifest.json` (`archive-run-manifest-v1`), raw не дублируется; `data/runs/`; `Q-0044` (deferred) | accepted (реализовано, сессия 42) |
| ADR-0034 | время генерации/`retrievedAt`/имя версии `--runs-dir` — системное UTC (`Instant.now()`, один раз на прогон); `--generated-at` удалён и отклоняется; отчёты детерминированы кроме `generated_at` | accepted (реализовано, сессия 43) |
| ADR-0035 | `StakingPolicy` в CLI по имени/параметрам: `--staking-policy`, `--staking-version`, повторяемые `--staking-param`; `--staking-fraction` удалён; `ArchiveRunner` строит политику через `DefaultStakingPolicyFactory` до загрузки архива; манифест `archive-run-manifest-v2` с `staking_policy{name,version,params}` | accepted (реализовано, сессия 44) |
| ADR-0036 | `FixedFlatStakingPolicy` (`fixed-flat-fraction`): `stake = floor_2(fraction_of_available × initialBankroll)`, не зависит от текущего available/серии/просадки; `StakingContext.initialBankroll` из genesis/opening bankroll счёта; risk-гейт по-прежнему ограничивает; фабрика/контракт поддерживают имя | accepted (реализовано, сессия 45) |
| ADR-0037 | `LowerFixedFlatStakingPolicy`/`UpperFixedFlatStakingPolicy` (`lower/upper-fixed-flat-fraction`): доля `min`/`max(available, initialBankroll)`; lower фиксирует ставку при росте и масштабирует при падении, upper — наоборот; фабрика/контракт/CLI по имени | accepted (реализовано, сессия 47) |
| ADR-0038 | исследовательский архив движения линий в репозитории: срез 8 лиг Kaggle v2 (5 zstd-Parquet, 23 596 матчей, 16 348 302 тика, 89 739 307 Б), provenance/sha256, `Q-0045`/`Q-0046` | accepted (реализовано, сессия 49; дополнен `ADR-0039`) |
| ADR-0039 | полный архив движения линий: `rest/` 28 турниров (5 файлов < 50 MiB, 40 001 матч, 20 681 901 тик, 115 372 192 Б), пересборка `--complement`; всего 36 турниров / 63 597 матчей | accepted (реализовано, сессия 50) |
| ADR-0040 | исследовательский слой гипотез `CAP-VALIDATE`: протокол `hypothesis-protocol-v1`, append-only реестр `data/hypotheses/`, OOS-разбиение, семейная поправка Holm по `family_size`, отчёт `hypothesis-evaluation-v1` с `gate_m1_evidence=false`, CLI `register`/`evaluate`/`list`; `PolicyCertificate` не выдаётся; `Q-0047` закрыт backfill-ом `RES-02` (сессия 55) | accepted (реализовано, 71 тест в `validate/hypothesis`; архивировано 2026-12-26) |
| ADR-0041 | порт рыночных линий `CAP-FEED`: `MarketLinePort` (`latest`/`history`, `X1X2`/`AH`/`OU`, `at` — время исполнимой линии, без `observedAt`), исторический `ParquetMarketLineAdapter` для `data/archive-movement/` (срез + `rest/`, DuckDB JDBC); без хранилища/live; `Q-0045` закрыт | accepted (реализовано, 7 тестов порта/адаптера; архивировано 2026-12-26) |
| ADR-0042 | источник наблюдений из линий `CAP-VALIDATE`: `LineObservationSource` поверх `MarketLinePort` + `ParquetLineMatchSource` (`matches.parquet`), `LineDropObservationRule` по параметрам `RES-02`; `Observation` только `X1X2`/`OU_2_5`; OOS/Gate M1 не меняются | accepted (реализовано, 7 тестов; архивировано 2026-12-26) |
| ADR-0043 | отмена требования «новые данные» для exploratory-гипотез `data/archive-movement/`: можно повторно использовать срез/`rest/` при обязательной пре-регистрации; результаты exploratory, не Gate M1; `RES-02` не переписан | accepted (сессия 58; код/схемы не менялись) |
| ADR-0044 | read-only HTTP API `CAP-FEED` (`/api/lines/latest`/`history`), Spring-бины `MarketLinePort`/`ObservationSource`, опциональный `MarketLineBatchSource` и чанковое чтение Parquet/наблюдений; без auth/rate limit, без маппинга `match_id` в каталог | accepted (реализовано, 5 новых тестов; архивировано 2026-12-26) |
| ADR-0045 | totals-стратегия `totals-poisson-ou25`: PIT-фичи голов (`TotalsFeatures`: окно команды + средний тотал лиги), независимый Poisson `OU_2_5`, явный `strategy-config-v1` (`totals-poisson-config.schema.json`, `Q-0048`), выбор стратегии в CLI/раннере; baseline/`ReplayRunner`/`RunValidation`/Gate M1 не менялись; `Q-0049` открыт на момент решения и закрыт `ADR-0046` | accepted (реализовано, 20 новых unit-тестов; change архивирован; первый exploratory-прогон `2026-12-26T17-55-45Z`) |
| ADR-0046 | Pinnacle closing `OU_2_5` из CSV-архива: `PC>2.5`/`PC<2.5` → `PINNACLE/OU_2_5/CLOSING`, `feed-csv-v2`, частичные `PC`-колонки — отказ схемы, невалидная пара — карантин; `Q-0049` closed; перепрогон totals `2026-12-27T00-06-49Z` (CLV/калибровка считаются, `CALIBRATION_FAILED`, `REFUSED`); Gate M1 не ослаблен | accepted (реализовано, 4 новых unit-теста; change архивирован; `Q-0049` closed) |
| ADR-0047 | Баскетбол — параллельный срез `MVP-0b` (3b-paper): футбольные доменные правила/рынки и L3-спеки `catalog`/`feed`/`strategy` не меняются; свои домен/фиды/стратегии/валидация/отчёты; **первый срез — FT only**: moneyline (2-way), point spread/handicap, total; H1/Q1–Q4 и четвертные линии отложены (`Q-0055`); источник — **Odds-API.io Historical Closing Odds Sample 2025-26** (CC BY 4.0; 963 матча, 10 букмекеров, closing ML/Spread/Totals, финальный счёт/OT; без Pinnacle/периодов/четвертных линий; `Q-0050` closed); денежный путь единый (`LedgerPort`/`RiskPort`/`StakingPolicy`); FT-рынки по финальному счёту с OT, push на целой линии — `PositionSettled(payout=stake, profit=0)`/`PUSH` (`Q-0051` closed); CLV — только исследовательский консенсус ≥3 букмекеров на одной линии (Shin/proportional, не Gate M1; `Q-0052` closed); общий спортивно-нейтральный `MarketKey` в `LegIntent`/`RiskConstitution`/`PolicyContract`/`LedgerEventCodec`/стратах валидации, спортивные типы/правила раздельно, обратная совместимость не поддерживается (`Q-0053` closed); остальная генерализация — после обзора (`Q-0054`); Gate M1/`PolicyCertificate` не меняются | accepted (решение о направлении, источнике, расчёте, CLV и seam; change `add-mvp0b-basketball` реализован и архивирован в сессии 65; `Q-0054`/`Q-0055` deferred; `Q-0056` closed `ADR-0048`) |
| ADR-0048 | Баскетбольная стратегия тотала: PIT-средние очки команд + нормальное распределение (`basketball-totals-pace-ou`, только полуцелые `Totals`), консенсусная входная цена `MARKET_AVG` (полуцелая линия с максимумом книг, среднее сырых кэфов, явный `min_consensus_bookmakers`), явный `basketball-totals-strategy-config-v1`; исследовательский отчёт, не Gate M1/`PolicyCertificate`; `Q-0056` closed | accepted (реализовано и архивировано в сессии 66; прогон `data/basketball/runs/2026-12-27T04-09-27Z/`: 626 ставок, ROI −9.23%, CLV −0.0553/−0.0554; `Q-0054`/`Q-0055` deferred) |

## Gate и exit criteria
- **Gate 1 `CAP-VALIDATE`:** пройден и архивирован (`2026-12-25-add-validate`) — спека
  `openspec/specs/validate/spec.md` `L3-implementable`, блокирующих
  `Q` нет (`Q-0025`/`Q-0028`/`Q-0029`/`Q-0040` закрыты `ADR-0024`; `Q-0014` — пороги из
  конституции счёта, параметр), у каждого требования `REQ-VALIDATE-001…007` сценарии и
  источник, контракт `validate-report.schema.json` машиночитаем, `openspec validate
  --specs --strict` зелёный (8 passed: `control`, `exec`, `feed`, `ledger`, `report`,
  `risk`, `staking`, `validate`).
- **Change `add-mvp0b-basketball` (сессия 64 Gate 1; реализован и архивирован в сессии 65):**
  `ADR-0047`, `Q-0051…Q-0053`; `openspec/changes/archive/2026-12-27-add-mvp0b-basketball/`
  (30/30 задач); дельты `risk` (`REQ-RISK-004`), `ledger` (`REQ-LEDGER-008`),
  `validate` (`REQ-VALIDATE-014`) и новые capability `basketball`,
  `basketball-feed`, `basketball-strategy`, `basketball-validate`
  синхронизированы в `openspec/specs/`; `openspec validate --specs --strict`
  — 14 passed; `mvn clean verify` — 420 unit + 15 IT, 0 failures/errors;
  импорт сырья в `data/basketball/odds-api-io-2025-26/` (CC BY 4.0) и
  paper-прогон `data/basketball/runs/2026-12-27T03-44-37Z/` (919 ставок,
  ROI −6.05%, исследовательский CLV, `gate_m1_evidence=false`,
  `certificate=null`); `Q-0056` deferred; Gate M1/футбольные прогоны/live не
  затронуты.
- **Change `add-basketball-totals-strategy` (сессия 66, реализован и архивирован):**
  `ADR-0048`, `Q-0056` closed; `openspec/changes/archive/2026-12-27-add-basketball-totals-strategy/`
  (8/8 задач); `basketball-strategy` — `REQ-BASKETBALL-STRATEGY-001` MODIFIED,
  `003…005` ADDED; `BasketballTotalsPaceStrategy`/`BasketballConsensusTotalsSelector`/
  `BasketballFeedFeatureSource`, `BasketballStrategyPort.priceSource/entryPrice`,
  `basketball-totals-strategy-config-v1`; `mvn clean verify` — 425 unit + 15 IT,
  `openspec validate --specs --strict` — 14 passed; прогон
  `data/basketball/runs/2026-12-27T04-09-27Z/` — 626 ставок, ROI −9.23%,
  CLV Shin −0.0553 / proportional −0.0554 (n=623), `gate_m1_evidence=false`,
  `certificate=null`; Gate M1/Pinnacle/футбольные прогоны/live не менялись.
- **Change `add-market-line-port` (сессия 56, архивирован):** `ADR-0041`,
  `REQ-FEED-008…009` синхронизированы в `openspec/specs/feed/spec.md`;
  `MarketLinePort` (`latest`/`history`) и `ParquetMarketLineAdapter`
  (`data/archive-movement/` + `rest/`, DuckDB JDBC); `Q-0045` closed,
  `Q-0046` deferred; 7 новых тестов; `mvn verify` — 352 unit + 15 IT;
  `openspec validate --specs --strict` — 10 passed; Gate M1,
  `PolicyCertificate`, `ArchiveRunCli`, `ReplayRunner`, денежные capability и
  live не менялись.
- **Change `add-pinnacle-ou-closing` (сессия 61, архивирован):** `ADR-0046`;
  `REQ-FEED-012` синхронизировано в `openspec/specs/feed/spec.md` (12
  требований); `PC>2.5`/`PC<2.5` → `PINNACLE/OU_2_5/CLOSING`, частичные
  `PC`-колонки — отказ схемы, невалидная пара — карантин,
  `parserVersion=feed-csv-v2`; 4 новых unit-теста; `mvn clean verify` — 388
  unit + 15 IT, 0 failures/errors; `openspec validate --specs --strict` — 10
  passed; `Q-0049` closed; перепрогон totals `data/runs/2026-12-27T00-06-49Z/`
  (27 966 загружено, 31 в карантине, 17 532 ставки, turnover 23 046 670.90,
  P&L −1 771 795.1095, ROI −7.69%, `REFUSED`: `CALIBRATION_FAILED` по всем 10
  лигам — log-loss стратегии 0.704…0.740 > рынка 0.646…0.687; CLV теперь
  считается — 20 записей отрицательные, `LEAK_SUSPECTED` по lookback;
  `prob_ruin=1.0`); `ReplayRunner`/`RunValidation`/`GateM1`/`PolicyCertificate`/
  `pom.xml`/`data/archive-movement/` не менялись.
- **Change `add-totals-poisson-strategy` (сессия 60, архивирован):** `ADR-0045`;
  `REQ-STRATEGY-011…012` синхронизированы в `openspec/specs/strategy/spec.md`
  (12 требований); `TotalsFeatures`/`TotalsFeatureSource`,
  `ArchiveTotalsFeatureSource`, `TotalsPoissonStrategy` (`totals-poisson-ou25`),
  totals-кодек/схема `totals-poisson-config.schema.json`, `StrategyConfigJson`
  и выбор стратегии в `ArchiveRunner`/`ArchiveRunCli`; 20 новых unit-тестов;
  `mvn clean verify` — 384 unit + 15 IT, 0 failures/errors; `openspec validate
  --specs --strict` — 10 passed; первый exploratory paper-прогон
  `data/runs/2026-12-26T17-55-45Z/` (17 528 ставок, turnover 22 979 376.33,
  P&L −1 773 481.4776, ROI −7.72%, `REFUSED`: `CLV_NOT_SIGNIFICANT`/
  `COVERAGE_INSUFFICIENT` — на тот момент не был подключён Pinnacle closing
  `OU_2_5`; `Q-0049` закрыт в сессии 61; `ROI_BELOW_THRESHOLD`, калибровка
  недоступна, `prob_ruin=1.0`); `Q-0048` deferred;
  `ReplayRunner`/`RunValidation`/`GateM1`/`PolicyCertificate`/`pom.xml`/
  `data/archive-movement/` не менялись.
- **Change `add-line-http-api` (сессия 59, архивирован):** `ADR-0044`;
  `REQ-FEED-010…011` синхронизированы в `openspec/specs/feed/spec.md`;
  `MarketLineController` (`/api/lines/latest`, `/api/lines/history`),
  `MarketLineConfiguration`/`LineObservationConfiguration`,
  `MarketLineBatchSource` + батч в `ParquetMarketLineAdapter` и
  `LineObservationSource`; 5 новых тестов (контроллер, батч, Spring wiring);
  `mvn clean verify` — 364 unit + 15 IT, 0 failures/errors; `openspec validate
  --specs --strict` — 10 passed; `pom.xml`/`data/archive-movement/`/
  `data/hypotheses/` не менялись; маппинг `match_id` в `CAP-CATALOG` и
  auth/rate limit вынесены отдельно.
- **Change `add-line-observation-source` (сессия 57, архивирован):**
  `ADR-0042`; `REQ-VALIDATE-012…013` синхронизированы в
  `openspec/specs/validate/spec.md`; `LineObservationSource`,
  `ParquetLineMatchSource` (`data/archive-movement/matches.parquet`, срез +
  `rest/`), `LineDropObservationRule`; `Observation` только `X1X2`/`OU_2_5`,
  `AH`/иные линии отвергаются; 7 новых тестов; `mvn verify` — 359 unit + 15 IT,
  0 failures/errors; `openspec validate --specs --strict` — 10 passed; Gate M1,
  `PolicyCertificate`, `RunValidation`, `ArchiveRunCli`, `ReplayRunner`,
  `Market`, денежные capability и live не менялись.
- **Change `add-hypothesis-evaluation` (apply сессия 53, архивирован сессия
  54):** `ADR-0040`, `REQ-VALIDATE-008…011` синхронизированы в
  `openspec/specs/validate/spec.md` (у каждого требования сценарии и источник,
  блокирующих `Q` нет: `Q-0047` закрыт backfill-ом `RES-02`, сессия 55), схемы
  `hypothesis-protocol.schema.json` и `hypothesis-evaluation.schema.json`,
  пакет `validate/hypothesis` и `HypothesisCli`; 71 unit-тест (70 из сессии 53
  + проверка данных реестра в сессии 55); `mvn verify` — 345 unit + 15 IT,
  0 failures/errors; `openspec validate --specs --strict` — 10 passed; Gate M1,
  `PolicyCertificate`, `RunValidation`, `ArchiveRunCli`, `ReplayRunner`,
  `pom.xml` не менялись.
- **Gate 1 `CAP-LEDGER`/`CAP-EXEC`:** пройден и архивирован
  (`2026-12-25-add-accounts`) — спеки `openspec/specs/ledger|exec/spec.md`
  `L3-implementable`, блокирующих `Q` нет (`Q-0022`/`Q-0039` закрыты `ADR-0025`),
  у каждого требования сценарии и источник (`REQ-LEDGER-007`, `REQ-EXEC-003`),
  контракты типизированы (`shared/Model.kt`, порты, схема БД), `--specs --strict`
  зелёный.
- **Gate M1:** не пройден; полный архивный прогон baseline сессии 40 —
  `REFUSED` (`CALIBRATION_FAILED` по всем 10 стратам, CLV Shin отрицательный,
  ROI отрицательный, sizing/stress `prob_ruin=1.0` на истории); live и реальные
  деньги только после CLV > 0 out-of-sample (`ADR-0010`), `PolicyCertificate`
  для тройки счёта (`ADR-0020`) и чисел в `05-nfr.md` (`Q-0005`, `Q-0014` и др.);
  `Q-0038` закрыт `ADR-0026` (количественных барьеров открытия нет), блокировкой
  live остаётся `Q-0024` (execution haircut) и числа `05-nfr.md`.
- **Gate 1 `CAP-RISK`/`CAP-STAKING` + `CAP-CONTROL` (пройден и архивирован
  `2026-12-25-add-risk-staking`):** `ADR-0027`, спеки `risk` (`REQ-RISK-001…003`),
  `staking` (`REQ-STAKING-001…002`), `control` (`REQ-CONTROL-001…002`) —
  `L3-implementable`, блокирующих `Q` нет (`Q-0014` и `Q-0041` — deferred-параметры,
  fail closed без значения; `Q-0015` — `Exposure.net = gross`; `Q-0011` — граница
  cold-операции; `Q-0020`/`Q-0021` — вне среза); контракты машиночитаемы (`design/`
  архива: `risk-constitution.schema.json`, `staking-policy-config.schema.json`);
  `TBD` в `accepted` нет. Реализованы per-account `RiskConstitution`/`StakingPolicy`,
  `RiskPort.decide(intent, RiskContext)`, активный `CertificateAdmission`, версии
  конфигурации и стоп/старт с асимметрией `ADR-0004`. Режим AL-1 paper, live-адаптеров
  нет (`ADR-0013`); Gate M1 не меняется.
- **Закрыто `add-accounts`:** 35/35 задач; 6 дельт синхронизированы в основные спеки;
  `design.md` добавлен; `mvn verify` — 154 unit + 9 IT (`ControlServiceIT` 6,
  `OrderReservationServiceIT` 2, `ReplaySmokeIT` 1), 0 failures/errors;
  `openspec validate --specs --strict` — 8 passed, 0 failed; активных change нет.
- **Закрыто `add-validate`:** 21/21 задач; `mvn verify` — 129 unit + `ReplaySmokeIT`,
  0 failures/errors; отчёт валидируется по `validate-report.schema.json` и детерминирован
  при том же seed.
- **Закрыто `remove-account-opening-barriers`:** 14/14 задач; `mvn verify` — 149 unit +
  8 IT (`ControlServiceIT` 5, `OrderReservationServiceIT` 2, `ReplaySmokeIT` 1),
  0 failures/errors; `openspec validate --specs --strict` — 8 passed, 0 failed;
  `Q-0038` закрыт `ADR-0026`.
- **Закрыто `add-risk-staking`:** 14/14 задач; дельты `risk`/`staking`/`control`
  синхронизированы в основные спеки; `mvn verify` — 188 unit + 14 IT
  (`AccountConfigStoreIT` 1, `ControlServiceIT` 6, `OrderReservationServiceIT` 2,
  `ReplaySmokeIT` 1, `RiskConstitutionStoreIT` 2, `StakingPolicyConfigStoreIT` 2),
  0 failures/errors; `openspec validate --specs --strict` — 8 passed, 0 failed;
  активных change нет.
- **Закрыто `add-report` (архивирован `2026-12-25-add-report`, 13/13 задач):**
  `mvn verify` — 218 unit + 15 IT (`AccountConfigStoreIT` 1, `ControlServiceIT` 6,
  `OrderReservationServiceIT` 2, `ReplaySmokeIT` 1, `TrackRecordStoreIT` 1,
  `RiskConstitutionStoreIT` 2, `StakingPolicyConfigStoreIT` 2), 0 failures/errors;
  `openspec validate add-report --strict` — valid; `--specs --strict` — 8 passed,
  0 failed; основная спека `report` синхронизирована; миграция `track_record_entry`
  проверена на чистом Postgres; активных change нет.
- **Gate 1 `CAP-REPORT` (пройден 2026-12-25, сессия 29; реализован сессией 30,
  архивирован `2026-12-25-add-report`, 13/13 задач):** `ADR-0028`, основная спека
  `openspec/specs/report/spec.md` (`REQ-REPORT-001…004`, синхронизирована с дельтой;
  `REQ-REPORT-004` сохраняется) — `L3-implementable`;
  блокирующих `Q` нет (`Q-0007` — доля авто-разрешения в MVP-0 без `CAP-INTAKE`
  отсутствует (`null`), TTL/порог — территория `CAP-INTAKE`, не блокирует
  наблюдение; `Q-0008` — paper-единицы; `Q-0019`/`Q-0004` — `CAP-INTAKE`; `Q-0015`,
  `Q-0014`/`Q-0041`, `Q-0024` — вне среза); у каждого требования сценарии и источник;
  контракты машиночитаемы (`design/account-report.schema.json`,
  `design/account-report-summary.schema.json`, Kotlin-типы/порты в `design.md`),
  `TBD` в `accepted` нет, `openspec validate add-report --strict` и
  `--specs --strict` зелёные. `Source` — сущность доменной модели/глоссария,
  контракт `SourceId`/атрибуции введён (`ADR-0028`). Реализованы: `AccountReport`/
  `AccountReportJson`, метрики из Ledger своего счёта, track record в разрезе счёта
  и версии (`TrackRecordStore`/JDBC, миграция `track_record_entry`), M4/M1 на счёт,
  справочная сводка, `LedgerProjections`; тесты — 218 unit + 15 IT, 0 failures/errors.
  **Exit criteria:** change `add-report` архивирован; реализованы per-account
  отчёт по своему Ledger/ордерам/конфигурации (P&L, ROI на оборот, просадка,
  fill rate, доля авто-разрешения `null` без intake, счётчик касаний), track
  record `Source`/`Strategy` с версиями и раздельной атрибуцией, цель M4 и
  критерии M1 на счёт + справочная сводка; строка открытия отдельно от касаний
  сохранена; тесты (unit + Testcontainers при необходимости) зелёные; `mvn verify`
  и `openspec validate --specs --strict` зелёные; `STATE.md`/сессия/коммит
  обновлены. Режим AL-1 paper, live-адаптеров нет (`ADR-0013`); Gate M1 не
  меняется.
- **Gate 1 `CAP-CATALOG` (пройден 2026-12-25, сессия 33; реализован сессией 34,
  архивирован `2026-12-25-add-catalog`, 11/11 задач):** `ADR-0029`, основная спека
  `openspec/specs/catalog/spec.md` (`REQ-CATALOG-001…007`: идентичность
  `Event`/`Market`/`Selection`, алиасы, venue-specific отображения рынков,
  порядок и результат сопоставления, карантин, пороги-параметры, граница с
  `CAP-FEED`; синхронизирована с дельтой) — `L3-implementable`; блокирующих `Q`
  нет (`Q-0003` закрыт: цепочка адаптер → fuzzy → вероятностно → оператор, TTL —
  `CAP-INTAKE`; `Q-0004`/`Q-0007`/`Q-0019` — `CAP-INTAKE`; `Q-0042` — deferred-параметр
  порогов fuzzy/probabilistic и `ambiguityMargin` без дефолта, без значения шаг
  не применяется (fail closed), не блокирует Gate 1; `Q-0015`, `Q-0014`/`Q-0041`,
  `Q-0024` — вне среза); у каждого требования сценарии и источник; контракты
  машиночитаемы (`design/catalog.schema.json` `catalog-v1`, Kotlin-типы/порты в
  `design.md`), `TBD` в `accepted` нет, `openspec validate add-catalog --strict` и
  `--specs --strict` зелёные. `Catalog` — владелец идентичности; `CAP-FEED` не
  подставляет своё сопоставление (`REQ-FEED-006`), цены/результаты каталогу не
  принадлежат. Реализованы `CatalogRegistry`/`CatalogService` (exact → alias →
  fuzzy → probabilistic, `Resolved`/`Ambiguous`/`NotFound`), `CatalogSnapshotJson`,
  `LoadArchive` с карантином `IDENTITY_UNRESOLVED`, удалён `ExactMatchCatalog`;
  тесты — 242 unit + 15 IT, 0 failures/errors.
  **Exit criteria:** change `add-catalog` архивирован; реализованы идентичность
  `Event`/`Market`/`Selection` с алиасами и venue-specific типами рынков,
  примитивы сопоставления (детерминированное/fuzzy/вероятностное), карантин при
  неуверенности (`R-08`), граница с `CAP-FEED` (`REQ-FEED-006`) без владения
  ценами/результатами; тесты (unit + Testcontainers при необходимости) зелёные;
  `mvn verify` и `openspec validate --specs --strict` зелёные; `STATE.md`/сессия/коммит
  обновлены. Режим AL-1 paper, live-адаптеров нет (`ADR-0013`); Gate M1 не меняется.
- **Закрыто `add-lower-upper-fixed-flat-staking` (архивирован
  `2026-12-25-add-lower-upper-fixed-flat-staking`, 5/5 задач; расширение
  `CAP-STAKING`):** `ADR-0037`, `REQ-STAKING-004`;
  `LowerFixedFlatStakingPolicy`/`UpperFixedFlatStakingPolicy`
  (`lower/upper-fixed-flat-fraction`): `floor_2(fraction × min/max(available,
  initialBankroll))`; контракт/фабрика/CLI по имени; `mvn verify` — 274 unit +
  15 IT, 0 failures/errors; `openspec validate --specs --strict` — 10 passed;
  активных change нет; полные прогоны с lower/upper не запускались.
- **Закрыто `add-fixed-flat-staking` (архивирован
  `2026-12-25-add-fixed-flat-staking`, 5/5 задач; расширение `CAP-STAKING`):**
  `ADR-0036`; `StakingContext.initialBankroll` (genesis/opening bankroll своего
  счёта; `ReplayRunner`/`SizingStress`); `FixedFlatStakingPolicy`
  (`fixed-flat-fraction`): `floor_2(fraction_of_available × initialBankroll)`,
  независимо от текущего available/streak/drawdown; фабрика/контракт/CLI
  поддерживают имя; `REQ-STAKING-001`/`REQ-STAKING-003`; `mvn verify` — 270
  unit + 15 IT, 0 failures/errors; `openspec validate --specs --strict` — 10
  passed; активных change нет. Сессия 46 — полный прогон `fixed-flat-fraction`
  1% (ставка 3 000, 5 741 ставка, P&L −1 633 650, `REFUSED`, версия
  `data/runs/2026-12-25T19-29-53Z/`).
- **Закрыто `add-staking-policy-cli` (архивирован
  `2026-12-25-add-staking-policy-cli`, 5/5 задач; расширение операционного слоя
  `L3` спеки `strategy`):** `ADR-0035`, `REQ-STRATEGY-010`; CLI
  `--staking-policy`/`--staking-version`/`--staking-param`, отказ
  `--staking-fraction`; `ArchiveRunner` через `DefaultStakingPolicyFactory`;
  манифест `archive-run-manifest-v2` (`staking_policy{name,version,params}`);
  `mvn verify` — 265 unit + 15 IT, 0 failures/errors; `openspec validate
  --specs --strict` — 10 passed; активных change нет.
- **Закрыто `use-system-run-time` (архивирован `2026-12-25-use-system-run-time`,
  5/5 задач; уточнение операционного слоя `L3` спеки `strategy`):** `ADR-0034`;
  `ArchiveRunCli` без `--generated-at` (передача — ошибка), системное
  `Instant.now().truncatedTo(SECONDS)` один раз на прогон для `generated_at`,
  `retrievedAt`, имени версии `--runs-dir`; тесты — системное время/уникальные
  версии/отказ флага; `mvn verify` — 264 unit + 15 IT, 0 failures/errors;
  `openspec validate --specs --strict` — 10 passed; активных change нет.
- **Закрыто `add-run-history` (архивирован `2026-12-25-add-run-history`,
  5/5 задач; расширение операционного слоя `L3` спеки `strategy`):**
  `ADR-0033`, `REQ-STRATEGY-009`; `ArchiveRunCli --runs-dir` создаёт уникальные
  каталоги с датой/временем в имени (`2026-12-25T20-00-00Z`,
  `2026-12-25T21-00-00Z`), пишет три отчёта + `strategy-config.json` +
  `run-manifest.json` (`archive-run-manifest-v1`), raw не дублирует;
  `mvn verify` — 263 unit + 15 IT, 0 failures/errors; `openspec validate
  --specs --strict` — 10 passed; `Q-0044` (deferred); активных change нет.
- **Закрыто `refine-archive-run` (архивирован `2026-12-25-refine-archive-run`,
  13/13 задач; Gate 1 не требовался — расширение операционного слоя `L3`
  спеки `strategy`):** `ADR-0031`, `REQ-STRATEGY-008`; пакетный `--seasons`,
  `replay-summary.json`/`validation-report.json`/`coverage-report.json` +
  `source/`; индексация `ArchiveFeatureSource`/`InMemoryFeedStore`/
  `CatalogService`/`InMemoryLedger`; `mvn verify` — 262 unit + 15 IT, 0
  failures/errors; `openspec validate --specs --strict` — 10 passed; полный
  архив прогнан (27 972 матча, 21 876 ставок, `REFUSED`, ~142 с при 1000
  репликах; CSV перенесены в `data/archive/`, `ADR-0032`); активных change нет.
- **Gate 1 `CAP-STRATEGY` (пройден 2026-12-25, сессия 37; реализован сессией 38,
  архивирован `2026-12-25-add-strategy`, 11/11 задач):** `ADR-0030`, основная спека
  `openspec/specs/strategy/spec.md` (`REQ-STRATEGY-001…007`: контракт и версия
  стратегии, PIT-фичи архива, оценка одиночной 1X2, параметры без дефолта,
  честный `producesEvidence`, единый код replay/validation, границы MVP-0;
  синхронизирована с дельтой) — `L3-implementable`; блокирующих `Q` нет
  (`Q-0007`/`Q-0019`/`Q-0004` — `CAP-INTAKE`; `Q-0021` — экспрессы вне MVP-0;
  `Q-0015` — экспозиция/риск; `Q-0043` — deferred-параметры baseline-стратегии
  без дефолта, fail closed, не блокирует Gate 1; `Q-0042` — каталог уже
  реализован; `Q-0014`/`Q-0041`, `Q-0024`, `Q-0005`, `Q-0008` — вне среза); у
  каждого требования сценарии и источник; контракты машиночитаемы
  (`design/strategy-config.schema.json` `strategy-config-v1`, Kotlin-типы/порты
  в `design.md`), `TBD` в `accepted` нет, `openspec validate add-strategy
  --strict` зелёный. Полные `SignalAssessment`/композиция из intake — после
  `CAP-INTAKE`; в срезе — одиночные ставки. Для воспроизводимого прогона на
  архиве нужны сами архивные CSV (в репо только sample-фикстуры), импорт
  справочника каталога из архива и раннер/CLI; они входят в exit criteria как
  проверяемый операционный слой, без изменения денежных capability. Основная
  спека `openspec/specs/strategy/spec.md` синхронизирована (сессия 38). Реализованы
  `BaselineStrategyConfigJson` (`strategy-config-v1`), `BaselineStrategy`,
  `ArchiveFeatureSource` (PIT в `feed`), `ArchiveCatalogSeeder`/`ArchiveFeedSession`,
  `ArchiveRunner`/`ArchiveRunCli`, `PaperVenues`, `InMemoryLedger`; тесты — 262 unit
  + 15 IT, 0 failures/errors.
  **Exit criteria:** change `add-strategy` архивирован; реализованы
  версионируемая baseline-стратегия и её контракт (вероятность/край по фичам
  архива, PIT без утечки результатов, честный `producesEvidence`), интеграция в
  `ReplayRunner`/`RunValidation`; воспроизводимый прогон на архивных данных
  (CSV → импорт каталога/карантин → store → стратегия → отчёт) с отчётом
  покрытия и `ValidationReport`; тесты (unit + Testcontainers при необходимости)
  зелёные; `mvn verify` и `openspec validate --specs --strict` зелёные;
  `STATE.md`/сессия/коммит обновлены. Режим AL-1 paper, live-адаптеров нет
  (`ADR-0013`); Gate M1 не меняется.

## Открытые вопросы (реестр в `questions.md`)
Блокеров текущего среза нет. Закрыт 2026-12-25 в `ADR-0026`: **Q-0038** (количественных
барьеров открытия нет). Ранее закрыты 2026-12-25 в `ADR-0025`: **Q-0022** (граница
check-and-reserve), **Q-0039** (семантика свёртки исполнения); в `ADR-0024`: **Q-0025**,
**Q-0028**, **Q-0029**, **Q-0040**; также `Q-0031` (`ADR-0017`), `Q-0032` (`ADR-0018`),
`Q-0033` (`ADR-0020`), `Q-0034` (`ADR-0019`), `Q-0035` (`ADR-0023`), `Q-0036`
(`ADR-0022`), `Q-0037` (`ADR-0021`). Открыты: **Q-0005** — таблица «Числа, которых
здесь нет» в `05-nfr.md`; **Q-0007** — доля авто-разрешения и TTL (CAP-INTAKE);
**Q-0008** — валюта учёта (деньги); **Q-0019** — условия в ключе дедупа (CAP-INTAKE);
**Q-0024** — execution haircut для live. Deferred: **Q-0001** (S2.5), **Q-0004**
(CAP-INTAKE), **Q-0011** (холодное состояние), **Q-0014** (пороги конституции),
**Q-0020** (S2.5), **Q-0021** (экспрессы), **Q-0041** (длительность задержки
ослабления/старта, `ADR-0027`), **Q-0042** (пороги fuzzy/probabilistic сопоставления
`CAP-CATALOG`; параметр без дефолта, не блокирует Gate 1), **Q-0043**
(гиперпараметры/пороги baseline-стратегии `CAP-STRATEGY`; параметр без дефолта,
fail closed, не блокирует Gate 1), **Q-0044** (лимит/политика хранения и очистки
версий результатов прогонов `data/runs/`; `ADR-0033`, пока храним все версии,
не блокирует текущий срез), **Q-0046** (права первоисточника Kaggle-архива;
live/продуктовое использование), **Q-0048** (гиперпараметры/пороги
totals-стратегии `totals-poisson-ou25`; параметр без дефолта, fail closed, не
блокирует Gate 1; `ADR-0045`). Закрыт 2026-12-27 (сессия 61): **Q-0049** — источник Pinnacle closing `OU_2_5`
найден в `data/archive/` (`PC>2.5`/`PC<2.5`), маппинг `REQ-FEED-012`/`ADR-0046`;
CLV/калибровка totals теперь считаются, модель проваливает (`CALIBRATION_FAILED`,
`REFUSED`). Закрыт 2026-12-26 (сессия 56): **Q-0045** —
контрактный порт `MarketLinePort` (`latest`/`history`) и исторический
`ParquetMarketLineAdapter` для `data/archive-movement/` (`ADR-0041`, change
`add-market-line-port` архивирован). Закрыт 2026-12-26 (сессия 55): **Q-0047** —
исторический backfill `RES-02` в машинный реестр
`data/hypotheses/res-02-line-movement/away-open-to-h1-drop-0.03/`
(`ADR-0040`; схема и Gate M1 не менялись).
Закрыт 2026-12-27 (сессия 62): **Q-0050** — при ограничениях «только NBA +
free/open» первый срез `MVP-0b` сужен до FT, источник — Odds-API.io Historical
Closing Odds Sample 2025-26 (CC BY 4.0; 963 матча, 10 букмекеров, closing
ML/Spread/Totals, финальный счёт/OT; без Pinnacle и периодов); данные
импортированы в сессии 65 (`data/basketball/odds-api-io-2025-26/`). Закрыты 2026-12-27 (сессия 63): **Q-0051** — расчёт FT:
финальный счёт включая OT; push на целой линии — `PositionSettled(payout=stake,
profit=0)` и исход `PUSH`; **Q-0052** — CLV только исследовательский: консенсус
≥3 букмекеров на одной линии (Shin основной, proportional контроль, знак
совпадает), не Gate M1; **Q-0053** — общий спортивно-нейтральный `MarketKey` в
денежно-рисковом контуре и стратах валидации, спортивные типы/правила
раздельно, обратная совместимость не поддерживается. Deferred: **Q-0054**
(остальная генерализация после первого сквозного прогона; `MarketKey` уже
обобщён), **Q-0055** (расширение на H1/Q1–Q4 и четвертные линии после
free/open архива). Закрыт 2026-12-27 (сессия 66): **Q-0056** — PIT-модель
средних очков + нормальное распределение тотала и консенсусная цена
`MARKET_AVG` (`ADR-0048`, change `add-basketball-totals-strategy` архивирован;
прогон `data/basketball/runs/2026-12-27T04-09-27Z/`).

## Следующая сессия
**Срез (выбран, сессия 28):** `CAP-REPORT` — per-account отчёт (P&L, ROI на оборот,
просадка, fill rate, доля авто-разрешения, касания), track record `Source`/`Strategy`
с версиями, цель M4/M1 на счёт + справочная сводка (`REQ-REPORT-001…003`, `REQ-REPORT-004`
сохраняется). Альтернативы отклонены: `CAP-INTAKE`/`CAP-CATALOG` блокируются
`Q-0007`/`Q-0019`/`Q-0004`; `CAP-EXEC` live недоступен (`ADR-0013`);
`CAP-DETECT`/`CAP-STRATEGY` полные — после intake. Gate 1 и exit criteria — в разделе
«Gate и exit criteria». Режим AL-1 paper, live нет; Gate M1 — целевой критерий.
**Сессия 29 (закрыта):** change `add-report` создан — `ADR-0028`, proposal, дельта
`report`, `design.md`, 2 JSON-схемы, `tasks.md` (1/13 — документы/контракты);
Gate 1 `CAP-REPORT` пройден; `openspec validate add-report --strict` зелёный;
`STATE.md`/сессия/коммит обновлены. Код не менялся.
**Сессия 30 (закрыта):** `add-report` реализован (13/13): `SourceId` и типы отчёта,
метрики/M4/M1, track record + миграция `track_record_entry`, `BuildAccountReport`/
`BuildAccountReportSummary`, `AccountReportJson`, `LedgerProjections`, wiring;
`mvn verify` — 218 unit + 15 IT; основная спека `report` синхронизирована;
`STATE.md`/сессия/коммит обновлены.
**Сессия 31 (закрыта):** change `add-report` перенесён в
`openspec/changes/archive/2026-12-25-add-report/` (13/13 задач), активных change
нет, `openspec validate --specs --strict` — 8 passed, 0 failed; `STATE.md`/
`ADR-0028`/`04-capability-map`/сессия/коммит обновлены.
**Сессия 32 (закрыта):** выбран следующий срез `CAP-CATALOG` (MVP-0):
идентичность `Event`/`Market`/`Selection`, алиасы, venue-specific типы рынков,
примитивы сопоставления и карантин (`R-08`); Gate 1/exit criteria — в разделе
«Gate и exit criteria»; зарегистрирован `Q-0042` (deferred, пороги
fuzzy/probabilistic); альтернативы (`CAP-INTAKE`, `CAP-STRATEGY`, `CAP-DETECT`,
`CAP-EXEC` live) отклонены/отложены с трейд-оффами в сессии 32.
**Сессия 33 (закрыта):** change `add-catalog` создан — `ADR-0029`, proposal,
дельта `catalog` (`REQ-CATALOG-001…007`), `design.md`, `design/catalog.schema.json`,
`tasks.md` (1/11 — документы/контракты); Gate 1 `CAP-CATALOG` пройден;
`openspec validate add-catalog --strict` зелёный; `STATE.md`/глоссарий/домен/
`04-capability-map`/`questions.md`/сессия/коммит обновлены. Код не менялся.
**Сессия 34 (закрыта):** `add-catalog` реализован (11/11): `TeamId` и типы
каталога, `CatalogNormalizer`/`CatalogRegistry`, `CatalogSnapshotJson`,
`CatalogService` (exact/alias/fuzzy/probabilistic, `MatchingConfig`,
`EventSimilarityScorer`), интеграция `LoadArchive` и карантин
`IDENTITY_UNRESOLVED`, замена `ExactMatchCatalog` в тестах; `mvn verify` — 242 unit
+ 15 IT; основная спека `catalog` синхронизирована; `STATE.md`/сессия/коммит
обновлены.
**Сессия 35 (закрыта):** change `add-catalog` перенесён в
`openspec/changes/archive/2026-12-25-add-catalog/` (11/11 задач), активных change
нет, `openspec validate --specs --strict` — 9 passed, 0 failed; `STATE.md`/
`ADR-0029`/`04-capability-map`/сессия/коммит обновлены.
**Сессия 36 (закрыта):** выбран следующий срез `CAP-STRATEGY` (baseline для
архивного/paper-прогона одиночных ставок MVP-0: версионируемый контракт
`StrategyPort`, фичи архива с PIT, `producesEvidence`, интеграция в
`ReplayRunner`/`RunValidation` и воспроизводимый прогон на архиве); Gate 1/exit
criteria — в разделе «Gate и exit criteria»; зарегистрирован `Q-0043` (deferred,
параметры baseline-стратегии); альтернативы (`CAP-INTAKE`, `CAP-DETECT`,
операционный smoke-раннер без стратегии) отклонены/отложены с трейд-оффами в
сессии 36.
**Сессия 37 (закрыта):** change `add-strategy` создан — `ADR-0030`, proposal,
дельта `strategy` (`REQ-STRATEGY-001…007`), `design.md`,
`design/strategy-config.schema.json`, `tasks.md` (1/11 — документы/контракты);
Gate 1 `CAP-STRATEGY` пройден; `openspec validate add-strategy --strict` зелёный;
`STATE.md`/глоссарий/домен/`04-capability-map`/`05-nfr`/`questions.md`/сессия/
коммит обновлены. Код не менялся.
**Сессия 38 (закрыта):** `add-strategy` реализован (11/11): типы фич/параметров,
`BaselineStrategyConfigJson`, `ArchiveFeatureSource` (PIT), `BaselineStrategy`
(`baseline-elo-form`), тесты `producesEvidence`/интеграции `ReplayRunner`/
`RunValidation`, операционный слой (`ArchiveCatalogSeeder`, `ArchiveFeedSession`,
`ArchiveRunner`/`ArchiveRunCli`, `PaperVenues`, `InMemoryLedger`); `mvn verify` —
262 unit + 15 IT; основная спека `strategy` синхронизирована; `STATE.md`/сессия/
коммит обновлены.
**Сессия 39 (закрыта):** change `add-strategy` перенесён в
`openspec/changes/archive/2026-12-25-add-strategy/` (11/11 задач), активных change
нет, `openspec validate --specs --strict` — 10 passed, 0 failed; `STATE.md`/
`ADR-0030`/`04-capability-map`/сессия/коммит обновлены.
**Сессия 40 (закрыта):** change `refine-archive-run` создан и архивирован
(`2026-12-25-refine-archive-run`, 13/13 задач): `ADR-0031`, `REQ-STRATEGY-008`;
`ArchiveRunCli` (`--seasons`/`--season`, три JSON-артефакта + `source/`),
`ArchiveRunner` (агрегат сезонов), `CoverageReportJson` (`coverage-report-v1`),
индексация `ArchiveFeatureSource`/`InMemoryFeedStore`/`CatalogService`/
`InMemoryLedger`; `mvn verify` — 262 unit + 15 IT; полный архив 70 CSV прогнан
(27 972 матча, 21 876 ставок, `REFUSED` — `CALIBRATION_FAILED`, CLV/ROI
отрицательные, `prob_ruin=1.0`, ~142 с при 1000 репликах); CSV/артефакты в
temp; `STATE.md`/`04-capability-map`/сессия/коммит обновлены.
**Сессия 41 (закрыта):** архив данных перенесён в репозиторий `data/archive/`
(70 CSV, `sha256sums.txt`, `README.md`); `ADR-0032` заменяет пункты
`ADR-0030`/`ADR-0031` об отсутствии CSV в репо; `STATE.md`/`04-capability-map`/
сессия/коммит обновлены; код не менялся.
**Сессия 42 (закрыта):** change `add-run-history` создан и архивирован
(`2026-12-25-add-run-history`, 5/5 задач): `ADR-0033`, `REQ-STRATEGY-009`;
`ArchiveRunCli --runs-dir` (каталог `<UTC timestamp>`, суффикс `-2` при
совпадении; отчёты + `strategy-config.json` + `run-manifest.json`
`archive-run-manifest-v1`; raw не дублируется); `data/runs/README.md` и две
версии результатов `2026-12-25T20-00-00Z`/`2026-12-25T21-00-00Z` (метрики
совпадают); `Q-0044` (deferred, политика хранения/очистки); `mvn verify` —
263 unit + 15 IT; `STATE.md`/`04-capability-map`/сессия/коммит обновлены.
**Сессия 43 (закрыта):** change `use-system-run-time` создан и архивирован
(`2026-12-25-use-system-run-time`, 5/5 задач): `ADR-0034`; `--generated-at`
удалён (передача — ошибка), системное UTC-время один раз на прогон для
`generated_at`/`retrievedAt`/имени версии `--runs-dir`; `REQ-STRATEGY-008`/`009`
(`MODIFIED`); тесты `ArchiveRunCliTest`; `mvn verify` — 264 unit + 15 IT;
README/`STATE.md`/`04-capability-map`/сессия/коммит обновлены.
**Сессия 44 (закрыта):** change `add-staking-policy-cli` создан и архивирован
(`2026-12-25-add-staking-policy-cli`, 5/5 задач): `ADR-0035`;
`ArchiveRunCli --staking-policy/--staking-version/--staking-param` (повторяемый),
`--staking-fraction` удалён; `ArchiveRunRequest.stakingPolicy` +
`DefaultStakingPolicyFactory` до загрузки архива; манифест
`archive-run-manifest-v2` (`staking_policy{name,version,params}`); `REQ-STRATEGY-010`;
`mvn verify` — 265 unit + 15 IT; README/`STATE.md`/`04-capability-map`/сессия/
коммит обновлены.
**Сессия 45 (закрыта):** change `add-fixed-flat-staking` создан и архивирован
(`2026-12-25-add-fixed-flat-staking`, 5/5 задач): `ADR-0036`;
`StakingContext.initialBankroll`, `FixedFlatStakingPolicy`
(`fixed-flat-fraction`, ставка от первоначального размера счёта); фабрика/
контракт/CLI по имени; `REQ-STAKING-001` (контекст) и `REQ-STAKING-003`;
тесты staking/replay/CLI; `mvn verify` — 270 unit + 15 IT;
README/глоссарий/`STATE.md`/`04-capability-map`/сессия/коммит обновлены.
**Сессия 46 (закрыта):** полный архивный прогон `fixed-flat-fraction` 1% от
первоначального банкролла 300 000 (ставка 3 000): версия
`data/runs/2026-12-25T19-29-53Z/` (третий каталог результатов); 5 741 ставка,
turnover 17 223 000, P&L −1 633 650, `REFUSED` (`CALIBRATION_FAILED`), CLV/ROI
отрицательные, `prob_ruin=0`, `cvar≈−0.81`; `data/runs/README.md`/`STATE.md`/
сессия/коммит обновлены; код не менялся.
**Сессия 47 (закрыта):** change `add-lower-upper-fixed-flat-staking` создан и
архивирован (`2026-12-25-add-lower-upper-fixed-flat-staking`, 5/5 задач):
`ADR-0037`, `REQ-STAKING-004`; `LowerFixedFlatStakingPolicy` и
`UpperFixedFlatStakingPolicy` (`lower/upper-fixed-flat-fraction`, min/max
`available` и `initialBankroll`); контракт/фабрика/CLI по имени; тесты
staking; `mvn verify` — 274 unit + 15 IT; README/глоссарий/`STATE.md`/
`04-capability-map`/сессия/коммит обновлены; полные прогоны lower/upper не
запускались.
**Сессия 48 (закрыта):** полный архивный прогон `lower-fixed-flat-fraction`
1% (версия `data/runs/2026-12-25T22-54-35Z/`): 21 876 ставок (больше, чем 5 741
у fixed-flat 1%), turnover 16 909 984.64, P&L −1 865 788.37, `REFUSED`
(`CALIBRATION_FAILED`), CLV/ROI отрицательные, `prob_ruin=1.0`, `cvar≈−1.0`;
`data/runs/README.md`/`STATE.md`/сессия/коммит обновлены; код не менялся.
**Сессия 49 (закрыта):** исследовательский архив движения линий сохранён в
`data/archive-movement/` (`ADR-0038`): Kaggle `archangel0x01/football-odds-movements-2018-2026`
v2 (MIT по метаданным), срез 8 лиг 2018–2026 — 5 zstd-Parquet, 89 739 307 байт,
23 596 матчей, 16 348 302 тика (0 тиков после kickoff, 0 неразрешённых
`match_id`), `README.md`/`provenance.json`/`sha256sums.txt`/`build_slice.py`
(пересборка даёт те же sha256); `Q-0045`/`Q-0046`; `STATE.md`/`04-capability-map`/
`questions.md`/сессия/коммит обновлены; код/`openspec`/`data/archive`/`data/runs`
не менялись.
**Сессия 50 (закрыта):** по запросу пользователя остальные 28 турниров
Kaggle-архива сохранены в `data/archive-movement/rest/` (`ADR-0039` дополняет
`ADR-0038`): 5 zstd-Parquet, 40 001 матч, 20 681 901 тик, 115 372 192 Б
(0,76/3,59/42,19/38,43/25,06 MiB — все файлы < 50 MiB; оригинальные полные
`odds_ah.parquet` 107,03 MiB и `odds_1x2.parquet` 103,65 MiB выше лимита
GitHub 100 MiB, поэтому не коммитились как есть); срез + `rest/` = полный
набор 36 турниров / 63 597 матчей (суммы строк 5/5 таблиц совпали, пересечение
`match_id` 0, 0 тиков после kickoff); `build_slice.py --complement` пересобрал
`rest/` побайтно; `provenance.json`/`README.md`/`STATE.md`/`04-capability-map`/
`questions.md`/сессия/коммит обновлены; код/openspec не менялись. Ad-hoc
exploratory-проверка диапазона 1.30–1.40 (не коммитилась): устойчивого ROI > 0
после падения кэфа не найдено.
**Сессия 51 (закрыта):** OOS-проверка кандидата «away, open→1h drop ≥ 0.03»
на `rest/` (`RES-02`, `spikes/line_movement_oos.py`); протокол пре-регистрирован
до прогона (`4fbe91d`); результат на 28 турнирах: n = 1 200 / 512 матчей,
ROI −7.86% (95% CI [−13.98, −1.74]), CLV −0.64%, entry > close 35.7%;
база `1.30–1.40` без падения ROI −5.97% (95% CI [−10.75, −1.19]); вердикт
`REJECT_CANDIDATE`, кандидат в стратегию/бэктест не переносится; `STATE.md`/
`04-capability-map.md`/сессия/коммит обновлены; код/`openspec` не менялись.
**Сессия 52 (закрыта):** выбран срез A — исследовательский слой гипотез в
`CAP-VALIDATE`; создан активный change `add-hypothesis-evaluation` (proposal,
дельта `validate` `REQ-VALIDATE-008…011`, design, tasks; `Q-0047` deferred);
`openspec validate add-hypothesis-evaluation --strict` — valid; код не менялся;
`STATE.md`/`04-capability-map.md`/`questions.md`/сессия/коммит (`52880b6`).
**Сессия 53 (закрыта):** apply `add-hypothesis-evaluation`: пакет
`validate/hypothesis` (модели/валидатор реестра/JSON/файловый append-only
реестр, OOS-оценка/метрики/калибровка/компаратор, семейная поправка Holm,
решения, use case, `ReplayObservationSource`, `HypothesisCli`), обе JSON-схемы,
`ADR-0040` accepted; `mvn verify` — 344 unit (274 старых + 70 новых,
`validate/hypothesis`: 11 классов) + 15 IT, 0 failures/errors; `openspec
validate add-hypothesis-evaluation --strict` — valid, `--specs --strict` — 10
passed; `data/hypotheses/README.md`/`docs/research/hypothesis-evaluation.md`;
`STATE.md`/`04-capability-map.md`/`05-nfr.md`/вопросы обновлены.
**Сессия 54 (закрыта):** ревью и архивация `add-hypothesis-evaluation` (15/15
задач; `openspec/changes/archive/2026-12-26-add-hypothesis-evaluation/`);
`REQ-VALIDATE-008…011` синхронизированы в `openspec/specs/validate/spec.md`
(11 требований); `openspec validate --specs --strict` — 10 passed; активных
change нет; ссылки ADR/исследования/STATE обновлены на архивный путь;
`mvn verify` переиспользуется из сессии 53 (344 unit + 15 IT), тест схем
перепроверен на архивном пути. `STATE.md`/`04-capability-map.md`/сессия/коммит.
**Сессия 55 (закрыта):** `Q-0047` закрыт — исторический backfill `RES-02` в
`data/hypotheses/res-02-line-movement/away-open-to-h1-drop-0.03/`
(`protocol-v1.json`, `eval-20261226T145814Z-13f2d2cf1725.json`,
`protocol_hash=13f2d2cf1725...`, `REJECT_CANDIDATE`, `gate_m1_evidence=false`);
provenance и пометка «не машинный пересчёт» — в `dataset.extra`, `notice`,
`reasons`; `data/hypotheses/README.md`, `RES-02`, `ADR-0040`,
`docs/research/hypothesis-evaluation.md`, `STATE.md`, `04-capability-map.md`,
`questions.md` и сессия обновлены; тест данных реестра в `HypothesisSchemaTest`
(71 тест в `validate/hypothesis`); `mvn verify` — 345 unit + 15 IT, 0
failures/errors; `openspec validate --specs --strict` — 10 passed;
схема/Gate M1/денежные capability/`pom.xml` не менялись.
**Сессия 56 (закрыта):** `add-market-line-port` реализован и архивирован:
`MarketLinePort` (`latest`/`history`, `LineMarket` `X1X2`/`AH`/`OU`,
`MarketLine` c `at` — временем исполнимой линии, без `observedAt`) и
исторический `ParquetMarketLineAdapter` для `data/archive-movement/`
(срез + `rest/`, DuckDB JDBC); `REQ-FEED-008…009` синхронизированы в
`openspec/specs/feed/spec.md`; `ADR-0041`, `Q-0045` closed; только
порт+адаптер, без хранилища/live; 7 новых тестов; `mvn verify` — 352 unit +
15 IT, 0 failures/errors; `openspec validate --specs --strict` — 10 passed;
`pom.xml` — только `duckdb_jdbc`; документы/сессия/коммит.
**Сессия 57 (закрыта):** `add-line-observation-source` реализован и
архивирован: `LineObservationSource` поверх `MarketLinePort` и
`ParquetLineMatchSource` (`data/archive-movement/matches.parquet`, срез +
`rest/`), `LineDropObservationRule` по параметрам протокола `RES-02`;
`Observation` только `X1X2`/`OU_2_5`, `AH`/иные линии отвергаются;
`REQ-VALIDATE-012…013` синхронизированы в `openspec/specs/validate/spec.md`;
`ADR-0042`; 7 новых тестов; `mvn verify` — 359 unit + 15 IT, 0 failures/errors;
`openspec validate --specs --strict` — 10 passed; документы/сессия/коммит.
**Сессия 58 (закрыта):** отменено ограничение «новая гипотеза — только на
новых данных» для exploratory-слоя (`ADR-0043`): архив `data/archive-movement/`
можно переиспользовать при обязательной пре-регистрации; результаты остаются
exploratory (`gate_m1_evidence=false`), Gate M1 требует независимого OOS;
`RES-02` не переписан, добавлена поправка в `docs/research/line-movement-oos.md`,
`docs/research/hypothesis-evaluation.md`, `docs/04-capability-map.md`, сессия/
коммит; код/схемы/`data/hypotheses/`/`openspec/specs/` не менялись.
**Сессия 59 (закрыта):** `add-line-http-api` реализован и архивирован:
read-only HTTP API `/api/lines/latest`/`history`, Spring-бины `MarketLinePort`
и `ObservationSource`, `MarketLineBatchSource` и чанковое чтение (500) в
`ParquetMarketLineAdapter`/`LineObservationSource`; `REQ-FEED-010…011`
синхронизированы (11 требований); `ADR-0044`; `mvn clean verify` — 364 unit +
15 IT, 0 failures/errors; `openspec validate --specs --strict` — 10 passed;
маппинг `match_id` в `CAP-CATALOG` и auth/rate limit вынесены отдельно.
**Сессия 60 (закрыта):** `add-totals-poisson-strategy` реализован и
архивирован: `TotalsFeatures`/`TotalsFeatureSource` и
`ArchiveTotalsFeatureSource` (PIT-голы), `TotalsPoissonStrategy`
(`totals-poisson-ou25`, `OU_2_5`), totals-конфиг/схема и `StrategyConfigJson`,
выбор стратегии в `ArchiveRunner`/`ArchiveRunCli`; `REQ-STRATEGY-011…012`
синхронизированы (12 требований); `ADR-0045`; `mvn clean verify` — 384 unit +
15 IT, 0 failures/errors; `openspec validate --specs --strict` — 10 passed;
первый exploratory-прогон totals — `data/runs/2026-12-26T17-55-45Z/`
(17 528 ставок, ROI −7.72%, `REFUSED`: на тот момент не был подключён Pinnacle
closing OU; `Q-0049` закрыт в сессии 61, ROI ниже порога; `Q-0048` deferred).
**Сессия 61 (закрыта):** `add-pinnacle-ou-closing` реализован и архивирован:
`PC>2.5`/`PC<2.5` маппятся в `PINNACLE/OU_2_5/CLOSING`, `parserVersion=feed-csv-v2`,
частичные `PC`-колонки отклоняются, невалидная пара — карантин; `REQ-FEED-012`
синхронизировано (12 требований); `ADR-0046`; `Q-0049` закрыт; `mvn clean verify`
— 388 unit + 15 IT, 0 failures/errors; `openspec validate --specs --strict` — 10
passed; перепрогон totals `data/runs/2026-12-27T00-06-49Z/` (17 532 ставки,
ROI −7.69%, `REFUSED`: `CALIBRATION_FAILED` по 10 лигам, CLV 20 записей
отрицательные, `LEAK_SUSPECTED` по lookback).
**Сессия 62 (закрыта):** discovery `MVP-0b` (`ADR-0047`): выбран 3b-paper с
тонким денежным seam, ограничения «только NBA + free/open»; после проверки 13
кандидатов первый срез сужен до **FT** (moneyline 2-way, point spread/handicap,
total), H1/Q1–Q4 отложены (`Q-0055`). `Q-0050` закрыт: источник — Odds-API.io
Historical Closing Odds Sample 2025-26 (HuggingFace, v1.1.0, CC BY 4.0;
963 матча, 23 047 строк odds, 10 букмекеров, closing ML/Spread/Totals на FT,
финальный счёт/OT; без Pinnacle, периодов и четвертных линий); данные в
репозиторий не добавлены. Открыты `Q-0051` (расчёт FT/push/OT), `Q-0052`
(эталон CLV без Pinnacle), `Q-0053` (форма seam); `Q-0054`/`Q-0055` deferred;
код/спеки/change/`pom.xml`/`data/` не менялись, Gate 1 `MVP-0b` не открыт.
Прежние варианты сессии 62 (новая totals-модель/гипотеза или маппинг
`data/archive-movement` → `CAP-CATALOG`) отложены.
**Сессия 63 (закрыта):** discovery `MVP-0b` (`ADR-0047`): закрыты `Q-0051`
(все FT-рынки по финальному счёту включая OT; push на целой линии —
`PositionSettled(payout=stake, profit=0)` и отдельный исход `PUSH`, не `VOID`),
`Q-0052` (CLV только исследовательский: консенсус ≥3 букмекеров на одной линии,
Shin основной/proportional контроль с совпадением знака, равновесное среднее;
ставки без эталона вне CLV, но в ROI; покрытие строк ≥3 книги: ML 99.9%,
Spread 80.3%, Totals 72.2%; `ADR-0010`/`ADR-0012`/`GateM1`/`PolicyCertificate`
не меняются, на архиве Gate M1 для баскетбола недостижим) и `Q-0053` (общий
спортивно-нейтральный `MarketKey` в `LegIntent`/`RiskConstitution`/
`PolicyContract`/`Stratum`/`PolicyCertificate`/`LedgerEventCodec`/стратах
валидации; спортивные типы/правила/settlement/фиды/каталог/стратегии/CLV
раздельно и маппятся в ключ на границе; обратная совместимость не
поддерживается, legacy/dual-format не делаем; точная грамматика и состав
`allowedMarkets` — в change/design); обновлены `docs/questions.md`,
`docs/01-scope.md`, `docs/02-glossary.md`, `docs/04-capability-map.md`,
сессия 63. Код/спеки/change/`pom.xml`/данные/тесты не менялись; данные архива
в репозиторий не добавлены; Gate 1 `MVP-0b` не открыт; Gate M1 не ослаблен.
**Сессия 64 (закрыта):** Gate 1 `MVP-0b` открыт change-ом
`add-mvp0b-basketball`: proposal, design (грамматика `MarketKey`,
`allowed_markets` wildcard `*` по линии, FT-расчёт/`PUSH`, feed/PIT/покрытие,
консенсусный CLV, контракт/конфиг стратегии-заглушки), tasks; дельты `risk`
(`REQ-RISK-004`), `ledger` (`REQ-LEDGER-008`), `validate`
(`REQ-VALIDATE-014`); новые capability `basketball`, `basketball-feed`,
`basketball-strategy`, `basketball-validate`; 6 JSON-схем в `design/`;
`Q-0056` (содержательная стратегия/модель/фичи) deferred, не блокирует Gate 1.
`openspec validate add-mvp0b-basketball --strict` — valid, `--specs --strict`
— 10 passed; `ADR-0047`, `questions.md`, `01-scope.md`,
`04-capability-map.md`, `STATE.md`, сессия 64 обновлены. Код/спеки/тесты/
`pom.xml`/`data/` не менялись; данные Odds-API.io не импортированы;
Gate M1 не ослаблен.
**Сессия 65 (закрыта):** change `add-mvp0b-basketball` применён и архивирован
(`openspec/changes/archive/2026-12-27-add-mvp0b-basketball/`, 30/30 задач):
общий `MarketKey` в `LegIntent`/`RiskConstitution`/`AccountRiskGate`/`Stratum`/
`PolicyCertificate`/`LedgerEventCodec`/`Strata`/`GateM1`/отчётах (wildcard `*` по
линии в `allowed_markets`, legacy enum отклоняется); баскетбольный домен/каталог/
FT-`PUSH` (`SPREAD = homeScore + line − awayScore`), feed Odds-API.io 2025-26
(PIT `CLOSING`, карантин, покрытие), стратегия-заглушка, исследовательский
консенсусный CLV (Shin/proportional), paper-раннер/CLI и отчёты; сырьё
импортировано в `data/basketball/odds-api-io-2025-26/` (CC BY 4.0, атрибуция,
sha256); paper-прогон `data/basketball/runs/2026-12-27T03-44-37Z/`: 919 ставок,
ROI −6.05%, CLV Shin −0.0501 / proportional −0.0418, 2 ставки вне CLV, 1 строка
карантина, `gate_m1_evidence=false`, `certificate=null`. Спеки синхронизированы
(14 требований, `--specs --strict` — 14 passed); `mvn clean verify` — 420 unit +
15 IT, 0 failures/errors. `Q-0056` (содержательная стратегия) deferred; Gate M1/
Pinnacle/футбольные прогоны не ослаблены, live нет (`ADR-0013`).
**Сессия 66 (закрыта):** `Q-0056` закрыт (`ADR-0048`), change
`add-basketball-totals-strategy` реализован и архивирован (8/8 задач):
`basketball-totals-pace-ou` (PIT-средние очки команд + нормальное
распределение, только полуцелые `Totals`), консенсусная входная цена
`MARKET_AVG` (полуцелая линия с максимумом книг, среднее сырых кэфов,
`min_consensus_bookmakers`, отсутствие линии — пропуск), `BasketballStrategyPort`
с `priceSource`/`entryPrice`, явный `basketball-totals-strategy-config-v1`;
paper-прогон `data/basketball/runs/2026-12-27T04-09-27Z/`: 626 ставок, ROI
−9.23%, CLV Shin −0.0553 / proportional −0.0554 (n=623, 3 ставки вне CLV),
`gate_m1_evidence=false`, `certificate=null` (отрицательный результат
зафиксирован как есть). `mvn clean verify` — 425 unit + 15 IT, 0 failures/errors;
`openspec validate --specs --strict` — 14 passed; `Q-0054`/`Q-0055` deferred;
Gate M1/Pinnacle/футбольные прогоны не ослаблены, live нет (`ADR-0013`).
**Сессия 67 (следующая):** направление не выбрано; варианты — пре-регистрация
и OOS-проверка гипотезы тотала с фиксированными параметрами/разбиением по
датам (`ADR-0040`), либо следующий срез/вопрос из `STATE.md`/`questions.md`;
`Q-0054`/`Q-0055` остаются deferred. Режим AL-1 paper, live-адаптеров нет
(`ADR-0013`), Gate M1 не пройден.
