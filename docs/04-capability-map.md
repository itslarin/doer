---
id: CAPMAP
status: draft
maturity: L1-outlined
updated: 2026-12-27
sources: [DOMAIN, RES-01, RES-02, J-01..J-08, ADR-0017, ADR-0018, ADR-0019, ADR-0022, ADR-0023, ADR-0024, ADR-0025, ADR-0026, ADR-0027, ADR-0028, ADR-0029, ADR-0030, ADR-0031, ADR-0032, ADR-0033, ADR-0038, ADR-0039, ADR-0040, ADR-0045, ADR-0046, ADR-0047, sessions/2026-12-25-13-add-validate, sessions/2026-12-25-20-execution-fold-reserve, sessions/2026-12-25-21-q0038-no-opening-barriers, sessions/2026-12-25-23-add-risk-staking, sessions/2026-12-25-24-risk-contract-ledger-open-orders, sessions/2026-12-25-25-staking-policy-config-versions, sessions/2026-12-25-26-stop-start-admission, sessions/2026-12-25-27-archive-add-risk-staking, sessions/2026-12-25-28-choose-report-slice, sessions/2026-12-25-29-add-report, sessions/2026-12-25-30-implement-add-report, sessions/2026-12-25-31-archive-add-report, sessions/2026-12-25-32-choose-catalog-slice, sessions/2026-12-25-33-add-catalog, sessions/2026-12-25-34-implement-add-catalog, sessions/2026-12-25-35-archive-add-catalog, sessions/2026-12-25-36-choose-strategy-slice, sessions/2026-12-25-37-add-strategy, sessions/2026-12-25-40-full-archive-run, sessions/2026-12-25-41-archive-in-repo, sessions/2026-12-25-42-run-results-in-repo, sessions/2026-12-26-49-archive-movement-in-repo, sessions/2026-12-26-50-archive-movement-rest-in-repo, sessions/2026-12-26-51-line-movement-oos, sessions/2026-12-26-53-hypothesis-evaluation-apply, sessions/2026-12-26-54-archive-hypothesis-evaluation, sessions/2026-12-26-55-backfill-res02, sessions/2026-12-26-56-market-line-port, sessions/2026-12-26-57-line-observation-source, sessions/2026-12-26-58-reuse-archive-hypotheses, sessions/2026-12-26-59-line-http-api, sessions/2026-12-26-60-add-totals-poisson-strategy, sessions/2026-12-27-61-pinnacle-ou-closing, sessions/2026-12-27-62-basketball-parallel-slice, sessions/2026-12-27-63-mvp0b-rules-clv-seam, sessions/2026-12-27-64-open-gate1-mvp0b, sessions/2026-12-27-65-apply-mvp0b, sessions/2026-12-27-66-basketball-totals-strategy]
open_questions: [Q-0042, Q-0043, Q-0044, Q-0046, Q-0055]
---

# Карта capability

