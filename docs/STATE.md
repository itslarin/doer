---
id: STATE
updated: 2026-12-25
---

# Где мы

**Фаза:** `add-feed` архивирован (`2026-12-25-add-feed`), `add-validate` архивирован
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

**Реализован хвост `add-accounts` (`CAP-CONTROL`/`CAP-REPORT`, задачи 26–31):**
`User`/`AccountMembership` (`OWNER`/`WORK`/`VIEW`, ровно один `OWNER` на счёт индексом
`ux_account_membership_owner`), `ACCOUNT_OPEN` вне доменной модели (bootstrap-список
`doer.control.account-open-user-ids`); проверка ролей на границе `ControlService`
до операции без побочных эффектов; холодная версионируемая конфигурация барьеров
(`opening_barrier_config`; лимит/окно, интервал, задержка после останова,
минимальный genesis; fail closed в live); атомарное открытие счёта (`account` +
якорь + genesis `EnvelopeOpened` + `OWNER` + запись журнала) и append-only журнал
открытий `account_opening`; отчёт `AccountReport` со строкой открытия отдельно от
счётчика касаний. Миграция `db/changelog/control/2026-12-25-control.sql`.
Незакрытая задача `add-accounts` (`34/35`) — задача 18: семантика свёртки Ledger
(`Q-0039`) и check-and-reserve (`Q-0022`), блокер Gate 1 `CAP-LEDGER`/`CAP-EXEC`.
Детектор холодного состояния ждёт `Q-0011`; числа барьеров — `Q-0038`; отложенное
ослабление параметров — `REQ-CONTROL-001`/`REQ-CONTROL-002` вне задач 26–31.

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
| `openspec/specs/validate/spec.md` | accepted (7 требований; change `add-validate` архивирован 2026-12-25) | **L3-implementable** |
| `openspec/changes/archive/2026-12-25-add-validate/` | archived (21/21 задач; delta и design сохранены) | **L3-implementable** |
| `openspec/changes/add-accounts/` | draft (34/35 задач; спеки + задачи; `--strict` зелёный; `CAP-CONTROL`/`CAP-REPORT` задачи 26–31 закрыты; осталась задача 18 — `Q-0039`/`Q-0022`) | L2 |
| `docs/adr/` | 24 файла, ADR-0001…0024 (`ADR-0006` superseded) | L1–L3 |
| код: `shared`, порты, `db/changelog`, `ledger`-адаптер/`LedgerFold`, `catalog`/`feed` (CSV + PIT, coverage, `seasonMarketClv`, `kickoff_time_missing`, per-market `clvEligible`, `reparse` с lookback, `result` с offset, атрибуция ставки сезон/лига/вероятность/исход), `exec` (paper), `control` (`User`/`AccountMembership`/роли/`AccountOpenAuthority`, `OpeningBarriers`, `ControlService` с атомарным открытием счёта, `JdbcControlStore`, cold-конфигурация барьеров, журнал открытий), `report` (`AccountReport` — строка открытия отдельно от касаний), `strategy`/`staking`/`risk` (заглушки скелета), replay, `validate` (контракт/JSON, `MarginRemoval`, `ClvCalculator`, `ClusterBootstrap`, `Strata`/Holm, `Calibration`, `RunSensitivity`, `ValidationReportBuilder`, `RunValidation`, `GateM1`, `PolicyTriple`/`isValidFor`, `ConstitutionThresholds`, `SizingStress`) | есть, собирается, тесты проходят (включая Testcontainers Postgres) | — |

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
| ADR-0022 | роли и доступ: `User` + `Role` + `AccountMembership` (`OWNER`/`WORK`/`VIEW`), право `ACCOUNT_OPEN` — глобальное вне членства; закрывает `Q-0036` | accepted (реализовано: `CAP-CONTROL`, задачи 26–27, 31) |
| ADR-0023 | барьеры открытия счёта — проверяемый механизм + холодная конфигурация, журнал открытий отдельно от касаний; закрывает `Q-0035`, числа — `Q-0038` | accepted (реализовано: `CAP-CONTROL`/`CAP-REPORT`, задачи 26, 28–31) |
| ADR-0024 | протокол `CAP-VALIDATE`: CLV/Shin+proportional, страты и кластерный bootstrap, gate M1 и `PolicyCertificate`, lookback 72 ч и offset 48 ч с сеткой 24/48/72/120, `LEAK_SUSPECTED`, покрытие Pinnacle, `Europe/London`/23:59; закрывает `Q-0025`/`Q-0028`/`Q-0029`/`Q-0040` | accepted (реализованы все задачи 1.1–8.2, 21/21) |

