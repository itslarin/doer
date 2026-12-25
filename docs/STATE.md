---
id: STATE
updated: 2026-12-25
---

# Где мы

**Фаза:** `add-feed` архивирован (`2026-12-25-add-feed`), основная спека —
`openspec/specs/feed/spec.md` (7 требований, `--strict` зелёная). Срез
`CAP-VALIDATE` реализован полностью: change `add-validate` — все 4 артефакта готовы
(`proposal`, `specs/validate/spec.md` — 7 требований, `design.md` +
`validate-report.schema.json`, `tasks.md` — 21/21), `openspec validate add-validate
--strict` зелёный, change готов к архивации. Gate 1 `CAP-VALIDATE` пройден: спека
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
Роли/доступ (`ADR-0022`) и механизм барьеров открытия (`ADR-0023`) зафиксированы;
числовые значения — `Q-0038`.

Строится тонкий сквозной скелет: порты и доменный словарь в коде, схема БД (Liquibase) —
первый срез. Ledger-адаптер поверх схемы реализован (append под `FOR UPDATE` якоря счёта
с `commit_seq`, fold проекций по `accountId`); миграции проверены на чистом Postgres
(Testcontainers). Семантика свёртки исполнения тонкого скелета зафиксирована в
`LedgerFold` и вынесена в `Q-0039` до Gate 1.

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
| `05-nfr.md` | draft | L1 (числа ждут Q-0005, Q-0038 и др.) |
| `research/venue-economics.md` | accepted | L2 |
| `openspec/specs/feed/spec.md` | accepted (7 требований; change `add-feed` архивирован 2026-12-25) | L2 |
| `openspec/changes/archive/2026-12-25-add-feed/` | archived (37/37 задач; delta и design сохранены) | L2 |
| `openspec/changes/add-accounts/` | draft (28/35 задач; спеки + задачи; `--strict` зелёный) | L2 |
| `openspec/changes/add-validate/` | draft (4/4 артефакта, `--strict` зелёный; **21/21 задач** — контракт/CLV, статистика/калибровка, чувствительность/время, отчёт/gate M1/сертификат/пороги, сайзинг/стресс, закрытие; готов к архивации) | **L3-implementable** (спека `validate`) |
| `docs/adr/` | 24 файла, ADR-0001…0024 (`ADR-0006` superseded) | L1–L3 |
| код: `shared`, порты, `db/changelog`, `ledger`-адаптер/`LedgerFold`, `catalog`/`feed` (CSV + PIT, coverage, `seasonMarketClv`, `kickoff_time_missing`, per-market `clvEligible`, `reparse` с lookback, `result` с offset, атрибуция ставки сезон/лига/вероятность/исход), `exec` (paper), `strategy`/`staking`/`risk` (заглушки скелета), replay, `validate` (контракт/JSON, `MarginRemoval`, `ClvCalculator`, `ClusterBootstrap`, `Strata`/Holm, `Calibration`, `RunSensitivity`, `ValidationReportBuilder`, `RunValidation`, `GateM1`, `PolicyTriple`/`isValidFor`, `ConstitutionThresholds`, `SizingStress`) | есть, собирается, тесты проходят (включая Testcontainers Postgres) | — |

## Ключевые числа (RES-01)
27 997 матчей · маржа рынка 5.51%, Pinnacle 3.13% · sd движения линии 0.0765 ·
CLV: 225 ставок при крае 1% (vs 38 416 по ROI). Валидация только по ROI невозможна.
Покрытие Pinnacle closing: 92% в целом, 46% в сезоне 25/26 (исключается ≈54%).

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
| ADR-0018 | открытие счёта после исчерпания — только холодная операция с отдельной ролью открытия и барьерами; произвольное число одновременно открытых счетов; исчерпание одного не останавливает другие | accepted |
| ADR-0019 | открытие счёта — холодная provisioning-операция вне `NFR-05`/M2; требует отдельной роли открытия, роли открытия и работы могут различаться по счетам; ролевая модель — `ADR-0022` | accepted |
| ADR-0020 | gate M1, `PolicyCertificate` и цель M4 — на счёт: у каждого счёта своя история, ожидания и критерии; доказательство и сертификат не переносятся между счетами | accepted |
| ADR-0021 | источник котировки — `BookmakerId` (`Quote.bookmakerId`, `PricePort.latest(bookmakerId)`), `VenueId` — площадка исполнения; закрывает `Q-0037` | accepted |
| ADR-0022 | роли и доступ: `User` + `Role` + `AccountMembership` (`OWNER`/`WORK`/`VIEW`), право `ACCOUNT_OPEN` — глобальное вне членства; закрывает `Q-0036` | accepted (требования; реализация — `CAP-CONTROL`) |
| ADR-0023 | барьеры открытия счёта — проверяемый механизм + холодная конфигурация, журнал открытий отдельно от касаний; закрывает `Q-0035`, числа — `Q-0038` | accepted (требования; реализация — `CAP-CONTROL`/`CAP-REPORT`) |
| ADR-0024 | протокол `CAP-VALIDATE`: CLV/Shin+proportional, страты и кластерный bootstrap, gate M1 и `PolicyCertificate`, lookback 72 ч и offset 48 ч с сеткой 24/48/72/120, `LEAK_SUSPECTED`, покрытие Pinnacle, `Europe/London`/23:59; закрывает `Q-0025`/`Q-0028`/`Q-0029`/`Q-0040` | accepted (реализованы все задачи 1.1–8.2, 21/21) |