| ID | Отвечает за | Не владеет | Journeys | Срез |
|---|---|---|---|---|
| `CAP-INTAKE` | Publication→Signal, адаптеры источников, дедуп, TTL, эскалация | оценкой, сайзингом, разрешением имён | J-02, J-03 | MVP-2 |
| `CAP-CATALOG` | идентичность: Event/Market/Selection, алиасы, venue-specific типы рынков, примитивы матчинга | ценами, результатами | J-01,02,03,07 | **MVP-0** |
| `CAP-FEED` | временные ряды: PriceQuote, Result, исторические коэффициенты, нормализация схем | идентичностью, решениями | J-01, J-07 | **MVP-0** |
| `CAP-STRATEGY` | SignalAssessment, композиция, IntentAssessment, версии стратегий | размером, лимитами | J-01, J-07 | **MVP-0** |
| `CAP-STAKING` | StakingPolicy-плагины, размер от Available счёта | лимитами, допуском | J-01, J-07 | MVP-1 |
| `CAP-RISK` | конституция счёта, потолки, `BetDecision` | политиками сайзинга, детекторами | J-01,05,06 | MVP-1 |
| `CAP-DETECT` | Detector-плагины, `Observation` | решениями, лимитами | J-01, J-05 | MVP-2 |
| `CAP-EXEC` | Venue-адаптеры, Order/Fill, отмена, перепроверка цены | размером, лимитами, истиной о деньгах | J-01, J-05 | MVP-1 |
| `CAP-LEDGER` | append-only события счёта, проекции Bankroll/Exposure/Available/Reserved/Position по счёту | решениями | J-01,06,08 | MVP-1 |
| `CAP-VALIDATE` | backtest, OOS/walk-forward, CLV, MC сайзинга, стресс, `PolicyCertificate` | стратегиями и политиками как объектами | J-07 | **MVP-0** |
| `CAP-REPORT` | отчёты, track record Source/Strategy, метрики по счёту, отдельный учёт открытий | сырыми данными | J-08 | MVP-1 |
| `CAP-CONTROL` | версии конфигурации счёта, отложенное ослабление, cold-state, режимы AL × paper/live, стоп, роли/членство и доступ, журнал открытий | содержанием стратегий и лимитов | J-04, J-05 | MVP-1 |
| `CAP-BASKETBALL` | доменные типы баскетбола, `BasketballMarketKey`/`MarketKey`, каталог NBA, расчёт FT и `PUSH` | ценами, результатами, деньгами | J-01, J-07 | **MVP-0b** |
| `CAP-BASKETBALL-FEED` | адаптер Odds-API.io 2025-26 (NBA), provenance/CC BY 4.0, PIT закрытия/результаты, карантин, покрытие консенсуса | идентичностью, стратегиями, деньгами | J-01, J-07 | **MVP-0b** |
| `CAP-BASKETBALL-STRATEGY` | `BasketballStrategyPort`/оценка/`entryPrice`, заглушка (`producesEvidence=false`) и `basketball-totals-pace-ou` (PIT-модель тотала + консенсус `MARKET_AVG`), явные конфиги | ставкой, лимитами, ордерами | J-01, J-07 | **MVP-0b** |
| `CAP-BASKETBALL-VALIDATE` | исследовательский консенсусный CLV, paper-прогон/отчёт `MVP-0b`, границы не-Gate M1 | Gate M1/сертификатом, live | J-07 | **MVP-0b** |

## Владение journeys
J-01 → STRATEGY · J-02, J-03 → INTAKE · J-04, J-05 → CONTROL · J-06 → LEDGER · J-07 → VALIDATE · J-08 → REPORT.
Каждый journey имеет владельца, каждая capability покрывает ≥1 journey.

## Граница изоляции счетов (`ADR-0017`)
`Account` — изолированный закрытый банкролл. У каждого счёта собственный genesis
`EnvelopeOpened`, своя конституция, `StakingPolicy`, лимиты, `PolicyCertificate`,
track record и отчётность; проекции всех capability — в разрезе счёта. Пополнение
существующего счёта и переводы между счетами невыразимы; открытие нового счёта —
единственный источник нового капитала. Число одновременно открытых счетов
произвольно; исчерпание одного счёта останавливает только его. Gate M1,
`PolicyCertificate` и цель M4 — на счёт (`ADR-0020`); условия открытия — `ADR-0018`
(холодная операция с правом `ACCOUNT_OPEN`), количественных барьеров нет (`ADR-0026`,
`Q-0038` закрыт), журнал открытий — `ADR-0023`; роль открытия отделена от роли
работы со счётом (`ADR-0019`), ролевая модель и доступ — `ADR-0022`.

## Срезы
- **Тонкий исполнитель (текущий):** все модули контура минимальны и связаны портами:
  `catalog`, `feed` (CSV), `staking` (per-account `StakingPolicy`), `risk` (per-account
  `RiskConstitution`/`AccountRiskGate`, активный `PolicyCertificate`), `exec` (paper),
  `ledger`, `control` (paper, версии конфигурации, стоп/старт), `report`.
  `strategy` — baseline `baseline-elo-form` (`producesEvidence=true`,
  `ADR-0030`); `StubStrategy` сохранён для smoke/совместимости.
- **Контур валидации:** `validate` (backtest = replay того же исполнителя), CLV-метрика
  (Shin основной + proportional контроль), gate M1 и отчёт чувствительности
  (`add-validate`, `ADR-0024`); калибровка проверяет гипотезы на построенном исполнителе.
- **Срез `CAP-REPORT`:** change `add-report` (сессия 29, Gate 1 пройден) — контракт
  `account-report-v1` (метрики счёта, объёмный fill rate, доля авто-разрешения `null`
  без intake), append-only track record `Source`/`Strategy` в разрезе счёта и версии,
  цель M4 и критерии M1 на счёт, справочная сводка (`ADR-0028`); `REQ-REPORT-004`
  сохраняется; change архивирован (`2026-12-25-add-report`).