## Gate и exit criteria
- **Gate 1 `CAP-VALIDATE`:** пройден и архивирован (`2026-12-25-add-validate`) — спека
  `openspec/specs/validate/spec.md` `L3-implementable`, блокирующих
  `Q` нет (`Q-0025`/`Q-0028`/`Q-0029`/`Q-0040` закрыты `ADR-0024`; `Q-0014` — пороги из
  конституции счёта, параметр), у каждого требования `REQ-VALIDATE-001…007` сценарии и
  источник, контракт `validate-report.schema.json` машиночитаем, `openspec validate
  --specs --strict` зелёный (2 passed: `feed`, `validate`).
- **Gate M1:** не пройден; live и реальные деньги только после CLV > 0 out-of-sample
  (`ADR-0010`), `PolicyCertificate` для тройки счёта (`ADR-0020`) и чисел в `05-nfr.md`;
  остаётся блокировка `Q-0038` для live/M1 и `Q-0039` для Gate 1 `CAP-LEDGER`/`CAP-EXEC`.
- **Закрыто `CAP-CONTROL`/`CAP-REPORT` (`add-accounts`, задачи 26–31):** `User` /
  `AccountMembership` / ровно один `OWNER` (схема и сервис), `ACCOUNT_OPEN` вне
  доменной модели; проверка ролей до операции без побочных эффектов; холодная
  версионируемая конфигурация барьеров и проверка до genesis (fail closed в live);
  атомарное открытие счёта и append-only журнал открытий; строка отчёта отдельно от
  касаний; тесты (`ControlServiceTest` 9, `OpeningBarriersTest` 5, `AccountReportTest`
  1, `ControlServiceIT` 6 на Postgres/Testcontainers). `mvn verify` — 144 unit + 7 IT,
  0 failures/errors; `openspec validate add-accounts --strict` зелёный.
  Осталась задача 18 (`Q-0039`/`Q-0022`) — блокер Gate 1 `CAP-LEDGER`/`CAP-EXEC`.
- **Закрыто `add-validate`:** 21/21 задач; `mvn verify` — 129 unit + `ReplaySmokeIT`,
  0 failures/errors; отчёт валидируется по `validate-report.schema.json` и детерминирован
  при том же seed.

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
**Срез (кандидат):** снятие `Q-0039` (семантика свёртки Ledger для событий
исполнения) и `Q-0022` (граница транзакции check-and-reserve) → Gate 1
`CAP-LEDGER`/`CAP-EXEC` и закрытие последней задачи `add-accounts` (18) с архивацией
change. Альтернатива — иной приоритет по `STATE.md` (например, оформить архив
`add-accounts` с открытым остатком или взяться за `CAP-INTAKE`/`CAP-RISK`).
Gate M1 — целевой критерий, live нет; режим AL-1 paper.
**Цель:** зафиксировать решения по `Q-0039`/`Q-0022` (ADR/уточнение спеки) и
подготовить Gate 1 `CAP-LEDGER`/`CAP-EXEC`; либо выбрать иной срез.
**Exit:** решение по `Q-0039`/`Q-0022` оформлено ADR/спекой (или зафиксирован иной
срез), `openspec validate --strict` зелёный, `STATE.md`/сессия/коммит обновлены.