## Gate и exit criteria `add-validate`
- **Gate 1 `CAP-VALIDATE`:** пройден — спека `validate` `L3-implementable`, блокирующих
  `Q` нет (`Q-0025`/`Q-0028`/`Q-0029`/`Q-0040` закрыты `ADR-0024`; `Q-0014` — пороги из
  конституции счёта, параметр), у каждого требования `REQ-VALIDATE-001…007` сценарии и
  источник, контракт `validate-report.schema.json` машиночитаем, `--strict` зелёный.
- **Gate M1:** не пройден; live и реальные деньги только после CLV > 0 out-of-sample
  (`ADR-0010`), `PolicyCertificate` для тройки счёта (`ADR-0020`) и чисел в `05-nfr.md`;
  остаётся блокировка `Q-0038` для live/M1 и `Q-0039` для Gate 1 `CAP-LEDGER`/`CAP-EXEC`.
- **Exit criteria реализации `add-validate`:** все 21 задача `tasks.md` выполнены;
  `mvn test`/`mvn verify` зелёные, тесты покрывают все сценарии `REQ-VALIDATE-001…007`
  (включая кластерный bootstrap/Holm, `LEAK_SUSPECTED`, отказ gate M1 с числами,
  `producesEvidence=false`); отчёт валидируется по `validate-report.schema.json` и
  детерминирован при том же seed; чувствительность lookback/offset (4+4 прогона),
  покрытие по сезону/рынку, сайзинг/стресс с порогами из конституции; docs/STATE/сессия
  обновлены; `openspec validate --strict` зелёный. **Прогресс: 21/21** (задачи 1.1–8.2
  выполнены; `mvn verify` — 129 unit + `ReplaySmokeIT`, 0 failures/errors).

## Открытые вопросы (реестр в `questions.md`)
Блокеров текущего среза нет. Закрыты 2026-12-25 в `ADR-0024`: **Q-0025** (выборка без
Pinnacle), **Q-0028** (lookback/чувствительность), **Q-0029** (момент расчёта
результата), **Q-0040** (`Europe/London`/пустое `Time`). Ранее закрыты: `Q-0031`
(`ADR-0017`), `Q-0032` (`ADR-0018`), `Q-0033` (`ADR-0020`), `Q-0034` (`ADR-0019`),
`Q-0035` (`ADR-0023`), `Q-0036` (`ADR-0022`), `Q-0037` (`ADR-0021`).
Открыты: **Q-0005** — таблица «Числа, которых здесь нет» в `05-nfr.md`;
**Q-0014** (deferred) — пороги конституции (P(ruin), просадка), параметр для `validate`;
**Q-0022** — граница транзакции check-and-reserve (спека `CAP-LEDGER`);
**Q-0024** — execution haircut для live; **Q-0038** — числовые значения параметров
барьеров открытия (блокирует live/gate M1, не текущий срез); **Q-0039** — семантика
свёртки Ledger для событий исполнения (блокирует Gate 1 `CAP-LEDGER`/`CAP-EXEC`).

## Следующая сессия
**Срез:** завершение `CAP-VALIDATE` — архивация change `add-validate` (перенос дельты в
`openspec/specs/validate/spec.md`) и выбор следующего среза (кандидаты: хвост
`add-accounts` / `CAP-CONTROL` — 7 задач; либо снятие `Q-0039`/`Q-0022` и Gate 1
`CAP-LEDGER`/`CAP-EXEC`). Gate M1 — целевой критерий, live нет; режим AL-1 paper.
**Цель:** архивировать `add-validate` (`openspec validate --specs --strict` зелёный) и
зафиксировать следующий срез в `STATE.md`.
**Exit:** `openspec/specs/validate/spec.md` синхронизирована, change в `archive/`,
`STATE.md`/сессия/коммит обновлены.