- **Срез `CAP-CATALOG`:** change `add-catalog` (сессия 33, Gate 1 пройден;
  реализован сессией 34, 11/11; архивирован `2026-12-25-add-catalog`) — идентичность
  `Event`/`Market`/`Selection` (`TeamId`, `FixtureId`), алиасы, venue-specific
  типы рынков (`VenueMarketMapping`), примитивы сопоставления (exact → alias →
  fuzzy → probabilistic), карантин при неуверенности (`R-08`), пороги
  fuzzy/probabilistic — параметры (`Q-0042`), `catalog-v1` JSON-снимок
  (`ADR-0029`). `CatalogRegistry`/`CatalogService` заменили `ExactMatchCatalog`.
- **Срез `CAP-STRATEGY`:** change `add-strategy` (сессия 37, Gate 1 пройден;
  реализован сессией 38, 11/11; архивирован `2026-12-25-add-strategy`) — baseline-стратегия для
  архивного/paper-прогона одиночных ставок MVP-0: версионируемый контракт
  `StrategyPort`/дескриптор, PIT-фичи архива (Elo, форма, домашний фактор,
  отдых), оценка 1X2 и край, `producesEvidence`, конфиг `strategy-config-v1` без
  дефолтов (`Q-0043`), интеграция в `ReplayRunner`/`RunValidation`, операционный
  слой архивного прогона (`ArchiveCatalogSeeder`/`ArchiveFeedSession`/`ArchiveRunner`);
  полные `SignalAssessment`/композиция из intake — после `CAP-INTAKE` (`ADR-0030`).
- **Totals-плагин `totals-poisson-ou25` (`add-totals-poisson-strategy`, сессия 60;
  `ADR-0045`):** change архивирован
  (`2026-12-26-add-totals-poisson-strategy`; `REQ-STRATEGY-011…012` в
  `openspec/specs/strategy/spec.md`) — `TotalsFeatures`/`TotalsFeatureSource`,
  `ArchiveTotalsFeatureSource` (PIT-окно голов команды и средний тотал лиги),
  `TotalsPoissonStrategy` (независимый Poisson `OU_2_5`, край по полному рынку
  выбранного `BookmakerId`), totals-кодек/схема `strategy-config-v1` без
  дефолтов (`Q-0048`) и выбор стратегии в `ArchiveRunner`/`ArchiveRunCli`;
  baseline `baseline-elo-form`, `ReplayRunner`, `RunValidation`, Gate M1 и
  `PolicyCertificate` не менялись. Первый exploratory-прогон
  `data/runs/2026-12-26T17-55-45Z/`: 17 528 ставок, ROI −7.72%, `REFUSED`
  (`CLV_NOT_SIGNIFICANT`/`COVERAGE_INSUFFICIENT`: тогда не был подключён
  Pinnacle closing `OU_2_5`; `Q-0049` закрыт в сессии 61).
- **Pinnacle closing OU 2.5 (`add-pinnacle-ou-closing`, сессия 61; `ADR-0046`):**
  change архивирован (`2026-12-27-add-pinnacle-ou-closing`; `REQ-FEED-012` в
  `openspec/specs/feed/spec.md`) — `PC>2.5`/`PC<2.5` маппятся в
  `PINNACLE/OU_2_5/CLOSING`, `parserVersion=feed-csv-v2`, частичные `PC`-
  колонки отклоняются, невалидная пара — карантин; `Q-0049` закрыт. Перепрогон
  totals `data/runs/2026-12-27T00-06-49Z/`: 27 966 загружено, 31 в карантине,
  17 532 ставки, ROI −7.69%, `REFUSED` (`CALIBRATION_FAILED` по всем 10 лигам;
  CLV 20 записей отрицательные; Gate M1 не ослаблен).
- **Срез `refine-archive-run`:** change архивирован (`2026-12-25-refine-archive-run`,
  `ADR-0031`) — пакетный архивный прогон (`--seasons`, подкаталоги сезонов),
  артефакты `replay-summary.json`/`validation-report.json` (`validate-report-v1`)/
  `coverage-report.json` (`coverage-report-v1`) + `source/`, агрегация сезонов,
  индексация фич/store/catalog/ledger без изменения PIT-семантики; полный архив
  70 CSV прогнан (27 972 матча, `REFUSED`; CSV хранятся в `data/archive/`,
  `ADR-0032`). `REQ-STRATEGY-008`.
- **Срез `add-run-history`:** change архивирован (`2026-12-25-add-run-history`,
  `ADR-0033`) — `ArchiveRunCli --runs-dir` пишет каждую версию результатов в
  новый каталог `data/runs/<UTC timestamp>/` (дата/время в имени, суффикс `-2`
  при совпадении): отчёты + `strategy-config.json` + `run-manifest.json`
  (`archive-run-manifest-v1`, sha256 входов); raw не дублируется; сохранены
  версии `2026-12-25T20-00-00Z` и `2026-12-25T21-00-00Z`. `REQ-STRATEGY-009`,
  `Q-0044` (deferred). Время генерации/`retrievedAt`/имя версии — системное UTC,
  ручной `--generated-at` удалён (`ADR-0034`, сессия 43).
- **Срез `add-staking-policy-cli`:** change архивирован
  (`2026-12-25-add-staking-policy-cli`, `ADR-0035`) — `--staking-policy` по имени,
  `--staking-version`, повторяемые `--staking-param key=value`;
  `--staking-fraction` удалён; `ArchiveRunner` создаёт политику через
  `DefaultStakingPolicyFactory` до загрузки архива; манифест
  `archive-run-manifest-v2` (`staking_policy{name,version,params}`).
  `REQ-STRATEGY-010`.
- **Срез `add-fixed-flat-staking`:** change архивирован
  (`2026-12-25-add-fixed-flat-staking`, `ADR-0036`) — `FixedFlatStakingPolicy`
  (`fixed-flat-fraction`): `fraction_of_available` от первоначального размера
  счёта (`StakingContext.initialBankroll`), а не от текущего `available`;
  `flat-fraction` сохранён; `REQ-STAKING-001`/`REQ-STAKING-003`.
- **Срез `add-lower-upper-fixed-flat-staking`:** change архивирован
  (`2026-12-25-add-lower-upper-fixed-flat-staking`, `ADR-0037`) —
  `LowerFixedFlatStakingPolicy`/`UpperFixedFlatStakingPolicy`
  (`lower-fixed-flat-fraction`/`upper-fixed-flat-fraction`): доля
  `min`/`max(available, initialBankroll)`; фабрика/контракт/CLI по имени;
  `REQ-STAKING-004`.
- **Исследовательский архив движения линий (`data/archive-movement/`, `ADR-0038`,
  `ADR-0039`, сессии 49/50):** полный набор Kaggle v2 — 36 турниров / 63 597
  матчей 2018–2026 (37 030 203 timestamped-тика, 4 букмекера, 3 рынка),
  сохранён двумя частями: срез 8 лиг (23 596 матчей, 16 348 302 тика,
  89 739 307 Б) + `rest/` 28 остальных турниров (40 001 матч, 20 681 901 тик,
  115 372 192 Б); в `ArchiveRunCli`/CSV не входит, читается портом
  `MarketLinePort`/`ParquetMarketLineAdapter` (`ADR-0041`, сессия 56,
  `Q-0045` closed); права первоисточника — `Q-0046` (deferred). Сессия 51:
  OOS-проверка кандидата «away, open→1h drop ≥ 0.03» на `rest/` —
  `REJECT_CANDIDATE` (`RES-02`, `spikes/line_movement_oos.py`); кандидат в
  стратегию/бэктест не переносится, границы `CAP-STRATEGY`/`CAP-VALIDATE` не
  меняются.
- **Порт рыночных линий (`add-market-line-port`, сессия 56; `ADR-0041`,
  `Q-0045` closed):** change архивирован
  (`2026-12-26-add-market-line-port`; `REQ-FEED-008…009` в
  `openspec/specs/feed/spec.md`) — `MarketLinePort` (`latest`/`history`,
  `LineMarket` `X1X2`/`AH`/`OU`, `MarketLine` c `at` — временем исполнимой
  линии, без `observedAt`, `maxAge` для будущего live) и исторический
  `ParquetMarketLineAdapter` для `data/archive-movement/` (срез + `rest/`,
  DuckDB JDBC); только порт+адаптер, без нового хранилища, `CAP-CATALOG`
  маппинга и live-адаптера; `AH`/произвольные тоталы — сырые линии, MVP
  `Market`/`ArchiveRunCli`/CSV не меняются; Gate M1 и `PolicyCertificate` не
  затрагиваются.
- **Источник наблюдений из линий (`add-line-observation-source`, сессия 57;
  `ADR-0042`):** change архивирован (`2026-12-26-add-line-observation-source`;
  `REQ-VALIDATE-012…013` в `openspec/specs/validate/spec.md`) —
  `LineObservationSource` строит `ObservationBatch` поверх `MarketLinePort` и
  `ParquetLineMatchSource` (`matches.parquet` срез + `rest/`),
  `LineDropObservationRule` читает параметры протокола `RES-02`; `Observation`
  только `X1X2`/`OU_2_5`, `AH`/иные линии отвергаются; `EvaluateHypothesis`,
  OOS, Gate M1 и `PolicyCertificate` не меняются. Сессия 58 / `ADR-0043`:
  exploratory-гипотезы могут повторно использовать `data/archive-movement/`
  (пре-регистрация обязательна; результаты не Gate M1; `RES-02` не переписан).
- **Сервисный слой линий (`add-line-http-api`, сессия 59; `ADR-0044`):**
  change архивирован (`2026-12-26-add-line-http-api`; `REQ-FEED-010…011` в
  `openspec/specs/feed/spec.md`) — read-only HTTP API
  `/api/lines/latest`/`history`, Spring-бины `MarketLinePort` и
  `ObservationSource`, `MarketLineBatchSource` и чанковое чтение (500) в
  `ParquetMarketLineAdapter`/`LineObservationSource`; auth/rate limit и
  маппинг `match_id` в `CAP-CATALOG` — отдельные следующие шаги.
- **Исследовательский слой гипотез (`add-hypothesis-evaluation`, сессии 52–55;
  `ADR-0040`):** change архивирован
  (`2026-12-26-add-hypothesis-evaluation`; `REQ-VALIDATE-008…011` в
  `openspec/specs/validate/spec.md`) в
  `CAP-VALIDATE` — пре-регистрируемый протокол `hypothesis-protocol-v1` и
  append-only реестр `data/hypotheses/` (`protocol-v<N>.json`, `eval-*.json`),
  явное OOS-разбиение (`season`/`tournament`), семейная поправка Holm по
  `family_size` (отсутствующие как `p=1`), отчёт `hypothesis-evaluation-v1` с
  `gate_m1_evidence=false`, решения
  `CONTINUE_RESEARCH`/`REJECT_CANDIDATE`/`INSUFFICIENT_DATA`, порт
  `ObservationSource` (`ReplayObservationSource` из `ReplayReport`; тиковый
  источник — через `MarketLinePort`, отдельное подключение потребителя) и
  `HypothesisCli`
  (`register`/`evaluate`/`list`); 71 тест (70 из сессии 53 + проверка данных
  реестра в сессии 55).
  Сессия 55: `Q-0047` закрыт историческим backfill-ом `RES-02` в реестр
  (`data/hypotheses/res-02-line-movement/away-open-to-h1-drop-0.03/`,
  `REJECT_CANDIDATE`, `gate_m1_evidence=false`; provenance и пометка «не
  машинный пересчёт» в `dataset.extra`/`notice`/`reasons`). Это не Gate M1 и
  не `PolicyCertificate`; Gate M1 и денежные capability не меняются.
- **MVP-2:** `intake`, `detect` — человек как транспорт.
- **Live:** реальные exec-адаптеры + принудительный допуск по сертификату.

## Границы MVP-0
Футбол. Только одиночные ставки. Рынки 1X2 и тотал 2.5 (дискретная развязка).
Азиатский хендикап отложен: возвраты и четвертные линии не сводятся к классификации.
Рынок и лига — **размерности стратификации**, не ограничения скоупа.
Фичи выводятся из самого архива (Elo, форма, домашний фактор, дни отдыха) — внешние фиды не нужны.
Метрики: **CLV — первичная, ROI — подтверждающая** (`ADR-0010`).

## Границы MVP-0b: баскетбол (параллельный срез, `ADR-0047`)
Баскетбол — отдельный срез `MVP-0b` со своими доменными типами, каталогом,
feed-адаптером, стратегиями, конфигами и отчётами; футбольные доменные правила,
рынки и L3-спеки `catalog`/`feed`/`strategy` не меняются. Первый срез рынков —
**только FT**: moneyline (2-way), point spread/handicap и total; H1, четверти
(включая четвертные линии/`HALF_WIN`/`HALF_LOSS`) отложены до free/open-архива с
периодными котировками и счётом (`Q-0055`). Выбран источник (`Q-0050` closed):
free/open sample Odds-API.io 2025-26 (CC BY 4.0; 963 матча NBA, 10 букмекеров,
closing ML/Spread/Totals, финальный счёт/OT; без Pinnacle, периодов и
четвертных/alternate линий); данные в репозиторий пока не добавлены. Расчёт FT
(`Q-0051` closed): все три рынка по финальному счёту включая OT; точное
попадание в целую линию — push, возврат ставки через
`PositionSettled(payout=stake, profit=0)` и отдельный исход `PUSH`; главная
point spread линия — handicap первого среза без заявления полной семантики
азиатского гандикапа. CLV (`Q-0052` closed): только исследовательский
консенсус ≥3 букмекеров на одной линии (Shin основной, proportional контроль,
знак совпадает), не Gate M1; ставки без эталона остаются в ROI, покрытие и
исключения отчитываются. Общий спортивно-нейтральный `MarketKey` (`Q-0053`
closed) — в `LegIntent`, `RiskConstitution`, `PolicyContract`/`Stratum`/
`PolicyCertificate`, `LedgerEventCodec` и стратах валидации; спортивные типы,
правила/settlement, фиды, каталог, стратегии и CLV раздельны и маппятся в ключ
на границе; обратная совместимость не поддерживается. Денежный путь остаётся
единым (`LedgerPort`, `RiskPort`, `OrderReservationService`, `StakingPolicy`);
второй risk-гейт не создаётся. Остальная генерализация — после первого
сквозного прогона (`Q-0054`). Gate M1 (`ADR-0010`/`ADR-0012`),
баскетбольный `PolicyCertificate` (не выдаётся) и запрет live (`ADR-0013`) не
меняются; на этом архиве Gate M1 для баскетбола недостижим.

**Change `add-mvp0b-basketball` (сессия 64 Gate 1; реализован и архивирован в сессии 65):**
`openspec/changes/archive/2026-12-27-add-mvp0b-basketball/` (30/30 задач);
дельты `risk` (`REQ-RISK-004` — `MarketKey` в `LegIntent`/`RiskConstitution`/
`Stratum`/`PolicyCertificate`, wildcard `*` в `allowed_markets`),
`ledger` (`REQ-LEDGER-008` — канонический `MarketKey` в `OrderPlaced`),
`validate` (`REQ-VALIDATE-014` — `MarketKey` в `Strata`/`GateM1`/
`PolicyCertificate`); новые capability `basketball`, `basketball-feed`,
`basketball-strategy`, `basketball-validate` синхронизированы в
`openspec/specs/` (14 требований; `openspec validate --specs --strict` — 14
passed); схемы — в архиве change. Реализованы домен/каталог/FT-`PUSH`
(`SPREAD = homeScore + line − awayScore`), feed Odds-API.io 2025-26 (PIT,
карантин, покрытие), стратегия-заглушка, исследовательский консенсусный CLV
(Shin/proportional), paper-раннер/CLI и отчёты; сырьё импортировано в
`data/basketball/odds-api-io-2025-26/` (CC BY 4.0, атрибуция, sha256);
paper-прогон `data/basketball/runs/2026-12-27T03-44-37Z/` (919 ставок,
ROI −6.05%, CLV отрицательный, 2 ставки вне CLV, `gate_m1_evidence=false`,
`certificate=null`). Gate M1/Pinnacle/футбольные прогоны не ослаблены,
live нет (`ADR-0013`).

**Стратегия тотала (`add-basketball-totals-strategy`, сессия 66; `ADR-0048`,
`Q-0056` closed):** change архивирован
(`openspec/changes/archive/2026-12-27-add-basketball-totals-strategy/`, 8/8
задач); `basketball-totals-pace-ou` — PIT-средние очки команд + нормальное
распределение вероятности тотала (только полуцелые линии), консенсусная
входная цена `MARKET_AVG` (полуцелая линия с максимумом книг, среднее сырых
кэфов, `min_consensus_bookmakers`); `BasketballStrategyPort.priceSource`/
`entryPrice`; `basketball-totals-strategy-config-v1`; paper-прогон
`data/basketball/runs/2026-12-27T04-09-27Z/` — 626 ставок, ROI −9.23%,
CLV Shin −0.0553 / proportional −0.0554, `gate_m1_evidence=false`,
`certificate=null` (отрицательный результат, не Gate M1).

## Статистические требования к MVP-0
1. Модель, baseline, калибровка, ROI и CLV — по каждому рынку отдельно, пул только справочно.
2. Поправка на множественное тестирование по числу страт (рынок × лига).
3. **Cluster bootstrap по событиям, не по ставкам** — ставки на один матч коррелированы.
4. Point-in-time корректность фичей.
5. Порядок тестов: калибровка (log-loss против рыночного baseline) → CLV → ROI.
   Калибровка — самый дешёвый ранний стоп-сигнал.

## Открытые границы
- `Q-0022` — закрыт: `ADR-0025` (check-and-reserve — одна транзакция под локом якоря
  счёта: `LedgerPort.inAccountTransaction` + `OrderReservationService`, `REQ-EXEC-003`).
- `Q-0023` — закрыт: `ADR-0012` (Shin основной, proportional — контроль).
- `Q-0032` — закрыт: `ADR-0018` (произвольное число счетов; открытие после исчерпания —
  холодная операция с отдельной ролью открытия; `REQ-LEDGER-006`; количественные
  барьеры впоследствии отменены `ADR-0026`).
- `Q-0033` — закрыт: `ADR-0020` (gate M1, `PolicyCertificate` и M4 — на счёт).
- `Q-0034` — закрыт: `ADR-0019` (открытие счёта вне `NFR-05`/M2, отдельная роль
  открытия; `REQ-CONTROL-003`).
- `Q-0035` — закрыт: `ADR-0023` (механизм барьеров открытия и холодная конфигурация;
  журнал открытий отдельно от касаний); количественные барьеры и конфигурация
  отменены `ADR-0026` (`Q-0038` закрыт).
- `Q-0036` — закрыт: `ADR-0022` (`User` + `Role` + `AccountMembership`; `OWNER`/`WORK`/`VIEW`,
  `ACCOUNT_OPEN` — глобальное право вне членства; проверка на границе `CAP-CONTROL`).
- `Q-0025` — закрыт: `ADR-0024` (исключение только из CLV, ROI по полной выборке,
  покрытие по сезону/рынку, 25/26 — не единственное основание допуска).
- `Q-0028` — закрыт: `ADR-0024` (база 72 ч, сетка 24/48/72/120, консервативно 120;
  `LEAK_SUSPECTED` блокирует допуск).
- `Q-0029` — закрыт: `ADR-0024` (result до `kickoff + offset`; база 48 ч, сетка
  24/48/72/120, консервативно 120; `LEAK_SUSPECTED`).
- `Q-0040` — закрыт: `ADR-0024` (`Europe/London` с DST; пустое `Time` = 23:59 с признаком
  и чувствительностью; изменение знака → `LEAK_SUSPECTED`).
- `Q-0038` — закрыт: `ADR-0026` — количественных барьеров открытия нет (значения не
  задаются); `R-12` принят как осознанный риск.
- `Q-0039` — закрыт: `ADR-0025` (`filled` — инкремент; fill переводит исполненное из
  резерва в matched-позицию, остаток резерва освобождается отменой/истечением/
  терминальным `ORDER_FILLED`; `Available(venue) = Bankroll − суммарный Reserved`
  счёта; `Exposure.net = gross` до `Q-0015`; `REQ-LEDGER-007`).
- `Q-0056` — закрыт 2026-12-27 (`ADR-0048`, сессия 66): PIT-модель тотала
  `basketball-totals-pace-ou` и консенсусная цена `MARKET_AVG`; change
  `add-basketball-totals-strategy` архивирован.

- `Q-0041` — deferred: числовая длительность `control_change_delay` (`ADR-0027`);
  параметр cold-конфигурации, без значения отложенные ослабление/старт отклоняются
  (fail closed), не блокирует Gate 1; `Q-0014` — параметры лимитов конституции.

## Отсутствие capability «интерфейс»
Намеренно. Поверхности распределены: пересылка и уточнение данных — INTAKE,
конфигурация и стоп — CONTROL, отчёты — REPORT.
Инвариант «ввод человека = данные» обеспечивается отсутствием операций, а не проверками.